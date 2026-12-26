package com.rohanshah.towerping;

import android.content.*;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/** Enhanced build only. Reads only TowerPing messages; every other text is ignored. */
public class SmsReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(i.getAction())) return;
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(i);
        if (parts == null || parts.length == 0) return;
        StringBuilder sb = new StringBuilder();
        for (SmsMessage m : parts) if (m != null && m.getMessageBody() != null) sb.append(m.getMessageBody());
        String text = sb.toString();
        if (!Codec.isMessage(text) || Store.get(c).text("followCode").isEmpty()) return;
        Inbox.hold(c, text);
        PendingResult pending = goAsync();
        new Thread(() -> { try { Inbox.takeHeld(c, true); } finally { pending.finish(); } }).start();
    }
}
