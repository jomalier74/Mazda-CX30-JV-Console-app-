package com.jv.cx30console;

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
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Looks up the posted speed limit of the road you are on from free
 * OpenStreetMap data (Overpass API). Coverage is good on main roads,
 * patchy on small streets.
 */
public class SpeedLimitFetcher {

    public interface Callback {
        /** @param kmh limit in km/h, or -1 when unknown */
        void onLimit(int kmh);
    }

    private static final String URL_API = "https://overpass-api.de/api/interpreter";
    private static final Pattern NUM = Pattern.compile("(\\d+)\\s*(mph)?");

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean busy;
    private double lastLat, lastLon;
    private long lastTime;

    /** Fetches when moved 150 m or 20 s passed, never more than one request at a time. */
    public void maybeFetch(double lat, double lon, float distanceSinceLast, Callback cb) {
        long now = System.currentTimeMillis();
        if (busy) return;
        if (lastTime != 0 && distanceSinceLast < 150 && now - lastTime < 20000) return;
        busy = true;
        lastLat = lat;
        lastLon = lon;
        lastTime = now;
        new Thread(() -> {
            int result = -1;
            try {
                String q = String.format(Locale.US,
                        "[out:json][timeout:8];way(around:20,%.6f,%.6f)[highway][maxspeed];out tags 3;",
                        lat, lon);
                HttpURLConnection c = (HttpURLConnection) new URL(URL_API).openConnection();
                c.setConnectTimeout(6000);
                c.setReadTimeout(9000);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("User-Agent", "CX30-JV-Console/1.1");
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
                    JSONArray els = new JSONObject(sb.toString()).optJSONArray("elements");
                    if (els != null && els.length() > 0) {
                        String ms = els.getJSONObject(0).getJSONObject("tags").optString("maxspeed", "");
                        result = parseKmh(ms);
                    }
                }
                c.disconnect();
            } catch (Exception ignored) {
            }
            final int kmh = result;
            busy = false;
            main.post(() -> cb.onLimit(kmh));
        }).start();
    }

    public float distanceFromLast(double lat, double lon) {
        if (lastTime == 0) return Float.MAX_VALUE;
        float[] out = new float[1];
        android.location.Location.distanceBetween(lastLat, lastLon, lat, lon, out);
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
