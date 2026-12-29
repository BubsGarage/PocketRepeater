package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import org.junit.Test;

public class RepeatersTest {

    private static ByteArrayInputStream in(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    // A HearHam-style record (frequency and offset in Hz) and a few other shapes the parser must cope with.
    private static final String HAM_JSON = "[" +
            "{\"id\":1,\"callsign\":\"w6ntc\",\"latitude\":33.13,\"longitude\":-117.08,\"city\":\"Escondido\",\"frequency\":146730000,\"offset\":-600000,\"encode\":\"107.2\",\"decode\":\"\",\"mode\":\"FM\",\"operational\":1}," +
            "{\"id\":2,\"callsign\":\"K6JCC\",\"latitude\":\"33.20\",\"longitude\":\"-117.24\",\"city\":\"Vista\",\"frequency\":\"447.180\",\"offset\":\"-5\",\"encode\":\"D023\",\"mode\":\"FM\"}," +
            "{\"id\":3,\"callsign\":\"N6DMR\",\"latitude\":33.0,\"longitude\":-117.1,\"city\":\"San Diego\",\"frequency\":445000000,\"offset\":5000000,\"mode\":\"DMR\"}," +
            "{\"id\":4,\"callsign\":\"KB6NO\",\"latitude\":32.7,\"longitude\":-117.1,\"city\":\"San Diego\",\"frequency\":147150000,\"encode\":\"\",\"mode\":\"FM\"}," +
            "{\"id\":5,\"callsign\":\"OFF1\",\"latitude\":33.1,\"longitude\":-117.1,\"city\":\"Nowhere\",\"frequency\":146940000,\"offset\":-600000,\"operational\":0}," +
            "{\"id\":6,\"callsign\":\"NOLOC\",\"frequency\":146940000}," +
            "{\"id\":7,\"callsign\":\"W6GMR\",\"latitude\":33.15,\"longitude\":-117.15,\"city\":\"San Marcos\",\"frequency\":462650000,\"offset\":5000000,\"encode\":\"141.3\",\"mode\":\"FM\"}" +
            "]";

    private static final String GMRS_CSV = "Callsign,City,Latitude,Longitude,Output,Input,Tone\n" +
            "WRXX123,\"Oceanside, CA\",33.2,-117.35,462.725,467.725,100.0\n" +
            "WRYY456,Carlsbad,33.16,-117.33,462.550,,D243\n";

    @Test
    public void parsesHamJson() throws Exception {
        Repeaters.loadHam(in(HAM_JSON), "test");
        assertEquals(5, Repeaters.ham.size());     // OFF1 (not operational) and NOLOC skipped
        assertEquals(2, Repeaters.hamSkipped);
        Repeater a = Repeaters.ham.get(0);
        assertEquals("W6NTC", a.call);
        assertEquals(146_730_000L, a.outHz);
        assertEquals(-600_000L, a.offHz);
        assertEquals(10720, a.txTone);
        assertEquals("2M", a.band());
        assertTrue(a.fm);
        Repeater b = Repeaters.ham.get(1);
        assertEquals(447_180_000L, b.outHz);
        assertEquals(-5_000_000L, b.offHz);
        assertEquals(23, b.txTone);
        assertEquals("D023", b.tone());
        assertFalse(Repeaters.ham.get(2).fm);   // DMR
        Repeater d = Repeaters.ham.get(3);
        assertEquals(600_000L, d.offHz);        // no offset given: standard +600 for 147.15
        assertEquals(0, d.txTone);
    }

    @Test
    public void objectWrappedJson() throws Exception {
        Repeaters.loadHam(in("{\"count\":1,\"repeaters\":[{\"call\":\"AA1A\",\"lat\":1,\"lon\":2,\"output\":\"145.230 MHz\",\"shift\":\"-0.6\",\"pl\":\"PL 88.5\"}]}"), "t");
        assertEquals(1, Repeaters.ham.size());
        Repeater r = Repeaters.ham.get(0);
        assertEquals(145_230_000L, r.outHz);
        assertEquals(-600_000L, r.offHz);
        assertEquals(8850, r.txTone);
    }

    @Test
    public void parsesGmrsCsv() throws Exception {
        Repeaters.clearGmrs();
        Repeaters.addGmrsCsv(in(GMRS_CSV), "california");
        assertEquals(2, Repeaters.gmrs.size());
        Repeater a = Repeaters.gmrs.get(0);
        assertEquals("WRXX123", a.call);
        assertEquals("Oceanside, CA", a.city);
        assertEquals(462_725_000L, a.outHz);
        assertEquals(5_000_000L, a.offHz);
        assertEquals(10000, a.txTone);
        assertEquals("GMRS", a.band());
        Repeater b = Repeaters.gmrs.get(1);
        assertEquals(5_000_000L, b.offHz);       // no input given: GMRS +5
        assertEquals(243, b.txTone);
    }

    @Test
    public void searchFiltersAndSorts() throws Exception {
        Repeaters.loadHam(in(HAM_JSON), "test");
        Repeaters.clearGmrs();
        Repeaters.addGmrsCsv(in(GMRS_CSV), "california");
        double lat = 33.1434, lon = -117.1661;   // San Marcos
        List<Repeater> two = Repeaters.search(false, new HashSet<>(Arrays.asList("2M")), true, lat, lon, 100, 50);
        assertEquals(2, two.size());
        assertEquals("W6NTC", two.get(0).call);   // nearest first
        assertTrue(two.get(0).km < two.get(1).km);

        List<Repeater> fmOnly = Repeaters.search(false, new HashSet<>(Arrays.asList("2M", "70CM")), true, lat, lon, 100, 50);
        for (Repeater r : fmOnly) assertTrue(r.fm);
        List<Repeater> all = Repeaters.search(false, new HashSet<>(Arrays.asList("2M", "70CM")), false, lat, lon, 100, 50);
        assertEquals(fmOnly.size() + 1, all.size()); // + the DMR one

        List<Repeater> g = Repeaters.search(true, new HashSet<>(), true, lat, lon, 100, 50);
        assertEquals(3, g.size());               // 2 from the CSV + the GMRS-band one in the ham list
        for (Repeater r : g) assertEquals("GMRS", r.band());

        List<Repeater> near = Repeaters.search(false, new HashSet<>(Arrays.asList("2M")), true, lat, lon, 10, 50);
        assertEquals(1, near.size());
    }

    @Test
    public void cityCenter() throws Exception {
        Repeaters.loadHam(in(HAM_JSON), "test");
        double[] c = Repeaters.cityCenter("san diego");
        assertNotNull(c);
        assertEquals(2, (int) c[2]);
        assertNull(Repeaters.cityCenter("Atlantis"));
    }

    @Test
    public void tonesAndOffsets() {
        assertEquals(10720, Repeaters.toneCode("107.2"));
        assertEquals(10720, Repeaters.toneCode("10720"));
        assertEquals(6700, Repeaters.toneCode("67"));
        assertEquals(23, Repeaters.toneCode("D023N"));
        assertEquals(754, Repeaters.toneCode("DCS 754"));
        assertEquals(743, Repeaters.toneCode("DPL 743N"));
        assertEquals(606, Repeaters.toneCode("DPL 606N"));
        assertEquals(0, Repeaters.toneCode("CSQ"));
        assertEquals(0, Repeaters.toneCode("0.0"));
        assertEquals(-600_000L, Repeaters.offsetHz("-0.600"));
        assertEquals(-600_000L, Repeaters.offsetHz("-600"));
        assertEquals(5_000_000L, Repeaters.offsetHz("5000000"));
        assertEquals(0L, Repeaters.offsetHz("simplex"));
        assertEquals(146_730_000L, Repeaters.freqHz("146.73"));
        assertEquals(146_730_000L, Repeaters.freqHz("146730"));
        assertTrue(Repeaters.isFm("FM/Fusion"));
        assertFalse(Repeaters.isFm("C4FM"));
        assertFalse(Repeaters.isFm("D-STAR"));
        assertTrue(Repeaters.isFm(""));
    }

    @Test
    public void geo() {
        // San Marcos CA is in DM13
        assertEquals("DM13", Geo.grid(33.1434, -117.1661).substring(0, 4));
        double[] ll = Geo.gridToLatLon("DM13jc");
        assertNotNull(ll);
        assertEquals("DM13jc", Geo.grid(ll[0], ll[1]));
        assertNull(Geo.gridToLatLon("ZZ99"));
        assertEquals(1.0, Geo.km(0, 0, 0, 0.0089932) , 0.01);
        assertEquals("E", Geo.compass(Geo.bearing(33, -117, 33, -116)));
        assertEquals("N", Geo.compass(Geo.bearing(33, -117, 34, -117)));
        assertNotNull(Geo.parseLatLon("33.14, -117.16"));
        assertNull(Geo.parseLatLon("hello"));
    }

    @Test
    public void programChannel() throws Exception {
        Repeaters.loadHam(in(HAM_JSON), "test");
        Repeater r = Repeaters.ham.get(0);
        // start from an existing (empty) slot 4, as read from the radio
        Bits.Writer w = new Bits.Writer();
        w.write(4, 8).write(0, 200 - 8);
        byte[] empty = w.toBytes();
        Channel c = Channel.decode(empty, 0, empty.length).copy();
        c.program(r, "M", false, false);
        byte[] out = c.encode();
        assertEquals(25, out.length);
        Channel back = Channel.decode(out, 0, out.length);
        assertEquals(4, back.id);
        assertEquals(146_730_000L, back.rxHz);
        assertEquals(146_130_000L, back.txHz);
        assertEquals(10720, back.txSub);
        assertEquals(0, back.rxSub);
        assertTrue(back.medPower);
        assertFalse(back.maxPower);
        assertTrue(back.wide);
        assertEquals("W6NTC", back.name());
        assertTrue(back.sign);                  // the UV-Pro always stores this bit set (flags byte d4, not d0)
        assertArrayEquals(out, back.encode());

        c.program(r, "H", true, true);
        Channel t = Channel.decode(c.encode(), 0, 25);
        assertEquals(10720, t.rxSub);           // tone squelch
        assertTrue(t.txDisable);                 // receive only
        assertEquals("RX only", t.offset());

        // custom name from the rename screen
        c.program(r, "PALOMAR MT", "H", false, false);
        assertEquals("PALOMAR MT", Channel.decode(c.encode(), 0, 25).name());
        c.program(r, "  ", "H", false, false);           // blank -> no name ("No name" naming)
        assertEquals("", c.name());
        c.program(r, null, "H", false, false);           // null -> callsign
        assertEquals("W6NTC", c.name());
    }

    /** HearHam's real GMRS files: three lines of preamble before the headings, DPL tones, TRUE/FALSE active. */
    @Test
    public void realHearHamGmrsFiles() throws Exception {
        Repeaters.clearGmrs();
        for (String st : new String[]{"california", "oregon", "idaho"}) {
            try (java.io.InputStream in = getClass().getClassLoader().getResourceAsStream(st + ".csv")) {
                assertNotNull(st, in);
                Repeaters.addGmrsCsv(in, st);
            }
        }
        // CA 4 + OR 11 (1 inactive) + ID 3
        assertEquals(17, Repeaters.gmrs.size());
        assertTrue(Repeaters.gmrsFields.contains("frequency"));
        Repeater ca = null, dpl = null, id = null;
        for (Repeater r : Repeaters.gmrs) {
            if (r.call.equals("WPUI299")) ca = r;
            if (r.call.equals("PHOENIX700")) dpl = r;
            if (r.call.equals("WSAP632") && r.city.equals("Garden City")) id = r;
            assertFalse("inactive one skipped", r.call.equals("ROGUE625"));
            assertEquals("GMRS", r.band());
        }
        assertNotNull(ca);
        assertEquals(462_550_000L, ca.outHz);
        assertEquals(5_000_000L, ca.offHz);
        assertEquals(14130, ca.txTone);
        assertEquals(37.1165, ca.lat, 1e-6);
        assertNotNull(dpl);
        assertEquals(743, dpl.txTone);       // "DPL 743N"
        assertEquals("D743", dpl.tone());
        assertNotNull(id);
        assertEquals(454, id.txTone);        // "D454N"
        // Garden City, Idaho search finds the Idaho ones
        List<Repeater> near = Repeaters.search(true, new HashSet<>(), true, 43.62, -116.3, 50, 50);
        assertEquals(3, near.size());
    }

    @Test
    public void myRepeatersInSearch() {
        Repeaters.mine.clear();
        Repeater r = new Repeater();
        r.mine = true;
        r.id = "1";
        r.call = "MYRPT";
        r.outHz = 147_000_000L;
        r.offHz = 600_000L;
        r.lat = 33.15;
        r.lon = -117.15;
        Repeater noLoc = new Repeater();
        noLoc.mine = true;
        noLoc.id = "2";
        noLoc.outHz = 146_520_000L;
        noLoc.lat = Double.NaN;
        noLoc.lon = Double.NaN;
        Repeaters.mine.add(r);
        Repeaters.mine.add(noLoc);
        List<Repeater> res = Repeaters.search(false, new HashSet<>(Arrays.asList("2M")), true, 33.14, -117.16, 10, 50);
        assertTrue(res.contains(r));
        assertFalse(res.contains(noLoc));
        assertEquals(r, Repeaters.byKey("M|1"));
        assertEquals("no location", noLoc.place());
        Repeaters.mine.clear();
    }

    @Test
    public void names() {
        assertTrue(Repeater.validName("PALOMAR"));
        assertTrue(Repeater.validName("ESC 2M #1"));
        assertFalse(Repeater.validName("ELEVENCHARS"));
        assertFalse(Repeater.validName(""));
        assertFalse(Repeater.validName("CAFÉ"));
    }

    /** The built-in myGMRS list: loads in full, tones and access come through, searches find San Diego county repeaters. */
    @Test
    public void builtInMyGmrsList() throws Exception {
        Repeaters.clearGmrs();
        try (java.io.InputStream in = new java.io.FileInputStream(asset("gmrs/mygmrs.csv"))) {
            Repeaters.addGmrsCsv(in, "myGMRS");
        }
        assertTrue(Repeaters.gmrs.size() > 3900);
        java.util.Set<String> keys = new java.util.HashSet<>();
        int dcs = 0, paid = 0;
        for (Repeater r : Repeaters.gmrs) {
            assertEquals("GMRS", r.band());
            assertEquals(5_000_000, r.offHz);
            assertTrue(r.hasLoc());
            keys.add(r.key());
            if (r.txTone > 0 && r.txTone < 6700) dcs++;
            if (r.accessTag().startsWith("PAID")) paid++;
        }
        assertTrue("keys mostly unique", keys.size() > Repeaters.gmrs.size() - 10);
        assertTrue(dcs > 50);
        assertTrue(paid > 100);
        List<Repeater> near = Repeaters.search(true, new java.util.HashSet<>(), false, 33.143, -117.166, 50, 50);
        assertTrue(near.size() >= 10);
        boolean woodson = false;
        for (Repeater r : near) if (r.call.equals("MT. WOODSON")) {
            woodson = true;
            assertEquals(16220, r.txTone);
            assertEquals(16220, r.rxTone);
        }
        assertTrue(woodson);
        Repeaters.clearGmrs();
    }

    /** Gradle runs tests inside app/, other tools from the project folder. */
    private static java.io.File asset(String name) {
        java.io.File f = new java.io.File("src/main/assets/" + name);
        return f.exists() ? f : new java.io.File("app/src/main/assets/" + name);
    }

    @Test
    public void antennaHeightFromTheText() {
        assertEquals(925 * 0.3048, Repeaters.aglMetres("442.025 +5 DMR CC1 925\u2019 AGL"), 0.01);
        assertEquals(165 * 0.3048, Repeaters.aglMetres("on island 165 Feet above ground"), 0.01);
        assertEquals(1250 * 0.3048, Repeaters.aglMetres("Eugene. 1,250 ft AGL"), 0.01);
        assertEquals(30, Repeaters.aglMetres("mast 30 m AGL"), 0.01);
        assertTrue(Double.isNaN(Repeaters.aglMetres("approx 350' MSL")));       // above the sea, not the ground
        assertTrue(Double.isNaN(Repeaters.aglMetres("Elevation: 377m.")));
        assertTrue(Double.isNaN(Repeaters.aglMetres(null)));
        assertTrue(Double.isNaN(Repeaters.aglMetres("9000 ft AGL")));
    }

    @Test
    public void howExactALocationIsAndMovingIt() throws Exception {
        Repeaters.clearGmrs();
        try (java.io.InputStream in = new java.io.FileInputStream(asset("gmrs/mygmrs.csv"))) {
            Repeaters.addGmrsCsv(in, "myGMRS");
        }
        for (Repeater r : Repeaters.gmrs) assertEquals(Repeater.ROUGH, r.where);
        StringBuilder j = new StringBuilder("[");
        for (int i = 0; i < 5; i++) {
            j.append("{\"callsign\":\"W6S").append(i).append("\",\"frequency\":14").append(5 + i % 2).append("270000,\"latitude\":33.7354,\"longitude\":-118.1091},");
        }
        j.append("{\"callsign\":\"W6OK\",\"frequency\":146730000,\"latitude\":33.32118,\"longitude\":-116.87963},");
        j.append("{\"callsign\":\"W6RND\",\"frequency\":146940000,\"latitude\":33.3,\"longitude\":-116.8}]");
        Repeaters.loadHam(new java.io.ByteArrayInputStream(j.toString().getBytes("UTF-8")), "test");
        java.util.Map<String, Integer> where = new java.util.HashMap<>();
        Repeater ok = null;
        for (Repeater r : Repeaters.ham) {
            where.put(r.call, r.where);
            if (r.call.equals("W6OK")) ok = r;
        }
        assertEquals(Repeater.CHECK, (int) where.get("W6S0"));      // five on one exact point
        assertEquals(Repeater.CHECK, (int) where.get("W6RND"));     // rounded
        assertEquals(Repeater.GOOD, (int) where.get("W6OK"));
        String key = ok.spotKey();
        Repeaters.applySpots(java.util.Collections.singletonMap(key, "33.400000, -116.900000"));
        assertTrue(ok.spot);
        assertEquals(33.4, ok.lat, 1e-9);
        assertEquals("the key stays put when the repeater moves", key, ok.spotKey());
        Repeaters.applySpots(new java.util.HashMap<>());
        assertFalse(ok.spot);
        assertEquals(33.32118, ok.lat, 1e-9);
        Repeaters.clearGmrs();
    }
}
