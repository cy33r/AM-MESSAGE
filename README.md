<div dir="rtl">

# AM MESSAGE

**محافظ هوشمند پیامک‌های تبلیغاتی برای اندروید** — کنار برنامه پیامک خودت (Google Messages یا پیام‌های سامسونگ) کار می‌کند و پیامک‌های تبلیغاتی را بی‌صدا کنار می‌گذارد.

[English below ⬇](#english)

## امکانات

- فیلتر با **کلمه‌های کلیدی** (مثل «لغو11»، «جشنواره»، «قرعه‌کشی»). فاصله، نیم‌فاصله، علامت‌ها و «ي/ك» عربی خودکار نادیده گرفته می‌شوند.
- **مسدود کردن شماره**: تکی، چندتایی، یا کل یک **سری شماره** (مثلاً همه ۳۰۰۰۱۲…).
- **کلمه‌های امن**: پیامک‌هایی که «رمز»، «کد تایید»، «واریز» و… دارند هیچ‌وقت فیلتر نمی‌شوند.
- پیامک **مخاطبین** فیلتر نمی‌شود. فهرست **فرستنده‌های مجاز** هم داری.
- فهرست پیامک‌های فیلترشده، با جستجو و انتخاب چندتایی.
- **پاکسازی صندوق**: برنامه چند دقیقه برنامه پیامک پیش‌فرض می‌شود، تبلیغ‌ها را واقعاً پاک می‌کند و بعد برنامه پیامک خودت را برمی‌گرداند.
- حالت کاملاً بی‌صدا، حالت تاریک، رابط فارسی.
- **به‌روزرسانی داخل برنامه** از همین صفحه GitHub، با بررسی امضا و SHA-256.

## دانلود و نصب

1. از صفحه **[Releases](../../releases/latest)** فایل `AM-MESSAGE-vX.Y.Z.apk` را دانلود کن.
2. روی فایل بزن و نصب کن. اگر Play Protect هشدار داد: «جزئیات بیشتر» ← «نصب در هر صورت».
3. برنامه را باز کن و «فعال‌سازی» را بزن تا دسترسی اعلان‌ها را بدهی. اگر کلید خاکستری بود: اطلاعات برنامه ← ⋮ ← «اجازه دادن به تنظیمات محدودشده».

## چطور مطمئن شوم فایل اصل است؟

هر نسخه **روی سرورهای GitHub** و از همین کدها ساخته می‌شود، نه روی کامپیوتر کسی. هیچ‌کس نمی‌تواند فایل را بین راه عوض کند، بدون اینکه این بررسی‌ها خراب شوند:

| بررسی | چطور |
|---|---|
| **امضای برنامه** | در برنامه: تنظیمات ← «امضای این برنامه». یا با برنامه آزاد [AppVerifier](https://github.com/soupslurpr/AppVerifier). باید دقیقاً این عدد باشد ⬇ |
| **SHA-256 فایل** | در یادداشت هر نسخه و فایل `.sha256` کنارش آمده است. |
| **ساخته‌شده توسط GitHub** | `gh attestation verify AM-MESSAGE-vX.Y.Z.apk --repo cy33r/AM-MESSAGE` |

**اثر انگشت امضای رسمی (SHA-256):**

</div>

```
06:96:1B:B4:B3:E9:71:2B:60:D5:84:18:44:69:B9:49:32:75:C2:1D:1C:5F:AA:7D:99:4C:CB:5D:29:21:80:70
```

<div dir="rtl">

به‌روزرسانی داخل برنامه هم قبل از نصب، همین دو چیز را خودش بررسی می‌کند: SHA-256 فایل باید با GitHub یکی باشد و امضایش با برنامه نصب‌شده. اندروید هم نصب نسخه‌ای را که امضای دیگری دارد رد می‌کند.

## حریم خصوصی و دسترسی‌ها

- پیامک‌ها و فهرست‌هایت **فقط روی گوشی خودت** می‌مانند. برنامه هیچ سروری ندارد و هیچ پیامکی جایی فرستاده نمی‌شود.
- **تنها ارتباط اینترنتی** خواندن صفحه نسخه‌های همین مخزن در GitHub است (`api.github.com`)، روزی یک بار. می‌توانی در تنظیمات خاموشش کنی. کد این بخش: [`Updater.java`](src/ir/smsguard/Updater.java).

| دسترسی | برای چه |
|---|---|
| دسترسی به اعلان‌ها | دیدن اعلان پیامک‌ها و حذف اعلان تبلیغ‌ها |
| SMS / MMS / مخاطبین | فقط وقتی برای «پاکسازی صندوق» موقتاً برنامه پیش‌فرض شوی |
| اینترنت، نصب بسته | بررسی و نصب نسخه جدید از GitHub |
| اجرا بعد از روشن شدن گوشی، باتری | تا محافظ همیشه وصل بماند |

## ساختن از روی کد

بدون Gradle، فقط با ابزارهای خط فرمان اندروید (`platforms;android-36` و `build-tools;36.1.0`) و JDK 17:

</div>

```bash
export ANDROID_HOME=~/Android/Sdk
./build.sh            # build/AM-MESSAGE.apk (signed with a throwaway debug key)
```

<div dir="rtl">

## برای نگه‌دارنده: انتشار نسخه جدید

1. در GitHub: **Releases ← Draft a new release** ← تگ جدید مثل `v2.1.1` بساز ← توضیح تغییرات را بنویس ← **Publish**.
2. چند دقیقه بعد، GitHub Actions خودش فایل APK امضاشده، `.sha256` و گواهی ساخت را به همان نسخه اضافه می‌کند.
3. نصب‌شده‌ها خودشان نسخه جدید را می‌بینند.

شماره نسخه از روی تگ گذاشته می‌شود، مثلاً `v2.1.1` ← versionName ‏`2.1.1`، versionCode ‏`20101`.
Secrets لازم (Settings ← Secrets and variables ← Actions): `KEYSTORE_B64`، `KEYSTORE_PASSWORD`، `KEY_ALIAS`.

## مجوز

نرم‌افزار آزاد با مجوز **GNU GPL v3.0**. متن کامل: [LICENSE](LICENSE). فونت [وزیرمتن](https://github.com/rastikerdar/vazirmatn) با مجوز SIL OFL 1.1.

</div>

---

<a id="english"></a>

## English

**AM MESSAGE** is an Android app that silently filters advertising SMS, working alongside your normal SMS app (Google Messages, Samsung Messages).

- Keyword filters with Persian-aware normalisation (spacing, ZWNJ, punctuation, Arabic ي/ك ignored)
- Block single numbers, many at once, or a whole number series (prefix)
- Safe words (OTP, bank) and allowed senders always pass
- Filtered-messages log with search and multi-select
- Optional inbox cleanup (temporarily becomes the default SMS app to really delete ads)
- In-app updates from GitHub Releases. Before installing, the app checks the SHA-256 against the release and the signing certificate against the installed app.

**Verify a download:** official signing certificate SHA-256
`06:96:1B:B4:B3:E9:71:2B:60:D5:84:18:44:69:B9:49:32:75:C2:1D:1C:5F:AA:7D:99:4C:CB:5D:29:21:80:70`.
Every release APK is built by GitHub Actions from this repository and carries a build-provenance attestation:
`gh attestation verify AM-MESSAGE-vX.Y.Z.apk --repo cy33r/AM-MESSAGE`.

**Privacy:** no servers, no analytics. The only network request is reading this repository's latest release from `api.github.com` (can be turned off).

**Build:** `ANDROID_HOME=… ./build.sh` (no Gradle; needs platform 36, build-tools 36.1.0, JDK 17).

**License:** GPL-3.0. Vazirmatn font under SIL OFL 1.1.
