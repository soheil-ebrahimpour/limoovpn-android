package app.openconnect;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** In-memory portal session. Credentials and the bearer cookie are never written to disk. */
public final class LimooSession {
    public static final String API_BASE = "https://portal.limoovpn.com";
    private static volatile String cookie = "";
    private static volatile String csrf = "";
    private static volatile String username = "";
    private static volatile String password = "";
    private static volatile JSONObject profile;

    private LimooSession() { }

    public static synchronized JSONObject login(String user, String pass) throws Exception {
        JSONObject payload = new JSONObject().put("username", user).put("password", pass);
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
        username = user;
        password = pass;
        profile = getObject("/api/portal/me");
        if (!profile.optBoolean("enabled", false)) throw new IOException("این حساب فعلاً غیرفعال است.");
        DiagnosticReporter.breadcrumb("portal_profile_loaded");
        uploadPendingDiagnostic();
        return profile;
    }

    public static JSONObject refresh() throws Exception {
        if (!isAuthenticated()) throw new IOException("نشست منقضی شده؛ دوباره وارد شو.");
        profile = getObject("/api/portal/me");
        return profile;
    }

    public static synchronized void logout() {
        try {
            HttpURLConnection c = open("/api/portal/logout", "POST", csrf);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream out = c.getOutputStream()) { out.write(new byte[0]); }
            c.getResponseCode();
            c.disconnect();
        } catch (Exception ignored) { }
        clear();
    }

    public static synchronized void clear() {
        cookie = "";
        csrf = "";
        username = "";
        password = "";
        profile = null;
        AuthFormHandler.clearOneShotCredentials();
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
        InputStream stream = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        byte[] bytes;
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while (in != null && (read = in.read(buffer)) >= 0) out.write(buffer, 0, read);
            bytes = out.toByteArray();
        } finally { c.disconnect(); }
        JSONObject body = bytes.length == 0 ? new JSONObject() : new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        if (code < 200 || code >= 300) throw new IOException(body.optString("error", "پاسخ سرور ناموفق بود (" + code + ")."));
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
                return new IOException(new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8))
                        .optString("error", "پاسخ سرور ناموفق بود (" + code + ")."));
            }
        }
        return new IOException("پاسخ سرور ناموفق بود (" + code + ").");
    }
}
