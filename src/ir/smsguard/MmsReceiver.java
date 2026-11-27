package ir.smsguard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Required for the default-SMS role. Picture messages (MMS) are not handled during cleanup. */
public class MmsReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { }
}
