package site.minevex.launcher;

import android.content.Context;
import java.io.File;

/**
 * JNI bridge to libminevex_fastdl.so (ARM64 native Rust downloader & decompressor).
 * Handles parallel multi-stream Java 25 / Java 21 runtime downloads, SHA-256 verification,
 * zip extraction, and native multi-part gzip decompression with zero JVM GC stalls.
 */
public final class RustFastEngine {

    public interface ProgressSink {
        void onProgress(int pct, String stage);
    }

    private static volatile boolean loaded = false;
    private static volatile String loadError = null;

    static {
        try {
            System.loadLibrary("minevex_fastdl");
            String ping = nativePing();
            loaded = (ping != null && ping.startsWith("minevex-rust-fastdl"));
        } catch (Throwable t) {
            loaded = false;
            loadError = t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    private RustFastEngine() {}

    public static boolean isAvailable() {
        return loaded;
    }

    public static String getLoadError() {
        return loadError;
    }

    /**
     * Native Rust integrity check: verifies APK v2/v3 signing certificate directly from base.apk
     * (bypassing Java PackageManager hooks), verifies Linux process identity, and checks for
     * active hook injection into this process. Returns null if authentic, or an error string if tampered.
     */
    public static String verifyAppIntegrity(Context ctx) {
        if (!loaded) {
            return "Native security library missing or tampered (" + loadError + ")";
        }
        try {
            String apkPath = (ctx != null && ctx.getApplicationInfo() != null)
                    ? ctx.getApplicationInfo().sourceDir
                    : "";
            if (apkPath == null) apkPath = "";
            String res = nativeVerifyIntegrity(apkPath);
            if ("OK".equals(res)) return null;
            return (res != null && res.startsWith("ERR:")) ? res.substring(4) : String.valueOf(res);
        } catch (Throwable t) {
            return "Integrity check error: " + t.getMessage();
        }
    }

    public static void installJre(
            String manifestUrl,
            File jreDir,
            File cacheDir,
            int major,
            final ProgressSink sink
    ) throws Exception {
        if (!loaded) {
            throw new IllegalStateException("RustFastEngine native library unavailable: " + loadError);
        }
        String res = nativeInstallJre(
                manifestUrl,
                jreDir.getAbsolutePath(),
                cacheDir.getAbsolutePath(),
                major,
                sink
        );
        if (res == null || !"OK".equals(res)) {
            String detail = (res != null && res.startsWith("ERR:")) ? res.substring(4) : String.valueOf(res);
            throw new Exception("Rust JRE " + major + " install failed: " + detail);
        }
    }

    public static long extractZip(File zipFile, File destDir) throws Exception {
        if (!loaded) {
            throw new IllegalStateException("RustFastEngine native library unavailable: " + loadError);
        }
        String res = nativeExtractZip(zipFile.getAbsolutePath(), destDir.getAbsolutePath());
        if (res != null && res.startsWith("OK:")) {
            try { return Long.parseLong(res.substring(3)); } catch (Throwable ignored) { return 0L; }
        }
        String detail = (res != null && res.startsWith("ERR:")) ? res.substring(4) : String.valueOf(res);
        throw new Exception("Rust zip extract failed: " + detail);
    }

    private static native String nativePing();
    private static native String nativeVerifyIntegrity(String apkPath);
    private static native String nativeInstallJre(
            String manifestUrl,
            String jreDir,
            String cacheDir,
            int major,
            ProgressSink callback
    );
    private static native String nativeExtractZip(String zipPath, String destDir);
}
