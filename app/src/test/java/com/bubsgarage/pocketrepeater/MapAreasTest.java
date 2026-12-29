package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Saving areas, against a small web server on this computer. Checks the promises made to the map servers. */
public class MapAreasTest {
    private ServerSocket server;
    private File root, cache, areas;
    private final AtomicInteger hits = new AtomicInteger(), now = new AtomicInteger(), most = new AtomicInteger();
    private final Set<String> agents = Collections.synchronizedSet(new HashSet<>());
    private volatile int size = 100, code = 200, dieAfter = Integer.MAX_VALUE;
    private TileCache map, terrain;

    @Before
    public void start() throws IOException {
        root = Files.createTempDirectory("areas").toFile();
        cache = new File(root, "cache");
        areas = new File(root, "saved");
        server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread t = new Thread(() -> {
            while (!server.isClosed()) {
                try {
                    Socket s = server.accept();
                    new Thread(() -> serve(s)).start();
                } catch (IOException e) {
                    return;
                }
            }
        });
        t.setDaemon(true);
        t.start();
        map = cache("map", "pbf");
        terrain = cache("terrain", "png");
    }

    private TileCache cache(String kind, String ext) {
        return new TileCache(cache, areas, kind, ext, 100, "9.9", (z, x, y, again) -> "http://127.0.0.1:" + server.getLocalPort() + "/" + kind
                + "/" + z + "/" + x + "/" + y, (z, x, y) -> { });
    }

    private void serve(Socket s) {
        try (Socket c = s) {
            BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream()));
            String l;
            while ((l = in.readLine()) != null && !l.isEmpty()) if (l.startsWith("User-Agent: ")) agents.add(l.substring(12));
            int n = now.incrementAndGet();
            most.accumulateAndGet(n, Math::max);
            try {
                Thread.sleep(2);
                int h = hits.incrementAndGet();
                int send = h > dieAfter ? 503 : code;
                byte[] d = new byte[send == 200 ? size : 0];
                OutputStream o = c.getOutputStream();
                o.write(("HTTP/1.1 " + send + " X\r\nContent-Length: " + d.length + "\r\nConnection: close\r\n\r\n").getBytes());
                now.decrementAndGet();
                o.write(d);
                o.flush();
            } catch (InterruptedException ignored) {
            }
        } catch (IOException ignored) {
        }
    }

    @After
    public void stop() throws IOException {
        server.close();
        map.close();
        terrain.close();
        TileCache.delete(root);
    }

    private String run(MapAreas.Area a) {
        return MapAreas.run(a, map, terrain, new AtomicBoolean(), () -> { });
    }

    @Test
    public void savesReadsBackAndDeletes() throws IOException {
        MapAreas.Area a = MapAreas.box(areas, "Escondido & co", new double[]{33.0, -117.2, 33.2, -117.0}, MapAreas.ROADS, true);
        assertEquals("", run(a));
        assertTrue(a.complete());
        assertEquals(a.mapTotal + a.terrainTotal, hits.get());
        assertEquals(100L * hits.get(), a.bytes);
        assertTrue("four at once at most, was " + most.get(), most.get() <= 4);
        assertEquals(Collections.singleton(TileCache.userAgent("9.9")), agents);
        map.areasChanged();
        double[] w = MapMath.world(33.1, -117.1, 12);
        assertEquals(100, map.read(12, (int) (w[0] / 256), (int) (w[1] / 256)).length);
        List<MapAreas.Area> l = MapAreas.list(areas);
        assertEquals(1, l.size());
        assertEquals("Escondido & co", l.get(0).name);
        assertEquals(a.bytes, l.get(0).bytes);
        assertEquals(a.mapTiles(), l.get(0).mapTiles());
        TileCache.delete(a.dir);
        map.areasChanged();
        assertNull(map.read(12, (int) (w[0] / 256), (int) (w[1] / 256)));
        assertTrue(MapAreas.list(areas).isEmpty());
    }

    @Test
    public void neverMoreThan3000TilesPerDownload() {
        size = 10;
        MapAreas.Area a = MapAreas.box(areas, "big", new double[]{32.6, -117.4, 33.6, -116.4}, MapAreas.STREETS, false);
        assertTrue("" + a.mapTotal, a.mapTotal > 3000 && a.mapTotal < 6000);
        assertEquals(2, a.guessParts() > 2 ? 2 : a.guessParts());
        assertEquals("part", run(a));
        assertEquals(3000, hits.get());
        assertEquals(3000, a.mapDone);
        assertEquals("the second one, started by the user, finishes it", "", run(a));
        assertEquals("nothing twice", a.mapTotal, hits.get());
        assertTrue(a.complete());
    }

    @Test
    public void neverMoreThan50MegabytesPerDownload() {
        size = 1_000_000;
        MapAreas.Area a = MapAreas.box(areas, "heavy", new double[]{33.0, -117.2, 33.4, -116.8}, 13, false);
        assertTrue("" + a.mapTotal, a.mapTotal > 60);
        assertEquals("part", run(a));
        assertTrue("" + hits.get(), hits.get() <= 50 && hits.get() >= 46);
    }

    @Test
    public void carriesOnAfterTheConnectionDrops() {
        dieAfter = 20;
        MapAreas.Area a = MapAreas.box(areas, "drop", new double[]{33.0, -117.4, 33.5, -116.9}, 13, false);
        String s = run(a);
        assertTrue(s, s.contains("connection"));
        assertEquals(20, a.mapDone);
        assertTrue("gives up soon", hits.get() < 45);
        dieAfter = Integer.MAX_VALUE;
        hits.set(0);
        MapAreas.Area again = MapAreas.list(areas).get(0);
        assertEquals("", run(again));
        assertEquals(again.mapTotal - 20, hits.get());
    }

    @Test
    public void aTripIsAStripNotABox() {
        java.util.List<double[]> r = java.util.Arrays.asList(new double[]{33.1, -117.2}, new double[]{36.2, -115.1});     // to Las Vegas
        MapAreas.Area a = MapAreas.trip(areas, "vegas", r, MapAreas.ROADS, 16, true, 32);
        MapAreas.Area box = MapAreas.box(areas, "box", new double[]{33.1, -117.2, 36.2, -115.1}, MapAreas.ROADS, true);
        assertTrue(a.mapTotal + " " + box.mapTotal, a.mapTotal < box.mapTotal / 2);
        assertTrue(a.terrainTotal > a.mapTotal / 2);
        assertFalse(a.tooBig());
        assertTrue(MapAreas.box(areas, "usa", new double[]{25, -125, 49, -67}, MapAreas.STREETS, false).tooBig());
    }

    @Test
    public void openSeaIsAnEmptyTile() throws IOException {
        code = 204;
        assertEquals(0, map.fetch(5, 1, 1).length);
        assertEquals("kept, not asked for again", 0, map.fetch(5, 1, 1).length);
        assertEquals(1, hits.get());
    }
}
