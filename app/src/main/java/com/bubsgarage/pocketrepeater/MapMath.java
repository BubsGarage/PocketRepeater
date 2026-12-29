package com.bubsgarage.pocketrepeater;

import java.util.List;
import java.util.Set;

/**
 * Web Mercator, the projection map tiles use. The radar plots repeaters with the same maths as the
 * tiles under them, so a blip sits on its town whether the map is showing or not.
 */
final class MapMath {
    private MapMath() {
    }

    static final double TILE = 256;
    private static final double MAX_LAT = 85.05112878;
    private static final double EQUATOR_MPP = 156543.03392804097;   // metres per pixel at zoom 0 on the equator

    /** World pixel position (x, y) of a point at a zoom level (fractional zoom allowed). */
    static double[] world(double lat, double lon, double zoom) {
        double n = TILE * Math.pow(2, zoom);
        double la = Math.max(-MAX_LAT, Math.min(MAX_LAT, lat));
        double s = Math.sin(Math.toRadians(la));
        double x = (lon + 180.0) / 360.0 * n;
        double y = (0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI)) * n;
        return new double[]{x, y};
    }

    static double metersPerPixel(double lat, double zoom) {
        return EQUATOR_MPP * Math.cos(Math.toRadians(lat)) / Math.pow(2, zoom);
    }

    /** The fractional zoom at which rangeKm spans radiusPx pixels around lat. */
    static double zoomFor(double lat, double rangeKm, double radiusPx) {
        double mpp = rangeKm * 1000.0 / radiusPx;
        return Math.log(EQUATOR_MPP * Math.cos(Math.toRadians(lat)) / mpp) / Math.log(2);
    }

    /** The whole-number zoom to fetch tiles at for a fractional zoom (tiles are then drawn up to 2x larger). */
    static int tileZoom(double zoom) {
        return (int) Math.max(2, Math.min(16, Math.floor(zoom)));
    }

    /** Tile numbers wrap east-west; north-south outside the world there is no tile (-1). */
    static int wrapX(int x, int z) {
        int n = 1 << z;
        return ((x % n) + n) % n;
    }

    static boolean validY(int y, int z) {
        return y >= 0 && y < (1 << z);
    }

    /** The {lat, lon} at a world pixel position: the reverse of world(). */
    static double[] latLon(double x, double y, double zoom) {
        double n = TILE * Math.pow(2, zoom);
        double lon = x / n * 360 - 180;
        double lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y / n))));
        return new double[]{lat, lon};
    }

    /** One tile as a single number, for sets of tiles. */
    static long tileId(int z, int x, int y) {
        return ((long) z << 48) | ((long) x << 24) | y;
    }

    static int[] tileOf(long id) {
        return new int[]{(int) (id >>> 48), (int) (id >>> 24) & 0xffffff, (int) id & 0xffffff};
    }

    /** Adds every tile at zoom z that touches the box. Returns false (adding no more) once the set passes max. */
    static boolean addBox(Set<Long> out, int z, double south, double west, double north, double east, int max) {
        int n = (1 << z) - 1;
        double[] a = world(north, west, z), b = world(south, east, z);
        int x0 = clamp((int) Math.floor(a[0] / TILE), n), x1 = clamp((int) Math.floor(b[0] / TILE), n);
        int y0 = clamp((int) Math.floor(a[1] / TILE), n), y1 = clamp((int) Math.floor(b[1] / TILE), n);
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                out.add(tileId(z, x, y));
                if (out.size() > max) return false;
            }
        }
        return true;
    }

    /** Adds every tile at zoom z within km of a route ({lat, lon} points no further apart than km). */
    static boolean addRoute(Set<Long> out, int z, List<double[]> pts, double km, int max) {
        for (double[] p : pts) {
            double dLat = km / 111.2, dLon = dLat / Math.max(0.1, Math.cos(Math.toRadians(p[0])));
            if (!addBox(out, z, p[0] - dLat, p[1] - dLon, p[0] + dLat, p[1] + dLon, max)) return false;
        }
        return true;
    }

    private static int clamp(int v, int max) {
        return Math.max(0, Math.min(max, v));
    }
}
