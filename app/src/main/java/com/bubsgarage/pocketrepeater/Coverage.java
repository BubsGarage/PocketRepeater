package com.bubsgarage.pocketrepeater;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Where a repeater should be heard, from the ground alone. It looks out from the repeater in every direction and checks
 * each spot along the way with the same rules as the line of sight page (Sight): the 4/3 earth, 60 % of the Fresnel zone,
 * and the knife-edge loss over the hills in the way (ITU-R P.530 and P.526). It doesn't know transmit power, trees or buildings.
 * Pure Java.
 */
final class Coverage {
    private Coverage() {}

    static final byte NO = 0, MAYBE = 1, LIKELY = 2, NO_DATA = 3;
    /** A bump that costs no more than this still counts as "maybe", as on the line of sight page. */
    static final double SMALL_LOSS_DB = 12;

    static final class Result {
        double lat, lon, km;
        int rays, spots;            // directions, and spots along each
        byte[] cell;                // [ray * spots + spot]
        double stepM;               // between spots; spot i is at (i + 1) * stepM
        double groundM;             // at the repeater
        double missing;             // 0-1, how much of the circle has no terrain
        double likely, maybe;       // 0-1 of the circle

        /** What it says for a place: NO, MAYBE, LIKELY or NO_DATA, and -1 outside the circle. */
        int at(double la, double lo) {
            double d = Geo.km(lat, lon, la, lo);
            return d > km ? -1 : toward(Geo.bearing(lat, lon, la, lo), d * 1000);
        }

        int toward(double bearing, double metres) {
            int ray = (int) Math.round(bearing / 360 * rays) % rays;
            int i = (int) Math.max(0, Math.min(spots - 1, Math.round(metres / stepM) - 1));
            return cell[ray * spots + i];
        }
    }

    interface Progress {
        void done(double share);
    }

    /**
     * @param rptAnt and youAnt antenna heights above the ground, metres
     * @return null if it was cancelled
     */
    static Result work(HeightGrid g, double lat, double lon, double km, double rptAnt, double youAnt, double hz,
                       int threads, AtomicBoolean cancel, Progress progress) throws Exception {
        Result r = new Result();
        r.lat = lat;
        r.lon = lon;
        r.km = km;
        r.groundM = g.height(lat, lon);
        if (Double.isNaN(r.groundM)) throw new java.io.IOException("There are no ground heights where the repeater is.");
        double max = km * 1000;
        int n = (int) Math.max(120, Math.min(1300, Math.ceil(max / Math.max(30, g.spacing()))));     // points along a ray
        int every = n > 600 ? 3 : n > 300 ? 2 : 1;                                                 // a spot is every so many points
        n = n / every * every;
        r.spots = n / every;
        r.stepM = max / n * every;
        r.rays = (int) Math.max(360, Math.min(1440, 2 * Math.PI * max / 400));
        r.cell = new byte[r.rays * r.spots];
        final int points = n;
        AtomicInteger next = new AtomicInteger(), finished = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<?>> jobs = new ArrayList<>();
        try {
            for (int t = 0; t < threads; t++) jobs.add(pool.submit(() -> {
                double[] h = new double[points + 1], inv = new double[points + 1];
                double step = max / points;
                for (int i = 1; i <= points; i++) inv[i] = 1 / (i * step);
                int k;
                while (!cancel.get() && (k = next.getAndIncrement()) < r.rays) {
                    ray(g, r, k, points, every, step, h, inv, rptAnt, youAnt, hz, cancel);
                    int f = finished.incrementAndGet();
                    if (f % 16 == 0) progress.done(f / (double) r.rays);
                }
            }));
            for (Future<?> f : jobs) f.get();
        } finally {
            pool.shutdownNow();
        }
        if (cancel.get()) return null;
        double all = 0, none = 0, yes = 0, may = 0;
        for (int k = 0; k < r.rays; k++) for (int i = 0; i < r.spots; i++) {
            double area = i + 1;                                                // rings grow with distance
            all += area;
            byte c = r.cell[k * r.spots + i];
            if (c == NO_DATA) none += area;
            else if (c == LIKELY) yes += area;
            else if (c == MAYBE) may += area;
        }
        r.missing = none / all;
        r.likely = yes / all;
        r.maybe = may / all;
        return r;
    }

    private static void ray(HeightGrid g, Result r, int k, int n, int every, double step, double[] h, double[] inv,
                            double rptAnt, double youAnt, double hz, AtomicBoolean cancel) {
        // heights along the ray; the exact position is worked out every 8 points and the ones between are spaced evenly
        double bearing = 360.0 * k / r.rays;
        double[] p = Geo.dest(r.lat, r.lon, bearing, 0), a = MapMath.world(p[0], p[1], g.zoom);
        h[0] = r.groundM;
        int known = n;
        for (int i = 0; i < n && known == n; i += 8) {
            int len = Math.min(8, n - i);
            double[] q = Geo.dest(r.lat, r.lon, bearing, (i + len) * step / 1000), b = MapMath.world(q[0], q[1], g.zoom);
            for (int j = 1; j <= len; j++) {
                double t = j / (double) len;
                double m = g.at(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t);
                if (Double.isNaN(m)) {                    // can't see past ground that isn't known
                    known = i + j - 1;
                    break;
                }
                h[i + j] = m;
            }
            p = q;
            a = b;
        }
        if (known > 2) {
            double[] cut = known == n ? h : java.util.Arrays.copyOf(h, known + 1);
            Terrain.despike(cut, step);
            if (cut != h) System.arraycopy(cut, 0, h, 0, known + 1);
        }
        double wave = Sight.LIGHT / hz, curve = step * step / (2 * Sight.K * Sight.EARTH_M);
        double top = h[0] + rptAnt;
        for (int s = 0; s < r.spots; s++) {
            int j = (s + 1) * every;
            byte c;
            if (j > known) c = NO_DATA;
            else c = spot(h, inv, j, step, curve, top, h[j] + youAnt, wave);
            r.cell[k * r.spots + s] = c;
            if ((s & 63) == 0 && cancel.get()) return;
        }
    }

    /**
     * One spot, j points out. The same test as Sight.check, arranged so the inner loop needs no square root: for a point with
     * room above (+) or below (-) the line, m = -room * |room| * (1/d1 + 1/d2) is 0 when it touches, and -0.36 wavelengths
     * when 60 % of the Fresnel zone is clear.
     */
    static byte spot(double[] h, double[] inv, int j, double step, double curve, double a, double b, double wave) {
        if (j < 2) return LIKELY;
        double d = j * step, near = Math.min(Sight.NEAR_M, d / 4);
        int from = (int) Math.max(1, Math.ceil(near / step - 1e-9)), to = j - from;
        double worst = -1e30, slope = (b - a) / j;
        boolean blocked = false, tight = false;
        for (int i = from; i <= to; i++) {
            double room = a + slope * i - h[i] - curve * i * (j - i);
            double m = -room * Math.abs(room) * (inv[i] + inv[j - i]);
            if (m > worst) worst = m;
        }
        if (worst > 0) blocked = true;
        else if (worst > -0.36 * wave) tight = true;
        for (int side = 0; side < 2; side++) {              // beside each antenna only a real wall counts
            int lo = side == 0 ? 1 : Math.max(from, to + 1), hi = side == 0 ? Math.min(from - 1, j - 1) : j - 1;
            for (int i = lo; i <= hi; i++) {
                double room = a + slope * i - h[i] - curve * i * (j - i);
                if (room >= 0) continue;
                if (room < -Sight.NEAR_SLACK_M) blocked = true;
                else tight = true;
                double m = room * room * (inv[i] + inv[j - i]);
                if (m > worst) worst = m;
            }
        }
        if (!blocked) return tight ? MAYBE : LIKELY;
        if (Sight.knifeEdge(Math.sqrt(2 * worst / wave)) > SMALL_LOSS_DB) return NO;
        return Sight.knifeEdge(bullington(h, inv, j, from, to, step, curve, a, b, wave)) <= SMALL_LOSS_DB ? MAYBE : NO;
    }

    /**
     * Several hills, or the earth's own curve, block more than the single worst point shows. Bullington's method (ITU-R P.526)
     * stands one edge where the lines over each end's horizon meet, and gives that edge's v. With one hill it's the same hill.
     */
    private static double bullington(double[] h, double[] inv, int j, int from, int to, double step, double curve,
                                     double a, double b, double wave) {
        double d = j * step, line = (b - a) / j, up = -1e30, down = -1e30;
        for (int i = 1; i < j; i++) {
            double rise = curve * i * (j - i) + h[i];                   // the ground with the earth's bulge added
            if ((i < from || i > to) && a + line * i - rise >= -Sight.NEAR_SLACK_M) continue;
            up = Math.max(up, (rise - a) * inv[i]);
            down = Math.max(down, (rise - b) * inv[j - i]);
        }
        double x = (b - a + down * d) / (up + down);
        if (!(x > 0 && x < d)) return 9;
        return (a + up * x - (a * (d - x) + b * x) / d) * Math.sqrt(2 * d / (wave * x * (d - x)));
    }

    // ---------------------------------------------------------------- the picture

    /** The shading as a square picture in the map's projection, side x side, with the repeater's circle inside the box. */
    static int[] picture(Result r, HeightGrid g, int side, int likely, int maybe, int none) {
        int[] px = new int[side * side];
        double[] a = MapMath.world(g.north, g.west, 0), b = MapMath.world(g.south, g.east, 0);
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) {
                double[] ll = MapMath.latLon(a[0] + (b[0] - a[0]) * (x + 0.5) / side, a[1] + (b[1] - a[1]) * (y + 0.5) / side, 0);
                int c = r.at(ll[0], ll[1]);
                if (c == LIKELY) px[y * side + x] = likely;
                else if (c == MAYBE && ((x + y) & 7) < 4) px[y * side + x] = maybe;         // stripes, so it doesn't hang on colour
                else if (c == NO_DATA && (x & 7) < 2 && (y & 7) < 2) px[y * side + x] = none;   // dots
            }
        }
        return px;
    }
}
