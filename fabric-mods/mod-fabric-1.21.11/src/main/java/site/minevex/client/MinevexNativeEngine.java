package site.minevex.client;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * Loads the bundled Rust native performance library (minevex_native.dll) on Windows x64.
 * Provides 1ms Windows OS timer resolution (timeBeginPeriod), safe Above-Normal process priority,
 * and power-throttling prevention for tighter frame-time pacing and reduced micro-stutter.
 * Safely no-ops on non-Windows platforms (Android/Linux/macOS).
 */
public final class MinevexNativeEngine {
    private static volatile boolean loaded = false;
    private static volatile boolean attempted = false;

    private MinevexNativeEngine() {}

    private static native boolean nativeBoostProcess();
    private static native boolean nativeRestoreProcess();
    private static native boolean nativeIsActive();

    public static synchronized void initAndApply(boolean enabled) {
        if (!attempted) {
            attempted = true;
            tryLoad();
        }
        if (!loaded) return;
        try {
            if (enabled) nativeBoostProcess();
            else nativeRestoreProcess();
        } catch (Throwable ignored) {}
    }

    public static boolean isLoaded() {
        return loaded;
    }

    public static boolean isBoostActive() {
        if (!loaded) return false;
        try {
            return nativeIsActive();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void tryLoad() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if (!os.contains("win") || !(arch.contains("64") || arch.contains("amd64") || arch.contains("x86_64"))) {
            return;
        }
        try (InputStream in = MinevexNativeEngine.class.getResourceAsStream("/natives/minevex_native.dll")) {
            if (in == null) return;
            Path tempDir = Path.of(System.getProperty("java.io.tmpdir"), "minevex-native");
            Files.createDirectories(tempDir);
            Path dll = tempDir.resolve("minevex_native_1_0_0.dll");
            if (!Files.exists(dll)) {
                Files.copy(in, dll, StandardCopyOption.REPLACE_EXISTING);
            }
            System.load(dll.toAbsolutePath().toString());
            loaded = true;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    nativeRestoreProcess();
                } catch (Throwable ignored) {}
            }, "MinevexNativeRestore"));
        } catch (Throwable ignored) {
            loaded = false;
        }
    }
}
