package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class StandardChannelsTest {
    @Test
    public void frsGmrsChannels() {
        List<StandardChannels.Ch> s = StandardChannels.simplex();
        assertEquals(22, s.size());
        assertEquals("FRS 1", s.get(0).name);
        assertEquals(462_562_500L, s.get(0).rxHz);
        assertEquals(462_712_500L, s.get(6).rxHz);
        assertEquals(467_562_500L, s.get(7).rxHz);       // FRS 8
        assertFalse(s.get(7).wide);
        assertEquals("L", s.get(13).power);               // FRS 14
        assertEquals(467_712_500L, s.get(13).rxHz);
        assertEquals(462_550_000L, s.get(14).rxHz);      // FRS 15
        assertEquals("FRS 22", s.get(21).name);
        assertEquals(462_725_000L, s.get(21).rxHz);
        for (StandardChannels.Ch c : s) assertEquals(c.rxHz, c.txHz);

        List<StandardChannels.Ch> r = StandardChannels.repeaters();
        assertEquals(8, r.size());
        assertEquals("GMRS 15R", r.get(0).name);
        assertEquals(467_550_000L, r.get(0).txHz);
        assertEquals(467_725_000L, r.get(7).txHz);

        Channel ch = new Channel();
        ch.programPlain(s.get(7).name, s.get(7).rxHz, s.get(7).txHz, s.get(7).wide, s.get(7).power);
        assertEquals("FRS 8", ch.name());
        assertFalse(ch.maxPower);
        assertFalse(ch.isEmpty());
    }
}
