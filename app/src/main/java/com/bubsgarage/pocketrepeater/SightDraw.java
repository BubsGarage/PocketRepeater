package com.bubsgarage.pocketrepeater;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;

import java.util.Locale;

/**
 * The side view: the ground from you (left) to the repeater (right), the straight signal path over it, and a faint band
 * for the room the signal needs. The earth's curve is added to the ground, so the path stays a straight line.
 */
final class SightDraw {
    private SightDraw() {}

    static void draw(Bitmap bmp, HrlTheme th, Typeface font, Sight.Result r, double youAnt, double rptAnt, boolean km, String call) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.BLACK);
        float tx = Math.max(16f, h / 16f), left = tx * 0.6f, right = w - tx * 0.6f, top = tx * 2.6f, bottom = h - tx * 1.7f;
        int n = r.dist.length;
        double lo = 1e9, hi = -1e9;
        for (int i = 0; i < n; i++) {
            lo = Math.min(lo, r.ground[i] + r.bulge[i]);
            hi = Math.max(hi, Math.max(r.ground[i] + r.bulge[i], r.line[i]));
        }
        double span = Math.max(60, hi - lo);
        lo -= span * 0.12;
        hi = lo + span * 1.2;
        double d = r.dist[n - 1];
        double kx = (right - left) / d, ky = (bottom - top) / (hi - lo);

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path band = new Path();
        for (int i = 0; i < n; i++) {
            float x = (float) (left + r.dist[i] * kx), y = (float) (bottom - (r.line[i] + r.fresnel[i] - lo) * ky);
            if (i == 0) band.moveTo(x, y);
            else band.lineTo(x, y);
        }
        for (int i = n - 1; i >= 0; i--) band.lineTo((float) (left + r.dist[i] * kx), (float) (bottom - (r.line[i] - r.fresnel[i] - lo) * ky));
        band.close();
        c.save();
        c.clipRect(0, top - tx, w, bottom);
        p.setColor(MapTiles.blend(Color.BLACK, th.color(HrlTheme.STN), 0.22));
        c.drawPath(band, p);
        c.restore();

        Path ground = new Path(), edge = new Path();
        ground.moveTo(left, bottom);
        for (int i = 0; i < n; i++) {
            float x = (float) (left + r.dist[i] * kx), y = (float) (bottom - (r.ground[i] + r.bulge[i] - lo) * ky);
            ground.lineTo(x, y);
            if (i == 0) edge.moveTo(x, y);
            else edge.lineTo(x, y);
        }
        ground.lineTo(right, bottom);
        ground.close();
        p.setColor(MapTiles.blend(Color.BLACK, th.color(HrlTheme.SEC0), 0.35));
        c.drawPath(ground, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, w / 350f));
        p.setColor(th.color(HrlTheme.SEC0));
        c.drawPath(edge, p);

        // the antennas and the path, broken in the alert colour where the ground is in the way
        float y0 = (float) (bottom - (r.line[0] - lo) * ky), y1 = (float) (bottom - (r.line[n - 1] - lo) * ky);
        p.setColor(Color.WHITE);
        c.drawLine(left, (float) (bottom - (r.youGround - lo) * ky), left, y0, p);
        c.drawLine(right, (float) (bottom - (r.rptGround - lo) * ky), right, y1, p);
        p.setStrokeWidth(Math.max(3f, w / 260f));
        for (int i = 1; i < n; i++) {
            boolean under = r.line[i] < r.ground[i] + r.bulge[i] || r.line[i - 1] < r.ground[i - 1] + r.bulge[i - 1];
            p.setColor(th.color(under ? HrlTheme.ALERT : HrlTheme.STN));
            c.drawLine((float) (left + r.dist[i - 1] * kx), (float) (bottom - (r.line[i - 1] - lo) * ky),
                    (float) (left + r.dist[i] * kx), (float) (bottom - (r.line[i] - lo) * ky), p);
        }

        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(font);
        t.setTextSize(tx);
        float den = tx / 14f;
        if (r.verdict != Sight.CLEAR && r.worst > 0) {
            float x = (float) (left + r.dist[r.worst] * kx), y = (float) (bottom - (r.ground[r.worst] + r.bulge[r.worst] - lo) * ky);
            Path tri = new Path();
            tri.moveTo(x, y - tx * 0.2f);
            tri.lineTo(x - tx * 0.4f, y - tx * 0.95f);
            tri.lineTo(x + tx * 0.4f, y - tx * 0.95f);
            tri.close();
            Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
            f.setColor(Color.BLACK);
            c.drawCircle(x, y - tx * 0.6f, tx * 0.75f, f);
            f.setColor(th.color(HrlTheme.ALERT));
            c.drawPath(tri, f);
        }
        text(c, t, "YOU " + feet(r.youGround, km), left, tx * 1.1f, Paint.Align.LEFT, th.color(HrlTheme.HOT), den);
        text(c, t, call + " " + feet(r.rptGround, km), right, tx * 1.1f, Paint.Align.RIGHT, th.color(HrlTheme.HOT), den);
        double tot = km ? r.km : r.km / Geo.KM_PER_MI;
        text(c, t, "0", left, h - tx * 0.5f, Paint.Align.LEFT, th.color(HrlTheme.SUB), den);
        text(c, t, num(tot / 2), w / 2f, h - tx * 0.5f, Paint.Align.CENTER, th.color(HrlTheme.SUB), den);
        text(c, t, num(tot) + (km ? " km" : " mi"), right, h - tx * 0.5f, Paint.Align.RIGHT, th.color(HrlTheme.SUB), den);
    }

    private static void text(Canvas c, Paint t, String s, float x, float y, Paint.Align a, int col, float den) {
        t.setTextAlign(a);
        MapPaint.halo(c, s, x, y, t, col, den);
    }

    /** A height above sea level: "1,240 ft". */
    static String feet(double m, boolean km) {
        return String.format(Locale.US, "%,d %s", Math.round(km ? m : m / 0.3048), km ? "m" : "ft");
    }

    private static String num(double v) {
        return v < 10 ? String.format(Locale.US, "%.1f", v) : String.valueOf(Math.round(v));
    }
}
