package ir.smsguard;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Telephony;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Really deletes ad messages from the phone's SMS store. Android only lets the default
 * SMS app delete messages, so this screen makes the app the default for a few minutes,
 * deletes the selected ads, then hands the default back to the user's own SMS app.
 */
public class CleanActivity extends Activity {

    private static final int REQ_ROLE = 11, REQ_PERMS = 12;

    static final class Item {
        long id, date; String addr, shown, body, reason; boolean checked = true;
    }

    private Store store;
    private LinearLayout root, top;
    private ListView listView;
    private final List<Item> items = new ArrayList<>();
    private boolean scanned, scanning, deleting;
    private int deletedCount = -1;
    private String roleError;
    private int scannedTotal;
    private String scanError;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        setTitle("پاکسازی صندوق پیامک");
        Ui.init(this);
        Ui.styleWindow(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int p = Ui.dp(this, 14);
        root.setPadding(p, p, p, p);
        top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));
        listView = new ListView(this);
        listView.setDivider(new android.graphics.drawable.ColorDrawable(Ui.LINE));
        listView.setDividerHeight(1);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, pos, id) -> {
            Item it = items.get(pos);
            it.checked = !it.checked;
            adapter.notifyDataSetChanged();
            build();
        });
        root.addView(listView, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets bi = ins.getInsets(android.view.WindowInsets.Type.systemBars());
            int pp = Ui.dp(this, 14);
            v.setPadding(pp, bi.top + pp, pp, bi.bottom + pp);
            return ins;
        });
    }

    @Override protected void onResume() { super.onResume(); build(); }

    private TextView title(LinearLayout c, String s) {
        return Ui.add(c, Ui.tv(this, s, 18, Ui.TEXT, true), c.getChildCount() == 0 ? 0 : 6);
    }

    private TextView text(LinearLayout c, String s, float sp, int color) {
        return Ui.add(c, Ui.tv(this, s, sp, color, false), 6);
    }

    private TextView btn(LinearLayout c, String label, boolean filled, View.OnClickListener l) {
        return Ui.button(c, label, 0, filled ? Ui.FILLED : Ui.TONAL, l);
    }

    private int checkedCount() {
        int n = 0;
        for (Item i : items) if (i.checked) n++;
        return n;
    }

    private void build() {
        top.removeAllViews();
        build0();
        if (top.getChildCount() > 0 && top.getChildAt(0) instanceof LinearLayout) {
            String d = "وضعیت: " + SmsRole.diagnostics(this);
            if (scanned) d += " • بررسی‌شده=" + scannedTotal + " • پیداشده=" + items.size();
            if (scanError != null) d += " • خطای خواندن: " + scanError;
            text((LinearLayout) top.getChildAt(0), d, 11, Ui.MUTED);
        }
    }

    private void build0() {
        boolean def = SmsRole.isDefault(this);
        LinearLayout c = Ui.card(top);
        listView.setVisibility(def && scanned && deletedCount < 0 && !items.isEmpty() ? View.VISIBLE : View.GONE);

        if (!def) {
            if (deletedCount >= 0) {
                TextView t = title(c, "✅ تمام شد");
                t.setTextColor(Ui.OK);
                text(c, Ui.fa(deletedCount) + " پیامک تبلیغاتی پاک شد و برنامه پیامک اصلی برگشت. متن پیامک‌های پاک‌شده در «پیامک‌های فیلترشده» هست.", 14, Ui.TEXT);
                btn(c, "بستن", true, v -> finish());
                return;
            }
            title(c, "پاک کردن واقعی پیامک‌های تبلیغاتی");
            text(c, "اندروید فقط به «برنامه پیامک پیش‌فرض» اجازه می‌دهد پیامک پاک کند. برای همین:\n\n"
                    + "۱. AM MESSAGE چند دقیقه برنامه پیش‌فرض می‌شود.\n"
                    + "۲. پیامک‌های تبلیغاتی را پیدا می‌کند و قبل از پاک کردن، فهرستشان را نشانت می‌دهد.\n"
                    + "۳. بعد برنامه پیامک خودت را دوباره پیش‌فرض می‌کنی.\n\n"
                    + "پیامک‌های دیگر دست نمی‌خورند. پیامک‌هایی که در همین چند دقیقه برسند هم ذخیره می‌شوند. فقط پیام تصویری (MMS) در این فاصله دریافت نمی‌شود.", 14, Ui.TEXT);
            btn(c, "۱) شروع", true, v -> {
                try { SmsRole.request(this, REQ_ROLE); }
                catch (Exception e) { roleError = "خطا: " + e.getClass().getSimpleName(); build(); }
            });
            text(c, "در پنجره‌ای که باز می‌شود «AM MESSAGE» را انتخاب کن و «تنظیم به‌عنوان پیش‌فرض» را بزن.", 13, Ui.MUTED);
            if (roleError != null) {
                LinearLayout f = Ui.card(top);
                TextView ft = title(f, "اندروید پنجره را نشان نداد — راه دستی:");
                ft.setTextColor(Ui.DANGER);
                text(f, "۱. دکمه پایین را بزن تا «برنامه‌های پیش‌فرض» باز شود.\n"
                        + "۲. «برنامه پیامک» (SMS app) را بزن.\n"
                        + "۳. «AM MESSAGE» را انتخاب کن.\n"
                        + "۴. به اینجا برگرد.\n\n"
                        + "اگر AM MESSAGE در آن فهرست نبود یا خاکستری بود: در «اطلاعات برنامه» AM MESSAGE، سه‌نقطه ⋮ ← «اجازه دادن به تنظیمات محدودشده» را دوباره بزن (بعد از به‌روزرسانی برنامه ممکن است دوباره لازم شود).", 14, Ui.TEXT);
                btn(f, "باز کردن «برنامه‌های پیش‌فرض»", true, v -> SmsRole.openDefaultAppsSettings(this));
                btn(f, "باز کردن «اطلاعات برنامه»", false, v -> {
                    try { startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) {}
                });
                text(f, "جزئیات فنی (اگر باز هم نشد، از این قسمت عکس بگیر و بفرست): " + roleError
                        + " • " + SmsRole.diagnostics(this), 11, Ui.MUTED);
            }
            return;
        }

        if (deletedCount >= 0) {
            TextView t = title(c, "✅ " + Ui.fa(deletedCount) + " پیامک پاک شد");
            t.setTextColor(Ui.OK);
            text(c, "حالا برنامه پیامک خودت را برگردان. در برنامه‌ای که باز می‌شود، پیشنهاد «تنظیم به‌عنوان برنامه پیش‌فرض» را قبول کن.", 14, Ui.TEXT);
            restoreButtons(c, true);
            return;
        }
        if (scanning || deleting) {
            title(c, scanning ? "در حال گشتن پیامک‌ها…" : "در حال پاک کردن…");
            ProgressBar pb = new ProgressBar(this);
            c.addView(pb);
            return;
        }
        if (!scanned) {
            title(c, "✅ آماده");
            text(c, "AM MESSAGE الان برنامه پیش‌فرض است. حالا پیامک‌های تبلیغاتی صندوق را پیدا کن.", 14, Ui.TEXT);
            btn(c, "۲) پیدا کردن پیامک‌های تبلیغاتی", true, v -> startScan());
            restoreButtons(c, false);
            return;
        }
        if (items.isEmpty()) {
            title(c, "پیامک تبلیغاتی‌ای پیدا نشد");
            text(c, Ui.fa(scannedTotal) + " پیامک صندوق بررسی شد. با قانون‌های فعلی هیچ‌کدام تبلیغاتی تشخیص داده نشد.", 14, Ui.TEXT);
            btn(c, "دوباره بگرد", false, v -> startScan());
            restoreButtons(c, true);
            return;
        }
        title(c, Ui.fa(items.size()) + " پیامک تبلیغاتی پیدا شد");
        text(c, "روی هر پیامکی که نمی‌خواهی پاک شود بزن تا تیکش برداشته شود.", 13, Ui.MUTED);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        c.addView(row, new LinearLayout.LayoutParams(-1, -2));
        halfButton(row, "انتخاب همه", v -> { for (Item i : items) i.checked = true; adapter.notifyDataSetChanged(); build(); });
        halfButton(row, "هیچ‌کدام", v -> { for (Item i : items) i.checked = false; adapter.notifyDataSetChanged(); build(); });
        int n = checkedCount();
        btn(c, "۳) پاک کردن " + Ui.fa(n) + " پیامک", true, v -> {
            if (checkedCount() == 0) return;
            new AlertDialog.Builder(this)
                    .setTitle("پاک شوند؟")
                    .setMessage(Ui.fa(checkedCount()) + " پیامک برای همیشه از برنامه پیامک پاک می‌شود. متنشان در «پیامک‌های فیلترشده» می‌ماند.")
                    .setPositiveButton("پاک کن", (d, w) -> startDelete())
                    .setNegativeButton("نه", null).show();
        });
    }

    private void halfButton(LinearLayout row, String label, View.OnClickListener l) {
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMarginEnd(Ui.dp(this, 4));
        row.addView(holder, lp);
        btn(holder, label, false, l);
    }

    private void restoreButtons(LinearLayout c, boolean primary) {
        String prev = SmsRole.previous(this);
        String label = prev.contains("samsung") ? "برگرداندن پیام‌های سامسونگ"
                : prev.contains("google") ? "برگرداندن Google Messages" : "برگرداندن برنامه پیامک اصلی";
        btn(c, (primary ? "۴) " : "") + label, primary, v -> SmsRole.restore(this));
        btn(c, "اگر نشد: باز کردن «برنامه‌های پیش‌فرض» در تنظیمات", false,
                v -> SmsRole.openDefaultAppsSettings(this));
    }

    @Override protected void onActivityResult(int req, int res, android.content.Intent data) {
        if (req == REQ_ROLE) {
            roleError = SmsRole.isDefault(this) ? null : "نتیجه=" + res;
            build();
        }
    }

    private boolean has(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    private void startScan() {
        List<String> need = new ArrayList<>();
        if (!has(Manifest.permission.READ_SMS)) need.add(Manifest.permission.READ_SMS);
        if (store.opt(Store.OPT_TRUST_NAMED) && !has(Manifest.permission.READ_CONTACTS))
            need.add(Manifest.permission.READ_CONTACTS);
        if (!need.isEmpty()) { requestPermissions(need.toArray(new String[0]), REQ_PERMS); return; }
        scan();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code != REQ_PERMS) return;
        if (!has(Manifest.permission.READ_SMS)) {
            new AlertDialog.Builder(this).setMessage("بدون اجازه خواندن پیامک نمی‌شود تبلیغ‌ها را پیدا کرد.")
                    .setPositiveButton("باشه", null).show();
            return;
        }
        scan();
    }

    private void scan() {
        scanning = true;
        build();
        new Thread(() -> {
            List<Item> found = new ArrayList<>();
            Map<String, String> names = new HashMap<>();
            int[] total = {0};
            String[] err = {null};
            ContentResolver cr = getContentResolver();
            try (Cursor cur = cr.query(Telephony.Sms.Inbox.CONTENT_URI,
                    new String[]{Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE},
                    null, null, Telephony.Sms.DATE + " DESC")) {
                if (cur == null) err[0] = "cursor=null";
                if (cur != null) while (cur.moveToNext()) {
                    total[0]++;
                    String addr = cur.getString(1);
                    String body = cur.getString(2);
                    if (body == null) continue;
                    if (addr == null) addr = "";
                    String name;
                    if (names.containsKey(addr)) name = names.get(addr);
                    else { name = SmsRole.contactName(this, addr); names.put(addr, name); }
                    Rules.Verdict v = store.check(name != null ? name : addr, body);
                    if (!v.spam) continue;
                    Item it = new Item();
                    it.id = cur.getLong(0); it.addr = addr; it.body = body;
                    it.date = cur.getLong(3); it.reason = v.reason;
                    it.shown = name != null ? name : addr;
                    found.add(it);
                }
            } catch (Exception ex) { err[0] = ex.getClass().getSimpleName() + ": " + ex.getMessage(); }
            ui.post(() -> {
                scannedTotal = total[0]; scanError = err[0];
                items.clear(); items.addAll(found);
                scanning = false; scanned = true;
                adapter.notifyDataSetChanged();
                build();
            });
        }).start();
    }

    private void startDelete() {
        deleting = true;
        build();
        List<Item> chosen = new ArrayList<>();
        for (Item i : items) if (i.checked) chosen.add(i);
        new Thread(() -> {
            int total = 0;
            ContentResolver cr = getContentResolver();
            List<Store.Entry> logged = new ArrayList<>();
            for (int s = 0; s < chosen.size(); s += 300) {
                List<Item> part = chosen.subList(s, Math.min(chosen.size(), s + 300));
                StringBuilder ids = new StringBuilder();
                for (Item i : part) { if (ids.length() > 0) ids.append(','); ids.append(i.id); }
                try {
                    total += cr.delete(Telephony.Sms.CONTENT_URI, Telephony.Sms._ID + " IN (" + ids + ")", null);
                } catch (Exception ignored) {}
            }
            for (Item i : chosen) {
                Store.Entry e = new Store.Entry();
                e.time = i.date; e.sender = i.addr; e.text = i.body;
                e.reason = "پاک شد • " + i.reason; e.pkg = "";
                logged.add(e);
            }
            if (total > 0) store.logBatch(logged);
            final int t = total;
            ui.post(() -> {
                deleting = false; deletedCount = t;
                items.clear(); adapter.notifyDataSetChanged();
                build();
            });
        }).start();
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int p) { return items.get(p); }
        @Override public long getItemId(int p) { return items.get(p).id; }

        @Override public View getView(int pos, View v, ViewGroup parent) {
            Holder h;
            if (v == null) {
                LinearLayout row = new LinearLayout(CleanActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.TOP);
                int p = Ui.dp(CleanActivity.this, 10);
                row.setPadding(p, p, p, p);
                row.setBackgroundColor(Ui.SURFACE);
                h = new Holder();
                h.cb = new CheckBox(CleanActivity.this);
                h.cb.setClickable(false);
                h.cb.setFocusable(false);
                row.addView(h.cb);
                LinearLayout txt = new LinearLayout(CleanActivity.this);
                txt.setOrientation(LinearLayout.VERTICAL);
                row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
                h.from = new TextView(CleanActivity.this);
                h.from.setTypeface(Ui.BOLD);
                h.from.setTextColor(Ui.TEXT);
                h.from.setTextSize(14);
                h.from.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
                txt.addView(h.from);
                h.meta = new TextView(CleanActivity.this);
                h.meta.setTextColor(Ui.PRIMARY);
                h.meta.setTextSize(12); h.meta.setTypeface(Ui.REG);
                txt.addView(h.meta);
                h.body = new TextView(CleanActivity.this);
                h.body.setTextColor(Ui.TEXT);
                h.body.setTextSize(13); h.body.setTypeface(Ui.REG); h.body.setTextColor(Ui.MUTED);
                h.body.setMaxLines(3);
                h.body.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
                txt.addView(h.body);
                v = row;
                v.setTag(h);
            } else h = (Holder) v.getTag();
            Item it = items.get(pos);
            h.cb.setChecked(it.checked);
            h.from.setText(it.shown);
            h.meta.setText(DateUtils.getRelativeTimeSpanString(it.date) + " • " + it.reason);
            h.body.setText(it.body);
            v.setAlpha(it.checked ? 1f : 0.5f);
            return v;
        }
    };

    static final class Holder { CheckBox cb; TextView from, meta, body; }
}
