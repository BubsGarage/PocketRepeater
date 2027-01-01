package com.bubsgarage.pocketrepeater;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The full-screen map: drag, pinch and double-tap to move, tap a pin to pick it. Pins, the route and the scale draw
 * with or without a map under them, so it works with no internet and nothing downloaded.
 */
@SuppressLint("ViewConstructor")
final class RepeaterMapView extends View {
    interface Listener {
        void onPins(Pins.Group g);

        void onNothing();
    }

    private static final double MIN_ZOOM = 3;
    private static final double R = 22;             // dp: pins closer than this are drawn as a group

    private final Typeface regular, bold;
    private final Listener listener;
    private final float dp;
    private final GestureDetector taps;
    private final ScaleGestureDetector pinch;
    private final OverScroller fling;
    private HrlTheme theme;
    private MapTiles tiles;
    private boolean fetch = true, km;

    double wx = 0.17, wy = 0.4, zoom = 9;           // the middle of the screen, 0-1 of the world, and the zoom
    private Double pendingLat, pendingLon, pendingKm;   // set before the view has a size
    private double[] pendingBox;

    private List<Pins.Pin> pins = new ArrayList<>(), numbered = new ArrayList<>();
    private List<Pins.Group> groups = new ArrayList<>(), numGroups = new ArrayList<>();
    private double groupedAt = -99;
    private Repeater selected;
    private double[] me;
    private boolean crosshair;
    private double[] rx, ry, rMile;                 // route, world 0-1, and the mile at each point
    private List<double[]> bare = new ArrayList<>(), stops = new ArrayList<>();
    private MapPaint.Count count = new MapPaint.Count();
    private final List<RectF> buttons = new ArrayList<>();

    RepeaterMapView(Context c, Typeface regular, Typeface bold, HrlTheme theme, float density, Listener l) {
        super(c);
        this.regular = regular;
        this.bold = bold;
        this.theme = theme;
        this.dp = density;
        this.listener = l;
        fling = new OverScroller(c);
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                fling.forceFinished(true);
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (!pinch.isInProgress()) pan(dx, dy);
                return true;
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                fling.fling(0, 0, (int) -vx, (int) -vy, -100000, 100000, -100000, 100000);
                flingX = flingY = 0;
                postInvalidateOnAnimation();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (button(e.getX(), e.getY()) < 0) zoomBy(1, e.getX(), e.getY());
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                int b = button(e.getX(), e.getY());         // buttons answer at once, however fast they're tapped
                if (b >= 0) press(b);
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (button(e.getX(), e.getY()) < 0) tap(e.getX(), e.getY());
                return true;
            }
        });
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomBy(Math.log(d.getScaleFactor()) / Math.log(2), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
        setBackgroundColor(Color.BLACK);
    }

    private int flingX, flingY;

    // ---------------------------------------------------------------- what to show

    void setLook(HrlTheme t, MapTiles tiles, boolean fetch, boolean km) {
        this.theme = t;
        this.tiles = tiles;
        this.fetch = fetch;
        this.km = km;
        invalidate();
    }

    void setPins(List<Pins.Pin> pins, List<Pins.Pin> numbered) {
        this.pins = pins;
        this.numbered = numbered;
        groupedAt = -99;
        invalidate();
    }

    void setSelected(Repeater r) {
        selected = r;
        invalidate();
    }

    void setMe(double[] latLon) {
        me = latLon;
        invalidate();
    }

    /** A cross in the middle, for picking a spot by moving the map under it. */
    void setCrosshair(boolean on) {
        crosshair = on;
        invalidate();
    }

    void setTrip(TripPlanner.Plan p) {
        if (p == null) {
            rx = null;
            bare = new ArrayList<>();
            stops = new ArrayList<>();
        } else {
            List<double[]> c = p.route.coords;
            rx = new double[c.size()];
            ry = new double[c.size()];
            rMile = new double[c.size()];
            for (int i = 0; i < c.size(); i++) {
                double[] w = MapMath.world(c.get(i)[0], c.get(i)[1], 0);
                rx[i] = w[0] / 256;
                ry[i] = w[1] / 256;
                if (i > 0) rMile[i] = rMile[i - 1] + TripPlanner.miles(c.get(i - 1)[0], c.get(i - 1)[1], c.get(i)[0], c.get(i)[1]);
            }
            bare = TripPlanner.bare(p);
            stops = p.stops;
        }
        invalidate();
    }

    private android.graphics.Bitmap shade;
    private double[] shadeBox, shadeRing;

    /** A see-through picture over the map (coverage). box: its world 0-1 left, top, right, bottom. ring: lat, lon and km of its edge. */
    void setShade(android.graphics.Bitmap b, double[] box, double[] ring) {
        shade = b;
        shadeBox = box;
        shadeRing = ring;
        invalidate();
    }

    private void drawShade(Canvas c) {
        double[] m = MapMath.world(shadeRing[0], shadeRing[1], 0);
        double x = sx(m[0] / 256), y = sy(m[1] / 256), r = shadeRing[2] * 1000 / MapMath.metersPerPixel(shadeRing[0], zoom);
        if (shade != null && shadeBox != null) {
            RectF to = new RectF((float) (x + (shadeBox[0] - m[0] / 256) * world()), (float) sy(shadeBox[1]),
                    (float) (x + (shadeBox[2] - m[0] / 256) * world()), (float) sy(shadeBox[3]));
            c.drawBitmap(shade, null, to, new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * dp);
        p.setColor(theme.color(HrlTheme.SUB));
        if (r < 20_000) {                       // zoomed far in, the edge is nowhere near the screen
            Path q = new Path();
            for (int i = 0; i <= 72; i++) {
                double[] e = Geo.dest(shadeRing[0], shadeRing[1], i * 5, shadeRing[2]), w = MapMath.world(e[0], e[1], 0);
                float ex = (float) (x + (w[0] - m[0]) / 256 * world()), ey = (float) sy(w[1] / 256);
                if (i == 0) q.moveTo(ex, ey);
                else q.lineTo(ex, ey);
            }
            c.drawPath(q, p);
        }
        ring(c, (float) x, (float) y, 13 * dp, Color.BLACK, 5);
        ring(c, (float) x, (float) y, 13 * dp, Color.WHITE, 2);
    }

    void place(double lat, double lon, double z) {
        double[] w = MapMath.world(lat, lon, 0);
        wx = w[0] / 256;
        wy = w[1] / 256;
        zoom = limit(z);
        pendingLat = null;
        pendingBox = null;
        invalidate();
    }

    void center(double lat, double lon, double rangeKm) {
        if (getWidth() == 0) {
            pendingBox = null;
            pendingLat = lat;
            pendingLon = lon;
            pendingKm = rangeKm;
            return;
        }
        double[] w = MapMath.world(lat, lon, 0);
        wx = w[0] / 256;
        wy = w[1] / 256;
        zoom = limit(MapMath.zoomFor(lat, rangeKm, Math.min(getWidth(), getHeight()) / 2.0));
        invalidate();
    }

    /** Shows the whole box: south, west, north, east. */
    void fit(double[] box) {
        if (getWidth() == 0) {
            pendingLat = null;
            pendingBox = box;
            return;
        }
        double[] a = MapMath.world(box[2], box[1], 0), b = MapMath.world(box[0], box[3], 0);
        double w = Math.max(1e-6, (b[0] - a[0]) / 256), h = Math.max(1e-6, (b[1] - a[1]) / 256);
        wx = (a[0] + b[0]) / 512;
        wy = (a[1] + b[1]) / 512;
        double z = Math.min(getWidth() * 0.8 / w, getHeight() * 0.8 / h) / 256;
        zoom = limit(Math.min(Math.log(z) / Math.log(2), 15));
        invalidate();
    }

    void fitTrip() {
        if (rx == null) return;
        double s = 90, w = 180, n = -90, e = -180;
        for (int i = 0; i < rx.length; i++) {
            double[] ll = MapMath.latLon(rx[i] * 256, ry[i] * 256, 0);
            s = Math.min(s, ll[0]);
            n = Math.max(n, ll[0]);
            w = Math.min(w, ll[1]);
            e = Math.max(e, ll[1]);
        }
        fit(new double[]{s, w, n, e});
    }

    /** What's on screen: south, west, north, east. */
    double[] box() {
        double world = world();
        double[] a = MapMath.latLon((wx - getWidth() / 2.0 / world) * 256, (wy - getHeight() / 2.0 / world) * 256, 0);
        double[] b = MapMath.latLon((wx + getWidth() / 2.0 / world) * 256, (wy + getHeight() / 2.0 / world) * 256, 0);
        return new double[]{b[0], a[1], a[0], b[1]};
    }

    double[] middle() {
        return MapMath.latLon(wx * 256, wy * 256, 0);
    }

    MapPaint.Count tileCount() {
        return count;
    }

    // ---------------------------------------------------------------- moving

    private double world() {
        return 256 * Math.pow(2, zoom);
    }

    private double limit(double z) {
        return Math.max(MIN_ZOOM, Math.min(MapTiles.MAX_DRAW_ZOOM + Math.log(1.45 * dp) / Math.log(2) - 0.5, z));
    }

    void pan(double dx, double dy) {
        wx += dx / world();
        wy = Math.max(0, Math.min(1, wy + dy / world()));
        wx -= Math.floor(wx);
        invalidate();
    }

    void zoomBy(double by, double x, double y) {
        double z = limit(zoom + by), before = world();
        double px = wx + (x - getWidth() / 2.0) / before, py = wy + (y - getHeight() / 2.0) / before;
        zoom = z;
        wx = px - (x - getWidth() / 2.0) / world();
        wy = Math.max(0, Math.min(1, py - (y - getHeight() / 2.0) / world()));
        invalidate();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        pinch.onTouchEvent(e);
        taps.onTouchEvent(e);
        return true;
    }

    @Override
    public void computeScroll() {
        if (!fling.computeScrollOffset()) return;
        int x = fling.getCurrX(), y = fling.getCurrY();
        pan(x - flingX, y - flingY);
        flingX = x;
        flingY = y;
        postInvalidateOnAnimation();
    }

    // ---------------------------------------------------------------- taps

    private int button(float x, float y) {
        for (int i = 0; i < buttons.size(); i++) if (buttons.get(i).contains(x, y)) return i;
        return -1;
    }

    private void press(int b) {
        double cx = getWidth() / 2.0, cy = getHeight() / 2.0;
        if (b == 0) zoomBy(1, cx, cy);
        else if (b == 1) zoomBy(-1, cx, cy);
        else if (rx != null) fitTrip();
        else if (me != null) {
            double[] w = MapMath.world(me[0], me[1], 0);
            wx = w[0] / 256;
            wy = w[1] / 256;
            invalidate();
        }
    }

    void tap(float x, float y) {
        Pins.Group best = null;
        double bd = Math.pow(30 * dp, 2);
        for (List<Pins.Group> l : new List[]{numGroups, groups}) {
            for (Pins.Group g : l) {
                double dx = sx(g.wx) - x, dy = sy(g.wy) - y, d = dx * dx + dy * dy;
                if (l == numGroups) d *= 0.5;               // the trip's own repeaters win a close call
                if (d < bd) {
                    bd = d;
                    best = g;
                }
            }
        }
        if (best == null) {
            listener.onNothing();
            return;
        }
        if (best.pins.size() > 1 && !best.sameSpot() && zoom < limit(99) - 0.1) {
            double s = 90, w = 180, n = -90, e = -180;
            for (Pins.Pin p : best.pins) {
                s = Math.min(s, p.r.lat);
                n = Math.max(n, p.r.lat);
                w = Math.min(w, p.r.lon);
                e = Math.max(e, p.r.lon);
            }
            double was = zoom;
            fit(new double[]{s, w, n, e});
            if (zoom < was + 1) zoom = limit(was + 1);
            invalidate();
            return;
        }
        listener.onPins(best);
    }

    // ---------------------------------------------------------------- drawing

    /** Screen x of a world position, on whichever copy of the world is nearest. */
    private double sx(double w) {
        double d = w - wx;
        d -= Math.rint(d);
        return d * world() + getWidth() / 2.0;
    }

    private double sy(double w) {
        return (w - wy) * world() + getHeight() / 2.0;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w == 0 || h == 0) return;
        if (pendingLat != null) center(pendingLat, pendingLon, pendingKm);
        if (pendingBox != null) fit(pendingBox);
        pendingLat = null;
        pendingBox = null;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        c.drawColor(Color.BLACK);
        double level = Math.round(zoom * 2) / 2.0;          // groups change in half steps, so they don't flicker
        if (level != groupedAt) {
            groups = Pins.group(pins, level, R * dp);
            numGroups = Pins.group(numbered, level, R * dp);
            groupedAt = level;
        }
        // names keep clear of the buttons and the credit
        layoutButtons(w, h);
        List<RectF> taken = new ArrayList<>(buttons);
        taken.add(new RectF(0, h - 18 * dp, w, h));
        taken.add(new RectF(0, h - 44 * dp, 110 * dp, h));
        if (me != null) {
            double[] m = MapMath.world(me[0], me[1], 0);
            keep(taken, sx(m[0] / 256), sy(m[1] / 256), 11);
        }
        for (Pins.Group g : groups) keep(taken, sx(g.wx), sy(g.wy), g.pins.size() == 1 ? 9 : 16);
        for (Pins.Group g : numGroups) keep(taken, sx(g.wx), sy(g.wy) - 16 * dp, 16);
        if (tiles != null) count = MapPaint.draw(c, tiles, theme, bold, wx * world(), wy * world(), zoom, w, h, dp, fetch, taken);
        else count = new MapPaint.Count();
        if (shadeRing != null) drawShade(c);
        if (rx != null) drawRoute(c);
        for (Pins.Group g : groups) drawGroup(c, g);
        labels(c, w, h);
        for (Pins.Group g : numGroups) drawNumber(c, g);
        if (me != null && !crosshair) drawMe(c);
        for (int i = 0; i < stops.size(); i++) drawStop(c, stops.get(i), i == 0 ? "A" : i == stops.size() - 1 ? "B" : "+");
        if (crosshair) drawCross(c, w, h);
        drawButtons(c);
        drawScale(c, h);
        if (tiles != null) {
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setTypeface(regular);
            t.setTextSize(9 * dp);
            float tw = t.measureText(MapSource.CREDIT);
            if (tw > w - 8 * dp) {
                t.setTextSize(9 * dp * (w - 8 * dp) / tw);
                tw = t.measureText(MapSource.CREDIT);
            }
            MapPaint.halo(c, MapSource.CREDIT, w - tw - 4 * dp, h - 5 * dp, t, theme.color(HrlTheme.SUB), dp);
        }
    }

    private void keep(List<RectF> taken, double x, double y, float r) {
        if (off(x, y, r * dp)) return;
        taken.add(new RectF((float) x - r * dp, (float) y - r * dp, (float) x + r * dp, (float) y + r * dp));
    }

    private boolean off(double x, double y, double m) {
        return x < -m || y < -m || x > getWidth() + m || y > getHeight() + m;
    }

    private void drawGroup(Canvas c, Pins.Group g) {
        float x = (float) sx(g.wx), y = (float) sy(g.wy);
        if (off(x, y, 30 * dp)) return;
        boolean sel = holds(g);
        if (g.pins.size() == 1) {
            pin(c, g.pins.get(0), x, y);
        } else {
            boolean marked = false, dim = true, radio = false, fav = false;
            for (Pins.Pin p : g.pins) {
                marked |= p.marked;
                fav |= p.fav;
                radio |= p.inRadio;
                dim &= p.dim;
            }
            // a ring split by band, with the count inside
            float r = (g.pins.size() < 10 ? 11 : g.pins.size() < 100 ? 13 : 16) * dp;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.BLACK);
            c.drawCircle(x, y, r + 2 * dp, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * dp);
            RectF o = new RectF(x - r, y - r, x + r, y + r);
            java.util.TreeMap<String, Integer> n = new java.util.TreeMap<>();
            java.util.Map<String, Integer> col = new java.util.HashMap<>();
            for (Pins.Pin q : g.pins) {
                String k = q.r.winlink ? "WINLINK" : q.r.band();
                n.merge(k, 1, Integer::sum);
                col.put(k, RadarDraw.bandColor(theme, q.r));
            }
            float at = -90;
            for (java.util.Map.Entry<String, Integer> e : n.entrySet()) {
                float sweep = 360f * e.getValue() / g.pins.size();
                p.setColor(dim ? MapTiles.blend(Color.BLACK, col.get(e.getKey()), 0.45) : col.get(e.getKey()));
                c.drawArc(o, at, sweep, false, p);
                at += sweep;
            }
            if (marked) ring(c, x, y, r + 4.5f * dp, theme.color(HrlTheme.HOT), 2);
            if (radio) square(c, x, y, r + 5 * dp, Color.WHITE, 1.5f);
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(bold);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize((g.pins.size() < 1000 ? 11 : 9) * dp);
            p.setColor(dim ? theme.color(HrlTheme.SUB) : Color.WHITE);
            c.drawText(String.valueOf(g.pins.size()), x, y + 4 * dp, p);
            if (fav) star(c, x + r * 0.85f, y - r * 0.85f, 6.5f * dp);
        }
        if (sel) ring(c, x, y, (g.pins.size() == 1 ? 15 : 22) * dp, Color.WHITE, 2);
    }

    private boolean holds(Pins.Group g) {
        if (selected == null) return false;
        for (Pins.Pin p : g.pins) if (p.r == selected) return true;
        return false;
    }

    /**
     * The pin's shape says what it is: a dot for a ham repeater, a diamond for GMRS, an envelope for a Winlink access
     * point; its colour says the band. Marked: a ring. In the radio: a white square. Same channel only: a square's corners.
     */
    void pin(Canvas c, Pins.Pin p, float x, float y) {
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        int col = RadarDraw.bandColor(theme, p.r);
        int fill = p.dim ? MapTiles.blend(Color.BLACK, col, 0.45) : col;
        float s = (p.dim ? 4.5f : 6) * dp;
        boolean hollow = p.r.where == Repeater.ROUGH && !p.r.spot;   // placed at its town's centre or a grid square
        if (p.r.winlink) {
            envelope(c, x, y, s * 1.35f, fill, hollow);
        } else if (p.r.band().equals("GMRS")) {
            diamond(c, x, y, s * 1.4f, fill, hollow);
        } else {
            q.setColor(Color.BLACK);
            c.drawCircle(x, y, 8 * dp, q);
            q.setColor(fill);
            c.drawCircle(x, y, s, q);
            if (hollow) {
                q.setColor(Color.BLACK);
                c.drawCircle(x, y, (p.dim ? 2 : 2.7f) * dp, q);
            }
        }
        if (p.inRadio) square(c, x, y, 9 * dp, Color.WHITE, 2);
        else if (p.sameChannel) corners(c, x, y, 9 * dp, Color.WHITE);
        if (p.marked) ring(c, x, y, (p.inRadio || p.sameChannel ? 14 : 10.5f) * dp, theme.color(HrlTheme.HOT), 2.5f);
        if (p.fav) star(c, x + 9 * dp, y - 9 * dp, 6 * dp);
    }

    /** A favorite's star: gold, outlined in black, above and right of the pin. */
    private void star(Canvas c, float x, float y, float r) {
        android.graphics.Path d = new android.graphics.Path();
        for (int i = 0; i < 10; i++) {
            double a = Math.PI * i / 5 - Math.PI / 2;
            float rr = i % 2 == 0 ? r : r * 0.45f;
            float px = x + (float) (rr * Math.cos(a)), py = y + (float) (rr * Math.sin(a));
            if (i == 0) d.moveTo(px, py);
            else d.lineTo(px, py);
        }
        d.close();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(3 * dp);
        p.setColor(Color.BLACK);
        c.drawPath(d, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFD21F);
        c.drawPath(d, p);
    }

    /** A diamond (GMRS), outlined in black; hollow when its spot is only rough. */
    private void diamond(Canvas c, float x, float y, float r, int col, boolean hollow) {
        android.graphics.Path d = new android.graphics.Path();
        d.moveTo(x, y - r);
        d.lineTo(x + r, y);
        d.lineTo(x, y + r);
        d.lineTo(x - r, y);
        d.close();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeJoin(Paint.Join.MITER);
        p.setStrokeWidth(4 * dp);
        p.setColor(Color.BLACK);
        c.drawPath(d, p);
        p.setStyle(hollow ? Paint.Style.STROKE : Paint.Style.FILL);
        p.setStrokeWidth(2.2f * dp);
        p.setColor(col);
        c.drawPath(d, p);
    }

    /** An envelope (Winlink access point): a box with the flap's V, outlined in black. */
    private void envelope(Canvas c, float x, float y, float r, int col, boolean hollow) {
        float w = r * 1.15f, h = r * 0.8f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        c.drawRect(x - w - 2 * dp, y - h - 2 * dp, x + w + 2 * dp, y + h + 2 * dp, p);
        p.setStyle(hollow ? Paint.Style.STROKE : Paint.Style.FILL);
        p.setStrokeWidth(1.8f * dp);
        p.setColor(col);
        c.drawRect(x - w, y - h, x + w, y + h, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f * dp);
        p.setColor(hollow ? col : Color.BLACK);
        c.drawLine(x - w, y - h, x, y + h * 0.15f, p);
        c.drawLine(x + w, y - h, x, y + h * 0.15f, p);
    }

    private void ring(Canvas c, float x, float y, float r, int col, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width * dp);
        p.setColor(col);
        c.drawCircle(x, y, r, p);
    }

    private void square(Canvas c, float x, float y, float r, int col, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width * dp);
        p.setColor(col);
        c.drawRect(x - r, y - r, x + r, y + r, p);
    }

    private void corners(Canvas c, float x, float y, float r, int col) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeWidth(1.6f * dp);
        p.setColor(col);
        float s = r * 0.6f;
        for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) {
            c.drawLine(x + i * r, y + j * r, x + i * (r - s), y + j * r, p);
            c.drawLine(x + i * r, y + j * r, x + i * r, y + j * (r - s), p);
        }
    }

    /** Callsigns beside lone pins, once there's room for them. */
    private void labels(Canvas c, int w, int h) {
        List<Pins.Pin> on = new ArrayList<>();
        for (Pins.Group g : groups) {
            if (g.pins.size() == 1 && !off(sx(g.wx), sy(g.wy), 0)) on.add(g.pins.get(0));
        }
        boolean all = on.size() <= 40;
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(bold);
        t.setTextSize(11 * dp);
        for (Pins.Pin p : on) {
            if (!(all && !p.dim) && !p.marked && !p.fav && p.r != selected) continue;
            int col = p.r == selected ? Color.WHITE : p.marked ? theme.color(HrlTheme.HOT) : RadarDraw.bandColor(theme, p.r);
            String s = p.r.call.isEmpty() ? "?" : p.r.call.length() > 12 ? p.r.call.substring(0, 12) : p.r.call;
            MapPaint.halo(c, s, (float) sx(p.wx) + 13 * dp, (float) sy(p.wy) - 5 * dp, t, col, dp);
        }
    }

    /** The trip's repeaters: their place in the driving order in a flag. Several on one site share it: "3·5". */
    private void drawNumber(Canvas c, Pins.Group g) {
        float x = (float) sx(g.wx), y = (float) sy(g.wy);
        if (off(x, y, 60 * dp)) return;
        StringBuilder sb = new StringBuilder();
        boolean radio = true;
        for (Pins.Pin p : g.pins) {
            if (sb.length() < 9) sb.append(sb.length() == 0 ? "" : "·").append(p.number);
            else if (sb.charAt(sb.length() - 1) != '…') sb.append('…');
            radio &= p.inRadio;
        }
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(bold);
        t.setTextSize(13 * dp);
        t.setTextAlign(Paint.Align.CENTER);
        float half = Math.max(11 * dp, t.measureText(sb.toString()) / 2 + 5 * dp);
        int col = RadarDraw.bandColor(theme, g.pins.get(0).r);
        Path tip = new Path();
        tip.moveTo(x, y);
        tip.lineTo(x - 6 * dp, y - 9 * dp);
        tip.lineTo(x + 6 * dp, y - 9 * dp);
        tip.close();
        RectF b = new RectF(x - half, y - 29 * dp, x + half, y - 8 * dp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        c.drawRect(b.left - 2 * dp, b.top - 2 * dp, b.right + 2 * dp, b.bottom + 2 * dp, p);
        p.setColor(col);
        c.drawPath(tip, p);
        c.drawRect(b, p);
        t.setColor(Color.BLACK);
        c.drawText(sb.toString(), x, y - 14 * dp, t);
        if (radio) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * dp);
            p.setColor(Color.WHITE);
            c.drawRect(b.left - 2 * dp, b.top - 2 * dp, b.right + 2 * dp, b.bottom + 2 * dp, p);
        }
        if (holds(g)) ring(c, x, y - 18 * dp, half + 8 * dp, Color.WHITE, 2);
    }

    private void drawRoute(Canvas c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path all = routePath(0, 1e9);
        p.setColor(Color.BLACK);
        p.setStrokeWidth(8 * dp);
        c.drawPath(all, p);
        p.setColor(theme.color(HrlTheme.HOT));
        p.setStrokeWidth(4 * dp);
        c.drawPath(all, p);
        // nobody to talk to: the same road in the alert colour, dashed
        for (double[] b : bare) {
            Path q = routePath(b[0], b[1]);
            p.setPathEffect(null);
            p.setColor(Color.BLACK);
            p.setStrokeWidth(9 * dp);
            c.drawPath(q, p);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setPathEffect(new android.graphics.DashPathEffect(new float[]{9 * dp, 5 * dp}, 0));
            p.setColor(theme.color(HrlTheme.ALERT));
            p.setStrokeWidth(5 * dp);
            c.drawPath(q, p);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
    }

    private Path routePath(double fromMile, double toMile) {
        Path q = new Path();
        boolean started = false;
        double lx = 0, ly = 0;
        for (int i = 0; i < rx.length; i++) {
            if (rMile[i] < fromMile) {
                if (i + 1 < rx.length && rMile[i + 1] > fromMile) {          // cut the first piece where the stretch starts
                    double t = (fromMile - rMile[i]) / (rMile[i + 1] - rMile[i]);
                    lx = sx(rx[i] + (rx[i + 1] - rx[i]) * t);
                    ly = sy(ry[i] + (ry[i + 1] - ry[i]) * t);
                    q.moveTo((float) lx, (float) ly);
                    started = true;
                }
                continue;
            }
            boolean end = rMile[i] > toMile;
            double wxi = rx[i], wyi = ry[i];
            if (end && i > 0) {
                double t = (toMile - rMile[i - 1]) / (rMile[i] - rMile[i - 1]);
                wxi = rx[i - 1] + (rx[i] - rx[i - 1]) * t;
                wyi = ry[i - 1] + (ry[i] - ry[i - 1]) * t;
            }
            double x = sx(wxi), y = sy(wyi);
            if (!started) {
                q.moveTo((float) x, (float) y);
                started = true;
            } else if (Math.max(x, lx) < -99 || Math.max(y, ly) < -99 || Math.min(x, lx) > getWidth() + 99 || Math.min(y, ly) > getHeight() + 99) {
                q.moveTo((float) x, (float) y);             // nowhere near the screen: don't draw it
            } else if (end || i == rx.length - 1 || Math.abs(x - lx) + Math.abs(y - ly) > 2) {
                q.lineTo((float) x, (float) y);
            } else {
                continue;
            }
            lx = x;
            ly = y;
            if (end) break;
        }
        return q;
    }

    private void drawStop(Canvas c, double[] ll, String s) {
        double[] w = MapMath.world(ll[0], ll[1], 0);
        float x = (float) sx(w[0] / 256), y = (float) sy(w[1] / 256);
        if (off(x, y, 20 * dp)) return;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        c.drawCircle(x, y, 12 * dp, p);
        p.setColor(Color.WHITE);
        c.drawCircle(x, y, 10 * dp, p);
        p.setColor(Color.BLACK);
        p.setTypeface(bold);
        p.setTextSize(13 * dp);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText(s, x, y + 4.5f * dp, p);
    }

    private void drawMe(Canvas c) {
        double[] w = MapMath.world(me[0], me[1], 0);
        float x = (float) sx(w[0] / 256), y = (float) sy(w[1] / 256), s = 9 * dp;
        if (off(x, y, 20 * dp)) return;
        Path t = new Path();
        t.moveTo(x, y - s);
        t.lineTo(x + s * 0.8f, y + s * 0.75f);
        t.lineTo(x - s * 0.8f, y + s * 0.75f);
        t.close();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5 * dp);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(Color.BLACK);
        c.drawPath(t, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.WHITE);
        c.drawPath(t, p);
    }

    private void drawCross(Canvas c, int w, int h) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float x = w / 2f, y = h / 2f, a = 5 * dp, b = 24 * dp;
        for (int pass = 0; pass < 2; pass++) {
            p.setColor(pass == 0 ? Color.BLACK : Color.WHITE);
            p.setStrokeWidth((pass == 0 ? 5 : 2) * dp);
            c.drawLine(x - b, y, x - a, y, p);
            c.drawLine(x + a, y, x + b, y, p);
            c.drawLine(x, y - b, x, y - a, p);
            c.drawLine(x, y + a, x, y + b, p);
        }
    }

    private void layoutButtons(int w, int h) {
        buttons.clear();
        float s = 44 * dp, m = 8 * dp;
        boolean third = rx != null || me != null;
        for (int i = 0; i < (third ? 3 : 2); i++) {
            float top = m + i * (s + m);
            buttons.add(new RectF(w - s - m, top, w - m, top + s));
        }
    }

    private void drawButtons(Canvas c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < buttons.size(); i++) {
            RectF b = buttons.get(i);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xD0000000);
            c.drawRect(b, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * dp);
            p.setColor(theme.color(HrlTheme.SEC0));
            c.drawRect(b, p);
            p.setColor(theme.color(HrlTheme.HOT));
            p.setStrokeWidth(2.5f * dp);
            float x = b.centerX(), y = b.centerY(), s = 8 * dp;
            if (i < 2) {
                c.drawLine(x - s, y, x + s, y, p);
                if (i == 0) c.drawLine(x, y - s, x, y + s, p);
            } else if (rx != null) {                    // the whole trip
                float k = s * 0.55f;
                for (int a = -1; a <= 1; a += 2) for (int d = -1; d <= 1; d += 2) {
                    c.drawLine(x + a * s, y + d * s, x + a * (s - k), y + d * s, p);
                    c.drawLine(x + a * s, y + d * s, x + a * s, y + d * (s - k), p);
                }
            } else {                                    // back to you
                c.drawCircle(x, y, s * 0.8f, p);
                c.drawLine(x - s * 1.4f, y, x - s * 0.8f, y, p);
                c.drawLine(x + s * 0.8f, y, x + s * 1.4f, y, p);
                c.drawLine(x, y - s * 1.4f, x, y - s * 0.8f, p);
                c.drawLine(x, y + s * 0.8f, x, y + s * 1.4f, p);
            }
        }
    }

    private void drawScale(Canvas c, int h) {
        double unit = km ? 1000 : 1609.344, mpp = MapMath.metersPerPixel(middle()[0], zoom);
        double want = 90 * dp * mpp / unit, step = Math.pow(10, Math.floor(Math.log10(want)));
        double v = want >= 5 * step ? 5 * step : want >= 2 * step ? 2 * step : step;
        float len = (float) (v * unit / mpp), x = 10 * dp, y = h - 22 * dp;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int pass = 0; pass < 2; pass++) {
            p.setColor(pass == 0 ? Color.BLACK : theme.color(HrlTheme.SUB));
            p.setStrokeWidth((pass == 0 ? 5 : 2) * dp);
            c.drawLine(x, y, x + len, y, p);
            c.drawLine(x, y - 5 * dp, x, y, p);
            c.drawLine(x + len, y - 5 * dp, x + len, y, p);
        }
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(bold);
        t.setTextSize(11 * dp);
        MapPaint.halo(c, (v >= 1 ? String.valueOf(Math.round(v)) : String.format(Locale.US, v >= 0.1 ? "%.1f" : "%.2f", v)) + (km ? " km" : " mi"),
                x + 4 * dp, y - 7 * dp, t, theme.color(HrlTheme.SUB), dp);
    }
}
