package com.bubsgarage.pocketrepeater;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * One memory channel (RfCh). 25 bytes, or 27 on DMR radios.
 *
 *   channel_id 8 | tx_mod 2 | tx_freq 30 (Hz) | rx_mod 2 | rx_freq 30 (Hz)
 *   tx_sub_audio 16 | rx_sub_audio 16
 *   scan, tx_at_max_power, talk_around, bandwidth, pre_de_emph_bypass, sign, tx_at_med_power,
 *   tx_disable, fixed_freq, fixed_bandwidth, fixed_tx_power, mute (1 bit each) | pad 4
 *   name 10 bytes (UTF-8, zero padded)
 *   [DMR only] tx_color 4 | rx_color 4 | slot 1 | pad 7
 *
 * Sub-audio: 0 = none, under 6700 = DCS code, otherwise CTCSS tone x 100 (e.g. 10720 = 107.2 Hz).
 */
final class Channel {
    static final int LEN = 25;
    static final int LEN_DMR = 27;
    static final String[] MODS = {"FM", "AM", "DMR", "?"};

    int id;
    int txMod, rxMod;
    long txHz, rxHz;
    int txSub, rxSub;
    boolean scan, maxPower, talkAround, wide, preDeEmphBypass, sign, medPower, txDisable,
            fixedFreq, fixedBandwidth, fixedTxPower, mute;
    int pad;
    byte[] nameBytes = new byte[10];

    boolean dmr;
    int txColor, rxColor, slot, pad2;

    /** Exact bytes as read from the radio, kept for the backup. */
    byte[] raw;

    static Channel decode(byte[] b, int offset, int len) {
        Bits.Reader r = new Bits.Reader(b, offset, len);
        Channel c = new Channel();
        c.id = r.read(8);
        c.txMod = r.read(2);
        c.txHz = r.readLong(30);
        c.rxMod = r.read(2);
        c.rxHz = r.readLong(30);
        c.txSub = r.read(16);
        c.rxSub = r.read(16);
        c.scan = r.bool();
        c.maxPower = r.bool();
        c.talkAround = r.bool();
        c.wide = r.bool();
        c.preDeEmphBypass = r.bool();
        c.sign = r.bool();
        c.medPower = r.bool();
        c.txDisable = r.bool();
        c.fixedFreq = r.bool();
        c.fixedBandwidth = r.bool();
        c.fixedTxPower = r.bool();
        c.mute = r.bool();
        c.pad = r.read(4);
        c.nameBytes = r.bytes(10);
        if (len >= LEN_DMR) {
            c.dmr = true;
            c.txColor = r.read(4);
            c.rxColor = r.read(4);
            c.slot = r.read(1);
            c.pad2 = r.read(7);
        }
        c.raw = new byte[len];
        System.arraycopy(b, offset, c.raw, 0, len);
        return c;
    }

    byte[] encode() {
        Bits.Writer w = new Bits.Writer();
        w.write(id, 8).write(txMod, 2).write(txHz, 30).write(rxMod, 2).write(rxHz, 30)
                .write(txSub, 16).write(rxSub, 16)
                .bool(scan).bool(maxPower).bool(talkAround).bool(wide).bool(preDeEmphBypass).bool(sign)
                .bool(medPower).bool(txDisable).bool(fixedFreq).bool(fixedBandwidth).bool(fixedTxPower).bool(mute)
                .write(pad, 4).bytes(nameBytes);
        if (dmr) w.write(txColor, 4).write(rxColor, 4).write(slot, 1).write(pad2, 7);
        return w.toBytes();
    }

    Channel copy() {
        byte[] b = raw != null ? raw : encode();
        Channel c = decode(b, 0, b.length);
        return c;
    }

    /**
     * Turns this channel slot into a repeater channel. Keeps the slot's id, padding and DMR fields
     * so the record stays the size and shape the radio expects.
     *
     * @param power   "H", "M" or "L"
     * @param tsql    also use the tone on receive (tone squelch)
     * @param rxOnly  disable transmit (e.g. GMRS on a ham-only radio)
     */
    void program(Repeater r, String power, boolean tsql, boolean rxOnly) {
        program(r, r.channelName(), power, tsql, rxOnly);
    }

    /** Same, with the name to show on the radio (up to 10 characters). */
    void program(Repeater r, String name, String power, boolean tsql, boolean rxOnly) {
        rxMod = 0;
        txMod = 0;
        rxHz = r.outHz;
        txHz = r.txHz();
        txSub = r.txTone;
        rxSub = tsql ? (r.rxTone != 0 ? r.rxTone : r.txTone) : 0;
        wide = true;
        maxPower = "H".equals(power);
        medPower = "M".equals(power);
        scan = true;
        talkAround = false;
        sign = true;          // every channel the UV-Pro saves has this bit set; set it too so writes match byte for byte
        txDisable = rxOnly;
        mute = false;
        fixedFreq = false;
        fixedBandwidth = false;
        fixedTxPower = false;
        setName(name == null ? r.channelName() : name.trim());   // "" = no name
    }

    /** Turns this slot into a plain channel: no tones, scan on. Used for the standard FRS/GMRS channels. */
    void programPlain(String name, long rx, long tx, boolean wideBand, String power) {
        programFull(name, rx, tx, 0, 0, wideBand, power, true, false, false);
    }

    /** Turns this slot into a channel with everything given. rxOnly turns transmit off; am is for the aircraft band. */
    void programFull(String name, long rx, long tx, int txTone, int rxTone, boolean wideBand, String power, boolean inScan,
                     boolean rxOnly, boolean am) {
        rxMod = am ? 1 : 0;
        txMod = am ? 1 : 0;
        rxHz = rx;
        txHz = tx;
        txSub = txTone;
        rxSub = rxTone;
        wide = wideBand;
        maxPower = "H".equals(power);
        medPower = "M".equals(power);
        scan = inScan;
        talkAround = false;
        sign = true;
        txDisable = rxOnly;
        mute = false;
        fixedFreq = false;
        fixedBandwidth = false;
        fixedTxPower = false;
        setName(name);
    }

    /** Turns this slot into an empty channel (what the radio stores for an unused slot). */
    void clear() {
        rxMod = 0;
        txMod = 0;
        rxHz = 0;
        txHz = 0;
        txSub = 0;
        rxSub = 0;
        scan = false;
        maxPower = false;
        talkAround = false;
        wide = false;
        preDeEmphBypass = false;
        sign = false;
        medPower = false;
        txDisable = false;
        fixedFreq = false;
        fixedBandwidth = false;
        fixedTxPower = false;
        mute = false;
        nameBytes = new byte[10];
    }

    /**
     * True if two channels have the same settings a person would notice: frequencies, modes,
     * tones, bandwidth, power, scan, transmit on/off and name. Spare bits the radio fills in
     * itself are ignored.
     */
    boolean sameSettings(Channel o) {
        return o != null && id == o.id && rxHz == o.rxHz && txHz == o.txHz && rxMod == o.rxMod && txMod == o.txMod
                && txSub == o.txSub && rxSub == o.rxSub && wide == o.wide && maxPower == o.maxPower
                && medPower == o.medPower && txDisable == o.txDisable && scan == o.scan && talkAround == o.talkAround
                && mute == o.mute && name().equals(o.name());
    }

    /** What differs, for the log: "rx 146.5200 -> 146.5250, name A -> B". */
    String differences(Channel o) {
        StringBuilder sb = new StringBuilder();
        if (rxHz != o.rxHz) sb.append(", rx ").append(mhz(rxHz)).append(" -> ").append(mhz(o.rxHz));
        if (txHz != o.txHz) sb.append(", tx ").append(mhz(txHz)).append(" -> ").append(mhz(o.txHz));
        if (rxMod != o.rxMod || txMod != o.txMod) sb.append(", mode");
        if (txSub != o.txSub) sb.append(", tx tone ").append(subAudio(txSub)).append(" -> ").append(subAudio(o.txSub));
        if (rxSub != o.rxSub) sb.append(", rx tone ").append(subAudio(rxSub)).append(" -> ").append(subAudio(o.rxSub));
        if (wide != o.wide) sb.append(", bandwidth");
        if (maxPower != o.maxPower || medPower != o.medPower) sb.append(", power ").append(power()).append(" -> ").append(o.power());
        if (txDisable != o.txDisable) sb.append(", tx on/off");
        if (scan != o.scan) sb.append(", scan");
        if (talkAround != o.talkAround) sb.append(", talkaround");
        if (mute != o.mute) sb.append(", mute");
        if (!name().equals(o.name())) sb.append(", name ").append(name()).append(" -> ").append(o.name());
        return sb.length() == 0 ? "only spare bits" : sb.substring(2);
    }

    String name() {
        int n = 0;
        while (n < nameBytes.length && nameBytes[n] != 0) n++;
        return new String(nameBytes, 0, n, StandardCharsets.UTF_8).trim();
    }

    void setName(String s) {
        byte[] src = s.getBytes(StandardCharsets.UTF_8);
        nameBytes = new byte[10];
        System.arraycopy(src, 0, nameBytes, 0, Math.min(10, src.length));
    }

    boolean isEmpty() {
        return rxHz == 0;
    }

    static String mhz(long hz) {
        return String.format(Locale.US, "%.4f", hz / 1_000_000.0);
    }

    static String subAudio(int v) {
        if (v == 0) return "";
        if (v < 6700) return String.format(Locale.US, "D%03d", v);
        return String.format(Locale.US, "%.1f", v / 100.0);
    }

    /** e.g. "T 107.2", "TSQL 100.0", "D023", or "" */
    String toneSummary() {
        String t = subAudio(txSub), r = subAudio(rxSub);
        if (t.isEmpty() && r.isEmpty()) return "";
        if (t.equals(r)) return (txSub < 6700 ? "" : "TSQL ") + t;
        if (r.isEmpty()) return (txSub < 6700 ? "" : "T ") + t;
        if (t.isEmpty()) return "R " + r;
        return "T " + t + " / R " + r;
    }

    /** "-0.600", "+5.000", "simplex" or "RX only" */
    String offset() {
        if (txDisable) return "RX only";
        long d = txHz - rxHz;
        if (d == 0) return "simplex";
        return String.format(Locale.US, "%+.3f", d / 1_000_000.0);
    }

    String power() {
        if (maxPower) return "H";
        if (medPower) return "M";
        return "L";
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("channel", id + 1);
        o.put("id", id);
        o.put("name", name());
        o.put("rx_mhz", mhz(rxHz));
        o.put("tx_mhz", mhz(txHz));
        o.put("rx_mod", MODS[rxMod & 3]);
        o.put("tx_mod", MODS[txMod & 3]);
        o.put("tx_tone", subAudio(txSub));
        o.put("rx_tone", subAudio(rxSub));
        o.put("bandwidth", wide ? "wide" : "narrow");
        o.put("power", power());
        o.put("scan", scan);
        o.put("talk_around", talkAround);
        o.put("tx_disable", txDisable);
        o.put("mute", mute);
        o.put("raw", Bits.hexCompact(raw != null ? raw : encode()));
        return o;
    }
}
