package site.minevex.launcher;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Official Microsoft OAuth -> Xbox Live -> XSTS -> Minecraft Java Edition authentication chain.
 * Never simulates authentication: requires a real valid Microsoft code & Minecraft Java profile.
 */
public final class MicrosoftAuthMobile {
    public static final String CLIENT_ID = "00000000402b5328";
    public static final String REDIRECT_URI = "https://login.live.com/oauth20_desktop.srf";
    public static final String SCOPE = "service::user.auth.xboxlive.com::MBI_SSL";
    public static final String AUTH_URL =
        "https://login.live.com/oauth20_authorize.srf?client_id=" + CLIENT_ID +
        "&response_type=code&redirect_uri=https%3A%2F%2Flogin.live.com%2Foauth20_desktop.srf" +
        "&scope=service%3A%3Auser.auth.xboxlive.com%3A%3AMBI_SSL&prompt=select_account";

    public interface AuthCallback {
        void onStage(String stage);
        void onSuccess(LauncherStore.Account account);
        void onError(String message);
    }

    private MicrosoftAuthMobile() {}

    public static void exchangeAuthCode(String authCode, AuthCallback cb) {
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(new ExchangeTask(authCode, cb, main), "MinevexMsAuth").start();
    }

    private static String postForm(String urlStr, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        OutputStream os = c.getOutputStream();
        os.write(body.getBytes(StandardCharsets.UTF_8));
        os.flush();
        os.close();
        return readResp(c);
    }

    private static String postJson(String urlStr, String jsonBody) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json");
        OutputStream os = c.getOutputStream();
        os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
        os.flush();
        os.close();
        return readResp(c);
    }

    private static String getWithBearer(String urlStr, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Authorization", "Bearer " + token);
        c.setRequestProperty("Accept", "application/json");
        return readResp(c);
    }

    private static String readResp(HttpURLConnection c) throws Exception {
        int code = c.getResponseCode();
        InputStream raw = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (raw != null) {
            InputStream in = new BufferedInputStream(raw);
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            in.close();
        }
        c.disconnect();
        String s = new String(out.toByteArray(), StandardCharsets.UTF_8);
        if (code < 200 || code >= 300) {
            throw new Exception("Auth HTTP " + code + ": " + (s.length() > 180 ? s.substring(0, 180) : s));
        }
        return s;
    }

    private static String formatDashedUuid(String raw32) {
        if (raw32 == null) return "";
        String clean = raw32.replace("-", "");
        if (clean.length() != 32) return raw32;
        return clean.substring(0, 8) + "-" + clean.substring(8, 12) + "-" +
            clean.substring(12, 16) + "-" + clean.substring(16, 20) + "-" + clean.substring(20);
    }

    /** Reports a human-readable stage to the UI. Null is allowed for background refresh. */
    private interface StageReporter {
        void stage(String message);
    }

    private static final class ExchangeTask implements Runnable {
        private final String code;
        private final AuthCallback cb;
        private final Handler main;

        ExchangeTask(String code, AuthCallback cb, Handler main) {
            this.code = code; this.cb = cb; this.main = main;
        }

        @Override
        public void run() {
            StageReporter reporter = new StageReporter() {
                @Override public void stage(String message) { main.post(new StagePost(cb, message)); }
            };
            try {
                // 1. Exchange OAuth code for Live token (must include scope matching authorize request)
                reporter.stage("Exchanging Microsoft OAuth token...");
                String form = "client_id=" + URLEncoder.encode(CLIENT_ID, "UTF-8") +
                    "&code=" + URLEncoder.encode(code, "UTF-8") +
                    "&grant_type=authorization_code" +
                    "&redirect_uri=" + URLEncoder.encode(REDIRECT_URI, "UTF-8") +
                    "&scope=" + URLEncoder.encode(SCOPE, "UTF-8");
                JSONObject msTok = new JSONObject(postForm("https://login.live.com/oauth20_token.srf", form));
                String msAccess = msTok.getString("access_token");
                String msRefresh = msTok.optString("refresh_token", "");
                LauncherStore.Account acc = completeChain(msAccess, msRefresh, reporter);
                main.post(new SuccessPost(cb, acc));
            } catch (Exception e) {
                main.post(new ErrorPost(cb, e.getMessage() != null ? e.getMessage() : "Microsoft sign-in failed."));
            }
        }
    }

    /**
     * Completes XBL -> XSTS -> Minecraft Services -> profile with a Microsoft access token.
     * Shared by initial sign-in and silent refresh so both flows use identical credentials.
     */
    private static LauncherStore.Account completeChain(String msAccess, String msRefresh, StageReporter reporter) throws Exception {
        // Xbox Live: login.live.com MBI_SSL tokens use raw msAccess or "d=" prefix depending on tenant; try raw first then "d=" fallback
        if (reporter != null) reporter.stage("Authenticating with Xbox Live...");
        JSONObject xbl;
        try {
            xbl = authenticateXboxLive(msAccess);
        } catch (Exception firstErr) {
            xbl = authenticateXboxLive("d=" + msAccess);
        }
        String xblToken = xbl.getString("Token");
        String uhs = xbl.getJSONObject("DisplayClaims").getJSONArray("xui").getJSONObject(0).getString("uhs");

        // XSTS
        if (reporter != null) reporter.stage("Requesting Xbox XSTS security token...");
        JSONObject xstsProps = new JSONObject();
        xstsProps.put("SandboxId", "RETAIL");
        JSONArray toks = new JSONArray();
        toks.put(xblToken);
        xstsProps.put("UserTokens", toks);
        JSONObject xstsBody = new JSONObject();
        xstsBody.put("Properties", xstsProps);
        xstsBody.put("RelyingParty", "rp://api.minecraftservices.com/");
        xstsBody.put("TokenType", "JWT");
        JSONObject xsts;
        try {
            xsts = new JSONObject(postJson("https://xsts.auth.xboxlive.com/xsts/authorize", xstsBody.toString()));
        } catch (Exception xstsErr) {
            String msg = xstsErr.getMessage() != null ? xstsErr.getMessage() : "";
            if (msg.contains("2148916233")) {
                throw new Exception("This Microsoft account does not have an Xbox profile yet. Sign in at xbox.com once to create one.");
            } else if (msg.contains("2148916238")) {
                throw new Exception("Child Microsoft account requires adult Xbox Family consent before playing Minecraft.");
            } else if (msg.contains("2148916235")) {
                throw new Exception("Xbox Live is unavailable in your account's region.");
            }
            throw xstsErr;
        }
        String xstsToken = xsts.getString("Token");

        // Minecraft Services
        if (reporter != null) reporter.stage("Signing into Minecraft Java Services...");
        JSONObject mcBody = new JSONObject();
        mcBody.put("identityToken", "XBL3.0 x=" + uhs + ";" + xstsToken);
        JSONObject mcAuth = new JSONObject(postJson("https://api.minecraftservices.com/authentication/login_with_xbox", mcBody.toString()));
        String mcAccessToken = mcAuth.getString("access_token");
        long expiresAt = System.currentTimeMillis()
            + Math.max(300L, mcAuth.optLong("expires_in", 86400L) - 120L) * 1000L;

        // Real Minecraft Java profile
        if (reporter != null) reporter.stage("Loading Minecraft Java profile...");
        JSONObject prof;
        try {
            prof = new JSONObject(getWithBearer("https://api.minecraftservices.com/minecraft/profile", mcAccessToken));
        } catch (Exception profErr) {
            String pm = profErr.getMessage() != null ? profErr.getMessage() : "";
            if (pm.contains("HTTP 404")) {
                throw new Exception("This Microsoft account does not own Minecraft: Java Edition.");
            }
            throw profErr;
        }
        String mcName = prof.getString("name");
        String rawId = prof.getString("id");
        return new LauncherStore.Account(
            "ms_" + rawId, mcName, "microsoft", formatDashedUuid(rawId),
            mcAccessToken, msRefresh, expiresAt
        );
    }

    private static JSONObject authenticateXboxLive(String rpsTicket) throws Exception {
        JSONObject xblProps = new JSONObject();
        xblProps.put("AuthMethod", "RPS");
        xblProps.put("SiteName", "user.auth.xboxlive.com");
        xblProps.put("RpsTicket", rpsTicket);
        JSONObject xblBody = new JSONObject();
        xblBody.put("Properties", xblProps);
        xblBody.put("RelyingParty", "http://auth.xboxlive.com");
        xblBody.put("TokenType", "JWT");
        return new JSONObject(postJson("https://user.auth.xboxlive.com/user/authenticate", xblBody.toString()));
    }

    /**
     * Silent refresh for a background launcher thread. Returns an updated account when the
     * Minecraft token is expired or about to expire, otherwise null. No exception is
     * swallowed: callers surface the message to the user instead of launching with a stale token.
     */
    public static LauncherStore.Account ensureFreshAccount(LauncherStore.Account acc) throws Exception {
        if (acc == null || !"microsoft".equals(acc.type)) return null;
        if (acc.refreshToken == null || acc.refreshToken.trim().isEmpty()) return null;
        if (acc.tokenExpiresAt > System.currentTimeMillis() + 120000L
                && acc.accessToken != null && acc.accessToken.length() > 5) return null;
        String form = "client_id=" + URLEncoder.encode(CLIENT_ID, "UTF-8") +
            "&refresh_token=" + URLEncoder.encode(acc.refreshToken, "UTF-8") +
            "&grant_type=refresh_token" +
            "&redirect_uri=" + URLEncoder.encode(REDIRECT_URI, "UTF-8") +
            "&scope=" + URLEncoder.encode(SCOPE, "UTF-8");
        JSONObject msTok = new JSONObject(postForm("https://login.live.com/oauth20_token.srf", form));
        String msAccess = msTok.getString("access_token");
        String msRefresh = msTok.optString("refresh_token", acc.refreshToken);
        if (msRefresh == null || msRefresh.length() == 0) msRefresh = acc.refreshToken;
        LauncherStore.Account fresh = completeChain(msAccess, msRefresh, null);
        fresh.id = acc.id;
        return fresh;
    }

    private static final class StagePost implements Runnable {
        private final AuthCallback cb;
        private final String s;
        StagePost(AuthCallback cb, String s) { this.cb = cb; this.s = s; }
        @Override public void run() { cb.onStage(s); }
    }

    private static final class SuccessPost implements Runnable {
        private final AuthCallback cb;
        private final LauncherStore.Account acc;
        SuccessPost(AuthCallback cb, LauncherStore.Account acc) { this.cb = cb; this.acc = acc; }
        @Override public void run() { cb.onSuccess(acc); }
    }

    private static final class ErrorPost implements Runnable {
        private final AuthCallback cb;
        private final String err;
        ErrorPost(AuthCallback cb, String err) { this.cb = cb; this.err = err; }
        @Override public void run() { cb.onError(err); }
    }
}
