package com.bubsgarage.pocketrepeater;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Favorite repeaters. They're kept apart from the marks (marks are for the next push to the radio; favorites are the
 * ones you come back to). Each favorite is saved by its key with a short note of what it was: the kind of list, call
 * sign, frequency and spot. When a list update changes a key (a GMRS town renamed, say), the note finds it again by
 * call sign and frequency near the old spot. Pure Java.
 */
final class Favorites {
    private Favorites() {
    }

    /** How far a favorite's listing may move in an update and still be the same repeater. */
    static final double SAME_KM = 60;

    /** kind, call, listen Hz, lat, lon, town: tab-separated. */
    static String note(Repeater r) {
        return kind(r) + "\t" + r.call + "\t" + r.outHz + "\t"
                + (r.hasLoc() ? String.format(Locale.US, "%.5f\t%.5f", r.listLat != 0 || r.listLon != 0 ? r.listLat : r.lat,
                r.listLat != 0 || r.listLon != 0 ? r.listLon : r.lon) : "\t")
                + "\t" + r.city.replace('\t', ' ');
    }

    static String kind(Repeater r) {
        return r.mine ? "M" : r.winlink ? "W" : r.gmrs ? "G" : "H";
    }

    /** The call sign a note names, for showing a favorite that isn't in the lists any more. */
    static String call(String note) {
        String[] f = split(note);
        return f.length > 1 ? f[1] : "";
    }

    static long hz(String note) {
        String[] f = split(note);
        try {
            return f.length > 2 ? Long.parseLong(f[2]) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * The listing a favorite points at now: the one with its key, or else one of the same kind with the same call
     * sign and frequency, nearest the saved spot (within SAME_KM). Null when it's gone from the lists.
     */
    static Repeater find(String key, String note, Function<String, Repeater> byKey, List<Repeater> sameKind) {
        Repeater r = byKey.apply(key);
        if (r != null) return r;
        String[] f = split(note);
        if (f.length < 3 || f[0].equals("M")) return null;       // the user's own keep their id
        long hz;
        try {
            hz = Long.parseLong(f[2]);
        } catch (NumberFormatException e) {
            return null;
        }
        double lat = Double.NaN, lon = Double.NaN;
        try {
            if (f.length > 4 && !f[3].isEmpty()) {
                lat = Double.parseDouble(f[3]);
                lon = Double.parseDouble(f[4]);
            }
        } catch (NumberFormatException ignored) {
        }
        Repeater best = null;
        double bd = Double.MAX_VALUE;
        synchronized (sameKind) {
            for (Repeater x : sameKind) {
                if (x.outHz != hz || !x.call.equalsIgnoreCase(f[1]) || !kind(x).equals(f[0])) continue;
                double d = Double.isNaN(lat) || !x.hasLoc() ? 0 : Geo.km(lat, lon, x.listLat != 0 || x.listLon != 0 ? x.listLat : x.lat,
                        x.listLat != 0 || x.listLon != 0 ? x.listLon : x.lon);
                if (d <= SAME_KM && d < bd) {
                    bd = d;
                    best = x;
                }
            }
        }
        return best;
    }

    private static String[] split(String note) {
        return note == null ? new String[0] : note.split("\t", -1);
    }
}
