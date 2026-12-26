package com.rohanshah.towerping;

import android.app.*;
import android.content.*;
import android.text.format.DateUtils;

/** Notifications other than the one that shows sharing is on. They never contain coordinates: they can show on a locked screen. */
final class Notes {
    private static final int PAUSED = 2, ARRIVED = 3;

    /** On the follower's phone. Android keeps the age beside the title up to date, counted from when the position was recorded. */
    static void arrived(Context c, Store s) {
        long at = s.prefs.getLong("followTime", 0) * 1000; boolean stopped = s.prefs.getBoolean("followStopped", false);
        String when = DateUtils.formatDateTime(c, at, DateUtils.FORMAT_SHOW_TIME | (DateUtils.isToday(at) ? 0 : DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH));
        show(c, ARRIVED, "trail", "New positions", NotificationManager.IMPORTANCE_DEFAULT, new Notification.Builder(c, "trail")
            .setContentTitle(stopped ? "They turned sharing off" : "New position received")
            .setContentText((stopped ? "Last position: " : "Recorded at ") + when + ". Their battery then: " + s.prefs.getInt("followBattery", 0) + "%")
            .setWhen(at).setShowWhen(true).setOnlyAlertOnce(!stopped), true);
    }
    /** On the sharer's phone, when sharing stopped without them asking and Android won't let it start again by itself. */
    static void paused(Context c) {
        show(c, PAUSED, "paused", "Sharing stopped", NotificationManager.IMPORTANCE_HIGH, new Notification.Builder(c, "paused")
            .setContentTitle("Location sharing has stopped").setContentText("Tap to carry on. Your family hasn't been told.").setCategory(Notification.CATEGORY_ERROR), false);
    }
    static void clearArrived(Context c) { manager(c).cancel(ARRIVED); }
    static void clearPaused(Context c) { manager(c).cancel(PAUSED); }

    private static NotificationManager manager(Context c) { return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); }
    private static void show(Context c, int id, String channel, String name, int importance, Notification.Builder b, boolean follow) {
        manager(c).createNotificationChannel(new NotificationChannel(channel, name, importance));
        Intent open = new Intent(c, MainActivity.class).putExtra("follow", follow).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        manager(c).notify(id, b.setSmallIcon(R.drawable.ic_ping).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
    }
}
