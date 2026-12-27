package com.bubsgarage.pocketrepeater;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The trip planner's online part, used only while planning: place names from OpenStreetMap's Nominatim,
 * and driving routes from the public OSRM server (the same ones Go Bag Command uses).
 */
final class TripNet {
    private TripNet() {}

    static final String UA = "PocketRepeater (Hamer Radio Labs; contact@bubs-garage.com)";
    static final String NOMINATIM = "https://nominatim.openstreetmap.org/search?format=json&limit=1&q=";
    static final String OSRM = "https://router.project-osrm.org/route/v1/driving/";
    private static long lastNominatim;

    static String get(String url, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(timeoutMs);
        c.setRequestProperty("User-Agent", UA);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                return Repeaters.readAll(in);
            }
        } finally {
            c.disconnect();
        }
    }

    /** {lat, lon}, or null if nothing matched. Nominatim asks for at most one lookup a second. */
    static synchronized double[] geocode(String q) throws Exception {
        long wait = 1100 - (System.currentTimeMillis() - lastNominatim);
        if (wait > 0) Thread.sleep(wait);
        lastNominatim = System.currentTimeMillis();
        return parseGeocode(get(NOMINATIM + URLEncoder.encode(q.trim(), "UTF-8"), 20000));
    }

    static double[] parseGeocode(String json) {
        Object v = Repeaters.Json.parse(json);
        if (!(v instanceof List) || ((List<?>) v).isEmpty()) return null;
        Object o = ((List<?>) v).get(0);
        if (!(o instanceof Map)) return null;
        try {
            return new double[]{Double.parseDouble(String.valueOf(((Map<?, ?>) o).get("lat"))),
                    Double.parseDouble(String.valueOf(((Map<?, ?>) o).get("lon")))};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The driving route through the stops ({lat, lon} each). */
    static TripPlanner.Route route(List<double[]> stops) throws Exception {
        StringBuilder co = new StringBuilder();
        for (double[] s : stops) {
            if (co.length() > 0) co.append(';');
            co.append(String.format(Locale.US, "%.5f,%.5f", s[1], s[0]));
        }
        return parseRoute(get(OSRM + co + "?overview=full&geometries=geojson&steps=true", 45000));
    }

    @SuppressWarnings("unchecked")
    static TripPlanner.Route parseRoute(String json) throws Exception {
        Object v = Repeaters.Json.parse(json);
        if (!(v instanceof Map)) throw new Exception("odd reply from the route server");
        Map<String, Object> j = (Map<String, Object>) v;
        Object routes = j.get("routes");
        if (!"Ok".equals(j.get("code")) || !(routes instanceof List) || ((List<?>) routes).isEmpty()) {
            Object msg = j.get("message") != null ? j.get("message") : j.get("code");
            throw new Exception("no driving route (" + msg + ")");
        }
        Map<String, Object> r = (Map<String, Object>) ((List<?>) routes).get(0);
        List<double[]> coords = new ArrayList<>();
        Map<String, Object> geom = (Map<String, Object>) r.get("geometry");
        for (Object pt : (List<Object>) geom.get("coordinates")) {
            List<Object> xy = (List<Object>) pt;
            coords.add(new double[]{Double.parseDouble(String.valueOf(xy.get(1))), Double.parseDouble(String.valueOf(xy.get(0)))});
        }
        Map<String, Double> roads = new HashMap<>();
        Object legs = r.get("legs");
        if (legs instanceof List) {
            for (Object leg : (List<Object>) legs) {
                Object steps = ((Map<String, Object>) leg).get("steps");
                if (!(steps instanceof List)) continue;
                for (Object st : (List<Object>) steps) {
                    Map<String, Object> m = (Map<String, Object>) st;
                    Object ref = m.get("ref");
                    String nm = ref != null && !String.valueOf(ref).isEmpty() ? String.valueOf(ref)
                            : m.get("name") == null ? "" : String.valueOf(m.get("name"));
                    nm = nm.split(";")[0].trim();
                    if (nm.isEmpty()) continue;
                    double d = Double.parseDouble(String.valueOf(m.get("distance")));
                    roads.put(nm, (roads.containsKey(nm) ? roads.get(nm) : 0) + d);
                }
            }
        }
        List<Map.Entry<String, Double>> top = new ArrayList<>(roads.entrySet());
        top.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        List<String> via = new ArrayList<>();
        for (int i = 0; i < top.size() && i < 3; i++) via.add(top.get(i).getKey());
        double meters = Double.parseDouble(String.valueOf(r.get("distance")));
        double secs = Double.parseDouble(String.valueOf(r.get("duration")));
        return new TripPlanner.Route(coords, meters / 1609.344, secs / 60.0, false, via);
    }
}
