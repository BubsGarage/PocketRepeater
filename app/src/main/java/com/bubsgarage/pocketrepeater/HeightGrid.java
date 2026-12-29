package com.bubsgarage.pocketrepeater;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Ground heights for a whole circle, in one block of memory: at most about 14 MB, whatever the radius. Terrain tiles of
 * any zoom are painted into it, coarse ones first, so saved full-detail terrain always wins. Pure Java.
 */
final class HeightGrid {
    /** Heights are kept in steps of a quarter metre. */
    private static final float STEP = 4;
    private static final short NONE = Short.MIN_VALUE;
    static final int MAX_SIDE = 2600, MAX_DOWNLOAD = 50, MIN_ZOOM = 8;

    final int zoom;                 // of the grid's points
    final int x0, y0, w, h;         // in world pixels at that zoom
    final double south, west, north, east;
    private final short[] v;

    HeightGrid(double lat, double lon, double km) {
        double dLat = km / 111.19 * 1.01, dLon = dLat / Math.max(0.1, Math.cos(Math.toRadians(Math.min(85, Math.abs(lat) + dLat))));
        south = lat - dLat;
        north = lat + dLat;
        west = lon - dLon;
        east = lon + dLon;
        int z = Terrain.ZOOM;
        while (z > MIN_ZOOM && Math.max(side(z, true), side(z, false)) > MAX_SIDE) z--;
        zoom = z;
        double[] a = MapMath.world(north, west, z), b = MapMath.world(south, east, z);
        x0 = (int) Math.floor(a[0]) - 1;
        y0 = (int) Math.floor(a[1]) - 1;
        w = (int) Math.ceil(b[0]) + 2 - x0;
        h = (int) Math.ceil(b[1]) + 2 - y0;
        v = new short[w * h];
        Arrays.fill(v, NONE);
    }

    private double side(int z, boolean wide) {
        double[] a = MapMath.world(north, west, z), b = MapMath.world(south, east, z);
        return wide ? b[0] - a[0] : b[1] - a[1];
    }

    /** The zoom to download at: full detail for a small circle, coarser for a big one, so it's never more than about 50 tiles. */
    int downloadZoom() {
        for (int z = Terrain.ZOOM; z > MIN_ZOOM; z--) if (tiles(z, MAX_DOWNLOAD + 1).size() <= MAX_DOWNLOAD) return z;
        return MIN_ZOOM;
    }

    Set<Long> tiles(int z, int max) {
        Set<Long> out = new LinkedHashSet<>();
        MapMath.addBox(out, z, south, west, north, east, max);
        return out;
    }

    /** The tiles at a finer zoom inside tile (z, x, y) that the circle's box needs. */
    List<int[]> inside(int z, int x, int y, int finer) {
        List<int[]> out = new ArrayList<>();
        int k = 1 << (finer - z);
        double[] a = MapMath.world(north, west, finer), b = MapMath.world(south, east, finer);
        int tx0 = (int) Math.floor(a[0] / 256), tx1 = (int) Math.floor(b[0] / 256);
        int ty0 = (int) Math.floor(a[1] / 256), ty1 = (int) Math.floor(b[1] / 256);
        for (int j = Math.max(ty0, y * k); j <= Math.min(ty1, (y + 1) * k - 1); j++) {
            for (int i = Math.max(tx0, x * k); i <= Math.min(tx1, (x + 1) * k - 1); i++) out.add(new int[]{finer, i, j});
        }
        return out;
    }

    /**
     * Paints one 256 x 256 terrain tile in. A finer tile gives each point the highest ground in it, so thin ridges don't
     * vanish; a coarser one is smoothed between its points. Tiles don't overlap at one zoom, so several threads may paint.
     */
    void paint(int z, int x, int y, int[] argb) {
        paint(z, x, y, argb, z, x, y);
    }

    /** The same, but only the part inside another (finer) tile. */
    void paint(int z, int x, int y, int[] argb, int cz, int cx, int cy) {
        double s = Math.pow(2, zoom - z) * 256;             // the tile's size in this grid
        double cs = Math.pow(2, zoom - cz) * 256;
        int px0 = (int) Math.max(x0, Math.ceil(cx * cs)), px1 = (int) Math.min(x0 + w - 1, Math.ceil((cx + 1) * cs) - 1);
        int py0 = (int) Math.max(y0, Math.ceil(cy * cs)), py1 = (int) Math.min(y0 + h - 1, Math.ceil((cy + 1) * cs) - 1);
        int fine = z >= zoom ? 1 << (z - zoom) : 0;
        for (int py = py0; py <= py1; py++) {
            for (int px = px0; px <= px1; px++) {
                float m;
                if (fine > 0) {
                    int sx = (int) ((px - x * s) * fine), sy = (int) ((py - y * s) * fine);
                    m = -99999;
                    for (int j = 0; j < fine; j++) for (int i = 0; i < fine; i++) m = Math.max(m, Terrain.metres(argb[(sy + j) * 256 + sx + i]));
                } else {
                    double fx = Math.max(0, Math.min(255, (px + 0.5 - x * s) / s * 256 - 0.5));
                    double fy = Math.max(0, Math.min(255, (py + 0.5 - y * s) / s * 256 - 0.5));
                    int ix = (int) Math.min(254, fx), iy = (int) Math.min(254, fy);
                    double tx = fx - ix, ty = fy - iy;
                    int at = iy * 256 + ix;
                    m = (float) ((Terrain.metres(argb[at]) * (1 - tx) + Terrain.metres(argb[at + 1]) * tx) * (1 - ty)
                            + (Terrain.metres(argb[at + 256]) * (1 - tx) + Terrain.metres(argb[at + 257]) * tx) * ty);
                }
                v[(py - y0) * w + px - x0] = (short) Math.max(NONE + 1, Math.min(Short.MAX_VALUE, Math.round(m * STEP)));
            }
        }
    }

    /** Ground height at a world pixel position at this grid's zoom, NaN if there's no terrain there. */
    double at(double wx, double wy, double lat, double lon) {
        double px = wx - 0.5 - x0, py = wy - 0.5 - y0;
        int x = (int) Math.floor(px), y = (int) Math.floor(py);
        if (x < 0 || y < 0 || x + 1 >= w || y + 1 >= h) return Double.NaN;
        int i = y * w + x;
        short a = v[i], b = v[i + 1], c = v[i + w], d = v[i + w + 1];
        if (a == NONE || b == NONE || c == NONE || d == NONE) return Double.NaN;
        double fx = px - x, fy = py - y;
        return Terrain.surface(((a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy) / STEP, lat, lon);
    }

    double height(double lat, double lon) {
        double[] p = MapMath.world(lat, lon, zoom);
        return at(p[0], p[1], lat, lon);
    }

    /** Metres between points. */
    double spacing() {
        return MapMath.metersPerPixel((south + north) / 2, zoom);
    }
}
