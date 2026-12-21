package com.bubsgarage.pocketrepeater;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Channel names from the repeater's town and band, like "ESCNDDO 2M" or "S MARCOS 70": the band always fits at the
 * end, and the town is shortened as little as it can be to fit the radio's 10 characters.
 */
final class AutoName {
    private AutoName() {
    }

    static final int MAX = 10;

    private static final Map<String, String> WORD = new HashMap<>();
    private static final Map<String, String> TOWN = new HashMap<>();

    static {
        String[] w = {"SAN", "S", "SANTA", "STA", "SAINT", "ST", "SAINTE", "STE", "MOUNT", "MT", "MOUNTAIN", "MTN",
                "FORT", "FT", "NORTH", "N", "SOUTH", "S", "EAST", "E", "WEST", "W", "LAKE", "LK", "BEACH", "BCH",
                "SPRINGS", "SPGS", "SPRING", "SPG", "VALLEY", "VLY", "CITY", "CY", "HEIGHTS", "HTS", "PARK", "PK",
                "POINT", "PT", "PORT", "PT", "HILLS", "HLS", "HILL", "HL", "CENTER", "CTR", "JUNCTION", "JCT",
                "VILLAGE", "VLG", "ISLAND", "IS", "RIVER", "RIV", "CREEK", "CK", "GROVE", "GRV", "FALLS", "FLS",
                "HARBOR", "HBR", "MESA", "MESA", "RANCHO", "RCHO", "PEAK", "PK", "CANYON", "CYN", "GLEN", "GLN"};
        for (int i = 0; i < w.length; i += 2) WORD.put(w[i], w[i + 1]);
        String[] t = {"LOS ANGELES", "LA", "SAN FRANCISCO", "SF", "NEW YORK", "NYC", "NEW YORK CITY", "NYC",
                "SALT LAKE CITY", "SLC", "LAS VEGAS", "VEGAS", "WASHINGTON DC", "DC", "OKLAHOMA CITY", "OKC",
                "KANSAS CITY", "KC", "NEW ORLEANS", "NOLA", "SAN LUIS OBISPO", "SLO", "SAN BERNARDINO", "SB",
                "SANTA BARBARA", "SB", "PALM SPRINGS", "PALM SPGS"};
        for (int i = 0; i < t.length; i += 2) TOWN.put(t[i], t[i + 1]);
    }

    /** What goes after the town: 2M, 70, 220, 6M, 10M, 33, GM; nothing for other bands. */
    static String suffix(String band) {
        switch (band) {
            case "2M": return "2M";
            case "70CM": return "70";
            case "1.25M": return "220";
            case "6M": return "6M";
            case "10M": return "10M";
            case "33CM": return "33";
            case "GMRS": return "GM";
            default: return "";
        }
    }

    /** The name for a repeater in town (may include ", ST") on band (Repeater.band()). "" if there's no town. */
    static String name(String town, String band) {
        String sfx = suffix(band);
        String t = town == null ? "" : town;
        int comma = t.indexOf(',');
        if (comma >= 0) t = t.substring(0, comma);
        t = t.toUpperCase(Locale.US).replaceAll("[^A-Z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) return "";
        int room = sfx.isEmpty() ? MAX : MAX - sfx.length() - 1;
        String s = shorten(t, room);
        return sfx.isEmpty() ? s : s + " " + sfx;
    }

    /** Shortens a town to at most room characters, keeping as much of it readable as it can. */
    static String shorten(String t, int room) {
        if (t.length() <= room) return t;
        String known = TOWN.get(t);
        if (known != null && known.length() <= room) return known;
        List<String> words = new ArrayList<>();
        for (String x : t.split(" ")) words.add(x);
        // 1. common abbreviations: SAN -> S, MOUNT -> MT, SPRINGS -> SPGS...
        List<String> ab = new ArrayList<>();
        for (int i = 0; i < words.size(); i++) {
            String a = WORD.get(words.get(i));
            // keep a word that is the whole name's last word when abbreviating it would leave only letters like "S"
            ab.add(a != null ? a : words.get(i));
        }
        String s = String.join(" ", ab);
        if (s.length() <= room) return s;
        // 2. no spaces
        s = String.join("", ab);
        if (s.length() <= room) return s;
        // 3. three or more words: initials (SAN LUIS OBISPO -> SLO)
        if (words.size() >= 3) {
            StringBuilder in = new StringBuilder();
            for (String x : words) in.append(x.charAt(0));
            if (in.length() <= room) return in.toString();
        }
        // 4. drop vowels one at a time, from the end of the longest word, never its first or last letter
        List<String> dv = new ArrayList<>(ab);
        while (true) {
            int longest = -1;
            for (int k = 0; k < dv.size(); k++) {
                if (dropVowel(dv.get(k)) == null) continue;
                if (longest < 0 || dv.get(k).length() > dv.get(longest).length()) longest = k;
            }
            if (longest < 0) break;
            dv.set(longest, dropVowel(dv.get(longest)));
            s = String.join(" ", dv);
            if (s.length() <= room) return s;
            s = String.join("", dv);
            if (s.length() <= room) return s;
        }
        s = String.join("", dv);
        // 5. cut it
        return s.substring(0, room);
    }

    /** The word without its last vowel that isn't its first or last letter, or null if there's none. */
    private static String dropVowel(String w) {
        for (int k = w.length() - 2; k >= 1; k--) {
            if ("AEIOU".indexOf(w.charAt(k)) >= 0) return w.substring(0, k) + w.substring(k + 1);
        }
        return null;
    }
}
