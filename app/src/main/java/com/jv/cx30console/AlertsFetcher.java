package com.jv.cx30console;

import android.location.Location;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Speed cameras, red-light cameras, railroad crossings and schools near you,
 * from free OpenStreetMap data (can be incomplete).
 */
public class AlertsFetcher {

    public static final int SPEED_CAM = 0, RED_LIGHT = 1, SCHOOL = 2, RAIL = 3;

    public static class Item {
        public long id;
        public int type;
        public double lat, lon;
        public String name = "", detail = "";
        public float dist; // meters, filled in by ahead()
    }

    public interface Callback {
        void onAlerts(List<Item> items);
    }

    private static final String URL_API = "https://overpass-api.de/api/interpreter";
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean busy;
    private double lastLat = Double.NaN, lastLon = Double.NaN;
    private long lastTime;
    public final List<Item> items = new ArrayList<>();

    /** Refreshes after moving 1.5 km or every 5 minutes. */
    public void maybeFetch(double lat, double lon, Callback cb) {
        if (busy) return;
        long now = System.currentTimeMillis();
        float[] d = new float[1];
        if (!Double.isNaN(lastLat)) Location.distanceBetween(lastLat, lastLon, lat, lon, d);
        if (!Double.isNaN(lastLat) && d[0] < 1500 && now - lastTime < 5 * 60000) return;
        busy = true;
        lastLat = lat;
        lastLon = lon;
        lastTime = now;
        new Thread(() -> {
            List<Item> out = null;
            try {
                String a = String.format(Locale.US, "(around:4000,%.6f,%.6f)", lat, lon);
                String q = "[out:json][timeout:12];("
                        + "node[\"highway\"=\"speed_camera\"]" + a + ";"
                        + "relation[\"type\"=\"enforcement\"]" + a + ";"
                        + "node[\"railway\"=\"level_crossing\"]" + a + ";"
                        + "node[\"amenity\"=\"school\"]" + a + ";"
                        + "way[\"amenity\"=\"school\"]" + a + ";"
                        + ");out center 120;";
                HttpURLConnection c = (HttpURLConnection) new URL(URL_API).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(14000);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("User-Agent", "CX30-JV-Console");
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                try (OutputStream os = c.getOutputStream()) {
                    os.write(("data=" + URLEncoder.encode(q, "UTF-8")).getBytes("UTF-8"));
                }
                if (c.getResponseCode() == 200) {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                        String line;
                        while ((line = r.readLine()) != null) sb.append(line);
                    }
                    out = parse(new JSONObject(sb.toString()));
                }
                c.disconnect();
            } catch (Exception ignored) {
            }
            final List<Item> res = out;
            busy = false;
            main.post(() -> {
                if (res != null) {
                    items.clear();
                    items.addAll(res);
                }
                cb.onAlerts(items);
            });
        }).start();
    }

    private static List<Item> parse(JSONObject j) throws Exception {
        List<Item> list = new ArrayList<>();
        JSONArray els = j.optJSONArray("elements");
        if (els == null) return list;
        for (int i = 0; i < els.length(); i++) {
            JSONObject e = els.getJSONObject(i);
            JSONObject tags = e.optJSONObject("tags");
            if (tags == null) continue;
            Item it = new Item();
            it.id = e.optLong("id");
            if (e.has("lat")) {
                it.lat = e.getDouble("lat");
                it.lon = e.getDouble("lon");
            } else if (e.has("center")) {
                it.lat = e.getJSONObject("center").getDouble("lat");
                it.lon = e.getJSONObject("center").getDouble("lon");
            } else continue;
            String enf = tags.optString("enforcement", "");
            if ("speed_camera".equals(tags.optString("highway")) || "maxspeed".equals(enf) || "average_speed".equals(enf)) {
                it.type = SPEED_CAM;
                String ms = tags.optString("maxspeed", "");
                it.detail = ms.isEmpty() ? "Check your speed" : "Limit " + ms;
            } else if ("traffic_signals".equals(enf)) {
                it.type = RED_LIGHT;
                it.detail = "Camera at the traffic light";
            } else if ("level_crossing".equals(tags.optString("railway"))) {
                it.type = RAIL;
                it.detail = tags.has("crossing:barrier") || tags.has("crossing:bell") ? "Gates or bells" : "Look both ways";
            } else if ("school".equals(tags.optString("amenity"))) {
                it.type = SCHOOL;
                it.detail = "Watch for a school zone";
            } else continue;
            it.name = tags.optString("name", "");
            list.add(it);
        }
        return list;
    }

    /**
     * Items roughly ahead of you (within 50° of your heading, or all nearby when heading unknown),
     * nearest first.
     */
    public List<Item> ahead(double lat, double lon, float heading, boolean[] enabled) {
        List<Item> out = new ArrayList<>();
        float[] r = new float[2];
        for (Item it : items) {
            if (it.type < enabled.length && !enabled[it.type]) continue;
            Location.distanceBetween(lat, lon, it.lat, it.lon, r);
            it.dist = r[0];
            if (!Float.isNaN(heading) && r[0] > 40) {
                float diff = Math.abs(((r[1] - heading) % 360 + 540) % 360 - 180);
                if (diff > 50) continue;
            }
            out.add(it);
        }
        out.sort((a, b) -> Float.compare(a.dist, b.dist));
        return out.size() > 6 ? out.subList(0, 6) : out;
    }

    public static String title(int type) {
        switch (type) {
            case SPEED_CAM: return "Speed camera";
            case RED_LIGHT: return "Red-light camera";
            case SCHOOL: return "School nearby";
            default: return "Railroad crossing";
        }
    }
}
