package ir.smsguard;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Only used while this app is (temporarily) the default SMS app. Every incoming SMS
 * is saved into the phone's message store so nothing is lost — except ads, which are
 * dropped and kept in this app's log instead.
 */
public class SmsReceiver extends BroadcastReceiver {

    @Override public void onReceive(Context c, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_DELIVER_ACTION.equals(intent.getAction())) return;
        SmsMessage[] parts;
        try { parts = Telephony.Sms.Intents.getMessagesFromIntent(intent); }
        catch (Exception e) { return; }
        if (parts == null || parts.length == 0) return;

        Map<String, StringBuilder> bodies = new LinkedHashMap<>();
        Map<String, SmsMessage> first = new LinkedHashMap<>();
        for (SmsMessage m : parts) {
            if (m == null) continue;
            String addr = m.getDisplayOriginatingAddress();
            if (addr == null) addr = "";
            StringBuilder sb = bodies.get(addr);
            if (sb == null) { sb = new StringBuilder(); bodies.put(addr, sb); first.put(addr, m); }
            String b = m.getDisplayMessageBody();
            if (b != null) sb.append(b);
        }

        Store store = new Store(c);
        int sub = intent.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX",
                intent.getIntExtra("subscription", -1));
        for (Map.Entry<String, StringBuilder> e : bodies.entrySet()) {
            String addr = e.getKey();
            String body = e.getValue().toString();
            SmsMessage m = first.get(addr);
            String name = SmsRole.contactName(c, addr);
            Rules.Verdict v = store.opt(Store.OPT_ENABLED)
                    ? store.check(name != null ? name : addr, body)
                    : new Rules.Verdict(false, "");
            if (v.spam) {
                store.log(addr, body, v.reason + " (دریافت نشد)", c.getPackageName());
                continue;
            }
            try {
                ContentValues cv = new ContentValues();
                cv.put(Telephony.Sms.ADDRESS, addr);
                cv.put(Telephony.Sms.BODY, body);
                cv.put(Telephony.Sms.DATE, System.currentTimeMillis());
                if (m != null) {
                    cv.put(Telephony.Sms.DATE_SENT, m.getTimestampMillis());
                    cv.put(Telephony.Sms.PROTOCOL, m.getProtocolIdentifier());
                    if (m.getServiceCenterAddress() != null)
                        cv.put(Telephony.Sms.SERVICE_CENTER, m.getServiceCenterAddress());
                }
                cv.put(Telephony.Sms.READ, 0);
                cv.put(Telephony.Sms.SEEN, 0);
                if (sub >= 0) cv.put(Telephony.Sms.SUBSCRIPTION_ID, sub);
                c.getContentResolver().insert(Telephony.Sms.Inbox.CONTENT_URI, cv);
            } catch (Exception ignored) {}
            notifyMessage(c, name != null ? name : addr, body);
        }
    }

    private static void notifyMessage(Context c, String from, String body) {
        try {
            GuardService.ensureChannel(c);
            Intent open = new Intent(c, CleanActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, 1, open,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new Notification.Builder(c, GuardService.ALERT_CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle(from)
                    .setContentText(body)
                    .setStyle(new Notification.BigTextStyle().bigText(body
                            + "\n\n(برای جواب دادن، برنامه پیامک اصلی را دوباره پیش‌فرض کن)"))
                    .setCategory(Notification.CATEGORY_MESSAGE)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            c.getSystemService(NotificationManager.class)
                    .notify((int) (System.nanoTime() & 0x7fffffff), n);
        } catch (Exception ignored) {}
    }
}
