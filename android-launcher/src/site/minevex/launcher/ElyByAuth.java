package site.minevex.launcher;

import android.content.Context;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Ely.by OAuth2 + Mojang-compatible auth helpers.
 *
 * <p>Register a Website application at https://account.ely.by/dev/applications/new and supply
 * the clientId, clientSecret and exact redirectUri in the Minevex build before enabling this
 * path. Authorization: https://account.ely.by/oauth2/v1?client_id=...&redirect_uri=...&response_type=code&scope=account_info%20minecraft_server_session
 * Token exchange: POST https://account.ely.by/api/oauth2/v1/token
 * Launch auth: POST https://authserver.ely.by/auth/authenticate
 */
public final class ElyByAuth {
    public static final String AUTHORIZE_URL = "https://account.ely.by/oauth2/v1";
    public static final String TOKEN_URL = "https://account.ely.by/api/oauth2/v1/token";
    public static final String AUTH_URL = "https://authserver.ely.by/auth/authenticate";
    public static final String REFRESH_URL = "https://authserver.ely.by/auth/refresh";
    public static final String CLIENT_ID = "";
    public static final String CLIENT_SECRET = "";
    public static final String REDIRECT_URI = "";

    private ElyByAuth() {}

    public static boolean isConfigured() {
        return CLIENT_ID.length() > 0 && CLIENT_SECRET.length() > 0 && REDIRECT_URI.length() > 0;
    }

    public static String authorizationUrl(String state) {
        return AUTHORIZE_URL + "?client_id=" + enc(CLIENT_ID)
                + "&redirect_uri=" + enc(REDIRECT_URI)
                + "&response_type=code"
                + "&scope=" + enc("account_info minecraft_server_session")
                + "&state=" + enc(state);
    }

    public static JSONObject exchangeCode(String code) throws Exception {
        String body = "client_id=" + enc(CLIENT_ID)
                + "&client_secret=" + enc(CLIENT_SECRET)
                + "&redirect_uri=" + enc(REDIRECT_URI)
                + "&grant_type=authorization_code"
                + "&code=" + enc(code);
        return postBody(TOKEN_URL, body, "application/x-www-form-urlencoded", null);
    }

    /**
     * Ely.by's authserver expects form encoding, not JSON. A JSON body is rejected with
     * HTTP 400 "Invalid JSON data in request body", which looked like bad credentials.
     */
    public static JSONObject authenticate(String username, String password, String clientToken) throws Exception {
        StringBuilder body = new StringBuilder();
        body.append("username=").append(enc(username != null ? username.trim() : ""));
        body.append("&password=").append(enc(password != null ? password : ""));
        if (clientToken != null && clientToken.length() > 0) {
            body.append("&clientToken=").append(enc(clientToken));
        }
        body.append("&requestUser=true");
        return postBody(AUTH_URL, body.toString(), "application/x-www-form-urlencoded", null);
    }

    public static JSONObject refresh(String accessToken, String clientToken) throws Exception {
        StringBuilder body = new StringBuilder();
        body.append("accessToken=").append(enc(accessToken));
        if (clientToken != null && clientToken.length() > 0) {
            body.append("&clientToken=").append(enc(clientToken));
        }
        body.append("&requestUser=true");
        return postBody(REFRESH_URL, body.toString(), "application/x-www-form-urlencoded", null);
    }

    public static String formatDashedUuid(String raw) {
        if (raw == null) return "";
        String clean = raw.replace("-", "").trim();
        if (clean.length() != 32) return raw;
        return clean.substring(0, 8) + "-" + clean.substring(8, 12) + "-"
                + clean.substring(12, 16) + "-" + clean.substring(16, 20) + "-"
                + clean.substring(20, 32);
    }

    private static JSONObject postBody(String endpoint, String body, String contentType, String bearer) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(30000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", contentType);
        conn.setRequestProperty("Accept", "application/json");
        if (bearer != null && bearer.length() > 0) conn.setRequestProperty("Authorization", "Bearer " + bearer);
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        conn.setFixedLengthStreamingMode(bytes.length);
        OutputStream os = conn.getOutputStream();
        try { os.write(bytes); } finally { os.close(); }
        int status = conn.getResponseCode();
        InputStream is = status >= 200 && status < 300 ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            try {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            } finally { br.close(); }
        }
        conn.disconnect();
        String raw = sb.toString().trim();
        JSONObject result = raw.startsWith("{") ? new JSONObject(raw) : new JSONObject();
        if (status < 200 || status >= 300) {
            String message = result.optString("errorMessage",
                    result.optString("error", raw.length() > 0 ? raw : ("Ely.by request failed (" + status + ")")));
            throw new Exception(message);
        }
        return result;
    }

    private static String enc(String value) {
        try {
            return java.net.URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Throwable t) {
            return value == null ? "" : value;
        }
    }
}
