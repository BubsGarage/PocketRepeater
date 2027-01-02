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

    private static java.util.Map<String, StandardChannels.Ch> byName(List<StandardChannels.Ch> l) {
        java.util.Map<String, StandardChannels.Ch> m = new java.util.HashMap<>();
        for (StandardChannels.Ch c : l) assertNull(c.name + " twice", m.put(c.name, c));
        return m;
    }

    /** weather.gov/nwr */
    @Test
    public void weather() {
        long[] want = {162_400_000, 162_425_000, 162_450_000, 162_475_000, 162_500_000, 162_525_000, 162_550_000};
        List<StandardChannels.Ch> l = StandardChannels.weather();
        assertEquals(7, l.size());
        for (int i = 0; i < 7; i++) assertEquals(want[i], l.get(i).rxHz);
        assertEquals("WX 162.400", l.get(0).name);
        assertEquals("WX 162.550", l.get(6).name);
    }

    /** 47 CFR 95.2763 and 95.2773 */
    @Test
    public void murs() {
        long[] want = {151_820_000, 151_880_000, 151_940_000, 154_570_000, 154_600_000};
        List<StandardChannels.Ch> l = StandardChannels.murs();
        assertEquals(5, l.size());
        for (int i = 0; i < 5; i++) {
            assertEquals(want[i], l.get(i).rxHz);
            assertEquals(want[i], l.get(i).txHz);
            assertEquals("1-3 are narrow", i > 2, l.get(i).wide);
            assertEquals("H", l.get(i).power);
            assertFalse(l.get(i).rxOnly);
        }
    }

    /** What a ship listens on, from the Coast Guard's table: navcen.uscg.gov/us-vhf-channel-information */
    @Test
    public void marine() {
        String table = "01A 156.050,05A 156.250,06 156.300,07A 156.350,08 156.400,09 156.450,10 156.500,11 156.550,12 156.600,13 156.650,"
                + "14 156.700,15 156.750,16 156.800,17 156.850,18A 156.900,19A 156.950,20 161.600,20A 157.000,21A 157.050,22A 157.100,"
                + "23A 157.150,24 161.800,25 161.850,26 161.900,27 161.950,28 162.000,63A 156.175,65A 156.275,66A 156.325,67 156.375,"
                + "68 156.425,69 156.475,71 156.575,72 156.625,73 156.675,74 156.725,77 156.875,78A 156.925,79A 156.975,80A 157.025,"
                + "81A 157.075,82A 157.125,83A 157.175,84 161.825,85 161.875,86 161.925,87 157.375,88 157.425";
        List<StandardChannels.Ch> all = new java.util.ArrayList<>(StandardChannels.marineCommon());
        assertEquals(20, all.size());
        all.addAll(StandardChannels.marineRest());
        java.util.Map<String, StandardChannels.Ch> m = byName(all);
        String[] rows = table.split(",");
        assertEquals(48, rows.length);                   // the table's 49, less 70, which is data only
        assertEquals(48, m.size());
        for (String r : rows) {
            StandardChannels.Ch c = m.get("MAR " + r.split(" ")[0]);
            assertNotNull(r, c);
            assertEquals(r, new java.math.BigDecimal(r.split(" ")[1]).movePointRight(6).longValueExact(), c.rxHz);
        }
        // transmit is on, except 15 (receive only) and the Coast Guard / government channels
        for (String n : new String[]{"15", "21A", "23A", "81A", "82A", "83A"}) assertTrue(n, m.get("MAR " + n).rxOnly);
        assertFalse(m.get("MAR 16").rxOnly);
        assertEquals(156_800_000L, m.get("MAR 16").txHz);
        assertFalse(m.get("MAR 22A").rxOnly);
        assertEquals("L", m.get("MAR 16").power);
        // duplex: the ship transmits 4.6 MHz below what it hears
        String ship = "20 157.000,24 157.200,25 157.250,26 157.300,27 157.350,28 157.400,84 157.225,85 157.275,86 157.325";
        for (String r : ship.split(",")) {
            StandardChannels.Ch c = m.get("MAR " + r.split(" ")[0]);
            assertFalse(r, c.rxOnly);
            assertEquals(r, new java.math.BigDecimal(r.split(" ")[1]).movePointRight(6).longValueExact(), c.txHz);
            assertEquals(r, 4_600_000L, c.rxHz - c.txHz);
        }
        assertEquals(157_375_000L, m.get("MAR 87").txHz);    // simplex
    }

    /** arrl.org/band-plan; 223.500 from ARRL's VHF Field Day guide */
    @Test
    public void hamCalling() {
        java.util.Map<String, StandardChannels.Ch> m = byName(StandardChannels.calling());
        assertEquals(146_520_000L, m.get("CALL 2M").rxHz);
        assertEquals(446_000_000L, m.get("CALL 70CM").rxHz);
        assertEquals(223_500_000L, m.get("CALL 220").rxHz);
        assertEquals(52_525_000L, m.get("CALL 6M").rxHz);
        assertEquals(927_500_000L, m.get("CALL 33CM").rxHz);
        for (StandardChannels.Ch c : m.values()) assertTrue(c.name, Fit.ham(c.txHz));
    }

    @Test
    public void everySetFitsAChannel() {
        for (StandardChannels.Group g : StandardChannels.all()) {
            byName(g.channels);
            boolean listen = g.title.startsWith("NOAA");
            assertTrue(g.title, g.channels.size() <= 30);
            for (StandardChannels.Ch c : g.channels) {
                assertTrue(c.name, Repeater.validName(c.name));
                if (!c.name.equals("ISS VOICE") && !g.title.startsWith("Marine")) assertEquals(c.name, listen, c.rxOnly);
                listen = c.rxOnly;
                Channel ch = new Channel();
                ch.programFull(c.name, c.rxHz, c.txHz, c.txTone, c.rxTone, c.wide, c.power, true, c.rxOnly, false);
                byte[] b = ch.encode();
                Channel back = Channel.decode(b, 0, b.length);
                assertTrue(c.name, back.sameSettings(ch));
                assertEquals(c.name, listen, back.txDisable);
                assertTrue("found again", Fit.same(back, c.rxHz, c.txHz, c.rxOnly, c.rxOnly ? 0 : c.txTone, c.rxTone));
                // and on a UV-5R Mini, which has its own record with no transmit frequency for receive only
                Channel mini = Uv5rMini.toChannel(0, Uv5rMini.fromChannel(ch, null), false);
                assertEquals(c.name, listen, mini.txDisable);
                assertEquals(c.rxHz, mini.rxHz);
                if (!c.rxOnly) {                       // a different transmit band in one channel (satellites) survives too
                    assertEquals(c.name, c.txHz, mini.txHz);
                    assertEquals(c.name, c.txTone, mini.txSub);
                    assertEquals(c.name, c.txHz, back.txHz);
                }
            }
        }
    }

    @Test
    public void alreadyThere() {
        Channel ch = new Channel();
        ch.programFull("X", 151_820_000, 151_820_000, 0, 0, false, "L", true, false, false);
        assertTrue(Fit.same(ch, 151_820_000, 151_820_000, false, 0, 0));
        assertFalse("another tone", Fit.same(ch, 151_820_000, 151_820_000, false, 10000, 0));
        ch.txDisable = true;
        assertFalse("the one there only listens", Fit.same(ch, 151_820_000, 151_820_000, false, 0, 0));
        assertTrue(Fit.same(ch, 151_820_000, 151_820_000, true, 0, 0));
        ch.programFull("RPT", 462_550_000, 467_550_000, 0, 0, true, "H", true, false, false);
        assertFalse("simplex isn't the repeater pair", Fit.same(ch, 462_550_000, 462_550_000, false, 0, 0));
    }

    /** AMSAT FM Satellite Frequency Summary, Dec 17 2026 */
    @Test
    public void satellites() {
        java.util.Map<String, StandardChannels.Ch> m = byName(StandardChannels.satellites());
        StandardChannels.Ch a = m.get("SO50 1"), c = m.get("SO50 3"), e = m.get("SO50 5");
        assertEquals(436_805_000L, a.rxHz);                 // rising: heard 10 kHz high
        assertEquals(436_795_000L, c.rxHz);                 // overhead: as listed
        assertEquals(436_785_000L, e.rxHz);                 // setting: 10 kHz low
        for (StandardChannels.Ch x : new StandardChannels.Ch[]{a, c, e}) {
            assertEquals(145_850_000L, x.txHz);
            assertEquals(6700, x.txTone);
            assertFalse(x.rxOnly);
        }
        assertEquals(7440, m.get("SO50 ARM").txTone);
        assertEquals(6700, m.get("AO123 1").txTone);
        assertEquals(435_410_000L, m.get("AO123 1").rxHz);
        assertEquals(145_990_000L, m.get("ISS 3").txHz);
        assertEquals(437_800_000L, m.get("ISS 3").rxHz);
        assertTrue(m.get("ISS VOICE").rxOnly);
        assertEquals(145_800_000L, m.get("ISS VOICE").rxHz);
        assertEquals(8850, m.get("IO86 2").txTone);
        assertEquals(0, m.get("SO131 1").txTone);
        // AO-91: 70 cm up, 2 m down; the uplink steps low to high
        assertEquals(145_960_000L, m.get("AO91 1").rxHz);
        assertEquals(435_240_000L, m.get("AO91 1").txHz);
        assertEquals(435_250_000L, m.get("AO91 3").txHz);
        assertEquals(435_260_000L, m.get("AO91 5").txHz);
        // left out: failing, unreliable, no schedule, 10 m uplink
        for (String gone : new String[]{"PO101 1", "TEVEL 1", "CAS3H 1", "SO132 1"}) assertNull(gone, m.get(gone));
        for (String n : m.keySet()) assertTrue(n + " is too long for the radio", n.length() <= 10);

        Channel ch = new Channel();
        StandardChannels.Ch s = m.get("SO50 2");
        ch.programFull(s.name, s.rxHz, s.txHz, s.txTone, s.rxTone, s.wide, s.power, true, false, false);
        assertEquals(436_800_000L, ch.rxHz);
        assertEquals(145_850_000L, ch.txHz);
        assertEquals(6700, ch.txSub);
    }
}
