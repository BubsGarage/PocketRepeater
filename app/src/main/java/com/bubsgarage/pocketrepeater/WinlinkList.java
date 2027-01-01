package com.bubsgarage.pocketrepeater;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads a list of Winlink access points (RMS gateways) that the user downloaded: Winlink's channel list from
 * winlink.org, Pat's "rmslist" output, or a CSV with headers. Each line needs a call sign, a grid square (or
 * latitude and longitude) and a frequency; the mode (packet 1200, VARA FM...) is kept when it's there. Pure Java.
 */
final class WinlinkList {
    private WinlinkList() {
    }

    private static final Pattern CALL = Pattern.compile("(?i)^[A-Z0-9]{1,3}[0-9][A-Z0-9]{0,3}[A-Z](-[0-9]{1,2})?$");
    private static final Pattern GRID = Pattern.compile("(?i)^[A-R]{2}[0-9]{2}([A-X]{2})?$");
    private static final Pattern NUM = Pattern.compile("^[0-9]+(\\.[0-9]+)?$");
    private static final Set<String> BAUD = new HashSet<>(java.util.Arrays.asList("300", "1200", "2400", "4800", "9600", "19200", "38400"));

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
