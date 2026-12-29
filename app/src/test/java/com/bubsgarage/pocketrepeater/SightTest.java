package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import org.junit.Test;

/** Line of sight on paths whose answers can be worked out by hand. */
public class SightTest {
    private static final double LAT = 33, LON = -117, KM_PER_DEG = 111.19508;

    /** Straight north, ground given by the distance from the start in km. */
    private static Sight.Result north(double km, double you, double rpt, double mhz, java.util.function.DoubleUnaryOperator ground) {
        return Sight.check((la, lo) -> ground.applyAsDouble((la - LAT) * KM_PER_DEG), LAT, LON, you, LAT + km / KM_PER_DEG, LON, rpt, mhz * 1e6);
    }

    @Test
    public void textbookNumbers() {
        // the 4/3 earth bulges 36.8 m halfway along 50 km (d^2 / 8kR)
        assertEquals(36.79, Sight.bulge(25_000, 25_000), 0.01);
        // first Fresnel zone halfway along 10 km: 17.32 * sqrt(d / 4f), km and GHz
        assertEquals(17.32 * Math.sqrt(10 / (4 * 0.146)), Sight.fresnel(5000, 5000, 146e6), 0.1);
        assertEquals(17.32 * Math.sqrt(10 / (4 * 0.446)), Sight.fresnel(5000, 5000, 446e6), 0.1);
        // a hill exactly touching the path costs 6 dB, and one well below it nothing
        assertEquals(6.0, Sight.knifeEdge(0), 0.05);
        assertEquals(0, Sight.knifeEdge(-1), 1e-9);
        // P.526's curve at v = 2.4 is close to 20.5 dB
        assertEquals(20.6, Sight.knifeEdge(2.4), 0.3);
    }

    @Test
    public void theHorizonOnFlatGround() {
        // two 30 m masts see each other to 4.12 * (sqrt(30) + sqrt(30)) = 45.1 km
        assertNotEquals(Sight.BLOCKED, north(44, 30, 30, 146, x -> 0).verdict);
        Sight.Result r = north(46.5, 30, 30, 146, x -> 0);
        assertEquals(Sight.BLOCKED, r.verdict);
        assertEquals("the worst spot is the middle", 23.25, r.dist[r.worst] / 1000, 0.5);
        // without the earth's curve these would all be clear
        assertEquals(30 - Sight.bulge(23_250, 23_250), r.clearance, 0.2);
    }

    @Test
    public void mountaintopToTown() {
        // a handheld in town, 35 km from a 1,600 m mountain that starts rising at 25 km: the usual good case
        Sight.Result r = north(35, 1.5, 15, 146, x -> x < 25 ? 150 : 150 + (x - 25) * 145);
        assertEquals(Sight.CLEAR, r.verdict);
        assertEquals(35, r.km, 0.05);
        assertEquals(1600, r.rptGround, 1);
    }

    @Test
    public void aRidgeInTheWay() {
        // 20 km between 10 m antennas on level ground, with a 100 m ridge 2 km wide in the middle
        Sight.Result r = north(20, 10, 10, 146, x -> Math.max(0, 100 - Math.abs(x - 10) * 100));
        assertEquals(Sight.BLOCKED, r.verdict);
        assertEquals(10, r.dist[r.worst] / 1000, 0.05);
        // 10 m of line, minus 100 m of ridge, minus 5.9 m of earth
        assertEquals(10 - 100 - 5.89, r.clearance, 1.6);
        double v = -r.clearance * Math.sqrt(2) / Sight.fresnel(10_000, 10_000, 146e6);
        assertEquals(Sight.knifeEdge(v), r.lossDb, 0.1);
    }

    @Test
    public void frequencyDecidesAGrazingPath() {
        // 60 m of room halfway along 20 km. 2 m needs 61 m (60 % of 101), 70 cm only 35 m
        java.util.function.DoubleUnaryOperator hill = x -> Math.abs(x - 10) < 1.5 ? 34 : 0;
        Sight.Result vhf = north(20, 100, 100, 146, hill), uhf = north(20, 100, 100, 446, hill);
        assertEquals(60.1, vhf.clearance, 0.3);
        assertEquals(Sight.BORDERLINE, vhf.verdict);
        assertEquals(Sight.CLEAR, uhf.verdict);
    }

    @Test
    public void antennaHeightMatters() {
        java.util.function.DoubleUnaryOperator hill = x -> Math.max(0, 40 - Math.abs(x - 3) * 40);
        assertEquals(Sight.BLOCKED, north(12, 1.5, 15, 446, hill).verdict);
        assertNotEquals(Sight.BLOCKED, north(12, 60, 30, 446, hill).verdict);
    }

    @Test
    public void aBumpBesideYouIsNotAWall() {
        // 2 m of ground 60 m away is inside the height data's own error; 40 m of it is a real hillside
        assertNotEquals(Sight.BLOCKED, north(10, 1.5, 300, 146, x -> x > 0.03 && x < 0.09 ? 4.5 : 0).verdict);
        assertEquals(Sight.BLOCKED, north(10, 1.5, 30, 146, x -> x > 0.05 && x < 0.9 ? 40 : 0).verdict);
    }

    @Test
    public void missingGroundIsNotAnAnswer() {
        assertEquals(Sight.NO_DATA, north(10, 2, 15, 146, x -> x > 5 ? Double.NaN : 0).verdict);
    }
}
