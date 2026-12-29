package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ChirpCsvTest {
    private static final String HEAD = "Location,Name,Frequency,Duplex,Offset,Tone,rToneFreq,cToneFreq,DtcsCode,DtcsPolarity,RxDtcsCode,"
            + "CrossMode,Mode,TStep,Skip,Power,Comment,URCALL,RPT1CALL,RPT2CALL,DVCODE\n";
    /** What a UV-Pro says it tunes. */
    private static final List<Proto.Band> UVPRO = Arrays.asList(new Proto.Band(108, 136, 1), new Proto.Band(136, 174, 2), new Proto.Band(400, 520, 2));

    private static ChirpCsv.Row one(String line) {
        List<ChirpCsv.Row> l = ChirpCsv.read(HEAD + line + "\n", UVPRO, true);
        assertEquals(1, l.size());
        return l.get(0);
    }

    @Test
    public void offsets() {
        ChirpCsv.Row r = one("1,PALOMAR,146.730000,-,0.600000,Tone,107.2,88.5,023,NN,023,Tone->Tone,FM,5.00,,5.0W,,,,,");
        assertEquals("", r.problem);
        assertEquals(146_730_000L, r.rxHz);
        assertEquals(146_130_000L, r.txHz);
        assertEquals(10720, r.txSub);
        assertEquals(0, r.rxSub);
        assertTrue(r.wide && r.scan && r.ticked && r.isRepeater());
        assertEquals("H", r.power);
        assertEquals(452_025_000L, one("1,A,447.025,+,5.000000,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,").txHz);
        assertEquals(146_520_000L, one("1,A,146.52,,0.600000,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,").txHz);
        assertEquals(147_500_000L, one("1,A,146.52,split,147.500000,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,").txHz);
        ChirpCsv.Row off = one("1,A,162.55,off,0.0,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,");
        assertTrue(off.rxOnly && !off.outsideHam());
        assertEquals("exact, not a rounded float", 462_562_500L, one("1,A,462.562500,,0,,88.5,88.5,023,NN,023,,NFM,5.00,,,,,,,").rxHz);
    }

    @Test
    public void tones() {
        ChirpCsv.Row r = one("1,A,146.73,-,0.6,TSQL,88.5,100.0,023,NN,023,,FM,5.00,,,,,,,");
        assertEquals("TSQL uses the ToneSql column", 10000, r.txSub);
        assertEquals(10000, r.rxSub);
        r = one("1,A,146.73,-,0.6,DTCS,88.5,88.5,023,NN,754,,FM,5.00,,,,,,,");
        assertEquals(23, r.txSub);
        assertEquals(23, r.rxSub);
        r = one("1,A,146.73,-,0.6,Cross,123.0,100.0,023,NN,754,Tone->DTCS,FM,5.00,,,,,,,");
        assertEquals(12300, r.txSub);
        assertEquals(754, r.rxSub);
        r = one("1,A,146.73,-,0.6,Cross,123.0,100.0,025,NN,754,DTCS->Tone,FM,5.00,,,,,,,");
        assertEquals(25, r.txSub);
        assertEquals(10000, r.rxSub);
        r = one("1,A,146.73,-,0.6,Cross,123.0,100.0,025,NN,754,->Tone,FM,5.00,,,,,,,");
        assertEquals(0, r.txSub);
        assertEquals(10000, r.rxSub);
        r = one("1,A,146.73,-,0.6,Cross,123.0,100.0,025,NR,754,DTCS->,FM,5.00,,,,,,,");
        assertEquals("the unused side's polarity doesn't matter", "", r.problem);
        assertEquals(25, r.txSub);
        assertTrue(one("1,A,146.73,-,0.6,DTCS,88.5,88.5,023,RN,023,,FM,5.00,,,,,,,").problem.contains("reversed DCS"));
        assertTrue(one("1,A,146.73,-,0.6,DTCS,88.5,88.5,024,NN,023,,FM,5.00,,,,,,,").problem.contains("DCS code \"024\""));
        assertTrue(one("1,A,146.73,-,0.6,Tone,,88.5,023,NN,023,,FM,5.00,,,,,,,").problem.contains("tone is missing"));
        assertEquals("unused tone columns are ignored", 0, one("1,A,146.52,,0,,88.5,88.5,023,RR,023,,FM,5.00,,,,,,,").txSub);
    }

    @Test
    public void widthPowerAndSkip() {
        ChirpCsv.Row r = one("1,A,155.0,,0,,88.5,88.5,023,NN,023,,NFM,5.00,S,1.0W,,,,,");
        assertFalse(r.wide);
        assertFalse(r.scan);
        assertEquals("L", r.power);
        assertEquals("M", one("1,A,155.0,,0,,88.5,88.5,023,NN,023,,FM,5.00,,2.5W,,,,,").power);
        assertEquals("H", one("1,A,155.0,,0,,88.5,88.5,023,NN,023,,FM,5.00,,50W,,,,,").power);
        assertEquals("L", one("1,A,155.0,,0,,88.5,88.5,023,NN,023,,FM,5.00,,500mW,,,,,").power);
        assertEquals("L", one("1,A,155.0,,0,,88.5,88.5,023,NN,023,,FM,5.00,,Low,,,,,").power);
        assertEquals("no power column: high, like the app's other channels", "H", one("1,A,155.0,,0,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,").power);
        assertEquals("no medium on this radio", "L", Fit.power(2.5, false));
    }

    @Test
    public void whatTheRadioCantUse() {
        String[][] t = {
                {"1,A,145.67,,0,,88.5,88.5,023,NN,023,,DV,5.00,,,,,,,", "DV isn't analog FM"},
                {"1,A,440.0,,0,,88.5,88.5,023,NN,023,,DMR,5.00,,,,,,,", "DMR isn't analog FM"},
                {"1,A,7.2,,0,,88.5,88.5,023,NN,023,,LSB,5.00,,,,,,,", "LSB"},
                {"1,A,99.5,,0,,88.5,88.5,023,NN,023,,WFM,5.00,,,,,,,", "broadcast FM"},
                {"1,A,223.5,,0,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,", "can't tune 223.5000"},
                {"1,A,,,0,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,", "no frequency"},
                {"1,A,abc,,0,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,", "isn't a frequency"},
                {"1,A,146.7,-,x,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,", "isn't an offset"},
                {"1,A,146.7,-,0.6,Weird,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,", "tone mode"},
                {"1,A,1294.5,,0,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,", "can't tune"},
        };
        for (String[] x : t) {
            ChirpCsv.Row r = one(x[0]);
            assertTrue(x[0] + " -> " + r.problem, r.problem.contains(x[1]));
            assertFalse(r.usable() || r.ticked || r.outsideHam());
        }
    }

    @Test
    public void aircraftBandListensInAm() {
        ChirpCsv.Row r = one("1,TOWER,118.6,,0,,88.5,88.5,023,NN,023,,AM,5.00,,,,,,,");
        assertTrue(r.problem, r.usable() && r.am && r.rxOnly);
        Channel c = new Channel();
        r.putIn(c);
        assertEquals(1, c.rxMod);
        assertTrue(c.txDisable);
        assertTrue("same on a UV-5R Mini", Uv5rMini.toChannel(0, Uv5rMini.fromChannel(c, null), false).sameSettings(c));
        assertFalse(one("1,T,118.6,,0,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,").usable());
    }

    @Test
    public void transmitOutsideTheHamBands() {
        assertTrue(one("1,MURS,151.82,,0,,88.5,88.5,023,NN,023,,NFM,5.00,,,,,,,").outsideHam());
        assertTrue(one("1,GMRS,462.55,+,5,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,").outsideHam());
        assertTrue("a bad offset", one("1,X,147.9,+,0.6,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,").outsideHam());
        assertFalse(one("1,HAM,146.52,,0,,88.5,88.5,023,NN,023,,FM,5.00,,,,,,,").outsideHam());
        ChirpCsv.Row r = one("1,MURS,151.82,,0,Tone,88.5,88.5,023,NN,023,,NFM,5.00,,,,,,,");
        r.txOffByUser = true;
        assertFalse(r.outsideHam());
        Channel c = new Channel();
        r.putIn(c);
        assertTrue(c.txDisable);
        // a GMRS radio: it can hear the ham bands but only transmits on GMRS
        ChirpCsv.Row g = ChirpCsv.read(HEAD + "1,A,146.73,-,0.6,Tone,107.2,88.5,023,NN,023,,FM,5.00,,,,,,,", Uv5rMini.bands(true), false).get(0);
        assertTrue(g.usable() && g.rxOnly);
        assertTrue(g.notes.toString(), g.notes.get(0).contains("can't transmit on 146.1300"));
    }

    @Test
    public void names() {
        assertEquals("PALOMAR", ChirpCsv.shorten("PALOMAR"));
        assertEquals("Mt Woodson", ChirpCsv.shorten("Mt Woodson"));
        for (String s : new String[]{"Palomar Mountain Repeater", "San Diego County ARES", "W6NWG/R Palomar", "Escondido VHF", "aaaaaaaaaaaaaaaaaaa", "Café Müller Straße"}) {
            String n = ChirpCsv.shorten(s);
            System.out.println("chirp name: " + s + " -> " + n);
            assertTrue(s + " -> " + n, Repeater.validName(n));
        }
        List<ChirpCsv.Row> l = ChirpCsv.read(HEAD + "1,SAN DIEGO COUNTY 1,146.52,,0,,88.5,88.5,023,NN,023,,FM,5,,,,,,,\n"
                + "2,SAN DIEGO COUNTY 2,146.53,,0,,88.5,88.5,023,NN,023,,FM,5,,,,,,,\n3,,146.54,,0,,88.5,88.5,023,NN,023,,FM,5,,,,,,,\n", UVPRO, true);
        assertNotEquals(l.get(0).name, l.get(1).name);
        assertEquals("", l.get(2).name);
    }

    @Test
    public void filesFromOtherPlaces() {
        // old CHIRP without the Rx code, cross mode and power columns; Windows line ends; a quoted name; a blank line; a byte order mark
        List<ChirpCsv.Row> l = ChirpCsv.read("\uFEFFLocation,Name,Frequency,Duplex,Offset,Tone,rToneFreq,cToneFreq,DtcsCode,DtcsPolarity,Mode,TStep,Skip,Comment\r\n"
                + "0,\"A, \"\"B\"\"\",146.940000,-,0.600000,Tone,100.0,88.5,023,NN,FM,5.00,,\"two\r\nlines\"\r\n\r\n1,,,,,,,,,,,,,\r\n"
                + "7,LAST,446.000000,,0,,88.5,88.5,023,NN,FM,5.00,,", new ArrayList<>(), true);
        assertEquals(2, l.size());
        assertEquals("A, \"B\"", l.get(0).fileName);
        assertEquals(2, l.get(0).line);
        assertEquals("LAST", l.get(1).name);
        assertEquals(6, l.get(1).line);
        assertEquals("semicolons", 146_520_000L, ChirpCsv.read(HEAD.replace(',', ';') + "1;A;146.52;;0;;88.5;88.5;023;NN;023;;FM;5;;;;;;;", UVPRO, true).get(0).rxHz);
        for (String bad : new String[]{"", "hello", "a,b,c\n1,2,3\n", "Name,Frequency\nA,146.52\n", HEAD}) {
            try {
                ChirpCsv.read(bad, UVPRO, true);
                fail(bad);
            } catch (IllegalArgumentException e) {
                assertFalse(e.getMessage().isEmpty());
            }
        }
    }

    @Test
    public void everythingSurvivesTheRadio() {
        ChirpCsv.Row r = one("1,PALOMAR,146.73,-,0.6,Cross,107.2,88.5,023,NN,754,Tone->DTCS,NFM,5.00,S,2.5W,,,,,");
        Channel c = new Channel();
        r.putIn(c);
        byte[] b = c.encode();
        Channel back = Channel.decode(b, 0, b.length);
        assertTrue(back.sameSettings(c));
        assertEquals("PALOMAR", back.name());
        assertEquals(146_130_000L, back.txHz);
        assertEquals(10720, back.txSub);
        assertEquals(754, back.rxSub);
        assertFalse(back.wide || back.scan || back.maxPower);
        assertTrue(back.medPower);
        assertTrue("importing the same file again finds it", Fit.same(back, r.rxHz, r.txHz, false, r.txSub, r.rxSub));
    }
}
