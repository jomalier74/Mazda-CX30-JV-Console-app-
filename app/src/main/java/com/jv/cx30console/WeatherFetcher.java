package com.jv.cx30console;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/** Weather from Open-Meteo (free, no account), plus a small icon view. */
public class WeatherFetcher {

    public static class Hour {
        public String label = "";
        public int temp, rain, code;
        public boolean day = true;
    }

    public static class Data {
        public boolean ok;
        public int temp, feels, humidity, code, windDir;
        public float wind, visibilityMi;
        public boolean day = true;
        public String sunrise = "", sunset = "";
        public Hour[] hours = new Hour[0];
        public String warning = "", warningSub = "";
        public long time;
    }

    public interface Callback {
        void onWeather(Data d);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean busy;
    private double lastLat = Double.NaN, lastLon = Double.NaN;
    private long lastTime;
    public Data last;

    /** Fetches every 15 minutes or after moving about 10 km. */
    public void maybeFetch(double lat, double lon, boolean fahrenheit, Callback cb) {
        if (busy) return;
        long now = System.currentTimeMillis();
        float[] d = new float[1];
        if (!Double.isNaN(lastLat)) android.location.Location.distanceBetween(lastLat, lastLon, lat, lon, d);
        if (last != null && now - lastTime < 15 * 60000 && (Double.isNaN(lastLat) || d[0] < 10000)) return;
        busy = true;
        lastLat = lat;
        lastLon = lon;
        lastTime = now;
        new Thread(() -> {
            Data out = new Data();
            try {
                String url = String.format(Locale.US,
                        "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                                + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,wind_direction_10m,visibility,is_day"
                                + "&hourly=temperature_2m,precipitation_probability,weather_code,is_day"
                                + "&daily=sunrise,sunset&timezone=auto&forecast_days=2"
                                + "&temperature_unit=%s&wind_speed_unit=%s",
                        lat, lon, fahrenheit ? "fahrenheit" : "celsius", fahrenheit ? "mph" : "kmh");
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(10000);
                c.setRequestProperty("User-Agent", "CX30-JV-Console");
                if (c.getResponseCode() == 200) {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                        String line;
                        while ((line = r.readLine()) != null) sb.append(line);
                    }
                    out = parse(new JSONObject(sb.toString()), fahrenheit);
                }
                c.disconnect();
            } catch (Exception ignored) {
            }
            final Data res = out;
            busy = false;
            if (res.ok) last = res;
            main.post(() -> cb.onWeather(res.ok ? res : (last != null ? last : res)));
        }).start();
    }

    private static Data parse(JSONObject j, boolean f) throws Exception {
        Data d = new Data();
        JSONObject cur = j.getJSONObject("current");
        d.temp = (int) Math.round(cur.getDouble("temperature_2m"));
        d.feels = (int) Math.round(cur.getDouble("apparent_temperature"));
        d.humidity = cur.optInt("relative_humidity_2m");
        d.code = cur.optInt("weather_code");
        d.wind = (float) cur.optDouble("wind_speed_10m", 0);
        d.windDir = cur.optInt("wind_direction_10m");
        d.visibilityMi = (float) (cur.optDouble("visibility", 0) / (f ? 1609.34 : 1000.0));
        d.day = cur.optInt("is_day", 1) == 1;
        String curTime = cur.optString("time", "");
        JSONObject daily = j.getJSONObject("daily");
        d.sunrise = clock(daily.getJSONArray("sunrise").getString(0));
        d.sunset = clock(daily.getJSONArray("sunset").getString(0));
        JSONObject hourly = j.getJSONObject("hourly");
        JSONArray times = hourly.getJSONArray("time");
        int start = 0;
        String curHour = curTime.length() >= 13 ? curTime.substring(0, 13) : "";
        for (int i = 0; i < times.length(); i++) {
            if (times.getString(i).startsWith(curHour)) {
                start = i + 1;
                break;
            }
        }
        int n = Math.min(6, times.length() - start);
        d.hours = new Hour[Math.max(0, n)];
        boolean iceRisk = false, rainSoon = false;
        for (int k = 0; k < n; k++) {
            int i = start + k;
            Hour h = new Hour();
            h.label = clock(times.getString(i));
            h.temp = (int) Math.round(hourly.getJSONArray("temperature_2m").getDouble(i));
            h.rain = hourly.getJSONArray("precipitation_probability").optInt(i);
            h.code = hourly.getJSONArray("weather_code").optInt(i);
            h.day = hourly.getJSONArray("is_day").optInt(i, 1) == 1;
            d.hours[k] = h;
            float freeze = f ? 35 : 2;
            if (h.rain >= 30 && h.temp <= freeze) iceRisk = true;
            if (h.rain >= 60) rainSoon = true;
        }
        if (iceRisk || (d.temp <= (f ? 35 : 2) && isWet(d.code))) {
            d.warning = "Wet roads near freezing";
            d.warningSub = "Bridges and overpasses can ice first. Leave extra distance.";
        } else if (d.wind >= (f ? 30 : 48)) {
            d.warning = "Strong wind";
            d.warningSub = "Hold the wheel firmly on open roads and bridges.";
        } else if (rainSoon || isWet(d.code)) {
            d.warning = "Rain in the next hours";
            d.warningSub = "Turn on headlights and slow down on wet roads.";
        } else if (d.visibilityMi > 0 && d.visibilityMi < 1) {
            d.warning = "Low visibility";
            d.warningSub = "Fog or haze: use low beams and keep distance.";
        }
        d.ok = true;
        d.time = System.currentTimeMillis();
        return d;
    }

    static boolean isWet(int code) {
        return (code >= 51 && code <= 67) || (code >= 71 && code <= 86) || code >= 95;
    }

    /** "2026-12-05T07:02" -> "7:02 AM" */
    static String clock(String iso) {
        try {
            String t = iso.substring(iso.indexOf('T') + 1);
            int hh = Integer.parseInt(t.substring(0, 2)), mm = Integer.parseInt(t.substring(3, 5));
            String ap = hh >= 12 ? "PM" : "AM";
            int h12 = hh % 12 == 0 ? 12 : hh % 12;
            return mm == 0 ? h12 + " " + ap : String.format(Locale.US, "%d:%02d %s", h12, mm, ap);
        } catch (Exception e) {
            return iso;
        }
    }

    public static String describe(int code) {
        if (code == 0) return "Clear";
        if (code <= 2) return "Partly cloudy";
        if (code == 3) return "Cloudy";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code >= 85 && code <= 86) return "Snow showers";
        if (code >= 95) return "Thunderstorm";
        return "—";
    }

    public static String compassWord(int deg) {
        String[] d = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return d[Math.round(((deg % 360) + 360) % 360 / 45f) % 8];
    }

    /** Simple drawn weather icon. */
    public static class Icon extends View {
        private int code;
        private boolean day = true;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        public Icon(Context c) {
            super(c);
        }

        public void set(int code, boolean day) {
            this.code = code;
            this.day = day;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            float ox = (getWidth() - s) / 2f, oy = (getHeight() - s) / 2f;
            boolean clear = code == 0, partly = code == 1 || code == 2;
            boolean rain = (code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95;
            boolean snow = (code >= 71 && code <= 77) || code == 85 || code == 86;
            if (clear || partly) {
                float cx = ox + s * (partly ? 0.38f : 0.5f), cy = oy + s * (partly ? 0.38f : 0.5f), r = s * (partly ? 0.17f : 0.2f);
                if (day) {
                    p.setColor(Color.parseColor("#F2B233"));
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy, r, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(s * 0.05f);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    for (int a = 0; a < 360; a += 45) {
                        double q = Math.toRadians(a);
                        c.drawLine(cx + (float) (r * 1.45f * Math.cos(q)), cy + (float) (r * 1.45f * Math.sin(q)),
                                cx + (float) (r * 1.95f * Math.cos(q)), cy + (float) (r * 1.95f * Math.sin(q)), p);
                    }
                } else {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Color.parseColor("#8A93C9"));
                    c.drawCircle(cx, cy, r * 1.3f, p);
                    p.setColor(Color.TRANSPARENT);
                    p.setColor(Color.parseColor("#00000000"));
                }
                if (clear) return;
            }
            // cloud
            p.setStyle(Paint.Style.FILL);
            p.setColor(rain || snow ? Color.parseColor("#7C8797") : Color.parseColor("#9AA6B4"));
            float cy = oy + s * (rain || snow ? 0.42f : 0.55f);
            c.drawCircle(ox + s * 0.4f, cy, s * 0.17f, p);
            c.drawCircle(ox + s * 0.6f, cy - s * 0.06f, s * 0.2f, p);
            RectF base = new RectF(ox + s * 0.18f, cy, ox + s * 0.84f, cy + s * 0.16f);
            c.drawRoundRect(base, s * 0.08f, s * 0.08f, p);
            if (rain || snow) {
                p.setStrokeWidth(s * 0.05f);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(snow ? Color.parseColor("#9CC3F0") : Color.parseColor("#2F7DE1"));
                for (int i = 0; i < 3; i++) {
                    float x = ox + s * (0.32f + i * 0.17f), y = cy + s * 0.26f;
                    if (snow) {
                        p.setStyle(Paint.Style.FILL);
                        c.drawCircle(x, y + s * 0.06f, s * 0.04f, p);
                    } else {
                        p.setStyle(Paint.Style.STROKE);
                        c.drawLine(x, y, x - s * 0.05f, y + s * 0.14f, p);
                    }
                }
            }
        }
    }
}
