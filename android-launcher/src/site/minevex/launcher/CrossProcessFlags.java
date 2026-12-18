package site.minevex.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;

/**
 * Shared flag store for data that crosses the main/:game process boundary.
 *
 * SharedPreferences opened with MODE_PRIVATE is cached per process, so a flag written
 * by GameActivity (:game) is invisible to MainActivity (main) and the other way around.
 * Every flag set here is a JSON file under the app files directory, which all app
 * processes share. Reads are synchronized and writes go to a temp file that is renamed
 * over the target, so a concurrent reader only ever sees a complete document.
 */
public final class CrossProcessFlags {
    private static final Object LOCK = new Object();

    // Each writer gets its own temp file. A shared ".tmp" name lets the launcher and the
    // game process overwrite each other's half-written marker during a concurrent write.
    private static final java.util.concurrent.atomic.AtomicLong TMP_SEQ =
            new java.util.concurrent.atomic.AtomicLong();

    /** Holds the small boolean/string flags shared by both processes. */
    private static final String FLAGS_FILE = "cross_process_flags.json";

    /** Existing session marker file and field names, kept so diagnostics still work. */
    public static final String SESSION_FILE = "last_launch_session.json";

    public static final String KEY_SAFE_MODE = "safe_mode";
    public static final String KEY_RENDERER_MODE = "renderer_mode";
    public static final String KEY_MOUSE_MOVE_SCALE = "mouse_move_scale";
    public static final String KEY_CURSOR_SIZE = "cursor_size";
    public static final String KEY_CAPTURE_SURFACE = "capture_surface";
    public static final String KEY_MOUSE_SPEED = "mouse_speed";
    /** Game render scale percent (40-100), shared so in-game changes persist to the launcher. */
    public static final String KEY_RENDER_SCALE_PCT = "render_scale_pct";
    public static final String KEY_FULLSCREEN = "fullscreen_enabled";
    public static final String KEY_TOUCH_SUPPORT = "touch_support";
    /** 0 = hotbar taps + hit/place gestures, 1 = hotbar only, 2 = hit/place only. */
    public static final String KEY_TOUCH_GESTURE_MODE = "touch_gesture_mode";
    public static final String KEY_GYRO_SUPPORT = "gyro_support";
    public static final String KEY_GYRO_SENSITIVITY = "gyro_sensitivity";
    public static final String KEY_GYRO_INVERT = "gyro_invert";

    /** Pre-migration store, read only as a fallback so saved user settings are not lost. */
    private static final String LEGACY_PREFS = "minevex_launcher_v1";

    private CrossProcessFlags() {}

    public static File file(Context ctx, String name) {
        return new File(ctx.getFilesDir(), name);
    }

    /** Synchronized read of a JSON flag file. Returns an empty object when absent/corrupt. */
    public static JSONObject read(Context ctx, String name) {
        synchronized (LOCK) {
            File f = file(ctx, name);
            if (!f.isFile()) return new JSONObject();
            try {
                byte[] raw = readAll(f);
                if (raw.length == 0) return new JSONObject();
                return new JSONObject(new String(raw, "UTF-8"));
            } catch (Throwable ignored) {
                return new JSONObject();
            }
        }
    }

    /** Atomic temp+rename write of a JSON flag file. */
    public static void write(Context ctx, String name, JSONObject data) {
        if (data == null) return;
        synchronized (LOCK) {
            File f = file(ctx, name);
            File tmp = new File(f.getParentFile(), name + ".tmp." + android.os.Process.myPid()
                    + "." + TMP_SEQ.incrementAndGet());
            String payload = data.toString();
            try {
                FileOutputStream out = new FileOutputStream(tmp);
                try {
                    out.write(payload.getBytes("UTF-8"));
                    out.flush();
                    try { out.getFD().sync(); } catch (Throwable ignored) {}
                } finally {
                    out.close();
                }
                if (!tmp.renameTo(f)) {
                    // Some filesystems refuse a rename over an existing destination.
                    if (f.exists()) f.delete();
                    if (!tmp.renameTo(f)) {
                        FileOutputStream direct = new FileOutputStream(f);
                        try { direct.write(payload.getBytes("UTF-8")); } finally { direct.close(); }
                    }
                }
                tmp.delete();
            } catch (Throwable ignored) {
                tmp.delete();
            }
        }
    }

    public static void delete(Context ctx, String name) {
        synchronized (LOCK) {
            File f = file(ctx, name);
            if (f.exists()) f.delete();
            // Shared temp name used by older builds; current writes clean up their own file.
            File legacyTmp = new File(f.getParentFile(), name + ".tmp");
            if (legacyTmp.exists()) legacyTmp.delete();
        }
    }

    public static boolean getBoolean(Context ctx, String key, boolean fallback) {
        JSONObject o = read(ctx, FLAGS_FILE);
        if (o.has(key)) return o.optBoolean(key, fallback);
        return legacyPrefs(ctx).getBoolean(key, fallback);
    }

    public static void setBoolean(Context ctx, String key, boolean value) {
        JSONObject o = read(ctx, FLAGS_FILE);
        try { o.put(key, value); } catch (Throwable ignored) { return; }
        write(ctx, FLAGS_FILE, o);
    }

    public static String getString(Context ctx, String key, String fallback) {
        JSONObject o = read(ctx, FLAGS_FILE);
        if (o.has(key)) return o.optString(key, fallback);
        return legacyPrefs(ctx).getString(key, fallback);
    }

    public static void setString(Context ctx, String key, String value) {
        JSONObject o = read(ctx, FLAGS_FILE);
        try { o.put(key, value != null ? value : ""); } catch (Throwable ignored) { return; }
        write(ctx, FLAGS_FILE, o);
    }

    public static int getInt(Context ctx, String key, int fallback) {
        JSONObject o = read(ctx, FLAGS_FILE);
        if (o.has(key)) return o.optInt(key, fallback);
        return legacyPrefs(ctx).getInt(key, fallback);
    }

    public static void setInt(Context ctx, String key, int value) {
        JSONObject o = read(ctx, FLAGS_FILE);
        try { o.put(key, value); } catch (Throwable ignored) { return; }
        write(ctx, FLAGS_FILE, o);
    }

    private static SharedPreferences legacyPrefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE);
    }

    private static byte[] readAll(File f) throws Exception {
        // One retry: the file can be atomically replaced between length() and readFully().
        Exception last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            RandomAccessFile raf = new RandomAccessFile(f, "r");
            try {
                long len = raf.length();
                if (len <= 0) return new byte[0];
                byte[] buf = new byte[(int) len];
                raf.readFully(buf);
                return buf;
            } catch (Exception e) {
                last = e;
            } finally {
                raf.close();
            }
        }
        throw last != null ? last : new Exception("readAll failed");
    }
}
