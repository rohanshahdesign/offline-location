package com.rohanshah.towerping;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;

/** Carries on sharing after a restart or an app update, but only if it was on. After a restart Android runs this once the phone is first unlocked. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        if (ShareService.running || Store.get(c).text("sharing").isEmpty()) return;
        // From Android 11 a service started in the background gets no location without "Allow all the time".
        boolean allowed = ShareService.canRun(c) && (Build.VERSION.SDK_INT < 30 || c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED);
        try { if (allowed) { c.startForegroundService(new Intent(c, ShareService.class)); return; } } catch (RuntimeException e) { /* Android refused */ }
        Notes.paused(c);
    }
}
