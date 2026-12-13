package site.minevex.launcher;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Reliable background & foreground update notification service for Minevex Launcher.
 * Checks https://minevex.site/api/client/mobile/updates both when the app is open
 * and periodically in the background when the app is closed (JobScheduler + AlarmManager).
 */
public final class UpdateNotificationService extends JobService {

    public static final String EXTRA_OPEN_UPDATES = "minevex_open_updates_tab";
    public static final String ACTION_CHECK_UPDATES = "site.minevex.launcher.ACTION_CHECK_UPDATES";
    private static final String CHANNEL_ID = "minevex_updates_v2";
    private static final String PREFS_NAME = "minevex_update_notif_v1";
    private static final int JOB_ID = 42055;
    private static final int NOTIF_ID = 42056;
    private static final int ALARM_REQ_CODE = 42057;
    private static final long BACKGROUND_RENOTIFY_MS = 6L * 60L * 60L * 1000L; // 6 hours

    private volatile boolean cancelled = false;

    @Override
    public boolean onStartJob(final JobParameters params) {
        cancelled = false;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!cancelled) {
                        checkAndNotify(getApplicationContext(), false);
                    }
                } catch (Throwable ignored) {
                } finally {
                    try { jobFinished(params, false); } catch (Throwable ignored) {}
                }
            }
        }, "MinevexBgUpdateCheck").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        cancelled = true;
        return true;
    }

    /** Cancels any legacy background update jobs/alarms; update checks run on app launch only. */
    public static void scheduleBackgroundChecks(Context ctx) {
        if (ctx == null) return;
        Context app = ctx.getApplicationContext();
        ensureChannel(app);

        try {
            JobScheduler js = (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null) js.cancel(JOB_ID);
        } catch (Throwable ignored) {}

        try {
            AlarmManager am = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                Intent i = new Intent(app, UpdateBootReceiver.class);
                i.setAction(ACTION_CHECK_UPDATES);
                int flags = PendingIntent.FLAG_NO_CREATE | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
                PendingIntent pi = PendingIntent.getBroadcast(app, ALARM_REQ_CODE, i, flags);
                if (pi != null) {
                    am.cancel(pi);
                    pi.cancel();
                }
            }
        } catch (Throwable ignored) {}
    }

    /** Runs a synchronous network update check (call from a background thread) and posts a notification if newer. */
    public static void checkAndNotify(Context ctx, boolean forceForegroundNotify) {
        if (ctx == null) return;
        Context app = ctx.getApplicationContext();
        HttpURLConnection conn = null;
        try {
            URL url = new URL("https://minevex.site/api/client/mobile/updates?current=" + LauncherStore.APP_VERSION);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(12000);
            conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
            conn.setRequestProperty("Cache-Control", "no-cache");
            if (conn.getResponseCode() != 200) return;

            InputStream in = conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            in.close();

            JSONObject root = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            String latestVer = root.optString("latestVersion", LauncherStore.APP_VERSION);
            boolean available = root.optBoolean("updateAvailable", false) || isVersionNewer(latestVer, LauncherStore.APP_VERSION);
            if (!available) return;

            JSONObject lat = root.optJSONObject("latest");
            String title = lat != null ? lat.optString("title", "Minevex Launcher Update") : "Minevex Launcher Update";
            String summary = lat != null ? lat.optString("summary", "") : "";
            long sizeBytes = lat != null ? lat.optLong("sizeBytes", 0L) : 0L;
            postUpdateNotification(app, latestVer, title, summary, sizeBytes, forceForegroundNotify);
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Posts a high-priority Android OS notification for a newer Minevex Launcher release. */
    public static void postUpdateNotification(
            Context ctx,
            String latestVersion,
            String releaseTitle,
            String summary,
            long sizeBytes,
            boolean forceNotify
    ) {
        if (ctx == null || latestVersion == null || latestVersion.length() == 0) return;
        Context app = ctx.getApplicationContext();

        if (Build.VERSION.SDK_INT >= 33) {
            if (app.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                return;
            }
        }

        SharedPreferences p = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String lastNotifiedVer = p.getString("last_notified_version", "");
        long lastNotifiedAt = p.getLong("last_notified_at", 0L);
        long now = System.currentTimeMillis();
        if (!forceNotify && latestVersion.equals(lastNotifiedVer) && (now - lastNotifiedAt) < BACKGROUND_RENOTIFY_MS) {
            return;
        }
        if (forceNotify && latestVersion.equals(lastNotifiedVer) && (now - lastNotifiedAt) < 120_000L) {
            return;
        }

        ensureChannel(app);
        NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        Intent tapIntent = new Intent(app, MainActivity.class);
        tapIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        tapIntent.putExtra(EXTRA_OPEN_UPDATES, true);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent contentIntent = PendingIntent.getActivity(app, NOTIF_ID, tapIntent, piFlags);

        String sz = sizeBytes > 0 ? (" · " + MinecraftEngine.formatFileSize(sizeBytes)) : "";
        String notifTitle = "Minevex Launcher v" + latestVersion + " Available!";
        String notifBody = (releaseTitle != null && releaseTitle.length() > 0 ? releaseTitle : "New update ready to install")
                + sz + ". Tap to update now.";
        if (summary != null && summary.length() > 0) {
            notifBody = notifBody + "\n" + summary;
        }

        Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(app, CHANNEL_ID)
                : new Notification.Builder(app);
        nb.setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(notifTitle)
                .setContentText((releaseTitle != null && releaseTitle.length() > 0 ? releaseTitle : "Tap to download v" + latestVersion) + sz)
                .setStyle(new Notification.BigTextStyle().bigText(notifBody))
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .setDefaults(Notification.DEFAULT_ALL);
        if (Build.VERSION.SDK_INT < 26) {
            nb.setPriority(Notification.PRIORITY_HIGH);
        }

        nm.notify(NOTIF_ID, nb.build());
        p.edit()
                .putString("last_notified_version", latestVersion)
                .putLong("last_notified_at", now)
                .commit();
    }

    public static void ensureChannel(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel existing = nm.getNotificationChannel(CHANNEL_ID);
        if (existing != null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                "Minevex Launcher Updates",
                NotificationManager.IMPORTANCE_HIGH
        );
        ch.setDescription("Alerts you immediately whenever a new Minevex Launcher APK update is released.");
        ch.enableVibration(true);
        ch.setShowBadge(true);
        nm.createNotificationChannel(ch);
    }

    public static boolean isVersionNewer(String candidate, String current) {
        if (candidate == null || current == null) return false;
        String[] a = candidate.trim().split("\\.");
        String[] b = current.trim().split("\\.");
        int len = Math.max(a.length, b.length);
        for (int i = 0; i < len; i++) {
            int ai = i < a.length ? parseIntSafe(a[i]) : 0;
            int bi = i < b.length ? parseIntSafe(b[i]) : 0;
            if (ai != bi) return ai > bi;
        }
        return false;
    }

    private static int parseIntSafe(String s) {
        try {
            String digits = s.replaceAll("[^0-9]", "");
            return digits.length() > 0 ? Integer.parseInt(digits) : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
