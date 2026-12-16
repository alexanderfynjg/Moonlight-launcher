package site.minevex.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Admin-pushed launcher control from GET /api/client/launcher-config?platform=mobile:
 * launcher-only announcements (changes / upcoming updates) and disabled app/MC
 * versions with reasons. Fail-open: any fetch/parse problem keeps the last cached
 * config (or empty) and never blocks the launcher.
 */
public final class LauncherControl {
    private static final String PREFS = "launcher_control_v1";
    private static final String KEY_CONFIG = "config_json";
    private static final String KEY_DISMISSED = "dismissed_ann_ids";

    private LauncherControl() {}

    public interface Callback { void onFetched(); }

    public static void fetchAsync(final Context ctx, final Callback cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(
                        "https://minevex.site/api/client/launcher-config?platform=mobile").openConnection();
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(10000);
                    conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
                    conn.setRequestProperty("Cache-Control", "no-cache");
                    if (conn.getResponseCode() == 200) {
                        InputStream in = conn.getInputStream();
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                        in.close();
                        String raw = new String(out.toByteArray(), StandardCharsets.UTF_8);
                        new JSONObject(raw); // validate before caching
                        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                            .edit().putString(KEY_CONFIG, raw).apply();
                    }
                    conn.disconnect();
                } catch (Throwable ignored) {
                    // fail-open: keep last cached config
                }
                if (cb != null) {
                    try { cb.onFetched(); } catch (Throwable ignored) {}
                }
            }
        }, "MinevexLauncherControl").start();
    }

    private static JSONObject cached(Context ctx) {
        try {
            String raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CONFIG, null);
            return raw == null ? null : new JSONObject(raw);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Disabled reason for this MC version, or null when usable. */
    public static String mcBlockReason(Context ctx, String mcVersion) {
        return blockReason(ctx, "mc", mcVersion);
    }

    /** Disabled reason for this exact app version, or null when usable. */
    public static String appBlockReason(Context ctx) {
        return blockReason(ctx, "app", LauncherStore.APP_VERSION);
    }

    private static String blockReason(Context ctx, String targetType, String version) {
        JSONObject root = cached(ctx);
        if (root == null || version == null) return null;
        JSONArray arr = root.optJSONArray("disabled");
        if (arr == null) return null;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject d = arr.optJSONObject(i);
            if (d == null) continue;
            if (targetType.equals(d.optString("targetType"))
                    && version.equalsIgnoreCase(d.optString("version").trim())) {
                String reason = d.optString("reason", "").trim();
                return reason.isEmpty() ? "This version is currently disabled by the Minevex team." : reason;
            }
        }
        return null;
    }

    /** Live launcher announcements as {id,title,body,type} rows, newest first. */
    public static List<String[]> announcements(Context ctx) {
        List<String[]> out = new ArrayList<>();
        JSONObject root = cached(ctx);
        if (root == null) return out;
        JSONArray arr = root.optJSONArray("announcements");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject a = arr.optJSONObject(i);
            if (a == null) continue;
            out.add(new String[] {
                a.optString("id", ""),
                a.optString("title", ""),
                a.optString("body", ""),
                a.optString("type", "info"),
            });
        }
        return out;
    }

    public static boolean isAnnDismissed(Context ctx, String id) {
        if (id == null || id.isEmpty()) return true;
        String dismissed = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_DISMISSED, "");
        for (String part : dismissed.split(",")) {
            if (id.equals(part.trim())) return true;
        }
        return false;
    }

    public static void dismissAnnouncement(Context ctx, String id) {
        if (id == null || id.isEmpty()) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String dismissed = sp.getString(KEY_DISMISSED, "");
        sp.edit().putString(KEY_DISMISSED, dismissed.isEmpty() ? id : dismissed + "," + id).apply();
    }
}
