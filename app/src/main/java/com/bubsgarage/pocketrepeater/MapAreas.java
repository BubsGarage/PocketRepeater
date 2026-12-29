package com.bubsgarage.pocketrepeater;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Maps and terrain saved for offline use: an area on the map or a strip along a trip. Each lives in its own folder, so
 * deleting one frees all of its space. Pure Java.
 */
final class MapAreas {
    /** A whole state at full detail isn't what this is for. */
    static final int MAX_MAP_TILES = 15_000, MAX_TERRAIN_TILES = 5_000;
    /** Typical sizes, only for the "about N MB" before a download: cities are bigger, desert is smaller. */
    static final int GUESS_MAP = 40_000, GUESS_TERRAIN = 90_000;
    static final int STREETS = 14, ROADS = 12;

    static final class Area {
        File dir;
        String name = "";
        int maxZoom = ROADS;
        boolean terrain;
        double[] box;                                       // south, west, north, east
        List<double[]> route = new ArrayList<>();           // or a trip, with how far to each side
        double mapKm, terrainKm;
        int mapTotal, mapDone, terrainTotal, terrainDone;
        long bytes, when;

        boolean complete() {
            return mapDone >= mapTotal && terrainDone >= terrainTotal;
        }

        /** Map tiles, the overview first, so a half-finished area is still a usable map. */
        Set<Long> mapTiles() {
            Set<Long> out = new LinkedHashSet<>();
            for (int z = 0; z <= maxZoom; z++) if (!add(out, z, mapKm, MAX_MAP_TILES)) break;
            return out;
        }

        Set<Long> terrainTiles() {
            Set<Long> out = new LinkedHashSet<>();
            if (terrain) add(out, Terrain.ZOOM, terrainKm, MAX_TERRAIN_TILES);
            return out;
        }

        private boolean add(Set<Long> out, int z, double km, int max) {
            return box != null ? MapMath.addBox(out, z, box[0], box[1], box[2], box[3], max) : MapMath.addRoute(out, z, route, km, max);
        }

        void count() {
            mapTotal = mapTiles().size();
            terrainTotal = terrainTiles().size();
        }

        boolean tooBig() {
            return mapTotal > MAX_MAP_TILES || terrainTotal > MAX_TERRAIN_TILES;
        }

        long guessBytes() {
            return (long) mapTotal * GUESS_MAP + (long) terrainTotal * GUESS_TERRAIN;
        }

        /** How many separate downloads the map will probably take under OpenFreeMap's limits. */
        int guessParts() {
            int left = mapTotal - mapDone;
            return Math.max(left > 0 ? 1 : 0, Math.max((int) Math.ceil(left / (double) MapSource.DOWNLOAD_TILES),
                    (int) Math.ceil(left * (double) GUESS_MAP / MapSource.DOWNLOAD_BYTES)));
        }

        void save() throws IOException {
            Properties p = new Properties();
            p.setProperty("name", name);
            p.setProperty("maxZoom", "" + maxZoom);
            p.setProperty("terrain", "" + terrain);
            if (box != null) p.setProperty("box", box[0] + "," + box[1] + "," + box[2] + "," + box[3]);
            StringBuilder sb = new StringBuilder();
            for (double[] q : route) sb.append(String.format(Locale.US, "%.4f,%.4f;", q[0], q[1]));
            p.setProperty("route", sb.toString());
            p.setProperty("mapKm", "" + mapKm);
            p.setProperty("terrainKm", "" + terrainKm);
            p.setProperty("mapTotal", "" + mapTotal);
            p.setProperty("mapDone", "" + mapDone);
            p.setProperty("terrainTotal", "" + terrainTotal);
            p.setProperty("terrainDone", "" + terrainDone);
            p.setProperty("bytes", "" + bytes);
            p.setProperty("when", "" + when);
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            try (OutputStream o = new FileOutputStream(new File(dir, "area.txt"))) {
                p.store(o, null);
            }
        }

        static Area load(File dir) {
            Properties p = new Properties();
            try (InputStream in = new FileInputStream(new File(dir, "area.txt"))) {
                p.load(in);
                Area a = new Area();
                a.dir = dir;
                a.name = p.getProperty("name", "?");
                a.maxZoom = Integer.parseInt(p.getProperty("maxZoom", "12"));
                a.terrain = Boolean.parseBoolean(p.getProperty("terrain"));
                String b = p.getProperty("box");
                if (b != null) {
                    String[] q = b.split(",");
                    a.box = new double[4];
                    for (int i = 0; i < 4; i++) a.box[i] = Double.parseDouble(q[i]);
                }
                for (String q : p.getProperty("route", "").split(";")) {
                    int c = q.indexOf(',');
                    if (c > 0) a.route.add(new double[]{Double.parseDouble(q.substring(0, c)), Double.parseDouble(q.substring(c + 1))});
                }
                a.mapKm = Double.parseDouble(p.getProperty("mapKm", "0"));
                a.terrainKm = Double.parseDouble(p.getProperty("terrainKm", "0"));
                a.mapTotal = Integer.parseInt(p.getProperty("mapTotal", "0"));
                a.mapDone = Integer.parseInt(p.getProperty("mapDone", "0"));
                a.terrainTotal = Integer.parseInt(p.getProperty("terrainTotal", "0"));
                a.terrainDone = Integer.parseInt(p.getProperty("terrainDone", "0"));
                a.bytes = Long.parseLong(p.getProperty("bytes", "0"));
                a.when = Long.parseLong(p.getProperty("when", "0"));
                return a;
            } catch (Exception e) {
                return null;
            }
        }
    }

    static List<Area> list(File root) {
        List<Area> out = new ArrayList<>();
        File[] l = root.listFiles(File::isDirectory);
        if (l != null) for (File f : l) {
            Area a = Area.load(f);
            if (a != null) out.add(a);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.when, a.when));
        return out;
    }

    static Area box(File root, String name, double[] box, int maxZoom, boolean terrain) {
        Area a = make(root, name, maxZoom, terrain);
        a.box = box;
        a.count();
        return a;
    }

    static Area trip(File root, String name, List<double[]> coords, int maxZoom, double mapKm, boolean terrain, double terrainKm) {
        Area a = make(root, name, maxZoom, terrain);
        for (double[] s : TripPlanner.samples(coords, 1.0)) a.route.add(new double[]{s[1], s[2]});
        a.mapKm = mapKm;
        a.terrainKm = terrainKm;
        a.count();
        return a;
    }

    private static Area make(File root, String name, int maxZoom, boolean terrain) {
        Area a = new Area();
        a.when = System.currentTimeMillis();
        a.dir = new File(root, "a" + a.when);
        a.name = name;
        a.maxZoom = maxZoom;
        a.terrain = terrain;
        return a;
    }

    // ---------------------------------------------------------------- downloading

    interface Progress {
        void update();
    }

    /**
     * One download, started by the user: up to 3,000 map tiles and 50 MB (OpenFreeMap's limit), then the terrain.
     * Tiles already on the phone are copied, not downloaded again. Returns "" when the area is complete, "part" when the
     * map needs another download, or what went wrong. Whatever arrived is kept and the next run carries on from there.
     */
    static String run(Area a, TileCache map, TileCache terrain, AtomicBoolean cancel, Progress progress) {
        try {
            a.save();
            String s = part(a, map, a.mapTiles(), true, MapSource.DOWNLOAD_TILES, MapSource.DOWNLOAD_BYTES, cancel, progress);
            if (!s.isEmpty() && !s.equals("part")) return s;
            String t = part(a, terrain, a.terrainTiles(), false, Integer.MAX_VALUE, Long.MAX_VALUE, cancel, progress);
            return t.isEmpty() ? s : t;
        } catch (IOException e) {
            return "couldn't save it (" + e.getMessage() + ")";
        } finally {
            a.bytes = TileCache.size(new File(a.dir, map.kind)) + TileCache.size(new File(a.dir, terrain.kind));
            try {
                a.save();
            } catch (IOException ignored) {
            }
        }
    }

    private static String part(Area a, TileCache cache, Set<Long> tiles, boolean isMap, int maxTiles, long maxBytes,
                               AtomicBoolean cancel, Progress progress) {
        AtomicInteger done = new AtomicInteger(), fetched = new AtomicInteger(), bad = new AtomicInteger();
        AtomicLong bytes = new AtomicLong();
        AtomicBoolean stop = new AtomicBoolean(), full = new AtomicBoolean();
        String[] err = {""};
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            for (long id : tiles) {
                pool.execute(() -> {
                    if (stop.get() || cancel.get()) return;
                    int[] t = MapMath.tileOf(id);
                    File f = new File(a.dir, TileCache.path(cache.kind, cache.ext, t[0], t[1], t[2]));
                    try {
                        if (!f.exists()) {
                            byte[] d = cache.read(t[0], t[1], t[2]);
                            if (d == null) {
                                if (bytes.get() >= maxBytes || fetched.incrementAndGet() > maxTiles) {
                                    full.set(true);
                                    return;
                                }
                                d = cache.download(t[0], t[1], t[2]);
                                bytes.addAndGet(d.length);
                            }
                            TileCache.writeFile(f, d);
                            synchronized (a) {
                                a.bytes += d.length;
                            }
                        }
                        bad.set(0);
                        int n = done.incrementAndGet();
                        synchronized (a) {
                            if (isMap) a.mapDone = Math.max(a.mapDone, n);
                            else a.terrainDone = Math.max(a.terrainDone, n);
                        }
                        progress.update();
                    } catch (IOException e) {
                        err[0] = String.valueOf(e.getMessage());
                        if (bad.incrementAndGet() >= 8) stop.set(true);        // no internet, or the server said no
                    }
                });
            }
        } finally {
            pool.shutdown();
        }
        try {
            while (!pool.awaitTermination(1, TimeUnit.SECONDS)) progress.update();
        } catch (InterruptedException e) {
            cancel.set(true);
            pool.shutdownNow();
        }
        synchronized (a) {
            int have = files(new File(a.dir, cache.kind));       // a run that stopped early still keeps what it has
            if (isMap) a.mapDone = have;
            else a.terrainDone = have;
        }
        if (cancel.get()) return "stopped";
        if (done.get() >= tiles.size()) return "";
        if (full.get() && err[0].isEmpty()) return "part";
        return stop.get() ? "the connection stopped (" + err[0] + ")" : full.get() ? "part" : "some tiles didn't arrive (" + err[0] + ")";
    }

    private static int files(File d) {
        File[] l = d.listFiles();
        if (l == null) return 0;
        int n = 0;
        for (File f : l) n += f.isDirectory() ? files(f) : f.getName().endsWith(".part") ? 0 : 1;
        return n;
    }
}
