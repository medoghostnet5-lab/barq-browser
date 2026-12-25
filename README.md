# متصفح برق | Barq Browser

متصفح أندرويد **بسيط، سريع، وآمن** مبني بلغة **Kotlin Native + Android WebView** بدون إضافات ثقيلة أو متتبعات.

A **simple, fast, and secure** Android browser built natively with **Kotlin + Android WebView** and Material 3.

## تحميل مباشر للتجربة | Direct APK Download

- **[حمّل BarqBrowser-v1.0.0-debug.apk (5.8 MB)](https://github.com/medoghostnet5-lab/barq-browser/raw/main/releases/BarqBrowser-v1.0.0-debug.apk)**
- عند التثبيت على أندرويد، قد يطلب النظام السماح بـ **«تثبيت التطبيقات غير المعروفة»** لأنها نسخة تجريبية (Debug).

## الميزات الرئيسية | Key Features

- **حظر الإعلانات وأدوات التتبع (Ad & Tracker Blocker):**
  - فحص سريع للروابط داخل `shouldInterceptRequest` باستخدام قائمة محلية (`assets/blocklist.txt`) تشمل شبكات الإعلانات والمتعقبات ومعدّني العملات.
  - مطابقة النطاقات الفرعية في O(labels) مع عدّاد مباشر لكل تبويب وإجمالي في درع الخصوصية.
- **الأمان وفرض HTTPS:**
  - ترقية تلقائية لروابط `http://` إلى `https://` (مع استثناء عناوين التطوير المحلية مثل `localhost` و`127.0.0.1` و`192.168.*`).
  - تحذير واضح عند وجود خطأ في شهادة SSL (لا يتجاوز الخطأ بصمت أبداً).
  - حظر المخططات الخطرة (`javascript:`, `file:`, `content:`, `data:`) وطلب تأكيد قبل فتح تطبيقات خارجية (`intent:`, `tel:`, `mailto:`).
  - منع المحتوى المختلط (`MIXED_CONTENT_NEVER_ALLOW`) وتفعيل `safeBrowsingEnabled`.
- **وضع التصفح الخاص (Incognito):**
  - عزل ملف التعريف عبر `androidx.webkit` `MULTI_PROFILE` عند دعم الجهاز (مع مسح تلقائي عند الإغلاق على الأجهزة الأقدم).
  - لا يُحفظ السجل أو سجل التحميلات في التصفح الخاص.
  - تفعيل `FLAG_SECURE` لمنع التقاط الشاشة وإخفاء المعاينة في قائمة التطبيقات الحديثة.
- **مدير تحميلات آمن:**
  - تنظيف أسماء الملفات من المسارات الخبيثة (`../`) ومحارف التحكم.
  - تصنيف مستوى المخاطرة (منخفض / متوسط / مرتفع) مع تحذير واضح للملفات التنفيذية والتثبيت (`.apk`, `.exe`, `.sh`, إلخ).
- **التبويبات والمفضلة والسجل والبحث السريع:**
  - صفحة بداية محلية سريعة (0ms) تعرض إحصائيات درع الخصوصية واختصارات الوصول السريع.
  - شريط عنوان ذكي يدعم البحث المباشر (DuckDuckGo افتراضياً، Brave، Startpage، Google).
- **دعم اللغتين العربية (RTL) والإنجليزية (LTR):**
  - تبديل فوري للغة والاتجاه من الإعدادات عبر `AppCompatDelegate.setApplicationLocales`.

## البنية | Project Structure

```
barq-browser/
├── app/src/main/
│   ├── assets/blocklist.txt                  # قائمة حظر الإعلانات والمتعقبات
│   ├── java/com/barq/browser/
│   │   ├── BarqApp.kt                        # تهيئة التطبيق والدرع واللغة
│   │   ├── MainActivity.kt                   # الواجهة الرئيسية والتنقل والتحميلات
│   │   ├── browser/                          # TabManager وWebView المحصّن وعملاء الأمان
│   │   ├── data/BrowserStore.kt              # تخزين محلي خفيف (بدون نسخ احتياطي سحابي)
│   │   ├── model/BrowserModels.kt            # نماذج البيانات
│   │   ├── security/                         # AdBlocker وUrlSafetyHelper وDownloadSecurityHelper
│   │   └── ui/                               # شاشة البداية والحوارات والقوائم
│   └── res/                                  # موارد Material 3، values (EN) وvalues-ar (AR)
└── app/src/test/java/com/barq/browser/       # اختبارات JUnit لمحركات الأمان
```

## البناء والتشغيل | Build & Test

```bash
# تشغيل اختبارات الوحدة + بناء ملف APK (Debug)
gradle testDebugUnitTest assembleDebug

# ناتج البناء:
# app/build/outputs/apk/debug/app-debug.apk

# بناء نسخة Release (مع R8/ProGuard)
gradle assembleRelease
```

## التثبيت على هاتف أندرويد | Install on Android

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```
