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
     * Resolves MobileGlues native library paths, preferring an installed external
     * MobileGlues / FCL renderer plugin APK when present and valid, then falling
     * back to the bundled libmobileglues.so in appNativeDir.
     */
    public static ResolvedMobileGlues resolveMobileGlues(Context ctx, String appNativeDir) {
        ResolvedMobileGlues ext = findExternalMobileGluesPlugin(ctx);
        if (ext != null) return ext;

        if (appNativeDir != null && appNativeDir.length() > 0) {
            String bundled = findSoInDir(appNativeDir, "mobileglues");
            if (bundled != null) {
                String full = new File(appNativeDir, bundled).getAbsolutePath();
                return new ResolvedMobileGlues(full, full, appNativeDir, "Built-in", false, null);
            }
        }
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

                if (!isFclPlugin && !mentionsMg) continue;

                String dir = ai.nativeLibraryDir;
                if (dir == null || dir.length() == 0) continue;

                String glName = null;
                String eglName = null;
                if (rendererMeta != null && rendererMeta.length() > 0) {
                    // FCL/Zalith plugin spec: "DisplayName:glLib.so:eglLib.so"
                    String[] parts = rendererMeta.split(":");
                    if (parts.length >= 2 && parts[1].trim().endsWith(".so")) {
                        glName = parts[1].trim();
                    }
                    if (parts.length >= 3 && parts[2].trim().endsWith(".so")) {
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
    public static File prepareMobileGluesConfigDir(Context ctx, long totalRamMb) {
        File extRoot = ctx != null ? ctx.getExternalFilesDir(null) : null;
        File mgDir = extRoot != null
                ? new File(extRoot, "MG")
                : new File(ctx.getFilesDir(), "MG");
        if (!mgDir.exists()) mgDir.mkdirs();

        File mgCfg = new File(mgDir, "config.json");

        // If the user configured MobileGlues in /sdcard/MG/config.json and Android allows reading it,
        // honor their external config by syncing newer changes into mgDir/config.json.
        try {
            File sdMgCfg = new File(new File(Environment.getExternalStorageDirectory(), "MG"), "config.json");
            if (sdMgCfg.isFile() && sdMgCfg.canRead() && sdMgCfg.length() > 8L) {
                if (!mgCfg.isFile() || sdMgCfg.lastModified() > mgCfg.lastModified()) {
                    copyFile(sdMgCfg, mgCfg);
                    return mgDir;
                }
            }
        } catch (Throwable ignored) {}

        File mgMarker = new File(mgDir, ".mg_cfg_v7");
        if (!mgCfg.exists() || !mgMarker.exists()) {
            try {
                int glslCache = totalRamMb <= 4200 ? 48 : (totalRamMb < 6000 ? 96 : 128);
                String cfgJson = "{\n"
                        + "  \"enableANGLE\": 0,\n"
                        + "  \"enableNoError\": 2,\n"
                        + "  \"enableExtGL43\": 1,\n"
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
                mf.write(("v7-" + glslCache).getBytes(StandardCharsets.UTF_8));
                mf.close();
            } catch (Throwable ignored) {}
        }
        return mgDir;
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
