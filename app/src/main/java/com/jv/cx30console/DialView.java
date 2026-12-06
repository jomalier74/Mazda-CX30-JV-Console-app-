package com.jv.cx30console;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** Classic analog dial (top half of a circle) with ticks, numbers, a red zone and a needle. */
public class DialView extends View {

    private float max = 120, major = 20, minor = 5, redFrom = -1, labelDiv = 1;
    private float value = Float.NaN;
    private String unit = "MPH";
    private boolean night;
    private Typeface font = Typeface.DEFAULT_BOLD;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final Path path = new Path();

    public DialView(Context c) {
        super(c);
    }

    public void setScale(float max, float major, float minor, float redFrom, float labelDiv, String unit) {
        this.max = max;
        this.major = major;
        this.minor = minor;
        this.redFrom = redFrom;
        this.labelDiv = labelDiv;
        this.unit = unit;
        invalidate();
    }

    public void setFont(Typeface t) {
        if (t != null) font = t;
        invalidate();
    }

    public void setNight(boolean n) {
        night = n;
        invalidate();
    }

    /** NaN hides the needle. */
    public void setValue(float v) {
        if (v == value || (Float.isNaN(v) && Float.isNaN(value))) return;
        value = v;
        invalidate();
    }

    private static double rad(double deg) {
        return Math.toRadians(deg);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float r = Math.min(w / 2f - 10, h - 14);
        if (r <= 20) return;
        float cx = w / 2f, cy = r + 10;

        int face = night ? Color.parseColor("#1B1D22") : Color.parseColor("#F4EEDF");
        int ink = night ? Color.parseColor("#E9E2CF") : Color.parseColor("#1B1B1B");
        int rim = Color.parseColor("#9AA3AE");
        int red = Color.parseColor("#D9534F");

        // bezel and face
        p.setStyle(Paint.Style.FILL);
        p.setColor(night ? Color.parseColor("#3A3F46") : Color.parseColor("#C7CDD4"));
        oval.set(cx - r - 8, cy - r - 8, cx + r + 8, cy + r + 8);
        c.drawArc(oval, 180, 180, true, p);
        p.setColor(face);
        oval.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(oval, 180, 180, true, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setColor(rim);
        c.drawArc(oval, 180, 180, true, p);

        // red zone
        if (redFrom > 0) {
            float rr = r * 0.86f;
            p.setColor(red);
            p.setStrokeWidth(r * 0.06f);
            oval.set(cx - rr, cy - rr, cx + rr, cy + rr);
            float a0 = 180 + 180 * (redFrom / max);
            c.drawArc(oval, a0, 360 - a0, false, p);
        }

        // ticks and numbers
        p.setTypeface(font);
        p.setTextAlign(Paint.Align.CENTER);
        float fs = r * 0.13f;
        int steps = Math.round(max / minor);
        for (int i = 0; i <= steps; i++) {
            float v = i * minor;
            double a = rad(180 + 180 * (v / max));
            boolean isMajor = Math.abs(v / major - Math.round(v / major)) < 1e-4;
            boolean inRed = redFrom > 0 && v >= redFrom;
            float r1 = r * 0.93f, r2 = r * (isMajor ? 0.80f : 0.87f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(isMajor ? 4 : 2);
            p.setColor(inRed && isMajor ? red : ink);
            c.drawLine(cx + (float) (r1 * Math.cos(a)), cy + (float) (r1 * Math.sin(a)),
                    cx + (float) (r2 * Math.cos(a)), cy + (float) (r2 * Math.sin(a)), p);
            if (isMajor) {
                p.setStyle(Paint.Style.FILL);
                p.setTextSize(fs);
                float lx = cx + (float) (r * 0.64f * Math.cos(a)), ly = cy + (float) (r * 0.64f * Math.sin(a)) + fs * 0.35f;
                c.drawText(String.valueOf(Math.round(v / labelDiv)), lx, ly, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(night ? Color.parseColor("#9E967F") : Color.parseColor("#6B6252"));
        p.setTextSize(fs * 0.62f);
        p.setLetterSpacing(0.15f);
        c.drawText(unit, cx, cy - r * 0.3f, p);
        p.setLetterSpacing(0f);

        // needle
        if (!Float.isNaN(value)) {
            float v = Math.max(0, Math.min(max, value));
            double a = rad(180 + 180 * (v / max));
            float tx = cx + (float) (r * 0.9f * Math.cos(a)), ty = cy + (float) (r * 0.9f * Math.sin(a));
            float bw = r * 0.035f;
            path.reset();
            path.moveTo(cx + (float) (bw * Math.cos(a + Math.PI / 2)), cy + (float) (bw * Math.sin(a + Math.PI / 2)));
            path.lineTo(tx, ty);
            path.lineTo(cx + (float) (bw * Math.cos(a - Math.PI / 2)), cy + (float) (bw * Math.sin(a - Math.PI / 2)));
            path.lineTo(cx - (float) (r * 0.12f * Math.cos(a)), cy - (float) (r * 0.12f * Math.sin(a)));
            path.close();
            p.setColor(Color.parseColor("#C62828"));
            c.drawPath(path, p);
        }
        p.setColor(Color.parseColor("#3A3F46"));
        c.drawCircle(cx, cy, r * 0.08f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setColor(rim);
        c.drawCircle(cx, cy, r * 0.08f, p);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getMode(hSpec) == MeasureSpec.UNSPECIFIED ? w / 2 + 24 : MeasureSpec.getSize(hSpec);
        setMeasuredDimension(w, Math.min(h, w / 2 + 24));
    }
}
