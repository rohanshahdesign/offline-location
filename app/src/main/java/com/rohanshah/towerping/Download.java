package com.rohanshah.towerping;

import android.app.DownloadManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import java.io.File;

/**
 * The one map download at a time, and the only thing in this app that goes online.
 * Android's own downloader does the work, so it resumes by itself and carries on while the app is closed.
 */
final class Download {
    enum State { NONE, RUNNING, WAITING_WIFI, WAITING_NETWORK, DONE, FAILED, GONE }
    State state = State.NONE; Region region; long got; private int reason;

    private static DownloadManager manager(Context c) { return (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE); }
    private static SharedPreferences prefs(Context c) { return Store.get(c).prefs; }
    static File file(Context c, Region r) { return new File(c.getExternalFilesDir("maps"), r.id + ".zip"); }

    /** Returns what is wrong, or null once the download is queued. */
    static String start(Context c, Region r, boolean mobileData) {
        File f = file(c, r);
        if (c.getExternalFilesDir("maps") == null) return "This phone's storage isn't available right now.";
        clear(c); f.delete();
        long need = r.zipBytes + r.bytes + 200_000_000L; // the download and the unpacked map, for a short while
        if (c.getFilesDir().getUsableSpace() < need) return String.format(java.util.Locale.ROOT, "This map needs %.1f GB of free space while it is added, and %.1f GB after that.", need / 1e9, r.bytes / 1e9);
        try {
            long id = manager(c).enqueue(new DownloadManager.Request(Uri.parse(r.url())).setTitle(r.name + " map")
                .setAllowedOverMetered(mobileData).setAllowedOverRoaming(false)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(c, "maps", r.id + ".zip"));
            prefs(c).edit().putLong("download", id).putString("downloadMap", r.id).putBoolean("downloadMobile", mobileData).apply();
            return null;
        } catch (RuntimeException e) { return "Android's downloader is turned off on this phone. Turn on Download Manager in Settings, Apps."; }
    }
    /** Stops it if it is running, and deletes the downloaded file. */
    static void clear(Context c) {
        SharedPreferences p = prefs(c); long id = p.getLong("download", -1); if (id < 0) return;
        try { manager(c).remove(id); } catch (RuntimeException e) { /* nothing left to stop */ }
        Region r = Region.byId(p.getString("downloadMap", "")); if (r != null) file(c, r).delete();
        p.edit().remove("download").remove("downloadMap").remove("downloadMobile").apply();
    }
    static Download now(Context c) {
        Download d = new Download(); SharedPreferences p = prefs(c); long id = p.getLong("download", -1);
        d.region = Region.byId(p.getString("downloadMap", "")); if (id < 0 || d.region == null) { d.region = null; return d; }
        try (Cursor q = manager(c).query(new DownloadManager.Query().setFilterById(id))) {
            if (q == null || !q.moveToFirst()) { d.state = State.GONE; return d; } // cancelled from the notification
            d.got = Math.max(0, q.getLong(q.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)));
            d.reason = q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
            State waiting = p.getBoolean("downloadMobile", false) ? State.WAITING_NETWORK : State.WAITING_WIFI;
            switch (q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                case DownloadManager.STATUS_SUCCESSFUL: d.state = file(c, d.region).exists() ? State.DONE : State.GONE; break;
                case DownloadManager.STATUS_FAILED: d.state = State.FAILED; break;
                case DownloadManager.STATUS_RUNNING: d.state = State.RUNNING; break;
                default: d.state = d.reason == DownloadManager.PAUSED_WAITING_TO_RETRY ? State.WAITING_NETWORK : waiting;
            }
        }
        return d;
    }
    boolean active() { return state == State.RUNNING || state == State.WAITING_WIFI || state == State.WAITING_NETWORK; }
    int percent() { return (int) Math.min(99, got * 100 / region.zipBytes); }
    String problem() {
        return reason == DownloadManager.ERROR_INSUFFICIENT_SPACE ? "The phone ran out of space. Free some up and try again."
            : reason == 404 ? "The map site no longer has this file." : "The download stopped. Check your connection and try again.";
    }
}
