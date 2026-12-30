package com.bubsgarage.pocketrepeater;

import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** What this app tells PocketCommander: whether it has the Bluetooth radio, and which repeaters are near. */
final class CommanderHost implements CommanderLink.Host {
    /** Set next to RadioHandoff.setHolder. */
    static volatile RadioHandoff.Holder radio;

    @Override
    public void status(Context c, Bundle out) {
        RadioHandoff.Holder h = radio;
        boolean holding = h != null && h.holding();
        out.putBoolean("holding", holding);
        out.putString("radio", holding ? h.name() : null);
        out.putString("state", holding ? "on" : "off");
        // for the go-bag check
        File list = new File(c.getFilesDir(), "hearham.json");
        out.putLong("listAt", list.exists() ? list.lastModified() : 0);
        String[] areas = new File(c.getFilesDir(), "areas").list();
        out.putInt("maps", areas == null ? 0 : areas.length);
    }

    private static final double NEAR_KM = 160;
    private static final int NEAR_MAX = 1000;

    /**
     * The FM repeaters around a place, nearest first, one to a line: call, Hz, offset, tone, lat, lon, GMRS (1 or 0), town.
     * Reads its own copy of the lists when the app isn't open, and lets go of it right after.
     */
    static synchronized String near(Context c, double lat, double lon) {
        List<Repeater> all = new ArrayList<>(), out = new ArrayList<>();
        synchronized (Repeaters.ham) {
            all.addAll(Repeaters.ham);
        }
        synchronized (Repeaters.gmrs) {
            all.addAll(Repeaters.gmrs);
        }
        if (all.isEmpty()) read(c, all, lat, lon);
        synchronized (Repeaters.mine) {
            all.addAll(Repeaters.mine);
        }
        // worked out here, not in Repeater.km: the search on screen uses that
        Map<Repeater, Double> far = new IdentityHashMap<>();
        for (Repeater r : all) {
            if (!r.fm || !r.hasLoc() || Math.abs(r.lat - lat) > 2) continue;
            double km = Geo.km(lat, lon, r.lat, r.lon);
            if (km > NEAR_KM) continue;
            far.put(r, km);
            out.add(r);
        }
        out.sort((a, b) -> Double.compare(far.get(a), far.get(b)));
        StringBuilder s = new StringBuilder();
        for (Repeater r : out.subList(0, Math.min(NEAR_MAX, out.size()))) {
            s.append(plain(r.call)).append('\t').append(r.outHz).append('\t').append(r.offHz).append('\t').append(plain(r.tone())).append('\t')
                    .append(r.lat).append('\t').append(r.lon).append('\t').append(r.band().equals("GMRS") ? 1 : 0).append('\t').append(plain(r.place())).append('\n');
        }
        return s.toString();
    }

    private static String plain(String s) {
        return s.replaceAll("[\\t\\r\\n]", " ").trim();
    }

    private static void read(Context c, List<Repeater> to, double lat, double lon) {
        File f = new File(c.getFilesDir(), "hearham.json");
        try (InputStream in = f.exists() ? new FileInputStream(f) : c.getAssets().open("hearham.json")) {
            keep(Repeaters.Json.records(Repeaters.readAll(in)), false, to, lat);
        } catch (Exception e) {
            Log.w("CommanderHost", "ham list: " + e);
        }
        try (InputStream in = c.getAssets().open("gmrs/mygmrs.csv")) {
            keep(Repeaters.Csv.records(Repeaters.readAll(in)), true, to, lat);
        } catch (Exception e) {
            Log.w("CommanderHost", "gmrs list: " + e);
        }
    }

    private static void keep(List<Map<String, String>> l, boolean gmrs, List<Repeater> to, double lat) {
        for (Map<String, String> m : l) {
            Repeater r = Repeaters.fromFields(m, gmrs);
            if (r != null && Math.abs(r.lat - lat) <= 2) to.add(r);
        }
    }

    @Override
    public String release(Context c) {
        RadioHandoff.Holder h = radio;
        if (h == null || !h.holding()) return null;
        if (h.locked()) return "Writing to the radio. Let it finish";
        String busy = h.busy();
        if (busy != null) return "Busy: " + busy;
        h.release(c);
        long end = SystemClock.elapsedRealtime() + 6000;
        while (h.holding() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(50);
        return h.holding() ? "Didn't let go. Open the app" : null;
    }

    @Override
    public boolean active() {
        return radio != null;
    }
}
