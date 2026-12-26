package com.rohanshah.towerping;

import android.content.*;
import android.telephony.SmsMessage;

/** The operator's report that a text reached the other phone. Some operators never send one. */
public class DeliveredReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        byte[] pdu = i.getByteArrayExtra("pdu"); if (pdu == null) return;
        SmsMessage m = SmsMessage.createFromPdu(pdu, i.getStringExtra("format")); if (m == null) return;
        record(Store.get(c), i.getLongExtra("msg", 0), m.getStatus());
    }
    /** 0 is the only status that means it arrived. 0x40 to 0x7f mean the operator gave up; anything else is still open. */
    static void record(Store s, long msg, int status) {
        if (status == 0 && msg > s.prefs.getLong("deliveredMsg", 0)) s.prefs.edit().putLong("deliveredMsg", msg).putLong("deliveredAt", System.currentTimeMillis()).apply();
        else if (status >= 0x40 && status <= 0x7f) s.prefs.edit().putLong("failedMsg", msg).apply();
    }
}
