package com.bubsgarage.pocketrepeater;

import java.util.ArrayList;
import java.util.List;

/**
 * Ready-made channels, for filling empty slots in one step. Every frequency is from its official list:
 * <pre>
 * FRS / GMRS    47 CFR 95 subparts B and E
 * MURS          47 CFR 95.2763 (channels) and 95.2773 (bandwidth)
 * NOAA weather  National Weather Service, https://www.weather.gov/nwr/
 * Marine VHF    U.S. Coast Guard Navigation Center, https://www.navcen.uscg.gov/us-vhf-channel-information
 * Ham calling   ARRL band plan, https://www.arrl.org/band-plan (223.500: ARRL's VHF Field Day guide)
 * FM satellites AMSAT's FM Satellite Frequency Summary, https://www.amsat.org/fm-satellite-frequency-summary/
 *               (the list of SAT_LIST_DATE) and its status page, https://status.amsat.org
 * </pre>
 */
final class StandardChannels {
    private StandardChannels() {
    }

    static final class Ch {
        final String name;
        final long rxHz, txHz;
        final boolean wide;
        final String power;   // "H" or "L"
        final boolean rxOnly;
        final String note;    // what it's for, shown when picking
        final int txTone, rxTone;   // CTCSS x 100, 0 = none

        Ch(String name, long rxHz, long txHz, boolean wide, String power) {
            this(name, rxHz, txHz, wide, power, false, "");
        }

        Ch(String name, long rxHz, long txHz, boolean wide, String power, boolean rxOnly, String note) {
            this(name, rxHz, txHz, wide, power, rxOnly, note, 0, 0);
        }

        Ch(String name, long rxHz, long txHz, boolean wide, String power, boolean rxOnly, String note, int txTone, int rxTone) {
            this.txTone = txTone;
            this.rxTone = rxTone;
            this.name = name;
            this.rxHz = rxHz;
            this.txHz = txHz;
            this.wide = wide;
            this.power = power;
            this.rxOnly = rxOnly;
            this.note = note;
        }
    }

    /** A set to pick from. */
    static final class Group {
        final String title, info;
        final List<Ch> channels;
        final boolean frsGmrs;      // some radios have these built in

        Group(String title, String info, List<Ch> channels, boolean frsGmrs) {
            this.title = title;
            this.info = info;
            this.channels = channels;
            this.frsGmrs = frsGmrs;
        }
    }

    static List<Group> all() {
        List<Group> l = new ArrayList<>();
        l.add(new Group("NOAA weather", "The seven NOAA Weather Radio frequencies. Receive only.", weather(), false));
        l.add(new Group("Ham calling", "The national FM calling frequencies your radio can tune.", calling(), false));
        l.add(new Group("MURS", "The five MURS channels, transmit on at high power. 1-3 are narrow. "
                + "The FCC's MURS limit is 2 watts: Edit has Low.", murs(), false));
        l.add(new Group("Marine: common", "The marine channels boaters use most. Transmit is on, at low power.", marineCommon(), false));
        l.add(new Group("Marine: the rest", "The other marine voice channels. Transmit is on at low power, except "
                + "15 and the Coast Guard and government channels, which are receive only. The marine operator "
                + "channels transmit on the ship side.", marineRest(), false));
        l.add(new Group("FRS/GMRS 1-22", "Simplex. 8-14 go in narrow at low power (half a watt is the limit there).", simplex(), true));
        l.add(new Group("GMRS repeaters 15R-22R", "Transmit is 5 MHz up. They have no tone: add it with Edit.", repeaters(), true));
        String how = "From AMSAT's list of " + SAT_LIST_DATE + ". Each satellite has " + SAT_STEPS + " channels for the Doppler "
                + "shift on 70 cm: 1 as it rises to " + SAT_STEPS + " as it sets. HELP > FM satellites says how to work a pass.";
        l.add(new Group("FM satellites: SO-50, AO-123, ISS", how, satellitesBusy(), false));
        l.add(new Group("FM satellites: RS95S, SO-131, IO-86, AO-91", how + " AO-91 is the other way round: transmit 70 cm, "
                + "receive 2 m.", satellitesMore(), false));
        return l;
    }

    /**
     * Channels 1-22, shared by FRS and GMRS. 8-14 are narrow and limited to half a watt, so they go in at low power;
     * the rest go in wide at high power.
     */
    static List<Ch> simplex() {
        List<Ch> l = new ArrayList<>();
        for (int n = 1; n <= 22; n++) {
            long hz = n <= 7 ? 462_562_500L + (n - 1) * 25_000L
                    : n <= 14 ? 467_562_500L + (n - 8) * 25_000L
                    : 462_550_000L + (n - 15) * 25_000L;
            boolean interstitial = n >= 8 && n <= 14;
            l.add(new Ch("FRS " + n, hz, hz, !interstitial, interstitial ? "L" : "H"));
        }
        return l;
    }

    /** GMRS repeater channels 15R-22R: listen on 462.550-462.725, transmit 5 MHz higher. No tone: add it with Edit. */
    static List<Ch> repeaters() {
        List<Ch> l = new ArrayList<>();
        for (int n = 15; n <= 22; n++) {
            long hz = 462_550_000L + (n - 15) * 25_000L;
            l.add(new Ch("GMRS " + n + "R", hz, hz + 5_000_000L, true, "H"));
        }
        return l;
    }

    static List<Ch> weather() {
        List<Ch> l = new ArrayList<>();
        for (int k = 0; k < 7; k++) {
            long hz = 162_400_000L + k * 25_000L;
            l.add(new Ch("WX " + Channel.mhz(hz).substring(0, 7), hz, hz, true, "L", true, "NOAA Weather Radio"));
        }
        return l;
    }

    static List<Ch> calling() {
        List<Ch> l = new ArrayList<>();
        l.add(ham("CALL 2M", 146_520_000L, "2 m calling"));
        l.add(ham("CALL 70CM", 446_000_000L, "70 cm calling"));
        l.add(ham("CALL 220", 223_500_000L, "1.25 m calling"));
        l.add(ham("CALL 6M", 52_525_000L, "6 m primary FM simplex"));
        l.add(ham("CALL 33CM", 927_500_000L, "33 cm calling"));
        return l;
    }

    private static Ch ham(String name, long hz, String note) {
        return new Ch(name, hz, hz, true, "H", false, note);
    }

    /** 1-3 are limited to 11.25 kHz of bandwidth (narrow); 4 and 5 may use 20 kHz (wide). */
    static List<Ch> murs() {
        long[] hz = {151_820_000L, 151_880_000L, 151_940_000L, 154_570_000L, 154_600_000L};
        String[] note = {"", "", "", "Blue Dot", "Green Dot"};
        List<Ch> l = new ArrayList<>();
        for (int i = 0; i < 5; i++) l.add(new Ch("MURS " + (i + 1), hz[i], hz[i], i > 2, "H", false, note[i]));
        return l;
    }

    // channel, what a ship listens on in kHz, use. The four-digit names (1022) are the current ones; boaters say 22A.
    private static final Object[][] COMMON = {
            {"16", 156_800, "Distress, safety and calling"},
            {"09", 156_450, "Boater calling"},
            {"13", 156_650, "Bridge to bridge, navigation safety"},
            {"22A", 157_100, "Coast Guard and safety broadcasts"},
            {"06", 156_300, "Intership safety"},
            {"68", 156_425, "Non-commercial"},
            {"69", 156_475, "Non-commercial"},
            {"71", 156_575, "Non-commercial"},
            {"72", 156_625, "Non-commercial, ship to ship"},
            {"78A", 156_925, "Non-commercial"},
            {"67", 156_375, "Commercial, ship to ship"},
            {"08", 156_400, "Commercial, ship to ship"},
            {"10", 156_500, "Commercial"},
            {"12", 156_600, "Port operations, vessel traffic"},
            {"14", 156_700, "Port operations, vessel traffic"},
            {"73", 156_675, "Port operations"},
            {"74", 156_725, "Port operations"},
            {"77", 156_875, "Port operations, ship to ship"},
            {"79A", 156_975, "Commercial"},
            {"80A", 157_025, "Commercial"},
    };
    private static final Object[][] REST = {
            {"01A", 156_050, "New Orleans, lower Mississippi"},
            {"05A", 156_250, "Houston, New Orleans, Seattle"},
            {"07A", 156_350, "Commercial"},
            {"11", 156_550, "Commercial, vessel traffic"},
            {"15", 156_750, "Environmental"},
            {"17", 156_850, "State and local government"},
            {"18A", 156_900, "Commercial"},
            {"19A", 156_950, "Commercial"},
            {"20", 161_600, "Port operations, shore side"},
            {"20A", 157_000, "Port operations"},
            {"21A", 157_050, "Coast Guard only"},
            {"23A", 157_150, "Coast Guard only"},
            {"24", 161_800, "Marine operator, shore side"},
            {"25", 161_850, "Marine operator, shore side"},
            {"26", 161_900, "Marine operator, shore side"},
            {"27", 161_950, "Marine operator, shore side"},
            {"28", 162_000, "Marine operator, shore side"},
            {"63A", 156_175, "New Orleans, lower Mississippi"},
            {"65A", 156_275, "Port operations"},
            {"66A", 156_325, "Port operations"},
            {"81A", 157_075, "U.S. Government only"},
            {"82A", 157_125, "U.S. Government only"},
            {"83A", 157_175, "Coast Guard only"},
            {"84", 161_825, "Marine operator, shore side"},
            {"85", 161_875, "Marine operator, shore side"},
            {"86", 161_925, "Marine operator, shore side"},
            {"87", 157_375, "Marine operator"},
            {"88", 157_425, "Commercial, ship to ship"},
    };

    static List<Ch> marineCommon() {
        return marine(COMMON);
    }

    /** Everything else with voice. 70 and the two AIS channels carry only data, so they're left out. */
    static List<Ch> marineRest() {
        return marine(REST);
    }

    /** Receive only: 15 by the rules (EPIRBs), the rest are for the Coast Guard or the U.S. government. */
    static final java.util.Set<String> MARINE_LISTEN = new java.util.HashSet<>(java.util.Arrays.asList(
            "15", "21A", "23A", "81A", "82A", "83A"));

    /** The duplex channels: what a ship transmits on, in kHz (the Coast Guard's table). */
    private static final java.util.Map<String, Integer> MARINE_SHIP_TX = new java.util.HashMap<>();

    static {
        Object[][] d = {{"20", 157_000}, {"24", 157_200}, {"25", 157_250}, {"26", 157_300}, {"27", 157_350},
                {"28", 157_400}, {"84", 157_225}, {"85", 157_275}, {"86", 157_325}};
        for (Object[] x : d) MARINE_SHIP_TX.put((String) x[0], (Integer) x[1]);
    }

    private static List<Ch> marine(Object[][] t) {
        List<Ch> l = new ArrayList<>();
        for (Object[] r : t) {
            String n = (String) r[0];
            long rx = (Integer) r[1] * 1000L;
            Integer ship = MARINE_SHIP_TX.get(n);
            long tx = ship == null ? rx : ship * 1000L;
            l.add(new Ch("MAR " + n, rx, tx, true, "L", MARINE_LISTEN.contains(n), (String) r[2]));
        }
        return l;
    }

    // ---------------------------------------------------------------- FM satellites

    /** The date on AMSAT's FM Satellite Frequency Summary these come from. */
    static final String SAT_LIST_DATE = "Dec 17 2026";
    static final int SAT_STEPS = 5;
    /** Doppler on 70 cm is about +/-10 kHz over a low-orbit pass; 5 kHz steps cover it. */
    static final long SAT_STEP_HZ = 5_000L;

    /**
     * The FM satellites AMSAT lists as working. Left out: PO-101 ("appears to be failing"), the TEVEL2 satellites
     * (listed as unreliable), CAS-3H (no set schedule) and SO-132 (its uplink is on 10 m, which these radios can't
     * transmit on).
     */
    static List<Ch> satellites() {
        List<Ch> l = satellitesBusy();
        l.addAll(satellitesMore());
        return l;
    }

    /** The busiest ones, that most people start with. */
    static List<Ch> satellitesBusy() {
        List<Ch> l = new ArrayList<>();
        // name, uplink, uplink tone, downlink, note
        sat(l, "SO50", 145_850_000L, 6700, 436_795_000L, "SO-50. 67.0 tone. Arm it first: SO50 ARM");
        l.add(new Ch("SO50 ARM", 436_795_000L, 145_850_000L, true, "H", false,
                "Hold PTT 2 s with this 74.4 tone to start SO-50's timer", 7440, 0));
        sat(l, "AO123", 145_850_000L, 6700, 435_400_000L, "AO-123. 67.0 tone");
        sat(l, "ISS", 145_990_000L, 6700, 437_800_000L, "ISS voice repeater. 67.0 tone");
        l.add(new Ch("ISS VOICE", 145_800_000L, 145_800_000L, true, "H", true, "ISS downlink: school contacts, SSTV. Listen only"));
        return l;
    }

    static List<Ch> satellitesMore() {
        List<Ch> l = new ArrayList<>();
        sat(l, "RS95S", 145_920_000L, 6700, 436_950_000L, "RS95S. 67.0 tone. On during testing");
        sat(l, "SO131", 145_925_000L, 0, 436_888_000L, "SO-131. No tone. No FM on Wednesdays");
        sat(l, "IO86", 145_880_000L, 8850, 435_880_000L, "IO-86. 88.5 tone. Near the equator only");
        // AO-91 is the other way round: transmit 70 cm, receive 2 m. AMSAT lists no tone for it.
        for (int i = 0; i < SAT_STEPS; i++) {
            long up = 435_250_000L + (i - SAT_STEPS / 2) * SAT_STEP_HZ;    // rising: it hears you higher, so send lower
            l.add(new Ch("AO91 " + (i + 1), 145_960_000L, up, true, "H", false,
                    i == 0 ? "AO-91. Transmit steps, start to end. Daylight passes only" : "", 0, 0));
        }
        return l;
    }

    /** 2 m up, 70 cm down: the downlink in steps, highest first (the satellite coming toward you). */
    private static void sat(List<Ch> l, String name, long up, int tone, long down, String note) {
        for (int i = 0; i < SAT_STEPS; i++) {
            long rx = down + (SAT_STEPS / 2 - i) * SAT_STEP_HZ;
            l.add(new Ch(name + " " + (i + 1), rx, up, true, "H", false, i == 0 ? note : "", tone, 0));
        }
    }
}
