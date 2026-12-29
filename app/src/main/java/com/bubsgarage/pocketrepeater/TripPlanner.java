package com.bubsgarage.pocketrepeater;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Which repeaters could you use along a drive? Ported from Go Bag Command's trip planner (plan_trip).
 * Covers every stretch of road (twice where it can), counts what's already in the radio, and adds the
 * fewest new repeaters. Coverage is a guess from straight-line distance to the road, not terrain.
 * Distances are in miles. No Android code here, so it can be tested off the phone.
 */
final class TripPlanner {
    private TripPlanner() {}

    static final double KM_PER_MI = 1.609344;
    static final double STEP_MI = 2.0;

    static double miles(double lat1, double lon1, double lat2, double lon2) {
        return Geo.km(lat1, lon1, lat2, lon2) / KM_PER_MI;
    }

    /** 70 cm and 220 reach a little less far than 2 m. 0 = not planned. */
    static double bandScale(String band) {
        switch (band) {
            case "2M": return 1.0;
            case "1.25M": return 0.85;
            case "70CM": return 0.8;
            default: return 0;
        }
    }

    // ---------------------------------------------------------------- routes

    static final class Route {
        final List<double[]> coords;        // {lat, lon}
        final double miles, minutes;
        final boolean straight;
        final List<String> via;

        Route(List<double[]> coords, double miles, double minutes, boolean straight, List<String> via) {
            this.coords = coords;
            this.miles = miles;
            this.minutes = minutes;
            this.straight = straight;
            this.via = via;
        }
    }

    /** Straight lines between the stops, a point every 3 miles; time guessed at 55 mph. */
    static Route straight(List<double[]> stops) {
        List<double[]> c = new ArrayList<>();
        for (int i = 0; i + 1 < stops.size(); i++) {
            double[] a = stops.get(i), b = stops.get(i + 1);
            int n = Math.max(1, (int) (miles(a[0], a[1], b[0], b[1]) / 3));
            for (int k = 0; k < n; k++) c.add(new double[]{a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n});
        }
        c.add(stops.get(stops.size() - 1));
        double mi = length(c);
        List<String> via = new ArrayList<>();
        via.add("straight lines");
        return new Route(c, mi, mi / 55.0 * 60, true, via);
    }

    static double length(List<double[]> c) {
        double mi = 0;
        for (int i = 1; i < c.size(); i++) mi += miles(c.get(i - 1)[0], c.get(i - 1)[1], c.get(i)[0], c.get(i)[1]);
        return mi;
    }

    /** Points every `step` miles along the route: {mile, lat, lon}. The last one is the end of the route. */
    static List<double[]> samples(List<double[]> coords, double step) {
        int n = coords.size();
        double[] cum = new double[n];
        for (int i = 1; i < n; i++) {
            cum[i] = cum[i - 1] + miles(coords.get(i - 1)[0], coords.get(i - 1)[1], coords.get(i)[0], coords.get(i)[1]);
        }
        double total = cum[n - 1];
        List<double[]> out = new ArrayList<>();
        double s = 0;
        int j = 0;
        while (true) {
            while (j < n - 2 && cum[j + 1] < s) j++;
            double seg = n > 1 ? cum[j + 1] - cum[j] : 0;
            double t = seg > 0 ? (s - cum[j]) / seg : 0;
            t = Math.min(1, Math.max(0, t));
            double[] a = coords.get(j), b = coords.get(Math.min(j + 1, n - 1));
            out.add(new double[]{s, a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t});
            if (s >= total) break;
            s = Math.min(total, s + step);
        }
        return out;
    }

    // ---------------------------------------------------------------- the plan

    static final class Pick {
        Repeater r;
        final String band;
        final double reach;
        boolean inRadio;
        int channel = -1;               // 1-based channel number when it's already in the radio
        String name = "";
        double at, dmin;                // mile along the route closest to it; how far off the road it is there
        boolean keep = true;
        final List<String> also = new ArrayList<>();       // other repeaters on the same frequencies and tone
        final List<Repeater> alsoReps = new ArrayList<>(); // the same ones, for the map
        final Map<Integer, Double> cover = new HashMap<>(); // sample index -> miles to the repeater

        Pick(Repeater r, String band, double reach) {
            this.r = r;
            this.band = band;
            this.reach = reach;
        }
    }

    static final class Gap {
        final String band;
        final boolean none;             // true: nothing listed reaches here; false: only ones the plan didn't add
        final double a, b;

        Gap(String band, boolean none, double a, double b) {
            this.band = band;
            this.none = none;
            this.a = a;
            this.b = b;
        }
    }

    static final class Plan {
        final List<Pick> picks = new ArrayList<>();
        final List<Gap> gaps = new ArrayList<>();
        final Map<String, Integer> skipped = new TreeMap<>();
        Route route;
        double total;
        int cap;
        String from = "", to = "", via = "";
        // for the map, and for changing the plan by hand
        final List<Pick> near = new ArrayList<>();          // in reach of the route but not in the plan
        List<double[]> stops = new ArrayList<>();           // start, any stop on the way, destination: {lat, lon}
        List<double[]> samples = new ArrayList<>();
        Set<String> bands = new HashSet<>();
        double reach;
        int target, nameLen;
        final Set<String> taken = new HashSet<>();
        Function<Repeater, String> custom;

        /** Repeaters you'd have on this trip, in driving order: what's in the radio plus the ones kept. */
        List<Pick> using() {
            List<Pick> out = new ArrayList<>();
            for (Pick p : picks) if (p.inRadio || p.keep) out.add(p);
            return out;
        }

        int newCount() {
            int n = 0;
            for (Pick p : picks) if (!p.inRadio) n++;
            return n;
        }

        int keptCount() {
            int n = 0;
            for (Pick p : picks) if (!p.inRadio && p.keep) n++;
            return n;
        }

        int inRadioCount() {
            return picks.size() - newCount();
        }
    }

    /**
     * @param reps     repeaters to choose from (already limited to what this radio can tune)
     * @param radio    the radio's channels (current group), or empty
     * @param bands    bands to plan: "2M", "1.25M", "70CM"
     * @param reach    how far a repeater reaches on 2 m, miles
     * @param maxNew   most new repeaters to add
     * @param target   how many repeaters to have in reach of each stretch
     * @param nameLen  longest channel name the radio takes
     * @param custom   a name the user already picked for a repeater, or null
     */
    static Plan plan(Route route, List<Repeater> reps, List<Channel> radio, Set<String> bands, double reach, int maxNew,
                     int target, int nameLen, Function<Repeater, String> custom) {
        Plan p = new Plan();
        List<Pick> cands = candidates(p, route, reps, radio, bands, reach);
        p.target = target;
        p.nameLen = nameLen;
        p.custom = custom;
        int ns = p.samples.size();

        Map<String, int[]> cnt = new HashMap<>();
        for (String b : bands) cnt.put(b, new int[ns]);
        for (Pick c : cands) {
            if (!c.inRadio) continue;
            int[] ct = cnt.get(c.band);
            for (int k : c.cover.keySet()) ct[k]++;
        }

        // greedy: keep adding the repeater that covers the most still-thin road, nearer the road counting more
        p.cap = maxNew;
        List<Pick> chosen = new ArrayList<>();
        List<Pick> pool = new ArrayList<>();
        for (Pick c : cands) if (!c.inRadio) pool.add(c);
        while (!pool.isEmpty() && chosen.size() < maxNew) {
            Pick best = null;
            double bg = 0;
            for (Pick c : pool) {
                int[] ct = cnt.get(c.band);
                double g = 0;
                for (Map.Entry<Integer, Double> e : c.cover.entrySet()) {
                    int k = e.getKey();
                    if (ct[k] < target) g += (ct[k] == 0 ? 2.0 : 1.0) * (1.0 - 0.5 * e.getValue() / c.reach);
                }
                if (g > bg + 1e-9 || (best != null && Math.abs(g - bg) <= 1e-9 && g > 0 && c.dmin < best.dmin)) {
                    best = c;
                    bg = g;
                }
            }
            if (best == null || bg < 0.5) break;
            chosen.add(best);
            pool.remove(best);
            int[] ct = cnt.get(best.band);
            for (int k : best.cover.keySet()) ct[k]++;
        }

        for (Pick c : cands) if (c.inRadio) p.picks.add(c);
        p.picks.addAll(chosen);
        p.near.addAll(pool);
        sort(p.picks);

        Set<String> taken = p.taken;
        for (Channel ch : radio) if (!ch.isEmpty()) taken.add(ch.name().trim().toUpperCase(Locale.US));
        for (Pick c : p.picks) {
            if (c.inRadio) continue;
            name(p, c);
        }
        recount(p);
        for (Pick c : p.picks) {
            while (c.also.size() > 4) c.also.remove(c.also.size() - 1);
        }
        return p;
    }

    private static void sort(List<Pick> l) {
        Collections.sort(l, (a, b) -> a.at != b.at ? Double.compare(a.at, b.at) : Long.compare(a.r.outHz, b.r.outHz));
    }

    private static void name(Plan p, Pick c) {
        String mine = p.custom == null ? null : p.custom.apply(c.r);
        if (mine != null && !mine.trim().isEmpty()) {
            c.name = mine.trim();
            p.taken.add(c.name.toUpperCase(Locale.US));
        } else {
            c.name = shortName(c.r, c.band, p.taken, p.nameLen);
        }
    }

    // ---------------------------------------------------------------- changing the plan by hand

    /** Works out the gaps again from what's in the plan now. Call it after keeping, leaving out or adding a repeater. */
    static void recount(Plan p) {
        List<double[]> samples = p.samples;
        int ns = samples.size();
        p.gaps.clear();
        // stretches of road with nothing listed, or with nothing in the plan
        for (String b : p.bands) {
            if (bandScale(b) == 0) continue;
            Set<Integer> any = new HashSet<>();
            int[] ct = new int[ns];
            for (List<Pick> l : java.util.Arrays.asList(p.picks, p.near)) {
                for (Pick c : l) if (c.band.equals(b)) any.addAll(c.cover.keySet());
            }
            for (Pick c : p.using()) if (c.band.equals(b)) for (int k : c.cover.keySet()) ct[k]++;
            for (int kind = 0; kind < 2; kind++) {
                int run = -1;
                for (int k = 0; k <= ns; k++) {
                    boolean hit = k < ns && (kind == 0 ? !any.contains(k) : ct[k] == 0 && any.contains(k));
                    if (hit && run < 0) run = k;
                    if (!hit && run >= 0) {
                        p.gaps.add(new Gap(b, kind == 0, samples.get(run)[0], samples.get(k - 1)[0]));
                        run = -1;
                    }
                }
            }
        }
        Collections.sort(p.gaps, (x, y) -> Double.compare(x.a, y.a));
    }

    /** Puts a repeater near the route into the plan. */
    static void add(Plan p, Pick c) {
        if (p.near.remove(c)) {
            if (c.name.isEmpty()) name(p, c);
            p.picks.add(c);
            sort(p.picks);
        }
        c.keep = true;
        recount(p);
    }

    /** Leaves a repeater out. It stays in the list, so it can go back in. */
    static void leaveOut(Plan p, Pick c) {
        c.keep = false;
        recount(p);
    }

    /** Stretches {from mile, to mile} where nothing in the plan reaches the road on any band. */
    static List<double[]> bare(Plan p) {
        Set<Integer> on = new HashSet<>();
        for (Pick c : p.using()) on.addAll(c.cover.keySet());
        List<double[]> out = new ArrayList<>();
        int ns = p.samples.size(), run = -1;
        for (int k = 0; k <= ns; k++) {
            boolean hit = k < ns && !on.contains(k);
            if (hit && run < 0) run = k;
            if (!hit && run >= 0) {
                // each point stands for the road halfway to its neighbours
                out.add(new double[]{Math.max(0, p.samples.get(run)[0] - STEP_MI / 2),
                        Math.min(p.total, p.samples.get(k - 1)[0] + STEP_MI / 2)});
                run = -1;
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- keeping the trip

    /** The trip as text, so it's still there after the app closes, with no internet. */
    static String write(Plan p) throws java.io.IOException {
        java.util.Properties o = new java.util.Properties();
        o.setProperty("from", p.from);
        o.setProperty("to", p.to);
        o.setProperty("via", p.via);
        o.setProperty("miles", "" + p.route.miles);
        o.setProperty("minutes", "" + p.route.minutes);
        o.setProperty("straight", "" + p.route.straight);
        o.setProperty("roads", String.join("\n", p.route.via));
        o.setProperty("coords", points(p.route.coords));
        o.setProperty("stops", points(p.stops));
        o.setProperty("bands", String.join(",", p.bands));
        o.setProperty("reach", "" + p.reach);
        o.setProperty("cap", "" + p.cap);
        o.setProperty("target", "" + p.target);
        o.setProperty("nameLen", "" + p.nameLen);
        StringBuilder sb = new StringBuilder();
        for (Pick c : p.picks) {
            sb.append(c.r.key()).append('\t').append(c.keep).append('\t').append(c.inRadio).append('\t').append(c.channel)
                    .append('\t').append(c.name).append('\n');
        }
        o.setProperty("picks", sb.toString());
        java.io.StringWriter w = new java.io.StringWriter();
        o.store(w, null);
        return w.toString();
    }

    /** Rebuilds a saved trip from the repeater list. Repeaters no longer listed drop out. */
    static Plan read(String text, List<Repeater> reps, Function<Repeater, String> custom) throws Exception {
        java.util.Properties o = new java.util.Properties();
        o.load(new java.io.StringReader(text));
        List<String> roads = new ArrayList<>();
        for (String v : o.getProperty("roads", "").split("\n")) if (!v.isEmpty()) roads.add(v);
        List<double[]> coords = points(o.getProperty("coords", ""));
        if (coords.size() < 2) throw new Exception("no route");
        Route rt = new Route(coords, Double.parseDouble(o.getProperty("miles")), Double.parseDouble(o.getProperty("minutes")),
                Boolean.parseBoolean(o.getProperty("straight")), roads);
        Plan p = new Plan();
        Set<String> bands = new HashSet<>(java.util.Arrays.asList(o.getProperty("bands", "").split(",")));
        List<Pick> cands = candidates(p, rt, reps, new ArrayList<>(), bands, Double.parseDouble(o.getProperty("reach")));
        p.from = o.getProperty("from", "");
        p.to = o.getProperty("to", "");
        p.via = o.getProperty("via", "");
        p.stops = points(o.getProperty("stops", ""));
        p.cap = Integer.parseInt(o.getProperty("cap", "20"));
        p.target = Integer.parseInt(o.getProperty("target", "2"));
        p.nameLen = Integer.parseInt(o.getProperty("nameLen", "10"));
        p.custom = custom;
        Map<String, String[]> was = new HashMap<>();
        for (String l : o.getProperty("picks", "").split("\n")) {
            String[] f = l.split("\t", -1);
            if (f.length == 5) was.put(f[0], f);
        }
        for (Pick c : cands) {
            String[] f = was.get(c.r.key());
            if (f == null) {
                p.near.add(c);
                continue;
            }
            c.keep = Boolean.parseBoolean(f[1]);
            c.inRadio = Boolean.parseBoolean(f[2]);
            c.channel = Integer.parseInt(f[3]);
            c.name = f[4];
            p.taken.add(c.name.toUpperCase(Locale.US));
            p.picks.add(c);
        }
        sort(p.picks);
        recount(p);
        return p;
    }

    private static String points(List<double[]> l) {
        StringBuilder sb = new StringBuilder();
        for (double[] q : l) sb.append(String.format(Locale.US, "%.5f,%.5f;", q[0], q[1]));
        return sb.toString();
    }

    private static List<double[]> points(String t) {
        List<double[]> out = new ArrayList<>();
        for (String q : t.split(";")) {
            int c = q.indexOf(',');
            if (c > 0) out.add(new double[]{Double.parseDouble(q.substring(0, c)), Double.parseDouble(q.substring(c + 1))});
        }
        return out;
    }

    /** Everything on the wanted bands in reach of the route, one entry per channel (frequencies + tone). */
    private static List<Pick> candidates(Plan p, Route route, List<Repeater> reps, List<Channel> radio, Set<String> bands, double reach) {
        p.route = route;
        List<double[]> samples = samples(route.coords, STEP_MI);
        int ns = samples.size();
        p.total = samples.get(ns - 1)[0];
        p.samples = samples;
        p.bands = bands;
        p.reach = reach;

        double maxReach = reach;            // 2 m reaches the furthest
        double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
        for (double[] s : samples) {
            minLat = Math.min(minLat, s[1]);
            maxLat = Math.max(maxLat, s[1]);
            minLon = Math.min(minLon, s[2]);
            maxLon = Math.max(maxLon, s[2]);
        }
        double dLat = maxReach / 69.0;
        double dLon = maxReach / (69.0 * Math.max(0.2, Math.cos(Math.toRadians(Math.max(Math.abs(minLat), Math.abs(maxLat))))));

        List<Pick> cands = new ArrayList<>();
        for (Repeater r : reps) {
            String b = r.band();
            if (!bands.contains(b) || bandScale(b) == 0) continue;
            if (!r.hasLoc()) continue;
            if (r.lat < minLat - dLat || r.lat > maxLat + dLat || r.lon < minLon - dLon || r.lon > maxLon + dLon) continue;
            double rb = reach * bandScale(b);
            Pick c = new Pick(r, b, rb);
            double latWin = rb / 69.0;
            for (int k = 0; k < ns; k++) {
                double[] s = samples.get(k);
                if (Math.abs(s[1] - r.lat) > latWin) continue;
                double d = miles(s[1], s[2], r.lat, r.lon);
                if (d <= rb) c.cover.put(k, d);
            }
            if (c.cover.isEmpty()) continue;
            if (!r.fm) {
                count(p.skipped, "digital only");
                continue;
            }
            Channel hit = inRadio(radio, r);
            if (hit != null) {
                c.inRadio = true;
                c.channel = hit.id + 1;
                c.name = hit.name().isEmpty() ? Channel.mhz(hit.rxHz) : hit.name();
            }
            int k0 = nearest(c.cover);
            c.dmin = c.cover.get(k0);
            c.at = samples.get(k0)[0];
            cands.add(c);
        }

        // same frequencies + tone = the same channel, however many repeaters share it
        Map<String, Pick> merged = new LinkedHashMap<>();
        for (Pick c : cands) {
            String key = c.r.outHz / 500 + "|" + c.r.txHz() / 500 + "|" + c.r.txTone;
            Pick m = merged.get(key);
            if (m == null) {
                merged.put(key, c);
                continue;
            }
            for (Map.Entry<Integer, Double> e : c.cover.entrySet()) {
                Double old = m.cover.get(e.getKey());
                if (old == null || e.getValue() < old) m.cover.put(e.getKey(), e.getValue());
            }
            m.inRadio |= c.inRadio;
            if (m.channel < 0 && c.channel >= 0) {
                m.channel = c.channel;
                m.name = c.name;
            }
            if (c.dmin < m.dmin) {
                m.also.add(m.r.call);
                m.alsoReps.add(m.r);
                m.r = c.r;
                m.dmin = c.dmin;
                m.at = c.at;
            } else {
                m.also.add(c.r.call);
                m.alsoReps.add(c.r);
            }
        }
        return new ArrayList<>(merged.values());
    }

    private static void count(Map<String, Integer> m, String k) {
        Integer v = m.get(k);
        m.put(k, v == null ? 1 : v + 1);
    }

    private static int nearest(Map<Integer, Double> cover) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (Map.Entry<Integer, Double> e : cover.entrySet()) {
            if (e.getValue() < bd || (e.getValue() == bd && e.getKey() < best)) {
                bd = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    /** The channel already in the radio with the same frequencies and transmit tone, or null. */
    static Channel inRadio(List<Channel> radio, Repeater r) {
        for (Channel c : radio) {
            if (c.isEmpty()) continue;
            if (Math.abs(c.rxHz - r.outHz) < 500 && Math.abs(c.txHz - r.txHz()) < 500 && c.txSub == r.txTone) return c;
        }
        return null;
    }

    // ---------------------------------------------------------------- names

    static final Map<String, String> SUFFIX = new HashMap<>();
    static final Set<String> SKIP = new HashSet<>(java.util.Arrays.asList(
            "MT", "MTN", "MOUNT", "MOUNTAIN", "PEAK", "HILL", "HILLS", "RPTR", "REPEATER", "THE", "OF", "LAKE", "CITY"));
    static final Map<String, String> PLACE_CODES = new LinkedHashMap<>();

    static {
        SUFFIX.put("2M", " 2M");
        SUFFIX.put("1.25M", " 220");
        SUFFIX.put("70CM", " 70");
        String[][] codes = {{"fallbrook", "FLBK"}, {"palomar", "PALOMAR"}, {"elsinore", "ELSINORE"}, {"escondido", "ESCO"},
                {"oceanside", "OSIDE"}, {"san clemente", "SNCLMT"}, {"black mountain", "BLKMTN"}, {"canyon lake", "CYNLAKE"},
                {"san diego", "SD"}, {"los angeles", "LA"}, {"san francisco", "SF"}, {"las vegas", "VEGAS"},
                {"san bernardino", "SNBDO"}, {"san luis obispo", "SLO"}, {"santa barbara", "SBARB"}};
        for (String[] c : codes) PLACE_CODES.put(c[0], c[1]);
    }

    /** A place name in at most n letters: a known code, the name itself if it fits, else the first letter plus consonants. */
    static String placeCode(String text, int n) {
        String low = (text == null ? "" : text).toLowerCase(Locale.US).replaceAll("[^a-z ]", " ").replaceAll("\\s+", " ").trim();
        String hit = null;
        for (String k : PLACE_CODES.keySet()) if (low.contains(k) && (hit == null || k.length() > hit.length())) hit = k;
        if (hit != null) {
            String code = PLACE_CODES.get(hit);
            return code.length() <= n ? code : code.substring(0, n);
        }
        String up = (text == null ? "" : text).toUpperCase(Locale.US);
        List<String> words = new ArrayList<>();
        List<String> all = new ArrayList<>();
        for (String w : up.split("[^A-Z0-9]+")) {
            if (w.isEmpty()) continue;
            all.add(w);
            if (!SKIP.contains(w)) words.add(w);
        }
        if (words.isEmpty()) words = all;
        String spaced = String.join(" ", words);
        if (spaced.length() <= n) return spaced.isEmpty() ? "RPT" : spaced;
        if (words.get(0).length() >= 4 && words.get(0).length() <= n && words.size() > 1 && !words.get(0).equals("SAN")
                && !words.get(0).equals("SANTA") && !words.get(0).equals("NORTH") && !words.get(0).equals("SOUTH")
                && !words.get(0).equals("EAST") && !words.get(0).equals("WEST")) {
            return words.get(0);
        }
        String t = String.join("", words);
        if (t.length() <= n) return t;
        List<Integer> idx = new ArrayList<>();
        idx.add(0);
        List<Integer> cons = new ArrayList<>();
        for (int i = 1; i < t.length(); i++) if ("AEIOU".indexOf(t.charAt(i)) < 0) cons.add(i);
        if (1 + cons.size() > n) {
            idx.addAll(cons.subList(0, n - 2));
            idx.add(cons.get(cons.size() - 1));
        } else {
            idx.addAll(cons);
            for (int i = t.length() - 1; i > 0 && idx.size() < n; i--) if ("AEIOU".indexOf(t.charAt(i)) >= 0) idx.add(i);
            Collections.sort(idx);
        }
        StringBuilder sb = new StringBuilder();
        for (int i : idx) sb.append(t.charAt(i));
        return sb.length() > n ? sb.substring(0, n) : sb.toString();
    }

    /** "PALOMAR 2M", "ESCO 70": the place, then the band. Never a name that's already taken. */
    static String shortName(Repeater r, String band, Set<String> taken, int nameLen) {
        String suf = SUFFIX.containsKey(band) ? SUFFIX.get(band) : "";
        int n = Math.max(2, nameLen - suf.length());
        String src = r.city != null && !r.city.trim().isEmpty() ? r.city : r.call;
        if (src == null || src.trim().isEmpty()) src = String.format(Locale.US, "%.0f", r.outHz / 1e6);
        String base = placeCode(src, n);
        String nm = base + suf;
        String letters = "BCDEFGHJKLMNPQRSTUVWXYZ";
        for (int k = 0; k < letters.length() && taken.contains(nm.toUpperCase(Locale.US)); k++) {
            String b = base.length() >= n ? base.substring(0, n - 1) : base;
            nm = b + letters.charAt(k) + suf;
        }
        taken.add(nm.toUpperCase(Locale.US));
        return nm;
    }
}
