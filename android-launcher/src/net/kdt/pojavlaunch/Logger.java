/*
 * Derived from / compatible with PojavLauncher (https://github.com/PojavLauncherTeam/PojavLauncher).
 * Copyright (c) PojavLauncherTeam & contributors. Licensed under GNU GPL v3.0.
 */
package net.kdt.pojavlaunch;

public final class Logger {
    private Logger() {}

    public interface eventLogListener {
        void onEventLogged(String text);
    }

    public static native void appendToLog(String text);
    public static native void begin(String logFilePath);
    public static native void setLogListener(eventLogListener logListener);
}
