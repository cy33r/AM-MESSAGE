package ir.smsguard;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Required for the default-SMS role ("reply with a message" to a call). Not used. */
public class RespondService extends Service {
    @Override public int onStartCommand(Intent i, int f, int id) { stopSelf(id); return START_NOT_STICKY; }
    @Override public IBinder onBind(Intent i) { return null; }
}
