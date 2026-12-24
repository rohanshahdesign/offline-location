package com.rohanshah.towerping;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;

/** The follower's own position, only while the screen is open. It is never stored or sent. */
final class Here implements LocationListener {
    private static final long FRESH_MS = 2 * 60_000, USABLE_MS = 15 * 60_000;
    private final Context c; private final LocationManager lm;
    private boolean on; private Location at;

    Here(Activity a) { c = a; lm = (LocationManager) a.getSystemService(Context.LOCATION_SERVICE); }

    static boolean allowed(Context c) { return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED; }

    void start() {
        if (on || !allowed(c)) return;
        on = true;
        for (String p : lm.getProviders(true)) {
            if (p.equals(LocationManager.PASSIVE_PROVIDER)) continue;
            try {
                Location l = lm.getLastKnownLocation(p); if (l != null) onLocationChanged(l);
                lm.requestLocationUpdates(p, 5000, 0, this, Looper.getMainLooper());
            } catch (SecurityException e) { /* this source needs precise location, which wasn't given */ }
        }
    }
    void stop() { if (on) { on = false; lm.removeUpdates(this); } }

    static long age(Location l) { return (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1_000_000; }
    /** Newest usable position, or null. */
    Location get() { return at != null && age(at) < USABLE_MS ? at : null; }
    boolean off() { return !lm.isProviderEnabled(LocationManager.GPS_PROVIDER) && !lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER); }

    @Override public void onLocationChanged(Location l) {
        // A rough estimate must not replace a recent, more accurate position.
        if (at == null || age(at) > FRESH_MS && age(l) < age(at) || age(l) < FRESH_MS && l.getAccuracy() <= Math.max(50, at.getAccuracy())) at = l;
    }
    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { }
    @Override public void onStatusChanged(String p, int s, Bundle b) { }
}
