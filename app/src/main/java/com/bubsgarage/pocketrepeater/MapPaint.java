package com.bubsgarage.pocketrepeater;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Puts the drawn tiles and their place names on a canvas. The full-screen map and the radar both use it. */
final class MapPaint {
    private MapPaint() {}

    static final class Count {
        int shown, missing, coarse;
    }

    /** The tile zoom that looks right on this screen: a tile is about 370 dp wide. */
    static int tileZoom(double zoom, float density) {
        double z = zoom - Math.log(1.45 * density) / Math.log(2);
        return (int) Math.max(0, Math.min(MapTiles.MAX_DRAW_ZOOM, Math.round(z)));
    }

    /** Draws the map with (cx, cy) in world pixels at this zoom in the middle of a w x h canvas. */
    static Count draw(Canvas c, MapTiles tiles, HrlTheme th, Typeface font, double cx, double cy, double zoom, int w, int h,
                      float density, boolean fetch, List<RectF> taken) {
        Count res = new Count();
        int tz = tileZoom(zoom, density);
        double size = MapMath.TILE * Math.pow(2, zoom - tz);
        double left = cx - w / 2.0, top = cy - h / 2.0;
        int x0 = (int) Math.floor(left / size), x1 = (int) Math.floor((left + w) / size);
        int y0 = (int) Math.floor(top / size), y1 = (int) Math.floor((top + h) / size);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        RectF dst = new RectF();
        Rect src = new Rect();
        List<MapTiles.Label> labels = new ArrayList<>();
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                if (!MapMath.validY(y, tz)) continue;
                MapTiles.Tile t = tiles.get(tz, x, y, fetch);
                float sx = (float) (x * size - left), sy = (float) (y * size - top);
                dst.set(sx, sy, (float) (sx + size + 0.6), (float) (sy + size + 0.6));
                if (t != null) {
                    c.drawBitmap(t.bmp, null, dst, p);
                    res.shown++;
                    if (t.sourceZoom < Math.min(tz, MapSource.MAX_ZOOM)) res.coarse++;
                    int turn = Math.floorDiv(x, 1 << tz);       // the world repeats east and west
                    for (MapTiles.Label l : t.labels) if (turn == 0) labels.add(l);
                    continue;
                }
                res.missing++;
                for (int k = 1; k <= 4 && tz - k >= 0; k++) {      // something blurry beats a black square while it draws
                    MapTiles.Tile up = tiles.peek(tz - k, x >> k, y >> k);
                    if (up == null) continue;
                    int s = MapTiles.PX >> k, mask = (1 << k) - 1;
                    src.set((x & mask) * s, (y & mask) * s, ((x & mask) + 1) * s, ((y & mask) + 1) * s);
                    c.drawBitmap(up.bmp, src, dst, p);
                    break;
                }
            }
        }
        names(c, labels, th, font, MapMath.TILE * Math.pow(2, zoom), left, top, w, h, density, taken);
        return res;
    }

    private static void names(Canvas c, List<MapTiles.Label> labels, HrlTheme th, Typeface font, double world, double left, double top,
                              int w, int h, float density, List<RectF> taken) {
        Collections.sort(labels, (a, b) -> Double.compare(a.rank, b.rank));
        Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        txt.setTypeface(font);
        txt.setTextAlign(Paint.Align.CENTER);
        Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
        Map<String, float[]> said = new HashMap<>();
        List<RectF> used = new ArrayList<>(taken);
        int n = 0;
        for (MapTiles.Label l : labels) {
            float x = (float) (l.wx * world - left), y = (float) (l.wy * world - top);
            if (x < 0 || x > w || y < 0 || y > h) continue;
            float s = l.size * density;
            txt.setTextSize(s);
            float half = txt.measureText(l.text) / 2 + 3 * density;
            float up = s * 0.75f, down = s * 0.45f;
            if (l.kind == MapTiles.PEAK) {
                up += s * 0.9f;                 // the triangle sits above the name
            }
            RectF r = new RectF(x - half, y - up, x + half, y + down);
            boolean hit = false;
            for (RectF o : used) if (RectF.intersects(o, r)) {
                hit = true;
                break;
            }
            float[] was = said.get(l.text);
            if (hit || (was != null && Math.hypot(was[0] - x, was[1] - y) < 160 * density)) continue;
            used.add(r);
            said.put(l.text, new float[]{x, y});
            if (l.kind == MapTiles.ROAD) {
                box.setStyle(Paint.Style.FILL);
                box.setColor(Color.BLACK);
                c.drawRect(r, box);
                box.setStyle(Paint.Style.STROKE);
                box.setStrokeWidth(density);
                box.setColor(th.color(HrlTheme.FRAME));
                c.drawRect(r, box);
                txt.setColor(th.color(HrlTheme.SUB));
                c.drawText(l.text, x, y + s * 0.2f, txt);
            } else {
                int col = MapTiles.blend(th.color(l.kind == MapTiles.PEAK ? HrlTheme.SUB : HrlTheme.SEC0), Color.WHITE, l.size >= 14 ? 0.5 : 0.25);
                halo(c, l.text, x, y + s * 0.2f, txt, col, density);
                if (l.kind == MapTiles.PEAK) {
                    Path tri = new Path();
                    tri.moveTo(x, y - s * 1.45f);
                    tri.lineTo(x + s * 0.4f, y - s * 0.75f);
                    tri.lineTo(x - s * 0.4f, y - s * 0.75f);
                    tri.close();
                    box.setStyle(Paint.Style.FILL);
                    box.setColor(col);
                    c.drawPath(tri, box);
                }
            }
            if (++n >= 60) break;
        }
    }

    /** Text with a black edge, readable over anything. */
    static void halo(Canvas c, String s, float x, float y, Paint txt, int color, float density) {
        txt.setStyle(Paint.Style.STROKE);
        txt.setStrokeWidth(3f * density);
        txt.setStrokeJoin(Paint.Join.ROUND);
        txt.setColor(Color.BLACK);
        c.drawText(s, x, y, txt);
        txt.setStyle(Paint.Style.FILL);
        txt.setColor(color);
        c.drawText(s, x, y, txt);
    }
}
