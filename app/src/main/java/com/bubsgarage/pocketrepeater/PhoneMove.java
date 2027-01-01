package com.bubsgarage.pocketrepeater;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Moving to a new phone: everything the user set up, in one JSON file, and putting it back. Kept: settings, marks,
 * favorites, My repeaters, custom names, exact spots, antenna heights, the trip and an imported Winlink list; radio
 * backups only when asked. Left out: saved maps and terrain (big, and easy to save again), downloaded lists, and
 * things that belong to the old phone (the radio's Bluetooth address, update checks).
 */
final class PhoneMove {
    private PhoneMove() {
    }

    static final String KIND = "PocketRepeater settings";
    static final int FORMAT = 1;

    /** The preference stores, by the name used in the file. */
    static final String[][] STORES = {
            {"settings", MainActivity.PREFS},
            {"favorites", MainActivity.PREFS + "_favorites"},
            {"names", MainActivity.PREFS + "_names"},
            {"spots", MainActivity.PREFS + "_spots"},
            {"antennas", MainActivity.PREFS + "_antennas"},
    };

    /** Settings that belong to the old phone. */
    static final Set<String> SKIP = new HashSet<>(Arrays.asList(MainActivity.KEY_LAST_ADDR, MainActivity.KEY_LAST_NAME, MainActivity.KEY_UPD_LAST,
            MainActivity.KEY_UPD_VER, MainActivity.KEY_UPD_APK, MainActivity.KEY_UPD_PAGE, MainActivity.KEY_UPD_NOTES,
            MainActivity.KEY_UPD_SKIP));

    /** Files in the app's folder, by the name used in the file. */
    static final String[][] FILES = {
            {"my_repeaters", "my_repeaters.json"},
            {"trip", "trip.txt"},
            {"winlink_list", "winlink.txt"},
    };

    static String build(Context ctx, boolean withBackups, String appVersion) throws JSONException, IOException {
        JSONObject root = new JSONObject();
        root.put("kind", KIND);
        root.put("format", FORMAT);
        root.put("app_version", appVersion);
        root.put("created", new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date()));
        JSONObject stores = new JSONObject();
        for (String[] s : STORES) {
            JSONObject o = new JSONObject();
            for (Map.Entry<String, ?> e : ctx.getSharedPreferences(s[1], Context.MODE_PRIVATE).getAll().entrySet()) {
                if (s[0].equals("settings") && SKIP.contains(e.getKey())) continue;
                Object v = e.getValue();
                JSONObject t = new JSONObject();
                if (v instanceof Boolean) t.put("b", v);
                else if (v instanceof Integer) t.put("i", v);
                else if (v instanceof Long) t.put("l", v);
                else if (v instanceof Float) t.put("f", ((Float) v).doubleValue());
                else if (v instanceof Set) {
                    JSONArray a = new JSONArray();
                    for (Object x : (Set<?>) v) a.put(String.valueOf(x));
                    t.put("set", a);
                } else if (v != null) t.put("s", String.valueOf(v));
                else continue;
                o.put(e.getKey(), t);
            }
            stores.put(s[0], o);
        }
        root.put("stores", stores);
        JSONObject files = new JSONObject();
        for (String[] f : FILES) {
            File file = new File(ctx.getFilesDir(), f[1]);
            if (file.exists()) files.put(f[0], read(file));
        }
        root.put("files", files);
        if (withBackups) {
            JSONObject b = new JSONObject();
            for (File f : Backup.list(ctx)) b.put(f.getName(), read(f));
            root.put("backups", b);
        }
        return root.toString(1);
    }

    /** What a settings file holds, for showing before anything is restored. */
    static final class Contents {
        JSONObject root;
        String created = "", appVersion = "";
        int settings, favorites, names, spots, antennas, mine, backups;
        boolean trip, winlinkList;

        /** One line per thing in the file, with how many. */
        List<String> lines() {
            List<String> l = new ArrayList<>();
            l.add(settings + " settings (theme, units, search, marks, map choices)");
            l.add(favorites + " favorite repeaters");
            l.add(mine + " of My repeaters");
            l.add(names + " custom channel names");
            l.add(spots + " exact spots");
            l.add(antennas + " antenna heights");
            l.add(trip ? "A trip" : "No trip");
            if (winlinkList) l.add("Your imported Winlink list");
            l.add(root.has("backups") ? backups + " radio backups" : "No radio backups");
            return l;
        }
    }

    static Contents read(String text) throws JSONException {
        JSONObject root = new JSONObject(text);
        if (!KIND.equals(root.optString("kind"))) throw new JSONException("not a PocketRepeater settings file");
        if (root.optInt("format", 0) > FORMAT) throw new JSONException("made by a newer PocketRepeater: update this one first");
        Contents c = new Contents();
        c.root = root;
        c.created = root.optString("created", "");
        c.appVersion = root.optString("app_version", "");
        JSONObject st = root.optJSONObject("stores");
        if (st != null) {
            c.settings = size(st, "settings");
            c.favorites = size(st, "favorites");
            c.names = size(st, "names");
            c.spots = size(st, "spots");
            c.antennas = size(st, "antennas");
        }
        JSONObject f = root.optJSONObject("files");
        if (f != null) {
            String mine = f.optString("my_repeaters", "");
            if (!mine.isEmpty()) {
                try {
                    c.mine = new JSONArray(mine).length();
                } catch (JSONException e) {
                    c.mine = 0;
                }
            }
            c.trip = !f.optString("trip", "").isEmpty();
            c.winlinkList = !f.optString("winlink_list", "").isEmpty();
        }
        JSONObject b = root.optJSONObject("backups");
        if (b != null) c.backups = b.length();
        return c;
    }

    /** What this phone already has that the file would replace: empty when there's nothing to lose. */
    static List<String> wouldReplace(Context ctx, Contents c) {
        List<String> l = new ArrayList<>();
        int n;
        if (c.favorites > 0 && (n = prefs(ctx, "favorites").getAll().size()) > 0) l.add(n + " favorites");
        if (c.mine > 0 && new File(ctx.getFilesDir(), "my_repeaters.json").exists()) {
            try {
                n = new JSONArray(read(new File(ctx.getFilesDir(), "my_repeaters.json"))).length();
                if (n > 0) l.add(n + " of My repeaters");
            } catch (Exception ignored) {
            }
        }
        if (c.names > 0 && (n = prefs(ctx, "names").getAll().size()) > 0) l.add(n + " custom names");
        if (c.spots > 0 && (n = prefs(ctx, "spots").getAll().size()) > 0) l.add(n + " exact spots");
        if (c.antennas > 0 && (n = prefs(ctx, "antennas").getAll().size()) > 0) l.add(n + " antenna heights");
        if (c.trip && new File(ctx.getFilesDir(), "trip.txt").exists()) l.add("the trip");
        if (c.winlinkList && new File(ctx.getFilesDir(), "winlink.txt").exists()) l.add("the imported Winlink list");
        if (c.settings > 0) l.add("the settings");
        return l;
    }

    /**
     * Puts the file's contents on this phone. replace: what the file has takes the place of what's here. Otherwise
     * nothing here changes and only what's missing is added (settings, names and spots this phone already has stay).
     * Backups are only added, never removed. Returns a short summary.
     */
    static String apply(Context ctx, Contents c, boolean replace, boolean backups) throws JSONException, IOException {
        JSONObject st = c.root.optJSONObject("stores");
        int n = 0;
        if (st != null) for (String[] s : STORES) {
            JSONObject o = st.optJSONObject(s[0]);
            if (o == null || o.length() == 0) continue;
            SharedPreferences p = ctx.getSharedPreferences(s[1], Context.MODE_PRIVATE);
            SharedPreferences.Editor e = p.edit();
            Map<String, ?> have = p.getAll();
            if (replace) {
                for (String k : have.keySet()) if (!(s[0].equals("settings") && SKIP.contains(k))) e.remove(k);
            }
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                if (!replace && have.containsKey(k)) continue;
                JSONObject t = o.getJSONObject(k);
                if (t.has("b")) e.putBoolean(k, t.getBoolean("b"));
                else if (t.has("i")) e.putInt(k, t.getInt("i"));
                else if (t.has("l")) e.putLong(k, t.getLong("l"));
                else if (t.has("f")) e.putFloat(k, (float) t.getDouble("f"));
                else if (t.has("set")) {
                    JSONArray a = t.getJSONArray("set");
                    Set<String> v = new HashSet<>();
                    for (int i = 0; i < a.length(); i++) v.add(a.getString(i));
                    e.putStringSet(k, v);
                } else if (t.has("s")) e.putString(k, t.getString("s"));
                else continue;
                n++;
            }
            e.commit();
        }
        JSONObject f = c.root.optJSONObject("files");
        int files = 0;
        if (f != null) for (String[] x : FILES) {
            String text = f.optString(x[0], "");
            if (text.isEmpty()) continue;
            File dst = new File(ctx.getFilesDir(), x[1]);
            if (x[0].equals("my_repeaters") && dst.exists() && !replace) {
                text = mergeMine(read(dst), text);
            } else if (dst.exists() && !replace) continue;
            write(dst, text);
            files++;
        }
        int nb = 0;
        JSONObject b = c.root.optJSONObject("backups");
        if (backups && b != null) {
            File dir = Backup.dir(ctx);
            for (Iterator<String> it = b.keys(); it.hasNext(); ) {
                String name = it.next();
                if (!name.matches("[A-Za-z0-9._-]+\\.json")) continue;
                File dst = new File(dir, name);
                if (dst.exists()) continue;
                write(dst, b.getString(name));
                nb++;
            }
        }
        return n + " saved values, " + files + " files" + (backups ? ", " + nb + " radio backups" : "");
    }

    /** My repeaters from the file added to this phone's, by id. */
    static String mergeMine(String here, String file) throws JSONException {
        JSONArray a = new JSONArray(here), b = new JSONArray(file);
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < a.length(); i++) ids.add(a.getJSONObject(i).optString("id"));
        for (int i = 0; i < b.length(); i++) {
            JSONObject o = b.getJSONObject(i);
            if (ids.add(o.optString("id"))) a.put(o);
        }
        return a.toString(1);
    }

    private static SharedPreferences prefs(Context ctx, String store) {
        for (String[] s : STORES) if (s[0].equals(store)) return ctx.getSharedPreferences(s[1], Context.MODE_PRIVATE);
        throw new IllegalArgumentException(store);
    }

    private static int size(JSONObject st, String k) {
        JSONObject o = st.optJSONObject(k);
        return o == null ? 0 : o.length();
    }

    static String read(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            return Repeaters.readAll(in);
        }
    }

    private static void write(File f, String text) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(f)) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            if (!tmp.renameTo(f)) throw new IOException("can't save " + f.getName());
        }
    }
}
