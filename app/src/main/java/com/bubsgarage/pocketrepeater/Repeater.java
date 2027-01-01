package com.bubsgarage.pocketrepeater;

import java.util.Locale;

/** One repeater from the HearHam list (ham), a HearHam GMRS state list or the myGMRS list, or a Winlink access point. */
final class Repeater {
    String call = "";
    String city = "";
    String mode = "";      // as listed, e.g. "FM", "DMR", "FM/Fusion"
    String access = "";    // myGMRS: "Open System", "Permission Required", "Members Only (Paid)"..., "; tone unlisted"
    long outHz;            // what the radio listens on (repeater output)
    long offHz;            // TX = out + off
    int txTone;            // 0 none, under 6700 = DCS code, otherwise CTCSS x 100
    int rxTone;
    double lat, lon;
    boolean fm = true;     // usable on an analog FM radio
    boolean gmrs;
    boolean mine;          // typed in by the user
    boolean winlink;       // a Winlink access point (RMS gateway) from an imported list; mode says how (PACKET 1200, VARA FM)
    String id = "";        // for the user's own repeaters
    String notes = "";     // Winlink: grid, hours, last status, the sysop's comment

    double agl = Double.NaN;   // antenna height above the ground in metres, when the listing's text gives it
    /** How far to trust the location: a GMRS town centre is ROUGH; a point many listings share, or a rounded one, is worth a CHECK. */
    int where;
    static final int GOOD = 0, CHECK = 1, ROUGH = 2;
    double listLat, listLon;   // as listed, before the user set the exact spot
    boolean spot;              // the user set the exact spot

    // filled in by a search
    double km;
    double bearing;

    String key() {
        if (mine) return "M|" + id;
        if (winlink) return "W|" + call + "|" + outHz;
        // myGMRS has some same-name repeaters on one frequency in different towns
        return (gmrs ? "G|" : "H|") + call + "|" + outHz + (access.isEmpty() ? "" : "|" + city);
    }

    /** Names this listing at its listed place: some share a call and frequency in different towns. */
    String spotKey() {
        return key() + "@" + String.format(Locale.US, "%.3f,%.3f", listLat, listLon);
    }

    boolean hasLoc() {
        return !Double.isNaN(lat) && !Double.isNaN(lon);
    }

    long txHz() {
        return outHz + offHz;
    }

    String band() {
        double m = outHz / 1e6;
        if (gmrs || (m >= 462 && m < 468)) return "GMRS";
        if (m >= 144 && m < 148) return "2M";
        if (m >= 219 && m < 225) return "1.25M";
        if (m >= 420 && m < 450) return "70CM";
        if (m >= 50 && m < 54) return "6M";
        if (m >= 28 && m < 30) return "10M";
        if (m >= 902 && m < 928) return "33CM";
        return "OTHER";
    }

    String freq() {
        return String.format(Locale.US, "%.3f", outHz / 1e6);
    }

    String offset() {
        if (offHz == 0) return "simplx";
        return String.format(Locale.US, "%+.3f", offHz / 1e6);
    }

    String tone() {
        String t = Channel.subAudio(txTone);
        if (t.isEmpty()) return "";
        return txTone < 6700 ? t : "T" + t;
    }

    /** Where it is: the listed town, or its grid square if the list has no town. */
    String place() {
        if (!city.trim().isEmpty()) return city.trim();
        return hasLoc() ? Geo.grid(lat, lon) : "no location";
    }

    /** True if a name fits the radio: 1-10 plain characters (letters, numbers, symbols, spaces). */
    static boolean validName(String n) {
        return n != null && !n.trim().isEmpty() && n.trim().length() <= 10 && n.matches("[\\x20-\\x7E]+");
    }

    /** Name for the radio's 10-byte channel name. */
    String channelName() {
        String n = call.isEmpty() ? city : call;
        n = n.replaceAll("[^\\x20-\\x7E]", "").trim();
        return n.length() > 10 ? n.substring(0, 10) : n;
    }

    /** Short tag for the list: "" for open systems. */
    String accessTag() {
        String a = access.toLowerCase(Locale.US);
        String t = a.contains("paid") ? "PAID" : a.contains("members") ? "MEMBERS" : a.contains("permission") ? "ASK"
                : a.contains("react") ? "REACT" : a.contains("travel") ? "TRAVELERS" : "";
        if (a.contains("tone unlisted")) t = t.isEmpty() ? "TONE?" : t + " TONE?";
        return t;
    }
}
