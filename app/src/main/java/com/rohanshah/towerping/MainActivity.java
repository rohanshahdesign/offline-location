package com.rohanshah.towerping;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.Settings;
import android.telephony.PhoneNumberUtils;
import android.text.format.DateUtils;
import android.transition.*;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Two modes, each with a set-up screen and a status screen. One main button at the bottom does the next step. */
public class MainActivity extends Activity {
    private static final int ASK_SHARE = 1, ASK_FOLLOW = 2, PICK_CONTACT = 3;
    private static final int[] EVERY = {2, 5, 10, 15, 20, 30, 60}, CAP = {5, 10, 20, 30, 50, 70, 90, 100, 150, 200};

    private Store store;
    private boolean follow, editCode;
    private int every, cap;
    private View shown;
    private Button action;
    private EditText phone, code;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() { update(); handler.postDelayed(this, 2000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = Store.get(this);
        setContentView(R.layout.main);
        if (getResources().getBoolean(R.bool.light_bars))
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        if (store.text("shareCode").isEmpty()) store.prefs.edit().putString("shareCode", newCode()).apply();
        follow = store.prefs.getBoolean("followTab", false);
        editCode = b != null && b.getBoolean("editCode");
        every = store.prefs.getInt("interval", 10); cap = store.prefs.getInt("cap", 90);
        action = findViewById(R.id.action); phone = findViewById(R.id.phone); code = findViewById(R.id.follow_code);
        phone.setText(store.text("sharePhone")); code.setText(pretty(store.text("followCode")));
        set(R.id.share_code, store.text("shareCode")); set(R.id.code_again, store.text("shareCode"));

        findViewById(R.id.tab_share).setOnClickListener(v -> tab(false));
        findViewById(R.id.tab_follow).setOnClickListener(v -> tab(true));
        findViewById(R.id.contact).setOnClickListener(v -> pickContact());
        findViewById(R.id.every_less).setOnClickListener(v -> step(v, true, -1));
        findViewById(R.id.every_more).setOnClickListener(v -> step(v, true, 1));
        findViewById(R.id.cap_less).setOnClickListener(v -> step(v, false, -1));
        findViewById(R.id.cap_more).setOnClickListener(v -> step(v, false, 1));
        findViewById(R.id.allow).setOnClickListener(v -> askToFollow());
        findViewById(R.id.change).setOnClickListener(v -> { editCode = true; update(); });
        showPlan();
        update();
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putBoolean("editCode", editCode); }
    @Override protected void onResume() { super.onResume(); handler.post(refresh); }
    @Override protected void onPause() { handler.removeCallbacks(refresh); super.onPause(); }
    @Override public void onBackPressed() {
        if (follow && editCode && !store.text("followCode").isEmpty()) { editCode = false; update(); } else super.onBackPressed();
    }

    // ---- Share

    private void step(View v, boolean interval, int by) {
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (interval) every = next(EVERY, every, by); else cap = next(CAP, cap, by);
        store.prefs.edit().putInt("interval", every).putInt("cap", cap).apply();
        showPlan();
    }
    /** Nearest choice above or below, so values saved by older versions still work. */
    private static int next(int[] all, int now, int by) {
        if (by > 0) { for (int x : all) if (x > now) return x; } else for (int i = all.length - 1; i >= 0; i--) if (all[i] < now) return all[i];
        return now;
    }
    private void showPlan() {
        set(R.id.every, every + " min"); set(R.id.cap, cap + (cap == 1 ? " text" : " texts"));
        enable(R.id.every_less, every > EVERY[0]); enable(R.id.every_more, every < EVERY[EVERY.length - 1]);
        enable(R.id.cap_less, cap > CAP[0]); enable(R.id.cap_more, cap < CAP[CAP.length - 1]);
        int mins = every * cap;
        String lasts = mins >= 24 * 60 ? "That covers a full day." : "That covers about " + span(mins) + " a day.";
        set(R.id.plan, lasts + " Your operator may charge for each text.");
    }
    private void enable(int id, boolean on) { View v = findViewById(id); v.setEnabled(on); v.setAlpha(on ? 1 : 0.35f); }

    private void pickContact() {
        try { startActivityForResult(new Intent(Intent.ACTION_PICK, Phone.CONTENT_URI), PICK_CONTACT); }
        catch (android.content.ActivityNotFoundException e) { Toast.makeText(this, "No contacts app installed", Toast.LENGTH_SHORT).show(); }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK_CONTACT || result != RESULT_OK || data == null || data.getData() == null) return;
        // The picker grants access to this one number, so no contacts permission is needed.
        try (Cursor c = getContentResolver().query(data.getData(), new String[]{Phone.NUMBER}, null, null, null)) {
            if (c != null && c.moveToFirst()) { phone.setText(c.getString(0)); error(R.id.phone_error, null); }
        } catch (SecurityException e) { error(R.id.phone_error, "Couldn't read that contact. Type the number instead."); }
    }

    private void startSharing() {
        String number = phone.getText().toString().replaceAll("[^0-9+]", "");
        if (number.length() < 8) { error(R.id.phone_error, "Enter their full phone number, with the country code."); phone.requestFocus(); return; }
        error(R.id.phone_error, null); hideKeyboard();
        store.prefs.edit().putString("sharePhone", number).putInt("interval", every).putInt("cap", cap).apply();
        if (!allowed(ASK_SHARE, Manifest.permission.SEND_SMS, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) return;
        new AlertDialog.Builder(this).setTitle("Share with " + readable(number) + "?")
            .setMessage("Your location will be texted from your SIM about every " + every + " minutes, up to " + cap + " texts a day. Your operator may charge for them.")
            .setPositiveButton("Start sharing", (d, w) -> {
                store.prefs.edit().putLong("lastOk", 0).putString("shareStatus", ShareService.WAITING).apply();
                startForegroundService(new Intent(this, ShareService.class)); handler.postDelayed(this::update, 400);
            }).setNegativeButton("Cancel", null).show();
    }
    private void stopSharing() { stopService(new Intent(this, ShareService.class)); handler.postDelayed(this::update, 300); }

    private void showSharing() {
        long ok = store.prefs.getLong("lastOk", 0); int sent = store.sentToday(), max = store.prefs.getInt("cap", 90);
        String state = store.text("shareStatus");
        set(R.id.sent_label, ok == 0 ? "Sharing is on" : "Last text sent");
        set(R.id.sent_hero, ok == 0 ? "No text sent yet" : ago(ok / 1000));
        if (state.equals("Sent")) {
            long left = (ok + store.prefs.getInt("interval", 10) * 60_000L - System.currentTimeMillis()) / 60_000;
            state = left < 1 ? "Next text is due when there is a new position" : "Next text in about " + span((int) left);
        }
        set(R.id.sent_detail, state);
        set(R.id.to, readable(store.text("sharePhone"))); set(R.id.today, sent + " of " + max);
        ProgressBar bar = findViewById(R.id.today_bar); bar.setMax(max); bar.setProgress(sent);
        set(R.id.waiting, "" + store.all("outbox").size());
    }

    // ---- Follow

    private void saveCode() {
        String c = Codec.normalizeCode(code.getText().toString());
        if (c.length() != 12) { error(R.id.code_error, "The code has 12 characters. You've entered " + c.length() + "."); code.requestFocus(); return; }
        String old = store.text("followCode");
        if (!old.isEmpty() && !c.equals(old) && !store.all("trail").isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Follow a different person?").setMessage("The trail you've received so far will be deleted from this phone.")
                .setPositiveButton("Delete and follow", (d, w) -> follow(c)).setNegativeButton("Cancel", null).show();
        } else follow(c);
    }
    private void follow(String c) {
        if (!c.equals(store.text("followCode"))) {
            store.deleteThrough("trail", Long.MAX_VALUE);
            store.prefs.edit().putString("followCode", c).remove("followTime").apply();
        }
        code.setText(pretty(c)); error(R.id.code_error, null); hideKeyboard();
        editCode = false; update(); askToFollow();
    }
    private void askToFollow() { if (allowed(ASK_FOLLOW, Manifest.permission.RECEIVE_SMS)) update(); }

    private void openMaps() {
        List<Point> p = store.all("trail"); if (p.isEmpty()) return;
        Point q = p.get(p.size() - 1);
        String at = String.format(Locale.ROOT, "%.5f,%.5f", q.latDeg(), q.lonDeg());
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + at + "?q=" + at))); }
        catch (android.content.ActivityNotFoundException e) { Toast.makeText(this, "No maps app installed", Toast.LENGTH_SHORT).show(); }
    }

    private void showFollowing(List<Point> p) {
        boolean can = checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED, any = !p.isEmpty();
        visible(R.id.blocked, !can); visible(R.id.trail, any); visible(R.id.seen_rows, any);
        if (!any) {
            set(R.id.seen_label, "Paired");
            set(R.id.seen_hero, can ? "Waiting for a text" : "Not receiving yet");
            set(R.id.seen_detail, "Their first position will appear here. It can take a while if they have no signal.");
            return;
        }
        Point first = p.get(0), q = p.get(p.size() - 1);
        ((TrailView) findViewById(R.id.trail)).show(p);
        set(R.id.seen_label, "Last seen"); set(R.id.seen_hero, ago(q.time));
        set(R.id.seen_detail, DateUtils.formatDateTime(this, q.time * 1000, DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH));
        String age = ago(q.time); set(R.id.coords_label, "Position " + age.substring(0, 1).toLowerCase(Locale.ROOT) + age.substring(1));
        set(R.id.coords, String.format(Locale.ROOT, "%.5f, %.5f", q.latDeg(), q.lonDeg()));
        set(R.id.battery, store.prefs.getInt("followBattery", 0) + "%");
        set(R.id.trail_info, p.size() == 1 ? "1 position" : p.size() + " positions over " + span((int) ((q.time - first.time) / 60)));
    }

    // ---- Shared

    private void tab(boolean f) {
        if (follow == f) return;
        follow = f; store.prefs.edit().putBoolean("followTab", f).apply(); hideKeyboard(); update();
    }

    private void update() {
        boolean sharing = ShareService.running, paired = !store.text("followCode").isEmpty() && !editCode;
        List<Point> p = follow && paired ? store.all("trail") : new ArrayList<>();
        View now = findViewById(follow ? (paired ? R.id.follow_on : R.id.follow_form) : sharing ? R.id.share_on : R.id.share_form);
        if (now != shown) {
            if (shown != null) TransitionManager.beginDelayedTransition(findViewById(R.id.root), new Fade(Fade.IN).setDuration(180));
            for (int id : new int[]{R.id.share_form, R.id.share_on, R.id.follow_form, R.id.follow_on}) visible(id, id == now.getId());
            findViewById(R.id.scroll).scrollTo(0, 0); shown = now;
        }
        findViewById(R.id.tab_share).setSelected(!follow); findViewById(R.id.tab_follow).setSelected(follow);
        if (follow) {
            if (paired) showFollowing(p);
            button(paired ? "Open in maps" : "Follow", false, v -> { if (paired) openMaps(); else saveCode(); });
            action.setVisibility(paired && p.isEmpty() ? View.GONE : View.VISIBLE);
        } else {
            if (sharing) showSharing();
            button(sharing ? "Stop sharing" : "Start sharing", sharing, v -> { if (sharing) stopSharing(); else startSharing(); });
            action.setVisibility(View.VISIBLE);
        }
    }
    private void button(String label, boolean quiet, View.OnClickListener l) {
        action.setOnClickListener(l);
        if (label.contentEquals(action.getText())) return;
        action.setText(label); action.setBackgroundResource(quiet ? R.drawable.action_quiet : R.drawable.action);
        action.setTextColor(getColor(quiet ? R.color.ink : R.color.on_pine));
    }

    private boolean allowed(int request, String... need) {
        List<String> ask = new ArrayList<>();
        for (String p : need) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) ask.add(p);
        if (ask.isEmpty()) return true;
        if (Build.VERSION.SDK_INT >= 33 && request == ASK_SHARE) ask.add("android.permission.POST_NOTIFICATIONS");
        requestPermissions(ask.toArray(new String[0]), request); return false;
    }
    @Override public void onRequestPermissionsResult(int request, String[] p, int[] g) {
        if (g.length == 0) return; // dismissed
        boolean ok = true;
        for (int i = 0; i < g.length; i++) if (g[i] != PackageManager.PERMISSION_GRANTED && !p[i].endsWith("POST_NOTIFICATIONS")) ok = false;
        if (ok) { if (request == ASK_SHARE) startSharing(); else update(); return; }
        new AlertDialog.Builder(this).setTitle("Permission needed")
            .setMessage((request == ASK_SHARE ? "Sharing needs SMS and precise location." : "Following needs SMS, to read the TowerPing texts. All other texts are ignored.")
                + "\n\nIn Settings, open Permissions and allow them. If they are greyed out, tap the menu at the top right and choose Allow restricted settings first.")
            .setPositiveButton("Open Settings", (d, w) -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))))
            .setNegativeButton("Not now", null).show();
    }

    static String ago(long t) {
        if (t == 0) return "never";
        long m = Math.max(0, System.currentTimeMillis() / 1000 - t) / 60;
        return m < 1 ? "Just now" : m < 48 * 60 ? span((int) m) + " ago" : m / (24 * 60) + " days ago";
    }
    private static String span(int m) { return m < 60 ? m + " min" : m / 60 + " h" + (m % 60 == 0 ? "" : " " + m % 60 + " min"); }
    private static String pretty(String c) { return c.length() == 12 ? c.substring(0, 4) + "-" + c.substring(4, 8) + "-" + c.substring(8) : c; }
    private static String readable(String n) { String s = PhoneNumberUtils.formatNumber(n, Locale.getDefault().getCountry()); return s == null ? n : s; }
    private static String newCode() {
        String set = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; SecureRandom r = new SecureRandom(); StringBuilder s = new StringBuilder();
        for (int i = 0; i < 12; i++) { if (i > 0 && i % 4 == 0) s.append('-'); s.append(set.charAt(r.nextInt(set.length()))); }
        return s.toString();
    }
    private void set(int id, String s) { TextView t = findViewById(id); if (!s.contentEquals(t.getText())) t.setText(s); }
    private void visible(int id, boolean on) { findViewById(id).setVisibility(on ? View.VISIBLE : View.GONE); }
    private void error(int id, String s) { visible(id, s != null); if (s != null) set(id, s); }
    private void hideKeyboard() {
        View f = getCurrentFocus(); if (f == null) return;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(), 0);
        findViewById(R.id.root).requestFocus();
    }
}
