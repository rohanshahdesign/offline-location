package com.rohanshah.towerping;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Takes in TowerPing texts, whether they were read automatically, shared into the app or pasted. */
final class Inbox {
    enum Result { NOT_OURS, WRONG_CODE, ALREADY, NEW }

    /** Saves a text before it is read, so that nothing is lost if Android stops the app halfway. */
    static synchronized void hold(Context c, String text) {
        SharedPreferences p = Store.get(c).prefs; Set<String> held = new HashSet<>(p.getStringSet("held", new HashSet<>()));
        held.add(text); p.edit().putStringSet("held", held).commit();
    }
    static synchronized void takeHeld(Context c, boolean notify) {
        SharedPreferences p = Store.get(c).prefs;
        for (String text : new HashSet<>(p.getStringSet("held", new HashSet<>()))) {
            take(c, text, notify);
            Set<String> left = new HashSet<>(p.getStringSet("held", new HashSet<>())); left.remove(text); p.edit().putStringSet("held", left).apply();
        }
    }

    /** Can be slow the first time, because of the key: never call it on the main thread. */
    static synchronized Result take(Context c, String text, boolean notify) {
        List<String> found = Codec.find(text);
        if (found.isEmpty()) return Result.NOT_OURS;
        Store s = Store.get(c); String code = s.text("followCode");
        if (code.isEmpty()) return Result.WRONG_CODE;
        Codec codec = s.codec("followCode"); Result result = Result.WRONG_CODE; int before = s.count("trail");
        for (String one : found) {
            Codec.Packet p = codec.decode(one);
            if (p == null) continue; // wrong code or fake
            if (!code.equals(s.text("followCode"))) return Result.WRONG_CODE; // they switched person meanwhile
            if (result == Result.WRONG_CODE) result = Result.ALREADY;
            for (Point q : p.points) s.add("trail", q);
            long newest = p.points.get(p.points.size() - 1).time, known = s.prefs.getLong("followTime", 0);
            if (newest < known) continue; // an older text, shared late
            boolean was = s.prefs.getBoolean("followStopped", false), stopped = p.stopped || newest == known && was;
            if (newest == known && stopped == was) continue;
            SharedPreferences.Editor e = s.prefs.edit().putLong("followTime", newest).putInt("followBattery", p.battery).putBoolean("followStopped", stopped);
            e.apply(); result = Result.NEW;
        }
        if (result == Result.ALREADY && s.count("trail") > before) result = Result.NEW; // fills a gap
        else if (result == Result.NEW && notify) Notes.arrived(c, s);
        return result;
    }
}
