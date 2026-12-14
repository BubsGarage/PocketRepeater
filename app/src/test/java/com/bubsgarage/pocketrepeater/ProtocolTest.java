package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

/**
 * Checks the bit layout against a second, independent way of building the same bytes
 * (a string of 0s and 1s, field by field, in benlink's order).
 */
public class ProtocolTest {

    private static String bin(long v, int n) {
        StringBuilder s = new StringBuilder(Long.toBinaryString(v));
        while (s.length() < n) s.insert(0, '0');
        return s.toString();
    }

    private static byte[] fromBits(String bits) {
        assertEquals(0, bits.length() % 8);
        byte[] out = new byte[bits.length() / 8];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(bits.substring(i * 8, i * 8 + 8), 2);
        return out;
    }

    /** Channel 8 "PALOMAR": RX 146.730, TX 146.130, TX tone 107.2, RX DCS 023, wide, high power, scan on. */
    private static byte[] palomarBytes() {
        StringBuilder b = new StringBuilder();
        b.append(bin(7, 8));                 // channel_id
        b.append(bin(0, 2));                 // tx_mod FM
        b.append(bin(146_130_000L, 30));     // tx_freq Hz
        b.append(bin(0, 2));                 // rx_mod FM
        b.append(bin(146_730_000L, 30));     // rx_freq Hz
        b.append(bin(10720, 16));            // tx_sub_audio 107.2
        b.append(bin(23, 16));               // rx_sub_audio DCS 023
        b.append("1");  // scan
        b.append("1");  // tx_at_max_power
        b.append("0");  // talk_around
        b.append("1");  // bandwidth wide
        b.append("0");  // pre_de_emph_bypass
        b.append("0");  // sign
        b.append("0");  // tx_at_med_power
        b.append("0");  // tx_disable
        b.append("0");  // fixed_freq
        b.append("0");  // fixed_bandwidth
        b.append("0");  // fixed_tx_power
        b.append("0");  // mute
        b.append("0000"); // pad
        byte[] name = "PALOMAR".getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < 10; i++) b.append(bin(i < name.length ? name[i] : 0, 8));
        return fromBits(b.toString());
    }

    @Test
    public void channelDecodes() {
        byte[] raw = palomarBytes();
        assertEquals(Channel.LEN, raw.length);
        Channel c = Channel.decode(raw, 0, raw.length);
        assertEquals(7, c.id);
        assertEquals(146_730_000L, c.rxHz);
        assertEquals(146_130_000L, c.txHz);
        assertEquals("107.2", Channel.subAudio(c.txSub));
        assertEquals("D023", Channel.subAudio(c.rxSub));
        assertTrue(c.scan);
        assertTrue(c.maxPower);
        assertTrue(c.wide);
        assertFalse(c.txDisable);
        assertEquals("PALOMAR", c.name());
        assertEquals("-0.600", c.offset());
        assertEquals("H", c.power());
        assertEquals("146.7300", Channel.mhz(c.rxHz));
    }

    @Test
    public void channelReencodesExactly() {
        byte[] raw = palomarBytes();
        assertArrayEquals(raw, Channel.decode(raw, 0, raw.length).encode());
    }

    @Test
    public void dmrChannelRoundTrip() {
        byte[] base = palomarBytes();
        byte[] raw = new byte[Channel.LEN_DMR];
        System.arraycopy(base, 0, raw, 0, base.length);
        raw[25] = (byte) 0x3A; // tx_color 3, rx_color 10
        raw[26] = (byte) 0x80; // slot 1
        Channel c = Channel.decode(raw, 0, raw.length);
        assertTrue(c.dmr);
        assertEquals(3, c.txColor);
        assertEquals(10, c.rxColor);
        assertEquals(1, c.slot);
        assertArrayEquals(raw, c.encode());
    }

    @Test
    public void readReplyParses() {
        // reply header: group 2, reply bit set, command 13 -> 00 02 80 0d, then status 00, then channel
        byte[] ch = palomarBytes();
        byte[] msg = new byte[5 + ch.length];
        msg[1] = 2;
        msg[2] = (byte) 0x80;
        msg[3] = 13;
        msg[4] = 0;
        System.arraycopy(ch, 0, msg, 5, ch.length);
        Proto.Msg m = Proto.decode(msg);
        assertEquals(2, m.group);
        assertTrue(m.reply);
        assertEquals(Proto.CMD_READ_RF_CH, m.command);
        assertEquals(Proto.OK, m.status());
        Channel c = Channel.decode(m.body, 1, m.body.length - 1);
        assertEquals("PALOMAR", c.name());
    }

    @Test
    public void requestsEncode() {
        assertEquals("00 02 00 04 03", Bits.hex(Proto.getDevInfo()));
        assertEquals("00 02 00 0d 05", Bits.hex(Proto.readRfCh(5)));
        assertEquals("00 02 00 14", Bits.hex(Proto.getHtStatus()));
        Channel c = Channel.decode(palomarBytes(), 0, Channel.LEN);
        byte[] w = Proto.writeRfCh(c);
        assertEquals("00 02 00 0e", Bits.hex(java.util.Arrays.copyOf(w, 4)));
        assertEquals(29, w.length);
    }

    @Test
    public void groupCommands() {
        assertEquals("00 02 00 3c 02", Bits.hex(Proto.setRegion(2)));          // SET_REGION 60, group 3
        assertEquals("00 02 00 49 05", Bits.hex(Proto.readRegionName(5)));     // READ_REGION_NAME 73
        assertEquals("00 02 00 3b 01 48 4f 4d 45 00 00 00 00 00 00",            // WRITE_REGION_NAME 59
                Bits.hex(Proto.writeRegionName(1, "HOME")));
        assertEquals(15, Proto.writeRegionName(0, "TOOLONGNAME123").length);   // name cut to 10 bytes
        // reply body: status 0, group 1, "HOME" zero padded
        assertEquals("HOME", Proto.regionName(new byte[]{0, 1, 'H', 'O', 'M', 'E', 0, 0, 0, 0, 0, 0}));
        assertEquals("", Proto.regionName(new byte[]{0, 1, 0, 0}));
    }

    @Test
    public void clearChannel() {
        Channel c = Channel.decode(palomarBytes(), 0, Channel.LEN);
        c.clear();
        assertTrue(c.isEmpty());
        assertEquals("", c.name());
        assertEquals(7, c.id);
        Channel back = Channel.decode(c.encode(), 0, Channel.LEN);
        assertTrue(back.isEmpty());
        assertEquals(0, back.txSub);
    }

    @Test
    public void sameSettingsIgnoresSpareBits() {
        byte[] a = palomarBytes();
        byte[] b = a.clone();
        b[14] |= 0x01;                         // a pad bit the radio might set by itself
        Channel x = Channel.decode(a, 0, a.length), y = Channel.decode(b, 0, b.length);
        assertTrue(x.sameSettings(y));
        assertEquals("only spare bits", x.differences(y));
        y.rxHz = 146_520_000L;
        assertFalse(x.sameSettings(y));
        assertTrue(x.differences(y).startsWith("rx 146.7300 -> 146.5200"));
    }

    @Test
    public void freqRanges() {
        // HTCommander's worked example from a dual-band HT
        byte[] body = Bits.fromHex("00 40 6C 40 88 80 88 00 AE 01 2C 02 26 81 90 02 08 40 00 00 00");
        java.util.List<Proto.Band> b = Proto.parseFreqRange(body);
        assertEquals(4, b.size());
        assertEquals("108-136 AM RX", b.get(0).toString());
        assertEquals("136-174 TX/RX", b.get(1).toString());
        assertEquals("300-550 RX", b.get(2).toString());
        assertEquals("400-520 TX/RX", b.get(3).toString());
        assertTrue(b.get(1).has(146_520_000L));
        assertFalse(b.get(1).has(222_000_000L));
        // AP-2 / D9000 style, with a 200-200 entry that must be skipped
        java.util.List<Proto.Band> c = Proto.parseFreqRange(Bits.fromHex("00 80 88 00 AE 00 C8 00 C8 81 90 01 E0 00 00 00 00"));
        assertEquals(2, c.size());
        assertEquals("400-480 TX/RX", c.get(1).toString());
        assertEquals("00 02 00 27 00", Bits.hex(Proto.readFreqRange()));
    }

    @Test
    public void gaiaFrame() {
        assertEquals("ff 01 00 01 00 02 00 0d 05", Bits.hex(Proto.gaiaWrap(Proto.readRfCh(5))));
    }

    @Test
    public void devInfoParses() {
        StringBuilder b = new StringBuilder();
        b.append(bin(0, 8));        // status
        b.append(bin(1, 8));        // vendor
        b.append(bin(258, 16));     // product
        b.append(bin(3, 8));        // hw
        b.append(bin(0x0123, 16));  // soft ver
        b.append("110000");         // radio, medium power, 4 flags
        b.append(bin(6, 6));        // region_count
        b.append("1010");           // noaa, gmrs, vfo, dmr
        b.append(bin(30, 8));       // channel_count
        b.append(bin(2, 4));        // freq ranges
        b.append("0000");           // 2 bools + pad
        Proto.DevInfo d = Proto.DevInfo.decode(fromBits(b.toString()));
        assertEquals(258, d.productId);
        assertEquals("1.35", d.softVersion());
        assertEquals(6, d.regionCount);
        assertEquals(30, d.channelCount);
        assertTrue(d.supportMediumPower);
        assertTrue(d.supportVfo);
        assertFalse(d.gmrs);
    }

    @Test
    public void statusParses() {
        StringBuilder b = new StringBuilder();
        b.append(bin(0, 8));     // status ok
        b.append("1000");        // power on, tx, sq, rx
        b.append("00");          // double channel
        b.append("00");          // scan, radio
        b.append(bin(0x5, 4));   // channel lower
        b.append("0000");        // gps, hfp, aoc, unknown
        b.append(bin(10, 4));    // rssi
        b.append(bin(2, 6));     // region (0-based) -> group 3
        b.append(bin(1, 4));     // channel upper -> channel 21 (0x15)
        b.append("00");
        Proto.HtStatus s = Proto.HtStatus.decode(fromBits(b.toString()));
        assertTrue(s.extended);
        assertEquals(2, s.currentRegion);
        assertEquals(0x15, s.currentChannel);
    }

    @Test
    public void bitsAgreeWithBigInteger() {
        Bits.Writer w = new Bits.Writer();
        w.write(5, 3).write(1_000_000_007L, 30).write(0x7F, 7).write(0x1234, 16);
        byte[] out = w.toBytes();
        BigInteger expect = BigInteger.valueOf(5).shiftLeft(53)
                .or(BigInteger.valueOf(1_000_000_007L).shiftLeft(23))
                .or(BigInteger.valueOf(0x7F).shiftLeft(16))
                .or(BigInteger.valueOf(0x1234));
        assertEquals(expect, new BigInteger(1, out));
    }
}
