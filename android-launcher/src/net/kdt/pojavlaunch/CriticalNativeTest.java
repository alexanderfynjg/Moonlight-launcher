package net.kdt.pojavlaunch;

/**
 * JNI probe used by libpojavexec.so during JNI_OnLoad.
 * The native lib RegisterNatives("testCriticalNative", "(II)V") and then calls the
 * plain Java static method invokeTest(). Without the @CriticalNative annotation the
 * probe safely reports "not available" and the normal (non-critical) JNI input path is used.
 */
public final class CriticalNativeTest {
    private CriticalNativeTest() {}

    public static native void testCriticalNative(int arg0, int arg1);

    public static void invokeTest() {
        testCriticalNative(0, 0);
    }
}
