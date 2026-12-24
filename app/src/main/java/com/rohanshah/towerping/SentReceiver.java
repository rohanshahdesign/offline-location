package com.rohanshah.towerping;

import android.app.Activity;
import android.content.*;

/** Points leave the outbox only after the network has accepted the SMS. */
public class SentReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Store s = Store.get(c);
        if (getResultCode() == Activity.RESULT_OK) {
            s.deleteThrough("outbox", i.getLongExtra("through", 0));
            s.countSent();
            s.prefs.edit().putLong("lastOk", System.currentTimeMillis()).putString("shareStatus", "Sent").apply();
        } else {
            s.prefs.edit().putString("shareStatus", "No signal, or the text was refused (error " + getResultCode() + "). Points are saved and will be sent later.").apply();
        }
    }
}
