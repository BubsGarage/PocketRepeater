package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;

/** Coverage on made-up ground whose answers can be worked out, and against the line of sight page's own math. */
public class CoverageTest {
    private static final double LAT = 33.1, LON = -117;

    private interface Land {
        double at(double lat, double lon);
    }

    /** A terrain tile picture, the way the real ones store heights. */
    private static int[] tile(int z, int x, int y, Land land) {
        int[] px = new int[65536];
        for (int j = 0; j < 256; j++) for (int i = 0; i < 256; i++) {
            double[] ll = MapMath.latLon(x * 256 + i + 0.5, y * 256 + j + 0.5, z);
            long v = Math.round((land.at(ll[0], ll[1]) + 32768) * 256);
            px[j * 256 + i] = 0xff000000 | (int) v;
        }
        return px;
    }

    private static HeightGrid grid(double km, int z, Land land) {
        HeightGrid g = new HeightGrid(LAT, LON, km);
        for (long id : g.tiles(z, 100_000)) {
            int[] t = MapMath.tileOf(id);
            g.paint(t[0], t[1], t[2], tile(t[0], t[1], t[2], land));
        }
        return g;
    }

    private static Coverage.Result work(HeightGrid g, double km, double rpt, double you, double mhz) throws Exception {
        return Coverage.work(g, LAT, LON, km, rpt, you, mhz * 1e6, 4, new AtomicBoolean(), s -> { });
    }

    @Test
    public void destinationIsTheReverseOfDistanceAndBearing() {
        for (double b = 0; b < 360; b += 37) {
            double[] p = Geo.dest(LAT, LON, b, 60);
            assertEquals(60, Geo.km(LAT, LON, p[0], p[1]), 1e-6);
            assertEquals(b, Geo.bearing(LAT, LON, p[0], p[1]), 1e-6);
        }
    }

    @Test
    public void theGridStaysSmallAndDownloadsStayFew() {
        for (double lat : new double[]{0, 33, 48, 65}) for (double km : new double[]{16, 40, 80, 121, 161}) {
            HeightGrid g = new HeightGrid(lat, -110, km);
            assertTrue(lat + " " + km + ": " + g.w + "x" + g.h, g.w <= HeightGrid.MAX_SIDE + 4 && g.h <= HeightGrid.MAX_SIDE + 4);
            assertTrue(g.tiles(g.downloadZoom(), 999).size() <= HeightGrid.MAX_DOWNLOAD);
        }
        HeightGrid fifty = new HeightGrid(33.1, -117, 80.5);
        assertEquals("50 miles downloads the coarser terrain", 10, fifty.downloadZoom());
        assertEquals("10 miles gets full detail", 12, new HeightGrid(33.1, -117, 16.1).downloadZoom());
    }

    @Test
    public void heightsComeBackOut() {
        Land hill = (la, lo) -> 900 + 2000 * (la - LAT) - 1500 * (lo - LON);
        for (int z = 10; z <= 12; z++) {
            HeightGrid g = grid(40, z, hill);
            for (double b = 5; b < 360; b += 50) {
                double[] p = Geo.dest(LAT, LON, b, 30);
                // tile edges are clamped on coarse tiles, and fine ones keep their highest point: a few metres either way here
                assertEquals("zoom " + z, hill.at(p[0], p[1]), g.height(p[0], p[1]), 3);
            }
        }
        Land sea = (la, lo) -> -500;
        assertEquals("the sea's surface counts, not its floor", 0, grid(16, 12, sea).height(LAT, LON), 1e-9);
    }

    @Test
    public void savedDetailWinsAndThinRidgesStay() {
        HeightGrid g = grid(80, 10, (la, lo) -> 100);
        int[] t = MapMath.tileOf(MapMath.tileId(12, (int) (MapMath.world(LAT, LON, 12)[0] / 256), (int) (MapMath.world(LAT, LON, 12)[1] / 256)));
        int[] px = tile(12, t[1], t[2], (la, lo) -> 200);
        px[100 * 256 + 101] = 0xff000000 | (int) ((500 + 32768) * 256L);      // one tall point
        g.paint(12, t[1], t[2], px);
        double[] at = MapMath.latLon(t[1] * 256 + 101, t[2] * 256 + 101, 12);
        double max = 0;
        for (double d = -0.001; d <= 0.001; d += 0.0001) for (double e = -0.001; e <= 0.001; e += 0.0001) {
            double h = g.height(at[0] + d, at[1] + e);
            if (!Double.isNaN(h)) max = Math.max(max, h);
        }
        assertTrue("" + max, max > 450);
    }

    /** Offline, a coarser tile can stand in for one missing tile without touching its neighbours. */
    @Test
    public void aCoarserTileFillsOnlyTheGap() {
        HeightGrid g = new HeightGrid(LAT, LON, 40);
        assertEquals(11, g.downloadZoom());
        double[] mid = MapMath.world(LAT, LON, 11);
        int[] gap = {11, (int) (mid[0] / 256) - 1, (int) (mid[1] / 256)};
        for (long id : g.tiles(11, 1000)) {
            int[] t = MapMath.tileOf(id);
            if (t[1] != gap[1] || t[2] != gap[2]) g.paint(t[0], t[1], t[2], tile(t[0], t[1], t[2], (la, lo) -> 100));
        }
        double[] in = MapMath.latLon(gap[1] * 256 + 200, gap[2] * 256 + 128, 11), next = MapMath.latLon(gap[1] * 256 + 300, gap[2] * 256 + 128, 11);
        assertTrue(Double.isNaN(g.height(in[0], in[1])));
        g.paint(10, gap[1] >> 1, gap[2] >> 1, tile(10, gap[1] >> 1, gap[2] >> 1, (la, lo) -> 700), 11, gap[1], gap[2]);
        assertEquals(700, g.height(in[0], in[1]), 0.5);
        assertEquals(100, g.height(next[0], next[1]), 0.5);
    }

    @Test
    public void flatGroundEndsAtTheHorizon() throws Exception {
        // 100 m and 2 m up: the radio horizon is 4.12 * (sqrt(100) + sqrt(2)) = 47 km
        Coverage.Result r = work(grid(80, 10, (la, lo) -> 0), 80, 100, 2, 446);
        for (double b = 0; b < 360; b += 30) {
            assertNotEquals(Coverage.NO, r.toward(b, 40_000));
            assertNotEquals(Coverage.NO, r.toward(b, 47_000));
            assertEquals(Coverage.NO, r.toward(b, 78_000));
        }
        assertEquals(0, r.missing, 0);
        assertEquals(-1, r.at(LAT + 1, LON));
    }

    /** One sharp edge: Bullington's edge is that edge, so the loss is the textbook one. */
    @Test
    public void oneEdgeGivesTheTextbookLoss() {
        int j = 200;
        double step = 100, wave = Sight.LIGHT / 446e6;
        double[] inv = new double[j + 1];
        for (int i = 1; i <= j; i++) inv[i] = 1 / (i * step);
        for (double over : new double[]{-30, 5, 10, 60}) {
            double[] h = new double[j + 1];
            h[100] = 100 + over;
            double v = over * Math.sqrt(2 / wave * 2 / 10_000);
            byte want = v <= -0.6 * Math.sqrt(2) ? Coverage.LIKELY : Sight.knifeEdge(v) <= 12 ? Coverage.MAYBE : Coverage.NO;
            assertEquals("" + over, want, Coverage.spot(h, inv, j, step, 0, 100, 100, wave));
        }
    }

    @Test
    public void aRidgeCastsAShadow() throws Exception {
        // a long 600 m wall 20 km north of a repeater that's 60 m up
        double wall = LAT + 20 / 111.19;
        Coverage.Result r = work(grid(50, 11, (la, lo) -> Math.max(0, 600 - Math.abs(la - wall) * 111.19 * 300)), 50, 60, 1.5, 146);
        assertNotEquals("before it", Coverage.NO, r.toward(0, 12_000));
        assertEquals("behind it", Coverage.NO, r.toward(0, 30_000));
        assertNotEquals("the other way", Coverage.NO, r.toward(180, 30_000));
        assertNotEquals("on top of it", Coverage.NO, r.toward(0, 20_000));
    }

    @Test
    public void higherAntennasAndLowerFrequenciesReachFurther() throws Exception {
        Land hills = (la, lo) -> 120 * (1 + Math.sin(la * 160)) * (1 + Math.cos(lo * 130)) / 2;
        HeightGrid g = grid(40, 11, hills);
        double low = area(work(g, 40, 10, 1.5, 146)), high = area(work(g, 40, 100, 1.5, 146)), car = area(work(g, 40, 10, 6, 146));
        assertTrue(high > low);
        assertTrue(car > low);
        assertTrue("2 m bends over hills better than 70 cm", low > area(work(g, 40, 10, 1.5, 446)));
    }

    private static double area(Coverage.Result r) {
        return r.likely + r.maybe;
    }

    /** The shading and the line of sight page must give the same answer for the same ground. */
    @Test
    public void agreesWithLineOfSight() throws Exception {
        Land hills = (la, lo) -> 250 + 250 * Math.sin(la * 90) * Math.cos(lo * 70) + 60 * Math.sin(la * 300 + lo * 210);
        HeightGrid g = grid(40, 12, hills);
        Coverage.Result r = work(g, 40, 30, 1.5, 146);
        Random rnd = new Random(7);
        int same = 0, far = 0, stricter = 0, n = 0;
        for (int i = 0; i < 600; i++) {
            int ray = rnd.nextInt(r.rays), s = 5 + rnd.nextInt(r.spots - 5);
            double b = 360.0 * ray / r.rays, d = (s + 1) * r.stepM;
            double[] p = Geo.dest(LAT, LON, b, d / 1000);
            Sight.Result x = Sight.check(g::height, p[0], p[1], 1.5, LAT, LON, 30, 146e6);
            int want = x.verdict == Sight.CLEAR ? Coverage.LIKELY : x.verdict == Sight.BORDERLINE || x.lossDb <= Coverage.SMALL_LOSS_DB ? Coverage.MAYBE : Coverage.NO;
            int got = r.toward(b, d);
            if (want == got) same++;
            if (Math.abs(want - got) > 1) far++;
        }
        assertTrue(same + " of " + n, same >= n * 0.96);
        assertTrue("stricter " + stricter, stricter < 60);
        assertTrue("never a flat contradiction: " + far, far <= 1);
    }

    @Test
    public void missingTerrainIsNotShaded() throws Exception {
        HeightGrid g = new HeightGrid(LAT, LON, 40);
        for (long id : g.tiles(11, 1000)) {
            int[] t = MapMath.tileOf(id);
            double[] mid = MapMath.latLon(t[1] * 256 + 128, t[2] * 256 + 128, 11);
            if (mid[1] < LON + 0.2) g.paint(t[0], t[1], t[2], tile(t[0], t[1], t[2], (la, lo) -> 0));
        }
        Coverage.Result r = work(g, 40, 100, 2, 146);
        assertEquals(Coverage.NO_DATA, r.toward(90, 38_000));
        assertNotEquals(Coverage.NO_DATA, r.toward(270, 38_000));
        assertTrue("" + r.missing, r.missing > 0.02 && r.missing < 0.5);
        try {
            work(new HeightGrid(LAT, LON, 40), 40, 10, 2, 146);
            fail();
        } catch (java.io.IOException e) {
            assertTrue(e.getMessage().contains("no ground heights"));
        }
    }

    @Test
    public void cancelStopsIt() throws Exception {
        HeightGrid g = grid(80, 10, (la, lo) -> 0);
        AtomicBoolean c = new AtomicBoolean();
        assertNull(Coverage.work(g, LAT, LON, 80, 10, 2, 146e6, 4, c, s -> c.set(true)));
    }

    @Test
    public void speed() throws Exception {
        HeightGrid g = grid(80.5, 10, (la, lo) -> 200 * Math.sin(la * 90) * Math.cos(lo * 70));
        long t = System.nanoTime();
        Coverage.Result r = Coverage.work(g, LAT, LON, 80.5, 15, 1.5, 146e6, 1, new AtomicBoolean(), s -> { });
        long ms = (System.nanoTime() - t) / 1_000_000;
        System.out.println("50 mi on one core: " + ms + " ms, " + r.rays + " rays x " + r.spots + ", grid " + g.w + "x" + g.h);
        assertTrue(ms + " ms", ms < 10_000);
        int[] px = Coverage.picture(r, g, 720, 1, 2, 3);
        assertEquals("the middle", 1, px[360 * 720 + 360]);
        assertEquals("the corner is outside the circle", 0, px[0]);
    }
}
