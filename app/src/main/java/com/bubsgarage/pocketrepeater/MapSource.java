package com.bubsgarage.pocketrepeater;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Where the map comes from: OpenFreeMap's free public tiles, made from OpenStreetMap data. Its terms let an app save
 * areas for offline use when each download is started by the user, is at most 3,000 tiles and 50 MB, and runs at most
 * four requests at once (https://openfreemap.org/tos/). Terrain comes from AWS Terrain Tiles. To change either, change it here.
 */
final class MapSource implements TileCache.Source {
    static final String INDEX = "https://tiles.openfreemap.org/planet";
    static final int MAX_ZOOM = 14;
    static final int DOWNLOAD_TILES = 3000;
    /** Stops short of 50 MB, so the tiles already on their way still fit. */
    static final long DOWNLOAD_BYTES = 46L * 1000 * 1000;

    static final String CREDIT = "OpenFreeMap © OpenMapTiles Data from OpenStreetMap";
    static final String CREDIT_URL = "https://www.openstreetmap.org/copyright";
    static final String TERRAIN_CREDIT = "Terrain: 3DEP, SRTM and GMTED2010 courtesy of the U.S. Geological Survey; ETOPO1 from NOAA";
    static final String TERRAIN_URL = "https://github.com/tilezen/joerd/blob/master/docs/attribution.md";

    static final TileCache.Source TERRAIN = (z, x, y, again) ->
            "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/" + z + "/" + x + "/" + y + ".png";

    private static final long LOOK_MS = 24L * 3600 * 1000;      // the map gets a new edition about once a week
    private final File saved;
    private final String ua;
    private String template;
    private long when;

    MapSource(File filesDir, String version) {
        saved = new File(filesDir, "map-source.txt");
        ua = TileCache.userAgent(version);
    }

    @Override
    public synchronized String url(int z, int x, int y, boolean again) throws IOException {
        if (template == null && saved.exists()) {
            template = new String(TileCache.readFile(saved), StandardCharsets.UTF_8).trim();
            when = saved.lastModified();
        }
        long age = System.currentTimeMillis() - when;
        if (template == null || age > LOOK_MS || (again && age > 60_000)) {
            try {
                template = template(get(INDEX));
                when = System.currentTimeMillis();
                TileCache.writeFile(saved, template.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                if (template == null) throw e;       // keep using the last known one
            }
        }
        return template.replace("{z}", "" + z).replace("{x}", "" + x).replace("{y}", "" + y);
    }

    /** The tile address pattern in the server's index. */
    static String template(String json) throws IOException {
        Object v = Repeaters.Json.parse(json);
        Object t = v instanceof Map ? ((Map<?, ?>) v).get("tiles") : null;
        String s = t instanceof List && !((List<?>) t).isEmpty() ? String.valueOf(((List<?>) t).get(0)) : "";
        if (!s.startsWith("https://") || !s.contains("{z}") || !s.contains("{x}") || !s.contains("{y}")) {
            throw new IOException("odd reply from the map server");
        }
        return s;
    }

    private String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("User-Agent", ua);
        c.setConnectTimeout(8000);
        c.setReadTimeout(15000);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                return Repeaters.readAll(in);
            }
        } finally {
            c.disconnect();
        }
    }
}
