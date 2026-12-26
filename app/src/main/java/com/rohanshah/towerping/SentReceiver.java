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
            s.prefs.edit().putLong("lastOk", System.currentTimeMillis()).putLong("sentMsg", i.getLongExtra("msg", 0)).putString("shareStatus", "Sent").apply();
            // The family has been told, so there is nothing left to do. Ignored if sharing was started again meanwhile.
            if (i.getBooleanExtra("stopped", false) && s.text("sharing").equals("stopping")) {
                s.prefs.edit().remove("sharing").apply();
                c.stopService(new Intent(c, ShareService.class));
            }
        } else {
            s.prefs.edit().putString("shareStatus", "No signal, or the text was refused (error " + getResultCode() + "). " + (s.text("sharing").equals("stopping") ? "Trying again every minute." : "Points are saved and will be sent later.")).apply();
        }
    }
}
