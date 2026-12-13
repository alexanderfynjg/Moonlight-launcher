package org.lwjgl.glfw;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import net.kdt.pojavlaunch.LwjglGlfwKeycode;

import java.util.ArrayList;

public final class CallbackBridge {
    public interface GrabListener {
        void onGrabState(boolean isGrabbing);
    }

    public static final int CLIPBOARD_COPY = 2000;
    public static final int CLIPBOARD_PASTE = 2001;
    public static final int CLIPBOARD_OPEN = 2002;

    public static volatile int windowWidth = 1280;
    public static volatile int windowHeight = 720;
    public static volatile int physicalWidth = 1280;
    public static volatile int physicalHeight = 720;
    public static float mouseX = 640f;
    public static float mouseY = 360f;

    public static volatile boolean holdingAlt = false;
    public static volatile boolean holdingCapslock = false;
    public static volatile boolean holdingCtrl = false;
    public static volatile boolean holdingNumlock = false;
    public static volatile boolean holdingShift = false;

    private static volatile boolean isGrabbing = false;

    /** Disable-gesture mode: blocks all synthetic touch/key input from reaching Minecraft. */
    private static volatile boolean inputBlocked = false;

    /**
     * Blocks raw screen gestures from becoming game actions. UI control buttons call the
     * allowUi variants so they keep working while Touch Screen Support is OFF.
     */
    public static void setInputBlocked(boolean blocked) { inputBlocked = blocked; }
    public static boolean isInputBlocked() { return inputBlocked; }

    /** For on-screen control buttons: send a key even in disable-gesture mode. */
    public static void sendUiKeyPress(int keyCode, boolean status) {
        if (!nativeLoaded) return;
        setModifiers(keyCode, status);
        nativeSendKey(keyCode, 0, status ? 1 : 0, getCurrentMods());
    }

    /** For on-screen control buttons & shortcuts: send a key tap even when raw touch is off. */
    public static void sendUiKeyTap(int keyCode) {
        sendUiKeyPress(keyCode, true);
        sendUiKeyPress(keyCode, false);
    }

    /** For on-screen attack/use buttons & hardware mouse: send a mouse click even when raw touch is off. */
    public static void sendUiMouseButton(int button, boolean status) {
        if (!nativeLoaded) return;
        nativeSendMouseButton(button, status ? 1 : 0, getCurrentMods());
    }

    /** For UI/hardware cursor movement independent of raw touch gestures. */
    public static void sendUiCursorPos(float x, float y) {
        if (!nativeLoaded) return;
        mouseX = x;
        mouseY = y;
        nativeSendCursorPos(mouseX, mouseY);
    }

    /** For hardware mouse wheel independent of raw touch gestures. */
    public static void sendUiScroll(double xoffset, double yoffset) {
        if (!nativeLoaded) return;
        nativeSendScroll(xoffset, yoffset);
    }
    private static volatile boolean nativeLoaded = false;
    private static volatile String loadError = null;
    private static final ArrayList<GrabListener> grabListeners = new ArrayList<GrabListener>();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static Context appContext;

    static {
        try {
            System.loadLibrary("pojavexec");
            nativeLoaded = true;
        } catch (Throwable t) {
            loadError = t.getClass().getName() + ": " + (t.getMessage() != null ? t.getMessage() : "unknown native error");
            Log.e("CallbackBridge", "Failed to load libpojavexec.so", t);
        }
    }

    private CallbackBridge() {}

    public static boolean isNativeLoaded() {
        return nativeLoaded;
    }

    public static String getLoadError() {
        return loadError != null ? loadError : "Unknown library load error";
    }

    public static void setAppContext(Context ctx) {
        if (ctx != null) {
            appContext = ctx.getApplicationContext();
        }
    }

    public static void sendCursorPos(float x, float y) {
        mouseX = x;
        mouseY = y;
        if (nativeLoaded) nativeSendCursorPos(mouseX, mouseY);
    }

    public static void sendKeycode(int keycode, char keychar, int scancode, int modifiers, boolean isDown) {
        if (!nativeLoaded) return;
        if (keycode != 0) nativeSendKey(keycode, scancode, isDown ? 1 : 0, modifiers);
        if (isDown && keychar != '\u0000') {
            nativeSendCharMods(keychar, modifiers);
            nativeSendChar(keychar);
        }
    }

    public static void sendChar(char keychar, int modifiers) {
        if (!nativeLoaded) return;
        nativeSendCharMods(keychar, modifiers);
        nativeSendChar(keychar);
    }

    public static void sendKeyPress(int keyCode, int modifiers, boolean status) {
        setModifiers(keyCode, status);
        sendKeycode(keyCode, '\u0000', 0, modifiers, status);
    }

    public static void sendKeyPress(int keyCode, boolean status) {
        sendKeyPress(keyCode, getCurrentMods(), status);
    }

    public static void sendKeyTap(int keyCode) {
        sendKeyPress(keyCode, true);
        sendKeyPress(keyCode, false);
    }

    public static void sendMouseButton(int button, boolean status) {
        if (!nativeLoaded) return;
        // Disable-gesture mode blocks raw touch clicks in the world, but not UI clicks
        // (menus are not grabbing) and not the explicit on-screen PRI/SEC buttons,
        // which use sendUiMouseButton.
        if (inputBlocked && isGrabbing) return;
        nativeSendMouseButton(button, status ? 1 : 0, getCurrentMods());
    }

    public static void sendScroll(double xoffset, double yoffset) {
        if (!nativeLoaded) return;
        nativeSendScroll(xoffset, yoffset);
    }

    public static void sendUpdateWindowSize(int w, int h) {
        windowWidth = w;
        windowHeight = h;
        if (nativeLoaded) nativeSendScreenSize(w, h);
    }

    public static boolean isGrabbing() {
        return isGrabbing;
    }

    public static int getCurrentMods() {
        int m = 0;
        if (holdingAlt) m |= LwjglGlfwKeycode.GLFW_MOD_ALT;
        if (holdingCapslock) m |= LwjglGlfwKeycode.GLFW_MOD_CAPS_LOCK;
        if (holdingCtrl) m |= LwjglGlfwKeycode.GLFW_MOD_CONTROL;
        if (holdingNumlock) m |= LwjglGlfwKeycode.GLFW_MOD_NUM_LOCK;
        if (holdingShift) m |= LwjglGlfwKeycode.GLFW_MOD_SHIFT;
        return m;
    }

    public static void setModifiers(int keyCode, boolean isDown) {
        if (keyCode == LwjglGlfwKeycode.GLFW_KEY_LEFT_SHIFT || keyCode == LwjglGlfwKeycode.GLFW_KEY_RIGHT_SHIFT) {
            holdingShift = isDown;
        } else if (keyCode == LwjglGlfwKeycode.GLFW_KEY_LEFT_CONTROL) {
            holdingCtrl = isDown;
        } else if (keyCode == LwjglGlfwKeycode.GLFW_KEY_LEFT_ALT) {
            holdingAlt = isDown;
        } else if (keyCode == LwjglGlfwKeycode.GLFW_KEY_CAPS_LOCK) {
            holdingCapslock = isDown;
        } else if (keyCode == LwjglGlfwKeycode.GLFW_KEY_NUM_LOCK) {
            holdingNumlock = isDown;
        }
    }

    public static void addGrabListener(GrabListener listener) {
        synchronized (grabListeners) {
            grabListeners.add(listener);
        }
        listener.onGrabState(isGrabbing);
    }

    public static void removeGrabListener(GrabListener listener) {
        synchronized (grabListeners) {
            grabListeners.remove(listener);
        }
    }

    // Invoked by libpojavexec.so
    public static String accessAndroidClipboard(int type, String copy) {
        if (appContext == null) return "";
        try {
            ClipboardManager cm = (ClipboardManager) appContext.getSystemService(Context.CLIPBOARD_SERVICE);
            if (type == CLIPBOARD_COPY && cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Minecraft", copy != null ? copy : ""));
                return null;
            }
            if (type == CLIPBOARD_PASTE && cm != null && cm.hasPrimaryClip()) {
                ClipDescription desc = cm.getPrimaryClipDescription();
                if (desc != null && desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN)) {
                    CharSequence t = cm.getPrimaryClip().getItemAt(0).getText();
                    return t != null ? t.toString() : "";
                }
                return "";
            }
            if (type == CLIPBOARD_OPEN && copy != null) {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(copy));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                appContext.startActivity(i);
                return null;
            }
        } catch (Exception e) {
            Log.w("CallbackBridge", "Clipboard error", e);
        }
        return "";
    }

    // Invoked by libpojavexec.so
    private static void onGrabStateChanged(boolean grabbing) {
        isGrabbing = grabbing;
        // Do not change inputBlocked here: it is controlled by Touch Screen Support.
        mainHandler.post(new GrabNotifyRunnable(grabbing));
    }

    private static final class GrabNotifyRunnable implements Runnable {
        private final boolean grabbing;
        GrabNotifyRunnable(boolean grabbing) { this.grabbing = grabbing; }
        @Override
        public void run() {
            synchronized (grabListeners) {
                for (int i = 0; i < grabListeners.size(); i++) {
                    grabListeners.get(i).onGrabState(grabbing);
                }
            }
        }
    }

    public static native void nativeSetUseInputStackQueue(boolean useInputStackQueue);
    private static native boolean nativeSendChar(char codepoint);
    private static native boolean nativeSendCharMods(char codepoint, int mods);
    private static native void nativeSendKey(int key, int scancode, int action, int mods);
    private static native void nativeSendCursorPos(float x, float y);
    private static native void nativeSendMouseButton(int button, int action, int mods);
    private static native void nativeSendScroll(double xoffset, double yoffset);
    private static native void nativeSendScreenSize(int width, int height);
    public static native void nativeSetWindowAttrib(int attrib, int value);
}
