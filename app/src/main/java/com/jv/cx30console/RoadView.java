package com.jv.cx30console;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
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
        float y0 = H * 0.42f, vx = W * 0.5f;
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

        boolean near = dir != 0 && dist >= 0 && dist <= 800;
        // lanes to use, softly lit
        for (int i = 0; i < lanes; i++) {
            if (!use[i]) continue;
            path.reset();
            path.moveTo(bx[i], H);
            path.lineTo(bx[i + 1], H);
            path.lineTo(tx[i + 1], y0);
            path.lineTo(tx[i], y0);
            path.close();
            p.setColor(lit);
            p.setAlpha(60);
            cv.drawPath(path, p);
            p.setAlpha(255);
        }

        // which lane the guide arrow runs in
        int first = -1, last = -1;
        for (int i = 0; i < lanes; i++) if (use[i]) {
            if (first < 0) first = i;
            last = i;
        }
        int lane = dir < 0 ? (first >= 0 ? first : 0)
                : dir > 0 ? (last >= 0 ? last : lanes - 1)
                : (first >= 0 ? (first + last) / 2 : lanes / 2);
        float bc = (bx[lane] + bx[lane + 1]) / 2f, tc = (tx[lane] + tx[lane + 1]) / 2f;
        float wB = bx[1] - bx[0], wT = topW / lanes;

        // where the cross street is: far away near the horizon, close = low on the screen
        float s = dir > 0 ? 1 : -1;
        float f = near ? 0.10f + 0.62f * (1f - Math.min(1f, dist / 800f)) : 0f;
        float yT = y0 + (H - y0) * f;

        // lane lines (drawn before the cross street so the street sits on top)
        p.setStyle(Paint.Style.STROKE);
        p.setColor(paint);
        p.setStrokeWidth(W * 0.007f);
        cv.drawLine(bx[0], H, tx[0], y0, p);
        cv.drawLine(bx[lanes], H, tx[lanes], y0, p);
        p.setStrokeWidth(W * 0.005f);
        p.setPathEffect(new DashPathEffect(new float[]{H * 0.05f, H * 0.05f}, 0));
        for (int i = 1; i < lanes; i++) cv.drawLine(bx[i], H, tx[i], y0, p);
        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);

        path.reset();
        if (near) {
            float hb = Math.max(lw(yT, wT, wB, y0, H) * 0.9f, H * 0.02f);
            float edgeTop = xAt(dir > 0 ? bx[lanes] : bx[0], dir > 0 ? tx[lanes] : tx[0], yT - hb, y0, H);
            float edgeBot = xAt(dir > 0 ? bx[lanes] : bx[0], dir > 0 ? tx[lanes] : tx[0], yT + hb, y0, H);
            float side = dir > 0 ? W * 1.05f : -W * 0.05f;
            path.moveTo(edgeBot, yT + hb);
            path.lineTo(side, yT + hb * 1.7f);
            path.lineTo(side, yT - hb * 0.8f);
            path.lineTo(edgeTop, yT - hb);
            path.close();
            p.setColor(road);
            cv.drawPath(path, p);
            // guide: up the lane, then curve onto the cross street
            float yBend = Math.min(H, yT + hb * 2.2f);
            path.reset();
            path.moveTo(bc, H);
            path.lineTo(xAt(bc, tc, yBend, y0, H), yBend);
            path.quadTo(xAt(bc, tc, yT, y0, H), yT, side, yT + hb * 0.45f);
        } else {
            path.moveTo(bc, H);
            path.lineTo(xAt(bc, tc, y0 + (H - y0) * 0.06f, y0, H), y0 + (H - y0) * 0.06f);
        }
        drawGuide(cv, wT, wB, y0, H, lit, arrow, near && dist <= 100);

        if (!laneDataKnown) {
            String msg = "Lane count not known here";
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(Math.max(H * 0.03f, 11f));
            p.setTextAlign(Paint.Align.RIGHT);
            float tw = p.measureText(msg), pad = p.getTextSize() * 0.6f;
            float tyy = H - pad * 1.6f, rx = W - pad * 1.5f;
            p.setColor(c("#E6FFFFFF", "#E6101418"));
            cv.drawRoundRect(rx - tw - pad, tyy - p.getTextSize() - pad * 0.5f, rx + pad, tyy + pad * 0.7f, pad, pad, p);
            p.setColor(c("#5B6573", "#AAB3C0"));
            cv.drawText(msg, rx, tyy, p);
        }

        // keep the arrows moving while this view is on screen
        if (isShown()) postInvalidateOnAnimation();
    }

    private final PathMeasure pm = new PathMeasure();
    private final float[] pos = new float[2], tan = new float[2];
    private float[] vAt = new float[0];
    private long lastFrame;
    private float phase;

    private static float xAt(float xb, float xt, float y, float y0, float H) {
        float t = (H - y) / (H - y0);
        return xb + (xt - xb) * t;
    }

    private static float lw(float y, float wT, float wB, float y0, float H) {
        float t = Math.max(0f, Math.min(1f, (y - y0) / (H - y0)));
        return wT + (wB - wT) * t;
    }

    /** Blue route ribbon along `path` with white chevrons flowing forward in real time. */
    private void drawGuide(Canvas cv, float wT, float wB, float y0, float H, int ribbon, int chevron, boolean urgent) {
        pm.setPath(path, false);
        float len = pm.getLength();
        if (len < 2) return;
        int n = Math.max(2, (int) (len / 4f));
        if (vAt.length < n + 1) vAt = new float[n + 1];
        float step = len / n, v = 0, px = 0, py = 0;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(ribbon);
        p.setAlpha(210);
        for (int i = 0; i <= n; i++) {
            pm.getPosTan(i * step, pos, null);
            float w = Math.max(lw(pos[1], wT, wB, y0, H), 4f);
            if (i > 0) {
                p.setStrokeWidth(w * 0.55f);
                cv.drawLine(px, py, pos[0], pos[1], p);
                v += step / w;          // distance measured in lane widths (perspective)
            }
            vAt[i] = v;
            px = pos[0];
            py = pos[1];
        }
        p.setAlpha(255);

        long now = android.os.SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float gap = 1.6f;
        phase = (phase + dt * (urgent ? 2.4f : 1.3f)) % gap;

        p.setStyle(Paint.Style.FILL);
        p.setColor(chevron);
        int i = 0;
        for (float target = phase; target < v; target += gap) {
            while (i < n && vAt[i + 1] < target) i++;
            float d = i * step;
            pm.getPosTan(d, pos, tan);
            float w = Math.max(lw(pos[1], wT, wB, y0, H), 4f);
            float sz = w * 0.22f;
            // fade in at the bottom and out at the far end
            float fade = Math.min(1f, Math.min(target / 0.5f, (v - target) / 0.6f));
            p.setAlpha((int) (255 * Math.max(0f, fade)));
            float ux = tan[0], uy = tan[1], nx = -uy, ny = ux;
            path2.reset();
            path2.moveTo(pos[0] + ux * sz, pos[1] + uy * sz);
            path2.lineTo(pos[0] - ux * sz * 0.4f + nx * sz, pos[1] - uy * sz * 0.4f + ny * sz);
            path2.lineTo(pos[0] - ux * sz * 0.1f, pos[1] - uy * sz * 0.1f);
            path2.lineTo(pos[0] - ux * sz * 0.4f - nx * sz, pos[1] - uy * sz * 0.4f - ny * sz);
            path2.close();
            cv.drawPath(path2, p);
        }
        p.setAlpha(255);
    }

    private final Path path2 = new Path();

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        lastFrame = 0;
        postInvalidateOnAnimation();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        lastFrame = 0;
        if (isShown()) postInvalidateOnAnimation();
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
