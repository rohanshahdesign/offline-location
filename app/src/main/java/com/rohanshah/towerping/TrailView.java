package com.rohanshah.towerping;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;
import java.util.ArrayList;
import java.util.List;

/** Draws the received trail, north up, on a grid whose squares match the scale label. Needs no map data. */
public final class TrailView extends View {
    private List<Point> pts = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float d = getResources().getDisplayMetrics().density, sp = getResources().getDisplayMetrics().scaledDensity;

    public TrailView(Context c, AttributeSet a) {
        super(c, a);
        paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 24 * d); }
        });
        setClipToOutline(true);
    }
    void show(List<Point> p) { pts = p; invalidate(); }

    private int color(int id) { return getContext().getColor(id); }
    private void fill(int color) { paint.setStyle(Paint.Style.FILL); paint.setColor(color); }
    private void stroke(int color, float width) { paint.setStyle(Paint.Style.STROKE); paint.setColor(color); paint.setStrokeWidth(width * d); }

    /** 100, 200, 500, 1000… whichever gives about four squares across. */
    private static double niceStep(double span) {
        double raw = span / 4, base = Math.pow(10, Math.floor(Math.log10(raw))), m = raw / base;
        return base * (m < 1.5 ? 1 : m < 3.5 ? 2 : m < 7.5 ? 5 : 10);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        c.drawColor(color(R.color.field));
        if (pts.isEmpty()) return;
        Point last = pts.get(pts.size() - 1);
        double kx = 1.113 * Math.cos(Math.toRadians(last.latDeg())), ky = 1.113; // metres per unit
        double x0 = 1e18, x1 = -1e18, y0 = 1e18, y1 = -1e18;
        for (Point p : pts) {
            double x = (p.lon - last.lon) * kx, y = (p.lat - last.lat) * ky;
            x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
        }
        double scale = Math.min((w - 72 * d) / Math.max(200, x1 - x0), (h - 112 * d) / Math.max(200, y1 - y0));
        double cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, step = niceStep(w / scale);

        stroke(color(R.color.line), 1);
        float gap = (float) (step * scale);
        for (float x = w / 2 % gap; x < w; x += gap) c.drawLine(x, 0, x, h, paint);
        for (float y = h / 2 % gap; y < h; y += gap) c.drawLine(0, y, w, y, paint);

        path.reset(); float px = 0, py = 0, sx = 0, sy = 0;
        for (int i = 0; i < pts.size(); i++) {
            Point p = pts.get(i);
            px = (float) (w / 2 + ((p.lon - last.lon) * kx - cx) * scale);
            py = (float) (h / 2 - ((p.lat - last.lat) * ky - cy) * scale);
            if (i == 0) { path.moveTo(px, py); sx = px; sy = py; } else path.lineTo(px, py);
        }
        stroke(color(R.color.pine), 4); c.drawPath(path, paint);
        if (pts.size() > 1) { // hollow ring marks where the trail begins
            fill(color(R.color.field)); c.drawCircle(sx, sy, 6 * d, paint);
            stroke(color(R.color.pine), 3); c.drawCircle(sx, sy, 6 * d, paint);
        }
        int signal = color(R.color.signal);
        fill(signal & 0x00FFFFFF | 0x33000000); c.drawCircle(px, py, 20 * d, paint);
        fill(color(R.color.surface)); c.drawCircle(px, py, 11 * d, paint);
        fill(signal); c.drawCircle(px, py, 8 * d, paint);

        paint.setTextSize(13 * sp);
        String size = "Each square is " + (step >= 1000 ? (int) (step / 1000) + " km" : (int) step + " m");
        tag(c, size, 12 * d, h - 12 * d, false); tag(c, MainActivity.ago(last.time), w - 12 * d, h - 12 * d, true);
        tag(c, "N ↑", w - 12 * d, 12 * d + 13 * sp + 12 * d, true);
    }
    /** Text on a small plate so the trail never makes it unreadable. */
    private void tag(Canvas c, String s, float x, float bottom, boolean right) {
        float tw = paint.measureText(s), left = right ? x - tw - 20 * d : x, top = bottom - 13 * sp - 12 * d;
        fill(color(R.color.tab_on)); c.drawRoundRect(left, top, left + tw + 20 * d, bottom, 10 * d, 10 * d, paint);
        fill(color(R.color.ink)); c.drawText(s, left + 10 * d, bottom - 6 * d - 2 * sp, paint);
    }
}
