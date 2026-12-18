package site.minevex.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import net.kdt.pojavlaunch.Logger;
import net.kdt.pojavlaunch.LwjglGlfwKeycode;
import net.kdt.pojavlaunch.utils.JREUtils;

import org.lwjgl.glfw.CallbackBridge;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Standalone native Minecraft Java Edition runtime & customizable on-screen keybinds activity.
 * Runs in isolated :game process with a live animated loading overlay so players always know
 * exact JVM boot progress and live logs before the first Minecraft frame appears.
 */
public final class GameActivity extends Activity implements SurfaceHolder.Callback, TextureView.SurfaceTextureListener, CallbackBridge.GrabListener {
    public static final String EXTRA_LAUNCH_SPEC = "minevex_launch_spec";
    private static final String PREFS_KEYS = "minevex_keybinds_v1";
    // Dedicated UI prefs so logo placement is shared across profiles and survives rotation.
    private static final String PREFS_UI = "minevex_game_ui_v1";

    private MinecraftInstaller.LaunchSpec spec;
    private SharedPreferences keyPrefs;
    private SharedPreferences uiPrefs;
    private Handler mainHandler;
    private ControlEditor editor;

    // Every launch-ownership transition goes through LAUNCH_LOCK so a duplicate activity or
    // a repeated surface callback can never observe a half-updated flag pair.
    private static final Object LAUNCH_LOCK = new Object();
    private static volatile boolean instanceAlive = false;
    // Shared across instances in the :game process: a second activity must never start a
    // second in-process JVM while the first JVM thread is still alive.
    private static volatile boolean jvmThreadStarted = false;
    // Safe static bridge target: the JVM boot thread reports real stage/JLI signals here
    // without holding a strong reference to the activity (no leak across restarts).
    private static volatile java.lang.ref.WeakReference<GameActivity> activeActivityRef = null;
    private static volatile Thread jvmBootThread = null;
    private boolean owner = false;

    private View gameSurfaceView;
    private Surface activeSurface;
    private boolean usingAsyncTextureSurface = false;
    private float detectedMaxRefreshRateHz = 60f;
    private int detectedBestDisplayModeId = 0;
    private String detectedDisplayModesSummary = "";
    private final Object surfaceLock = new Object();
    private int lastBufferW = 0;
    private int lastBufferH = 0;
    private SurfaceTexture activeSurfaceTexture;
    private android.view.SurfaceHolder activeHolder;
    private final int[] chromeLoc = new int[2];
    private final int[] rootLoc = new int[2];
    private final int[] surfLoc = new int[2];
    private String launchSessionId = "";
    private String initializationId = "";
    private volatile boolean jvmStarted = false;
    private volatile boolean firstGameFrameRendered = false;
    private boolean fatalFrameGuard = false;
    private int surfaceUpdateCount = 0;
    // Diagnostic-only timing anchors. They never affect launch flow, only the lines written
    // to latest.log so a silent native death can be located by its last recorded stage.
    private long onCreateStartNano = 0L;
    private volatile boolean surfaceCallbackSeen = false;
    // Resume recovery: set when the surface was destroyed while the JVM is live
    // (full native window rebind needed) or when we were paused while live
    // (resize kick needed). Claimed exactly once by whichever path runs first
    // (surface callback or window-focus kick) so a return never rebinds twice.
    private volatile boolean surfaceDestroyedWhileLive = false;
    private volatile boolean resumeKickPending = false;
    private String lastLoggedDisplayKey = "";

    private FrameLayout overlayRoot;
    private FrameLayout gameStage;
    private int cutoutLeft = 0;
    private int cutoutTop = 0;
    private int cutoutRight = 0;
    private int cutoutBottom = 0;
    private int mouseSpeedPct = 100;
    private FrameLayout controlsLayer;
    private FrameLayout logOverlay;
    private TextView logTextView;
    private TextView logHeaderTitle;
    private ScrollView logScrollView;
    private boolean logPollScheduled = false;
    private long lastMcLogLen = -1L;
    private long lastMcLogMod = -1L;
    private TextView editModeBtn;
    private TextView hideHudBtn;
    private TextView mouseModeBtn;
    private boolean mouseScaleExpanded = false;
    private boolean touchModeExpanded = false;

    // Custom virtual mouse cursor (touchpad mode in menus/inventory)
    private VirtualMouseView virtualMouseView;
    private boolean virtualMouseEnabled = true;
    private float virtualMouseX = -1f;
    private float virtualMouseY = -1f;

    // Hardware USB / Bluetooth Keyboard & Mouse state (auto capture & raw look + native PC arrow pointer)
    private boolean hardwareMouseDetected = false;
    private int wheelEventsSeen = 0;
    private long lastWheelDiagMs = 0L;
    private int lastHwMouseButtons = 0;
    private android.view.PointerIcon pcArrowPointerIcon;
    private android.view.PointerIcon hiddenPointerIcon;

    // Input mode flags shared with the launcher process. Touch OFF means mouse/keyboard only.
    private volatile boolean touchScreenEnabled = true;
    /** 0 = both, 1 = hotbar taps only, 2 = hit/place gestures only. */
    private volatile int touchGestureMode = 0;
    private volatile boolean gyroEnabled = false;
    private volatile float gyroSensitivity = 1.0f;
    private volatile boolean gyroInverted = false;
    private android.hardware.SensorManager gyroSensorManager;
    private android.hardware.Sensor gyroSensor;
    private GyroSensorListener gyroSensorListener;
    private long gyroLastTimestampNs = 0L;

    // On-screen Hotbar 1-9 direct multi-touch router state
    private LinearLayout hotbarView;
    private final TextView[] hotbarSlots = new TextView[9];
    private final int[] hotbarLoc = new int[2];
    private int hotbarPointerId = -1;
    private int hotbarActiveSlot = -1;
    private int hotbarSelectedSlot = 0;
    private Runnable hotbarReleaseTask;
    private int hotbarPendingReleaseKey = -1;
    private int cachedMcGuiScaleOpt = 0;
    private long lastGuiScaleCheckMs = 0L;

    // Direct native Android keyboard bridge (streams keystrokes directly into Minecraft chat/UI)
    private DirectKeyboardEditText directKeyboardInput;
    private View chatPreviewBox;
    private TextView chatPreviewText;
    private ViewTreeObserver.OnGlobalLayoutListener chatKeyboardLayoutListener;
    private final StringBuilder chatDraft = new StringBuilder();

    // Floating launcher button + compact in-game settings sheet
    private View logoBtn;
    private float logoNormX = 0.02f;
    private float logoNormY = 0.02f;
    private FrameLayout settingsScrim;
    private FrameLayout settingsSheet;
    private LinearLayout settingsBody;
    private View settingsHudToggleRow;
    private boolean logoDragging = false;
    private boolean logoMoved = false;
    private float logoDownRawX = 0f;
    private float logoDownRawY = 0f;
    private float logoDownX = 0f;
    private float logoDownY = 0f;

    // Live Loading Overlay views
    private FrameLayout bootOverlay;
    private TextView bootStageText;
    private TextView bootMetaText;
    private TextView bootLogLineText;
    private TextView bootPercentText;
    private ProgressBar bootProgressBar;
    private int bootProgressPct = 10;
    private int bootTickCount = 0;
    private long bootLogFileSeenLen = 0L;
    private final StringBuilder incompatDetail = new StringBuilder();
    private long bootStartMs = 0L;
    // Freshness anchor for the 120s watchdog: a live log line means boot is still making progress.
    private volatile long lastLogAtMs = 0L;
    private boolean timerActive = false;
    private boolean jvmLaunchSeen = false;
    private boolean bootWatchdogShown = false;
    // One-shot boot milestones fed by the existing LiveLogListener -> appendLogLine path.
    private boolean milestoneJvmCreated = false;
    private boolean milestoneMainClassInvoked = false;
    private boolean milestoneInitStarted = false;
    private boolean milestoneInitCompleted = false;
    // Additional literal milestone lines; each is emitted only after its own log pattern matches.
    private boolean milestoneJniCreateSeen = false;
    private boolean milestoneFabricInitSeen = false;
    private boolean milestoneMinecraftInitSeen = false;

    private boolean editMode = false;
    private boolean hudHidden = false;

    private final StringBuilder logBuffer = new StringBuilder();
    // Main-thread snapshot of the newest log lines. Volatile so the JVM boot thread can read
    // it when a failure marker must include the log tail already available.
    private volatile String recentLogTail = "";
    // Snapshot at boot onset so a fatal line arriving before the first UI log line still
    // yields an accurate failure stage instead of an empty tail.
    private volatile String bootOnsetLogTail = "";
    // Last stage that actually completed: updated only by real JREUtils.trace stage lines and
    // log patterns, never by a failure label written on top of the boot overlay.
    private volatile String lastBootStage = "Starting ARM64 OpenJDK 21 runtime...";
    private boolean fatalMarkerWritten = false;
    private final List<View> draggableKeys = new ArrayList<View>();

    // Touch camera / cursor state
    private int activePointerId = -1;
    private float downX = 0f;
    private float downY = 0f;
    private float lastX = 0f;
    private float lastY = 0f;
    private boolean movedSignificantly = false;
    private long downTimeMs = 0L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        onCreateStartNano = System.nanoTime();
        LauncherLog.setContext(this, "game");
        GameLogCapture.start(this);
        LauncherLog.appendGame(this, "STAGE", "onCreate entered; starting native log capture; mem=" + LauncherLog.memoryInfo(this));
        boolean duplicate;
        synchronized (LAUNCH_LOCK) {
            duplicate = instanceAlive || jvmThreadStarted;
            if (!duplicate) {
                instanceAlive = true;
                owner = true;
                activeActivityRef = new java.lang.ref.WeakReference<GameActivity>(this);
            }
        }
        if (duplicate) {
            LauncherLog.append(this, "GAME", "Duplicate GameActivity onCreate ignored");
            // A second PLAY tap while the previous session is still alive must land
            // on the actual game, not bounce silently back to the launcher. If the
            // owner activity is still usable, bring its task to the front; if it is
            // finishing (clean exit shutdown in progress), say so instead of a
            // silent bounce that looks like a stuck launching screen on retry.
            GameActivity existing = activeActivityRef != null ? activeActivityRef.get() : null;
            if (existing != null && existing != this && !existing.isDestroyed() && !existing.isFinishing()) {
                try {
                    android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
                    if (am != null) am.moveTaskToFront(existing.getTaskId(), 0);
                } catch (Throwable ignored) {}
            } else {
                try {
                    android.widget.Toast.makeText(this, "Game is closing, tap Play again in a moment", android.widget.Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {}
            }
            finish();
            return;
        }
        launchSessionId = java.util.UUID.randomUUID().toString().substring(0, 8);
        initializationId = java.util.UUID.randomUUID().toString().substring(0, 8);
        JREUtils.setLaunchIds(launchSessionId, initializationId);
        LauncherLog.append(this, "GAME", "Activity created session=" + launchSessionId + " init=" + initializationId);
        SafetyGuard.installCrashHandler(this);
        String tamperErr = RustFastEngine.verifyAppIntegrity(this);
        if (tamperErr != null) {
            LauncherLog.appendGame(this, "SECURITY", "Blocked tampered APK in :game: " + tamperErr);
            releaseInstanceOwnership();
            finish();
            return;
        }
        LauncherLog.appendGame(this, "STAGE", "before configureFullscreen");
        configureFullscreen();
        // Sustained performance is opt-in via the Best Startup preset only: it
        // keeps clocks boosted for smoothness even though the device heats up
        // faster (the preset trade-off the player asked for). Every other
        // preset leaves DVFS to the system, which avoids worse mid-session
        // thermal-throttle drops on Mali devices. The panel refresh votes
        // below are untouched in all modes (no 60 Hz cap regression).
        try {
            if (spec != null && "best".equals(spec.preset) && Build.VERSION.SDK_INT >= 24 && getWindow() != null) {
                getWindow().setSustainedPerformanceMode(true);
            }
        } catch (Throwable ignored) {}
        mainHandler = new Handler(Looper.getMainLooper());
        keyPrefs = getSharedPreferences(PREFS_KEYS, Context.MODE_PRIVATE);
        uiPrefs = getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE);
        logoNormX = uiPrefs.getFloat("logo_nx", 0.02f);
        logoNormY = uiPrefs.getFloat("logo_ny", 0.02f);
        logoNormX = Math.max(0f, Math.min(1f, logoNormX));
        logoNormY = Math.max(0f, Math.min(1f, logoNormY));
        LauncherLog.appendGame(this, "STAGE", "before CallbackBridge.setAppContext (libpojavexec load)");
        CallbackBridge.setAppContext(this);
        LauncherLog.appendGame(this, "STAGE", "after CallbackBridge.setAppContext nativeLoaded=" + CallbackBridge.isNativeLoaded());
        if (!CallbackBridge.isNativeLoaded()) {
            String abi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) ? Build.SUPPORTED_ABIS[0] : "unknown";
            LauncherLog.appendGame(this, "GAME_ERROR", "Native engine load failed: " + CallbackBridge.getLoadError());
            releaseInstanceOwnership();
            writeFailureMarker("NATIVE_BOOT_FAILURE", "Native engine load failed", -1);
            showCrashDiagnostics(
                "Native Engine Load Failed (" + abi + ")",
                "Could not load libpojavexec.so: " + CallbackBridge.getLoadError()
            );
            return;
        }
        LauncherLog.append(this, "GAME", "Native library loaded");
        // nativeSetUseInputStackQueue is an optional input optimisation. A native fault inside
        // it is not catchable by Java and killed the process before any boot log was written.
        LauncherLog.appendGame(this, "STAGE", "skipping optional nativeSetUseInputStackQueue");
        CallbackBridge.addGrabListener(this);

        LauncherLog.appendGame(this, "STAGE", "before reading launch spec");
        long specStartNano = System.nanoTime();
        String specPath = getIntent().getStringExtra(EXTRA_LAUNCH_SPEC);
        try {
            String rawSpec;
            if (specPath != null && specPath.startsWith("/")) {
                java.io.FileInputStream fis = new java.io.FileInputStream(new File(specPath));
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = fis.read(b)) != -1) bos.write(b, 0, n);
                fis.close();
                rawSpec = new String(bos.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
            } else {
                rawSpec = specPath;
            }
            spec = MinecraftInstaller.LaunchSpec.fromJson(rawSpec);
            // Always overlay the latest persisted CrossProcessFlags mouse settings so updates/restarts
            // and rapid relaunches never revert the player's saved mouse move scale or cursor size.
            if (spec != null) {
                int savedMove = CrossProcessFlags.getInt(this, CrossProcessFlags.KEY_MOUSE_MOVE_SCALE, spec.mouseMoveScalePct);
                int savedSize = CrossProcessFlags.getInt(this, CrossProcessFlags.KEY_CURSOR_SIZE, spec.cursorSizePct);
                spec.mouseMoveScalePct = Math.max(30, Math.min(200, savedMove));
                spec.cursorSizePct = Math.max(30, Math.min(200, savedSize));
            }
            touchScreenEnabled = CrossProcessFlags.getBoolean(this, CrossProcessFlags.KEY_TOUCH_SUPPORT, true);
            mouseSpeedPct = Math.max(1, Math.min(600, CrossProcessFlags.getInt(this, CrossProcessFlags.KEY_MOUSE_SPEED, 100)));
            CallbackBridge.setInputBlocked(!touchScreenEnabled);
            gyroEnabled = CrossProcessFlags.getBoolean(this, CrossProcessFlags.KEY_GYRO_SUPPORT, false);
            gyroSensitivity = Math.max(0.25f, Math.min(3.0f,
                    CrossProcessFlags.getInt(this, CrossProcessFlags.KEY_GYRO_SENSITIVITY, 100) / 100f));
            gyroInverted = CrossProcessFlags.getBoolean(this, CrossProcessFlags.KEY_GYRO_INVERT, false);
            LauncherLog.appendStage(this, "STAGE", specStartNano, "Launch spec parsed");
        } catch (Exception e) {
            LauncherLog.appendStage(this, "GAME_ERROR", specStartNano,
                    "Launch spec parse failed " + e.getClass().getName() + ": " + e.getMessage());
            LauncherLog.appendGame(this, "GAME_ERROR", "Invalid launch spec: " + e.toString());
            releaseInstanceOwnership();
            writeFailureMarker("ERROR", "Invalid launch spec", -1);
            showCrashDiagnostics("Invalid Launch Configuration", e.getMessage() != null ? e.getMessage() : e.toString());
            return;
        }

        LauncherLog.appendGame(this, "STAGE", "after spec parsed; before JREUtils static init (ByteHook/exithook)");
        File logFile = new File(spec.gameDir, "latest_minevex.log");
        File traceFile = new File(getFilesDir(), "last_launch_trace.log");
        try {
            if (traceFile.exists()) traceFile.delete();
        } catch (Throwable ignored) {}
        LauncherLog.append(this, "STAGE", "before JREUtils.setTraceLogFile");
        try {
            JREUtils.setTraceLogFile(traceFile);
            LauncherLog.append(this, "STAGE", "after JREUtils.setTraceLogFile result=ok");
        } catch (Throwable t) {
            String detail = "JREUtils.setTraceLogFile failed " + t.getClass().getName()
                    + ": " + (t.getMessage() != null ? t.getMessage() : "")
                    + " :: " + android.util.Log.getStackTraceString(t) + " result=failed";
            LauncherLog.append(this, "STAGE", detail);
            LauncherLog.appendGame(this, "STAGE", detail);
            throw t;
        }
        LauncherLog.appendGame(this, "STAGE", "after JREUtils static init");
        LauncherLog.append(this, "GAME", "GameActivity onCreate spec=" + specPath
                + " mc=" + spec.mcVersion + " loader=" + spec.loader + " renderer=" + spec.renderer
                + " heap=" + spec.heapMb + " jre=" + spec.jreHome);
        writeSessionMarker("RUNNING", "GameActivity.onCreate", 0);
        long traceSetupStartNano = System.nanoTime();
        JREUtils.trace("=== Minevex Client Android Debug Trace ===");
        JREUtils.trace("Device: " + Build.MANUFACTURER + " " + Build.MODEL + " (Android " + Build.VERSION.RELEASE + " / SDK " + Build.VERSION.SDK_INT + ")");
        JREUtils.trace("ABIs: " + (Build.SUPPORTED_ABIS != null ? TextUtils.join(", ", Build.SUPPORTED_ABIS) : "unknown"));
        JREUtils.trace("Profile: MC " + spec.mcVersion + " (" + spec.loader + ") | MainClass: " + spec.mainClass);
        JREUtils.trace("Renderer: " + spec.renderer + " | Heap: " + spec.heapMb + "MB | RenderScale: " + spec.renderScalePct + "%");
        JREUtils.trace("GameDir: " + spec.gameDir);
        File modsDir = new File(spec.gameDir, "mods");
        if (modsDir.isDirectory()) {
            File[] modFiles = modsDir.listFiles();
            StringBuilder modList = new StringBuilder();
            int count = 0;
            if (modFiles != null) {
                for (int i = 0; i < modFiles.length; i++) {
                    if (modFiles[i].isFile() && modFiles[i].getName().endsWith(".jar")) {
                        if (count > 0) modList.append(", ");
                        modList.append(modFiles[i].getName());
                        count++;
                    }
                }
            }
            JREUtils.trace("Active Mods (" + count + "): " + (count > 0 ? modList.toString() : "none"));
        }
        // Native Logger_begin opens this path with O_WRONLY | O_TRUNC and no O_CREAT,
        // so both the parent directory and the file must exist before Logger.begin.
        File logAbs = logFile.getAbsoluteFile();
        File logParent = logAbs.getParentFile();
        if (logParent != null && !logParent.isDirectory()) {
            boolean dirCreated = logParent.mkdirs();
            if (!dirCreated || !logParent.isDirectory()) {
                LauncherLog.append(this, "GAME_ERROR", "[Minevex] log parent mkdirs failed path="
                        + logParent.getAbsolutePath() + " result=" + dirCreated);
            }
        }
        if (!logAbs.exists()) {
            try {
                boolean fileCreated = logAbs.createNewFile();
                if (!fileCreated || !logAbs.exists()) {
                    LauncherLog.append(this, "GAME_ERROR", "[Minevex] log createNewFile failed path="
                            + logAbs.getAbsolutePath() + " result=" + fileCreated);
                }
            } catch (java.io.IOException e) {
                LauncherLog.append(this, "GAME_ERROR", "[Minevex] log createNewFile failed path="
                        + logAbs.getAbsolutePath() + " error=" + e.toString());
            }
        }
        try {
            Logger.begin(logFile.getAbsolutePath());
            Logger.setLogListener(new LiveLogListener(this));
        } catch (Throwable t) {
            String detail = "[Minevex WARN] Logger.begin failed: " + t.toString();
            JREUtils.trace(detail);
            LauncherLog.append(this, "GAME_ERROR", detail);
        }
        LauncherLog.appendStage(this, "STAGE", traceSetupStartNano,
                "Trace and log listener setup completed");

        refreshPcPointerIcons();
        overlayRoot = new FrameLayout(this) {
            @Override
            public android.view.PointerIcon onResolvePointerIcon(MotionEvent event, int pointerIndex) {
                if (Build.VERSION.SDK_INT >= 24) {
                    boolean hide = CallbackBridge.isGrabbing() && !editMode
                            && (bootOverlay == null || bootOverlay.getVisibility() != View.VISIBLE);
                    if (hide && hiddenPointerIcon != null) return hiddenPointerIcon;
                    if (pcArrowPointerIcon != null) return pcArrowPointerIcon;
                }
                return super.onResolvePointerIcon(event, pointerIndex);
            }
        };
        overlayRoot.setBackgroundColor(Color.BLACK);
        overlayRoot.setMotionEventSplittingEnabled(true);
        overlayRoot.setClipChildren(false);
        overlayRoot.setClipToPadding(false);
        if (Build.VERSION.SDK_INT >= 28) {
            overlayRoot.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets insets) {
                    try {
                        android.view.DisplayCutout dc = insets != null ? insets.getDisplayCutout() : null;
                        if (dc != null) {
                            int l = Math.max(0, dc.getSafeInsetLeft());
                            int t = Math.max(0, dc.getSafeInsetTop());
                            int r = Math.max(0, dc.getSafeInsetRight());
                            int b = Math.max(0, dc.getSafeInsetBottom());
                            if (l != cutoutLeft || t != cutoutTop || r != cutoutRight || b != cutoutBottom) {
                                cutoutLeft = l;
                                cutoutTop = t;
                                cutoutRight = r;
                                cutoutBottom = b;
                                applyFullscreenStageInsets();
                            }
                        }
                    } catch (Throwable ignored) {}
                    return insets;
                }
            });
        }
        applyPcPointerIconToViews(false);

        // Playable stage inside pure-black overlayRoot: edge-to-edge in fullscreen, or safely inset
        // with pure-black side cutout bars when fullscreen is OFF (keeping controls/touch accurate).
        gameStage = new FrameLayout(this);
        gameStage.setBackgroundColor(Color.BLACK);
        gameStage.setMotionEventSplittingEnabled(true);
        gameStage.setClipChildren(true);
        gameStage.setClipToPadding(true);
        overlayRoot.addView(gameStage, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // 1. Game Viewport: Direct-Scanout SurfaceView (default) bypasses HWUI Choreographer 60Hz VSync blocking
        // and pairs with Surface.setFrameRate(maxHz) + Android 15 View.setRequestedFrameRate(maxHz) for true 90/120Hz+ Unlimited FPS.
        usingAsyncTextureSurface = spec != null && spec.asyncSurface;
        if (usingAsyncTextureSurface) {
            TextureView tv = new TextureView(this) {
                @Override
                public android.view.PointerIcon onResolvePointerIcon(MotionEvent event, int pointerIndex) {
                    if (Build.VERSION.SDK_INT >= 24) {
                        boolean hide = CallbackBridge.isGrabbing() && !editMode
                                && (bootOverlay == null || bootOverlay.getVisibility() != View.VISIBLE);
                        if (hide && hiddenPointerIcon != null) return hiddenPointerIcon;
                        if (pcArrowPointerIcon != null) return pcArrowPointerIcon;
                    }
                    return super.onResolvePointerIcon(event, pointerIndex);
                }
            };
            tv.setOpaque(true);
            tv.setSurfaceTextureListener(this);
            tv.setOnTouchListener(new SurfaceTouchListener(this));
            gameSurfaceView = tv;
        } else {
            SurfaceView sv = new SurfaceView(this) {
                @Override
                public android.view.PointerIcon onResolvePointerIcon(MotionEvent event, int pointerIndex) {
                    if (Build.VERSION.SDK_INT >= 24) {
                        boolean hide = CallbackBridge.isGrabbing() && !editMode
                                && (bootOverlay == null || bootOverlay.getVisibility() != View.VISIBLE);
                        if (hide && hiddenPointerIcon != null) return hiddenPointerIcon;
                        if (pcArrowPointerIcon != null) return pcArrowPointerIcon;
                    }
                    return super.onResolvePointerIcon(event, pointerIndex);
                }
            };
            sv.getHolder().setFormat(android.graphics.PixelFormat.OPAQUE);
            sv.setZOrderMediaOverlay(false);
            sv.getHolder().addCallback(this);
            sv.setOnTouchListener(new SurfaceTouchListener(this));
            gameSurfaceView = sv;
        }
        gameSurfaceView.setFocusable(true);
        gameSurfaceView.setFocusableInTouchMode(true);
        if (Build.VERSION.SDK_INT >= 26) {
            gameSurfaceView.setDefaultFocusHighlightEnabled(false);
            attachHardwareMouseCapture(gameSurfaceView);
        }
        applyPcPointerIconToViews(false);
        gameStage.addView(gameSurfaceView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // 2. Customizable On-Screen Touch Keybind Controls Layer (clipped cleanly to gameStage)
        controlsLayer = new FrameLayout(this);
        controlsLayer.setMotionEventSplittingEnabled(true);
        controlsLayer.setClipChildren(true);
        controlsLayer.setClipToPadding(true);
        gameStage.addView(controlsLayer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        buildDefaultKeybinds();
        overlayRoot.post(new Runnable() {
            @Override public void run() {
                updateEdgeGestureExclusion();
                applyFullscreenStageInsets();
            }
        });

        // 2b. Custom Virtual Mouse Cursor (floats inside gameStage directly over gameSurfaceView)
        virtualMouseView = new VirtualMouseView(this);
        virtualMouseView.setVisibility(View.GONE);
        if (Build.VERSION.SDK_INT >= 21) {
            float mouseZ = UiKit.dp(this, 32);
            virtualMouseView.setElevation(mouseZ);
            virtualMouseView.setTranslationZ(mouseZ);
        }
        gameStage.addView(virtualMouseView, new FrameLayout.LayoutParams(
            UiKit.dp(this, 24), UiKit.dp(this, 24), Gravity.TOP | Gravity.START
        ));
        // Apply the saved cursor size now, not only after the slider is touched.
        applyCursorSize();

        // 2c. Direct native keyboard sink (zero popup dialog — streams straight into Minecraft chat/inputs)
        directKeyboardInput = new DirectKeyboardEditText(this);
        gameStage.addView(directKeyboardInput, new FrameLayout.LayoutParams(
            1, 1, Gravity.TOP | Gravity.START
        ));
        buildChatPreview();

        // 3. Live Animated Minecraft Boot & Loading Overlay (visible until first GL frame renders)
        buildBootLoadingOverlay();

        // 4. One compact draggable Minevex logo button (hidden until loading overlay dismisses)
        buildFloatingLogoButton();
        if (logoBtn != null) logoBtn.setVisibility(View.GONE);

        // 5. Collapsible Real-Time JVM Log Drawer
        buildLogDrawer();

        long setContentViewStartNano = System.nanoTime();
        LauncherLog.append(this, "STAGE", "setContentView entered");
        // Do not let a vendor layer mark the game window secure. FLAG_SECURE makes
        // MediaProjection based recorders and TikTok Live refuse the capture.
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable ignored) {}
        setContentView(overlayRoot);
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    new android.window.OnBackInvokedCallback() {
                        @Override public void onBackInvoked() {
                            onBackPressed();
                        }
                    }
                );
            } catch (Throwable ignored) {}
        }
        LauncherLog.appendStage(this, "STAGE", setContentViewStartNano, "setContentView completed");
        // Record the real window mode. MIUI/HyperOS can force a landscape app into a freeform
        // floating window, which screen recorders and TikTok Live capture as black.
        // resizeableActivity=false in the manifest asks the system not to do that.
        try {
            boolean multi = Build.VERSION.SDK_INT >= 24 && isInMultiWindowMode();
            android.view.WindowManager.LayoutParams wa = getWindow().getAttributes();
            LauncherLog.append(this, "FPS_DIAG", "Window mode: multiWindow=" + multi
                + " type=" + wa.type + " flags=0x" + Integer.toHexString(wa.flags)
                + " surface=" + (usingAsyncTextureSurface ? "AsyncTextureView" : "DirectSurfaceView"));
        } catch (Throwable ignored) {}
        // Parent size is known only after the first layout pass; place the saved logo spot.
        if (logoBtn != null) logoBtn.post(new PositionLogoRunnable(this));

        // Start elapsed boot ticker so player always sees live running progress
        bootStartMs = System.currentTimeMillis();
        timerActive = true;
        mainHandler.postDelayed(new BootTimerRunnable(this), 500);
        // Diagnostic only: no dialog, marker or state change. A missing surface callback is
        // otherwise indistinguishable from a silent native death in latest.log.
        mainHandler.postDelayed(new SurfaceTimeoutRunnable(this), 5000L);
    }

    private void buildBootLoadingOverlay() {
        bootOverlay = new FrameLayout(this);
        bootOverlay.setBackgroundColor(0xF4090E1A);
        bootOverlay.setClickable(true);

        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int cardW = Math.min(UiKit.dp(this, 300), (int) (dm.widthPixels * 0.78f));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.rounded(this, 0xF00B1020, UiKit.ACCENT, 12));
        card.setClipToOutline(true);
        int pad = UiKit.dp(this, 12);
        card.setPadding(pad, 0, pad, UiKit.dp(this, 10));

        // Subtle brand accent across the top edge of the launcher card.
        View accent = new View(this);
        accent.setBackgroundColor(UiKit.ACCENT);
        card.addView(accent, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 2)));

        // Compact header: logo tile, title hierarchy and live spinner.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 8));

        FrameLayout logoBox = new FrameLayout(this);
        logoBox.setBackground(UiKit.rounded(this, 0x33220F3A, UiKit.ACCENT, 8));
        int box = UiKit.dp(this, 32);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.minevex_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int lp = UiKit.dp(this, 5);
        logo.setPadding(lp, lp, lp, lp);
        logoBox.addView(logo, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        header.addView(logoBox, new LinearLayout.LayoutParams(box, box));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView eyebrow = UiKit.text(this, "Minevex Client", 8.5f, UiKit.ACCENT_LIGHT, true);
        eyebrow.setLetterSpacing(0.14f);
        titles.addView(eyebrow);
        titles.addView(UiKit.text(this, "Launching game", 13.5f, UiKit.TEXT, true));
        bootMetaText = UiKit.text(this,
            "MC " + spec.mcVersion + " (" + spec.loader + ") · 00:00 · " + bootProgressPct + "%",
            9.5f, UiKit.MUTED, false);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = UiKit.dp(this, 1);
        titles.addView(bootMetaText, metaLp);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.leftMargin = UiKit.dp(this, 9);
        header.addView(titles, titleLp);

        ProgressBar spinner = new ProgressBar(this);
        if (Build.VERSION.SDK_INT >= 21) {
            spinner.setIndeterminateTintList(ColorStateList.valueOf(UiKit.ACCENT_LIGHT));
        }
        header.addView(spinner, new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18)));
        card.addView(header, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View divider = new View(this);
        divider.setBackgroundColor(UiKit.BORDER);
        card.addView(divider, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 1));

        LinearLayout stageRow = new LinearLayout(this);
        stageRow.setOrientation(LinearLayout.HORIZONTAL);
        stageRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.topMargin = UiKit.dp(this, 8);
        bootStageText = UiKit.text(this, "Starting OpenJDK 21...", 11f, UiKit.TEXT, true);
        bootStageText.setSingleLine(true);
        bootStageText.setEllipsize(TextUtils.TruncateAt.END);
        bootPercentText = UiKit.text(this, bootProgressPct + "%", 10f, UiKit.ACCENT_LIGHT, true);
        stageRow.addView(bootStageText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stageRow.addView(bootPercentText);
        card.addView(stageRow, srLp);

        bootProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bootProgressBar.setMax(100);
        bootProgressBar.setProgress(bootProgressPct);
        if (Build.VERSION.SDK_INT >= 21) {
            bootProgressBar.setProgressTintList(ColorStateList.valueOf(UiKit.ACCENT));
            bootProgressBar.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF1E293B));
        }
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 4));
        pbLp.topMargin = UiKit.dp(this, 4);
        card.addView(bootProgressBar, pbLp);

        bootLogLineText = UiKit.text(this, "Waiting for rendering surface & JVM...",
            9f, 0xFF7DD3FC, false);
        bootLogLineText.setTypeface(Typeface.MONOSPACE);
        bootLogLineText.setMaxLines(1);
        bootLogLineText.setEllipsize(TextUtils.TruncateAt.END);
        bootLogLineText.setBackground(UiKit.rounded(this, 0xFF090D18, 0xFF243047, 6));
        bootLogLineText.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 5), UiKit.dp(this, 8), UiKit.dp(this, 5));
        LinearLayout.LayoutParams llLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llLp.topMargin = UiKit.dp(this, 8);
        card.addView(bootLogLineText, llLp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiKit.dp(this, 9);

        TextView viewLogBtn = bootButton("Live Log", false);
        viewLogBtn.setOnClickListener(new ToggleLogClickListener(this));
        TextView hideLoadBtn = bootButton("Show Game", true);
        hideLoadBtn.setOnClickListener(new HideBootOverlayClickListener(this));
        LinearLayout.LayoutParams viewLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        viewLp.rightMargin = UiKit.dp(this, 6);
        btnRow.addView(viewLogBtn, viewLp);
        btnRow.addView(hideLoadBtn);
        card.addView(btnRow, brLp);

        bootOverlay.addView(card, new FrameLayout.LayoutParams(
            cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        overlayRoot.addView(bootOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
    }

    private TextView bootButton(String text, boolean primary) {
        TextView tv = UiKit.text(this, text, UiKit.TEXT_CAPTION_SP, UiKit.TEXT, true);
        UiKit.applyButtonStyle(tv, primary);
        return tv;
    }

    /** Boot-dismissal debugger: one snapshot of every gate that can keep the overlay up,
     *  so a stuck-loading report shows the exact blocker instead of guesswork. */
    private String bootGateSnapshot() {
        return "fatal=" + fatalFrameGuard + " initStarted=" + milestoneInitStarted
            + " initDone=" + milestoneInitCompleted + " jvmSeen=" + jvmLaunchSeen
            + " firstFrame=" + firstGameFrameRendered + " pct=" + bootProgressPct
            + " stage=" + lastBootStage;
    }

    private void bootDebug(String msg) {
        try { LauncherLog.append(this, "BOOTDBG", msg + " | " + bootGateSnapshot()); } catch (Throwable ignored) {}
    }

    /** Reads only the newly grown tail of the game's log file and dismisses the boot
     *  overlay when a real load signal appears there — independent of the live log feed. */
    private void pollGameLogForLoadSignal() {
        if (spec == null || spec.gameDir == null || firstGameFrameRendered) return;
        java.io.File logFile = new java.io.File(spec.gameDir, "latest_minevex.log");
        if (!logFile.isFile()) logFile = new java.io.File(new java.io.File(spec.gameDir, "logs"), "latest.log");
        if (!logFile.isFile()) return;
        long len = logFile.length();
        // First poll: anchor at the current end so the PREVIOUS launch's log tail
        // (full of old atlas lines) can never trigger an instant false dismissal.
        if (bootLogFileSeenLen == 0L) { bootLogFileSeenLen = len; return; }
        if (len <= bootLogFileSeenLen) { bootLogFileSeenLen = len; return; }
        long from = Math.max(bootLogFileSeenLen, len - 8192L);
        bootLogFileSeenLen = len;
        String tail;
        java.io.RandomAccessFile raf = null;
        try {
            raf = new java.io.RandomAccessFile(logFile, "r");
            raf.seek(from);
            byte[] buf = new byte[(int) (len - from)];
            raf.readFully(buf);
            tail = new String(buf, "UTF-8").toLowerCase(java.util.Locale.US);
        } catch (Throwable t) {
            return;
        } finally {
            if (raf != null) try { raf.close(); } catch (Throwable ignored) {}
        }
        // Sound intentionally NOT a file-poll trigger: it fires before the final atlases,
        // so dismissing on it lifted the overlay ~6s before the title screen was ready
        // (seen in 2.2.171 BOOTDBG: file-poll beat the feed's grace-delayed dismissal).
        boolean loaded = (tail.contains("created:") && tail.contains("shulker_boxes"))
            || tail.contains("connecting to ")
            || tail.contains("joined the game")
            || tail.contains("logged in with entity id");
        if (loaded) {
            bootDebug("trigger=file-poll len=" + len);
            if (!fatalFrameGuard || milestoneInitCompleted) {
                // Grace delay like the feed path: the last atlas is flushed to the file a
                // few seconds before the title screen actually presents on slow devices.
                if (mainHandler != null) {
                    mainHandler.postDelayed(new Runnable() {
                        @Override public void run() {
                            bootDebug("file-poll delayed fired");
                            if (!firstGameFrameRendered && (!fatalFrameGuard || milestoneInitCompleted)) dismissBootOverlay();
                            else bootDebug("file-poll delayed BLOCKED by gate");
                        }
                    }, 3000L);
                } else {
                    dismissBootOverlay();
                }
            } else {
                bootDebug("file-poll BLOCKED by gate");
            }
        }
    }

    void tickBootTimer() {
        // The timer must survive a manual overlay hide: a stalled boot still needs to be
        // detected even when the player chose to look at the game surface instead.
        if (!timerActive || firstGameFrameRendered) {
            return;
        }
        long elapsedSec = Math.max(0L, (System.currentTimeMillis() - bootStartMs) / 1000L);
        // Keep the loading overlay visually on top: the editor layer is added AFTER it,
        // so without this the touch controls draw over the loading card and receive
        // taps/clicks on top of it (leaking input into the game behind the splash).
        if (bootOverlay != null && overlayRoot != null && bootOverlay.getVisibility() == View.VISIBLE) {
            try { overlayRoot.bringChildToFront(bootOverlay); } catch (Throwable ignored) {}
        }
        // Debugger heartbeat every ~30s while the overlay is up: shows progress stalls.
        if (++bootTickCount % 60 == 0) bootDebug("heartbeat elapsed=" + elapsedSec + "s");

        // Never interrupt loading with a modal "Game Boot Stalled" popup — just keep showing
        // live elapsed clock and engine progress until the first frame renders.

        // Primary dismissal backup: poll the game's own log file for load signals.
        // The live log feed can miss lines; the file always has them. This is what makes
        // the loading screen actually disappear once the game has loaded.
        try { pollGameLogForLoadSignal(); } catch (Throwable ignored) {}
        if (firstGameFrameRendered) return;

        // Last-resort safety: if the load-signal lines were ever lost from the log feed,
        // never leave the overlay stuck over a running game forever (slow devices load
        // for minutes; 240s is past every observed successful boot).
        if (jvmLaunchSeen && !fatalFrameGuard && elapsedSec >= 240L) {
            bootDebug("fallback-dismiss at " + elapsedSec + "s (no load signal seen)");
            dismissBootOverlay();
            return;
        }
        long mins = elapsedSec / 60L;
        long secs = elapsedSec % 60L;
        String clock = (mins < 10 ? "0" : "") + mins + ":" + (secs < 10 ? "0" : "") + secs;
        if (bootMetaText != null) {
            bootMetaText.setText("MC " + spec.mcVersion + " (" + spec.loader + ") · Running " + clock + " · " + bootProgressPct + "%");
        }
        mainHandler.postDelayed(new BootTimerRunnable(this), 500);
    }

    void updateBootProgressFromLog(String line) {
        if (firstGameFrameRendered || line == null) return;
        String trim = line.trim();
        if (trim.length() == 0) return;

        if (bootLogLineText != null) {
            bootLogLineText.setText(trim);
        }

        String lower = trim.toLowerCase();
        String nextStage = null;
        int nextPct = bootProgressPct;

        boolean isMc26 = spec != null && spec.mcVersion != null
                && (spec.mcVersion.startsWith("26.") || spec.mcVersion.startsWith("1.26."));
        String jreVer = isMc26 ? "25" : "21";

        // NOTE: no "[fps_diag]" trigger here. That line is launcher surface-rate-vote noise
        // emitted seconds after launch, long before Minecraft loads; dismissing on it lifted
        // the overlay over the Mojang splash, so impatient taps leaked into title menus and
        // accidentally joined the last server. Dismiss on real load signals only (below).
        if (lower.contains("first sdl3 gl frame swapped") || lower.contains("overlay is removed")
                || lower.contains("[sdl3_grab]")
                || lower.contains("connecting to ") || lower.contains("joined the game")) {
            nextPct = 100;
            nextStage = "Minecraft frame active!";
            bootDebug("trigger=immediate line=" + trim);
            if (!firstGameFrameRendered && (!fatalFrameGuard || milestoneInitCompleted)) {
                dismissBootOverlay();
            } else {
                bootDebug("trigger=immediate BLOCKED by gate");
            }
        } else if (lower.contains("stage 1/5")) {
            nextPct = Math.max(nextPct, 18);
            nextStage = "Configuring ARM64 OpenJDK " + jreVer + " environment...";
        } else if (lower.contains("stage 2/5")) {
            nextPct = Math.max(nextPct, 24);
            nextStage = "Initializing OpenGL graphics bridge...";
        } else if (lower.contains("stage 3/5")) {
            nextPct = Math.max(nextPct, 32);
            nextStage = "Loading OpenJDK " + jreVer + " native runtime libraries...";
        } else if (lower.contains("stage 4/5")) {
            nextPct = Math.max(nextPct, 38);
            nextStage = "Switching to game directory...";
        } else if (lower.contains("stage 5/5")) {
            nextPct = Math.max(nextPct, 45);
            nextStage = "Starting Minecraft JVM...";
        } else if (lower.contains("prereq") || lower.contains("mobileglues") || lower.contains("opengl graphics bridge")
                || lower.contains("libltw") || lower.contains("libgl4es")) {
            nextPct = Math.max(nextPct, 22);
            nextStage = "Initializing OpenGL graphics renderer...";
        } else if (lower.contains("loading openjdk") || lower.contains("starting minecraft jvm")) {
            nextPct = Math.max(nextPct, 32);
            nextStage = "Booting OpenJDK " + jreVer + " JVM...";
        } else if (lower.contains("loading minecraft") || lower.contains("fabricloader") || lower.contains("loading") && lower.contains("mods")) {
            nextPct = Math.max(nextPct, 48);
            nextStage = "Loading Fabric Loader & mods...";
        } else if (lower.contains("spongepowered mixin") || lower.contains("mixin")) {
            nextPct = Math.max(nextPct, 60);
            nextStage = "Applying Fabric & Minevex mixins...";
        } else if (lower.contains("setting user:") || lower.contains("backend library: lwjgl")) {
            nextPct = Math.max(nextPct, 74);
            nextStage = "Creating Minecraft OpenGL window...";
        } else if (lower.contains("created:") && lower.contains("shulker_boxes")) {
            // Last atlas in creation order: earlier atlas lines fire while the reload
            // (and a possible font-error re-reload) is still running.
            nextPct = Math.max(nextPct, 96);
            nextStage = "Finishing Title Screen render...";
            bootDebug("trigger=atlas line=" + trim);
            if (!firstGameFrameRendered && mainHandler != null) {
                mainHandler.postDelayed(new Runnable() {
                    @Override public void run() {
                        bootDebug("atlas-delayed fired");
                        if (!firstGameFrameRendered && (!fatalFrameGuard || milestoneInitCompleted)) dismissBootOverlay();
                        else bootDebug("atlas-delayed BLOCKED by gate");
                    }
                }, 6000); // grace: atlases finish ~15-20s before title is presented on slow devices
            }
        } else if (lower.contains("sound engine started") || lower.contains("openal initialized")
                || (lower.contains("minevex client") && lower.contains("initialized"))) {
            nextPct = Math.max(nextPct, 92);
            nextStage = "Loading textures, models & sound engine...";
            bootDebug("trigger=sound line=" + trim);
            if (!firstGameFrameRendered && mainHandler != null) {
                mainHandler.postDelayed(new Runnable() {
                    @Override public void run() {
                        bootDebug("sound-delayed fired");
                        if (!firstGameFrameRendered && (!fatalFrameGuard || milestoneInitCompleted)) dismissBootOverlay();
                        else bootDebug("sound-delayed BLOCKED by gate");
                    }
                }, 8000); // grace: sound starts before final atlases/title on slow devices
            }
        } else if (lower.contains("reloading resourcemanager")) {
            nextPct = Math.max(nextPct, 85);
            nextStage = "Loading textures, models & resources...";
        }

        if (nextPct > bootProgressPct) {
            bootProgressPct = nextPct;
            if (bootProgressBar != null) bootProgressBar.setProgress(bootProgressPct);
            if (bootPercentText != null) bootPercentText.setText(bootProgressPct + "%");
        }
        if (nextStage != null) {
            lastBootStage = nextStage;
            if (bootStageText != null) bootStageText.setText(nextStage);
        }
    }

    /** Manual "Show Game Screen" tap: hide the card only. First-frame detection stays
     *  authoritative, so this never sets a boot flag or writes a success marker. */
    void hideBootOverlayUi() {
        if (bootOverlay != null && bootOverlay.getVisibility() == View.VISIBLE) {
            bootOverlay.animate()
                .alpha(0f)
                .setDuration(220)
                .withEndAction(new HideOverlayEndRunnable(bootOverlay))
                .start();
        }
        if (logoBtn != null && !editMode) {
            logoBtn.setVisibility(View.VISIBLE);
        }
        updateVirtualMouseVisibility();
    }

    void dismissBootOverlay() {
        bootDebug("dismissBootOverlay called");
        // A latched fatal guard must never permanently cover a game that is
        // demonstrably running (init milestones observed): dismiss anyway.
        if (fatalFrameGuard && !milestoneInitCompleted) { bootDebug("dismissBootOverlay BLOCKED fatal guard"); return; }
        if (firstGameFrameRendered) return;
        firstGameFrameRendered = true;
        timerActive = false;
        // This marker can fire before the JVM is even created (launcher TextureView swap).
        // Never call it CLEAN_EXIT here. The real result is decided by the JVM exit handler.
        writeSessionMarker("RUNNING", "First frame rendered, game running", 0);
        JREUtils.trace("[Minevex] First OpenGL game frame rendered! session=" + launchSessionId + " init=" + initializationId);
        // Actual first-frame evidence: the renderer is only declared initialized here.
        JREUtils.stageEvent(this, JREUtils.STAGE_RENDERER_INITIALIZATION, "ok",
                "First OpenGL game frame rendered (surfaceUpdate=" + surfaceUpdateCount + ")");
        // Only emit initialization completed if initialization actually started first;
        // never emit "completed" before "started" so the stage timeline stays strictly monotonic.
        if (milestoneInitStarted && !milestoneInitCompleted) {
            milestoneInitCompleted = true;
            LauncherLog.append(this, "GAME", "Minecraft initialization completed session=" + launchSessionId + " init=" + initializationId);
            JREUtils.stageEvent(this, JREUtils.STAGE_MINECRAFT_BOOT, "ok",
                    "Minecraft initialization completed (first frame observed after init start)");
        }
        hideBootOverlayUi();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        unregisterGyro();
        removeChatPreviewLayoutListener();
        if (editor != null && editMode) {
            try { editor.save(); } catch (Throwable ignored) {}
        }
        if (spec != null && spec.gameDir != null) {
            try { MinecraftInstaller.backupServersDat(this, new File(spec.gameDir)); } catch (Throwable ignored) {}
        }
        // A rejected duplicate instance must not tear down the live game's log capture,
        // timer, grab listener or bridge window.
        if (owner) {
            // Release the high-refresh display-mode vote so the panel switches back
            // before this window/process dies; OEMs otherwise keep the game mode and
            // the launcher resumes dark and at the wrong size/density.
            try {
                Window w = getWindow();
                if (w != null) {
                    WindowManager.LayoutParams lp = w.getAttributes();
                    if (lp != null) {
                        lp.preferredDisplayModeId = 0;
                        lp.preferredRefreshRate = 0f;
                        w.setAttributes(lp);
                    }
                }
            } catch (Throwable ignored) {}
            // JVM ownership is observed under the same lock used to claim it. A live JVM must
            // keep instanceAlive, jvmThreadStarted, activeSurface and the bridge window: tearing
            // any of them down while libltw.so / libpojavexec.so is rendering causes a native
            // use-after-destroy mutex crash (FORTIFY: pthread_mutex_lock on destroyed mutex).
            boolean jvmLive;
            synchronized (LAUNCH_LOCK) {
                jvmLive = jvmThreadStarted;
                if (!jvmLive) instanceAlive = false;
            }
            if (activeActivityRef != null && activeActivityRef.get() == this) {
                activeActivityRef.clear();
            }
            timerActive = false;
            GameLogCapture.stop();
            CallbackBridge.removeGrabListener(this);
            if (!jvmLive) {
                synchronized (surfaceLock) {
                    try {
                        JREUtils.releaseBridgeWindow();
                    } catch (Throwable ignored) {
                    }
                    if (activeSurface != null) {
                        activeSurface.release();
                        activeSurface = null;
                    }
                }
            } else {
                LauncherLog.append(this, "STAGE",
                        "[SURFACE] onDestroy while JVM live: isFinishing=" + isFinishing() + " session=" + launchSessionId);
                if (isFinishing()) {
                    // User closed the game: terminate the :game process cleanly so the next PLAY
                    // never hits a zombie process ("Duplicate GameActivity onCreate ignored").
                    // Wait for the JVM boot thread (bounded) before killing: Minecraft and
                    // the client mod save options/HUD config during shutdown, and killing
                    // the process after a fixed 250ms truncated those writes — in-game
                    // changes (accessibility sliders, HUD toggles) silently reverted on
                    // the next launch.
                    final Thread jt = jvmBootThread;
                    Thread killer = new Thread(new Runnable() {
                        @Override public void run() {
                            try {
                                Thread.sleep(250L);
                                if (jt != null) jt.join(2000L);
                            } catch (Throwable ignored) {}
                            android.os.Process.killProcess(android.os.Process.myPid());
                        }
                    }, "minevex-jvm-shutdown");
                    killer.setDaemon(false);
                    killer.start();
                }
            }
        }
    }

    public boolean isTouchEnabled() { return touchScreenEnabled; }

    /** Re-reads shared input flags so launcher setting changes apply on return. */
    private void reloadInputModeFlags() {
        touchScreenEnabled = CrossProcessFlags.getBoolean(this, CrossProcessFlags.KEY_TOUCH_SUPPORT, true);
        int gm = CrossProcessFlags.getInt(this, CrossProcessFlags.KEY_TOUCH_GESTURE_MODE, 0);
        touchGestureMode = (gm >= 0 && gm <= 2) ? gm : 0;
        mouseSpeedPct = Math.max(1, Math.min(600, CrossProcessFlags.getInt(this, CrossProcessFlags.KEY_MOUSE_SPEED, 100)));
        CallbackBridge.setInputBlocked(!touchScreenEnabled);
        gyroEnabled = CrossProcessFlags.getBoolean(this, CrossProcessFlags.KEY_GYRO_SUPPORT, false);
        gyroSensitivity = Math.max(0.25f, Math.min(3.0f,
                CrossProcessFlags.getInt(this, CrossProcessFlags.KEY_GYRO_SENSITIVITY, 100) / 100f));
        gyroInverted = CrossProcessFlags.getBoolean(this, CrossProcessFlags.KEY_GYRO_INVERT, false);
    }

    /** Registers the gyroscope for camera movement. No runtime permission is required. */
    private void registerGyro() {
        try {
            if (gyroSensorManager == null) {
                gyroSensorManager = (android.hardware.SensorManager) getSystemService(Context.SENSOR_SERVICE);
            }
            if (gyroSensorManager == null) return;
            if (gyroSensor == null) {
                gyroSensor = gyroSensorManager.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE);
                if (gyroSensor == null) {
                    gyroSensor = gyroSensorManager.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR);
                }
            }
            if (gyroSensor == null) return;
            if (gyroSensorListener == null) gyroSensorListener = new GyroSensorListener();
            gyroLastTimestampNs = 0L;
            gyroSensorManager.registerListener(gyroSensorListener, gyroSensor,
                    android.hardware.SensorManager.SENSOR_DELAY_GAME);
        } catch (Throwable t) {
            LauncherLog.appendGame(this, "GYRO", "register failed: " + t.getMessage());
        }
    }

    private void unregisterGyro() {
        try {
            if (gyroSensorManager != null && gyroSensorListener != null) {
                gyroSensorManager.unregisterListener(gyroSensorListener);
            }
        } catch (Throwable ignored) {}
    }

    private final class GyroSensorListener implements android.hardware.SensorEventListener {
        @Override public void onAccuracyChanged(android.hardware.Sensor sensor, int accuracy) {}

        @Override public void onSensorChanged(android.hardware.SensorEvent event) {
            if (!gyroEnabled || event == null || event.values == null || event.values.length < 3) return;
            if (isModalOverlayOpen() || editMode) return;
            if (!CallbackBridge.isGrabbing()) { gyroLastTimestampNs = event.timestamp; return; }
            long ts = event.timestamp;
            if (gyroLastTimestampNs == 0L) { gyroLastTimestampNs = ts; return; }
            float dt = (ts - gyroLastTimestampNs) * 1e-9f;
            gyroLastTimestampNs = ts;
            if (dt <= 0f || dt > 0.1f) return;

            boolean typeGyro = event.sensor != null
                    && event.sensor.getType() == android.hardware.Sensor.TYPE_GYROSCOPE;
            float dxVel;
            float dyVel;
            if (typeGyro) {
                int rotation = android.view.Surface.ROTATION_90;
                try {
                    android.view.Display d = getWindowManager() != null ? getWindowManager().getDefaultDisplay() : null;
                    if (d != null) rotation = d.getRotation();
                } catch (Throwable ignored) {}
                float rx = event.values[0];
                float ry = event.values[1];
                // Device axes are fixed to the phone, so landscape swaps which axis
                // drives horizontal vs vertical look. Screen-up drives yaw (horizontal)
                // and screen-right drives pitch (vertical).
                if (rotation == android.view.Surface.ROTATION_270) {
                    dxVel = -rx; dyVel = -ry;    // landscape flipped
                } else if (rotation == android.view.Surface.ROTATION_90) {
                    dxVel = rx; dyVel = ry;      // normal landscape
                } else {
                    dxVel = ry; dyVel = -rx;     // portrait-ish fallback
                }
                // Ignore hand tremor and sensor drift.
                if (Math.abs(dxVel) < 0.02f) dxVel = 0f;
                if (Math.abs(dyVel) < 0.02f) dyVel = 0f;
            } else {
                // Rotation vector path is uncommon here; keep it inert rather than guess wrong axes.
                dxVel = 0f; dyVel = 0f;
            }
            if (dxVel == 0f && dyVel == 0f) return;

            // 5x the original default strength. The 25-300% slider scales on top.
            float scale = gyroSensitivity * 225f;
            float dx = dxVel * dt * scale;
            float dy = dyVel * dt * scale;
            if (gyroInverted) { dx = -dx; dy = -dy; }
            if (dx == 0f && dy == 0f) return;
            CallbackBridge.sendCursorPos(CallbackBridge.mouseX + dx, CallbackBridge.mouseY + dy);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyMaxDisplayRefreshRate();
        refreshSurfaceMetrics();
        reloadInputModeFlags();
        // Black-screen guard: re-vote high refresh rate and re-notify native window size on resume
        if (activeSurface != null && activeSurface.isValid()) {
            applySurfaceHighRefreshRate(activeSurface, gameSurfaceView);
            if (lastBufferW > 0 && lastBufferH > 0) {
                CallbackBridge.sendUpdateWindowSize(lastBufferW, lastBufferH);
            }
        }
        if (gyroEnabled) registerGyro();
        if (!touchScreenEnabled) {
            handleSurfacePointerCancel();
            if (editor != null) editor.releaseAllHeldKeys();
        }
    }

    /** Clears the forced high-refresh window mode vote so the panel returns to the
     *  system rate BEFORE the launcher window resumes (avoids stale black surface). */
    private void clearDisplayModeVote() {
        try {
            Window w = getWindow();
            if (w != null) {
                WindowManager.LayoutParams lp = w.getAttributes();
                if (lp != null && (lp.preferredDisplayModeId != 0 || lp.preferredRefreshRate != 0f)) {
                    lp.preferredDisplayModeId = 0;
                    lp.preferredRefreshRate = 0f;
                    w.setAttributes(lp);
                }
            }
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onPause() {
        clearDisplayModeVote();
        // Home/back/recents: remember the game was live so the return path can
        // kick the native window even if no surface callback fires (kept-alive
        // SurfaceView) or the size is unchanged (callbacks below skip resends).
        if (jvmStarted) resumeKickPending = true;
        super.onPause();
        unregisterGyro();
        if (editor != null) {
            editor.releaseAllHeldKeys();
            if (editMode) {
                try { editor.save(); } catch (Throwable ignored) {}
            }
        }
        if (spec != null && spec.gameDir != null) {
            try { MinecraftInstaller.backupServersDat(this, new File(spec.gameDir)); } catch (Throwable ignored) {}
        }
        handleSurfacePointerCancel();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (spec != null && spec.gameDir != null) {
            try { MinecraftInstaller.backupServersDat(this, new File(spec.gameDir)); } catch (Throwable ignored) {}
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable ignored) {}
            try {
                LauncherLog.append(this, "STAGE", "focus surface="
                    + (gameSurfaceView != null ? gameSurfaceView.getWidth() + "x" + gameSurfaceView.getHeight() : "none")
                    + " root=" + (overlayRoot != null ? overlayRoot.getWidth() + "x" + overlayRoot.getHeight() : "none")
                    + " win=" + CallbackBridge.windowWidth + "x" + CallbackBridge.windowHeight);
            } catch (Throwable ignored) {}
            applyImmersive();
            applyMaxDisplayRefreshRate();
            if (activeSurface != null && activeSurface.isValid()) {
                applySurfaceHighRefreshRate(activeSurface, gameSurfaceView);
                refreshSurfaceMetrics();
            }
            updateEdgeGestureExclusion();
            if (logoBtn != null) applyLogoPosition(logoBtn);
            syncHardwarePointerCapture();
            // Return-from-home/back recovery, ordered AFTER surface callbacks:
            // onResume's size send can race ahead of surface recreation and be
            // dropped by the dying native window, leaving a black SurfaceView
            // (controls/logo still draw, MC does not). A short delayed kick
            // claims the pending flags once the surface has settled.
            if ((surfaceDestroyedWhileLive || resumeKickPending) && gameSurfaceView != null) {
                gameSurfaceView.postDelayed(new Runnable() {
                    @Override public void run() { kickSurfaceAfterResume(); }
                }, 150L);
            }
        } else {
            if (editor != null) editor.releaseAllHeldKeys();
            handleSurfacePointerCancel();
            releaseHardwarePointerCapture();
        }
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyMaxDisplayRefreshRate();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Activity handles configChanges itself, so re-apply the normalized logo spot
        // after the new orientation's layout pass instead of recreating the whole game.
        if (logoBtn != null) logoBtn.post(new PositionLogoRunnable(this));
        if (overlayRoot != null) {
            overlayRoot.post(new Runnable() {
                @Override public void run() { updateEdgeGestureExclusion(); }
            });
        }
    }

    @Override
    public void onBackPressed() {
        if (softKeyboardOpen) {
            hideDirectSoftKeyboard();
            return;
        }
        if (editor != null && editor.isKeyPickerOpen()) {
            editor.closeKeyPicker();
            return;
        }
        if (editMode) {
            editorDone();
            return;
        }
        if (settingsSheet != null && settingsSheet.getVisibility() == View.VISIBLE) {
            hideGameSettingsSheet();
            return;
        }
        if (logOverlay != null && logOverlay.getVisibility() == View.VISIBLE) {
            logOverlay.setVisibility(View.GONE);
            applyImmersive();
            return;
        }
        // Reliable 45ms GLFW ESC hold+release so Minecraft & Minevex menus never drop the back press
        CallbackBridge.sendKeyPress(LwjglGlfwKeycode.GLFW_KEY_ESCAPE, true);
        if (mainHandler != null) {
            mainHandler.postDelayed(new Runnable() {
                @Override public void run() {
                    CallbackBridge.sendKeyPress(LwjglGlfwKeycode.GLFW_KEY_ESCAPE, false);
                }
            }, 45L);
        } else {
            CallbackBridge.sendKeyPress(LwjglGlfwKeycode.GLFW_KEY_ESCAPE, false);
        }
    }

    /** Enable Full Screen preference shared with the launcher, default ON. */
    private boolean isFullscreenEnabled() {
        return CrossProcessFlags.getBoolean(this, CrossProcessFlags.KEY_FULLSCREEN, true);
    }

    private void configureFullscreen() {
        try {
            requestWindowFeature(Window.FEATURE_NO_TITLE);
        } catch (Throwable ignored) {}
        Window w = getWindow();
        if (w == null) return;
        try {
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (Build.VERSION.SDK_INT >= 30) {
                // Keep decor under our explicit gameStage inset manager so system bars & clock never show.
                w.setDecorFitsSystemWindows(false);
            }
            w.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
            try {
                w.setStatusBarColor(Color.BLACK);
                w.setNavigationBarColor(Color.BLACK);
                w.getDecorView().setBackgroundColor(Color.BLACK);
            } catch (Throwable ignored) {}
            WindowManager.LayoutParams lp = w.getAttributes();
            if (lp != null) {
                try {
                    if (Build.VERSION.SDK_INT >= 30) {
                        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
                    } else if (Build.VERSION.SDK_INT >= 28) {
                        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                    }
                } catch (Throwable ignored) {}
                w.setAttributes(lp);
            }
        } catch (Throwable ignored) {}
        applyMaxDisplayRefreshRate();
        applyImmersive();
    }

    /** Updates gameStage margins so Fullscreen OFF renders pure-black side bars without clipping controls. */
    void applyFullscreenStageInsets() {
        if (gameStage == null) return;
        boolean enabled = isFullscreenEnabled();
        ViewGroup.LayoutParams rawLp = gameStage.getLayoutParams();
        if (!(rawLp instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) rawLp;
        int left = 0, top = 0, right = 0, bottom = 0;
        if (!enabled) {
            left = cutoutLeft;
            top = cutoutTop;
            right = cutoutRight;
            bottom = cutoutBottom;
            // If display reports 0 cutout insets on flat or pre-cutout screens, still add clean black side bars.
            if (left == 0 && top == 0 && right == 0 && bottom == 0) {
                int sideBar = UiKit.dp(this, 24);
                left = sideBar;
                right = sideBar;
            }
        }
        if (lp.leftMargin != left || lp.topMargin != top
                || lp.rightMargin != right || lp.bottomMargin != bottom) {
            lp.setMargins(left, top, right, bottom);
            gameStage.setLayoutParams(lp);
        }
        gameStage.post(new Runnable() {
            @Override public void run() {
                if (editor != null) editor.clampControlsToLayerBounds();
                if (logoBtn != null) applyLogoPosition(logoBtn);
                updateVirtualMouseVisibility();
            }
        });
    }

    void toggleFullscreenLive() {
        boolean next = !isFullscreenEnabled();
        CrossProcessFlags.setBoolean(this, CrossProcessFlags.KEY_FULLSCREEN, next);
        applyImmersive();
        applyFullscreenStageInsets();
        Toast.makeText(this,
                next ? "Fullscreen: Edge-to-Edge" : "Fullscreen OFF: Pure-Black Side Bar",
                Toast.LENGTH_SHORT).show();
    }

    /** 
     * Dynamically inspects all supported display modes (60/90/120/144Hz+) and requests the highest
     * native refresh rate mode on the window so Android 12-15 adaptive refresh displays do not drop to 60Hz.
     */
    @SuppressWarnings("deprecation")
    private void applyMaxDisplayRefreshRate() {
        try {
            Display disp = null;
            if (Build.VERSION.SDK_INT >= 30) {
                try { disp = getDisplay(); } catch (Throwable ignored) {}
            }
            if (disp == null && getWindowManager() != null) {
                disp = getWindowManager().getDefaultDisplay();
            }
            if (disp == null) return;
            Display.Mode active = disp.getMode();
            Display.Mode[] modes = disp.getSupportedModes();
            if (modes == null || modes.length == 0) {
                detectedMaxRefreshRateHz = Math.max(60f, disp.getRefreshRate());
                return;
            }
            // Minevex-style: highest refresh mode at the SAME resolution as the
            // active mode. Picking a different-resolution mode (even slightly
            // smaller) forces a panel mode switch + surface resize on apply,
            // which shows up as hitches while playing.
            Display.Mode best = null;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < modes.length; i++) {
                Display.Mode m = modes[i];
                if (i > 0) sb.append(", ");
                sb.append(m.getPhysicalWidth()).append('x').append(m.getPhysicalHeight())
                  .append('@').append(Math.round(m.getRefreshRate())).append("Hz(id=").append(m.getModeId()).append(')');
                if (active != null
                        && m.getPhysicalWidth() == active.getPhysicalWidth()
                        && m.getPhysicalHeight() == active.getPhysicalHeight()) {
                    if (best == null || m.getRefreshRate() > best.getRefreshRate()) {
                        best = m;
                    }
                }
            }
            if (best == null) best = active != null ? active : modes[0];
            detectedBestDisplayModeId = best.getModeId();
            detectedMaxRefreshRateHz = Math.max(60f, best.getRefreshRate());
            detectedDisplayModesSummary = sb.toString();

            // Force the panel into the detected max-refresh mode while the game is on
            // top: the per-surface setFrameRate vote alone does NOT switch the mode on
            // XOS/HyperOS (logs show active=60Hz with a 120Hz vote), which caps the game
            // at 60fps no matter what VSync/FPS-limit settings say. The vote is cleared
            // in onDestroy (and surface teardown) before the launcher resumes, which is
            // what caused the old stale-black-surface return bug — clearing now happens
            // earlier in the exit path as well (surfaceDestroyed).
            try {
                Window w = getWindow();
                if (w != null && detectedBestDisplayModeId != 0) {
                    WindowManager.LayoutParams lp = w.getAttributes();
                    if (lp != null && (lp.preferredDisplayModeId != detectedBestDisplayModeId
                            || Math.abs(lp.preferredRefreshRate - detectedMaxRefreshRateHz) > 0.5f)) {
                        lp.preferredDisplayModeId = detectedBestDisplayModeId;
                        lp.preferredRefreshRate = detectedMaxRefreshRateHz;
                        w.setAttributes(lp);
                        LauncherLog.append(this, "FPS_DIAG", "Display mode vote applied id=" + detectedBestDisplayModeId
                            + " rate=" + detectedMaxRefreshRateHz);
                    }
                }
            } catch (Throwable ignored) {}
            // This runs on every resume/focus/attach; only pay the file write
            // when the display facts actually changed (perf: no log spam/jank).
            String displayKey = detectedDisplayModesSummary + "|"
                    + (active != null ? active.getModeId() + "@" + Math.round(active.getRefreshRate()) : "?");
            if (!displayKey.equals(lastLoggedDisplayKey)) {
                lastLoggedDisplayKey = displayKey;
                LauncherLog.append(this, "FPS_DIAG", "Display modes=[" + detectedDisplayModesSummary
                        + "] active=" + (active != null ? Math.round(active.getRefreshRate()) + "Hz(id=" + active.getModeId() + ")" : "?")
                        + " requested=" + Math.round(detectedMaxRefreshRateHz) + "Hz(id=" + detectedBestDisplayModeId + ")");
            }
        } catch (Throwable t) {
            LauncherLog.append(this, "FPS_DIAG", "applyMaxDisplayRefreshRate error: " + t.getMessage());
        }
    }

    /**
     * Explicitly votes for the detected max refresh rate on SurfaceFlinger (API 30-35) AND Android 15 View ARR.
     * Passing 0f on Android 12-15 adaptive displays lets OEMs (e.g. Infinix XOS) drop the panel to 60Hz;
     * voting for the real detected refresh rate with CHANGE_FRAME_RATE_ALWAYS keeps the panel at 90/120Hz+.
     */
    private Surface lastVotedSurface;
    private View lastVotedView;
    private float lastVotedHz = 0f;

    private void applySurfaceHighRefreshRate(Surface surf, View view) {
        float targetHz = Math.max(60f, detectedMaxRefreshRateHz);
        // Also force the window display-mode vote here: this path runs on every surface
        // ready/focus, so the vote lands even if the earlier focus-time call raced ahead
        // of display detection. Several OEMs ignore the mode id unless the rate matches too.
        try {
            Window w = getWindow();
            if (w != null && detectedBestDisplayModeId != 0) {
                WindowManager.LayoutParams lp = w.getAttributes();
                if (lp != null && (lp.preferredDisplayModeId != detectedBestDisplayModeId
                        || Math.abs(lp.preferredRefreshRate - targetHz) > 0.5f)) {
                    lp.preferredDisplayModeId = detectedBestDisplayModeId;
                    lp.preferredRefreshRate = targetHz;
                    w.setAttributes(lp);
                    LauncherLog.append(this, "FPS_DIAG", "Display mode vote (surface) id=" + detectedBestDisplayModeId
                        + " rate=" + targetHz);
                }
            }
        } catch (Throwable ignored) {}
        // Dedupe: this runs on every surfaceCreated/Changed/focus. Re-voting the
        // same surface+view at the same rate only forces SurfaceFlinger to
        // re-evaluate the mode (visible hitch + log spam), so vote once per
        // distinct (surface, view, Hz) triple.
        if (surf == lastVotedSurface && view == lastVotedView && Math.abs(targetHz - lastVotedHz) < 0.5f) {
            return;
        }
        lastVotedSurface = surf;
        lastVotedView = view;
        lastVotedHz = targetHz;
        String surfaceResult = "skipped";
        if (surf != null && surf.isValid() && Build.VERSION.SDK_INT >= 30) {
            try {
                if (Build.VERSION.SDK_INT >= 31) {
                    // Use FRAME_RATE_COMPATIBILITY_FIXED_SOURCE (1) + CHANGE_FRAME_RATE_ALWAYS (1)
                    // so Infinix XOS / MediaTek / HyperOS lock the panel to 90/120/144Hz instead of dropping to 60Hz.
                    java.lang.reflect.Method m = Surface.class.getMethod("setFrameRate", float.class, int.class, int.class);
                    m.invoke(surf, targetHz, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE, 1);
                    surfaceResult = "setFrameRate(" + targetHz + ", FIXED_SOURCE, ALWAYS)";
                } else {
                    surf.setFrameRate(targetHz, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
                    surfaceResult = "setFrameRate(" + targetHz + ", FIXED_SOURCE)";
                }
            } catch (Throwable t) {
                surfaceResult = "error:" + t.getMessage();
            }
        }
        String viewArrResult = "n/a";
        if (view != null && Build.VERSION.SDK_INT >= 35) {
            try {
                // Android 15 (API 35) View.setRequestedFrameRate(float) for Adaptive Refresh Rate (ARR)
                java.lang.reflect.Method vm = View.class.getMethod("setRequestedFrameRate", float.class);
                vm.invoke(view, targetHz);
                viewArrResult = "setRequestedFrameRate(" + targetHz + ")";
            } catch (Throwable t) {
                viewArrResult = "error:" + t.getMessage();
            }
        }
        LauncherLog.append(this, "FPS_DIAG", "Surface rate vote: targetHz=" + targetHz
                + " surface=" + surfaceResult + " viewARR=" + viewArrResult
                + " mode=" + (usingAsyncTextureSurface ? "AsyncTextureView" : "DirectSurfaceView"));
    }

    /** Excludes left & right touch edges from Android's system back-swipe so edge buttons & dragging never cancel. */
    private void updateEdgeGestureExclusion() {
        if (Build.VERSION.SDK_INT < 29 || overlayRoot == null) return;
        int w = overlayRoot.getWidth();
        int h = overlayRoot.getHeight();
        if (w <= 0 || h <= 0) return;
        int edgeW = UiKit.dp(this, 44);
        int maxBandH = Math.min(h, UiKit.dp(this, 200));
        int top = Math.max(0, (h - maxBandH) / 2);
        List<Rect> rects = new ArrayList<Rect>(3);
        rects.add(new Rect(0, top, edgeW, top + maxBandH));
        rects.add(new Rect(Math.max(0, w - edgeW), top, w, top + maxBandH));
        // Also exclude the bottom-center hotbar zone so Android gesture navigation never steals taps on slots 2-8!
        int hbExclW = Math.round(w * 0.56f);
        int hbExclLeft = Math.max(0, (w - hbExclW) / 2);
        int hbExclH = UiKit.dp(this, 56);
        rects.add(new Rect(hbExclLeft, Math.max(0, h - hbExclH), Math.min(w, hbExclLeft + hbExclW), h));
        try {
            overlayRoot.setSystemGestureExclusionRects(rects);
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    void applyImmersive() {
        try {
            Window w = getWindow();
            if (w == null) return;
            View decor = w.getDecorView();
            if (decor == null) return;
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    android.view.WindowInsetsController c = w.getInsetsController();
                    if (c != null) {
                        c.hide(android.view.WindowInsets.Type.statusBars()
                                | android.view.WindowInsets.Type.navigationBars());
                        c.setSystemBarsBehavior(
                                android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    }
                } catch (Throwable ignored) {}
            }
            decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
            );
        } catch (Throwable ignored) {}
    }

    // ==================== DIRECT-SCANOUT SURFACEVIEW & REAL JVM BOOT ====================

    /**
     * Physical surface size for render scaling. The SurfaceTexture/SurfaceHolder callback
     * width and height are the BUFFER size from the previous launch, not the screen size.
     * During a back/return recreation the view can still be zero sized, so falling back to
     * those values would scale an already scaled buffer and produce a small game viewport
     * with black around it. When the view is not laid out yet, use the real display size.
     */
    private int[] physicalSurfaceSize(int callbackW, int callbackH) {
        int w = gameSurfaceView != null ? gameSurfaceView.getWidth() : 0;
        int h = gameSurfaceView != null ? gameSurfaceView.getHeight() : 0;
        if (w <= 0 || h <= 0) {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            w = dm.widthPixels;
            h = dm.heightPixels;
            LauncherLog.append(this, "STAGE", "surface size used display " + w + "x" + h
                + " because view was not laid out (callback=" + callbackW + "x" + callbackH + ")");
        }
        return new int[] { Math.max(1, w), Math.max(1, h) };
    }

    /**
     * Android keeps the same SurfaceTexture across a back/return cycle, so no size callback
     * fires when the activity regains focus. Reapply the physical size and tell the native
     * window the real buffer size again. Without this the game renders into the old scaled
     * viewport while the view itself is full size, which looks like a shrunken screen.
     */
    private void refreshSurfaceMetrics() {
        if (spec == null || gameSurfaceView == null || activeSurface == null || !activeSurface.isValid()) return;
        int[] phys = physicalSurfaceSize(0, 0);
        int physW = phys[0];
        int physH = phys[1];
        float scale = Math.max(0.40f, Math.min(1.0f, spec.renderScalePct / 100f));
        int scaledW = Math.max(480, Math.round(physW * scale));
        int scaledH = Math.max(270, Math.round(physH * scale));
        boolean sizeChanged = (scaledW != lastBufferW || scaledH != lastBufferH);
        if (sizeChanged) {
            try {
                if (activeSurfaceTexture != null) {
                    activeSurfaceTexture.setDefaultBufferSize(scaledW, scaledH);
                } else if (activeHolder != null) {
                    activeHolder.setFixedSize(scaledW, scaledH);
                }
            } catch (Throwable ignored) {}
            lastBufferW = scaledW;
            lastBufferH = scaledH;
        }
        CallbackBridge.physicalWidth = physW;
        CallbackBridge.physicalHeight = physH;
        if (sizeChanged || CallbackBridge.windowWidth != scaledW || CallbackBridge.windowHeight != scaledH) {
            CallbackBridge.windowWidth = scaledW;
            CallbackBridge.windowHeight = scaledH;
            CallbackBridge.sendUpdateWindowSize(scaledW, scaledH);
            LauncherLog.append(this, "STAGE", "focus resync phys=" + physW + "x" + physH
                + " render=" + scaledW + "x" + scaledH);
        }
    }

    /**
     * One-time return-from-background recovery. If the surface was destroyed
     * while the JVM stayed live, the native EGL window is gone and must be
     * re-bound to the current Surface before any resize is meaningful.
     * If the surface merely survived the pause, a same-size resize re-send is
     * enough to wake the native loop into drawing again. Flags are claimed
     * atomically so the surface-callback path and this path never both run.
     */
    private void kickSurfaceAfterResume() {
        if (!jvmStarted || activeSurface == null || !activeSurface.isValid()) return;
        boolean fullRebind;
        synchronized (surfaceLock) {
            if (surfaceDestroyedWhileLive) {
                surfaceDestroyedWhileLive = false;
                resumeKickPending = false;
                fullRebind = true;
            } else if (resumeKickPending) {
                resumeKickPending = false;
                fullRebind = false;
            } else {
                return; // already handled by the surface callback path
            }
            if (fullRebind) {
                try {
                    JREUtils.setupBridgeWindow(activeSurface);
                } catch (Throwable ignored) {}
            }
        }
        if (lastBufferW > 0 && lastBufferH > 0) {
            CallbackBridge.sendUpdateWindowSize(lastBufferW, lastBufferH);
        }
        if (gameSurfaceView != null) gameSurfaceView.invalidate();
        LauncherLog.append(this, "STAGE", "[SURFACE] resume kick fullRebind=" + fullRebind
                + " buffer=" + lastBufferW + "x" + lastBufferH);
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        surfaceCallbackSeen = true;
        activeHolder = holder;
        int viewW = gameSurfaceView != null && gameSurfaceView.getWidth() > 0
                ? gameSurfaceView.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int viewH = gameSurfaceView != null && gameSurfaceView.getHeight() > 0
                ? gameSurfaceView.getHeight() : getResources().getDisplayMetrics().heightPixels;
        float scale = Math.max(0.40f, Math.min(1.0f, spec.renderScalePct / 100f));
        int scaledW = Math.max(480, Math.round(viewW * scale));
        int scaledH = Math.max(270, Math.round(viewH * scale));
        if (scaledW != lastBufferW || scaledH != lastBufferH) {
            holder.setFixedSize(scaledW, scaledH);
            lastBufferW = scaledW;
            lastBufferH = scaledH;
        }
        Surface s = holder.getSurface();
        applySurfaceHighRefreshRate(s, gameSurfaceView);
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        int[] phys = physicalSurfaceSize(width, height);
        int physW = phys[0];
        int physH = phys[1];
        float scale = Math.max(0.40f, Math.min(1.0f, spec.renderScalePct / 100f));
        int scaledW = Math.max(480, Math.round(physW * scale));
        int scaledH = Math.max(270, Math.round(physH * scale));
        if (scaledW != lastBufferW || scaledH != lastBufferH) {
            holder.setFixedSize(scaledW, scaledH);
            lastBufferW = scaledW;
            lastBufferH = scaledH;
        }
        Surface surf = holder.getSurface();
        if (surf == null || !surf.isValid()) return;
        applySurfaceHighRefreshRate(surf, gameSurfaceView);
        onGameSurfaceReady(surf, physW, physH, scaledW, scaledH, "SurfaceView");
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surfaceTexture, int width, int height) {
        surfaceCallbackSeen = true;
        activeSurfaceTexture = surfaceTexture;
        int[] phys = physicalSurfaceSize(width, height);
        int physW = phys[0];
        int physH = phys[1];
        float scale = Math.max(0.40f, Math.min(1.0f, spec.renderScalePct / 100f));
        int scaledW = Math.max(480, Math.round(physW * scale));
        int scaledH = Math.max(270, Math.round(physH * scale));
        surfaceTexture.setDefaultBufferSize(scaledW, scaledH);
        lastBufferW = scaledW;
        lastBufferH = scaledH;
        Surface surf = new Surface(surfaceTexture);
        applySurfaceHighRefreshRate(surf, gameSurfaceView);
        onGameSurfaceReady(surf, physW, physH, scaledW, scaledH, "AsyncTextureView");
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture surfaceTexture, int width, int height) {
        int[] phys = physicalSurfaceSize(width, height);
        int physW = phys[0];
        int physH = phys[1];
        float scale = Math.max(0.40f, Math.min(1.0f, spec.renderScalePct / 100f));
        int scaledW = Math.max(480, Math.round(physW * scale));
        int scaledH = Math.max(270, Math.round(physH * scale));
        if (scaledW != lastBufferW || scaledH != lastBufferH) {
            surfaceTexture.setDefaultBufferSize(scaledW, scaledH);
            lastBufferW = scaledW;
            lastBufferH = scaledH;
        }
        CallbackBridge.physicalWidth = physW;
        CallbackBridge.physicalHeight = physH;
        CallbackBridge.windowWidth = scaledW;
        CallbackBridge.windowHeight = scaledH;
        CallbackBridge.sendUpdateWindowSize(scaledW, scaledH);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture surfaceTexture) {
        activeSurfaceTexture = null;
        surfaceDestroyed(null);
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture surfaceTexture) {}

    private void onGameSurfaceReady(Surface surf, int physW, int physH, int scaledW, int scaledH, String kind) {
        long surfaceStartNano = System.nanoTime();
        surfaceCallbackSeen = true;
        LauncherLog.append(this, "STAGE", kind + " ready phys=" + physW + "x" + physH + " render=" + scaledW + "x" + scaledH);
        try {
            CallbackBridge.physicalWidth = physW;
            CallbackBridge.physicalHeight = physH;
            CallbackBridge.windowWidth = scaledW;
            CallbackBridge.windowHeight = scaledH;

            boolean prevSameSurface;
            boolean forcedRebind = false;
            synchronized (surfaceLock) {
                // A surface destroyed while paused can come back as the same Java
                // Surface object (SurfaceView reuses it on some OEMs) while the
                // native window behind it is gone — identity alone must not skip
                // the rebind, or the game stays black until relaunch.
                if (jvmStarted && surfaceDestroyedWhileLive) {
                    forcedRebind = true;
                    surfaceDestroyedWhileLive = false;
                    resumeKickPending = false;
                }
                prevSameSurface = (!forcedRebind && jvmStarted && activeSurface == surf && surf != null && surf.isValid());
                activeSurface = surf;
                if (!prevSameSurface) {
                    JREUtils.trace("[Minevex] " + kind + " ready (" + physW + "x" + physH + " -> render " + scaledW + "x" + scaledH + ") session=" + launchSessionId);
                    LauncherLog.append(this, "STAGE", "before JREUtils.setupBridgeWindow session=" + launchSessionId);
                    long bridgeStartNano = System.nanoTime();
                    JREUtils.setupBridgeWindow(activeSurface);
                    LauncherLog.appendStage(this, "STAGE", bridgeStartNano, "after JREUtils.setupBridgeWindow");
                }
            }
            if (!prevSameSurface || forcedRebind || CallbackBridge.windowWidth != scaledW || CallbackBridge.windowHeight != scaledH) {
                LauncherLog.append(this, "STAGE", "before CallbackBridge.sendUpdateWindowSize");
                long sizeStartNano = System.nanoTime();
                CallbackBridge.sendUpdateWindowSize(scaledW, scaledH);
                LauncherLog.appendStage(this, "STAGE", sizeStartNano, "after CallbackBridge.sendUpdateWindowSize");
            }
            LauncherLog.appendStage(this, "STAGE", surfaceStartNano, kind + " changed handled");

            boolean startJvm = false;
            synchronized (LAUNCH_LOCK) {
                if (!jvmStarted && !jvmThreadStarted) {
                    jvmStarted = true;
                    jvmThreadStarted = true;
                    startJvm = true;
                }
            }
            if (startJvm) {
                if (bootLogLineText != null) {
                    bootLogLineText.setText("Surface ready - starting JVM");
                }
                LauncherLog.append(this, "GAME", "Surface ready " + physW + "x" + physH + " -> " + scaledW + "x" + scaledH
                        + "; starting JVM thread");
                writeSessionMarker("RUNNING", "Starting JVM thread", 0);
                long jvmThreadStartNano = System.nanoTime();
                LauncherLog.append(this, "STAGE", "before JVM thread start");
                jvmBootThread = new Thread(new JvmBootRunnable(this, scaledW, scaledH), "MinevexJvmThread");
                jvmBootThread.start();
                LauncherLog.appendStage(this, "STAGE", jvmThreadStartNano, "JVM thread started");
            } else if (!jvmStarted) {
                LauncherLog.appendGame(this, "GAME", "Surface ready; JVM thread already active, not starting a second one");
            }
        } catch (Throwable t) {
            String detail = "[SURFACE] Surface setup failed " + t.getClass().getName()
                    + ": " + (t.getMessage() != null ? t.getMessage() : "")
                    + " :: " + android.util.Log.getStackTraceString(t);
            LauncherLog.append(this, "GAME_ERROR", detail);
            LauncherLog.appendGame(this, "GAME_ERROR", detail);
            writeFailureMarker("ERROR", "Surface setup failed: " + t.getClass().getName(), -1);
            boolean started;
            synchronized (LAUNCH_LOCK) {
                started = jvmStarted;
                if (!started) {
                    instanceAlive = false;
                    jvmThreadStarted = false;
                }
            }
            throw new RuntimeException(detail, t);
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        activeHolder = null;
        boolean jvmLive;
        synchronized (LAUNCH_LOCK) {
            jvmLive = jvmThreadStarted;
        }
        LauncherLog.append(this, "STAGE", "[SURFACE] surfaceDestroyed jvmLive=" + jvmLive + " session=" + launchSessionId);
        // JVM stays alive across Home/back: remember the native window died so
        // the next surface/focus claims exactly one full rebind (see above).
        if (jvmLive) surfaceDestroyedWhileLive = true;
        if (!jvmLive) {
            synchronized (surfaceLock) {
                try {
                    JREUtils.releaseBridgeWindow();
                } catch (Throwable ignored) {}
                activeSurface = null;
            }
        }
    }

    @Override
    public void onGrabState(final boolean isGrabbing) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (isGrabbing) {
                    // Reset so the next inventory/GUI open always starts the cursor in the center.
                    virtualMouseX = -1f;
                    virtualMouseY = -1f;
                } else if (gameSurfaceView != null) {
                    int sw = gameSurfaceView.getWidth();
                    int sh = gameSurfaceView.getHeight();
                    if (sw > 0 && sh > 0) {
                        virtualMouseX = sw * 0.5f;
                        virtualMouseY = sh * 0.5f;
                        positionVirtualMouse(virtualMouseX, virtualMouseY);
                    } else {
                        virtualMouseX = -1f;
                        virtualMouseY = -1f;
                    }
                }
                updateVirtualMouseVisibility();
                syncHardwarePointerCapture();
            }
        });
    }

    // ==================== HARDWARE USB / BLUETOOTH KEYBOARD & MOUSE ====================

    public void refreshPcPointerIcons() {
        if (Build.VERSION.SDK_INT < 24) return;
        try {
            hiddenPointerIcon = android.view.PointerIcon.getSystemIcon(this, android.view.PointerIcon.TYPE_NULL);
            int pct = spec != null ? spec.cursorSizePct : 100;
            pct = Math.max(60, Math.min(200, pct));
            int sz = Math.max(24, Math.min(128, Math.round(UiKit.dp(this, 24) * pct / 100f)));
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(sz, sz, android.graphics.Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            drawPcArrowPath(c, sz, sz, UiKit.dp(this, 1.5f));
            float hot = Math.max(1f, sz * (2f / 24f));
            pcArrowPointerIcon = android.view.PointerIcon.create(bmp, hot, hot);
            applyPcPointerIconToViews(CallbackBridge.isGrabbing() && !editMode);
        } catch (Throwable ignored) {}
    }

    private void applyPcPointerIconToViews(boolean hideForGrab) {
        if (Build.VERSION.SDK_INT < 24) return;
        android.view.PointerIcon icon = hideForGrab ? hiddenPointerIcon : pcArrowPointerIcon;
        if (icon == null) return;
        try {
            if (overlayRoot != null) overlayRoot.setPointerIcon(icon);
            if (gameSurfaceView != null) gameSurfaceView.setPointerIcon(icon);
            Window w = getWindow();
            if (w != null && w.getDecorView() != null) w.getDecorView().setPointerIcon(icon);
        } catch (Throwable ignored) {}
    }

    private static void drawPcArrowPath(Canvas canvas, float w, float h, float strokePx) {
        float sx = w / 24f;
        float sy = h / 24f;
        Path arrow = new Path();
        arrow.moveTo(2.0f * sx, 1.5f * sy);
        arrow.lineTo(2.0f * sx, 19.6f * sy);
        arrow.lineTo(6.4f * sx, 15.4f * sy);
        arrow.lineTo(9.8f * sx, 22.0f * sy);
        arrow.lineTo(12.6f * sx, 20.6f * sy);
        arrow.lineTo(9.2f * sx, 14.0f * sy);
        arrow.lineTo(15.6f * sx, 13.7f * sy);
        arrow.close();

        Path shadow = new Path(arrow);
        shadow.offset(1.2f * sx, 1.5f * sy);

        Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadowPaint.setColor(0x70000000);
        shadowPaint.setStyle(Paint.Style.FILL);
        canvas.drawPath(shadow, shadowPaint);

        Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        outlinePaint.setColor(0xFF0A0D14);
        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setStrokeWidth(Math.max(2f, strokePx));
        outlinePaint.setStrokeJoin(Paint.Join.MITER);
        canvas.drawPath(arrow, outlinePaint);

        Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setColor(0xFFFFFFFF);
        fillPaint.setStyle(Paint.Style.FILL);
        canvas.drawPath(arrow, fillPaint);
    }

    private void attachHardwareMouseCapture(View target) {
        if (Build.VERSION.SDK_INT < 26 || target == null) return;
        target.setOnCapturedPointerListener(new View.OnCapturedPointerListener() {
            @Override
            public boolean onCapturedPointer(View view, MotionEvent event) {
                // Pointer capture must never turn a finger into a mouse click when touch is OFF.
                if (!touchScreenEnabled && !isHardwareMouseEvent(event)) return true;
                return handleHardwareMouseEvent(event, true);
            }
        });
    }

    private void syncHardwarePointerCapture() {
        if (Build.VERSION.SDK_INT < 26 || gameSurfaceView == null) return;
        boolean bootUp = bootOverlay != null && bootOverlay.getVisibility() == View.VISIBLE;
        boolean sheetOpen = settingsSheet != null && settingsSheet.getVisibility() == View.VISIBLE;
        // Keep Pointer Capture active across BOTH 3D gameplay AND in-game menus (Inventory, ESC,
        // Chests, etc.) so our PC arrow cursor starts dead-center on every menu open and moves
        // smoothly via relative deltas at the player's Mouse Move Scale. Release capture only when
        // Android UI overlays (Edit Keys / Quick Settings) need clicks.
        boolean shouldCapture = hardwareMouseDetected
                && !editMode
                && !bootUp
                && !sheetOpen
                && hasWindowFocus();
        try {
            if (shouldCapture) {
                applyPcPointerIconToViews(true);
                if (!gameSurfaceView.hasFocus()) gameSurfaceView.requestFocus();
                if (!gameSurfaceView.hasPointerCapture()) {
                    gameSurfaceView.requestPointerCapture();
                }
            } else {
                applyPcPointerIconToViews(false);
                if (gameSurfaceView.hasPointerCapture()) {
                    gameSurfaceView.releasePointerCapture();
                }
            }
        } catch (Throwable ignored) {}
    }

    private void releaseHardwarePointerCapture() {
        if (Build.VERSION.SDK_INT < 26 || gameSurfaceView == null) return;
        try {
            if (gameSurfaceView.hasPointerCapture()) {
                gameSurfaceView.releasePointerCapture();
            }
        } catch (Throwable ignored) {}
        if (lastHwMouseButtons != 0) {
            syncHwMouseButtons(0);
        }
    }

    private static boolean isHardwareMouseEvent(MotionEvent ev) {
        if (ev == null) return false;
        // A finger or stylus is never a hardware mouse, even on ROMs that report SOURCE_MOUSE.
        int count = ev.getPointerCount();
        for (int i = 0; i < count; i++) {
            int tt = ev.getToolType(i);
            if (tt == MotionEvent.TOOL_TYPE_FINGER || tt == MotionEvent.TOOL_TYPE_STYLUS) return false;
        }
        int src = ev.getSource();
        if ((src & InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE) return true;
        if ((src & InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE) return true;
        if (count > 0 && ev.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) return true;
        return false;
    }

    private static final float WHEEL_EPSILON = 0.001f;

    /** True when the generic motion event carries a horizontal or vertical wheel delta. */
    private static boolean hasWheelAxis(MotionEvent ev) {
        if (ev == null) return false;
        return Math.abs(ev.getAxisValue(MotionEvent.AXIS_VSCROLL)) >= WHEEL_EPSILON
                || Math.abs(ev.getAxisValue(MotionEvent.AXIS_HSCROLL)) >= WHEEL_EPSILON;
    }

    /**
     * Android wheel axis units are not standard. Most mice send one line per notch, but some
     * USB and Bluetooth mice send Windows-style pixel deltas (120 per notch) and trackpads
     * send small fractional values. Normalize everything to GLFW line offsets so Minecraft
     * actually moves the inventory, hotbar and chat scroll.
     */
    private static float normalizeWheelAxis(float raw) {
        float a = Math.abs(raw);
        if (a < WHEEL_EPSILON) return 0f;
        if (a >= 100f) raw = raw / 120f;
        else if (a < 0.25f) raw = raw * 4f;
        if (raw > 8f) raw = 8f;
        if (raw < -8f) raw = -8f;
        return raw;
    }

    /** Forward a mouse wheel delta to GLFW. Returns true when a delta was present. */
    private boolean sendMouseWheel(MotionEvent ev, boolean captured) {
        float rawH = ev.getAxisValue(MotionEvent.AXIS_HSCROLL);
        float rawV = ev.getAxisValue(MotionEvent.AXIS_VSCROLL);
        if (Math.abs(rawH) < WHEEL_EPSILON && Math.abs(rawV) < WHEEL_EPSILON) return false;
        float h = normalizeWheelAxis(rawH);
        float v = normalizeWheelAxis(rawV);
        CallbackBridge.sendUiScroll(h, v);
        wheelEventsSeen++;
        if (wheelEventsSeen <= 6 || System.currentTimeMillis() - lastWheelDiagMs > 10000L) {
            lastWheelDiagMs = System.currentTimeMillis();
            LauncherLog.append(this, "KBM", "wheel action=" + ev.getActionMasked()
                    + " source=" + ev.getSource() + " captured=" + captured
                    + " raw=" + rawH + "/" + rawV + " sent=" + h + "/" + v);
        }
        return true;
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent ev) {
        boolean bootUp = bootOverlay != null && bootOverlay.getVisibility() == View.VISIBLE;
        // Some USB/Bluetooth mice report a wheel axis but an unknown or joystick-like source,
        // so accept any event that actually carries a wheel delta instead of relying only on
        // the strict hardware-mouse source check.
        if (!bootUp && !editMode && (isHardwareMouseEvent(ev) || hasWheelAxis(ev))) {
            if (handleHardwareMouseEvent(ev, false)) return true;
        }
        return super.dispatchGenericMotionEvent(ev);
    }

    private boolean isPointInsideView(View v, float rawX, float rawY) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        v.getLocationOnScreen(chromeLoc);
        return rawX >= chromeLoc[0] && rawX <= chromeLoc[0] + v.getWidth()
                && rawY >= chromeLoc[1] && rawY <= chromeLoc[1] + v.getHeight();
    }

    private boolean handleHardwareMouseEvent(MotionEvent ev, boolean captured) {
        if (ev == null) return false;
        if (!hardwareMouseDetected) {
            hardwareMouseDetected = true;
            // Switch Android's system pointer to our crisp PC arrow bitmap and sync capture/cursor.
            applyPcPointerIconToViews(true);
            if (!CallbackBridge.isGrabbing() && gameSurfaceView != null && gameSurfaceView.getWidth() > 0 && gameSurfaceView.getHeight() > 0) {
                if (virtualMouseX < 0f || virtualMouseY < 0f) {
                    virtualMouseX = gameSurfaceView.getWidth() * 0.5f;
                    virtualMouseY = gameSurfaceView.getHeight() * 0.5f;
                    positionVirtualMouse(virtualMouseX, virtualMouseY);
                }
            }
            updateVirtualMouseVisibility();
            syncHardwarePointerCapture();
        }
        int action = ev.getActionMasked();
        // Hardware mouse aiming & menu cursor scale proportionally with Mouse Speed (1..600%) and Move Scale.
        float speedMult = mouseSpeedMultiplier();
        float scaleMult = spec != null ? Math.max(0.3f, Math.min(2.0f, spec.mouseMoveScalePct / 100f)) : 1.0f;
        float sens = speedMult * scaleMult;

        // Wheel events are not always delivered as ACTION_SCROLL. USB and Bluetooth mice
        // can attach the same axis to ACTION_MOVE or ACTION_HOVER_MOVE, including while the
        // pointer is captured in game, so forward any event that carries a wheel delta.
        if (action == MotionEvent.ACTION_SCROLL || hasWheelAxis(ev)) {
            if (sendMouseWheel(ev, captured)) return true;
        }

        if (captured) {
            boolean in3d = CallbackBridge.isGrabbing();
            if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_HOVER_MOVE) {
                float dx = ev.getX();
                float dy = ev.getY();
                if (dx != 0f || dy != 0f) {
                    if (in3d) {
                        // 3D gameplay: unbounded relative camera deltas (works even when Touch Support is OFF)
                        CallbackBridge.sendUiCursorPos(CallbackBridge.mouseX + dx * sens, CallbackBridge.mouseY + dy * sens);
                    } else if (gameSurfaceView != null) {
                        // Inventory / ESC / GUI menu: move crisp PC arrow cursor starting from center
                        if (virtualMouseX < 0f || virtualMouseY < 0f) {
                            virtualMouseX = gameSurfaceView.getWidth() * 0.5f;
                            virtualMouseY = gameSurfaceView.getHeight() * 0.5f;
                        }
                        positionVirtualMouse(virtualMouseX + dx * sens, virtualMouseY + dy * sens);
                    }
                }
            }
            syncHwMouseButtons(ev.getButtonState());
            if (action == MotionEvent.ACTION_DOWN && ev.getButtonState() == 0) {
                syncHwMouseButtons(lastHwMouseButtons | MotionEvent.BUTTON_PRIMARY);
            } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && ev.getButtonState() == 0) {
                syncHwMouseButtons(0);
            }
            return true;
        }

        // Uncaptured mode (Menus / Inventory / Chests, or first click in 3D before capture)
        if (gameSurfaceView != null) {
            float gx = toGameCursorX(ev.getRawX());
            float gy = toGameCursorY(ev.getRawY());
            CallbackBridge.sendUiCursorPos(gx, gy);
        }

        if (action == MotionEvent.ACTION_BUTTON_PRESS || action == MotionEvent.ACTION_BUTTON_RELEASE) {
            syncHwMouseButtons(ev.getButtonState());
            if (action == MotionEvent.ACTION_BUTTON_PRESS && CallbackBridge.isGrabbing()) {
                syncHardwarePointerCapture();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            int bs = ev.getButtonState();
            if (bs != 0) syncHwMouseButtons(bs);
            else syncHwMouseButtons(lastHwMouseButtons | MotionEvent.BUTTON_PRIMARY);
            if (CallbackBridge.isGrabbing()) {
                syncHardwarePointerCapture();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            // Release exactly once: syncHwMouseButtons only sends a release for buttons that are
            // actually down. The old extra LEFT release fired a second mouseReleased in the
            // inventory, which put the just-picked item straight back.
            syncHwMouseButtons(ev.getButtonState());
            return true;
        }
        return action == MotionEvent.ACTION_HOVER_MOVE
                || action == MotionEvent.ACTION_HOVER_ENTER
                || action == MotionEvent.ACTION_HOVER_EXIT
                || action == MotionEvent.ACTION_MOVE;
    }

    private static final long HW_MIN_PRESS_MS = 65L;
    private final long[] hwPressAtMs = new long[5];
    private final Runnable[] hwPendingRelease = new Runnable[5];

    /**
     * Send a hardware mouse button to GLFW. A press is always forwarded immediately. A release
     * that arrives sooner than HW_MIN_PRESS_MS after its press is deferred, exactly like the
     * touch path already does, because Minecraft inventory slots act on press+release and a
     * click shorter than a game frame was being dropped (items only moved when held).
     */
    private void sendHwButton(final int btn, boolean down) {
        if (btn < 0 || btn >= hwPressAtMs.length) {
            CallbackBridge.sendUiMouseButton(btn, down);
            return;
        }
        Runnable pending = hwPendingRelease[btn];
        if (down) {
            if (pending != null) {
                mainHandler.removeCallbacks(pending);
                hwPendingRelease[btn] = null;
                CallbackBridge.sendUiMouseButton(btn, false);
            }
            hwPressAtMs[btn] = System.currentTimeMillis();
            CallbackBridge.sendUiMouseButton(btn, true);
            return;
        }
        if (pending != null) return;
        long remaining = HW_MIN_PRESS_MS - (System.currentTimeMillis() - hwPressAtMs[btn]);
        if (remaining <= 0L) {
            CallbackBridge.sendUiMouseButton(btn, false);
            return;
        }
        Runnable r = new Runnable() {
            @Override public void run() {
                hwPendingRelease[btn] = null;
                CallbackBridge.sendUiMouseButton(btn, false);
            }
        };
        hwPendingRelease[btn] = r;
        mainHandler.postDelayed(r, remaining);
    }

    private void syncHwMouseButtons(int newButtons) {
        int diff = newButtons ^ lastHwMouseButtons;
        if (diff == 0) return;
        lastHwMouseButtons = newButtons;
        if ((diff & MotionEvent.BUTTON_PRIMARY) != 0) {
            sendHwButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, (newButtons & MotionEvent.BUTTON_PRIMARY) != 0);
        }
        if ((diff & MotionEvent.BUTTON_SECONDARY) != 0) {
            sendHwButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT, (newButtons & MotionEvent.BUTTON_SECONDARY) != 0);
        }
        if ((diff & MotionEvent.BUTTON_TERTIARY) != 0) {
            sendHwButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_MIDDLE, (newButtons & MotionEvent.BUTTON_TERTIARY) != 0);
        }
        if ((diff & MotionEvent.BUTTON_BACK) != 0) {
            sendHwButton(3, (newButtons & MotionEvent.BUTTON_BACK) != 0);
        }
        if ((diff & MotionEvent.BUTTON_FORWARD) != 0) {
            sendHwButton(4, (newButtons & MotionEvent.BUTTON_FORWARD) != 0);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event == null) return super.dispatchKeyEvent(event);
        int keyCode = event.getKeyCode();
        // Keep system volume & power buttons working normally
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
                || keyCode == KeyEvent.KEYCODE_POWER) {
            return super.dispatchKeyEvent(event);
        }
        // Let on-screen phone soft keyboard / dialogs handle their own typing
        View focused = getCurrentFocus();
        boolean softKbActive = (focused != null && focused == directKeyboardInput)
                || (focused instanceof EditText && focused != directKeyboardInput);
        boolean isHardwareDevice = (event.getFlags() & KeyEvent.FLAG_SOFT_KEYBOARD) == 0
                && (event.getDeviceId() >= 0 || (event.getSource() & android.view.InputDevice.SOURCE_KEYBOARD) != 0);
        if (softKbActive && !isHardwareDevice) {
            return super.dispatchKeyEvent(event);
        }
        if (bootOverlay != null && bootOverlay.getVisibility() == View.VISIBLE) {
            return super.dispatchKeyEvent(event);
        }
        boolean isDown = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean isUp = event.getAction() == KeyEvent.ACTION_UP;
        // Hardware mouse side buttons: many USB/BT mice emit KEYCODE_BACK (with SOURCE_MOUSE) & KEYCODE_FORWARD.
        // Route them to GLFW mouse buttons 4 & 5 instead of opening the Android pause/back menu!
        boolean isMouseSource = (event.getSource() & android.view.InputDevice.SOURCE_MOUSE) != 0
                || (event.getSource() & android.view.InputDevice.SOURCE_MOUSE_RELATIVE) != 0;
        if (keyCode == KeyEvent.KEYCODE_BACK && isMouseSource) {
            if (isDown || isUp) sendHwButton(3, isDown);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_FORWARD || keyCode == KeyEvent.KEYCODE_NAVIGATE_NEXT) {
            if (isDown || isUp) sendHwButton(4, isDown);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_NAVIGATE_PREVIOUS) {
            if (isDown || isUp) sendHwButton(3, isDown);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (isUp) onBackPressed();
            return true;
        }
        int glfwKey = androidKeyToGlfw(keyCode);
        if (glfwKey == 0) {
            return super.dispatchKeyEvent(event);
        }
        if (!isDown && !isUp) return true;

        int mods = buildGlfwModifiers(event);
        CallbackBridge.setModifiers(glfwKey, isDown);
        char keyChar = '\u0000';
        if (isDown) {
            int uni = event.getUnicodeChar();
            if (uni >= 32 && uni != 127) {
                keyChar = (char) uni;
            }
        }
        // Only send press/release on initial down or up (allow repeat for Backspace/Delete/Arrows/printable typing)
        // Always forward PageUp/PageDown/Home/End/Arrows/Backspace/Delete & printable keys (including repeat)
        boolean allowRepeat = (keyChar != '\u0000')
                || glfwKey == LwjglGlfwKeycode.GLFW_KEY_BACKSPACE
                || glfwKey == 261
                || glfwKey == LwjglGlfwKeycode.GLFW_KEY_LEFT
                || glfwKey == LwjglGlfwKeycode.GLFW_KEY_RIGHT
                || glfwKey == LwjglGlfwKeycode.GLFW_KEY_UP
                || glfwKey == LwjglGlfwKeycode.GLFW_KEY_DOWN
                || glfwKey == 266
                || glfwKey == 267
                || glfwKey == 268
                || glfwKey == 269;
        if (event.getRepeatCount() == 0 || allowRepeat) {
            CallbackBridge.sendKeycode(glfwKey, keyChar, event.getScanCode(), mods, isDown);
        }
        return true;
    }

    private static int buildGlfwModifiers(KeyEvent ev) {
        int m = CallbackBridge.getCurrentMods();
        if (ev.isShiftPressed()) m |= LwjglGlfwKeycode.GLFW_MOD_SHIFT;
        if (ev.isCtrlPressed()) m |= LwjglGlfwKeycode.GLFW_MOD_CONTROL;
        if (ev.isAltPressed()) m |= LwjglGlfwKeycode.GLFW_MOD_ALT;
        if (ev.isCapsLockOn()) m |= LwjglGlfwKeycode.GLFW_MOD_CAPS_LOCK;
        if (ev.isNumLockOn()) m |= LwjglGlfwKeycode.GLFW_MOD_NUM_LOCK;
        return m;
    }

    private static int androidKeyToGlfw(int k) {
        if (k >= KeyEvent.KEYCODE_A && k <= KeyEvent.KEYCODE_Z) {
            return LwjglGlfwKeycode.GLFW_KEY_A + (k - KeyEvent.KEYCODE_A);
        }
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) {
            return LwjglGlfwKeycode.GLFW_KEY_0 + (k - KeyEvent.KEYCODE_0);
        }
        if (k >= KeyEvent.KEYCODE_F1 && k <= KeyEvent.KEYCODE_F12) {
            return LwjglGlfwKeycode.GLFW_KEY_F1 + (k - KeyEvent.KEYCODE_F1);
        }
        if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) {
            return 320 + (k - KeyEvent.KEYCODE_NUMPAD_0);
        }
        switch (k) {
            case KeyEvent.KEYCODE_ESCAPE: return LwjglGlfwKeycode.GLFW_KEY_ESCAPE;
            case KeyEvent.KEYCODE_ENTER: return LwjglGlfwKeycode.GLFW_KEY_ENTER;
            case KeyEvent.KEYCODE_NUMPAD_ENTER: return 335;
            case KeyEvent.KEYCODE_TAB: return LwjglGlfwKeycode.GLFW_KEY_TAB;
            case KeyEvent.KEYCODE_DEL: return LwjglGlfwKeycode.GLFW_KEY_BACKSPACE;
            case KeyEvent.KEYCODE_FORWARD_DEL: return 261;
            case KeyEvent.KEYCODE_INSERT: return 260;
            case KeyEvent.KEYCODE_SPACE: return LwjglGlfwKeycode.GLFW_KEY_SPACE;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return LwjglGlfwKeycode.GLFW_KEY_RIGHT;
            case KeyEvent.KEYCODE_DPAD_LEFT: return LwjglGlfwKeycode.GLFW_KEY_LEFT;
            case KeyEvent.KEYCODE_DPAD_DOWN: return LwjglGlfwKeycode.GLFW_KEY_DOWN;
            case KeyEvent.KEYCODE_DPAD_UP: return LwjglGlfwKeycode.GLFW_KEY_UP;
            case KeyEvent.KEYCODE_PAGE_UP: return 266;
            case KeyEvent.KEYCODE_PAGE_DOWN: return 267;
            case KeyEvent.KEYCODE_MOVE_HOME: return 268;
            case KeyEvent.KEYCODE_MOVE_END: return 269;
            case KeyEvent.KEYCODE_CAPS_LOCK: return LwjglGlfwKeycode.GLFW_KEY_CAPS_LOCK;
            case KeyEvent.KEYCODE_SCROLL_LOCK: return 281;
            case KeyEvent.KEYCODE_NUM_LOCK: return LwjglGlfwKeycode.GLFW_KEY_NUM_LOCK;
            case KeyEvent.KEYCODE_SYSRQ: return 283;
            case KeyEvent.KEYCODE_BREAK: return 284;
            case KeyEvent.KEYCODE_SHIFT_LEFT: return LwjglGlfwKeycode.GLFW_KEY_LEFT_SHIFT;
            case KeyEvent.KEYCODE_SHIFT_RIGHT: return LwjglGlfwKeycode.GLFW_KEY_RIGHT_SHIFT;
            case KeyEvent.KEYCODE_CTRL_LEFT: return LwjglGlfwKeycode.GLFW_KEY_LEFT_CONTROL;
            case KeyEvent.KEYCODE_CTRL_RIGHT: return 345;
            case KeyEvent.KEYCODE_ALT_LEFT: return LwjglGlfwKeycode.GLFW_KEY_LEFT_ALT;
            case KeyEvent.KEYCODE_ALT_RIGHT: return 346;
            case KeyEvent.KEYCODE_META_LEFT: return 343;
            case KeyEvent.KEYCODE_META_RIGHT: return 347;
            case KeyEvent.KEYCODE_APOSTROPHE: return 39;
            case KeyEvent.KEYCODE_PERIOD: return 46;
            case KeyEvent.KEYCODE_SLASH: return 47;
            case KeyEvent.KEYCODE_SEMICOLON: return 59;
            case KeyEvent.KEYCODE_EQUALS: return 61;
            case KeyEvent.KEYCODE_LEFT_BRACKET: return 91;
            case KeyEvent.KEYCODE_BACKSLASH: return 92;
            case KeyEvent.KEYCODE_RIGHT_BRACKET: return 93;
            case KeyEvent.KEYCODE_GRAVE: return 96;
            case KeyEvent.KEYCODE_NUMPAD_DOT: return 330;
            case KeyEvent.KEYCODE_NUMPAD_DIVIDE: return 331;
            case KeyEvent.KEYCODE_NUMPAD_MULTIPLY: return 332;
            case KeyEvent.KEYCODE_NUMPAD_ADD: return 334;
            default: return 0;
        }
    }

    void updateVirtualMouseVisibility() {
        if (virtualMouseView == null) return;
        boolean sheetOpen = settingsSheet != null && settingsSheet.getVisibility() == View.VISIBLE;
        boolean grabbing = CallbackBridge.isGrabbing();
        boolean hwCapturedMenu = hardwareMouseDetected && Build.VERSION.SDK_INT >= 26 && !sheetOpen;
        boolean bootUp = bootOverlay != null && bootOverlay.getVisibility() == View.VISIBLE;
        boolean show = (virtualMouseEnabled || hwCapturedMenu)
                && !grabbing && !bootUp && !editMode && !sheetOpen;
        if (controlsLayer != null && !hudHidden) {
            float baseAlpha = editMode
                    ? 1.0f
                    : Math.max(0.0f, Math.min(1.0f, spec != null ? (spec.hudOpacityPct / 100f) : 0.8f));
            controlsLayer.setAlpha(baseAlpha);
            if (editor != null) {
                editor.updateMenuControlVisuals(!grabbing && !editMode);
            }
        }
        if (show) {
            if ((virtualMouseX < 0f || virtualMouseY < 0f) && gameSurfaceView != null && gameSurfaceView.getWidth() > 0) {
                virtualMouseX = gameSurfaceView.getWidth() * 0.5f;
                virtualMouseY = gameSurfaceView.getHeight() * 0.5f;
                positionVirtualMouse(virtualMouseX, virtualMouseY);
            }
            virtualMouseView.setVisibility(View.VISIBLE);
            virtualMouseView.bringToFront();
        } else {
            virtualMouseView.setVisibility(View.GONE);
        }
    }

    /**
     * Applies the saved cursor size immediately to both the virtual touch cursor and the
     * hardware pointer icon. Previously the virtual cursor stayed at a fixed 24dp until the
     * slider was moved, so a saved 50% still looked large on launch.
     */
    void applyCursorSize() {
        int pct = spec != null ? Math.max(30, Math.min(200, spec.cursorSizePct)) : 100;
        if (virtualMouseView != null) {
            ViewGroup.LayoutParams lp = virtualMouseView.getLayoutParams();
            if (lp != null) {
                int base = UiKit.dp(this, 24);
                int size = Math.max(10, Math.round(base * (pct / 100f)));
                if (lp.width != size || lp.height != size) {
                    lp.width = size;
                    lp.height = size;
                    virtualMouseView.setLayoutParams(lp);
                }
            }
            virtualMouseView.setSizePct(pct);
        }
        refreshPcPointerIcons();
    }

    void positionVirtualMouse(float sx, float sy) {
        if (gameSurfaceView == null || virtualMouseView == null) return;
        int sw = Math.max(1, gameSurfaceView.getWidth());
        int sh = Math.max(1, gameSurfaceView.getHeight());
        virtualMouseX = Math.max(0f, Math.min(sw - 1f, sx));
        virtualMouseY = Math.max(0f, Math.min(sh - 1f, sy));
        int vw = Math.max(1, virtualMouseView.getWidth());
        int vh = Math.max(1, virtualMouseView.getHeight());
        // Arrow tip sits about 2/24 from the view origin at every scale.
        float tipX = vw * (2f / 24f);
        float tipY = vh * (2f / 24f);
        // Keep the visual arrow head visible even at the very bottom/right pixel while sending exact click coords.
        float drawX = Math.max(0f, Math.min(sw - vw, virtualMouseX - tipX));
        float drawY = Math.max(0f, Math.min(sh - vh, virtualMouseY - tipY));
        virtualMouseView.setX(drawX);
        virtualMouseView.setY(drawY);
        virtualMouseView.bringToFront();
        float scaleX = CallbackBridge.physicalWidth > 0 ? ((float) CallbackBridge.windowWidth / CallbackBridge.physicalWidth) : 1f;
        float scaleY = CallbackBridge.physicalHeight > 0 ? ((float) CallbackBridge.windowHeight / CallbackBridge.physicalHeight) : 1f;
        CallbackBridge.sendUiCursorPos(virtualMouseX * scaleX, virtualMouseY * scaleY);
    }

    void toggleVirtualMouseMode() {
        virtualMouseEnabled = !virtualMouseEnabled;
        updateVirtualMouseVisibility();
        if (mouseModeBtn != null) {
            mouseModeBtn.setText(virtualMouseEnabled ? "MOUSE: ON" : "MOUSE: OFF");
            mouseModeBtn.setBackground(virtualMouseEnabled ? UiKit.accentBtnBg(this) : UiKit.ghostBtnBg(this));
        mouseModeBtn.setTextColor(virtualMouseEnabled ? UiKit.ON_ACCENT : UiKit.TEXT_SECONDARY);
        }
        Toast.makeText(this, virtualMouseEnabled ? "Virtual Mouse ON (drag to move, tap to click)" : "Direct Touch Mode ON", Toast.LENGTH_SHORT).show();
    }

    void runMinecraftJvm(int winW, int winH) {
        LauncherLog.appendStage(this, "STAGE", onCreateStartNano,
                "[JVM] runMinecraftJvm started win=" + winW + "x" + winH);
        try {
            // Guard against a late or duplicate JvmBootRunnable ever reaching the native
            // launcher a second time in the same process.
            boolean ownerThread;
            synchronized (LAUNCH_LOCK) {
                ownerThread = jvmThreadStarted;
            }
            if (!ownerThread) {
                LauncherLog.append(this, "GAME", "Duplicate JVM boot runnable ignored; jvmThreadStarted=false");
                return;
            }
            List<String> mcArgs = new ArrayList<String>();

            // Mojang version JSON JVM arguments, with the same variable
            // Apply standard Minecraft version JSON placeholder substitution before launching.
            if (spec.versionJvmArgs != null && spec.versionJvmArgs.trim().length() > 0) {
                String nativeDir = getApplicationInfo().nativeLibraryDir;
                // Android's /data/app/.../lib/arm64 is read-only. Minecraft 26.3's NativeLibrariesBootstrap
                // calls Files.createDirectories() on SharedLibraryExtractPath, jna.tmpdir, and netty.workdir,
                // so ALL of those MUST point to a writable cache directory while org.lwjgl.librarypath stays on nativeDir.
                File nativeTmpDir = new File(getCacheDir(), "native-tmp");
                if (!nativeTmpDir.exists()) nativeTmpDir.mkdirs();
                new File(nativeTmpDir, "lwjgl").mkdirs();
                new File(nativeTmpDir, "jna").mkdirs();
                new File(nativeTmpDir, "netty").mkdirs();
                new File(nativeTmpDir, "java").mkdirs();
                String nativeTmpPath = nativeTmpDir.getAbsolutePath();
                String[] toks = spec.versionJvmArgs.trim().split("\\s+");
                for (int i = 0; i < toks.length; i++) {
                    String t = toks[i];
                    // MC 26.x (Java 25) bundles JNA 7.0.4 in its own jar. The Mojang version JSON can pass
                    // -Djna.boot.library.path=${natives_directory}, which points JNA at the launcher's old 6.1.6
                    // libjnidispatch.so ("incompatible JNA native library", oshi/narrator fail). Drop it so JNA
                    // unpacks its own matching native into jna.tmpdir.
                    if (spec.jreHome != null && (spec.jreHome.contains("jre21") || spec.jreHome.contains("jre25"))
                            && (t.startsWith("-Djna.boot.library.path=") || t.startsWith("-Djna.nosys="))) {
                        continue;
                    }
                    if (t.indexOf("${") < 0) { mcArgs.add(t); continue; }
                    boolean writableTmp = t.startsWith("-Djna.tmpdir=")
                            || t.startsWith("-Dio.netty.native.workdir=")
                            || t.startsWith("-Dorg.lwjgl.system.SharedLibraryExtractPath=")
                            || t.startsWith("-Djava.library.path=");
                    t = t.replace("${natives_directory}", writableTmp ? nativeTmpPath : nativeDir)
                         .replace("${library_directory}", new File(spec.jreHome).getParent())
                         .replace("${classpath_separator}", ":")
                         .replace("${version_name}", spec.mcVersion)
                         .replace("${launcher_name}", "MinevexClient")
                         .replace("${launcher_version}", LauncherStore.APP_VERSION)
                         .replace("${path}", new File(spec.gameDir, "options.txt").getAbsolutePath());
                    if (t.indexOf("${") >= 0) {
                        LauncherLog.append(this, "GAME_ERROR", "[JVM] Unresolved launch argument placeholder dropped: " + t);
                        continue;
                    }
                    mcArgs.add(t);
                }
            }

            File log4jCfg = new File(spec.componentsDir, "security/log4j-rce-patch-1.12.xml");
            if (!log4jCfg.exists()) log4jCfg = new File(spec.componentsDir, "security/log4j-rce-patch-1.7.xml");
            if (log4jCfg.exists()) mcArgs.add("-Dlog4j.configurationFile=" + log4jCfg.getAbsolutePath());
            mcArgs.add("-Dminevex.display.refreshRate=" + Math.round(Math.max(60f, detectedMaxRefreshRateHz)));
            mcArgs.add("-Dminevex.surface.mode=" + (usingAsyncTextureSurface ? "textureview" : "surfaceview"));
            mcArgs.add("-Dminevex.renderer.resolved=" + (spec.renderer != null ? spec.renderer : "auto"));

            mcArgs.add("-cp");
            mcArgs.add(spec.classpath);
            mcArgs.add(spec.mainClass);
            mcArgs.add("--username");
            mcArgs.add(spec.username);
            mcArgs.add("--version");
            mcArgs.add(spec.mcVersion);
            mcArgs.add("--gameDir");
            mcArgs.add(spec.gameDir);
            mcArgs.add("--assetsDir");
            mcArgs.add(spec.assetsDir);
            mcArgs.add("--assetIndex");
            mcArgs.add(spec.assetIndex);
            mcArgs.add("--uuid");
            mcArgs.add(spec.uuid);
            mcArgs.add("--accessToken");
            mcArgs.add(spec.accessToken != null && spec.accessToken.length() > 0 ? spec.accessToken : "0");
            mcArgs.add("--userType");
            mcArgs.add(spec.userType != null && spec.userType.length() > 0 ? spec.userType : "legacy");
            mcArgs.add("--versionType");
            mcArgs.add("MinevexClient");
            mcArgs.add("--width");
            mcArgs.add(Integer.toString(winW));
            mcArgs.add("--height");
            mcArgs.add(Integer.toString(winH));

            if (spec.serverAddress != null && spec.serverAddress.trim().length() > 0) {
                mcArgs.add("--quickPlayMultiplayer");
                mcArgs.add(spec.serverAddress.trim());
            }

            // Counts and length only: never write the classpath contents or any token.
            int classCount = 0;
            if (spec.classpath != null && spec.classpath.length() > 0) {
                classCount = 1;
                for (int i = 0; i < spec.classpath.length(); i++) {
                    if (spec.classpath.charAt(i) == ':') classCount++;
                }
            }
            int classpathLength = spec.classpath != null ? spec.classpath.length() : 0;
            LauncherLog.append(this, "STAGE", "[JVM] Classpath configured classCount=" + classCount
                    + " classpathLength=" + classpathLength);

            // A SIGSEGV/SIGABRT inside the native runtime kills this process before any Java
            // catch can run. Persist a distinct pre-launch status so recovery can tell a native
            // boot death from a stale RUNNING marker.
            writeSessionMarker("NATIVE_BOOTING", "Before JREUtils.launchMinecraftJvm", 0);
            LauncherLog.appendGame(this, "STAGE", "Entering native boot window (JVM not started yet)");
            LauncherLog.append(this, "STAGE", "[JVM] Main class loading started " + spec.mainClass);
            int code = JREUtils.launchMinecraftJvm(
                this,
                spec.jreHome,
                new File(spec.gameDir),
                new File(spec.componentsDir),
                spec.renderer,
                spec.heapMb,
                spec.jvmFlags,
                mcArgs,
                winW,
                winH
            );
            LauncherLog.append(this, "GAME", "JVM exited code=" + code
                    + " mc=" + (spec != null ? spec.mcVersion : "?")
                    + " renderer=" + (spec != null ? spec.renderer : "?")
                    + " loader=" + (spec != null ? spec.loader : "?"));
            JREUtils.trace("[Minevex] Minecraft exited with code " + code);
            // A Minecraft crash report or JVM fatal error is the real result even when the
            // native launcher returns 0. Read it before deciding the session status.
            String crashEvidence = readCrashEvidence(new File(spec.gameDir));
            int effectiveExitCode = code;
            String exitStatus;
            String exitStage;
            if (crashEvidence != null) {
                if (code == 0) effectiveExitCode = 1;
                exitStatus = "EXIT_GAME_CRASH";
                exitStage = buildFailureStage(crashEvidence + " (JVM exit code " + code + ")");
                LauncherLog.appendGame(this, "GAME_CRASH", crashEvidence);
                JREUtils.trace("[Minevex GAME CRASH] " + crashEvidence);
            } else {
                // First frame is the only success signal. A zero exit code without a rendered
                // frame is still a failed launch, never CLEAN_EXIT.
                exitStatus = code == 0
                        ? (firstGameFrameRendered ? "CLEAN_EXIT" : "EXIT_NO_FIRST_FRAME")
                        : ("EXIT_" + code);
                exitStage = (code != 0 || !firstGameFrameRendered)
                        ? buildFailureStage("JVM exited with code " + code
                                + (code == 0 ? " before first frame" : ""))
                        : "JVM exited with code 0 after first frame";
            }
            writeSessionMarker(exitStatus, exitStage, effectiveExitCode);
            // The JVM returned without ever rendering a frame: record the facts in the same
            // log the launcher debug report reads. Native signal deaths never reach this line;
            // LogcatCapture records those from the launcher process instead.
            if (!firstGameFrameRendered) {
                LauncherLog.appendGame(this, "EXIT_DIAG", exitStatus + "; JVM exited before first frame"
                        + "; exitCode=" + code
                        + "; signal=unavailable (JVM returned normally)"
                        + "; lastNativeStage=" + LogcatCapture.lastNativeStageLine(this));
            }
            appendLogLine("[Minevex] Minecraft exited with code " + code
                    + (crashEvidence != null ? " (game crash report detected)" : ""));
            mainHandler.post(new FinishGameRunnable(this, effectiveExitCode));
        } catch (Throwable t) {
            // Full failure with elapsed time goes to latest.log as well; last_crash.txt is
            // left untouched for the launcher debug report. No JVM creation retry is attempted.
            File crashFile = new File(getFilesDir(), "last_crash.txt");
            String crashState = crashFile.exists() ? ("preserved bytes=" + crashFile.length()) : "absent (not created)";
            LauncherLog.appendStage(this, "GAME_ERROR", onCreateStartNano,
                    "[JVM] runMinecraftJvm failed " + t.getClass().getName()
                    + ": " + (t.getMessage() != null ? t.getMessage() : "")
                    + " :: " + android.util.Log.getStackTraceString(t)
                    + "; last_crash.txt=" + crashState + "; no automatic JVM retry");
            String detail = t.getMessage() != null ? t.getMessage() : t.toString();
            String status = t instanceof LinkageError ? "NATIVE_BOOT_FAILURE" : "ERROR";
            String reason = (t instanceof LinkageError ? "Native runtime linkage failure: " : "JVM boot failure: ") + detail;
            String dialogContext = "JVM Boot Failure";
            if (t instanceof JREUtils.LaunchPrerequisiteException) {
                // Missing Java runtime / renderer library is a setup problem, not a JVM
                // crash. Give it its own status and an explicit log line for the debug report.
                JREUtils.LaunchPrerequisiteException p = (JREUtils.LaunchPrerequisiteException) t;
                status = p.status;
                reason = p.label + ": " + detail;
                dialogContext = p.label;
                String line = "[Minevex PREREQ] " + p.status + " :: " + reason;
                LauncherLog.appendGame(this, "PREREQ", line);
                JREUtils.trace(line);
                appendLogLine(line);
            } else {
                LauncherLog.appendGame(this, "GAME_ERROR", detail + " :: " + android.util.Log.getStackTraceString(t));
                JREUtils.trace("[Minevex ERROR] " + android.util.Log.getStackTraceString(t));
                appendLogLine("[Minevex ERROR] " + t.toString());
            }
            // LinkageError means a native runtime library (libjvm.so/libltw.so/...) failed
            // before the JVM started. Keep it distinct from a generic Java ERROR so recovery
            // can apply its native-boot path instead of ignoring it.
            writeFailureMarker(status, reason, -1);
            // The JVM thread is ending here. Release both flags only now, so no new session
            // can start while this failed one is still writing its terminal marker.
            releaseInstanceOwnership();
            mainHandler.post(new BootErrorRunnable(this, detail, dialogContext));
        }
    }

    /** Readable terminal stage: why it failed, the last boot stage that actually completed,
     *  and a bounded tail of the log already available at failure time. */
    private String buildFailureStage(String reason) {
        String stage = (reason != null && reason.length() > 0) ? reason : "Launch failed";
        String last = lastBootStage;
        if (last != null && last.length() > 0) stage += "; lastBootStage=" + last;
        String tail = recentLogTail;
        if ((tail == null || tail.length() == 0) && fatalMarkerWritten) tail = bootOnsetLogTail;
        if (tail != null && tail.length() > 0) {
            String flat = tail.replace('\r', ' ').replace('\n', ' ').trim();
            if (flat.length() > 900) flat = flat.substring(flat.length() - 900);
            if (flat.length() > 0) stage += "; logTail=" + flat;
        }
        return stage;
    }

    /** Terminal failure marker. Real failure evidence must always replace an optimistic
     *  RUNNING or CLEAN_EXIT marker, otherwise in-game crashes get uploaded as clean exits. */
    private void writeFailureMarker(String status, String reason, int exitCode) {
        writeSessionMarker(status, buildFailureStage(reason), exitCode);
    }

    /**
     * Reads the newest Minecraft crash report or JVM fatal error for the active profile.
     * Only reports written during this launch are considered, so old reports cannot be
     * mistaken for the current crash. Returns a short bounded summary for the session marker.
     */
    private String readCrashEvidence(File gameDir) {
        try {
            if (gameDir == null) return null;
            long now = System.currentTimeMillis();
            File newestReport = null;
            File[] reports = new File(gameDir, "crash-reports").listFiles();
            if (reports != null) {
                for (File f : reports) {
                    String n = f.getName();
                    if (!n.startsWith("crash-") || !n.endsWith(".txt")) continue;
                    if (newestReport == null || f.lastModified() > newestReport.lastModified()) newestReport = f;
                }
            }
            File newestHsErr = null;
            File[] roots = gameDir.listFiles();
            if (roots != null) {
                for (File f : roots) {
                    String n = f.getName();
                    if (!n.startsWith("hs_err_pid") || !n.endsWith(".log")) continue;
                    if (newestHsErr == null || f.lastModified() > newestHsErr.lastModified()) newestHsErr = f;
                }
            }
            File target = newestReport;
            if (newestHsErr != null && (target == null || newestHsErr.lastModified() > target.lastModified())) {
                target = newestHsErr;
            }
            if (target == null || now - target.lastModified() > 10L * 60L * 1000L) return null;

            StringBuilder sb = new StringBuilder();
            java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(target));
            try {
                String line;
                while ((line = reader.readLine()) != null && sb.length() < 2600) {
                    String t = line.trim();
                    boolean useful = t.startsWith("Description:")
                            || t.startsWith("java.lang.")
                            || t.startsWith("net.minecraft.")
                            || t.startsWith("Caused by:")
                            || t.startsWith("Fatal signal")
                            || t.startsWith("SIGSEGV")
                            || t.startsWith("at knot//")
                            || t.startsWith("# C") || t.startsWith("# J");
                    if (!useful) continue;
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(t);
                }
            } finally {
                reader.close();
            }
            if (sb.length() == 0) return null;
            return "Game crash " + target.getName() + ": " + sb.toString();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void writeSessionMarker(String status, String stage, int exitCode) {
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("status", status);
            o.put("stage", stage != null ? stage : "");
            o.put("exitCode", exitCode);
            o.put("mcVersion", spec != null ? spec.mcVersion : "");
            o.put("loader", spec != null ? spec.loader : "");
            o.put("renderer", spec != null ? spec.renderer : "");
            o.put("heapMb", spec != null ? spec.heapMb : 0);
            o.put("gameDir", spec != null ? spec.gameDir : "");
            o.put("timestamp", System.currentTimeMillis());
            CrossProcessFlags.write(this, CrossProcessFlags.SESSION_FILE, o);
        } catch (Throwable ignored) {}
    }

    // ==================== ON-SCREEN TOUCH KEYBINDS & DRAG EDITOR ====================

    private void buildDefaultKeybinds() {
        editor = new ControlEditor(this, new ControlEditor.FrameLayerHolder(controlsLayer, overlayRoot, keyPrefs), spec);
        editor.build();
        // Editor layer was just added above the boot overlay: put the overlay back on top
        // so the loading card covers the controls until dismissal.
        if (bootOverlay != null && overlayRoot != null) {
            try { overlayRoot.bringChildToFront(bootOverlay); } catch (Throwable ignored) {}
        }
        buildHotbar();
    }

    void buildHotbar() {
        hotbarView = null;
        for (int i = 0; i < 9; i++) hotbarSlots[i] = null;
        float hudScale = Math.max(0.70f, Math.min(1.40f, spec.hudScalePct / 100f));
        controlsLayer.setAlpha(editMode ? 1.0f : Math.max(0.0f, Math.min(1.0f, spec.hudOpacityPct / 100f)));
        if (spec.showHotbar) {
            LinearLayout hotbar = new LinearLayout(this);
            hotbar.setOrientation(LinearLayout.HORIZONTAL);
            hotbar.setBackground(UiKit.rounded(this, 0x99101827, 0x66475569, 9));
            int hbPad = UiKit.dp(this, 3);
            hotbar.setPadding(hbPad, hbPad, hbPad, hbPad);
            int slotSz = Math.round(UiKit.dp(this, 32) * hudScale);
            for (int i = 0; i < 9; i++) {
                TextView slot = new TextView(this);
                slot.setText(Integer.toString(i + 1));
                slot.setTextColor(0xFFE2E8F0);
                slot.setTextSize(11f);
                slot.setTypeface(Typeface.DEFAULT_BOLD);
                slot.setGravity(Gravity.CENTER);
                slot.setBackground(UiKit.rounded(this,
                    i == hotbarSelectedSlot ? 0xCC7C3AED : 0x66151C2E,
                    i == hotbarSelectedSlot ? 0xFFC4B5FD : 0x55334155, 6));
                LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(slotSz, slotSz);
                slLp.leftMargin = UiKit.dp(this, 1);
                slLp.rightMargin = UiKit.dp(this, 1);
                hotbarSlots[i] = slot;
                hotbar.addView(slot, slLp);
            }
            FrameLayout.LayoutParams hbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM
            );
            hbLp.bottomMargin = UiKit.dp(this, 10);
            hotbarView = hotbar;
            controlsLayer.addView(hotbar, hbLp);
        }
    }

    private int getOptionsGuiScale() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastGuiScaleCheckMs < 3000L) return cachedMcGuiScaleOpt;
        lastGuiScaleCheckMs = now;
        try {
            if (spec != null && spec.gameDir != null && spec.gameDir.length() > 0) {
                File opt = new File(spec.gameDir, "options.txt");
                if (opt.isFile()) {
                    java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(opt));
                    try {
                        String line;
                        while ((line = br.readLine()) != null) {
                            if (line.startsWith("guiScale:")) {
                                cachedMcGuiScaleOpt = Integer.parseInt(line.substring("guiScale:".length()).trim());
                                break;
                            }
                        }
                    } finally {
                        br.close();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return cachedMcGuiScaleOpt;
    }

    private static int computeMinecraftGuiScale(int fbW, int fbH, int configuredScale) {
        int scale = 1;
        while (scale < fbW && scale < fbH
                && fbW / (scale + 1) >= 320
                && fbH / (scale + 1) >= 240
                && (configuredScale == 0 || scale < configuredScale)) {
            scale++;
        }
        return Math.max(1, scale);
    }

    /** Hit-tests only the visible on-screen 1-9 hotbar overlay strip (explicit button control). */
    private int hitTestVisibleHotbarOverlay(float screenX, float screenY) {
        if (editMode || hudHidden) return -1;
        if (hotbarView != null && hotbarView.getVisibility() == View.VISIBLE
                && hotbarView.getWidth() > 0 && hotbarView.getHeight() > 0) {
            hotbarView.getLocationOnScreen(hotbarLoc);
            float padX = UiKit.dp(this, 6);
            float padY = UiKit.dp(this, 10);
            float left = hotbarLoc[0] - padX;
            float top = hotbarLoc[1] - padY;
            float right = hotbarLoc[0] + hotbarView.getWidth() + padX;
            float bottom = hotbarLoc[1] + hotbarView.getHeight() + padY;
            if (screenX >= left && screenX <= right && screenY >= top && screenY <= bottom) {
                float rel = (screenX - hotbarLoc[0]) / Math.max(1f, (float) hotbarView.getWidth());
                return Math.max(0, Math.min(8, (int) Math.floor(rel * 9f)));
            }
        }
        return -1;
    }

    private int hitTestHotbarSlot(float screenX, float screenY) {
        if (!touchScreenEnabled || touchGestureMode == 2) return -1;
        int overlaySlot = hitTestVisibleHotbarOverlay(screenX, screenY);
        if (overlaySlot >= 0) return overlaySlot;
        // 2. Even if on-screen 1-9 bar is hidden, tapping directly on Minecraft's rendered bottom-center hotbar
        // during 3D gameplay switches slots 1-9 cleanly using Minecraft's EXACT 182x22 * guiScale geometry!
        if (CallbackBridge.isGrabbing() && gameSurfaceView != null
                && gameSurfaceView.getWidth() > 0 && gameSurfaceView.getHeight() > 0) {
            gameSurfaceView.getLocationOnScreen(surfLoc);
            float sw = gameSurfaceView.getWidth();
            float sh = gameSurfaceView.getHeight();
            int fbW = CallbackBridge.windowWidth > 0 ? CallbackBridge.windowWidth : Math.round(sw);
            int fbH = CallbackBridge.windowHeight > 0 ? CallbackBridge.windowHeight : Math.round(sh);
            int guiScale = computeMinecraftGuiScale(fbW, fbH, getOptionsGuiScale());
            float barW = sw * ((182f * guiScale) / Math.max(1f, (float) fbW));
            float barH = sh * ((22f * guiScale) / Math.max(1f, (float) fbH));
            // Clamp to sensible bounds in case windowWidth hasn't synced on first frame
            if (barW < UiKit.dp(this, 160) || barW > sw * 0.92f) {
                barW = Math.min(sw * 0.48f, UiKit.dp(this, 360));
            }
            float hitH = Math.max(barH + UiKit.dp(this, 16), UiKit.dp(this, 48));
            float barLeft = surfLoc[0] + (sw - barW) * 0.5f;
            float padX = UiKit.dp(this, 6);
            float barTop = surfLoc[1] + sh - hitH;
            if (screenX >= barLeft - padX && screenX <= barLeft + barW + padX
                    && screenY >= barTop && screenY <= surfLoc[1] + sh) {
                // Inner 180px of the 182px hotbar texture holds the 9 equal 20px slots
                float borderPx = barW * (1f / 182f);
                float innerLeft = barLeft + borderPx;
                float innerW = Math.max(1f, barW - borderPx * 2f);
                float rel = (screenX - innerLeft) / innerW;
                return Math.max(0, Math.min(8, (int) Math.floor(rel * 9f)));
            }
        }
        return -1;
    }

    private void cancelPendingHotbarRelease() {
        if (hotbarReleaseTask != null) {
            mainHandler.removeCallbacks(hotbarReleaseTask);
            hotbarReleaseTask = null;
        }
        if (hotbarPendingReleaseKey >= 0) {
            CallbackBridge.sendUiKeyPress(hotbarPendingReleaseKey, false);
            hotbarPendingReleaseKey = -1;
        }
    }

    private void selectHotbarSlot(int slot) {
        if (slot < 0 || slot > 8) return;
        if (hotbarActiveSlot == slot) return;
        cancelPendingHotbarRelease();
        if (hotbarActiveSlot >= 0) {
            CallbackBridge.sendUiKeyPress(LwjglGlfwKeycode.GLFW_KEY_1 + hotbarActiveSlot, false);
        }
        hotbarActiveSlot = slot;
        hotbarSelectedSlot = slot;
        CallbackBridge.sendUiKeyPress(LwjglGlfwKeycode.GLFW_KEY_1 + slot, true);
        updateHotbarVisuals();
    }

    private void releaseHotbarSlot() {
        if (hotbarActiveSlot >= 0) {
            final int key = LwjglGlfwKeycode.GLFW_KEY_1 + hotbarActiveSlot;
            hotbarActiveSlot = -1;
            cancelPendingHotbarRelease();
            hotbarPendingReleaseKey = key;
            hotbarReleaseTask = new Runnable() {
                @Override public void run() {
                    hotbarReleaseTask = null;
                    if (hotbarPendingReleaseKey == key) {
                        hotbarPendingReleaseKey = -1;
                        CallbackBridge.sendUiKeyPress(key, false);
                    }
                }
            };
            // Hold >= 80ms (> 1 full 50ms Minecraft tick) so Minecraft never drops fast hotbar taps!
            mainHandler.postDelayed(hotbarReleaseTask, 80L);
        }
        hotbarPointerId = -1;
    }

    private void updateHotbarVisuals() {
        for (int i = 0; i < 9; i++) {
            TextView tv = hotbarSlots[i];
            if (tv == null) continue;
            boolean sel = (i == hotbarSelectedSlot);
            tv.setBackground(UiKit.rounded(this,
                sel ? 0xCC7C3AED : 0x66151C2E,
                sel ? 0xFFC4B5FD : 0x55334155, 6));
        }
    }

    // ==================== FLOATING LOGO + IN-GAME LAUNCHER SHEET ====================

    private void buildFloatingLogoButton() {
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.minevex_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        // Matte obsidian floating Minevex badge (clean hairline border, zero navy tint).
        int size = UiKit.dp(this, 42);
        int pad = UiKit.dp(this, 7);
        logo.setPadding(pad, pad, pad, pad);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(0xE20E0E12);
        btnBg.setCornerRadius(UiKit.dp(this, 12));
        btnBg.setStroke(Math.max(1, UiKit.dp(this, 1)), 0x33FFFFFF);
        logo.setBackground(btnBg);
        if (Build.VERSION.SDK_INT >= 21) {
            logo.setElevation(UiKit.dp(this, 6));
        }
        logo.setContentDescription("Minevex Quick Controls");
        logoBtn = logo;
        logo.setOnTouchListener(new LogoDragListener(this));
        (gameStage != null ? gameStage : overlayRoot).addView(logo, new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.START));
        applyLogoPosition(logo);
    }

    /** Places the logo from its persisted normalized coordinates; called after each layout pass. */
    void applyLogoPosition(View v) {
        View parent = (View) v.getParent();
        if (parent == null) return;
        int pw = parent.getWidth();
        int ph = parent.getHeight();
        if (pw <= 0 || ph <= 0) return;
        int w = v.getWidth() > 0 ? v.getWidth() : UiKit.dp(this, 40);
        int h = v.getHeight() > 0 ? v.getHeight() : UiKit.dp(this, 40);
        int inset = UiKit.dp(this, 6);
        float maxX = Math.max(inset, pw - w - inset);
        float maxY = Math.max(inset, ph - h - inset);
        float spanX = Math.max(0f, maxX - inset);
        float spanY = Math.max(0f, maxY - inset);
        v.setX(Math.max(0f, Math.min(inset + logoNormX * spanX, maxX)));
        v.setY(Math.max(0f, Math.min(inset + logoNormY * spanY, maxY)));
    }

    /** Normalizes the current top-left so the same relative spot survives rotation/profile changes. */
    void saveLogoPosition(View v) {
        View parent = (View) v.getParent();
        if (parent == null || uiPrefs == null) return;
        int pw = parent.getWidth();
        int ph = parent.getHeight();
        int w = v.getWidth();
        int h = v.getHeight();
        if (pw <= w || ph <= h) return;
        int inset = UiKit.dp(this, 6);
        float spanX = Math.max(1f, pw - w - inset * 2f);
        float spanY = Math.max(1f, ph - h - inset * 2f);
        logoNormX = Math.max(0f, Math.min(1f, (v.getX() - inset) / spanX));
        logoNormY = Math.max(0f, Math.min(1f, (v.getY() - inset) / spanY));
        uiPrefs.edit().putFloat("logo_nx", logoNormX).putFloat("logo_ny", logoNormY).apply();
    }

    private void styleFloatingLogoButton(boolean menuOpen) {
        if (logoBtn == null) return;
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(menuOpen ? 0xEE14111E : 0xE20E0E12);
        btnBg.setCornerRadius(UiKit.dp(this, 12));
        btnBg.setStroke(Math.max(1, UiKit.dp(this, menuOpen ? 2 : 1)), menuOpen ? 0xFF8B5CF6 : 0x33FFFFFF);
        logoBtn.setBackground(btnBg);
    }

    void showGameSettingsSheet() {
        if (settingsSheet == null) buildGameSettingsSheet();
        refreshGameSettingsSheet();
        styleFloatingLogoButton(true);
        settingsScrim.setVisibility(View.VISIBLE);
        settingsSheet.setVisibility(View.VISIBLE);
        settingsScrim.bringToFront();
        settingsSheet.bringToFront();
        LauncherLog.append(this, "SIGNAL", "quick controls opened");
        syncHardwarePointerCapture();
        updateVirtualMouseVisibility();
    }

    void hideGameSettingsSheet() {
        LauncherLog.append(this, "SIGNAL", "quick controls closed");
        styleFloatingLogoButton(false);
        if (settingsScrim != null) settingsScrim.setVisibility(View.GONE);
        if (settingsSheet != null) settingsSheet.setVisibility(View.GONE);
        syncHardwarePointerCapture();
        updateVirtualMouseVisibility();
    }

    private TextView sheetChevronIconView;
    private UiKit.VectorIconView sheetHeaderChevron;

    // Quick Controls side rail: 0 Home, 1 Display, 2 Controls, 3 Stats.
    private int quickSection = 0;
    private final java.util.List<View> quickRailItems = new java.util.ArrayList<View>();
    private final java.util.List<UiKit.VectorIconView> quickRailIcons = new java.util.ArrayList<UiKit.VectorIconView>();
    private final java.util.List<TextView> quickRailLabels = new java.util.ArrayList<TextView>();

    /** Live resolution (render scale) change from Quick Controls: applies to the
     *  running surface immediately and persists to the launcher setting, so the
     *  launcher and in-game resolution stay in sync both ways. */
    void applyRenderScaleLive(int pct) {
        int clamped = Math.max(40, Math.min(100, pct));
        if (spec != null) spec.renderScalePct = clamped;
        CrossProcessFlags.setInt(this, CrossProcessFlags.KEY_RENDER_SCALE_PCT, clamped);
        LauncherLog.append(this, "SIGNAL", "render scale -> " + clamped + "%");
        refreshSurfaceMetrics();
    }

    private LinearLayout makeQuickRail() {
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        rail.setBackgroundColor(0xCC0A0A0E);
        rail.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 12), UiKit.dp(this, 6), UiKit.dp(this, 12));

        FrameLayout markBox = new FrameLayout(this);
        GradientDrawable markBg = new GradientDrawable();
        markBg.setColor(0xFF17171D);
        markBg.setCornerRadius(UiKit.dp(this, 10));
        markBg.setStroke(Math.max(1, UiKit.dp(this, 1)), 0x22FFFFFF);
        markBox.setBackground(markBg);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.minevex_logo);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int markPad = UiKit.dp(this, 6);
        mark.setPadding(markPad, markPad, markPad, markPad);
        markBox.addView(mark, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(UiKit.dp(this, 38), UiKit.dp(this, 38));
        mbLp.bottomMargin = UiKit.dp(this, 14);
        rail.addView(markBox, mbLp);

        makeRailItem(rail, "home", "Home", 0);
        makeRailItem(rail, "monitor", "Display", 1);
        makeRailItem(rail, "joystick", "Controls", 2);
        makeRailItem(rail, "gauge", "Stats", 3);

        rail.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        LinearLayout closeItem = new LinearLayout(this);
        closeItem.setOrientation(LinearLayout.VERTICAL);
        closeItem.setGravity(Gravity.CENTER_HORIZONTAL);
        closeItem.setPadding(UiKit.dp(this, 2), UiKit.dp(this, 8), UiKit.dp(this, 2), UiKit.dp(this, 8));
        TextView closeLbl = UiKit.text(this, "\u00d7", 16f, 0xFFD4D4D8, true);
        closeLbl.setGravity(Gravity.CENTER);
        closeItem.addView(closeLbl, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView closeName = UiKit.text(this, "Close", 8f, 0xFFA1A1AA, true);
        closeName.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cnLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cnLp.topMargin = UiKit.dp(this, 3);
        closeItem.addView(closeName, cnLp);
        UiKit.attachSpringTouch(closeItem);
        closeItem.setContentDescription("Close Quick Controls");
        closeItem.setOnClickListener(new DismissGameSettingsClickListener(this));
        LinearLayout.LayoutParams ciLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rail.addView(closeItem, ciLp);
        return rail;
    }

    private void makeRailItem(LinearLayout rail, String iconName, String label, final int section) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setPadding(UiKit.dp(this, 2), UiKit.dp(this, 8), UiKit.dp(this, 2), UiKit.dp(this, 8));
        UiKit.VectorIconView ic = new UiKit.VectorIconView(this, iconName, 0xFFD4D4D8);
        item.addView(ic, new LinearLayout.LayoutParams(UiKit.dp(this, 19), UiKit.dp(this, 19)));
        TextView lbl = UiKit.text(this, label, 8f, 0xFFA1A1AA, true);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = UiKit.dp(this, 3);
        item.addView(lbl, llp);
        UiKit.attachSpringTouch(item);
        item.setContentDescription(label);
        item.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                quickSection = section;
                refreshGameSettingsSheet();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiKit.dp(this, 6);
        rail.addView(item, lp);
        quickRailItems.add(item);
        quickRailIcons.add(ic);
        quickRailLabels.add(lbl);
    }

    private void styleQuickRail() {
        for (int i = 0; i < quickRailItems.size(); i++) {
            boolean sel = (i == quickSection);
            quickRailItems.get(i).setBackground(sel
                ? UiKit.rounded(this, 0xFF8B5CF6, 0x38FFFFFF, 12)
                : UiKit.rounded(this, 0x00000000, 0x00000000, 12));
            quickRailIcons.get(i).setIconColor(sel ? 0xFFFFFFFF : 0xFFD4D4D8);
            quickRailLabels.get(i).setTextColor(sel ? 0xFFF5F3FF : 0xFFA1A1AA);
        }
    }

    void toggleTouchSupportLive() {
        if (!touchScreenEnabled) {
            // Turning touch back on always starts from the combined mode.
            touchScreenEnabled = true;
            touchGestureMode = 0;
            CrossProcessFlags.setBoolean(this, CrossProcessFlags.KEY_TOUCH_SUPPORT, true);
            CrossProcessFlags.setInt(this, CrossProcessFlags.KEY_TOUCH_GESTURE_MODE, 0);
            CallbackBridge.setInputBlocked(false);
            updateVirtualMouseVisibility();
            refreshGameSettingsSheet();
            Toast.makeText(this, "Touch both on: hotbar taps and hit/place gestures", Toast.LENGTH_SHORT).show();
            return;
        }
        // Cycle the gesture scope: both -> hotbar only -> hit/place only -> both.
        // Master on/off still lives in the launcher Settings toggle.
        touchGestureMode = (touchGestureMode + 1) % 3;
        CrossProcessFlags.setInt(this, CrossProcessFlags.KEY_TOUCH_GESTURE_MODE, touchGestureMode);
        String msg;
        if (touchGestureMode == 1) msg = "Hotbar only: slot taps on, hit/place taps off";
        else if (touchGestureMode == 2) msg = "Hit & Place only: attack/place taps on, hotbar taps off";
        else msg = "Touch both on: hotbar taps and hit/place gestures";
        updateVirtualMouseVisibility();
        refreshGameSettingsSheet();
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    String touchModeLabel() {
        if (!touchScreenEnabled) return "Touch Off";
        if (touchGestureMode == 1) return "Hotbar only";
        if (touchGestureMode == 2) return "Hit & Place";
        return "Touch: Both";
    }

    private void buildGameSettingsSheet() {
        settingsScrim = new FrameLayout(this);
        settingsScrim.setBackgroundColor(0x2E060609);
        settingsScrim.setVisibility(View.GONE);
        settingsScrim.setOnClickListener(new DismissGameSettingsClickListener(this));
        overlayRoot.addView(settingsScrim, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout sheet = new FrameLayout(this);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xBF0D0D11);
        cardBg.setCornerRadii(new float[] {
            UiKit.dp(this, 18), UiKit.dp(this, 18), 0, 0, 0, 0, UiKit.dp(this, 18), UiKit.dp(this, 18)
        });
        cardBg.setStroke(Math.max(1, UiKit.dp(this, 1)), 0x24FFFFFF);
        sheet.setBackground(cardBg);
        sheet.setClipToOutline(true);
        if (Build.VERSION.SDK_INT >= 21) {
            sheet.setElevation(UiKit.dp(this, 14));
        }

        // Signature crisp Minevex Purple vertical accent notch on top-left edge
        View leftGlow = new View(this);
        GradientDrawable glowGrad = new GradientDrawable();
        glowGrad.setColor(0xFF8B5CF6);
        glowGrad.setCornerRadii(new float[] {
            0, 0, UiKit.dp(this, 3), UiKit.dp(this, 3),
            UiKit.dp(this, 3), UiKit.dp(this, 3), 0, 0
        });
        leftGlow.setBackground(glowGrad);
        FrameLayout.LayoutParams glowLp = new FrameLayout.LayoutParams(UiKit.dp(this, 3), UiKit.dp(this, 34), Gravity.START | Gravity.TOP);
        glowLp.topMargin = UiKit.dp(this, 16);
        sheet.addView(leftGlow, glowLp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);

        // Left icon rail (picture-style): logo on top, icon+label sections,
        // close at the bottom. The options column sits beside it.
        card.addView(makeQuickRail(), new LinearLayout.LayoutParams(
            UiKit.dp(this, 64), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout contentCol = new LinearLayout(this);
        contentCol.setOrientation(LinearLayout.VERTICAL);
        card.addView(contentCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        // Header: Matte obsidian V mark + "MINEVEX / Quick Controls" + circular > expand + x close
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(UiKit.dp(this, 15), UiKit.dp(this, 13), UiKit.dp(this, 14), UiKit.dp(this, 11));

        FrameLayout markBox = new FrameLayout(this);
        GradientDrawable markBg = new GradientDrawable();
        markBg.setColor(0xFF17171D);
        markBg.setCornerRadius(UiKit.dp(this, 10));
        markBg.setStroke(Math.max(1, UiKit.dp(this, 1)), 0x22FFFFFF);
        markBox.setBackground(markBg);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.minevex_logo);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int markPad = UiKit.dp(this, 6);
        mark.setPadding(markPad, markPad, markPad, markPad);
        markBox.addView(mark, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        head.addView(markBox, new LinearLayout.LayoutParams(UiKit.dp(this, 34), UiKit.dp(this, 34)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView heading = UiKit.text(this, "MINEVEX", 12.5f, 0xFFFFFFFF, true);
        heading.setTypeface(UiKit.minevexFont(this, true));
        heading.setLetterSpacing(0.08f);
        String verTag = (spec != null && spec.mcVersion != null && !spec.mcVersion.isEmpty())
            ? ("Quick Controls · " + spec.mcVersion) : "Quick Controls";
        TextView sub = UiKit.text(this, verTag, 9.5f, 0xFFA1A1AA, false);
        titles.addView(heading);
        titles.addView(sub);
        LinearLayout.LayoutParams headTitleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        headTitleLp.leftMargin = UiKit.dp(this, 10);
        head.addView(titles, headTitleLp);

        // (The section rail replaces the old expand chevron.)

        FrameLayout closeCircle = new FrameLayout(this);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setShape(GradientDrawable.OVAL);
        closeBg.setColor(0xFF1A1A21);
        closeBg.setStroke(Math.max(1, UiKit.dp(this, 1)), 0x22FFFFFF);
        closeCircle.setBackground(closeBg);
        TextView closeX = UiKit.text(this, "×", 15f, 0xFFD4D4D8, true);
        closeX.setGravity(Gravity.CENTER);
        closeCircle.addView(closeX, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        UiKit.attachSpringTouch(closeCircle);
        closeCircle.setContentDescription("Close Quick Controls");
        closeCircle.setOnClickListener(new DismissGameSettingsClickListener(this));
        head.addView(closeCircle, new LinearLayout.LayoutParams(UiKit.dp(this, 28), UiKit.dp(this, 28)));

        contentCol.addView(head, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroller = new ScrollView(this);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setPadding(0, 0, 0, UiKit.dp(this, 14));
        settingsBody = new LinearLayout(this);
        settingsBody.setOrientation(LinearLayout.VERTICAL);
        settingsBody.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 14), 0);
        scroller.addView(settingsBody, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        contentCol.addView(scroller, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        sheet.addView(card, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int width = Math.min(UiKit.dp(this, 340), (int) (dm.widthPixels * 0.88f));
        overlayRoot.addView(sheet, new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT));
        sheet.setVisibility(View.GONE);
        settingsSheet = sheet;
    }

    private LinearLayout makeQuickIconTile(LinearLayout row, String iconName, String label, boolean active,
            boolean lastInRow, String contentDesc, View.OnClickListener click) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 7), UiKit.dp(this, 4), UiKit.dp(this, 7));
        GradientDrawable bg = new GradientDrawable();
        if (active) {
            bg.setColor(0xFF8B5CF6);
            bg.setStroke(Math.max(1, UiKit.dp(this, 1)), 0x38FFFFFF);
        } else {
            bg.setColor(0xFF17171D);
            bg.setStroke(Math.max(1, UiKit.dp(this, 1)), 0x1AFFFFFF);
        }
        bg.setCornerRadius(UiKit.dp(this, 11));
        tile.setBackground(bg);
        tile.setContentDescription(contentDesc);

        UiKit.VectorIconView ic = new UiKit.VectorIconView(this, iconName,
            active ? 0xFFFFFFFF : 0xFFD4D4D8);
        tile.addView(ic, new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18)));

        TextView lbl = UiKit.text(this, label, 8.8f, active ? 0xFFF5F3FF : 0xFFA1A1AA, true);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lblLp.topMargin = UiKit.dp(this, 4);
        tile.addView(lbl, lblLp);

        UiKit.attachSpringTouch(tile);
        tile.setOnClickListener(click);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 52), 1f);
        if (!lastInRow) lp.rightMargin = UiKit.dp(this, 7);
        row.addView(tile, lp);
        return tile;
    }

    private void refreshGameSettingsSheet() {
        if (settingsBody == null) return;
        settingsBody.removeAllViews();
        styleQuickRail();
        settingsHudToggleRow = null;
        if (sheetHeaderChevron != null) {
            sheetHeaderChevron.setIcon(mouseScaleExpanded ? "chevron_down" : "chevron_right");
            sheetHeaderChevron.setIconColor(mouseScaleExpanded ? 0xFFC4B5FD : 0xFFE4E4E7);
        }

        if (quickSection == 0) {
        // Row 1: Edit Keys | Mouse | Joystick | Keyboard
        LinearLayout gridRow1 = new LinearLayout(this);
        gridRow1.setOrientation(LinearLayout.HORIZONTAL);
        boolean joyOn = editor != null && editor.isJoystickModeEnabled();
        makeQuickIconTile(gridRow1, "edit", "Edit Keys", editMode, false, "Edit Keys",
            new SheetActionClickListener(this, new ToggleEditKeysClickListener(this)));
        makeQuickIconTile(gridRow1, "mouse", "Mouse", virtualMouseEnabled, false, "Virtual Mouse",
            new View.OnClickListener() {
                @Override public void onClick(View v) {
                    toggleVirtualMouseMode();
                    refreshGameSettingsSheet();
                }
            });
        makeQuickIconTile(gridRow1, "joystick", "Joystick", joyOn, false, "Joystick Mode",
            new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (editor == null) return;
                    boolean on = editor.toggleJoystickMode();
                    refreshGameSettingsSheet();
                    Toast.makeText(GameActivity.this, on
                        ? "Analog Joystick ON (push top rim for Auto-Sprint)"
                        : "Switched back to W/A/S/D keys", Toast.LENGTH_SHORT).show();
                }
            });
        makeQuickIconTile(gridRow1, "keyboard", "Keyboard", false, true, "Keyboard",
            new SheetActionClickListener(this, new OpenKeyboardOnlyClickListener(this)));
        settingsBody.addView(gridRow1, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Thin horizontal divider between icon rows
        View gridDiv = new View(this);
        gridDiv.setBackgroundColor(0x16FFFFFF);
        LinearLayout.LayoutParams gdLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 1);
        gdLp.topMargin = UiKit.dp(this, 9);
        gdLp.bottomMargin = UiKit.dp(this, 9);
        settingsBody.addView(gridDiv, gdLp);

        // Row 2: Hide HUD | Fullscreen | Live Log | Touch
        LinearLayout gridRow2 = new LinearLayout(this);
        gridRow2.setOrientation(LinearLayout.HORIZONTAL);
        boolean fsOn = isFullscreenEnabled();
        boolean logVis = logOverlay != null && logOverlay.getVisibility() == View.VISIBLE;
        makeQuickIconTile(gridRow2, hudHidden ? "eye_off" : "eye", hudHidden ? "Show HUD" : "Hide HUD", hudHidden, false, "Hide HUD",
            new SheetActionClickListener(this, new ToggleHideHudClickListener(this)));
        makeQuickIconTile(gridRow2, "monitor", "Fullscreen", fsOn, false, "Fullscreen",
            new View.OnClickListener() {
                @Override public void onClick(View v) {
                    toggleFullscreenLive();
                    refreshGameSettingsSheet();
                }
            });
        makeQuickIconTile(gridRow2, "log", "Live Log", logVis, false, "Live Log",
            new SheetActionClickListener(this, new ToggleLogClickListener(this)));
        makeQuickIconTile(gridRow2, "grid", touchModeLabel(), touchGestureMode != 0 || !touchScreenEnabled, true, "Hotbar / Hit & Place gesture mode",
            new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!touchScreenEnabled) {
                        toggleTouchSupportLive();
                        quickSection = 2;
                    } else {
                        quickSection = 2;
                    }
                    refreshGameSettingsSheet();
                }
            });
        settingsBody.addView(gridRow2, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // Display section: live Resolution (render scale). Changing it here
        // applies to the running surface immediately and persists to the
        // launcher setting (see applyRenderScaleLive), so launcher and
        // in-game resolution always stay in sync.
        if (quickSection == 1) {
            LinearLayout resBox = new LinearLayout(this);
            resBox.setOrientation(LinearLayout.VERTICAL);
            resBox.setBackground(UiKit.rounded(this, 0xFF15151B, 0x1AFFFFFF, 11));
            resBox.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 9), UiKit.dp(this, 11), UiKit.dp(this, 9));
            int curScale = spec != null ? Math.max(40, Math.min(100, spec.renderScalePct)) : 80;
            final TextView resLbl = UiKit.text(this, "Resolution · " + curScale + "%", UiKit.TEXT_CAPTION_SP, 0xFFE4E4E7, true);
            resBox.addView(resLbl);
            SeekBar resBar = new SeekBar(this);
            resBar.setMax(60); // 40% .. 100%
            resBar.setProgress(curScale - 40);
            if (Build.VERSION.SDK_INT >= 21) {
                resBar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF8B5CF6));
                resBar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
            }
            resBar.setOnSeekBarChangeListener(new ResolutionSeekListener(this, resLbl));
            resBox.addView(resBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView resHint = UiKit.text(this, "Lower is smoother but blurrier. Saved to the launcher automatically.", 9f, UiKit.MUTED, false);
            LinearLayout.LayoutParams rhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rhLp.topMargin = UiKit.dp(this, 2);
            resBox.addView(resHint, rhLp);
            LinearLayout.LayoutParams resLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            resLp.topMargin = UiKit.dp(this, 8);
            settingsBody.addView(resBox, resLp);
        }

        // Touch gesture options (expanded from the Touch tile): Both / Hotbar
        // only / Hit & Place only / Off. Off is a real option here because the
        // launcher Settings toggle is out of reach mid-game for mouse players.
        if (quickSection == 2) {
            TextView gestureLbl = UiKit.text(this, "Touch gestures", 9.5f, 0xFFA1A1AA, true);
            LinearLayout.LayoutParams glLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            glLp.topMargin = UiKit.dp(this, 10);
            settingsBody.addView(gestureLbl, glLp);

            LinearLayout segRow = new LinearLayout(this);
            segRow.setOrientation(LinearLayout.HORIZONTAL);
            segRow.setBackground(UiKit.rounded(this, 0xFF111114, 0x22FFFFFF, 10));
            int sgPad = UiKit.dp(this, 3);
            segRow.setPadding(sgPad, sgPad, sgPad, sgPad);
            LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            segLp.topMargin = UiKit.dp(this, 6);
            String[] gestureNames = new String[] { "Both", "Hotbar", "Hit & Place", "Off" };
            int currentMode = !touchScreenEnabled ? 3 : touchGestureMode;
            for (int i = 0; i < 4; i++) {
                final int mode = i;
                TextView seg = UiKit.text(this, gestureNames[i], 9.5f,
                        i == currentMode ? 0xFFFFFFFF : 0xFFA1A1AA, true);
                seg.setGravity(Gravity.CENTER);
                seg.setSingleLine(true);
                seg.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6));
                seg.setBackground(i == currentMode
                        ? UiKit.rounded(this, 0xFF8B5CF6, 0x38FFFFFF, 8)
                        : UiKit.rounded(this, 0x00000000, 0x00000000, 8));
                UiKit.attachSpringTouch(seg);
                seg.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (mode == 3) {
                            touchScreenEnabled = false;
                            CrossProcessFlags.setBoolean(GameActivity.this, CrossProcessFlags.KEY_TOUCH_SUPPORT, false);
                            CallbackBridge.setInputBlocked(true);
                            LauncherLog.append(GameActivity.this, "SIGNAL", "touch gestures OFF");
                            handleSurfacePointerCancel();
                            passthroughLookPointerId = -1;
                            if (editor != null) editor.releaseAllHeldKeys();
                            Toast.makeText(GameActivity.this, "Touch off (mouse only)", Toast.LENGTH_SHORT).show();
                        } else {
                            touchScreenEnabled = true;
                            touchGestureMode = mode;
                            CrossProcessFlags.setBoolean(GameActivity.this, CrossProcessFlags.KEY_TOUCH_SUPPORT, true);
                            CrossProcessFlags.setInt(GameActivity.this, CrossProcessFlags.KEY_TOUCH_GESTURE_MODE, mode);
                            LauncherLog.append(GameActivity.this, "SIGNAL", "touch gesture mode=" + mode);
                            CallbackBridge.setInputBlocked(false);
                            Toast.makeText(GameActivity.this,
                                    mode == 1 ? "Hotbar only: hit/place taps off"
                                            : mode == 2 ? "Hit & Place only: hotbar taps off"
                                            : "Touch both on",
                                    Toast.LENGTH_SHORT).show();
                        }
                        updateVirtualMouseVisibility();
                        refreshGameSettingsSheet();
                    }
                });
                segRow.addView(seg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            settingsBody.addView(segRow, segLp);
        }

        // Bottom Layout Selector Pill ("Layout: <name> ▾")
        if (quickSection == 0 && editor != null) {
            LinearLayout layoutPill = new LinearLayout(this);
            layoutPill.setOrientation(LinearLayout.HORIZONTAL);
            layoutPill.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable lpBg = new GradientDrawable();
            lpBg.setColor(0xFF17171D);
            lpBg.setCornerRadius(UiKit.dp(this, 11));
            lpBg.setStroke(Math.max(1, UiKit.dp(this, 1)), 0x1EFFFFFF);
            layoutPill.setBackground(lpBg);
            layoutPill.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 9), UiKit.dp(this, 12), UiKit.dp(this, 9));

            UiKit.VectorIconView layersIc = new UiKit.VectorIconView(this, "layers", 0xFFA78BFA);
            LinearLayout.LayoutParams liLp = new LinearLayout.LayoutParams(UiKit.dp(this, 16), UiKit.dp(this, 16));
            liLp.rightMargin = UiKit.dp(this, 8);
            layoutPill.addView(layersIc, liLp);

            TextView layoutLabel = UiKit.text(this, "Layout: " + editor.getActiveLayoutName(), 11f, 0xFFF4F4F5, true);
            layoutLabel.setSingleLine(true);
            layoutLabel.setEllipsize(TextUtils.TruncateAt.END);
            layoutPill.addView(layoutLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            UiKit.VectorIconView chevDown = new UiKit.VectorIconView(this, "chevron_down", 0xFFA1A1AA);
            layoutPill.addView(chevDown, new LinearLayout.LayoutParams(UiKit.dp(this, 15), UiKit.dp(this, 15)));

            UiKit.attachSpringTouch(layoutPill);
            layoutPill.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (settingsSheet != null) settingsSheet.setVisibility(View.GONE);
                    if (settingsScrim != null) settingsScrim.setVisibility(View.GONE);
                    if (editor != null) {
                        editor.showLayoutSwitcherDialog(new Runnable() {
                            @Override public void run() { refreshGameSettingsSheet(); }
                        });
                    }
                }
            });
            LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pillLp.topMargin = UiKit.dp(this, 10);
            settingsBody.addView(layoutPill, pillLp);
        }

        // Controls section drawer: Live Mouse Speed (1..600%), Cursor Size, Quick Keys
        if (quickSection == 2) {
            LinearLayout msBox = new LinearLayout(this);
            msBox.setOrientation(LinearLayout.VERTICAL);
            msBox.setBackground(UiKit.rounded(this, 0xFF15151B, 0x1AFFFFFF, 11));
            msBox.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 9), UiKit.dp(this, 11), UiKit.dp(this, 9));

            int curSpeed = Math.max(1, Math.min(600, mouseSpeedPct));
            final TextView speedLbl = UiKit.text(this, "Mouse Speed · " + curSpeed + "%", UiKit.TEXT_CAPTION_SP, 0xFFE4E4E7, true);
            msBox.addView(speedLbl);
            SeekBar speedBar = new SeekBar(this);
            speedBar.setMax(599); // 1% .. 600%
            speedBar.setProgress(curSpeed - 1);
            if (Build.VERSION.SDK_INT >= 21) {
                speedBar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF8B5CF6));
                speedBar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
            }
            speedBar.setOnSeekBarChangeListener(new MouseSpeedSeekListener(this, speedLbl));
            msBox.addView(speedBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            int cursorSize = spec != null ? Math.max(30, Math.min(200, spec.cursorSizePct)) : 100;
            final TextView sizeLbl = UiKit.text(this, "Cursor Size · " + cursorSize + "%", UiKit.TEXT_CAPTION_SP, 0xFFE4E4E7, true);
            LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slLp.topMargin = UiKit.dp(this, 4);
            msBox.addView(sizeLbl, slLp);
            SeekBar sizeBar = new SeekBar(this);
            sizeBar.setMax(170); // 30% .. 200%
            sizeBar.setProgress(cursorSize - 30);
            if (Build.VERSION.SDK_INT >= 21) {
                sizeBar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF8B5CF6));
                sizeBar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
            }
            sizeBar.setOnSeekBarChangeListener(new CursorSizeSeekListener(this, sizeLbl));
            msBox.addView(sizeBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout quickRow = new LinearLayout(this);
            quickRow.setOrientation(LinearLayout.HORIZONTAL);
            sheetGridButton(quickRow, "ESC", new SheetActionClickListener(this,
                new TapKeyClickListener(LwjglGlfwKeycode.GLFW_KEY_ESCAPE)));
            sheetGridButton(quickRow, "CHAT", new SheetActionClickListener(this,
                new ChatDialogClickListener(this)));
            if (spec != null && spec.showDebugKeys) {
                sheetGridButton(quickRow, "F3", new SheetActionClickListener(this,
                    new TapKeyClickListener(editor != null
                        ? editor.findBoundKeyCode("F3", LwjglGlfwKeycode.GLFW_KEY_F3)
                        : LwjglGlfwKeycode.GLFW_KEY_F3)));
                sheetGridButton(quickRow, "F5", new SheetActionClickListener(this,
                    new TapKeyClickListener(editor != null
                        ? editor.findBoundKeyCode("F5", LwjglGlfwKeycode.GLFW_KEY_F5)
                        : LwjglGlfwKeycode.GLFW_KEY_F5)));
            }
            LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qrLp.topMargin = UiKit.dp(this, 6);
            msBox.addView(quickRow, qrLp);

            LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            boxLp.topMargin = UiKit.dp(this, 8);
            settingsBody.addView(msBox, boxLp);

            String renderer = spec != null && spec.renderer != null && spec.renderer.length() > 0 ? spec.renderer : "auto";
            sheetInfo(renderer + " · Scale " + (spec != null ? spec.renderScalePct : 75) + "% · Touch: "
                + (touchScreenEnabled ? "ON" : "OFF (Buttons+Mouse)"));
        }

        if (quickSection == 3) {
            sheetSection("Status");
            String renderer2 = spec != null && spec.renderer != null && spec.renderer.length() > 0 ? spec.renderer : "auto";
            sheetInfo(renderer2 + " · Scale " + (spec != null ? spec.renderScalePct : 75) + "% · Touch: "
                + (touchScreenEnabled ? "ON" : "OFF (Buttons+Mouse)"));
            LinearLayout logRow = new LinearLayout(this);
            logRow.setOrientation(LinearLayout.HORIZONTAL);
            makeQuickIconTile(logRow, "log", "Live Log", logOverlay != null && logOverlay.getVisibility() == View.VISIBLE, true, "Live Log",
                new SheetActionClickListener(this, new ToggleLogClickListener(this)));
            LinearLayout.LayoutParams lrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lrLp.topMargin = UiKit.dp(this, 8);
            settingsBody.addView(logRow, lrLp);
        }
    }

    private void sheetSection(String label) {
        TextView tv = UiKit.sectionLabel(this, label);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiKit.dp(this, 10);
        settingsBody.addView(tv, lp);
    }

    private TextView sheetInfo(String text) {
        TextView tv = UiKit.text(this, text, UiKit.TEXT_CAPTION_SP, UiKit.MUTED, false);
        tv.setMaxLines(3);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiKit.dp(this, 4);
        settingsBody.addView(tv, lp);
        return tv;
    }

    private void sheetSeeker(String label, int progress, int max, SeekBar.OnSeekBarChangeListener l) {
        TextView tv = UiKit.text(this, label, UiKit.TEXT_CAPTION_SP, UiKit.MUTED, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiKit.dp(this, 4);
        settingsBody.addView(tv, lp);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(progress);
        sb.setOnSeekBarChangeListener(l);
        settingsBody.addView(sb, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private TextView sheetAction(String text, boolean primary, View.OnClickListener l) {
        TextView tv = UiKit.text(this, text, UiKit.TEXT_BODY_SP, UiKit.TEXT, true);
        UiKit.applyButtonStyle(tv, primary);
        tv.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiKit.dp(this, 6);
        settingsBody.addView(tv, lp);
        return tv;
    }

    private TextView sheetGridButton(LinearLayout row, String text, View.OnClickListener l) {
        TextView tv = UiKit.text(this, text, UiKit.TEXT_CAPTION_SP, UiKit.TEXT_SECONDARY, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(UiKit.ghostBtnBg(this));
        tv.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 6), UiKit.dp(this, 4), UiKit.dp(this, 6));
        tv.setOnClickListener(l);
        UiKit.attachSpringTouch(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = UiKit.dp(this, 3);
        lp.rightMargin = UiKit.dp(this, 3);
        row.addView(tv, lp);
        return tv;
    }

    private LinearLayout.LayoutParams sheetRowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiKit.dp(this, 6);
        return lp;
    }

    private void buildLogDrawer() {
        logOverlay = new FrameLayout(this);
        logOverlay.setBackground(UiKit.rounded(this, 0xF20C0C10, 0x28FFFFFF, 14));
        logOverlay.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 8), UiKit.dp(this, 10), UiKit.dp(this, 10));
        logOverlay.setVisibility(View.GONE);

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        logHeaderTitle = UiKit.text(this, "Live Minecraft Log (latest.log)", 11f, 0xFFF8FAFC, true);
        hdr.addView(logHeaderTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView copyBtn = UiKit.text(this, "Copy", 10f, 0xFFCBD5E1, true);
        copyBtn.setBackground(UiKit.rounded(this, 0xFF151C2E, UiKit.BORDER, 6));
        copyBtn.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 4), UiKit.dp(this, 9), UiKit.dp(this, 4));
        copyBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null && logTextView != null) {
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("minevex_log", logTextView.getText()));
                        Toast.makeText(GameActivity.this, "Copied live log", Toast.LENGTH_SHORT).show();
                    }
                } catch (Throwable ignored) {}
            }
        });
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cpLp.rightMargin = UiKit.dp(this, 6);
        hdr.addView(copyBtn, cpLp);

        TextView closeBtn = UiKit.text(this, "Close", 10f, 0xFFF8FAFC, true);
        closeBtn.setBackground(UiKit.rounded(this, 0xFF334155, UiKit.BORDER, 6));
        closeBtn.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 4), UiKit.dp(this, 9), UiKit.dp(this, 4));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                logOverlay.setVisibility(View.GONE);
            }
        });
        hdr.addView(closeBtn);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = UiKit.dp(this, 6);
        wrap.addView(hdr, hLp);

        logScrollView = new ScrollView(this);
        logTextView = new TextView(this);
        logTextView.setTextColor(0xFFE2E8F0);
        logTextView.setTextSize(9.8f);
        logTextView.setTypeface(Typeface.MONOSPACE);
        logTextView.setTextIsSelectable(true);
        logTextView.setText("Waiting for Minecraft live log...\n");
        logScrollView.addView(logTextView);
        wrap.addView(logScrollView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ));

        logOverlay.addView(wrap, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            UiKit.dp(this, 480), UiKit.dp(this, 240), Gravity.CENTER_HORIZONTAL | Gravity.TOP
        );
        lp.topMargin = UiKit.dp(this, 36);
        overlayRoot.addView(logOverlay, lp);
    }

    void toggleEditMode() {
        editMode = !editMode;
        if (!editMode && hudHidden) {
            hudHidden = false;
            if (editor != null) editor.setHudHidden(false);
            if (controlsLayer != null) controlsLayer.setVisibility(View.VISIBLE);
            if (hideHudBtn != null) hideHudBtn.setText("HIDE HUD");
            if (settingsHudToggleRow != null) UiKit.setToggleLineChecked(settingsHudToggleRow, false);
        }
        if (editor != null) editor.setEditMode(editMode);
        if (logoBtn != null) logoBtn.setVisibility(editMode ? View.GONE : View.VISIBLE);
        if (editMode) hideGameSettingsSheet();
        updateVirtualMouseVisibility();
        if (editModeBtn != null) {
            editModeBtn.setText(editMode ? "DONE EDIT" : "EDIT KEYS");
            editModeBtn.setBackground(editMode ? UiKit.accentBtnBg(this) : UiKit.ghostBtnBg(this));
            editModeBtn.setTextColor(editMode ? UiKit.ON_ACCENT : UiKit.TEXT_SECONDARY);
        }
        Toast.makeText(this, editMode ? "Tap a key to edit/delete · drag to move" : "Control layout saved", Toast.LENGTH_SHORT).show();
    }

    void editorDone() {
        editMode = false;
        if (hudHidden) {
            hudHidden = false;
            if (editor != null) editor.setHudHidden(false);
            if (controlsLayer != null) controlsLayer.setVisibility(View.VISIBLE);
            if (hideHudBtn != null) hideHudBtn.setText("HIDE HUD");
            if (settingsHudToggleRow != null) UiKit.setToggleLineChecked(settingsHudToggleRow, false);
        }
        if (editor != null) editor.setEditMode(false);
        if (logoBtn != null) logoBtn.setVisibility(View.VISIBLE);
        updateVirtualMouseVisibility();
        if (editModeBtn != null) {
            editModeBtn.setText("EDIT KEYS");
            editModeBtn.setBackground(UiKit.ghostBtnBg(this));
        }
    }

    void toggleHideHud() {
        hudHidden = !hudHidden;
        if (editor != null) {
            editor.setHudHidden(hudHidden);
        } else {
            controlsLayer.setVisibility(hudHidden ? View.GONE : View.VISIBLE);
        }
        if (hideHudBtn != null) hideHudBtn.setText(hudHidden ? "SHOW HUD" : "HIDE HUD");
        if (settingsHudToggleRow != null) UiKit.setToggleLineChecked(settingsHudToggleRow, hudHidden);
        Toast.makeText(this, hudHidden ? "Controls hidden — tap SHOW (top-right) to restore" : "Controls visible", Toast.LENGTH_SHORT).show();
    }

    void toggleLogOverlay() {
        boolean show = logOverlay.getVisibility() != View.VISIBLE;
        logOverlay.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            lastMcLogLen = -1L;
            lastMcLogMod = -1L;
            refreshLiveLogOverlay();
            scheduleLogOverlayPoll();
        }
    }

    private void scheduleLogOverlayPoll() {
        if (logPollScheduled || mainHandler == null) return;
        logPollScheduled = true;
        mainHandler.postDelayed(new Runnable() {
            @Override public void run() {
                logPollScheduled = false;
                if (logOverlay != null && logOverlay.getVisibility() == View.VISIBLE && !isFinishing()) {
                    refreshLiveLogOverlay();
                    scheduleLogOverlayPoll();
                }
            }
        }, 550);
    }

    /** Reads the REAL live Minecraft logs/latest.log (falling back to live JVM logBuffer during early boot). */
    private void refreshLiveLogOverlay() {
        if (logTextView == null) return;
        try {
            File mcLog = (spec != null && spec.gameDir != null && spec.gameDir.length() > 0)
                    ? new File(new File(spec.gameDir, "logs"), "latest.log") : null;
            if (mcLog != null && mcLog.isFile() && mcLog.length() > 0) {
                long len = mcLog.length();
                long mod = mcLog.lastModified();
                if (len != lastMcLogLen || mod != lastMcLogMod) {
                    lastMcLogLen = len;
                    lastMcLogMod = mod;
                    String tail = readFileTailUtf8(mcLog, 28 * 1024);
                    if (logHeaderTitle != null) {
                        logHeaderTitle.setText("Live Minecraft Log · logs/latest.log (" + MinecraftEngine.formatFileSize(len) + ")");
                    }
                    logTextView.setText(tail);
                    logScrollView.post(new Runnable() {
                        @Override public void run() {
                            if (logScrollView != null) logScrollView.fullScroll(View.FOCUS_DOWN);
                        }
                    });
                }
                return;
            }
        } catch (Throwable ignored) {}

        // Before Minecraft creates logs/latest.log (early JVM/Fabric startup), show real live JVM stream
        if (logHeaderTitle != null) {
            logHeaderTitle.setText("Live JVM / Fabric Boot Log");
        }
        String bufStr = logBuffer.toString();
        if (bufStr.length() > 0) {
            logTextView.setText(bufStr);
            logScrollView.post(new Runnable() {
                @Override public void run() {
                    if (logScrollView != null) logScrollView.fullScroll(View.FOCUS_DOWN);
                }
            });
        }
    }

    private static String readFileTailUtf8(File file, int maxBytes) throws Exception {
        java.io.RandomAccessFile raf = new java.io.RandomAccessFile(file, "r");
        try {
            long len = raf.length();
            long start = Math.max(0L, len - maxBytes);
            raf.seek(start);
            byte[] buf = new byte[(int) (len - start)];
            raf.readFully(buf);
            String s = new String(buf, java.nio.charset.StandardCharsets.UTF_8);
            if (start > 0) {
                int nl = s.indexOf('\n');
                if (nl >= 0 && nl + 1 < s.length()) s = "...(earlier lines omitted)...\n" + s.substring(nl + 1);
            }
            return s;
        } finally {
            try { raf.close(); } catch (Throwable ignored) {}
        }
    }

    // ==================== CHAT PREVIEW (ABOVE ANDROID KEYBOARD) ====================

    /** Minevex-themed preview of the current chat draft, kept above the software keyboard. */
    private void buildChatPreview() {
        if (chatPreviewBox != null || overlayRoot == null) return;
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 8));
            box.setBackground(UiKit.roundedStroke(this, 0xEE0D0D11, 0xFF8B5CF6, 12f, 1.2f));
            box.setClickable(false);

            box.addView(UiKit.text(this, "MINEVEX CHAT", 10f, UiKit.ACCENT_LIGHT, true));

            chatPreviewText = UiKit.text(this, "", 13f, UiKit.TEXT, false);
            chatPreviewText.setSingleLine(false);
            chatPreviewText.setMaxLines(3);
            chatPreviewText.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.topMargin = UiKit.dp(this, 4);
            box.addView(chatPreviewText, tp);

            TextView send = UiKit.text(this, "SEND", 11f, UiKit.TEXT, true);
            send.setBackground(UiKit.accentBtnBg(this));
        send.setTextColor(UiKit.ON_ACCENT);
            send.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
            send.setOnClickListener(new ChatPreviewSendClickListener(this));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.gravity = Gravity.END;
            sp.topMargin = UiKit.dp(this, 6);
            box.addView(send, sp);

            int width = Math.min(UiKit.dp(this, 380),
                getResources().getDisplayMetrics().widthPixels - UiKit.dp(this, 32));
            chatPreviewBox = box;
            chatPreviewBox.setVisibility(View.GONE);
            overlayRoot.addView(chatPreviewBox, new FrameLayout.LayoutParams(
                Math.max(1, width), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            chatPreviewBox.setY(UiKit.dp(this, 64));

            // Reposition when the IME resizes the visible area so the box is never covered.
            chatKeyboardLayoutListener = new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override public void onGlobalLayout() { positionChatPreview(); }
            };
            overlayRoot.getViewTreeObserver().addOnGlobalLayoutListener(chatKeyboardLayoutListener);
        } catch (Throwable t) {
            // Preview is optional. The real Minecraft chat keeps working without it.
            chatPreviewBox = null;
            chatPreviewText = null;
            try {
                LauncherLog.append(this, "GAME_ERROR", "Chat preview unavailable: " + t);
            } catch (Throwable ignored) {}
        }
    }

    /** Places the preview just above the keyboard, falling back to the top area. */
    private void positionChatPreview() {
        if (chatPreviewBox == null || chatPreviewBox.getVisibility() != View.VISIBLE) return;
        try {
            Rect visible = new Rect();
            overlayRoot.getWindowVisibleDisplayFrame(visible);
            int keyboardH = overlayRoot.getHeight() - visible.bottom;
            float target;
            if (keyboardH > UiKit.dp(this, 100)) {
                target = Math.max(UiKit.dp(this, 8),
                    visible.bottom - visible.top - chatPreviewBox.getHeight() - UiKit.dp(this, 10));
            } else {
                target = UiKit.dp(this, 64);
            }
            if (Math.abs(chatPreviewBox.getY() - target) > 1f) chatPreviewBox.setY(target);
        } catch (Throwable ignored) {}
    }

    void showChatPreview() {
        mainHandler.post(new Runnable() {
            @Override public void run() {
                if (chatPreviewBox == null) return;
                try {
                    synchronized (chatDraft) { chatDraft.setLength(0); }
                    chatPreviewText.setText("");
                    chatPreviewBox.setVisibility(View.VISIBLE);
                    chatPreviewBox.setY(UiKit.dp(GameActivity.this, 64));
                    positionChatPreview();
                } catch (Throwable ignored) {}
            }
        });
    }

    void appendChatPreview(final char ch) {
        mainHandler.post(new Runnable() {
            @Override public void run() {
                if (chatPreviewBox == null || chatPreviewBox.getVisibility() != View.VISIBLE) return;
                try {
                    synchronized (chatDraft) {
                        if (chatDraft.length() >= 512) return;
                        chatDraft.append(ch);
                        chatPreviewText.setText(chatDraft.toString());
                    }
                    positionChatPreview();
                } catch (Throwable ignored) {}
            }
        });
    }

    void backspaceChatPreview() {
        mainHandler.post(new Runnable() {
            @Override public void run() {
                if (chatPreviewBox == null || chatPreviewBox.getVisibility() != View.VISIBLE) return;
                try {
                    synchronized (chatDraft) {
                        if (chatDraft.length() > 0) chatDraft.deleteCharAt(chatDraft.length() - 1);
                        chatPreviewText.setText(chatDraft.toString());
                    }
                    positionChatPreview();
                } catch (Throwable ignored) {}
            }
        });
    }

    void closeChatPreview() {
        mainHandler.post(new Runnable() {
            @Override public void run() {
                synchronized (chatDraft) { chatDraft.setLength(0); }
                if (chatPreviewBox == null) return;
                try { chatPreviewBox.setVisibility(View.GONE); } catch (Throwable ignored) {}
            }
        });
    }

    private void removeChatPreviewLayoutListener() {
        if (chatPreviewBox == null || chatKeyboardLayoutListener == null) return;
        try {
            overlayRoot.getViewTreeObserver().removeOnGlobalLayoutListener(chatKeyboardLayoutListener);
        } catch (Throwable ignored) {}
        chatKeyboardLayoutListener = null;
    }

    /** Opens Minecraft's real in-game chat box (T) and immediately pops up the Android keyboard. */
    void showChatInputDialog() {
        CallbackBridge.sendKeyTap(LwjglGlfwKeycode.GLFW_KEY_T);
        mainHandler.postDelayed(new Runnable() {
            @Override public void run() { openDirectSoftKeyboard(); }
        }, 70);
    }

    private boolean softKeyboardOpen = false;

    /** Triggered by the "Keyboard (Phone)" special keybind (standalone toggle or paired with Chat T). */
    void openSoftKeyboardFromKeybind(final boolean toggleIfOpen, long delayMs) {
        Runnable task = new Runnable() {
            @Override public void run() {
                if (toggleIfOpen && softKeyboardOpen && directKeyboardInput != null && directKeyboardInput.hasFocus()) {
                    hideDirectSoftKeyboard();
                } else {
                    openDirectSoftKeyboard();
                }
            }
        };
        if (delayMs > 0L) mainHandler.postDelayed(task, delayMs);
        else mainHandler.post(task);
    }

    /** Pops up the native Android keyboard directly without opening chat (for chat, signs, server IP, search). */
    void openDirectSoftKeyboard() {
        if (directKeyboardInput == null) return;
        // Both CHAT and the standalone KEYBD button come through here. Always show the
        // preview, otherwise the keyboard opens with no visible text field.
        showChatPreview();
        softKeyboardOpen = true;
        directKeyboardInput.resetComposing();
        directKeyboardInput.setVisibility(View.VISIBLE);
        directKeyboardInput.setFocusable(true);
        directKeyboardInput.setFocusableInTouchMode(true);
        directKeyboardInput.setText("");
        directKeyboardInput.requestFocus();
        directKeyboardInput.post(new Runnable() {
            @Override public void run() {
                if (directKeyboardInput == null) return;
                directKeyboardInput.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    boolean shown = imm.showSoftInput(directKeyboardInput, InputMethodManager.SHOW_IMPLICIT);
                    if (!shown) {
                        imm.showSoftInput(directKeyboardInput, InputMethodManager.SHOW_FORCED);
                    }
                }
                if (Build.VERSION.SDK_INT >= 30) {
                    try {
                        android.view.WindowInsetsController wic = directKeyboardInput.getWindowInsetsController();
                        if (wic != null) wic.show(android.view.WindowInsets.Type.ime());
                    } catch (Throwable ignored) {}
                }
            }
        });
    }

    void hideDirectSoftKeyboard() {
        softKeyboardOpen = false;
        // Closing the keyboard always closes the preview with it.
        closeChatPreview();
        if (directKeyboardInput == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(directKeyboardInput.getWindowToken(), 0);
        }
        directKeyboardInput.clearFocus();
    }

    void appendLogLine(String text) {
        if (text == null) return;
        // Every JVM log line used to be posted to the UI thread. Heavy logging (for example
        // repeated OSHI stack traces) flooded the main looper and caused input ANRs and frame
        // drops. Keep all boot and debug-drawer diagnostics, but stop posting during gameplay.
        if (firstGameFrameRendered && (logOverlay == null || logOverlay.getVisibility() != View.VISIBLE)) return;
        mainHandler.post(new AppendLogRunnable(this, text));
    }

    void onLogAppendedUi(String text) {
        lastLogAtMs = System.currentTimeMillis();
        trackBootMilestones(text);
        if (text.contains("Starting Minecraft JVM") || text.contains("Loading OpenJDK 21")) {
            jvmLaunchSeen = true;
        }
        if (logBuffer.length() > 14000) {
            logBuffer.delete(0, 6000);
        }
        logBuffer.append(text);
        if (!text.endsWith("\n")) logBuffer.append('\n');
        String tail = recentLogTail + text;
        if (!text.endsWith("\n")) tail += "\n";
        if (tail.length() > 1200) tail = tail.substring(tail.length() - 1200);
        recentLogTail = tail;
        // Latch Fabric mod incompatibility BEFORE JVM shutdown triggers a secondary native SIGSEGV!
        // Gated on jvmLaunchSeen: logcat backlog from PREVIOUS launches must never
        // latch this launch's fatal guard (it permanently blocked boot dismissal).
        if (!fatalMarkerWritten && !firstGameFrameRendered && jvmLaunchSeen
                && (text.contains("Incompatible mods found!") || text.contains("Mod resolution failed"))) {
            fatalMarkerWritten = true;
            fatalFrameGuard = true;
            bootDebug("fatal latch=mod-incompatible line=" + text.trim());
            bootOnsetLogTail = tail;
            recentLogTail = tail;
            timerActive = false;
            writeFailureMarker("EXIT_MOD_INCOMPATIBLE", "Incompatible Fabric mod conflict detected: " + text.trim(), 1);
            incompatDetail.append(text.trim()).append('\n');
            // Fabric prints the offending mod list right after this warning; give it a
            // moment to arrive, then tell the player exactly which mods conflict instead
            // of leaving them staring at a red/stuck screen with no explanation.
            if (mainHandler != null) mainHandler.postDelayed(new ModIncompatDialogRunnable(this), 2500L);
        }
        // A fatal native signal is a terminal launch failure even when no Java exception is
        // thrown. Record it once, with the stage and log tail already available.
        if (!fatalMarkerWritten && !firstGameFrameRendered && jvmLaunchSeen && looksLikeFatalSignal(text)) {
            fatalMarkerWritten = true;
            // Latched immediately on the main thread: a queued surface-update callback must
            // never turn a fatal signal into CLEAN_EXIT.
            fatalFrameGuard = true;
            bootDebug("fatal latch=native-signal line=" + text.trim());
            bootOnsetLogTail = tail;
            recentLogTail = tail;
            timerActive = false;
            writeFailureMarker("EXIT_NATIVE_SIGNAL", "Fatal native signal in JVM log: " + text.trim(), -1);
            boolean jvmLive;
            synchronized (LAUNCH_LOCK) {
                jvmLive = jvmThreadStarted;
            }
            if (!jvmLive) releaseInstanceOwnership();
        }
        // Collect the Fabric incompatible-mod list lines that follow the latch warning.
        if (fatalFrameGuard && !firstGameFrameRendered && incompatDetail.length() < 2000) {
            String t = text.trim();
            String lt = t.toLowerCase(java.util.Locale.US);
            if (lt.contains("incompatible") || lt.contains("requires") || lt.contains("breaks")
                    || lt.contains("conflicts with") || t.startsWith("- ") || t.contains(".jar")) {
                incompatDetail.append(t).append('\n');
            }
        }
        // Update on-screen log drawer ONLY while it is actually visible (zero FPS overhead when closed!)
        if (logTextView != null && logOverlay != null && logOverlay.getVisibility() == View.VISIBLE) {
            refreshLiveLogOverlay();
        }
        // The boot overlay must keep tracking real signals even after the surface callback
        // flips jvmStarted; updateBootProgressFromLog self-guards on firstGameFrameRendered.
        updateBootProgressFromLog(text);
    }

    private void trackBootMilestones(String text) {
        if (text == null || text.length() == 0) return;
        String lower = text.toLowerCase();
        if (!milestoneJvmCreated && (lower.contains("[main/") || lower.contains("[render thread/")
                || lower.contains("setting user:"))) {
            milestoneJvmCreated = true;
            LauncherLog.append(this, "GAME", "JVM created successfully");
        }
        if (!milestoneMainClassInvoked && (lower.contains("loading minecraft") || lower.contains("fabricloader"))) {
            milestoneMainClassInvoked = true;
            LauncherLog.append(this, "GAME", "Main class invoked");
        }
        if (!milestoneInitStarted && !milestoneInitCompleted
                && (lower.contains("setting user:") || lower.contains("backend library: lwjgl"))) {
            milestoneInitStarted = true;
            milestoneMinecraftInitSeen = true;
            LauncherLog.append(this, "GAME", "Minecraft initialization started session=" + launchSessionId + " init=" + initializationId);
            JREUtils.stageEvent(this, JREUtils.STAGE_MINECRAFT_BOOT, "started",
                    "Minecraft initialization started");
            // If first OpenGL frame already rendered before the buffered log line arrived,
            // complete initialization strictly once right after start.
            if (firstGameFrameRendered && !milestoneInitCompleted) {
                milestoneInitCompleted = true;
                LauncherLog.append(this, "GAME", "Minecraft initialization completed session=" + launchSessionId + " init=" + initializationId);
                JREUtils.stageEvent(this, JREUtils.STAGE_MINECRAFT_BOOT, "ok",
                        "Minecraft initialization completed (first frame observed)");
            }
        }
        if (milestoneInitStarted && !milestoneInitCompleted
                && (lower.contains("sound engine started") || lower.contains("openal initialized")
                || (lower.contains("created:") && lower.contains("atlas")))) {
            milestoneInitCompleted = true;
            LauncherLog.append(this, "GAME", "Minecraft initialization completed session=" + launchSessionId + " init=" + initializationId);
            JREUtils.stageEvent(this, JREUtils.STAGE_MINECRAFT_BOOT, "ok",
                    "Minecraft initialization milestone observed in JVM log");
        }
        if (!milestoneJniCreateSeen && (lower.contains("[main/") || lower.contains("[render thread/")
                || lower.contains("setting user:"))) {
            milestoneJniCreateSeen = true;
            LauncherLog.append(this, "GAME", "[JVM] JNI_CreateJavaVM successful session=" + launchSessionId + " init=" + initializationId);
            JREUtils.stageEvent(this, JREUtils.STAGE_JNI_INITIALIZATION, "ok",
                    "JNI JavaVM creation observed in JVM log");
        }
        if (!milestoneFabricInitSeen && (lower.contains("fabricloader") || lower.contains("loading minecraft"))) {
            milestoneFabricInitSeen = true;
            LauncherLog.append(this, "GAME", "[FABRIC] Initialization started session=" + launchSessionId + " init=" + initializationId);
            JREUtils.stageEvent(this, JREUtils.STAGE_FABRIC_INITIALIZATION, "ok",
                    "Fabric Loader initialization observed in JVM log");
        }
    }

    /** Diagnostic only: observe whether the surface callback / JVM thread appeared shortly
     *  after onCreate. Never changes state, markers, dialogs or retry behaviour. */
    private void checkSurfaceTimeout() {
        if (jvmThreadStarted || onCreateStartNano <= 0L) return;
        long elapsedMs = (System.nanoTime() - onCreateStartNano) / 1000000L;
        LauncherLog.append(this, "DIAG", "[SURFACE] timeout: JVM thread not started after "
                + Math.max(0L, elapsedMs) + "ms; surfaceCallbackSeen=" + surfaceCallbackSeen);
    }

    private boolean isPointInView(View v, float rx, float ry) {
        if (v == null || v.getVisibility() != View.VISIBLE || v.getWidth() <= 0 || v.getHeight() <= 0) return false;
        v.getLocationOnScreen(chromeLoc);
        return rx >= chromeLoc[0] && rx <= chromeLoc[0] + v.getWidth()
                && ry >= chromeLoc[1] && ry <= chromeLoc[1] + v.getHeight();
    }

    private boolean isModalOverlayOpen() {
        if (editMode) return true;
        if (editor != null && editor.isKeyPickerOpen()) return true;
        if (bootOverlay != null && bootOverlay.getVisibility() == View.VISIBLE) return true;
        if (logOverlay != null && logOverlay.getVisibility() == View.VISIBLE) return true;
        if (settingsSheet != null && settingsSheet.getVisibility() == View.VISIBLE) return true;
        return false;
    }

    private boolean routingChromeGesture = false;
    private int passthroughLookPointerId = -1;
    private float ptLastX = 0f;
    private float ptLastY = 0f;
    private boolean directTouchPressedDown = false;
    private boolean directTouchLongRightFired = false;
    private Runnable directTouchDownTask = null;
    private Runnable directTouchLongPressTask = null;
    private Runnable pendingLeftReleaseTask = null;
    private Runnable pendingRightReleaseTask = null;
    // Grabbing-mode tap-to-interact: a second finger mirrors the primary one
    // (quick tap = RIGHT use/place, hold past 260ms = sustained LEFT break)
    // instead of always pulsing LEFT. Sustained break keeps LEFT down while
    // the finger is held still, so blocks actually break (previously only a
    // 55ms pulse fired on release, which never breaks anything).
    private int secondTapPointerId = -1;
    private Runnable secondBreakTask = null;
    private boolean secondBreakHeld = false;
    private Runnable breakHoldTask = null;
    private boolean touchBreakHeld = false;

    private void cancelSecondBreakTask() {
        if (secondBreakTask != null) {
            mainHandler.removeCallbacks(secondBreakTask);
            secondBreakTask = null;
        }
    }

    /** Releases the second-finger tap: sustained LEFT up, or a quick RIGHT pulse. */
    private void finishSecondTap(int pid) {
        if (pid != secondTapPointerId) return;
        secondTapPointerId = -1;
        cancelSecondBreakTask();
        if (secondBreakHeld) {
            secondBreakHeld = false;
            cancelPendingMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT);
            CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, false);
            return;
        }
        if (touchScreenEnabled && touchGestureMode != 1 && CallbackBridge.isGrabbing()) {
            cancelPendingMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT);
            CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT, true);
            scheduleMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT, 55);
        }
    }

    private void cancelPendingMouseRelease(int btn) {
        if (btn == LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT && pendingLeftReleaseTask != null) {
            mainHandler.removeCallbacks(pendingLeftReleaseTask);
            pendingLeftReleaseTask = null;
        } else if (btn == LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT && pendingRightReleaseTask != null) {
            mainHandler.removeCallbacks(pendingRightReleaseTask);
            pendingRightReleaseTask = null;
        }
    }

    private void scheduleMouseRelease(final int btn, long delayMs) {
        cancelPendingMouseRelease(btn);
        Runnable task = new Runnable() {
            @Override public void run() {
                if (btn == LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT) pendingLeftReleaseTask = null;
                else if (btn == LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT) pendingRightReleaseTask = null;
                CallbackBridge.sendMouseButton(btn, false);
            }
        };
        if (btn == LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT) pendingLeftReleaseTask = task;
        else if (btn == LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT) pendingRightReleaseTask = task;
        mainHandler.postDelayed(task, delayMs);
    }

    private void releasePendingMouseButtonsNow() {
        if (pendingLeftReleaseTask != null) {
            mainHandler.removeCallbacks(pendingLeftReleaseTask);
            pendingLeftReleaseTask = null;
            CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, false);
        }
        if (pendingRightReleaseTask != null) {
            mainHandler.removeCallbacks(pendingRightReleaseTask);
            pendingRightReleaseTask = null;
            CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT, false);
        }
    }

    private float toGameCursorX(float screenX) {
        if (gameSurfaceView != null && gameSurfaceView.getWidth() > 0) {
            gameSurfaceView.getLocationOnScreen(surfLoc);
            float localX = Math.max(0f, Math.min(gameSurfaceView.getWidth(), screenX - surfLoc[0]));
            return (localX / (float) gameSurfaceView.getWidth()) * Math.max(1, CallbackBridge.windowWidth);
        }
        float scaleX = CallbackBridge.physicalWidth > 0 ? ((float) CallbackBridge.windowWidth / CallbackBridge.physicalWidth) : 1f;
        return screenX * scaleX;
    }

    private float toGameCursorY(float screenY) {
        if (gameSurfaceView != null && gameSurfaceView.getHeight() > 0) {
            gameSurfaceView.getLocationOnScreen(surfLoc);
            float localY = Math.max(0f, Math.min(gameSurfaceView.getHeight(), screenY - surfLoc[1]));
            return (localY / (float) gameSurfaceView.getHeight()) * Math.max(1, CallbackBridge.windowHeight);
        }
        float scaleY = CallbackBridge.physicalHeight > 0 ? ((float) CallbackBridge.windowHeight / CallbackBridge.physicalHeight) : 1f;
        return screenY * scaleY;
    }

    private void cancelDirectTouchTimers() {
        if (directTouchDownTask != null) {
            mainHandler.removeCallbacks(directTouchDownTask);
            directTouchDownTask = null;
        }
        if (directTouchLongPressTask != null) {
            mainHandler.removeCallbacks(directTouchLongPressTask);
            directTouchLongPressTask = null;
        }
        if (breakHoldTask != null) {
            mainHandler.removeCallbacks(breakHoldTask);
            breakHoldTask = null;
        }
    }

    /**
     * Unlimited Multi-Touch Router:
     * - Exact screen-space hit-testing so buttons never leak touch into camera/mouse on cutout displays.
     * - Strict per-button passthrough toggle: ONLY buttons with passthrough=ON (e.g. PRI/SEC) move camera/mouse when dragged;
     *   buttons with passthrough=OFF (e.g. SNK/W/JUMP) NEVER move the camera or mouse when touched/dragged.
     * - Reliable inventory slot clicking in both Virtual Mouse and Direct Touch modes (minimum 65ms press pulse so Minecraft never drops fast taps).
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev == null || editor == null || isModalOverlayOpen()) {
            routingChromeGesture = false;
            return super.dispatchTouchEvent(ev);
        }
        // Hardware USB / Bluetooth mouse clicks routed directly to native mouse handler
        if (!editMode && isHardwareMouseEvent(ev) && !isPointInsideView(logoBtn, ev.getRawX(), ev.getRawY())
                && !editor.isPointInDrawer(ev.getRawX(), ev.getRawY())) {
            // Hardware mouse uses sendUi* so it always works when Touch Screen Support is OFF.
            if (handleHardwareMouseEvent(ev, false)) return true;
        }
        int action = ev.getActionMasked();
        int idx = ev.getActionIndex();
        int pid = ev.getPointerId(idx);
        float wx = ev.getX(idx);
        float wy = ev.getY(idx);
        if (overlayRoot != null) overlayRoot.getLocationOnScreen(rootLoc);
        else { rootLoc[0] = 0; rootLoc[1] = 0; }
        float screenX = wx + rootLoc[0];
        float screenY = wy + rootLoc[1];

        // If user starts a single-finger tap/drag on the Minevex logo, chat preview box, or an open drawer, let standard Android views handle it.
        if (action == MotionEvent.ACTION_DOWN) {
            if (isPointInView(logoBtn, screenX, screenY)
                    || isPointInView(chatPreviewBox, screenX, screenY)
                    || editor.isPointInDrawer(screenX, screenY)) {
                routingChromeGesture = true;
                return super.dispatchTouchEvent(ev);
            }
            routingChromeGesture = false;
        }
        if (routingChromeGesture) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                routingChromeGesture = false;
            }
            return super.dispatchTouchEvent(ev);
        }

        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            // Check Hotbar 1-9 tap first (supports clicking on-screen 1-9 bar AND Minecraft's bottom hotbar!)
            int hbSlot = hitTestHotbarSlot(screenX, screenY);
            if (hbSlot >= 0) {
                hotbarPointerId = pid;
                selectHotbarSlot(hbSlot);
                return true;
            }
            ControlEditor.Def hit = editor.findControlAtScreen(screenX, screenY);
            if (hit != null) {
                editor.pointerDownOnControl(pid, hit, screenX, screenY);
                // Strict pass-through: ONLY buttons with passthrough=true allow camera/mouse drag with that same finger!
                // Buttons with passthrough=false (like SNK) are strictly prevented from moving the camera/mouse.
                if (hit.passthrough && !ControlEditor.TYPE_JOYSTICK.equals(hit.type)
                        && passthroughLookPointerId == -1 && activePointerId == -1) {
                    passthroughLookPointerId = pid;
                    ptLastX = screenX;
                    ptLastY = screenY;
                }
            } else {
                handleSurfacePointerDown(pid, screenX, screenY);
            }
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            int count = ev.getPointerCount();
            for (int i = 0; i < count; i++) {
                int p = ev.getPointerId(i);
                float sx = ev.getX(i) + rootLoc[0];
                float sy = ev.getY(i) + rootLoc[1];
                if (p == hotbarPointerId) {
                    int hbSlot = hitTestHotbarSlot(sx, sy);
                    if (hbSlot >= 0) selectHotbarSlot(hbSlot);
                    continue;
                }
                // Replay batched historical points in order: fast swipes are
                // coalesced by Android into fewer MOVE events, and checking
                // only the latest point lets the finger jump clean over small
                // swipeable buttons (pearl -> wind-charge silently skipped
                // buttons). Camera/passthrough below still use latest only.
                int hist = ev.getHistorySize();
                for (int hi = 0; hi < hist; hi++) {
                    editor.pointerMoveOnControl(p, ev.getHistoricalX(i, hi) + rootLoc[0], ev.getHistoricalY(i, hi) + rootLoc[1]);
                }
                editor.pointerMoveOnControl(p, sx, sy);
                if (p == passthroughLookPointerId) {
                    float dx = sx - ptLastX;
                    float dy = sy - ptLastY;
                    ptLastX = sx;
                    ptLastY = sy;
                    float sens = Math.max(0.4f, Math.min(2.2f, spec.touchSensPct / 100f))
                            * mouseSpeedMultiplier();
                    if (CallbackBridge.isGrabbing()) {
                        CallbackBridge.sendCursorPos(CallbackBridge.mouseX + dx * sens, CallbackBridge.mouseY + dy * sens);
                    } else if (virtualMouseEnabled) {
                        positionVirtualMouse(virtualMouseX + dx * sens, virtualMouseY + dy * sens);
                    }
                } else if (p == activePointerId) {
                    handleSurfacePointerMove(sx, sy);
                }
            }
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_UP) {
            finishSecondTap(pid);
            if (pid == hotbarPointerId) {
                releaseHotbarSlot();
            }
            editor.pointerUpOnControl(pid);
            if (pid == passthroughLookPointerId) {
                passthroughLookPointerId = -1;
            }
            if (pid == activePointerId) {
                handleSurfacePointerUp();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            finishSecondTap(pid);
            releaseHotbarSlot();
            editor.pointerUpOnControl(pid);
            // Failsafe: last finger lifted off screen -> guarantee zero stuck keys!
            editor.releaseAllHeldKeys();
            passthroughLookPointerId = -1;
            if (pid == activePointerId || activePointerId != -1) {
                handleSurfacePointerUp();
            }
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            releaseHotbarSlot();
            editor.releaseAllHeldKeys();
            passthroughLookPointerId = -1;
            handleSurfacePointerCancel();
            return true;
        }
        return true;
    }

    /** Returns direct speed multiplier (40% -> 0.40x slower, 300% -> 3.00x faster). */
    private float mouseSpeedMultiplier() {
        int pct = Math.max(1, Math.min(600, mouseSpeedPct));
        return pct / 100f;
    }

    private void handleSurfacePointerDown(int pid, float sx, float sy) {
        boolean grabbing = CallbackBridge.isGrabbing();
        boolean useVirtualMouse = !grabbing && virtualMouseEnabled;
        if (activePointerId != -1) {
            // A camera finger is already down: track this second finger like a
            // primary tap (quick = RIGHT use/place e.g. anchor, hold = sustained
            // LEFT break) instead of always pulsing LEFT on touchdown, which
            // made right-click interactions (anchor charge/explode) impossible
            // while aiming with the first finger.
            if (grabbing && touchScreenEnabled && touchGestureMode != 1 && secondTapPointerId == -1) {
                secondTapPointerId = pid;
                final int downPid2 = pid;
                secondBreakTask = new Runnable() {
                    @Override public void run() {
                        secondBreakTask = null;
                        if (secondTapPointerId == downPid2 && CallbackBridge.isGrabbing()
                                && touchScreenEnabled && touchGestureMode != 1) {
                            cancelPendingMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT);
                            CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, true);
                            secondBreakHeld = true;
                        }
                    }
                };
                mainHandler.postDelayed(secondBreakTask, 260);
            }
            return;
        }
        // Flush any stale delayed release from a preceding fast tap so rapid double-taps never race
        // DOWN against an older UP or leave mouse state desynchronized/stuck.
        releasePendingMouseButtonsNow();
        activePointerId = pid;
        downX = lastX = sx;
        downY = lastY = sy;
        movedSignificantly = false;
        downTimeMs = System.currentTimeMillis();
        directTouchPressedDown = false;
        directTouchLongRightFired = false;
        cancelDirectTouchTimers();
        if (useVirtualMouse) {
            if ((virtualMouseX < 0f || virtualMouseY < 0f) && gameSurfaceView != null
                    && gameSurfaceView.getWidth() > 0 && gameSurfaceView.getHeight() > 0) {
                positionVirtualMouse(gameSurfaceView.getWidth() * 0.5f, gameSurfaceView.getHeight() * 0.5f);
            }
            updateVirtualMouseVisibility();
        } else if (!grabbing) {
            // Precision Direct Touch for Inventory/Menus:
            // Move cursor to exact slot pixel and press LEFT on the next frame. No artificial
            // 22ms wait, so taps respond immediately on slower phones.
            // Long-press (340ms without moving) fires RIGHT click to split stacks cleanly.
            final float gx = toGameCursorX(sx);
            final float gy = toGameCursorY(sy);
            CallbackBridge.sendCursorPos(gx, gy);
            directTouchDownTask = new Runnable() {
                @Override public void run() {
                    if (activePointerId == -1 || CallbackBridge.isGrabbing() || virtualMouseEnabled || directTouchLongRightFired) return;
                    cancelPendingMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT);
                    directTouchPressedDown = true;
                    CallbackBridge.sendCursorPos(toGameCursorX(lastX), toGameCursorY(lastY));
                    CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, true);
                }
            };
            mainHandler.post(directTouchDownTask);
            directTouchLongPressTask = new Runnable() {
                @Override public void run() {
                    if (activePointerId == -1 || movedSignificantly || CallbackBridge.isGrabbing() || virtualMouseEnabled) return;
                    directTouchLongRightFired = true;
                    if (directTouchPressedDown) {
                        cancelPendingMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT);
                        CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, false);
                        directTouchPressedDown = false;
                    }
                    CallbackBridge.sendCursorPos(toGameCursorX(lastX), toGameCursorY(lastY));
                    cancelPendingMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT);
                    CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT, true);
                    scheduleMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT, 65);
                }
            };
            mainHandler.postDelayed(directTouchLongPressTask, 340);
        } else {
            // Grabbing (in-world): holding this finger still past the tap
            // threshold starts a sustained LEFT break, released on finger-up.
            // A quick tap never reaches the timer and stays a RIGHT pulse.
            final int downPid = pid;
            breakHoldTask = new Runnable() {
                @Override public void run() {
                    breakHoldTask = null;
                    if (activePointerId == downPid && !movedSignificantly
                            && CallbackBridge.isGrabbing()
                            && touchScreenEnabled && touchGestureMode != 1) {
                        cancelPendingMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT);
                        CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, true);
                        touchBreakHeld = true;
                    }
                }
            };
            mainHandler.postDelayed(breakHoldTask, 260);
        }
    }

    private void handleSurfacePointerMove(float sx, float sy) {
        boolean grabbing = CallbackBridge.isGrabbing();
        boolean useVirtualMouse = !grabbing && virtualMouseEnabled;
        float dx = sx - lastX;
        float dy = sy - lastY;
        if (Math.hypot(sx - downX, sy - downY) > UiKit.dp(this, 7)) {
            movedSignificantly = true;
            if (directTouchLongPressTask != null) {
                mainHandler.removeCallbacks(directTouchLongPressTask);
                directTouchLongPressTask = null;
            }
            if (breakHoldTask != null) {
                // Camera drag started: this finger is looking around, not breaking.
                mainHandler.removeCallbacks(breakHoldTask);
                breakHoldTask = null;
            }
        }
        lastX = sx;
        lastY = sy;
        float sens = Math.max(0.4f, Math.min(2.2f, spec.touchSensPct / 100f))
                * mouseSpeedMultiplier();
        if (grabbing) {
            CallbackBridge.sendCursorPos(CallbackBridge.mouseX + dx * sens, CallbackBridge.mouseY + dy * sens);
        } else if (useVirtualMouse) {
            positionVirtualMouse(virtualMouseX + dx * sens, virtualMouseY + dy * sens);
        } else {
            CallbackBridge.sendCursorPos(toGameCursorX(sx), toGameCursorY(sy));
        }
    }

    private void handleSurfacePointerUp() {
        boolean grabbing = CallbackBridge.isGrabbing();
        boolean useVirtualMouse = !grabbing && virtualMouseEnabled;
        cancelDirectTouchTimers();
        if (useVirtualMouse) {
            if (!movedSignificantly) {
                long held = System.currentTimeMillis() - downTimeMs;
                final int btn = held >= 300 ? LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT : LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT;
                float scaleX = CallbackBridge.physicalWidth > 0 ? ((float) CallbackBridge.windowWidth / CallbackBridge.physicalWidth) : 1f;
                float scaleY = CallbackBridge.physicalHeight > 0 ? ((float) CallbackBridge.windowHeight / CallbackBridge.physicalHeight) : 1f;
                CallbackBridge.sendUiCursorPos(virtualMouseX * scaleX, virtualMouseY * scaleY);
                cancelPendingMouseRelease(btn);
                CallbackBridge.sendMouseButton(btn, true);
                scheduleMouseRelease(btn, 65);
            }
        } else if (!grabbing) {
            if (!directTouchLongRightFired) {
                final float gx = toGameCursorX(lastX);
                final float gy = toGameCursorY(lastY);
                if (!directTouchPressedDown) {
                    // Fast tap (<22ms): send cursor -> LEFT DOWN -> 65ms -> LEFT UP so Minecraft never drops fast slot clicks!
                    CallbackBridge.sendCursorPos(gx, gy);
                    cancelPendingMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT);
                    CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, true);
                    scheduleMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, 65);
                } else {
                    // Ensure at least 55ms press duration so inventory click always registers cleanly.
                    long held = System.currentTimeMillis() - downTimeMs;
                    long remaining = Math.max(0L, 65L - held);
                    if (remaining > 0L) {
                        scheduleMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, remaining);
                    } else {
                        cancelPendingMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT);
                        CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, false);
                    }
                    directTouchPressedDown = false;
                }
            }
        } else if (grabbing && touchBreakHeld) {
            // Sustained break was held down by the 260ms timer: release it now.
            touchBreakHeld = false;
            cancelPendingMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT);
            CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, false);
        } else if (!movedSignificantly && touchScreenEnabled && touchGestureMode != 1) {
            // Quick tap: RIGHT use/place pulse (anchor charge/explode, place).
            // A hold past 260ms is handled by the sustained-break timer above;
            // if it was cancelled by camera movement there is no click at all.
            long held = System.currentTimeMillis() - downTimeMs;
            if (held <= 260) {
                cancelPendingMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT);
                CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT, true);
                scheduleMouseRelease(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT, 55);
            }
        }
        activePointerId = -1;
    }

    private void handleSurfacePointerCancel() {
        cancelDirectTouchTimers();
        cancelSecondBreakTask();
        if (secondBreakHeld) {
            secondBreakHeld = false;
            CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, false);
        }
        secondTapPointerId = -1;
        if (touchBreakHeld) {
            touchBreakHeld = false;
            CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, false);
        }
        releasePendingMouseButtonsNow();
        if (activePointerId != -1) {
            if (directTouchPressedDown) {
                CallbackBridge.sendMouseButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT, false);
                directTouchPressedDown = false;
            }
            activePointerId = -1;
        }
    }

    boolean handleSurfaceTouch(MotionEvent e) {
        if (!touchScreenEnabled && !editMode) return true;
        if (editMode && editor != null) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                editor.onBackgroundTap(e.getX());
            }
            return true;
        }
        return true;
    }

    /** Live Mouse Speed slider (1%..600%): higher = faster, lower = slower. */
    private static final class MouseSpeedSeekListener implements SeekBar.OnSeekBarChangeListener {
        private final GameActivity act;
        private final TextView labelView;
        MouseSpeedSeekListener(GameActivity act, TextView labelView) {
            this.act = act;
            this.labelView = labelView;
        }
        @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
            int v = Math.max(1, Math.min(600, 1 + p));
            act.mouseSpeedPct = v;
            if (labelView != null) labelView.setText("Mouse Speed · " + v + "%");
            if (fromUser) {
                CrossProcessFlags.setInt(act, CrossProcessFlags.KEY_MOUSE_SPEED, v);
            }
        }
        @Override public void onStartTrackingTouch(SeekBar s) {}
        @Override public void onStopTrackingTouch(SeekBar s) {
            int v = Math.max(1, Math.min(600, 1 + s.getProgress()));
            act.mouseSpeedPct = v;
            CrossProcessFlags.setInt(act, CrossProcessFlags.KEY_MOUSE_SPEED, v);
        }
    }

    /** Live Resolution (render scale 40%..100%) slider: applies immediately
     *  to the running surface and persists to the launcher setting. */
    private static final class ResolutionSeekListener implements SeekBar.OnSeekBarChangeListener {
        private final GameActivity act;
        private final TextView labelView;
        ResolutionSeekListener(GameActivity act, TextView labelView) {
            this.act = act;
            this.labelView = labelView;
        }
        @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
            int v = Math.max(40, Math.min(100, 40 + p));
            if (labelView != null) labelView.setText("Resolution \u00b7 " + v + "%");
            if (fromUser) act.applyRenderScaleLive(v);
        }
        @Override public void onStartTrackingTouch(SeekBar s) {}
        @Override public void onStopTrackingTouch(SeekBar s) {
            int v = Math.max(40, Math.min(100, 40 + s.getProgress()));
            if (labelView != null) labelView.setText("Resolution \u00b7 " + v + "%");
            act.applyRenderScaleLive(v);
        }
    }

    private static final class CursorSizeSeekListener implements SeekBar.OnSeekBarChangeListener {
        private final GameActivity act;
        private final TextView labelView;
        CursorSizeSeekListener(GameActivity act, TextView labelView) {
            this.act = act;
            this.labelView = labelView;
        }
        @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
            int v = Math.max(30, Math.min(200, 30 + p));
            if (act.spec != null) {
                act.spec.cursorSizePct = v;
            }
            if (labelView != null) labelView.setText("Cursor Size · " + v + "%");
            if (fromUser) LauncherStore.saveMouseSettings(act, -1, v);
            // Resize the virtual cursor and hardware pointer immediately while dragging.
            act.applyCursorSize();
        }
        @Override public void onStartTrackingTouch(SeekBar s) {}
        @Override public void onStopTrackingTouch(SeekBar s) {
            int v = Math.max(30, Math.min(200, 30 + s.getProgress()));
            if (act.spec != null) act.spec.cursorSizePct = v;
            LauncherStore.saveMouseSettings(act, -1, v);
            act.applyCursorSize();
        }
    }

    private static final class ChatPreviewSendClickListener implements View.OnClickListener {
        private final GameActivity act;
        ChatPreviewSendClickListener(GameActivity act) { this.act = act; }
        @Override public void onClick(View v) {
            try { CallbackBridge.sendKeyTap(LwjglGlfwKeycode.GLFW_KEY_ENTER); } catch (Throwable ignored) {}
            act.closeChatPreview();
            act.hideDirectSoftKeyboard();
        }
    }

    private static final class ToggleVirtualMouseClickListener implements View.OnClickListener {
        private final GameActivity act;
        ToggleVirtualMouseClickListener(GameActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.toggleVirtualMouseMode(); }
    }

    private static final class OpenKeyboardOnlyClickListener implements View.OnClickListener {
        private final GameActivity act;
        OpenKeyboardOnlyClickListener(GameActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.openDirectSoftKeyboard(); }
    }

    /** Unified direct keyboard sink (identical in Main Menu and In-Game) with full word-suggestion & composing text support. */
    private static final class DirectKeyboardEditText extends EditText {
        private final GameActivity act;
        private int composingLen = 0;

        DirectKeyboardEditText(GameActivity act) {
            super(act);
            this.act = act;
            setAlpha(0f);
            setBackgroundColor(Color.TRANSPARENT);
            setTextColor(Color.TRANSPARENT);
            setCursorVisible(false);
            setSingleLine(true);
            // Normal QWERTY text keyboard without broken OEM auto-compose double-commits
            setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_DONE);
            setFocusable(true);
            setFocusableInTouchMode(true);
        }

        private String lastComposing = "";
        private String justFinishedComposing = "";
        private long justFinishedAtMs = 0L;

        void resetComposing() {
            composingLen = 0;
            lastComposing = "";
            justFinishedComposing = "";
            justFinishedAtMs = 0L;
        }

        private void eraseComposing() {
            for (int i = 0; i < composingLen; i++) {
                CallbackBridge.sendKeyTap(LwjglGlfwKeycode.GLFW_KEY_BACKSPACE);
                act.backspaceChatPreview();
            }
            composingLen = 0;
            lastComposing = "";
        }

        private void applyComposingDiff(String next, boolean keepComposing) {
            if (next == null) next = "";
            int common = 0;
            int minLen = Math.min(lastComposing.length(), next.length());
            while (common < minLen && lastComposing.charAt(common) == next.charAt(common)) {
                common++;
            }
            int toDelete = lastComposing.length() - common;
            for (int i = 0; i < toDelete; i++) {
                CallbackBridge.sendKeyTap(LwjglGlfwKeycode.GLFW_KEY_BACKSPACE);
                act.backspaceChatPreview();
            }
            if (common < next.length()) {
                emitChars(next.substring(common), false);
            }
            if (keepComposing) {
                lastComposing = next;
                composingLen = next.length();
            } else {
                lastComposing = "";
                composingLen = 0;
            }
        }

        private void emitChars(CharSequence seq, boolean allowNewline) {
            if (seq == null) return;
            for (int i = 0; i < seq.length(); i++) {
                char c = seq.charAt(i);
                if (c == '\n' || c == '\r') {
                    if (allowNewline) {
                        resetComposing();
                        CallbackBridge.sendKeyTap(LwjglGlfwKeycode.GLFW_KEY_ENTER);
                        act.closeChatPreview();
                        act.hideDirectSoftKeyboard();
                    }
                } else if (c >= 32) {
                    CallbackBridge.sendChar(c, 0);
                    act.appendChatPreview(c);
                }
            }
        }

        @Override
        public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
            InputConnection base = super.onCreateInputConnection(outAttrs);
            if (outAttrs != null) {
                outAttrs.imeOptions |= EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN;
            }
            if (base == null) return null;
            return new InputConnectionWrapper(base, true) {
                @Override
                public boolean setComposingRegion(int start, int end) {
                    return super.setComposingRegion(start, end);
                }

                @Override
                public boolean setComposingText(CharSequence text, int newCursorPosition) {
                    String s = text != null ? text.toString() : "";
                    justFinishedComposing = "";
                    justFinishedAtMs = 0L;
                    applyComposingDiff(s, true);
                    return super.setComposingText(text, newCursorPosition);
                }

                @Override
                public boolean finishComposingText() {
                    if (lastComposing.length() > 0) {
                        justFinishedComposing = lastComposing;
                        justFinishedAtMs = android.os.SystemClock.uptimeMillis();
                    }
                    lastComposing = "";
                    composingLen = 0;
                    return super.finishComposingText();
                }

                @Override
                public boolean commitText(CharSequence text, int newCursorPosition) {
                    String s = text != null ? text.toString() : "";
                    if (lastComposing.length() > 0) {
                        applyComposingDiff(s, false);
                        justFinishedComposing = "";
                        justFinishedAtMs = 0L;
                    } else if (justFinishedComposing.length() > 0
                            && (android.os.SystemClock.uptimeMillis() - justFinishedAtMs) < 350L
                            && s.startsWith(justFinishedComposing)) {
                        String tail = s.substring(justFinishedComposing.length());
                        justFinishedComposing = "";
                        justFinishedAtMs = 0L;
                        if (tail.length() > 0) emitChars(tail, true);
                    } else {
                        justFinishedComposing = "";
                        justFinishedAtMs = 0L;
                        emitChars(s, true);
                    }
                    return super.commitText(text, newCursorPosition);
                }

                @Override
                public boolean deleteSurroundingText(int beforeLength, int afterLength) {
                    justFinishedComposing = "";
                    int count = Math.max(1, beforeLength);
                    if (composingLen > 0) {
                        composingLen = Math.max(0, composingLen - count);
                        if (lastComposing.length() > count) {
                            lastComposing = lastComposing.substring(0, lastComposing.length() - count);
                        } else {
                            lastComposing = "";
                        }
                    }
                    for (int i = 0; i < count; i++) {
                        CallbackBridge.sendKeyTap(LwjglGlfwKeycode.GLFW_KEY_BACKSPACE);
                        act.backspaceChatPreview();
                    }
                    return super.deleteSurroundingText(beforeLength, afterLength);
                }

                @Override
                public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {
                    return deleteSurroundingText(beforeLength, afterLength);
                }

                @Override
                public boolean performEditorAction(int editorAction) {
                    resetComposing();
                    CallbackBridge.sendKeyTap(LwjglGlfwKeycode.GLFW_KEY_ENTER);
                    act.closeChatPreview();
                    act.hideDirectSoftKeyboard();
                    return true;
                }

                @Override
                public boolean sendKeyEvent(KeyEvent event) {
                    if (event != null && event.getAction() == KeyEvent.ACTION_DOWN) {
                        int kc = event.getKeyCode();
                        if (kc == KeyEvent.KEYCODE_DEL) {
                            justFinishedComposing = "";
                            if (composingLen > 0) composingLen--;
                            if (lastComposing.length() > 0) lastComposing = lastComposing.substring(0, lastComposing.length() - 1);
                            try {
                                android.text.Editable ed = getText();
                                if (ed != null && ed.length() > 0) {
                                    ed.delete(ed.length() - 1, ed.length());
                                }
                            } catch (Throwable ignored) {}
                            CallbackBridge.sendKeyTap(LwjglGlfwKeycode.GLFW_KEY_BACKSPACE);
                            act.backspaceChatPreview();
                            return true;
                        }
                        if (kc == KeyEvent.KEYCODE_ENTER || kc == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                            resetComposing();
                            CallbackBridge.sendKeyTap(LwjglGlfwKeycode.GLFW_KEY_ENTER);
                            act.closeChatPreview();
                            act.hideDirectSoftKeyboard();
                            return true;
                        }
                        int uni = event.getUnicodeChar();
                        if (uni > 0) {
                            resetComposing();
                            CallbackBridge.sendChar((char) uni, 0);
                            act.appendChatPreview((char) uni);
                            return true;
                        }
                    }
                    return super.sendKeyEvent(event);
                }
            };
        }

        @Override
        public boolean onKeyPreIme(int keyCode, KeyEvent event) {
            if (keyCode == KeyEvent.KEYCODE_BACK && event != null && event.getAction() == KeyEvent.ACTION_UP) {
                composingLen = 0;
                act.closeChatPreview();
                act.hideDirectSoftKeyboard();
                return true;
            }
            return super.onKeyPreIme(keyCode, event);
        }
    }

    /** Crisp classic PC-style white/black arrow cursor (identical to PC Minecraft & Windows pointer). */
    private static final class VirtualMouseView extends View {
        private final float strokePx;
        private int sizePct = 100;

        VirtualMouseView(Context ctx) {
            super(ctx);
            setClickable(false);
            setFocusable(false);
            this.strokePx = UiKit.dp(ctx, 1.8f);
        }

        void setSizePct(int pct) {
            this.sizePct = Math.max(30, Math.min(200, pct));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            float scale = Math.max(0.3f, Math.min(2f, sizePct / 100f));
            drawPcArrowPath(canvas, w, h, Math.max(1.1f, strokePx * scale));
        }
    }

    void saveKeyOffset(String id, float tx, float ty) {
        keyPrefs.edit().putFloat(id + "_tx", tx).putFloat(id + "_ty", ty).apply();
    }

    // ==================== STATIC HELPERS (ZERO ANONYMOUS INNER CLASSES) ====================

    /** Thread-safe bridge called from JREUtils.trace() on the JVM boot thread. */
    public static void onBootTraceLine(String line) {
        GameActivity act = activeActivityRef != null ? activeActivityRef.get() : null;
        if (act != null) act.appendLogLine(line);
    }

    /** Marks the VM as launched so the 25s watchdog cannot report a false VM did-not-start. */
    public static void onJvmLaunchStarted() {
        GameActivity act = activeActivityRef != null ? activeActivityRef.get() : null;
        if (act != null) act.mainHandler.post(new JvmLaunchStartedRunnable(act));
    }

    /** Surfaces the real native launch return code on the boot overlay. */
    public static void onJvmLaunchCompleted(int code) {
        GameActivity act = activeActivityRef != null ? activeActivityRef.get() : null;
        if (act != null) act.mainHandler.post(new JvmLaunchCompletedRunnable(act, code));
    }

    /** Frees both launch flags together. The caller must first confirm the JVM thread is
     *  done (or was never started); early release would let another activity launch a JVM. */
    private static void releaseInstanceOwnership() {
        synchronized (LAUNCH_LOCK) {
            instanceAlive = false;
            jvmThreadStarted = false;
        }
    }

    /** Same fatal-signal patterns the launcher-side exit detector uses. */
    private static boolean looksLikeFatalSignal(String line) {
        if (line == null) return false;
        String low = line.toLowerCase(java.util.Locale.US);
        return low.contains("fatal signal") || low.contains("sigsegv") || low.contains("sigabrt")
                || low.contains("sigbus") || low.contains("sigill") || low.contains("tombstone");
    }

    private static final class BootTimerRunnable implements Runnable {
        private final GameActivity act;
        BootTimerRunnable(GameActivity act) { this.act = act; }
        @Override public void run() { act.tickBootTimer(); }
    }

    private static final class SurfaceTimeoutRunnable implements Runnable {
        private final GameActivity act;
        SurfaceTimeoutRunnable(GameActivity act) { this.act = act; }
        @Override public void run() { act.checkSurfaceTimeout(); }
    }

    private static final class JvmLaunchStartedRunnable implements Runnable {
        private final GameActivity act;
        JvmLaunchStartedRunnable(GameActivity act) { this.act = act; }
        @Override public void run() {
            if (act.firstGameFrameRendered) return;
            act.jvmLaunchSeen = true;
            if (act.bootLogLineText != null) {
                act.bootLogLineText.setText("JLI_Launch started - waiting for first frame");
            }
        }
    }

    private static final class JvmLaunchCompletedRunnable implements Runnable {
        private final GameActivity act;
        private final int code;
        JvmLaunchCompletedRunnable(GameActivity act, int code) { this.act = act; this.code = code; }
        @Override public void run() {
            if (act.firstGameFrameRendered) return;
            if (act.bootLogLineText != null) {
                act.bootLogLineText.setText(code == 0
                        ? "JLI_Launch returned " + code + " - waiting for first frame"
                        : "JLI_Launch failed (code " + code + ") - waiting for first frame");
            }
            if (code != 0 && act.bootStageText != null) {
                act.bootStageText.setText("JVM launch failed (code " + code + ")");
            }
        }
    }

    private static final class HideOverlayEndRunnable implements Runnable {
        private final View view;
        HideOverlayEndRunnable(View view) { this.view = view; }
        @Override public void run() { view.setVisibility(View.GONE); }
    }

    private static final class HideBootOverlayClickListener implements View.OnClickListener {
        private final GameActivity act;
        HideBootOverlayClickListener(GameActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.hideBootOverlayUi(); }
    }

    private static final class PositionLogoRunnable implements Runnable {
        private final GameActivity act;
        PositionLogoRunnable(GameActivity act) { this.act = act; }
        @Override public void run() {
            if (act.logoBtn != null) act.applyLogoPosition(act.logoBtn);
        }
    }

    /** Small drag surface: a tap under the slop threshold opens the launcher sheet. */
    private static final class LogoDragListener implements View.OnTouchListener {
        private final GameActivity act;
        LogoDragListener(GameActivity act) { this.act = act; }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                act.logoDragging = true;
                act.logoMoved = false;
                act.logoDownRawX = e.getRawX();
                act.logoDownRawY = e.getRawY();
                act.logoDownX = v.getX();
                act.logoDownY = v.getY();
                v.setAlpha(0.82f);
                return true;
            }
            if (!act.logoDragging) return false;
            if (action == MotionEvent.ACTION_MOVE) {
                float dx = e.getRawX() - act.logoDownRawX;
                float dy = e.getRawY() - act.logoDownRawY;
                if (!act.logoMoved && Math.hypot(dx, dy) > UiKit.dp(act, 6)) act.logoMoved = true;
                if (act.logoMoved) {
                    View parent = (View) v.getParent();
                    if (parent != null) {
                        int pw = parent.getWidth();
                        int ph = parent.getHeight();
                        int inset = UiKit.dp(act, 6);
                        float x = Math.max(inset, Math.min(act.logoDownX + dx, pw - v.getWidth() - inset));
                        float y = Math.max(inset, Math.min(act.logoDownY + dy, ph - v.getHeight() - inset));
                        v.setX(x);
                        v.setY(y);
                    }
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                act.logoDragging = false;
                v.setAlpha(1f);
                if (action == MotionEvent.ACTION_UP && !act.logoMoved) act.showGameSettingsSheet();
                else act.saveLogoPosition(v);
                return true;
            }
            return true;
        }
    }

    private static final class DismissGameSettingsClickListener implements View.OnClickListener {
        private final GameActivity act;
        DismissGameSettingsClickListener(GameActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.hideGameSettingsSheet(); }
    }

    /** Runs an existing action listener, then returns the player to the game view. */
    private static final class SheetActionClickListener implements View.OnClickListener {
        private final GameActivity act;
        private final View.OnClickListener delegate;
        SheetActionClickListener(GameActivity act, View.OnClickListener delegate) {
            this.act = act;
            this.delegate = delegate;
        }
        @Override public void onClick(View v) {
            act.hideGameSettingsSheet();
            if (delegate != null) delegate.onClick(v);
        }
    }

    private static final class HudToggleListener implements View.OnClickListener {
        private final GameActivity act;
        HudToggleListener(GameActivity act) { this.act = act; }
        @Override public void onClick(View v) {
            act.toggleHideHud();
            act.hideGameSettingsSheet();
        }
    }

    private static final class JvmBootRunnable implements Runnable {
        private final GameActivity act;
        private final int w;
        private final int h;
        JvmBootRunnable(GameActivity act, int w, int h) { this.act = act; this.w = w; this.h = h; }
        @Override public void run() { act.runMinecraftJvm(w, h); }
    }

    void showBootStallDiagnostics(String reason) {
        bootWatchdogShown = true;
        timerActive = false;
        // The watchdog fired while no first frame arrived: replace the RUNNING marker with a
        // distinct status so the launcher can inspect a failed/native-crashed session.
        writeFailureMarker("BOOT_STALL", reason, -1);
        // Never release ownership while a JVM thread is still alive: its activity may only be
        // recreating, and a new session must not start a second JVM.
        boolean jvmLive;
        synchronized (LAUNCH_LOCK) {
            jvmLive = jvmThreadStarted;
        }
        if (!jvmLive) releaseInstanceOwnership();
        LauncherLog.appendGame(this, "GAME_ERROR", "Boot stall: " + reason);
        String full = logBuffer.toString();
        String tail = full.length() > 2200 ? full.substring(full.length() - 2200) : full;
        final String detail = "Reason: " + reason + "\n\nLast engine log lines:\n" + tail;
        boolean isMc26 = spec != null && spec.mcVersion != null
                && (spec.mcVersion.startsWith("26.") || spec.mcVersion.startsWith("1.26."));
        String jreLabel = isMc26 ? "Java 25 VM" : "Java 21 VM";
        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        b.setTitle("Game Still Loading · Native Runtime");
        b.setMessage("The " + jreLabel + " has not reported a rendered frame yet (" + reason + "). " +
                "Large modpacks or first-time MC 26.3 shader compiles can take extra time. " +
                "Tap Keep Waiting if it is still loading, or Retry in Safe Mode if it froze.");
        b.setPositiveButton("Keep Waiting", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface dialog, int which) {
                dialog.dismiss();
                bootWatchdogShown = false;
                lastLogAtMs = System.currentTimeMillis();
                timerActive = true;
                if (mainHandler != null) mainHandler.postDelayed(new BootTimerRunnable(GameActivity.this), 1000);
            }
        });
        b.setNeutralButton("Copy Log", new CopyCrashListener(this, detail));
        b.setNegativeButton("Retry in Safe Mode", new SafeModeRetryClickListener(this));
        b.setCancelable(true);
        b.show();
    }

    /** Builds an evidence based exit message. Mod conflicts get the real Fabric report and a fix. */
    private String buildExitFailureMessage(int code) {
        // Surface the real crash report captured at JVM exit instead of a generic message.
        try {
            org.json.JSONObject session = CrossProcessFlags.read(this, CrossProcessFlags.SESSION_FILE);
            String stage = session != null ? session.optString("stage", "") : "";
            if (stage != null && stage.startsWith("Game crash ")) {
                return "Minecraft crashed during play.\n\n" + stage
                        + "\n\nGame log: " + (spec != null && spec.gameDir != null
                        ? spec.gameDir + "/logs/latest.log" : "profiles/<profile>/logs/latest.log")
                        + "\nLauncher logs are in the Debug Center.";
            }
        } catch (Throwable ignored) {}
        String tail = (bootOnsetLogTail != null && bootOnsetLogTail.length() > 0)
            ? bootOnsetLogTail : recentLogTail;
        String lower = tail != null ? tail.toLowerCase() : "";
        boolean mods = lower.contains("incompatible mods found")
                || lower.contains("mod resolution failed")
                || lower.contains("modresolutionexception")
                || lower.contains("conflicting mod");
        String base = code != 0
            ? "Minecraft JVM exited unexpectedly (code " + code + ")."
            : "Minecraft JVM exited before rendering a first frame.";
        if (!mods) return base + " Safe Mode will load only Fabric API on the next launch.";

        StringBuilder sb = new StringBuilder();
        sb.append("Fabric rejected incompatible or conflicting mods, so Minecraft exited before the main menu.\n\n");
        sb.append("Suggested fix: open this profile's mods list and remove or update the conflicting jars below. ")
          .append("Use builds released for Minecraft ").append(spec != null ? spec.mcVersion : "1.21.11")
          .append(" with Fabric. Safe Mode is enabled and loads only Fabric API, so re-enable mods one at a time to find the bad one.\n\n");
        sb.append("Fabric conflict report:\n").append(tail).append("\n\n");
        sb.append("Game log: ").append(spec != null && spec.gameDir != null
            ? spec.gameDir + "/logs/latest.log" : "profiles/<profile>/logs/latest.log").append("\n");
        sb.append("Launcher logs are in the Debug Center.\n");
        try {
            File f = new File(getFilesDir(), "last_mod_conflict.txt");
            java.io.FileOutputStream out = new java.io.FileOutputStream(f);
            try { out.write(sb.toString().getBytes("UTF-8")); } finally { out.close(); }
            sb.append("Saved report: ").append(f.getAbsolutePath()).append("\n");
        } catch (Throwable ignored) {}
        return sb.toString();
    }

    void showCrashDiagnostics(String context, String message) {
        timerActive = false;
        LauncherLog.appendGame(this, "CRASH_DIALOG", context + " :: " + message
                + "\nLog tail: " + logBuffer.toString());
        SafetyGuard.ErrorReport rep = SafetyGuard.diagnoseError(context, message, logBuffer.toString());
        final String fullDetail = rep.summary + "\n\nSuggested Fix:\n" + rep.suggestedFix + "\n\n" + rep.technicalDetail;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.rounded(this, 0xFF0E0E12, 0x2EFFFFFF, 16));
        int pad = UiKit.dp(this, 14);
        card.setPadding(pad, UiKit.dp(this, 12), pad, UiKit.dp(this, 12));

        TextView titleTv = new TextView(this);
        titleTv.setText("Crash & Error Logs · " + rep.category);
        titleTv.setTextColor(0xFFFFFFFF);
        titleTv.setTextSize(16f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(titleTv);

        TextView subTv = new TextView(this);
        subTv.setText(rep.summary);
        subTv.setTextColor(0xFFFCA5A5);
        subTv.setTextSize(10.5f);
        subTv.setPadding(0, UiKit.dp(this, 3), 0, UiKit.dp(this, 8));
        card.addView(subTv);

        ScrollView scroller = new ScrollView(this);
        scroller.setBackground(UiKit.rounded(this, 0xFF09090B, 0xFF27272A, 10));
        TextView detailTv = new TextView(this);
        detailTv.setText(fullDetail);
        detailTv.setTextColor(0xFFD4D4D8);
        detailTv.setTextSize(9.5f);
        detailTv.setTypeface(Typeface.MONOSPACE);
        detailTv.setTextIsSelectable(true);
        detailTv.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
        scroller.addView(detailTv, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(scroller, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        actions.setPadding(0, UiKit.dp(this, 10), 0, 0);

        TextView copyBtn = new TextView(this);
        copyBtn.setText("Copy Report");
        copyBtn.setTextColor(0xFFFFFFFF);
        copyBtn.setTextSize(11.5f);
        copyBtn.setTypeface(Typeface.DEFAULT_BOLD);
        copyBtn.setBackground(UiKit.rounded(this, 0xFF16A34A, 0xFF22C55E, 9));
        copyBtn.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 8), UiKit.dp(this, 14), UiKit.dp(this, 8));
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cpLp.rightMargin = UiKit.dp(this, 8);
        actions.addView(copyBtn, cpLp);

        TextView closeBtn = new TextView(this);
        closeBtn.setText("Close Game");
        closeBtn.setTextColor(0xFFE4E4E7);
        closeBtn.setTextSize(11.5f);
        closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        closeBtn.setBackground(UiKit.rounded(this, 0xFF18181B, 0xFF27272A, 9));
        closeBtn.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 8), UiKit.dp(this, 14), UiKit.dp(this, 8));
        actions.addView(closeBtn);
        card.addView(actions);

        final android.app.Dialog dlg = new android.app.Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(card);
        Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            win.setLayout((int) (dm.widthPixels * 0.95f), (int) (dm.heightPixels * 0.92f));
        }
        copyBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("MinevexCrash", fullDetail));
                Toast.makeText(GameActivity.this, "Copied error diagnostics report", Toast.LENGTH_SHORT).show();
            }
        });
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); finish(); }
        });
        dlg.show();
    }

    private static final class CopyCrashListener implements DialogInterface.OnClickListener {
        private final GameActivity act;
        private final String detail;
        CopyCrashListener(GameActivity act, String detail) { this.act = act; this.detail = detail; }
        @Override
        public void onClick(DialogInterface d, int w) {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("MinevexCrash", detail));
            Toast.makeText(act, "Copied error diagnostics report", Toast.LENGTH_SHORT).show();
        }
    }

    private static final class SafeModeRetryClickListener implements DialogInterface.OnClickListener {
        private final GameActivity act;
        SafeModeRetryClickListener(GameActivity act) { this.act = act; }
        @Override
        public void onClick(DialogInterface d, int w) {
            String mc = act.spec != null ? act.spec.mcVersion : "";
            boolean legacy = mc.startsWith("1.8") || mc.startsWith("1.12") || mc.startsWith("1.16");
            // GL4ES only exposes desktop GL 1.x/2.x; modern Minecraft needs a GL3 renderer.
            // Written to the shared file so the main process sees it on the next launch.
            CrossProcessFlags.setString(act, CrossProcessFlags.KEY_RENDERER_MODE, legacy ? "opengles2" : "auto");
            Toast.makeText(act, "Safe Mode enabled. Tap PLAY to retry.", Toast.LENGTH_LONG).show();
            act.finish();
        }
    }

    private static final class CloseGameDialogListener implements DialogInterface.OnClickListener {
        private final GameActivity act;
        CloseGameDialogListener(GameActivity act) { this.act = act; }
        @Override public void onClick(DialogInterface d, int w) { act.finish(); }
    }

    private static final class FinishGameRunnable implements Runnable {
        private final GameActivity act;
        private final int code;
        FinishGameRunnable(GameActivity act, int code) { this.act = act; this.code = code; }
        @Override
        public void run() {
            if (code != 0 || !act.firstGameFrameRendered) {
                // A zero code without a first frame is still a failed launch. Keep the
                // activity open so the player can dismiss the dialog and retry from PLAY.
                CrossProcessFlags.setBoolean(act, CrossProcessFlags.KEY_SAFE_MODE, true);
                LauncherLog.append(act, "SIGNAL", "safe mode enabled (retry)");
                GameActivity.releaseInstanceOwnership();
                act.timerActive = false;
                act.logOverlay.setVisibility(View.VISIBLE);
                act.refreshLiveLogOverlay();
                act.scheduleLogOverlayPoll();
                act.showCrashDiagnostics("Minecraft Exit Code " + code,
                    act.buildExitFailureMessage(code));
            } else {
                CrossProcessFlags.setBoolean(act, CrossProcessFlags.KEY_SAFE_MODE, false);
                LauncherLog.append(act, "SIGNAL", "safe mode cleared");
                act.finish();
            }
        }
    }

    /** Shows the incompatible-mod list after Fabric prints it (see latch in onLogAppendedUi). */
    private static final class ModIncompatDialogRunnable implements Runnable {
        private final GameActivity act;
        ModIncompatDialogRunnable(GameActivity act) { this.act = act; }
        @Override public void run() {
            if (act.firstGameFrameRendered || act.isFinishing() || act.isDestroyed()) return;
            String detail = act.incompatDetail.toString().trim();
            if (detail.length() > 1500) detail = detail.substring(0, 1500);
            if (detail.length() == 0) {
                detail = "Fabric stopped because some mods are incompatible with this game version or each other. "
                    + "Disable or remove the conflicting mods (Mods → Installed), then try again.";
            }
            if (act.logOverlay != null) {
                act.logOverlay.setVisibility(View.VISIBLE);
                act.refreshLiveLogOverlay();
                act.scheduleLogOverlayPoll();
            }
            act.showCrashDiagnostics("Mods Incompatible", detail);
        }
    }

    private static final class BootErrorRunnable implements Runnable {
        private final GameActivity act;
        private final String err;
        private final String context;
        BootErrorRunnable(GameActivity act, String err) { this(act, err, "JVM Boot Failure"); }
        BootErrorRunnable(GameActivity act, String err, String context) {
            this.act = act;
            this.err = err;
            this.context = context;
        }
        @Override
        public void run() {
            String text = context + ": " + err;
            if (act.bootStageText != null) act.bootStageText.setText(text);
            // Only the overlay shows the failure text. lastBootStage stays the last
            // successful stage so a later failure marker cannot misreport progress.
            act.timerActive = false;
            act.logOverlay.setVisibility(View.VISIBLE);
            act.refreshLiveLogOverlay();
            act.scheduleLogOverlayPoll();
            act.showCrashDiagnostics(context, err);
        }
    }

    private static final class LiveLogListener implements Logger.eventLogListener {
        private final GameActivity act;
        LiveLogListener(GameActivity act) { this.act = act; }
        @Override public void onEventLogged(String text) { act.appendLogLine(text); }
    }

    private static final class AppendLogRunnable implements Runnable {
        private final GameActivity act;
        private final String text;
        AppendLogRunnable(GameActivity act, String text) { this.act = act; this.text = text; }
        @Override public void run() { act.onLogAppendedUi(text); }
    }

    private static final class SurfaceTouchListener implements View.OnTouchListener {
        private final GameActivity act;
        SurfaceTouchListener(GameActivity act) { this.act = act; }
        @Override public boolean onTouch(View v, MotionEvent event) { return act.handleSurfaceTouch(event); }
    }

    private static final class ReleaseMouseRunnable implements Runnable {
        private final int btn;
        ReleaseMouseRunnable(int btn) { this.btn = btn; }
        @Override public void run() { CallbackBridge.sendMouseButton(btn, false); }
    }

    private static final class KeyTouchListener implements View.OnTouchListener {
        private final GameActivity act;
        private final String id;
        private final int code;
        private final boolean isMouse;
        private final boolean isToggle;
        private boolean toggledOn = false;

        KeyTouchListener(GameActivity act, String id, int code, boolean isMouse, boolean isToggle) {
            this.act = act;
            this.id = id;
            this.code = code;
            this.isMouse = isMouse;
            this.isToggle = isToggle;
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            // All editable controls now live in ControlEditor. Hotbar slots and any
            // legacy views keep their simple press behaviour here.
            if (act.editor != null && act.editor.touch(v, id, e)) return true;

            int action = e.getActionMasked();
            if (isToggle) {
                if (action == MotionEvent.ACTION_DOWN) {
                    toggledOn = !toggledOn;
                    CallbackBridge.sendUiKeyPress(code, toggledOn);
                    v.setBackground(UiKit.rounded(act, toggledOn ? 0xCC8B5CF6 : 0x8C151C2E, toggledOn ? 0xFFA78BFA : 0x88334155, 11));
                }
                return true;
            }
            if (action == MotionEvent.ACTION_DOWN) {
                v.setBackground(UiKit.rounded(act, 0xCC8B5CF6, 0xFFA78BFA, 11));
                v.setScaleX(0.93f); v.setScaleY(0.93f);
                if (isMouse) CallbackBridge.sendUiMouseButton(code, true);
                else CallbackBridge.sendUiKeyPress(code, true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.setBackground(UiKit.rounded(act, 0x8C151C2E, 0x88334155, 11));
                v.setScaleX(1f); v.setScaleY(1f);
                if (isMouse) CallbackBridge.sendUiMouseButton(code, false);
                else CallbackBridge.sendUiKeyPress(code, false);
            }
            return true;
        }
    }

    private static final class TapKeyClickListener implements View.OnClickListener {
        private final int code;
        TapKeyClickListener(int code) { this.code = code; }
        @Override public void onClick(View v) { CallbackBridge.sendUiKeyTap(code); }
    }

    private static final class ChatDialogClickListener implements View.OnClickListener {
        private final GameActivity act;
        ChatDialogClickListener(GameActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.showChatInputDialog(); }
    }

    private static final class ToggleEditKeysClickListener implements View.OnClickListener {
        private final GameActivity act;
        ToggleEditKeysClickListener(GameActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.toggleEditMode(); }
    }

    private static final class ToggleHideHudClickListener implements View.OnClickListener {
        private final GameActivity act;
        ToggleHideHudClickListener(GameActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.toggleHideHud(); }
    }

    private static final class ToggleLogClickListener implements View.OnClickListener {
        private final GameActivity act;
        ToggleLogClickListener(GameActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.toggleLogOverlay(); }
    }

    private static final class SendChatConfirmListener implements DialogInterface.OnClickListener {
        private final EditText input;
        SendChatConfirmListener(EditText input) { this.input = input; }
        @Override
        public void onClick(DialogInterface dialog, int which) {
            String msg = input.getText().toString();
            if (msg.length() == 0) return;
            CallbackBridge.sendKeyTap(LwjglGlfwKeycode.GLFW_KEY_T);
            for (int i = 0; i < msg.length(); i++) {
                CallbackBridge.sendChar(msg.charAt(i), 0);
            }
            CallbackBridge.sendKeyTap(LwjglGlfwKeycode.GLFW_KEY_ENTER);
        }
    }
}
