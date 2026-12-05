package com.jv.cx30console;

import java.util.Locale;
import java.util.Map;

/**
 * Pure lane helpers (no Android code) working on OpenStreetMap road tags.
 * "lanes" = number of lanes, "turn:lanes" = arrows per lane, e.g. "left|through|through;right".
 */
public final class LaneLogic {

    private LaneLogic() {
    }

    public static boolean isOneway(Map<String, String> tags) {
        String o = tags.getOrDefault("oneway", "");
        String hw = tags.getOrDefault("highway", "");
        return o.equals("yes") || o.equals("true") || o.equals("1") || o.equals("-1")
                || hw.equals("motorway") || (hw.endsWith("_link") && !o.equals("no"))
                || tags.getOrDefault("junction", "").equals("roundabout");
    }

    /** Lanes in your direction of travel, or -1 if unknown. */
    public static int lanesForward(Map<String, String> tags, boolean forward) {
        String turns = turnLanes(tags, forward);
        if (turns != null) return turns.split("\\|", -1).length;
        if (isOneway(tags)) return toInt(tags.get("lanes"));
        int dirLanes = toInt(tags.get(forward ? "lanes:forward" : "lanes:backward"));
        if (dirLanes > 0) return dirLanes;
        int total = toInt(tags.get("lanes"));
        if (total <= 0) return -1;
        return Math.max(1, (total + 1) / 2);
    }

    /** turn:lanes string for your direction, or null. */
    public static String turnLanes(Map<String, String> tags, boolean forward) {
        if (isOneway(tags)) {
            String t = tags.get("turn:lanes");
            return t == null || t.isEmpty() ? null : t;
        }
        String t = tags.get(forward ? "turn:lanes:forward" : "turn:lanes:backward");
        return t == null || t.isEmpty() ? null : t;
    }

    public static String[] laneMarks(Map<String, String> tags, boolean forward, int count) {
        String t = turnLanes(tags, forward);
        String[] out = new String[Math.max(0, count)];
        if (t == null) {
            for (int i = 0; i < out.length; i++) out[i] = "";
            return out;
        }
        String[] parts = t.split("\\|", -1);
        for (int i = 0; i < out.length; i++) out[i] = i < parts.length ? parts[i].toLowerCase(Locale.US) : "";
        return out;
    }

    /** Arrow angle to draw for a lane: -90 left, 90 right, 0 straight. dir picks among several marks. */
    public static int laneAngle(String mark, int dir) {
        if (mark == null || mark.isEmpty() || mark.equals("none")) return 0;
        String[] opts = mark.split(";");
        String pick = opts[0];
        for (String o : opts) {
            if (dir < 0 && o.contains("left")) pick = o;
            if (dir > 0 && o.contains("right")) pick = o;
        }
        switch (pick) {
            case "left": return -90;
            case "slight_left": return -40;
            case "sharp_left": return -135;
            case "right": return 90;
            case "slight_right": return 40;
            case "sharp_right": return 135;
            case "reverse": return 180;
            default: return 0;
        }
    }

    /** Which lanes to use for the next turn (dir -1 left, 1 right, 0 none). */
    public static boolean[] recommend(String[] marks, int dir) {
        boolean[] use = new boolean[marks.length];
        if (dir == 0 || marks.length == 0) return use;
        String word = dir < 0 ? "left" : "right";
        boolean anyMarks = false, found = false;
        for (int i = 0; i < marks.length; i++) {
            if (!marks[i].isEmpty() && !marks[i].equals("none")) anyMarks = true;
            if (marks[i].contains(word)) {
                use[i] = true;
                found = true;
            }
        }
        if (!found && !anyMarks) {
            use[dir < 0 ? 0 : marks.length - 1] = true;   // no markings: outer lane on the turn side
        } else if (!found) {
            use[dir < 0 ? 0 : marks.length - 1] = true;
        }
        return use;
    }

    private static int toInt(String s) {
        if (s == null) return -1;
        try {
            return Integer.parseInt(s.trim().split("[;. ]")[0]);
        } catch (Exception e) {
            return -1;
        }
    }
}
