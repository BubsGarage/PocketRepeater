package com.bubsgarage.pocketrepeater;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads lists of Winlink access points (RMS gateways). The usual one is the Winlink gateway status snapshot that the
 * Pat project keeps on GitHub (JSON, "Gateways" with their "GatewayChannels"): from it the app keeps the VHF/UHF
 * packet 1200 channels, the ones a handheld can use. A file the user imports can also be Pat's "rmslist" output or a
 * CSV with headers: each line needs a call sign, a grid square (or latitude and longitude) and a frequency. Pure Java.
 */
final class WinlinkList {
    private WinlinkList() {
    }

    private static final Pattern CALL = Pattern.compile("(?i)^[A-Z0-9]{1,3}[0-9][A-Z0-9]{0,3}[A-Z](-[0-9]{1,2})?$");
    private static final Pattern GRID = Pattern.compile("(?i)^[A-R]{2}[0-9]{2}([A-X]{2})?$");
    private static final Pattern NUM = Pattern.compile("^[0-9]+(\\.[0-9]+)?$");
    private static final Set<String> BAUD = new HashSet<>(java.util.Arrays.asList("300", "1200", "2400", "4800", "9600", "19200", "38400"));

    /** A gateway list and the newest status time in it (ms since 1970, 0 if none). */
    static final class Gateways {
        final List<Repeater> list;
        final long newest;

        Gateways(List<Repeater> list, long newest) {
            this.list = list;
            this.newest = newest;
        }
    }

    /** Lowest frequency kept from the gateway snapshot: below it is HF, which a handheld can't use. */
    static final long VHF_UP = 30_000_000L;

    /** True when the text looks like the Winlink gateway JSON rather than a column list. */
    static boolean isGatewayJson(String text) {
        String t = text.trim();
        return t.startsWith("{") && t.contains("\"Gateways\"");
    }

    /**
     * Reads the Winlink gateway JSON. Keeps each channel at 30 MHz or up whose modes are exactly "Packet 1200", with
     * its grid square, hours, the gateway's last status and its comment as notes.
     */
    @SuppressWarnings("unchecked")
    static Gateways parseGateways(String text) {
        List<Repeater> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        long newest = 0;
        Object root = Repeaters.Json.parse(text);
        Object gs = root instanceof java.util.Map ? ((java.util.Map<String, Object>) root).get("Gateways") : null;
        if (!(gs instanceof List)) return new Gateways(out, 0);
        for (Object go : (List<Object>) gs) {
            if (!(go instanceof java.util.Map)) continue;
            java.util.Map<String, Object> g = (java.util.Map<String, Object>) go;
            String call = str(g.get("Callsign")).toUpperCase(Locale.US);
            if (call.isEmpty()) continue;
            String last = str(g.get("LastStatus"));
            long when = statusTime(last);
            String comment = str(g.get("Comments")).replaceAll("\\s+", " ");
            double glat = num(g.get("Latitude")), glon = num(g.get("Longitude"));
            Object chans = g.get("GatewayChannels");
            if (!(chans instanceof List)) continue;
            boolean used = false;
            for (Object co : (List<Object>) chans) {
                if (!(co instanceof java.util.Map)) continue;
                java.util.Map<String, Object> c = (java.util.Map<String, Object>) co;
                long hz = Math.round(num(c.get("Frequency")));
                if (Double.isNaN(num(c.get("Frequency"))) || hz < VHF_UP || hz > 1_300_000_000L) continue;
                if (!"Packet 1200".equals(str(c.get("SupportedModes")))) continue;
                String grid = str(c.get("Gridsquare")).toUpperCase(Locale.US);
                double[] ll = null;
                if (!Double.isNaN(glat) && !Double.isNaN(glon) && (glat != 0 || glon != 0)) ll = new double[]{glat, glon};
                else if (GRID.matcher(grid).matches()) ll = Geo.gridToLatLon(grid);
                if (ll == null) continue;
                if (!seen.add(call + "|" + hz)) continue;
                Repeater r = make(call, hz, ll, GRID.matcher(grid).matches() ? grid : "", "PACKET 1200", ll != null && Double.isNaN(glat) && grid.length() == 4);
                StringBuilder n = new StringBuilder();
                if (!grid.isEmpty()) n.append("Grid ").append(grid);
                String hours = str(c.get("OperatingHours"));
                if (!hours.isEmpty()) n.append(n.length() > 0 ? " · " : "").append("hours ").append(hours.equals("00-23") ? "24h" : hours);
                if (when > 0) n.append(n.length() > 0 ? " · " : "").append("last status ").append(day(when));
                if (!comment.isEmpty()) n.append(n.length() > 0 ? " · " : "").append(comment);
                r.notes = n.toString();
                out.add(r);
                used = true;
            }
            if (used && when > newest) newest = when;
        }
        return new Gateways(out, newest);
    }

    /** "Sun, 06 Dec 2026 15:41:00 UTC" to ms since 1970; 0 if it can't be read. */
    static long statusTime(String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            java.util.Date d = f.parse(s.trim());
            return d == null ? 0 : d.getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    /** "Dec 6 2026" in UTC. */
    static String day(long ms) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("MMM d yyyy", Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(ms));
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static double num(Object o) {
        try {
            return o == null ? Double.NaN : Double.parseDouble(String.valueOf(o));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** Any list the user picked: the gateway JSON, or lines of columns. */
    static List<Repeater> parseAny(String text) {
        return isGatewayJson(text) ? parseGateways(text).list : parse(text);
    }

    static List<Repeater> parse(String text) {
        List<Repeater> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String[] lines = text.replace("\r", "").split("\n");
        int[] cols = null;             // CSV: call, grid, lat, lon, freq, mode, baud columns (-1 = none)
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue;
            if (cols == null && looksLikeHeader(line)) {
                cols = header(splitCsv(line));
                continue;
            }
            Repeater r = cols != null ? fromCsv(splitCsv(line), cols) : fromTokens(line);
            if (r == null) continue;
            String k = r.call + "|" + r.outHz;
            if (seen.add(k)) out.add(r);
        }
        return out;
    }

    private static boolean looksLikeHeader(String l) {
        String u = l.toLowerCase(Locale.US);
        return (u.contains("call") || u.contains("station")) && (u.contains("grid") || u.contains("lat") || u.contains("freq"))
                && (l.contains(",") || l.contains("\t"));
    }

    private static int[] header(List<String> h) {
        int[] c = {-1, -1, -1, -1, -1, -1, -1};
        for (int i = 0; i < h.size(); i++) {
            String s = h.get(i).toLowerCase(Locale.US).trim();
            if (c[0] < 0 && (s.contains("call") || s.equals("station"))) c[0] = i;
            else if (c[1] < 0 && (s.contains("grid") || s.contains("locator"))) c[1] = i;
            else if (c[2] < 0 && (s.equals("lat") || s.startsWith("latitude"))) c[2] = i;
            else if (c[3] < 0 && (s.equals("lon") || s.equals("lng") || s.equals("long") || s.startsWith("longitude"))) c[3] = i;
            else if (c[4] < 0 && s.contains("freq")) c[4] = i;
            else if (c[5] < 0 && s.contains("mode")) c[5] = i;
            else if (c[6] < 0 && s.contains("baud")) c[6] = i;
        }
        return c;
    }

    private static Repeater fromCsv(List<String> f, int[] c) {
        String call = get(f, c[0]).toUpperCase(Locale.US);
        if (!CALL.matcher(call).matches()) return null;
        long hz = freq(get(f, c[4]));
        if (hz <= 0) return null;
        double[] ll = null;
        String grid = get(f, c[1]);
        try {
            if (c[2] >= 0 && c[3] >= 0 && !get(f, c[2]).isEmpty()) {
                ll = new double[]{Double.parseDouble(get(f, c[2])), Double.parseDouble(get(f, c[3]))};
            }
        } catch (NumberFormatException ignored) {
        }
        if (ll == null && GRID.matcher(grid).matches()) ll = Geo.gridToLatLon(grid);
        if (ll == null) return null;
        String mode = (get(f, c[5]) + " " + get(f, c[6])).trim().replaceAll("\\s+", " ").toUpperCase(Locale.US);
        return make(call, hz, ll, GRID.matcher(grid).matches() ? grid.toUpperCase(Locale.US) : "", mode, grid.length() == 4);
    }

    /** A line of columns: the call sign, a grid square, the first frequency, and any mode words. */
    private static Repeater fromTokens(String line) {
        String call = null, grid = null;
        long hz = 0;
        StringBuilder mode = new StringBuilder();
        for (String t : line.split("[\\s,;|]+")) {
            if (t.isEmpty()) continue;
            String u = t.toUpperCase(Locale.US);
            if (call == null && CALL.matcher(u).matches() && !GRID.matcher(u).matches()) {
                call = u;
                continue;
            }
            if (grid == null && GRID.matcher(u).matches()) {
                grid = u;
                continue;
            }
            if (u.matches("(?i)PACKET|VARA|FM|HF|PACTOR[0-9]?|P[1-4]|ARDOP|ROBUST|AX\\.?25")) {
                if (mode.indexOf(u) < 0) mode.append(mode.length() > 0 ? " " : "").append(u);
                continue;
            }
            if (BAUD.contains(u)) {
                if (mode.indexOf(u) < 0) mode.append(mode.length() > 0 ? " " : "").append(u);
                continue;
            }
            if (hz == 0 && NUM.matcher(u).matches()) hz = freq(u);
        }
        if (call == null || grid == null || hz <= 0) return null;
        double[] ll = Geo.gridToLatLon(grid);
        if (ll == null) return null;
        return make(call, hz, ll, grid, mode.toString(), grid.length() == 4);
    }

    /** A frequency in MHz (145.05), kHz (145050, 14105.0) or Hz (145050000), 1.8 MHz to 1.3 GHz; 0 if it isn't one. */
    static long freq(String s) {
        s = s.trim().toLowerCase(Locale.US).replace("mhz", "").replace("khz", "").replace("hz", "").trim();
        if (!NUM.matcher(s).matches() || BAUD.contains(s)) return 0;
        double v = Double.parseDouble(s);
        long hz;
        if (s.contains(".") && v <= 1300) hz = Math.round(v * 1e6);
        else if (v < 1_300_000) hz = Math.round(v * 1e3);
        else hz = Math.round(v);
        return hz >= 1_800_000 && hz <= 1_300_000_000 ? hz : 0;
    }

    private static Repeater make(String call, long hz, double[] ll, String grid, String mode, boolean rough) {
        Repeater r = new Repeater();
        r.winlink = true;
        r.call = call;
        r.outHz = hz;
        r.offHz = 0;
        r.lat = ll[0];
        r.lon = ll[1];
        r.listLat = ll[0];
        r.listLon = ll[1];
        r.city = grid;
        r.mode = mode.isEmpty() ? "WINLINK" : mode;
        r.where = rough ? Repeater.ROUGH : Repeater.GOOD;
        return r;
    }

    private static String get(List<String> f, int i) {
        return i >= 0 && i < f.size() ? f.get(i).trim() : "";
    }

    static List<String> splitCsv(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        boolean q = false;
        char sep = line.indexOf('\t') >= 0 && line.indexOf(',') < 0 ? '\t' : ',';
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (q && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    b.append('"');
                    i++;
                } else q = !q;
            } else if (ch == sep && !q) {
                out.add(b.toString());
                b.setLength(0);
            } else b.append(ch);
        }
        out.add(b.toString());
        return out;
    }
}
