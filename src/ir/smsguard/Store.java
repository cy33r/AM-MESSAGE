package ir.smsguard;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Settings, rule lists and the log of filtered messages. */
public final class Store {

    public static final String KEYWORDS = "keywords";
    public static final String SAFE = "safe";
    public static final String PREFIXES = "prefixes";
    public static final String ALLOWED = "allowed";
    public static final String BLOCKED = "blocked";

    public static final String OPT_ENABLED = "enabled";
    public static final String OPT_MARK_READ = "mark_read";
    public static final String OPT_TRUST_NAMED = "trust_named";
    public static final String OPT_SILENT_MODE = "silent_mode";
    public static final String OPT_DELETE = "delete_if_possible";

    private static final int MAX_LOG = 1000;
    private static final Object LOCK = new Object();

    static final List<String> DEFAULT_KEYWORDS = Arrays.asList(
            "لغو11", "جشنواره", "قرعه کشی", "حراج", "تخفیف", "کد تخفیف",
            "شارژ رایگان", "اینترنت رایگان", "ثبت نام کنید", "کلیک کنید",
            "عضو شوید", "فرصت محدود", "بن خرید");
    static final List<String> DEFAULT_SAFE = Arrays.asList(
            "رمز", "کد تایید", "کد ورود", "کد یکبار", "کد فعال", "کد امنیتی",
            "code", "otp", "واریز", "برداشت", "مانده", "موجودی");

    private final Context ctx;
    private final SharedPreferences sp;

    public Store(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("guard", Context.MODE_PRIVATE);
        if (!sp.getBoolean("initialized", false)) {
            sp.edit()
              .putString(KEYWORDS, new JSONArray(DEFAULT_KEYWORDS).toString())
              .putString(SAFE, new JSONArray(DEFAULT_SAFE).toString())
              .putString(PREFIXES, "[]")
              .putString(ALLOWED, "[]")
              .putBoolean(OPT_ENABLED, true)
              .putBoolean(OPT_MARK_READ, true)
              .putBoolean(OPT_TRUST_NAMED, true)
              .putBoolean(OPT_SILENT_MODE, false)
              .putBoolean(OPT_DELETE, false)
              .putBoolean("initialized", true)
              .apply();
        }
    }

    // ---------- lists ----------
    public List<String> list(String name) {
        ArrayList<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString(name, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) {}
        return out;
    }

    public void saveList(String name, List<String> items) {
        sp.edit().putString(name, new JSONArray(items).toString()).apply();
    }

    /** Adds several items at once; returns how many were new. */
    public int addAll(String name, List<String> items) {
        int added = 0;
        for (String it : items) if (addTo(name, it)) added++;
        return added;
    }

    public boolean addTo(String name, String item) {
        item = item.trim();
        if (item.isEmpty()) return false;
        // A number can't be both blocked and allowed.
        if (BLOCKED.equals(name)) removeMatching(ALLOWED, item);
        else if (ALLOWED.equals(name)) removeMatching(BLOCKED, item);
        List<String> l = list(name);
        String n = Rules.normalize(item);
        for (String s : l) if (Rules.normalize(s).equals(n)) return false;
        l.add(0, item);
        saveList(name, l);
        return true;
    }

    private void removeMatching(String name, String sender) {
        List<String> l = list(name), keep = new ArrayList<>();
        java.util.List<String> one = new ArrayList<>();
        for (String s : l) {
            one.clear(); one.add(s);
            if (!Rules.senderIn(sender, one)) keep.add(s);
        }
        if (keep.size() != l.size()) saveList(name, keep);
    }

    public void removeFrom(String name, String item) {
        List<String> l = list(name);
        l.remove(item);
        saveList(name, l);
    }

    public void resetDefaults(String name) {
        if (KEYWORDS.equals(name)) saveList(name, DEFAULT_KEYWORDS);
        else if (SAFE.equals(name)) saveList(name, DEFAULT_SAFE);
    }

    // ---------- options ----------
    public boolean opt(String key) { return sp.getBoolean(key, false); }
    public void setOpt(String key, boolean v) { sp.edit().putBoolean(key, v).apply(); }

    public Rules.Verdict check(CharSequence sender, CharSequence text) {
        return Rules.check(sender, text, list(KEYWORDS), list(SAFE), list(PREFIXES),
                list(ALLOWED), list(BLOCKED), opt(OPT_TRUST_NAMED));
    }

    // ---------- stats ----------
    private static String today() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    public int blockedToday() {
        return today().equals(sp.getString("day", "")) ? sp.getInt("day_count", 0) : 0;
    }

    public int blockedTotal() { return sp.getInt("total", 0); }

    public void resetStats() {
        sp.edit().putString("day", today()).putInt("day_count", 0).putInt("total", 0).apply();
    }

    private void bumpStats() {
        String t = today();
        int dc = t.equals(sp.getString("day", "")) ? sp.getInt("day_count", 0) : 0;
        sp.edit().putString("day", t).putInt("day_count", dc + 1)
          .putInt("total", sp.getInt("total", 0) + 1).apply();
    }

    // ---------- log ----------
    public static final class Entry {
        public long time; public String sender, text, reason, pkg;
    }

    private File logFile() { return new File(ctx.getFilesDir(), "log.json"); }

    private JSONArray readLogArray() {
        File f = logFile();
        if (!f.exists()) return new JSONArray();
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int off = 0, r;
            while (off < b.length && (r = in.read(b, off, b.length - off)) > 0) off += r;
            return new JSONArray(new String(b, 0, off, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void writeLogArray(JSONArray a) {
        File tmp = new File(ctx.getFilesDir(), "log.json.tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(a.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { return; }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(logFile());
    }

    public void log(String sender, String text, String reason, String pkg) {
        synchronized (LOCK) {
            JSONArray old = readLogArray();
            JSONArray a = new JSONArray();
            try {
                JSONObject o = new JSONObject();
                o.put("t", System.currentTimeMillis());
                o.put("s", sender == null ? "" : sender);
                o.put("x", text == null ? "" : text);
                o.put("r", reason == null ? "" : reason);
                o.put("p", pkg == null ? "" : pkg);
                a.put(o);
                for (int i = 0; i < old.length() && a.length() < MAX_LOG; i++) a.put(old.get(i));
            } catch (Exception ignored) {}
            writeLogArray(a);
            bumpStats();
        }
    }

    /** Adds many entries at once (used by the inbox cleanup). Skips ones already in the log. */
    public void logBatch(List<Entry> entries) {
        synchronized (LOCK) {
            JSONArray old = readLogArray();
            java.util.HashSet<String> have = new java.util.HashSet<>();
            java.util.HashSet<Long> times = new java.util.HashSet<>();
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.optJSONObject(i);
                if (o == null) continue;
                have.add(o.optString("s") + "\u0001" + o.optString("x"));
                times.add(o.optLong("t"));
            }
            JSONArray a = new JSONArray();
            try {
                for (Entry e : entries) {
                    if (a.length() >= MAX_LOG) break;
                    if (have.contains(e.sender + "\u0001" + e.text)) continue;
                    long t = e.time;
                    while (times.contains(t)) t++;
                    times.add(t);
                    JSONObject o = new JSONObject();
                    o.put("t", t); o.put("s", e.sender); o.put("x", e.text);
                    o.put("r", e.reason); o.put("p", e.pkg == null ? "" : e.pkg);
                    a.put(o);
                }
                for (int i = 0; i < old.length() && a.length() < MAX_LOG; i++) a.put(old.get(i));
            } catch (Exception ignored) {}
            // keep newest first
            ArrayList<JSONObject> all = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) all.add(o); }
            java.util.Collections.sort(all, (x, y) -> Long.compare(y.optLong("t"), x.optLong("t")));
            writeLogArray(new JSONArray(all));
        }
    }

    public List<Entry> readLog() {
        ArrayList<Entry> out = new ArrayList<>();
        synchronized (LOCK) {
            JSONArray a = readLogArray();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                Entry e = new Entry();
                e.time = o.optLong("t"); e.sender = o.optString("s"); e.text = o.optString("x");
                e.reason = o.optString("r"); e.pkg = o.optString("p");
                out.add(e);
            }
        }
        return out;
    }

    public void removeLog(long time) {
        synchronized (LOCK) {
            JSONArray a = readLogArray(), b = new JSONArray();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && o.optLong("t") != time) b.put(o);
            }
            writeLogArray(b);
        }
    }

    public void clearLog() {
        synchronized (LOCK) { writeLogArray(new JSONArray()); }
    }
}
