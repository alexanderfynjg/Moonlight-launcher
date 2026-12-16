package site.minevex.launcher;

import android.content.Context;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;

/** Captures the Android logcat stream while the isolated :game process is alive. The JVM is
 *  launched in-process through native VMLauncher, so its stdout/stderr and any native crash
 *  (SIGSEGV/SIGABRT) only appear in logcat, never in a Java exception handler.
 *
 *  Contract: captured records are written verbatim to app-owned files only. This class never
 *  emits to logcat under any tag, never calls LauncherLog.append/appendGame for captured text,
 *  and never wraps a captured line inside another message. Records produced by the capture
 *  components themselves or by the NATIVE_ERROR wrapper are skipped so captured text can never
 *  be re-captured into a growing wrapper. */
public final class GameLogCapture {
    private static final Object LOCK = new Object();
    private static final long MAX_CAPTURE_BYTES = 512L * 1024L;
    private static CaptureTask running;

    private GameLogCapture() {}

    public static void start(Context ctx) {
        synchronized (LOCK) {
            if (running != null) return;
            CaptureTask task = new CaptureTask(ctx.getApplicationContext());
            running = task;
            new Thread(task, "MinevexGameLogCapture").start();
        }
    }

    public static void stop() {
        synchronized (LOCK) {
            if (running == null) return;
            running.stop = true;
            // Destroying logcat unblocks readLine() so the thread exits promptly.
            running.destroyProcess();
            running = null;
        }
    }

    private static final class CaptureTask implements Runnable {
        private final Context ctx;
        private volatile boolean stop = false;
        private volatile Process proc;

        CaptureTask(Context ctx) { this.ctx = ctx; }

        void destroyProcess() {
            Process p = proc;
            if (p != null) p.destroy();
        }

        @Override
        public void run() {
            try {
                // -T <epoch-seconds>: only records from THIS capture start onwards.
                // Plain "logcat" replays the whole ring-buffer backlog (previous
                // launches' SIGSEGV/FORTIFY crash lines), which latched
                // GameActivity's fatalFrameGuard and left the boot overlay stuck
                // over a running game (black screen with clickable buttons).
                proc = Runtime.getRuntime().exec(new String[] {
                        "logcat", "-v", "threadtime", "-T", String.valueOf(System.currentTimeMillis() / 1000L) });
                if (stop) return;
                BufferedReader reader = new BufferedReader(new InputStreamReader(proc.getInputStream()));
                String line;
                while (!stop && (line = reader.readLine()) != null) {
                    if (shouldSkip(line)) continue;
                    appendVerbatim(line);
                }
            } catch (Throwable t) {
                reportFailure(t);
            } finally {
                destroyProcess();
                synchronized (LOCK) { if (running == this) running = null; }
            }
        }

        /** LauncherLog prefixes its own lines with [thread=<name>] and [NATIVE_ERROR]. Those are
         *  re-emissions of text that was already captured, so keeping them would grow the wrapper
         *  on every pass. logcat -v threadtime itself preserves the original date/time, PID, TID,
         *  priority and tag; none of that is synthesized here. */
        private static boolean shouldSkip(String line) {
            return line.contains("[NATIVE_ERROR]")
                    || line.contains("nativeError=")
                    || line.contains("[thread=MinevexLogcatCapture]")
                    || line.contains("[thread=MinevexGameLogCapture]");
        }

        /** Writes the exact logcat record plus a newline to the app-owned game log. There is no
         *  added prefix and no truncation of the record, so the debug console keeps every field
         *  logcat reported. Size is bounded by rotating to the newest half at a line boundary. */
        private void appendVerbatim(String line) {
            try {
                File f = LauncherLog.gameFile(ctx);
                writeBounded(f, (line + "\n").getBytes("UTF-8"));
            } catch (Throwable t) {
                reportFailure(t);
            }
        }

        private static void writeBounded(File f, byte[] bytes) throws Exception {
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (f.length() + bytes.length > MAX_CAPTURE_BYTES) {
                byte[] all = readAll(f);
                if (all.length > 0) {
                    int start = all.length / 2;
                    while (start < all.length && all[start] != '\n') start++;
                    if (start < all.length) start++;
                    FileOutputStream trim = new FileOutputStream(f, false);
                    try {
                        trim.write(all, start, all.length - start);
                    } finally {
                        trim.close();
                    }
                }
            }
            FileOutputStream out = new FileOutputStream(f, true);
            try {
                out.write(bytes);
            } finally {
                out.close();
            }
        }

        private static byte[] readAll(File f) {
            try {
                FileInputStream in = new FileInputStream(f);
                try {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                    return out.toByteArray();
                } finally {
                    in.close();
                }
            } catch (Throwable ignored) {
                return new byte[0];
            }
        }

        /** Failures are recorded in the same app-owned file. Nothing is emitted to logcat and
         *  LauncherLog.append/appendGame are not used, so a failure line cannot be captured again. */
        private void reportFailure(Throwable t) {
            try {
                File f = LauncherLog.gameFile(ctx);
                String detail = "MinevexGameLogCapture internal error: "
                        + (t != null ? t.getClass().getName() : "unknown") + "\n";
                writeBounded(f, detail.getBytes("UTF-8"));
            } catch (Throwable ignored) {
                // No logcat emission and no recursion are allowed; nothing further can be done.
            }
        }
    }
}
