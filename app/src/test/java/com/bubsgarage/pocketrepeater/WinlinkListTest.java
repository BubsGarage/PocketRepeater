package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class WinlinkListTest {
    @Test
    public void columnsLikePatRmslist() {
        String s = "callsign  [gridsquare] dist    Az mode(s)                  Dial freq    Center freq\n"
                + "KO6GVH-12 [DM13jc]       3   225 Packet 1200              145.050 MHz  145.050 MHz\n"
                + "W6ABC-10  [DM12kw]      38   190 Packet 9600              440.950 MHz  440.950 MHz\n"
                + "N0CALL    [DM13]        50    12 VARA FM                  145.090 MHz  145.090 MHz\n";
        List<Repeater> l = WinlinkList.parse(s.replace("[", "").replace("]", ""));
        assertEquals(3, l.size());
        Repeater a = l.get(0);
        assertTrue(a.winlink);
        assertEquals("KO6GVH-12", a.call);
        assertEquals(145_050_000L, a.outHz);
        assertEquals(0, a.offHz);
        assertEquals("PACKET 1200", a.mode);
        assertEquals(33.1, a.lat, 0.1);
        assertEquals(-117.2, a.lon, 0.1);
        assertEquals("W|KO6GVH-12|145050000", a.key());
        assertEquals("PACKET 9600", l.get(1).mode);                  // 9600 is a baud rate, not a frequency
        assertEquals(440_950_000L, l.get(1).outHz);
        assertEquals("VARA FM", l.get(2).mode);
        assertEquals(Repeater.ROUGH, l.get(2).where);                // 4-character grid: rough spot
    }

    @Test
    public void csvWithHeaders() {
        String s = "Callsign,Gridsquare,Frequency,Mode,Baud\n"
                + "KO6GVH-12,DM13jc,145050000,Packet,1200\n"
                + "\"W6XYZ-10\",DM12lw,145.630,VARA FM,\n"
                + "K6HF,DM13,14105.0,Pactor,\n"
                + "bad line,,,\n";
        List<Repeater> l = WinlinkList.parse(s);
        assertEquals(3, l.size());
        assertEquals(145_050_000L, l.get(0).outHz);
        assertEquals("PACKET 1200", l.get(0).mode);
        assertEquals(145_630_000L, l.get(1).outHz);
        assertEquals(14_105_000L, l.get(2).outHz);                   // kHz with a decimal
    }

    @Test
    public void frequencies() {
        assertEquals(145_050_000L, WinlinkList.freq("145.050"));
        assertEquals(145_050_000L, WinlinkList.freq("145050"));
        assertEquals(145_050_000L, WinlinkList.freq("145050000"));
        assertEquals(7_101_000L, WinlinkList.freq("7101.0"));
        assertEquals(0, WinlinkList.freq("9600"));
        assertEquals(0, WinlinkList.freq("12"));
        assertEquals(0, WinlinkList.freq("abc"));
    }

    @Test
    public void duplicatesAndJunk() {
        String s = "# Winlink channel list\nKO6GVH-12 DM13jc 145.050 1200\nKO6GVH-12 DM13jc 145.050 1200\nhello world\n";
        assertEquals(1, WinlinkList.parse(s).size());
    }

    @Test
    public void gatewayJsonKeepsVhfUhfPacket1200() {
        String j = "{\"Gateways\":[{\"Callsign\":\"KO6GVH-10\",\"Latitude\":33.1219,\"Longitude\":-117.1542,"
                + "\"LastStatus\":\"Sun, 06 Dec 2026 17:28:00 UTC\",\"Comments\":\"San Elijo  Hills\",\"GatewayChannels\":["
                + "{\"Frequency\":145050000,\"SupportedModes\":\"Packet 1200\",\"Gridsquare\":\"DM13jc\",\"OperatingHours\":\"00-23\"},"
                + "{\"Frequency\":440950000,\"SupportedModes\":\"Packet 9600\",\"Gridsquare\":\"DM13jc\"},"
                + "{\"Frequency\":7101200,\"SupportedModes\":\"Packet 1200\",\"Gridsquare\":\"DM13jc\"}]},"
                + "{\"Callsign\":\"W6XYZ-10\",\"LastStatus\":\"Wed, 02 Dec 2026 01:00:00 UTC\",\"GatewayChannels\":["
                + "{\"Frequency\":144990000,\"SupportedModes\":\"Packet 1200\",\"Gridsquare\":\"DM12\",\"OperatingHours\":\"06-22\"}]},"
                + "{\"Callsign\":\"N0HF\",\"GatewayChannels\":[{\"Frequency\":14105000,\"SupportedModes\":\"VARA HF\"}]}]}";
        assertTrue(WinlinkList.isGatewayJson(j));
        WinlinkList.Gateways g = WinlinkList.parseGateways(j);
        assertEquals(2, g.list.size());
        Repeater a = g.list.get(0);
        assertEquals("W|KO6GVH-10|145050000", a.key());
        assertEquals("PACKET 1200", a.mode);
        assertEquals(33.1219, a.lat, 1e-6);
        assertEquals(Repeater.GOOD, a.where);
        assertEquals("Grid DM13JC · hours 24h · last status Dec 6 2026 · San Elijo Hills", a.notes);
        Repeater b = g.list.get(1);
        assertEquals(Repeater.ROUGH, b.where);                      // no lat/lon: a 4-character grid's middle
        assertTrue(b.notes.contains("hours 06-22"));
        assertEquals("Dec 6 2026", WinlinkList.day(g.newest));
        assertEquals(2, WinlinkList.parseAny(j).size());
    }
}
