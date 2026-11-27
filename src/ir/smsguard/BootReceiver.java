package ir.smsguard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a restart or an app update, reconnect the guard and restart the watchdog. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        GuardWatchdog.schedule(c);
        GuardWatchdog.rebindIfNeeded(c);
    }
}
