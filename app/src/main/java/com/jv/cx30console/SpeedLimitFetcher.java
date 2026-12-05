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
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Looks up the road you are on from free OpenStreetMap data (Overpass API):
 * its speed limit and its lanes in your direction. Coverage is good on main
 * roads and highways, patchy on small streets.
 */
public class SpeedLimitFetcher {

    public static class RoadInfo {
        /** km/h, or -1 when unknown */
        public int limitKmh = -1;
        /** lanes in your direction, or -1 when unknown */
        public int lanes = -1;
        /** arrows per lane, left to right ("" = none) */
        public String[] marks = new String[0];
    }

    public interface Callback {
        void onRoad(RoadInfo info);
    }

    private static final String URL_API = "https://overpass-api.de/api/interpreter";
    private static final Pattern NUM = Pattern.compile("(\\d+)\\s*(mph)?");
    private static final String ROADS = "^(motorway|trunk|primary|secondary|tertiary|unclassified|residential|living_street|service|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link)$";

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean busy;
    private double lastLat, lastLon;
    private long lastTime;

    /** Fetches when moved 120 m or 15 s passed, one request at a time. heading in degrees, or NaN. */
    public void maybeFetch(double lat, double lon, double heading, Callback cb) {
        long now = System.currentTimeMillis();
        if (busy) return;
        if (lastTime != 0 && distanceFromLast(lat, lon) < 120 && now - lastTime < 15000) return;
        busy = true;
        lastLat = lat;
        lastLon = lon;
        lastTime = now;
        new Thread(() -> {
            RoadInfo info = new RoadInfo();
            try {
                String q = String.format(Locale.US,
                        "[out:json][timeout:8];way(around:20,%.6f,%.6f)[highway~\"%s\"];out tags geom 4;",
                        lat, lon, ROADS);
                String body = post(q);
                if (body != null) info = parse(body, lat, lon, heading);
            } catch (Exception ignored) {
            }
            final RoadInfo result = info;
            busy = false;
            main.post(() -> cb.onRoad(result));
        }).start();
    }

    private static String post(String q) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(URL_API).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(9000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("User-Agent", "CX30-JV-Console/1.3");
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        try (OutputStream os = c.getOutputStream()) {
            os.write(("data=" + URLEncoder.encode(q, "UTF-8")).getBytes("UTF-8"));
        }
        if (c.getResponseCode() != 200) {
            c.disconnect();
            return null;
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        c.disconnect();
        return sb.toString();
    }

    private static RoadInfo parse(String body, double lat, double lon, double heading) throws Exception {
        RoadInfo info = new RoadInfo();
        JSONArray els = new JSONObject(body).optJSONArray("elements");
        if (els == null || els.length() == 0) return info;

        // Pick the closest road and the segment you are on.
        JSONObject best = null;
        double bestDist = Double.MAX_VALUE, bestBearing = Double.NaN;
        float[] tmp = new float[2];
        for (int i = 0; i < els.length(); i++) {
            JSONObject el = els.getJSONObject(i);
            JSONArray g = el.optJSONArray("geometry");
            if (g == null || g.length() < 2) continue;
            for (int k = 0; k + 1 < g.length(); k++) {
                JSONObject a = g.getJSONObject(k), b = g.getJSONObject(k + 1);
                double mLat = (a.getDouble("lat") + b.getDouble("lat")) / 2, mLon = (a.getDouble("lon") + b.getDouble("lon")) / 2;
                Location.distanceBetween(lat, lon, mLat, mLon, tmp);
                if (tmp[0] < bestDist) {
                    bestDist = tmp[0];
                    best = el;
                    Location.distanceBetween(a.getDouble("lat"), a.getDouble("lon"), b.getDouble("lat"), b.getDouble("lon"), tmp);
                    bestBearing = tmp[1];
                }
            }
        }
        if (best == null) return info;

        Map<String, String> tags = new HashMap<>();
        JSONObject t = best.optJSONObject("tags");
        if (t != null) {
            Iterator<String> it = t.keys();
            while (it.hasNext()) {
                String k = it.next();
                tags.put(k, t.optString(k, ""));
            }
        }

        boolean forward = true;
        if (!Double.isNaN(heading) && !Double.isNaN(bestBearing)) {
            double diff = Math.abs(((heading - bestBearing) % 360 + 540) % 360 - 180);
            forward = diff < 90;
        }

        String ms = tags.get(forward ? "maxspeed:forward" : "maxspeed:backward");
        if (ms == null) ms = tags.get("maxspeed");
        info.limitKmh = parseKmh(ms);

        int n = LaneLogic.lanesForward(tags, forward);
        if (n > 0 && n <= 8) {
            info.lanes = n;
            info.marks = LaneLogic.laneMarks(tags, forward, n);
        }
        return info;
    }

    public float distanceFromLast(double lat, double lon) {
        if (lastTime == 0) return Float.MAX_VALUE;
        float[] out = new float[1];
        Location.distanceBetween(lastLat, lastLon, lat, lon, out);
        return out[0];
    }

    static int parseKmh(String s) {
        if (s == null) return -1;
        Matcher m = NUM.matcher(s.toLowerCase(Locale.US));
        if (!m.find()) return -1;
        int v = Integer.parseInt(m.group(1));
        if (m.group(2) != null) return Math.round(v * 1.60934f);
        return v; // OpenStreetMap default unit is km/h
    }
}
