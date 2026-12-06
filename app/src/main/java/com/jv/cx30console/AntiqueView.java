package com.jv.cx30console;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

import java.util.Calendar;
import java.util.Locale;

/** Antique dashboard: brass-rimmed ivory speedometer, odometer drums, fuel and temp dials, clock, on walnut. */
public class AntiqueView extends View {

    private float speed = Float.NaN, fuel = -1, temp = -1; // temp 0..1 (cold..hot)
    private String unit = "MILES PER HOUR";
    private float maxSpeed = 120;
    private double odo; // trip distance in miles or km
    private String oilText = "", voltsText = "", limitText = "";
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rf = new RectF();
    private final Typeface serif = Typeface.create(Typeface.SERIF, Typeface.BOLD);

    private final float dens;

    public AntiqueView(Context c) {
        super(c);
        dens = c.getResources().getDisplayMetrics().density;
    }

    public void setUnits(boolean mph) {
        unit = mph ? "MILES PER HOUR" : "KILOMETRES PER HOUR";
        maxSpeed = mph ? 120 : 200;
        invalidate();
    }

    public void setValues(float speedShown, float fuelPct, float tempFrac, double odometer, String oil, String volts, String limit) {
        speed = speedShown;
        fuel = fuelPct;
        temp = tempFrac;
        odo = odometer;
        oilText = oil;
        voltsText = volts;
        limitText = limit;
        invalidate();
    }

    private static double rad(double d) {
        return Math.toRadians(d);
    }

    private Shader brass(float cx, float cy, float r) {
        return new RadialGradient(cx - r * 0.3f, cy - r * 0.4f, r * 1.5f,
                new int[]{Color.parseColor("#FFF1B8"), Color.parseColor("#E2B65A"), Color.parseColor("#9C7126"), Color.parseColor("#5E4214")},
                new float[]{0f, 0.35f, 0.75f, 1f}, Shader.TileMode.CLAMP);
    }

    private Shader ivory(float cx, float cy, float r) {
        return new RadialGradient(cx, cy - r * 0.1f, r,
                new int[]{Color.parseColor("#F6EBCF"), Color.parseColor("#EADBB4"), Color.parseColor("#C9B385")},
                new float[]{0f, 0.7f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        // walnut background with grain
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.parseColor("#4A2C17"));
        c.drawRect(0, 0, w, h, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Color.parseColor("#5E3A20"));
        for (int i = 0; i < 10; i++) {
            float y = h * (0.06f + i * 0.1f);
            p.setStrokeWidth(2 + (i % 3));
            path.reset();
            path.moveTo(0, y);
            path.cubicTo(w * 0.25f, y - 14, w * 0.5f, y + 16, w * 0.7f, y - 6);
            path.quadTo(w * 0.85f, y + 10, w, y - 4);
            c.drawPath(path, p);
        }

        boolean land = w > h;
        float R, cx, cy;
        if (land) {
            R = Math.min(h * 0.47f, w * 0.27f);
            cx = w / 2f;
            cy = h / 2f;
            float side = (w - 2 * R) / 4f;
            float sr = Math.min(side * 0.8f, h * 0.17f);
            smallDial(c, side, h * 0.3f, sr, new String[]{"E", "¼", "½", "¾", "F"}, fuel < 0 ? -1 : fuel / 100f, "FUEL");
            plaque(c, side, h * 0.3f + sr + 34 * dens, side * 1.6f, "OIL", oilText);
            plaque(c, side, h * 0.3f + sr + 84 * dens, side * 1.6f, "VOLTS", voltsText);
            clock(c, w - side, h * 0.24f, sr * 0.9f);
            smallDial(c, w - side, h * 0.6f, sr, new String[]{"C", "·", "N", "·", "H"}, temp, "TEMP");
            plaque(c, w - side, h * 0.6f + sr + 34 * dens, side * 1.6f, "LIMIT", limitText);
        } else {
            R = Math.min(w * 0.46f, h * 0.3f);
            cx = w / 2f;
            cy = R + 20;
            float sr = Math.min(w * 0.14f, h * 0.1f);
            float y2 = cy + R + sr + 40;
            smallDial(c, w * 0.2f, y2, sr, new String[]{"E", "¼", "½", "¾", "F"}, fuel < 0 ? -1 : fuel / 100f, "FUEL");
            clock(c, w * 0.5f, y2, sr * 0.9f);
            smallDial(c, w * 0.8f, y2, sr, new String[]{"C", "·", "N", "·", "H"}, temp, "TEMP");
            float y3 = y2 + sr + 40;
            plaque(c, w * 0.2f, y3, w * 0.28f, "OIL", oilText);
            plaque(c, w * 0.5f, y3, w * 0.28f, "VOLTS", voltsText);
            plaque(c, w * 0.8f, y3, w * 0.28f, "LIMIT", limitText);
        }
        bigGauge(c, cx, cy, R);
    }

    private void bigGauge(Canvas c, float cx, float cy, float R) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(brass(cx, cy, R));
        c.drawCircle(cx, cy, R, p);
        p.setShader(null);
        p.setColor(Color.parseColor("#3A2A12"));
        c.drawCircle(cx, cy, R * 0.93f, p);
        p.setShader(ivory(cx, cy, R * 0.9f));
        c.drawCircle(cx, cy, R * 0.9f, p);
        p.setShader(null);

        p.setTypeface(serif);
        p.setTextAlign(Paint.Align.CENTER);
        int ink = Color.parseColor("#2A1F12");
        float step = maxSpeed <= 120 ? 2 : 5, majorStep = maxSpeed <= 120 ? 10 : 20;
        for (float v = 0; v <= maxSpeed + 0.01f; v += step) {
            double a = rad(135 + 270 * v / maxSpeed);
            boolean mj = Math.abs(v / majorStep - Math.round(v / majorStep)) < 1e-4;
            float r1 = R * 0.86f, r2 = R * (mj ? 0.77f : 0.82f);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(ink);
            p.setStrokeWidth(mj ? R * 0.013f : R * 0.005f);
            c.drawLine(cx + (float) (r1 * Math.cos(a)), cy + (float) (r1 * Math.sin(a)), cx + (float) (r2 * Math.cos(a)), cy + (float) (r2 * Math.sin(a)), p);
            if (mj) {
                p.setStyle(Paint.Style.FILL);
                p.setTextSize(R * 0.11f);
                float lr = R * 0.65f;
                c.drawText(String.valueOf(Math.round(v)), cx + (float) (lr * Math.cos(a)), cy + (float) (lr * Math.sin(a)) + R * 0.04f, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.parseColor("#5B4A2E"));
        p.setTextSize(R * 0.046f);
        p.setLetterSpacing(0.2f);
        c.drawText("J.V. MOTOR WORKS", cx, cy - R * 0.33f, p);
        p.setTextSize(R * 0.052f);
        p.setColor(Color.parseColor("#3B2E1A"));
        c.drawText(unit, cx, cy + R * 0.3f, p);
        p.setLetterSpacing(0f);

        // odometer drums (trip, last digit = tenths)
        long tenths = Math.max(0, Math.round(odo * 10)) % 1000000;
        String digits = String.format(Locale.US, "%06d", tenths);
        float dw = R * 0.085f, dh = R * 0.12f, x0 = cx - 3 * dw - 2.5f * 2, y0 = cy + R * 0.38f;
        p.setColor(Color.parseColor("#1C140A"));
        rf.set(x0 - 8, y0 - 6, x0 + 6 * (dw + 2) + 6, y0 + dh + 6);
        c.drawRoundRect(rf, 6, 6, p);
        p.setTextSize(dh * 0.75f);
        for (int i = 0; i < 6; i++) {
            float x = x0 + i * (dw + 2);
            p.setColor(i == 5 ? Color.parseColor("#8E1B1B") : Color.parseColor("#F3EAD3"));
            c.drawRect(x, y0, x + dw, y0 + dh, p);
            p.setColor(i == 5 ? Color.parseColor("#F3EAD3") : Color.parseColor("#1C140A"));
            c.drawText(String.valueOf(digits.charAt(i)), x + dw / 2f, y0 + dh * 0.78f, p);
        }

        // needle
        if (!Float.isNaN(speed)) {
            double a = rad(135 + 270 * Math.max(0, Math.min(maxSpeed, speed)) / maxSpeed);
            float tip = R * 0.84f, mid = R * 0.5f;
            float ux = (float) Math.cos(a), uy = (float) Math.sin(a), px = -uy, py = ux;
            p.setColor(Color.parseColor("#1A1410"));
            c.drawCircle(cx - ux * R * 0.2f, cy - uy * R * 0.2f, R * 0.05f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(R * 0.025f);
            c.drawLine(cx, cy, cx - ux * R * 0.2f, cy - uy * R * 0.2f, p);
            p.setStyle(Paint.Style.FILL);
            path.reset();
            path.moveTo(cx + px * R * 0.028f, cy + py * R * 0.028f);
            path.lineTo(cx + ux * mid + px * R * 0.022f, cy + uy * mid + py * R * 0.022f);
            path.lineTo(cx + ux * tip, cy + uy * tip);
            path.lineTo(cx + ux * mid - px * R * 0.022f, cy + uy * mid - py * R * 0.022f);
            path.lineTo(cx - px * R * 0.028f, cy - py * R * 0.028f);
            path.close();
            c.drawPath(path, p);
        }
        p.setShader(brass(cx, cy, R * 0.09f));
        c.drawCircle(cx, cy, R * 0.09f, p);
        p.setShader(null);
        p.setColor(Color.parseColor("#2A1F12"));
        c.drawCircle(cx, cy, R * 0.03f, p);
        // glass reflection
        p.setColor(Color.argb(26, 255, 255, 255));
        rf.set(cx - R * 0.75f, cy - R * 0.62f, cx + R * 0.1f, cy - R * 0.22f);
        c.save();
        c.rotate(-25, rf.centerX(), rf.centerY());
        c.drawOval(rf, p);
        c.restore();
    }

    private void smallDial(Canvas c, float cx, float cy, float r, String[] labels, float frac, String title) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(brass(cx, cy, r));
        c.drawCircle(cx, cy, r, p);
        p.setShader(ivory(cx, cy, r * 0.9f));
        c.drawCircle(cx, cy, r * 0.9f, p);
        p.setShader(null);
        p.setTypeface(serif);
        p.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < labels.length; i++) {
            double a = rad(200 + 140 * i / (labels.length - 1f));
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3);
            p.setColor(Color.parseColor("#2A1F12"));
            c.drawLine(cx + (float) (r * 0.84f * Math.cos(a)), cy + (float) (r * 0.84f * Math.sin(a)),
                    cx + (float) (r * 0.7f * Math.cos(a)), cy + (float) (r * 0.7f * Math.sin(a)), p);
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(r * 0.2f);
            String l = labels[i];
            p.setColor(l.equals("E") || l.equals("H") ? Color.parseColor("#8E1B1B") : Color.parseColor("#2A1F12"));
            c.drawText(l, cx + (float) (r * 0.52f * Math.cos(a)), cy + (float) (r * 0.52f * Math.sin(a)) + r * 0.07f, p);
        }
        p.setColor(Color.parseColor("#5B4A2E"));
        p.setTextSize(r * 0.14f);
        p.setLetterSpacing(0.2f);
        c.drawText(title, cx, cy + r * 0.45f, p);
        p.setLetterSpacing(0f);
        if (frac >= 0) {
            double a = rad(200 + 140 * Math.max(0, Math.min(1, frac)));
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(r * 0.05f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Color.parseColor("#1A1410"));
            c.drawLine(cx, cy, cx + (float) (r * 0.78f * Math.cos(a)), cy + (float) (r * 0.78f * Math.sin(a)), p);
            p.setStrokeCap(Paint.Cap.BUTT);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.parseColor("#B8892E"));
        c.drawCircle(cx, cy, r * 0.1f, p);
    }

    private void clock(Canvas c, float cx, float cy, float r) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(brass(cx, cy, r));
        c.drawCircle(cx, cy, r, p);
        p.setShader(ivory(cx, cy, r * 0.9f));
        c.drawCircle(cx, cy, r * 0.9f, p);
        p.setShader(null);
        String[] rom = {"XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI"};
        p.setTypeface(serif);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Color.parseColor("#2A1F12"));
        p.setTextSize(r * 0.16f);
        for (int i = 0; i < 12; i++) {
            double a = rad(-90 + i * 30);
            c.drawText(rom[i], cx + (float) (r * 0.7f * Math.cos(a)), cy + (float) (r * 0.7f * Math.sin(a)) + r * 0.06f, p);
        }
        Calendar now = Calendar.getInstance();
        float hr = now.get(Calendar.HOUR) + now.get(Calendar.MINUTE) / 60f, mn = now.get(Calendar.MINUTE);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(Color.parseColor("#1A1410"));
        p.setStrokeWidth(r * 0.07f);
        double ah = rad(-90 + hr * 30), am = rad(-90 + mn * 6);
        c.drawLine(cx, cy, cx + (float) (r * 0.42f * Math.cos(ah)), cy + (float) (r * 0.42f * Math.sin(ah)), p);
        p.setStrokeWidth(r * 0.04f);
        c.drawLine(cx, cy, cx + (float) (r * 0.66f * Math.cos(am)), cy + (float) (r * 0.66f * Math.sin(am)), p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.parseColor("#B8892E"));
        c.drawCircle(cx, cy, r * 0.08f, p);
    }

    private void plaque(Canvas c, float cx, float cy, float width, String label, String value) {
        float hgt = 40 * dens;
        rf.set(cx - width / 2f, cy - hgt / 2f, cx + width / 2f, cy + hgt / 2f);
        p.setStyle(Paint.Style.FILL);
        p.setShader(brass(cx, cy, width / 2f));
        c.drawRoundRect(rf, 10, 10, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setColor(Color.parseColor("#5E4214"));
        c.drawRoundRect(rf, 10, 10, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.parseColor("#2A1F12"));
        p.setTypeface(serif);
        p.setTextSize(15 * dens);
        p.setTextAlign(Paint.Align.LEFT);
        c.drawText(label, rf.left + 12 * dens, cy + 5 * dens, p);
        p.setTextSize(19 * dens);
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText(value == null || value.isEmpty() ? "--" : value, rf.right - 12 * dens, cy + 7 * dens, p);
        p.setTextAlign(Paint.Align.CENTER);
    }
}
