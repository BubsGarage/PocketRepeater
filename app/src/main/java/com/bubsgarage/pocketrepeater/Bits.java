package com.bubsgarage.pocketrepeater;

import java.io.ByteArrayOutputStream;

/**
 * Bit-level reader and writer for the Benshi radio protocol.
 * Fields are packed most-significant bit first, straight across byte boundaries
 * (same layout as benlink's Bitfield).
 */
final class Bits {
    private Bits() {}

    static final class Reader {
        private final byte[] data;
        private int bit;
        private final int endBit;

        Reader(byte[] data) { this(data, 0, data.length); }

        Reader(byte[] data, int offset, int length) {
            this.data = data;
            this.bit = offset * 8;
            this.endBit = (offset + length) * 8;
        }

        int remainingBits() { return endBit - bit; }

        long readLong(int n) {
            if (n > remainingBits()) throw new IllegalStateException("out of data: need " + n + " bits, have " + remainingBits());
            long v = 0;
            for (int i = 0; i < n; i++) {
                int b = (data[bit >> 3] >> (7 - (bit & 7))) & 1;
                v = (v << 1) | b;
                bit++;
            }
            return v;
        }

        int read(int n) { return (int) readLong(n); }

        boolean bool() { return readLong(1) == 1; }

        byte[] bytes(int n) {
            byte[] out = new byte[n];
            for (int i = 0; i < n; i++) out[i] = (byte) read(8);
            return out;
        }
    }

    static final class Writer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private int cur;
        private int nbits;

        Writer write(long value, int n) {
            for (int i = n - 1; i >= 0; i--) {
                cur = (cur << 1) | (int) ((value >> i) & 1);
                nbits++;
                if (nbits == 8) {
                    out.write(cur & 0xFF);
                    cur = 0;
                    nbits = 0;
                }
            }
            return this;
        }

        Writer bool(boolean b) { return write(b ? 1 : 0, 1); }

        Writer bytes(byte[] b) {
            for (byte x : b) write(x & 0xFF, 8);
            return this;
        }

        byte[] toBytes() {
            if (nbits != 0) throw new IllegalStateException("not byte aligned: " + nbits + " bits left over");
            return out.toByteArray();
        }
    }

    static String hex(byte[] b) {
        if (b == null) return "";
        StringBuilder sb = new StringBuilder(b.length * 3);
        for (int i = 0; i < b.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(String.format("%02x", b[i] & 0xFF));
        }
        return sb.toString();
    }

    static String hexCompact(byte[] b) {
        return hex(b).replace(" ", "");
    }

    static byte[] fromHex(String s) {
        s = s.replaceAll("\\s", "");
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return out;
    }
}
