package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

public class TripPlannerTest {

    private static Repeater rep(String call, String city, double mhz, double offMhz, double lat, double lon) {
        Repeater r = new Repeater();
        r.call = call;
        r.city = city;
        r.outHz = Math.round(mhz * 1e6);
        r.offHz = Math.round(offMhz * 1e6);
        r.txTone = 10720;
        r.lat = lat;
        r.lon = lon;
        r.mode = "FM";
        return r;
    }

    // San Marcos to Temecula, roughly north up I-15 (about 25 miles)
    private static final double[] SM = {33.14, -117.17}, TEM = {33.49, -117.15};

    @Test
    public void straightRouteAndSamples() {
        TripPlanner.Route rt = TripPlanner.straight(Arrays.asList(SM, TEM));
        assertTrue(rt.straight);
        assertEquals(24.2, rt.miles, 1.0);
        List<double[]> s = TripPlanner.samples(rt.coords, 2.0);
        assertEquals(0, s.get(0)[0], 1e-9);
        assertEquals(rt.miles, s.get(s.size() - 1)[0], 1e-6);
        assertEquals(TEM[0], s.get(s.size() - 1)[1], 1e-6);
        assertEquals(14, s.size());
    }

    @Test
    public void picksFewestCountsRadioAndOrdersByDriving() {
        TripPlanner.Route rt = TripPlanner.straight(Arrays.asList(SM, TEM));
        Repeater palomar = rep("W6NWG", "Palomar Mountain", 146.730, -0.6, 33.35, -116.86);
        Repeater esco = rep("K6RAD", "Escondido", 447.000, -5.0, 33.12, -117.08);
        Repeater temecula = rep("W6ABC", "Temecula", 146.880, -0.6, 33.50, -117.14);
        Repeater dup = rep("W6DUP", "Fallbrook", 146.880, -0.6, 33.38, -117.25);   // same freq + tone as temecula
        Repeater far = rep("W6FAR", "Bishop", 146.940, -0.6, 37.36, -118.39);
        Repeater dig = rep("W6DIG", "Vista", 145.000, -0.6, 33.20, -117.24);
        dig.fm = false;
        Channel ch = new Channel();
        ch.id = 4;
        ch.program(palomar, "PALMAR 2M", "H", false, false);
        List<Channel> radio = new ArrayList<>();
        radio.add(ch);
        Set<String> bands = new HashSet<>(Arrays.asList("2M", "70CM"));
        TripPlanner.Plan p = TripPlanner.plan(rt, Arrays.asList(palomar, esco, temecula, dup, far, dig), radio, bands,
                20, 10, 2, 10, r -> null);
        assertEquals(Integer.valueOf(1), p.skipped.get("digital only"));
        assertEquals(1, p.inRadioCount());
        for (TripPlanner.Pick pk : p.picks) assertFalse(pk.r == far);
        TripPlanner.Pick in = null;
        for (TripPlanner.Pick pk : p.picks) if (pk.inRadio) in = pk;
        assertNotNull(in);
        assertEquals(5, in.channel);
        assertEquals("PALMAR 2M", in.name);
        int n146880 = 0;
        for (TripPlanner.Pick pk : p.picks) if (pk.r.outHz == 146880000L) n146880++;
        assertEquals("same frequencies merge into one channel", 1, n146880);
        for (int i = 1; i < p.picks.size(); i++) assertTrue(p.picks.get(i - 1).at <= p.picks.get(i).at);
        for (TripPlanner.Pick pk : p.picks) assertTrue(pk.name.length() <= 10);
    }

    @Test
    public void limitAndCustomNames() {
        TripPlanner.Route rt = TripPlanner.straight(Arrays.asList(SM, TEM));
        List<Repeater> reps = new ArrayList<>();
        for (int i = 0; i < 12; i++) reps.add(rep("K6X" + i, "Escondido", 145.1 + i * 0.02, -0.6, 33.15 + i * 0.03, -117.17));
        TripPlanner.Plan p = TripPlanner.plan(rt, reps, new ArrayList<>(), new HashSet<>(Arrays.asList("2M")), 20, 3, 2, 10,
                r -> r.call.equals("K6X0") ? "MINE" : null);
        assertTrue(p.newCount() <= 3);
        Set<String> seen = new HashSet<>();
        for (TripPlanner.Pick pk : p.picks) assertTrue("names are unique: " + pk.name, seen.add(pk.name));
    }

    @Test
    public void names() {
        assertEquals("PALOMAR", TripPlanner.placeCode("Palomar Mountain", 7));
        assertEquals("OSIDE", TripPlanner.placeCode("Oceanside", 7));
        assertEquals("ESCO", TripPlanner.placeCode("Escondido", 7));
        assertEquals("TEMECULA", TripPlanner.placeCode("Temecula", 8));
        assertEquals("BARSTOW", TripPlanner.placeCode("Barstow", 7));
        assertTrue(TripPlanner.placeCode("Rancho Cucamonga", 7).length() <= 7);
        Set<String> taken = new HashSet<>(Arrays.asList("PALOMAR 2M"));
        Repeater r = rep("X", "Palomar Mountain", 146.73, -0.6, 0, 0);
        String n = TripPlanner.shortName(r, "2M", taken, 10);
        assertEquals("PALOMAB 2M", n);
        assertEquals("ESCO 70", TripPlanner.shortName(rep("Y", "Escondido", 447, -5, 0, 0), "70CM", new HashSet<>(), 10));
    }

    @Test
    public void parsesOsrmAndNominatim() throws Exception {
        String osrm = "{\"code\":\"Ok\",\"routes\":[{\"distance\":40233.6,\"duration\":1800,"
                + "\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[-117.17,33.14],[-117.16,33.30],[-117.15,33.49]]},"
                + "\"legs\":[{\"steps\":[{\"name\":\"Escondido Freeway\",\"ref\":\"I 15\",\"distance\":38000},"
                + "{\"name\":\"Main St\",\"distance\":2000},{\"name\":\"\",\"distance\":5}]}]}]}";
        TripPlanner.Route rt = TripNet.parseRoute(osrm);
        assertFalse(rt.straight);
        assertEquals(25.0, rt.miles, 0.01);
        assertEquals(30.0, rt.minutes, 0.01);
        assertEquals(3, rt.coords.size());
        assertEquals(33.30, rt.coords.get(1)[0], 1e-9);
        assertEquals(-117.16, rt.coords.get(1)[1], 1e-9);
        assertEquals(Arrays.asList("I 15", "Main St"), rt.via);
        double[] ll = TripNet.parseGeocode("[{\"place_id\":1,\"lat\":\"33.4936\",\"lon\":\"-117.1484\",\"display_name\":\"Temecula, CA\"}]");
        assertEquals(33.4936, ll[0], 1e-9);
        assertEquals(-117.1484, ll[1], 1e-9);
        assertEquals(null, TripNet.parseGeocode("[]"));
        try {
            TripNet.parseRoute("{\"code\":\"NoRoute\",\"message\":\"Impossible route\"}");
            assertTrue(false);
        } catch (Exception e) {
            assertTrue(e.getMessage().contains("Impossible route"));
        }
    }
}
