package com.bubsgarage.pocketrepeater;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads the CSV files CHIRP saves, written from CHIRP's own description of the columns
 * (https://chirpmyradio.com/projects/chirp/wiki/MemoryEditorColumns). No CHIRP code is used. No Android code either.
 */
final class ChirpCsv {
    private ChirpCsv() {}

    static final class Row {
        int line;                       // in the file
        String number = "";             // CHIRP's Location
        String fileName = "";           // the whole name, as in the file
        String name = "";               // the one for the radio, up to 10 characters
        long rxHz, txHz;
        boolean rxOnly;
        boolean txOffByUser;            // turned off in the preview
        int txSub, rxSub;
        boolean wide = true, scan = true, am;
        String power = "H";
        String problem = "";            // why the radio can't use it, or empty
        final List<String> notes = new ArrayList<>();   // things that changed on the way in
        boolean ticked;
        String added = "";              // "G2" once it's been put in the editor

        boolean usable() {
            return problem.isEmpty();
        }

        boolean receiveOnly() {
            return rxOnly || txOffByUser;
        }

        /** It would transmit, and not on a ham band. */
        boolean outsideHam() {
            return usable() && !receiveOnly() && !Fit.ham(txHz);
        }

        boolean isRepeater() {
            return usable() && !rxOnly && txHz != rxHz;
        }

        void putIn(Channel c) {
            boolean ro = receiveOnly();
            c.programFull(name, rxHz, ro ? rxHz : txHz, ro ? 0 : txSub, rxSub, wide, power, scan, ro, am);
        }
    }

    static final int MAX_BYTES = 2_000_000;

    /** What a channel needs from the file, checked against what the radio tunes. Throws with a plain reason if it isn't a CHIRP CSV. */
    static List<Row> read(String text, List<Proto.Band> bands, boolean medium) {
        List<Integer> lines = new ArrayList<>();
        List<List<String>> table = table(text, lines);
        int h = 0;
        while (h < table.size() && !has(table.get(h), "frequency")) h++;
        if (h == table.size()) throw new IllegalArgumentException("This isn't a CHIRP CSV: it has no Frequency column.");
        Map<String, Integer> col = new HashMap<>();
        List<String> head = table.get(h);
        for (int i = 0; i < head.size(); i++) col.putIfAbsent(head.get(i).trim().toLowerCase(Locale.US), i);
        if (!col.containsKey("duplex") || !col.containsKey("name")) {
            throw new IllegalArgumentException("This isn't a CHIRP CSV: the Name or Duplex column is missing.");
        }
        List<Row> out = new ArrayList<>();
        for (int i = h + 1; i < table.size(); i++) {
            List<String> f = table.get(i);
            Row r = new Row();
            r.line = lines.get(i);
            r.number = get(f, col, "location");
            r.fileName = get(f, col, "name");
            String freq = get(f, col, "frequency");
            if (freq.isEmpty() && r.fileName.isEmpty()) continue;       // an empty memory
            r.problem = fill(r, f, col, freq, bands, medium);
            out.add(r);
        }
        if (out.isEmpty()) throw new IllegalArgumentException("There are no channels in this file.");
        nameAll(out);
        for (Row r : out) r.ticked = r.usable();
        return out;
    }

    /** Fills r in. Returns why the radio can't use it, or "". */
    private static String fill(Row r, List<String> f, Map<String, Integer> col, String freq, List<Proto.Band> bands, boolean medium) {
        r.rxHz = hz(freq);
        if (r.rxHz <= 0) return freq.isEmpty() ? "no frequency" : "\"" + cut(freq) + "\" isn't a frequency";

        String mode = get(f, col, "mode").toUpperCase(Locale.US);
        r.am = Fit.air(r.rxHz);
        switch (mode) {
            case "":
            case "FM":
            case "AUTO":
                break;
            case "NFM":
                r.wide = false;
                break;
            case "AM":
                if (!r.am) return "AM only works on the aircraft band";
                break;
            case "WFM":
                return "broadcast FM (WFM) can't go in a channel";
            case "USB":
            case "LSB":
            case "CW":
            case "NAM":
                return mode + " isn't a mode this radio has";
            default:
                return cut(mode) + " isn't analog FM";
        }
        if (r.am && (mode.equals("FM") || mode.equals("NFM"))) return "FM on the aircraft band, which is AM";
        if (!Fit.rx(bands, r.rxHz, r.am)) return "the radio can't tune " + Channel.mhz(r.rxHz);

        String duplex = get(f, col, "duplex").toLowerCase(Locale.US);
        String offText = get(f, col, "offset");
        long off = hz(offText);
        switch (duplex) {
            case "":
            case "(none)":
                r.txHz = r.rxHz;
                break;
            case "+":
            case "-":
                if (off < 0) return offText.isEmpty() ? "no offset" : "\"" + cut(offText) + "\" isn't an offset";
                r.txHz = duplex.equals("+") ? r.rxHz + off : r.rxHz - off;
                break;
            case "split":
                if (off <= 0) return "split, but no transmit frequency";
                r.txHz = off;
                break;
            case "off":
                r.txHz = r.rxHz;
                r.rxOnly = true;
                break;
            default:
                return "Duplex \"" + cut(duplex) + "\" isn't one CHIRP uses";
        }
        if (r.am) r.rxOnly = true;
        else if (!r.rxOnly && !Fit.tx(bands, r.txHz)) {
            r.rxOnly = true;
            r.notes.add("receive only: the radio can't transmit on " + Channel.mhz(r.txHz));
        }

        String bad = tones(r, f, col);
        if (!bad.isEmpty()) return bad;
        if (r.am) r.txSub = r.rxSub = 0;
        if (r.rxOnly) r.txSub = 0;

        String skip = get(f, col, "skip").toUpperCase(Locale.US);
        if (skip.equals("S")) r.scan = false;
        else if (skip.equals("P")) r.notes.add("priority scan isn't supported: scans normally");

        String p = get(f, col, "power");
        double w = watts(p);
        if (!Double.isNaN(w)) r.power = Fit.power(w, medium);
        else if (p.toUpperCase(Locale.US).startsWith("L")) r.power = "L";
        else if (p.toUpperCase(Locale.US).startsWith("M")) r.power = medium ? "M" : "H";
        else if (!p.isEmpty() && !p.toUpperCase(Locale.US).startsWith("H")) r.notes.add("power \"" + cut(p) + "\" not understood: set to high");
        return "";
    }

    private static final int NONE = 0, TONE = 1, DCS = 2;

    private static String tones(Row r, List<String> f, Map<String, Integer> col) {
        String mode = get(f, col, "tone").toUpperCase(Locale.US);
        String t = get(f, col, "rtonefreq"), sql = get(f, col, "ctonefreq");
        String code = get(f, col, "dtcscode"), rxCode = get(f, col, "rxdtcscode");
        int tx, rx;
        String txVal, rxVal;
        switch (mode) {
            case "":
            case "NONE":
            case "(NONE)":
                return "";
            case "TONE":
                tx = TONE; rx = NONE; txVal = t; rxVal = "";
                break;
            case "TSQL":
                tx = TONE; rx = TONE; txVal = sql; rxVal = sql;
                break;
            case "DTCS":
                tx = DCS; rx = DCS; txVal = code; rxVal = code;
                break;
            case "CROSS": {
                String cross = get(f, col, "crossmode").toUpperCase(Locale.US);
                int at = cross.indexOf("->");
                if (at < 0) return "cross tone mode \"" + cut(cross) + "\" isn't one CHIRP uses";
                tx = kind(cross.substring(0, at));
                rx = kind(cross.substring(at + 2));
                if (tx < 0 || rx < 0) return "cross tone mode \"" + cut(cross) + "\" isn't one the app can set";
                txVal = tx == DCS ? code : t;
                rxVal = rx == DCS ? (rxCode.isEmpty() ? code : rxCode) : sql;
                break;
            }
            default:
                return "tone mode \"" + cut(mode) + "\" isn't one the app can set";
        }
        String pol = get(f, col, "dtcspolarity").toUpperCase(Locale.US);
        boolean txRev = tx == DCS && pol.length() > 0 && pol.charAt(0) == 'R', rxRev = rx == DCS && pol.length() > 1 && pol.charAt(1) == 'R';
        if ((txRev && !r.rxOnly) || rxRev) return "reversed DCS, which the app can't set";
        if (tx != NONE && !r.rxOnly) {
            r.txSub = sub(tx, txVal);
            if (r.txSub == 0) return badTone(tx, txVal);
        }
        if (rx != NONE) {
            r.rxSub = sub(rx, rxVal);
            if (r.rxSub == 0) return badTone(rx, rxVal);
        }
        return "";
    }

    private static int kind(String s) {
        switch (s.trim()) {
            case "": return NONE;
            case "TONE": return TONE;
            case "DTCS": return DCS;
            default: return -1;
        }
    }

    private static String badTone(int kind, String v) {
        return (kind == DCS ? "DCS code" : "tone") + (v.isEmpty() ? " is missing" : " \"" + cut(v) + "\" isn't a standard one");
    }

    /** The app's sub-audio value, or 0 if it isn't a tone or code the radio can have. */
    private static int sub(int kind, String v) {
        try {
            if (kind == DCS) {
                int c = Integer.parseInt(v);
                return Arrays.binarySearch(Uv5rMini.DCS, c) >= 0 ? c : 0;
            }
            double d = Double.parseDouble(v);
            return d >= 67 && d <= 254.1 ? (int) Math.round(d * 10) * 10 : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** MHz text to Hz, exactly. -1 if it isn't a number. */
    static long hz(String s) {
        try {
            BigDecimal d = new BigDecimal(s.trim());
            if (d.signum() < 0 || d.compareTo(new BigDecimal(100_000)) > 0) return -1;
            return d.movePointRight(6).setScale(0, java.math.RoundingMode.HALF_UP).longValue();
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** "5.0W", "500mW" or "50"; NaN if it's something else. */
    static double watts(String s) {
        String t = s.trim().toUpperCase(Locale.US).replace(" ", "");
        double k = 1;
        if (t.endsWith("MW")) {
            k = 0.001;
            t = t.substring(0, t.length() - 2);
        } else if (t.endsWith("W")) {
            t = t.substring(0, t.length() - 1);
        }
        if (!t.matches("\\d+(\\.\\d+)?|\\.\\d+")) return Double.NaN;
        return Double.parseDouble(t) * k;
    }

    // ---------------------------------------------------------------- names

    private static void nameAll(List<Row> rows) {
        Set<String> used = new HashSet<>();
        for (Row r : rows) if (r.usable() && shorten(r.fileName).equals(r.fileName)) used.add(r.fileName);
        for (Row r : rows) {
            String n = shorten(r.fileName);
            if (r.usable() && !n.isEmpty() && !n.equals(r.fileName)) {
                // two long names can end up the same: tell them apart with a number
                String base = n;
                for (int k = 2; !used.add(n) && k < 100; k++) {
                    String tail = String.valueOf(k);
                    n = base.substring(0, Math.min(base.length(), 10 - tail.length())) + tail;
                }
            }
            r.name = n;
        }
    }

    /** Fits a name in the radio's 10 characters: plain characters only, then spaces go, then vowels from the end, then the end. */
    static String shorten(String s) {
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .replaceAll("[^\\x20-\\x7E]", "").replaceAll("\\s+", " ").trim();
        if (n.length() <= 10) return n;
        n = n.replaceAll("[ ._-]", "");
        for (int i = n.length() - 1; i > 0 && n.length() > 10; i--) {
            boolean inWord = Character.isLetter(n.charAt(i - 1))
                    && !(Character.isUpperCase(n.charAt(i)) && Character.isLowerCase(n.charAt(i - 1)));
            if ("aeiouAEIOU".indexOf(n.charAt(i)) >= 0 && inWord) n = n.substring(0, i) + n.substring(i + 1);
        }
        return n.length() > 10 ? n.substring(0, 10) : n;
    }

    // ---------------------------------------------------------------- the file

    private static String get(List<String> f, Map<String, Integer> col, String name) {
        Integer i = col.get(name);
        return i == null || i >= f.size() ? "" : f.get(i).trim();
    }

    private static boolean has(List<String> f, String name) {
        for (String s : f) if (s.trim().equalsIgnoreCase(name)) return true;
        return false;
    }

    private static String cut(String s) {
        return s.length() > 14 ? s.substring(0, 14) + "…" : s;
    }

    /** Splits a CSV: quotes, commas and line breaks inside quotes, any line ending. Semicolons too, if that's what the first line has. */
    static List<List<String>> table(String text, List<Integer> lines) {
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        int nl = text.indexOf('\n');
        String first = nl < 0 ? text : text.substring(0, nl);
        char sep = first.indexOf(',') < 0 && first.indexOf(';') >= 0 ? ';' : ',';
        List<List<String>> out = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        int line = 1, start = 1;
        for (int i = 0; i <= text.length(); i++) {
            char c = i < text.length() ? text.charAt(i) : '\n';
            if (quoted && i < text.length()) {
                if (c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    if (c == '\n') line++;
                    cell.append(c);
                }
            } else if (c == '"' && cell.length() == 0) {
                quoted = true;
            } else if (c == sep) {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString());
                cell.setLength(0);
                boolean any = false;
                for (String s : row) if (!s.trim().isEmpty()) any = true;
                if (any) {
                    out.add(row);
                    lines.add(start);
                }
                row = new ArrayList<>();
                line++;
                start = line;
            } else {
                cell.append(c);
            }
        }
        return out;
    }
}
