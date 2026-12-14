package com.bubsgarage.pocketrepeater;

/**
 * Benshi radio command protocol (BTECH UV-Pro / UV-50PRO / GMRS-Pro, Vero VR-N76 / VR-N7600, Radioddity GA-5WB).
 *
 * Message layout (MSB first):
 *   command_group 16 bits (2 = basic, 10 = extended)
 *   is_reply      1 bit
 *   command       15 bits
 *   body          rest
 *
 * Over BLE each message goes out as-is. Over Bluetooth Classic (RFCOMM) it is wrapped in a GAIA frame:
 *   ff 01 flags len  + message (len = message length - 4) [+ checksum if flags&1]
 *
 * Protocol reverse-engineered by Kyle Husmann's benlink project (Apache-2.0).
 */
final class Proto {
    private Proto() {}

    static final int GROUP_BASIC = 2;

    static final int CMD_GET_DEV_INFO = 4;
    static final int CMD_EVENT_NOTIFICATION = 9;
    static final int CMD_READ_SETTINGS = 10;
    static final int CMD_READ_RF_CH = 13;
    static final int CMD_WRITE_RF_CH = 14;
    static final int CMD_GET_HT_STATUS = 20;
    static final int CMD_READ_FREQ_RANGE = 39;
    static final int CMD_WRITE_REGION_NAME = 59;
    static final int CMD_SET_REGION = 60;        // the radio does not reply to this one
    static final int CMD_READ_REGION_NAME = 73;
    static final int GROUP_NAME_LEN = 10;

    // reply status codes
    static final int OK = 0;
    static final String[] STATUS_NAMES = {
            "SUCCESS", "NOT_SUPPORTED", "NOT_AUTHENTICATED", "INSUFFICIENT_RESOURCES",
            "AUTHENTICATING", "INVALID_PARAMETER", "INCORRECT_STATE", "IN_PROGRESS"
    };

    static String statusName(int s) {
        return s >= 0 && s < STATUS_NAMES.length ? STATUS_NAMES[s] : "STATUS_" + s;
    }

    static final class Msg {
        final int group;
        final boolean reply;
        final int command;
        final byte[] body;

        Msg(int group, boolean reply, int command, byte[] body) {
            this.group = group;
            this.reply = reply;
            this.command = command;
            this.body = body;
        }

        /** First body byte of a reply is the status. -1 if there is no body. */
        int status() {
            return body.length > 0 ? body[0] & 0xFF : -1;
        }
    }

    static byte[] encode(int command, byte[] body) {
        Bits.Writer w = new Bits.Writer();
        w.write(GROUP_BASIC, 16).bool(false).write(command, 15).bytes(body);
        return w.toBytes();
    }

    static Msg decode(byte[] b) {
        if (b == null || b.length < 4) return null;
        Bits.Reader r = new Bits.Reader(b);
        int group = r.read(16);
        boolean reply = r.bool();
        int cmd = r.read(15);
        byte[] body = new byte[b.length - 4];
        System.arraycopy(b, 4, body, 0, body.length);
        return new Msg(group, reply, cmd, body);
    }

    // --- requests ---

    static byte[] getDevInfo() {
        return encode(CMD_GET_DEV_INFO, new byte[]{3});
    }

    static byte[] getHtStatus() {
        return encode(CMD_GET_HT_STATUS, new byte[0]);
    }

    static byte[] readRfCh(int channelId) {
        return encode(CMD_READ_RF_CH, new byte[]{(byte) channelId});
    }

    static byte[] writeRfCh(Channel ch) {
        return encode(CMD_WRITE_RF_CH, ch.encode());
    }

    // --- the radio's tunable bands (READ_FREQ_RANGE), as documented by HTCommander (Apache-2.0) ---

    static byte[] readFreqRange() {
        return encode(CMD_READ_FREQ_RANGE, new byte[]{0});
    }

    /** One band the radio reports: whole MHz edges and whether it can transmit there. */
    static final class Band {
        final int lowMhz, highMhz;
        final int cap;          // 0 = FM receive, 1 = AM receive, 2 = FM transmit + receive

        Band(int lowMhz, int highMhz, int cap) {
            this.lowMhz = lowMhz;
            this.highMhz = highMhz;
            this.cap = cap;
        }

        boolean has(long hz) {
            return hz >= lowMhz * 1_000_000L && hz <= highMhz * 1_000_000L;
        }

        @Override
        public String toString() {
            return lowMhz + "-" + highMhz + (cap == 2 ? " TX/RX" : cap == 1 ? " AM RX" : " RX");
        }
    }

    /**
     * Reply body: status, then big-endian uint16 (low, high) pairs. Low 14 bits = whole MHz;
     * the low edge's top 2 bits = capability. A zero edge ends the list; equal edges are skipped.
     */
    static java.util.List<Band> parseFreqRange(byte[] body) {
        java.util.List<Band> out = new java.util.ArrayList<>();
        for (int i = 1; i + 3 < body.length; i += 4) {
            int lo = ((body[i] & 0xFF) << 8) | (body[i + 1] & 0xFF);
            int hi = ((body[i + 2] & 0xFF) << 8) | (body[i + 3] & 0xFF);
            int loMhz = lo & 0x3FFF, hiMhz = hi & 0x3FFF;
            if (loMhz == 0 || hiMhz == 0) break;
            if (loMhz == hiMhz) continue;
            out.add(new Band(loMhz, hiMhz, (lo >> 14) & 3));
        }
        return out;
    }

    // --- channel groups ("regions"), as documented by HTCommander (Apache-2.0) ---

    /** Switch the radio to channel group g (0-based). No reply comes back. */
    static byte[] setRegion(int g) {
        return encode(CMD_SET_REGION, new byte[]{(byte) g});
    }

    static byte[] readRegionName(int g) {
        return encode(CMD_READ_REGION_NAME, new byte[]{(byte) g});
    }

    /** Group index + name, zero padded to 10 bytes. */
    static byte[] writeRegionName(int g, String name) {
        byte[] body = new byte[1 + GROUP_NAME_LEN];
        body[0] = (byte) g;
        byte[] n = name.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        System.arraycopy(n, 0, body, 1, Math.min(GROUP_NAME_LEN, n.length));
        return encode(CMD_WRITE_REGION_NAME, body);
    }

    /** Reply body: status, group index, name (zero padded). */
    static String regionName(byte[] body) {
        if (body.length < 3) return "";
        int end = 2;
        while (end < body.length && body[end] != 0) end++;
        return new String(body, 2, end - 2, java.nio.charset.StandardCharsets.UTF_8).trim();
    }

    // --- GAIA framing for RFCOMM (kept for a later Bluetooth Classic link) ---

    static byte[] gaiaWrap(byte[] msg) {
        byte[] out = new byte[msg.length + 4];
        out[0] = (byte) 0xFF;
        out[1] = 0x01;
        out[2] = 0x00;
        out[3] = (byte) (msg.length - 4);
        System.arraycopy(msg, 0, out, 4, msg.length);
        return out;
    }

    // --- replies ---

    static final class DevInfo {
        int vendorId, productId, hwVer, softVer;
        boolean supportRadio, supportMediumPower, supportNoaa, gmrs, supportVfo, supportDmr;
        int regionCount, channelCount, freqRangeCount;

        static DevInfo decode(byte[] body) {
            // body[0] is status
            Bits.Reader r = new Bits.Reader(body, 1, body.length - 1);
            DevInfo d = new DevInfo();
            d.vendorId = r.read(8);
            d.productId = r.read(16);
            d.hwVer = r.read(8);
            d.softVer = r.read(16);
            d.supportRadio = r.bool();
            d.supportMediumPower = r.bool();
            r.bool(); // fixed_loc_speaker_vol
            r.bool(); // not_support_soft_power_ctrl
            r.bool(); // have_no_speaker
            r.bool(); // have_hm_speaker
            d.regionCount = r.read(6);
            d.supportNoaa = r.bool();
            d.gmrs = r.bool();
            d.supportVfo = r.bool();
            d.supportDmr = r.bool();
            d.channelCount = r.read(8);
            if (r.remainingBits() >= 4) d.freqRangeCount = r.read(4);
            return d;
        }

        String softVersion() {
            return (softVer >> 8) + "." + (softVer & 0xFF);
        }

        @Override
        public String toString() {
            return "vendor " + vendorId + "  product " + productId + "  hw " + hwVer + "  fw " + softVersion()
                    + "\nchannels " + channelCount + "  groups " + regionCount
                    + "  medium power " + (supportMediumPower ? "yes" : "no")
                    + "  GMRS " + (gmrs ? "yes" : "no") + "  DMR " + (supportDmr ? "yes" : "no");
        }
    }

    static final class HtStatus {
        boolean powerOn, inTx, inRx, scanning;
        int currentChannel;   // 0-based
        int currentRegion = -1; // 0-based channel group, -1 if the radio doesn't say
        boolean extended;

        static HtStatus decode(byte[] body) {
            Bits.Reader r = new Bits.Reader(body, 1, body.length - 1);
            HtStatus s = new HtStatus();
            s.powerOn = r.bool();
            s.inTx = r.bool();
            r.bool(); // is_sq
            s.inRx = r.bool();
            r.read(2); // double_channel
            s.scanning = r.bool();
            r.bool(); // is_radio
            int chLower = r.read(4);
            r.bool(); // gps locked
            r.bool(); // hfp connected
            r.bool(); // aoc connected
            r.read(1);
            s.currentChannel = chLower;
            if (r.remainingBits() >= 16) {
                s.extended = true;
                r.read(4); // rssi
                s.currentRegion = r.read(6);
                int chUpper = r.read(4);
                s.currentChannel = chLower | (chUpper << 4);
            }
            return s;
        }
    }
}
