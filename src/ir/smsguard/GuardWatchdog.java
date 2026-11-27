package ir.smsguard;

import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.service.notification.NotificationListenerService;

/** Every ~15 minutes makes sure the guard is still connected; reconnects it if Android dropped it. */
public class GuardWatchdog extends JobService {
    private static final int JOB_ID = 4242;

    static void schedule(Context c) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class);
            if (js.getPendingJob(JOB_ID) != null) return;
            JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(c, GuardWatchdog.class))
                    .setPeriodic(15 * 60 * 1000L)
                    .setPersisted(true)
                    .build();
            js.schedule(job);
        } catch (Exception ignored) {}
    }

    static void rebindIfNeeded(Context c) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            ComponentName cn = new ComponentName(c, GuardService.class);
            if (nm.isNotificationListenerAccessGranted(cn) && !GuardService.connected)
                NotificationListenerService.requestRebind(cn);
        } catch (Exception ignored) {}
    }

    @Override public boolean onStartJob(JobParameters p) {
        rebindIfNeeded(this);
        return false;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }
}
