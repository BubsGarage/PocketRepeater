package com.bubsgarage.pocketrepeater;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Map or terrain tiles on the phone and from the internet. Looks in the areas saved for offline use first, then in the
 * cache of places you've looked at, and downloads what's missing: at most four at once, newest request first, with a
 * user agent that names the app. No Android code, so it can be tested off the phone.
 */
final class TileCache {
    interface Listener {
        void tileArrived(int z, int x, int y);
    }

    interface Source {
        /** The tile's address. {@code again} asks for a fresh look at where the tiles live (after a 404). */
        String url(int z, int x, int y, boolean again) throws IOException;
    }

    private static final long OLD_MS = 60L * 24 * 3600 * 1000;       // ask again for a cached tile after 60 days
    private static final long RETRY_MS = 60_000;                     // after a failed download
    private static final int PARALLEL = 4;

    final String kind, ext;                // "map" / "pbf", "terrain" / "png"
    private final String ua;
    private final File dir, areas;
    private final int maxFiles;
    private final Source source;
    private final Listener listener;
    private final ExecutorService pool = Executors.newFixedThreadPool(PARALLEL);
    private final ArrayDeque<Long> wanted = new ArrayDeque<>();
    private final Set<Long> loading = ConcurrentHashMap.newKeySet();
    private final Map<Long, Long> failed = new ConcurrentHashMap<>();
    private volatile File[] areaDirs;
    volatile long lastOk, lastFail;

    TileCache(File cacheDir, File areas, String kind, String ext, int maxFiles, String version, Source source, Listener listener) {
        this.kind = kind;
        this.ext = ext;
        this.ua = userAgent(version);
        this.dir = new File(cacheDir, "tiles-" + kind);
        this.areas = areas;
        this.maxFiles = maxFiles;
        this.source = source;
        this.listener = listener;
        areasChanged();
        pool.execute(this::prune);
    }

    /** Names the app, its version and how to reach us, as the tile servers ask. */
    static String userAgent(String version) {
        return "PocketRepeater/" + version + " (+https://github.com/BubsGarage/PocketRepeater; contact@bubs-garage.com)";
    }

    /** True if the most recent download failed and none has worked since (probably offline). */
    boolean offline() {
        return lastFail > lastOk;
    }

    /** An area was saved or deleted. */
    void areasChanged() {
        File[] l = areas.listFiles(File::isDirectory);
        areaDirs = l == null ? new File[0] : l;
        failed.clear();
    }

    static String path(String kind, String ext, int z, int x, int y) {
        return kind + "/" + z + "/" + x + "/" + y + "." + ext;
    }

    /** The tile's file, from a saved area or the cache; null if it isn't on the phone. */
    File find(int z, int x, int y) {
        for (File a : areaDirs) {
            File f = new File(a, path(kind, ext, z, x, y));
            if (f.exists()) return f;
        }
        File f = cacheFile(z, x, y);
        return f.exists() ? f : null;
    }

    private File cacheFile(int z, int x, int y) {
        return new File(dir, z + "/" + x + "/" + y + "." + ext);
    }

    /** The tile's bytes if it's on the phone (no bytes = an empty tile), else null. */
    byte[] read(int z, int x, int y) {
        File f = find(z, x, y);
        if (f == null) return null;
        try {
            return readFile(f);
        } catch (IOException e) {
            return null;
        }
    }

    static byte[] readFile(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            return readAll(in);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(65536);
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        return o.toByteArray();
    }

    static void writeFile(File f, byte[] d) throws IOException {
        File parent = f.getParentFile();
        if (parent != null) //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        File tmp = new File(f.getPath() + "." + Thread.currentThread().getId() + ".part");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(d);
        }
        if (!tmp.renameTo(f)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("can't save the tile");
        }
    }

    /** Downloads a tile in the background if it's missing (or old), then tells the listener. */
    void want(int z, int x, int y) {
        File have = find(z, x, y);
        if (have != null && (!have.getPath().startsWith(dir.getPath())
                || System.currentTimeMillis() - have.lastModified() < OLD_MS)) return;
        long id = MapMath.tileId(z, x, y);
        Long when = failed.get(id);
        if (when != null && System.currentTimeMillis() - when < RETRY_MS) return;
        synchronized (wanted) {
            if (loading.contains(id)) return;
            wanted.remove(id);
            wanted.addFirst(id);
            while (wanted.size() > 48) wanted.removeLast();      // scrolled past: don't bother
        }
        pool.execute(this::next);
    }

    private void next() {
        Long id;
        synchronized (wanted) {
            id = wanted.pollFirst();
            if (id == null || !loading.add(id)) return;
        }
        int[] t = MapMath.tileOf(id);
        try {
            writeFile(cacheFile(t[0], t[1], t[2]), download(t[0], t[1], t[2]));
            failed.remove(id);
            listener.tileArrived(t[0], t[1], t[2]);
        } catch (Exception e) {
            failed.put(id, System.currentTimeMillis());
        } finally {
            loading.remove(id);
        }
    }

    /** One tile from the phone, else from the internet (and kept). For work that has to wait for it. */
    byte[] fetch(int z, int x, int y) throws IOException {
        byte[] d = read(z, x, y);
        if (d != null) return d;
        d = download(z, x, y);
        writeFile(cacheFile(z, x, y), d);
        return d;
    }

    /** One tile from the internet. No bytes means the server has nothing there (open sea). */
    byte[] download(int z, int x, int y) throws IOException {
        for (int attempt = 0; ; attempt++) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(source.url(z, x, y, attempt > 0)).openConnection();
                c.setRequestProperty("User-Agent", ua);
                c.setConnectTimeout(8000);
                c.setReadTimeout(15000);
                int code = c.getResponseCode();
                byte[] d;
                if (code == 200) {
                    try (InputStream in = c.getInputStream()) {
                        d = readAll(in);
                    }
                } else if (code == 204) {
                    d = new byte[0];
                } else if (code == 404 && attempt == 0) {
                    continue;                       // the map may have moved to a newer edition: look again
                } else {
                    throw new IOException("HTTP " + code);
                }
                lastOk = System.currentTimeMillis();
                return d;
            } catch (IOException e) {
                lastFail = System.currentTimeMillis();
                throw e;
            } finally {
                if (c != null) c.disconnect();
            }
        }
    }

    void close() {
        pool.shutdownNow();
    }

    /** How much the places you've only looked at take up (saved areas not counted). */
    long cacheBytes() {
        return size(dir);
    }

    void clearCache() {
        delete(dir);
    }

    static long size(File f) {
        File[] l = f.listFiles();
        if (l == null) return f.length();
        long n = 0;
        for (File x : l) n += size(x);
        return n;
    }

    static void delete(File f) {
        File[] l = f.listFiles();
        if (l != null) for (File x : l) delete(x);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    /** Keeps the cache from growing without end: the oldest tiles go first. Saved areas are never touched. */
    private void prune() {
        try {
            List<File> all = new ArrayList<>();
            collect(dir, all);
            if (all.size() <= maxFiles) return;
            File[] a = all.toArray(new File[0]);
            Arrays.sort(a, Comparator.comparingLong(File::lastModified));
            for (int i = 0; i < a.length - maxFiles; i++) //noinspection ResultOfMethodCallIgnored
                a[i].delete();
        } catch (Exception ignored) {
        }
    }

    private static void collect(File d, List<File> out) {
        File[] l = d.listFiles();
        if (l == null) return;
        for (File f : l) {
            if (f.isDirectory()) collect(f, out);
            else out.add(f);
        }
    }
}
