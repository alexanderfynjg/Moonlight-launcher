package com.bytedance.android.bytehook;

/**
 * Required JNI host class for libbytehook.so (loaded by libexithook.so).
 * Method names and signatures match libbytehook.so RegisterNatives exactly.
 */
public final class ByteHook {
    public static final int MODE_AUTOMATIC = 0;
    public static final int MODE_MANUAL = 1;

    private static volatile boolean initialized = false;

    private ByteHook() {}

    public static synchronized int init() {
        if (initialized) return 0;
        try {
            System.loadLibrary("bytehook");
            int res = nativeInit(MODE_AUTOMATIC, false);
            initialized = true;
            return res;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static native String nativeGetVersion();
    private static native int nativeInit(int mode, boolean debug);
    private static native int nativeAddIgnore(String callerPathName);
    private static native int nativeGetMode();
    private static native boolean nativeGetDebug();
    private static native void nativeSetDebug(boolean debug);
    private static native boolean nativeGetRecordable();
    private static native void nativeSetRecordable(boolean recordable);
    private static native String nativeGetRecords(int itemFlags);
    private static native String nativeGetArch();
}
