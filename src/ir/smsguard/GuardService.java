package ir.smsguard;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Bundle;
import android.os.Parcelable;
import android.provider.Telephony;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Watches notifications posted by the phone's SMS app. When a message matches the
 * spam rules, its notification is removed (and optionally marked as read) and the
 * message is saved in the app's log.
 */
public class GuardService extends NotificationListenerService {

    public static final String ALERT_CHANNEL = "sms_alerts";

    private static final Set<String> KNOWN_SMS_APPS = new HashSet<>(Arrays.asList(
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.mms",
            "com.android.messaging",
            "com.oneplus.mms",
            "com.motorola.messaging"));

    /** Remembers recently processed messages so updates of the same notification are not handled twice. */
    private final Map<String, Boolean> seen = new LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> e) { return size() > 300; }
    };

    private Store store;
    public static volatile boolean connected;

    @Override public void onCreate() {
        super.onCreate();
        store = new Store(this);
    }

    @Override public void onListenerConnected() {
        connected = true;
        // Handle anything already sitting in the notification shade.
        try {
            StatusBarNotification[] act = getActiveNotifications();
            if (act != null) for (StatusBarNotification s : act) handle(s, false);
        } catch (Exception ignored) {}
    }

    @Override public void onListenerDisconnected() {
        connected = false;
        // Android sometimes drops listeners (updates, memory pressure); ask to be reconnected.
        try { requestRebind(new android.content.ComponentName(this, GuardService.class)); } catch (Exception ignored) {}
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        try { handle(sbn, true); } catch (Exception ignored) {}
    }

    private boolean isSmsApp(String pkg) {
        if (KNOWN_SMS_APPS.contains(pkg)) return true;
        try {
            String def = Telephony.Sms.getDefaultSmsPackage(this);
            return pkg.equals(def);
        } catch (Exception e) { return false; }
    }

    static final class Msg { CharSequence sender; CharSequence text; long time; }

    static Msg extract(Notification n) {
        Bundle ex = n.extras;
        Msg m = new Msg();
        if (ex == null) return m;
        Parcelable[] arr = null;
        try { arr = ex.getParcelableArray(Notification.EXTRA_MESSAGES); } catch (Exception ignored) {}
        if (arr != null && arr.length > 0) {
            try {
                List<Notification.MessagingStyle.Message> list =
                        Notification.MessagingStyle.Message.getMessagesFromBundleArray(arr);
                if (!list.isEmpty()) {
                    Notification.MessagingStyle.Message last = list.get(list.size() - 1);
                    m.text = last.getText();
                    m.time = last.getTimestamp();
                    if (last.getSenderPerson() != null) m.sender = last.getSenderPerson().getName();
                    if (m.sender == null) m.sender = last.getSender();
                }
            } catch (Exception ignored) {}
        }
        if (m.text == null) m.text = ex.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (m.text == null) m.text = ex.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence convo = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        CharSequence title = ex.getCharSequence(Notification.EXTRA_TITLE);
        if (m.sender == null) m.sender = convo != null ? convo : title;
        if (m.time == 0) m.time = n.when;
        return m;
    }

    private void handle(StatusBarNotification sbn, boolean fresh) {
        if (sbn == null || store == null) return;
        String pkg = sbn.getPackageName();
        if (pkg == null || pkg.equals(getPackageName()) || !isSmsApp(pkg)) return;
        Notification n = sbn.getNotification();
        if (n == null) return;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
        if (!store.opt(Store.OPT_ENABLED)) return;

        Msg m = extract(n);
        if (m.text == null || m.text.length() == 0) return;
        String sender = m.sender == null ? "" : m.sender.toString();
        String text = m.text.toString();

        String sig = sbn.getKey() + "|" + m.time + "|" + text.hashCode();
        Boolean before;
        synchronized (seen) { before = seen.get(sig); }
        if (before != null) {
            // Same message re-posted: remove it again silently if it was spam.
            if (before) try { cancelNotification(sbn.getKey()); } catch (Exception ignored) {}
            return;
        }

        Rules.Verdict v = store.check(sender, text);
        synchronized (seen) { seen.put(sig, v.spam); }
        if (v.spam) {
            if (store.opt(Store.OPT_DELETE) && fire(n, Notification.Action.SEMANTIC_ACTION_DELETE,
                    new String[]{"delete", "حذف"})) {
                // deleted by the SMS app itself
            } else if (store.opt(Store.OPT_MARK_READ)) {
                fire(n, Notification.Action.SEMANTIC_ACTION_MARK_AS_READ,
                        new String[]{"mark as read", "read", "خوانده", "خواندن"});
            }
            try { cancelNotification(sbn.getKey()); } catch (Exception ignored) {}
            cleanupSummary(sbn);
            store.log(sender, text, v.reason, pkg);
        } else if (fresh && store.opt(Store.OPT_SILENT_MODE)) {
            alert(sender, text, n.contentIntent);
        }
    }

    /** Triggers a notification button (e.g. "Mark as read") provided by the SMS app. */
    private boolean fire(Notification n, int semantic, String[] titles) {
        if (n.actions == null) return false;
        Notification.Action pick = null;
        for (Notification.Action a : n.actions) {
            if (a.getSemanticAction() == semantic) { pick = a; break; }
        }
        if (pick == null) {
            outer:
            for (Notification.Action a : n.actions) {
                if (a.title == null) continue;
                String t = a.title.toString().toLowerCase();
                for (String w : titles) if (t.contains(w)) { pick = a; break outer; }
            }
        }
        if (pick == null || pick.actionIntent == null) return false;
        if (pick.getRemoteInputs() != null && pick.getRemoteInputs().length > 0) return false; // that's "reply"
        try { pick.actionIntent.send(); return true; } catch (Exception e) { return false; }
    }

    /** If only an empty group summary remains, remove it too. */
    private void cleanupSummary(StatusBarNotification removed) {
        String group = removed.getNotification().getGroup();
        if (group == null) return;
        try {
            StatusBarNotification[] act = getActiveNotifications();
            if (act == null) return;
            StatusBarNotification summary = null;
            int children = 0;
            for (StatusBarNotification s : act) {
                if (!removed.getPackageName().equals(s.getPackageName())) continue;
                if (!group.equals(s.getNotification().getGroup())) continue;
                if (s.getKey().equals(removed.getKey())) continue;
                if ((s.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) summary = s;
                else children++;
            }
            if (summary != null && children == 0) cancelNotification(summary.getKey());
        } catch (Exception ignored) {}
    }

    static void ensureChannel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(ALERT_CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(ALERT_CHANNEL,
                    "پیامک‌های سالم (AM MESSAGE)", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("وقتی حالت کاملاً بی‌صدا روشن است، فقط برای پیامک‌های غیرتبلیغاتی صدا پخش می‌شود.");
            nm.createNotificationChannel(ch);
        }
    }

    /** In silent mode the SMS app is muted; we sound an alert only for real messages. */
    private void alert(String sender, String text, PendingIntent open) {
        try {
            ensureChannel(this);
            Notification.Builder b = new Notification.Builder(this, ALERT_CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle(sender.isEmpty() ? "پیامک جدید" : sender)
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setCategory(Notification.CATEGORY_MESSAGE)
                    .setAutoCancel(true)
                    .setTimeoutAfter(15000);
            if (open != null) b.setContentIntent(open);
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.notify((int) (System.currentTimeMillis() & 0x7fffffff), b.build());
        } catch (Exception ignored) {}
    }
}
