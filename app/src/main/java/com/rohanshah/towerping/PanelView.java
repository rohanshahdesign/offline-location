package com.rohanshah.towerping;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;

/** The one dark panel on each screen: it holds the most important fact, over faint map contours. */
public final class PanelView extends LinearLayout {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path contours = new Path();

    public PanelView(Context c, AttributeSet a) {
        super(c, a);
        float d = getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(1.25f * d); line.setColor(0x1FFFFFFF);
        setBackgroundColor(c.getColor(R.color.panel));
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 24 * d); }
        });
        setClipToOutline(true);
    }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        float d = getResources().getDisplayMetrics().density;
        contours.reset();
        for (int ring = 1; ring <= 9; ring++) {
            for (int i = 0; i <= 90; i++) {
                double a = Math.toRadians(i * 4);
                double r = ring * 20 * d * (1 + 0.16 * Math.sin(2 * a + 0.5 + ring * 0.12) + 0.09 * Math.sin(3 * a + 1.7) + 0.04 * Math.sin(5 * a + ring * 0.3));
                float x = (float) (w * 0.9 + r * 1.25 * Math.cos(a)), y = (float) (h * 0.2 + r * Math.sin(a));
                if (i == 0) contours.moveTo(x, y); else contours.lineTo(x, y);
            }
            contours.close();
        }
    }
    @Override protected void onDraw(Canvas c) { super.onDraw(c); c.drawPath(contours, line); }
}
