package com.rohanshah.towerping;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import android.telephony.SmsManager;
import java.util.List;

/** Records the position once a minute (GPS, or the phone's own estimate when GPS is silent) and texts the saved trail every few minutes. */
public class ShareService extends Service implements LocationListener {
    static volatile boolean running;
    private static final long RETRY_MS = 60_000, GPS_SILENT_MS = 150_000;
    static final String WAITING = "Finding your position. This can take a few minutes, and is quicker outdoors.";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wake;
    private LocationManager gps;
    private Store store;
    private volatile Codec codec; // null until the key is ready
    private long lastAttempt, lastGps; // elapsedRealtime, 0 = never
    private final Runnable tick = new Runnable() {
        @Override public void run() { trySend(); handler.postDelayed(this, RETRY_MS); }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (running) return START_STICKY;
        store = Store.get(this);
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
            || store.text("shareCode").isEmpty()) { stopSelf(); return START_NOT_STICKY; }
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, note(WAITING), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(1, note(WAITING));
        } catch (RuntimeException e) { // Android may refuse a background restart
            store.prefs.edit().putString("shareStatus", "Stopped by Android. Open the app and start again.").apply();
            stopSelf(); return START_NOT_STICKY;
        }
        running = true;
        String code = store.text("shareCode");
        new Thread(() -> codec = new Codec(code)).start(); // slow on purpose, so keep it off the main thread
        wake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "towerping:share");
        wake.acquire();
        gps = (LocationManager) getSystemService(LOCATION_SERVICE);
        List<String> all = gps.getAllProviders();
        String backup = Build.VERSION.SDK_INT >= 31 && all.contains(LocationManager.FUSED_PROVIDER) ? LocationManager.FUSED_PROVIDER : LocationManager.NETWORK_PROVIDER;
        for (String p : new String[]{LocationManager.GPS_PROVIDER, backup})
            if (all.contains(p)) gps.requestLocationUpdates(p, 60_000, 0, this);
        handler.postDelayed(tick, 5_000);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (gps != null) gps.removeUpdates(this);
        if (wake != null && wake.isHeld()) wake.release();
        super.onDestroy();
    }

    @Override public void onLocationChanged(Location l) {
        if (l.hasAccuracy() && l.getAccuracy() > 100) return;
        long now = SystemClock.elapsedRealtime();
        if (LocationManager.GPS_PROVIDER.equals(l.getProvider())) lastGps = now;
        else if (lastGps != 0 && now - lastGps < GPS_SILENT_MS) return; // GPS is working, so ignore the estimate
        store.add("outbox", Point.of(l.getTime() / 1000, l.getLatitude(), l.getLongitude()));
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
        if (now >= lastOk && now - lastOk < every - 5_000) return;
        if (SystemClock.elapsedRealtime() - lastAttempt < RETRY_MS - 1_000 && lastAttempt != 0) return;
        List<Point> pts = store.all("outbox");
        if (pts.isEmpty()) return;
        if (store.sentToday() >= store.prefs.getInt("cap", 90)) { status("Daily SMS limit reached. Points are being saved."); return; }
        lastAttempt = SystemClock.elapsedRealtime();
        int battery = ((BatteryManager) getSystemService(BATTERY_SERVICE)).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        long through = pts.get(pts.size() - 1).time;
        Intent done = new Intent(this, SentReceiver.class).putExtra("through", through);
        PendingIntent pi = PendingIntent.getBroadcast(this, (int) through, done, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            SmsManager.getDefault().sendTextMessage(store.text("sharePhone"), null, codec.encode(pts, battery), pi, null);
            status("Sending " + pts.size() + (pts.size() == 1 ? " position" : " positions"));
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
            .setContentTitle("Sharing location by SMS").setContentText(s).setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
    }
}
