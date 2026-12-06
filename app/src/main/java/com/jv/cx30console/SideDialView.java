package com.jv.cx30console;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * Classic half dial that hugs one side of the screen, its round side facing the middle.
 * pivotLeft = true: pivot on the left edge (speedometer); false: pivot on the right edge (tachometer).
 */
public class SideDialView extends View {

    private final boolean pivotLeft;
    private float max = 120, major = 20, minor = 5, redFrom = -1, labelDiv = 1;
    private float value = Float.NaN;
    private String big = "--", small = "";
    private boolean night;
    private Typeface font = Typeface.DEFAULT_BOLD;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final Path path = new Path();

    public SideDialView(Context c, boolean pivotLeft) {
        super(c);
        this.pivotLeft = pivotLeft;
    }

    public void setScale(float max, float major, float minor, float redFrom, float labelDiv) {
        this.max = max;
        this.major = major;
        this.minor = minor;
        this.redFrom = redFrom;
        this.labelDiv = labelDiv;
        invalidate();
    }

    public void setNight(boolean n) {
        night = n;
        invalidate();
    }

    public void setFont(Typeface t) {
        if (t != null) font = t;
    }

    public void setValue(float v, String bigText, String smallText) {
        value = v;
        big = bigText;
        small = smallText;
        invalidate();
    }

    /** Angle in degrees for a value, sweeping 160° from bottom to top on the round side. */
    private double angle(float v) {
        float t = Math.max(0, Math.min(1, v / max));
        return pivotLeft ? 80 - 160 * t : 100 + 160 * t;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float r = Math.min(w - 10, h / 2f - 10);
        if (r < 40) return;
        float cx = pivotLeft ? 0 : w, cy = h / 2f;
        int face = night ? Color.parseColor("#1B1D22") : Color.parseColor("#F4EEDF");
        int ink = night ? Color.parseColor("#E9E2CF") : Color.parseColor("#1B1B1B");
        int rim = Color.parseColor("#9AA3AE");
        int red = Color.parseColor("#D9534F");

        p.setStyle(Paint.Style.FILL);
        p.setColor(night ? Color.parseColor("#3A3F46") : Color.parseColor("#C7CDD4"));
        oval.set(cx - r - 8, cy - r - 8, cx + r + 8, cy + r + 8);
        c.drawArc(oval, pivotLeft ? -90 : 90, 180, true, p);
        p.setColor(face);
        oval.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(oval, pivotLeft ? -90 : 90, 180, true, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setColor(rim);
        c.drawArc(oval, pivotLeft ? -90 : 90, 180, false, p);

        if (redFrom > 0) {
            float rr = r * 0.87f;
            p.setColor(red);
            p.setStrokeWidth(r * 0.05f);
            oval.set(cx - rr, cy - rr, cx + rr, cy + rr);
            double a0 = angle(redFrom), a1 = angle(max);
            float start = (float) Math.min(a0, a1), sweep = (float) Math.abs(a1 - a0);
            c.drawArc(oval, start, sweep, false, p);
        }

        p.setTypeface(font);
        p.setTextAlign(Paint.Align.CENTER);
        float fs = r * 0.11f;
        int steps = Math.round(max / minor);
        for (int i = 0; i <= steps; i++) {
            float v = i * minor;
            double a = Math.toRadians(angle(v));
            boolean isMajor = Math.abs(v / major - Math.round(v / major)) < 1e-4;
            boolean inRed = redFrom > 0 && v >= redFrom;
            float r1 = r * 0.93f, r2 = r * (isMajor ? 0.82f : 0.88f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(isMajor ? 4 : 2);
            p.setColor(inRed && isMajor ? red : ink);
            c.drawLine(cx + (float) (r1 * Math.cos(a)), cy + (float) (r1 * Math.sin(a)),
                    cx + (float) (r2 * Math.cos(a)), cy + (float) (r2 * Math.sin(a)), p);
            if (isMajor) {
                p.setStyle(Paint.Style.FILL);
                p.setTextSize(fs);
                c.drawText(String.valueOf(Math.round(v / labelDiv)),
                        cx + (float) (r * 0.70f * Math.cos(a)), cy + (float) (r * 0.70f * Math.sin(a)) + fs * 0.35f, p);
            }
        }

        // big readout near the flat edge
        p.setStyle(Paint.Style.FILL);
        p.setColor(ink);
        p.setTextSize(r * 0.26f);
        float tx = pivotLeft ? r * 0.34f : w - r * 0.34f;
        c.drawText(big, tx, cy - r * 0.32f, p);
        p.setTextSize(r * 0.075f);
        p.setColor(night ? Color.parseColor("#9E967F") : Color.parseColor("#6B6252"));
        c.drawText(small, tx, cy - r * 0.22f, p);

        if (!Float.isNaN(value)) {
            double a = Math.toRadians(angle(value));
            float tipx = cx + (float) (r * 0.9f * Math.cos(a)), tipy = cy + (float) (r * 0.9f * Math.sin(a));
            float bw = r * 0.03f;
            path.reset();
            path.moveTo(cx + (float) (bw * Math.cos(a + Math.PI / 2)), cy + (float) (bw * Math.sin(a + Math.PI / 2)));
            path.lineTo(tipx, tipy);
            path.lineTo(cx + (float) (bw * Math.cos(a - Math.PI / 2)), cy + (float) (bw * Math.sin(a - Math.PI / 2)));
            path.close();
            p.setColor(Color.parseColor("#C62828"));
            c.drawPath(path, p);
        }
        p.setColor(Color.parseColor("#3A3F46"));
        c.drawCircle(cx, cy, r * 0.09f, p);
    }
}
