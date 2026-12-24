package com.rohanshah.towerping;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** outbox = my points not yet delivered to the tower; trail = points received from the person I follow. */
final class Store extends SQLiteOpenHelper {
    private static Store instance;
    final SharedPreferences prefs;

    static synchronized Store get(Context c) {
        if (instance == null) instance = new Store(c.getApplicationContext());
        return instance;
    }
    private Store(Context c) { super(c, "towerping.db", null, 1); prefs = c.getSharedPreferences("towerping", Context.MODE_PRIVATE); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE outbox(t INTEGER PRIMARY KEY, lat INTEGER, lon INTEGER)");
        db.execSQL("CREATE TABLE trail(t INTEGER PRIMARY KEY, lat INTEGER, lon INTEGER)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int a, int b) { }

    void add(String table, Point p) {
        ContentValues v = new ContentValues();
        v.put("t", p.time); v.put("lat", p.lat); v.put("lon", p.lon);
        getWritableDatabase().insertWithOnConflict(table, null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }
    List<Point> all(String table) {
        List<Point> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT t,lat,lon FROM " + table + " ORDER BY t", null)) {
            while (c.moveToNext()) out.add(new Point(c.getLong(0), c.getInt(1), c.getInt(2)));
        }
        return out;
    }
    void deleteThrough(String table, long time) { getWritableDatabase().delete(table, "t<=?", new String[]{"" + time}); }

    String text(String key) { return prefs.getString(key, ""); }

    private static String today() { return new SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(new Date()); }
    int sentToday() { return today().equals(text("day")) ? prefs.getInt("sent", 0) : 0; }
    void countSent() { int n = sentToday() + 1; prefs.edit().putString("day", today()).putInt("sent", n).apply(); }
}
