package com.jv.cx30console;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** Compass rose that turns so your driving direction is at the top. */
public class CompassView extends View {

    private float heading = Float.NaN;
    private boolean night;
    private int accent = Color.parseColor("#1F6FD1");
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public CompassView(Context c) {
        super(c);
    }

    public void setHeading(float h, boolean night, int accent) {
        heading = h;
        this.night = night;
        this.accent = accent;
        invalidate();
    }

    public static String word(float h) {
        String[] d = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return d[Math.round((((h % 360) + 360) % 360) / 45f) % 8];
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float r = Math.min(w, h) / 2f - 24;
        if (r < 40) return;
        float cx = w / 2f, cy = h / 2f;
        int ink = night ? Color.parseColor("#E8EBF0") : Color.parseColor("#14181F");
        int faint = night ? Color.parseColor("#5A6270") : Color.parseColor("#9AA3AE");
        p.setStyle(Paint.Style.FILL);
        p.setColor(night ? Color.parseColor("#181B21") : Color.WHITE);
        c.drawCircle(cx, cy, r, p);
        p.setColor(night ? Color.parseColor("#1F232A") : Color.parseColor("#F4F6F8"));
        c.drawCircle(cx, cy, r * 0.8f, p);
        float hd = Float.isNaN(heading) ? 0 : heading;
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextAlign(Paint.Align.CENTER);
        for (int d = 0; d < 360; d += 5) {
            double a = Math.toRadians(d - 90 - hd);
            boolean mj = d % 30 == 0;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(mj ? 4 : 2);
            p.setColor(mj ? ink : faint);
            float r1 = r * 0.97f, r2 = r * (mj ? 0.86f : 0.91f);
            c.drawLine(cx + (float) (r1 * Math.cos(a)), cy + (float) (r1 * Math.sin(a)), cx + (float) (r2 * Math.cos(a)), cy + (float) (r2 * Math.sin(a)), p);
        }
        String[] lbl = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45 - 90 - hd);
            boolean main = i % 2 == 0;
            p.setTextSize(r * (main ? 0.13f : 0.085f));
            p.setColor(i == 0 ? Color.parseColor("#C62828") : ink);
            float lr = r * 0.72f;
            c.drawText(lbl[i], cx + (float) (lr * Math.cos(a)), cy + (float) (lr * Math.sin(a)) + r * (main ? 0.045f : 0.03f), p);
        }
        // lubber line at the top
        path.reset();
        path.moveTo(cx, cy - r * 0.84f);
        path.lineTo(cx - r * 0.06f, cy - r * 1.0f);
        path.lineTo(cx + r * 0.06f, cy - r * 1.0f);
        path.close();
        p.setColor(accent);
        c.drawPath(path, p);
        // center readout
        p.setColor(ink);
        p.setTextSize(r * 0.24f);
        c.drawText(Float.isNaN(heading) ? "--" : word(heading), cx, cy + r * 0.02f, p);
        p.setTextSize(r * 0.11f);
        p.setColor(faint);
        c.drawText(Float.isNaN(heading) ? "waiting for GPS" : Math.round((hd % 360 + 360) % 360) + "°", cx, cy + r * 0.17f, p);
    }

    /** Small car picture tilted by an angle (side view for pitch, rear view for roll). */
    public static class TiltCar extends View {
        private final boolean side;
        private float deg = Float.NaN;
        private int color = Color.parseColor("#1F6FD1"), ink = Color.parseColor("#14181F");
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        public TiltCar(Context c, boolean side) {
            super(c);
            this.side = side;
        }

        public void set(float degrees, int color, int ink) {
            deg = degrees;
            this.color = color;
            this.ink = ink;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3);
            p.setColor(Color.parseColor("#9AA3AE"));
            c.drawLine(w * 0.05f, h * 0.85f, w * 0.95f, h * 0.85f, p);
            c.save();
            c.rotate(Float.isNaN(deg) ? 0 : (side ? -deg : deg), w / 2f, h * 0.65f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            path.reset();
            if (side) {
                path.moveTo(w * 0.12f, h * 0.72f);
                path.lineTo(w * 0.88f, h * 0.72f);
                path.lineTo(w * 0.88f, h * 0.55f);
                path.lineTo(w * 0.74f, h * 0.5f);
                path.lineTo(w * 0.62f, h * 0.32f);
                path.lineTo(w * 0.36f, h * 0.32f);
                path.lineTo(w * 0.22f, h * 0.5f);
                path.lineTo(w * 0.12f, h * 0.55f);
                path.close();
                c.drawPath(path, p);
                p.setColor(ink);
                c.drawCircle(w * 0.3f, h * 0.74f, h * 0.11f, p);
                c.drawCircle(w * 0.72f, h * 0.74f, h * 0.11f, p);
            } else {
                path.moveTo(w * 0.2f, h * 0.76f);
                path.lineTo(w * 0.2f, h * 0.5f);
                path.lineTo(w * 0.3f, h * 0.3f);
                path.lineTo(w * 0.7f, h * 0.3f);
                path.lineTo(w * 0.8f, h * 0.5f);
                path.lineTo(w * 0.8f, h * 0.76f);
                path.close();
                c.drawPath(path, p);
                p.setColor(Color.parseColor("#BFD6F5"));
                c.drawRoundRect(new RectF(w * 0.3f, h * 0.36f, w * 0.7f, h * 0.5f), 6, 6, p);
                p.setColor(ink);
                c.drawRoundRect(new RectF(w * 0.18f, h * 0.76f, w * 0.32f, h * 0.86f), 4, 4, p);
                c.drawRoundRect(new RectF(w * 0.68f, h * 0.76f, w * 0.82f, h * 0.86f), 4, 4, p);
            }
            c.restore();
        }
    }
}
