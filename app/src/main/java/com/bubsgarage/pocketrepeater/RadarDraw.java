package com.bubsgarage.pocketrepeater;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Draws the radar: you at the centre, range rings, compass marks and a blip for each repeater, coloured by band.
 * With map tiles it draws the map underneath, in the theme's colours.
 */
final class RadarDraw {
    private RadarDraw() {
    }

    /** What a draw produced: where each repeater landed (NaN if off the radar) and whether map tiles are missing. */
    static final class Result {
        float[] x, y;
        int tilesShown, tilesMissing;
        float radius, cx, cy;
    }

    static int bandColor(HrlTheme t, Repeater r) {
        if (r.winlink) return winlinkColor(t);
        switch (r.band()) {
            case "2M": return t.color(HrlTheme.HOT);
            case "70CM": return t.color(HrlTheme.STN);
            case "GMRS": return gmrsColor(t);
            case "1.25M": return t.color(HrlTheme.SUB);
            default: return t.color(HrlTheme.SEC1);
        }
    }

    /** GMRS gets a colour of its own: whichever of a few stands out most from this theme's other pins. */
    static int gmrsColor(HrlTheme t) {
        int[] used = {t.color(HrlTheme.HOT), t.color(HrlTheme.STN), t.color(HrlTheme.SUB), t.color(HrlTheme.SEC1), t.color(HrlTheme.ALERT)};
        return farthest(used, new int[]{0xFF5FFF5F, 0xFFFF8700, 0xFFAF87FF, 0xFF5FAFFF, 0xFFFF5FD7});
    }

    /** Winlink access points: another colour of their own, apart from the bands and GMRS. */
    static int winlinkColor(HrlTheme t) {
        int[] used = {t.color(HrlTheme.HOT), t.color(HrlTheme.STN), t.color(HrlTheme.SUB), t.color(HrlTheme.SEC1),
                t.color(HrlTheme.ALERT), gmrsColor(t)};
        return farthest(used, new int[]{0xFFFFFF5F, 0xFF5FFFFF, 0xFFFF8700, 0xFFAF87FF, 0xFF5FFF5F, 0xFFFFFFFF});
    }

    private static int farthest(int[] used, int[] choices) {
        int best = 0;
        double bd = -1;
        for (int c : choices) {
            double d = 1e9;
            for (int u : used) {
                d = Math.min(d, Math.pow(Color.red(c) - Color.red(u), 2) + Math.pow(Color.green(c) - Color.green(u), 2)
                        + Math.pow(Color.blue(c) - Color.blue(u), 2));
            }
            if (d > bd) {
                bd = d;
                best = c;
            }
        }
        return best;
    }

    static Result draw(Bitmap bmp, HrlTheme t, Typeface font, double lat, double lon, double rangeKm, boolean km,
                       List<Repeater> reps, Set<String> marks, String selected, MapTiles tiles, float density) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.BLACK);
        Result res = new Result();
        float textPx = Math.max(18f, h / 34f);
        float margin = textPx * 1.6f;
        float cx = w / 2f, cy = h / 2f;
        float radius = Math.min(w, h) / 2f - margin;
        res.radius = radius;
        res.cx = cx;
        res.cy = cy;
        double zoom = MapMath.zoomFor(lat, rangeKm, radius);
        double[] ctr = MapMath.world(lat, lon, zoom);

        Path circle = new Path();
        circle.addCircle(cx, cy, radius, Path.Direction.CW);

        // ---- the map underneath
        if (tiles != null) {
            c.save();
            c.clipPath(circle);
            MapPaint.Count n = MapPaint.draw(c, tiles, t, font, ctr[0], ctr[1], zoom, w, h, density, true, new java.util.ArrayList<>());
            c.restore();
            res.tilesShown = n.shown;
            res.tilesMissing = n.missing + n.coarse;
        }

        // ---- rings, cross and compass
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Math.max(2f, w / 400f));
        int frame = t.color(HrlTheme.FRAME);
        int dim = t.color(HrlTheme.DIM);
        Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        txt.setTypeface(font);
        txt.setTextSize(textPx * 0.85f);
        double unit = km ? 1.0 : Geo.KM_PER_MI;
        double rangeUnits = rangeKm / unit;
        for (int i = 1; i <= 4; i++) {
            float rr = radius * i / 4f;
            line.setColor(i == 4 ? frame : dim);
            c.drawCircle(cx, cy, rr, line);
            txt.setColor(dim);
            String lab = fmt(rangeUnits * i / 4.0) + (i == 4 ? (km ? " km" : " mi") : "");
            c.drawText(lab, cx + rr * 0.707f + 4, cy - rr * 0.707f - 4, txt);
        }
        line.setColor(dim);
        c.drawLine(cx - radius, cy, cx + radius, cy, line);
        c.drawLine(cx, cy - radius, cx, cy + radius, line);
        txt.setColor(t.color(HrlTheme.SUB));
        txt.setTextSize(textPx);
        txt.setTextAlign(Paint.Align.CENTER);
        float half = textPx * 0.35f;
        c.drawText("N", cx, cy - radius - textPx * 0.45f, txt);
        c.drawText("S", cx, cy + radius + textPx * 1.15f, txt);
        c.drawText("E", cx + radius + textPx * 0.7f, cy + half, txt);
        c.drawText("W", cx - radius - textPx * 0.7f, cy + half, txt);

        // ---- repeaters
        int n = reps.size();
        res.x = new float[n];
        res.y = new float[n];
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Math.max(2.5f, w / 300f));
        float blip = Math.max(6f, w / 110f);
        txt.setTextAlign(Paint.Align.LEFT);
        txt.setTextSize(textPx * 0.8f);
        boolean labelsAll = n <= 20;
        int selIdx = -1;
        for (int pass = 0; pass < 2; pass++) {       // unmarked first, marked on top
            for (int i = 0; i < n; i++) {
                Repeater r = reps.get(i);
                boolean on = marks.contains(r.key());
                if ((pass == 0) == on) continue;
                res.x[i] = Float.NaN;
                res.y[i] = Float.NaN;
                if (!r.hasLoc()) continue;
                double[] p = MapMath.world(r.lat, r.lon, zoom);
                float x = (float) (cx + p[0] - ctr[0]), y = (float) (cy + p[1] - ctr[1]);
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) > (radius + blip) * (radius + blip)) continue;
                res.x[i] = x;
                res.y[i] = y;
                int col = bandColor(t, r);
                dot.setColor(col);
                c.drawCircle(x, y, on ? blip * 1.35f : blip, dot);
                if (on) {
                    ring.setColor(t.color(HrlTheme.HOT));
                    c.drawCircle(x, y, blip * 2.1f, ring);
                }
                if (r.key().equals(selected)) selIdx = i;
                if (labelsAll || on) {
                    txt.setColor(on ? t.color(HrlTheme.HOT) : col);
                    c.drawText(r.call.isEmpty() ? "?" : fit(r.call, 9), x + blip * 1.8f, y - blip * 0.6f, txt);
                }
            }
        }
        if (selIdx >= 0) {
            float x = res.x[selIdx], y = res.y[selIdx];
            ring.setColor(Color.WHITE);
            c.drawCircle(x, y, blip * 3f, ring);
            Repeater r = reps.get(selIdx);
            txt.setColor(Color.WHITE);
            txt.setTextSize(textPx * 0.95f);
            c.drawText(r.call.isEmpty() ? "?" : fit(r.call, 10), x + blip * 3.4f, y + textPx * 0.35f, txt);
        }

        // ---- you, at the centre
        Paint me = new Paint(Paint.ANTI_ALIAS_FLAG);
        me.setColor(t.color(HrlTheme.HOT));
        float s = blip * 1.6f;
        Path tri = new Path();
        tri.moveTo(cx, cy - s);
        tri.lineTo(cx + s * 0.75f, cy + s * 0.7f);
        tri.lineTo(cx - s * 0.75f, cy + s * 0.7f);
        tri.close();
        c.drawPath(tri, me);
        ring.setColor(t.color(HrlTheme.HOT));
        c.drawCircle(cx, cy, s * 1.6f, ring);
        return res;
    }

    private static String fmt(double v) {
        return v < 10 && Math.abs(v - Math.round(v)) > 0.05 ? String.format(Locale.US, "%.1f", v) : String.valueOf(Math.round(v));
    }

    private static String fit(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n);
    }
}
