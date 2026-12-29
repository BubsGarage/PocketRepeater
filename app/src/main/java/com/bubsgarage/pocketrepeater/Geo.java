package com.bubsgarage.pocketrepeater;

import java.util.Locale;

/** Distance, bearing and Maidenhead grid squares. */
final class Geo {
    private Geo() {}

    static final double KM_PER_MI = 1.609344;
    private static final String[] POINTS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    static double km(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 6371.0088 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    /** Degrees from true north, 0-359. */
    static double bearing(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2), dl = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    /** The point a fraction t of the way along the straight (great-circle) path. */
    static double[] between(double lat1, double lon1, double lat2, double lon2, double t) {
        double d = km(lat1, lon1, lat2, lon2) / 6371.0088;
        if (d < 1e-9) return new double[]{lat1, lon1};
        double a = Math.sin((1 - t) * d) / Math.sin(d), b = Math.sin(t * d) / Math.sin(d);
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2), l1 = Math.toRadians(lon1), l2 = Math.toRadians(lon2);
        double x = a * Math.cos(p1) * Math.cos(l1) + b * Math.cos(p2) * Math.cos(l2);
        double y = a * Math.cos(p1) * Math.sin(l1) + b * Math.cos(p2) * Math.sin(l2);
        double z = a * Math.sin(p1) + b * Math.sin(p2);
        return new double[]{Math.toDegrees(Math.atan2(z, Math.hypot(x, y))), Math.toDegrees(Math.atan2(y, x))};
    }

    /** The {lat, lon} this far away in this direction. */
    static double[] dest(double lat, double lon, double bearing, double km) {
        double d = km / 6371.0088, t = Math.toRadians(bearing), p = Math.toRadians(lat);
        double la = Math.asin(Math.sin(p) * Math.cos(d) + Math.cos(p) * Math.sin(d) * Math.cos(t));
        double lo = Math.toRadians(lon) + Math.atan2(Math.sin(t) * Math.sin(d) * Math.cos(p), Math.cos(d) - Math.sin(p) * Math.sin(la));
        return new double[]{Math.toDegrees(la), Math.toDegrees(lo)};
    }

    static String compass(double deg) {
        return POINTS[(int) Math.round(deg / 45.0) % 8];
    }

    /** "FN31pr" style, 6 characters. */
    static String grid(double lat, double lon) {
        double lo = lon + 180, la = lat + 90;
        char a = (char) ('A' + (int) (lo / 20)), b = (char) ('A' + (int) (la / 10));
        lo %= 20;
        la %= 10;
        char c = (char) ('0' + (int) (lo / 2)), d = (char) ('0' + (int) la);
        lo %= 2;
        la %= 1;
        char e = (char) ('a' + (int) (lo * 12)), f = (char) ('a' + (int) (la * 24));
        return "" + a + b + c + d + e + f;
    }

    /** Centre of a 4- or 6-character grid square, or null if it isn't one. */
    static double[] gridToLatLon(String g) {
        if (g == null) return null;
        g = g.trim();
        if (!(g.length() == 4 || g.length() == 6)) return null;
        String u = g.toUpperCase(Locale.US);
        char a = u.charAt(0), b = u.charAt(1), c = u.charAt(2), d = u.charAt(3);
        if (a < 'A' || a > 'R' || b < 'A' || b > 'R' || !Character.isDigit(c) || !Character.isDigit(d)) return null;
        double lon = (a - 'A') * 20 - 180 + (c - '0') * 2;
        double lat = (b - 'A') * 10 - 90 + (d - '0');
        if (g.length() == 6) {
            char e = u.charAt(4), f = u.charAt(5);
            if (e < 'A' || e > 'X' || f < 'A' || f > 'X') return null;
            lon += (e - 'A') / 12.0 + 1 / 24.0;
            lat += (f - 'A') / 24.0 + 1 / 48.0;
        } else {
            lon += 1;
            lat += 0.5;
        }
        return new double[]{lat, lon};
    }

    /** "33.1234, -117.1234" or "33.1234 -117.1234". */
    static double[] parseLatLon(String s) {
        if (s == null) return null;
        String[] p = s.trim().split("[,\\s]+");
        if (p.length != 2) return null;
        try {
            double lat = Double.parseDouble(p[0]), lon = Double.parseDouble(p[1]);
            if (lat < -90 || lat > 90 || lon < -180 || lon > 180) return null;
            return new double[]{lat, lon};
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
