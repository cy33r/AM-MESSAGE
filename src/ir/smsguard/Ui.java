package ir.smsguard;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** AM MESSAGE design system: colours, fonts and ready-made components (no external libraries). */
final class Ui {
    private Ui() {}

    // ---- palette (set by init) ----
    static boolean dark;
    static int BG, SURFACE, SURFACE2, LINE, TEXT, MUTED, PRIMARY, ON_PRIMARY, PRIMARY_SOFT,
            DANGER, DANGER_SOFT, OK, OK_SOFT, WARN, WARN_SOFT, GRAD_A, GRAD_B;
    static Typeface REG, BOLD;

    static void init(Context c) {
        dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            BG = 0xFF0E1014; SURFACE = 0xFF171A20; SURFACE2 = 0xFF21252D; LINE = 0xFF2A2F38;
            TEXT = 0xFFECEEF3; MUTED = 0xFF9AA1AD; PRIMARY = 0xFF8E8CF7; ON_PRIMARY = 0xFF14132E;
            PRIMARY_SOFT = 0xFF26254A; DANGER = 0xFFFF6B6E; DANGER_SOFT = 0xFF3A1D20;
            OK = 0xFF4CC38A; OK_SOFT = 0xFF15301F; WARN = 0xFFF5B74E; WARN_SOFT = 0xFF33270F;
            GRAD_A = 0xFF4F46E5; GRAD_B = 0xFF7C3AED;
        } else {
            BG = 0xFFF4F5FA; SURFACE = 0xFFFFFFFF; SURFACE2 = 0xFFEEF0F6; LINE = 0xFFE4E7EE;
            TEXT = 0xFF14161C; MUTED = 0xFF6B7280; PRIMARY = 0xFF5B5BD6; ON_PRIMARY = 0xFFFFFFFF;
            PRIMARY_SOFT = 0xFFECECFD; DANGER = 0xFFE5484D; DANGER_SOFT = 0xFFFDECEC;
            OK = 0xFF1F9D61; OK_SOFT = 0xFFE6F6EE; WARN = 0xFFB7791F; WARN_SOFT = 0xFFFDF3E1;
            GRAD_A = 0xFF6366F1; GRAD_B = 0xFF8B5CF6;
        }
        if (REG == null) {
            try {
                REG = Typeface.createFromAsset(c.getAssets(), "fonts/Vazirmatn-FD-Regular.ttf");
                BOLD = Typeface.createFromAsset(c.getAssets(), "fonts/Vazirmatn-FD-Bold.ttf");
            } catch (Exception e) { REG = Typeface.DEFAULT; BOLD = Typeface.DEFAULT_BOLD; }
        }
    }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static void styleWindow(Activity a) {
        Window w = a.getWindow();
        w.getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.setDecorFitsSystemWindows(false);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        try {
            int light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            w.getInsetsController().setSystemBarsAppearance(dark ? 0 : light, light);
        } catch (Throwable ignored) {}
        w.getDecorView().setBackgroundColor(BG);
    }

    // ---- drawables ----
    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable gradient(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{GRAD_A, GRAD_B});
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static Drawable ripple(Drawable content, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
    }

    static Drawable icon(Context c, int res, int tint) {
        Drawable d = c.getDrawable(res).mutate();
        d.setTint(tint);
        return d;
    }

    static ImageView iconView(Context c, int res, int tint, int sizeDp) {
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(icon(c, res, tint));
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return iv;
    }

    /** Icon inside a soft coloured circle/rounded square. */
    static FrameLayout iconBadge(Context c, int res, int tint, int bg, int sizeDp) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(round(bg, dp(c, sizeDp * 0.32f)));
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(icon(c, res, tint));
        int ic = Math.round(sizeDp * 0.52f);
        f.addView(iv, new FrameLayout.LayoutParams(dp(c, ic), dp(c, ic), Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return f;
    }

    // ---- text ----
    static TextView tv(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? BOLD : REG);
        t.setLineSpacing(0, 1.18f);
        t.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setIncludeFontPadding(true);
        return t;
    }

    static TextView add(ViewGroup p, TextView t, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(p.getContext(), topDp);
        p.addView(t, lp);
        return t;
    }

    static TextView heading(ViewGroup p, String s) {
        TextView t = tv(p.getContext(), s, 13, MUTED, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        Context c = p.getContext();
        lp.topMargin = dp(c, 18); lp.bottomMargin = dp(c, 8);
        lp.setMarginStart(dp(c, 6));
        p.addView(t, lp);
        return t;
    }

    // ---- containers ----
    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static ScrollView scroller(Context c, LinearLayout inner, int padDp) {
        ScrollView sv = new ScrollView(c);
        sv.setFillViewport(true);
        sv.setClipToPadding(false);
        sv.setVerticalScrollBarEnabled(false);
        int p = dp(c, padDp);
        inner.setPadding(p, p, p, dp(c, 28));
        sv.addView(inner, new ViewGroup.LayoutParams(-1, -2));
        return sv;
    }

    static LinearLayout card(ViewGroup parent) {
        Context c = parent.getContext();
        LinearLayout l = column(c);
        l.setBackground(round(SURFACE, dp(c, 20)));
        int p = dp(c, 16);
        l.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(c, 10);
        parent.addView(l, lp);
        return l;
    }

    static void clickable(View v, int bgColor, float radiusDp, View.OnClickListener l) {
        Context c = v.getContext();
        v.setBackground(ripple(round(bgColor, dp(c, radiusDp)), dark ? 0x22FFFFFF : 0x14000000));
        v.setOnClickListener(l);
    }

    // ---- buttons ----
    static final int FILLED = 0, TONAL = 1, DANGER_BTN = 2, GHOST = 3;

    static TextView button(ViewGroup parent, String label, int iconRes, int style, View.OnClickListener l) {
        Context c = parent.getContext();
        TextView b = tv(c, label, 15, TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        int bg, fg;
        switch (style) {
            case FILLED: bg = PRIMARY; fg = ON_PRIMARY; break;
            case DANGER_BTN: bg = DANGER_SOFT; fg = DANGER; break;
            case GHOST: bg = Color.TRANSPARENT; fg = PRIMARY; break;
            default: bg = PRIMARY_SOFT; fg = PRIMARY; break;
        }
        b.setTextColor(fg);
        if (iconRes != 0) {
            Drawable d = icon(c, iconRes, fg);
            d.setBounds(0, 0, dp(c, 20), dp(c, 20));
            b.setCompoundDrawablesRelative(d, null, null, null);
            b.setCompoundDrawablePadding(dp(c, 8));
        }
        int ph = dp(c, 18);
        b.setPadding(ph, 0, ph, 0);
        clickable(b, bg, 14, l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(c, 50));
        lp.topMargin = dp(c, 10);
        parent.addView(b, lp);
        return b;
    }

    /** Small pill button for inline actions. */
    static TextView pill(Context c, String label, int fg, int bg, View.OnClickListener l) {
        TextView b = tv(c, label, 13, fg, true);
        b.setGravity(Gravity.CENTER);
        int ph = dp(c, 14), pv = dp(c, 7);
        b.setPadding(ph, pv, ph, pv);
        clickable(b, bg, 100, l);
        return b;
    }

    // ---- inputs ----
    static EditText input(Context c, String hint, boolean multi) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(TEXT);
        e.setTextSize(15);
        e.setTypeface(REG);
        e.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        e.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        e.setBackground(round(SURFACE2, dp(c, 14)));
        int p = dp(c, 14);
        e.setPadding(p, dp(c, 12), p, dp(c, 12));
        if (multi) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMinLines(3);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else e.setSingleLine(true);
        return e;
    }

    // ---- list rows ----
    /** A settings-style row: icon badge, title, subtitle and optional end view. */
    static LinearLayout listRow(ViewGroup parent, int iconRes, int tint, int badgeBg, String title,
                                String sub, View end, View.OnClickListener l) {
        Context c = parent.getContext();
        LinearLayout r = row(c);
        int p = dp(c, 12);
        r.setPadding(p, p, p, p);
        if (iconRes != 0) {
            FrameLayout b = iconBadge(c, iconRes, tint, badgeBg, 40);
            r.addView(b);
        }
        LinearLayout txt = column(c);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1);
        tl.setMarginStart(dp(c, iconRes != 0 ? 12 : 0));
        tl.setMarginEnd(dp(c, 8));
        r.addView(txt, tl);
        txt.addView(tv(c, title, 15, TEXT, true));
        if (sub != null && !sub.isEmpty()) {
            TextView s = tv(c, sub, 12.5f, MUTED, false);
            txt.addView(s);
        }
        if (end != null) r.addView(end);
        if (l != null) clickable(r, SURFACE, 16, l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        parent.addView(r, lp);
        return r;
    }

    static Switch toggle(Context c, boolean on) {
        Switch s = new Switch(c);
        s.setChecked(on);
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{Color.WHITE, dark ? 0xFFB9BEC8 : Color.WHITE}));
        s.setTrackTintList(new ColorStateList(st, new int[]{PRIMARY, dark ? 0xFF3A404B : 0xFFCDD2DC}));
        s.setTrackTintMode(android.graphics.PorterDuff.Mode.SRC);
        return s;
    }

    static View divider(ViewGroup parent, int insetStartDp) {
        Context c = parent.getContext();
        View v = new View(c);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(c, 0.7f)));
        lp.setMarginStart(dp(c, insetStartDp));
        parent.addView(v, lp);
        return v;
    }

    // ---- avatar ----
    private static final int[] AV = {0xFF6366F1, 0xFF0EA5E9, 0xFF10B981, 0xFFF59E0B, 0xFFEF4444,
            0xFFEC4899, 0xFF8B5CF6, 0xFF14B8A6};

    static View avatar(Context c, String sender, int sizeDp) {
        FrameLayout f = new FrameLayout(c);
        int col = AV[Math.abs((sender == null ? "" : sender).hashCode()) % AV.length];
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(dark ? blend(col, SURFACE, 0.55f) : blend(col, Color.WHITE, 0.82f));
        f.setBackground(g);
        String s = sender == null ? "" : sender.trim();
        boolean numeric = !s.isEmpty() && !Rules.digits(s).isEmpty()
                && Rules.digits(s).length() >= Rules.normalize(s).length();
        if (s.isEmpty() || numeric) {
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(icon(c, numeric ? R.drawable.ic_hash : R.drawable.ic_user, col));
            int ic = Math.round(sizeDp * 0.48f);
            f.addView(iv, new FrameLayout.LayoutParams(dp(c, ic), dp(c, ic), Gravity.CENTER));
        } else {
            TextView t = tv(c, s.substring(0, s.offsetByCodePoints(0, 1)), sizeDp * 0.4f, col, true);
            t.setGravity(Gravity.CENTER);
            t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            f.addView(t, new FrameLayout.LayoutParams(-1, -1));
        }
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return f;
    }

    static int blend(int a, int b, float t) {
        int r = (int) (Color.red(a) * (1 - t) + Color.red(b) * t);
        int g = (int) (Color.green(a) * (1 - t) + Color.green(b) * t);
        int bl = (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t);
        return Color.rgb(r, g, bl);
    }

    static TextView chipLabel(Context c, String s, int fg, int bg) {
        TextView t = tv(c, s, 11.5f, fg, true);
        int ph = dp(c, 8), pv = dp(c, 2);
        t.setPadding(ph, pv, ph, pv);
        t.setBackground(round(bg, dp(c, 100)));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    // ---- dialogs ----
    static Dialog sheet(Activity a, View content) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = column(a);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(SURFACE);
        float r = dp(a, 26);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(g);
        int p = dp(a, 18);
        box.setPadding(p, dp(a, 10), p, dp(a, 24));
        final int pad24 = dp(a, 24), pad10 = dp(a, 10);
        box.setOnApplyWindowInsetsListener((v, ins) -> {
            int nb = ins.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom;
            v.setPadding(p, pad10, p, pad24 + nb);
            return ins;
        });
        View handle = new View(a);
        handle.setBackground(round(LINE, dp(a, 3)));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(a, 40), dp(a, 5));
        hl.gravity = Gravity.CENTER_HORIZONTAL;
        hl.bottomMargin = dp(a, 12);
        box.addView(handle, hl);
        box.addView(content, new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        d.setContentView(sv);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
            w.setDimAmount(0.45f);
        }
        return d;
    }

    interface Pick { void on(int which); }

    /** Bottom sheet with a title and tappable options. Each option: {iconRes, label, colorFlag(0 normal,1 danger)}. */
    static Dialog options(Activity a, String title, String subtitle, Object[][] opts, Pick pick) {
        LinearLayout col = column(a);
        if (title != null) col.addView(tv(a, title, 17, TEXT, true));
        if (subtitle != null) add(col, tv(a, subtitle, 13, MUTED, false), 4);
        final Dialog[] holder = new Dialog[1];
        LinearLayout list = column(a);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
        ll.topMargin = dp(a, 10);
        col.addView(list, ll);
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            int res = (Integer) opts[i][0];
            boolean danger = opts[i].length > 2 && Integer.valueOf(1).equals(opts[i][2]);
            int tint = danger ? DANGER : PRIMARY;
            listRow(list, res, tint, danger ? DANGER_SOFT : PRIMARY_SOFT, (String) opts[i][1], null, null, v -> {
                if (holder[0] != null) holder[0].dismiss();
                pick.on(idx);
            });
        }
        holder[0] = sheet(a, col);
        holder[0].show();
        return holder[0];
    }

    static void confirm(Activity a, String title, String msg, String ok, boolean danger, Runnable yes) {
        LinearLayout col = column(a);
        col.addView(tv(a, title, 18, TEXT, true));
        if (msg != null) add(col, tv(a, msg, 14, MUTED, false), 6);
        final Dialog[] d = new Dialog[1];
        button(col, ok, 0, danger ? DANGER_BTN : FILLED, v -> { d[0].dismiss(); yes.run(); });
        button(col, "انصراف", 0, GHOST, v -> d[0].dismiss());
        d[0] = sheet(a, col);
        d[0].show();
    }

    static void toast(Context c, String s) {
        android.widget.Toast.makeText(c, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    static String fa(long n) {
        String s = String.valueOf(n);
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) b.append(ch >= '0' && ch <= '9' ? (char) ('۰' + (ch - '0')) : ch);
        return b.toString();
    }
}
