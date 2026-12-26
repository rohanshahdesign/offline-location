package com.rohanshah.towerping;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import android.telephony.SmsManager;
import java.util.List;

/**
 * Records the position once a minute (GPS, or the phone's own estimate when GPS is silent) and texts the saved trail every few minutes.
 * The "sharing" setting is what the person asked for: "on", "stopping" (telling the family) or empty. It outlives a restart; running does not.
 */
public class ShareService extends Service implements LocationListener {
    static volatile boolean running;
    static final String STOP = "stop", TICK = "tick";
    private static final long RETRY_MS = 60_000, GPS_SILENT_MS = 150_000;
    static final String WAITING = "Finding your position. This can take a few minutes, and is quicker outdoors.";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wake;
    private LocationManager gps;
    private Store store;
    private boolean stopping, awake;
    private volatile Codec codec; // null until the key is ready
    private long lastAttempt, lastGps; // elapsedRealtime, 0 = never
    private final Runnable tick = new Runnable() {
        @Override public void run() { trySend(); handler.postDelayed(this, RETRY_MS); }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @SuppressLint("MissingPermission") // canRun checks it
    @Override public int onStartCommand(Intent i, int flags, int id) {
        String what = i == null ? null : i.getAction();
        if (running) {
            if (STOP.equals(what)) stop(); else if (TICK.equals(what)) { nap(); trySend(); nextTick(); }
            return START_STICKY;
        }
        store = Store.get(this);
        // The first is an old tick or a stop with nothing to stop.
        if (store.text("sharing").isEmpty() || !canRun(this)) { stopSelf(); return START_NOT_STICKY; }
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, note(WAITING), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(1, note(WAITING));
        } catch (RuntimeException e) { // Android may refuse a background restart
            Notes.paused(this);
            store.prefs.edit().putString("shareStatus", "Stopped by Android. Open the app and start again.").apply();
            stopSelf(); return START_NOT_STICKY;
        }
        running = true;
        new Thread(() -> codec = store.codec("shareCode")).start(); // slow the first time, so keep it off the main thread
        wake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "towerping:share");
        wake.setReferenceCounted(false);
        // Kept for the whole share until a real phone shows that it isn't needed. A debug build can leave it out: see PRD.md, "Battery".
        awake = !(BuildConfig.DEBUG && store.prefs.getBoolean("testNoWake", false));
        if (awake) wake.acquire(); else { nap(); nextTick(); }
        Notes.clearPaused(this);
        if (STOP.equals(what)) store.prefs.edit().putString("sharing", "stopping").apply();
        stopping = store.text("sharing").equals("stopping");
        status(stopping ? TELLING : WAITING);
        gps = (LocationManager) getSystemService(LOCATION_SERVICE);
        List<String> all = gps.getAllProviders();
        String backup = Build.VERSION.SDK_INT >= 31 && all.contains(LocationManager.FUSED_PROVIDER) ? LocationManager.FUSED_PROVIDER : LocationManager.NETWORK_PROVIDER;
        if (!stopping) for (String p : new String[]{LocationManager.GPS_PROVIDER, backup})
            if (all.contains(p)) gps.requestLocationUpdates(p, 60_000, 0, this);
        handler.postDelayed(tick, 5_000);
        return START_STICKY;
    }

    static final String TELLING = "Telling them you've turned sharing off. This needs signal.";
    static boolean canRun(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED && !Store.get(c).text("shareCode").isEmpty();
    }
    /** Stops recording now, but stays until the network has taken a last text that says sharing is off. */
    private void stop() {
        if (stopping) return;
        stopping = true; gps.removeUpdates(this); lastAttempt = 0;
        store.prefs.edit().putString("sharing", "stopping").apply(); status(TELLING);
        trySend();
    }

    /** Only for the test without a wake lock: a few seconds to finish the work, and an alarm in place of the timer. */
    private void nap() { if (!awake) wake.acquire(10_000); }
    private void nextTick() {
        if (awake) return;
        ((AlarmManager) getSystemService(ALARM_SERVICE)).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + RETRY_MS,
            PendingIntent.getService(this, 0, new Intent(this, ShareService.class).setAction(TICK), PendingIntent.FLAG_IMMUTABLE));
    }

    static int battery(Context c) { return ((BatteryManager) c.getSystemService(BATTERY_SERVICE)).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY); }

    @Override public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (gps != null) gps.removeUpdates(this);
        if (wake != null && wake.isHeld()) wake.release();
        super.onDestroy();
    }

    @Override public void onLocationChanged(Location l) {
        nap();
        if (stopping || l.hasAccuracy() && l.getAccuracy() > 100) return;
        long now = SystemClock.elapsedRealtime();
        if (LocationManager.GPS_PROVIDER.equals(l.getProvider())) lastGps = now;
        else if (lastGps != 0 && now - lastGps < GPS_SILENT_MS) return; // GPS is working, so ignore the estimate
        Point p = Point.of(l.getTime() / 1000, l.getLatitude(), l.getLongitude());
        store.add("outbox", p);
        SharedPreferences.Editor e = store.prefs.edit().putInt("points", store.prefs.getInt("points", 0) + 1).putString("lastPoint", p.time + "," + p.lat + "," + p.lon);
        if (((BatteryManager) getSystemService(BATTERY_SERVICE)).isCharging()) e.putBoolean("charged", true);
        e.apply();
        trySend();
    }
    @Override public void onProviderDisabled(String p) { if (LocationManager.GPS_PROVIDER.equals(p)) status("Location is off. Turn it on in your phone's settings."); }
    @Override public void onProviderEnabled(String p) { if (LocationManager.GPS_PROVIDER.equals(p)) status(WAITING); }
    @Override public void onStatusChanged(String p, int s, Bundle b) { }

    private void trySend() {
        if (codec == null) return; // the next tick retries
        long now = System.currentTimeMillis();
        long every = store.prefs.getInt("interval", 10) * 60_000L;
        long lastOk = store.prefs.getLong("lastOk", 0);
        if (!stopping && now >= lastOk && now - lastOk < every - 5_000) return;
        if (SystemClock.elapsedRealtime() - lastAttempt < RETRY_MS - 1_000 && lastAttempt != 0) return;
        List<Point> pts = store.all("outbox");
        if (stopping && pts.isEmpty()) { // everything has been sent, so repeat the last position
            String[] last = store.text("lastPoint").split(",");
            if (last.length == 3) pts.add(new Point(Long.parseLong(last[0]), Integer.parseInt(last[1]), Integer.parseInt(last[2])));
        }
        if (pts.isEmpty()) return;
        if (store.sentToday() >= store.prefs.getInt("cap", 90)) { status(stopping ? "Daily SMS limit reached. They'll be told tomorrow." : "Daily SMS limit reached. Points are being saved."); return; }
        lastAttempt = SystemClock.elapsedRealtime();
        long through = pts.get(pts.size() - 1).time;
        long msg = store.prefs.getLong("msg", 0) + 1; store.prefs.edit().putLong("msg", msg).apply(); // each text has its own number, so its reports can't be mixed up
        PendingIntent sent = PendingIntent.getBroadcast(this, (int) msg, new Intent(this, SentReceiver.class).putExtra("through", through).putExtra("msg", msg).putExtra("stopped", stopping),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        // Must be mutable: Android adds the operator's report to it.
        PendingIntent delivered = PendingIntent.getBroadcast(this, (int) msg, new Intent(this, DeliveredReceiver.class).putExtra("msg", msg),
            PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
        try {
            SmsManager.getDefault().sendTextMessage(store.text("sharePhone"), null, codec.encode(pts, battery(this), stopping), sent, delivered);
            status(stopping ? TELLING : "Sending " + pts.size() + (pts.size() == 1 ? " position" : " positions"));
        } catch (RuntimeException e) { status("Could not send: " + e.getMessage()); }
    }

    private void status(String s) {
        store.prefs.edit().putString("shareStatus", s).apply();
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, note(s));
    }

    private Notification note(String s) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("share", "Location sharing", NotificationManager.IMPORTANCE_LOW));
        return new Notification.Builder(this, "share").setSmallIcon(R.drawable.ic_ping)
            .setContentTitle(stopping ? "Sharing is off" : "Sharing location by SMS").setContentText(s).setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
    }
}
