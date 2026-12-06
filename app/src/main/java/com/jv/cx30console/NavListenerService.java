package com.jv.cx30console;

import android.app.Notification;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Reads the turn-by-turn notification that Google Maps (or Waze) posts while
 * navigating, and hands the arrow, distance and street to the console screen.
 */
public class NavListenerService extends NotificationListenerService {

    public static final String MAPS = "com.google.android.apps.maps";
    public static final String WAZE = "com.waze";

    public interface Listener {
        void onNav(NavInfo info);
    }

    public static class NavInfo {
        public String title = "";
        public String text = "";
        public String sub = "";
        public Bitmap icon;
        public String source = "";
    }

    private static volatile Listener listener;
    private static volatile NavInfo last;
    private static volatile boolean connected;
    private static final Handler main = new Handler(Looper.getMainLooper());

    public static void setListener(Listener l) {
        listener = l;
        if (l != null) l.onNav(last);
    }

    public static boolean isConnected() {
        return connected;
    }

    private static void publish(final NavInfo info) {
        last = info;
        main.post(() -> {
            Listener l = listener;
            if (l != null) l.onNav(info);
        });
    }

    private static boolean isNavApp(String pkg) {
        return MAPS.equals(pkg) || WAZE.equals(pkg);
    }

    private static boolean isNavNotification(StatusBarNotification sbn) {
        if (sbn == null || !isNavApp(sbn.getPackageName())) return false;
        Notification n = sbn.getNotification();
        if (n == null) return false;
        boolean ongoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
        boolean navCategory = "navigation".equals(n.category);
        return ongoing || navCategory;
    }

    // ---- Diagnostics for the arrow check in Settings ----
    public static volatile String lastSeen = "";
    public static volatile long lastSeenTime;
    public static volatile int mapsCount;

    private static void note(StatusBarNotification sbn, String what) {
        try {
            Notification n = sbn.getNotification();
            CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence x = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            boolean ongoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
            lastSeen = what + " · " + (sbn.getPackageName().equals(MAPS) ? "Google Maps" : "Waze")
                    + " · \"" + (t == null ? "" : t) + "\" / \"" + (x == null ? "" : x) + "\""
                    + " · ongoing: " + (ongoing ? "yes" : "no") + " · category: " + n.category
                    + " · picture: " + (n.getLargeIcon() != null ? "yes" : "no");
            lastSeenTime = System.currentTimeMillis();
            mapsCount++;
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onListenerConnected() {
        connected = true;
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) {
                    if (sbn != null && isNavApp(sbn.getPackageName())) note(sbn, isNavNotification(sbn) ? "Used" : "Skipped");
                    if (isNavNotification(sbn)) {
                        handle(sbn);
                        return;
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onListenerDisconnected() {
        connected = false;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn != null && isNavApp(sbn.getPackageName())) note(sbn, isNavNotification(sbn) ? "Used" : "Skipped");
        if (isNavNotification(sbn)) handle(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (isNavNotification(sbn)) publish(null);
    }

    private void handle(StatusBarNotification sbn) {
        try {
            Notification n = sbn.getNotification();
            Bundle ex = n.extras;
            NavInfo info = new NavInfo();
            info.source = sbn.getPackageName();
            info.title = str(ex.getCharSequence(Notification.EXTRA_TITLE));
            info.text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
            if (info.text.isEmpty()) info.text = str(ex.getCharSequence(Notification.EXTRA_BIG_TEXT));
            info.sub = str(ex.getCharSequence(Notification.EXTRA_SUB_TEXT));

            Icon large = n.getLargeIcon();
            if (large != null) {
                info.icon = toBitmap(large.loadDrawable(this));
            } else {
                Object o = ex.get(Notification.EXTRA_LARGE_ICON);
                if (o instanceof Bitmap) info.icon = (Bitmap) o;
                else if (o instanceof Icon) info.icon = toBitmap(((Icon) o).loadDrawable(this));
            }
            publish(info);
        } catch (Exception ignored) {
        }
    }

    private static String str(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }

    private static Bitmap toBitmap(Drawable d) {
        if (d == null) return null;
        if (d instanceof BitmapDrawable) return ((BitmapDrawable) d).getBitmap();
        int w = Math.max(1, d.getIntrinsicWidth() > 0 ? d.getIntrinsicWidth() : 192);
        int h = Math.max(1, d.getIntrinsicHeight() > 0 ? d.getIntrinsicHeight() : 192);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        d.setBounds(0, 0, w, h);
        d.draw(c);
        return b;
    }
}
