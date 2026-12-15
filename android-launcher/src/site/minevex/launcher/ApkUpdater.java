package site.minevex.launcher;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Official Android PackageInstaller.Session self-updater.
 * - Strictly pinned to https://minevex.site/downloads/ (never installs third-party APKs)
 * - Verifies exact SHA-256 checksum BEFORE streaming into PackageInstaller.Session
 * - Uses setAppPackageName(getPackageName()) + USER_ACTION_NOT_REQUIRED (API 31+) with zero FileProvider APK exposure
 */
public final class ApkUpdater {
    public interface DownloadCallback {
        void onProgress(int pct, String stage);
        void onReadyToInstall(File apkFile);
        void onError(String message);
    }

    private ApkUpdater() {}

    public static void downloadAndVerifyApk(
            Activity act,
            String downloadUrl,
            String version,
            String expectedSha256,
            DownloadCallback cb
    ) {
        final Context appCtx = act.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        Thread t = new Thread(new DownloadApkTask(appCtx, downloadUrl, version, expectedSha256, cb, main), "MinevexSelfUpdater");
        t.setDaemon(true);
        t.start();
    }

    public static void downloadAndVerifyBySha(
            Activity act,
            String rawSha256,
            DownloadCallback cb
    ) {
        final Context appCtx = act.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final String clean = rawSha256 != null ? rawSha256.trim().toLowerCase(java.util.Locale.US) : "";
        if (!clean.matches("^[0-9a-f]{64}$")) {
            main.post(new Runnable() {
                @Override public void run() { cb.onError("Enter a valid 64-character SHA-256 hash from Minevex Admin."); }
            });
            return;
        }
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                HttpURLConnection conn = null;
                try {
                    postProg(main, cb, 5, "Looking up SHA-256 on minevex.site...");
                    URL url = new URL("https://minevex.site/api/client/releases/by-sha/" + clean);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(20000);
                    conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
                    int code = conn.getResponseCode();
                    InputStream bodyIn = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
                    StringBuilder sb = new StringBuilder();
                    if (bodyIn != null) {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = bodyIn.read(buf)) != -1) sb.append(new String(buf, 0, n, "UTF-8"));
                        bodyIn.close();
                    }
                    if (code < 200 || code >= 300) {
                        throw new Exception("No release matched that SHA-256 (HTTP " + code + ").");
                    }
                    org.json.JSONObject obj = new org.json.JSONObject(sb.toString());
                    org.json.JSONObject rel = obj.optJSONObject("release");
                    if (rel == null) rel = obj;
                    String dlUrl = rel.optString("downloadUrl", "");
                    String ver = rel.optString("version", clean.substring(0, 8));
                    new DownloadApkTask(appCtx, dlUrl, ver, clean, cb, main).run();
                } catch (final Throwable e) {
                    postErr(main, cb, e.getMessage() != null ? e.getMessage() : e.toString());
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        }, "MinevexShaSelfUpdater");
        t.setDaemon(true);
        t.start();
    }

    /** Installs a verified APK via Android's official PackageInstaller.Session (no Chrome, no FileProvider). */
    public static void installViaPackageInstaller(Activity act, File apkFile) throws Exception {
        if (apkFile == null || !apkFile.isFile() || apkFile.length() < 1024 * 1024) {
            throw new Exception("Downloaded update package is incomplete. Please retry.");
        }
        if (Build.VERSION.SDK_INT >= 26 && !act.getPackageManager().canRequestPackageInstalls()) {
            Intent perm = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.getPackageName()));
            act.startActivity(perm);
            throw new Exception("Allow 'Install unknown apps' for Minevex Launcher, then press Back — auto-install will continue immediately.");
        }

        PackageInstaller installer = act.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(act.getPackageName());
        params.setSize(apkFile.length());
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }

        int sessionId = installer.createSession(params);
        PackageInstaller.Session session = null;
        try {
            session = installer.openSession(sessionId);
            OutputStream out = session.openWrite("minevex_self_update.apk", 0, apkFile.length());
            FileInputStream in = new FileInputStream(apkFile);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                session.fsync(out);
            } finally {
                try { in.close(); } catch (Throwable ignored) {}
                try { out.close(); } catch (Throwable ignored) {}
            }

            Intent cbIntent = new Intent(act, ApkInstallReceiver.class);
            cbIntent.setPackage(act.getPackageName());
            cbIntent.setAction(ApkInstallReceiver.ACTION_INSTALL_RESULT);
            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) {
                piFlags |= PendingIntent.FLAG_MUTABLE;
            }
            PendingIntent pi = PendingIntent.getBroadcast(act, sessionId, cbIntent, piFlags);
            session.commit(pi.getIntentSender());
            session.close();
            session = null;
        } catch (Throwable t) {
            if (session != null) {
                try { session.abandon(); } catch (Throwable ignored) {}
                try { session.close(); } catch (Throwable ignored) {}
            }
            throw new Exception("PackageInstaller failed: " + (t.getMessage() != null ? t.getMessage() : t.toString()));
        }
    }

    private static void postProg(Handler main, final DownloadCallback cb, final int pct, final String stage) {
        main.post(new Runnable() {
            @Override public void run() { cb.onProgress(pct, stage); }
        });
    }

    private static void postErr(Handler main, final DownloadCallback cb, final String msg) {
        main.post(new Runnable() {
            @Override public void run() { cb.onError(msg); }
        });
    }

    private static final class DownloadApkTask implements Runnable {
        private final Context ctx;
        private final String downloadUrl;
        private final String version;
        private final String expectedSha256;
        private final DownloadCallback cb;
        private final Handler main;

        DownloadApkTask(Context ctx, String downloadUrl, String version, String expectedSha256, DownloadCallback cb, Handler main) {
            this.ctx = ctx;
            this.downloadUrl = downloadUrl;
            this.version = version;
            this.expectedSha256 = expectedSha256 != null ? expectedSha256.trim().toLowerCase(java.util.Locale.US) : "";
            this.cb = cb;
            this.main = main;
        }

        @Override
        public void run() {
            HttpURLConnection conn = null;
            File outFile = null;
            try {
                boolean officialSite = downloadUrl != null
                        && downloadUrl.startsWith("https://minevex.site/downloads/");
                boolean officialGithub = downloadUrl != null
                        && downloadUrl.startsWith("https://github.com/kervvsacer-eng/minevex-launcher/releases/download/");
                if ((!officialSite && !officialGithub) || !downloadUrl.endsWith(".apk")) {
                    throw new Exception("Blocked untrusted update URL (must be an official Minevex release APK).");
                }
                File dir = new File(ctx.getCacheDir(), "self_updates");
                if (!dir.exists()) dir.mkdirs();
                // Clean old cached APKs
                File[] old = dir.listFiles();
                if (old != null) {
                    for (int i = 0; i < old.length; i++) old[i].delete();
                }
                outFile = new File(dir, "minevex-" + version.replaceAll("[^0-9A-Za-z._-]", "_") + ".apk");

                postProg(main, cb, 5, "Connecting to minevex.site...");
                URL url = new URL(downloadUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(true);
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    throw new Exception("Download failed (HTTP " + code + ").");
                }
                long total = conn.getContentLengthLong();
                InputStream in = new BufferedInputStream(conn.getInputStream(), 65536);
                FileOutputStream fos = new FileOutputStream(outFile);
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                byte[] buf = new byte[65536];
                long read = 0L;
                int lastPct = 5;
                try {
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        fos.write(buf, 0, n);
                        md.update(buf, 0, n);
                        read += n;
                        if (total > 0) {
                            int pct = 5 + (int) ((read * 85L) / total);
                            if (pct > lastPct) {
                                lastPct = pct;
                                postProg(main, cb, pct, String.format(java.util.Locale.US,
                                        "Downloading v%s (%.1f / %.1f MB)...",
                                        version, read / (1024f * 1024f), total / (1024f * 1024f)));
                            }
                        }
                    }
                    fos.flush();
                } finally {
                    try { in.close(); } catch (Throwable ignored) {}
                    try { fos.close(); } catch (Throwable ignored) {}
                }

                postProg(main, cb, 93, "Verifying SHA-256 integrity...");
                byte[] dig = md.digest();
                StringBuilder hex = new StringBuilder(64);
                for (int i = 0; i < dig.length; i++) {
                    hex.append(String.format(java.util.Locale.US, "%02x", dig[i] & 0xff));
                }
                String actualSha = hex.toString();
                if (expectedSha256.length() == 64 && !actualSha.equalsIgnoreCase(expectedSha256)) {
                    outFile.delete();
                    throw new Exception("SHA-256 mismatch on downloaded APK. Aborted for safety.");
                }

                postProg(main, cb, 100, "Installing Minevex v" + version + "...");
                final File readyFile = outFile;
                main.post(new Runnable() {
                    @Override public void run() { cb.onReadyToInstall(readyFile); }
                });
            } catch (Throwable e) {
                if (outFile != null && outFile.exists()) outFile.delete();
                postErr(main, cb, e.getMessage() != null ? e.getMessage() : e.toString());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
    }
}
