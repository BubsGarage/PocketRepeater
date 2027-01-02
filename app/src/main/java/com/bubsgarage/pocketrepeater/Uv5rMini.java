package com.bubsgarage.pocketrepeater;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Baofeng UV-5R Mini / UV-5G Mini (and other "5RMINI" radios): the clone-mode protocol and channel records,
 * as worked out by CHIRP's baofeng_uv17Pro driver (GPLv3; this is an independent implementation from its
 * description, no CHIRP code is copied).
 * <pre>
 * unlock:  "PROGRAMCOLORPROU" (or "PROGRAMGMRS5RMIU", UV-5G Mini fw 0.05) -> 06
 *          then 46 -> 16 bytes, 4D -> 15 bytes, "SEND!..." -> 1 byte
 * read:    'R' addrHi addrLo 40      -> 4 header bytes + 64 data bytes
 * write:   'W' addrHi addrLo len data -> 06      (len 0x80 over Bluetooth)
 * data is XORed with the key "CO 7", skipping bytes that are 00, FF, the key byte or its inverse
 * channel n (1-999) is 32 bytes at (n-1)*32
 * </pre>
 * No Android code, so it can be tested off the phone.
 */
final class Uv5rMini {
    private Uv5rMini() {}

    static final byte[] IDENT_GMRS = ascii("PROGRAMGMRS5RMIU");   // UV-5G Mini, firmware 0.05
    static final byte[] IDENT_COLOR = ascii("PROGRAMCOLORPROU");  // UV-5R Mini, and UV-5G Mini firmware 0.01
    static final byte ACK = 0x06;
    static final byte[][] MAGICS = {
            {0x46},
            {0x4D},
            {0x53, 0x45, 0x4E, 0x44, 0x21, 0x05, 0x0D, 0x01, 0x01, 0x01, 0x04, 0x11, 0x08, 0x05,
                    0x0D, 0x0D, 0x01, 0x11, 0x0F, 0x09, 0x12, 0x09, 0x10, 0x04, 0x00},
    };
    static final int[] MAGIC_REPLY = {16, 15, 1};

    static final int REC = 32;               // bytes per channel
    static final int CHANNELS = 999;
    static final int READ_BLOCK = 0x40;      // two channels
    static final int WRITE_BLOCK = 0x80;     // four channels; the radio wants this size over Bluetooth
    static final int GMRS_FIXED = 30;        // UV-5G Mini: channels 1-30 are the fixed GMRS/FRS channels

    private static final byte[] KEY = ascii("CO 7");

    static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    /** The radio's scrambling. Running it twice gives the original back. */
    static byte[] crypt(byte[] in) {
        byte[] out = in.clone();
        for (int i = 0; i < out.length; i++) {
            int k = KEY[i % 4] & 0xFF, b = out[i] & 0xFF;
            if (k != 0x20 && b != 0 && b != 0xFF && b != k && b != (k ^ 0xFF)) out[i] = (byte) (b ^ k);
        }
        return out;
    }

    static byte[] readFrame(int addr) {
        return new byte[]{'R', (byte) (addr >> 8), (byte) addr, (byte) READ_BLOCK};
    }

    /** A write of one 0x80 block; plain is the unscrambled data. */
    static byte[] writeFrame(int addr, byte[] plain) {
        byte[] c = crypt(plain);
        byte[] f = new byte[4 + c.length];
        f[0] = 'W';
        f[1] = (byte) (addr >> 8);
        f[2] = (byte) addr;
        f[3] = (byte) c.length;
        System.arraycopy(c, 0, f, 4, c.length);
        return f;
    }

    static int addrOf(int id) {
        return id * REC;
    }

    // ---------------------------------------------------------------- channel records

    static final int[] DCS = {23, 25, 26, 31, 32, 36, 43, 47, 51, 53, 54, 65, 71, 72, 73, 74, 114, 115, 116, 122,
            125, 131, 132, 134, 143, 145, 152, 155, 156, 162, 165, 172, 174, 205, 212, 223, 225, 226, 243, 244, 245,
            246, 251, 252, 255, 261, 263, 265, 266, 271, 274, 306, 311, 315, 325, 331, 332, 343, 346, 351, 356, 364,
            365, 371, 411, 412, 413, 423, 431, 432, 445, 446, 452, 454, 455, 462, 464, 465, 466, 503, 506, 516, 523,
            526, 532, 546, 565, 606, 612, 624, 627, 631, 632, 645, 654, 662, 664, 703, 712, 723, 731, 732, 734, 743,
            754};

    /**
     * An unused slot: FF (how the radio and CHIRP leave it) or a receive frequency of 0, which some software
     * leaves when it clears a channel (zero-filled). Unchanged slots still go back to the radio byte for byte.
     */
    static boolean isEmpty(byte[] rec) {
        if ((rec[0] & 0xFF) == 0xFF) return true;
        return rec[0] == 0 && rec[1] == 0 && rec[2] == 0 && rec[3] == 0;
    }

    static byte[] emptyRec() {
        byte[] r = new byte[REC];
        Arrays.fill(r, (byte) 0xFF);
        return r;
    }

    /** What a new channel starts from: settings zeroed, spare bytes and name FF (as CHIRP does). */
    static byte[] freshRec() {
        byte[] r = new byte[REC];
        Arrays.fill(r, 16, REC, (byte) 0xFF);
        return r;
    }

    /** Little-endian BCD of the frequency in 10 Hz steps. */
    static long getFreq(byte[] r, int off) {
        long v = 0;
        for (int i = 3; i >= 0; i--) {
            int b = r[off + i] & 0xFF;
            v = v * 100 + (b >> 4) * 10 + (b & 0x0F);
        }
        return v * 10;
    }

    static void putFreq(byte[] r, int off, long hz) {
        long v = hz / 10;
        for (int i = 0; i < 4; i++) {
            int two = (int) (v % 100);
            v /= 100;
            r[off + i] = (byte) (((two / 10) << 4) | (two % 10));
        }
    }

    static boolean txInhibited(byte[] r) {
        boolean ff = true, zero = true;
        for (int i = 4; i < 8; i++) {
            if ((r[i] & 0xFF) != 0xFF) ff = false;
            if (r[i] != 0) zero = false;
        }
        return ff || zero;
    }

    static int getTone(byte[] r, int off) {
        return (r[off] & 0xFF) | ((r[off + 1] & 0xFF) << 8);
    }

    static void putTone(byte[] r, int off, int word) {
        r[off] = (byte) word;
        r[off + 1] = (byte) (word >> 8);
    }

    static boolean toneInverted(int word) {
        return word != 0 && word != 0xFFFF && word < 0x258 && word > 0x69;
    }

    /** Radio tone word -> the app's sub-audio (0 none, DCS code, or CTCSS x 100). */
    static int toneToSub(int w) {
        if (w == 0 || w == 0xFFFF) return 0;
        if (w >= 0x258) return w * 10;
        int idx = w > 0x69 ? w - 0x6A : w - 1;
        return idx >= 0 && idx < DCS.length ? DCS[idx] : 0;
    }

    /** The app's sub-audio -> radio tone word; inverted DCS is kept if the old word had it on the same code. */
    static int subToTone(int sub, int oldWord) {
        if (sub == 0) return oldWord == 0xFFFF ? 0xFFFF : 0;
        if (sub >= 6700) return sub / 10;
        int idx = Arrays.binarySearch(DCS, sub);
        if (idx < 0) return 0;
        boolean inv = toneInverted(oldWord) && toneToSub(oldWord) == sub;
        return inv ? idx + 0x6A : idx + 1;
    }

    static String name(byte[] r) {
        int n = 0;
        while (n < 12 && r[20 + n] != 0 && (r[20 + n] & 0xFF) != 0xFF) n++;
        return new String(r, 20, n, StandardCharsets.US_ASCII).trim();
    }

    /** A radio record as the app's channel (the app's own Benshi model). */
    static Channel toChannel(int id, byte[] r, boolean locked) {
        Channel c = new Channel();
        c.id = id;
        c.clear();
        if (isEmpty(r)) {
            c.fixedFreq = locked;
            c.raw = c.encode();
            return c;
        }
        c.rxHz = getFreq(r, 0);
        c.txDisable = txInhibited(r);
        c.txHz = c.txDisable ? c.rxHz : getFreq(r, 4);
        c.rxSub = toneToSub(getTone(r, 8));
        c.txSub = toneToSub(getTone(r, 10));
        c.maxPower = (r[14] & 0x03) == 0;
        c.wide = (r[15] & 0x40) == 0;          // the bit CHIRP calls "wide" is set for narrow
        c.scan = (r[15] & 0x04) != 0;
        c.rxMod = c.txMod = c.rxHz >= 108_000_000L && c.rxHz < 136_000_000L ? 1 : 0;
        c.sign = true;
        c.fixedFreq = locked;
        c.setName(name(r));
        c.raw = c.encode();      // the app's own record format (backups, copies)
        return c;
    }

    /**
     * The app's channel -> a radio record. Starts from base (the record that was in this slot, or a fresh one)
     * so settings the app doesn't know about (busy lockout, PTT ID, DTMF) are kept. Names longer than the
     * app's 10 characters, and inverted DCS, are kept when the app didn't change them.
     */
    static byte[] fromChannel(Channel c, byte[] base) {
        if (c.isEmpty()) return emptyRec();
        byte[] r = base == null || isEmpty(base) ? freshRec() : base.clone();
        putFreq(r, 0, c.rxHz);
        boolean had = base != null && !isEmpty(base);
        if (c.txDisable) {
            if (!(had && txInhibited(base))) Arrays.fill(r, 4, 8, (byte) 0xFF);
        } else {
            putFreq(r, 4, c.txHz);
        }
        putTone(r, 8, subToTone(c.rxSub, getTone(r, 8)));
        putTone(r, 10, subToTone(c.txSub, getTone(r, 10)));
        int low = r[14] & 0x03;
        if (c.maxPower) low = 0;
        else if (low == 0) low = 1;
        r[14] = (byte) ((r[14] & 0xFC) | low);
        r[15] = (byte) ((r[15] & ~0x44) | (c.wide ? 0 : 0x40) | (c.scan ? 0x04 : 0));
        String old = had ? name(base) : "";
        String nm = c.name();
        // the app holds 10 characters; a longer radio name (Open-UV5R-Mini allows 12) is kept while its first 10 are unchanged,
        // even when the 10th is a space the app trimmed ("Hou Emerg Ct" shows as "Hou Emerg")
        boolean keepName = had && (old.equals(nm) || (old.length() > 10 && old.substring(0, 10).trim().equals(nm)));
        if (!keepName) {
            byte[] nb = nm.getBytes(StandardCharsets.US_ASCII);
            for (int i = 0; i < 12; i++) r[20 + i] = i < nb.length ? nb[i] : (byte) 0xFF;
        }
        return r;
    }

    // ---------------------------------------------------------------- what the app asks the radio for

    /** Bands the radios tune (from CHIRP's band list); the 5G Mini only transmits on GMRS. */
    static List<Proto.Band> bands(boolean gmrs) {
        List<Proto.Band> b = new ArrayList<>();
        b.add(new Proto.Band(108, 135, 1));
        if (gmrs) {
            b.add(new Proto.Band(136, 174, 0));
            b.add(new Proto.Band(350, 390, 0));
            b.add(new Proto.Band(400, 461, 0));
            b.add(new Proto.Band(462, 468, 2));
            b.add(new Proto.Band(469, 520, 0));
        } else {
            b.add(new Proto.Band(136, 174, 2));
            b.add(new Proto.Band(350, 390, 0));
            b.add(new Proto.Band(400, 480, 2));
            b.add(new Proto.Band(481, 520, 0));
        }
        return b;
    }

    /** A READ_FREQ_RANGE reply body for those bands. */
    static byte[] bandsBody(boolean gmrs) {
        List<Proto.Band> b = bands(gmrs);
        byte[] out = new byte[1 + b.size() * 4 + 4];
        int p = 1;
        for (Proto.Band x : b) {
            int lo = (x.cap << 14) | x.lowMhz;
            out[p++] = (byte) (lo >> 8);
            out[p++] = (byte) lo;
            out[p++] = (byte) (x.highMhz >> 8);
            out[p++] = (byte) x.highMhz;
        }
        return out;
    }

    /** A GET_DEV_INFO reply body: no groups, no medium power, the given channel count. */
    static byte[] devInfoBody(int channels, int groups, boolean gmrs) {
        Bits.Writer w = new Bits.Writer();
        w.write(0, 8);                 // status OK
        w.write(0, 8);                 // vendor
        w.write(0x5A00, 16);           // product: not a Benshi id
        w.write(0, 8);                 // hw
        w.write(0, 16);                // fw
        w.bool(true).bool(false).bool(false).bool(false).bool(false).bool(false);
        w.write(groups, 6);            // channel groups
        w.bool(true).bool(gmrs).bool(true).bool(false);
        w.write(channels, 8);
        w.write(0, 4);
        w.write(0, 4);
        return w.toBytes();
    }
}
