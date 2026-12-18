package site.minevex.launcher;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Safe Modrinth Modpack (.mrpack) downloader & isolated profile installer.
 * Enforces HTTPS host allowlist, Zip-Slip canonical path checks, and SHA-1/SHA-512 verification.
 */
public final class ModpackInstaller {
    private static final String MODRINTH_API = "https://api.modrinth.com/v2";

    public interface PackProgress {
        void onProgress(int pct, String stage);
    }

    public static final class PackInstallResult {
        public LauncherStore.Profile profile;
        public int filesDownloaded;
        public int overridesExtracted;
    }

    private ModpackInstaller() {}

    public static PackInstallResult installModrinthModpack(
            Context ctx,
            LauncherStore store,
            String slug,
            String displayName,
            String iconId,
            PackProgress cb
    ) throws Exception {
        System.setProperty("http.keepAlive", "true");
        System.setProperty("http.maxConnections", "16");
        SafetyGuard.ensureFreeStorageMb(store.getMinecraftDir(), 250);
        emit(cb, 5, "Querying Modrinth versions for " + displayName + "...");

        // Support Minecraft 26.3 and 1.21.11 Fabric builds based on active profile
        String activeVer = store.getActiveProfile() != null ? store.getActiveProfile().mcVersion : "1.21.11";
        final String SUPPORTED_MC = "26.3".equals(activeVer) ? "26.3" : "1.21.11";
        String verApi = MODRINTH_API + "/project/" + URLEncoder.encode(slug, "UTF-8") +
            "/version?game_versions=" + URLEncoder.encode("[\"" + SUPPORTED_MC + "\"]", "UTF-8") +
            "&loaders=" + URLEncoder.encode("[\"fabric\"]", "UTF-8");
        JSONArray versions = new JSONArray(httpGetString(verApi));
        if (versions.length() == 0) {
            throw new Exception("No Minecraft " + SUPPORTED_MC + " Fabric build found for '" + displayName + "'.");
        }

        // Prefer a stable "release" build explicitly supporting 1.21.11, then "beta" for 1.21.11, then any 1.21.11 build.
        JSONObject latest = pickBestModpackVersion(versions, SUPPORTED_MC);
        if (latest == null) {
            throw new Exception("No Minecraft " + SUPPORTED_MC + " Fabric build found for '" + displayName + "'.");
        }
        JSONArray files = latest.getJSONArray("files");
        String mrpackUrl = null;
        String expectedSha512 = null;
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.getJSONObject(i);
            if (f.optString("filename", "").endsWith(".mrpack") || f.optBoolean("primary", false)) {
                mrpackUrl = f.getString("url");
                JSONObject hashes = f.optJSONObject("hashes");
                if (hashes != null) expectedSha512 = hashes.optString("sha512", "");
                break;
            }
        }
        if (mrpackUrl == null || !SafetyGuard.isTrustedDownloadUrl(mrpackUrl)) {
            throw new SecurityException("Blocked untrusted modpack download URL.");
        }

        File tmpPack = new File(ctx.getCacheDir(), "pack-" + System.currentTimeMillis() + ".mrpack");
        emit(cb, 12, "Downloading " + displayName + " (.mrpack)...");
        httpDownloadSafe(mrpackUrl, tmpPack);

        if (expectedSha512 != null && expectedSha512.length() > 0) {
            if (!SafetyGuard.verifyFileHash(tmpPack, "SHA-512", expectedSha512)) {
                tmpPack.delete();
                throw new SecurityException("Hash mismatch on downloaded modpack archive.");
            }
        }

        ZipFile zf = null;
        try {
            zf = new ZipFile(tmpPack);
            ZipEntry indexEntry = zf.getEntry("modrinth.index.json");
            if (indexEntry == null) {
                throw new Exception("Invalid .mrpack archive: missing modrinth.index.json");
            }
            JSONObject idx = new JSONObject(SafetyGuard.stripBom(readZipString(zf, indexEntry)));
            JSONObject deps = idx.optJSONObject("dependencies");
            String declaredMc = deps != null ? deps.optString("minecraft", SUPPORTED_MC) : SUPPORTED_MC;
            if (!SUPPORTED_MC.equals(declaredMc)) {
                throw new Exception("This modpack targets Minecraft " + declaredMc
                        + ", but only Minecraft " + SUPPORTED_MC + " is supported.");
            }
            String mcVersion = SUPPORTED_MC;
            String packTitle = idx.optString("name", displayName);

            String safeId = "pack-" + slug.replaceAll("[^a-zA-Z0-9_-]", "") + "-" + (System.currentTimeMillis() % 10000);
            LauncherStore.Profile profile = new LauncherStore.Profile(
                safeId, packTitle, mcVersion, "fabric", "balanced", iconId != null ? iconId : "obsidian"
            );
            File profileDir = store.getProfileDir(profile);

            // Download every listed modpack file IN PARALLEL (10 threads) with URL + Zip-Slip + SHA-1 checks
            JSONArray packFiles = idx.optJSONArray("files");
            List<PackFileSpec> jobs = new ArrayList<PackFileSpec>();
            if (packFiles != null) {
                for (int i = 0; i < packFiles.length(); i++) {
                    JSONObject pf = packFiles.getJSONObject(i);
                    JSONObject env = pf.optJSONObject("env");
                    if (env != null && "unsupported".equals(env.optString("client", ""))) continue;
                    String relPath = pf.optString("path", "");
                    File dest = SafetyGuard.safeResolveChild(profileDir, relPath);
                    JSONArray downloads = pf.optJSONArray("downloads");
                    String dlUrl = null;
                    if (downloads != null) {
                        for (int u = 0; u < downloads.length(); u++) {
                            String cand = downloads.optString(u, "");
                            if (SafetyGuard.isTrustedDownloadUrl(cand)) { dlUrl = cand; break; }
                        }
                    }
                    if (dlUrl == null) continue;
                    JSONObject hashes = pf.optJSONObject("hashes");
                    String sha1 = hashes != null ? hashes.optString("sha1", "") : "";
                    jobs.add(new PackFileSpec(dlUrl, dest, relPath, sha1));
                }
            }

            int downloaded = 0;
            if (!jobs.isEmpty()) {
                int total = jobs.size();
                AtomicInteger done = new AtomicInteger(0);
                AtomicReference<Exception> firstErr = new AtomicReference<Exception>(null);
                ExecutorService pool = Executors.newFixedThreadPool(Math.min(10, total));
                for (int i = 0; i < total; i++) {
                    pool.execute(new PackFileTask(jobs.get(i), done, total, firstErr, cb));
                }
                pool.shutdown();
                pool.awaitTermination(15, TimeUnit.MINUTES);
                if (firstErr.get() != null) throw firstErr.get();
                downloaded = done.get();
            }

            // Extract overrides/ and client-overrides/ safely inside profileDir
            emit(cb, 86, "Extracting modpack configs & overrides safely...");
            int overrides = 0;
            Enumeration<? extends ZipEntry> entries = zf.entries();
            byte[] buf = new byte[16384];
            while (entries.hasMoreElements()) {
                ZipEntry ze = entries.nextElement();
                if (ze.isDirectory()) continue;
                String name = ze.getName();
                String stripped = null;
                if (name.startsWith("overrides/")) stripped = name.substring("overrides/".length());
                else if (name.startsWith("client-overrides/")) stripped = name.substring("client-overrides/".length());
                if (stripped == null || stripped.length() == 0) continue;

                File dest = SafetyGuard.safeResolveChild(profileDir, stripped);
                File parent = dest.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                InputStream in = zf.getInputStream(ze);
                FileOutputStream out = new FileOutputStream(dest);
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                out.flush();
                out.close();
                in.close();
                overrides++;
            }

            store.upsertProfile(profile);
            store.setActiveProfile(profile.id);
            MinecraftEngine.writeOptimizedOptionsTxt(profileDir, profile.preset);

            // Pre-validate modpack mods right away so any mismatched mod versions (e.g. Iris vs Sodium) are fixed before Play.
            File packModsDir = new File(profileDir, "mods");
            if (packModsDir.isDirectory()) {
                emit(cb, 94, "Verifying mod compatibility for MC " + mcVersion + "...");
                MinecraftInstaller.sanitizeAndFixProfileMods(ctx, packModsDir, mcVersion);
                MinecraftInstaller.resolveMissingFabricDependencies(ctx, packModsDir, mcVersion, null);
                MinecraftInstaller.sanitizeAndFixProfileMods(ctx, packModsDir, mcVersion);
            }

            PackInstallResult res = new PackInstallResult();
            res.profile = profile;
            res.filesDownloaded = downloaded;
            res.overridesExtracted = overrides;
            emit(cb, 100, "Installed modpack " + packTitle + " (" + downloaded + " mods)");
            return res;
        } finally {
            if (zf != null) {
                try { zf.close(); } catch (Exception ignored) {}
            }
            tmpPack.delete();
        }
    }

    private static boolean versionHasGameVersion(JSONObject v, String mcVersion) {
        if (v == null || mcVersion == null || mcVersion.length() == 0) return false;
        JSONArray gvs = v.optJSONArray("game_versions");
        if (gvs == null) return false;
        for (int i = 0; i < gvs.length(); i++) {
            if (mcVersion.equals(gvs.optString(i, ""))) return true;
        }
        return false;
    }

    private static JSONObject pickBestModpackVersion(JSONArray versions, String requiredMc) throws Exception {
        // Priority 1: stable "release" explicitly supporting requiredMc (1.21.11)
        for (int i = 0; i < versions.length(); i++) {
            JSONObject v = versions.getJSONObject(i);
            if ("release".equalsIgnoreCase(v.optString("version_type", "")) && versionHasGameVersion(v, requiredMc)) {
                return v;
            }
        }
        // Priority 2: "beta" explicitly supporting requiredMc (1.21.11)
        for (int i = 0; i < versions.length(); i++) {
            JSONObject v = versions.getJSONObject(i);
            if ("beta".equalsIgnoreCase(v.optString("version_type", "")) && versionHasGameVersion(v, requiredMc)) {
                return v;
            }
        }
        // Priority 3: any build explicitly supporting requiredMc (1.21.11) — NEVER return 26.x or <1.21.11!
        for (int i = 0; i < versions.length(); i++) {
            JSONObject v = versions.getJSONObject(i);
            if (versionHasGameVersion(v, requiredMc)) {
                return v;
            }
        }
        return null;
    }

    private static void emit(PackProgress cb, int pct, String stage) {
        if (cb != null) cb.onProgress(pct, stage);
    }

    private static String readZipString(ZipFile zf, ZipEntry ze) throws Exception {
        InputStream in = zf.getInputStream(ze);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String httpGetString(String urlStr) throws Exception {
        if (!SafetyGuard.isTrustedDownloadUrl(urlStr)) {
            throw new SecurityException("Blocked untrusted URL: " + urlStr);
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
        InputStream in = new BufferedInputStream(conn.getInputStream());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        in.close();
        conn.disconnect();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void httpDownloadSafe(String urlStr, File dest) throws Exception {
        if (!SafetyGuard.isTrustedDownloadUrl(urlStr)) {
            throw new SecurityException("Blocked untrusted download host: " + urlStr);
        }
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        File tmp = new File(dest.getAbsolutePath() + ".tmp");
        // Retry transient network failures (connect timeout / connection abort
        // on mobile data killed whole modpack installs in one attempt).
        // Integrity is unchanged: callers still verify SHA-1 after download.
        Exception lastErr = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            if (attempt > 0) {
                try { Thread.sleep(1000L * attempt); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); throw ie; }
                try { tmp.delete(); } catch (Throwable ignored) {}
            }
            HttpURLConnection conn = null;
            InputStream in = null;
            FileOutputStream out = null;
            try {
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(45000);
                conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
                in = new BufferedInputStream(conn.getInputStream(), 32768);
                out = new FileOutputStream(tmp);
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                out.flush();
                out.close();
                out = null;
                in.close();
                in = null;
                conn.disconnect();
                conn = null;
                if (dest.exists()) dest.delete();
                if (!tmp.renameTo(dest)) {
                    throw new Exception("Could not finalize file " + dest.getName());
                }
                return;
            } catch (Exception e) {
                lastErr = e;
                try { if (out != null) out.close(); } catch (Throwable ignored) {}
                try { if (in != null) in.close(); } catch (Throwable ignored) {}
                try { if (conn != null) conn.disconnect(); } catch (Throwable ignored) {}
                try { tmp.delete(); } catch (Throwable ignored) {}
            }
        }
        throw lastErr != null ? lastErr : new Exception("Download failed: " + dest.getName());
    }

    private static final class PackFileSpec {
        final String url;
        final File dest;
        final String relPath;
        final String sha1;
        PackFileSpec(String url, File dest, String relPath, String sha1) {
            this.url = url; this.dest = dest; this.relPath = relPath; this.sha1 = sha1;
        }
    }

    private static final class PackFileTask implements Runnable {
        private final PackFileSpec spec;
        private final AtomicInteger done;
        private final int total;
        private final AtomicReference<Exception> firstErr;
        private final PackProgress cb;

        PackFileTask(PackFileSpec spec, AtomicInteger done, int total, AtomicReference<Exception> firstErr, PackProgress cb) {
            this.spec = spec; this.done = done; this.total = total; this.firstErr = firstErr; this.cb = cb;
        }

        @Override
        public void run() {
            if (firstErr.get() != null) return;
            try {
                if (!spec.dest.exists() || (spec.sha1.length() > 0 && !SafetyGuard.verifyFileHash(spec.dest, "SHA-1", spec.sha1))) {
                    httpDownloadSafe(spec.url, spec.dest);
                    if (spec.sha1.length() > 0 && !SafetyGuard.verifyFileHash(spec.dest, "SHA-1", spec.sha1)) {
                        spec.dest.delete();
                        throw new SecurityException("Hash mismatch on modpack file: " + spec.relPath);
                    }
                }
                int cur = done.incrementAndGet();
                int pct = 20 + ((cur * 64) / Math.max(1, total));
                emit(cb, Math.min(85, pct), "Installing modpack files (" + cur + "/" + total + ")...");
            } catch (Exception e) {
                firstErr.compareAndSet(null, e);
            }
        }
    }
}
