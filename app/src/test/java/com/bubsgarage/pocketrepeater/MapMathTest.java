package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import org.junit.Test;

public class MapMathTest {
    @Test
    public void projection() {
        double[] o = MapMath.world(0, 0, 0);
        assertEquals(128, o[0], 1e-9);
        assertEquals(128, o[1], 1e-9);
        // San Marcos, CA at zoom 10 is in tile 178/411 (the OSM wiki formula, checked separately)
        double[] p = MapMath.world(33.143, -117.166, 10);
        assertEquals(178, (int) Math.floor(p[0] / 256));
        assertEquals(411, (int) Math.floor(p[1] / 256));
        // north is up: a point further north has a smaller y
        assertTrue(MapMath.world(34, -117, 8)[1] < MapMath.world(33, -117, 8)[1]);
    }

    @Test
    public void zoomMatchesRange() {
        // 25 miles across a 400-pixel radius, then back: the radius really covers that distance
        double km = 25 * Geo.KM_PER_MI;
        double z = MapMath.zoomFor(33.143, km, 400);
        assertEquals(km * 1000, MapMath.metersPerPixel(33.143, z) * 400, 1);
        // distance on the projection agrees with the great-circle distance to a few percent at that range
        double[] a = MapMath.world(33.143, -117.166, z), b = MapMath.world(33.356, -116.865, z);   // Palomar
        double px = Math.hypot(b[0] - a[0], b[1] - a[1]);
        double kmProj = px * MapMath.metersPerPixel(33.143, z) / 1000;
        assertEquals(Geo.km(33.143, -117.166, 33.356, -116.865), kmProj, 1.0);
        assertEquals(MapMath.tileZoom(z), (int) Math.floor(z));
        assertEquals(2, MapMath.tileZoom(0.5));
        assertEquals(16, MapMath.tileZoom(19));
    }

    @Test
    public void tileNumbers() {
        assertEquals(0, MapMath.wrapX(8, 3));
        assertEquals(7, MapMath.wrapX(-1, 3));
        assertTrue(MapMath.validY(0, 3));
        assertFalse(MapMath.validY(8, 3));
        assertFalse(MapMath.validY(-1, 3));
    }

    @Test
    public void thereAndBack() {
        double[] w = MapMath.world(33.143, -117.166, 11.3);
        double[] ll = MapMath.latLon(w[0], w[1], 11.3);
        assertEquals(33.143, ll[0], 1e-9);
        assertEquals(-117.166, ll[1], 1e-9);
        assertArrayEquals(new int[]{14, 2861, 6604}, MapMath.tileOf(MapMath.tileId(14, 2861, 6604)));
    }

    @Test
    public void tilesForAnAreaAndARoute() {
        java.util.Set<Long> s = new java.util.LinkedHashSet<>();
        assertTrue(MapMath.addBox(s, 0, 32, -118, 34, -116, 100));
        assertEquals(1, s.size());
        s.clear();
        // one degree is 4096 / 360 = 11.4 tiles wide at zoom 12
        assertTrue(MapMath.addBox(s, 12, 33, -118, 33.001, -117, 100));
        assertTrue("" + s.size(), s.size() == 12 || s.size() == 13);
        assertFalse("stops at the limit", MapMath.addBox(s, 14, 32, -118, 34, -116, 500));
        assertTrue(s.size() <= 501);
        s.clear();
        java.util.List<double[]> route = new java.util.ArrayList<>();
        for (int i = 0; i <= 50; i++) route.add(new double[]{33 + i * 0.02, -117});
        assertTrue(MapMath.addRoute(s, 12, route, 5, 5000));
        double[] on = MapMath.world(33.5, -117, 12), off = MapMath.world(33.5, -116.5, 12);
        assertTrue(s.contains(MapMath.tileId(12, (int) (on[0] / 256), (int) (on[1] / 256))));
        assertFalse(s.contains(MapMath.tileId(12, (int) (off[0] / 256), (int) (off[1] / 256))));
    }

    @Test
    public void halfwayAlongAPath() {
        double[] m = Geo.between(33, -117, 34, -116, 0.5);
        assertEquals(Geo.km(33, -117, m[0], m[1]), Geo.km(m[0], m[1], 34, -116), 1e-6);
        assertEquals(Geo.km(33, -117, 34, -116), 2 * Geo.km(33, -117, m[0], m[1]), 1e-6);
    }
}
