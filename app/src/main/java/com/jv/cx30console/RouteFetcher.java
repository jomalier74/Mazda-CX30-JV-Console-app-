package com.jv.cx30console;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Free OpenStreetMap services: address search (Nominatim) and a driving route (OSRM).
 * Used to draw the "where you have to go" line on the map.
 */
public class RouteFetcher {

    public static class Place {
        public String name;
        public double lat, lon;
    }

    public static class Route {
        public List<double[]> points = new ArrayList<>(); // lat, lon
        public double meters, seconds;
    }

    public interface PlacesCallback { void onPlaces(List<Place> places); }
    public interface RouteCallback { void onRoute(Route route); }

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final String UA = "CX30-JV-Console/4.0 (personal car dashboard)";

    public static void search(String query, double nearLat, double nearLon, PlacesCallback cb) {
        new Thread(() -> {
            List<Place> out = new ArrayList<>();
            try {
                String url = "https://nominatim.openstreetmap.org/search?format=json&limit=6&addressdetails=0&q="
                        + URLEncoder.encode(query, "UTF-8");
                if (!Double.isNaN(nearLat)) {
                    url += String.format(Locale.US, "&viewbox=%.4f,%.4f,%.4f,%.4f",
                            nearLon - 1.5, nearLat + 1.0, nearLon + 1.5, nearLat - 1.0);
                }
                JSONArray a = new JSONArray(get(url));
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    Place p = new Place();
                    p.name = o.optString("display_name", query);
                    p.lat = Double.parseDouble(o.getString("lat"));
                    p.lon = Double.parseDouble(o.getString("lon"));
                    out.add(p);
                }
            } catch (Throwable ignored) {
            }
            main.post(() -> cb.onPlaces(out));
        }).start();
    }

    public static void route(double fLat, double fLon, double tLat, double tLon, RouteCallback cb) {
        new Thread(() -> {
            Route r = null;
            try {
                String url = String.format(Locale.US,
                        "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson",
                        fLon, fLat, tLon, tLat);
                JSONObject o = new JSONObject(get(url));
                JSONArray routes = o.optJSONArray("routes");
                if (routes != null && routes.length() > 0) {
                    JSONObject ro = routes.getJSONObject(0);
                    r = new Route();
                    r.meters = ro.optDouble("distance", 0);
                    r.seconds = ro.optDouble("duration", 0);
                    JSONArray c = ro.getJSONObject("geometry").getJSONArray("coordinates");
                    for (int i = 0; i < c.length(); i++) {
                        JSONArray pt = c.getJSONArray(i);
                        r.points.add(new double[]{pt.getDouble(1), pt.getDouble(0)});
                    }
                }
            } catch (Throwable ignored) {
            }
            final Route res = r;
            main.post(() -> cb.onRoute(res));
        }).start();
    }

    private static String get(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        c.setRequestProperty("User-Agent", UA);
        try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }
}
