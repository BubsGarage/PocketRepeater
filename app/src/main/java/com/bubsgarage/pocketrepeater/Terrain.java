package com.bubsgarage.pocketrepeater;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Ground heights from Terrarium tiles (AWS Terrain Tiles): each pixel's colour is a height,
 * metres = red * 256 + green + blue / 256 - 32768. Zoom 12, about 30 m between points in the US. Pure Java.
 */
final class Terrain {
    static final int ZOOM = 12;

    interface Loader {
        /** A tile's 256 x 256 pixels as ARGB, or null if it isn't there. */
        int[] pixels(int z, int x, int y);
    }

    private final Loader loader;
    private final Map<Long, float[]> tiles = new LinkedHashMap<Long, float[]>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, float[]> e) {
            return size() > 48;                 // 12 MB at most
        }
    };

    Terrain(Loader loader) {
        this.loader = loader;
    }

    static float metres(int argb) {
        return ((argb >> 16) & 0xff) * 256f + ((argb >> 8) & 0xff) + (argb & 0xff) / 256f - 32768f;
    }

    /**
     * The tiles hold the sea floor under the oceans, but signals cross the water's surface: count it as sea level.
     * Dry land below sea level (Salton Sea, Death Valley) keeps its real height.
     */
    static double surface(double m, double lat, double lon) {
        if (!(m < 0)) return m;                 // and "unknown" stays unknown
        boolean salton = lat > 32.4 && lat < 34 && lon > -116.4 && lon < -115;
        boolean death = lat > 35.5 && lat < 37.1 && lon > -117.4 && lon < -116.4;
        return salton || death ? m : 0;
    }

    /**
     * Takes false spikes out of a row of heights. The public data has some, tall and thin on flat ground (harbours above all),
     * and they would block paths that are open. A spike is taller than 15 m, at most about 200 m wide, with level ground all
     * around it. Real hills and ridges have slopes beside them, so they stay.
     */
    static void despike(double[] h, double step) {
        int half = (int) Math.max(1, Math.round(100 / step)), reach = (int) Math.max(half + 2, Math.round(500 / step));
        int n = h.length;
        double[] low = new double[n], open = new double[n];
        for (int i = 0; i < n; i++) {
            low[i] = h[i];
            for (int k = Math.max(0, i - half); k <= Math.min(n - 1, i + half); k++) low[i] = Math.min(low[i], h[k]);
        }
        for (int i = 0; i < n; i++) {
            open[i] = low[i];
            for (int k = Math.max(0, i - half); k <= Math.min(n - 1, i + half); k++) open[i] = Math.max(open[i], low[k]);
        }
        for (int i = 1; i < n - 1; i++) {                 // the two ends are where the antennas stand: left alone
            if (h[i] - open[i] < 15) continue;
            double lo = open[i], hi = open[i];
            for (int k = Math.max(0, i - reach); k <= Math.min(n - 1, i + reach); k++) {
                lo = Math.min(lo, open[k]);
                hi = Math.max(hi, open[k]);
            }
            if (hi - lo < 6) h[i] = open[i];
        }
    }

    /** Ground height in metres, between the four nearest points; NaN if the terrain isn't loaded there. */
    double height(double lat, double lon) {
        double[] w = MapMath.world(lat, lon, ZOOM);
        double px = w[0] - 0.5, py = w[1] - 0.5;
        int x = (int) Math.floor(px), y = (int) Math.floor(py);
        double fx = px - x, fy = py - y;
        double a = at(x, y), b = at(x + 1, y), c = at(x, y + 1), d = at(x + 1, y + 1);
        return surface((a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy, lat, lon);
    }

    private double at(int px, int py) {
        int tx = MapMath.wrapX(px >> 8, ZOOM), ty = py >> 8;
        if (!MapMath.validY(ty, ZOOM)) return Double.NaN;
        long id = MapMath.tileId(ZOOM, tx, ty);
        float[] t = tiles.get(id);
        if (t == null) {
            int[] argb = loader.pixels(ZOOM, tx, ty);
            if (argb == null || argb.length < 65536) return Double.NaN;
            t = new float[65536];
            for (int i = 0; i < t.length; i++) t[i] = metres(argb[i]);
            tiles.put(id, t);
        }
        return t[(py & 255) * 256 + (px & 255)];
    }

    /** The tiles a path needs. */
    static Set<Long> along(double lat1, double lon1, double lat2, double lon2) {
        Set<Long> out = new LinkedHashSet<>();
        int n = Math.max(2, (int) (Geo.km(lat1, lon1, lat2, lon2) / 0.5));
        for (int i = 0; i <= n; i++) {
            double[] p = Geo.between(lat1, lon1, lat2, lon2, i / (double) n);
            // a little extra around it, for the points next door
            MapMath.addBox(out, ZOOM, p[0] - 0.0006, p[1] - 0.0006, p[0] + 0.0006, p[1] + 0.0006, 100_000);
        }
        return out;
    }
}
