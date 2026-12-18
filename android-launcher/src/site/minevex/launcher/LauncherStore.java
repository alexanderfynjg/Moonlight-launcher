package site.minevex.launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class LauncherStore {
    public static final String APP_VERSION = "2.2.200";
    private static final String PREFS = "minevex_launcher_v1";
    private static final String STATE_FILE = "minevex_launcher_state.json";
    private static final String STATE_BAK = "minevex_launcher_state.json.bak";

    // Renderer ids shared with MinecraftInstaller and JREUtils.
    public static final String RENDERER_AUTO = "auto";
    public static final String RENDERER_MOBILEGLUES = "mobileglues";
    public static final String RENDERER_LTW = "opengles3_ltw";
    public static final String RENDERER_GL4ES = "opengles2";
    public static final String RENDERER_ZINK = "vulkan_zink";

    // Tuned mobile G1GC baseline for ultra-low GC pauses & max FPS on ARM64.
    public static final String JVM_UNIVERSAL =
        "-XX:+UnlockExperimentalVMOptions -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=40 " +
        "-XX:+DisableExplicitGC -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 " +
        "-XX:G1ReservePercent=15 -XX:InitiatingHeapOccupancyPercent=25 " +
        "-XX:G1MixedGCCountTarget=4 -XX:G1HeapWastePercent=5 -XX:SurvivorRatio=32 -XX:MaxTenuringThreshold=1 " +
        "-XX:+PerfDisableSharedMem -XX:G1HeapRegionSize=8M -Djava.net.preferIPv4Stack=true";

    public static final String JVM_LOW_END =
        "-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=80 " +
        "-XX:+DisableExplicitGC -XX:G1ReservePercent=10 -XX:InitiatingHeapOccupancyPercent=35 " +
        "-XX:G1MixedGCCountTarget=4 -XX:G1HeapWastePercent=5 -XX:+PerfDisableSharedMem " +
        "-XX:MinHeapFreeRatio=20 -XX:MaxHeapFreeRatio=40 -Djava.net.preferIPv4Stack=true";

    public static final class Profile {
        public String id;
        public String name;
        public String mcVersion;
        public String loader;
        public String preset;
        public String icon;

        public Profile(String id, String name, String mcVersion, String loader, String preset) {
            this(id, name, mcVersion, loader, preset, "grass");
        }

        public Profile(String id, String name, String mcVersion, String loader, String preset, String icon) {
            this.id = id;
            this.name = name;
            this.mcVersion = mcVersion;
            this.loader = loader;
            this.preset = preset;
            this.icon = icon != null && icon.length() > 0 ? icon : "grass";
        }
    }

    public static final class Account {
        public String id;
        public String username;
        public String type; // "microsoft" or "offline"
        public String uuid;
        public String accessToken;
        public String refreshToken;
        public long tokenExpiresAt;

        public Account(String id, String username, String type, String uuid, String accessToken) {
            this(id, username, type, uuid, accessToken, "", 0L);
        }

        public Account(String id, String username, String type, String uuid, String accessToken,
                       String refreshToken, long tokenExpiresAt) {
            this.id = id;
            this.username = username;
            this.type = "microsoft".equals(type) ? "microsoft" : ("elyby".equals(type) ? "elyby" : "offline");
            this.uuid = uuid;
            this.accessToken = accessToken != null ? accessToken : "0";
            this.refreshToken = refreshToken != null ? refreshToken : "";
            this.tokenExpiresAt = tokenExpiresAt;
        }
    }

    public static final class HardwareInfo {
        public String deviceName;
        public String androidVersion;
        public int cpuCores;
        public long totalRamMb;
        public long availRamMb;
        public int recommendedHeapMb;
        public int maxSafeHeapMb;
    }

    private final Context ctx;
    private final SharedPreferences prefs;

    public LauncherStore(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        // Storage hardening: a corrupt mirror/prefs problem must never crash-loop
        // startup. Each stage is isolated; defaults fill in at the end if needed.
        try { restoreStateFromDiskIfNeeded(); } catch (Throwable ignored) {}
        try { ensureDefaults(); } catch (Throwable ignored) {}
        try { reattachOrphanedProfileDirs(); } catch (Throwable ignored) {}
        try { enforceSupportedMcVersion(); } catch (Throwable ignored) {}
    }

    public static boolean isSupportedMcVersion(String v) {
        return "1.21.11".equals(v) || "26.3".equals(v) || "1.21.1".equals(v);
    }

    private void ensureDefaults() {
        boolean changed = false;
        if (!prefs.contains("profiles") || "[]".equals(prefs.getString("profiles", "[]").trim())) {
            List<Profile> defs = new ArrayList<Profile>();
            defs.add(new Profile("pvp-1-21-11", "Minevex PvP", "1.21.11", "fabric", "competitive", "sword"));
            defs.add(new Profile("pvp-26-3", "Minevex 26.3", "26.3", "fabric", "competitive", "sword"));
            defs.add(new Profile("pvp-1-21-1", "Minevex 1.21.1", "1.21.1", "fabric", "competitive", "sword"));
            defs.add(new Profile("vanilla-1-21-11", "Clean Vanilla", "1.21.11", "vanilla", "balanced", "command"));
            saveProfiles(defs);
            prefs.edit().putString("active_profile", "pvp-1-21-11").commit();
            changed = true;
        }
        if (!prefs.contains("accounts_v2") || "[]".equals(prefs.getString("accounts_v2", "[]").trim())) {
            String legacyName = prefs.getString("username", "MinevexPlayer");
            List<Account> accs = new ArrayList<Account>();
            String uuid = getOfflineUuid(legacyName);
            accs.add(new Account("offline_default", legacyName, "offline", uuid, "0"));
            saveAccounts(accs);
            prefs.edit().putString("active_account_id", "offline_default").commit();
            changed = true;
        }
        if (!prefs.contains("username")) {
            prefs.edit().putString("username", "MinevexPlayer").commit();
            changed = true;
        }
        HardwareInfo hw = getHardwareInfo();
        if (!prefs.contains("heap_mb")) {
            prefs.edit().putInt("heap_mb", hw.recommendedHeapMb).commit();
            changed = true;
        } else if (hw.totalRamMb >= 6000 && prefs.getInt("heap_mb", 1024) <= 1024 && !prefs.getBoolean("heap_upgraded_v2", false)) {
            prefs.edit().putInt("heap_mb", Math.min(1536, hw.maxSafeHeapMb)).putBoolean("heap_upgraded_v2", true).commit();
            changed = true;
        }
        // One-time raise to the new heap tiers, but only for users still sitting on an
        // old tier value (custom sizes above the old recommendation are left untouched).
        if (!prefs.getBoolean("heap_tier_v2", false)) {
            int cur = prefs.getInt("heap_mb", hw.recommendedHeapMb);
            int oldRec = hw.totalRamMb <= 3400 ? 768
                    : hw.totalRamMb <= 4800 ? 1024
                    : hw.totalRamMb <= 6800 ? 1536 : 2048;
            boolean raised = false;
            if (cur == oldRec && hw.recommendedHeapMb > cur) {
                prefs.edit().putInt("heap_mb", hw.recommendedHeapMb).putBoolean("heap_tier_v2", true).apply();
                raised = true;
            } else {
                prefs.edit().putBoolean("heap_tier_v2", true).apply();
            }
            if (raised) changed = true;
        }
        if (!prefs.contains("jvm_args")) {
            prefs.edit().putString("jvm_args", JVM_UNIVERSAL).commit();
            changed = true;
        }
        // One-time migration to Direct-Scanout SurfaceView (async_surface_v2=false) to fix
        // devices stuck at 60 FPS under TextureView HWUI Choreographer compositing.
        // Users who need TikTok Live / external capture can still toggle TextureView ON in Settings.
        if (!prefs.contains("direct_surface_fps_v131")) {
            prefs.edit()
                .putBoolean("async_surface_v2", false)
                .putBoolean("capture_surface_migrated_v75", true)
                .putBoolean("direct_surface_fps_v131", true)
                .commit();
            CrossProcessFlags.setBoolean(ctx, CrossProcessFlags.KEY_CAPTURE_SURFACE, false);
            changed = true;
        }
        // One time performance migration. An 80% render buffer on a phone GPU was measured at
        // 20 FPS. Cap existing installs at 65% once; users can still raise it afterwards.
        if (!prefs.contains("render_scale_perf_migrated_v81")) {
            int current = prefs.getInt("render_scale_v4", 80);
            prefs.edit()
                .putInt("render_scale_v4", Math.min(current, 65))
                .putBoolean("render_scale_perf_migrated_v81", true)
                .commit();
            changed = true;
        }
        // Keep user's saved mouse move scale & cursor size intact (including 30-40%) across restarts & updates.
        if (!prefs.contains("mouse_scale_default_v85")) {
            prefs.edit().putBoolean("mouse_scale_default_v85", true).commit();
        }
        if (changed) persistStateToDisk();
    }

    /** True when a stored JSON array string is missing/empty or no longer parses (torn write). */
    private static boolean isBrokenJsonArray(String s) {
        if (s == null) return true;
        String t = s.trim();
        if (t.isEmpty() || "[]".equals(t)) return true;
        try {
            return t.length() <= 2 || new org.json.JSONArray(t).length() == 0;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private File[] getStateMirrorFiles() {
        File ext = ctx.getExternalFilesDir(null);
        if (ext != null) {
            File extMc = new File(ext, ".minecraft");
            return new File[] {
                new File(extMc, STATE_FILE),
                new File(extMc, STATE_BAK),
                new File(ctx.getFilesDir(), STATE_FILE),
                new File(ctx.getFilesDir(), STATE_BAK)
            };
        }
        return new File[] {
            new File(ctx.getFilesDir(), STATE_FILE),
            new File(ctx.getFilesDir(), STATE_BAK)
        };
    }

    private static JSONObject readStateFile(File f) {
        if (f == null || !f.isFile() || f.length() < 4 || f.length() > 2 * 1024 * 1024) return null;
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(f);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) > 0) baos.write(buf, 0, n);
            JSONObject obj = new JSONObject(new String(baos.toByteArray(), StandardCharsets.UTF_8));
            if (obj.has("profiles") || obj.has("accounts_v2")) return obj;
        } catch (Throwable ignored) {
        } finally {
            if (fis != null) try { fis.close(); } catch (Throwable ignored) {}
        }
        return null;
    }

    private static void writeStateAtomic(File target, File bak, byte[] bytes) {
        if (target == null || bytes == null || bytes.length < 2) return;
        try {
            File dir = target.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            if (target.isFile() && target.length() > 4 && bak != null) {
                File bakTmp = new File(dir, bak.getName() + ".tmp");
                FileInputStream in = null;
                FileOutputStream out = null;
                try {
                    in = new FileInputStream(target);
                    out = new FileOutputStream(bakTmp);
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    out.flush();
                    try { out.getFD().sync(); } catch (Throwable ignored) {}
                } finally {
                    if (in != null) try { in.close(); } catch (Throwable ignored) {}
                    if (out != null) try { out.close(); } catch (Throwable ignored) {}
                }
                if (bak.exists()) bak.delete();
                bakTmp.renameTo(bak);
            }
            File tmp = new File(dir, target.getName() + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            try {
                fos.write(bytes);
                fos.flush();
                try { fos.getFD().sync(); } catch (Throwable ignored) {}
            } finally {
                try { fos.close(); } catch (Throwable ignored) {}
            }
            if (!tmp.renameTo(target)) {
                if (target.exists()) target.delete();
                tmp.renameTo(target);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Restores launcher profiles, accounts, active selection, and HUD prefs from disk mirrors
     *  if SharedPreferences was cleared/lost across restart or APK update. */
    private void restoreStateFromDiskIfNeeded() {
        boolean missingProfiles = !prefs.contains("profiles") || isBrokenJsonArray(prefs.getString("profiles", "[]"));
        boolean missingAccounts = !prefs.contains("accounts_v2") || isBrokenJsonArray(prefs.getString("accounts_v2", "[]"));
        boolean missingActive = !prefs.contains("active_profile") || prefs.getString("active_profile", "").trim().isEmpty();
        if (!missingProfiles && !missingAccounts && !missingActive) return;

        JSONObject best = null;
        long bestTs = -1L;
        for (File f : getStateMirrorFiles()) {
            JSONObject candidate = readStateFile(f);
            if (candidate == null) continue;
            long ts = candidate.optLong("updatedAt", f.lastModified());
            if (best == null || ts > bestTs) {
                best = candidate;
                bestTs = ts;
            }
        }
        if (best == null) return;

        SharedPreferences.Editor ed = prefs.edit();
        if (missingProfiles && best.has("profiles")) {
            String pStr = best.optString("profiles", "");
            if (pStr.startsWith("[") && pStr.length() > 4) ed.putString("profiles", pStr);
        }
        if (missingActive && best.has("active_profile")) {
            String ap = best.optString("active_profile", "");
            if (!ap.isEmpty()) ed.putString("active_profile", ap);
        }
        if (missingAccounts && best.has("accounts_v2")) {
            String aStr = best.optString("accounts_v2", "");
            if (aStr.startsWith("[") && aStr.length() > 4) ed.putString("accounts_v2", aStr);
        }
        if (!prefs.contains("active_account_id") && best.has("active_account_id")) {
            ed.putString("active_account_id", best.optString("active_account_id", "offline_default"));
        }
        if (!prefs.contains("username") && best.has("username")) {
            ed.putString("username", best.optString("username", "MinevexPlayer"));
        }
        if (!prefs.contains("heap_mb") && best.has("heap_mb")) {
            ed.putInt("heap_mb", best.optInt("heap_mb", 1024));
        }
        if (!prefs.contains("jvm_args") && best.has("jvm_args")) {
            ed.putString("jvm_args", best.optString("jvm_args", JVM_UNIVERSAL));
        }
        if (!prefs.contains("hud_opacity") && best.has("hud_opacity")) {
            ed.putInt("hud_opacity", best.optInt("hud_opacity", 80));
        }
        if (!prefs.contains("hud_scale") && best.has("hud_scale")) {
            ed.putInt("hud_scale", best.optInt("hud_scale", 100));
        }
        if (!prefs.contains("touch_sens") && best.has("touch_sens")) {
            ed.putInt("touch_sens", best.optInt("touch_sens", 115));
        }
        if (best.has("mouse_move_scale")) {
            int savedMove = Math.max(30, Math.min(200, best.optInt("mouse_move_scale", 100)));
            if (!prefs.contains("mouse_move_scale")) {
                ed.putInt("mouse_move_scale", savedMove);
            }
            if (CrossProcessFlags.getInt(ctx, CrossProcessFlags.KEY_MOUSE_MOVE_SCALE, -1) < 0) {
                CrossProcessFlags.setInt(ctx, CrossProcessFlags.KEY_MOUSE_MOVE_SCALE, savedMove);
            }
        }
        if (best.has("cursor_size")) {
            int savedSize = Math.max(30, Math.min(200, best.optInt("cursor_size", 100)));
            if (!prefs.contains("cursor_size")) {
                ed.putInt("cursor_size", savedSize);
            }
            if (CrossProcessFlags.getInt(ctx, CrossProcessFlags.KEY_CURSOR_SIZE, -1) < 0) {
                CrossProcessFlags.setInt(ctx, CrossProcessFlags.KEY_CURSOR_SIZE, savedSize);
            }
        }
        if (!prefs.contains("renderer_mode") && best.has("renderer_mode")) {
            String renderer = best.optString("renderer_mode", RENDERER_AUTO);
            if (RENDERER_AUTO.equals(renderer) || RENDERER_MOBILEGLUES.equals(renderer)
                    || RENDERER_LTW.equals(renderer) || RENDERER_GL4ES.equals(renderer)
                    || RENDERER_ZINK.equals(renderer)) {
                ed.putString("renderer_mode", renderer);
                if (CrossProcessFlags.getString(ctx, CrossProcessFlags.KEY_RENDERER_MODE, "") .length() == 0) {
                    CrossProcessFlags.setString(ctx, CrossProcessFlags.KEY_RENDERER_MODE, renderer);
                }
            }
        }
        if (!prefs.contains("render_scale_v4") && best.has("render_scale_v4")) {
            ed.putInt("render_scale_v4", best.optInt("render_scale_v4", 80));
        }
        if (!prefs.contains("async_surface_v2") && best.has("async_surface_v2")) {
            ed.putBoolean("async_surface_v2", best.optBoolean("async_surface_v2", false));
        }
        if (!prefs.contains("hud_show_hotbar_v2") && best.has("hud_show_hotbar_v2")) {
            ed.putBoolean("hud_show_hotbar_v2", best.optBoolean("hud_show_hotbar_v2", false));
        }
        if (!prefs.contains("hud_show_sprint_sneak") && best.has("hud_show_sprint_sneak")) {
            ed.putBoolean("hud_show_sprint_sneak", best.optBoolean("hud_show_sprint_sneak", true));
        }
        if (!prefs.contains("hud_show_debug") && best.has("hud_show_debug")) {
            ed.putBoolean("hud_show_debug", best.optBoolean("hud_show_debug", true));
        }
        ed.commit();
        LauncherLog.append(ctx, "STORE", "Restored launcher state from disk backup (ts=" + bestTs + ")");
    }

    /** Re-attaches any orphaned profile folder under .minecraft/profiles/ that contains user data (servers.dat or mods/). */
    private void reattachOrphanedProfileDirs() {
        try {
            File profilesRoot = new File(getMinecraftDir(), "profiles");
            File[] dirs = profilesRoot.listFiles();
            if (dirs == null || dirs.length == 0) return;
            List<Profile> existing = getProfiles();
            boolean added = false;
            for (File dir : dirs) {
                if (dir == null || !dir.isDirectory()) continue;
                String id = dir.getName();
                if (id == null || id.trim().isEmpty() || id.startsWith(".")) continue;
                boolean known = false;
                for (int i = 0; i < existing.size(); i++) {
                    if (id.equals(existing.get(i).id)) { known = true; break; }
                }
                if (known) continue;
                File srv = new File(dir, "servers.dat");
                File mods = new File(dir, "mods");
                boolean hasUserData = (srv.isFile() && srv.length() > 16)
                        || (mods.isDirectory() && mods.list() != null && mods.list().length > 0);
                if (!hasUserData) continue;
                existing.add(new Profile(id, id, "1.21.11", "fabric", "competitive", "grass"));
                added = true;
                LauncherLog.append(ctx, "STORE", "Re-attached orphaned profile dir with user data: " + id);
            }
            if (added) saveProfiles(existing);
        } catch (Throwable ignored) {
        }
    }

    /** Removes legacy unsupported default profiles while keeping user custom profiles intact,
     *  seeds an optimized MC 26.3 profile once, and guarantees an active supported profile (1.21.11 or 26.3). */
    private void enforceSupportedMcVersion() {
        try {
            List<Profile> list = getProfiles();
            List<Profile> kept = new ArrayList<Profile>();
            boolean changed = false;
            boolean hasAnySupported = false;
            boolean has263 = false;
            boolean has1211 = false;
            for (int i = 0; i < list.size(); i++) {
                Profile p = list.get(i);
                if ("perf-1-21-4".equals(p.id) || "smp-1-20-1".equals(p.id)) {
                    changed = true;
                    continue;
                }
                if (isSupportedMcVersion(p.mcVersion)) hasAnySupported = true;
                if ("26.3".equals(p.mcVersion)) has263 = true;
                if ("1.21.1".equals(p.mcVersion)) has1211 = true;
                kept.add(p);
            }
            if (!hasAnySupported) {
                kept.add(0, new Profile("pvp-1-21-11", "Minevex PvP", "1.21.11", "fabric", "competitive", "sword"));
                changed = true;
            }
            if (!has263 && !prefs.getBoolean("seeded_26_3", false)) {
                int insertAt = kept.isEmpty() ? 0 : 1;
                kept.add(insertAt, new Profile("pvp-26-3", "Minevex 26.3", "26.3", "fabric", "competitive", "sword"));
                prefs.edit().putBoolean("seeded_26_3", true).commit();
                changed = true;
            }
            if (!has1211 && !prefs.getBoolean("seeded_1_21_1", false)) {
                int insertAt = Math.min(2, kept.size());
                kept.add(insertAt, new Profile("pvp-1-21-1", "Minevex 1.21.1", "1.21.1", "fabric", "competitive", "sword"));
                prefs.edit().putBoolean("seeded_1_21_1", true).commit();
                changed = true;
            }
            if (changed) {
                saveProfiles(kept);
            }
            String activeId = prefs.getString("active_profile", "");
            boolean activeSupported = false;
            for (int i = 0; i < kept.size(); i++) {
                Profile p = kept.get(i);
                if (p.id.equals(activeId) && isSupportedMcVersion(p.mcVersion)) {
                    activeSupported = true;
                    break;
                }
            }
            if (!activeSupported) {
                for (int i = 0; i < kept.size(); i++) {
                    if (isSupportedMcVersion(kept.get(i).mcVersion)) {
                        setActiveProfile(kept.get(i).id);
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private synchronized void persistStateToDisk() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("updatedAt", System.currentTimeMillis());
            obj.put("profiles", prefs.getString("profiles", "[]"));
            obj.put("active_profile", prefs.getString("active_profile", ""));
            obj.put("accounts_v2", prefs.getString("accounts_v2", "[]"));
            // The in-game account switcher (Minevex mod) reads a real "accounts"
            // ARRAY from this file (same shape as the PC launcher DB). Without
            // it the switcher sees no launcher accounts on mobile at all.
            try {
                obj.put("accounts", new JSONArray(prefs.getString("accounts_v2", "[]")));
            } catch (Throwable ignored) {
                obj.put("accounts", new JSONArray());
            }
            obj.put("active_account_id", prefs.getString("active_account_id", ""));
            obj.put("username", prefs.getString("username", "MinevexPlayer"));
            obj.put("heap_mb", prefs.getInt("heap_mb", 1024));
            obj.put("jvm_args", prefs.getString("jvm_args", JVM_UNIVERSAL));
            obj.put("hud_opacity", prefs.getInt("hud_opacity", 80));
            obj.put("hud_scale", prefs.getInt("hud_scale", 100));
            obj.put("touch_sens", prefs.getInt("touch_sens", 115));
            obj.put("mouse_move_scale", getMouseMoveScalePct());
            obj.put("cursor_size", getCursorSizePct());
            obj.put("renderer_mode", getRendererMode());
            obj.put("render_scale_v4", prefs.getInt("render_scale_v4", 80));
            obj.put("async_surface_v2", prefs.getBoolean("async_surface_v2", false));
            obj.put("hud_show_hotbar_v2", prefs.getBoolean("hud_show_hotbar_v2", false));
            obj.put("hud_show_sprint_sneak", prefs.getBoolean("hud_show_sprint_sneak", true));
            obj.put("hud_show_debug", prefs.getBoolean("hud_show_debug", true));
            byte[] bytes = obj.toString().getBytes(StandardCharsets.UTF_8);

            File ext = ctx.getExternalFilesDir(null);
            if (ext != null) {
                File extMc = new File(ext, ".minecraft");
                writeStateAtomic(new File(extMc, STATE_FILE), new File(extMc, STATE_BAK), bytes);
            }
            writeStateAtomic(new File(ctx.getFilesDir(), STATE_FILE), new File(ctx.getFilesDir(), STATE_BAK), bytes);
        } catch (Throwable ignored) {
        }
    }

    public HardwareInfo getHardwareInfo() {
        HardwareInfo hw = new HardwareInfo();
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(mi);
        String mfg = Build.MANUFACTURER != null && Build.MANUFACTURER.length() > 0 ? Build.MANUFACTURER : "Android";
        String mod = Build.MODEL != null ? Build.MODEL : "Device";
        hw.deviceName = mfg.substring(0, 1).toUpperCase() + mfg.substring(1) + " " + mod;
        hw.androidVersion = Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "14";
        hw.cpuCores = Runtime.getRuntime().availableProcessors();
        hw.totalRamMb = Math.max(2048L, mi.totalMem / (1024L * 1024L));
        hw.availRamMb = Math.max(512L, mi.availMem / (1024L * 1024L));
        // Minevex heap tiers: leave at least ~1.5–2 GB for Android/background apps.
        // (The old 2048 MB cap starved GC on 8 GB+ devices running the full mod stack.)
        if (hw.totalRamMb <= 3400) {
            hw.recommendedHeapMb = 768;
        } else if (hw.totalRamMb <= 4800) {
            hw.recommendedHeapMb = 1280;
        } else if (hw.totalRamMb <= 6800) {
            hw.recommendedHeapMb = 1792;
        } else if (hw.totalRamMb <= 10240) {
            hw.recommendedHeapMb = 2560;
        } else {
            hw.recommendedHeapMb = 3072;
        }
        long reservedMb = Math.max(1536L, hw.totalRamMb / 4L);
        long heapCeilingMb = Math.max(768L, hw.totalRamMb - reservedMb);
        hw.maxSafeHeapMb = (int) ((heapCeilingMb / 128L) * 128L);
        hw.recommendedHeapMb = Math.min(hw.recommendedHeapMb, hw.maxSafeHeapMb);
        return hw;
    }

    public Context getContext() { return ctx; }

    public File getMinecraftDir() {
        File base = ctx.getExternalFilesDir(null);
        if (base == null) {
            // Transient null can occur briefly right after reboot or package update; retry once.
            try { Thread.sleep(60); } catch (InterruptedException ignored) {}
            base = ctx.getExternalFilesDir(null);
        }
        if (base == null) {
            // Check if external app dir exists via standard Android path before falling back to internal filesDir.
            String cachedExt = prefs.getString("last_ext_dir", "");
            if (!cachedExt.isEmpty()) {
                File f = new File(cachedExt);
                if (f.isDirectory() && f.canWrite()) base = f;
            }
        } else {
            String p = base.getAbsolutePath();
            if (!p.equals(prefs.getString("last_ext_dir", ""))) {
                prefs.edit().putString("last_ext_dir", p).commit();
            }
        }
        if (base == null) base = ctx.getFilesDir();
        File mc = new File(base, ".minecraft");
        if (!mc.exists()) mc.mkdirs();
        return mc;
    }

    public File getProfileDir(Profile p) {
        File dir = new File(new File(getMinecraftDir(), "profiles"), p.id);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public File getVersionJar(String mcVersion) {
        return new File(new File(new File(getMinecraftDir(), "versions"), mcVersion), mcVersion + ".jar");
    }

    public List<Account> getAccounts() {
        List<Account> out = new ArrayList<Account>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("accounts_v2", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new Account(
                    o.optString("id", "acc_" + i),
                    o.optString("username", "MinevexPlayer"),
                    o.optString("type", "offline"),
                    o.optString("uuid", getOfflineUuid("MinevexPlayer")),
                    o.optString("accessToken", "0"),
                    o.optString("refreshToken", ""),
                    o.optLong("tokenExpiresAt", 0L)
                ));
            }
        } catch (Exception ignored) {
        }
        if (out.isEmpty()) {
            String u = prefs.getString("username", "MinevexPlayer");
            out.add(new Account("offline_default", u, "offline", getOfflineUuid(u), "0"));
        }
        return out;
    }

    public void saveAccounts(List<Account> list) {
        JSONArray arr = new JSONArray();
        for (int i = 0; i < list.size(); i++) {
            Account a = list.get(i);
            try {
                JSONObject o = new JSONObject();
                o.put("id", a.id);
                o.put("username", a.username);
                o.put("type", a.type);
                o.put("uuid", a.uuid);
                o.put("accessToken", a.accessToken);
                o.put("refreshToken", a.refreshToken != null ? a.refreshToken : "");
                o.put("tokenExpiresAt", a.tokenExpiresAt);
                arr.put(o);
            } catch (Exception ignored) {}
        }
        prefs.edit().putString("accounts_v2", arr.toString()).commit();
        persistStateToDisk();
        LauncherLog.append(ctx, "ACCOUNT", "accounts saved count=" + list.size());
    }

    public Account getActiveAccount() {
        String activeId = prefs.getString("active_account_id", "");
        List<Account> list = getAccounts();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(activeId)) return list.get(i);
        }
        return list.get(0);
    }

    public void setActiveAccount(String id) {
        prefs.edit().putString("active_account_id", id).commit();
        Account a = getActiveAccount();
        prefs.edit().putString("username", a.username).commit();
        persistStateToDisk();
        LauncherLog.append(ctx, "ACCOUNT", "active account -> " + a.username + " (" + a.type + ")");
        // Skin sync fix: re-write the profile skin meta for the NEW account, otherwise
        // the previous account's uploaded PNG / skin-name keeps applying in-game.
        try {
            SkinViewer3DView.syncProfileSkinMeta(ctx, getProfileDir(getActiveProfile()), a.username);
        } catch (Throwable ignored) {}
    }

    public Account addOfflineAccount(String rawName) {
        String clean = sanitizeUsername(rawName);
        String uuid = getOfflineUuid(clean);
        List<Account> list = getAccounts();
        for (int i = 0; i < list.size(); i++) {
            Account ex = list.get(i);
            if ("offline".equals(ex.type) && ex.username.equalsIgnoreCase(clean)) {
                ex.username = clean;
                ex.uuid = uuid;
                saveAccounts(list);
                setActiveAccount(ex.id);
                return ex;
            }
        }
        Account created = new Account("offline_" + System.currentTimeMillis(), clean, "offline", uuid, "0");
        list.add(0, created);
        saveAccounts(list);
        setActiveAccount(created.id);
        return created;
    }

    public boolean renameAccount(String id, String rawName) {
        String clean = sanitizeUsername(rawName);
        List<Account> list = getAccounts();
        for (int i = 0; i < list.size(); i++) {
            Account a = list.get(i);
            if (a.id.equals(id)) {
                if (!"offline".equals(a.type)) return false;
                a.username = clean;
                a.uuid = getOfflineUuid(clean);
                saveAccounts(list);
                if (id.equals(prefs.getString("active_account_id", ""))) {
                    prefs.edit().putString("username", clean).apply();
                }
                return true;
            }
        }
        return false;
    }

    public void upsertMicrosoftAccount(Account msAcc) {
        upsertAccount(msAcc);
    }

    public void upsertElyByAccount(Account elyAcc) {
        upsertAccount(elyAcc);
    }

    private void upsertAccount(Account acc) {
        List<Account> list = getAccounts();
        boolean found = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(acc.id)) {
                list.set(i, acc);
                found = true;
                break;
            }
        }
        if (!found) list.add(0, acc);
        saveAccounts(list);
        setActiveAccount(acc.id);
    }

    public void removeAccount(String id) {
        List<Account> list = getAccounts();
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id.equals(id)) list.remove(i);
        }
        if (list.isEmpty()) {
            list.add(new Account("offline_default", "MinevexPlayer", "offline", getOfflineUuid("MinevexPlayer"), "0"));
        }
        saveAccounts(list);
        setActiveAccount(list.get(0).id);
    }

    public String sanitizeUsername(String raw) {
        String clean = raw != null ? raw.trim().replaceAll("[^a-zA-Z0-9_]", "") : "";
        if (clean.length() < 3) clean = "MinevexPlayer";
        if (clean.length() > 16) clean = clean.substring(0, 16);
        return clean;
    }

    public String getUsername() { return getActiveAccount().username; }

    public void setUsername(String name) {
        Account a = getActiveAccount();
        if ("offline".equals(a.type)) {
            renameAccount(a.id, name);
        } else {
            addOfflineAccount(name);
        }
    }

    public String getOfflineUuid(String username) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(StandardCharsets.UTF_8)).toString();
    }

    public int getHeapMb() { return prefs.getInt("heap_mb", 1024); }
    public void setHeapMb(int mb) {
        HardwareInfo hw = getHardwareInfo();
        int clamped = Math.max(512, Math.min(hw.maxSafeHeapMb, mb));
        int old = prefs.getInt("heap_mb", 1024);
        prefs.edit().putInt("heap_mb", clamped).commit();
        persistStateToDisk();
        if (clamped != old) LauncherLog.append(ctx, "SETTINGS", "heap " + old + "MB -> " + clamped + "MB");
    }

    public String getJvmArgs() { return prefs.getString("jvm_args", JVM_UNIVERSAL); }
    public void setJvmArgs(String flags) {
        String next = flags != null ? flags.trim() : JVM_UNIVERSAL;
        String old = prefs.getString("jvm_args", JVM_UNIVERSAL);
        prefs.edit().putString("jvm_args", next).commit();
        persistStateToDisk();
        if (!next.equals(old)) {
            LauncherLog.append(ctx, "SETTINGS", "jvmArgs changed len=" + old.length() + "->" + next.length());
        }
    }
    public String getFullStartupCommand() { return "-Xmx" + getHeapMb() + "M -Xms256M " + getJvmArgs(); }

    /** Launch-time only: cap the JVM heap to a conservative share of the memory Android
     *  currently reports as available. The saved heap preference is never changed here.
     *  Both the user's selected value and this device's maxSafeHeapMb are respected. */
    public int resolveLaunchHeapMb() {
        return resolveLaunchHeapMbForModCount(0);
    }

    public int resolveLaunchHeapMbForModCount(int jarCount) {
        int selected = getHeapMb();
        HardwareInfo hw = getHardwareInfo();
        int budget = Math.min(selected, hw.maxSafeHeapMb);
        if (jarCount >= 80) {
            // Large-modpack heap floor: 80+ jars spend minutes GC-bound during
            // mixin application on small-RAM devices (observed 300s+ boots
            // that look like a stuck black screen). The available-memory cap
            // below still applies unchanged, so this can never exceed the
            // device-safe budget.
            budget = Math.max(budget, Math.min(1792, hw.maxSafeHeapMb));
        }
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) {
            LauncherLog.append(ctx, "HEAP", "launch heap selected=" + selected + "MB avail=unknown"
                    + " maxSafe=" + hw.maxSafeHeapMb + "MB effective=" + budget
                    + "MB cap=none (MemoryInfo unavailable)");
            return budget;
        }
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        try {
            am.getMemoryInfo(mi);
        } catch (Throwable ignored) {
            LauncherLog.append(ctx, "HEAP", "launch heap selected=" + selected + "MB avail=unknown"
                    + " maxSafe=" + hw.maxSafeHeapMb + "MB effective=" + budget
                    + "MB cap=none (MemoryInfo read failed)");
            return budget;
        }
        long availMb = mi.availMem / (1024L * 1024L);
        long memoryCapMb;
        String capTag;
        if (mi.lowMemory || availMb < 850L) {
            // Low-RAM / tight available memory guard so Android LMKD does not kill the game process.
            memoryCapMb = Math.max(512L, (availMb * 48L) / 100L);
            capTag = "low-memory cap (48% of avail)";
        } else if (availMb < 1100L) {
            // 4 GB devices with ~900-1099 MB free: 640 MB gives MC 1.21.11 enough headroom for shader & resource reload.
            memoryCapMb = Math.max(640L, (availMb * 58L) / 100L);
            capTag = "mid-memory cap (58% of avail)";
        } else {
            // Allow 55% of available RAM (floor up to 1024 MB on 6GB+ phones when headroom permits, else 768 MB).
            long targetFloor = hw.totalRamMb >= 5500 ? 1024L : 768L;
            long safeFloor = Math.min(targetFloor, Math.max(512L, (availMb * 60L) / 100L));
            memoryCapMb = Math.max(safeFloor, (availMb * 55L) / 100L);
            capTag = "available-memory cap (55% of avail)";
        }
        int effective = (int) Math.min((long) budget, memoryCapMb);
        String reason = effective < budget
                ? capTag
                : "none (within available-memory budget)";
        LauncherLog.append(ctx, "HEAP", "launch heap selected=" + selected + "MB avail=" + availMb
                + "MB lowMem=" + mi.lowMemory
                + " maxSafe=" + hw.maxSafeHeapMb + "MB effective=" + effective + "MB cap=" + reason);
        return effective;
    }

    // ==================== MOBILE HUD, CONTROLS & RENDERER CUSTOMIZATION ====================

    public int getHudOpacityPct() { return prefs.getInt("hud_opacity", 80); }
    public void setHudOpacityPct(int pct) { prefs.edit().putInt("hud_opacity", Math.max(0, Math.min(100, pct))).commit(); persistStateToDisk(); }

    public int getHudScalePct() { return prefs.getInt("hud_scale", 100); }
    public void setHudScalePct(int pct) { prefs.edit().putInt("hud_scale", Math.max(70, Math.min(140, pct))).commit(); persistStateToDisk(); }

    public int getTouchSensitivityPct() { return prefs.getInt("touch_sens", 115); }
    public void setTouchSensitivityPct(int pct) { prefs.edit().putInt("touch_sens", Math.max(40, Math.min(220, pct))).commit(); persistStateToDisk(); }

    /**
     * Hardware USB/Bluetooth mouse movement scale for captured in-game aiming. 100 is native speed.
     * Stored in CrossProcessFlags because this is edited inside the :game process but read by the
     * main process when it builds the launch spec. SharedPreferences is cached per process here.
     */
    public int getMouseMoveScalePct() {
        int pct = CrossProcessFlags.getInt(ctx, CrossProcessFlags.KEY_MOUSE_MOVE_SCALE,
            prefs.getInt("mouse_move_scale", 100));
        return Math.max(30, Math.min(200, pct));
    }
    public void setMouseMoveScalePct(int pct) {
        saveMouseSettings(ctx, pct, -1);
        persistStateToDisk();
    }

    /** Visual size of the custom PC arrow pointer. 100 is the default size. */
    public int getCursorSizePct() {
        int pct = CrossProcessFlags.getInt(ctx, CrossProcessFlags.KEY_CURSOR_SIZE,
            prefs.getInt("cursor_size", 100));
        return Math.max(30, Math.min(200, pct));
    }
    public void setCursorSizePct(int pct) {
        saveMouseSettings(ctx, -1, pct);
        persistStateToDisk();
    }

    /** Writes both mouse settings to process shared storage and local prefs in one place. */
    public static void saveMouseSettings(Context context, int moveScalePct, int cursorSizePct) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = prefs.edit();
        if (moveScalePct >= 0) {
            int v = Math.max(30, Math.min(200, moveScalePct));
            ed.putInt("mouse_move_scale", v);
            CrossProcessFlags.setInt(app, CrossProcessFlags.KEY_MOUSE_MOVE_SCALE, v);
        }
        if (cursorSizePct >= 0) {
            int v = Math.max(30, Math.min(200, cursorSizePct));
            ed.putInt("cursor_size", v);
            CrossProcessFlags.setInt(app, CrossProcessFlags.KEY_CURSOR_SIZE, v);
        }
        ed.commit();
    }

    public int getRenderScalePct() {
        int pct = CrossProcessFlags.getInt(ctx, CrossProcessFlags.KEY_RENDER_SCALE_PCT,
                prefs.getInt("render_scale_v4", 80));
        return Math.max(40, Math.min(100, pct));
    }
    public void setRenderScalePct(int pct) {
        int old = getRenderScalePct();
        int v = Math.max(40, Math.min(100, pct));
        prefs.edit().putInt("render_scale_v4", v).commit();
        CrossProcessFlags.setInt(ctx, CrossProcessFlags.KEY_RENDER_SCALE_PCT, v);
        persistStateToDisk();
        if (v != old) LauncherLog.append(ctx, "SETTINGS", "renderScale " + old + "% -> " + v + "%");
    }

    /**
     * Best Startup tuning for THIS device, modeled on Minevex:
     * percentage-based render scale picked by GPU/RAM tier (Minevex's
     * resolutionRatio approach), heap sized from total RAM with low RAM
     * usage first. A short-side pixel cap stops QHD panels on weak GPUs
     * from being asked to draw close to native resolution anyway.
     * Returns {heapMb, renderScalePct} actually applied.
     */
    public int[] applyBestStartupTuning() {
        HardwareInfo hw = getHardwareInfo();
        long ram = hw != null ? hw.totalRamMb : 4096L;
        boolean mali = false;
        try { mali = ModPreflight.isMaliDevice(); } catch (Throwable ignored) {}
        int heap;
        if (ram <= 4800L) heap = 1536;
        else if (ram <= 6800L) heap = 2048;
        else if (ram <= 10240L) heap = 2560;
        else heap = 3072;
        if (hw != null && hw.maxSafeHeapMb > 0) heap = Math.min(heap, hw.maxSafeHeapMb);
        int scale;
        // Deeper low tiers than before: very weak phones (<=3.5GB, entry Mali)
        // were still asked to draw at 60-70% and stayed laggy. Resolution is
        // the biggest FPS lever on phones, so the floor now reaches 40% with
        // a matching short-side cap below.
        if (ram >= 12000L && !mali) scale = 100;
        else if (ram >= 8000L && !mali) scale = 85;
        else if (ram >= 8000L) scale = 65;
        else if (ram <= 3500L) scale = 40;
        else if (mali && ram <= 4800L) scale = 45;
        else if (ram <= 4800L) scale = 55;
        else if (mali) scale = 55;
        else scale = 70;
        int shortSide = 1080;
        try {
            android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            shortSide = Math.max(480, Math.min(dm.widthPixels, dm.heightPixels));
        } catch (Throwable ignored) {}
        int capShort = ram >= 8000L ? 1080 : (ram <= 3500L ? 720 : 900);
        if (shortSide > capShort) {
            int capped = Math.round(capShort * 100f / shortSide);
            if (capped < scale) scale = capped;
        }
        scale = Math.max(40, Math.min(100, scale));
        setHeapMb(heap);
        setRenderScalePct(scale);
        return new int[] { heap, scale };
    }

    /**
     * TextureView mode is needed for screen recorders and TikTok Live to see the game.
     * Direct-scanout SurfaceView often records as pure black. The toggle lives in the
     * :game process while the launch spec is built in the main process, so the flag is
     * stored in CrossProcessFlags as well as local prefs.
     */
    public boolean isAsyncSurfaceEnabled() { return isCaptureSurface(ctx); }

    public void setAsyncSurfaceEnabled(boolean v) {
        setCaptureSurface(ctx, v);
        persistStateToDisk();
    }

    public static boolean isCaptureSurface(Context context) {
        Context app = context.getApplicationContext();
        return CrossProcessFlags.getBoolean(app, CrossProcessFlags.KEY_CAPTURE_SURFACE,
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("async_surface_v2", false));
    }

    public static void setCaptureSurface(Context context, boolean v) {
        Context app = context.getApplicationContext();
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("async_surface_v2", v).commit();
        CrossProcessFlags.setBoolean(app, CrossProcessFlags.KEY_CAPTURE_SURFACE, v);
    }

    // Cross-process flag: GameActivity (:game) writes this on safe-mode retry, and the
    // launcher reads it on the next PLAY. MODE_PRIVATE prefs are per-process cached.
    public String getRendererMode() {
        // Prefer the launcher preference. CrossProcessFlags is the :game mirror and can be
        // rewritten by a safe-mode retry, which made the picker look unselected after restart.
        String saved = prefs.getString("renderer_mode", null);
        if (saved == null || saved.length() == 0) {
            saved = CrossProcessFlags.getString(ctx, CrossProcessFlags.KEY_RENDERER_MODE, RENDERER_AUTO);
        }
        if (!RENDERER_AUTO.equals(saved) && !RENDERER_MOBILEGLUES.equals(saved) && !RENDERER_LTW.equals(saved)
                && !RENDERER_GL4ES.equals(saved) && !RENDERER_ZINK.equals(saved)) {
            return RENDERER_AUTO;
        }
        return saved;
    }
    public void setRendererMode(String mode) {
        String value = mode != null ? mode : RENDERER_AUTO;
        if (!RENDERER_AUTO.equals(value) && !RENDERER_MOBILEGLUES.equals(value) && !RENDERER_LTW.equals(value)
                && !RENDERER_GL4ES.equals(value) && !RENDERER_ZINK.equals(value)) {
            value = RENDERER_AUTO;
        }
        prefs.edit().putString("renderer_mode", value).commit();
        CrossProcessFlags.setString(ctx, CrossProcessFlags.KEY_RENDERER_MODE, value);
        persistStateToDisk();
        LauncherLog.append(ctx, "SETTINGS", "renderer mode=" + value);
    }

    // Input mode flags live in CrossProcessFlags because GameActivity runs in :game and
    // SharedPreferences is cached per process. Touch OFF means mouse and keyboard only.
    /** Mouse speed multiplier percent, clamped 1-600. 100 = normal speed. */
    public int getMouseSpeedPct() {
        int pct = CrossProcessFlags.getInt(ctx, CrossProcessFlags.KEY_MOUSE_SPEED,
                prefs.getInt("mouse_speed", 100));
        return Math.max(1, Math.min(600, pct));
    }
    public void setMouseSpeedPct(int pct) {
        int old = getMouseSpeedPct();
        int v = Math.max(1, Math.min(600, pct));
        prefs.edit().putInt("mouse_speed", v).commit();
        CrossProcessFlags.setInt(ctx, CrossProcessFlags.KEY_MOUSE_SPEED, v);
        persistStateToDisk();
        if (v != old) LauncherLog.append(ctx, "SETTINGS", "mouseSpeed " + old + "% -> " + v + "%");
    }

    /** Immersive fullscreen, default ON. OFF shows the status and navigation bars. */
    public boolean isFullscreenEnabled() {
        return CrossProcessFlags.getBoolean(ctx, CrossProcessFlags.KEY_FULLSCREEN,
                prefs.getBoolean("fullscreen_enabled", true));
    }
    public void setFullscreenEnabled(boolean v) {
        prefs.edit().putBoolean("fullscreen_enabled", v).commit();
        CrossProcessFlags.setBoolean(ctx, CrossProcessFlags.KEY_FULLSCREEN, v);
        persistStateToDisk();
        LauncherLog.append(ctx, "SETTINGS", "fullscreen=" + v);
    }

    /** AI pet fox overlay. Default OFF — users opt in from Settings. */
    public boolean isPetEnabled() {
        return ctx.getSharedPreferences("minevex_pet_v1", Context.MODE_PRIVATE)
                .getBoolean("enabled", false);
    }
    public void setPetEnabled(boolean v) {
        ctx.getSharedPreferences("minevex_pet_v1", Context.MODE_PRIVATE)
                .edit().putBoolean("enabled", v).apply();
    }


    public boolean isTouchSupportEnabled() {
        return CrossProcessFlags.getBoolean(ctx, CrossProcessFlags.KEY_TOUCH_SUPPORT, true);
    }
    public void setTouchSupportEnabled(boolean v) {
        CrossProcessFlags.setBoolean(ctx, CrossProcessFlags.KEY_TOUCH_SUPPORT, v);
        persistStateToDisk();
        LauncherLog.append(ctx, "SETTINGS", "touchSupport=" + v);
    }

    /** 0 = both, 1 = hotbar taps only, 2 = hit/place gestures only. */
    public int getTouchGestureMode() {
        int m = CrossProcessFlags.getInt(ctx, CrossProcessFlags.KEY_TOUCH_GESTURE_MODE, 0);
        return (m >= 0 && m <= 2) ? m : 0;
    }
    public void setTouchGestureMode(int mode) {
        int old = getTouchGestureMode();
        int clamped = (mode >= 0 && mode <= 2) ? mode : 0;
        CrossProcessFlags.setInt(ctx, CrossProcessFlags.KEY_TOUCH_GESTURE_MODE, clamped);
        persistStateToDisk();
        if (clamped != old) LauncherLog.append(ctx, "SETTINGS", "touchGestureMode " + old + " -> " + clamped);
    }

    public boolean isGyroSupportEnabled() {
        return CrossProcessFlags.getBoolean(ctx, CrossProcessFlags.KEY_GYRO_SUPPORT, false);
    }
    public void setGyroSupportEnabled(boolean v) {
        CrossProcessFlags.setBoolean(ctx, CrossProcessFlags.KEY_GYRO_SUPPORT, v);
        persistStateToDisk();
    }

    public int getGyroSensitivityPct() {
        int pct = CrossProcessFlags.getInt(ctx, CrossProcessFlags.KEY_GYRO_SENSITIVITY,
                prefs.getInt("gyro_sensitivity", 100));
        return Math.max(25, Math.min(300, pct));
    }
    public void setGyroSensitivityPct(int pct) {
        int v = Math.max(25, Math.min(300, pct));
        prefs.edit().putInt("gyro_sensitivity", v).commit();
        CrossProcessFlags.setInt(ctx, CrossProcessFlags.KEY_GYRO_SENSITIVITY, v);
        persistStateToDisk();
    }

    public boolean isGyroInverted() {
        return CrossProcessFlags.getBoolean(ctx, CrossProcessFlags.KEY_GYRO_INVERT, false);
    }
    public void setGyroInverted(boolean v) {
        prefs.edit().putBoolean("gyro_invert", v).commit();
        CrossProcessFlags.setBoolean(ctx, CrossProcessFlags.KEY_GYRO_INVERT, v);
        persistStateToDisk();
    }

    public boolean isShowHotbar() { return prefs.getBoolean("hud_show_hotbar_v2", false); }
    public void setShowHotbar(boolean v) { prefs.edit().putBoolean("hud_show_hotbar_v2", v).commit(); persistStateToDisk(); }

    public boolean isShowSprintSneak() { return prefs.getBoolean("hud_show_sprint_sneak", true); }
    public void setShowSprintSneak(boolean v) { prefs.edit().putBoolean("hud_show_sprint_sneak", v).commit(); persistStateToDisk(); }

    public boolean isShowDebugKeys() { return prefs.getBoolean("hud_show_debug", true); }
    public void setShowDebugKeys(boolean v) { prefs.edit().putBoolean("hud_show_debug", v).commit(); persistStateToDisk(); }

    public void resetKeybindPositions() {
        ctx.getSharedPreferences("minevex_keybinds_v1", Context.MODE_PRIVATE).edit().clear().apply();
    }

    // Cross-process flag: GameActivity (:game) updates it when the JVM exits, and the
    // launcher decides whether to load only Fabric API from it on the next launch.
    public boolean isSafeMode() {
        return CrossProcessFlags.getBoolean(ctx, CrossProcessFlags.KEY_SAFE_MODE, false);
    }
    public void setSafeMode(boolean v) {
        CrossProcessFlags.setBoolean(ctx, CrossProcessFlags.KEY_SAFE_MODE, v);
        LauncherLog.append(ctx, "SIGNAL", "safeMode=" + v);
    }

    public String getSkippedVersion() { return prefs.getString("skipped_version", ""); }
    public void setSkippedVersion(String v) { prefs.edit().putString("skipped_version", v != null ? v : "").apply(); }

    public List<Profile> getProfiles() {
        List<Profile> out = new ArrayList<Profile>();
        try {
            JSONArray arr = new JSONArray(prefs.getString("profiles", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new Profile(
                    o.optString("id", "p-" + i),
                    o.optString("name", "Profile"),
                    o.optString("mcVersion", "1.21.11"),
                    o.optString("loader", "fabric"),
                    o.optString("preset", "competitive"),
                    o.optString("icon", i == 0 ? "sword" : "grass")
                ));
            }
        } catch (Exception ignored) {
        }
        if (out.isEmpty()) {
            out.add(new Profile("pvp-1-21-11", "Minevex PvP", "1.21.11", "fabric", "competitive", "sword"));
        }
        return out;
    }

    public void saveProfiles(List<Profile> profiles) {
        JSONArray arr = new JSONArray();
        for (int i = 0; i < profiles.size(); i++) {
            Profile p = profiles.get(i);
            try {
                JSONObject o = new JSONObject();
                o.put("id", p.id);
                o.put("name", p.name);
                o.put("mcVersion", p.mcVersion);
                o.put("loader", p.loader);
                o.put("preset", p.preset);
                o.put("icon", p.icon);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        prefs.edit().putString("profiles", arr.toString()).commit();
        persistStateToDisk();
    }

    public Profile getActiveProfile() {
        String activeId = prefs.getString("active_profile", "");
        List<Profile> list = getProfiles();
        for (int i = 0; i < list.size(); i++) {
            Profile p = list.get(i);
            if (p.id.equals(activeId) && isSupportedMcVersion(p.mcVersion)) return p;
        }
        for (int i = 0; i < list.size(); i++) {
            if (isSupportedMcVersion(list.get(i).mcVersion)) return list.get(i);
        }
        return list.get(0);
    }

    public void setActiveProfile(String id) {
        prefs.edit().putString("active_profile", id).commit();
        persistStateToDisk();
        Profile p = getActiveProfile();
        LauncherLog.append(ctx, "PROFILE", "active profile -> " + p.name + " mc=" + p.mcVersion + " loader=" + p.loader + " preset=" + p.preset);
    }

    public void upsertProfile(Profile updated) {
        List<Profile> list = getProfiles();
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(updated.id)) {
                list.set(i, updated);
                replaced = true;
                break;
            }
        }
        if (!replaced) list.add(0, updated);
        saveProfiles(list);
        LauncherLog.append(ctx, "PROFILE", (replaced ? "updated " : "created ") + updated.name
                + " mc=" + updated.mcVersion + " loader=" + updated.loader + " preset=" + updated.preset);
    }
}
