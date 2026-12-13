package site.minevex.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

/**
 * Fire-and-forget mobile telemetry for the website client telemetry API.
 * Events are queued on disk until a POST returns 2xx, then retried in the
 * background. Telemetry never blocks the UI or the game launch path.
 */
public final class MobileTelemetry {
    public static final String EVENT_CLIENT_USE = "client_use";
    public static final String EVENT_CLIENT_DOWNLOAD = "client_download";

    private static final String ENDPOINT = "https://minevex.site/api/client/telemetry";
    private static final String TELEMETRY_HOST = "minevex.site";
    private static final String PREFS = "minevex_telemetry_v1";
    private static final String PREFS_SETTINGS = "minevex_settings_v1";
    private static final String KEY_CLIENT_ID = "client_id";
    private static final String KEY_QUEUE = "pending_events";
    private static final String KEY_ANON_TELEMETRY = "anonymous_telemetry";
    private static final int MAX_QUEUE = 50;
    private static final int TIMEOUT_MS = 10000;
    private static final long RETRY_INTERVAL_MS = 60000L;

    private static final Object LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile SharedPreferences prefs;
    private static volatile SharedPreferences settings;
    private static volatile boolean started;
    private static volatile boolean sending;

    private static final Runnable RETRY_TICK = new Runnable() {
        @Override public void run() {
            if (isTelemetryEnabled() && hasPending()) dispatchDrain();
            MAIN.postDelayed(this, RETRY_INTERVAL_MS);
        }
    };

    private MobileTelemetry() {}

    /** Call once from the launcher application startup (MainActivity.onCreate). */
    public static synchronized void start(Context ctx) {
        if (ctx == null) return;
        Context app = ctx.getApplicationContext();
        if (app == null) app = ctx;
        if (prefs == null) prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        settings = app.getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE);
        ensureClientId();
        if (started) return;
        started = true;
        // One retry at startup, then a check every 60s while events are pending.
        if (isTelemetryEnabled() && hasPending()) dispatchDrain();
        MAIN.removeCallbacks(RETRY_TICK);
        MAIN.postDelayed(RETRY_TICK, RETRY_INTERVAL_MS);
    }

    /** Queue an event and attempt delivery on a background thread. */
    public static void fire(String event) {
        if (!isTelemetryEnabled()) return;
        if (!EVENT_CLIENT_USE.equals(event) && !EVENT_CLIENT_DOWNLOAD.equals(event)) return;
        SharedPreferences p = prefs;
        if (p == null) return; // start(Context) has not been called yet
        enqueue(event);
        dispatchDrain();
    }

    /** Lightweight telemetry is opt-in. Crash log uploads are separate and explicit. */
    public static boolean isTelemetryEnabled() {
        SharedPreferences p = settings;
        return p != null && p.getBoolean(KEY_ANON_TELEMETRY, false);
    }

    private static void enqueue(String event) {
        synchronized (LOCK) {
            JSONArray arr = readQueueLocked();
            JSONObject item = new JSONObject();
            try {
                item.put("event", event);
            } catch (Exception e) {
                return;
            }
            arr.put(item);
            while (arr.length() > MAX_QUEUE) arr.remove(0);
            prefs.edit().putString(KEY_QUEUE, arr.toString()).apply();
        }
    }

    private static void ensureClientId() {
        synchronized (LOCK) {
            String id = prefs.getString(KEY_CLIENT_ID, "");
            if (id == null || id.trim().length() == 0) {
                id = UUID.randomUUID().toString();
                prefs.edit().putString(KEY_CLIENT_ID, id).apply();
            }
        }
    }

    private static String getClientId() {
        synchronized (LOCK) {
            ensureClientId();
            return prefs.getString(KEY_CLIENT_ID, "");
        }
    }

    private static JSONArray readQueueLocked() {
        String raw = prefs.getString(KEY_QUEUE, "[]");
        try {
            return new JSONArray(raw == null || raw.length() == 0 ? "[]" : raw);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static boolean hasPending() {
        synchronized (LOCK) {
            if (prefs == null) return false;
            return readQueueLocked().length() > 0;
        }
    }

    private static String peekFirst() {
        synchronized (LOCK) {
            JSONArray arr = readQueueLocked();
            boolean changed = false;
            while (arr.length() > 0) {
                JSONObject item = arr.optJSONObject(0);
                Object rawEvent = item == null ? null : item.opt("event");
                String event = rawEvent == null || JSONObject.NULL.equals(rawEvent)
                        ? null : String.valueOf(rawEvent);
                if (event != null && event.length() > 0) {
                    if (changed) prefs.edit().putString(KEY_QUEUE, arr.toString()).apply();
                    return event;
                }
                arr.remove(0);
                changed = true;
            }
            if (changed) prefs.edit().putString(KEY_QUEUE, arr.toString()).apply();
            return null;
        }
    }

    private static void removeFirst() {
        synchronized (LOCK) {
            JSONArray arr = readQueueLocked();
            if (arr.length() == 0) return;
            arr.remove(0);
            prefs.edit().putString(KEY_QUEUE, arr.toString()).apply();
        }
    }

    private static void dispatchDrain() {
        synchronized (LOCK) {
            if (prefs == null || sending) return;
            sending = true;
        }
        Thread worker = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    drainLoop();
                } finally {
                    synchronized (LOCK) {
                        sending = false;
                    }
                }
            }
        }, "MinevexTelemetry");
        worker.setDaemon(true);
        worker.start();
    }

    private static void drainLoop() {
        while (isTelemetryEnabled()) {
            String event = peekFirst();
            if (event == null) return;
            if (!postEvent(event)) return; // keep it queued for the next retry
            removeFirst();
        }
    }

    private static boolean postEvent(String event) {
        if (!isAllowedEndpoint(ENDPOINT)) return false;
        HttpURLConnection conn = null;
        try {
            JSONObject body = new JSONObject();
            body.put("event", event);
            body.put("platform", "mobile");
            body.put("version", LauncherStore.APP_VERSION);
            body.put("clientId", getClientId());
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);

            conn = (HttpURLConnection) new URL(ENDPOINT).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
            conn.setFixedLengthStreamingMode(payload.length);

            OutputStream out = conn.getOutputStream();
            try {
                out.write(payload);
            } finally {
                out.close();
            }
            int code = conn.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static boolean isAllowedEndpoint(String urlStr) {
        try {
            URI uri = new URI(urlStr);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            if (host == null) return false;
            String lower = host.toLowerCase(Locale.US);
            return TELEMETRY_HOST.equals(lower) || lower.endsWith("." + TELEMETRY_HOST);
        } catch (Exception e) {
            return false;
        }
    }
}
