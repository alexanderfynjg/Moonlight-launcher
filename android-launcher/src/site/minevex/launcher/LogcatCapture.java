package site.minevex.launcher;

import android.content.Context;
import android.os.Build;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Captures device logcat into files/launcher/logcat.txt so native crashes from the game
 *  process (which never reach a Java exception handler) can still be diagnosed.
 *
 *  Evidence is written only to app-owned files. This class never writes a captured record back
 *  to logcat and never calls LauncherLog.append/appendGame, so it cannot read and re-wrap its
 *  own output. */
public final class LogcatCapture {
    private static final Object LOCK = new Object();
    private static ReaderTask running;
    private static volatile long lastExitCheckMs = 0L;
    private static volatile String lastRecordedError;

    private static final long MAX_OWN_FILE_BYTES = 512L * 1024L;
    private static final int STREAM_LINE_LIMIT = 400;
    private static final String CAPTURE_THREAD_NAME = "MinevexLogcatCapture";
    private static final String EXIT_HISTORY_UNAVAILABLE = "Process exit history unavailable";

    /** Logcat tags owned by this launcher/capture path. Records with one of these tags are
     *  never accepted as foreign evidence; feeding them back created nested NATIVE_ERROR lines. */
    private static final Set<String> SELF_TAGS = Collections.unmodifiableSet(
            new LinkedHashSet<String>(Arrays.asList(
                    "MinevexLogcatCapture", "LogcatCapture",
                    "MinevexLauncher", "MinevexGame")));

    /** Structured stage events are the only accepted source for lastNativeStage.
     *  Exact format: [STAGE] id=<ID> status=<STATUS> timestamp=<TS> message=<TEXT>
     *  ([MINEVEX_STAGE] is accepted as an explicit alternative marker.) */
    private static final Pattern STAGE_EVENT = Pattern.compile(
            "\\[(?:MINEVEX_STAGE|STAGE)\\]\\s+id=([A-Z0-9_]+)\\s+status=([A-Za-z0-9_]+)\\s+timestamp=(\\S+)\\s+message=(.*)");
    private static final Set<String> STAGE_IDS = Collections.unmodifiableSet(
            new LinkedHashSet<String>(Arrays.asList(
                    "JVM_LIBRARY_LOAD", "JVM_ENVIRONMENT_SETUP", "JLI_LAUNCH",
                    "JLI_INVOCATION_STARTED", "JLI_INVOCATION_RETURNED", "JLI_INVOCATION_FAILED",
                    "JNI_INITIALIZATION", "FABRIC_INITIALIZATION", "MINECRAFT_BOOT",
                    "RENDERER_INITIALIZATION")));
    private static final Map<String, Stage> STAGES =
            Collections.synchronizedMap(new LinkedHashMap<String, Stage>());
    private static long stageSeq = 0L; // guarded by STAGES

    /** logcat -v threadtime: MM-DD HH:MM:SS.mmm PID TID P TAG: message */
    private static final Pattern RECORD = Pattern.compile(
            "^(\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}:\\d{2}\\.\\d{3})\\s+(\\d+)\\s+(\\d+)\\s+([VDIWEAF])\\s+(.+?):\\s?(.*)$");

    private static final Pattern FATAL_SIGNAL = Pattern.compile(
            "(?i)^Fatal signal \\d+ \\(SIG(?:SEGV|ABRT|BUS|ILL)\\)");
    private static final Pattern DLERROR = Pattern.compile("(?i)^dlerror\\s*[:\\(]");
    private static final Pattern LINKER_FAILURE = Pattern.compile(
            "(?i)(dlopen failed|cannot locate symbol|cannot find [\"']?[^\\s]+|symbol not found|version [`'\"][^\\s]+ not found|failed to load)");
    private static final Pattern TOMBSTONE = Pattern.compile(
            "(?i)(tombstone|building tombstone|pid: \\d+)");
    private static final Pattern JVM_FATAL = Pattern.compile(
            "(?i)(FATAL EXCEPTION|JNI DETECTED ERROR|JNI Abort|VM aborting|Aborting|Fatal error)");

    private enum Kind { LINKER_ERROR, DLERROR, FATAL_SIGNAL, DEBUGGERD_TOMBSTONE, JVM_FATAL }

    private LogcatCapture() {}

    public static File file(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "launcher");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "logcat.txt");
    }

    public static void start(Context ctx) {
        Context app = ctx.getApplicationContext();
        // Run before MainActivity inspects last_launch_session.json so a fast native exit is
        // already recorded as a distinct status by the time the debug console opens.
        inspectGameExit(app, null, true);
        synchronized (LOCK) {
            if (running != null) return;
            ReaderTask task = new ReaderTask(app);
            running = task;
            new Thread(task, CAPTURE_THREAD_NAME).start();
        }
    }

    /** Stops the reader and destroys the logcat process; safe to call more than once. */
    public static void stop() {
        ReaderTask task;
        synchronized (LOCK) {
            task = running;
        }
        if (task != null) task.requestStop();
    }

    /** Last structured boot stage reported by the launcher, or "Unknown" when the launcher
     *  emitted no event in the strict stage format. Never derived from arbitrary text. */
    public static String lastNativeStageLine(Context ctx) {
        try {
            if (ctx != null) {
                updateStages(new String(readTail(LauncherLog.gameFile(ctx), 32768), "UTF-8"));
                updateStages(new String(readTail(file(ctx), 32768), "UTF-8"));
            }
            synchronized (STAGES) {
                Stage best = null;
                for (Stage s : STAGES.values()) {
                    if (best == null || s.seq > best.seq) best = s;
                }
                return best != null ? best.report() : "Unknown";
            }
        } catch (Throwable ignored) {
            return "Unknown";
        }
    }

    /** Records an early game-process exit using only OS-reported facts. Never infers a cause. */
    static void inspectGameExit(Context ctx, LogRecord observed, boolean force) {
        if (ctx == null) return;
        long now = System.currentTimeMillis();
        if (!force && now - lastExitCheckMs < 1500L) return;
        lastExitCheckMs = now;
        try {
            org.json.JSONObject o = CrossProcessFlags.read(ctx, CrossProcessFlags.SESSION_FILE);
            if (o.length() == 0) return;
            String status = o.optString("status", "");
            // Already inspected by the launcher or already recorded by this detector.
            if ("INSPECTED".equals(status) || "EXIT_NATIVE_SIGNAL".equals(status)
                    || "EXIT_NO_FIRST_FRAME".equals(status)) return;
            long started = o.optLong("timestamp", 0L);
            if (started <= 0L) return;

            boolean ended = false;
            boolean fatal = false;
            int reason = -1;
            int rawStatus = -1;
            String signal = null;
            boolean historyUnavailable = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    android.app.ActivityManager am =
                            (android.app.ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
                    java.util.List<android.app.ApplicationExitInfo> infos = am != null
                            ? am.getHistoricalProcessExitReasons(ctx.getPackageName() + ":game", 0, 10) : null;
                    if (infos != null) {
                        for (int i = 0; i < infos.size(); i++) {
                            android.app.ApplicationExitInfo info = infos.get(i);
                            if (info == null || info.getTimestamp() < started) continue;
                            ended = true;
                            reason = info.getReason();
                            rawStatus = info.getStatus();
                            String d = info.getDescription();
                            // Keep the exact signal text; do not rewrite or truncate it here.
                            if (d != null && d.length() > 0) signal = d;
                            fatal = reason == android.app.ApplicationExitInfo.REASON_SIGNALED
                                    || reason == android.app.ApplicationExitInfo.REASON_CRASH
                                    || (signal != null && signal.contains("SIG"));
                            break;
                        }
                    }
                } catch (SecurityException e) {
                    // DUMP permission is not available to ordinary apps; do not fabricate reasons.
                    historyUnavailable = true;
                } catch (Throwable ignored) {
                    historyUnavailable = true;
                }
            }
            if (historyUnavailable) recordDiagnostic(ctx, EXIT_HISTORY_UNAVAILABLE);

            // Older Android has no ApplicationExitInfo: only a structurally classified fatal
            // signal record may stand in as observed evidence.
            if (!ended && observed != null) {
                Kind kind = classify(observed);
                if (kind == Kind.FATAL_SIGNAL || kind == Kind.DEBUGGERD_TOMBSTONE) {
                    ended = true;
                    fatal = true;
                    // Keep the exact message as observed so logs and marker show it verbatim.
                    signal = observed.message;
                }
            }
            if (!ended) return;
            // A native signal matters even after a first frame. A non-signal exit only matters
            // while the marker still shows an in-progress launch, i.e. no frame was rendered.
            if (!fatal && !"RUNNING".equals(status) && !"NATIVE_BOOTING".equals(status)) return;

            String lastStage = lastNativeStageLine(ctx);
            String newStatus = fatal ? "EXIT_NATIVE_SIGNAL" : "EXIT_NO_FIRST_FRAME";
            String detail = "exitReason=" + reason
                    + "; exitStatus=" + rawStatus
                    + "; signal=" + (signal != null ? signal : "unavailable")
                    + "; firstFrameRendered=" + "CLEAN_EXIT".equals(status)
                    + "; lastNativeStage=" + lastStage
                    + "; exitHistory=" + (historyUnavailable ? EXIT_HISTORY_UNAVAILABLE : "available");
            o.put("status", newStatus);
            o.put("stage", detail);
            o.put("signal", signal != null ? signal : "");
            o.put("lastNativeStage", lastStage);
            CrossProcessFlags.write(ctx, CrossProcessFlags.SESSION_FILE, o);
            // App-owned files only; never call back into logcat from the capture.
            recordDiagnostic(ctx, newStatus + "; " + detail);
        } catch (Throwable ignored) {
        }
    }

    /** Structured classification. A bare word such as "native" or an INFO line is never an
     *  error; only linker/dlerror failures, fatal signals, debuggerd tombstones and JVM fatal
     *  errors are recognized. */
    private static Kind classify(LogRecord r) {
        if (r == null || r.message == null) return null;
        if (SELF_TAGS.contains(r.tag)) return null;
        String msg = r.message;
        boolean high = r.priority == 'E' || r.priority == 'F';
        if (high && FATAL_SIGNAL.matcher(msg).find()) return Kind.FATAL_SIGNAL;
        String tag = r.tag.toLowerCase(Locale.US);
        if ("debuggerd".equals(tag) || "tombstoned".equals(tag)) {
            return TOMBSTONE.matcher(msg).find() ? Kind.DEBUGGERD_TOMBSTONE : null;
        }
        if (high && ("linker".equals(tag) || "linker64".equals(tag))
                && LINKER_FAILURE.matcher(msg).find()) return Kind.LINKER_ERROR;
        if (high && DLERROR.matcher(msg).find()) return Kind.DLERROR;
        if (high && ("androidruntime".equals(tag) || "art".equals(tag) || "dalvikvm".equals(tag))
                && JVM_FATAL.matcher(msg).find()) return Kind.JVM_FATAL;
        return null;
    }

    /** Writes a classified error verbatim to every app-owned sink the debug console reads.
     *  The message is never wrapped, nested, or concatenated into an existing diagnostic. */
    private static void recordFatal(Context ctx, LogRecord r, Kind kind) {
        if (ctx == null || r == null || r.message == null || r.message.length() == 0) return;
        String exact = r.message;
        if (exact.equals(lastRecordedError)) return; // suppress repeats of the identical record
        lastRecordedError = exact;
        appendOwnFile(LauncherLog.file(ctx), exact);
        appendOwnFile(LauncherLog.gameFile(ctx), exact);
        try {
            org.json.JSONObject o = CrossProcessFlags.read(ctx, CrossProcessFlags.SESSION_FILE);
            if (o.length() > 0) {
                o.put("nativeError", exact);
                o.put("lastNativeStage", lastNativeStageLine(ctx));
                CrossProcessFlags.write(ctx, CrossProcessFlags.SESSION_FILE, o);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void recordDiagnostic(Context ctx, String text) {
        if (ctx == null || text == null) return;
        appendOwnFile(LauncherLog.file(ctx), text);
        appendOwnFile(LauncherLog.gameFile(ctx), text);
    }

    /** App-owned append with the same half-file rotation policy as LauncherLog. */
    private static void appendOwnFile(File f, String text) {
        if (f == null || text == null) return;
        try {
            synchronized (LOCK) {
                File parent = f.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                byte[] bytes = (text + "\n").getBytes("UTF-8");
                if (f.length() + bytes.length > MAX_OWN_FILE_BYTES) {
                    byte[] tail = readTail(f, (int) (MAX_OWN_FILE_BYTES / 2L));
                    FileOutputStream trim = new FileOutputStream(f, false);
                    try {
                        trim.write(tail);
                    } finally {
                        trim.close();
                    }
                }
                FileOutputStream out = new FileOutputStream(f, true);
                try {
                    out.write(bytes);
                } finally {
                    out.close();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static String trimForReport(String s) {
        if (s == null) return "";
        String t = s.trim().replace('\r', ' ').replace('\n', ' ');
        return t.length() > 300 ? t.substring(0, 300) : t;
    }

    private static byte[] readTail(File f, int limit) {
        try {
            java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "r");
            try {
                long len = raf.length();
                int start = (int) Math.max(0L, len - limit);
                raf.seek(start);
                byte[] buf = new byte[(int) (len - start)];
                raf.readFully(buf);
                return buf;
            } finally {
                raf.close();
            }
        } catch (Throwable t) {
            return new byte[0];
        }
    }

    private static LogRecord parseRecord(String line) {
        if (line == null) return null;
        Matcher m = RECORD.matcher(line);
        if (!m.matches()) return null;
        try {
            return new LogRecord(m.group(1), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3)), m.group(4).charAt(0),
                    m.group(5).trim(), m.group(6));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void updateStages(String text) {
        if (text == null) return;
        String[] lines = text.split("\n");
        for (String line : lines) {
            Stage stage = parseStageEvent(line);
            if (stage == null) continue;
            synchronized (STAGES) {
                stage.seq = ++stageSeq;
                STAGES.put(stage.id, stage);
            }
        }
    }

    private static Stage parseStageEvent(String line) {
        if (line == null) return null;
        Matcher m = STAGE_EVENT.matcher(line.trim());
        if (!m.matches()) return null;
        String id = m.group(1);
        if (!STAGE_IDS.contains(id)) return null;
        String status = m.group(2);
        String timestamp = m.group(3);
        if (status.length() == 0 || timestamp.length() == 0) return null;
        return new Stage(id, timestamp, status, m.group(4));
    }

    private static final class Stage {
        final String id;
        final String timestamp;
        final String status;
        final String message;
        long seq;

        Stage(String id, String timestamp, String status, String message) {
            this.id = id;
            this.timestamp = timestamp;
            this.status = status;
            this.message = message;
        }

        String report() {
            return "id=" + id + " status=" + status + " timestamp=" + timestamp
                    + " message=" + trimForReport(message);
        }
    }

    private static final class LogRecord {
        final String timestamp;
        final int pid;
        final int tid;
        final char priority;
        final String tag;
        String message;

        LogRecord(String timestamp, int pid, int tid, char priority, String tag, String message) {
            this.timestamp = timestamp;
            this.pid = pid;
            this.tid = tid;
            this.priority = priority;
            this.tag = tag;
            this.message = message;
        }
    }

    private static final class ReaderTask implements Runnable {
        private final Context ctx;
        private volatile boolean stop;
        private volatile Process proc;

        ReaderTask(Context ctx) { this.ctx = ctx; }

        void requestStop() {
            stop = true;
            Process p = proc;
            if (p != null) p.destroy();
        }

        @Override
        public void run() {
            BufferedReader reader = null;
            try {
                // -T <epoch-seconds>: only records from THIS capture start onwards;
                // plain "logcat" replays previous launches' backlog (stale crash
                // lines then poison GameActivity's boot/fatal tracking).
                proc = Runtime.getRuntime().exec(new String[] {
                        "logcat", "-v", "threadtime", "-T", String.valueOf(System.currentTimeMillis() / 1000L) });
                reader = new BufferedReader(new InputStreamReader(proc.getInputStream()));
                LogRecord pending = null;
                String line;
                while (!stop && (line = reader.readLine()) != null) {
                    // Bound only the stream copy; classified error text is written verbatim.
                    append(line.length() > STREAM_LINE_LIMIT ? line.substring(0, STREAM_LINE_LIMIT) : line);
                    LogRecord rec = parseRecord(line);
                    if (rec != null) {
                        if (pending != null) process(pending);
                        pending = rec;
                    } else if (pending != null) {
                        // logcat continuation line: keep the original message text intact.
                        pending.message = pending.message + "\n" + line;
                    }
                }
                if (pending != null) process(pending);
            } catch (Throwable ignored) {
            } finally {
                if (reader != null) {
                    try { reader.close(); } catch (Throwable ignored) {}
                }
                Process p = proc;
                if (p != null) p.destroy();
                synchronized (LOCK) {
                    if (running == this) running = null;
                }
            }
        }

        private int fatalPid = -1;
        private int fatalLinesLeft = 0;

        /** logcat prints each line of an AndroidRuntime crash as its own record; the classifier only
         *  keeps the first one ("FATAL EXCEPTION: main"), so the stack trace was being lost.
         *  Keep the following lines of the same crash (up to 90) in the launcher/game logs. */
        private void captureAndroidFatalStack(LogRecord rec) {
            if (!"AndroidRuntime".equals(rec.tag)) return;
            String msg = rec.message == null ? "" : rec.message;
            if (msg.startsWith("FATAL EXCEPTION")) {
                String key = "[ANDROID_FATAL] " + rec.timestamp + " pid=" + rec.pid;
                try {
                    String tail = new String(readTail(LauncherLog.gameFile(ctx), 262144), "UTF-8");
                    if (tail.contains(key)) { fatalPid = -1; fatalLinesLeft = 0; return; }
                } catch (Throwable ignored) {
                }
                fatalPid = rec.pid;
                fatalLinesLeft = 90;
                recordDiagnostic(ctx, key + " " + msg);
                return;
            }
            if (rec.pid == fatalPid && fatalLinesLeft > 0) {
                fatalLinesLeft--;
                recordDiagnostic(ctx, "[ANDROID_FATAL]   " + msg);
            }
        }

        private void process(LogRecord rec) {
            updateStages(rec.message);
            if (SELF_TAGS.contains(rec.tag)) return;
            captureAndroidFatalStack(rec);
            inspectGameExit(ctx, rec, false);
            Kind kind = classify(rec);
            if (kind != null) recordFatal(ctx, rec, kind);
        }

        private void append(String line) {
            appendOwnFile(file(ctx), line);
        }
    }
}
