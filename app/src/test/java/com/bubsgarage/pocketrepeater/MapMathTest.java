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
}
