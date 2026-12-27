package com.bubsgarage.pocketrepeater;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * OpenStreetMap tiles for the map under the radar, following the OSM tile usage policy: a user agent that names
 * the app, at most two downloads at once, only tiles the radar is showing (no downloading areas ahead), and
 * tiles kept for at least 7 days before asking again. Tiles seen once stay usable offline.
 */
final class TileCache {
    interface Listener {
        void tileArrived();
    }

    static final String URL = "https://tile.openstreetmap.org/%d/%d/%d.png";
    private final String ua;
    private static final long FRESH_MS = 7L * 24 * 3600 * 1000;      // keep tiles at least 7 days
    private static final long RETRY_MS = 60_000;                     // after a failed download
    private static final int MAX_FILES = 3000;                       // about 60 MB at most

    private final File dir;
    private final Listener listener;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> mem = new LruCache<>(64);
    private final Set<String> loading = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> failed = new ConcurrentHashMap<>();
    volatile long lastOk, lastFail;

    TileCache(File cacheDir, String version, Listener listener) {
        this.ua = userAgent(version);
        this.dir = new File(cacheDir, "osm-tiles");
        this.listener = listener;
        pool.execute(this::prune);
    }

    /** Names the app, its version and how to reach us, as the OSM tile policy asks. */
    static String userAgent(String version) {
        return "PocketRepeater/" + version + " (+https://github.com/BubsGarage/PocketRepeater; contact@bubs-garage.com)";
    }

    /** True if the most recent download failed and none has worked since (probably offline). */
    boolean offline() {
        return lastFail > lastOk;
    }

    /**
     * The tile if it's in memory or on disk (even if old), else null. When fetch is set, a missing or old tile
     * is downloaded in the background and the listener told when it arrives.
     */
    Bitmap get(int z, int x, int y, boolean fetch) {
        if (!MapMath.validY(y, z)) return null;
        x = MapMath.wrapX(x, z);
        String key = z + "/" + x + "/" + y;
        Bitmap b = mem.get(key);
        File f = new File(dir, key + ".png");
        boolean fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < FRESH_MS;
        if (b == null && f.exists()) {
            b = BitmapFactory.decodeFile(f.getPath());
            if (b != null) mem.put(key, b);
        }
        if (fetch && !fresh) download(z, x, y, key, f);
        return b;
    }

    private void download(int z, int x, int y, String key, File f) {
        Long when = failed.get(key);
        if (when != null && System.currentTimeMillis() - when < RETRY_MS) return;
        if (!loading.add(key)) return;
        pool.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(String.format(java.util.Locale.US, URL, z, x, y)).openConnection();
                c.setRequestProperty("User-Agent", ua);
                c.setConnectTimeout(8000);
                c.setReadTimeout(10000);
                if (f.exists()) c.setIfModifiedSince(f.lastModified());
                int code = c.getResponseCode();
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED && f.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    f.setLastModified(System.currentTimeMillis());
                } else if (code == 200) {
                    File parent = f.getParentFile();
                    if (parent != null) //noinspection ResultOfMethodCallIgnored
                        parent.mkdirs();
                    File tmp = new File(f.getPath() + ".part");
                    try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    if (!tmp.renameTo(f)) throw new java.io.IOException("can't save tile");
                    Bitmap b = BitmapFactory.decodeFile(f.getPath());
                    if (b != null) mem.put(key, b);
                } else {
                    throw new java.io.IOException("HTTP " + code);
                }
                failed.remove(key);
                lastOk = System.currentTimeMillis();
                listener.tileArrived();
            } catch (Exception e) {
                failed.put(key, System.currentTimeMillis());
                lastFail = System.currentTimeMillis();
            } finally {
                if (c != null) c.disconnect();
                loading.remove(key);
            }
        });
    }

    /** Keeps the cache from growing without end: the oldest tiles go first. */
    private void prune() {
        try {
            java.util.List<File> all = new java.util.ArrayList<>();
            collect(dir, all);
            if (all.size() <= MAX_FILES) return;
            File[] a = all.toArray(new File[0]);
            Arrays.sort(a, Comparator.comparingLong(File::lastModified));
            for (int i = 0; i < a.length - MAX_FILES; i++) //noinspection ResultOfMethodCallIgnored
                a[i].delete();
        } catch (Exception ignored) {
        }
    }

    private static void collect(File d, java.util.List<File> out) {
        File[] l = d.listFiles();
        if (l == null) return;
        for (File f : l) {
            if (f.isDirectory()) collect(f, out);
            else out.add(f);
        }
    }
}
