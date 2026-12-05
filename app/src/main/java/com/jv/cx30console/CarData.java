package com.jv.cx30console;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

/** Latest values read from the car through the OBD adapter. Read and written on the main thread. */
public final class CarData {

    public interface Listener {
        void onCarData();
    }

    private CarData() {
    }

    public static boolean connected;
    public static String state = "Car data off";
    public static int speedKmh = -1;
    public static long speedTime;
    public static int rpm = -1;
    public static int coolantC = Integer.MIN_VALUE;
    public static int intakeC = Integer.MIN_VALUE;
    public static int fuelPct = -1;
    public static int loadPct = -1;
    public static float volts = -1f;
    /** null = not read yet; empty = no codes */
    public static List<String> codes;

    private static Listener listener;
    private static final Handler main = new Handler(Looper.getMainLooper());

    public static void setListener(Listener l) {
        listener = l;
    }

    public static void changed() {
        main.post(() -> {
            if (listener != null) listener.onCarData();
        });
    }

    public static void reset() {
        connected = false;
        speedKmh = -1;
        speedTime = 0;
        rpm = -1;
        coolantC = Integer.MIN_VALUE;
        intakeC = Integer.MIN_VALUE;
        fuelPct = -1;
        loadPct = -1;
        volts = -1f;
        codes = null;
    }

    /** Car speed if fresh (last 3 s), else -1. */
    public static int freshSpeedKmh() {
        return connected && speedKmh >= 0 && System.currentTimeMillis() - speedTime < 3000 ? speedKmh : -1;
    }

    public static List<String> copyCodes() {
        return codes == null ? null : new ArrayList<>(codes);
    }
}
