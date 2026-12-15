package site.minevex.launcher;

import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Build;

import java.io.File;
import java.util.Locale;

/**
 * GPU identity probe shared by the Mali gates (ModPreflight Vulkan auto-disable,
 * JREUtils Zink fallback). The previous detection stat'ed
 * /vendor/lib64/egl/libEGL_mali.so from the app process, which returns false on
 * devices where SELinux denies the stat even though the driver is Mali — so
 * VulkanMod stayed enabled on Mali-G57-class devices and crashed at startup
 * with "Failed to find a suitable GPU" (no VK_KHR_dynamic_rendering).
 *
 * Primary signal: the real GL_RENDERER string from a throwaway EGL pbuffer
 * context (same approach Pojav-family launchers use). Fallbacks, in order:
 * the vendor EGL file probe, then the MediaTek board name (MTxxxx boards are
 * Mali/PowerVR parts that do not expose VK_KHR_dynamic_rendering) when the GL
 * probe yielded nothing. Result is cached per process; probing is thread-safe
 * and must be called off the main thread (EGL context creation).
 */
public final class GpuProbe {
    private static volatile boolean probed = false;
    private static volatile String renderer = "";
    private static volatile boolean unsupportedVulkanGpu = false;

    private GpuProbe() {}

    public static String rendererString() {
        probe();
        return renderer;
    }

    /** True for Mali/PowerVR GPUs whose Vulkan driver lacks VK_KHR_dynamic_rendering. */
    public static boolean isMaliGpu() {
        probe();
        return unsupportedVulkanGpu;
    }

    private static void probe() {
        if (probed) return;
        synchronized (GpuProbe.class) {
            if (probed) return;
            String r = "";
            try {
                r = probeRendererViaEgl();
            } catch (Throwable ignored) {}
            renderer = r == null ? "" : r;
            String low = renderer.toLowerCase(Locale.US);
            boolean byName = low.contains("mali") || low.contains("powervr");
            boolean byFile = new File("/vendor/lib64/egl/libEGL_mali.so").exists()
                    || new File("/vendor/lib/egl/libEGL_mali.so").exists()
                    || new File("/system/lib64/egl/libEGL_mali.so").exists();
            boolean byBoard = false;
            if (!byName && renderer.isEmpty()) {
                String board = ((Build.BOARD != null ? Build.BOARD : "") + " "
                        + (Build.HARDWARE != null ? Build.HARDWARE : "")).toLowerCase(Locale.US).trim();
                byBoard = board.startsWith("mt") || board.contains("mediatek");
            }
            unsupportedVulkanGpu = byName || byFile || byBoard;
            probed = true;
        }
    }

    private static String probeRendererViaEgl() {
        EGLDisplay dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (dpy == EGL14.EGL_NO_DISPLAY) return "";
        int[] ver = new int[2];
        if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) return "";
        EGLContext ctx = EGL14.EGL_NO_CONTEXT;
        EGLSurface surf = EGL14.EGL_NO_SURFACE;
        String result = "";
        try {
            int[] cfgAttribs = {
                    EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] num = new int[1];
            if (!EGL14.eglChooseConfig(dpy, cfgAttribs, 0, configs, 0, 1, num, 0) || num[0] <= 0) return "";
            EGLConfig cfg = configs[0];
            int[] ctxAttribs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
            ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0);
            if (ctx == EGL14.EGL_NO_CONTEXT) return "";
            int[] surfAttribs = {EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE};
            surf = EGL14.eglCreatePbufferSurface(dpy, cfg, surfAttribs, 0);
            if (surf == EGL14.EGL_NO_SURFACE) return "";
            if (EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) {
                String s = GLES20.glGetString(GLES20.GL_RENDERER);
                if (s != null) result = s;
            }
        } finally {
            try { EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); } catch (Throwable ignored) {}
            if (surf != EGL14.EGL_NO_SURFACE) { try { EGL14.eglDestroySurface(dpy, surf); } catch (Throwable ignored) {} }
            if (ctx != EGL14.EGL_NO_CONTEXT) { try { EGL14.eglDestroyContext(dpy, ctx); } catch (Throwable ignored) {} }
            try { EGL14.eglTerminate(dpy); } catch (Throwable ignored) {}
        }
        return result;
    }
}
