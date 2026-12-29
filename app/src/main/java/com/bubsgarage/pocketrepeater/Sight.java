package com.bubsgarage.pocketrepeater;

/**
 * Line of sight over the ground, from published radio math. Pure Java.
 *
 * - The earth's curve: between the ends the ground bulges up by d1 * d2 / (2 * k * R), with k = 4/3 because the air
 *   normally bends VHF and UHF signals a little around the curve (ITU-R P.530).
 * - The Fresnel zone: a signal needs room around the straight line, sqrt(wavelength * d1 * d2 / d) at each point.
 *   60 % of it clear counts as a clear path.
 * - The loss over the worst hill: the single knife-edge formula of ITU-R P.526.
 *
 * It knows the bare ground only: no trees, no buildings.
 */
final class Sight {
    private Sight() {}

    static final double EARTH_M = 6371008.8, K = 4.0 / 3;
    static final double LIGHT = 299792458;
    /** Next to a handheld the ground is always inside the Fresnel zone, so the first and last stretch only count when they block. */
    static final double NEAR_M = 1000;
    static final double NEAR_SLACK_M = 3;
    static final double MAX_KM = 300;

    static final int CLEAR = 0, BORDERLINE = 1, BLOCKED = 2, NO_DATA = 3;

    interface Ground {
        double height(double lat, double lon);      // metres, NaN = unknown
    }

    static final class Result {
        int verdict = NO_DATA;
        double km;
        double hzUsed;
        double[] dist;              // metres from you
        double[] ground;            // metres above sea level
        double[] bulge;             // how much the earth's curve adds there
        double[] line;              // the straight signal path
        double[] fresnel;           // radius of the first Fresnel zone
        int worst = -1;             // the point in the way the most
        double clearance;           // room between the line and the ground at the worst point (negative = blocked)
        double lossDb;              // extra loss over the worst hill
        double youGround, rptGround;
    }

    static double bulge(double d1, double d2) {
        return d1 * d2 / (2 * K * EARTH_M);
    }

    static double fresnel(double d1, double d2, double hz) {
        double d = d1 + d2;
        return d <= 0 ? 0 : Math.sqrt(LIGHT / hz * d1 * d2 / d);
    }

    /** ITU-R P.526 knife edge: dB lost for the diffraction parameter v. */
    static double knifeEdge(double v) {
        if (v <= -0.78) return 0;
        return 6.9 + 20 * Math.log10(Math.sqrt((v - 0.1) * (v - 0.1) + 1) + v - 0.1);
    }

    /**
     * @param youAnt antenna heights above the ground, metres
     * @param hz     the frequency on the air
     */
    static Result check(Ground g, double lat1, double lon1, double youAnt, double lat2, double lon2, double rptAnt, double hz) {
        Result r = new Result();
        r.km = Geo.km(lat1, lon1, lat2, lon2);
        r.hzUsed = hz;
        double d = r.km * 1000;
        int n = (int) Math.max(20, Math.min(10_000, d / 30));
        r.dist = new double[n + 1];
        r.ground = new double[n + 1];
        r.bulge = new double[n + 1];
        r.line = new double[n + 1];
        r.fresnel = new double[n + 1];
        boolean missing = false;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            double[] p = Geo.between(lat1, lon1, lat2, lon2, t);
            r.dist[i] = d * t;
            r.ground[i] = g.height(p[0], p[1]);
            if (Double.isNaN(r.ground[i])) missing = true;
        }
        if (missing) return r;
        Terrain.despike(r.ground, d / n);
        r.youGround = r.ground[0];
        r.rptGround = r.ground[n];
        double a = r.ground[0] + youAnt, b = r.ground[n] + rptAnt;
        double worstV = -1e9;
        double near = Math.min(NEAR_M, d / 4);
        boolean blocked = false, tight = false;
        for (int i = 0; i <= n; i++) {
            double d1 = r.dist[i], d2 = d - d1;
            r.bulge[i] = bulge(d1, d2);
            r.line[i] = a + (b - a) * i / n;
            r.fresnel[i] = fresnel(d1, d2, hz);
            if (i == 0 || i == n) continue;
            double room = r.line[i] - r.ground[i] - r.bulge[i];
            boolean mid = d1 >= near && d2 >= near;
            // right beside an antenna, a bump smaller than the height data's own error doesn't count as a wall
            if (room < (mid ? 0 : -NEAR_SLACK_M)) blocked = true;
            else if (room < 0 || mid && room < 0.6 * r.fresnel[i]) tight = true;
            if (room >= 0 && !mid) continue;
            double v = r.fresnel[i] <= 0 ? -1e9 : -room * Math.sqrt(2) / r.fresnel[i];
            if (v > worstV) {
                worstV = v;
                r.worst = i;
                r.clearance = room;
            }
        }
        r.verdict = blocked ? BLOCKED : tight ? BORDERLINE : CLEAR;
        r.lossDb = r.worst < 0 ? 0 : knifeEdge(worstV);
        return r;
    }
}
