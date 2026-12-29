package com.bubsgarage.pocketrepeater;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

/** The map tile reader, on tiles put together by hand from the published format. */
public class MvtTest {
    private static byte[] field(int n, byte[] body) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        varint(o, n << 3 | 2);
        varint(o, body.length);
        o.write(body, 0, body.length);
        return o.toByteArray();
    }

    private static byte[] number(int n, int v) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        varint(o, n << 3);
        varint(o, v);
        return o.toByteArray();
    }

    private static void varint(ByteArrayOutputStream o, int v) {
        while ((v & ~0x7f) != 0) {
            o.write(v & 0x7f | 0x80);
            v >>>= 7;
        }
        o.write(v);
    }

    private static byte[] join(byte[]... p) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] b : p) o.write(b, 0, b.length);
        return o.toByteArray();
    }

    private static byte[] ints(int... v) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int x : v) varint(o, x);
        return o.toByteArray();
    }

    private static byte[] tile() {
        // the spec's own example: a polygon 3,6 8,12 20,34 closed, as move 1, line 2, close
        byte[] water = join(field(2, ints(0, 0)), number(3, 3), field(4, ints(9, 6, 12, 18, 10, 12, 24, 44, 15)));
        byte[] layer = join(number(15, 2), field(1, "water".getBytes()), field(2, water), field(3, "class".getBytes()),
                field(4, field(1, "lake".getBytes())), number(5, 4096));
        byte[] other = join(field(1, "poi".getBytes()), number(5, 4096));
        return join(field(3, layer), field(3, other));
    }

    private static final Set<String> WANT = new HashSet<>(Arrays.asList("water", "place"));

    @Test
    public void readsTheSpecsExample() throws IOException {
        Map<String, Mvt.Layer> m = Mvt.read(tile(), WANT);
        assertEquals("only the layers asked for", Collections.singleton("water"), m.keySet());
        Mvt.Feature f = m.get("water").features.get(0);
        assertEquals(Mvt.POLYGON, f.type);
        assertEquals("lake", f.str("class"));
        assertArrayEquals(new int[]{3, 6, 8, 12, 20, 34}, f.parts.get(0));
    }

    @Test
    public void gzippedEmptyAndBroken() throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(o)) {
            g.write(tile());
        }
        assertEquals(1, Mvt.read(o.toByteArray(), WANT).size());
        assertTrue(Mvt.read(new byte[0], WANT).isEmpty());
        try {
            Mvt.read(Arrays.copyOf(tile(), 30), WANT);
            fail("a cut-off tile should say so");
        } catch (IOException expected) {
        }
    }

    @Test
    public void findsTheTilesInTheServersIndex() throws IOException {
        assertEquals("https://tiles.openfreemap.org/planet/20261227_080001_pt/{z}/{x}/{y}.pbf", MapSource.template(
                "{\"tilejson\":\"3.0.0\",\"tiles\":[\"https://tiles.openfreemap.org/planet/20261227_080001_pt/{z}/{x}/{y}.pbf\"],\"maxzoom\":14}"));
        try {
            MapSource.template("{\"error\":\"down\"}");
            fail();
        } catch (IOException expected) {
        }
    }
}
