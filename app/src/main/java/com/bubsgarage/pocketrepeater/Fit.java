package com.bubsgarage.pocketrepeater;

import java.util.List;

/** Can the radio use a frequency, is it a ham one, and is a channel already there? No Android code. */
final class Fit {
    private Fit() {}

    /** US amateur bands (47 CFR 97.301), MHz, that these radios could reach. */
    private static final double[][] HAM = {{18.068, 18.168}, {21, 21.45}, {24.89, 24.99}, {28, 29.7}, {50, 54}, {144, 148},
            {219, 220}, {222, 225}, {420, 450}, {902, 928}, {1240, 1300}};

    static boolean ham(long hz) {
        double m = hz / 1e6;
        for (double[] b : HAM) if (m >= b[0] && m <= b[1]) return true;
        return false;
    }

    /** The channel record has 30 bits for a frequency in Hz. */
    static final long MAX_HZ = (1L << 30) - 1;

    /** The aircraft band, where voice is AM and these radios only listen. */
    static boolean air(long hz) {
        return hz >= 108_000_000L && hz < 136_000_000L;
    }

    /** Can it listen here? If the radio didn't say what it tunes, anything within reason. */
    static boolean rx(List<Proto.Band> bands, long hz, boolean am) {
        if (hz <= 0 || hz > MAX_HZ) return false;
        if (bands.isEmpty()) return hz >= 18_000_000;
        for (Proto.Band b : bands) if ((b.cap == 1) == am && b.has(hz)) return true;
        return false;
    }

    static boolean tx(List<Proto.Band> bands, long hz) {
        if (hz <= 0 || hz > MAX_HZ) return false;
        if (bands.isEmpty()) return hz >= 18_000_000;
        for (Proto.Band b : bands) if (b.cap == 2 && b.has(hz)) return true;
        return false;
    }

    /**
     * Is this channel already ch? Same receive frequency and receive tone, and for one that transmits the same transmit
     * frequency and tone too. Names, power and bandwidth don't matter.
     */
    static boolean same(Channel ch, long rxHz, long txHz, boolean rxOnly, int txSub, int rxSub) {
        if (ch.isEmpty() || Math.abs(ch.rxHz - rxHz) >= 500 || ch.rxSub != rxSub) return false;
        if (rxOnly) return true;
        return !ch.txDisable && Math.abs(ch.txHz - txHz) < 500 && ch.txSub == txSub;
    }

    /** "H", "M" or "L": the nearest to this many watts on a 5 / 3 / 1 watt radio. */
    static String power(double watts, boolean medium) {
        if (!medium) return watts >= 3 ? "H" : "L";
        return watts >= 4 ? "H" : watts >= 2 ? "M" : "L";
    }
}
