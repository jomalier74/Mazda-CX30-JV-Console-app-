package com.jv.cx30console;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Decodes check-engine (trouble) codes and explains them in plain words. */
public final class DtcInfo {

    private DtcInfo() {
    }

    private static final Map<String, String> KNOWN = new HashMap<>();

    static {
        KNOWN.put("P0011", "Camshaft timing over-advanced (bank 1). Often low or dirty oil.");
        KNOWN.put("P0101", "Air flow sensor reading out of range. Check air filter and sensor.");
        KNOWN.put("P0128", "Engine warming up too slowly. Often a stuck-open thermostat.");
        KNOWN.put("P0171", "Engine running lean (too much air). Often a vacuum leak.");
        KNOWN.put("P0172", "Engine running rich (too much fuel).");
        KNOWN.put("P0300", "Random misfire. Check spark plugs and ignition coils.");
        KNOWN.put("P0301", "Misfire in cylinder 1. Often a spark plug or coil.");
        KNOWN.put("P0302", "Misfire in cylinder 2. Often a spark plug or coil.");
        KNOWN.put("P0303", "Misfire in cylinder 3. Often a spark plug or coil.");
        KNOWN.put("P0304", "Misfire in cylinder 4. Often a spark plug or coil.");
        KNOWN.put("P0420", "Catalytic converter working below normal (bank 1).");
        KNOWN.put("P0440", "Fuel vapor (EVAP) system problem.");
        KNOWN.put("P0441", "Fuel vapor (EVAP) purge flow problem.");
        KNOWN.put("P0442", "Small fuel vapor leak. Check the gas cap first.");
        KNOWN.put("P0455", "Large fuel vapor leak. Check the gas cap is tight.");
        KNOWN.put("P0456", "Very small fuel vapor leak. Check the gas cap first.");
        KNOWN.put("P0457", "Fuel vapor leak: gas cap loose or missing.");
        KNOWN.put("P0500", "Vehicle speed sensor problem.");
        KNOWN.put("P0505", "Idle speed control problem.");
        KNOWN.put("P0562", "System voltage low. Check battery and alternator.");
        KNOWN.put("P0563", "System voltage high. Check charging system.");
        KNOWN.put("P0700", "Transmission control fault. Needs a transmission scan.");
        KNOWN.put("P2187", "Lean at idle. Often a vacuum leak.");
        KNOWN.put("U0100", "Lost communication with the engine computer.");
    }

    /** Decodes two raw bytes into a code like P0420, or null for an empty slot. */
    public static String decode(int a, int b) {
        if (a == 0 && b == 0) return null;
        char sys = "PCBU".charAt((a >> 6) & 0x3);
        int d1 = (a >> 4) & 0x3;
        return String.format(Locale.US, "%c%d%X%02X", sys, d1, a & 0xF, b);
    }

    /** Parses a mode 03 response (spaces already removed) into codes. */
    public static List<String> parseMode03(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        StringBuilder hex = new StringBuilder();
        for (String line : raw.split("\n")) {
            String l = line.trim().toUpperCase(Locale.US);
            if (l.isEmpty() || l.startsWith("SEARCHING")) continue;
            if (l.matches("^[0-9A-F]{3}$")) continue;          // multi-frame length line
            l = l.replaceFirst("^[0-9]:", "");                   // multi-frame index
            hex.append(l.replaceAll("[^0-9A-F]", ""));
        }
        String s = hex.toString();
        int i = s.indexOf("43");
        if (i < 0) return out;
        s = s.substring(i + 2);
        // CAN cars (like the CX-30) send a count byte first, then 2 bytes per code, then zero padding.
        int bytes = s.length() / 2;
        int limit = s.length();
        if (bytes >= 1) {
            try {
                int n = Integer.parseInt(s.substring(0, 2), 16);
                int need = n * 2 + 1;
                if (need <= bytes && s.substring(need * 2).replace("0", "").isEmpty()) {
                    s = s.substring(2);
                    limit = n * 4;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        for (int p = 0; p + 4 <= Math.min(limit, s.length()); p += 4) {
            try {
                int a = Integer.parseInt(s.substring(p, p + 2), 16);
                int b = Integer.parseInt(s.substring(p + 2, p + 4), 16);
                String code = decode(a, b);
                if (code != null && !out.contains(code)) out.add(code);
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    public static String describe(String code) {
        String k = KNOWN.get(code);
        if (k != null) return k;
        if (code.length() < 3) return "Unknown code";
        char sys = code.charAt(0);
        if (sys == 'P' && code.charAt(1) == '0') {
            switch (code.charAt(2)) {
                case '0': case '1': case '2': return "Fuel and air metering problem.";
                case '3': return "Ignition or misfire problem.";
                case '4': return "Emissions control problem.";
                case '5': return "Speed, idle control or input problem.";
                case '6': return "Engine computer or output circuit problem.";
                case '7': case '8': case '9': return "Transmission problem.";
                default: break;
            }
        }
        if (sys == 'P') return "Engine or transmission code (Mazda-specific).";
        if (sys == 'C') return "Chassis code (brakes, steering, suspension).";
        if (sys == 'B') return "Body code (airbags, seats, lights, climate).";
        return "Network or communication code.";
    }
}
