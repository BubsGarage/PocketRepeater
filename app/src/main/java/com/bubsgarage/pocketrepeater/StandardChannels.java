package com.bubsgarage.pocketrepeater;

import java.util.ArrayList;
import java.util.List;

/** The standard FRS/GMRS channels (47 CFR 95), for filling empty slots in one step. */
final class StandardChannels {
    private StandardChannels() {
    }

    static final class Ch {
        final String name;
        final long rxHz, txHz;
        final boolean wide;
        final String power;   // "H" or "L"

        Ch(String name, long rxHz, long txHz, boolean wide, String power) {
            this.name = name;
            this.rxHz = rxHz;
            this.txHz = txHz;
            this.wide = wide;
            this.power = power;
        }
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
}
