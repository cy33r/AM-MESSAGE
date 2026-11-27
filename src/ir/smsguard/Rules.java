package ir.smsguard;

import java.util.List;

/** Pure filtering logic (no Android dependencies, so it can be tested on a normal JVM). */
public final class Rules {

    public static final class Verdict {
        public final boolean spam;
        public final String reason;
        Verdict(boolean spam, String reason) { this.spam = spam; this.reason = reason; }
    }

    private Rules() {}

    /**
     * Normalizes Persian/Arabic text so tricks like "لغو ۱۱", "لغو:11", "ل.غ.و11" or
     * Arabic ي/ك all look the same. Keeps only letters and digits, lower-cased.
     */
    public static String normalize(CharSequence in) {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder(in.length());
        for (int i = 0; i < in.length(); i++) {
            char c = in.charAt(i);
            switch (c) {
                case 'ي': case 'ى': case 'ئ': c = 'ی'; break;
                case 'ك': c = 'ک'; break;
                case 'ة': c = 'ه'; break;
                case 'أ': case 'إ': case 'آ': case 'ٱ': c = 'ا'; break;
                case 'ؤ': c = 'و'; break;
                default: break;
            }
            if (c >= '۰' && c <= '۹') c = (char) ('0' + (c - '۰'));
            else if (c >= '٠' && c <= '٩') c = (char) ('0' + (c - '٠'));
            // Arabic diacritics and tatweel
            if ((c >= 'ً' && c <= 'ٟ') || c == 'ٰ' || c == 'ـ') continue;
            if (Character.isLetterOrDigit(c)) sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    /** Digits only (after converting Persian/Arabic digits). */
    public static String digits(CharSequence in) {
        String n = normalize(in);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (c >= '0' && c <= '9') sb.append(c);
        }
        return sb.toString();
    }

    public static boolean hasDigit(CharSequence s) {
        return !digits(s).isEmpty();
    }

    /** Strips country code / leading zero: 00989121234567, +989121234567, 09121234567 -> 9121234567 */
    static String core(String d) {
        if (d.startsWith("0098")) return d.substring(4);
        if (d.startsWith("98") && d.length() >= 12) return d.substring(2);
        if (d.startsWith("0")) return d.substring(1);
        return d;
    }

    /** Same number, ignoring a +98 / 0098 / 0 in front of either one. */
    static boolean sameNumber(String a, String b) {
        if (a.equals(b) || core(a).equals(core(b))) return true;
        String[] cc = {"0098", "98", "0"};
        for (String c : cc) {
            if (a.equals(c + b) || b.equals(c + a)) return true;
        }
        return false;
    }

    private static boolean prefixMatch(String senderDigits, String prefix) {
        if (prefix.isEmpty() || senderDigits.isEmpty()) return false;
        if (senderDigits.startsWith(prefix)) return true;
        String[] cc = {"0098", "98", "0"};
        for (String c : cc) {
            if (senderDigits.startsWith(c) && senderDigits.substring(c.length()).startsWith(prefix)) return true;
        }
        return false;
    }

    /**
     * @param sender        sender name or number as shown in the notification
     * @param text          message text
     * @param keywords      spam keywords
     * @param safeWords     words that always let a message through (OTP, bank)
     * @param prefixes      spam sender number prefixes
     * @param allowed       senders that are never filtered
     * @param trustNamed    if true, senders shown by a name (no digits at all) are never filtered
     */
    public static Verdict check(CharSequence sender, CharSequence text,
                                List<String> keywords, List<String> safeWords,
                                List<String> prefixes, List<String> allowed,
                                boolean trustNamed) {
        return check(sender, text, keywords, safeWords, prefixes, allowed,
                java.util.Collections.<String>emptyList(), trustNamed);
    }

    /** True if the sender equals one of the entries (numbers compared without country code). */
    public static boolean senderIn(CharSequence sender, List<String> entries) {
        String nSender = normalize(sender);
        String dSender = digits(sender);
        for (String a : entries) {
            String na = normalize(a);
            if (na.isEmpty()) continue;
            if (na.equals(nSender)) return true;
            String da = digits(a);
            if (!da.isEmpty() && da.length() == na.length() && !dSender.isEmpty()
                    && dSender.length() == nSender.length()
                    && sameNumber(dSender, da))
                return true;
        }
        return false;
    }

    public static Verdict check(CharSequence sender, CharSequence text,
                                List<String> keywords, List<String> safeWords,
                                List<String> prefixes, List<String> allowed,
                                List<String> blocked, boolean trustNamed) {
        String nSender = normalize(sender);
        String dSender = digits(sender);
        String nText = normalize(text);

        if (senderIn(sender, allowed)) return new Verdict(false, "فرستنده مجاز");
        if (senderIn(sender, blocked)) return new Verdict(true, "شماره مسدود");
        if (trustNamed && nSender.length() > 0 && dSender.isEmpty())
            return new Verdict(false, "مخاطب ذخیره‌شده");

        for (String s : safeWords) {
            String ns = normalize(s);
            if (!ns.isEmpty() && nText.contains(ns)) return new Verdict(false, "کلمه امن: " + s);
        }
        for (String k : keywords) {
            String nk = normalize(k);
            if (!nk.isEmpty() && (nText.contains(nk) || nSender.contains(nk)))
                return new Verdict(true, "کلمه: " + k);
        }
        for (String p : prefixes) {
            String dp = digits(p);
            if (prefixMatch(dSender, dp)) return new Verdict(true, "پیش‌شماره: " + p);
        }
        return new Verdict(false, "");
    }
}
