package com.bubsgarage.pocketrepeater;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The offline repeater lists: HearHam's ham list (JSON), HearHam's GMRS state lists (CSV) and the myGMRS list (CSV).
 * Pure Java (no Android), so it can be tested on a computer.
 *
 * HearHam doesn't document its fields, so each one is looked up under several likely names,
 * and frequencies/offsets are accepted in Hz, kHz or MHz.
 */
final class Repeaters {
    private Repeaters() {}

    static final List<Repeater> ham = new ArrayList<>();
    static final List<Repeater> gmrs = new ArrayList<>();
    /** Repeaters the user typed in. Saved by the app, not part of HearHam's data. */
    static final List<Repeater> mine = new ArrayList<>();
    /** Winlink access points from a list the user imported (WinlinkList). Shown on the map; can be pushed as simplex channels. */
    static final List<Repeater> winlink = new ArrayList<>();
    /** Field names seen in the data, for the data check screen. */
    static final Set<String> hamFields = new LinkedHashSet<>();
    static final Set<String> gmrsFields = new LinkedHashSet<>();
    static int hamSkipped, gmrsSkipped;
    static String hamSource = "none", gmrsSource = "none";

    // ---------------------------------------------------------------- field names

    private static final String[] K_CALL = {"callsign", "call", "call_sign", "name", "trustee"};
    private static final String[] K_CITY = {"city", "nearest_city", "location", "town", "place", "description"};
    private static final String[] K_STATE = {"state", "region", "province"};
    private static final String[] K_OUT = {"frequency", "freq", "output", "output_freq", "outputfrequency", "output_frequency", "rx", "rx_freq", "downlink"};
    private static final String[] K_IN = {"input", "input_freq", "inputfrequency", "input_frequency", "tx", "tx_freq", "uplink"};
    private static final String[] K_OFF = {"offset", "shift", "split"};
    private static final String[] K_TONE = {"encode", "tone", "ctcss", "pl", "ctcss_tone", "tx_tone", "uplink_tone", "access_tone", "pl_tone", "tone_in", "ctcss_in"};
    private static final String[] K_RXTONE = {"decode", "tsq", "rx_tone", "downlink_tone", "tone_out", "ctcss_out"};
    private static final String[] K_LAT = {"latitude", "lat"};
    private static final String[] K_LON = {"longitude", "lon", "lng", "long"};
    private static final String[] K_MODE = {"mode", "modes", "type", "emission"};
    private static final String[] K_ACCESS = {"access", "access_type"};
    private static final String[] K_STATUS = {"operational", "status", "active"};

    private static String get(Map<String, String> f, String[] keys) {
        for (String k : keys) {
            String v = f.get(k);
            if (v != null && !v.trim().isEmpty() && !v.equalsIgnoreCase("null")) return v.trim();
        }
        return "";
    }

    private static final Pattern NUM = Pattern.compile("[-+]?\\d+(\\.\\d+)?");

    static double num(String s) {
        if (s == null) return Double.NaN;
        Matcher m = NUM.matcher(s);
        return m.find() ? Double.parseDouble(m.group()) : Double.NaN;
    }

    /** Hz from a value in Hz, kHz or MHz. */
    static long freqHz(String s) {
        double v = num(s);
        if (Double.isNaN(v) || v <= 0) return 0;
        if (v >= 1e7) return Math.round(v);           // Hz
        if (v >= 1e4) return Math.round(v * 1e3);     // kHz
        return Math.round(v * 1e6);                   // MHz
    }

    /** Offset in Hz from a value in Hz, kHz or MHz, with "+"/"-" or "plus"/"minus" words. */
    static long offsetHz(String s) {
        if (s == null || s.isEmpty()) return Long.MIN_VALUE;
        String t = s.trim().toLowerCase(Locale.US);
        double v = num(t);
        if (Double.isNaN(v)) {
            if (t.startsWith("+") || t.startsWith("plus") || t.equals("p")) return Long.MAX_VALUE;   // direction only
            if (t.startsWith("-") || t.startsWith("minus") || t.equals("m")) return Long.MAX_VALUE - 1;
            if (t.startsWith("s") || t.equals("0")) return 0;
            return Long.MIN_VALUE;
        }
        if (t.contains("minus") && v > 0) v = -v;
        double a = Math.abs(v);
        if (a >= 1e4) return Math.round(v);           // Hz
        if (a >= 100) return Math.round(v * 1e3);     // kHz (e.g. 600)
        return Math.round(v * 1e6);                   // MHz (e.g. -0.6, 5)
    }

    /** Standard US offset when the list doesn't give one. */
    static long standardOffset(long outHz) {
        double m = outHz / 1e6;
        if (m >= 145.1 && m < 145.5) return -600_000;
        if (m >= 146.0 && m < 147.0) return -600_000;
        if (m >= 147.0 && m < 147.4) return 600_000;
        if (m >= 222 && m < 225) return -1_600_000;
        if (m >= 442 && m < 445) return 5_000_000;
        if (m >= 447 && m < 450) return -5_000_000;
        if (m >= 462.5 && m < 462.75) return 5_000_000;     // GMRS
        return 0;
    }

    private static final Pattern DCS = Pattern.compile("(?i)(?:^|[^a-z])(?:dcs|dpl|d)\\s*(\\d{3})");

    /** Tone code as the radio stores it: 0 none, DCS code, or CTCSS x 100. */
    static int toneCode(String s) {
        if (s == null || s.isEmpty()) return 0;
        Matcher d = DCS.matcher(s);
        if (d.find()) {
            return Integer.parseInt(d.group(1));
        }
        double v = num(s);
        if (Double.isNaN(v)) return 0;
        if (v >= 6700) v = v / 100.0;            // already x100
        if (v >= 67 && v <= 254.1) return (int) Math.round(v * 10) * 10;
        return 0;
    }

    /** True if an analog FM radio can use it (FM, or a mixed FM/digital repeater). */
    static boolean isFm(String mode) {
        if (mode.isEmpty()) return true;
        String[] toks = mode.toUpperCase(Locale.US).split("[^A-Z0-9]+");
        boolean digital = false;
        for (String t : toks) {
            if (t.equals("FM") || t.equals("NFM") || t.equals("WFM") || t.equals("ANALOG") || t.equals("AMS")) return true;
            if (t.equals("DMR") || t.equals("DSTAR") || t.equals("D") || t.equals("STAR") || t.equals("FUSION")
                    || t.equals("C4FM") || t.equals("YSF") || t.equals("P25") || t.equals("NXDN") || t.equals("M17")
                    || t.equals("DIGITAL") || t.equals("TETRA")) digital = true;
        }
        return !digital;
    }

    /** Builds a repeater from one record. Returns null if it has no usable frequency or location. */
    static Repeater fromFields(Map<String, String> f, boolean isGmrs) {
        Repeater r = new Repeater();
        r.gmrs = isGmrs;
        r.outHz = freqHz(get(f, K_OUT));
        if (r.outHz == 0) return null;
        r.lat = num(get(f, K_LAT));
        r.lon = num(get(f, K_LON));
        r.listLat = r.lat;
        r.listLon = r.lon;
        if (Double.isNaN(r.lat) || Double.isNaN(r.lon) || (r.lat == 0 && r.lon == 0)) return null;

        long in = freqHz(get(f, K_IN));
        long off = offsetHz(get(f, K_OFF));
        if (in > 0) {
            r.offHz = in - r.outHz;
        } else if (off == Long.MAX_VALUE || off == Long.MAX_VALUE - 1) {
            long std = Math.abs(standardOffset(r.outHz));
            r.offHz = off == Long.MAX_VALUE ? std : -std;
        } else if (off != Long.MIN_VALUE) {
            r.offHz = off;
        } else {
            r.offHz = standardOffset(r.outHz);
        }
        if (isGmrs && r.offHz == 0) r.offHz = 5_000_000;

        r.txTone = toneCode(get(f, K_TONE));
        r.rxTone = toneCode(get(f, K_RXTONE));
        r.call = get(f, K_CALL).toUpperCase(Locale.US);
        String city = get(f, K_CITY), state = get(f, K_STATE);
        r.city = state.isEmpty() || city.toLowerCase(Locale.US).contains(state.toLowerCase(Locale.US)) ? city : city + ", " + state;
        r.mode = get(f, K_MODE);
        r.access = get(f, K_ACCESS);
        r.fm = isFm(r.mode);
        r.agl = aglMetres(f.get("description"));
        r.where = isGmrs ? Repeater.ROUGH : rounded(get(f, K_LAT)) && rounded(get(f, K_LON)) ? Repeater.CHECK : Repeater.GOOD;
        String st = get(f, K_STATUS).toLowerCase(Locale.US);
        if (st.equals("0") || st.equals("false") || st.startsWith("off") || st.startsWith("down") || st.startsWith("inactive")) return null;
        return r;
    }

    private static final Pattern AGL = Pattern.compile("(\\d[\\d,]*)\\s*(ft|feet|foot|'|\u2019|m|meters|metres)?\\.?\\s*(?:agl\\b|above ground)", Pattern.CASE_INSENSITIVE);

    /** "925' AGL", "165 Feet above ground": antenna height in metres, or NaN. Feet unless it says metres. */
    static double aglMetres(String text) {
        if (text == null) return Double.NaN;
        Matcher m = AGL.matcher(text);
        if (!m.find()) return Double.NaN;
        double v = Double.parseDouble(m.group(1).replace(",", ""));
        String u = m.group(2) == null ? "" : m.group(2).toLowerCase(Locale.US);
        if (!u.startsWith("m")) v *= 0.3048;
        return v >= 1 && v <= 650 ? v : Double.NaN;
    }

    /** Two decimals or fewer: half a mile off or more. */
    private static boolean rounded(String s) {
        int i = s.indexOf('.');
        return i < 0 || s.length() - i - 1 <= 2;
    }

    /** Five or more listings on one exact point: a shared site, or a placeholder. Worth checking either way. */
    private static void checkShared(List<Repeater> l) {
        Map<String, Integer> n = new HashMap<>();
        for (Repeater r : l) n.merge(r.listLat + "," + r.listLon, 1, Integer::sum);
        for (Repeater r : l) if (r.where == Repeater.GOOD && n.get(r.listLat + "," + r.listLon) >= 5) r.where = Repeater.CHECK;
    }

    /** Moves repeaters to the exact spots the user set: spotKey -> "lat,lon". */
    static void applySpots(Map<String, ?> spots) {
        for (List<Repeater> l : java.util.Arrays.asList(ham, gmrs)) {
            synchronized (l) {
                for (Repeater r : l) {
                    Object v = spots.isEmpty() ? null : spots.get(r.spotKey());
                    double[] ll = v == null ? null : Geo.parseLatLon(String.valueOf(v));
                    r.spot = ll != null;
                    r.lat = ll != null ? ll[0] : r.listLat;
                    r.lon = ll != null ? ll[1] : r.listLon;
                }
            }
        }
    }

    // ---------------------------------------------------------------- loading

    static void loadHam(InputStream in, String source) throws IOException {
        List<Map<String, String>> recs = Json.records(readAll(in));
        List<Repeater> out = new ArrayList<>();
        Set<String> fields = new LinkedHashSet<>();
        int skipped = 0;
        for (Map<String, String> f : recs) {
            if (fields.size() < 40) fields.addAll(f.keySet());
            Repeater r = fromFields(f, false);
            if (r == null) skipped++;
            else out.add(r);
        }
        checkShared(out);
        synchronized (ham) {
            ham.clear();
            ham.addAll(out);
            hamFields.clear();
            hamFields.addAll(fields);
            hamSkipped = skipped;
            hamSource = source;
        }
    }

    static void clearGmrs() {
        synchronized (gmrs) {
            gmrs.clear();
            gmrsFields.clear();
            gmrsSkipped = 0;
            gmrsSource = "none";
        }
    }

    /** Adds one GMRS state CSV. */
    static void addGmrsCsv(InputStream in, String source) throws IOException {
        List<Map<String, String>> recs = Csv.records(readAll(in));
        List<Repeater> out = new ArrayList<>();
        int skipped = 0;
        Set<String> fields = new LinkedHashSet<>();
        for (Map<String, String> f : recs) {
            if (fields.size() < 40) fields.addAll(f.keySet());
            Repeater r = fromFields(f, true);
            if (r == null) skipped++;
            else out.add(r);
        }
        synchronized (gmrs) {
            gmrs.addAll(out);
            gmrsFields.addAll(fields);
            gmrsSkipped += skipped;
            gmrsSource = gmrsSource.equals("none") ? source : gmrsSource + ", " + source;
        }
    }

    static String readAll(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[65536];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- search

    static final String[] HAM_BANDS = {"2M", "1.25M", "70CM"};

    /** Every repeater with a location that passes the filters, wherever it is: for the map. */
    static List<Repeater> filtered(boolean wantHam, boolean wantGmrs, Set<String> bands, boolean fmOnly) {
        List<Repeater> out = new ArrayList<>();
        for (List<Repeater> l : java.util.Arrays.asList(ham, gmrs, mine)) {
            synchronized (l) {
                for (Repeater r : l) {
                    if (!r.hasLoc() || (fmOnly && !r.fm)) continue;
                    String b = r.band();
                    if (b.equals("GMRS") ? wantGmrs : wantHam && bands.contains(b)) out.add(r);
                }
            }
        }
        return out;
    }

    /** The town of the listing nearest a point, within 25 km: a name to suggest for a saved map. */
    static String nearestTown(double lat, double lon) {
        String best = "";
        double bd = 25;
        for (List<Repeater> l : java.util.Arrays.asList(gmrs, ham)) {
            synchronized (l) {
                for (Repeater r : l) {
                    if (!r.hasLoc() || r.city.trim().isEmpty() || Math.abs(r.lat - lat) > 0.3) continue;
                    double d = Geo.km(lat, lon, r.lat, r.lon);
                    if (d < bd) {
                        bd = d;
                        best = r.city.trim();
                    }
                }
            }
        }
        return best.length() > 28 ? best.substring(0, 28) : best;
    }

    /**
     * Repeaters within radiusKm of (lat, lon), nearest first.
     * GMRS searches use the GMRS lists plus any GMRS-band entries in the ham list.
     */
    static List<Repeater> search(boolean wantGmrs, Set<String> bands, boolean fmOnly,
                                 double lat, double lon, double radiusKm, int max) {
        List<Repeater> pool = new ArrayList<>();
        synchronized (ham) {
            for (Repeater r : ham) {
                String b = r.band();
                if (wantGmrs ? b.equals("GMRS") : bands.contains(b)) pool.add(r);
            }
        }
        if (wantGmrs) synchronized (gmrs) {
            pool.addAll(gmrs);
        }
        synchronized (mine) {
            for (Repeater r : mine) {
                if (!r.hasLoc()) continue;
                String b = r.band();
                if (wantGmrs ? b.equals("GMRS") : bands.contains(b)) pool.add(r);
            }
        }
        List<Repeater> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Repeater r : pool) {
            if (fmOnly && !r.fm) continue;
            double d = Geo.km(lat, lon, r.lat, r.lon);
            if (d > radiusKm) continue;
            if (!seen.add(r.key())) continue;
            r.km = d;
            r.bearing = Geo.bearing(lat, lon, r.lat, r.lon);
            out.add(r);
        }
        Collections.sort(out, (a, b) -> Double.compare(a.km, b.km));
        if (out.size() > max) return new ArrayList<>(out.subList(0, max));
        return out;
    }

    static Repeater byKey(String key) {
        if (key.startsWith("M|")) synchronized (mine) {
            for (Repeater r : mine) if (r.key().equals(key)) return r;
            return null;
        }
        if (key.startsWith("W|")) synchronized (winlink) {
            for (Repeater r : winlink) if (r.key().equals(key)) return r;
            return null;
        }
        boolean g = key.startsWith("G|");
        List<Repeater> l = g ? gmrs : ham;
        synchronized (l) {
            for (Repeater r : l) if (r.key().equals(key)) return r;
        }
        if (g) synchronized (ham) {
            for (Repeater r : ham) if (r.key().equals(key)) return r;
        }
        return null;
    }

    /** Centre of the repeaters listed in a city, for "near a city" searches. {lat, lon, count} or null. */
    static double[] cityCenter(String name) {
        String q = name.trim().toLowerCase(Locale.US);
        if (q.isEmpty()) return null;
        double la = 0, lo = 0;
        int n = 0;
        Map<String, Integer> names = new HashMap<>();
        for (List<Repeater> l : java.util.Arrays.asList(ham, gmrs)) {
            synchronized (l) {
                for (Repeater r : l) {
                    String c = r.city.toLowerCase(Locale.US);
                    if (c.equals(q) || c.startsWith(q + ",") || c.startsWith(q + " ")) {
                        la += r.lat;
                        lo += r.lon;
                        n++;
                    }
                }
            }
        }
        if (n == 0) return null;
        return new double[]{la / n, lo / n, n};
    }

    // ---------------------------------------------------------------- tiny parsers

    /** Minimal JSON reader: finds the list of records (top-level array, or the first array inside an object). */
    static final class Json {
        private final String s;
        private int i;

        private Json(String s) {
            this.s = s;
        }

        /** Any JSON: objects are Maps, arrays Lists, numbers and booleans Strings, null null. */
        static Object parse(String text) {
            Json j = new Json(text);
            j.ws();
            return j.value();
        }

        static List<Map<String, String>> records(String text) {
            Json j = new Json(text);
            j.ws();
            Object v = j.value();
            List<Object> arr = findArray(v);
            List<Map<String, String>> out = new ArrayList<>();
            if (arr == null) return out;
            for (Object o : arr) {
                if (!(o instanceof Map)) continue;
                Map<String, String> flat = new HashMap<>();
                for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) {
                    Object val = e.getValue();
                    if (val == null || val instanceof Map || val instanceof List) continue;
                    flat.put(String.valueOf(e.getKey()).toLowerCase(Locale.US), String.valueOf(val));
                }
                out.add(flat);
            }
            return out;
        }

        @SuppressWarnings("unchecked")
        private static List<Object> findArray(Object v) {
            if (v instanceof List) return (List<Object>) v;
            if (v instanceof Map) {
                List<Object> best = null;
                for (Object x : ((Map<?, ?>) v).values()) {
                    if (x instanceof List && (best == null || ((List<?>) x).size() > best.size())) best = (List<Object>) x;
                }
                return best;
            }
            return null;
        }

        private void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }

        private Object value() {
            ws();
            if (i >= s.length()) return null;
            char c = s.charAt(i);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            int start = i;
            while (i < s.length() && ",}] \t\r\n".indexOf(s.charAt(i)) < 0) i++;
            String t = s.substring(start, i);
            return t.equals("null") ? null : t;
        }

        private Map<String, Object> object() {
            Map<String, Object> m = new HashMap<>();
            i++;
            ws();
            if (i < s.length() && s.charAt(i) == '}') {
                i++;
                return m;
            }
            while (i < s.length()) {
                ws();
                String k = string();
                ws();
                i++; // :
                m.put(k, value());
                ws();
                if (i >= s.length()) break;
                char c = s.charAt(i++);
                if (c == '}') break;
            }
            return m;
        }

        private List<Object> array() {
            List<Object> l = new ArrayList<>();
            i++;
            ws();
            if (i < s.length() && s.charAt(i) == ']') {
                i++;
                return l;
            }
            while (i < s.length()) {
                l.add(value());
                ws();
                if (i >= s.length()) break;
                char c = s.charAt(i++);
                if (c == ']') break;
            }
            return l;
        }

        private String string() {
            StringBuilder sb = new StringBuilder();
            if (i < s.length() && s.charAt(i) == '"') i++;
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') break;
                if (c == '\\' && i < s.length()) {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': sb.append('\n'); break;
                        case 't': sb.append('\t'); break;
                        case 'r': sb.append('\r'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'u':
                            if (i + 4 <= s.length()) {
                                sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                                i += 4;
                            }
                            break;
                        default: sb.append(e);
                    }
                } else {
                    sb.append(c);
                }
            }
            return sb.toString();
        }
    }

    /** CSV with a header row; handles quoted fields. Keys are lower case with spaces as underscores. */
    static final class Csv {
        static List<Map<String, String>> records(String text) {
            List<List<String>> rows = parse(text);
            List<Map<String, String>> out = new ArrayList<>();
            if (rows.isEmpty()) return out;
            // HearHam's GMRS files start with "Name,..." / "icon,..." / blank lines before the real
            // column headings, so use the first row that looks like headings.
            int hr = 0;
            for (int r = 0; r < Math.min(rows.size(), 15); r++) {
                int known = 0;
                for (String h : rows.get(r)) if (HEADINGS.contains(key(h))) known++;
                if (known >= 3) {
                    hr = r;
                    break;
                }
            }
            List<String> head = new ArrayList<>();
            for (String h : rows.get(hr)) head.add(key(h));
            for (int r = hr + 1; r < rows.size(); r++) {
                List<String> row = rows.get(r);
                if (row.size() == 1 && row.get(0).trim().isEmpty()) continue;
                Map<String, String> m = new HashMap<>();
                for (int c = 0; c < head.size() && c < row.size(); c++) m.put(head.get(c), row.get(c));
                out.add(m);
            }
            return out;
        }

        private static final Set<String> HEADINGS = new java.util.HashSet<>(java.util.Arrays.asList(
                "callsign", "call", "frequency", "freq", "output", "latitude", "lat", "longitude", "lon", "lng",
                "offset", "input", "tone", "encode", "decode", "city", "location", "mode"));

        private static String key(String h) {
            return h.trim().toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        }

        static List<List<String>> parse(String t) {
            List<List<String>> rows = new ArrayList<>();
            List<String> row = new ArrayList<>();
            StringBuilder f = new StringBuilder();
            boolean q = false;
            for (int i = 0; i < t.length(); i++) {
                char c = t.charAt(i);
                if (q) {
                    if (c == '"') {
                        if (i + 1 < t.length() && t.charAt(i + 1) == '"') {
                            f.append('"');
                            i++;
                        } else q = false;
                    } else f.append(c);
                } else if (c == '"') {
                    q = true;
                } else if (c == ',') {
                    row.add(f.toString());
                    f.setLength(0);
                } else if (c == '\n' || c == '\r') {
                    if (c == '\r' && i + 1 < t.length() && t.charAt(i + 1) == '\n') i++;
                    row.add(f.toString());
                    f.setLength(0);
                    rows.add(row);
                    row = new ArrayList<>();
                } else f.append(c);
            }
            if (f.length() > 0 || !row.isEmpty()) {
                row.add(f.toString());
                rows.add(row);
            }
            return rows;
        }
    }
}
