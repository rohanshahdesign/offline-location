package com.rohanshah.towerping;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private Store store;
    private LinearLayout root;
    private boolean follow;
    private TextView status;
    private TrailView trail;
    private Button toggle;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() { update(); handler.postDelayed(this, 3000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = Store.get(this);
        follow = store.prefs.getBoolean("followTab", false);
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20); root.setPadding(pad, pad, pad, pad);
        scroll.addView(root); setContentView(scroll);
        build();
    }
    @Override protected void onResume() { super.onResume(); handler.post(refresh); }
    @Override protected void onPause() { handler.removeCallbacks(refresh); super.onPause(); }

    private void build() {
        root.removeAllViews(); trail = null; toggle = null;
        LinearLayout tabs = new LinearLayout(this);
        tabs.addView(tab("Share my location", false), new LinearLayout.LayoutParams(0, -2, 1));
        tabs.addView(tab("Follow someone", true), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(tabs);
        if (follow) buildFollow(); else buildShare();
        update();
    }
    private Button tab(String s, boolean f) {
        Button b = button(s, v -> { follow = f; store.prefs.edit().putBoolean("followTab", f).apply(); build(); });
        b.setEnabled(follow != f); return b;
    }

    private void buildShare() {
        if (store.text("shareCode").isEmpty()) store.prefs.edit().putString("shareCode", newCode()).apply();
        text("Pairing code. Type this on the other phone, and don't text it:", 15);
        TextView code = text(store.text("shareCode"), 26); code.setTextIsSelectable(true);
        EditText phone = field("Their phone number, e.g. +9198…", store.text("sharePhone"), InputType.TYPE_CLASS_PHONE);
        EditText every = field("Minutes between texts", "" + store.prefs.getInt("interval", 10), InputType.TYPE_CLASS_NUMBER);
        EditText cap = field("Most texts per day", "" + store.prefs.getInt("cap", 90), InputType.TYPE_CLASS_NUMBER);
        toggle = button("", v -> {
            if (ShareService.running) { stopService(new Intent(this, ShareService.class)); handler.postDelayed(this::update, 300); return; }
            String number = phone.getText().toString().replaceAll("[^0-9+]", "");
            if (number.length() < 8) { phone.setError("Enter a full phone number"); return; }
            int mins = Math.max(2, number(every, 10)), max = Math.max(1, number(cap, 90));
            store.prefs.edit().putString("sharePhone", number).putInt("interval", mins).putInt("cap", max).apply();
            if (!allowed(Manifest.permission.SEND_SMS, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) return;
            new AlertDialog.Builder(this).setTitle("Share with " + number + "?")
                .setMessage("Your location will be texted about every " + mins + " min from your SIM, up to " + max + " texts a day. Your operator may charge for them.")
                .setPositiveButton("Start", (d, w) -> {
                    store.prefs.edit().putLong("lastOk", 0).putString("shareStatus", "Waiting for GPS").apply();
                    startForegroundService(new Intent(this, ShareService.class)); handler.postDelayed(this::update, 500);
                }).setNegativeButton("Cancel", null).show();
        });
        root.addView(toggle);
        status = text("", 16);
        text("Prototype. Don't rely on it for safety: it needs a cell tower, and texts can be late or lost.", 13);
    }

    private void buildFollow() {
        EditText code = field("Pairing code from their phone", store.text("followCode"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        root.addView(button("Save and follow", v -> {
            String c = Codec.normalizeCode(code.getText().toString());
            if (c.length() != 12) { code.setError("The code has 12 characters"); return; }
            if (!c.equals(store.text("followCode"))) {
                store.deleteThrough("trail", Long.MAX_VALUE);
                store.prefs.edit().putString("followCode", c).remove("followTime").apply();
            }
            if (allowed(Manifest.permission.RECEIVE_SMS)) Toast.makeText(this, "Ready. Waiting for their texts.", Toast.LENGTH_SHORT).show();
            update();
        }));
        status = text("", 18);
        trail = new TrailView(this);
        root.addView(trail, new LinearLayout.LayoutParams(-1, dp(320)));
        root.addView(button("Open in maps app", v -> {
            List<Point> p = store.all("trail"); if (p.isEmpty()) return;
            Point q = p.get(p.size() - 1);
            String at = String.format(Locale.ROOT, "%.5f,%.5f", q.latDeg(), q.lonDeg());
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + at + "?q=" + at))); }
            catch (android.content.ActivityNotFoundException e) { Toast.makeText(this, "No maps app installed", Toast.LENGTH_SHORT).show(); }
        }));
    }

    private void update() {
        if (status == null) return;
        if (!follow) {
            toggle.setText(ShareService.running ? "Stop sharing" : "Start sharing");
            status.setText((ShareService.running ? store.text("shareStatus") : "Not sharing") + "\nTexts today: " + store.sentToday()
                + "\nLast sent: " + ago(store.prefs.getLong("lastOk", 0) / 1000) + "\nPoints waiting: " + store.all("outbox").size());
        } else {
            List<Point> p = store.all("trail"); trail.show(p);
            if (p.isEmpty()) { status.setText("Nothing received yet"); return; }
            Point q = p.get(p.size() - 1);
            status.setText(String.format(Locale.ROOT, "Last seen %s\n%.5f, %.5f\nTheir battery: %d%%", ago(q.time), q.latDeg(), q.lonDeg(), store.prefs.getInt("followBattery", 0)));
        }
    }

    static String ago(long t) {
        if (t == 0) return "never";
        long m = Math.max(0, System.currentTimeMillis() / 1000 - t) / 60;
        return m < 1 ? "just now" : m < 60 ? m + " min ago" : m / 60 + " h " + m % 60 + " min ago";
    }
    private static String newCode() {
        String set = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; SecureRandom r = new SecureRandom(); StringBuilder s = new StringBuilder();
        for (int i = 0; i < 12; i++) { if (i > 0 && i % 4 == 0) s.append('-'); s.append(set.charAt(r.nextInt(set.length()))); }
        return s.toString();
    }
    private boolean allowed(String... need) {
        List<String> ask = new ArrayList<>();
        for (String p : need) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) ask.add(p);
        if (ask.isEmpty()) return true;
        if (Build.VERSION.SDK_INT >= 33 && !follow) ask.add("android.permission.POST_NOTIFICATIONS");
        requestPermissions(ask.toArray(new String[0]), 1); return false;
    }
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        boolean ok = g.length > 0;
        for (int i = 0; i < g.length; i++) if (g[i] != PackageManager.PERMISSION_GRANTED && !p[i].endsWith("POST_NOTIFICATIONS")) ok = false;
        Toast.makeText(this, ok ? "Allowed. Tap the button again." : "Blocked. In Android Settings > Apps > TowerPing, use the menu to allow restricted settings, then permissions.", Toast.LENGTH_LONG).show();
    }
    private static int number(EditText e, int fallback) { try { return Integer.parseInt(e.getText().toString().trim()); } catch (NumberFormatException x) { return fallback; } }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private TextView text(String s, int size) { TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setPadding(0, dp(12), 0, dp(4)); root.addView(t); return t; }
    private EditText field(String label, String value, int type) { text(label, 14); EditText e = new EditText(this); e.setContentDescription(label); e.setInputType(type); e.setText(value); root.addView(e); return e; }
    private Button button(String s, View.OnClickListener l) { Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setOnClickListener(l); return b; }
}
