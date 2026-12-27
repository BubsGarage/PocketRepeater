package com.bubsgarage.pocketrepeater;

/**
 * Web Mercator, the projection OpenStreetMap tiles use. The radar plots repeaters with the same maths as the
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
}
