package com.rohanshah.towerping;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.location.Location;
import android.net.Uri;
import android.os.*;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.telephony.PhoneNumberUtils;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.transition.*;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Two modes, each with a set-up screen and a status screen. One main button at the bottom does the next step. */
public class MainActivity extends Activity {
    private static final int ASK_SETUP = 1, PICK_CONTACT = 3, PICK_MAP = 4, ASK_HERE = 5, ASK_ALWAYS = 6;
    private static final boolean READS_TEXTS = BuildConfig.READS_TEXTS; // the enhanced build
    private static final int[] EVERY = {2, 5, 10, 15, 20, 30, 60}, CAP = {5, 10, 20, 30, 50, 70, 90, 100, 150, 200};

    private Store store;
    private boolean follow, editCode, chooseMap;
    private String region; // the map file being chosen, or null
    private int every, cap;
    private View shown;
    private Here here;
    private boolean later, setup, sawInfo; private String denied; // set-up screen
    private Button action;
    private EditText phone, code, place;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() { update(); handler.postDelayed(this, 2000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = Store.get(this);
        Maps.tidy(this);
        here = new Here(this);
        setContentView(R.layout.main);
        if (getResources().getBoolean(R.bool.light_bars))
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        if (store.text("shareCode").isEmpty()) store.prefs.edit().putString("shareCode", newCode()).apply();
        store.prepare(); new Thread(() -> Inbox.takeHeld(getApplicationContext(), false)).start();
        follow = store.prefs.getBoolean("followTab", false);
        editCode = b != null && b.getBoolean("editCode");
        chooseMap = b != null ? b.getBoolean("chooseMap") : Download.now(this).state != Download.State.NONE;
        region = b != null ? b.getString("region") : null;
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
        place = findViewById(R.id.place);
        place.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int n, int m) { }
            @Override public void onTextChanged(CharSequence s, int a, int n, int m) { }
            @Override public void afterTextChanged(Editable e) { if (place.hasFocus()) suggest(e.toString()); }
        });
        for (Region r : Region.ALL) {
            View row = getLayoutInflater().inflate(R.layout.region, findViewById(R.id.regions), false);
            ((TextView) row.findViewById(R.id.region_name)).setText(r.name); ((TextView) row.findViewById(R.id.region_about)).setText(r.about);
            row.setOnClickListener(v -> { hideKeyboard(); suggest(""); if (Maps.has(this, r.id)) removeMap(r.id); else { region = r.id; Maps.error = null; update(); } });
            ((LinearLayout) findViewById(R.id.regions)).addView(row);
        }
        findViewById(R.id.setup_later).setOnClickListener(v -> closeSetup());
        findViewById(R.id.setup_again).setOnClickListener(v -> { if (denied != null) ask(denied); });
        findViewById(R.id.where).setOnClickListener(this::ownPosition);
        findViewById(R.id.maps).setOnClickListener(v -> openMapScreen(null));
        findViewById(R.id.map_skip).setOnClickListener(v -> closeMapScreen());
        findViewById(R.id.paste).setOnClickListener(v -> paste());
        findViewById(R.id.always).setOnClickListener(v -> askAlways());
        if (BuildConfig.DEBUG) findViewById(R.id.used_row).setOnLongClickListener(v -> {
            boolean off = !store.prefs.getBoolean("testNoWake", false); store.prefs.edit().putBoolean("testNoWake", off).apply();
            Toast.makeText(this, (off ? "Test: no wake lock" : "Wake lock on again") + ", from the next time you start sharing", Toast.LENGTH_LONG).show(); return true;
        });
        if (!READS_TEXTS) set(R.id.follow_body, "Ask them for the 12-character code on their Share screen. When they text you their position, share that text to TowerPing.");
        showPlan();
        if (b == null) opened(getIntent());
        update();
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); opened(i); update(); }
    /** Opened from a notification, or with a text shared from a messages app. */
    private void opened(Intent i) {
        if (i.hasExtra("follow")) tab(i.getBooleanExtra("follow", follow));
        if (i.hasExtra("text")) { tab(true); take(i.getStringExtra("text")); }
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putBoolean("editCode", editCode); b.putBoolean("chooseMap", chooseMap); b.putString("region", region); }
    @Override protected void onResume() {
        super.onResume();
        // Android stopped it, or the phone restarted: carry on, because they never turned it off.
        if (!ShareService.running && !store.text("sharing").isEmpty() && has(Manifest.permission.SEND_SMS) && ShareService.canRun(this)) startForegroundService(new Intent(this, ShareService.class));
        handler.post(refresh);
    }
    @Override protected void onPause() { handler.removeCallbacks(refresh); here.stop(); super.onPause(); }
    @Override public void onBackPressed() {
        if (setup && later) closeSetup();
        else if (follow && chooseMap) { if (Maps.busy) moveTaskToBack(true); else closeMapScreen(); } else if (follow && editCode && !store.text("followCode").isEmpty()) { editCode = false; update(); } else super.onBackPressed();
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
        if (request == PICK_MAP) { if (result == RESULT_OK && data != null && data.getData() != null) { Maps.add(this, data.getData()); update(); } return; }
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
        store.prefs.edit().remove("sharing").apply(); // nothing carries on until this number is confirmed
        store.prefs.edit().putString("sharePhone", number).putInt("interval", every).putInt("cap", cap).apply();
        if (missing() != null) { openSetup(); return; }
        new AlertDialog.Builder(this).setTitle("Share with " + readable(number) + "?")
            .setMessage("Your location will be texted from your SIM about every " + every + " minutes, up to " + cap + " texts a day. Your operator may charge for them.")
            .setPositiveButton("Start sharing", (d, w) -> {
                store.prefs.edit().putLong("lastOk", 0).putString("shareStatus", ShareService.WAITING).putString("sharing", "on")
                    .putLong("startedAt", System.currentTimeMillis()).putInt("startBattery", ShareService.battery(this)).putInt("points", 0).remove("charged").remove("lastPoint")
                    .remove("sentMsg").remove("deliveredMsg").remove("failedMsg").apply();
                startForegroundService(new Intent(this, ShareService.class)); handler.postDelayed(this::update, 400);
            }).setNegativeButton("Cancel", null).show();
    }
    private void stopSharing() {
        boolean told = store.prefs.getLong("lastOk", 0) != 0; // before the first text there is nobody to tell
        if (!told || stopping()) { stopNow(); return; }
        boolean full = store.sentToday() >= store.prefs.getInt("cap", 90);
        new AlertDialog.Builder(this).setTitle("Stop sharing?")
            .setMessage(full ? "You've reached today's text limit, so TowerPing can't tell them. Let them know yourself." : "One last text will tell them that you turned sharing off.")
            .setPositiveButton("Stop sharing", (d, w) -> {
                if (full) stopNow(); else { startService(new Intent(this, ShareService.class).setAction(ShareService.STOP)); handler.postDelayed(this::update, 300); }
            }).setNegativeButton("Cancel", null).show();
    }
    private void stopNow() { store.prefs.edit().remove("sharing").apply(); stopService(new Intent(this, ShareService.class)); handler.postDelayed(this::update, 300); }
    private boolean stopping() { return store.text("sharing").equals("stopping"); }
    /** Android 11 and later need this to find the position after a restart, before TowerPing is opened. */
    private boolean asksAlways() { return Build.VERSION.SDK_INT >= 30 && !has(Manifest.permission.ACCESS_BACKGROUND_LOCATION); }
    private void askAlways() { requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, ASK_ALWAYS); }

    private void showSharing() {
        long ok = store.prefs.getLong("lastOk", 0); int sent = store.sentToday(), max = store.prefs.getInt("cap", 90);
        String state = store.text("shareStatus");
        set(R.id.sent_label, stopping() ? "Sharing is off. Last text sent" : ok == 0 ? "Sharing is on" : "Last text sent");
        set(R.id.sent_hero, ok == 0 ? "No text sent yet" : ago(ok / 1000));
        if (state.equals("Sent")) {
            long left = (ok + store.prefs.getInt("interval", 10) * 60_000L - System.currentTimeMillis()) / 60_000;
            state = left < 1 ? "Next text is due when there is a new position" : "Next text in about " + span((int) left);
        }
        set(R.id.sent_detail, state);
        set(R.id.to, readable(store.text("sharePhone"))); set(R.id.today, sent + " of " + max);
        ProgressBar bar = findViewById(R.id.today_bar); bar.setMax(max); bar.setProgress(sent);
        set(R.id.waiting, "" + store.count("outbox"));
        long last = store.prefs.getLong("sentMsg", 0), arrived = store.prefs.getLong("deliveredMsg", 0);
        visible(R.id.delivered_row, last != 0); visible(R.id.delivered_line, last != 0);
        set(R.id.delivered, arrived >= last ? "Yes, the last text" : store.prefs.getLong("failedMsg", 0) == last ? "No, the last text failed"
            : arrived == 0 ? "Not confirmed" : "Last confirmed " + lower(ago(store.prefs.getLong("deliveredAt", 0) / 1000)));
        long since = store.prefs.getLong("startedAt", 0); int used = store.prefs.getInt("startBattery", 0) - ShareService.battery(this), mins = (int) Math.max(0, (System.currentTimeMillis() - since) / 60_000);
        visible(R.id.used_row, since != 0); visible(R.id.used_line, since != 0);
        set(R.id.used, store.prefs.getBoolean("charged", false) ? "Charged since" : Math.max(0, used) + "% in " + span(mins));
        visible(R.id.points_row, since != 0); visible(R.id.points_line, since != 0); set(R.id.points, "" + store.prefs.getInt("points", 0));
        visible(R.id.restart, !stopping() && asksAlways());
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
            store.prefs.edit().putString("followCode", c).remove("followTime").remove("followStopped").apply(); store.prepare(); Notes.clearArrived(this);
        }
        code.setText(pretty(c)); error(R.id.code_error, null); hideKeyboard();
        editCode = false; region = null; place.setText(""); chooseMap = true; update(); askToFollow();
        if (waitingText != null) { String t = waitingText; waitingText = null; take(t); }
    }
    private String waitingText; // shared before there was a code to read it with

    private void paste() {
        ClipData c = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
        take(c == null || c.getItemCount() == 0 ? "" : String.valueOf(c.getItemAt(0).coerceToText(this)));
    }
    private void take(String text) {
        if (store.text("followCode").isEmpty()) { waitingText = text; say("Enter their pairing code first"); return; }
        new Thread(() -> {
            Inbox.Result r = Inbox.take(getApplicationContext(), text, false);
            runOnUiThread(() -> {
                if (r == Inbox.Result.NEW) { chooseMap = false; editCode = false; }
                say(r == Inbox.Result.NEW ? "New position added" : r == Inbox.Result.ALREADY ? "You already have that position"
                    : r == Inbox.Result.WRONG_CODE ? "Couldn't read that text. Check that the pairing code is theirs." : "That isn't a TowerPing text. They start with " + Codec.PREFIX);
                update();
            });
        }).start();
    }
    private void say(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    private void askToFollow() { if (missing() != null) openSetup(); else update(); }

    private void openMaps() {
        List<Point> p = store.all("trail"); if (p.isEmpty()) return;
        Point q = p.get(p.size() - 1);
        String at = String.format(Locale.ROOT, "%.5f,%.5f", q.latDeg(), q.lonDeg());
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + at + "?q=" + at))); }
        catch (android.content.ActivityNotFoundException e) { Toast.makeText(this, "No maps app installed", Toast.LENGTH_SHORT).show(); }
    }

    // ---- Offline maps

    private void openMapScreen(String id) { region = id; place.setText(""); suggest(""); Maps.error = null; chooseMap = true; update(); }
    private void closeMapScreen() {
        hideKeyboard(); chooseMap = false; Maps.error = null; update();
    }
    private void suggest(String text) {
        LinearLayout box = findViewById(R.id.places); box.removeAllViews();
        for (Region.Place p : Region.search(text, 4)) {
            TextView t = new TextView(this); float d = getResources().getDisplayMetrics().density;
            t.setText(p.name); t.setTextSize(17); t.setTextColor(getColor(R.color.ink)); t.setGravity(android.view.Gravity.CENTER_VERTICAL);
            t.setMinHeight((int) (48 * d)); t.setPadding((int) (16 * d), 0, (int) (16 * d), 0); t.setBackgroundResource(R.drawable.text_button);
            t.setOnClickListener(v -> {
                // Keep a map they already have if it covers the place; otherwise suggest the first that does.
                String have = Maps.covering(this, p.lat, p.lon, null);
                region = have != null ? have : Region.covering(p.lat, p.lon).id;
                hideKeyboard(); place.setText(p.name); suggest(""); Maps.error = null; update();
            });
            box.addView(t);
        }
        if (!text.trim().isEmpty() && box.getChildCount() == 0) {
            TextView t = new TextView(this); t.setText("Not in the list. Choose the area below instead."); t.setTextSize(14); t.setTextColor(getColor(R.color.muted));
            int p = (int) (16 * getResources().getDisplayMetrics().density); t.setPadding(p, p / 2, p, p / 2); box.addView(t);
        }
    }
    private void download(Region r, boolean mobileData) { Maps.error = Download.start(this, r, mobileData); chooseMap = true; update(); }
    private void askMobileData(Region r) {
        new AlertDialog.Builder(this).setTitle("Use mobile data?").setMessage("This map is " + r.size + ". It may use up your data for the day.")
            .setPositiveButton("Use mobile data", (d, w) -> download(r, true)).setNegativeButton("Wait for Wi-Fi", null).show();
    }
    private void askCancel() {
        new AlertDialog.Builder(this).setTitle("Cancel the download?").setMessage("What has been downloaded so far will be deleted.")
            .setPositiveButton("Cancel download", (d, w) -> { Download.clear(this); update(); }).setNegativeButton("Keep going", null).show();
    }
    /** Moves a map along by itself: downloaded, then unpacked, then on screen. */
    private void stepMap() {
        if (Maps.busy) return;
        if (Maps.added != null) {
            String name = Maps.name(Maps.added); Maps.added = null; chooseMap = false; region = null; if (Maps.downloaded) Download.clear(this);
            Toast.makeText(this, name + " map added", Toast.LENGTH_SHORT).show();
        }
        Download d = Download.now(this);
        if (d.state == Download.State.FAILED) { Maps.error = d.problem(); region = d.region.id; Download.clear(this); }
        else if (d.state == Download.State.GONE) Download.clear(this);
        else if (d.state == Download.State.DONE) {
            if (Maps.error == null) Maps.add(this, Uri.fromFile(Download.file(this, d.region)));
            else if (Maps.downloaded && !Maps.noSpace) { region = d.region.id; Download.clear(this); } // damaged: it has to be downloaded again
        }
        load = Download.now(this);
    }
    private Download load = new Download();

    private void pickMap() {
        Maps.error = null;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.providers.downloads.documents", "downloads"));
        try { startActivityForResult(i, PICK_MAP); } catch (android.content.ActivityNotFoundException e) { Maps.error = "No Files app installed."; update(); }
    }
    private void removeMap(String id) {
        new AlertDialog.Builder(this).setTitle("Remove " + Maps.name(id) + "?").setMessage("This frees up space. You'd have to download it again to use it.")
            .setPositiveButton("Remove", (d, w) -> { ((MapPanel) findViewById(R.id.map)).close(); Maps.delete(this, id); if (id.equals(region)) region = null; update(); })
            .setNegativeButton("Keep", null).show();
    }
    private void showMapScreen() {
        Region chosen = Region.byId(region); boolean busy = Maps.busy, loading = !busy && load.active(), unpack = !busy && load.state == Download.State.DONE;
        boolean have = region != null && Maps.has(this, region), choosing = !busy && !loading && !unpack;
        set(R.id.map_title, busy || unpack ? "Adding the map" : loading ? "Downloading " + load.region.name : "Where are they going?");
        set(R.id.map_body, busy ? "Almost done. Keep TowerPing open for a minute or two." : unpack ? "The download is finished."
            : loading ? (load.state == Download.State.WAITING_WIFI ? "Waiting for Wi-Fi. It starts by itself when you're connected."
                : load.state == Download.State.WAITING_NETWORK ? "Waiting for a connection. It carries on by itself."
                : String.format(Locale.ROOT, "%d%% of %s. You can leave TowerPing and it will carry on.", load.percent(), load.region.size))
            : have ? Maps.name(region) + " covers it, and it's already on this phone."
            : "Get the map of that area while you have Wi-Fi. After that it works without internet.");
        error(R.id.map_error, busy ? null : Maps.error);
        visible(R.id.map_choose, choosing); visible(R.id.map_bar, busy || loading); ((ProgressBar) findViewById(R.id.map_bar)).setProgress(busy ? Maps.percent : loading ? load.percent() : 0);
        LinearLayout rows = findViewById(R.id.regions);
        for (int i = 0; i < Region.ALL.length; i++) {
            Region r = Region.ALL[i]; View row = rows.getChildAt(i); boolean on = Maps.has(this, r.id);
            row.setSelected(r.id.equals(region)); TextView state = row.findViewById(R.id.region_state);
            String s = on ? "On this phone" : r.size; if (!s.contentEquals(state.getText())) state.setText(s);
        }
        // Maps of other places, added by hand, are listed so they can be removed.
        List<String> extra = Maps.installed(this); for (Region r : Region.ALL) extra.remove(r.id);
        if (!extra.equals(rows.getTag())) {
            rows.setTag(extra); rows.removeViews(Region.ALL.length, rows.getChildCount() - Region.ALL.length);
            for (String id : extra) {
                View row = getLayoutInflater().inflate(R.layout.region, rows, false);
                ((TextView) row.findViewById(R.id.region_name)).setText(Maps.name(id)); ((TextView) row.findViewById(R.id.region_state)).setText("On this phone");
                row.findViewById(R.id.region_about).setVisibility(View.GONE); row.setOnClickListener(v -> removeMap(id)); rows.addView(row);
            }
        }
        Button other = findViewById(R.id.map_other), skip = findViewById(R.id.map_skip);
        other.setVisibility(busy ? View.GONE : View.VISIBLE); skip.setVisibility(busy || have ? View.GONE : View.VISIBLE);
        other.setText(loading || unpack ? "Cancel download" : "I already have the file");
        other.setOnClickListener(v -> { if (loading || unpack) askCancel(); else pickMap(); });
        skip.setText(store.all("trail").isEmpty() ? "Skip for now" : "Back to their trail");
        if (busy) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        boolean act = true;
        if (unpack) button("Try again", false, v -> { Maps.error = null; update(); });
        else if (loading && load.state == Download.State.WAITING_WIFI) button("Use mobile data", true, v -> askMobileData(load.region));
        else if (busy || loading) act = false;
        else if (have) button("Done", false, v -> closeMapScreen());
        else if (chosen != null) button("Download map, " + chosen.size, false, v -> download(chosen, false));
        else act = false;
        action.setVisibility(act ? View.VISIBLE : View.GONE);
    }

    /** The map if one on this phone covers the last position; otherwise the plain trail, and which map to get. */
    private void showMap(List<Point> p) {
        Point q = p.get(p.size() - 1); MapPanel map = findViewById(R.id.map);
        String id = Maps.covering(this, q.latDeg(), q.lonDeg(), mapOn);
        boolean on = id != null && map.show(id, p, ago(q.time), here.get()); mapOn = on ? id : null;
        if (!on) map.close();
        visible(R.id.map, on); visible(R.id.trail, !on);
        if (!on) ((TrailView) findViewById(R.id.trail)).show(p);
        Region need = on ? null : Region.covering(q.latDeg(), q.lonDeg());
        visible(R.id.need_map, need != null); if (need == null) return;
        set(R.id.need_map_text, Maps.has(this, need.id) ? "The " + need.name + " map can't be opened. Remove it and download it again."
            : Maps.busy ? "Adding the map, " + Maps.percent + "%. Keep TowerPing open."
            : load.active() && load.region == need ? "Downloading the " + need.name + " map, " + load.percent() + "%."
            : "Their last position is in " + need.name + ". Add that map to see the ground around them.");
        set(R.id.get_map, Maps.busy || load.active() ? "View" : "Get map");
        findViewById(R.id.get_map).setOnClickListener(v -> openMapScreen(need.id));
    }
    private String mapOn;

    private void ownPosition(View v) {
        if (!Here.allowed(this)) requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, ASK_HERE);
        else if (here.off()) startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        else ((MapPanel) findViewById(R.id.map)).showBoth();
    }
    /** How far the follower is from the last received position. */
    private void showDistance(Point q) {
        here.start();
        Location me = here.get(); boolean can = Here.allowed(this), map = mapOn != null;
        String s = "", b = null;
        if (!can) b = "Show where I am";
        else if (me != null) {
            float[] m = new float[1]; Location.distanceBetween(me.getLatitude(), me.getLongitude(), q.latDeg(), q.lonDeg(), m);
            s = m[0] < 1000 ? "About " + Math.max(10, Math.round(m[0] / 10) * 10) + " m" : String.format(Locale.ROOT, m[0] < 20_000 ? "%.1f km" : "%.0f km", m[0] / 1000);
            if (map) b = "See both of you";
        } else if (here.off()) b = "Turn on location"; else s = "Finding you…";
        visible(R.id.distance, !s.isEmpty()); set(R.id.distance, s);
        // On the map when there is one, otherwise beside the distance.
        ((MapPanel) findViewById(R.id.map)).offer(map ? b : null, this::ownPosition);
        if (s.isEmpty() && map) { s = "Not shown"; visible(R.id.distance, true); set(R.id.distance, s); }
        visible(R.id.where, b != null && !map); if (b != null) set(R.id.where, b);
    }

    private void showFollowing(List<Point> p) {
        boolean can = READS_TEXTS && has(Manifest.permission.RECEIVE_SMS), any = !p.isEmpty();
        Notes.clearArrived(this); // they are looking at it
        visible(R.id.blocked, READS_TEXTS && !can); visible(R.id.paste_row, !can); visible(R.id.seen_rows, any);
        if (!any) {
            visible(R.id.trail, false); visible(R.id.map, false); visible(R.id.need_map, false);
            set(R.id.seen_label, "Paired");
            set(R.id.seen_hero, can || !READS_TEXTS ? "Waiting for a text" : "Not receiving yet");
            set(R.id.seen_detail, "Their first position will appear here. It can take a while if they have no signal.");
            return;
        }
        Point first = p.get(0), q = p.get(p.size() - 1);
        showMap(p);
        showDistance(q);
        set(R.id.seen_label, store.prefs.getBoolean("followStopped", false) ? "They turned sharing off. Last seen" : "Last seen"); set(R.id.seen_hero, ago(q.time));
        set(R.id.seen_detail, DateUtils.formatDateTime(this, q.time * 1000, DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH));
        String age = ago(q.time); set(R.id.coords_label, "Position " + lower(age));
        set(R.id.coords, String.format(Locale.ROOT, "%.5f, %.5f", q.latDeg(), q.lonDeg()));
        set(R.id.battery, store.prefs.getInt("followBattery", 0) + "%");
        set(R.id.trail_info, p.size() == 1 ? "1 position" : p.size() + " positions over " + span((int) ((q.time - first.time) / 60)));
    }

    // ---- Shared

    private void tab(boolean f) {
        if (follow == f) return;
        follow = f; setup = false; denied = null; store.prefs.edit().putBoolean("followTab", f).apply(); hideKeyboard(); update();
    }

    private void update() {
        stepMap();
        boolean sharing = ShareService.running, paired = !store.text("followCode").isEmpty() && !editCode;
        List<Point> p = follow && paired ? store.all("trail") : new ArrayList<>();
        boolean ready = follow ? paired : sharing, setting = setup || !later && (!ready && missing() != null || follow && paired && !chooseMap && wantsNotify());
        if (setting) setup = true;
        View now = findViewById(setting ? R.id.setup_form : follow ? (!paired ? R.id.follow_form : chooseMap ? R.id.map_form : R.id.follow_on) : sharing ? R.id.share_on : R.id.share_form);
        if (now != shown) {
            if (shown != null) TransitionManager.beginDelayedTransition(findViewById(R.id.root), new Fade(Fade.IN).setDuration(180));
            for (int id : new int[]{R.id.setup_form, R.id.share_form, R.id.share_on, R.id.follow_form, R.id.map_form, R.id.follow_on}) visible(id, id == now.getId());
            findViewById(R.id.scroll).scrollTo(0, 0); shown = now;
        }
        findViewById(R.id.tab_share).setSelected(!follow); findViewById(R.id.tab_follow).setSelected(follow);
        if (setting) showSetup();
        else if (follow && paired && chooseMap) showMapScreen();
        else if (follow) {
            if (paired) showFollowing(p);
            button(paired ? "Open in maps" : "Follow", false, v -> { if (paired) openMaps(); else saveCode(); });
            action.setVisibility(paired && p.isEmpty() ? View.GONE : View.VISIBLE);
        } else {
            if (sharing) showSharing();
            button(sharing ? stopping() ? "Stop without telling them" : "Stop sharing" : "Start sharing", sharing, v -> { if (sharing) stopSharing(); else startSharing(); });
            action.setVisibility(View.VISIBLE);
        }
    }
    private void button(String label, boolean quiet, View.OnClickListener l) {
        action.setOnClickListener(l);
        if (label.contentEquals(action.getText())) return;
        action.setText(label); action.setBackgroundResource(quiet ? R.drawable.action_quiet : R.drawable.action);
        action.setTextColor(getColor(quiet ? R.color.ink : R.color.on_pine));
    }

    // ---- Set-up

    private boolean has(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }
    private String sms() { return follow ? Manifest.permission.RECEIVE_SMS : Manifest.permission.SEND_SMS; }
    /** The next permission this tab can't work without, or null. */
    private String missing() { return follow && !READS_TEXTS ? null : !has(sms()) ? sms() : !follow && !has(Manifest.permission.ACCESS_FINE_LOCATION) ? Manifest.permission.ACCESS_FINE_LOCATION : null; }
    /** The safer build can't tell when a text arrives, so its follower has nothing to be notified of. */
    private boolean notifies() { return Build.VERSION.SDK_INT >= 33 && (!follow || READS_TEXTS); }
    private String notifyAsked() { return follow ? "askedNotifyFollow" : "askedNotify"; }
    private boolean wantsNotify() { return notifies() && !has(NOTIFY) && !store.prefs.getBoolean(notifyAsked(), false); }
    private void openSetup() { setup = true; denied = null; update(); }
    private void closeSetup() {
        if (missing() == null) store.prefs.edit().putBoolean(notifyAsked(), true).apply(); // they chose not to
        setup = false; later = true; denied = null; update();
    }

    private void showSetup() {
        boolean sms = has(sms()), gps = has(Manifest.permission.ACCESS_FINE_LOCATION);
        if (denied != null && has(denied)) denied = null;
        set(R.id.setup_body, follow ? "TowerPing needs to read texts to show you their trail." : "TowerPing needs these to share your trail.");
        set(R.id.setup_sms_why, follow ? "To read TowerPing texts. All other texts are ignored." : "To text your position to the one person you choose.");
        state(R.id.setup_sms_state, sms, "Needed");
        visible(R.id.setup_gps, !follow); state(R.id.setup_gps_state, gps, has(Manifest.permission.ACCESS_COARSE_LOCATION) ? "Not precise" : "Needed");
        visible(R.id.setup_notify, notifies()); state(R.id.setup_notify_state, has(NOTIFY), "Optional");
        set(R.id.setup_notify_why, follow ? "To tell you when a new position arrives." : "To show that sharing is on, and warn you if it stops.");
        visible(R.id.setup_help, denied != null);
        // Android doesn't tell an app why SMS was refused, so describe the message the person saw.
        if (denied != null) set(R.id.setup_help_text, denied.equals(Manifest.permission.ACCESS_FINE_LOCATION)
            ? "Precise location is still off.\n\n1. Open App info, then Permissions, then Location.\n2. Choose \u201cAllow only while using the app\u201d and turn on precise location.\n3. Come back here."
            : "SMS is still off. Android often blocks it for apps installed from a file.\n\n1. Open App info.\n2. Tap the three dots at the top right, then Allow restricted settings.\n3. Come back and tap Allow SMS.\n\nNo such option? Open Permissions there instead.");
        visible(R.id.setup_again, denied != null && !sawInfo); visible(R.id.setup_later, missing() != null);
        String next = missing();
        // After a refusal, asking again rarely works until something has changed in App info.
        if (next != null && denied != null && !sawInfo) button("Open App info", false, v -> { sawInfo = true; appInfo(); });
        else if (next != null) button(next.equals(sms()) ? "Allow SMS" : "Allow location", false, v -> ask(next));
        else if (wantsNotify()) button("Allow notifications", false, v -> { store.prefs.edit().putBoolean(notifyAsked(), true).apply(); ask(NOTIFY); });
        else button("Continue", false, v -> closeSetup());
        action.setVisibility(View.VISIBLE);
    }
    private static final String NOTIFY = "android.permission.POST_NOTIFICATIONS";
    private void state(int id, boolean on, String off) { set(id, on ? "Allowed" : off); ((TextView) findViewById(id)).setTextColor(getColor(on ? R.color.pine : R.color.muted)); }
    private void ask(String p) {
        requestPermissions(p.equals(Manifest.permission.ACCESS_FINE_LOCATION) ? new String[]{p, Manifest.permission.ACCESS_COARSE_LOCATION} : new String[]{p}, ASK_SETUP);
    }
    private void appInfo() { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }

    @Override public void onRequestPermissionsResult(int request, String[] p, int[] g) {
        if (g.length == 0) return; // dismissed
        if (request == ASK_HERE && !Here.allowed(this) && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) appInfo(); // Android no longer asks
        if (request == ASK_ALWAYS && asksAlways() && !shouldShowRequestPermissionRationale(p[0])) appInfo();
        if (request == ASK_SETUP) {
            setup = true; // stay here until they tap Continue, even once everything is allowed
            denied = p[0].equals(NOTIFY) || has(p[0]) ? null : p[0];
            sawInfo = false;
        }
        update();
    }

    static String ago(long t) {
        if (t == 0) return "never";
        long m = Math.max(0, System.currentTimeMillis() / 1000 - t) / 60;
        return m < 1 ? "Just now" : m < 48 * 60 ? span((int) m) + " ago" : m / (24 * 60) + " days ago";
    }
    private static String lower(String s) { return s.substring(0, 1).toLowerCase(Locale.ROOT) + s.substring(1); }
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
