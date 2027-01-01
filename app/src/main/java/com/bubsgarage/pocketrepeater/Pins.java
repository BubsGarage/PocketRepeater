package com.bubsgarage.pocketrepeater;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The map's pins, and grouping the ones that would sit on top of each other. Pure Java. */
final class Pins {
    private Pins() {}

    static final class Pin {
        final Repeater r;
        final double wx, wy;            // position on the world map, 0-1
        boolean marked, inRadio, sameChannel, dim, fav;
        int number;                     // place in the driving order, 0 = none
        TripPlanner.Pick pick;          // trip map only

        Pin(Repeater r) {
            this.r = r;
            double[] w = MapMath.world(r.lat, r.lon, 0);
            wx = w[0] / MapMath.TILE;
            wy = w[1] / MapMath.TILE;
        }
    }

    static final class Group {
        final List<Pin> pins = new ArrayList<>();
        double wx, wy;                  // where it's drawn: the middle of its pins

        void add(Pin p) {
            int n = pins.size();
            wx = (wx * n + p.wx) / (n + 1);
            wy = (wy * n + p.wy) / (n + 1);
            pins.add(p);
        }

        /** True if zooming in can never pull these apart (all within about 40 m). */
        boolean sameSpot() {
            double e = 1e-6;
            for (Pin p : pins) if (Math.abs(p.wx - wx) > e || Math.abs(p.wy - wy) > e) return false;
            return true;
        }
    }

    /**
     * Groups pins closer than radiusPx at this zoom. Every pin lands in exactly one group; a lone pin is a group of one.
     * Only looks at neighbouring grid squares, so 25,000 pins take a moment, not a minute.
     */
    static List<Group> group(List<Pin> pins, double zoom, double radiusPx) {
        double cell = radiusPx / (MapMath.TILE * Math.pow(2, zoom));      // radius in world units
        Map<Long, List<Group>> grid = new HashMap<>();
        List<Group> out = new ArrayList<>();
        for (Pin p : pins) {
            long gx = (long) Math.floor(p.wx / cell), gy = (long) Math.floor(p.wy / cell);
            Group best = null;
            double bd = cell * cell;
            for (long y = gy - 1; y <= gy + 1; y++) {
                for (long x = gx - 1; x <= gx + 1; x++) {
                    List<Group> l = grid.get(x * 100_000_007L + y);
                    if (l == null) continue;
                    for (Group g : l) {
                        double dx = g.pins.get(0).wx - p.wx, dy = g.pins.get(0).wy - p.wy, d = dx * dx + dy * dy;
                        if (d <= bd) {
                            bd = d;
                            best = g;
                        }
                    }
                }
            }
            if (best == null) {
                best = new Group();
                out.add(best);
                long k = gx * 100_000_007L + gy;
                List<Group> l = grid.get(k);
                if (l == null) grid.put(k, l = new ArrayList<>());
                l.add(best);
            }
            best.add(p);
        }
        return out;
    }
}
