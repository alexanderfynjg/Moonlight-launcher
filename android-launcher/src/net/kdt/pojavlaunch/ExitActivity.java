/*
 * Derived from / compatible with PojavLauncher (https://github.com/PojavLauncherTeam/PojavLauncher).
 * Copyright (c) PojavLauncherTeam & contributors. Licensed under GNU GPL v3.0.
 */
package net.kdt.pojavlaunch;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import site.minevex.launcher.UiKit;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

/**
 * Shown by libexithook when the Minecraft JVM exits with a non-zero code.
 * The hook runs in the game process, so this activity is declared in the main
 * process in AndroidManifest and started with FLAG_ACTIVITY_NEW_TASK.
 */
public final class ExitActivity extends Activity {
    public static final String EXTRA_EXIT_CODE = "minevex_exit_code";
    public static final String EXTRA_IS_SIGNAL = "minevex_exit_signal";

    public static void showExitMessage(Context ctx, int code, boolean isSignal) {
        if (ctx == null) return;
        Intent intent = new Intent(ctx, ExitActivity.class);
        intent.putExtra(EXTRA_EXIT_CODE, code);
        intent.putExtra(EXTRA_IS_SIGNAL, isSignal);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int code = getIntent().getIntExtra(EXTRA_EXIT_CODE, -1);
        boolean isSignal = getIntent().getBooleanExtra(EXTRA_IS_SIGNAL, false);

        // Clean game exit: skip this diagnostics screen entirely and land straight
        // back on the launcher (the native exit hook also fires for plain quits).
        // The CLEAN_EXIT marker alone is not reliable here: on the hook path the
        // VM exits before the JVM thread can write it, so also accept exit code
        // 0 with no failure marker and no fresh crash report in the profile.
        try {
            org.json.JSONObject marker = site.minevex.launcher.CrossProcessFlags.read(
                    this, site.minevex.launcher.CrossProcessFlags.SESSION_FILE);
            String status = marker != null ? marker.optString("status", "") : "";
            boolean failureMarker = "CLEAN_EXIT".equals(status) ? false
                    : status.startsWith("EXIT_") || status.contains("ERROR") || status.contains("FAILURE");
            if (!isSignal && code == 0 && !failureMarker && !hasFreshCrashReport(marker)) {
                finish();
                return;
            }
        } catch (Throwable ignored) {}

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiKit.BG_BASE);
        int pad = UiKit.dp(this, 18);
        root.setPadding(pad, UiKit.dp(this, 28), pad, UiKit.dp(this, 20));

        // The log tail loads on a background thread below. Scanning filesDir on
        // the UI thread before the first frame left this window sitting on its
        // near-black theme background — the "black screen" after exiting a game.
        String category = "Game Process Exited Unexpectedly";

        TextView title = new TextView(this);
        title.setText(category);
        title.setTextColor(UiKit.TEXT);
        title.setTextSize(18f);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView meta = new TextView(this);
        meta.setText("Minecraft Game Process Exited Unexpectedly");
        meta.setTextColor(UiKit.MUTED);
        meta.setTextSize(11f);
        root.addView(meta, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView headline = new TextView(this);
        headline.setText("Minecraft exited with code " + code + (isSignal ? " (native signal)" : "") + ".");
        headline.setTextColor(0xFFFCA5A5);
        headline.setTextSize(12f);
        headline.setBackground(UiKit.rounded(this, 0x55212A3A, 0xFF7F1D2E, 8));
        headline.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 9), UiKit.dp(this, 10), UiKit.dp(this, 9));
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.topMargin = UiKit.dp(this, 12);
        root.addView(headline, headLp);

        TextView fixLabel = new TextView(this);
        fixLabel.setText("Suggested Fix");
        fixLabel.setTextColor(UiKit.ACCENT);
        fixLabel.setTextSize(12f);
        fixLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams fixLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fixLp.topMargin = UiKit.dp(this, 12);
        root.addView(fixLabel, fixLp);

        TextView diagnosis = new TextView(this);
        diagnosis.setText("Loading diagnostics…");
        diagnosis.setTextColor(0xFFCBD5E1);
        diagnosis.setTextSize(12f);
        diagnosis.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, UiKit.BORDER, 9));
        diagnosis.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 10), UiKit.dp(this, 11), UiKit.dp(this, 10));
        LinearLayout.LayoutParams diagLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        diagLp.topMargin = UiKit.dp(this, 6);
        root.addView(diagnosis, diagLp);

        TextView logLabel = new TextView(this);
        logLabel.setText("Live Log (tail)");
        logLabel.setTextColor(UiKit.MUTED);
        logLabel.setTextSize(11f);
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        logLp.topMargin = UiKit.dp(this, 10);
        root.addView(logLabel, logLp);

        ScrollView scroller = new ScrollView(this);
        scroller.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, UiKit.BORDER, 9));
        TextView logView = new TextView(this);
        logView.setText("Loading log…");
        logView.setTextColor(0xFFCBD5E1);
        logView.setTextSize(10f);
        logView.setTypeface(android.graphics.Typeface.MONOSPACE);
        logView.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10));
        scroller.addView(logView, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroller, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, UiKit.dp(this, 12), 0, 0);
        TextView copyBtn = button("Copy Error Report", true);
        // Copy listener is attached once the background log load completes.
        TextView closeBtn = button("Close", false);
        closeBtn.setOnClickListener(new CloseClickListener(this));
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        copyLp.rightMargin = UiKit.dp(this, 8);
        actions.addView(copyBtn, copyLp);
        actions.addView(closeBtn);
        root.addView(actions);

        setContentView(root);

        // Load the log tail off the UI thread, then fill in the diagnostics.
        final int exitCode = code;
        new Thread(new Runnable() {
            @Override public void run() {
                final String log = readLogTail(findNewestLog(getFilesDir()));
                String lowerLog = log.toLowerCase(java.util.Locale.US);
                final boolean modFailure = lowerLog.contains("fabric") || lowerLog.contains("mod") || lowerLog.contains("mixin");
                final String cat = modFailure ? "Incompatible Mod Detected" : "Game Process Exited Unexpectedly";
                final String diag = diagnose(exitCode, log);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || (android.os.Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                        title.setText(cat);
                        diagnosis.setText(diag);
                        logView.setText(log.length() == 0 ? "No log file was written for this session." : log);
                        copyBtn.setOnClickListener(new CopyLogClickListener(ExitActivity.this, cat + "\n" + diag + "\n\n" + log));
                    }
                });
            }
        }, "exitactivity-log").start();
    }

    /** True when any profile has a crash report from the last 15 minutes (this session). */
    private boolean hasFreshCrashReport(org.json.JSONObject marker) {
        try {
            long markerTs = marker != null ? marker.optLong("timestamp", 0L) : 0L;
            // Only reports written during THIS session count: a crash from a
            // previous session minutes ago must not hijack a clean exit now.
            long cutoff = markerTs > 0 ? markerTs - 5000L : System.currentTimeMillis() - 15L * 60L * 1000L;
            File ext = getExternalFilesDir(null);
            if (ext == null) return false;
            File profiles = new File(new File(ext, ".minecraft"), "profiles");
            File[] dirs = profiles.listFiles();
            if (dirs == null) return false;
            for (int i = 0; i < dirs.length; i++) {
                File[] reports = new File(dirs[i], "crash-reports").listFiles();
                if (reports == null) continue;
                for (int k = 0; k < reports.length; k++) {
                    File f = reports[k];
                    if (f.isFile() && f.getName().startsWith("crash-") && f.getName().endsWith(".txt")
                            && f.lastModified() >= cutoff) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private TextView button(String text, boolean primary) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(primary ? 0xFF052E16 : UiKit.TEXT);
        tv.setTextSize(12f);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(primary
                ? UiKit.rounded(this, 0xFF22C55E, 0xFF16A34A, 8)
                : UiKit.rounded(this, UiKit.BG_ELEVATED, UiKit.BORDER, 8));
        tv.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 10), UiKit.dp(this, 14), UiKit.dp(this, 10));
        return tv;
    }

    private static File findNewestLog(File dir) {
        // Fast path: the capture writes latest_minevex.log at the top of filesDir.
        if (dir != null) {
            File direct = new File(dir, "latest_minevex.log");
            if (direct.isFile()) return direct;
        }
        return findNewestLog(dir, 0);
    }

    private static File findNewestLog(File dir, int depth) {
        if (dir == null || !dir.isDirectory() || depth > 3) return null;
        File[] children = dir.listFiles();
        if (children == null) return null;
        File best = null;
        for (int i = 0; i < children.length; i++) {
            File f = children[i];
            if (f.isDirectory()) {
                String n = f.getName();
                // The extracted JRE tree ("runtimes") is huge, never contains the
                // log, and recursing into it blocked this screen's first frame.
                if ("runtimes".equals(n) || "runtime".equals(n)) continue;
                File nested = findNewestLog(f, depth + 1);
                if (nested != null && (best == null || nested.lastModified() > best.lastModified())) best = nested;
            } else if ("latest_minevex.log".equals(f.getName())) {
                if (best == null || f.lastModified() > best.lastModified()) best = f;
            }
        }
        return best;
    }

    private static String readLogTail(File file) {
        if (file == null || !file.isFile()) return "";
        StringBuilder sb = new StringBuilder();
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new FileReader(file));
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
                if (sb.length() > 12000) sb.delete(0, 6000);
            }
        } catch (Exception ignored) {
        } finally {
            if (reader != null) {
                try { reader.close(); } catch (Exception ignored) {}
            }
        }
        return sb.toString();
    }

    private static String diagnose(int code, String log) {
        String lower = log.toLowerCase();
        if (lower.contains("fabric") && (lower.contains("missing") || lower.contains("requires"))) {
            return "A Fabric mod is missing a required dependency. Sync the Minevex optimization stack from the Mods tab, then tap Play again.";
        }
        if (lower.contains("outofmemory") || lower.contains("out of memory")) {
            return "Minecraft ran out of RAM. Lower the allocated memory in Settings or close other apps.";
        }
        if (lower.contains("classnotfound") || lower.contains("noclassdeffound")) {
            return "A mod or library is incompatible with this Minecraft version. Remove recently added mods and retry.";
        }
        if (lower.contains("system.exit") || lower.contains("fatal error")) {
            return "Fabric Loader stopped the game during startup. Check the log tail below for the exact mod name.";
        }
        if (code == 1) {
            return "The game process exited with an error. The log tail below contains the first failure.";
        }
        return "Minecraft closed before the title screen. Review the log tail below and retry from the launcher.";
    }

    private static final class CopyLogClickListener implements View.OnClickListener {
        private final Activity activity;
        private final String text;
        CopyLogClickListener(Activity activity, String text) { this.activity = activity; this.text = text; }
        @Override public void onClick(View v) {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("MinevexCrash", text));
            Toast.makeText(activity, "Game log copied", Toast.LENGTH_SHORT).show();
        }
    }

    private static final class CloseClickListener implements View.OnClickListener {
        private final Activity activity;
        CloseClickListener(Activity activity) { this.activity = activity; }
        @Override public void onClick(View v) {
            // Do not start a second MainActivity. Finishing returns to the existing
            // launcher task, or lets Android restore that task if it was removed.
            activity.finish();
        }
    }
}
