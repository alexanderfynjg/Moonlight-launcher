package site.minevex.launcher;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Uploads sanitized mobile debug & crash logs to https://minevex.site/api/client/mobile/logs
 * so logs can be inspected directly from browser / DevTools without manual copy-paste.
 * Strictly static helper classes (R8 8.2.2 / d8 safe).
 */
public final class MobileLogUploader {
    public static final String ENDPOINT = "https://minevex.site/api/client/mobile/logs";
    private static final int TIMEOUT_MS = 12000;
    private static final int MAX_LOG_CHARS = 110000;

    public interface UploadCallback {
        void onUploaded(boolean ok, String id, String viewUrl, String error);
    }

    private MobileLogUploader() {}

    public static void uploadAsync(
            Context ctx,
            String mcVersion,
            String loader,
            String renderer,
            String stage,
            int exitCode,
            String rawLog,
            UploadCallback cb
    ) {
        if (ctx == null || rawLog == null || rawLog.trim().length() == 0) {
            if (cb != null) cb.onUploaded(false, "", "", "No log content to upload");
            return;
        }
        String sessionId = UUID.randomUUID().toString().substring(0, 10);
        String trimmed = rawLog.length() > MAX_LOG_CHARS
                ? rawLog.substring(rawLog.length() - MAX_LOG_CHARS)
                : rawLog;
        Thread t = new Thread(new UploadTask(
                sessionId,
                LauncherStore.APP_VERSION,
                Build.MANUFACTURER + " " + Build.MODEL,
                "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")",
                (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) ? Build.SUPPORTED_ABIS[0] : "unknown",
                mcVersion != null ? mcVersion : "",
                loader != null ? loader : "",
                renderer != null ? renderer : "",
                stage != null ? stage : "",
                exitCode,
                trimmed,
                cb
        ), "MinevexLogUpload");
        t.setDaemon(true);
        t.start();
    }

    private static final class UploadTask implements Runnable {
        private final String sessionId;
        private final String version;
        private final String device;
        private final String androidVer;
        private final String abi;
        private final String mcVersion;
        private final String loader;
        private final String renderer;
        private final String stage;
        private final int exitCode;
        private final String log;
        private final UploadCallback cb;

        UploadTask(String sessionId, String version, String device, String androidVer, String abi,
                   String mcVersion, String loader, String renderer, String stage, int exitCode,
                   String log, UploadCallback cb) {
            this.sessionId = sessionId;
            this.version = version;
            this.device = device;
            this.androidVer = androidVer;
            this.abi = abi;
            this.mcVersion = mcVersion;
            this.loader = loader;
            this.renderer = renderer;
            this.stage = stage;
            this.exitCode = exitCode;
            this.log = log;
            this.cb = cb;
        }

        @Override
        public void run() {
            HttpURLConnection conn = null;
            try {
                JSONObject body = new JSONObject();
                body.put("sessionId", sessionId);
                body.put("version", version);
                body.put("device", device);
                body.put("android", androidVer);
                body.put("abi", abi);
                body.put("mcVersion", mcVersion);
                body.put("loader", loader);
                body.put("renderer", renderer);
                body.put("stage", stage);
                body.put("exitCode", exitCode);
                body.put("log", log);
                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);

                conn = (HttpURLConnection) new URL(ENDPOINT).openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(TIMEOUT_MS);
                conn.setReadTimeout(TIMEOUT_MS);
                conn.setDoOutput(true);
                conn.setUseCaches(false);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setRequestProperty("Accept", "application/json");
                conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + version);
                conn.setFixedLengthStreamingMode(payload.length);

                OutputStream out = conn.getOutputStream();
                try {
                    out.write(payload);
                } finally {
                    out.close();
                }

                int code = conn.getResponseCode();
                InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
                StringBuilder resp = new StringBuilder();
                if (is != null) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                    String line;
                    while ((line = br.readLine()) != null) resp.append(line);
                    br.close();
                }

                if (code >= 200 && code < 300) {
                    JSONObject obj = new JSONObject(resp.toString());
                    String id = obj.optString("id", sessionId);
                    String viewUrl = obj.optString("viewUrl", ENDPOINT + "?id=" + id);
                    postResult(cb, true, id, viewUrl, null);
                } else {
                    String errDetail = "HTTP " + code;
                    try {
                        JSONObject errObj = new JSONObject(resp.toString());
                        String msg = errObj.optString("error", "");
                        if (msg.length() > 0) errDetail = "HTTP " + code + ": " + msg;
                    } catch (Throwable ignored) {}
                    postResult(cb, false, sessionId, "", errDetail);
                }
            } catch (Throwable t) {
                postResult(cb, false, sessionId, "", t.getMessage() != null ? t.getMessage() : t.toString());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
    }

    private static void postResult(UploadCallback cb, boolean ok, String id, String url, String err) {
        if (cb == null) return;
        new Handler(Looper.getMainLooper()).post(new CallbackPostRunnable(cb, ok, id, url, err));
    }

    private static final class CallbackPostRunnable implements Runnable {
        private final UploadCallback cb;
        private final boolean ok;
        private final String id;
        private final String url;
        private final String err;

        CallbackPostRunnable(UploadCallback cb, boolean ok, String id, String url, String err) {
            this.cb = cb;
            this.ok = ok;
            this.id = id;
            this.url = url;
            this.err = err;
        }

        @Override
        public void run() {
            cb.onUploaded(ok, id, url, err);
        }
    }
}
