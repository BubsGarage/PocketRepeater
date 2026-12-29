package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;

public class TerrainTest {
    @Test
    public void coloursAreHeights() {
        assertEquals(0, Terrain.metres(0xFF800000), 1e-6);
        assertEquals(1000.5, Terrain.metres(0xFF000000 | (int) ((1000.5 + 32768) * 256)), 1e-3);
        assertEquals(-20, Terrain.metres(0xFF000000 | (int) ((-20 + 32768) * 256)), 1e-3);
    }

    @Test
    public void heightsBetweenPointsAndAcrossTiles() {
        // ground that rises 1 m per pixel going east, everywhere
        Terrain t = new Terrain((z, x, y) -> {
            int[] p = new int[65536];
            for (int i = 0; i < p.length; i++) p[i] = 0xFF000000 | ((x - 700) * 256 + i % 256 + 32768) << 8;
            return p;
        });
        double[] edge = MapMath.latLon(715 * 256, 1649 * 256 + 100, 12);          // right on a tile border
        assertEquals(15 * 256 - 0.5, t.height(edge[0], edge[1]), 0.01);
        double[] in = MapMath.latLon(715 * 256 + 40.75, 1649 * 256 + 100, 12);
        assertEquals(15 * 256 + 40.25, t.height(in[0], in[1]), 0.01);
        assertTrue(Double.isNaN(new Terrain((z, x, y) -> null).height(33, -117)));
    }

    @Test
    public void theSeaIsAtSeaLevelButDeathValleyIsNot() {
        assertEquals(0, Terrain.surface(-900, 32.9, -117.6), 0);
        assertEquals(-70, Terrain.surface(-70, 33.3, -115.8), 0);
        assertEquals(-85, Terrain.surface(-85, 36.23, -116.77), 0);
        assertEquals(12, Terrain.surface(12, 32.9, -117.3), 0);
    }

    @Test
    public void falseSpikesGoAndHillsStay() {
        double step = 30;
        double[] h = new double[200];
        Arrays.fill(h, 3);
        h[100] = 310;                       // a "tower" on a flat harbour
        h[101] = 280;
        Terrain.despike(h, step);
        assertEquals(3, h[100], 0.01);
        assertEquals(3, h[101], 0.01);

        double[] ridge = new double[200];   // a sharp ridge with real slopes
        for (int i = 0; i < 200; i++) ridge[i] = Math.max(0, 300 - Math.abs(i - 100) * 12);
        double[] was = ridge.clone();
        Terrain.despike(ridge, step);
        assertArrayEquals(was, ridge, 0.01);

        double[] knob = new double[200];    // a small round hill, 600 m across
        for (int i = 0; i < 200; i++) knob[i] = Math.max(0, 40 * Math.cos(Math.min(Math.PI / 2, Math.abs(i - 100) * Math.PI / 20)));
        Terrain.despike(knob, step);
        assertTrue("" + knob[100], knob[100] > 30);
    }

    @Test
    public void tilesAlongAPath() {
        java.util.Set<Long> s = Terrain.along(33.143, -117.166, 33.32, -116.88);
        assertTrue(s.size() >= 4 && s.size() <= 12);
        for (double[] p : new double[][]{{33.143, -117.166}, {33.32, -116.88}}) {
            double[] w = MapMath.world(p[0], p[1], 12);
            assertTrue(s.contains(MapMath.tileId(12, (int) (w[0] / 256), (int) (w[1] / 256))));
        }
    }
}
