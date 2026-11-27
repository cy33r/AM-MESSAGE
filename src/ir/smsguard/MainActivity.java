package ir.smsguard;

import android.app.Activity;
import android.app.Dialog;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.provider.Telephony;
import android.service.notification.NotificationListenerService;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** AM MESSAGE main screen: Home, Filtered, Rules and Settings tabs. */
public class MainActivity extends Activity {

    private static final int HOME = 0, FILTERED = 1, RULES = 2, SETTINGS = 3;

    private Store store;
    private LinearLayout root, nav;
    private FrameLayout content;
    private int tab = HOME;
    private boolean selecting;
    private final Set<Long> selected = new HashSet<>();
    private String query = "";
    private String rulesList = Store.KEYWORDS;
    private int shown = 120;
    private int navInset;
    private Object backCallback;
    private int scrollRestore = -1;

    // ================= lifecycle =================
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.styleWindow(this);
        store = new Store(this);
        store.setOpt(Store.OPT_DELETE, false); // old option, no longer offered
        if (b != null) { tab = b.getInt("tab", HOME); rulesList = b.getString("rules", Store.KEYWORDS); }

        root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        nav = Ui.row(this);
        root.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);

        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int top = ins.getInsets(WindowInsets.Type.systemBars()).top;
            int bottom = ins.getInsets(WindowInsets.Type.systemBars()).bottom;
            int ime = ins.getInsets(WindowInsets.Type.ime()).bottom;
            v.setPadding(0, top, 0, ime > 0 ? ime : 0);
            navInset = bottom;
            nav.setVisibility(ime > 0 ? View.GONE : View.VISIBLE);
            nav.setPadding(0, Ui.dp(this, 6), 0, bottom + Ui.dp(this, 6));
            return ins;
        });
        if (getIntent() != null && getIntent().getBooleanExtra("open_filtered", false)) tab = FILTERED;
        GuardWatchdog.schedule(this);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
        out.putString("rules", rulesList);
    }

    @Override protected void onResume() {
        super.onResume();
        if (hasAccess() && !GuardService.connected) {
            try { NotificationListenerService.requestRebind(new ComponentName(this, GuardService.class)); }
            catch (Exception ignored) {}
        }
        render();
        Updater.autoCheck(this, r -> runOnUiThread(this::render));
    }

    private void updateBack() {
        boolean need = selecting || tab != HOME;
        if (Build.VERSION.SDK_INT >= 33) {
            android.window.OnBackInvokedDispatcher d = getOnBackInvokedDispatcher();
            if (need && backCallback == null) {
                android.window.OnBackInvokedCallback cb = this::handleBack;
                d.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
                backCallback = cb;
            } else if (!need && backCallback != null) {
                d.unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback) backCallback);
                backCallback = null;
            }
        }
    }

    private void handleBack() {
        if (selecting) { selecting = false; selected.clear(); render(); }
        else if (tab != HOME) { tab = HOME; render(); }
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (selecting || tab != HOME) handleBack();
        else super.onBackPressed();
    }

    // ================= helpers =================
    private boolean hasAccess() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        return nm.isNotificationListenerAccessGranted(new ComponentName(this, GuardService.class));
    }

    private boolean batteryOk() {
        return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
    }

    private void open(Intent i) {
        try { startActivity(i); }
        catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) {} }
    }

    private void openListenerSettings() {
        if (Build.VERSION.SDK_INT >= 30) {
            Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS);
            i.putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    new ComponentName(this, GuardService.class).flattenToString());
            try { startActivity(i); return; } catch (Exception ignored) {}
        }
        open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
    }

    private void openAppInfo() {
        open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    private void openBattery() {
        open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
    }

    private void openSmsAppNotificationSettings() {
        String pkg = null;
        try { pkg = Telephony.Sms.getDefaultSmsPackage(this); } catch (Exception ignored) {}
        if (pkg == null || pkg.equals(getPackageName())) pkg = SmsRole.previous(this);
        Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        i.putExtra(Settings.EXTRA_APP_PACKAGE, pkg);
        open(i);
    }

    private static String ago(long t) {
        return DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString();
    }

    // ================= rendering =================
    private void render() {
        updateBack();
        buildNav();
        int keepScroll = -1;
        View old = content.getChildCount() > 0 ? content.getChildAt(0) : null;
        if (old != null && old.getTag() instanceof Integer && (Integer) old.getTag() == tab) {
            ScrollView sv = findScroll(old);
            if (sv != null) keepScroll = sv.getScrollY();
        }
        if (scrollRestore >= 0) { keepScroll = scrollRestore; scrollRestore = -1; }
        content.removeAllViews();
        View page;
        switch (tab) {
            case FILTERED: page = filteredPage(); break;
            case RULES: page = rulesPage(); break;
            case SETTINGS: page = settingsPage(); break;
            default: page = homePage(); break;
        }
        page.setTag(tab);
        content.addView(page, new FrameLayout.LayoutParams(-1, -1));
        if (keepScroll > 0) {
            ScrollView sv = findScroll(page);
            final int y = keepScroll;
            if (sv != null) sv.post(() -> sv.scrollTo(0, y));
        }
    }

    private ScrollView findScroll(View v) {
        if (v instanceof ScrollView) return (ScrollView) v;
        if (v instanceof LinearLayout) {
            LinearLayout l = (LinearLayout) v;
            for (int i = 0; i < l.getChildCount(); i++) if (l.getChildAt(i) instanceof ScrollView) return (ScrollView) l.getChildAt(i);
        }
        return null;
    }

    private void buildNav() {
        nav.removeAllViews();
        nav.setBackgroundColor(Ui.SURFACE);
        nav.setElevation(Ui.dp(this, 8));
        nav.setPadding(0, Ui.dp(this, 6), 0, navInset + Ui.dp(this, 6));
        int[] icons = {R.drawable.ic_home, R.drawable.ic_inbox, R.drawable.ic_rules, R.drawable.ic_settings};
        String[] labels = {"خانه", "فیلترشده‌ها", "قانون‌ها", "تنظیمات"};
        for (int i = 0; i < 4; i++) {
            final int t = i;
            boolean on = tab == i;
            LinearLayout item = Ui.column(this);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout pillBox = new FrameLayout(this);
            pillBox.setBackground(on ? Ui.round(Ui.PRIMARY_SOFT, Ui.dp(this, 100)) : null);
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(Ui.icon(this, icons[i], on ? Ui.PRIMARY : Ui.MUTED));
            pillBox.addView(iv, new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER));
            item.addView(pillBox, new LinearLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 32)));
            TextView l = Ui.tv(this, labels[i], 11.5f, on ? Ui.PRIMARY : Ui.MUTED, on);
            l.setGravity(Gravity.CENTER);
            l.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            item.addView(l, new LinearLayout.LayoutParams(-2, -2));
            if (i == FILTERED) {
                int today = store.blockedToday();
                if (today > 0) {
                    TextView badge = Ui.tv(this, Ui.fa(Math.min(today, 99)), 10, 0xFFFFFFFF, true);
                    badge.setGravity(Gravity.CENTER);
                    badge.setBackground(Ui.round(Ui.DANGER, Ui.dp(this, 100)));
                    badge.setPadding(Ui.dp(this, 5), 0, Ui.dp(this, 5), 0);
                    FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, Ui.dp(this, 16), Gravity.TOP | Gravity.END);
                    bl.setMarginEnd(Ui.dp(this, 8));
                    pillBox.addView(badge, bl);
                }
            }
            item.setOnClickListener(v -> {
                if (tab == t) return;
                tab = t; selecting = false; selected.clear();
                render();
            });
            nav.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    private LinearLayout pageHeader(LinearLayout p, String title, String sub) {
        LinearLayout h = Ui.column(this);
        h.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 10));
        h.addView(Ui.tv(this, title, 26, Ui.TEXT, true));
        if (sub != null) Ui.add(h, Ui.tv(this, sub, 13.5f, Ui.MUTED, false), 0);
        p.addView(h, new LinearLayout.LayoutParams(-1, -2));
        return h;
    }

    // ================= HOME =================
    private View homePage() {
        LinearLayout p = Ui.column(this);
        ScrollView sv = Ui.scroller(this, p, 16);
        boolean access = hasAccess();
        boolean enabled = store.opt(Store.OPT_ENABLED);

        // header
        LinearLayout head = Ui.row(this);
        head.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 14));
        LinearLayout ht = Ui.column(this);
        TextView brand = Ui.tv(this, "AM MESSAGE", 24, Ui.TEXT, true);
        brand.setLetterSpacing(0.02f);
        ht.addView(brand);
        ht.addView(Ui.tv(this, "محافظ هوشمند پیامک‌های تبلیغاتی", 13, Ui.MUTED, false));
        head.addView(ht, new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout logo = Ui.iconBadge(this, R.drawable.ic_shield, 0xFFFFFFFF, Ui.PRIMARY, 46);
        logo.setBackground(Ui.gradient(this, 15));
        head.addView(logo);
        p.addView(head);

        String nv = Updater.knownNewer(this);
        if (nv != null) {
            LinearLayout ub = Ui.card(p);
            ub.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            ub.setBackground(Ui.round(Ui.OK_SOFT, Ui.dp(this, 20)));
            View ue = Ui.pill(this, "به‌روزرسانی", 0xFFFFFFFF, Ui.OK, v -> updateSheet());
            Ui.listRow(ub, R.drawable.ic_spark, Ui.OK, Ui.SURFACE, "نسخه " + nv + " آماده است",
                    "نسخه فعلی: " + Updater.currentVersion(this), ue, null);
        }

        // hero
        LinearLayout hero = Ui.column(this);
        hero.setBackground(Ui.gradient(this, 24));
        int hp = Ui.dp(this, 20);
        hero.setPadding(hp, hp, hp, hp);
        LinearLayout hr = Ui.row(this);
        FrameLayout hb = Ui.iconBadge(this, access && enabled ? R.drawable.ic_shield : R.drawable.ic_bell,
                0xFFFFFFFF, 0x33FFFFFF, 48);
        hr.addView(hb);
        LinearLayout htx = Ui.column(this);
        LinearLayout.LayoutParams htl = new LinearLayout.LayoutParams(0, -2, 1);
        htl.setMarginStart(Ui.dp(this, 14));
        hr.addView(htx, htl);
        String state = !access ? "هنوز فعال نشده" : (enabled ? "محافظت فعال است" : "محافظت خاموش است");
        htx.addView(Ui.tv(this, state, 19, 0xFFFFFFFF, true));
        String hs = !access ? "برای شروع، یک دسترسی لازم است"
                : (enabled ? (GuardService.connected || !hasAccess() ? "پیامک‌های تبلیغاتی بی‌صدا کنار گذاشته می‌شوند"
                : "در حال وصل شدن به برنامه پیامک…") : "پیامک‌ها فیلتر نمی‌شوند");
        htx.addView(Ui.tv(this, hs, 13, 0xDDFFFFFF, false));
        if (access) {
            Switch s = Ui.toggle(this, enabled);
            s.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
            s.setTrackTintList(new android.content.res.ColorStateList(
                    new int[][]{{android.R.attr.state_checked}, {}}, new int[]{0x66FFFFFF, 0x33FFFFFF}));
            s.setOnCheckedChangeListener((b, on) -> { store.setOpt(Store.OPT_ENABLED, on); render(); });
            hr.addView(s);
        }
        hero.addView(hr);
        if (!access) {
            TextView go = Ui.pill(this, "فعال‌سازی", Ui.GRAD_A, 0xFFFFFFFF, v -> setupSheet());
            go.setTextSize(15);
            go.setPadding(Ui.dp(this, 22), Ui.dp(this, 11), Ui.dp(this, 22), Ui.dp(this, 11));
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
            gl.topMargin = Ui.dp(this, 16);
            hero.addView(go, gl);
        }
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.bottomMargin = Ui.dp(this, 12);
        p.addView(hero, hl);

        // stats
        LinearLayout stats = Ui.row(this);
        statTile(stats, "امروز", store.blockedToday(), Ui.PRIMARY, true);
        statTile(stats, "در کل", store.blockedTotal(), Ui.OK, true);
        statTile(stats, "شماره مسدود", store.list(Store.BLOCKED).size() + store.list(Store.PREFIXES).size(), Ui.DANGER, false);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.bottomMargin = Ui.dp(this, 2);
        p.addView(stats, sl);

        // setup checklist
        boolean bat = batteryOk();
        if (!access || !bat) {
            Ui.heading(p, "راه‌اندازی");
            LinearLayout c = Ui.card(p);
            c.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            Ui.listRow(c, R.drawable.ic_bell, access ? Ui.OK : Ui.WARN, access ? Ui.OK_SOFT : Ui.WARN_SOFT,
                    "دسترسی به اعلان‌ها", access ? "انجام شد" : "لازم است — بزن تا راهنما باز شود",
                    access ? Ui.iconView(this, R.drawable.ic_check, Ui.OK, 22) : null,
                    access ? null : v -> setupSheet());
            Ui.divider(c, 64);
            Ui.listRow(c, R.drawable.ic_battery, bat ? Ui.OK : Ui.WARN, bat ? Ui.OK_SOFT : Ui.WARN_SOFT,
                    "اجرای همیشگی", bat ? "انجام شد" : "تا سامسونگ برنامه را برای صرفه‌جویی باتری نبندد",
                    bat ? Ui.iconView(this, R.drawable.ic_check, Ui.OK, 22) : null,
                    bat ? null : v -> openBattery());
        }

        // recent
        List<Store.Entry> log = store.readLog();
        LinearLayout rh = Ui.row(this);
        TextView rt = Ui.tv(this, "آخرین فیلترشده‌ها", 13, Ui.MUTED, true);
        rh.addView(rt, new LinearLayout.LayoutParams(0, -2, 1));
        if (!log.isEmpty()) rh.addView(Ui.pill(this, "همه", Ui.PRIMARY, Ui.PRIMARY_SOFT, v -> { tab = FILTERED; render(); }));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = Ui.dp(this, 16); rl.bottomMargin = Ui.dp(this, 8);
        rh.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 2), 0);
        p.addView(rh, rl);
        LinearLayout rc = Ui.card(p);
        rc.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        if (log.isEmpty()) {
            LinearLayout e = Ui.column(this);
            e.setGravity(Gravity.CENTER_HORIZONTAL);
            e.setPadding(0, Ui.dp(this, 22), 0, Ui.dp(this, 22));
            e.addView(Ui.iconBadge(this, R.drawable.ic_inbox, Ui.MUTED, Ui.SURFACE2, 52));
            TextView et = Ui.tv(this, "هنوز پیامکی فیلتر نشده", 14, Ui.MUTED, false);
            et.setGravity(Gravity.CENTER);
            et.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            Ui.add(e, et, 10);
            rc.addView(e);
        } else {
            for (int i = 0; i < Math.min(3, log.size()); i++) {
                if (i > 0) Ui.divider(rc, 68);
                messageRow(rc, log.get(i), false, false);
            }
        }

        // tools
        Ui.heading(p, "ابزارها");
        LinearLayout tc = Ui.card(p);
        tc.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        Ui.listRow(tc, R.drawable.ic_flask, Ui.PRIMARY, Ui.PRIMARY_SOFT, "امتحان یک پیامک",
                "ببین یک پیامک فیلتر می‌شود یا نه", null, v -> testerSheet());
        Ui.divider(tc, 64);
        Ui.listRow(tc, R.drawable.ic_spark, Ui.PRIMARY, Ui.PRIMARY_SOFT, "پاکسازی صندوق پیامک",
                "تبلیغ‌ها را واقعاً از برنامه پیامک پاک کن", null,
                v -> startActivity(new Intent(this, CleanActivity.class)));
        return sv;
    }

    private void statTile(LinearLayout row, String label, int value, int color, boolean gapAfter) {
        LinearLayout t = Ui.column(this);
        t.setBackground(Ui.round(Ui.SURFACE, Ui.dp(this, 18)));
        int pd = Ui.dp(this, 14);
        t.setPadding(pd, pd, pd, pd);
        TextView v = Ui.tv(this, Ui.fa(value), 24, color, true);
        t.addView(v);
        t.addView(Ui.tv(this, label, 12.5f, Ui.MUTED, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (gapAfter) lp.setMarginEnd(Ui.dp(this, 10));
        row.addView(t, lp);
    }

    // ================= message row =================
    private void messageRow(LinearLayout parent, Store.Entry en, boolean selectable, boolean isSel) {
        LinearLayout r = Ui.row(this);
        r.setGravity(Gravity.TOP);
        int pd = Ui.dp(this, 12);
        r.setPadding(pd, pd, pd, pd);
        if (selectable) {
            FrameLayout cb = new FrameLayout(this);
            cb.setBackground(isSel ? Ui.round(Ui.PRIMARY, Ui.dp(this, 100)) : strokeCircle());
            if (isSel) {
                ImageView ck = new ImageView(this);
                ck.setImageDrawable(Ui.icon(this, R.drawable.ic_check, Ui.ON_PRIMARY));
                cb.addView(ck, new FrameLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16), Gravity.CENTER));
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24));
            cl.topMargin = Ui.dp(this, 10);
            cl.setMarginEnd(Ui.dp(this, 10));
            r.addView(cb, cl);
        }
        r.addView(Ui.avatar(this, en.sender, 44));
        LinearLayout tx = Ui.column(this);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1);
        tl.setMarginStart(Ui.dp(this, 12));
        r.addView(tx, tl);
        LinearLayout top = Ui.row(this);
        TextView name = Ui.tv(this, en.sender.isEmpty() ? "نامشخص" : en.sender, 15, Ui.TEXT, true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(Ui.tv(this, ago(en.time), 11.5f, Ui.MUTED, false));
        tx.addView(top);
        TextView body = Ui.tv(this, en.text, 13.5f, Ui.MUTED, false);
        body.setMaxLines(selectable ? 3 : 2);
        body.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Ui.add(tx, body, 2);
        boolean blocked = Rules.senderIn(en.sender, store.list(Store.BLOCKED));
        LinearLayout chips = Ui.row(this);
        chips.addView(Ui.chipLabel(this, en.reason.isEmpty() ? "تبلیغاتی" : en.reason, Ui.PRIMARY, Ui.PRIMARY_SOFT));
        if (blocked) {
            TextView bc = Ui.chipLabel(this, "مسدود", Ui.DANGER, Ui.DANGER_SOFT);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
            bl.setMarginStart(Ui.dp(this, 6));
            chips.addView(bc, bl);
        }
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
        cl.topMargin = Ui.dp(this, 6);
        tx.addView(chips, cl);

        int bg = isSel ? Ui.PRIMARY_SOFT : Ui.SURFACE;
        Ui.clickable(r, bg, 16, v -> {
            if (selecting) { toggleSel(en); }
            else messageOptions(en);
        });
        r.setOnLongClickListener(v -> {
            if (!selecting) { selecting = true; selected.clear(); selected.add(en.time); tab = FILTERED; render(); }
            return true;
        });
        parent.addView(r, new LinearLayout.LayoutParams(-1, -2));
    }

    private android.graphics.drawable.GradientDrawable strokeCircle() {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setStroke(Ui.dp(this, 2), Ui.MUTED);
        return g;
    }

    private void toggleSel(Store.Entry en) {
        if (!selected.remove(en.time)) selected.add(en.time);
        render();
    }

    // ================= FILTERED =================
    private List<Store.Entry> filteredLog() {
        List<Store.Entry> all = store.readLog();
        if (query.trim().isEmpty()) return all;
        String q = Rules.normalize(query);
        List<Store.Entry> out = new ArrayList<>();
        for (Store.Entry e : all)
            if (Rules.normalize(e.sender).contains(q) || Rules.normalize(e.text).contains(q)) out.add(e);
        return out;
    }

    private View filteredPage() {
        LinearLayout outer = Ui.column(this);
        List<Store.Entry> log = filteredLog();
        int n = Math.min(shown, log.size());

        // sticky header
        LinearLayout bar = Ui.column(this);
        bar.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 6));
        if (selecting) {
            LinearLayout r = Ui.row(this);
            ImageView close = Ui.iconView(this, R.drawable.ic_close, Ui.TEXT, 24);
            close.setOnClickListener(v -> { selecting = false; selected.clear(); render(); });
            r.addView(close);
            TextView cnt = Ui.tv(this, Ui.fa(selected.size()) + " انتخاب شده", 18, Ui.TEXT, true);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1);
            cl.setMarginStart(Ui.dp(this, 12));
            r.addView(cnt, cl);
            r.addView(Ui.pill(this, "همه", Ui.PRIMARY, Ui.PRIMARY_SOFT, v -> {
                if (selected.size() >= n) selected.clear();
                else for (int i = 0; i < n; i++) selected.add(log.get(i).time);
                render();
            }));
            bar.addView(r);
            LinearLayout acts = Ui.row(this);
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
            al.topMargin = Ui.dp(this, 10);
            TextView blk = Ui.pill(this, "مسدود کردن شماره‌ها", Ui.ON_PRIMARY, Ui.PRIMARY, v -> blockSelected(log));
            blk.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
            acts.addView(blk, new LinearLayout.LayoutParams(0, -2, 1));
            TextView rm = Ui.pill(this, "حذف از فهرست", Ui.DANGER, Ui.DANGER_SOFT, v -> {
                if (selected.isEmpty()) return;
                Ui.confirm(this, "از فهرست حذف شوند؟", "فقط از این فهرست حذف می‌شوند. قانون‌ها و شماره‌های مسدود دست نمی‌خورند.",
                        "حذف " + Ui.fa(selected.size()) + " مورد", true, () -> {
                            for (Long t : selected) store.removeLog(t);
                            selecting = false; selected.clear(); render();
                        });
            });
            rm.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -2, 1);
            rl.setMarginStart(Ui.dp(this, 8));
            acts.addView(rm, rl);
            bar.addView(acts, al);
        } else {
            LinearLayout r = Ui.row(this);
            LinearLayout tt = Ui.column(this);
            tt.addView(Ui.tv(this, "فیلترشده‌ها", 26, Ui.TEXT, true));
            tt.addView(Ui.tv(this, Ui.fa(store.readLog().size()) + " پیامک • برای انتخاب چندتایی، نگه دار", 12.5f, Ui.MUTED, false));
            r.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
            if (!log.isEmpty()) r.addView(Ui.pill(this, "انتخاب", Ui.PRIMARY, Ui.PRIMARY_SOFT, v -> { selecting = true; render(); }));
            bar.addView(r);
            // search
            LinearLayout sb = Ui.row(this);
            sb.setBackground(Ui.round(Ui.SURFACE, Ui.dp(this, 14)));
            sb.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 6), 0);
            sb.addView(Ui.iconView(this, R.drawable.ic_search, Ui.MUTED, 20));
            EditText q = Ui.input(this, "جستجو در فرستنده یا متن", false);
            q.setBackground(null);
            q.setText(query);
            q.setSelection(q.getText().length());
            q.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                public void onTextChanged(CharSequence s, int a, int b, int c) {}
                public void afterTextChanged(Editable s) {
                    query = s.toString();
                    refreshFilteredList(outer);
                }
            });
            sb.addView(q, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 48));
            sl.topMargin = Ui.dp(this, 12);
            bar.addView(sb, sl);
        }
        outer.addView(bar);

        LinearLayout list = Ui.column(this);
        ScrollView sv = Ui.scroller(this, list, 12);
        sv.setTag("list");
        fillList(list, log);
        outer.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        return outer;
    }

    private void refreshFilteredList(LinearLayout outer) {
        View sv = outer.findViewWithTag("list");
        if (!(sv instanceof ScrollView)) return;
        LinearLayout list = (LinearLayout) ((ScrollView) sv).getChildAt(0);
        list.removeAllViews();
        fillList(list, filteredLog());
    }

    private void fillList(LinearLayout list, List<Store.Entry> log) {
        int n = Math.min(shown, log.size());
        if (log.isEmpty()) {
            LinearLayout e = Ui.column(this);
            e.setGravity(Gravity.CENTER_HORIZONTAL);
            e.setPadding(0, Ui.dp(this, 60), 0, 0);
            e.addView(Ui.iconBadge(this, query.isEmpty() ? R.drawable.ic_shield : R.drawable.ic_search, Ui.PRIMARY, Ui.PRIMARY_SOFT, 64));
            TextView t = Ui.tv(this, query.isEmpty() ? "فعلاً پیامک تبلیغاتی‌ای نیامده" : "چیزی پیدا نشد", 16, Ui.TEXT, true);
            t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            Ui.add(e, t, 14);
            list.addView(e, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        LinearLayout card = Ui.card(list);
        card.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        for (int i = 0; i < n; i++) {
            if (i > 0) Ui.divider(card, selecting ? 102 : 68);
            Store.Entry en = log.get(i);
            messageRow(card, en, selecting, selected.contains(en.time));
        }
        if (log.size() > n) Ui.button(list, "نمایش بیشتر", 0, Ui.TONAL, v -> { shown += 120; render(); });
    }

    // ================= message actions =================
    private void messageOptions(Store.Entry en) {
        boolean isBlocked = Rules.senderIn(en.sender, store.list(Store.BLOCKED));
        Object[][] opts = {
                {R.drawable.ic_block, isBlocked ? "آزاد کردن این شماره" : "مسدود کردن این شماره", 1},
                {R.drawable.ic_hash, "مسدود کردن کل سری این شماره…", 1},
                {R.drawable.ic_check, "تبلیغ نبود (این فرستنده آزاد شود)", 0},
                {R.drawable.ic_inbox, "دیدن کامل متن", 0},
                {R.drawable.ic_select, "کپی متن", 0},
                {R.drawable.ic_trash, "حذف از این فهرست", 0}};
        Ui.options(this, en.sender.isEmpty() ? "نامشخص" : en.sender, ago(en.time) + " • " + en.reason, opts, w -> {
            switch (w) {
                case 0:
                    if (en.sender.isEmpty()) break;
                    if (isBlocked) {
                        List<String> l = store.list(Store.BLOCKED), keep = new ArrayList<>();
                        for (String s : l) if (!Rules.senderIn(en.sender, Collections.singletonList(s))) keep.add(s);
                        store.saveList(Store.BLOCKED, keep);
                        Ui.toast(this, "از فهرست مسدود برداشته شد");
                    } else {
                        store.addTo(Store.BLOCKED, en.sender);
                        Ui.toast(this, "مسدود شد");
                    }
                    render();
                    break;
                case 1: blockSeries(en); break;
                case 2:
                    if (!en.sender.isEmpty()) store.addTo(Store.ALLOWED, en.sender);
                    store.removeLog(en.time);
                    Ui.toast(this, "به فرستنده‌های مجاز اضافه شد");
                    render();
                    break;
                case 3: fullText(en); break;
                case 4:
                    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("sms", en.text));
                    Ui.toast(this, "کپی شد");
                    break;
                case 5: store.removeLog(en.time); render(); break;
            }
        });
    }

    private void fullText(Store.Entry en) {
        LinearLayout c = Ui.column(this);
        LinearLayout r = Ui.row(this);
        r.addView(Ui.avatar(this, en.sender, 44));
        LinearLayout t = Ui.column(this);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1);
        tl.setMarginStart(Ui.dp(this, 12));
        t.addView(Ui.tv(this, en.sender, 16, Ui.TEXT, true));
        t.addView(Ui.tv(this, ago(en.time), 12, Ui.MUTED, false));
        r.addView(t, tl);
        c.addView(r);
        TextView body = Ui.tv(this, en.text, 15, Ui.TEXT, false);
        body.setTextIsSelectable(true);
        body.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 16)));
        int p = Ui.dp(this, 14);
        body.setPadding(p, p, p, p);
        Ui.add(c, body, 14);
        final Dialog[] d = new Dialog[1];
        Ui.button(c, "بستن", 0, Ui.TONAL, v -> d[0].dismiss());
        d[0] = Ui.sheet(this, c);
        d[0].show();
    }

    private static String commonPrefix(List<String> nums) {
        if (nums.isEmpty()) return "";
        String p = nums.get(0);
        for (String s : nums) {
            int k = 0;
            while (k < p.length() && k < s.length() && p.charAt(k) == s.charAt(k)) k++;
            p = p.substring(0, k);
        }
        return p;
    }

    private void blockSelected(List<Store.Entry> log) {
        LinkedHashSet<String> senders = new LinkedHashSet<>();
        for (Store.Entry e : log) if (selected.contains(e.time) && !e.sender.isEmpty()) senders.add(e.sender);
        if (senders.isEmpty()) { Ui.toast(this, "اول چند پیامک انتخاب کن"); return; }
        List<String> list = new ArrayList<>(senders);
        List<String> nums = new ArrayList<>();
        for (String s : list) {
            String d = Rules.digits(s);
            if (!d.isEmpty() && d.length() == Rules.normalize(s).length()) nums.add(d);
        }
        String lcp = nums.size() == list.size() && nums.size() > 1 ? commonPrefix(nums) : "";
        LinearLayout c = Ui.column(this);
        c.addView(Ui.tv(this, "مسدود کردن " + Ui.fa(list.size()) + " شماره", 18, Ui.TEXT, true));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(8, list.size()); i++) sb.append(i > 0 ? "، " : "").append(list.get(i));
        if (list.size() > 8) sb.append(" و …");
        Ui.add(c, Ui.tv(this, sb.toString(), 13, Ui.MUTED, false), 6);
        final Dialog[] d = new Dialog[1];
        Ui.button(c, "مسدود کردن همین شماره‌ها", R.drawable.ic_block, Ui.FILLED, v -> {
            d[0].dismiss();
            int added = store.addAll(Store.BLOCKED, list);
            Ui.toast(this, Ui.fa(added) + " شماره مسدود شد");
            selecting = false; selected.clear(); render();
        });
        if (lcp.length() >= 4) {
            Ui.add(c, Ui.tv(this, "همه این شماره‌ها با «" + lcp + "» شروع می‌شوند. با مسدود کردن کل سری، شماره‌های جدید همین سری هم مسدود می‌شوند.", 13, Ui.MUTED, false), 14);
            Ui.button(c, "مسدود کردن کل سری " + lcp, R.drawable.ic_hash, Ui.TONAL, v -> {
                d[0].dismiss();
                store.addTo(Store.PREFIXES, lcp);
                Ui.toast(this, "سری " + lcp + " مسدود شد");
                selecting = false; selected.clear(); render();
            });
        }
        Ui.button(c, "انصراف", 0, Ui.GHOST, v -> d[0].dismiss());
        d[0] = Ui.sheet(this, c);
        d[0].show();
    }

    private void blockSeries(Store.Entry en) {
        String dg = Rules.digits(en.sender);
        if (dg.isEmpty()) { Ui.toast(this, "این فرستنده شماره ندارد"); return; }
        String guess = dg.length() > 7 ? dg.substring(0, dg.length() - 4) : dg.substring(0, Math.min(4, dg.length()));
        LinearLayout c = Ui.column(this);
        c.addView(Ui.tv(this, "مسدود کردن سری شماره", 18, Ui.TEXT, true));
        Ui.add(c, Ui.tv(this, "هر شماره‌ای که با این عدد شروع شود مسدود می‌شود. هرچه کوتاه‌تر، شماره‌های بیشتری.\nشماره کامل: " + dg, 13, Ui.MUTED, false), 6);
        EditText in = Ui.input(this, "پیش‌شماره", false);
        in.setInputType(InputType.TYPE_CLASS_NUMBER);
        in.setText(guess);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(-1, -2);
        il.topMargin = Ui.dp(this, 12);
        c.addView(in, il);
        final Dialog[] d = new Dialog[1];
        Ui.button(c, "مسدود کن", R.drawable.ic_block, Ui.FILLED, v -> {
            String pre = Rules.digits(in.getText().toString());
            if (pre.length() < 3) { Ui.toast(this, "حداقل ۳ رقم لازم است"); return; }
            d[0].dismiss();
            store.addTo(Store.PREFIXES, pre);
            Ui.toast(this, "همه شماره‌های " + pre + "… مسدود شدند");
            render();
        });
        Ui.button(c, "انصراف", 0, Ui.GHOST, v -> d[0].dismiss());
        d[0] = Ui.sheet(this, c);
        d[0].show();
    }

    // ================= RULES =================
    private String[] ruleInfo(String l) {
        switch (l) {
            case Store.BLOCKED: return new String[]{"شماره‌های مسدود",
                    "پیامک این شماره‌ها همیشه فیلتر می‌شود. راحت‌تر است از «فیلترشده‌ها» شماره‌ها را تکی یا چندتایی مسدود کنی.",
                    "شماره یا اسم فرستنده"};
            case Store.PREFIXES: return new String[]{"سری شماره",
                    "هر شماره‌ای که با این عددها شروع شود فیلتر می‌شود، مثلاً ۳۰۰۰۱۲. عدد کوتاه (مثل ۳۰۰۰) ممکن است پیامک‌های مفید را هم بگیرد.",
                    "مثلاً 300012"};
            case Store.SAFE: return new String[]{"کلمه‌های امن",
                    "پیامکی که یکی از این کلمه‌ها را داشته باشد هیچ‌وقت فیلتر نمی‌شود (رمز، بانک…)، مگر اینکه فرستنده‌اش مسدود باشد.",
                    "مثلاً رمز"};
            case Store.ALLOWED: return new String[]{"فرستنده‌های مجاز",
                    "پیامک این شماره‌ها یا اسم‌ها هیچ‌وقت فیلتر نمی‌شود.",
                    "شماره یا اسم فرستنده"};
            default: return new String[]{"کلمه‌های تبلیغاتی",
                    "پیامکی که یکی از این کلمه‌ها را داشته باشد فیلتر می‌شود. فاصله، نیم‌فاصله، علامت‌ها و ی/ک عربی نادیده گرفته می‌شوند؛ «لغو ۱۱» و «لغو11» یکی‌اند.",
                    "کلمه یا عبارت جدید"};
        }
    }

    private View rulesPage() {
        LinearLayout p = Ui.column(this);
        ScrollView sv = Ui.scroller(this, p, 16);
        pageHeader(p, "قانون‌ها", "تعیین کن چه پیامکی تبلیغ حساب شود");

        String[] keys = {Store.KEYWORDS, Store.BLOCKED, Store.PREFIXES, Store.SAFE, Store.ALLOWED};
        String[] names = {"کلمه‌ها", "شماره‌های مسدود", "سری شماره", "کلمه‌های امن", "مجازها"};
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout seg = Ui.row(this);
        for (int i = 0; i < keys.length; i++) {
            final String k = keys[i];
            boolean on = k.equals(rulesList);
            int count = store.list(k).size();
            TextView chip = Ui.pill(this, names[i] + "  " + Ui.fa(count), on ? Ui.ON_PRIMARY : Ui.TEXT,
                    on ? Ui.PRIMARY : Ui.SURFACE, v -> { rulesList = k; render(); });
            chip.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
            cl.setMarginEnd(Ui.dp(this, 8));
            seg.addView(chip, cl);
        }
        hs.addView(seg);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.bottomMargin = Ui.dp(this, 12);
        p.addView(hs, hl);

        String[] inf = ruleInfo(rulesList);
        LinearLayout c = Ui.card(p);
        c.addView(Ui.tv(this, inf[0], 17, Ui.TEXT, true));
        Ui.add(c, Ui.tv(this, inf[1], 13, Ui.MUTED, false), 4);
        LinearLayout ar = Ui.row(this);
        EditText in = Ui.input(this, inf[2], false);
        if (Store.PREFIXES.equals(rulesList)) in.setInputType(InputType.TYPE_CLASS_NUMBER);
        ar.addView(in, new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1));
        FrameLayout plus = Ui.iconBadge(this, R.drawable.ic_plus, Ui.ON_PRIMARY, Ui.PRIMARY, 50);
        Runnable doAdd = () -> {
            String s = in.getText().toString().trim();
            if (s.isEmpty()) return;
            if (Store.PREFIXES.equals(rulesList) && Rules.digits(s).length() < 3) { Ui.toast(this, "حداقل ۳ رقم"); return; }
            if (Rules.normalize(s).length() < 2) { Ui.toast(this, "خیلی کوتاه است"); return; }
            if (!store.addTo(rulesList, s)) Ui.toast(this, "از قبل در فهرست هست");
            render();
        };
        Ui.clickable(plus, Ui.PRIMARY, 16, v -> doAdd.run());
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(Ui.dp(this, 50), Ui.dp(this, 50));
        pl.setMarginStart(Ui.dp(this, 8));
        ar.addView(plus, pl);
        in.setOnEditorActionListener((v, a, e) -> { doAdd.run(); return true; });
        LinearLayout.LayoutParams arl = new LinearLayout.LayoutParams(-1, -2);
        arl.topMargin = Ui.dp(this, 14);
        c.addView(ar, arl);

        List<String> items = store.list(rulesList);
        if (items.isEmpty()) {
            Ui.add(c, Ui.tv(this, "فهرست خالی است.", 14, Ui.MUTED, false), 16);
        } else {
            FlowLayout fl = new FlowLayout(this);
            for (String it : items) fl.addView(ruleChip(it));
            LinearLayout.LayoutParams fll = new LinearLayout.LayoutParams(-1, -2);
            fll.topMargin = Ui.dp(this, 16);
            c.addView(fl, fll);
        }
        if (Store.KEYWORDS.equals(rulesList) || Store.SAFE.equals(rulesList)) {
            Ui.button(c, "بازگرداندن فهرست پیش‌فرض", 0, Ui.GHOST, v -> Ui.confirm(this, "فهرست به حالت اول برگردد؟",
                    "تغییرات تو در این فهرست پاک می‌شود.", "بله، برگردان", true, () -> { store.resetDefaults(rulesList); render(); }));
        }

        Ui.heading(p, "امتحان");
        LinearLayout tc = Ui.card(p);
        Ui.listRow(tc, R.drawable.ic_flask, Ui.PRIMARY, Ui.PRIMARY_SOFT, "امتحان یک پیامک",
                "یک پیامک را بچسبان و ببین فیلتر می‌شود یا نه", null, v -> testerSheet());
        tc.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        return sv;
    }

    private View ruleChip(String item) {
        LinearLayout ch = Ui.row(this);
        int danger = Store.BLOCKED.equals(rulesList) || Store.PREFIXES.equals(rulesList) ? 1 : 0;
        int fg = Store.SAFE.equals(rulesList) || Store.ALLOWED.equals(rulesList) ? Ui.OK
                : (danger == 1 ? Ui.DANGER : Ui.PRIMARY);
        int bg = Store.SAFE.equals(rulesList) || Store.ALLOWED.equals(rulesList) ? Ui.OK_SOFT
                : (danger == 1 ? Ui.DANGER_SOFT : Ui.PRIMARY_SOFT);
        ch.setBackground(Ui.round(bg, Ui.dp(this, 100)));
        ch.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 8), Ui.dp(this, 7));
        TextView t = Ui.tv(this, Store.PREFIXES.equals(rulesList) ? item + "…" : item, 14, fg, true);
        ch.addView(t);
        ImageView x = Ui.iconView(this, R.drawable.ic_close, fg, 16);
        LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22));
        xl.setMarginStart(Ui.dp(this, 6));
        x.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        ch.addView(x, xl);
        ch.setOnClickListener(v -> Ui.confirm(this, "«" + item + "» حذف شود؟", null, "حذف", true,
                () -> { store.removeFrom(rulesList, item); render(); }));
        return ch;
    }

    private void testerSheet() {
        LinearLayout c = Ui.column(this);
        c.addView(Ui.tv(this, "امتحان یک پیامک", 18, Ui.TEXT, true));
        Ui.add(c, Ui.tv(this, "متن یک پیامک را بچسبان. شماره فرستنده اختیاری است.", 13, Ui.MUTED, false), 4);
        EditText s = Ui.input(this, "شماره فرستنده (اختیاری)", false);
        s.setInputType(InputType.TYPE_CLASS_PHONE);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(-1, -2);
        l1.topMargin = Ui.dp(this, 12);
        c.addView(s, l1);
        EditText t = Ui.input(this, "متن پیامک", true);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(-1, -2);
        l2.topMargin = Ui.dp(this, 8);
        c.addView(t, l2);
        LinearLayout res = Ui.row(this);
        res.setVisibility(View.GONE);
        int rp = Ui.dp(this, 12);
        res.setPadding(rp, rp, rp, rp);
        LinearLayout.LayoutParams l3 = new LinearLayout.LayoutParams(-1, -2);
        l3.topMargin = Ui.dp(this, 12);
        c.addView(res, l3);
        Ui.button(c, "بررسی کن", R.drawable.ic_flask, Ui.FILLED, v -> {
            String snd = s.getText().toString().trim();
            if (snd.isEmpty()) snd = "30001234";
            Rules.Verdict r = store.check(snd, t.getText().toString());
            res.removeAllViews();
            res.setVisibility(View.VISIBLE);
            res.setBackground(Ui.round(r.spam ? Ui.DANGER_SOFT : Ui.OK_SOFT, Ui.dp(this, 14)));
            res.addView(Ui.iconView(this, r.spam ? R.drawable.ic_block : R.drawable.ic_check, r.spam ? Ui.DANGER : Ui.OK, 24));
            TextView rt = Ui.tv(this, (r.spam ? "تبلیغاتی است — فیلتر می‌شود" : "رد می‌شود — فیلتر نمی‌شود")
                    + (r.reason.isEmpty() ? "" : "\n" + r.reason), 14, r.spam ? Ui.DANGER : Ui.OK, true);
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -2, 1);
            rl.setMarginStart(Ui.dp(this, 10));
            res.addView(rt, rl);
        });
        Dialog d = Ui.sheet(this, c);
        d.show();
    }

    // ================= SETTINGS =================
    private View settingsPage() {
        LinearLayout p = Ui.column(this);
        ScrollView sv = Ui.scroller(this, p, 16);
        pageHeader(p, "تنظیمات", null);

        Ui.heading(p, "فیلتر");
        LinearLayout c1 = Ui.card(p);
        c1.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        switchRow(c1, R.drawable.ic_shield, "فیلتر روشن", "پیامک‌های تبلیغاتی کنار گذاشته شوند", Store.OPT_ENABLED);
        Ui.divider(c1, 64);
        switchRow(c1, R.drawable.ic_check, "خوانده‌شده کردن تبلیغ‌ها", "تا عدد پیام‌های نخوانده بالا نرود", Store.OPT_MARK_READ);
        Ui.divider(c1, 64);
        switchRow(c1, R.drawable.ic_user, "مخاطبین هرگز فیلتر نشوند", "فرستنده‌ای که با اسم نشان داده شود، همیشه رد می‌شود", Store.OPT_TRUST_NAMED);

        Ui.heading(p, "صدا");
        LinearLayout c2 = Ui.card(p);
        c2.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        Switch ss = Ui.toggle(this, store.opt(Store.OPT_SILENT_MODE));
        ss.setOnCheckedChangeListener((b, on) -> {
            store.setOpt(Store.OPT_SILENT_MODE, on);
            if (on) enableSilentMode(); else render();
        });
        Ui.listRow(c2, R.drawable.ic_bell, Ui.PRIMARY, Ui.PRIMARY_SOFT, "حالت کاملاً بی‌صدا",
                "صدای برنامه پیامک را خاموش کن؛ AM MESSAGE فقط برای پیامک‌های سالم صدا پخش می‌کند", ss, null);
        if (store.opt(Store.OPT_SILENT_MODE)) {
            Ui.divider(c2, 64);
            Ui.listRow(c2, R.drawable.ic_settings, Ui.PRIMARY, Ui.PRIMARY_SOFT, "بی‌صدا کردن برنامه پیامک",
                    "اعلان‌هایش را روی «بی‌صدا» بگذار (خاموش نکن)", null, v -> openSmsAppNotificationSettings());
        }

        Ui.heading(p, "پایداری");
        LinearLayout c3 = Ui.card(p);
        c3.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        boolean access = hasAccess(), bat = batteryOk();
        Ui.listRow(c3, R.drawable.ic_bell, access ? Ui.OK : Ui.WARN, access ? Ui.OK_SOFT : Ui.WARN_SOFT,
                "دسترسی به اعلان‌ها", access ? (GuardService.connected ? "فعال و وصل" : "داده شده • در حال وصل شدن") : "داده نشده",
                null, v -> { if (access) openListenerSettings(); else setupSheet(); });
        Ui.divider(c3, 64);
        Ui.listRow(c3, R.drawable.ic_battery, bat ? Ui.OK : Ui.WARN, bat ? Ui.OK_SOFT : Ui.WARN_SOFT,
                "اجرای همیشگی (باتری)", bat ? "فعال" : "بزن تا سامسونگ برنامه را نبندد", null, v -> openBattery());
        Ui.divider(c3, 64);
        Ui.listRow(c3, R.drawable.ic_spark, Ui.PRIMARY, Ui.PRIMARY_SOFT, "اتصال دوباره",
                "اگر حس کردی فیلتر کار نمی‌کند، این را بزن", null, v -> {
                    try {
                        NotificationListenerService.requestRebind(new ComponentName(this, GuardService.class));
                        Ui.toast(this, "درخواست اتصال دوباره فرستاده شد");
                    } catch (Exception e) { Ui.toast(this, "اول دسترسی اعلان را بده"); }
                    content.postDelayed(this::render, 1500);
                });

        Ui.heading(p, "به‌روزرسانی و امنیت");
        LinearLayout cu = Ui.card(p);
        cu.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        String nv2 = Updater.knownNewer(this);
        Ui.listRow(cu, R.drawable.ic_spark, nv2 != null ? Ui.OK : Ui.PRIMARY, nv2 != null ? Ui.OK_SOFT : Ui.PRIMARY_SOFT,
                "نسخه " + Updater.currentVersion(this),
                nv2 != null ? "نسخه " + nv2 + " آماده است — بزن" : "بزن تا به‌روزرسانی بررسی شود", null, v -> updateSheet());
        Ui.divider(cu, 64);
        Switch au = Ui.toggle(this, Updater.autoEnabled(this));
        au.setOnCheckedChangeListener((b, on) -> Updater.setAuto(this, on));
        Ui.listRow(cu, R.drawable.ic_bell, Ui.PRIMARY, Ui.PRIMARY_SOFT, "بررسی خودکار (روزی یک بار)",
                "فقط صفحه نسخه‌های برنامه در GitHub خوانده می‌شود؛ هیچ پیامکی جایی فرستاده نمی‌شود", au, v -> au.toggle());
        Ui.divider(cu, 64);
        String cert = Updater.pretty(Updater.ownCertSha256(this));
        Ui.listRow(cu, R.drawable.ic_key, Ui.PRIMARY, Ui.PRIMARY_SOFT, "امضای این برنامه (SHA-256)",
                cert + "\nباید با عدد صفحه GitHub یکی باشد. بزن تا کپی شود.", null, v -> {
                    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("cert", cert));
                    Ui.toast(this, "کپی شد");
                });
        Ui.divider(cu, 64);
        Ui.listRow(cu, R.drawable.ic_inbox, Ui.PRIMARY, Ui.PRIMARY_SOFT, "کد منبع در GitHub",
                Updater.REPO_URL.replace("https://", ""), null,
                v -> open(new Intent(Intent.ACTION_VIEW, Uri.parse(Updater.REPO_URL))));

        Ui.heading(p, "داده‌ها");
        LinearLayout c4 = Ui.card(p);
        c4.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        Ui.listRow(c4, R.drawable.ic_spark, Ui.PRIMARY, Ui.PRIMARY_SOFT, "پاکسازی صندوق پیامک",
                "تبلیغ‌ها را واقعاً از برنامه پیامک پاک کن", null, v -> startActivity(new Intent(this, CleanActivity.class)));
        Ui.divider(c4, 64);
        Ui.listRow(c4, R.drawable.ic_hash, Ui.DANGER, Ui.DANGER_SOFT, "صفر کردن آمار", "عددهای امروز و کل صفر می‌شوند", null,
                v -> Ui.confirm(this, "آمار صفر شود؟", "فهرست فیلترشده‌ها دست نمی‌خورد.", "صفر کن", true,
                        () -> { store.resetStats(); render(); }));
        Ui.divider(c4, 64);
        Ui.listRow(c4, R.drawable.ic_trash, Ui.DANGER, Ui.DANGER_SOFT, "خالی کردن فهرست فیلترشده‌ها", null, null,
                v -> Ui.confirm(this, "کل فهرست پاک شود؟", "قانون‌ها و شماره‌های مسدود سر جایشان می‌مانند.", "پاک کن", true,
                        () -> { store.clearLog(); render(); }));

        TextView about = Ui.tv(this, "AM MESSAGE • نسخه " + Updater.currentVersion(this) + "\nپیامک‌ها فقط روی گوشی خودت می‌مانند. تنها ارتباط اینترنتی، بررسی نسخه جدید از GitHub است.\nنرم‌افزار آزاد با مجوز GPL-3.0 • فونت وزیرمتن (OFL)", 12, Ui.MUTED, false);
        about.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        Ui.add(p, about, 22);
        return sv;
    }

    private void switchRow(LinearLayout parent, int icon, String title, String sub, String opt) {
        Switch s = Ui.toggle(this, store.opt(opt));
        s.setOnCheckedChangeListener((b, on) -> { store.setOpt(opt, on); if (Store.OPT_ENABLED.equals(opt)) render(); });
        Ui.listRow(parent, icon, Ui.PRIMARY, Ui.PRIMARY_SOFT, title, sub, s, v -> s.toggle());
    }

    private void enableSilentMode() {
        GuardService.ensureChannel(this);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        Ui.confirm(this, "یک قدم دیگر",
                "در صفحه‌ای که باز می‌شود، اعلان‌های برنامه پیامک را روی «بی‌صدا» (Silent) بگذار. خاموشش نکن، فقط بی‌صدا.\n\nاز این به بعد AM MESSAGE فقط برای پیامک‌های سالم صدا پخش می‌کند.",
                "باز کن", false, this::openSmsAppNotificationSettings);
        render();
    }

    // ================= update =================
    private void updateSheet() {
        LinearLayout c = Ui.column(this);
        c.addView(Ui.tv(this, "به‌روزرسانی AM MESSAGE", 19, Ui.TEXT, true));
        TextView status = Ui.add(c, Ui.tv(this, "در حال بررسی نسخه جدید…", 14, Ui.MUTED, false), 6);
        LinearLayout body = Ui.column(this);
        c.addView(body, new LinearLayout.LayoutParams(-1, -2));
        final Dialog d = Ui.sheet(this, c);
        d.show();
        new Thread(() -> {
            Updater.Release r = null; String err = null;
            try { r = Updater.latest(); Updater.remember(this, r); } catch (Exception e) { err = e.getMessage(); }
            final Updater.Release rr = r; final String ee = err;
            runOnUiThread(() -> {
                if (!d.isShowing()) return;
                String cur = Updater.currentVersion(this);
                if (ee != null) {
                    status.setText("بررسی نشد. اینترنت را چک کن و دوباره امتحان کن.\n(" + ee + ")");
                    Ui.button(body, "دوباره", 0, Ui.TONAL, v -> { d.dismiss(); updateSheet(); });
                    return;
                }
                if (rr == null || !Updater.newer(rr.version, cur)) {
                    status.setText("✅ نسخه " + cur + " آخرین نسخه است.");
                    Ui.button(body, "بستن", 0, Ui.TONAL, v -> d.dismiss());
                    return;
                }
                status.setText("نسخه " + rr.version + " آماده است (نسخه فعلی: " + cur + ")"
                        + (rr.size > 0 ? " • " + Updater.sizeText(rr.size) : ""));
                if (rr.notes != null && !rr.notes.trim().isEmpty()) {
                    TextView n = Ui.tv(this, rr.notes.trim(), 13.5f, Ui.TEXT, false);
                    n.setMaxLines(14);
                    n.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    n.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 14)));
                    int pd = Ui.dp(this, 12);
                    n.setPadding(pd, pd, pd, pd);
                    Ui.add(body, n, 12);
                }
                if (rr.apkUrl == null || rr.sha256 == null) {
                    Ui.add(body, Ui.tv(this, "این نسخه فایل نصبی تأییدشده ندارد. از صفحه GitHub دانلودش کن.", 13, Ui.WARN, false), 10);
                    Ui.button(body, "باز کردن صفحه نسخه", 0, Ui.TONAL, v -> open(new Intent(Intent.ACTION_VIEW, Uri.parse(rr.page))));
                    return;
                }
                TextView prog = Ui.add(body, Ui.tv(this, "", 13.5f, Ui.MUTED, false), 10);
                final TextView[] btn = new TextView[1];
                btn[0] = Ui.button(body, "دانلود و نصب", R.drawable.ic_spark, Ui.FILLED, v -> {
                    if (!Updater.canInstall(this)) {
                        Ui.confirm(this, "یک اجازه لازم است",
                                "برای نصب به‌روزرسانی، اندروید باید اجازه «نصب برنامه‌های ناشناس» را برای AM MESSAGE بدهد. در صفحه‌ای که باز می‌شود کلید را روشن کن و برگرد.",
                                "باز کن", false, () -> open(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:" + getPackageName()))));
                        return;
                    }
                    btn[0].setEnabled(false);
                    btn[0].setAlpha(0.5f);
                    d.setCancelable(false);
                    new Thread(() -> {
                        try {
                            java.io.File f = Updater.download(this, rr, (step, pct) -> runOnUiThread(() -> {
                                if ("download".equals(step)) prog.setText("در حال دانلود… " + (pct >= 0 ? Ui.fa(pct) + "٪" : ""));
                                else if ("hash_ok".equals(step)) prog.setText("✓ دانلود کامل شد\n✓ کد SHA-256 با GitHub یکی است");
                                else if ("sig_ok".equals(step)) prog.setText("✓ دانلود کامل شد\n✓ کد SHA-256 با GitHub یکی است\n✓ امضا با برنامه فعلی یکی است\nدر حال باز کردن نصب…");
                            }));
                            Updater.install(this, f);
                            runOnUiThread(() -> d.setCancelable(true));
                        } catch (Exception e) {
                            String m = e.getMessage() == null ? "" : e.getMessage();
                            String msg = "BAD_HASH".equals(m) ? "❌ فایل دانلودشده با کد SHA-256 در GitHub یکی نبود و نصب نشد."
                                    : "BAD_SIGNATURE".equals(m) ? "❌ امضای فایل با برنامه فعلی یکی نبود و نصب نشد. (ممکن است فایل دستکاری شده باشد)"
                                    : "NO_HASH".equals(m) ? "❌ برای این نسخه کد SHA-256 منتشر نشده؛ نصب نشد."
                                    : "❌ دانلود انجام نشد: " + m;
                            runOnUiThread(() -> {
                                prog.setText(msg);
                                prog.setTextColor(Ui.DANGER);
                                d.setCancelable(true);
                                btn[0].setEnabled(true);
                                btn[0].setAlpha(1f);
                            });
                        }
                    }).start();
                });
                Ui.add(body, Ui.tv(this, "قبل از نصب، AM MESSAGE بررسی می‌کند که فایل دقیقاً همان فایل GitHub باشد و با همان کلید برنامه فعلی امضا شده باشد.", 12, Ui.MUTED, false), 8);
            });
        }).start();
    }

    // ================= setup =================
    private void setupSheet() {
        LinearLayout c = Ui.column(this);
        c.addView(Ui.tv(this, "فعال‌سازی AM MESSAGE", 19, Ui.TEXT, true));
        Ui.add(c, Ui.tv(this, "برای اینکه برنامه پیامک‌های تبلیغاتی را ببیند و کنار بگذارد، دسترسی به اعلان‌ها لازم است.", 13.5f, Ui.MUTED, false), 6);
        step(c, "۱", "دکمه زیر را بزن و کلید AM MESSAGE را روشن کن.");
        final Dialog[] d = new Dialog[1];
        Ui.button(c, "روشن کردن دسترسی اعلان‌ها", R.drawable.ic_bell, Ui.FILLED, v -> { d[0].dismiss(); openListenerSettings(); });
        step(c, "۲", "اگر کلید خاکستری بود یا «تنظیمات محدودشده» آمد: دکمه زیر را بزن، سه‌نقطه ⋮ بالای صفحه ← «اجازه دادن به تنظیمات محدودشده». بعد دوباره قدم ۱.");
        Ui.button(c, "باز کردن اطلاعات برنامه", R.drawable.ic_settings, Ui.TONAL, v -> { d[0].dismiss(); openAppInfo(); });
        d[0] = Ui.sheet(this, c);
        d[0].show();
    }

    private void step(LinearLayout c, String num, String text) {
        LinearLayout r = Ui.row(this);
        r.setGravity(Gravity.TOP);
        TextView n = Ui.tv(this, num, 13, Ui.PRIMARY, true);
        n.setGravity(Gravity.CENTER);
        n.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        n.setBackground(Ui.round(Ui.PRIMARY_SOFT, Ui.dp(this, 100)));
        r.addView(n, new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26)));
        TextView t = Ui.tv(this, text, 14, Ui.TEXT, false);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1);
        tl.setMarginStart(Ui.dp(this, 10));
        r.addView(t, tl);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = Ui.dp(this, 16);
        c.addView(r, rl);
    }
}
