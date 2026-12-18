package site.minevex.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class MinecraftEngine {
    // One standalone install/launch task at a time. The first caller wins; a duplicate is
    // rejected without queuing so the queued task is never replaced or dropped.
    private static final AtomicBoolean installInProgress = new AtomicBoolean(false);

    public interface ServerCallback {
        void onResult(boolean online, int players, int maxPlayers, int pingMs, String motd, String icon);
    }

    public interface VersionsCallback {
        void onResult(List<VersionItem> versions, String error);
    }

    public interface ModsCallback {
        void onResult(List<ModItem> mods, String error, int totalHits);
    }

    public interface InstalledModsCallback {
        void onResult(List<InstalledMod> mods);
    }

    public interface ProgressCallback {
        void onProgress(int pct, String stage);
        void onDone(boolean ok, String message);
    }

    public interface LaunchReadyCallback {
        void onProgress(int pct, String stage);
        void onReady(MinecraftInstaller.LaunchSpec spec);
        void onError(String message);
    }

    public interface ModpackCallback {
        void onProgress(int pct, String stage);
        void onDone(boolean ok, ModpackInstaller.PackInstallResult result, String message);
    }

    public interface UpdateCallback {
        void onResult(UpdatePayload payload, String error);
    }

    public static final class VersionItem {
        public String id;
        public String releaseDate;
        public String manifestUrl;
        public boolean installed;
    }

    public static final class ModItem {
        public String slug;
        public String title;
        public String author;
        public String description;
        public String iconUrl;
        public long downloads;
        public java.util.List<String> categories;
    }

    public static final class InstalledMod {
        public File file;
        public String fileName;
        public String displayName;
        public String version;
        public String description;
        public long sizeBytes;
        public boolean enabled;
        public Bitmap icon;
    }

    public static final class UpdatePayload {
        public String latestVersion;
        public boolean updateAvailable;
        public String date;
        public String title;
        public String summary;
        public String downloadUrl;
        public long sizeBytes;
        public String sha256;
        public List<String> changes;
    }

    private static final String MOJANG_MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static final String MODRINTH_API = "https://api.modrinth.com/v2";
    private static final String CF_PROXY = "https://minevex.site/api/client/cf";

    // Bounded network settings. All manifest retries run on the engine worker pool.
    private static final int HTTP_CONNECT_TIMEOUT_MS = 10000;
    private static final int HTTP_READ_TIMEOUT_MS = 15000;
    private static final int MANIFEST_MAX_ATTEMPTS = 3;
    private static final long MANIFEST_RETRY_BASE_DELAY_MS = 300L;

    private final LauncherStore store;
    private final ExecutorService pool;
    private final ExecutorService iconPool;
    private final Handler mainHandler;
    private final Map<String, Bitmap> iconCache = Collections.synchronizedMap(new HashMap<String, Bitmap>());

    public MinecraftEngine(LauncherStore store) {
        this.store = store;
        this.pool = Executors.newFixedThreadPool(3);
        this.iconPool = Executors.newFixedThreadPool(4);
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public void shutdown() {
        pool.shutdownNow();
        iconPool.shutdownNow();
    }

    public static String formatFileSize(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
    }

    public static String formatDownloads(long dl) {
        if (dl >= 1000000L) return String.format("%.1fM", dl / 1000000.0);
        if (dl >= 1000L) return String.format("%.1fK", dl / 1000.0);
        return Long.toString(dl);
    }

    public void loadRemoteIcon(String url, ImageView target) {
        if (url == null || url.length() == 0 || target == null) return;
        Bitmap cached = iconCache.get(url);
        if (cached != null) {
            target.setImageBitmap(cached);
            return;
        }
        target.setTag(url);
        iconPool.execute(new LoadIconTask(url, target, iconCache, mainHandler));
    }

    private static Bitmap steveHeadCache;

    /** Authentic pixel-perfect 8x8 Minecraft Steve head fallback (scaled crisply to 64x64). */
    public static Bitmap steveHeadBitmap() {
        if (steveHeadCache != null) return steveHeadCache;
        Bitmap small = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(small);
        Paint paint = new Paint();
        paint.setAntiAlias(false);
        paint.setStyle(Paint.Style.FILL);
        // Authentic Minecraft Steve 8x8 face pixels:
        // 1=hairDark, 2=hairMid, 3=skinLight, 4=skinBase, 5=skinShade, 6=eyeWhite, 7=eyeIndigo, 8=nose, 9=beard
        int[][] grid = {
            {1, 2, 1, 2, 1, 2, 2, 1},
            {2, 1, 2, 1, 2, 1, 1, 2},
            {1, 4, 3, 4, 4, 3, 4, 1},
            {4, 3, 4, 4, 4, 4, 3, 4},
            {4, 6, 7, 4, 4, 7, 6, 4},
            {5, 4, 4, 8, 8, 4, 4, 5},
            {5, 4, 9, 5, 5, 9, 4, 5},
            {5, 4, 9, 9, 9, 9, 4, 5}
        };
        int[] colors = {
            0x00000000,
            0xFF2D1E13, // 1 hairDark
            0xFF3A2718, // 2 hairMid
            0xFFC69674, // 3 skinLight
            0xFFBD8B69, // 4 skinBase
            0xFFA97758, // 5 skinShade
            0xFFFFFFFF, // 6 eyeWhite
            0xFF4947A6, // 7 eyeIndigo
            0xFF9C694D, // 8 nose
            0xFF5D3A24  // 9 beard/smile
        };
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                paint.setColor(colors[grid[y][x]]);
                canvas.drawRect(x, y, x + 1, y + 1, paint);
            }
        }
        Bitmap crisp = Bitmap.createScaledBitmap(small, 64, 64, false);
        small.recycle();
        steveHeadCache = crisp;
        return crisp;
    }

    /** Extracts a crisp 64x64 pixel-art Minecraft head (face + hat layer) from a 64x64 or 64x32 skin bitmap. */
    private static Bitmap extractSkinHeadBitmap(Bitmap skin) {
        if (skin == null || skin.getWidth() < 32 || skin.getHeight() < 32) return null;
        try {
            int scale = Math.max(1, skin.getWidth() / 64);
            int s = 8 * scale;
            Bitmap out = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Paint p = new Paint();
            p.setFilterBitmap(false);
            p.setAntiAlias(false);
            android.graphics.Rect dst = new android.graphics.Rect(0, 0, 64, 64);
            c.drawBitmap(skin, new android.graphics.Rect(8 * scale, 8 * scale, 8 * scale + s, 8 * scale + s), dst, p);
            if (skin.getWidth() >= 48 * scale && skin.getHeight() >= 16 * scale) {
                c.drawBitmap(skin, new android.graphics.Rect(40 * scale, 8 * scale, 40 * scale + s, 8 * scale + s), dst, p);
            }
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Real Minecraft skin head: hooks local custom uploaded PNG or Skin Studio pick first, then mc-heads.net. */
    public void loadSkinHead(String username, ImageView target) {
        if (target == null) return;
        String name = username == null || username.trim().length() == 0 ? "Steve" : username.trim();
        target.setScaleType(ImageView.ScaleType.FIT_CENTER);

        Context ctx = target.getContext();
        if (ctx != null) {
            try {
                File customPng = SkinViewer3DView.getCustomSkinFile(ctx, name);
                if (customPng.isFile() && customPng.length() > 64) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inScaled = false;
                    Bitmap skin = BitmapFactory.decodeFile(customPng.getAbsolutePath(), opts);
                    Bitmap head = extractSkinHeadBitmap(skin);
                    if (skin != null) skin.recycle();
                    if (head != null) {
                        target.setTag("custom:" + customPng.getAbsolutePath() + ":" + customPng.lastModified());
                        target.setImageBitmap(head);
                        return;
                    }
                }
                String savedSkinName = SkinViewer3DView.getSavedSkinName(ctx, name);
                if (savedSkinName != null && savedSkinName.trim().length() > 0) {
                    name = savedSkinName.trim();
                }
            } catch (Throwable ignored) {}
        }

        String url = "https://mc-heads.net/avatar/" + URLEncoder.encode(name) + "/64";
        target.setImageBitmap(steveHeadBitmap());
        target.setTag(url);
        iconPool.execute(new LoadIconTask(url, target, iconCache, mainHandler));
    }

    private static String httpGetString(String urlStr) throws Exception {
        return httpGetString(urlStr, false);
    }

    private static String httpGetString(String urlStr, boolean freshConnection) throws Exception {
        HttpURLConnection conn = null;
        InputStream in = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(HTTP_CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(HTTP_READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
            if (freshConnection) conn.setRequestProperty("Connection", "close");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
            in = new BufferedInputStream(conn.getInputStream());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            if (in != null) {
                try { in.close(); } catch (Exception ignored) {}
            }
            if (conn != null) conn.disconnect();
        }
    }

    /** EOF, a closed socket or a read timeout are transient failures worth retrying. */
    private static boolean isRetryableNetworkError(Throwable t) {
        Throwable e = t;
        while (e != null) {
            if (e instanceof SocketTimeoutException || e instanceof EOFException || e instanceof SocketException) {
                return true;
            }
            String m = e.getMessage();
            if (m != null) {
                String low = m.toLowerCase(Locale.ROOT);
                if (low.contains("connection closed") || low.contains("eof") || low.contains("unexpected end")
                        || low.contains("timeout") || low.contains("timed out") || low.contains("connection reset")) {
                    return true;
                }
            }
            e = e.getCause();
        }
        return false;
    }

    private static String describeError(Throwable t) {
        if (t == null) return "unknown error";
        String m = t.getMessage();
        return (m == null || m.trim().length() == 0) ? t.toString() : m;
    }

    /**
     * Fetches the Mojang manifest with bounded retries and short backoff. Called only from the
     * engine worker pool, never on the UI thread. JSON validation catches a stream that was cut
     * short by a closed connection without raising a read exception.
     */
    private static String httpGetJsonWithRetry(String urlStr) throws Exception {
        Exception last = null;
        boolean freshConnection = false;
        for (int attempt = 1; attempt <= MANIFEST_MAX_ATTEMPTS; attempt++) {
            try {
                String raw = SafetyGuard.stripBom(httpGetString(urlStr, freshConnection));
                new JSONObject(raw);
                return raw;
            } catch (Exception e) {
                last = e;
                if (isRetryableNetworkError(e)) freshConnection = true;
                if (attempt == MANIFEST_MAX_ATTEMPTS) break;
                long delay = MANIFEST_RETRY_BASE_DELAY_MS * attempt;
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
        throw last != null ? last : new Exception("Unknown network error");
    }

    private static long httpDownloadFile(String urlStr, File dest, ProgressCallback cb, Handler main, int basePct, int spanPct, String label) throws Exception {
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) throw new Exception("Download failed (HTTP " + code + ")");
        long total = conn.getContentLengthLong();
        InputStream in = new BufferedInputStream(conn.getInputStream());
        FileOutputStream out = new FileOutputStream(dest);
        byte[] buf = new byte[16384];
        long done = 0;
        long lastEmit = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
            done += n;
            long now = System.currentTimeMillis();
            if (cb != null && now - lastEmit > 120) {
                int pct = total > 0 ? basePct + (int) ((done * spanPct) / total) : basePct + (spanPct / 2);
                main.post(new ProgressEvent(cb, Math.min(99, pct), label));
                lastEmit = now;
            }
        }
        out.flush();
        out.close();
        in.close();
        conn.disconnect();
        return done;
    }

    public void fetchServerStatus(String address, ServerCallback cb) {
        pool.execute(new ServerTask(address, cb, mainHandler));
    }

    public void fetchMojangVersions(VersionsCallback cb) {
        pool.execute(new VersionsTask(store, cb, mainHandler));
    }

    public void prepareAndLaunchStandalone(Context ctx, LauncherStore.Profile profile, String serverAddress, LaunchReadyCallback cb) {
        if (!installInProgress.compareAndSet(false, true)) {
            String profileState = profile != null ? ("profile=" + profile.id + " mc=" + profile.mcVersion) : "profile=unknown";
            LauncherLog.append(ctx, "PLAY", "Duplicate standalone launch rejected: install already queued or running; "
                    + profileState + " renderer=" + store.getRendererMode());
            // The duplicate never reaches StandaloneLaunchTask, so release the caller's busy
            // state here. Otherwise PLAY stays locked until the app is restarted.
            if (cb != null) cb.onError("A launch is already in progress. Wait for it to finish, then press PLAY again.");
            return;
        }
        pool.execute(new StandaloneLaunchTask(ctx.getApplicationContext(), store, profile, serverAddress, cb, mainHandler));
    }

    public void scanInstalledMods(LauncherStore.Profile profile, InstalledModsCallback cb) {
        pool.execute(new ScanInstalledModsTask(store, profile, cb, mainHandler));
    }

    public boolean toggleInstalledMod(File file) {
        if (file == null || !file.exists()) return false;
        String name = file.getName();
        File target;
        if (name.endsWith(".disabled")) {
            target = new File(file.getParentFile(), name.substring(0, name.length() - ".disabled".length()));
        } else {
            target = new File(file.getParentFile(), name + ".disabled");
        }
        return file.renameTo(target);
    }

    public boolean deleteInstalledMod(File file) {
        if (file == null || !file.exists()) return false;
        MinecraftInstaller.recordDeletedMod(file);
        return file.delete();
    }

    public void searchModrinth(String query, String mcVersion, int offset, ModsCallback cb) {
        pool.execute(new SearchModsTask(query, mcVersion, "mod", offset, cb, mainHandler));
    }

    public void searchModrinthSorted(String query, String mcVersion, int offset, String sort, ModsCallback cb) {
        pool.execute(new SearchModsTask(query, mcVersion, "mod", offset, cb, mainHandler, sort));
    }

    public void searchModrinthModpacks(String query, int offset, ModsCallback cb) {
        pool.execute(new SearchModsTask(query, "", "modpack", offset, cb, mainHandler));
    }

    public void searchModrinthModpacksSorted(String query, int offset, String sort, ModsCallback cb) {
        pool.execute(new SearchModsTask(query, "", "modpack", offset, cb, mainHandler, sort));
    }

    public void searchModrinthResourcePacks(String query, String mcVersion, int offset, ModsCallback cb) {
        pool.execute(new SearchModsTask(query, mcVersion, "resourcepack", offset, cb, mainHandler));
    }

    public void searchModrinthResourcePacksSorted(String query, String mcVersion, int offset, String sort, ModsCallback cb) {
        pool.execute(new SearchModsTask(query, mcVersion, "resourcepack", offset, cb, mainHandler, sort));
    }

    public void searchCurseforge(String query, String mcVersion, String projectType, int offset, String sort, ModsCallback cb) {
        pool.execute(new SearchCurseforgeTask(query, mcVersion, projectType, offset, sort, cb, mainHandler));
    }

    public void installModrinthResourcePack(LauncherStore.Profile profile, String slug, ProgressCallback cb) {
        pool.execute(new InstallResourcePackTask(store, profile, slug, cb, mainHandler));
    }

    public void searchModrinthShaders(String query, String mcVersion, int offset, ModsCallback cb) {
        pool.execute(new SearchModsTask(query, mcVersion, "shader", offset, cb, mainHandler));
    }

    public void searchModrinthShadersSorted(String query, String mcVersion, int offset, String sort, ModsCallback cb) {
        pool.execute(new SearchModsTask(query, mcVersion, "shader", offset, cb, mainHandler, sort));
    }

    public void installModrinthShader(LauncherStore.Profile profile, String slug, ProgressCallback cb) {
        pool.execute(new InstallShaderTask(store, profile, slug, cb, mainHandler));
    }

    public void installModrinthModpack(Context ctx, String slug, String displayName, String iconId, ModpackCallback cb) {
        pool.execute(new InstallModpackTask(ctx.getApplicationContext(), store, slug, displayName, iconId, cb, mainHandler));
    }

    public void installModrinthMod(LauncherStore.Profile profile, String slug, ProgressCallback cb) {
        pool.execute(new InstallModTask(store, profile, slug, cb, mainHandler));
    }

    public void syncMinevexStack(LauncherStore.Profile profile, ProgressCallback cb) {
        pool.execute(new SyncStackTask(store, profile, cb, mainHandler));
    }

    public void checkMobileUpdates(UpdateCallback cb) {
        pool.execute(new CheckUpdateTask(cb, mainHandler));
    }

    public static void writeOptimizedOptionsTxt(File profileDir, String preset) {
        try {
            File f = new File(profileDir, "options.txt");
            File marker = new File(profileDir, ".minevex_options_preset");
            String applied = marker.exists() ? new String(java.nio.file.Files.readAllBytes(marker.toPath()), StandardCharsets.UTF_8).trim() : "";
            // The old guard wrote once ever, so changing presets silently did nothing.
            if (f.exists() && f.length() > 80 && preset.equals(applied)) return;
            boolean isUltraLow = "ultra-low".equals(preset);
            boolean isLow = isUltraLow || "low-end".equals(preset);
            boolean isBest = "best".equals(preset);
            String renderDist = isUltraLow ? "4" : (isLow ? "5" : (isBest ? "6" : ("competitive".equals(preset) ? "7" : "8")));
            String simDist = isUltraLow ? "5" : (isLow ? "5" : "5"); // MC 1.21.1+ minimum simulation distance is 5
            String particles = isLow ? "2" : "1";
            String entityDist = isUltraLow ? "0.45" : (isLow || isBest ? "0.5" : "0.65");
            String content = f.exists() ? new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : "";
            // Use current Minecraft 1.21+ keys and preserve every other user option.
            content = upsertOption(content, "renderDistance", renderDist);
            content = upsertOption(content, "simulationDistance", simDist);
            content = upsertOption(content, "particles", particles);
            content = upsertOption(content, "graphicsMode", "0");
            content = upsertOption(content, "smoothLighting", "false");
            content = upsertOption(content, "ao", "false");
            content = upsertOption(content, "entityShadows", "false");
            content = upsertOption(content, "biomeBlendRadius", isUltraLow ? "0" : "1");
            content = upsertOption(content, "mipmapLevels", isUltraLow ? "0" : "2");
            content = upsertOption(content, "renderClouds", "\"false\"");
            content = upsertOption(content, "entityDistanceScaling", entityDist);
            // guiScale is intentionally NOT forced here: it is the player's own
            // Video Settings choice. The installer compensates it for render
            // scale at launch (compensateGuiScaleForRenderScale).
            content = upsertOption(content, "enableVsync", "false");
            content = upsertOption(content, "maxFps", "260");
            writeEntityCrammingConfigs(profileDir, isUltraLow);
            content = upsertOption(content, "inactivityFpsLimit", "\"minimized\"");
            content = upsertOption(content, "ao", "false");
            content = upsertOption(content, "renderClouds", "\"false\"");
            content = upsertOption(content, "entityShadows", "false");
            content = upsertOption(content, "mipmapLevels", "0");
            content = upsertOption(content, "biomeBlendRadius", "0");
            content = upsertOption(content, "tutorialStep", "none");
            content = upsertOption(content, "pauseOnLostFocus", "false");
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.close();
            FileOutputStream mf = new FileOutputStream(marker);
            mf.write(preset.getBytes(StandardCharsets.UTF_8));
            mf.close();
        } catch (Exception ignored) {
        }
    }

    /**
     * Seeds EntityCulling/MoreCulling configs ONLY when they do not exist yet.
     * These files are user-owned after first creation: rewriting them on every
     * launch/preset-apply silently reset players' in-game config changes
     * (reported bug: EntityCulling settings reverting to defaults). The
     * installer's one-time preset writer uses its own template versions;
     * whichever writer creates the file first wins, later launches keep it.
     */
    public static void writeEntityCrammingConfigs(File profileDir, boolean ultraLow) {
        try {
            File cfgDir = new File(profileDir, "config");
            if (!cfgDir.exists()) cfgDir.mkdirs();

            File ecFile = new File(cfgDir, "entityculling.json");
            if (!ecFile.exists()) {
            String ecJson = "{\n"
                    + "  \"configVersion\": 6,\n"
                    + "  \"renderNametagsThroughWalls\": false,\n"
                    + "  \"blockEntityWhitelist\": [],\n"
                    + "  \"entityWhitelist\": [\"minecraft:boat\", \"minecraft:chest_boat\", \"minecraft:player\"],\n"
                    + "  \"tracingDistance\": " + (ultraLow ? 32 : 48) + ",\n"
                    + "  \"debugMode\": false,\n"
                    + "  \"sleepDelay\": 10,\n"
                    + "  \"hitboxLimit\": " + (ultraLow ? 32 : 50) + ",\n"
                    + "  \"skipMarkerArmorStands\": true,\n"
                    + "  \"tickCulling\": true,\n"
                    + "  \"tickCullingWhitelist\": [\"minecraft:player\", \"minecraft:firework_rocket\"],\n"
                    + "  \"disableF3\": false,\n"
                    + "  \"skipEntityCulling\": false,\n"
                    + "  \"skipBlockEntityCulling\": false\n"
                    + "}\n";
            FileOutputStream ecOut = new FileOutputStream(ecFile);
            ecOut.write(ecJson.getBytes(StandardCharsets.UTF_8));
            ecOut.close();
            }

            File mcFile = new File(cfgDir, "moreculling.toml");
            if (!mcFile.exists()) {
            String mcToml = "enableSodiumMenu = true\n"
                    + "cloudCulling = true\n"
                    + "signTextCulling = true\n"
                    + "rainCulling = true\n"
                    + "dontCull = []\n"
                    + "useBlockStateCulling = true\n"
                    + "useCustomItemFrameRenderer = true\n"
                    + "itemFrameMapCulling = true\n"
                    + "useItemFrameLOD = true\n"
                    + "itemFrameLODRange = " + (ultraLow ? 16 : 24) + "\n"
                    + "useItemFrame3FaceCulling = true\n"
                    + "itemFrame3FaceCullingRange = 12.0\n"
                    + "paintingCulling = true\n"
                    + "leavesCullingMode = \"CHECK\"\n"
                    + "leavesCullingAmount = 2\n"
                    + "includeMangroveRoots = true\n"
                    + "endGatewayCulling = false\n"
                    + "beaconBeamCulling = true\n";
            FileOutputStream mcOut = new FileOutputStream(mcFile);
            mcOut.write(mcToml.getBytes(StandardCharsets.UTF_8));
            mcOut.close();
            }
        } catch (Throwable ignored) {}
    }

    private static String upsertOption(String content, String key, String value) {
        String prefix = key + ":";
        String[] lines = content.split("\n");
        StringBuilder sb = new StringBuilder(content.length() + 48);
        boolean found = false;
        for (String raw : lines) {
            String line = raw.replace("\r", "");
            if (line.startsWith(prefix)) {
                sb.append(prefix).append(value).append('\n');
                found = true;
            } else {
                sb.append(raw).append('\n');
            }
        }
        if (!found) sb.append(prefix).append(value).append('\n');
        return sb.toString();
    }

    // ==================== STATIC TASKS (D8 / JDK21 SAFE) ====================

    private static final class LoadIconTask implements Runnable {
        private final String url;
        private final ImageView target;
        private final Map<String, Bitmap> cache;
        private final Handler main;

        LoadIconTask(String url, ImageView target, Map<String, Bitmap> cache, Handler main) {
            this.url = url;
            this.target = target;
            this.cache = cache;
            this.main = main;
        }

        @Override
        public void run() {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
                if (conn.getResponseCode() == 200) {
                    InputStream in = new BufferedInputStream(conn.getInputStream());
                    Bitmap bmp = BitmapFactory.decodeStream(in);
                    in.close();
                    if (bmp != null) {
                        cache.put(url, bmp);
                        main.post(new SetBitmapRunnable(target, url, bmp));
                    }
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }
    }

    private static final class SetBitmapRunnable implements Runnable {
        private final ImageView target;
        private final String url;
        private final Bitmap bmp;

        SetBitmapRunnable(ImageView target, String url, Bitmap bmp) {
            this.target = target;
            this.url = url;
            this.bmp = bmp;
        }

        @Override
        public void run() {
            if (url.equals(target.getTag())) {
                target.setImageBitmap(bmp);
            }
        }
    }

    private static final class StandaloneLaunchTask implements Runnable {
        private final Context ctx;
        private final LauncherStore store;
        private final LauncherStore.Profile profile;
        private final String serverAddress;
        private final LaunchReadyCallback cb;
        private final Handler main;

        StandaloneLaunchTask(Context ctx, LauncherStore store, LauncherStore.Profile profile,
                             String serverAddress, LaunchReadyCallback cb, Handler main) {
            this.ctx = ctx;
            this.store = store;
            this.profile = profile;
            this.serverAddress = serverAddress;
            this.cb = cb;
            this.main = main;
        }

        @Override
        public void run() {
            try {
                MinecraftInstaller.LaunchSpec spec = MinecraftInstaller.prepareCompleteInstallation(
                    ctx, store, profile, serverAddress, new LaunchInstallProgressBridge(cb, main)
                );
                main.post(new LaunchReadyPost(cb, spec));
            } catch (Throwable t) {
                String msg = t.getMessage();
                if (msg == null || msg.trim().isEmpty()) msg = t.getClass().getSimpleName();
                LauncherLog.append(ctx, "LAUNCH_ERROR", "StandaloneLaunchTask failed: " + t);
                main.post(new LaunchErrorPost(cb, msg));
            } finally {
                installInProgress.set(false);
            }
        }
    }

    private static final class LaunchInstallProgressBridge implements MinecraftInstaller.InstallProgress {
        private final LaunchReadyCallback cb;
        private final Handler main;
        private volatile long lastPostMs = 0L;
        private volatile int lastPct = -1;
        LaunchInstallProgressBridge(LaunchReadyCallback cb, Handler main) { this.cb = cb; this.main = main; }
        @Override public void onProgress(int pct, String stage) {
            long now = android.os.SystemClock.uptimeMillis();
            if (pct != 100 && pct > 5 && pct == lastPct && (now - lastPostMs) < 80L) return;
            if (pct != 100 && pct > 5 && (now - lastPostMs) < 50L) return;
            lastPostMs = now;
            lastPct = pct;
            main.post(new LaunchProgressPost(cb, pct, stage));
        }
    }

    private static final class LaunchProgressPost implements Runnable {
        private final LaunchReadyCallback cb;
        private final int pct;
        private final String stage;
        LaunchProgressPost(LaunchReadyCallback cb, int pct, String stage) { this.cb = cb; this.pct = pct; this.stage = stage; }
        @Override public void run() { cb.onProgress(pct, stage); }
    }

    private static final class LaunchReadyPost implements Runnable {
        private final LaunchReadyCallback cb;
        private final MinecraftInstaller.LaunchSpec spec;
        LaunchReadyPost(LaunchReadyCallback cb, MinecraftInstaller.LaunchSpec spec) { this.cb = cb; this.spec = spec; }
        @Override public void run() { cb.onReady(spec); }
    }

    private static final class LaunchErrorPost implements Runnable {
        private final LaunchReadyCallback cb;
        private final String msg;
        LaunchErrorPost(LaunchReadyCallback cb, String msg) { this.cb = cb; this.msg = msg; }
        @Override public void run() { cb.onError(msg); }
    }

    private static final class ScanInstalledModsTask implements Runnable {
        private final LauncherStore store;
        private final LauncherStore.Profile profile;
        private final InstalledModsCallback cb;
        private final Handler main;

        ScanInstalledModsTask(LauncherStore store, LauncherStore.Profile profile, InstalledModsCallback cb, Handler main) {
            this.store = store;
            this.profile = profile;
            this.cb = cb;
            this.main = main;
        }

        @Override
        public void run() {
            List<InstalledMod> out = new ArrayList<InstalledMod>();
            File modsDir = new File(store.getProfileDir(profile), "mods");
            if (!modsDir.exists()) modsDir.mkdirs();
            File[] files = modsDir.listFiles();
            if (files != null) {
                for (int i = 0; i < files.length; i++) {
                    File f = files[i];
                    if (!f.isFile()) continue;
                    String fn = f.getName();
                    boolean isJar = fn.endsWith(".jar");
                    boolean isDisabled = fn.endsWith(".jar.disabled");
                    if (!isJar && !isDisabled) continue;

                    InstalledMod m = new InstalledMod();
                    m.file = f;
                    m.fileName = fn;
                    m.sizeBytes = f.length();
                    m.enabled = isJar;
                    m.displayName = fn.replace(".jar.disabled", "").replace(".jar", "");
                    m.version = "";
                    m.description = "Fabric Mod JAR";

                    readJarMetadata(f, m);
                    out.add(m);
                }
            }
            for (int i = 1; i < out.size(); i++) {
                InstalledMod key = out.get(i);
                int j = i - 1;
                while (j >= 0 && out.get(j).displayName.compareToIgnoreCase(key.displayName) > 0) {
                    out.set(j + 1, out.get(j));
                    j--;
                }
                out.set(j + 1, key);
            }
            main.post(new InstalledModsPost(cb, out));
        }

        private static void readJarMetadata(File jarFile, InstalledMod m) {
            ZipFile zf = null;
            try {
                zf = new ZipFile(jarFile);
                ZipEntry fmj = zf.getEntry("fabric.mod.json");
                if (fmj != null) {
                    InputStream in = zf.getInputStream(fmj);
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
                    in.close();

                    JSONObject meta = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
                    String name = meta.optString("name", "");
                    if (name.length() > 0) m.displayName = name;
                    String ver = meta.optString("version", "");
                    if (ver.length() > 0) m.version = ver;
                    String desc = meta.optString("description", "");
                    if (desc.length() > 0) m.description = desc;

                    String iconPath = meta.optString("icon", "");
                    if (iconPath.length() > 0) {
                        if (iconPath.startsWith("/")) iconPath = iconPath.substring(1);
                        ZipEntry iconEntry = zf.getEntry(iconPath);
                        if (iconEntry != null) {
                            InputStream iconIn = zf.getInputStream(iconEntry);
                            m.icon = BitmapFactory.decodeStream(iconIn);
                            iconIn.close();
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (zf != null) {
                    try { zf.close(); } catch (Exception ignored) {}
                }
            }
        }
    }

    private static final class InstalledModsPost implements Runnable {
        private final InstalledModsCallback cb;
        private final List<InstalledMod> mods;
        InstalledModsPost(InstalledModsCallback cb, List<InstalledMod> mods) { this.cb = cb; this.mods = mods; }
        @Override public void run() { cb.onResult(mods); }
    }

    private static final class ProgressEvent implements Runnable {
        private final ProgressCallback cb;
        private final int pct;
        private final String stage;
        ProgressEvent(ProgressCallback cb, int pct, String stage) { this.cb = cb; this.pct = pct; this.stage = stage; }
        @Override public void run() { cb.onProgress(pct, stage); }
    }

    private static final class DoneEvent implements Runnable {
        private final ProgressCallback cb;
        private final boolean ok;
        private final String msg;
        DoneEvent(ProgressCallback cb, boolean ok, String msg) { this.cb = cb; this.ok = ok; this.msg = msg; }
        @Override public void run() { cb.onDone(ok, msg); }
    }

    private static final class ServerTask implements Runnable {
        private final String address;
        private final ServerCallback cb;
        private final Handler main;
        ServerTask(String address, ServerCallback cb, Handler main) { this.address = address; this.cb = cb; this.main = main; }
        @Override
        public void run() {
            try {
                String raw = httpGetString("https://minevex.site/api/status?address=" + URLEncoder.encode(address, "UTF-8"));
                JSONObject d = new JSONObject(raw);
                boolean online = d.optBoolean("online", false);
                JSONObject p = d.optJSONObject("players");
                int onlineCount = p != null ? p.optInt("online", 0) : 0;
                int maxCount = p != null ? p.optInt("max", 0) : 0;
                int ping = d.optInt("latency", 0);
                String motd = "Official Minevex SMP Server";
                String icon = d.optString("icon", "");
                if (!icon.startsWith("data:image/")) icon = "";
                JSONObject m = d.optJSONObject("motd");
                if (m != null && m.has("clean")) {
                    JSONArray arr = m.optJSONArray("clean");
                    if (arr != null && arr.length() > 0) motd = arr.optString(0, motd);
                }
                main.post(new ServerPost(cb, online, onlineCount, maxCount, ping, motd, icon));
            } catch (Exception e) {
                main.post(new ServerPost(cb, false, 0, 0, 0, "Could not reach server", ""));
            }
        }
    }

    private static final class ServerPost implements Runnable {
        private final ServerCallback cb;
        private final boolean online;
        private final int players;
        private final int max;
        private final int ping;
        private final String motd;
        private final String icon;
        ServerPost(ServerCallback cb, boolean online, int players, int max, int ping, String motd, String icon) {
            this.cb = cb; this.online = online; this.players = players; this.max = max; this.ping = ping; this.motd = motd; this.icon = icon;
        }
        @Override public void run() { cb.onResult(online, players, max, ping, motd, icon); }
    }

    private static final class VersionsTask implements Runnable {
        private final LauncherStore store;
        private final VersionsCallback cb;
        private final Handler main;
        VersionsTask(LauncherStore store, VersionsCallback cb, Handler main) { this.store = store; this.cb = cb; this.main = main; }
        @Override
        public void run() {
            try {
                String raw;
                try {
                    raw = httpGetJsonWithRetry(MOJANG_MANIFEST);
                    MinecraftInstaller.writeManifestCache(store, raw);
                } catch (Exception e) {
                    // Only after every retry fails do we fall back to a previously cached manifest.
                    String cached = MinecraftInstaller.readManifestCache(store);
                    if (cached == null) throw e;
                    raw = cached;
                }
                JSONArray vers = new JSONObject(raw).getJSONArray("versions");
                List<VersionItem> out = new ArrayList<VersionItem>();
                for (int i = 0; i < vers.length() && out.size() < 28; i++) {
                    JSONObject v = vers.getJSONObject(i);
                    if (!"release".equals(v.optString("type"))) continue;
                    VersionItem item = new VersionItem();
                    item.id = v.optString("id");
                    String rt = v.optString("releaseTime", "");
                    item.releaseDate = rt.length() >= 10 ? rt.substring(0, 10) : rt;
                    item.manifestUrl = v.optString("url");
                    item.installed = store.getVersionJar(item.id).exists();
                    out.add(item);
                }
                main.post(new VersionsPost(cb, out, null));
            } catch (Exception e) {
                // Reached only when all retries failed and no usable cache exists. The dialog
                // therefore never appears while retries are still in progress.
                String hint = isRetryableNetworkError(e)
                        ? "Check your connection and try again."
                        : "Try again in a moment.";
                main.post(new VersionsPost(cb, new ArrayList<VersionItem>(),
                        "Failed to fetch Mojang manifest: " + describeError(e) + ". " + hint));
            }
        }
    }

    private static final class VersionsPost implements Runnable {
        private final VersionsCallback cb;
        private final List<VersionItem> list;
        private final String err;
        VersionsPost(VersionsCallback cb, List<VersionItem> list, String err) { this.cb = cb; this.list = list; this.err = err; }
        @Override public void run() { cb.onResult(list, err); }
    }

    private static final class SearchModsTask implements Runnable {
        private final String query;
        private final String mcVersion;
        private final String projectType;
        private final int offset;
        private final ModsCallback cb;
        private final Handler main;
        private final String sort;
        SearchModsTask(String query, String mcVersion, String projectType, int offset, ModsCallback cb, Handler main) {
            this(query, mcVersion, projectType, offset, cb, main, "");
        }
        SearchModsTask(String query, String mcVersion, String projectType, int offset, ModsCallback cb, Handler main, String sort) {
            this.query = query; this.mcVersion = mcVersion; this.projectType = projectType;
            this.offset = offset; this.cb = cb; this.main = main;
            this.sort = sort != null ? sort : "";
        }
        @Override
        public void run() {
            try {
                String facets;
                if ("modpack".equals(projectType)) {
                    facets = "[[\"project_type:modpack\"],[\"categories:fabric\"],[\"versions:1.21.11\"]]";
                } else if ("resourcepack".equals(projectType)) {
                    facets = (mcVersion != null && mcVersion.length() > 0)
                        ? "[[\"project_type:resourcepack\"],[\"versions:" + mcVersion + "\"]]"
                        : "[[\"project_type:resourcepack\"]]";
                } else if ("shader".equals(projectType)) {
                    facets = (mcVersion != null && mcVersion.length() > 0)
                        ? "[[\"project_type:shader\"],[\"versions:" + mcVersion + "\"]]"
                        : "[[\"project_type:shader\"]]";
                } else {
                    facets = "[[\"project_type:mod\"],[\"categories:fabric\"],[\"versions:" + mcVersion + "\"]]";
                }
                String sortIndex = "";
                if ("downloads".equals(sort)) sortIndex = "&index=downloads";
                else if ("newest".equals(sort)) sortIndex = "&index=newest";
                else if ("updated".equals(sort)) sortIndex = "&index=updated";
                else if ("name".equals(sort)) sortIndex = "&index=name";
                String url = MODRINTH_API + "/search?query=" + URLEncoder.encode(query != null ? query.trim() : "", "UTF-8") +
                    "&limit=16&offset=" + Math.max(0, offset) + "&facets=" + URLEncoder.encode(facets, "UTF-8") + sortIndex;
                JSONObject body = new JSONObject(httpGetString(url));
                JSONArray hits = body.getJSONArray("hits");
                int total = body.optInt("total_hits", hits.length());
                List<ModItem> out = new ArrayList<ModItem>();
                for (int i = 0; i < hits.length(); i++) {
                    JSONObject h = hits.getJSONObject(i);
                    ModItem m = new ModItem();
                    m.slug = h.optString("slug");
                    m.title = h.optString("title");
                    m.author = h.optString("author", "Author");
                    m.description = h.optString("description", "");
                    m.iconUrl = h.optString("icon_url", "");
                    m.downloads = h.optLong("downloads", 0);
                    m.categories = new ArrayList<String>();
                    JSONArray cats = h.optJSONArray("categories");
                    if (cats != null) {
                        for (int ci = 0; ci < cats.length(); ci++) m.categories.add(cats.optString(ci));
                    }
                    out.add(m);
                }
                main.post(new ModsPost(cb, out, null, total));
            } catch (Exception e) {
                main.post(new ModsPost(cb, new ArrayList<ModItem>(), "Modrinth search error: " + e.getMessage(), 0));
            }
        }
    }

    private static int cfClassId(String projectType) {
        if ("modpack".equals(projectType)) return 4471;
        if ("resourcepack".equals(projectType)) return 12;
        if ("shader".equals(projectType)) return 6552;
        return 6;
    }

    private static final class SearchCurseforgeTask implements Runnable {
        private final String query;
        private final String mcVersion;
        private final String projectType;
        private final int offset;
        private final String sort;
        private final ModsCallback cb;
        private final Handler main;
        SearchCurseforgeTask(String query, String mcVersion, String projectType, int offset, String sort, ModsCallback cb, Handler main) {
            this.query = query; this.mcVersion = mcVersion; this.projectType = projectType;
            this.offset = offset; this.sort = sort != null ? sort : ""; this.cb = cb; this.main = main;
        }
        @Override public void run() {
            try {
                int sortField = "downloads".equals(sort) ? 6 : "newest".equals(sort) ? 3 : "name".equals(sort) ? 4 : 1;
                String sortOrder = "name".equals(sort) ? "asc" : "desc";
                StringBuilder u = new StringBuilder(CF_PROXY + "/mods/search?gameId=432&classId=" + cfClassId(projectType)
                    + "&index=" + Math.max(0, offset) + "&pageSize=20&searchFilter="
                    + URLEncoder.encode(query != null ? query.trim() : "", "UTF-8")
                    + "&sortField=" + sortField + "&sortOrder=" + sortOrder);
                if (mcVersion != null && mcVersion.length() > 0) {
                    u.append("&gameVersion=").append(URLEncoder.encode(mcVersion, "UTF-8"));
                }
                if ("mod".equals(projectType)) u.append("&modLoaderType=4"); // Fabric (3 is LiteLoader)
                JSONObject body = new JSONObject(httpGetString(u.toString()));
                JSONArray hits = body.optJSONArray("data");
                if (hits == null) hits = new JSONArray();
                int total = body.optJSONObject("pagination") != null
                    ? body.optJSONObject("pagination").optInt("totalCount", hits.length()) : hits.length();
                List<ModItem> out = new ArrayList<ModItem>();
                for (int i = 0; i < hits.length(); i++) {
                    JSONObject h = hits.getJSONObject(i);
                    long id = h.optLong("id", 0);
                    if (id <= 0) continue;
                    ModItem m = new ModItem();
                    m.slug = "cf:" + id;
                    m.title = h.optString("name");
                    m.description = h.optString("summary", "");
                    m.downloads = h.optLong("downloadCount", 0);
                    JSONObject logo = h.optJSONObject("logo");
                    m.iconUrl = logo != null ? logo.optString("thumbnailUrl", "") : "";
                    m.author = "Author";
                    JSONArray authors = h.optJSONArray("authors");
                    if (authors != null && authors.length() > 0) {
                        m.author = authors.getJSONObject(0).optString("name", "Author");
                    }
                    m.categories = new ArrayList<String>();
                    JSONArray cats = h.optJSONArray("categories");
                    if (cats != null) {
                        for (int ci = 0; ci < cats.length(); ci++) {
                            String cn = cats.getJSONObject(ci).optString("name", "");
                            if (!cn.isEmpty()) m.categories.add(cn.toLowerCase(java.util.Locale.US));
                        }
                    }
                    out.add(m);
                }
                main.post(new ModsPost(cb, out, null, total));
            } catch (Exception e) {
                String msg = e.getMessage() != null && e.getMessage().contains("HTTP 503")
                    ? "CurseForge is not configured on the server yet. Use Modrinth for now."
                    : "CurseForge search error: " + describeError(e);
                main.post(new ModsPost(cb, new ArrayList<ModItem>(), msg, 0));
            }
        }
    }

    private static boolean cfHashMatches(File f, JSONArray hashes) throws Exception {
        if (hashes == null || hashes.length() == 0) return true;
        boolean anyRecognized = false;
        for (int i = 0; i < hashes.length(); i++) {
            JSONObject h = hashes.getJSONObject(i);
            String value = h.optString("value", "").trim();
            String algo = value.length() == 40 ? "SHA-1" : value.length() == 32 ? "MD5" : "";
            if (algo.isEmpty()) continue;
            anyRecognized = true;
            java.security.MessageDigest md = java.security.MessageDigest.getInstance(algo);
            java.io.InputStream in = new java.io.FileInputStream(f);
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
            } finally { in.close(); }
            StringBuilder hex = new StringBuilder();
            for (byte b : md.digest()) hex.append(String.format("%02x", b));
            if (hex.toString().equalsIgnoreCase(value)) return true;
        }
        return !anyRecognized;
    }

    /**
     * Downloads one compatible CurseForge file with the same safety rules as
     * Modrinth installs: exact MC version (+ Fabric loader for mods) match,
     * duplicate filename skip, hash verification when the file carries one.
     * Returns the installed filename, or null when it was already present.
     */
    private static String installCurseforgeSingle(LauncherStore store, LauncherStore.Profile profile, long modId,
                                                  File destDir, boolean needLoader,
                                                  java.util.Set<Long> visited, List<String> installed,
                                                  ProgressCallback cb, Handler main, int depth) throws Exception {
        if (depth > 8 || modId <= 0 || !visited.add(modId)) return null;
        JSONObject body = new JSONObject(httpGetString(CF_PROXY + "/mods/" + modId + "/files?index=0&pageSize=50"));
        JSONArray files = body.optJSONArray("data");
        if (files == null) files = new JSONArray();
        JSONObject chosen = null;
        String chosenDate = "";
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.getJSONObject(i);
            JSONArray gvs = f.optJSONArray("gameVersions");
            if (gvs == null) continue;
            boolean versionOk = false;
            boolean loaderOk = !needLoader;
            for (int j = 0; j < gvs.length(); j++) {
                String gv = gvs.optString(j);
                if (gv.equalsIgnoreCase(profile.mcVersion)) versionOk = true;
                if (gv.equalsIgnoreCase("Fabric")) loaderOk = true;
            }
            if (!versionOk || !loaderOk) continue;
            String date = f.optString("fileDate", "");
            if (chosen == null || date.compareTo(chosenDate) > 0) {
                chosen = f;
                chosenDate = date;
            }
        }
        if (chosen == null) {
            throw new Exception("No CurseForge build for MC " + profile.mcVersion
                + (needLoader ? " on Fabric" : "") + " (incompatible version or loader).");
        }
        String rawName = chosen.optString("fileName", "").trim();
        String base = rawName.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        String fileName = base.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (fileName.isEmpty()) throw new Exception("CurseForge file has no usable filename.");
        if (!destDir.exists()) destDir.mkdirs();
        File dest = new File(destDir, fileName);
        if (dest.exists()) return null;
        String dlUrl = chosen.optString("downloadUrl", "").trim();
        if (dlUrl.isEmpty()) {
            throw new Exception("This CurseForge file has no download URL. Download it from curseforge.com instead.");
        }
        httpDownloadFile(dlUrl, dest, cb, main, 25, 65, "Downloading " + fileName + "...");
        if (!cfHashMatches(dest, chosen.optJSONArray("hashes"))) {
            dest.delete();
            throw new Exception("Hash verification failed for " + fileName + " (corrupt download). Nothing was kept.");
        }
        // Verified new build supersedes older jars of the same mod (see
        // MinecraftInstaller.retireSupersededModJars). No-op for packs.
        MinecraftInstaller.retireSupersededModJars(destDir, dest);
        installed.add(fileName);
        if (needLoader) {
            JSONArray deps = chosen.optJSONArray("dependencies");
            if (deps != null) {
                for (int i = 0; i < deps.length(); i++) {
                    JSONObject dep = deps.getJSONObject(i);
                    if (dep.optInt("relationType", 0) == 3) {
                        try {
                            installCurseforgeSingle(store, profile, dep.optLong("modId", 0), destDir, true, visited, installed, cb, main, depth + 1);
                        } catch (Exception ignored) {
                            // A missing optional-looking dep must not fail a good install.
                        }
                    }
                }
            }
        }
        return fileName;
    }

    private static long parseCfSlug(String slug) {
        try { return Long.parseLong(slug.substring(3).trim()); } catch (Exception e) { return 0; }
    }

    private static final class InstallModpackTask implements Runnable {
        private final Context ctx;
        private final LauncherStore store;
        private final String slug;
        private final String displayName;
        private final String iconId;
        private final ModpackCallback cb;
        private final Handler main;

        InstallModpackTask(Context ctx, LauncherStore store, String slug, String displayName,
                           String iconId, ModpackCallback cb, Handler main) {
            this.ctx = ctx; this.store = store; this.slug = slug;
            this.displayName = displayName; this.iconId = iconId; this.cb = cb; this.main = main;
        }

        @Override
        public void run() {
            try {
                if (slug.startsWith("cf:")) {
                    main.post(new PackDonePost(cb, false, null,
                        "CurseForge modpacks: use Modrinth packs here, or download the pack zip from CurseForge and install it via Import Hub."));
                    return;
                }
                ModpackInstaller.PackInstallResult res = ModpackInstaller.installModrinthModpack(
                    ctx, store, slug, displayName, iconId, new PackProgBridge(cb, main)
                );
                main.post(new PackDonePost(cb, true, res, "Installed " + res.profile.name + " (" + res.filesDownloaded + " mods)"));
            } catch (Exception e) {
                main.post(new PackDonePost(cb, false, null, e.getMessage() != null ? e.getMessage() : e.toString()));
            }
        }
    }

    private static final class PackProgBridge implements ModpackInstaller.PackProgress {
        private final ModpackCallback cb;
        private final Handler main;
        PackProgBridge(ModpackCallback cb, Handler main) { this.cb = cb; this.main = main; }
        @Override public void onProgress(int pct, String stage) { main.post(new PackProgPost(cb, pct, stage)); }
    }

    private static final class PackProgPost implements Runnable {
        private final ModpackCallback cb;
        private final int pct;
        private final String stage;
        PackProgPost(ModpackCallback cb, int pct, String stage) { this.cb = cb; this.pct = pct; this.stage = stage; }
        @Override public void run() { cb.onProgress(pct, stage); }
    }

    private static final class PackDonePost implements Runnable {
        private final ModpackCallback cb;
        private final boolean ok;
        private final ModpackInstaller.PackInstallResult res;
        private final String msg;
        PackDonePost(ModpackCallback cb, boolean ok, ModpackInstaller.PackInstallResult res, String msg) {
            this.cb = cb; this.ok = ok; this.res = res; this.msg = msg;
        }
        @Override public void run() { cb.onDone(ok, res, msg); }
    }

    private static final class ModsPost implements Runnable {
        private final ModsCallback cb;
        private final List<ModItem> list;
        private final String err;
        private final int totalHits;
        ModsPost(ModsCallback cb, List<ModItem> list, String err, int totalHits) {
            this.cb = cb; this.list = list; this.err = err; this.totalHits = totalHits;
        }
        @Override public void run() { cb.onResult(list, err, totalHits); }
    }

    private static final class InstallModTask implements Runnable {
        private final LauncherStore store;
        private final LauncherStore.Profile profile;
        private final String slug;
        private final ProgressCallback cb;
        private final Handler main;
        InstallModTask(LauncherStore store, LauncherStore.Profile profile, String slug, ProgressCallback cb, Handler main) {
            this.store = store; this.profile = profile; this.slug = slug; this.cb = cb; this.main = main;
        }
        @Override
        public void run() {
            try {
                LauncherLog.append(store.getContext(), "MODSYNC", "install start slug=" + slug + " mc=" + profile.mcVersion);
                main.post(new ProgressEvent(cb, 20, "Resolving " + slug + " + required dependencies for MC " + profile.mcVersion + "..."));
                File profileDir = store.getProfileDir(profile);
                MinecraftInstaller.unrecordDeletedMod(profileDir, slug);
                File modsDir = new File(profileDir, "mods");
                if (!modsDir.exists()) modsDir.mkdirs();
                if (slug.startsWith("cf:")) {
                    List<String> cfInstalled = new ArrayList<String>();
                    String cfFile = installCurseforgeSingle(store, profile, parseCfSlug(slug), modsDir, true,
                            new java.util.HashSet<Long>(), cfInstalled, cb, main, 0);
                    if (cfFile == null) {
                        LauncherLog.append(store.getContext(), "MODSYNC", "install cf already-present slug=" + slug);
                        main.post(new ProgressEvent(cb, 100, slug + " is already installed"));
                        main.post(new DoneEvent(cb, true, slug + " is already installed."));
                        return;
                    }
                    MinecraftInstaller.resolveMissingFabricDependencies(store.getContext(), modsDir, profile.mcVersion, null);
                    int depCount = Math.max(0, cfInstalled.size() - 1);
                    String cfMsg = depCount > 0
                            ? "Installed " + cfFile + " + " + depCount + " required " + (depCount == 1 ? "dependency" : "dependencies")
                            : "Installed " + cfFile;
                    LauncherLog.append(store.getContext(), "MODSYNC", "installed cf:" + slug + " files=" + cfInstalled);
                    main.post(new ProgressEvent(cb, 100, cfMsg));
                    main.post(new DoneEvent(cb, true, cfMsg));
                    return;
                }
                List<String> installed = MinecraftInstaller.installFabricModWithDeps(modsDir, profile.mcVersion, slug);
                if (installed.isEmpty()) {
                    // Check if already installed or no compatible MC build exists
                    String url = MODRINTH_API + "/project/" + URLEncoder.encode(slug, "UTF-8") +
                        "/version?game_versions=" + URLEncoder.encode("[\"" + profile.mcVersion + "\"]", "UTF-8") +
                        "&loaders=" + URLEncoder.encode("[\"fabric\"]", "UTF-8");
                    JSONArray vers = new JSONArray(httpGetString(url));
                    if (vers.length() == 0) {
                        LauncherLog.append(store.getContext(), "MODSYNC", "install FAILED no-build slug=" + slug + " mc=" + profile.mcVersion);
                        main.post(new DoneEvent(cb, false, "No Fabric " + profile.mcVersion + " build found for " + slug));
                        return;
                    }
                    LauncherLog.append(store.getContext(), "MODSYNC", "install already-up-to-date slug=" + slug);
                    main.post(new ProgressEvent(cb, 100, slug + " is already up to date"));
                    main.post(new DoneEvent(cb, true, slug + " and its dependencies are already installed."));
                    return;
                }
                // Run fast dependency check in case fabric.mod.json declares a dep omitted from Modrinth metadata
                MinecraftInstaller.resolveMissingFabricDependencies(store.getContext(), modsDir, profile.mcVersion, null);
                String rootFile = installed.get(installed.size() - 1);
                int depCount = Math.max(0, installed.size() - 1);
                String msg = depCount > 0
                    ? "Installed " + rootFile + " + " + depCount + " required " + (depCount == 1 ? "dependency" : "dependencies")
                    : "Installed " + rootFile;
                LauncherLog.append(store.getContext(), "MODSYNC", "installed slug=" + slug + " files=" + installed);
                main.post(new ProgressEvent(cb, 100, msg));
                main.post(new DoneEvent(cb, true, msg));
            } catch (Exception e) {
                LauncherLog.append(store.getContext(), "MODSYNC", "install FAILED slug=" + slug + " err=" + e.getMessage());
                main.post(new DoneEvent(cb, false, "Mod install failed: " + e.getMessage()));
            }
        }
    }

    private static final class InstallResourcePackTask implements Runnable {
        private final LauncherStore store;
        private final LauncherStore.Profile profile;
        private final String slug;
        private final ProgressCallback cb;
        private final Handler main;
        InstallResourcePackTask(LauncherStore store, LauncherStore.Profile profile, String slug, ProgressCallback cb, Handler main) {
            this.store = store; this.profile = profile; this.slug = slug; this.cb = cb; this.main = main;
        }
        @Override
        public void run() {
            try {
                main.post(new ProgressEvent(cb, 15, "Resolving texture pack " + slug + " for MC " + profile.mcVersion + "..."));
                if (slug.startsWith("cf:")) {
                    File rpDirCf = new File(store.getProfileDir(profile), "resourcepacks");
                    if (!rpDirCf.exists()) rpDirCf.mkdirs();
                    List<String> cfInstalled = new ArrayList<String>();
                    String cfFile = installCurseforgeSingle(store, profile, parseCfSlug(slug), rpDirCf, false,
                            new java.util.HashSet<Long>(), cfInstalled, cb, main, 0);
                    if (cfFile == null) {
                        main.post(new DoneEvent(cb, true, "Texture pack is already installed."));
                        return;
                    }
                    main.post(new ProgressEvent(cb, 100, "Installed texture pack " + cfFile));
                    main.post(new DoneEvent(cb, true, "Installed texture pack " + cfFile + " into resourcepacks/"));
                    return;
                }
                String url = MODRINTH_API + "/project/" + URLEncoder.encode(slug, "UTF-8") +
                    "/version?game_versions=" + URLEncoder.encode("[\"" + profile.mcVersion + "\"]", "UTF-8");
                JSONArray vers = new JSONArray(httpGetString(url));
                if (vers.length() == 0) {
                    // Fallback to latest available version if exact minor MC version isn't tagged yet
                    vers = new JSONArray(httpGetString(MODRINTH_API + "/project/" + URLEncoder.encode(slug, "UTF-8") + "/version"));
                }
                if (vers.length() == 0) {
                    main.post(new DoneEvent(cb, false, "No downloadable texture pack version found for " + slug));
                    return;
                }
                JSONObject primary = vers.getJSONObject(0).getJSONArray("files").getJSONObject(0);
                String fileName = primary.getString("filename");
                String dlUrl = primary.getString("url");
                File rpDir = new File(store.getProfileDir(profile), "resourcepacks");
                if (!rpDir.exists()) rpDir.mkdirs();
                File dest = new File(rpDir, fileName);
                long bytes = httpDownloadFile(dlUrl, dest, cb, main, 25, 70, "Downloading texture pack " + fileName + "...");
                main.post(new ProgressEvent(cb, 100, "Installed texture pack " + fileName));
                main.post(new DoneEvent(cb, true, "Installed texture pack " + fileName + " (" + formatFileSize(bytes) + ") into resourcepacks/"));
            } catch (Exception e) {
                main.post(new DoneEvent(cb, false, "Texture pack install failed: " + e.getMessage()));
            }
        }
    }

    /** True when the mods folder contains a jar whose name includes {@code needle}. */
    private static boolean modsContain(File modsDir, String needle) {
        File[] files = modsDir != null ? modsDir.listFiles() : null;
        if (files == null) return false;
        for (int i = 0; i < files.length; i++) {
            String n = files[i].getName().toLowerCase(java.util.Locale.US);
            if (n.endsWith(".jar") && n.contains(needle)) return true;
        }
        return false;
    }

    /** Returns null when the pack is a safe shader zip, otherwise the rejection reason. */
    private static String validateShaderZip(File f) {
        java.util.zip.ZipFile zf = null;
        try {
            zf = new java.util.zip.ZipFile(f);
            boolean hasShaders = false;
            int count = 0;
            java.util.Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                java.util.zip.ZipEntry e = en.nextElement();
                String n = e.getName().replace('\\', '/');
                if (n.startsWith("/") || n.contains("../") || n.matches("^[A-Za-z]:.*")) {
                    return "unsafe path " + n;
                }
                String lower = n.toLowerCase(java.util.Locale.US);
                if (lower.startsWith("shaders/") || lower.contains("/shaders/")) hasShaders = true;
                if (++count > 20000) return "too many entries";
            }
            if (!hasShaders) return "no shaders/ folder";
            return null;
        } catch (Exception e) {
            return "corrupt zip (" + e.getMessage() + ")";
        } finally {
            if (zf != null) try { zf.close(); } catch (Throwable ignored) {}
        }
    }

    /**
     * Downloads a shader pack for the exact active MC version, validates the zip, backs up any
     * existing file, and warns when Iris/Sodium is missing. It never installs an incompatible
     * version: if no release lists this MC version, nothing is written.
     */
    private static final class InstallShaderTask implements Runnable {
        private final LauncherStore store;
        private final LauncherStore.Profile profile;
        private final String slug;
        private final ProgressCallback cb;
        private final Handler main;
        InstallShaderTask(LauncherStore store, LauncherStore.Profile profile, String slug, ProgressCallback cb, Handler main) {
            this.store = store; this.profile = profile; this.slug = slug; this.cb = cb; this.main = main;
        }
        @Override
        public void run() {
            try {
                main.post(new ProgressEvent(cb, 10, "Checking shader versions for MC " + profile.mcVersion + "..."));
                if (slug.startsWith("cf:")) {
                    File spDirCf = new File(store.getProfileDir(profile), "shaderpacks");
                    if (!spDirCf.exists()) spDirCf.mkdirs();
                    List<String> cfInstalled = new ArrayList<String>();
                    String cfFile = installCurseforgeSingle(store, profile, parseCfSlug(slug), spDirCf, false,
                            new java.util.HashSet<Long>(), cfInstalled, cb, main, 0);
                    if (cfFile == null) {
                        main.post(new DoneEvent(cb, true, "Shader pack is already installed."));
                        return;
                    }
                    String problem = validateShaderZip(new File(spDirCf, cfFile));
                    if (problem != null) {
                        new File(spDirCf, cfFile).delete();
                        main.post(new DoneEvent(cb, false, "Shader pack rejected (" + problem + "). Nothing was changed."));
                        return;
                    }
                    main.post(new ProgressEvent(cb, 100, "Installed shader " + cfFile));
                    main.post(new DoneEvent(cb, true, "Installed shader " + cfFile + " into shaderpacks/"));
                    return;
                }
                JSONArray vers = new JSONArray(httpGetString(
                        MODRINTH_API + "/project/" + URLEncoder.encode(slug, "UTF-8") + "/version"));
                JSONObject chosen = null;
                for (int i = 0; i < vers.length(); i++) {
                    JSONObject v = vers.getJSONObject(i);
                    JSONArray gv = v.optJSONArray("game_versions");
                    if (gv == null) continue;
                    for (int j = 0; j < gv.length(); j++) {
                        if (profile.mcVersion.equals(gv.optString(j))) { chosen = v; break; }
                    }
                    if (chosen != null) break;
                }
                if (chosen == null) {
                    main.post(new DoneEvent(cb, false,
                            "No version of this shader supports MC " + profile.mcVersion + ". Nothing was installed."));
                    return;
                }
                JSONArray files = chosen.optJSONArray("files");
                if (files == null || files.length() == 0) {
                    main.post(new DoneEvent(cb, false, "Shader release has no downloadable file."));
                    return;
                }
                JSONObject primary = files.getJSONObject(0);
                for (int i = 0; i < files.length(); i++) {
                    JSONObject f = files.getJSONObject(i);
                    if (f.optBoolean("primary", false)) { primary = f; break; }
                }
                String fileName = primary.getString("filename");
                String dlUrl = primary.getString("url");
                File spDir = new File(store.getProfileDir(profile), "shaderpacks");
                if (!spDir.exists()) spDir.mkdirs();
                File tmp = new File(spDir, fileName + ".part");
                if (tmp.exists()) tmp.delete();
                httpDownloadFile(dlUrl, tmp, cb, main, 20, 75, "Downloading shader " + fileName + "...");

                String problem = validateShaderZip(tmp);
                if (problem != null) {
                    tmp.delete();
                    main.post(new DoneEvent(cb, false, "Shader pack rejected (" + problem + "). Nothing was changed."));
                    return;
                }
                File dest = new File(spDir, fileName);
                File backup = new File(spDir, fileName + ".bak");
                if (dest.exists()) {
                    backup.delete();
                    if (!dest.renameTo(backup)) {
                        tmp.delete();
                        main.post(new DoneEvent(cb, false, "Could not back up the existing shader. Nothing was changed."));
                        return;
                    }
                }
                if (!tmp.renameTo(dest)) {
                    tmp.delete();
                    if (backup.exists()) backup.renameTo(dest);
                    main.post(new DoneEvent(cb, false, "Could not move the shader into shaderpacks/."));
                    return;
                }
                File modsDir = new File(store.getProfileDir(profile), "mods");
                StringBuilder warning = new StringBuilder();
                if (!modsContain(modsDir, "iris")) warning.append(" Iris is not installed, so shaders will not load yet.");
                if (!modsContain(modsDir, "sodium")) warning.append(" Sodium is recommended for Iris.");
                main.post(new ProgressEvent(cb, 100, "Installed shader " + fileName));
                main.post(new DoneEvent(cb, true, "Installed " + fileName + " into shaderpacks/."
                        + warning));
            } catch (Exception e) {
                main.post(new DoneEvent(cb, false, "Shader install failed: " + e.getMessage()));
            }
        }
    }

    private static final class SyncProgressBridge implements MinecraftInstaller.InstallProgress {
        private final ProgressCallback cb;
        private final Handler main;
        SyncProgressBridge(ProgressCallback cb, Handler main) { this.cb = cb; this.main = main; }
        @Override public void onProgress(int pct, String stage) { main.post(new ProgressEvent(cb, pct, stage)); }
    }

    private static final class SyncStackTask implements Runnable {
        private final LauncherStore store;
        private final LauncherStore.Profile profile;
        private final ProgressCallback cb;
        private final Handler main;
        SyncStackTask(LauncherStore store, LauncherStore.Profile profile, ProgressCallback cb, Handler main) {
            this.store = store; this.profile = profile; this.cb = cb; this.main = main;
        }
        @Override public void run() {
            try {
                LauncherLog.append(store.getContext(), "MODSYNC", "stack sync start profile=" + profile.name + " mc=" + profile.mcVersion);
                MinecraftInstaller.syncMinevexOptimizationStack(store, profile, new SyncProgressBridge(cb, main));
                LauncherLog.append(store.getContext(), "MODSYNC", "stack sync done profile=" + profile.name);
                main.post(new DoneEvent(cb, true, "Minevex Client and optimization stack are ready."));
            } catch (Exception e) {
                main.post(new DoneEvent(cb, false, e.getMessage() != null ? e.getMessage() : "Sync failed."));
            }
        }
    }

    private static final class CheckUpdateTask implements Runnable {
        private final UpdateCallback cb;
        private final Handler main;
        CheckUpdateTask(UpdateCallback cb, Handler main) { this.cb = cb; this.main = main; }
        @Override
        public void run() {
            try {
                String raw = httpGetString("https://minevex.site/api/client/mobile/updates?current=" + LauncherStore.APP_VERSION);
                JSONObject root = new JSONObject(raw);
                JSONObject lat = root.optJSONObject("latest");
                UpdatePayload p = new UpdatePayload();
                p.latestVersion = root.optString("latestVersion", LauncherStore.APP_VERSION);
                p.updateAvailable = root.optBoolean("updateAvailable", false)
                        || UpdateNotificationService.isVersionNewer(p.latestVersion, LauncherStore.APP_VERSION);
                p.changes = new ArrayList<String>();
                if (lat != null) {
                    p.date = lat.optString("date", "");
                    p.title = lat.optString("title", "Minevex Launcher Update");
                    p.summary = lat.optString("summary", "");
                    p.downloadUrl = lat.optString("downloadUrl", "");
                    p.sizeBytes = lat.optLong("sizeBytes", 0);
                    p.sha256 = lat.optString("sha256", "");
                    JSONArray ch = lat.optJSONArray("changes");
                    if (ch != null) {
                        for (int i = 0; i < ch.length(); i++) {
                            JSONObject item = ch.getJSONObject(i);
                            p.changes.add("[" + item.optString("category", "Updated") + "] " + item.optString("text", ""));
                        }
                    }
                }
                LauncherLog.append(null, "UPDATE", "check ok latest=" + p.latestVersion + " available=" + p.updateAvailable + " current=" + LauncherStore.APP_VERSION);
                main.post(new UpdatePost(cb, p, null));
            } catch (Exception e) {
                LauncherLog.append(null, "UPDATE", "check FAILED err=" + e.getMessage());
                main.post(new UpdatePost(cb, null, "Could not connect to minevex.site"));
            }
        }
    }

    private static final class UpdatePost implements Runnable {
        private final UpdateCallback cb;
        private final UpdatePayload payload;
        private final String err;
        UpdatePost(UpdateCallback cb, UpdatePayload payload, String err) { this.cb = cb; this.payload = payload; this.err = err; }
        @Override public void run() { cb.onResult(payload, err); }
    }
}
