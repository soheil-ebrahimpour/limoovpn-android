package app.openconnect;

import android.content.Context;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Portal session with credentials protected by Android Keystore encryption. */
public final class LimooSession {
    public static final String API_BASE = "https://portal.limoovpn.com";
    private static volatile String cookie = "";
    private static volatile String csrf = "";
    private static volatile String username = "";
    private static volatile String password = "";
    private static volatile JSONObject profile;

    private LimooSession() { }

    public static synchronized JSONObject login(Context context, String user, String pass) throws Exception {
        String cleanUser = user == null ? "" : user.trim();
        if (cleanUser.isEmpty() || pass == null || pass.isEmpty()) throw new IOException("نام کاربری و رمز عبور رو وارد کن.");
        JSONObject payload = new JSONObject().put("username", cleanUser).put("password", pass);
        HttpURLConnection connection = open("/api/portal/login", "POST", null);
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        try (OutputStream out = connection.getOutputStream()) {
            out.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }
        String setCookie = connection.getHeaderField("Set-Cookie");
        JSONObject result = readResponse(connection);
        if (setCookie == null || !setCookie.startsWith("vpnmgr=")) {
            throw new IOException("ورود انجام شد اما نشست امن سرور ساخته نشد.");
        }
        cookie = setCookie.split(";", 2)[0];
        csrf = result.optString("csrf", "");
        username = cleanUser;
        password = pass;
        try {
            profile = getObject("/api/portal/me");
            if (!profile.optBoolean("enabled", false)) {
                CredentialVault.clear(context);
                throw new IOException("این حساب فعلاً غیرفعال است.");
            }
            try { CredentialVault.save(context, cleanUser, pass); }
            catch (Exception storageError) { DiagnosticReporter.breadcrumb("secure_account_storage_unavailable"); }
        } catch (Exception error) {
            clearMemory();
            throw error;
        }
        DiagnosticReporter.breadcrumb("portal_profile_loaded");
        uploadPendingDiagnostic();
        return profile;
    }

    public static synchronized boolean restore(Context context) throws Exception {
        CredentialVault.Credentials saved = CredentialVault.load(context);
        if (saved == null) return false;
        try {
            login(context, saved.username, saved.password);
            return true;
        } catch (ApiException error) {
            if (error.statusCode == 401 || error.statusCode == 403) CredentialVault.clear(context);
            clearMemory();
            throw error;
        }
    }

    public static synchronized JSONObject refresh(Context context) throws Exception {
        if (!isAuthenticated()) return restore(context) ? profile : failUnauthenticated();
        try {
            profile = getObject("/api/portal/me");
            return profile;
        } catch (ApiException error) {
            if (error.statusCode != 401) throw error;
            return restore(context) ? profile : failUnauthenticated();
        }
    }

    private static JSONObject failUnauthenticated() throws IOException {
        throw new IOException("نشست حساب در دسترس نیست. دوباره وارد شو.");
    }

    public static synchronized void logout(Context context) {
        try {
            HttpURLConnection c = open("/api/portal/logout", "POST", csrf);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream out = c.getOutputStream()) { out.write(new byte[0]); }
            c.getResponseCode();
            c.disconnect();
        } catch (Exception ignored) { }
        clear(context);
    }

    public static synchronized void clear(Context context) {
        clearMemory();
        CredentialVault.clear(context);
    }

    private static void clearMemory() {
        cookie = "";
        csrf = "";
        username = "";
        password = "";
        profile = null;
        AuthFormHandler.clearOneShotCredentials();
    }

    public static boolean hasSavedCredentials(Context context) {
        return CredentialVault.hasCredentials(context);
    }

    public static String connectionBlockReason(JSONObject data) {
        if (data == null || !data.optBoolean("enabled", false)) return "حسابت غیرفعاله؛ وضعیت تمدید رو بررسی کن.";
        long expiresAt = data.optLong("expiresAt", 0);
        if (expiresAt > 0 && expiresAt <= System.currentTimeMillis() / 1000L) return "اعتبار حسابت تموم شده؛ برای تمدید اقدام کن.";
        long quota = data.optLong("quotaBytes", 0);
        if (quota > 0 && data.optLong("usedBytes", 0) >= quota) return "حجم حسابت تموم شده؛ برای تمدید یا خرید حجم اقدام کن.";
        return "";
    }

    public static boolean isAuthenticated() { return !cookie.isEmpty() && profile != null; }
    public static String username() { return username; }
    public static String password() { return password; }
    public static JSONObject profile() { return profile; }

    static void uploadPendingDiagnostic() {
        DiagnosticReporter.postPending(cookie, csrf);
    }

    public static JSONArray servers(String protocol) {
        JSONObject data = profile;
        if (data == null || !allowsProtocol(data, protocol)) return new JSONArray();

        JSONObject enabled = data.optJSONObject("enabledProtocols");
        if (enabled != null && enabled.has(protocol) && !enabled.optBoolean(protocol)) return new JSONArray();

        JSONObject byProtocol = data.optJSONObject("serversByProtocol");
        JSONArray configured = byProtocol == null ? null : byProtocol.optJSONArray(protocol);
        if (configured != null && configured.length() > 0) return configured;

        // Older portal deployments return the account's domains but not the newer
        // per-protocol endpoint map. Build the same endpoint shape locally so the
        // client still exposes connect controls while the backend is being updated.
        JSONArray fallback = new JSONArray();
        addFallbackEndpoint(fallback, data.optString("domain", ""), "primary", protocol);
        String alternate = data.optString("alternateDomain", "");
        if (!alternate.equals(data.optString("domain", ""))) {
            addFallbackEndpoint(fallback, alternate, "secondary", protocol);
        }
        return fallback;
    }

    private static boolean allowsProtocol(JSONObject data, String protocol) {
        JSONArray protocols = data.optJSONArray("protocols");
        if (protocols == null) return false;
        for (int i = 0; i < protocols.length(); i++) {
            if (protocol.equals(protocols.optString(i))) return true;
        }
        return false;
    }

    private static void addFallbackEndpoint(JSONArray endpoints, String rawHost, String id, String protocol) {
        String host = rawHost == null ? "" : rawHost.trim();
        if (host.startsWith("https://")) host = host.substring(8);
        else if (host.startsWith("http://")) host = host.substring(7);
        while (host.endsWith("/")) host = host.substring(0, host.length() - 1);
        if (host.isEmpty()) return;
        try {
            JSONObject endpoint = new JSONObject().put("id", id).put("label", id).put("host", host);
            if ("ikev2".equals(protocol)) endpoint.put("ports", new JSONArray().put(500).put(4500));
            else endpoint.put("port", 8443).put("url", "https://" + host + ":8443/");
            endpoints.put(endpoint);
        } catch (org.json.JSONException ignored) { }
    }

    public static byte[] getBytes(String path) throws Exception {
        HttpURLConnection c = open(path, "GET", null);
        try {
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw responseError(c);
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) >= 0) out.write(buffer, 0, read);
                return out.toByteArray();
            }
        } finally { c.disconnect(); }
    }

    private static JSONObject getObject(String path) throws Exception {
        HttpURLConnection c = open(path, "GET", null);
        try { return readResponse(c); }
        finally { c.disconnect(); }
    }

    public static JSONObject paymentInfo() throws Exception {
        return getObject("/api/portal/payment-info");
    }

    public static JSONObject paymentQuote(long planId, String method) throws Exception {
        return getObject("/api/portal/payment-quote?planId=" + planId + "&method=" +
                ("crypto".equals(method) ? "crypto" : "card") + "&walletUse=0");
    }

    public static JSONObject submitAccountPurchase(Context context, Uri receipt, long planId,
            String requestType, String method) throws Exception {
        if (receipt == null) throw new IOException("عکس رسید رو انتخاب کن.");
        if (!("renewal".equals(requestType) || "topup".equals(requestType)))
            throw new IOException("نوع درخواست نامعتبره.");
        if (!("card".equals(method) || "crypto".equals(method)))
            throw new IOException("روش پرداخت رو انتخاب کن.");
        String boundary = "LimooReceipt" + UUID.randomUUID().toString().replace("-", "");
        HttpURLConnection connection = open("/api/portal/renewal-requests/submit", "POST", csrf);
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        try {
            ContentResolver resolver = context.getContentResolver();
            String mime = resolver.getType(receipt);
            if (mime == null || !mime.matches("image/(jpeg|png|webp)"))
                throw new IOException("فقط عکس JPG، PNG یا WEBP قابل ارساله.");
            String filename = receiptName(resolver, receipt, mime);
            try (OutputStream out = connection.getOutputStream()) {
                writeMultipartField(out, boundary, "planId", Long.toString(planId));
                writeMultipartField(out, boundary, "requestType", requestType);
                writeMultipartField(out, boundary, "paymentMethod", method);
                writeMultipartField(out, boundary, "walletUse", "0");
                out.write(("--" + boundary + "\r\n" +
                        "Content-Disposition: form-data; name=\"receipt\"; filename=\"" + filename + "\"\r\n" +
                        "Content-Type: " + mime + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                try (InputStream in = resolver.openInputStream(receipt)) {
                    if (in == null) throw new IOException("فایل رسید باز نشد.");
                    byte[] buffer = new byte[16 * 1024];
                    int read;
                    long total = 0;
                    while ((read = in.read(buffer)) >= 0) {
                        total += read;
                        if (total > 10L * 1024L * 1024L)
                            throw new IOException("حجم عکس رسید باید کمتر از ۱۰ مگابایت باشه.");
                        out.write(buffer, 0, read);
                    }
                    if (total == 0) throw new IOException("فایل رسید خالیه.");
                }
                out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
            return readResponse(connection);
        } finally {
            connection.disconnect();
        }
    }

    private static void writeMultipartField(OutputStream out, String boundary,
            String name, String value) throws IOException {
        String field = "--" + boundary + "\r\n" +
                "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" +
                value + "\r\n";
        out.write(field.getBytes(StandardCharsets.UTF_8));
    }

    private static String receiptName(ContentResolver resolver, Uri uri, String mime) {
        String name = "receipt";
        try (Cursor cursor = resolver.query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) name = cursor.getString(index);
            }
        } catch (Exception ignored) { }
        String extension = "image/png".equals(mime) ? ".png" :
                "image/webp".equals(mime) ? ".webp" : ".jpg";
        name = name == null ? "receipt" : name.replaceAll("[^A-Za-z0-9._-]", "");
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        return (name.isEmpty() ? "receipt" : name) + extension;
    }

    private static HttpURLConnection open(String path, String method, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(API_BASE + path).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestMethod(method);
        c.setRequestProperty("Accept", "application/json");
        if (!cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
        if (token != null && !token.isEmpty()) c.setRequestProperty("X-CSRF-Token", token);
        if (method.equals("POST")) c.setDoOutput(true);
        return c;
    }

    private static JSONObject readResponse(HttpURLConnection c) throws Exception {
        int code = c.getResponseCode();
        String contentType = c.getContentType();
        InputStream stream = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        byte[] bytes;
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while (in != null && (read = in.read(buffer)) >= 0) out.write(buffer, 0, read);
            bytes = out.toByteArray();
        } finally { c.disconnect(); }
        String responseText = new String(bytes, StandardCharsets.UTF_8).trim();
        JSONObject body;
        try {
            body = responseText.isEmpty() ? new JSONObject() : new JSONObject(responseText);
        } catch (org.json.JSONException invalidJson) {
            String detail = responseText.replaceAll("(?is)<script[^>]*>.*?</script>|<style[^>]*>.*?</style>", " ")
                    .replaceAll("(?s)<[^>]+>", " ").replaceAll("\\s+", " ").trim();
            if (detail.length() > 180) detail = detail.substring(0, 180) + "…";
            String message = "سرور پاسخ قابل‌خواندن نداد (" + code + ").";
            if (detail.startsWith("413") || detail.toLowerCase(java.util.Locale.ROOT).contains("request entity too large"))
                message = "حجم عکس رسید از محدودیت سرور بیشتر است.";
            else if (detail.startsWith("502") || detail.startsWith("503") || detail.startsWith("504"))
                message = "سرور موقتاً در دسترس نیست. کمی بعد دوباره تلاش کن.";
            throw new ApiException(code, message + (contentType == null ? "" : " (" + contentType + ")"));
        }
        if (code < 200 || code >= 300) throw new ApiException(code,
                body.optString("error", "پاسخ سرور ناموفق بود (" + code + ")."));
        if (body.has("csrf")) csrf = body.optString("csrf", csrf);
        return body;
    }

    private static IOException responseError(HttpURLConnection c) throws Exception {
        int code = c.getResponseCode();
        InputStream stream = c.getErrorStream();
        if (stream != null) {
            try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[2048]; int n;
                while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
                return new ApiException(code, new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8))
                        .optString("error", "پاسخ سرور ناموفق بود (" + code + ")."));
            }
        }
        return new ApiException(code, "پاسخ سرور ناموفق بود (" + code + ").");
    }

    static final class ApiException extends IOException {
        final int statusCode;
        ApiException(int statusCode, String message) { super(message); this.statusCode = statusCode; }
    }
}
