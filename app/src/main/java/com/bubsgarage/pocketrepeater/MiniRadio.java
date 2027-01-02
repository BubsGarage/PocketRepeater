package com.bubsgarage.pocketrepeater;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Makes a UV-5R Mini look like the radios the rest of the app already talks to: it answers the app's
 * requests (radio info, bands, status, channel groups, read channel, write channel) using the Mini's clone
 * protocol underneath. The app numbers channels with one byte, so the Mini's 999 channels are shown as
 * "groups" of 255: 1-255, 256-510, 511-765 and 766-999. They're windows the app looks through, not groups on
 * the radio: switching one changes nothing there. No Android code: the Bluetooth link hands it a byte stream.
 */
final class MiniRadio {

    /** A byte stream to the radio. */
    interface Port {
        void write(byte[] b) throws InterruptedException;

        /** Exactly n bytes, or null on timeout. */
        byte[] read(int n, long timeoutMs) throws InterruptedException;

        void clearInput();

        void log(String s);
    }

    /** Channels in one window (the app's channel numbers are one byte). */
    static final int GROUP = 255;
    /** Windows over the Mini's 999 channels. */
    static final int GROUPS = (Uv5rMini.CHANNELS + GROUP - 1) / GROUP;
    /** Kept for the info page: the most channels in one window. */
    static final int APP_CHANNELS = GROUP;

    private volatile int group;          // the window the app is looking through

    private final Port port;
    private final String bleName;
    private boolean unlocked;
    boolean gmrs;
    String model = "UV-5R Mini";
    private final Map<Integer, byte[]> blocks = new HashMap<>();        // 0x40 read blocks, plain, by address
    private final Map<Integer, byte[]> asRead = new HashMap<>();        // each channel's record when first read
    private final Map<Integer, Long> rxOnlyTx = new HashMap<>();        // tx the app asked for on a receive-only channel
    private final Map<Integer, byte[]> staged = new java.util.TreeMap<>();  // channel records waiting for the upload
    int encoderErrors;
    /** A note about the last upload for the app to show (e.g. the radio restarted before it could be checked). */
    String note = "";

    static final byte NAK = 0x15;
    /** Ends a programming session: stock and Open-UV5R-Mini both take it; the open firmware saves on it. */
    static final byte[] END = {'E'};

    /** The radio's memory: channels, then two settings areas. The radio only keeps writes from a full upload. */
    static final int[][] REGIONS = {{0x0000, 0x8040}, {0x9000, 0x0040}, {0xA000, 0x01C0}};

    MiniRadio(Port port, String bleName) {
        this.port = port;
        this.bleName = bleName == null ? "" : bleName;
    }

    /** The Mini's channel (0-based) where window g starts. */
    static int first(int g) {
        return g * GROUP;
    }

    /** Channels in window g: 255, and fewer in the last one. */
    static int size(int g) {
        return Math.max(0, Math.min(GROUP, Uv5rMini.CHANNELS - first(g)));
    }

    /** "1-255", "766-999". */
    static String label(int g) {
        return (first(g) + 1) + "-" + (first(g) + size(g));
    }

    int group() {
        return group;
    }

    int first() {
        return first(group);
    }

    int size() {
        return size(group);
    }

    /** True if the app's channel rel in the window showing is kept exactly as it is on the radio. */
    boolean isKeptHere(int rel) {
        return rel >= 0 && rel < size() && isKept(first() + rel);
    }

    /** Channels in the window showing that are kept as they are. */
    int keptHere() {
        int n = 0;
        for (int id : kept) if (id >= first() && id < first() + size() && isKept(id)) n++;
        return n;
    }

    // ---------------------------------------------------------------- clone protocol

    /** Puts the radio in programming mode. Tries the 5G Mini's unlock first, then the 5R Mini's. */
    boolean unlock() throws InterruptedException {
        for (byte[] ident : new byte[][]{Uv5rMini.IDENT_GMRS, Uv5rMini.IDENT_COLOR}) {
            port.clearInput();
            port.write(ident);
            byte[] a = port.read(1, 1500);
            if (a == null || a[0] != Uv5rMini.ACK) {
                port.log("mini: no answer to " + new String(ident, java.nio.charset.StandardCharsets.US_ASCII));
                continue;
            }
            for (int i = 0; i < Uv5rMini.MAGICS.length; i++) {
                port.write(Uv5rMini.MAGICS[i]);
                byte[] r = port.read(Uv5rMini.MAGIC_REPLY[i], 1500);
                port.log("mini: handshake " + (i + 1) + " -> " + (r == null ? "nothing" : Bits.hex(r) + " " + printable(r)));
            }
            boolean g = ident == Uv5rMini.IDENT_GMRS;
            String n = bleName.toUpperCase(java.util.Locale.US);
            gmrs = g || n.contains("5G") || n.contains("GMRS");
            model = gmrs ? "UV-5G Mini" : "UV-5R Mini";
            unlocked = true;
            port.log("mini: programming mode on (" + model + ")");
            return true;
        }
        unlocked = false;
        return false;
    }

    private static String printable(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(x >= 32 && x < 127 ? (char) x : '.');
        return sb.toString();
    }

    /** One 0x40 block from the radio, unscrambled. Unlocks again once if the radio has left programming mode. */
    private byte[] readBlock(int addr) throws InterruptedException {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!unlocked && !unlock()) return null;
            port.clearInput();
            port.write(Uv5rMini.readFrame(addr));
            byte[] r = port.read(4 + Uv5rMini.READ_BLOCK, 3000);
            if (r != null) {
                if (addr == 0) port.log("mini: block header " + Bits.hex(Arrays.copyOf(r, 4)));
                return Uv5rMini.crypt(Arrays.copyOfRange(r, 4, r.length));
            }
            port.log(String.format("mini: no block at %04X%s", addr, attempt == 0 ? ", unlocking again" : ""));
            unlocked = false;
        }
        return null;
    }

    private boolean writeBlock(int addr, byte[] plain) throws InterruptedException {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!unlocked && !unlock()) return false;
            port.clearInput();
            port.write(Uv5rMini.writeFrame(addr, plain));
            byte[] a = port.read(1, 3000);
            if (a != null && a[0] == Uv5rMini.ACK) return true;
            port.log(String.format("mini: no ack writing %04X%s", addr, attempt == 0 ? ", unlocking again" : ""));
            unlocked = false;
        }
        return false;
    }

    /** The record for channel id: from what was read, or from the radio. fresh = always ask the radio. */
    private byte[] record(int id, boolean fresh) throws InterruptedException {
        byte[] st = fresh ? null : staged.get(id);
        if (st != null) return st.clone();
        int addr = Uv5rMini.addrOf(id);
        int blk = addr - addr % Uv5rMini.READ_BLOCK;
        byte[] b = fresh ? null : blocks.get(blk);
        if (b == null) {
            b = readBlock(blk);
            if (b == null) return null;
            blocks.put(blk, b);
        }
        return Arrays.copyOfRange(b, addr - blk, addr - blk + Uv5rMini.REC);
    }

    // channels whose record the app can't rebuild exactly: shown locked and left exactly as they are on the radio
    private final java.util.Set<Integer> kept = new java.util.HashSet<>();

    boolean locked(int id) {
        return (gmrs && id < Uv5rMini.GMRS_FIXED) || kept.contains(id);
    }

    /** True if channel id is locked because the app can't rebuild its record exactly (not a fixed GMRS channel). */
    boolean isKept(int id) {
        return kept.contains(id) && !(gmrs && id < Uv5rMini.GMRS_FIXED);
    }

    /** Reads a channel the way the app does. Counts records the app's model can't rebuild exactly. */
    Channel readChannel(int id, boolean fresh) throws InterruptedException {
        byte[] r = record(id, fresh);
        if (r == null) return null;
        if (!asRead.containsKey(id)) {
            asRead.put(id, r);
            Channel c = Uv5rMini.toChannel(id, r, false);
            if (!Uv5rMini.isEmpty(r) && !Arrays.equals(Uv5rMini.fromChannel(c, r), r)) {
                encoderErrors++;
                kept.add(id);
                port.log("mini: ch " + (id + 1) + " can't be rebuilt exactly, so it's locked and kept as it is"
                        + "\n  radio " + Bits.hex(r) + "\n  ours  " + Bits.hex(Uv5rMini.fromChannel(c, r)));
            }
        }
        Channel c = Uv5rMini.toChannel(id, r, locked(id));
        Long tx = rxOnlyTx.get(id);
        if (c.txDisable && tx != null) c.txHz = tx;
        return c;
    }

    /**
     * Stages a channel for the next upload. The radio ignores single-block writes, so nothing goes to it
     * until commit() uploads the whole memory, the way CHIRP does.
     */
    boolean writeChannel(Channel c) throws InterruptedException {
        int id = c.id;
        if (locked(id)) {
            port.log("mini: ch " + (id + 1) + (isKept(id) ? " is kept as it is (the app can't rebuild it exactly); not written"
                    : " is a fixed GMRS channel; not written"));
            return false;
        }
        staged.remove(id);
        byte[] onRadio = record(id, false);
        if (onRadio == null) return false;
        if (sameAs(c, onRadio)) {
            if (c.txDisable && !c.isEmpty()) rxOnlyTx.put(id, c.txHz);
            return true;
        }
        byte[] rec = Uv5rMini.fromChannel(c, original(c, onRadio));
        staged.put(id, rec);
        if (c.txDisable && !c.isEmpty()) rxOnlyTx.put(id, c.txHz);
        else rxOnlyTx.remove(id);
        return true;
    }

    boolean hasStaged() {
        return !staged.isEmpty();
    }

    /** Drops staged changes and what was cached, so the next read comes from the radio. */
    void discard() {
        staged.clear();
        blocks.clear();
    }

    /**
     * Uploads the whole memory with the staged channels in it, then reads those channels back.
     * Returns null when done (see note), or what went wrong. Nothing is kept by the radio unless
     * the upload finishes.
     */
    String commit(java.util.function.Consumer<String> progress) throws InterruptedException {
        note = "";
        if (staged.isEmpty()) return null;
        // 1. everything the upload needs, read while the radio is awake
        int total = 0, done = 0;
        for (int[] rg : REGIONS) total += rg[1] / Uv5rMini.READ_BLOCK;
        for (int[] rg : REGIONS) {
            for (int a = rg[0]; a < rg[0] + rg[1]; a += Uv5rMini.READ_BLOCK) {
                done++;
                if (blocks.containsKey(a)) continue;
                if (done % 16 == 0) progress.accept("Reading the radio's memory " + (100 * done / total) + "%...");
                byte[] b = readBlock(a);
                if (b == null) return String.format("couldn't read the radio's memory at %04X", a);
                blocks.put(a, b);
            }
        }
        // 2. the image with the changes in it
        Map<Integer, byte[]> image = new HashMap<>();
        for (int[] rg : REGIONS) {
            byte[] img = new byte[rg[1]];
            for (int a = 0; a < rg[1]; a += Uv5rMini.READ_BLOCK) System.arraycopy(blocks.get(rg[0] + a), 0, img, a, Uv5rMini.READ_BLOCK);
            image.put(rg[0], img);
        }
        for (Map.Entry<Integer, byte[]> e : staged.entrySet()) {
            System.arraycopy(e.getValue(), 0, image.get(0), Uv5rMini.addrOf(e.getKey()), Uv5rMini.REC);
        }
        // 3. upload, in CHIRP's order; partial blocks padded with FF. One fresh start if the radio drops out.
        String err = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attempt > 0 && !unlock()) return "the radio didn't answer the unlock";
            err = upload(image, progress);
            if (err == null) break;
            port.log("mini: " + err + (attempt == 0 ? "; starting the upload again" : ""));
            unlocked = false;
        }
        if (err != null) return err;
        port.log("mini: upload done, " + staged.size() + " channels changed");
        // 4. end the session (Open-UV5R-Mini saves now; stock has already started restarting), then read them back
        port.write(END);
        unlocked = false;
        blocks.clear();
        Map<Integer, byte[]> want = new java.util.TreeMap<>(staged);
        staged.clear();
        Thread.sleep(1500);
        progress.accept("Checking the channels...");
        if (!unlock()) {
            // the stock 5G Mini saves the upload and restarts, dropping Bluetooth
            note = "Saved. The radio didn't answer afterwards (stock Minis restart after an upload): reconnect and read it to check.";
            port.log("mini: no answer after the upload (a stock Mini restarts; normal)");
            return null;
        }
        StringBuilder bad = new StringBuilder();
        for (Map.Entry<Integer, byte[]> e : want.entrySet()) {
            byte[] got = record(e.getKey(), true);
            if (got == null) {
                note = "Saved. The radio didn't answer afterwards (stock Minis restart after an upload): reconnect and read it to check.";
                port.log("mini: no answer after the upload (a stock Mini restarts; normal)");
                return null;
            }
            if (!Arrays.equals(got, e.getValue())) {
                bad.append(bad.length() == 0 ? "" : ", ").append(e.getKey() + 1);
                port.log("mini: ch " + (e.getKey() + 1) + " after upload\n  want " + Bits.hex(e.getValue()) + "\n  got  " + Bits.hex(got));
            } else {
                asRead.put(e.getKey(), got);
            }
        }
        return bad.length() == 0 ? null : "the radio didn't keep CH " + bad;
    }

    private String upload(Map<Integer, byte[]> image, java.util.function.Consumer<String> progress) throws InterruptedException {
        int total = 0, n = 0;
        for (int[] rg : REGIONS) total += (rg[1] + Uv5rMini.WRITE_BLOCK - 1) / Uv5rMini.WRITE_BLOCK;
        if (!unlocked && !unlock()) return "the radio didn't answer the unlock";
        for (int[] rg : REGIONS) {
            byte[] img = image.get(rg[0]);
            for (int off = 0; off < rg[1]; off += Uv5rMini.WRITE_BLOCK) {
                int real = Math.min(Uv5rMini.WRITE_BLOCK, rg[1] - off);
                byte[] data = new byte[Uv5rMini.WRITE_BLOCK];
                Arrays.fill(data, (byte) 0xFF);
                System.arraycopy(img, off, data, 0, real);
                port.clearInput();
                port.write(Uv5rMini.writeFrame(rg[0] + off, data));
                byte[] a = port.read(1, 3000);
                if (a != null && a[0] == NAK && real < Uv5rMini.WRITE_BLOCK) {
                    // stock wants every block padded to 0x80 over Bluetooth; Open-UV5R-Mini takes the 64-byte
                    // settings areas only at their real size and refuses the padded block: send just the real bytes
                    port.log(String.format("mini: %04X refused padded, sending its %d bytes", rg[0] + off, real));
                    port.clearInput();
                    port.write(Uv5rMini.writeFrame(rg[0] + off, Arrays.copyOf(data, real)));
                    a = port.read(1, 3000);
                }
                if (a == null || a[0] != Uv5rMini.ACK) {
                    return String.format("no ack uploading %04X (%d of %d)", rg[0] + off, n + 1, total);
                }
                n++;
                if (n % 8 == 0) progress.accept("Uploading to the radio " + (100 * n / total) + "%...");
            }
        }
        return null;
    }

    private boolean sameAs(Channel c, byte[] rec) {
        Channel have = Uv5rMini.toChannel(c.id, rec, false);
        Long tx = rxOnlyTx.get(c.id);
        if (have.txDisable && tx != null) have.txHz = tx;
        return c.isEmpty() ? have.isEmpty() : !have.isEmpty() && have.sameSettings(c);
    }

    /**
     * The record to build on: if this exact channel was read somewhere (it's being moved), its record,
     * so its extra settings move with it; otherwise what's in the slot now.
     */
    private byte[] original(Channel c, byte[] slot) {
        for (Map.Entry<Integer, byte[]> e : asRead.entrySet()) {
            byte[] r = e.getValue();
            if (Uv5rMini.isEmpty(r)) continue;
            Channel o = Uv5rMini.toChannel(c.id, r, false);
            if (o.sameSettings(c)) return r;
        }
        return slot;
    }

    // ---------------------------------------------------------------- the app's requests

    /** Answers one of the app's requests. Null for ones that get no reply. */
    Proto.Msg handle(Proto.Msg req) throws InterruptedException {
        byte[] b = req.body;
        switch (req.command) {
            case Proto.CMD_GET_DEV_INFO:
                if (!unlocked && !unlock()) return null;
                return reply(req, Uv5rMini.devInfoBody(GROUP, GROUPS, gmrs));
            case Proto.CMD_GET_HT_STATUS:
                return reply(req, statusBody(group));
            case Proto.CMD_SET_REGION:
                if (b.length > 0 && (b[0] & 0xFF) < GROUPS) {
                    group = b[0] & 0xFF;
                    port.log("mini: showing channels " + label(group));
                }
                return null;
            case Proto.CMD_READ_REGION_NAME: {
                int g = b.length > 0 ? b[0] & 0xFF : 0;
                if (g >= GROUPS) return status(req, 5);
                byte[] name = ("CH " + label(g)).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                byte[] out = new byte[2 + Proto.GROUP_NAME_LEN];
                out[1] = (byte) g;
                System.arraycopy(name, 0, out, 2, Math.min(name.length, Proto.GROUP_NAME_LEN));
                return reply(req, out);
            }
            case Proto.CMD_READ_FREQ_RANGE:
                return reply(req, Uv5rMini.bandsBody(gmrs));
            case Proto.CMD_READ_RF_CH: {
                int rel = b.length > 0 ? b[0] & 0xFF : 0;
                if (rel >= size()) return status(req, 5);
                // a channel just written isn't cached, so this goes to the radio
                Channel c = readChannel(first() + rel, false);
                if (c == null) return null;
                c.id = rel;                     // the app's number for it, in this window
                byte[] rec = c.encode();
                byte[] out = new byte[1 + rec.length];
                System.arraycopy(rec, 0, out, 1, rec.length);
                return reply(req, out);
            }
            case Proto.CMD_WRITE_RF_CH: {
                Channel c = Channel.decode(b, 0, b.length);
                if (c.id >= size()) return status(req, 5);
                c.id += first();                // the Mini's own channel
                return writeChannel(c) ? status(req, 0) : status(req, 6);
            }
            default:
                return status(req, 1);      // NOT_SUPPORTED: renaming groups and the rest
        }
    }

    /** A status reply: on, idle, and which window the app is looking through. */
    static byte[] statusBody(int g) {
        Bits.Writer w = new Bits.Writer();
        w.write(0, 8);                                   // OK
        w.bool(true).bool(false).bool(false).bool(false); // on, not transmitting, squelch, receiving
        w.write(0, 2).bool(false).bool(false);           // dual watch, scanning, FM radio
        w.write(0, 4);                                   // channel (low bits)
        w.bool(false).bool(false).bool(false).write(0, 1);
        w.write(0, 4).write(g, 6).write(0, 4).write(0, 2); // rssi, group, channel (high bits)
        return w.toBytes();
    }

    private static Proto.Msg reply(Proto.Msg req, byte[] body) {
        return new Proto.Msg(req.group, true, req.command, body);
    }

    private static Proto.Msg status(Proto.Msg req, int s) {
        return reply(req, new byte[]{(byte) s});
    }
}
