package site.minevex.launcher;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Environment;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Discovers external MobileGlues / FCL-compatible renderer plugin APKs (fclPlugin=true)
 * and resolves full absolute .so hook paths + MG_DIR_PATH config directory so both
 * bundled libmobileglues.so and externally installed MobileGlues apps hook reliably.
 */
public final class RendererPluginHelper {

    public static final class ResolvedMobileGlues {
        public final String fullGlPath;
        public final String fullEglPath;
        public final String nativeDir;
        public final String sourceLabel;
        public final boolean externalPlugin;
        public final Map<String, String> extraEnv;

        public ResolvedMobileGlues(
                String fullGlPath,
                String fullEglPath,
                String nativeDir,
                String sourceLabel,
                boolean externalPlugin,
                Map<String, String> extraEnv
        ) {
            this.fullGlPath = fullGlPath;
            this.fullEglPath = fullEglPath;
            this.nativeDir = nativeDir;
            this.sourceLabel = sourceLabel;
            this.externalPlugin = externalPlugin;
            this.extraEnv = extraEnv != null ? extraEnv : new LinkedHashMap<String, String>();
        }
    }

    private RendererPluginHelper() {}

    /**
     * Resolves MobileGlues native library paths.
     * For MC 26.x (mc26x=true), prefers our bundled PR #65-patched libmobileglues_263.so which fixes
     * minecraft:core/terrain GLSL uniform mangling ("Undeclared variable '_uniform'") and OIT dynamic
     * output indexing on Mali/Adreno GPUs.
     * For MC 1.21.x, explicitly selects bundled libmobileglues.so (official v2.0.1.1) so older external
     * FCL MobileGlues plugins cannot hijack rendering and 1.21.x never accidentally picks the 26.3 patch.
     */
    public static ResolvedMobileGlues resolveMobileGlues(Context ctx, String appNativeDir) {
        return resolveMobileGlues(ctx, appNativeDir, false);
    }

    public static ResolvedMobileGlues resolveMobileGlues(Context ctx, String appNativeDir, boolean mc26x) {
        if (appNativeDir != null && appNativeDir.length() > 0) {
            if (mc26x) {
                File patched263 = new File(appNativeDir, "libmobileglues_263.so");
                if (patched263.isFile()) {
                    String full = patched263.getAbsolutePath();
                    return new ResolvedMobileGlues(full, full, appNativeDir, "Built-in (v2.0.1.1 + MC 26.3 Patch)", false, null);
                }
            }
            File standardMg = new File(appNativeDir, "libmobileglues.so");
            if (standardMg.isFile()) {
                String full = standardMg.getAbsolutePath();
                return new ResolvedMobileGlues(full, full, appNativeDir, "Built-in (v2.0.1.1 + MC 26.3 Patch)", false, null);
            }
            String bundled = findSoInDir(appNativeDir, "mobileglues");
            if (bundled != null) {
                String full = new File(appNativeDir, bundled).getAbsolutePath();
                return new ResolvedMobileGlues(full, full, appNativeDir, "Built-in (v2.0.1.1 + MC 26.3 Patch)", false, null);
            }
        }

        ResolvedMobileGlues ext = findExternalMobileGluesPlugin(ctx);
        if (ext != null) return ext;
        return null;
    }

    private static ResolvedMobileGlues findExternalMobileGluesPlugin(Context ctx) {
        if (ctx == null) return null;
        try {
            PackageManager pm = ctx.getPackageManager();
            if (pm == null) return null;
            List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.GET_META_DATA);
            if (apps == null) return null;

            String selfPkg = ctx.getPackageName();
            for (int i = 0; i < apps.size(); i++) {
                ApplicationInfo ai = apps.get(i);
                if (ai == null || ai.packageName == null || ai.packageName.equals(selfPkg)) continue;
                String pkgLower = ai.packageName.toLowerCase(Locale.US);
                Bundle meta = ai.metaData;
                boolean isFclPlugin = meta != null && meta.getBoolean("fclPlugin", false);
                String rendererMeta = meta != null ? meta.getString("renderer", "") : "";
                String desMeta = meta != null ? meta.getString("des", "") : "";
                boolean mentionsMg = pkgLower.contains("mobileglues")
                        || rendererMeta.toLowerCase(Locale.US).contains("mobileglues")
                        || desMeta.toLowerCase(Locale.US).contains("mobileglues");

                // Never hijack non-MobileGlues FCL plugins (e.g. com.mio.plugin.renderer.ltw / Zink / VirGL)
                // when the user explicitly selected MobileGlues; LTW breaks MC 26.3 renderpearl shaders.
                if (!mentionsMg) continue;

                String dir = ai.nativeLibraryDir;
                if (dir == null || dir.length() == 0) continue;

                String glName = null;
                String eglName = null;
                if (rendererMeta != null && rendererMeta.length() > 0) {
                    // FCL/Minevex plugin spec: "DisplayName:glLib.so:eglLib.so"
                    String[] parts = rendererMeta.split(":");
                    if (parts.length >= 2 && parts[1].trim().toLowerCase(Locale.US).contains("mobileglues")
                            && parts[1].trim().endsWith(".so")) {
                        glName = parts[1].trim();
                    }
                    if (parts.length >= 3 && parts[2].trim().toLowerCase(Locale.US).contains("mobileglues")
                            && parts[2].trim().endsWith(".so")) {
                        eglName = parts[2].trim();
                    }
                }

                if (glName == null || !new File(dir, glName).isFile()) {
                    glName = findSoInDir(dir, "mobileglues");
                }
                if (glName == null) continue;

                File glFile = new File(dir, glName);
                if (!glFile.isFile()) continue;

                File eglFile = (eglName != null && new File(dir, eglName).isFile())
                        ? new File(dir, eglName)
                        : glFile;

                Map<String, String> extraEnv = parseEnvMeta(meta != null ? meta.getString("pojavEnv", "") : "");
                return new ResolvedMobileGlues(
                        glFile.getAbsolutePath(),
                        eglFile.getAbsolutePath(),
                        dir,
                        "Plugin (" + ai.packageName + ")",
                        true,
                        extraEnv
                );
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static String findSoInDir(String dirPath, String needleLower) {
        if (dirPath == null || dirPath.length() == 0) return null;
        File[] files = new File(dirPath).listFiles();
        if (files == null) return null;
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (f != null && f.isFile()) {
                String n = f.getName();
                if (n.endsWith(".so") && n.toLowerCase(Locale.US).contains(needleLower)) {
                    return n;
                }
            }
        }
        return null;
    }

    private static Map<String, String> parseEnvMeta(String raw) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (raw == null || raw.trim().length() == 0) return out;
        String[] parts = raw.split(":");
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            int eq = p.indexOf('=');
            if (eq > 0 && eq < p.length() - 1) {
                String k = p.substring(0, eq).trim();
                String v = p.substring(eq + 1).trim();
                if (k.length() > 0 && v.length() > 0) {
                    out.put(k, v);
                }
            }
        }
        return out;
    }

    /**
     * Resolves an externally accessible MG directory (Android/data/site.minevex.launcher/files/MG)
     * so the standalone MobileGlues companion app can edit config.json via SAF/Data Directory,
     * and also syncs /sdcard/MG/config.json if present and readable.
     */
    public static File prepareMobileGluesConfigDir(Context ctx, long totalRamMb, boolean mc26x) {
        File extRoot = ctx != null ? ctx.getExternalFilesDir(null) : null;
        File mgDir = extRoot != null
                ? new File(extRoot, "MG")
                : new File(ctx.getFilesDir(), "MG");
        if (!mgDir.exists()) mgDir.mkdirs();

        File mgCfg = new File(mgDir, "config.json");
        // One marker per profile: switching between 1.21.x and 26.x regenerates config + shader cache.
        final String profile = mc26x ? "v11-26" : "v11-21";
        File mgMarker = new File(mgDir, ".mg_cfg_v11");
        boolean stale = !profile.equals(readMarker(mgMarker));

        // On upgrade to v10 (bundling PR #65 MC 26.3 MobileGlues patch), wipe any stale cached
        // GLSL shaders (glsl_cache.tmp) so previously corrupted terrain shaders do not persist.
        if (stale) {
            try {
                File[] mgFiles = mgDir.listFiles();
                if (mgFiles != null) {
                    for (int i = 0; i < mgFiles.length; i++) {
                        File f = mgFiles[i];
                        if (f != null && f.isFile() && f.getName().toLowerCase(Locale.US).contains("glsl_cache")) {
                            f.delete();
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        // If the user configured MobileGlues in /sdcard/MG/config.json and Android allows reading it,
        // honor their external config by syncing newer changes into mgDir/config.json.
        try {
            File sdMgCfg = new File(new File(Environment.getExternalStorageDirectory(), "MG"), "config.json");
            if (sdMgCfg.isFile() && sdMgCfg.canRead() && sdMgCfg.length() > 8L) {
                if (!mgCfg.isFile() || sdMgCfg.lastModified() > mgCfg.lastModified()) {
                    copyFile(sdMgCfg, mgCfg);
                    if (stale) {
                        try {
                            FileOutputStream mf = new FileOutputStream(mgMarker);
                            mf.write(profile.getBytes(StandardCharsets.UTF_8));
                            mf.close();
                        } catch (Throwable ignored) {}
                    }
                    return mgDir;
                }
            }
        } catch (Throwable ignored) {}

        if (!mgCfg.exists() || stale) {
            try {
                int glslCache = totalRamMb <= 4200 ? 48 : (totalRamMb < 6000 ? 96 : 128);
                String cfgJson = "{\n"
                        + "  \"enableANGLE\": 0,\n"
                        + "  \"enableNoError\": " + (mc26x ? 0 : 2) + ",\n"
                        + "  \"enableExtGL43\": " + (mc26x ? 0 : 1) + ",\n"
                        + "  \"enableExtComputeShader\": 0,\n"
                        + "  \"enableExtTimerQuery\": 0,\n"
                        + "  \"maxGlslCacheSize\": " + glslCache + ",\n"
                        + "  \"multidrawMode\": 0,\n"
                        + "  \"fsr1Setting\": 0\n"
                        + "}\n";
                FileOutputStream fos = new FileOutputStream(mgCfg);
                fos.write(cfgJson.getBytes(StandardCharsets.UTF_8));
                fos.flush();
                fos.close();

                FileOutputStream mf = new FileOutputStream(mgMarker);
                mf.write(profile.getBytes(StandardCharsets.UTF_8));
                mf.close();
            } catch (Throwable ignored) {}
        }
        return mgDir;
    }

    private static String readMarker(File f) {
        if (!f.isFile()) return "";
        try {
            FileInputStream in = new FileInputStream(f);
            try {
                byte[] b = new byte[16];
                int n = in.read(b);
                return n > 0 ? new String(b, 0, n, StandardCharsets.UTF_8) : "";
            } finally {
                in.close();
            }
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static void copyFile(File src, File dst) throws Exception {
        FileInputStream in = new FileInputStream(src);
        try {
            FileOutputStream out = new FileOutputStream(dst);
            try {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }
}
