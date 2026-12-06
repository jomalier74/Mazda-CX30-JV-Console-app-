package com.jv.cx30console;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/**
 * "Street view" style road drawn from the driver's seat: the lanes of the road you're on,
 * the lanes to use lit up, and a ramp bending off to the turn side as the turn gets close.
 */
public class RoadView extends View {

    private int lanes = 3;
    private boolean[] use = new boolean[3];
    private int dir;          // -1 left, 0 straight, 1 right
    private float dist = -1;  // meters to the turn, -1 unknown
    private boolean night;
    private boolean laneDataKnown;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public RoadView(Context c) {
        super(c);
    }

    public void setState(int laneCount, boolean[] useLanes, int turnDir, float distMeters, boolean isNight) {
        laneDataKnown = laneCount > 0;
        lanes = laneDataKnown ? Math.max(1, Math.min(6, laneCount)) : 3;
        if (useLanes != null && useLanes.length == lanes) {
            use = useLanes;
        } else {
            use = new boolean[lanes];
            if (turnDir < 0) use[0] = true;
            if (turnDir > 0) use[lanes - 1] = true;
        }
        dir = turnDir;
        dist = distMeters;
        night = isNight;
        invalidate();
    }

    private int c(String day, String nite) {
        return Color.parseColor(night ? nite : day);
    }

    @Override
    protected void onDraw(Canvas cv) {
        float W = getWidth(), H = getHeight();
        if (W <= 0 || H <= 0) return;
        float y0 = H * 0.36f, vx = W * 0.5f;
        int sky = c("#C9E3F4", "#0E1626"), hills = c("#A9CDA0", "#1A2620"), grass = c("#9CC587", "#142019");
        int road = c("#62676F", "#2B3039"), paint = c("#FFFFFF", "#C9D1DC"), lit = c("#2F7DE1", "#2F6FCC");
        int arrow = c("#FFFFFF", "#EAF2FF");

        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(sky);
        cv.drawRect(0, 0, W, y0, p);
        path.reset();
        path.moveTo(0, y0);
        path.quadTo(W * 0.18f, y0 - H * 0.07f, W * 0.36f, y0 - H * 0.01f);
        path.quadTo(W * 0.58f, y0 - H * 0.09f, W * 0.8f, y0 - H * 0.03f);
        path.quadTo(W * 0.92f, y0 - H * 0.06f, W, y0 - H * 0.02f);
        path.lineTo(W, y0);
        path.close();
        p.setColor(hills);
        cv.drawPath(path, p);
        p.setColor(grass);
        cv.drawRect(0, y0, W, H, p);

        float xL = -W * 0.04f, xR = W * 1.04f, topW = W * 0.09f;
        float[] bx = new float[lanes + 1], tx = new float[lanes + 1];
        for (int i = 0; i <= lanes; i++) {
            bx[i] = xL + i * (xR - xL) / lanes;
            tx[i] = vx - topW / 2 + i * topW / lanes;
        }

        // main road
        path.reset();
        path.moveTo(bx[0], H);
        path.lineTo(bx[lanes], H);
        path.lineTo(tx[lanes], y0);
        path.lineTo(tx[0], y0);
        path.close();
        p.setColor(road);
        cv.drawPath(path, p);

        boolean near = dir != 0 && dist >= 0 && dist <= 600;
        // lanes to use, lit up on the main road
        for (int i = 0; i < lanes; i++) {
            if (!use[i]) continue;
            path.reset();
            path.moveTo(bx[i], H);
            path.lineTo(bx[i + 1], H);
            path.lineTo(tx[i + 1], y0);
            path.lineTo(tx[i], y0);
            path.close();
            p.setColor(lit);
            p.setAlpha(near ? 110 : 255);
            cv.drawPath(path, p);
            p.setAlpha(255);
        }

        // ramp bending off to the turn side when the turn is close
        int first = -1, last = -1;
        for (int i = 0; i < lanes; i++) if (use[i]) {
            if (first < 0) first = i;
            last = i;
        }
        if (near && first >= 0) {
            float s = dir > 0 ? 1 : -1;
            float inner = dir > 0 ? bx[first] : bx[last + 1];
            float outer = dir > 0 ? bx[last + 1] : bx[first];
            float mx = W / 2f;
            // mirror helper: x' = mx + s*(x - mx) for right-turn geometry drawn from the right
            path.reset();
            path.moveTo(inner, H);
            path.quadTo(mx + s * (W * 0.1f), H * 0.52f, mx + s * (W * 0.45f), y0 + H * 0.03f);
            path.lineTo(mx + s * (W * 0.58f), y0 + H * 0.08f);
            path.quadTo(mx + s * (W * 0.32f), H * 0.62f, outer, H);
            path.close();
            p.setColor(lit);
            cv.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(W * 0.007f);
            p.setColor(paint);
            path.reset();
            path.moveTo(inner, H);
            path.quadTo(mx + s * (W * 0.1f), H * 0.52f, mx + s * (W * 0.45f), y0 + H * 0.03f);
            path.moveTo(outer, H);
            path.quadTo(mx + s * (W * 0.32f), H * 0.62f, mx + s * (W * 0.58f), y0 + H * 0.08f);
            cv.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }

        // lane lines
        p.setStyle(Paint.Style.STROKE);
        p.setColor(paint);
        p.setStrokeWidth(W * 0.007f);
        cv.drawLine(bx[0], H, tx[0], y0, p);
        cv.drawLine(bx[lanes], H, tx[lanes], y0, p);
        p.setStrokeWidth(W * 0.005f);
        p.setPathEffect(new DashPathEffect(new float[]{H * 0.05f, H * 0.05f}, 0));
        for (int i = 1; i < lanes; i++) cv.drawLine(bx[i], H, tx[i], y0, p);
        p.setPathEffect(null);

        // white arrows on the lanes to use
        if (dir != 0 || first >= 0) {
            for (int i = 0; i < lanes; i++) {
                if (!use[i]) continue;
                float sx = (bx[i] + bx[i + 1]) / 2f, sy = H * 0.94f;
                float bend = near ? (dir > 0 ? 1 : -1) * W * 0.13f : 0;
                float ex = sx * 0.75f + vx * 0.25f + bend, ey = H * 0.66f;
                drawArrow(cv, sx, sy, ex, ey, W, arrow);
            }
        }

        if (!laneDataKnown) {
            String msg = "Lane count not known here";
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(Math.max(H * 0.032f, 11f));
            p.setTextAlign(Paint.Align.CENTER);
            float tw = p.measureText(msg), pad = p.getTextSize() * 0.6f;
            float ty = p.getTextSize() * 1.6f;   // top of the view, above the road
            p.setColor(c("#E6FFFFFF", "#E6101418"));
            cv.drawRoundRect(W / 2f - tw / 2f - pad, ty - p.getTextSize() - pad * 0.5f,
                    W / 2f + tw / 2f + pad, ty + pad * 0.7f, pad, pad, p);
            p.setColor(c("#5B6573", "#AAB3C0"));
            cv.drawText(msg, W / 2f, ty, p);
        }
    }

    private void drawArrow(Canvas cv, float sx, float sy, float ex, float ey, float W, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(W * 0.026f);
        p.setColor(color);
        cv.drawLine(sx, sy, ex, ey, p);
        float dx = ex - sx, dy = ey - sy, len = (float) Math.hypot(dx, dy);
        if (len < 1) return;
        float ux = dx / len, uy = dy / len, px = -uy, py = ux, s = W * 0.03f;
        path.reset();
        path.moveTo(ex + ux * s * 1.6f, ey + uy * s * 1.6f);
        path.lineTo(ex + px * s, ey + py * s);
        path.lineTo(ex - px * s, ey - py * s);
        path.close();
        p.setStyle(Paint.Style.FILL);
        cv.drawPath(path, p);
    }
}
