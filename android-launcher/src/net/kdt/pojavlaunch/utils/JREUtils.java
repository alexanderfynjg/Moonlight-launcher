/* 
 * Derived from / compatible with PojavLauncher (https://github.com/PojavLauncherTeam/PojavLauncher).
 * Copyright (c) PojavLauncherTeam & contributors. Licensed under GNU GPL v3.0.
 */
package net.kdt.pojavlaunch.utils;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.system.Os;
import android.util.Log;

import com.bytedance.android.bytehook.ByteHook;
import com.oracle.dalvik.VMLauncher;

import net.kdt.pojavlaunch.Logger;

import org.lwjgl.glfw.CallbackBridge;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

public final class JREUtils {
    private static final String TAG = "MinevexJRE";

    public static String LD_LIBRARY_PATH = "";
    public static String jvmLibraryPath = "";
    public static String nativeLibDir = "";
    public static String localRenderer = "opengles3_ltw";

    // Renderer ids are the values already used by LauncherStore / MinecraftInstaller.
    public static final String RENDERER_MOBILEGLUES = "mobileglues";
    public static final String RENDERER_LTW = "opengles3_ltw";
    public static final String RENDERER_GL4ES = "opengles2";
    public static final String RENDERER_ZINK = "vulkan_zink";

    // Only native libraries that are actually shipped in jniLibs/arm64-v8a are named here.
    public static final String LIB_LTW = "libltw.so";
    public static final String LIB_GL4ES = "libgl4es_114.so";
    public static final String LIB_OSMESA = "libOSMesa.so";

    // Stable structured stage identifiers. GameActivity uses these exact literals, so the
    // launcher-side detector can match on the ID instead of guessing from arbitrary log text.
    public static final String STAGE_JVM_LIBRARY_LOAD = "JVM_LIBRARY_LOAD";
    public static final String STAGE_JVM_ENVIRONMENT_SETUP = "JVM_ENVIRONMENT_SETUP";
    public static final String STAGE_JLI_LAUNCH = "JLI_LAUNCH";
    // These describe only what Java can truthfully observe around the native VMLauncher.launchJVM
    // call. Java cannot observe native dlsym, so no JLI_SYMBOL_RESOLUTION event is emitted here.
    public static final String STAGE_JLI_INVOCATION_STARTED = "JLI_INVOCATION_STARTED";
    public static final String STAGE_JLI_INVOCATION_RETURNED = "JLI_INVOCATION_RETURNED";
    public static final String STAGE_JLI_INVOCATION_FAILED = "JLI_INVOCATION_FAILED";
    public static final String STAGE_JNI_INITIALIZATION = "JNI_INITIALIZATION";
    public static final String STAGE_FABRIC_INITIALIZATION = "FABRIC_INITIALIZATION";
    public static final String STAGE_MINECRAFT_BOOT = "MINECRAFT_BOOT";
    public static final String STAGE_RENDERER_INITIALIZATION = "RENDERER_INITIALIZATION";

    private static final Object STAGE_EVENT_LOCK = new Object();

    private static volatile boolean exitHookLoaded = false;
    private static volatile boolean logcatBridgeStarted = false;
    private static volatile File activeTraceFile = null;
    private static volatile boolean awtLibraryLoaded = false;
    // Kept so diagnostic tails can be read from the shared files dir without changing the
    // boolean-only native dlopen signature.
    private static volatile Context appContext = null;
    // Tracks whether the active launch targets MC 26.x (OpenJDK 25) so MobileGlues routes to
    // libmobileglues_263.so (PR #65 terrain shader fix) while MC 1.21.x stays on official v2.0.1.1.
    private static volatile boolean currentLaunchIsMc26 = false;

    static {
        // ByteHook.init()/libexithook.so load runs in JREUtils static init, which is touched
        // very early in GameActivity.onCreate. A native fault there is uncatchable and killed
        // the game process before a single boot line was written. Exit reasons are now read
        // with Android's getHistoricalProcessExitReasons instead, so skip this optional hook.
        site.minevex.launcher.LauncherLog.appendGame(null, "STAGE", "JREUtils static init: skipping optional ByteHook/exithook");
        exitHookLoaded = false;
        site.minevex.launcher.LauncherLog.append(null, "JVM", "JREUtils static init: before pojavexec load");
        try {
            System.loadLibrary("pojavexec");
        } catch (Throwable t) {
            Log.e(TAG, "Failed to load libpojavexec.so", t);
            site.minevex.launcher.LauncherLog.append(null, "JVM", "JREUtils static init: pojavexec load failed "
                    + t.getClass().getName() + ": " + t.getMessage() + " :: " + Log.getStackTraceString(t));
        }
        site.minevex.launcher.LauncherLog.append(null, "JVM", "JREUtils static init: pojavexec loaded");
        // libpojavexec_awt.so is optional and is not used by the renderer path. Its JNI_OnLoad
        // resolves static methods on the minimal net.kdt.pojavlaunch.MainActivity stub; when
        // those are absent a native abort kills the process before catch(Throwable) or
        // SafetyGuard can observe it. Load it only if a caller explicitly needs AWT.
        site.minevex.launcher.LauncherLog.append(null, "JVM",
                "JREUtils static init: skipped optional pojavexec_awt (JNI_OnLoad faults; unused by renderer)");
    }

    /** Lazy, guarded load of the optional AWT bridge. Deliberately never called during boot;
     *  a native abort inside its JNI_OnLoad is uncatchable by Java. Full failure details are
     *  recorded in latest.log, matching the old eager-load catch(Throwable). */
    private static synchronized void ensureAwtLibraryLoaded() {
        if (awtLibraryLoaded) return;
        try {
            System.loadLibrary("pojavexec_awt");
            awtLibraryLoaded = true;
        } catch (Throwable t) {
            Log.w(TAG, "Optional libpojavexec_awt.so not loaded: " + t.getMessage());
            site.minevex.launcher.LauncherLog.append(null, "JVM", "[JVM] Optional libpojavexec_awt.so load failed: "
                    + t.getClass().getName() + ": " + t.getMessage() + " :: " + Log.getStackTraceString(t));
        }
    }

    /** Guarded entry point for callers that actually need AWT frame data; never used on boot. */
    public static int[] renderAWTScreenFrameViaAwt() {
        ensureAwtLibraryLoaded();
        return renderAWTScreenFrame();
    }

    /**
     * A missing runtime or renderer library must not reach a native dlopen: that kills the
     * process without a Java stack and leaves the debug report with no explanation.
     */
    public static final class LaunchPrerequisiteException extends RuntimeException {
        public final String status;
        public final String label;
        private LaunchPrerequisiteException(String status, String label, String message) {
            super(message);
            this.status = status;
            this.label = label;
        }
    }

    private JREUtils() {}

    /**
     * This project ships no MobileGLUES library in jniLibs/assets and has no download URL for
     * one, so do not invent a file name. Accept only a .so that is physically present in the
     * native library directory and whose real name identifies it as MobileGLUES.
     * Returns the real file name, or null when no such library is bundled.
     */
    public static String findMobileGluesLibrary(String nativeLibDir) {
        site.minevex.launcher.RendererPluginHelper.ResolvedMobileGlues resolved =
                site.minevex.launcher.RendererPluginHelper.resolveMobileGlues(appContext, nativeLibDir, currentLaunchIsMc26);
        if (resolved != null && resolved.fullGlPath != null) return resolved.fullGlPath;
        if (nativeLibDir == null || nativeLibDir.length() == 0) return null;
        if (currentLaunchIsMc26) {
            File patched263 = new File(nativeLibDir, "libmobileglues_263.so");
            if (patched263.isFile()) return patched263.getAbsolutePath();
        }
        File standardMg = new File(nativeLibDir, "libmobileglues.so");
        if (standardMg.isFile()) return standardMg.getAbsolutePath();
        File[] files = new File(nativeLibDir).listFiles();
        if (files == null) return null;
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            String name = f.getName();
            if (f.isFile() && name.endsWith(".so")
                    && name.toLowerCase(java.util.Locale.US).contains(RENDERER_MOBILEGLUES)) {
                return f.getAbsolutePath();
            }
        }
        return null;
    }

    /** Renderer library actually usable for this renderer, or null when MobileGLUES is absent. */
    public static String resolveGraphicsLibrary(String renderer, String nativeLibDir) {
        if (RENDERER_MOBILEGLUES.equals(renderer)) return findMobileGluesLibrary(nativeLibDir);
        if (RENDERER_LTW.equals(renderer)) return LIB_LTW;
        if (RENDERER_ZINK.equals(renderer)) return LIB_OSMESA;
        return LIB_GL4ES;
    }

    private static boolean usesGl3(String renderer) {
        return RENDERER_LTW.equals(renderer) || RENDERER_MOBILEGLUES.equals(renderer)
                || RENDERER_ZINK.equals(renderer);
    }

    public static void setTraceLogFile(File file) {
        activeTraceFile = file;
    }

    public static void trace(String line) {
        if (line == null) return;
        Log.i(TAG, line);
        try {
            site.minevex.launcher.LauncherLog.append(null, "TRACE", line);
        } catch (Throwable ignored) {}
        try {
            Logger.appendToLog(line);
        } catch (Throwable ignored) {}
        File f = activeTraceFile;
        if (f != null) {
            try {
                FileOutputStream fos = new FileOutputStream(f, true);
                fos.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                fos.flush();
                fos.close();
            } catch (Throwable ignored) {}
        }
        // Feed real JVM boot stage traces to the game boot overlay without changing
        // any of the existing trace destinations above.
        try {
            site.minevex.launcher.GameActivity.onBootTraceLine(line);
        } catch (Throwable ignored) {}
    }

    /**
     * Emits one structured boot-stage event into the app-owned launcher_game.log. This writes
     * the file directly: it deliberately does NOT call Log.i or LauncherLog.appendGame, so the
     * line can never be re-captured through a logcat tag by LogcatCapture or the JRE logcat
     * bridge. Single parseable format, one line per event (LogcatCapture.STAGE_EVENT):
     *   [STAGE] id=<ID> status=<started|ok|failed> timestamp=<epochMs> message=pid=<pid> thread=<name> <text>
     * Callers emit "ok" only after the corresponding milestone was actually observed.
     */
    private static volatile String activeLaunchSessionId = "";
    private static volatile String activeInitId = "";

    public static void setLaunchIds(String sessionId, String initId) {
        activeLaunchSessionId = sessionId != null ? sessionId : "";
        activeInitId = initId != null ? initId : "";
    }

    public static void stageEvent(Context ctx, String stage, String status, String message) {
        if (stage == null || status == null) return;
        Context target = ctx != null ? ctx : appContext;
        if (target == null) return;
        String safeStatus = ("started".equals(status) || "ok".equals(status) || "failed".equals(status))
                ? status : "started";
        String msg = message == null ? "" : message.replace('\r', ' ').replace('\n', ' ');
        String line = "[STAGE] id=" + stage
                + " status=" + safeStatus
                + " timestamp=" + System.currentTimeMillis()
                + (activeLaunchSessionId.length() > 0 ? " session=" + activeLaunchSessionId : "")
                + (activeInitId.length() > 0 ? " init=" + activeInitId : "")
                + " message=pid=" + android.os.Process.myPid()
                + " thread=" + Thread.currentThread().getName()
                + " " + msg + "\n";
        synchronized (STAGE_EVENT_LOCK) {
            FileOutputStream out = null;
            try {
                out = new FileOutputStream(site.minevex.launcher.LauncherLog.gameFile(target), true);
                out.write(line.getBytes(StandardCharsets.UTF_8));
            } catch (Throwable ignored) {
            } finally {
                if (out != null) {
                    try { out.close(); } catch (Throwable ignored) {}
                }
            }
        }
    }

    /** Bounded last-lines reader used only for diagnostic tails; never throws. */
    private static List<String> readTailLines(File f, int maxLines) {
        List<String> out = new ArrayList<String>();
        if (f == null || !f.isFile()) return out;
        java.util.ArrayDeque<String> tail = new java.util.ArrayDeque<String>();
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                if (tail.size() >= maxLines) tail.removeFirst();
                tail.addLast(line);
            }
        } catch (Throwable ignored) {
        } finally {
            if (reader != null) {
                try { reader.close(); } catch (Throwable ignored) {}
            }
        }
        out.addAll(tail);
        return out;
    }

    /** Last ~40 lines of launcher_game.log and logcat.txt, filtered to native-loader clues. */
    private static String dlopenDiagnosticTail() {
        Context ctx = appContext;
        if (ctx == null) return "";
        File[] files = new File[] {
                site.minevex.launcher.LauncherLog.gameFile(ctx),
                site.minevex.launcher.LogcatCapture.file(ctx)
        };
        StringBuilder out = new StringBuilder();
        for (int f = 0; f < files.length; f++) {
            List<String> lines = readTailLines(files[f], 40);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                String low = line.toLowerCase(java.util.Locale.US);
                if (low.contains("jrelog") || low.contains("dlopen") || low.contains("linker")
                        || low.contains("cannot locate symbol")) {
                    if (out.length() > 0) out.append('\n');
                    out.append(line);
                }
            }
        }
        return out.toString();
    }

    /** Normalize a -Dkey=value argument: drop every earlier occurrence and add one
     *  authoritative value so the broad path survives version JSON / user flag overrides. */
    private static void setNormalizedPropertyArg(List<String> argv, String key, String value) {
        String prefix = "-D" + key + "=";
        for (int i = argv.size() - 1; i >= 0; i--) {
            if (argv.get(i).startsWith(prefix)) argv.remove(i);
        }
        argv.add(prefix + value);
    }

    /** Bounded, non-sensitive argv summary for launch diagnostics. Only an explicit allowlist
     *  is emitted verbatim; credentials, tokens, UUIDs, -Dlightning and the full classpath are
     *  counted but never printed. This is a Java-only observation, not a claim about JNI. */
    private static String safeArgvSummary(List<String> argv) {
        StringBuilder out = new StringBuilder();
        int omitted = 0;
        for (int i = 0; i < argv.size(); i++) {
            String a = argv.get(i);
            if (a == null) continue;
            if (a.startsWith("-Xms") || a.startsWith("-Xmx")
                    || a.startsWith("-XX:ActiveProcessorCount=")
                    || a.equals("-Dos.name=Linux") || a.startsWith("-Dos.version=")
                    || a.startsWith("-Duser.language=") || a.startsWith("-Duser.timezone=")
                    || a.startsWith("-Djava.awt.headless=")
                    || a.startsWith("-Dorg.lwjgl.opengl.libname=")
                    || a.startsWith("--add-exports=") || a.startsWith("--add-opens=")) {
                if (out.length() > 0) out.append(' ');
                out.append(a);
                continue;
            }
            omitted++;
        }
        if (omitted > 0) out.append(" <").append(omitted).append(" other args omitted>");
        return out.toString();
    }

    /** Records a failed native dlopen in latest.log instead of silently discarding the result.
     *  The native API exposes only a boolean, so the error detail is the failed call itself. */
    private static boolean dlopenChecked(String path) {
        boolean ok = dlopen(path);
        if (!ok) {
            String tail = dlopenDiagnosticTail();
            site.minevex.launcher.LauncherLog.append(null, "JVM",
                    "[JVM] dlopen failed " + path + " error=dlopen returned false");
            // Keep the captured tail in the app-owned trace file only. Writing it through
            // LauncherLog.append would re-emit captured logcat text and create a feedback loop.
            if (tail.length() > 0) {
                File traceFile = activeTraceFile;
                if (traceFile == null && appContext != null) {
                    traceFile = new File(appContext.getFilesDir(), "last_launch_trace.log");
                }
                if (traceFile != null) {
                    try {
                        File parent = traceFile.getParentFile();
                        if (parent != null && !parent.isDirectory()) parent.mkdirs();
                        java.io.FileWriter w = new java.io.FileWriter(traceFile, true);
                        w.write("[JVM] dlopen failed " + path + " error=dlopen returned false :: log tail:\n");
                        w.write(tail);
                        w.write('\n');
                        w.close();
                    } catch (Throwable ignored) {}
                }
            }
        }
        return ok;
    }

    public static String findInLdLibPath(String libName) {
        String path = Os.getenv("LD_LIBRARY_PATH");
        if (path == null || path.length() == 0) path = LD_LIBRARY_PATH;
        if (path != null && path.length() > 0) {
            String[] parts = path.split(":");
            for (int i = 0; i < parts.length; i++) {
                File f = new File(parts[i], libName);
                if (f.exists() && f.isFile()) {
                    return f.getAbsolutePath();
                }
            }
        }
        return libName;
    }

    private static void collectSoFiles(File dir, List<File> out) {
        File[] list = dir.listFiles();
        if (list == null) return;
        for (int i = 0; i < list.length; i++) {
            File f = list[i];
            if (f.isFile() && f.getName().endsWith(".so")) {
                out.add(f);
            } else if (f.isDirectory()) {
                collectSoFiles(f, out);
            }
        }
    }

    /** Writes Android's live active-network IPv4 DNS servers + fast timeout options into resolv.conf before every launch. */
    private static void refreshAndroidResolvConf(Context ctx, File resolv) {
        if (resolv == null) return;
        List<String> dnsList = new ArrayList<String>();
        try {
            android.net.ConnectivityManager cm =
                    (android.net.ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null && Build.VERSION.SDK_INT >= 23) {
                android.net.Network active = cm.getActiveNetwork();
                if (active != null) {
                    android.net.LinkProperties lp = cm.getLinkProperties(active);
                    if (lp != null && lp.getDnsServers() != null) {
                        for (java.net.InetAddress addr : lp.getDnsServers()) {
                            if (addr instanceof java.net.Inet4Address) {
                                String ip = addr.getHostAddress();
                                if (ip != null && ip.length() > 0 && !ip.startsWith("127.") && !dnsList.contains(ip)) {
                                    dnsList.add(ip);
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        if (!dnsList.contains("1.1.1.1")) dnsList.add("1.1.1.1");
        if (!dnsList.contains("8.8.8.8")) dnsList.add("8.8.8.8");

        StringBuilder sb = new StringBuilder();
        // CRITICAL: this file is the JVM's ONLY DNS source in-game
        // (-Dext.net.resolvPath). The previous "timeout:1 attempts:2" gave each
        // lookup 1s before failing - on PH mobile data that regularly times out
        // the SRV/A resolution Minecraft needs for EVERY server, showing
        // "connection error" on all servers while other launchers (system DNS)
        // worked. Use sane resolver values instead (5s x 3 attempts).
        sb.append("options timeout:5 attempts:3\n");
        // Always include at least one public fallback within the first 3
        // nameservers (the resolver ignores entries past MAXNS=3): carrier
        // DNS first, then Cloudflare/Google. If the carrier returns 3 servers
        // of its own, the public fallbacks must still fit.
        java.util.List<String> ordered = new ArrayList<String>();
        if (!dnsList.isEmpty()) ordered.add(dnsList.get(0));
        for (String fb : new String[] { "1.1.1.1", "8.8.8.8" }) {
            if (!ordered.contains(fb)) ordered.add(fb);
        }
        for (String dns : dnsList) {
            if (ordered.size() >= 3) break;
            if (!ordered.contains(dns)) ordered.add(dns);
        }
        for (String dns : ordered) {
            sb.append("nameserver ").append(dns).append('\n');
        }
        FileOutputStream fos = null;
        try {
            File parent = resolv.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            fos = new FileOutputStream(resolv);
            fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } catch (Throwable ignored) {
        } finally {
            if (fos != null) try { fos.close(); } catch (Throwable ignored) {}
        }
    }

    private static String resolveJreLibRel(String jreHome) {
        File aarch64 = new File(jreHome, "lib/aarch64");
        if (aarch64.exists() && aarch64.isDirectory()) return "lib/aarch64";
        return "lib";
    }

    public static void relocateLibPath(String jreHome, String appNativeLibDir) {
        nativeLibDir = appNativeLibDir;
        String libRel = resolveJreLibRel(jreHome);
        File serverDir = new File(jreHome + "/" + libRel + "/server");
        jvmLibraryPath = jreHome + "/" + libRel + "/" + (serverDir.exists() ? "server" : "client");

        StringBuilder sb = new StringBuilder();
        sb.append(jreHome).append("/").append(libRel).append("/jli:");
        sb.append(jreHome).append("/").append(libRel).append(":");
        sb.append("/system/lib64:/vendor/lib64:/vendor/lib64/hw:");
        sb.append(nativeLibDir);
        LD_LIBRARY_PATH = sb.toString();
    }

    public static void setJavaEnvironment(
            Context ctx,
            String jreHome,
            String gameHome,
            String renderer,
            int winWidth,
            int winHeight
    ) throws Throwable {
        localRenderer = renderer != null ? renderer : "opengles3_ltw";
        currentLaunchIsMc26 = (jreHome != null && jreHome.contains("jre25"));
        File cacheDir = ctx.getCacheDir();
        if (!cacheDir.exists()) cacheDir.mkdirs();

        Map<String, String> env = new LinkedHashMap<String, String>();
        env.put("POJAV_NATIVEDIR", nativeLibDir);
        env.put("JAVA_HOME", jreHome);
        env.put("HOME", gameHome);
        env.put("TMPDIR", cacheDir.getAbsolutePath());
        env.put("LIBGL_MIPMAP", "3");
        env.put("LIBGL_NOERROR", "1");
        env.put("LIBGL_NOINTOVLHACK", "1");
        env.put("LIBGL_NORMALIZE", "1");
        // IMPORTANT: libpojavexec.so calls strcmp(getenv("FORCE_VSYNC"), "true") without a NULL check!
        // Unsetting FORCE_VSYNC or POJAV_VSYNC_IN_ZINK causes SIGSEGV in libc __strcmp_aarch64.
        // Always pass explicit "false" / "0" so VSync stays OFF and strcmp never dereferences NULL.
        env.put("FORCE_VSYNC", "false");
        env.put("POJAV_VSYNC_IN_ZINK", "0");
        env.put("LIBGL_VSYNC", "0");
        env.put("MESA_GLTHREAD", "true");
        env.put("MESA_GLSL_CACHE_DIR", cacheDir.getAbsolutePath());
        env.put("force_glsl_extensions_warn", "true");
        env.put("allow_higher_compat_version", "true");
        env.put("allow_glsl_extension_directive_midshader", "true");
        // Only the Zink renderer should force the Zink Mesa driver. Setting it for LTW/GL4ES
        // made Android pick the wrong GL driver and broke modern Minecraft.
        if ("vulkan_zink".equals(localRenderer)) {
            env.put("MESA_LOADER_DRIVER_OVERRIDE", "zink");
        }
        env.put("LD_LIBRARY_PATH", LD_LIBRARY_PATH);
        env.put("PATH", jreHome + "/bin:" + (Os.getenv("PATH") != null ? Os.getenv("PATH") : "/system/bin"));
        env.put("POJAV_RENDERER", localRenderer);

        if (RENDERER_LTW.equals(localRenderer)) {
            env.put("LIBGL_ES", "3");
            env.put("POJAVEXEC_EGL", LIB_LTW);
        } else if (RENDERER_MOBILEGLUES.equals(localRenderer)) {
            site.minevex.launcher.RendererPluginHelper.ResolvedMobileGlues mg =
                    site.minevex.launcher.RendererPluginHelper.resolveMobileGlues(ctx, nativeLibDir, currentLaunchIsMc26);
            String mgGlPath = mg != null ? mg.fullGlPath : (nativeLibDir + "/libmobileglues.so");
            String mgEglPath = mg != null ? mg.fullEglPath : mgGlPath;
            String mgNativeDir = mg != null ? mg.nativeDir : nativeLibDir;
            if (mg != null && mg.externalPlugin && mgNativeDir != null && !LD_LIBRARY_PATH.contains(mgNativeDir)) {
                LD_LIBRARY_PATH = mgNativeDir + ":" + LD_LIBRARY_PATH;
                env.put("LD_LIBRARY_PATH", LD_LIBRARY_PATH);
            }
            if (mg != null && mg.extraEnv != null) {
                for (Map.Entry<String, String> pe : mg.extraEnv.entrySet()) {
                    String k = pe.getKey();
                    if ("FORCE_VSYNC".equals(k) || "POJAV_VSYNC_IN_ZINK".equals(k)) continue;
                    env.put(k, pe.getValue());
                }
            }
            env.put("LIBGL_ES", "3");
            env.put("LIBGL_VSYNC", "0");
            env.put("POJAV_RENDERER", "opengles3");
            env.put("POJAVEXEC_EGL", mgEglPath);
            env.put("LIBGL_EGL", mgEglPath);
            env.put("LIBGL_NAME", mgGlPath);
            env.put("DRIVER_PATH", mgNativeDir);
            File mgDir = site.minevex.launcher.RendererPluginHelper.prepareMobileGluesConfigDir(
                    ctx, readTotalRamMb(ctx), currentLaunchIsMc26);
            env.put("MG_DIR_PATH", mgDir.getAbsolutePath());
            trace("[Minevex] MobileGlues hook: source=" + (mg != null ? mg.sourceLabel : "fallback")
                    + " gl=" + mgGlPath + " egl=" + mgEglPath + " mgDir=" + mgDir.getAbsolutePath());
        } else if (RENDERER_ZINK.equals(localRenderer)) {
            // Safe MC 1.21.11 Vulkan (Zink) setup: verify device Vulkan ICD + OSMesa exist first,
            // otherwise gracefully fall back to MobileGlues so 1.21.11 never crashes on unsupported GPUs.
            boolean hasSystemVulkan = new File("/system/lib64/libvulkan.so").exists()
                    || new File("/vendor/lib64/libvulkan.so").exists();
            boolean hasOsMesa = new File(nativeLibDir, LIB_OSMESA).isFile();
            // GPU family from vendor EGL presence (no GL context exists yet at env setup).
            boolean isAdreno = new File("/vendor/lib64/egl/libEGL_adreno.so").exists()
                    || (Build.HARDWARE != null && Build.HARDWARE.toLowerCase(java.util.Locale.US).contains("qcom"));
            // Real GL_RENDERER probe (GpuProbe): the /vendor file stat alone returns
            // false on devices where SELinux denies it, letting Zink/VulkanMod
            // paths engage on Mali GPUs that cannot support them.
            boolean isMali = site.minevex.launcher.GpuProbe.isMaliGpu();
            File turnipLib = isAdreno ? new File(nativeLibDir, "libvulkan_freedreno.so") : null;
            boolean canUseTurnip = turnipLib != null && turnipLib.isFile();
            // Mali + OSMesa Zink crashes/hangs on many devices (upstream dropped OSMesa
            // for real EGL/Kopper); only Adreno+Turnip or non-Mali system Vulkan may use it.
            // Everything else falls back to MobileGlues below instead of crashing.
            boolean canUseZink = hasSystemVulkan && hasOsMesa && (canUseTurnip || !isMali);
            if (canUseZink) {
                env.put("LIBGL_ES", "3");
                env.put("GALLIUM_DRIVER", "zink");
                env.put("MESA_LOADER_DRIVER_OVERRIDE", "zink");
                env.put("MESA_GL_VERSION_OVERRIDE", "4.6");
                env.put("MESA_GLSL_VERSION_OVERRIDE", "460");
                env.put("ZINK_DESCRIPTORS", "lazy");
                env.put("MESA_NO_ERROR", "1");
                env.put("MESA_VK_WSI_PRESENT_MODE", "immediate");
                env.put("POJAV_VSYNC_IN_ZINK", "0");
                env.put("POJAV_RENDERER", "vulkan_zink");
                env.put("POJAVEXEC_EGL", LIB_OSMESA);
                if (canUseTurnip) {
                    // Bundled Turnip (Freedreno) ICD: the only working Vulkan 1.2+ driver
                    // on many Adreno GPUs whose system driver is Vulkan 1.0/1.1 only.
                    env.put("VK_DRIVER_FILES", turnipLib.getAbsolutePath());
                    env.put("VK_ICD_FILENAMES", turnipLib.getAbsolutePath());
                }
            } else {
                trace("[Minevex] Vulkan/Zink unavailable on this device (vk=" + hasSystemVulkan + ", osmesa=" + hasOsMesa
                        + ", adreno=" + isAdreno + ", mali=" + isMali + ", turnip=" + canUseTurnip + "), falling back to MobileGlues.");
                site.minevex.launcher.RendererPluginHelper.ResolvedMobileGlues mg =
                        site.minevex.launcher.RendererPluginHelper.resolveMobileGlues(ctx, nativeLibDir, currentLaunchIsMc26);
                String mgGlPath = mg != null ? mg.fullGlPath : (nativeLibDir + "/libmobileglues.so");
                String mgEglPath = mg != null ? mg.fullEglPath : mgGlPath;
                String mgNativeDir = mg != null ? mg.nativeDir : nativeLibDir;
                localRenderer = RENDERER_MOBILEGLUES;
                env.put("LIBGL_ES", "3");
                env.put("POJAV_RENDERER", "opengles3");
                env.put("POJAVEXEC_EGL", mgEglPath);
                env.put("LIBGL_EGL", mgEglPath);
                env.put("LIBGL_NAME", mgGlPath);
                env.put("DRIVER_PATH", mgNativeDir);
                File mgDir = site.minevex.launcher.RendererPluginHelper.prepareMobileGluesConfigDir(
                        ctx, readTotalRamMb(ctx), currentLaunchIsMc26);
                env.put("MG_DIR_PATH", mgDir.getAbsolutePath());
                env.remove("MESA_LOADER_DRIVER_OVERRIDE");
            }
        } else {
            env.put("LIBGL_ES", "2");
        }

        env.put("AWTSTUB_WIDTH", Integer.toString(Math.max(320, winWidth)));
        env.put("AWTSTUB_HEIGHT", Integer.toString(Math.max(240, winHeight)));

        for (Map.Entry<String, String> e : env.entrySet()) {
            try {
                Os.setenv(e.getKey(), e.getValue(), true);
            } catch (Throwable t) {
                Log.w(TAG, "setenv failed for " + e.getKey(), t);
            }
        }
        trace("[FPS_DIAG] Renderer env: requested=" + localRenderer
                + " POJAV_RENDERER=" + env.get("POJAV_RENDERER")
                + " POJAVEXEC_EGL=" + env.get("POJAVEXEC_EGL")
                + " FORCE_VSYNC=" + env.get("FORCE_VSYNC")
                + " LIBGL_VSYNC=" + env.get("LIBGL_VSYNC")
                + " POJAV_VSYNC_IN_ZINK=" + env.get("POJAV_VSYNC_IN_ZINK")
                + " LIBGL_ES=" + env.get("LIBGL_ES"));
        // Match upstream PojavLauncher/ZalithLauncher: prepend jvmLibraryPath before LD_LIBRARY_PATH
        setLdLibraryPath(jvmLibraryPath + ":" + LD_LIBRARY_PATH);
    }

    public static void redirectAndPrintJRELog() {
        if (logcatBridgeStarted) return;
        logcatBridgeStarted = true;
        new Thread(new LogcatBridgeRunnable(), "MinevexLogcat").start();
    }

    private static File firstExisting(File... candidates) {
        for (int i = 0; i < candidates.length; i++) {
            if (candidates[i] != null && candidates[i].isFile()) return candidates[i];
        }
        return null;
    }

    private static void ensureRuntimeIntegrity(String jreHome) throws Throwable {
        String libRel = resolveJreLibRel(jreHome);
        File libDir = new File(jreHome, libRel);
        File modules = firstExisting(new File(libDir, "modules"), new File(jreHome, "lib/modules"));
        if (modules == null || modules.length() < 1024L * 1024L) {
            throw new IllegalStateException("Java 21 runtime is incomplete (lib/modules missing or truncated). Reinstall ARM64 Java 21.");
        }
        File jvm = firstExisting(
                new File(jvmLibraryPath, "libjvm.so"),
                new File(libDir, "server/libjvm.so"),
                new File(jreHome, "lib/server/libjvm.so")
        );
        if (jvm == null || jvm.length() < 1024L * 1024L) {
            throw new IllegalStateException("Java 21 VM library is missing (libjvm.so). Reinstall ARM64 Java 21.");
        }
        File jli = new File(findInLdLibPath("libjli.so"));
        if (!jli.isFile() || jli.length() < 1024L) {
            jli = firstExisting(new File(libDir, "libjli.so"), new File(libDir, "jli/libjli.so"));
        }
        if (jli == null || !jli.isFile() || jli.length() < 1024L) {
            throw new IllegalStateException("Java 21 launcher library is missing (libjli.so). Reinstall ARM64 Java 21.");
        }
    }

    /**
     * Validate everything that would otherwise fail inside native code. Runs on the game
     * thread before any JVM/dlopen call and turns a silent process death into a readable
     * status marker plus a line in the launcher log.
     */
    public static void verifyLaunchPrerequisites(Context ctx, String jreHome, String renderer, String nativeLibDir) {
        File jre = new File(jreHome == null ? "" : jreHome);
        String libRel = resolveJreLibRel(jre.getAbsolutePath());
        File modules = firstExisting(new File(jre, libRel + "/modules"), new File(jre, "lib/modules"));
        File jvm = firstExisting(
                new File(jvmLibraryPath, "libjvm.so"),
                new File(jre, libRel + "/server/libjvm.so"),
                new File(jre, "lib/server/libjvm.so")
        );
        boolean runtimeMissing = !jre.isDirectory()
                || modules == null || !modules.isFile() || modules.length() < 1024L * 1024L
                || jvm == null || !jvm.isFile() || jvm.length() < 1024L * 1024L;
        if (runtimeMissing) {
            trace("[Minevex PREREQ] Java 21 runtime missing or incomplete at " + jre.getAbsolutePath());
            // The launcher does have a runtime installer; use it instead of reporting a
            // generic crash. Never invent a native-library download that does not exist.
            try {
                boolean isJ25 = jre.getName().contains("25");
                site.minevex.launcher.LauncherLog.append(ctx, "PREREQ",
                        "Java " + (isJ25 ? "25" : "21") + " runtime missing at " + jre.getAbsolutePath() + "; attempting runtime installer");
                site.minevex.launcher.MinecraftInstaller.ensureJreInstalledForVersion(ctx, isJ25 ? "26.3" : "1.21.11");
            } catch (Throwable t) {
                trace("[Minevex PREREQ] Runtime installer failed: " + t);
            }
            modules = firstExisting(new File(jre, libRel + "/modules"), new File(jre, "lib/modules"));
            jvm = firstExisting(new File(jvmLibraryPath, "libjvm.so"),
                    new File(jre, libRel + "/server/libjvm.so"), new File(jre, "lib/server/libjvm.so"));
            runtimeMissing = !jre.isDirectory()
                    || modules == null || !modules.isFile() || modules.length() < 1024L * 1024L
                    || jvm == null || !jvm.isFile() || jvm.length() < 1024L * 1024L;
            if (runtimeMissing) {
                throw new LaunchPrerequisiteException("MISSING_JAVA_RUNTIME", "Java runtime missing",
                        "The ARM64 Java 21 runtime is missing or incomplete at " + jre.getAbsolutePath()
                                + ". Return to the launcher and let setup install it; check storage and network if setup keeps failing.");
            }
        }

        File bridge = new File(nativeLibDir == null ? "" : nativeLibDir, "libpojavexec.so");
        if (!bridge.isFile()) {
            throw new LaunchPrerequisiteException("MISSING_NATIVE_LIBRARY", "Native bridge missing",
                    "Required native library libpojavexec.so is missing from " + nativeLibDir
                            + ". Reinstall the Minevex APK for this device ABI.");
        }

        currentLaunchIsMc26 = (jreHome != null && jreHome.contains("jre25"));
        String lib = resolveGraphicsLibrary(renderer, nativeLibDir);
        boolean libPresent = lib != null && (lib.startsWith("/")
                ? new File(lib).isFile()
                : new File(nativeLibDir == null ? "" : nativeLibDir, lib).isFile());
        if (!libPresent) {
            if (RENDERER_MOBILEGLUES.equals(renderer)) {
                throw new LaunchPrerequisiteException("MISSING_RENDERER_LIBRARY", "MobileGLUES library missing",
                        "MobileGLUES was requested but no MobileGLUES native library is bundled in this APK or installed plugin. "
                                + "Use an APK that ships it, or select opengles3_ltw (the bundled desktop GL 3 renderer).");
            }
            throw new LaunchPrerequisiteException("MISSING_RENDERER_LIBRARY", "Renderer library missing",
                    "Required renderer library " + lib + " for " + renderer + " is missing from " + nativeLibDir
                            + ". Reinstall the Minevex APK for this device ABI.");
        }
        trace("[Minevex PREREQ] OK runtime=" + jre.getAbsolutePath() + " renderer=" + renderer
                + " graphicsLib=" + lib);
    }

    public static String loadGraphicsLibrary() {
        String lib = resolveGraphicsLibrary(localRenderer, nativeLibDir);
        if (lib == null) {
            throw new LaunchPrerequisiteException("MISSING_RENDERER_LIBRARY", "MobileGLUES library missing",
                    "MobileGLUES was requested but no MobileGLUES native library is bundled in this APK. "
                            + "Use an APK that ships it, or select opengles3_ltw.");
        }
        // Preload libc++_shared.so before MobileGlues so C++ translation layers always resolve symbols cleanly.
        if (RENDERER_MOBILEGLUES.equals(localRenderer)) {
            try { System.loadLibrary("c++_shared"); } catch (Throwable ignored) {}
            if (nativeLibDir != null && new File(nativeLibDir, "libc++_shared.so").isFile()) {
                dlopenChecked(nativeLibDir + "/libc++_shared.so");
            }
            // If using an external MobileGlues plugin APK (e.g. com.fcl.plugin.mobileglues),
            // Android's linker namespace (clns-*) only searches our own nativeLibDir for DT_NEEDED
            // dependencies like libspirv-cross-c-shared.so or libglslang.so!
            // Preload all sibling .so files in the plugin's native dir (2 passes for transitive deps)
            // before opening libmobileglues.so so every DT_NEEDED symbol resolves cleanly.
            File libFile = lib.startsWith("/") ? new File(lib) : null;
            if (libFile != null && libFile.getParentFile() != null
                    && nativeLibDir != null && !libFile.getParentFile().getAbsolutePath().equals(nativeLibDir)) {
                File[] deps = libFile.getParentFile().listFiles();
                if (deps != null) {
                    for (int pass = 0; pass < 2; pass++) {
                        for (int i = 0; i < deps.length; i++) {
                            File d = deps[i];
                            if (d == null || !d.isFile()) continue;
                            String dn = d.getName();
                            if (!dn.endsWith(".so") || dn.equals(libFile.getName())) continue;
                            dlopen(d.getAbsolutePath());
                        }
                    }
                }
            }
        }
        boolean loaded = lib.startsWith("/")
                ? dlopenChecked(lib)
                : (dlopenChecked(nativeLibDir + "/" + lib) || dlopenChecked(lib));
        // Graceful fallback: if an external MobileGlues plugin APK still failed dlopen (missing deps or ABI mismatch),
        // automatically fall back to our self-contained bundled libmobileglues.so so the game launches cleanly!
        if (!loaded && RENDERER_MOBILEGLUES.equals(localRenderer) && nativeLibDir != null) {
            File bundledMg = new File(nativeLibDir, "libmobileglues.so");
            String bundledPath = bundledMg.getAbsolutePath();
            if (bundledMg.isFile() && !bundledPath.equals(lib)) {
                trace("[Minevex] External MobileGlues plugin failed dlopen; falling back cleanly to bundled " + bundledPath);
                if (dlopenChecked(bundledPath)) {
                    try {
                        Os.setenv("POJAVEXEC_EGL", bundledPath, true);
                        Os.setenv("LIBGL_EGL", bundledPath, true);
                        Os.setenv("LIBGL_NAME", bundledPath, true);
                        Os.setenv("DRIVER_PATH", nativeLibDir, true);
                    } catch (Throwable ignored) {}
                    return bundledPath;
                }
            }
        }
        if (!loaded) {
            // Never silently degrade a GL3 renderer to GL4ES: modern Minecraft then crashes
            // natively a few seconds after start because desktop GL 3.3 is unavailable.
            trace("[Minevex PREREQ] Could not load renderer library " + lib + " for " + localRenderer
                    + "; refusing to fall back to GL4ES for a GL3 renderer");
            throw new LaunchPrerequisiteException("MISSING_RENDERER_LIBRARY", "Renderer library failed to load",
                    "Could not load renderer library " + lib + " for " + localRenderer + " from " + nativeLibDir
                            + ". Reinstall the APK or switch to opengles3_ltw.");
        }
        return lib;
    }

    public static void initJavaRuntime(String jreHome) {
        stageEvent(appContext, STAGE_JVM_LIBRARY_LOAD, "started", "before libjvm dlopen");
        // OpenJDK 25 ARM64 libraries (libjli.so, libjvm.so, libjava.so, libnio.so, libnet.so)
        // link against libc++_shared.so; preload it into the app linker namespace first!
        try { System.loadLibrary("c++_shared"); } catch (Throwable ignored) {}
        if (nativeLibDir != null && new File(nativeLibDir, "libc++_shared.so").isFile()) {
            dlopenChecked(nativeLibDir + "/libc++_shared.so");
        }
        dlopenChecked(findInLdLibPath("libjli.so"));
        site.minevex.launcher.LauncherLog.append(null, "JVM", "[JVM] libjvm loading started");
        long libjvmStartNano = System.nanoTime();
        String libjvmPath = "libjvm.so";
        site.minevex.launcher.LauncherLog.append(null, "JVM", "[JVM] libjvm dlopen attempt=1 path=" + libjvmPath);
        boolean libjvmLoaded = dlopenChecked(libjvmPath);
        if (!libjvmLoaded) {
            // The bare-name attempt above already logged its own failure via dlopenChecked;
            // verify the resolved absolute path before retrying, but still attempt the fallback.
            libjvmPath = jvmLibraryPath + "/libjvm.so";
            File libjvmFile = new File(libjvmPath);
            boolean libjvmRegularFile = libjvmFile.isFile();
            site.minevex.launcher.LauncherLog.append(null, "JVM", "[JVM] libjvm absolute path=" + libjvmPath
                    + " exists=" + libjvmFile.exists() + " regularFile=" + libjvmRegularFile
                    + " sizeBytes=" + (libjvmRegularFile ? libjvmFile.length() : -1L));
            site.minevex.launcher.LauncherLog.append(null, "JVM", "[JVM] libjvm dlopen attempt=2 path=" + libjvmPath);
            libjvmLoaded = dlopenChecked(libjvmPath);
        }
        if (!libjvmLoaded) {
            stageEvent(appContext, STAGE_JVM_LIBRARY_LOAD, "failed",
                    "libjvm.so dlopen failed from " + jvmLibraryPath);
            throw new UnsatisfiedLinkError("Could not load libjvm.so from " + jvmLibraryPath);
        }
        site.minevex.launcher.LauncherLog.appendStage(null, "JVM", libjvmStartNano,
                "[JVM] libjvm loaded path=" + libjvmPath);
        // The native API here is dlopen-only; there is no Java-visible dlsym(), so required JNI
        // symbols cannot be resolved from Java. Log the limitation instead of asserting success.
        site.minevex.launcher.LauncherLog.append(null, "JVM",
                "[JVM] JNI symbol resolution not verified from Java: native API exposes dlopen() only (no dlsym()); "
                        + "symbol failures remain visible in linker/logcat tails");
        dlopenChecked(findInLdLibPath("libverify.so"));
        dlopenChecked(findInLdLibPath("libjava.so"));
        dlopenChecked(findInLdLibPath("libnet.so"));
        dlopenChecked(findInLdLibPath("libnio.so"));
        dlopenChecked(findInLdLibPath("libawt.so"));
        dlopenChecked(findInLdLibPath("libawt_headless.so"));
        dlopenChecked(findInLdLibPath("libfreetype.so"));
        dlopenChecked(findInLdLibPath("libfontmanager.so"));

        List<File> extra = new ArrayList<File>();
        collectSoFiles(new File(jreHome, resolveJreLibRel(jreHome)), extra);
        for (int i = 0; i < extra.size(); i++) {
            if (extra.get(i).getName().startsWith("libjsig")) continue;
            dlopenChecked(extra.get(i).getAbsolutePath());
        }
        dlopenChecked(nativeLibDir + "/libopenal.so");
        dlopenChecked(nativeLibDir + "/libfreetype.so");
        dlopenChecked(nativeLibDir + "/liblwjgl.so");
        stageEvent(appContext, STAGE_JVM_LIBRARY_LOAD, "ok", "libjvm.so loaded from " + libjvmPath);
    }

    public static int launchMinecraftJvm(
            Context ctx,
            String jreHome,
            File gameDir,
            File componentsDir,
            String renderer,
            int heapMb,
            String userJvmFlags,
            List<String> mcArgs,
            int winWidth,
            int winHeight
    ) throws Throwable {
        long launchStartNano = System.nanoTime();
        appContext = ctx != null ? ctx.getApplicationContext() : null;
        currentLaunchIsMc26 = (jreHome != null && jreHome.contains("jre25"));
        String appNativeDir = ctx.getApplicationInfo().nativeLibraryDir;
        redirectAndPrintJRELog();
        String jreVerLabel = (jreHome != null && jreHome.contains("jre25")) ? "25" : "21";
        trace("[Minevex] Stage 1/5: Configuring ARM64 OpenJDK " + jreVerLabel + " environment (renderer=" + renderer + ", heap=" + heapMb + "M)...");
        relocateLibPath(jreHome, appNativeDir);
        site.minevex.launcher.LauncherLog.append(ctx, "JVM", "[JVM] Runtime path resolved jreHome=" + jreHome
                + " jvmLibraryPath=" + jvmLibraryPath + " after relocateLibPath");
        verifyLaunchPrerequisites(ctx, jreHome, renderer, appNativeDir);
        stageEvent(ctx, STAGE_JVM_ENVIRONMENT_SETUP, "started", "before setJavaEnvironment");
        setJavaEnvironment(ctx, jreHome, gameDir.getAbsolutePath(), renderer, winWidth, winHeight);
        site.minevex.launcher.LauncherLog.append(ctx, "JVM", "[JVM] Java environment obtained after setJavaEnvironment");
        ensureRuntimeIntegrity(jreHome);
        stageEvent(ctx, STAGE_JVM_ENVIRONMENT_SETUP, "ok", "Java environment and runtime integrity verified");

        trace("[Minevex] Stage 2/5: Initializing OpenGL graphics bridge (" + localRenderer + ")...");
        String graphicsLib = loadGraphicsLibrary();
        trace("[Minevex] Loaded graphics library: " + graphicsLib);
        File resolv = new File(componentsDir, "resolv.conf");
        refreshAndroidResolvConf(ctx, resolv);

        // Match upstream PojavLauncher / ZalithLauncher JVM args for Minecraft (NO Caciocavallo17 for Minecraft!)
        List<String> argv = new ArrayList<String>();
        argv.add("java");
        argv.add("-Xms" + Math.min(512, Math.max(256, heapMb / 2)) + "M");
        argv.add("-Xmx" + Math.max(512, heapMb) + "M");
        // Larger thread stack (4M) + generous Netty/Direct memory + Java 21/25 module opens
        // prevent crashes on server/world join with heavy mods & client packs (Meteor, Baritone, large packet codecs).
        argv.add("-Xss4M");
        argv.add("-XX:MaxDirectMemorySize=" + Math.max(384, Math.min(768, heapMb / 2)) + "M");
        argv.add("-XX:+IgnoreUnrecognizedVMOptions");
        argv.add("--add-opens=java.base/java.lang=ALL-UNNAMED");
        argv.add("--add-opens=java.base/java.util=ALL-UNNAMED");
        argv.add("--add-opens=java.base/java.nio=ALL-UNNAMED");
        argv.add("--add-opens=java.base/java.lang.reflect=ALL-UNNAMED");
        argv.add("--add-opens=java.base/sun.misc=ALL-UNNAMED");
        argv.add("-Dio.netty.maxDirectMemory=0");
        argv.add("-Dio.netty.allocator.maxOrder=9");
        // Hardware-adaptive active CPU count: avoid thread contention on 2-4GB/4-core devices,
        // while scaling up to 6 cores on 6GB+ octa-core SoCs for Sodium chunk builders + JIT + GC.
        int cpuCount = Math.max(2, Runtime.getRuntime().availableProcessors());
        long totalRamMb = readTotalRamMb(ctx);
        int activeProcs;
        if (totalRamMb <= 3500L || cpuCount <= 4) {
            activeProcs = Math.min(3, Math.max(2, cpuCount));
        } else if (totalRamMb >= 6000L && cpuCount >= 6) {
            activeProcs = Math.min(6, cpuCount);
        } else {
            activeProcs = Math.min(4, cpuCount);
        }
        argv.add("-XX:ActiveProcessorCount=" + activeProcs);
        argv.add("-XX:+PerfDisableSharedMem");
        argv.add("-XX:ReservedCodeCacheSize=128M");
        if (jreHome != null && jreHome.contains("jre25")) {
            argv.add("-XX:+UseCompactObjectHeaders");
        }
        argv.add("-Djava.home=" + jreHome);
        File nativeTmp = new File(ctx.getCacheDir(), "native-tmp");
        File lwjglTmp = new File(nativeTmp, "lwjgl");
        File jnaTmp = new File(nativeTmp, "jna");
        File nettyTmp = new File(nativeTmp, "netty");
        lwjglTmp.mkdirs();
        jnaTmp.mkdirs();
        nettyTmp.mkdirs();
        boolean isJre25 = jreHome != null && jreHome.contains("jre25");

        argv.add("-Djava.io.tmpdir=" + ctx.getCacheDir().getAbsolutePath());
        if (isJre25) {
            // MC 26.3 ships JNA 5.17 (native 7.0.4); avoid forcing older bundled 6.1.6 libjnidispatch.so
            argv.add("-Djna.nosys=true");
            argv.add("-Djna.noclasspath=false");
            argv.add("-Djna.tmpdir=" + jnaTmp.getAbsolutePath());
        } else {
            argv.add("-Djna.boot.library.path=" + appNativeDir);
            argv.add("-Djna.nosys=false");
            argv.add("-Djna.noclasspath=false");
            argv.add("-Djna.tmpdir=" + ctx.getCacheDir().getAbsolutePath());
        }
        argv.add("-Dorg.lwjgl.system.SharedLibraryExtractPath=" + lwjglTmp.getAbsolutePath());
        argv.add("-Dio.netty.native.workdir=" + nettyTmp.getAbsolutePath());
        argv.add("-Doshi.os.linux.allowudev=false");
        argv.add("-Duser.home=" + gameDir.getAbsolutePath());
        argv.add("-Duser.language=" + System.getProperty("user.language", "en"));
        argv.add("-Dos.name=Linux");
        argv.add("-Dos.version=Android-" + Build.VERSION.RELEASE);
        argv.add("-Duser.timezone=" + TimeZone.getDefault().getID());
        argv.add("-Dorg.lwjgl.librarypath=" + appNativeDir);
        argv.add("-Dorg.lwjgl.system.allocator=system");
        argv.add("-Dorg.lwjgl.system.stackSize=512");
        argv.add("-Dorg.lwjgl.util.NoChecks=true");
        argv.add("-Dorg.lwjgl.opengl.libname=" + graphicsLib);
        argv.add("-Dorg.lwjgl.openal.libname=" + appNativeDir + "/libopenal.so");
        argv.add("-Dorg.lwjgl.freetype.libname=" + appNativeDir + "/libfreetype.so");
        argv.add("-Dorg.lwjgl.vulkan.libname=libvulkan.so");
        if (isJre25) {
            File nat263 = new File(ctx.getFilesDir(), "runtimes/natives263");
            File shSo = new File(nat263, "libshaderc.so");
            File spSo = new File(nat263, "libspirv-cross.so");
            if (nat263.isDirectory()) {
                LD_LIBRARY_PATH = nat263.getAbsolutePath() + ":" + LD_LIBRARY_PATH;
                setLdLibraryPath(jvmLibraryPath + ":" + LD_LIBRARY_PATH);
            }
            File cppSo = new File(appNativeDir, "libc++_shared.so");
            if (cppSo.isFile()) {
                dlopenChecked(cppSo.getAbsolutePath());
            }
            if (shSo.exists() && shSo.length() > 1_000_000L) {
                dlopenChecked(shSo.getAbsolutePath());
                argv.add("-Dorg.lwjgl.shaderc.libname=" + shSo.getAbsolutePath());
            }
            if (spSo.exists() && spSo.length() > 100_000L) {
                dlopenChecked(spSo.getAbsolutePath());
                argv.add("-Dorg.lwjgl.spvc.libname=" + spSo.getAbsolutePath());
            }
        }
        argv.add("-Dglfwstub.windowWidth=" + Math.max(320, winWidth));
        argv.add("-Dglfwstub.windowHeight=" + Math.max(240, winHeight));
        argv.add("-Dglfwstub.initEgl=false");
        argv.add("-Dext.net.resolvPath=" + resolv.getAbsolutePath());
        // Fast IPv4-first networking & bounded DNS timeouts so Multiplayer "Pinging..." never stalls on Android IPv6/SRV lookups
        argv.add("-Djava.net.preferIPv4Stack=true");
        argv.add("-Djava.net.preferIPv6Addresses=false");
        argv.add("-Dsun.net.inetaddr.ttl=60");
        argv.add("-Dsun.net.inetaddr.negative.ttl=5");
        argv.add("-Dio.netty.resolver.dns.queryTimeoutMillis=5000");
        argv.add("-Dlog4j2.formatMsgNoLookups=true");
        argv.add("-Dnet.minecraft.clientmodname=MinevexClient");
        argv.add("-Dfml.earlyprogresswindow=false");
        argv.add("-Dloader.disable_forked_guis=true");
        argv.add("-Djdk.lang.Process.launchMechanism=FORK");
        argv.add("-Dsodium.checks.issue2561=false");
        // OSHI Android compatibility: prevent desktop libudev/Linux probes from failing on Android 15 SELinux
        argv.add("-Doshi.os.linux.procfs.path=/proc");
        argv.add("-Doshi.util.memoizer.defaultexpiration=300");
        argv.add("-Djava.library.path=" + appNativeDir + ":" + jvmLibraryPath + ":" + LD_LIBRARY_PATH);

        // Log accurate Android hardware diagnostics (CPU & Memory) using supported Android APIs
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            long totalMb = -1L;
            long availMb = -1L;
            if (am != null) {
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                totalMb = mi.totalMem / (1024L * 1024L);
                availMb = mi.availMem / (1024L * 1024L);
            }
            String hw = Build.HARDWARE != null ? Build.HARDWARE : "unknown";
            String abi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) ? Build.SUPPORTED_ABIS[0] : "unknown";
            site.minevex.launcher.LauncherLog.appendGame(ctx, "HW",
                    "Android hardware diag: cores=" + cpuCount + " hw=" + hw + " abi=" + abi
                            + " totalRamMB=" + totalMb + " availRamMB=" + availMb);
        } catch (Throwable ignored) {}

        // AWT/Cacio is not used by opengles3_ltw. Keeping CTCToolkit or the Cacio system
        // class loader on the boot classpath can initialize CTCScreen during VM startup,
        // which loads the broken libpojavexec_awt.so and aborts inside JLI_Launch.
        argv.add("-Djava.awt.headless=true");
        site.minevex.launcher.LauncherLog.append(ctx, "JVM",
                "[JVM] AWT disabled for LTW renderer (headless=true; no Cacio toolkit or bootclasspath)");
        argv.add("--add-exports=java.desktop/java.awt=ALL-UNNAMED");
        argv.add("--add-exports=java.desktop/java.awt.peer=ALL-UNNAMED");
        argv.add("--add-exports=java.desktop/sun.awt.image=ALL-UNNAMED");
        argv.add("--add-exports=java.desktop/sun.java2d=ALL-UNNAMED");
        argv.add("--add-exports=java.desktop/java.awt.dnd.peer=ALL-UNNAMED");
        argv.add("--add-exports=java.desktop/sun.awt=ALL-UNNAMED");
        argv.add("--add-exports=java.desktop/sun.awt.event=ALL-UNNAMED");
        argv.add("--add-exports=java.desktop/sun.awt.datatransfer=ALL-UNNAMED");
        argv.add("--add-exports=java.desktop/sun.font=ALL-UNNAMED");
        argv.add("--add-exports=java.base/sun.security.action=ALL-UNNAMED");
        argv.add("--add-opens=java.base/java.util=ALL-UNNAMED");
        argv.add("--add-opens=java.desktop/java.awt=ALL-UNNAMED");
        argv.add("--add-opens=java.desktop/sun.font=ALL-UNNAMED");
        argv.add("--add-opens=java.desktop/sun.java2d=ALL-UNNAMED");
        argv.add("--add-opens=java.base/java.lang.reflect=ALL-UNNAMED");
        argv.add("--add-opens=java.base/java.net=ALL-UNNAMED");
        if (jreHome != null && jreHome.contains("jre25")) {
            argv.add("--enable-native-access=ALL-UNNAMED");
            argv.add("--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED");
        }

        // No Cacio bootclasspath: LTW rendering does not need AWT and the Cacio classes
        // can pull in the broken native AWT bridge during VM initialization.

        if (userJvmFlags != null && userJvmFlags.trim().length() > 0) {
            String[] toks = userJvmFlags.trim().split("\\s+");
            for (int i = 0; i < toks.length; i++) {
                String t = toks[i];
                if (t.length() == 0) continue;
                String low = t.toLowerCase();
                if (t.startsWith("-Xms") || t.startsWith("-Xmx") || t.startsWith("-Dorg.lwjgl.")
                        || t.startsWith("-XX:ActiveProcessorCount") || t.startsWith("-Djava.system.class.loader")
                        || low.startsWith("-javaagent") || low.startsWith("-agentlib") || low.startsWith("-agentpath")
                        || low.equals("-xint") || low.equals("-xcomp")
                        || low.contains("uselargepages") || low.contains("transparent")
                        || low.contains("usezgc") || low.contains("zgenerational")
                        || low.contains("useshenandoahgc") || low.contains("useepsilon")) {
                    continue;
                }
                argv.add(t);
            }
        }

        argv.addAll(mcArgs);

        // Mojang version JSON can set -Djava.library.path=${natives_directory}, which would
        // otherwise narrow this property to just nativeLibraryDir. Re-apply the broad
        // superset (app natives + JRE libs + system libs) as the single normalized value.
        setNormalizedPropertyArg(argv, "java.library.path",
                appNativeDir + ":" + jvmLibraryPath + ":" + LD_LIBRARY_PATH);

        // Final argv snapshot with secrets removed. The debug console never has access to
        // this list once the in-process JVM dies, so persist it before native launch.
        StringBuilder safeArgs = new StringBuilder();
        for (int i = 0; i < argv.size(); i++) {
            String a = argv.get(i);
            if (a == null) continue;
            if (a.startsWith("--accessToken") || a.startsWith("--uuid")) {
                safeArgs.append(a.startsWith("--accessToken") ? " --accessToken <redacted>" : " --uuid <redacted>");
                // Only the "--key value" form consumes the next argument; "--key=value" does not.
                if (a.indexOf('=') < 0) i++;
                continue;
            }
            String low = a.toLowerCase(java.util.Locale.US);
            if (low.indexOf("token") >= 0 || low.indexOf("password") >= 0 || low.indexOf("uuid") >= 0
                    || low.indexOf("secret") >= 0 || low.indexOf("credential") >= 0
                    || low.indexOf("lightning") >= 0) a = "<redacted>";
            safeArgs.append(' ').append(a);
        }
        site.minevex.launcher.LauncherLog.appendGame(ctx, "ARGV", "final argv=" + safeArgs.toString());
        site.minevex.launcher.LauncherLog.appendGame(ctx, "ENV",
                "renderer=" + localRenderer + " graphicsLib=" + graphicsLib
                        + " POJAV_RENDERER=" + localRenderer
                        + " LIBGL_ES=" + (usesGl3(localRenderer) ? 3 : 2)
                        + " POJAVEXEC_EGL=" + (RENDERER_LTW.equals(localRenderer) ? LIB_LTW
                                : (RENDERER_MOBILEGLUES.equals(localRenderer) ? graphicsLib : "(none)"))
                        + " MESA_LOADER_DRIVER_OVERRIDE=" + ("vulkan_zink".equals(localRenderer) ? "zink" : "(none)")
                        + " LD_LIBRARY_PATH=" + LD_LIBRARY_PATH);
        site.minevex.launcher.LauncherLog.appendGame(ctx, "ENV",
                "nativeDir=" + appNativeDir + " jvmLibraryPath=" + jvmLibraryPath
                        + " heap=" + heapMb + " mem=" + site.minevex.launcher.LauncherLog.memoryInfo(ctx));

        trace("[Minevex] Stage 3/5: Loading OpenJDK " + jreVerLabel + " native runtime libraries...");
        initJavaRuntime(jreHome);

        trace("[Minevex] Stage 4/5: Switching to gameDir (exit hooks skipped)...");
        // Always register the Android Context with libpojavexec.so so nominal_exit()
        // never dereferences a NULL context (SIGSEGV at libpojavexec.so nominal_exit+0x20).
        if (ctx != null) {
            try {
                setupExitMethod(ctx.getApplicationContext());
            } catch (Throwable ignored) {}
        }
        if (exitHookLoaded) {
            try {
                initializeHooks();
            } catch (Throwable ignored) {}
        }
        chdir(gameDir.getAbsolutePath());

        trace("[Minevex] Stage 5/5: Starting Minecraft JVM (" + argv.size() + " args, " + graphicsLib + ")...");
        CallbackBridge.sendUpdateWindowSize(winWidth, winHeight);
        site.minevex.launcher.LauncherLog.append(ctx, "GAME", "JVM creation started");
        try {
            site.minevex.launcher.GameActivity.onJvmLaunchStarted();
        } catch (Throwable ignored) {}
        // Java-only observations: argument count, a redacted/bounded summary (never the full
        // classpath or credentials), and elapsed time on both sides of the native call. No
        // success is asserted here; only the int actually returned by launchJVM is reported.
        int argvCount = argv.size();
        String safeSummary = safeArgvSummary(argv);
        long jniBeforeMs = Math.max(0L, (System.nanoTime() - launchStartNano) / 1000000L);
        site.minevex.launcher.LauncherLog.append(ctx, "JVM",
                "[JVM] JLI_Launch invocation args=" + argvCount
                        + " elapsedMsBefore=" + jniBeforeMs
                        + " safeSummary=" + safeSummary);
        // Persisted synchronously before the native call: if the process dies inside JLI_Launch,
        // this started event is the last stage the launcher-side detector can observe. No
        // success event is emitted here, so a native death cannot be read as a completed launch.
        // The stageEvent writer adds pid and thread; safeSummary never contains the full
        // classpath, tokens, UUIDs, passwords or other credentials.
        stageEvent(ctx, STAGE_JLI_LAUNCH, "started", "before JLI_Launch args=" + argvCount);
        stageEvent(ctx, STAGE_JLI_INVOCATION_STARTED, "started",
                "before JLI_Launch args=" + argvCount
                        + " elapsedMs=" + jniBeforeMs
                        + " safeSummary=" + safeSummary);
        int code;
        try {
            code = VMLauncher.launchJVM(argv.toArray(new String[0]));
        } catch (Throwable t) {
            // Only a Java exception actually observed around the call can justify a failed
            // invocation event. Report the exact Java class/message and no argv value, then
            // rethrow so Java semantics are unchanged.
            long jniFailedMs = Math.max(0L, (System.nanoTime() - launchStartNano) / 1000000L);
            stageEvent(ctx, STAGE_JLI_INVOCATION_FAILED, "failed",
                    "JLI_Launch threw " + t.getClass().getName()
                            + ": " + String.valueOf(t.getMessage())
                            + " elapsedMs=" + jniFailedMs);
            throw t;
        }
        long jniAfterMs = Math.max(0L, (System.nanoTime() - launchStartNano) / 1000000L);
        // Emitted only after the native call really returned. The exact code is included so a
        // non-zero result is never reported as a success.
        stageEvent(ctx, STAGE_JLI_INVOCATION_RETURNED, "ok",
                "JLI_Launch returned code=" + code + " elapsedMs=" + jniAfterMs);
        stageEvent(ctx, STAGE_JLI_LAUNCH, code == 0 ? "ok" : "failed",
                code == 0 ? "JLI_Launch returned 0" : "JLI_Launch returned code=" + code);
        String resultMeaning;
        if (code == 0) {
            resultMeaning = "result=ok native launcher returned normally";
        } else if (code == -1) {
            resultMeaning = "result=native_launcher_error libjli.so or JLI_Launch could not be resolved";
        } else {
            resultMeaning = "result=exited code=" + code;
        }
        site.minevex.launcher.LauncherLog.append(ctx, "JVM",
                "[JVM] JLI_Launch observed code=" + code + " " + resultMeaning
                        + " elapsedMsAfter=" + jniAfterMs);
        if (code != 0) {
            // Persist the last completed boot stage before the process can die, so the
            // launcher debug report still sees how far native launch got.
            File traceFile = activeTraceFile != null ? activeTraceFile
                    : (appContext != null ? new File(appContext.getFilesDir(), "last_launch_trace.log") : null);
            List<String> lines = readTailLines(traceFile, 40);
            if (!lines.isEmpty()) {
                StringBuilder tail = new StringBuilder();
                for (int i = 0; i < lines.size(); i++) tail.append(lines.get(i)).append('\n');
                site.minevex.launcher.LauncherLog.append(ctx, "JVM",
                        "[JVM] last_launch_trace.log tail after JLI_Launch code=" + code + ":\n" + tail);
            }
        }
        try {
            site.minevex.launcher.GameActivity.onJvmLaunchCompleted(code);
        } catch (Throwable ignored) {}
        return code;
    }

    private static final class LogcatBridgeRunnable implements Runnable {
        @Override
        public void run() {
            try {
                // Do not clear the global logcat buffer here: GameLogCapture and LogcatCapture
                // are already reading it, and clearing can erase pre-JLI evidence.
                Process logcat = new ProcessBuilder(
                        "logcat", "-v", "brief", "-s",
                        "jrelog", "LIBGL", "NativeInput", "AndroidRuntime", "DEBUG",
                        "linker", "libc", "debuggerd", "tombstoned", "dalvikvm", "pojavexec",
                        "ActivityManager", "MinevexGame"
                ).redirectErrorStream(true).start();
                BufferedReader reader = new BufferedReader(new InputStreamReader(logcat.getInputStream(), "UTF-8"));
                String line;
                while ((line = reader.readLine()) != null) {
                    Logger.appendToLog(line);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Logcat bridge unavailable: " + t.getMessage());
            }
        }
    }

    private static long readTotalRamMb(Context ctx) {
        if (ctx == null) return 4096L;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                if (mi.totalMem > 0) return Math.max(1024L, mi.totalMem / (1024L * 1024L));
            }
        } catch (Throwable ignored) {}
        return 4096L;
    }

    public static native int chdir(String path);
    public static native boolean dlopen(String libPath);
    public static native void setLdLibraryPath(String ldLibraryPath);
    public static native void setupBridgeWindow(Object surface);
    public static native void releaseBridgeWindow();
    public static native void initializeHooks();
    public static native void setupExitMethod(Context context);
    public static native int[] renderAWTScreenFrame();
}
