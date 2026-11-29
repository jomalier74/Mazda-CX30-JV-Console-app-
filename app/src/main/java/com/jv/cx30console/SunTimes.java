package com.jv.cx30console;

import java.util.Calendar;
import java.util.TimeZone;

/** Small sunrise/sunset calculator (NOAA approximation) to decide day or night. */
public final class SunTimes {

    private SunTimes() {
    }

    private static double sin(double d) { return Math.sin(Math.toRadians(d)); }
    private static double cos(double d) { return Math.cos(Math.toRadians(d)); }
    private static double tan(double d) { return Math.tan(Math.toRadians(d)); }
    private static double norm(double v, double m) { v %= m; return v < 0 ? v + m : v; }

    /** Returns UTC hour of sunrise (rising=true) or sunset, NaN if the sun never rises, +Inf if it never sets. */
    static double utcHour(int dayOfYear, double lat, double lon, boolean rising) {
        double lngHour = lon / 15.0;
        double t = dayOfYear + ((rising ? 6 : 18) - lngHour) / 24.0;
        double m = 0.9856 * t - 3.289;
        double l = norm(m + 1.916 * sin(m) + 0.020 * sin(2 * m) + 282.634, 360);
        double ra = norm(Math.toDegrees(Math.atan(0.91764 * tan(l))), 360);
        ra += Math.floor(l / 90) * 90 - Math.floor(ra / 90) * 90;
        ra /= 15.0;
        double sinDec = 0.39782 * sin(l);
        double cosDec = Math.cos(Math.asin(sinDec));
        double cosH = (cos(90.833) - sinDec * sin(lat)) / (cosDec * cos(lat));
        if (cosH > 1) return Double.NaN;               // polar night
        if (cosH < -1) return Double.POSITIVE_INFINITY; // midnight sun
        double h = rising ? 360 - Math.toDegrees(Math.acos(cosH)) : Math.toDegrees(Math.acos(cosH));
        h /= 15.0;
        double tt = h + ra - 0.06571 * t - 6.622;
        return norm(tt - lngHour, 24);
    }

    public static boolean isNight(double lat, double lon) {
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        int doy = utc.get(Calendar.DAY_OF_YEAR);
        double now = utc.get(Calendar.HOUR_OF_DAY) + utc.get(Calendar.MINUTE) / 60.0;
        double rise = utcHour(doy, lat, lon, true);
        double set = utcHour(doy, lat, lon, false);
        if (Double.isNaN(rise) || Double.isNaN(set)) return true;
        if (Double.isInfinite(rise) || Double.isInfinite(set)) return false;
        boolean day = rise < set ? (now >= rise && now < set) : (now >= rise || now < set);
        return !day;
    }

    /** Fallback when no GPS fix yet: night between 7 pm and 7 am local time. */
    public static boolean isNightByClock() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h >= 19 || h < 7;
    }
}
