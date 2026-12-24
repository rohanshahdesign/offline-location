package com.rohanshah.towerping;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** Draws the received trail, north up, with a scale bar. Needs no map data. */
final class TrailView extends View {
    private List<Point> pts = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    TrailView(Context c) { super(c); }
    void show(List<Point> p) { pts = p; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight();
        c.drawColor(0xFFEAF1ED);
        paint.setTextSize(14 * d); paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF33443C);
        if (pts.isEmpty()) { c.drawText("No location received yet", 16 * d, 28 * d, paint); return; }
        Point last = pts.get(pts.size() - 1);
        double kx = 1.113 * Math.cos(Math.toRadians(last.latDeg())), ky = 1.113; // metres per unit
        double x0 = 1e18, x1 = -1e18, y0 = 1e18, y1 = -1e18;
        for (Point p : pts) {
            double x = (p.lon - last.lon) * kx, y = (p.lat - last.lat) * ky;
            x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
        }
        double span = Math.max(200, Math.max(x1 - x0, y1 - y0)), scale = (Math.min(w, h) - 72 * d) / span;
        double cx = (x0 + x1) / 2, cy = (y0 + y1) / 2;
        Path path = new Path(); float px = 0, py = 0;
        for (int i = 0; i < pts.size(); i++) {
            Point p = pts.get(i);
            px = (float) (w / 2 + ((p.lon - last.lon) * kx - cx) * scale);
            py = (float) (h / 2 - ((p.lat - last.lat) * ky - cy) * scale);
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(4 * d); paint.setColor(0xFF0B6E4F); c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFD9480F); c.drawCircle(px, py, 9 * d, paint);
        double bar = Math.pow(10, Math.floor(Math.log10(span / 2)));
        float len = (float) (bar * scale), y = h - 14 * d;
        paint.setColor(0xFF33443C); c.drawRect(16 * d, y, 16 * d + len, y + 3 * d, paint);
        c.drawText(bar >= 1000 ? (int) (bar / 1000) + " km" : (int) bar + " m", 16 * d, y - 5 * d, paint);
        c.drawText("N ↑", w - 40 * d, 24 * d, paint);
    }
}
