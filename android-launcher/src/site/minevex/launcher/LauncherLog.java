package site.minevex.launcher;

import android.content.Context;
import android.text.format.Formatter;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Persistent launcher/game logs. Every line is tagged with the process that wrote it so a
 *  native crash in the isolated :game process can be separated from launcher activity.
 *
 *  Logcat contract: append/appendGame are for launcher-generated messages only. Text captured
 *  from logcat by LogcatCapture or GameLogCapture belongs in files and must never be re-emitted
 *  to logcat here, otherwise the capture threads read their own output and the NATIVE_ERROR
 *  wrapper grows on every pass. Captured text is detected below and written to file only. */
public final class LauncherLog {
    private static final Object LOCK = new Object();
    private static Context appContext;
    private static String processName = "app";
    private static final long MAX_FILE_BYTES = 512L * 1024L;
    /** Both logcat tags are launcher-owned; the write tag carries only fixed diagnostics. */
    private static final String LOGCAT_TAG = "MinevexLauncher";
    private static final String GAME_LOGCAT_TAG = "MinevexLauncherGame";
    private static final String WRITE_LOGCAT_TAG = "MinevexLauncherWrite";

    private LauncherLog() {}

    public static void setContext(Context ctx, String proc) {
        if (ctx != null) appContext = ctx.getApplicationContext();
        if (proc != null && proc.length() > 0) processName = proc;
    }

    public static void setContext(Context ctx) {
        setContext(ctx, "app");
    }

    private static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "launcher");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File file(Context ctx) {
        return new File(dir(ctx), "latest.log");
    }

    public static File gameFile(Context ctx) {
        return new File(dir(ctx), "launcher_game.log");
    }

    /** True when a message is captured logcat text rather than a launcher-generated message.
     *  LogcatCapture passes its NATIVE_ERROR detail as "nativeError=<raw logcat line>...", so both
     *  the wrapper tag and that marker identify re-captured text. Such lines are written to their
     *  file but never sent back to logcat, which is what breaks the capture feedback loop. */
    private static boolean isCapturedText(String tag, String message) {
        if ("NATIVE_ERROR".equals(tag)) return true;
        if (message == null) return false;
        return message.contains("nativeError=") || message.contains("[NATIVE_ERROR]");
    }

    private static void write(File target, String line) {
        try {
            synchronized (LOCK) {
                File parent = target.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                byte[] bytes = line.getBytes("UTF-8");
                if (target.length() + bytes.length > MAX_FILE_BYTES) {
                    byte[] all = readAll(target);
                    if (all.length > 0) {
                        int start = all.length / 2;
                        while (start < all.length && all[start] != '\n') start++;
                        if (start < all.length) start++;
                        FileOutputStream trim = new FileOutputStream(target, false);
                        try {
                            trim.write(all, start, all.length - start);
                        } finally {
                            trim.close();
                        }
                    }
                }
                FileOutputStream out = new FileOutputStream(target, true);
                try {
                    out.write(bytes);
                } finally {
                    out.close();
                }
            }
        } catch (Exception e) {
            reportWriteFailure(e);
        }
    }

    /** Records a write failure directly with a launcher-owned tag and no captured text. It does
     *  not call append/appendGame or write, so it cannot recurse into this class. */
    private static void reportWriteFailure(Throwable t) {
        try {
            Log.e(WRITE_LOGCAT_TAG, "log write failed: "
                    + (t != null ? t.getClass().getName() : "unknown"));
        } catch (Throwable ignored) {
            // Never let a logging failure break launching.
        }
    }

    private static byte[] readAll(File f) {
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            try {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                return out.toByteArray();
            } finally {
                in.close();
            }
        } catch (Exception e) {
            reportWriteFailure(e);
            return new byte[0];
        }
    }

    // SimpleDateFormat is not thread-safe and was allocated per line; one per
    // thread keeps identical output with no allocation on the logging hot path.
    private static final ThreadLocal<SimpleDateFormat> STAMP =
            new ThreadLocal<SimpleDateFormat>() {
                @Override protected SimpleDateFormat initialValue() {
                    return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
                }
            };

    private static String stamp() {
        return STAMP.get().format(new Date());
    }

    /** Shared line prefix: timestamp [processLabel] [pid=<pid>] [thread=<name>] [TAG] message.
     *  The original timestamp / process / pid / tag tokens are unchanged and remain separate
     *  bracketed tokens, so existing log readers keep working by contains. The thread token is
     *  appended after pid only, preserving the original prefix as a prefix of every line. */
    private static String prefix(String processLabel, String tag, String message) {
        return stamp() + " [" + processLabel + "] [pid=" + android.os.Process.myPid()
                + "] [thread=" + Thread.currentThread().getName() + "] [" + tag + "] " + message;
    }

    /** Optional stage helper: logs message with elapsedMs measured from a supplied
     *  System.nanoTime() start. Used by boot-stage diagnostics; never throws. */
    public static void appendStage(Context ctx, String tag, long startNanoTime, String message) {
        long elapsedMs = Math.max(0L, (System.nanoTime() - startNanoTime) / 1000000L);
        append(ctx, tag, message + " elapsedMs=" + elapsedMs);
    }

    /** Launcher-generated messages only. Captured text is written to latest.log but never
     *  re-emitted to logcat (see isCapturedText and the class contract). */
    public static void append(Context ctx, String tag, String message) {
        try {
            String line = prefix(processName, tag, message) + "\n";
            if (!isCapturedText(tag, message)) Log.i(LOGCAT_TAG, line.trim());
            Context target = ctx != null ? ctx : appContext;
            if (target == null) return;
            write(file(target), line);
        } catch (Exception e) {
            reportWriteFailure(e);
        }
    }

    /** High-volume game/native log, launcher-generated messages only. Written only by the
     *  :game process; captured text is never sent back to logcat from here. */
    public static void appendGame(Context ctx, String tag, String message) {
        try {
            String line = prefix("game", tag, message) + "\n";
            if (!isCapturedText(tag, message)) Log.i(GAME_LOGCAT_TAG, line.trim());
            Context target = ctx != null ? ctx : appContext;
            if (target == null) return;
            write(gameFile(target), line);
        } catch (Exception e) {
            reportWriteFailure(e);
        }
    }

    /** Memory snapshot used when diagnosing possible low-memory kills. */
    public static String memoryInfo(Context ctx) {
        Context target = ctx != null ? ctx : appContext;
        if (target == null) return "unknown";
        try {
            android.app.ActivityManager am =
                    (android.app.ActivityManager) target.getSystemService(Context.ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return "total=" + Formatter.formatFileSize(target, mi.totalMem)
                    + " avail=" + Formatter.formatFileSize(target, mi.availMem)
                    + " low=" + mi.lowMemory;
        } catch (Exception e) {
            return "unavailable: " + e.toString();
        }
    }
}
