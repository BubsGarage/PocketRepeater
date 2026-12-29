package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class PinsTest {
    private static Pins.Pin pin(double lat, double lon) {
        Repeater r = new Repeater();
        r.lat = lat;
        r.lon = lon;
        r.outHz = 146_730_000;
        return new Pins.Pin(r);
    }

    @Test
    public void crowdedPinsGroupAndSpreadOut() {
        List<Pins.Pin> l = new ArrayList<>();
        l.add(pin(33.10, -117.10));
        l.add(pin(33.12, -117.12));
        l.add(pin(34.50, -118.50));
        List<Pins.Group> far = Pins.group(l, 8, 22);
        assertEquals(2, far.size());
        assertEquals(2, far.get(0).pins.size());
        assertFalse(far.get(0).sameSpot());
        assertEquals(3, Pins.group(l, 14, 22).size());
    }

    @Test
    public void oneSiteNeverSplits() {
        List<Pins.Pin> l = new ArrayList<>();
        for (int i = 0; i < 118; i++) l.add(pin(33.735443, -118.109104));
        List<Pins.Group> g = Pins.group(l, 17, 22);
        assertEquals(1, g.size());
        assertTrue(g.get(0).sameSpot());
    }

    @Test
    public void everyPinLandsOnce() {
        Random r = new Random(6);
        List<Pins.Pin> l = new ArrayList<>();
        for (int i = 0; i < 25_000; i++) l.add(pin(25 + r.nextDouble() * 24, -124 + r.nextDouble() * 57));
        long t = System.nanoTime();
        for (double z : new double[]{3, 6.5, 10}) {
            int n = 0;
            List<Pins.Group> gs = Pins.group(l, z, 22);
            for (Pins.Group g : gs) n += g.pins.size();
            assertEquals(25_000, n);
        }
        assertTrue("quick enough to pinch", System.nanoTime() - t < 3_000_000_000L);
    }
}
