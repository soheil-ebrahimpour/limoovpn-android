package app.openconnect;

import android.content.Context;

import java.util.HashMap;
import java.util.Map;

/** Shared language preference and copy for the Limoo-owned screens. */
final class LimooUi {
    private static final String PREFS = "limoo_ui";
    private static final Map<String, String> EN = new HashMap<>();

    static {
        add("اتصال امن و ساده", "Secure VPN, made simple");
        add("برای اتصال، دکمه را بزن.", "Tap the button to connect.");
        add("وضعیت حساب در حال بارگذاری…", "Loading account status…");
        add("اتصال داخلی اندروید؛ برنامهٔ دیگری لازم نیست.", "Built-in Android VPN. No extra app needed.");
        add("تونل OpenConnect با ورود امن حساب خودت.", "OpenConnect tunnel using your secure account sign-in.");
        add("اطلاعات اتصال از پنل کامل دریافت نشد.", "Connection details are incomplete.");
        add("سروری برای اتصال پیدا نشد.", "No server is available to connect.");
        add("اندروید فقط یک‌بار اجازهٔ VPN می‌پرسد.", "Android asks for VPN permission once.");
        add("پس از قطعی ناخواسته دوباره وصل می‌شود.", "Reconnects after an unexpected drop.");
        add("اگر سروری پاسخ نداد، بعدی را امتحان می‌کند.", "Tries the next server if one doesn't respond.");
        add("به‌روزرسانی کن.", "Refresh the page.");
        add("فقط بار اول، اندروید اجازهٔ VPN رو می‌پرسه؛ بعدش به همین صفحه برمی‌گردی.", "Android asks for VPN permission once, then returns here.");
        add("حساب و مصرف", "Account & usage");
        add("وضعیت اشتراک، حجم و زمان باقی‌مونده", "Subscription, data and remaining time");
        add("مدیریت اشتراک در پنل کاربری", "Manage subscription in portal");
        add("سرعت اتصال", "Connection speed");
        add("یک آزمون سبک روی اینترنت همین اتصال می‌گیریم؛ حدود ۵ مگابایت مصرف می‌شه.", "A quick test of this connection uses about 5 MB.");
        add("کیفیت مسیر فعلی", "Current route quality");
        add("برای دیدن نتیجه، آزمون سرعت رو شروع کن.", "Run a speed test to see the result.");
        add("شروع آزمون سرعت", "Start speed test");
        add("سرعت دانلود تقریبیه و به کیفیت اینترنت، سرور تست و شلوغی شبکه بستگی داره.", "Download speed is an estimate and depends on your network and the test server.");
        add("تنظیمات", "Settings");
        add("رفتار اتصال و به‌روزرسانی برنامه", "Connection and app preferences");
        add("به‌روزرسانی برنامه", "App updates");
        add("نسخهٔ فعلی ", "Current version ");
        add("نسخهٔ جدید از صفحهٔ انتشار دریافت می‌شه؛ نصب نسخهٔ خارج از فروشگاه با تأیید اندروید انجام می‌شه.", "Get releases from the download page. Android confirms installs outside an app store.");
        add("بررسی به‌روزرسانی", "Check for updates");
        add("خروج از حساب", "Sign out");
        add("برای امنیت حساب، خروج نشست این گوشی رو هم پاک می‌کنه.", "Signing out also removes this phone's saved session.");
        add("اتصال", "Connect"); add("حساب", "Account"); add("سرعت", "Speed");
        add("مصرف و اعتبار", "Data & validity"); add("تازه‌سازی", "Refresh");
        add("جابه‌جایی خودکار بین سرورها", "Automatic server fallback");
        add("اگر سرور پاسخ نداد، سرور بعدی را امتحان می‌کند.", "Tries the next server if one doesn't respond.");
        add("فعال‌کردن تلاش خودکار برای سرورهای بعدی", "Automatically try the next server");
        add("پنل کاربری باز نشد.", "Couldn't open the user portal.");
        add("در حال اندازه‌گیری…", "Measuring…");
        add("در حال سنجش تاخیر و سرعت دانلود", "Measuring latency and download speed");
        add("دوباره تست کن", "Test again");
        add("آزمون انجام نشد؛ اتصال اینترنت یا دسترسی به سرور تست رو بررسی کن.", "Test failed. Check your internet or access to the test server.");
        add("آمادهٔ اتصال", "Ready to connect"); add("با یک لمس وصل شو.", "Connect with one tap.");
        add("سرور آمادهٔ انتخاب", "Choose a server"); add("مدت اتصال —", "Connected for —");
        add("اتصال خودکار", "Auto connect"); add("انتخاب دستی", "Choose manually");
        add("روش و سرورت رو از فهرست پایین انتخاب کن.", "Choose a protocol and server below.");
        add("بهترین گزینه رو پیدا می‌کنیم و در صورت نیاز جابه‌جا می‌شیم.", "We'll try the best option and switch if needed.");
        add("نمایش روش‌ها و سرورها", "Show protocols and servers");
        add("درخواست اتصال لغو شد.", "Connection cancelled.");
        add("هیچ سرور فعالی برای این حساب پیدا نشد.", "No active servers are available for this account.");
        add("نامحدود", "Unlimited"); add("مصرف ", "Used "); add("حجم نامحدود", "Unlimited data");
        add(" گیگابایت", " GB"); add("حساب فعاله", "Account active"); add("اعتبار تا ", "Valid until ");
        add("در حال بررسی وضعیت اشتراک…", "Checking subscription…");
        add("وضعیت حساب بررسی نشد؛ اتصال موقتاً در دسترس نیست.", "Couldn't verify the account. Connection is temporarily unavailable.");
        add("آماده", "Ready"); add("جایگزین", "Backup"); add("اصلی", "Primary");
        add("در حال سنجش…", "Checking…"); add("پاسخ نداد", "No response");
        add("انتخاب سرور ", "Choose server "); add("پاسخ سرور: در حال سنجش…", "Server response: checking…");
        add("نشانی سرور در دسترس نیست.", "Server address is unavailable.");
        add("سرور انتخابی پاسخ نداد. وضعیت اینترنت یا سرور رو بررسی کن.", "The selected server didn't respond. Check your internet or server status.");
        add("تلاش ", "Attempt "); add(" از ", " of "); add(" · مهلت هر تلاش ۱۵ ثانیه است.", " · 15-second timeout per attempt.");
        add("این سرور در ۱۵ ثانیه پاسخ نداد؛ سرور بعدی رو امتحان می‌کنیم.", "This server timed out. Trying the next one.");
        add("تغییر روش اتصال", "Switch connection method"); add("برای اتصال با ", "To connect with ");
        add("، اتصال ", ", your current "); add(" قطع می‌شه.", " connection will be disconnected.");
        add("لغو", "Cancel"); add("قطع و ادامه", "Disconnect and continue");
        add("دربارهٔ اتصال VPN", "About your VPN connection");
        add("اندروید ترافیک شبکهٔ گوشی رو از تونل رمزگذاری‌شده به سرور انتخابی LimooVPN می‌فرسته. وضعیت اتصال و کنترل قطع و وصل در همین صفحه می‌مونه.", "Android routes your network traffic through an encrypted tunnel to the LimooVPN server you choose. You can manage the connection here.");
        add("فعلاً نه", "Not now"); add("اتصال شروع نشد.", "Connection not started."); add("متوجه شدم", "Got it");
        add("اتصال داخلی IKEv2 به Android 11 یا جدیدتر نیاز داره.", "Built-in IKEv2 requires Android 11 or later.");
        add("در حال آماده‌سازی اتصال IKEv2…", "Preparing IKEv2…");
        add("اطلاعات ورود IKEv2 کامل نیست؛ از حساب خارج شو و دوباره وارد شو.", "IKEv2 sign-in details are incomplete. Sign out and sign in again.");
        add("درخواست اتصال ارسال شد؛ منتظر پاسخ سروریم.", "Connection requested. Waiting for the server…");
        add("در حال شروع OpenConnect…", "Starting OpenConnect…"); add("اتصال IKEv2 در حال قطع شدنه.", "Disconnecting IKEv2…");
        add("در حال دریافت وضعیت حساب…", "Refreshing account status…"); add("اطلاعات حساب به‌روز شد.", "Account updated.");
        add("از حساب خارج بشیم و اتصال‌های فعال این برنامه رو قطع کنیم؟", "Sign out and disconnect active VPN sessions?");
        add("ادامهٔ کار", "Stay signed in"); add("خروج", "Sign out");
        add("اندروید در زمان انتظار اتصال IKEv2 رو کامل نکرد. سرور انتخابی و اینترنت گوشی رو بررسی کن.", "Android couldn't complete the IKEv2 connection in time. Check the server and your internet.");
        add("متصل با IKEv2", "Connected with IKEv2"); add("سرور ", "Server ");
        add("متصل با OpenConnect", "Connected with OpenConnect");
        add("تکمیل ورود OpenConnect", "Complete OpenConnect sign-in"); add("فرم ورود همین‌جا باز شده.", "The sign-in form is open here.");
        add("در حال اتصال با IKEv2…", "Connecting with IKEv2…"); add("در حال مذاکره با سرور.", "Negotiating with server.");
        add("در حال اتصال با OpenConnect…", "Connecting with OpenConnect…"); add("اتصال IKEv2 برقرار نشد", "IKEv2 connection failed");
        add("سرور یا شبکهٔ گوشی پاسخ نداد.", "The server or phone network didn't respond.");
        add("اتصال برقرار نشد", "Couldn't connect"); add("با یک لمس، بهترین گزینه رو پیدا می‌کنیم.", "We'll find the best option with one tap.");
        add("متصل", "Connected"); add("در حال اتصال", "Connecting"); add("خطا", "Error"); add("قطع اتصال", "Disconnect");
        add("جابجایی به IKEv2", "Switch to IKEv2"); add("اتصال IKEv2", "Connect with IKEv2");
        add("جابجایی به OpenConnect", "Switch to OpenConnect"); add("اتصال OpenConnect", "Connect with OpenConnect");
        add("قطع اتصال VPN", "Disconnect VPN"); add("اتصال خودکار VPN", "Connect to VPN");
        add("سرور متصل", "Connected server"); add("آخرین اتصال", "Last connection");
        add("سوئد", "Sweden"); add("هلند", "Netherlands");        add("آلمان", "Germany"); add("فنلاند", "Finland"); add("فرانسه", "France");
        add("انگلیس", "United Kingdom"); add("آمریکا", "United States"); add("ترکیه", "Türkiye");
        add("انتخاب کشور", "Choose country"); add("انتخاب کشور مقصد", "Choose destination country");
        add("کشور مقصد", "Destination country");
        add("کشور مقصد رو از فهرست پایین انتخاب کن.", "Pick the destination country from the list below.");
        add("فقط کشور را انتخاب کن؛ روش اتصال خودکار انتخاب می‌شود.", "Just pick a country; the app chooses the connection method.");
        add("اتصال به کشور", "Connect to country"); add("اتصال به کشور انتخاب‌شده", "Connect to the selected country");
        add("اتصال به این کشور", "Connect to this country");
        add("اتصال به این کشور برقرار نشد. کشور دیگری را انتخاب کن.", "Couldn't connect to this country. Choose another country.");
        add("این مقصد در دسترس نیست؛ کشور دیگری را انتخاب کن.", "This destination is unavailable. Choose another country.");
        add("سرور", "Server"); add("تاخیر ", "Latency ");
        add("مهلت هر تلاش ۱۵ ثانیه است.", "Each attempt has a 15-second timeout.");
        add("این سرور پاسخ نداد؛ سرور بعدی رو امتحان می‌کنیم.", "This server didn't respond; trying the next one.");
        add("با یک لمس به بهترین سرور وصل شو.", "Connect to the best server with one tap.");
        add("تغییر زبان به انگلیسی", "Switch language to English");
        add("اتصال IKEv2 روی این نسخهٔ اندروید در دسترس نیست.", "IKEv2 isn't available on this Android version.");
        add("اتصال قبلی برقرار نشد؛ جزئیات رو در برنامه بررسی کن.", "The previous connection failed; check the app for details.");
        add("نشست حسابت کامل نیست؛ دوباره وارد برنامه شو.", "Your account session is incomplete. Sign in again.");
        add("هیچ سرور فعالی برای حسابت پیدا نشد.", "No active servers were found for your account.");
        add("احراز هویت", "Authenticating"); add("در انتظار ورود", "Waiting for sign-in");
        add("ورود تأیید شد", "Sign-in accepted"); add("پاسخ تقریبی سرور: ", "Server latency: ");
        add("سرویس سنجش روی این سرور پاسخ نداد؛ ممکنه خود پروتکل همچنان در دسترس باشه.", "The server didn't answer the reachability check; the VPN protocol may still be available.");
        add("اتصال ناموفق بود؛ دوباره تلاش کن.", "Connection failed. Please try again.");
        add("اجازهٔ اتصال IKEv2 داده نشد.", "IKEv2 permission wasn't granted.");
        add("اجازهٔ اتصال VPN داده نشد.", "VPN permission wasn't granted.");
        add("قابل تمدید", "Renew"); add("خرید حجم اضافه", "Add data"); add("تمدید حساب", "Renew plan");
        add("درخواست‌های من", "My requests"); add("تأیید رسید", "Upload receipt");
        add("انتخاب طرح", "Choose a plan"); add("انتخاب روش پرداخت", "Choose payment method");
        add("کارت‌به‌کارت", "Bank transfer"); add("رمزارز", "Crypto");
        add("شماره کارت", "Card number"); add("به نام", "Account holder");
        add("آدرس والت", "Wallet address"); add("شبکه", "Network"); add("عکس رسید واریز", "Payment receipt photo");
        add("انتخاب عکس رسید", "Choose receipt photo"); add("ارسال درخواست", "Submit request");
        add("درخواست ثبت شد و برای بررسی فرستاده شد.", "Request sent for review.");
        add("حجم اضافه می‌شود و تاریخ انقضا تغییر نمی‌کند.", "Data is added without changing the expiry date.");
        add("طرح تمدید، سهمیهٔ طرح را جایگزین می‌کند و مصرف از نو محاسبه می‌شود.", "Renewal replaces the current quota with the plan quota and resets usage.");
        add("زبان", "Language"); add("English", "English"); add("فارسی", "فارسی");
        add("تمدید و خرید حجم", "Renew or add data"); add("انتخاب عکس", "Select photo");
        add("رسید انتخاب شد", "Receipt selected"); add("درخواست در حال ارسال…", "Sending request…");
        add("وضعیت درخواست", "Request status"); add("در انتظار بررسی", "Pending review");
        add("مبلغ پرداختی", "Amount due"); add("اعتبار کیف پول", "Wallet credit");
        add("زبان برنامه", "App language"); add("حجم اضافه می‌شود و تاریخ انقضا تغییر نمی‌کند.", "Data is added without changing the expiry date.");
        add("طرح تمدید، سهمیهٔ طرح را جایگزین حجم فعلی می‌کند و مصرف از نو محاسبه می‌شود.", "Renewal replaces the current quota and resets usage.");
        add("مدت اشتراک رو بیشتر کن و با طرح تازه دوباره شروع کن.", "Extend your subscription with a new plan.");
        add("حجم بیشتر بگیر؛ تاریخ انقضای فعلی حسابت تغییر نمی‌کنه.", "Add data without changing your current expiry date.");
        add("برای همین حساب درخواست بفرست؛ بعد از پرداخت، عکس رسید رو همین‌جا ارسال کن.", "Send a request for this account, then upload your receipt here.");
        add("وقتی نتیجه مشخص بشه، وضعیتش رو در تب حساب می‌بینی.", "You can follow its status in the Account tab.");
        add("یک درخواستت در حال بررسیه", "You already have a request under review.");
        add("تمدید همین حساب", "Renew this account"); add("تمدید حساب", "Renew account");
        add("طرح رو انتخاب کن", "Select a plan"); add("درخواست ثبت بشه و برای بررسی ادمین فرستاده بشه؟", "Submit this request for admin review?");
        add("درخواست ارسال نشد", "Request couldn't be sent"); add("دوباره تلاش کن.", "Please try again.");
        add("در حال محاسبهٔ مبلغ…", "Calculating amount…"); add("در حال دریافت مشخصات پرداخت…", "Loading payment details…");
        add("روش پرداختی از طرف مدیر فعال نشده.", "No payment methods are currently available.");
        add("پرداخت رمزارز محرمانگی و حفظ حریم خصوصی بیشتری دارد.", "Crypto offers more privacy.");
        add("انتخاب عکس ممکن نشد.", "Couldn't open the photo picker."); add("رسید انتخاب شد · تغییر عکس", "Receipt selected · change photo");
        add("درخواست پرداخت", "Payment request"); add("فقط بار اول، اندروید اجازهٔ VPN رو می‌پرسه؛ بعدش به همین صفحه برمی‌گردی.", "Android asks for VPN permission once, then returns here.");
        add("۱. طرح رو انتخاب کن  ·  ۲. کارت یا رمزارز رو بزن  ·  ۳. رسید رو آپلود کن", "1. Choose a plan  ·  2. Select payment  ·  3. Upload the receipt");
        add("برای اتصال با ", "To connect with "); add("خرید", "Store");
        add("مصرف از نو محاسبه می‌شود.", "Usage resets.");
        add("حساب فعاله", "Account active");
        add("حساب غیرفعاله؛ وضعیت تمدید رو بررسی کن.", "Account is disabled. Check your renewal status.");
        add("اعتبار حسابت تموم شده؛ برای تمدید اقدام کن.", "Your subscription has expired. Renew to reconnect.");
        add("منقضی شده", "Expired");
        add("حجم حسابت تموم شده؛ برای تمدید یا خرید حجم اقدام کن.", "Your data is used up. Renew or add more data.");
        add("اتصال ناموفق بود؛ دوباره تلاش کن.", "Connection failed. Please try again.");
        add("آدرس والت", "Wallet address"); add("آدرس والت", "Wallet address");
        add("شماره کارت", "Card number"); add("به نام", "Account holder");
        add("حجم اضافه", "Data top-up"); add("کد", "Code");
        add("پرداخت کارت فعال نیست.", "Card payments are unavailable.");
        add("پرداخت رمزارز فعال نیست.", "Crypto payments are unavailable.");
        add("روش پرداخت را انتخاب کن (کارت یا رمزارز).", "Choose a payment method.");
        add("عکس رسید رو انتخاب کن.", "Select a receipt photo.");
        add("نوع درخواست نامعتبره.", "Invalid request type."); add("روش پرداخت رو انتخاب کن.", "Choose a payment method.");
        add("فقط عکس JPG، PNG یا WEBP قابل ارساله.", "Choose a JPG, PNG or WEBP image.");
        add("فایل رسید باز نشد.", "Couldn't open the receipt file."); add("حجم عکس رسید باید کمتر از ۱۰ مگابایت باشه.", "Receipt image must be under 10 MB.");
        add("فایل رسید خالیه.", "The receipt image is empty.");
        add("پنل کاربری باز نشد.", "Couldn't open the user portal.");
        add("مبلغ دقیق رو واریز کن.", "Transfer the exact amount shown.");
        add("در حال دریافت مشخصات پرداخت…", "Loading payment details…");
        add("قیمت معتبر برای این روش ثبت نشده.", "No valid price is configured for this payment method.");
        add("پرداخت و ثبت درخواست", "Payment and request");
        add("یک آزمون سبک؛ حدود ۵ مگابایت مصرف می‌شه.", "Quick test · uses about 5 MB.");
        add("تأیید شد", "Approved"); add("رد شد", "Declined"); add(" اضافه", " extra"); add(" روز · ", " days · ");
        add("حجم به حسابت اضافه می‌شه و اعتبار زمانی دست‌نخورده می‌مونه.", "Data is added while your expiry date stays the same.");
        add("مدت اشتراک رو تمدید کن؛ حجم طرح تازه جایگزین سهمیهٔ فعلی می‌شه.", "Extend your subscription; the new plan replaces your current quota.");
        add("الان طرح فعالی برای خرید نیست.", "No plans are available right now.");
        add("روش و سرور رو از فهرست پایین انتخاب کن.", "Choose a protocol and server below.");
        add("تغییر روش اتصال", "Switch connection method"); add("دربارهٔ اتصال VPN", "About your VPN connection");
        add("ترافیک شبکهٔ گوشی از تونل رمزگذاری‌شده به سرور LimooVPN می‌رود.", "Your phone's traffic goes through an encrypted tunnel to a LimooVPN server.");
        add("از حساب خارج بشیم و اتصال‌های فعال این برنامه رو قطع کنیم؟", "Sign out and disconnect active VPN sessions?");
        add("فعلاً نه", "Not now"); add("ادامهٔ کار", "Stay signed in"); add("اتصال شروع نشد.", "Connection not started.");
        add("برای اتصال با ", "To connect with "); add("، اتصال ", ", your current "); add(" قطع می‌شه.", " connection will be disconnected.");
        add("فعال‌کردن تلاش خودکار برای سرورهای بعدی", "Automatically try the next server");
        add("یک درخواست در انتظار داری.", "You already have a request pending.");
        add("شماره کارت", "Card number"); add("همین مبلغ دقیق را واریز کن تا سفارشت قابل تشخیص باشد.", "Transfer the exact amount shown so we can match your payment.");
        add("درخواست پرداخت", "Payment request"); add("درخواست ارسال نشد", "Request couldn't be sent");
        add("اتصال امن، ساده و یک‌جا", "Secure VPN, all in one place");
        add("برای ادامه وارد حساب LimooVPN شو", "Sign in to your LimooVPN account to continue.");
        add("نام کاربری", "Username"); add("رمز عبور حساب", "Account password");
        add("ورود به حساب", "Sign in"); add("در حال ورود…", "Signing in…");
        add("نام کاربری و رمز عبور رو وارد کن.", "Enter your username and password.");
        add("حساب قبلی روی این گوشی ذخیره شده.", "A saved account is available on this phone.");
        add("بررسی دوبارهٔ حساب", "Try account again");
        add("اطلاعات ورود فقط روی همین گوشی و به‌صورت رمزنگاری‌شده نگه‌داری می‌شه.", "Your sign-in details stay encrypted on this phone.");
        add("در حال بررسی حسابت…", "Checking your account…");
        add("چند لحظه صبر کن.", "One moment.");
        add("این حساب فعلاً غیرفعال است.", "This account is currently disabled.");
        add("اطلاعات ورود قبلی معتبر نیست؛ رمز حسابت رو به‌روز کن.", "Saved sign-in is no longer valid. Update your password.");
        add("الان به سرور دسترسی نداریم؛ دوباره تلاش کن.", "The server is temporarily unavailable. Try again.");
        add("ورود انجام نشد. دوباره تلاش کن.", "Sign-in failed. Please try again.");
        add("زبان", "Language");
        add("عکس رسید واریز لازم است.", "A payment receipt photo is required.");
        add("برای خرید حجم اضافه، حسابت باید فعال و دارای اعتبار زمانی باشد.", "Your account must be active and in date to add data.");
        add("این طرح حجم معتبری برای افزایش ندارد.", "This plan has no data quota to add.");
        add("برای این طرح قیمت کارت‌به‌کارت ثبت نشده است.", "Bank transfer is not priced for this plan.");
        add("برای این طرح قیمت رمزارزی ثبت نشده است.", "Crypto is not priced for this plan.");
        add("فقط عکس JPG، PNG یا WEBP قابل ارساله.", "Choose a JPG, PNG or WEBP image.");
        add("فایل رسید باز نشد.", "Couldn't open the receipt file.");
        add("حجم عکس رسید باید کمتر از ۱۰ مگابایت باشه.", "Receipt image must be under 10 MB.");
        add("فایل رسید خالیه.", "The receipt image is empty.");
    }

    private LimooUi() { }

    static {
        add("افزودن کاشی اتصال به تنظیمات سریع", "Add VPN tile to Quick Settings");
        add("اتصال Limoo VPN", "Limoo VPN connection");
        add("برای افزودن کاشی، از ویرایش تنظیمات سریع استفاده کن.", "Use Quick Settings edit to add the VPN tile.");
        add("کاشی اتصال اضافه شد.", "VPN tile added.");
        add("کاشی اتصال از قبل اضافه شده.", "VPN tile is already added.");
        add("درخواست افزودن کاشی لغو شد.", "Tile request was cancelled.");
        add("Limoo VPN", "Limoo VPN");
        add("متصل", "Connected");
        add("در حال اتصال", "Connecting");
        add("قطع شده", "Disconnected");
        add("اتصال مجدد خودکار", "Automatic reconnect");
        add("اگر اتصال بدون خواست تو قطع شود، دوباره وصل می‌شود؛ قطع دستی هرگز وصل نمی‌شود.",
                "Reconnects after a drop you did not request; a manual disconnect never reconnects.");
        add("فعال‌کردن اتصال مجدد خودکار پس از قطعی ناخواسته", "Reconnect automatically after an unexpected drop");
        add("اتصال قطع شد؛ تلاش برای اتصال مجدد…", "Connection dropped; reconnecting…");
        add("در حال اتصال مجدد…", "Reconnecting…");
        add("دور زدن محدودیت برای سایت‌های ایرانی", "Bypass the tunnel for Iranian sites");
        add("سایت‌ها و سرویس‌های ایرانی مستقیم و بدون تونل باز می‌شوند. تغییرش بعد از اتصال مجدد اعمال می‌شود.",
                "Iranian sites and services open directly, outside the tunnel. Takes effect after reconnecting.");
        add("فعال‌کردن دور زدن محدودیت برای سایت‌های ایرانی", "Bypass the tunnel for Iranian sites");
        add("برای اتصال بزن", "Tap to connect");
        add("برای قطع اتصال بزن", "Tap to disconnect");
        add("در حال اتصال…", "Connecting…");
        add("در حال اتصال… · برای لغو نگه دار", "Connecting… · hold to cancel");
        add("برای دیدن سرورها بزن", "Tap to show servers");
        add("برای تلاش دوباره بزن", "Tap to retry");
        add("اتصال در حال انجام است…", "A connection attempt is already running…");
        add("برای لغو، دکمه را نگه دار.", "Hold the button to cancel.");
        add("اتصال لغو شد.", "Connection cancelled.");
        add("در حال آماده‌سازی و انتخاب سرور.", "Preparing and choosing a server.");
        add("اتصال در حال انجام؛ برای لغو دکمه را نگه دار", "Connecting; hold the button to cancel");
        add("بررسی حساب", "Checking account");
        add("در حال بررسی حساب…", "Checking your account…");
        add("در حال بررسی حساب و اعتبار…", "Checking your account and plan…");
        add("چند لحظه صبر کن؛ بعد خودکار وصل می‌شویم.", "One moment; we'll connect automatically.");
        add("چند لحظه صبر کن.", "One moment.");
        add("در حال آماده‌سازی…", "Getting ready…");
        add("تلاش دوباره", "Retry");
        add("انتخاب سرور", "Choose server");
        add("انتخاب روش و سرور", "Choose protocol and server");
        add("از فهرست پایین یکی را انتخاب کن.", "Pick one from the list below.");
        add("روش و سرور رو از فهرست پایین انتخاب کن.", "Choose a protocol and server below.");
        add("برای لغو، دکمه را نگه دار", "Hold the button to cancel");
        add("فعلاً امکان بررسی حساب نیست.", "Can't verify the account right now.");
        add("چند لحظه بعد دوباره بزن.", "Try again in a moment.");
        add("سرور بعدی رو امتحان می‌کنیم", "Trying the next server");
        add("در حال مذاکره با سرور", "Negotiating with server");
        add("اطلاعات ورودت تأیید نشد؛ دوباره وارد شو.", "Your sign-in wasn't accepted. Sign in again.");
        add("درخواست‌ها زیاد شده؛ چند لحظه بعد دوباره تلاش کن.", "Too many requests. Try again in a moment.");
        add("سرور موقتاً در دسترس نیست؛ چند لحظه بعد دوباره تلاش کن.", "The server is temporarily unavailable. Try again in a moment.");
        add("اتصال به سرور برقرار نشد؛ اینترنتت رو بررسی کن و دوباره تلاش کن.", "Couldn't reach the server. Check your internet and try again.");
        add("اتصال رمزگذاری‌شده فعال است.", "Encrypted connection is active.");
    }

    private static void add(String fa, String en) { EN.put(fa, en); }

    static boolean isEnglish(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("english", false);
    }

    static void setEnglish(Context context, boolean english) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("english", english).apply();
    }

    static String text(Context context, String value) {
        if (!isEnglish(context) || value == null) return value;
        String exact = EN.get(value);
        if (exact != null) return exact;
        if (value.startsWith("تلاش ")) {
            return value.replaceFirst("^تلاش ", "Attempt ").replace(" از ", " of ")
                    .replace(" · مهلت هر تلاش ۱۵ ثانیه است.", " · 15-second timeout per attempt.");
        }
        if (value.startsWith("در حال مذاکره با سرور")) {
            return value.replace("در حال مذاکره با سرور", "Negotiating with server").replace("ثانیه", "s");
        }
        if (value.startsWith("سرور بعدی رو امتحان می‌کنیم")) {
            return value.replace("سرور بعدی رو امتحان می‌کنیم", "Trying the next server").replace("ثانیه", "s");
        }
        if (value.startsWith("مدت اتصال ")) return "Connected for " + value.substring("مدت اتصال ".length());
        if (value.startsWith("اعتبار تا ")) return "Valid until " + value.substring("اعتبار تا ".length());
        if (value.startsWith("سرور ")) return "Server " + value.substring("سرور ".length());
        if (value.startsWith("Current version ")) return value;
        return value;
    }
}
