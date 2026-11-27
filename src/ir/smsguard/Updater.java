package ir.smsguard;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * In-app updates from GitHub Releases. The only network traffic AM MESSAGE ever makes:
 * it reads the latest release of the project on GitHub and, if you agree, downloads the APK.
 * Before installing, the download is checked twice: its SHA-256 must match the one GitHub
 * published, and it must be signed with the same key as the installed app.
 */
final class Updater {
    private Updater() {}

    static final String REPO = "cy33r/AM-MESSAGE";
    static final String REPO_URL = "https://github.com/" + REPO;
    static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    static final String OPT_NO_AUTO = "no_auto_update";

    static final class Release {
        String tag, version, notes, apkUrl, apkName, sha256, shaUrl, page;
        long size;
    }

    interface Progress { void on(String step, int percent); }

    // ---------- versions ----------
    static String currentVersion(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }

    static int[] parse(String v) {
        if (v == null) return new int[]{0, 0, 0};
        v = v.trim();
        if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        String[] p = v.split("[^0-9]+");
        int[] out = new int[3];
        int k = 0;
        for (String s : p) {
            if (s.isEmpty()) continue;
            if (k >= 3) break;
            try { out[k++] = Integer.parseInt(s); } catch (Exception ignored) {}
        }
        return out;
    }

    static boolean newer(String remote, String local) {
        int[] a = parse(remote), b = parse(local);
        for (int i = 0; i < 3; i++) if (a[i] != b[i]) return a[i] > b[i];
        return false;
    }

    // ---------- signature ----------
    static String sha256Hex(byte[] data) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(data);
            return hex(d);
        } catch (Exception e) { return ""; }
    }

    static String hex(byte[] d) {
        StringBuilder b = new StringBuilder();
        for (byte x : d) b.append(String.format(Locale.US, "%02x", x));
        return b.toString();
    }

    /** "06:96:1B:..." style, for showing to people. */
    static String pretty(String hex) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i + 1 < hex.length(); i += 2) {
            if (b.length() > 0) b.append(':');
            b.append(hex.substring(i, i + 2).toUpperCase(Locale.US));
        }
        return b.toString();
    }

    private static Signature[] signers(PackageInfo pi) {
        if (pi == null || pi.signingInfo == null) return new Signature[0];
        return pi.signingInfo.hasMultipleSigners() ? pi.signingInfo.getApkContentsSigners()
                : pi.signingInfo.getSigningCertificateHistory();
    }

    static String ownCertSha256(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(),
                    PackageManager.GET_SIGNING_CERTIFICATES);
            Signature[] s = signers(pi);
            return s.length == 0 ? "" : sha256Hex(s[s.length - 1].toByteArray());
        } catch (Exception e) { return ""; }
    }

    static String apkCertSha256(Context c, File apk) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(),
                    PackageManager.GET_SIGNING_CERTIFICATES);
            if (pi == null || !c.getPackageName().equals(pi.packageName)) return "";
            Signature[] s = signers(pi);
            return s.length == 0 ? "" : sha256Hex(s[s.length - 1].toByteArray());
        } catch (Exception e) { return ""; }
    }

    // ---------- network ----------
    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setInstanceFollowRedirects(true);
        h.setRequestProperty("User-Agent", "AM-MESSAGE-Updater");
        h.setRequestProperty("Accept", "application/vnd.github+json");
        return h;
    }

    private static String readText(String url) throws Exception {
        HttpURLConnection h = open(url);
        try {
            int code = h.getResponseCode();
            if (code == 404) return null;
            if (code != 200) throw new Exception("HTTP " + code);
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
                return bo.toString("UTF-8");
            }
        } finally { h.disconnect(); }
    }

    /** Returns the latest release, or null if the project has no release yet. Runs on a background thread. */
    static Release latest() throws Exception {
        String json = readText(API);
        if (json == null) return null;
        JSONObject o = new JSONObject(json);
        Release r = new Release();
        r.tag = o.optString("tag_name");
        r.version = r.tag.startsWith("v") ? r.tag.substring(1) : r.tag;
        r.notes = o.optString("body", "");
        r.page = o.optString("html_url", REPO_URL + "/releases");
        JSONArray as = o.optJSONArray("assets");
        if (as != null) {
            for (int i = 0; i < as.length(); i++) {
                JSONObject a = as.getJSONObject(i);
                String name = a.optString("name");
                if (name.endsWith(".apk") && r.apkUrl == null) {
                    r.apkName = name;
                    r.apkUrl = a.optString("browser_download_url");
                    r.size = a.optLong("size");
                    String dg = a.optString("digest", "");
                    if (dg.startsWith("sha256:")) r.sha256 = dg.substring(7).toLowerCase(Locale.US);
                }
            }
            for (int i = 0; i < as.length(); i++) {
                JSONObject a = as.getJSONObject(i);
                if (r.apkName != null && a.optString("name").equals(r.apkName + ".sha256"))
                    r.shaUrl = a.optString("browser_download_url");
            }
        }
        if (r.sha256 == null && r.shaUrl != null) {
            String t = readText(r.shaUrl);
            if (t != null) {
                String first = t.trim().split("\\s+")[0].toLowerCase(Locale.US);
                if (first.matches("[0-9a-f]{64}")) r.sha256 = first;
            }
        }
        return r;
    }

    static File download(Context c, Release r, Progress p) throws Exception {
        File dir = new File(c.getCacheDir(), "update");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
            f.delete();
        File out = new File(dir, "AM-MESSAGE-" + r.version + ".apk");
        HttpURLConnection h = open(r.apkUrl);
        h.setRequestProperty("Accept", "application/octet-stream");
        try {
            int code = h.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            long total = h.getContentLengthLong() > 0 ? h.getContentLengthLong() : r.size;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = h.getInputStream(); OutputStream os = new FileOutputStream(out)) {
                byte[] buf = new byte[16384];
                long done = 0;
                int rd, last = -1;
                while ((rd = in.read(buf)) > 0) {
                    os.write(buf, 0, rd);
                    md.update(buf, 0, rd);
                    done += rd;
                    int pct = total > 0 ? (int) (done * 100 / total) : -1;
                    if (pct != last) { last = pct; p.on("download", pct); }
                }
            }
            String got = hex(md.digest());
            if (r.sha256 == null) throw new Exception("NO_HASH");
            if (!got.equals(r.sha256)) throw new Exception("BAD_HASH");
            p.on("hash_ok", 100);
            String own = ownCertSha256(c), theirs = apkCertSha256(c, out);
            if (own.isEmpty() || !own.equals(theirs)) throw new Exception("BAD_SIGNATURE");
            p.on("sig_ok", 100);
            return out;
        } finally { h.disconnect(); }
    }

    static boolean canInstall(Context c) {
        return c.getPackageManager().canRequestPackageInstalls();
    }

    /** Hands the verified APK to Android's installer. Android shows its own confirmation. */
    static void install(Context c, File apk) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31)
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(params);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (OutputStream os = s.openWrite("base.apk", 0, apk.length());
                 InputStream in = new FileInputStream(apk)) {
                byte[] buf = new byte[65536];
                int r;
                while ((r = in.read(buf)) > 0) os.write(buf, 0, r);
                s.fsync(os);
            }
            Intent cb = new Intent(c, UpdateReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pend = PendingIntent.getBroadcast(c, id, cb, flags);
            s.commit(pend.getIntentSender());
        }
    }

    // ---------- automatic check (once a day) ----------
    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("guard", Context.MODE_PRIVATE); }

    static boolean autoEnabled(Context c) { return !sp(c).getBoolean(OPT_NO_AUTO, false); }
    static void setAuto(Context c, boolean on) { sp(c).edit().putBoolean(OPT_NO_AUTO, !on).apply(); }

    static String knownNewer(Context c) {
        String v = sp(c).getString("latest_version", null);
        return v != null && newer(v, currentVersion(c)) ? v : null;
    }

    interface Done { void on(Release r); }

    static void autoCheck(Context c, Done done) {
        if (!autoEnabled(c)) return;
        long last = sp(c).getLong("last_update_check", 0);
        if (System.currentTimeMillis() - last < 20L * 3600 * 1000) return;
        new Thread(() -> {
            try {
                Release r = latest();
                sp(c).edit().putLong("last_update_check", System.currentTimeMillis())
                        .putString("latest_version", r == null ? null : r.version).apply();
                if (r != null && newer(r.version, currentVersion(c))) done.on(r);
            } catch (Exception ignored) {}
        }).start();
    }

    static void remember(Context c, Release r) {
        sp(c).edit().putLong("last_update_check", System.currentTimeMillis())
                .putString("latest_version", r == null ? null : r.version).apply();
    }

    static String sizeText(long bytes) {
        if (bytes <= 0) return "";
        double mb = bytes / 1024.0 / 1024.0;
        return String.format(Locale.US, "%.1f MB", mb);
    }

    static boolean checkHashLocally(File f, String sha) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16384];
            int r;
            while ((r = in.read(buf)) > 0) md.update(buf, 0, r);
            return hex(md.digest()).equals(sha);
        } catch (Exception e) { return false; }
    }

    static String utf8(byte[] b) { return new String(b, StandardCharsets.UTF_8); }
}
