package com.rohanshah.towerping;

import android.content.*;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/** Reads only TowerPing messages; every other text is ignored. */
public class SmsReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(i.getAction())) return;
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(i);
        if (parts == null || parts.length == 0) return;
        StringBuilder sb = new StringBuilder();
        for (SmsMessage m : parts) if (m != null && m.getMessageBody() != null) sb.append(m.getMessageBody());
        String text = sb.toString(), code = Store.get(c).text("followCode");
        if (!text.startsWith(Codec.PREFIX) || code.isEmpty()) return;
        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                Codec.Packet p = new Codec(code).decode(text);
                if (p == null) return; // wrong code or fake
                Store s = Store.get(c);
                for (Point q : p.points) s.add("trail", q);
                long newest = p.points.get(p.points.size() - 1).time;
                if (newest >= s.prefs.getLong("followTime", 0))
                    s.prefs.edit().putLong("followTime", newest).putInt("followBattery", p.battery).apply();
            } finally { pending.finish(); }
        }).start();
    }
}
