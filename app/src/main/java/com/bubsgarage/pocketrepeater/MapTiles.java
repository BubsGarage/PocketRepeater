package com.bubsgarage.pocketrepeater;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.LruCache;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Draws map tiles in the app's own colours: land near black, water, woods, roads and borders in shades of the theme.
 * Drawing happens in the background. Zoomed in past what's on the phone, it draws the nearest coarser tile's data
 * sharply at the new size, so a saved area still works at every zoom.
 */
final class MapTiles {
    /** Pixels along a drawn tile's side, and how many dp that side is on screen, about. */
    static final int PX = 1024;
    private static final float DP = PX / 370f;
    private static final int MAX_STEP = 5;          // how much coarser data may be before it's no use
    static final int MAX_DRAW_ZOOM = 17;

    static final class Label {
        String text;
        int kind;                       // PLACE, PEAK, ROAD
        double rank;                    // lower draws first
        double wx, wy;                  // world position, 0-1
        float size;                     // dp
    }

    static final int PLACE = 0, PEAK = 1, ROAD = 2;

    static final class Tile {
        Bitmap bmp;
        int sourceZoom;
        final List<Label> labels = new ArrayList<>();
    }

    private static final Set<String> LAYERS = new HashSet<>(Arrays.asList("landcover", "park", "water", "waterway",
            "transportation", "boundary", "building", "aeroway", "place", "mountain_peak", "transportation_name"));

    final TileCache store;
    private final Runnable redraw;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final LruCache<Long, Tile> mem = new LruCache<Long, Tile>(
            (int) Math.max(24, Math.min(64, Runtime.getRuntime().maxMemory() / 6 >> 20))) {
        @Override
        protected int sizeOf(Long k, Tile t) {
            return PX * PX * 2 >> 20;       // MB
        }
    };
    private final Set<Long> drawing = ConcurrentHashMap.newKeySet();
    private final Map<Long, Integer> nothing = new ConcurrentHashMap<>();       // looked, and nothing was on the phone
    private volatile int arrivals, style;
    private volatile HrlTheme theme;

    MapTiles(TileCache store, HrlTheme theme, Runnable redraw) {
        this.store = store;
        this.theme = theme;
        this.redraw = redraw;
    }

    void setTheme(HrlTheme t) {
        if (t == theme) return;
        theme = t;
        reset();
    }

    /** Forget what's drawn (the theme changed, or an area was saved or deleted). */
    void reset() {
        style++;
        arrivals++;
        mem.evictAll();
        nothing.clear();
    }

    /** New tiles came in: anything drawn from coarser data, or not at all, is worth another look. */
    void arrived() {
        arrivals++;
        redraw.run();
    }

    /**
     * The drawn tile if it's ready, else null. Asks for the tile's data when fetch is set, and draws what's on the phone
     * in the background.
     */
    Tile get(int z, int x, int y, boolean fetch) {
        if (!MapMath.validY(y, z)) return null;
        x = MapMath.wrapX(x, z);
        long id = MapMath.tileId(z, x, y);
        Tile t = mem.get(id);
        int best = Math.min(z, MapSource.MAX_ZOOM);
        if (t != null && t.sourceZoom >= best) return t;
        if (fetch) store.want(best, x >> (z - best), y >> (z - best));
        int now = arrivals;
        Integer looked = nothing.get(id);
        if ((looked == null || looked != now) && drawing.add(id)) {
            final int fx = x, sty = style, had = t == null ? -1 : t.sourceZoom;
            pool.execute(() -> {
                try {
                    Tile n = make(z, fx, y, had);
                    nothing.put(id, now);
                    if (n != null && sty == style) {
                        mem.put(id, n);
                        redraw.run();
                    }
                } catch (Throwable e) {
                    nothing.put(id, now);
                } finally {
                    drawing.remove(id);
                }
            });
        }
        return t;
    }

    /** What's already drawn, without asking for anything. */
    Tile peek(int z, int x, int y) {
        return MapMath.validY(y, z) ? mem.get(MapMath.tileId(z, MapMath.wrapX(x, z), y)) : null;
    }

    private Tile make(int z, int x, int y, int had) throws IOException {
        int best = Math.min(z, MapSource.MAX_ZOOM);
        for (int sz = best; sz >= Math.max(0, best - MAX_STEP) && sz > had; sz--) {
            int k = z - sz;
            byte[] d = store.read(sz, x >> k, y >> k);
            if (d == null) continue;
            Map<String, Mvt.Layer> layers;
            try {
                layers = Mvt.read(d, LAYERS);
            } catch (IOException e) {
                continue;                       // a damaged tile: use a coarser one
            }
            Tile t = draw(layers, z, x, y, sz, theme);
            t.sourceZoom = sz;
            return t;
        }
        return null;
    }

    static int blend(int a, int b, double k) {
        return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * k),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * k),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k));
    }

    /** Draws tile z/x/y from the layers of the source tile at zoom sz that contains it. */
    static Tile draw(Map<String, Mvt.Layer> layers, int z, int x, int y, int sz, HrlTheme th) {
        Tile t = new Tile();
        t.bmp = Bitmap.createBitmap(PX, PX, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(t.bmp);
        int ink = th.color(HrlTheme.SEC0);
        c.drawColor(blend(Color.BLACK, ink, 0.05));
        int k = z - sz;
        double scale = (double) (1 << k) * PX;
        double ox = (x - ((x >> k) << k)) * (double) PX, oy = (y - ((y >> k) << k)) * (double) PX;

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);

        for (Mvt.Feature f : features(layers, "landcover")) {
            String cl = f.str("class");
            if (f.type != Mvt.POLYGON) continue;
            if (cl.equals("wood")) fill.setColor(blend(Color.BLACK, ink, 0.12));
            else if (cl.equals("ice")) fill.setColor(blend(Color.BLACK, ink, 0.2));
            else continue;
            c.drawPath(path(f, layers.get("landcover").extent, scale, ox, oy, true), fill);
        }
        fill.setColor(blend(Color.BLACK, ink, 0.09));
        for (Mvt.Feature f : features(layers, "park")) {
            if (f.type == Mvt.POLYGON) c.drawPath(path(f, layers.get("park").extent, scale, ox, oy, true), fill);
        }
        int water = blend(Color.BLACK, th.color(HrlTheme.SUB), 0.24);
        fill.setColor(water);
        for (Mvt.Feature f : features(layers, "water")) {
            if (f.type == Mvt.POLYGON) c.drawPath(path(f, layers.get("water").extent, scale, ox, oy, true), fill);
        }
        line.setColor(water);
        for (Mvt.Feature f : features(layers, "waterway")) {
            if (f.type != Mvt.LINE) continue;
            line.setStrokeWidth((f.str("class").equals("river") ? 1.6f : 0.8f) * DP);
            c.drawPath(path(f, layers.get("waterway").extent, scale, ox, oy, false), line);
        }
        if (z >= 14) {
            fill.setColor(blend(Color.BLACK, ink, 0.17));
            for (Mvt.Feature f : features(layers, "building")) {
                if (f.type == Mvt.POLYGON) c.drawPath(path(f, layers.get("building").extent, scale, ox, oy, true), fill);
            }
        }
        line.setColor(blend(Color.BLACK, ink, 0.28));
        for (Mvt.Feature f : features(layers, "aeroway")) {
            if (f.type != Mvt.LINE) continue;
            line.setStrokeWidth((f.str("class").equals("runway") ? 4f : 1f) * DP);
            c.drawPath(path(f, layers.get("aeroway").extent, scale, ox, oy, false), line);
        }

        // roads, small ones first so the big ones stay on top
        List<Mvt.Feature> roads = new ArrayList<>(features(layers, "transportation"));
        Collections.sort(roads, (a, b) -> Integer.compare(roadSize(a), roadSize(b)));
        for (Mvt.Feature f : roads) {
            int s = roadSize(f);
            if (s < 0 || f.type != Mvt.LINE) continue;
            float w = roadWidth(s, z);
            if (w <= 0) continue;
            line.setStrokeWidth(w * DP);
            line.setColor(blend(Color.BLACK, ink, s >= 6 ? 0.85 : s == 5 ? 0.62 : s == 4 ? 0.5 : s == 3 ? 0.4 : s == 0 ? 0.24 : 0.3));
            c.drawPath(path(f, layers.get("transportation").extent, scale, ox, oy, false), line);
        }

        line.setStrokeCap(Paint.Cap.BUTT);
        for (Mvt.Feature f : features(layers, "boundary")) {
            double lvl = f.num("admin_level", 9);
            if (f.type != Mvt.LINE || lvl > 4 || f.num("maritime", 0) == 1) continue;
            line.setStrokeWidth((lvl <= 2 ? 1.8f : 1.1f) * DP);
            line.setPathEffect(new DashPathEffect(new float[]{6 * DP, 4 * DP}, 0));
            line.setColor(th.color(HrlTheme.FRAME));
            c.drawPath(path(f, layers.get("boundary").extent, scale, ox, oy, false), line);
        }
        labels(t, layers, z, x, y, scale, ox, oy);
        return t;
    }

    private static List<Mvt.Feature> features(Map<String, Mvt.Layer> layers, String name) {
        Mvt.Layer l = layers.get(name);
        return l == null ? Collections.emptyList() : l.features;
    }

    /** 7 motorway ... 1 service road, 0 railway, -1 not drawn. */
    private static int roadSize(Mvt.Feature f) {
        switch (f.str("class")) {
            case "motorway": return f.num("ramp", 0) == 1 ? 4 : 7;
            case "trunk": return f.num("ramp", 0) == 1 ? 4 : 6;
            case "primary": return 5;
            case "secondary": return 4;
            case "tertiary": return 3;
            case "minor": return 2;
            case "service":
            case "track": return 1;
            case "rail": return 0;
            default: return -1;
        }
    }

    private static float roadWidth(int s, int z) {
        float grow = z <= 8 ? 0.6f : z <= 10 ? 0.8f : z <= 12 ? 1f : z == 13 ? 1.35f : z == 14 ? 1.9f : 2.8f;
        switch (s) {
            case 7: return 2.3f * grow;
            case 6: return 2f * grow;
            case 5: return z < 7 ? 0 : 1.6f * grow;
            case 4: return z < 9 ? 0 : 1.2f * grow;
            case 3: return z < 11 ? 0 : 1f * grow;
            case 2: return z < 12 ? 0 : 0.7f * grow;
            case 1: return z < 14 ? 0 : 0.5f * grow;
            case 0: return z < 10 ? 0 : 0.6f;
            default: return 0;
        }
    }

    private static Path path(Mvt.Feature f, int extent, double scale, double ox, double oy, boolean close) {
        Path p = new Path();
        p.setFillType(Path.FillType.EVEN_ODD);
        double m = scale / extent;
        for (int[] q : f.parts) {
            if (q.length < 4) continue;
            p.moveTo((float) (q[0] * m - ox), (float) (q[1] * m - oy));
            for (int i = 2; i + 1 < q.length; i += 2) p.lineTo((float) (q[i] * m - ox), (float) (q[i + 1] * m - oy));
            if (close) p.close();
        }
        return p;
    }

    private static void labels(Tile t, Map<String, Mvt.Layer> layers, int z, int x, int y, double scale, double ox, double oy) {
        double world = 1 << z;
        for (Mvt.Feature f : features(layers, "place")) {
            float size;
            double rank = f.num("rank", 20);
            switch (f.str("class")) {
                case "state": size = z >= 4 && z <= 6 ? 12 : 0; rank += 5; break;
                case "city": size = 14; break;
                case "town": size = z >= 7 ? 12.5f : 0; rank += 20; break;
                case "village": size = z >= 10 ? 11.5f : 0; rank += 40; break;
                case "suburb":
                case "hamlet": size = z >= 12 ? 11 : 0; rank += 60; break;
                case "neighbourhood":
                case "quarter": size = z >= 13 ? 10.5f : 0; rank += 80; break;
                default: size = 0;
            }
            if (size > 0) point(t, f, layers.get("place").extent, name(f), PLACE, rank, size, world, x, y, scale, ox, oy);
        }
        if (z >= 9) for (Mvt.Feature f : features(layers, "mountain_peak")) {
            point(t, f, layers.get("mountain_peak").extent, name(f), PEAK, 45 + f.num("rank", 5), 10.5f, world, x, y, scale, ox, oy);
        }
        if (z >= 8) {
            Set<String> seen = new HashSet<>();
            for (Mvt.Feature f : features(layers, "transportation_name")) {
                String ref = f.str("ref").split(";")[0].trim(), cl = f.str("class");
                boolean big = cl.equals("motorway") || cl.equals("trunk") || (z >= 10 && cl.equals("primary"));
                if (!big || ref.isEmpty() || ref.length() > 6 || f.type != Mvt.LINE || !seen.add(ref)) continue;
                int extent = layers.get("transportation_name").extent;
                double m = scale / extent;
                for (int[] q : f.parts) {
                    int i = q.length / 4 * 2;
                    if (add(t, ref, ROAD, 30, 10, (q[i] * m - ox) / PX, (q[i + 1] * m - oy) / PX, world, x, y)) break;
                }
            }
        }
    }

    private static String name(Mvt.Feature f) {
        for (String k : new String[]{"name:latin", "name_en", "name"}) if (!f.str(k).isEmpty()) return f.str(k);
        return "";
    }

    private static void point(Tile t, Mvt.Feature f, int extent, String text, int kind, double rank, float size, double world,
                              int x, int y, double scale, double ox, double oy) {
        if (f.parts.isEmpty() || text.isEmpty()) return;
        double m = scale / extent;
        int[] q = f.parts.get(0);
        add(t, text, kind, rank, size, (q[0] * m - ox) / PX, (q[1] * m - oy) / PX, world, x, y);
    }

    /** Only labels inside the tile itself: its margins repeat the neighbours'. */
    private static boolean add(Tile t, String text, int kind, double rank, float size, double fx, double fy, double world, int x, int y) {
        if (fx < 0 || fx >= 1 || fy < 0 || fy >= 1) return false;
        Label l = new Label();
        l.text = text;
        l.kind = kind;
        l.rank = rank;
        l.size = size;
        l.wx = (x + fx) / world;
        l.wy = (y + fy) / world;
        t.labels.add(l);
        return true;
    }

    void close() {
        pool.shutdownNow();
        store.close();
    }
}
