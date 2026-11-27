package ir.smsguard;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.provider.Telephony;

/** Helpers for temporarily becoming the default SMS app (needed to really delete messages). */
final class SmsRole {
    private SmsRole() {}

    static final String FALLBACK_PKG = "com.google.android.apps.messaging";

    static boolean isDefault(Context c) {
        try {
            if (c.getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(c))) return true;
        } catch (Exception ignored) {}
        try {
            if (Build.VERSION.SDK_INT >= 29)
                return c.getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_SMS);
        } catch (Exception ignored) {}
        return false;
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("guard", Context.MODE_PRIVATE);
    }

    /** Remembers which SMS app was the default before we took over. */
    static void rememberPrevious(Context c) {
        String cur = null;
        try { cur = Telephony.Sms.getDefaultSmsPackage(c); } catch (Exception ignored) {}
        if (cur != null && !cur.equals(c.getPackageName()))
            sp(c).edit().putString("prev_sms_pkg", cur).apply();
    }

    static String previous(Context c) {
        return sp(c).getString("prev_sms_pkg", FALLBACK_PKG);
    }

    static void request(Activity a, int code) {
        rememberPrevious(a);
        Intent i;
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager rm = a.getSystemService(RoleManager.class);
            i = rm.createRequestRoleIntent(RoleManager.ROLE_SMS);
        } else {
            i = new Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT);
            i.putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, a.getPackageName());
        }
        a.startActivityForResult(i, code);
    }

    /** Opens the previous SMS app; it will offer to become the default again. */
    static void restore(Activity a) {
        String pkg = previous(a);
        if (Build.VERSION.SDK_INT < 29) {
            Intent i = new Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT);
            i.putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, pkg);
            try { a.startActivity(i); return; } catch (Exception ignored) {}
        }
        Intent launch = a.getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) {
            try { a.startActivity(launch); return; } catch (Exception ignored) {}
        }
        openDefaultAppsSettings(a);
    }

    static void openDefaultAppsSettings(Activity a) {
        try { a.startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)); }
        catch (Exception e) {
            try { a.startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {}
        }
    }

    static String diagnostics(Context c) {
        StringBuilder b = new StringBuilder();
        b.append("Android ").append(Build.VERSION.SDK_INT);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = c.getSystemService(RoleManager.class);
                b.append(" • available=").append(rm.isRoleAvailable(RoleManager.ROLE_SMS));
                b.append(" • held=").append(rm.isRoleHeld(RoleManager.ROLE_SMS));
            }
        } catch (Exception e) { b.append(" • rm=").append(e.getClass().getSimpleName()); }
        try { b.append(" • default=").append(Telephony.Sms.getDefaultSmsPackage(c)); } catch (Exception ignored) {}
        b.append(" • readSms=").append(c.checkSelfPermission(android.Manifest.permission.READ_SMS)
                == android.content.pm.PackageManager.PERMISSION_GRANTED);
        return b.toString();
    }

    /** Contact name for a phone number, or null (needs READ_CONTACTS). */
    static String contactName(Context c, String number) {
        if (number == null || number.isEmpty()) return null;
        if (c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return null;
        Uri u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
        try (Cursor cur = c.getContentResolver().query(u,
                new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Exception ignored) {}
        return null;
    }
}
