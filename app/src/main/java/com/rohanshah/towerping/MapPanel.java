package com.rohanshah.towerping;

import android.content.Context;
import android.graphics.*;
import android.location.Location;
import android.util.AttributeSet;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import org.mapsforge.core.model.*;
import org.mapsforge.core.util.*;
import org.mapsforge.map.android.graphics.AndroidGraphicFactory;
import org.mapsforge.map.android.util.AndroidUtil;
import org.mapsforge.map.android.view.MapView;
import org.mapsforge.map.layer.Layer;
import org.mapsforge.map.layer.cache.TileCache;
import org.mapsforge.map.layer.renderer.TileRendererLayer;
import org.mapsforge.map.reader.MapFile;
import org.mapsforge.map.rendertheme.internal.MapsforgeThemes;

/** The received trail over an offline map file. */
public final class MapPanel extends FrameLayout {
    private final float d = getResources().getDisplayMetrics().density;
    private final TextView age, centre, mine;
    private MapView map; private String shownId; private List<com.rohanshah.towerping.Point> pts = new ArrayList<>();
    private boolean moved, both; private Location me;

    public MapPanel(Context c, AttributeSet a) {
        super(c, a);
        setBackgroundColor(c.getColor(R.color.field));
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 24 * d); }
        });
        setClipToOutline(true);
        age = tag(Gravity.BOTTOM | Gravity.END, 13); age.setTranslationY(-26 * d);
        centre = chip(Gravity.END); centre.setText("Back to them"); mine = chip(Gravity.START);
        centre.setOnClickListener(v -> { moved = both = false; fit(); centre.setVisibility(GONE); });
        TextView credit = tag(Gravity.BOTTOM | Gravity.END, 11); credit.setText("© OpenStreetMap contributors, OpenAndroMaps");
        credit.setPadding((int) (6 * d), (int) (2 * d), (int) (6 * d), (int) (2 * d));
        ((LayoutParams) credit.getLayoutParams()).setMargins(0, 0, (int) (12 * d), (int) (8 * d));
    }
    private TextView chip(int side) {
        TextView t = tag(Gravity.TOP | side, 15); int p = (int) (16 * d);
        t.setMinHeight((int) (48 * d)); t.setGravity(Gravity.CENTER); t.setPadding(p, 0, p, 0); t.setVisibility(GONE); return t;
    }
    /** The button about the follower's own position, or none. */
    void offer(String label, OnClickListener l) {
        mine.setVisibility(label == null ? GONE : VISIBLE); mine.setOnClickListener(l);
        if (label != null && !label.contentEquals(mine.getText())) mine.setText(label);
    }
    private TextView tag(int gravity, int sp) {
        TextView t = new TextView(getContext()); t.setTextSize(sp); t.setTextColor(getContext().getColor(R.color.ink)); t.setBackgroundResource(R.drawable.map_tag);
        t.setPadding((int) (10 * d), (int) (6 * d), (int) (10 * d), (int) (6 * d));
        LayoutParams p = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, gravity); int m = (int) (12 * d); p.setMargins(m, m, m, m);
        addView(t, p); return t;
    }

    /** Shows the trail on this map. Returns false if the file can't be opened. */
    boolean show(String id, List<com.rohanshah.towerping.Point> p, String ageText, Location at) {
        if (!ageText.contentEquals(age.getText())) age.setText(ageText);
        if (!id.equals(shownId)) { close(); try { open(id); } catch (RuntimeException e) { close(); return false; } }
        boolean changed = p.size() != pts.size() || p.get(p.size() - 1).time != pts.get(pts.size() - 1).time;
        pts = p;
        if (me == null ? at != null : at == null || me.distanceTo(at) > 5) { me = at; map.getLayerManager().redrawLayers(); }
        if (changed) { if (!moved) fit(); map.getLayerManager().redrawLayers(); }
        return true;
    }
    private void open(String id) {
        AndroidGraphicFactory.createInstance(getContext().getApplicationContext());
        MapFile file = new MapFile(Maps.file(getContext(), id));
        map = new MapView(getContext()); map.setBuiltInZoomControls(false); map.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ((org.mapsforge.map.scalebar.DefaultMapScaleBar) map.getMapScaleBar()).setScaleBarMode(org.mapsforge.map.scalebar.DefaultMapScaleBar.ScaleBarMode.SINGLE);
        map.setZoomLevelMin((byte) 5); map.setZoomLevelMax((byte) 18);
        addView(map, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        // Tiles go in the private cache, since they show where the trail went.
        TileCache cache = AndroidUtil.createTileCache(getContext(), new File(getContext().getCacheDir(), "tiles"), id, map.getModel().displayModel.getTileSize(), 1f,
            map.getModel().frameBufferModel.getOverdrawFactor(), false);
        TileRendererLayer tiles = AndroidUtil.createTileRendererLayer(cache, map.getModel().mapViewPosition, file, MapsforgeThemes.BIKER);
        map.addLayer(tiles); map.addLayer(new Trail());
        shownId = id; pts = new ArrayList<>(); moved = both = false; centre.setVisibility(GONE);
    }
    void close() {
        if (map != null) { removeView(map); map.destroyAll(); map = null; }
        shownId = null; pts = new ArrayList<>();
    }
    @Override protected void onDetachedFromWindow() { close(); super.onDetachedFromWindow(); }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); if (!moved) post(this::fit); }

    /** Zooms out until the follower's own dot and the trail are both in view. */
    void showBoth() { if (me == null || map == null) return; both = true; moved = false; fit(); moved = true; centre.setVisibility(VISIBLE); }

    /** Whole trail in view, but never closer than a few streets. */
    private void fit() {
        if (map == null || pts.isEmpty() || getWidth() == 0) return;
        List<LatLong> all = new ArrayList<>(); for (com.rohanshah.towerping.Point p : pts) all.add(new LatLong(p.latDeg(), p.lonDeg()));
        if (both && me != null) all.add(new LatLong(me.getLatitude(), me.getLongitude()));
        BoundingBox b = new BoundingBox(all); int side = (int) (72 * d);
        byte z = LatLongUtils.zoomForBounds(new Dimension(Math.max(1, getWidth() - side), Math.max(1, getHeight() - side)), b, map.getModel().displayModel.getTileSize());
        // Too long to fit in one useful view: show the area around the last position instead.
        boolean fits = z >= (both ? 5 : 8);
        map.getModel().mapViewPosition.setMapPosition(new MapPosition(fits ? b.getCenterPoint() : all.get(pts.size() - 1), fits ? (byte) Math.min(15, z) : 12));
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        // Dragging the map must not scroll the page behind it.
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !moved && map != null && e.getEventTime() - e.getDownTime() > 80) { moved = true; centre.setVisibility(VISIBLE); }
        return super.dispatchTouchEvent(e);
    }

    private final class Trail extends Layer {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private void fill(int color) { paint.setStyle(Paint.Style.FILL); paint.setColor(color); }
        private void stroke(int color, float w) { paint.setStyle(Paint.Style.STROKE); paint.setColor(color); paint.setStrokeWidth(w * d); }

        @Override public void draw(BoundingBox box, byte zoom, org.mapsforge.core.graphics.Canvas canvas, org.mapsforge.core.model.Point origin, Rotation r) {
            List<com.rohanshah.towerping.Point> all = pts; if (all.isEmpty()) return;
            Canvas c = AndroidGraphicFactory.getCanvas(canvas);
            long size = MercatorProjection.getMapSize(zoom, displayModel.getTileSize());
            paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
            Path path = new Path(); float x = 0, y = 0, sx = 0, sy = 0; boolean first = true;
            for (com.rohanshah.towerping.Point p : all) {
                x = (float) (MercatorProjection.longitudeToPixelX(p.lonDeg(), size) - origin.x); y = (float) (MercatorProjection.latitudeToPixelY(p.latDeg(), size) - origin.y);
                if (first) { path.moveTo(x, y); sx = x; sy = y; first = false; } else path.lineTo(x, y);
            }
            // The map is light in both themes, so these colours are fixed.
            stroke(0xFFFFFFFF, 8); c.drawPath(path, paint); stroke(0xFF0B6E4F, 4.5f); c.drawPath(path, paint);
            if (all.size() > 1) { fill(0xFFFFFFFF); c.drawCircle(sx, sy, 6 * d, paint); stroke(0xFF0B6E4F, 3); c.drawCircle(sx, sy, 6 * d, paint); }
            Location own = me;
            if (own != null) { // blue is only ever the follower
                float ox = (float) (MercatorProjection.longitudeToPixelX(own.getLongitude(), size) - origin.x), oy = (float) (MercatorProjection.latitudeToPixelY(own.getLatitude(), size) - origin.y);
                float r1 = (float) (own.getAccuracy() / MercatorProjection.calculateGroundResolution(own.getLatitude(), size));
                if (r1 > 12 * d) { fill(0x261A66D9); c.drawCircle(ox, oy, r1, paint); }
                fill(0xFFFFFFFF); c.drawCircle(ox, oy, 10 * d, paint); fill(0xFF1A66D9); c.drawCircle(ox, oy, 7 * d, paint);
                paint.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity); paint.setTextAlign(Paint.Align.CENTER);
                paint.setTypeface(Typeface.DEFAULT_BOLD); stroke(0xFFFFFFFF, 4); c.drawText("You", ox, oy - 15 * d, paint); fill(0xFF1A66D9); c.drawText("You", ox, oy - 15 * d, paint);
            }
            fill(0x40C2410C); c.drawCircle(x, y, 20 * d, paint); fill(0xFFFFFFFF); c.drawCircle(x, y, 11 * d, paint); fill(0xFFC2410C); c.drawCircle(x, y, 8 * d, paint);
        }
    }
}
