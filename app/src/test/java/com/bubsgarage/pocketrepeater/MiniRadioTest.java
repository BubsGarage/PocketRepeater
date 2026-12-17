package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class MiniRadioTest {

    /** A pretend UV-5R Mini: answers the unlock, read and write frames from a memory image. */
    static class FakeMini implements MiniRadio.Port {
        final byte[] mem = new byte[0xA200];
        final java.util.Map<Integer, byte[]> pending = new java.util.HashMap<>();   // like the real radio: kept only after the last block
        final byte[] ident;
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final ByteArrayOutputStream in = new ByteArrayOutputStream();
        boolean progMode;
        int magicStep = -1;
        int writes;
        final List<String> log = new ArrayList<>();

        FakeMini(byte[] ident) {
            this.ident = ident;
            Arrays.fill(mem, (byte) 0xFF);
        }

        void put(int id, byte[] rec) {
            System.arraycopy(rec, 0, mem, id * 32, 32);
        }

        byte[] rec(int id) {
            return Arrays.copyOfRange(mem, id * 32, id * 32 + 32);
        }

        @Override
        public void write(byte[] b) {
            in.write(b, 0, b.length);
            byte[] buf = in.toByteArray();
            // whole frames only
            if (!progMode && magicStep < 0) {
                if (buf.length < 16) return;
                in.reset();
                if (Arrays.equals(Arrays.copyOf(buf, 16), ident)) {
                    out.write(0x06);
                    magicStep = 0;
                }
                return;
            }
            if (magicStep >= 0) {
                int need = Uv5rMini.MAGICS[magicStep].length;
                if (buf.length < need) return;
                in.reset();
                for (int i = 0; i < Uv5rMini.MAGIC_REPLY[magicStep]; i++) out.write(magicStep == 2 ? 0x06 : 0x41 + i);
                magicStep++;
                if (magicStep == Uv5rMini.MAGICS.length) {
                    magicStep = -1;
                    progMode = true;
                }
                return;
            }
            if (buf.length < 4) return;
            int addr = (buf[1] & 0xFF) << 8 | (buf[2] & 0xFF), len = buf[3] & 0xFF;
            if (buf[0] == 'R') {
                in.reset();
                out.write('W');
                out.write(buf[1]);
                out.write(buf[2]);
                out.write(len);
                byte[] c = Uv5rMini.crypt(Arrays.copyOfRange(mem, addr, addr + len));
                out.write(c, 0, c.length);
            } else if (buf[0] == 'W') {
                if (buf.length < 4 + len) return;
                in.reset();
                byte[] plain = Uv5rMini.crypt(Arrays.copyOfRange(buf, 4, 4 + len));
                pending.put(addr, plain);
                writes++;
                out.write(0x06);
                if (addr == 0xA180) {          // end of a full upload: the radio saves it all
                    for (java.util.Map.Entry<Integer, byte[]> e : pending.entrySet()) {
                        int n = Math.min(e.getValue().length, mem.length - e.getKey());
                        System.arraycopy(e.getValue(), 0, mem, e.getKey(), n);
                    }
                    pending.clear();
                    progMode = false;          // and leaves programming mode
                }
            } else {
                in.reset();
            }
        }

        @Override
        public byte[] read(int n, long timeoutMs) {
            byte[] all = out.toByteArray();
            if (all.length < n) return null;
            out.reset();
            out.write(all, n, all.length - n);
            return Arrays.copyOf(all, n);
        }

        @Override
        public void clearInput() {
            out.reset();
        }

        @Override
        public void log(String s) {
            log.add(s);
        }
    }

    static Repeater rep(double mhz, double off, double tone) {
        Repeater r = new Repeater();
        r.call = "W6TST";
        r.city = "Testville";
        r.outHz = Math.round(mhz * 1e6);
        r.offHz = Math.round(off * 1e6);
        r.txTone = (int) Math.round(tone * 100);
        r.mode = "FM";
        return r;
    }

    /** A record as CHIRP would write it, with busy lockout and PTT ID set. */
    static byte[] chirpRec(double rx, double tx, int rxTone, int txTone, String name) {
        byte[] r = Uv5rMini.freshRec();
        Uv5rMini.putFreq(r, 0, Math.round(rx * 1e6));
        Uv5rMini.putFreq(r, 4, Math.round(tx * 1e6));
        Uv5rMini.putTone(r, 8, rxTone);
        Uv5rMini.putTone(r, 10, txTone);
        r[13] = 1;                       // PTT ID
        r[15] = (byte) (0x08 | 0x04);    // busy lockout + scan
        byte[] nb = name.getBytes();
        for (int i = 0; i < 12; i++) r[20 + i] = i < nb.length ? nb[i] : (byte) 0xFF;
        return r;
    }

    @Test
    public void scramblingAndFields() {
        byte[] x = {0x00, (byte) 0xFF, 0x43, 0x10, 0x55, 0x4F, (byte) 0xB0, 0x37};
        assertArrayEquals(x, Uv5rMini.crypt(Uv5rMini.crypt(x)));
        assertEquals(0x00, Uv5rMini.crypt(x)[0]);          // 00 and FF are never scrambled
        assertEquals(0x43, Uv5rMini.crypt(x)[2] & 0xFF);   // nor is the key byte itself ('C')
        byte[] r = new byte[32];
        Uv5rMini.putFreq(r, 0, 146_520_000L);
        assertArrayEquals(new byte[]{0x00, 0x20, 0x65, 0x14}, Arrays.copyOf(r, 4));
        assertEquals(146_520_000L, Uv5rMini.getFreq(r, 0));
        Uv5rMini.putFreq(r, 0, 446_006_250L);
        assertEquals(446_006_250L, Uv5rMini.getFreq(r, 0));
        assertEquals(10000, Uv5rMini.toneToSub(1000));      // 100.0 Hz
        assertEquals(1000, Uv5rMini.subToTone(10000, 0));
        assertEquals(23, Uv5rMini.toneToSub(1));            // D023N
        assertEquals(23, Uv5rMini.toneToSub(0x6A));         // D023I
        assertEquals(0x6A, Uv5rMini.subToTone(23, 0x6A));   // inverted kept
        assertEquals(1, Uv5rMini.subToTone(23, 0));
        assertEquals(645, Uv5rMini.toneToSub(Uv5rMini.subToTone(645, 0)));
        assertEquals(0xFFFF, Uv5rMini.subToTone(0, 0xFFFF));
        assertArrayEquals(new byte[]{'R', 0x12, 0x40, 0x40}, Uv5rMini.readFrame(0x1240));
    }

    @Test
    public void infoAndBands() throws Exception {
        FakeMini f = new FakeMini(Uv5rMini.IDENT_COLOR);
        MiniRadio m = new MiniRadio(f, "UV-5R Mini");
        Proto.Msg info = m.handle(Proto.decode(Proto.getDevInfo()));
        assertNotNull(info);
        Proto.DevInfo d = Proto.DevInfo.decode(info.body);
        assertEquals(255, d.channelCount);
        assertEquals(0, d.regionCount);
        assertFalse(d.supportMediumPower);
        assertFalse(m.gmrs);
        List<Proto.Band> b = Proto.parseFreqRange(m.handle(Proto.decode(Proto.readFreqRange())).body);
        assertEquals(Uv5rMini.bands(false).toString(), b.toString());
        assertEquals(1, m.handle(Proto.decode(Proto.getHtStatus())).status());   // not supported
        assertEquals(Proto.OK, info.status());
    }

    @Test
    public void readsWritesAndKeepsNeighbours() throws Exception {
        FakeMini f = new FakeMini(Uv5rMini.IDENT_COLOR);
        byte[] a = chirpRec(146.73, 146.13, 0, 1072, "PALOMAR 2M");           // CTCSS 107.2 TX
        byte[] b = chirpRec(449.3, 444.3, 0xFFFF, 1000, "W6ZN PALOMAR");      // 12-char name, FFFF rx tone
        byte[] c = chirpRec(147.0, 147.0, 0x6A + 2, 0x6A + 2, "DCS INV");     // D026I both ways
        f.put(0, a);
        f.put(1, b);
        f.put(2, c);
        MiniRadio m = new MiniRadio(f, "UV-5R Mini");
        assertTrue(m.unlock());
        Channel ca = m.readChannel(0, false), cb = m.readChannel(1, false), cc = m.readChannel(2, false);
        assertEquals(0, m.encoderErrors);
        assertEquals(146_730_000L, ca.rxHz);
        assertEquals(146_130_000L, ca.txHz);
        assertEquals(10720, ca.txSub);
        assertEquals(0, ca.rxSub);
        assertTrue(ca.wide);
        assertTrue(ca.maxPower);
        assertEquals("PALOMAR 2M", ca.name());
        assertEquals("W6ZN PALOM", cb.name());   // the app's 10 characters
        assertEquals(26, cc.txSub);

        // through the app's request path: write a new repeater into channel 6 (id 5)
        for (int i = 0; i < 8; i++) m.handle(Proto.decode(Proto.readRfCh(i)));
        Channel n = new Channel();
        n.id = 5;
        n.clear();
        n.program(rep(445.68, -5, 107.2), "PALOMAR 70", "L", false, false);
        Proto.Msg w = m.handle(Proto.decode(Proto.writeRfCh(n)));
        assertEquals(Proto.OK, w.status());
        assertArrayEquals(Uv5rMini.emptyRec(), f.rec(5));     // staged, not in the radio yet
        Proto.Msg back = m.handle(Proto.decode(Proto.readRfCh(5)));
        Channel got = Channel.decode(back.body, 1, back.body.length - 1);
        assertTrue(n.differences(got), n.sameSettings(got));
        assertNull(m.commit(x -> {}));
        assertEquals("", m.note);
        byte[] stored = f.rec(5);
        assertEquals(445_680_000L, Uv5rMini.getFreq(stored, 0));
        assertEquals(440_680_000L, Uv5rMini.getFreq(stored, 4));
        assertEquals(1072, Uv5rMini.getTone(stored, 10));
        assertEquals(1, stored[14] & 0x03);      // low power
        assertEquals("PALOMAR 70", Uv5rMini.name(stored));
        // channels 5-8 share the 0x80 block; the others are untouched
        assertArrayEquals(Uv5rMini.emptyRec(), f.rec(4));
        assertArrayEquals(a, f.rec(0));
        assertArrayEquals(b, f.rec(1));
        assertArrayEquals(c, f.rec(2));

        assertTrue(f.pending.isEmpty());
        assertEquals(0xA200 / 0x80 - (0x9000 - 0x8080) / 0x80 - (0xA000 - 0x9080) / 0x80, f.writes);  // one full upload
        // writing the same thing again doesn't touch the radio
        int writes = f.writes;
        assertEquals(Proto.OK, m.handle(Proto.decode(Proto.writeRfCh(n))).status());
        assertFalse(m.hasStaged());
        assertNull(m.commit(x -> {}));
        assertEquals(writes, f.writes);
    }

    @Test
    public void movingKeepsExtrasAndLongNames() throws Exception {
        FakeMini f = new FakeMini(Uv5rMini.IDENT_COLOR);
        byte[] b = chirpRec(449.3, 444.3, 0xFFFF, 1000, "W6ZN PALOMAR");
        f.put(1, b);
        MiniRadio m = new MiniRadio(f, "");
        Channel cb = m.readChannel(1, false);
        // the editor moves channel 2 to channel 10: write it at id 9, clear id 1
        Channel moved = cb.copy();
        moved.id = 9;
        assertTrue(m.writeChannel(moved));
        Channel empty = new Channel();
        empty.id = 1;
        empty.clear();
        assertTrue(m.writeChannel(empty));
        assertNull(m.commit(x -> {}));
        assertArrayEquals(b, f.rec(9));                 // busy lockout, PTT ID, 12-char name all moved
        assertArrayEquals(Uv5rMini.emptyRec(), f.rec(1));
    }

    @Test
    public void receiveOnlyReadsBackAsSent() throws Exception {
        FakeMini f = new FakeMini(Uv5rMini.IDENT_COLOR);
        MiniRadio m = new MiniRadio(f, "");
        Channel n = new Channel();
        n.id = 3;
        n.clear();
        n.program(rep(462.55, 5, 141.3), "GMRS 15R", "H", false, true);   // GMRS on a ham radio: receive only
        assertTrue(m.writeChannel(n));
        assertNull(m.commit(x -> {}));
        byte[] stored = f.rec(3);
        assertTrue(Uv5rMini.txInhibited(stored));
        Channel back = m.readChannel(3, true);
        assertTrue(n.differences(back), n.sameSettings(back));
    }

    @Test
    public void gmrsMiniLocksFixedChannels() throws Exception {
        FakeMini f = new FakeMini(Uv5rMini.IDENT_GMRS);
        f.put(0, chirpRec(462.5625, 462.5625, 0, 0, "GMRS1"));
        MiniRadio m = new MiniRadio(f, "");
        assertTrue(m.unlock());
        assertTrue(m.gmrs);
        assertEquals("UV-5G Mini", m.model);
        assertTrue(m.readChannel(0, false).fixedFreq);
        assertTrue(m.readChannel(29, false).fixedFreq);
        assertFalse(m.readChannel(30, false).fixedFreq);
        Channel n = new Channel();
        n.id = 4;
        n.clear();
        n.program(rep(462.675, 5, 141.3), "TEST", "H", false, false);
        assertFalse(m.writeChannel(n));
        List<Proto.Band> b = Proto.parseFreqRange(Uv5rMini.bandsBody(true));
        boolean txGmrs = false, txHam = false;
        for (Proto.Band x : b) {
            if (x.cap == 2 && x.has(467_675_000L)) txGmrs = true;
            if (x.cap == 2 && x.has(146_520_000L)) txHam = true;
        }
        assertTrue(txGmrs);
        assertFalse(txHam);
    }

    @Test
    public void unlocksAgainIfTheRadioDropsOut() throws Exception {
        FakeMini f = new FakeMini(Uv5rMini.IDENT_COLOR);
        f.put(0, chirpRec(146.52, 146.52, 0, 0, "CALL"));
        MiniRadio m = new MiniRadio(f, "");
        assertTrue(m.unlock());
        f.progMode = false;            // radio timed out of programming mode
        Channel c = m.readChannel(0, true);
        assertNotNull(c);
        assertEquals(146_520_000L, c.rxHz);
    }

    @Test
    public void settingsAreasGoBackUnchanged() throws Exception {
        FakeMini f = new FakeMini(Uv5rMini.IDENT_COLOR);
        for (int i = 0x8000; i < 0x8040; i++) f.mem[i] = (byte) (i * 7);
        for (int i = 0x9000; i < 0x9040; i++) f.mem[i] = (byte) (i * 3);
        for (int i = 0xA000; i < 0xA1C0; i++) f.mem[i] = (byte) (i * 5);
        byte[] before = f.mem.clone();
        MiniRadio m = new MiniRadio(f, "");
        Channel n = new Channel();
        n.id = 40;
        n.clear();
        n.program(rep(146.52, 0, 0), "CALL", "H", false, false);
        assertTrue(m.writeChannel(n));
        assertNull(m.commit(x -> {}));
        for (int[] rg : MiniRadio.REGIONS) {
            for (int a = rg[0]; a < rg[0] + rg[1]; a++) {
                if (a >= 40 * 32 && a < 41 * 32) continue;
                assertEquals("byte " + Integer.toHexString(a), before[a], f.mem[a]);
            }
        }
        assertEquals(146_520_000L, Uv5rMini.getFreq(f.rec(40), 0));
    }

    @Test
    public void uploadStopsIfTheRadioStopsAnswering() throws Exception {
        FakeMini f = new FakeMini(Uv5rMini.IDENT_COLOR) {
            @Override
            public void write(byte[] b) {
                if (b[0] == 'W' && (b[1] & 0xFF) >= 0x40) return;      // goes quiet half way through
                super.write(b);
            }
        };
        MiniRadio m = new MiniRadio(f, "");
        Channel n = new Channel();
        n.id = 2;
        n.clear();
        n.program(rep(146.52, 0, 0), "CALL", "H", false, false);
        assertTrue(m.writeChannel(n));
        assertNotNull(m.commit(x -> {}));
        assertArrayEquals(Uv5rMini.emptyRec(), f.rec(2));     // nothing kept
    }

    @Test
    public void silentRadio() throws Exception {
        FakeMini f = new FakeMini(Uv5rMini.ascii("NOT A REAL RADIO"));
        MiniRadio m = new MiniRadio(f, "");
        assertFalse(m.unlock());
        assertNull(m.handle(Proto.decode(Proto.getDevInfo())));
    }
}
