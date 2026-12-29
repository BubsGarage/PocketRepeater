package com.bubsgarage.pocketrepeater;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Reads Mapbox Vector Tiles (the published 2.1 format OpenFreeMap serves): a small protobuf reader and the geometry
 * commands. Pure Java, so it can be tested off the phone.
 */
final class Mvt {
    private Mvt() {}

    static final int POINT = 1, LINE = 2, POLYGON = 3;

    static final class Feature {
        int type;
        final Map<String, Object> tags = new HashMap<>();
        /** One entry per point group, line or ring: x0,y0,x1,y1... in tile units. */
        final List<int[]> parts = new ArrayList<>();

        String str(String k) {
            Object v = tags.get(k);
            return v == null ? "" : String.valueOf(v);
        }

        double num(String k, double none) {
            Object v = tags.get(k);
            return v instanceof Number ? ((Number) v).doubleValue() : none;
        }
    }

    static final class Layer {
        String name = "";
        int extent = 4096;
        final List<Feature> features = new ArrayList<>();
    }

    /** The wanted layers of a tile (gzipped or not), by name. An empty tile gives an empty map. */
    static Map<String, Layer> read(byte[] data, Set<String> want) throws IOException {
        Map<String, Layer> out = new HashMap<>();
        if (data.length == 0) return out;
        byte[] d = gunzip(data);
        try {
            Buf b = new Buf(d, 0, d.length);
            while (b.more()) {
                int tag = b.varint32();
                if (tag >>> 3 == 3 && (tag & 7) == 2) {
                    int n = b.len();
                    Layer l = layer(new Buf(d, b.p, b.p + n), want);
                    b.p += n;
                    if (l != null) out.put(l.name, l);
                } else {
                    b.skip(tag & 7);
                }
            }
        } catch (RuntimeException e) {
            throw new IOException("bad map tile: " + e.getMessage());
        }
        return out;
    }

    static byte[] gunzip(byte[] d) throws IOException {
        if (d.length < 2 || (d[0] & 0xff) != 0x1f || (d[1] & 0xff) != 0x8b) return d;
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(d))) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(d.length * 3);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toByteArray();
        }
    }

    private static Layer layer(Buf b, Set<String> want) {
        int start = b.p;
        Layer l = new Layer();
        while (b.more()) {                     // the name first: layers nobody draws are skipped whole
            int tag = b.varint32();
            if (tag >>> 3 == 1) {
                l.name = b.string();
                break;
            }
            b.skip(tag & 7);
        }
        if (!want.contains(l.name)) return null;
        b.p = start;
        List<String> keys = new ArrayList<>();
        List<Object> vals = new ArrayList<>();
        List<int[]> feats = new ArrayList<>();
        while (b.more()) {
            int tag = b.varint32();
            switch (tag >>> 3) {
                case 2: {
                    int n = b.len();
                    feats.add(new int[]{b.p, b.p + n});
                    b.p += n;
                    break;
                }
                case 3: keys.add(b.string()); break;
                case 4: {
                    int n = b.len();
                    vals.add(value(new Buf(b.d, b.p, b.p + n)));
                    b.p += n;
                    break;
                }
                case 5: l.extent = b.varint32(); break;
                default: b.skip(tag & 7);
            }
        }
        for (int[] f : feats) l.features.add(feature(new Buf(b.d, f[0], f[1]), keys, vals));
        return l;
    }

    private static Object value(Buf b) {
        Object v = "";
        while (b.more()) {
            int tag = b.varint32();
            switch (tag >>> 3) {
                case 1: v = b.string(); break;
                case 2: v = (double) Float.intBitsToFloat(b.fixed32()); break;
                case 3: v = Double.longBitsToDouble(b.fixed64()); break;
                case 4:
                case 5: v = b.varint(); break;
                case 6: {
                    long z = b.varint();
                    v = (z >>> 1) ^ -(z & 1);
                    break;
                }
                case 7: v = b.varint() != 0; break;
                default: b.skip(tag & 7);
            }
        }
        return v;
    }

    private static Feature feature(Buf b, List<String> keys, List<Object> vals) {
        Feature f = new Feature();
        while (b.more()) {
            int tag = b.varint32();
            switch (tag >>> 3) {
                case 2: {
                    int end = b.len();
                    end += b.p;
                    while (b.p < end) {
                        int k = b.varint32(), v = b.varint32();
                        f.tags.put(keys.get(k), vals.get(v));
                    }
                    break;
                }
                case 3: f.type = b.varint32(); break;
                case 4: {
                    int end = b.len();
                    end += b.p;
                    geometry(b, end, f);
                    break;
                }
                default: b.skip(tag & 7);
            }
        }
        return f;
    }

    private static void geometry(Buf b, int end, Feature f) {
        int x = 0, y = 0, n = 0;
        int[] cur = new int[32];
        while (b.p < end) {
            int cmd = b.varint32(), id = cmd & 7, count = cmd >>> 3;
            if (id == 7) continue;             // close: rings are closed when drawn
            for (int i = 0; i < count; i++) {
                int dx = b.varint32(), dy = b.varint32();
                x += (dx >>> 1) ^ -(dx & 1);
                y += (dy >>> 1) ^ -(dy & 1);
                if (id == 1 && n > 0) {
                    f.parts.add(java.util.Arrays.copyOf(cur, n));
                    n = 0;
                }
                if (n + 2 > cur.length) cur = java.util.Arrays.copyOf(cur, cur.length * 2);
                cur[n++] = x;
                cur[n++] = y;
            }
        }
        if (n > 0) f.parts.add(java.util.Arrays.copyOf(cur, n));
    }

    private static final class Buf {
        final byte[] d;
        int p;
        final int end;

        Buf(byte[] d, int p, int end) {
            if (end > d.length || p > end) throw new IllegalStateException("cut short");
            this.d = d;
            this.p = p;
            this.end = end;
        }

        boolean more() {
            return p < end;
        }

        long varint() {
            long v = 0;
            for (int s = 0; s < 64; s += 7) {
                byte c = d[p++];
                v |= (long) (c & 0x7f) << s;
                if (c >= 0) return v;
            }
            throw new IllegalStateException("bad number");
        }

        int varint32() {
            return (int) varint();
        }

        int len() {
            int n = varint32();
            if (n < 0 || n > end - p) throw new IllegalStateException("cut short");
            return n;
        }

        String string() {
            int n = len();
            String s = new String(d, p, n, StandardCharsets.UTF_8);
            p += n;
            return s;
        }

        int fixed32() {
            int v = 0;
            for (int i = 0; i < 4; i++) v |= (d[p++] & 0xff) << (8 * i);
            return v;
        }

        long fixed64() {
            long v = 0;
            for (int i = 0; i < 8; i++) v |= (long) (d[p++] & 0xff) << (8 * i);
            return v;
        }

        void skip(int wire) {
            switch (wire) {
                case 0: varint(); break;
                case 1: p += 8; break;
                case 2: {
                    int n = len();
                    p += n;
                    break;
                }
                case 5: p += 4; break;
                default: throw new IllegalStateException("odd field");
            }
        }
    }
}
