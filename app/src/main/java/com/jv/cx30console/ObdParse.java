package com.jv.cx30console;

import java.util.Locale;

/** Pure helpers for ELM327 responses (no Android code, so they can be tested anywhere). */
public final class ObdParse {

    private ObdParse() {
    }

    /** True when the adapter answered with an error instead of data. */
    public static boolean isError(String resp) {
        if (resp == null) return true;
        String r = resp.toUpperCase(Locale.US);
        return r.contains("NO DATA") || r.contains("ERROR") || r.contains("UNABLE")
                || r.contains("STOPPED") || r.contains("?") || r.trim().isEmpty();
    }

    /**
     * Finds the reply to a mode 01 request, e.g. pid "0C" looks for "410C" and
     * returns the data bytes after it, or null.
     */
    public static int[] pidBytes(String resp, String pid, int count) {
        if (resp == null) return null;
        String hex = resp.toUpperCase(Locale.US).replace("SEARCHING...", "").replaceAll("[^0-9A-F]", "");
        String key = "41" + pid.toUpperCase(Locale.US);
        int i = hex.indexOf(key);
        if (i < 0) return null;
        int start = i + key.length();
        if (hex.length() < start + count * 2) return null;
        int[] out = new int[count];
        for (int k = 0; k < count; k++) {
            out[k] = Integer.parseInt(hex.substring(start + k * 2, start + k * 2 + 2), 16);
        }
        return out;
    }

    /** Parses ATRV output such as "12.4V". Returns -1 if not found. */
    public static float volts(String resp) {
        if (resp == null) return -1f;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2}\\.\\d)\\s*V", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(resp);
        return m.find() ? Float.parseFloat(m.group(1)) : -1f;
    }
}
