package site.minevex.launcher;

import android.content.Context;
import android.content.res.AssetManager;
import android.system.Os;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.net.HttpURLConnection;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class MinecraftInstaller {
    private static final String MOJANG_MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static final String RESOURCES_BASE = "https://resources.download.minecraft.net/";
    private static final String FABRIC_META = "https://meta.fabricmc.net/v2/versions/loader/";
    private static final String JRE21_MANIFEST_URL = "https://minevex.site/downloads/runtime/jre21-manifest.json";
    private static final String JRE25_MANIFEST_URL = "https://minevex.site/downloads/runtime/jre25-manifest.json";

    public static boolean requiresJava25(String mcVersion) {
        if (mcVersion == null) return false;
        String[] parts = mcVersion.trim().split("\\.");
        try {
            int first = parts.length > 0 ? Integer.parseInt(parts[0].replaceAll("[^0-9]", "")) : 0;
            int second = parts.length > 1 ? Integer.parseInt(parts[1].replaceAll("[^0-9]", "")) : 0;
            return first >= 26 || (first == 1 && second >= 26);
        } catch (Throwable ignored) {
            return mcVersion.startsWith("26.");
        }
    }

    // Bounded network settings for Mojang metadata. Retries run on installer worker threads only.
    private static final int HTTP_CONNECT_TIMEOUT_MS = 10000;
    private static final int HTTP_READ_TIMEOUT_MS = 15000;
    private static final int MANIFEST_MAX_ATTEMPTS = 3;
    private static final long MANIFEST_RETRY_BASE_DELAY_MS = 300L;
    private static final String MANIFEST_CACHE_NAME = "version_manifest_cache.json";

    public interface InstallProgress {
        void onProgress(int pct, String stage);
    }

    public static final class LaunchSpec {
        public String mcVersion;
        public String loader;
        public String mainClass;
        public String classpath;
        public String gameDir;
        public String assetsDir;
        public String assetIndex;
        public String jreHome;
        public String componentsDir;
        public String renderer;
        public String username;
        public String uuid;
        public String accessToken = "0";
        public String userType = "legacy";
        public int heapMb;
        public String preset = "balanced";
        public String jvmFlags;
        public String versionJvmArgs = "";
        public String serverAddress;
        public int hudOpacityPct = 80;
        public int hudScalePct = 100;
        public int touchSensPct = 115;
        public int mouseMoveScalePct = 100;
        public int cursorSizePct = 100;
        public int renderScalePct = 80;
        public boolean asyncSurface = false;
        public boolean showHotbar = false;
        public boolean showSprintSneak = true;
        public boolean showDebugKeys = true;

        public String toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("mcVersion", mcVersion);
            o.put("loader", loader);
            o.put("mainClass", mainClass);
            o.put("classpath", classpath);
            o.put("gameDir", gameDir);
            o.put("assetsDir", assetsDir);
            o.put("assetIndex", assetIndex);
            o.put("jreHome", jreHome);
            o.put("componentsDir", componentsDir);
            o.put("renderer", renderer);
            o.put("username", username);
            o.put("uuid", uuid);
            o.put("accessToken", accessToken != null ? accessToken : "0");
            o.put("userType", userType != null ? userType : "legacy");
            o.put("heapMb", heapMb);
            o.put("preset", preset != null ? preset : "balanced");
            o.put("jvmFlags", jvmFlags);
            o.put("versionJvmArgs", versionJvmArgs != null ? versionJvmArgs : "");
            o.put("serverAddress", serverAddress != null ? serverAddress : "");
            o.put("hudOpacityPct", hudOpacityPct);
            o.put("hudScalePct", hudScalePct);
            o.put("touchSensPct", touchSensPct);
            o.put("mouseMoveScalePct", mouseMoveScalePct);
            o.put("cursorSizePct", cursorSizePct);
            o.put("renderScalePct", renderScalePct);
            o.put("asyncSurface", asyncSurface);
            o.put("showHotbar", showHotbar);
            o.put("showSprintSneak", showSprintSneak);
            o.put("showDebugKeys", showDebugKeys);
            return o.toString();
        }

        public static LaunchSpec fromJson(String raw) throws Exception {
            JSONObject o = new JSONObject(raw);
            LaunchSpec s = new LaunchSpec();
            s.mcVersion = o.optString("mcVersion", "1.21.11");
            s.loader = o.optString("loader", "fabric");
            s.mainClass = o.optString("mainClass", "net.minecraft.client.main.Main");
            s.classpath = o.optString("classpath", "");
            s.gameDir = o.optString("gameDir", "");
            s.assetsDir = o.optString("assetsDir", "");
            s.assetIndex = o.optString("assetIndex", "");
            s.jreHome = o.optString("jreHome", "");
            s.componentsDir = o.optString("componentsDir", "");
            s.renderer = o.optString("renderer", "opengles3_ltw");
            s.username = o.optString("username", "MinevexPlayer");
            s.uuid = o.optString("uuid", "");
            s.accessToken = o.optString("accessToken", "0");
            s.userType = o.optString("userType", "legacy");
            s.heapMb = o.optInt("heapMb", 1536);
            s.preset = o.optString("preset", "balanced");
            s.jvmFlags = o.optString("jvmFlags", LauncherStore.JVM_UNIVERSAL);
            s.versionJvmArgs = o.optString("versionJvmArgs", "");
            s.serverAddress = o.optString("serverAddress", "");
            s.hudOpacityPct = o.optInt("hudOpacityPct", 80);
            s.hudScalePct = o.optInt("hudScalePct", 100);
            s.touchSensPct = o.optInt("touchSensPct", 115);
            s.mouseMoveScalePct = o.optInt("mouseMoveScalePct", 100);
            s.cursorSizePct = o.optInt("cursorSizePct", 100);
            s.renderScalePct = o.optInt("renderScalePct", 80);
            s.asyncSurface = o.optBoolean("asyncSurface", false);
            s.showHotbar = o.optBoolean("showHotbar", false);
            s.showSprintSneak = o.optBoolean("showSprintSneak", true);
            s.showDebugKeys = o.optBoolean("showDebugKeys", true);
            return s;
        }
    }

    /** Full PC-grade Mobile-safe Fabric optimization stack (ImmediatelyFast excluded on MobileGlues because its glyph/font-atlas batching freezes custom server prefixes/chat). */
    public static final String[] MINEVEX_FABRIC_STACK = {
        "fabric-api",
        "sodium",
        "sodium-extra",
        "reeses-sodium-options",
        "lithium",
        "ferrite-core",
        "entityculling",
        "moreculling",
        "badoptimizations",
        "dynamic-fps",
        "threadtweak",
        "krypton",
        "modmenu",
        "cloth-config"
    };

    private MinecraftInstaller() {}

    /** Install one Fabric-compatible Modrinth mod (prefers stable release, verifies SHA-1) plus required dependencies. */
    public static boolean installFabricMod(File modsDir, String mcVersion, String slug) throws Exception {
        List<String> installed = new ArrayList<String>();
        return installFabricModInternal(modsDir, mcVersion, slug, new HashSet<String>(), installed, 0);
    }

    /** Installs a Modrinth Fabric mod AND all required dependencies, returning every newly downloaded filename. */
    public static List<String> installFabricModWithDeps(File modsDir, String mcVersion, String slug) throws Exception {
        List<String> installed = new ArrayList<String>();
        installFabricModInternal(modsDir, mcVersion, slug, new HashSet<String>(), installed, 0);
        return installed;
    }

    private static boolean versionSupportsExactMcAndFabric(JSONObject ver, String mcVersion) {
        if (ver == null) return false;
        JSONArray gvs = ver.optJSONArray("game_versions");
        boolean mcOk = false;
        if (gvs != null) {
            for (int i = 0; i < gvs.length(); i++) {
                if (mcVersion.equals(gvs.optString(i, ""))) { mcOk = true; break; }
            }
        }
        if (!mcOk) return false;
        JSONArray loaders = ver.optJSONArray("loaders");
        if (loaders == null || loaders.length() == 0) return true;
        for (int i = 0; i < loaders.length(); i++) {
            if ("fabric".equalsIgnoreCase(loaders.optString(i, ""))) return true;
        }
        return false;
    }

    private static boolean installFabricModInternal(File modsDir, String mcVersion, String slug,
                                                    Set<String> visited, List<String> installedNames, int depth) throws Exception {
        if (slug == null || slug.trim().length() == 0 || depth > 5 || visited.size() > 28) return false;
        if (!visited.add(slug.trim().toLowerCase(Locale.US))) return false;
        if (!modsDir.exists()) modsDir.mkdirs();
        String versionUrl = "https://api.modrinth.com/v2/project/" + URLEncoder.encode(slug.trim(), "UTF-8") +
            "/version?game_versions=" + URLEncoder.encode("[\"" + mcVersion + "\"]", "UTF-8") +
            "&loaders=" + URLEncoder.encode("[\"fabric\"]", "UTF-8");
        JSONArray versions = new JSONArray(SafetyGuard.stripBom(httpGetString(versionUrl)));
        if (versions.length() == 0) return false;

        // Prefer stable "release" builds that explicitly list mcVersion; fall back to first compatible build.
        JSONObject version = null;
        for (int i = 0; i < versions.length(); i++) {
            JSONObject cand = versions.getJSONObject(i);
            if (!versionSupportsExactMcAndFabric(cand, mcVersion)) continue;
            if ("release".equalsIgnoreCase(cand.optString("version_type", ""))) {
                version = cand;
                break;
            }
        }
        if (version == null) {
            for (int i = 0; i < versions.length(); i++) {
                JSONObject cand = versions.getJSONObject(i);
                if (versionSupportsExactMcAndFabric(cand, mcVersion)) {
                    version = cand;
                    break;
                }
            }
        }
        if (version == null) return false;

        return installModrinthVersionObject(modsDir, mcVersion, version, visited, installedNames, depth);
    }

    private static boolean installModrinthVersionObject(File modsDir, String mcVersion, JSONObject version,
                                                        Set<String> visited, List<String> installedNames, int depth) throws Exception {
        String pid = version.optString("project_id", "");
        if (pid.length() > 0) visited.add(pid.toLowerCase(Locale.US));

        // Fabric aborts at startup when a required dependency jar is absent — resolve all required deps first!
        JSONArray deps = version.optJSONArray("dependencies");
        if (deps != null) {
            for (int i = 0; i < deps.length(); i++) {
                JSONObject dep = deps.getJSONObject(i);
                if (!"required".equals(dep.optString("dependency_type", ""))) continue;
                String depProjId = dep.optString("project_id", "").trim();
                String depVerId = dep.optString("version_id", "").trim();
                try {
                    if (depVerId.length() > 0 && !visited.contains("ver:" + depVerId.toLowerCase(Locale.US))) {
                        visited.add("ver:" + depVerId.toLowerCase(Locale.US));
                        JSONObject exactVer = new JSONObject(SafetyGuard.stripBom(
                            httpGetString("https://api.modrinth.com/v2/version/" + URLEncoder.encode(depVerId, "UTF-8"))));
                        if (versionSupportsExactMcAndFabric(exactVer, mcVersion)) {
                            installModrinthVersionObject(modsDir, mcVersion, exactVer, visited, installedNames, depth + 1);
                            continue;
                        }
                        if (depProjId.length() == 0) depProjId = exactVer.optString("project_id", "").trim();
                    }
                    if (depProjId.length() > 0) {
                        installFabricModInternal(modsDir, mcVersion, depProjId, visited, installedNames, depth + 1);
                    }
                } catch (Exception ignored) {
                }
            }
        }

        JSONArray files = version.getJSONArray("files");
        JSONObject primary = null;
        for (int i = 0; i < files.length(); i++) {
            JSONObject candidate = files.getJSONObject(i);
            if (candidate.optBoolean("primary", false)) { primary = candidate; break; }
        }
        if (primary == null && files.length() > 0) primary = files.getJSONObject(0);
        if (primary == null) return false;
        String fileName = primary.optString("filename", "");
        String downloadUrl = primary.optString("url", "");
        JSONObject hashes = primary.optJSONObject("hashes");
        String expectedSha1 = hashes != null ? hashes.optString("sha1", "") : "";
        if (fileName.length() == 0 || !downloadUrl.startsWith("https://")) return false;
        File dest = new File(modsDir, fileName);
        if (dest.exists() && dest.length() > 0 && isValidZipJar(dest)) {
            if (expectedSha1.length() == 0 || SafetyGuard.verifyFileHash(dest, "SHA-1", expectedSha1)) {
                // Same build already present: still retire other versions of this
                // mod so stale jars cannot linger as duplicates.
                retireSupersededModJars(modsDir, dest);
                return false;
            }
            dest.delete(); // repair corrupt/stale file
        }
        File tmp = new File(modsDir, fileName + ".tmp");
        httpDownloadFile(downloadUrl, tmp);
        if (!isValidZipJar(tmp) || (expectedSha1.length() > 0 && !SafetyGuard.verifyFileHash(tmp, "SHA-1", expectedSha1))) {
            tmp.delete();
            throw new Exception("Downloaded mod failed integrity check: " + fileName);
        }
        if (dest.exists()) dest.delete();
        if (!tmp.renameTo(dest)) {
            copyFile(tmp, dest);
            tmp.delete();
        }
        // Update hygiene: a verified new build supersedes every other jar of the
        // same Fabric mod id. Without this, updating a mod left the old version
        // enabled next to the new one (duplicate-mod conflicts/crashes).
        retireSupersededModJars(modsDir, dest);
        if (installedNames != null) installedNames.add(fileName);
        return true;
    }

    /**
     * Deletes every other jar in modsDir whose fabric.mod.json "id" matches the
     * just-installed jar (older versions of the same mod, enabled or disabled,
     * plus quarantined .incompatible/.duplicate/.missingdep copies). Identity is
     * the declared mod id, never filename guessing, so unrelated mods are safe.
     * No-op for non-Fabric files (no fabric.mod.json id).
     */
    public static void retireSupersededModJars(File modsDir, File newJar) {
        try {
            if (modsDir == null || newJar == null || !newJar.isFile()) return;
            JSONObject nm = readFabricModJson(newJar);
            if (nm == null) return;
            String nid = nm.optString("id", "").trim().toLowerCase(Locale.US);
            if (nid.length() == 0) return;
            File[] files = modsDir.listFiles();
            if (files == null) return;
            for (int i = 0; i < files.length; i++) {
                File f = files[i];
                if (!f.isFile() || f.getName().equals(newJar.getName())) continue;
                String low = f.getName().toLowerCase(Locale.US);
                boolean jarLike = low.endsWith(".jar") || low.endsWith(".disabled")
                        || low.endsWith(".incompatible") || low.endsWith(".duplicate")
                        || low.endsWith(".missingdep") || low.endsWith(".corrupt");
                if (!jarLike) continue;
                JSONObject om = readFabricModJson(f);
                if (om == null) continue;
                String oid = om.optString("id", "").trim().toLowerCase(Locale.US);
                if (nid.equals(oid)) f.delete();
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isValidZipJar(File jar) {
        if (jar == null || !jar.isFile() || jar.length() < 64) return false;
        java.util.zip.ZipFile zf = null;
        try {
            zf = new java.util.zip.ZipFile(jar);
            return zf.size() > 0;
        } catch (Throwable t) {
            return false;
        } finally {
            if (zf != null) try { zf.close(); } catch (Throwable ignored) {}
        }
    }

    private static JSONObject readFabricModJson(File jar) {
        java.util.zip.ZipFile zf = null;
        try {
            zf = new java.util.zip.ZipFile(jar);
            ZipEntry ze = zf.getEntry("fabric.mod.json");
            if (ze == null) return null;
            InputStream in = zf.getInputStream(ze);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) baos.write(buf, 0, n);
            in.close();
            return new JSONObject(SafetyGuard.stripBom(new String(baos.toByteArray(), "UTF-8")));
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (zf != null) try { zf.close(); } catch (Throwable ignored) {}
        }
    }

    private static int[] parseMcSemver(String v) {
        if (v == null) return null;
        String clean = v.trim();
        int dash = clean.indexOf('-');
        if (dash > 0) clean = clean.substring(0, dash);
        int plus = clean.indexOf('+');
        if (plus > 0) clean = clean.substring(0, plus);
        String[] parts = clean.split("\\.");
        if (parts.length == 0 || parts.length > 4) return null;
        int[] nums = new int[] { 0, 0, 0 };
        for (int i = 0; i < Math.min(parts.length, 3); i++) {
            String p = parts[i].trim();
            if ("x".equalsIgnoreCase(p) || "*".equals(p)) return null;
            try {
                nums[i] = Integer.parseInt(p);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return nums;
    }

    private static int compareSemver(int[] a, int[] b) {
        for (int i = 0; i < 3; i++) {
            if (a[i] != b[i]) return a[i] < b[i] ? -1 : 1;
        }
        return 0;
    }

    private static boolean matchesSingleMcToken(String token, int[] actual) {
        if (token == null) return true;
        String t = token.trim();
        if (t.length() == 0 || "*".equals(t)) return true;

        // Wildcard patterns like "1.21.x", "1.21.*", "1.x"
        if (t.contains("x") || t.contains("X") || t.contains("*")) {
            String stripped = t.startsWith("=") ? t.substring(1).trim() : t;
            String[] parts = stripped.split("\\.");
            for (int i = 0; i < Math.min(parts.length, 3); i++) {
                String p = parts[i].trim();
                if ("x".equalsIgnoreCase(p) || "*".equals(p)) return true;
                try {
                    if (Integer.parseInt(p) != actual[i]) return false;
                } catch (NumberFormatException e) {
                    return true;
                }
            }
            return true;
        }

        if (t.startsWith(">=")) {
            int[] target = parseMcSemver(t.substring(2));
            return target == null || compareSemver(actual, target) >= 0;
        }
        if (t.startsWith("<=")) {
            int[] target = parseMcSemver(t.substring(2));
            return target == null || compareSemver(actual, target) <= 0;
        }
        if (t.startsWith(">")) {
            int[] target = parseMcSemver(t.substring(1));
            return target == null || compareSemver(actual, target) > 0;
        }
        if (t.startsWith("<")) {
            int[] target = parseMcSemver(t.substring(1));
            return target == null || compareSemver(actual, target) < 0;
        }
        if (t.startsWith("~")) {
            String rest = t.substring(1).trim();
            int[] target = parseMcSemver(rest);
            if (target == null) return true;
            if (compareSemver(actual, target) < 0) return false;
            int[] upper = new int[] { target[0], target[1] + 1, 0 };
            return compareSemver(actual, upper) < 0;
        }
        if (t.startsWith("^")) {
            String rest = t.substring(1).trim();
            int[] target = parseMcSemver(rest);
            if (target == null) return true;
            if (compareSemver(actual, target) < 0) return false;
            int[] upper = new int[] { target[0] + 1, 0, 0 };
            return compareSemver(actual, upper) < 0;
        }
        if (t.startsWith("=")) {
            int[] target = parseMcSemver(t.substring(1));
            return target == null || compareSemver(actual, target) == 0;
        }
        int[] exact = parseMcSemver(t);
        return exact == null || compareSemver(actual, exact) == 0;
    }

    private static boolean matchesMcConstraintString(String constraint, int[] actual) {
        if (constraint == null) return true;
        String trimmed = constraint.trim();
        if (trimmed.length() == 0 || "*".equals(trimmed)) return true;
        // Support "||" OR groups and space-separated AND tokens (Fabric Loader predicate syntax).
        String[] orGroups = trimmed.split("\\|\\|");
        for (int g = 0; g < orGroups.length; g++) {
            String group = orGroups[g].trim();
            if (group.length() == 0) continue;
            String[] andTokens = group.split("\\s+");
            boolean allOk = true;
            for (int i = 0; i < andTokens.length; i++) {
                if (!matchesSingleMcToken(andTokens[i], actual)) {
                    allOk = false;
                    break;
                }
            }
            if (allOk) return true;
        }
        return false;
    }

    /** Checks if a fabric.mod.json depends.minecraft constraint strictly rejects the profile's mcVersion. */
    private static boolean isStrictlyIncompatibleMc(Object mcDepObj, String mcVersion) {
        if (mcDepObj == null || mcVersion == null || mcVersion.length() == 0) return false;
        int[] actual = parseMcSemver(mcVersion);
        if (actual == null) return false;
        // Fabric Loader treats JSONArray as OR (at least one entry must match mcVersion).
        if (mcDepObj instanceof JSONArray) {
            JSONArray arr = (JSONArray) mcDepObj;
            if (arr.length() == 0) return false;
            for (int i = 0; i < arr.length(); i++) {
                if (matchesMcConstraintString(arr.optString(i, ""), actual)) return false;
            }
            return true;
        }
        return !matchesMcConstraintString(mcDepObj.toString(), actual);
    }

    private static boolean isUnobfuscatedMc(String mcVersion) {
        if (mcVersion == null) return false;
        int[] v = parseMcSemver(mcVersion);
        return v != null && v[0] >= 26;
    }

    /**
     * Checks if a Fabric mod's accessWidener / classTweaker header targets a different runtime namespace
     * (e.g. MC 26.x "official" unobfuscated mappings vs MC 1.x "intermediary" mappings),
     * which otherwise crashes FabricLoaderImpl.loadClassTweakers with ClassTweakerFormatException.
     */
    private static String checkClassTweakerNamespaceConflict(File jar, JSONObject fmj, String mcVersion) {
        if (jar == null || fmj == null || mcVersion == null) return null;
        List<String> tweakerPaths = new ArrayList<String>();
        String aw = fmj.optString("accessWidener", "").trim();
        if (aw.length() > 0) tweakerPaths.add(aw);
        String ct = fmj.optString("classTweaker", "").trim();
        if (ct.length() > 0 && !tweakerPaths.contains(ct)) tweakerPaths.add(ct);
        if (tweakerPaths.isEmpty()) return null;

        boolean expectOfficial = isUnobfuscatedMc(mcVersion);
        java.util.zip.ZipFile zf = null;
        try {
            zf = new java.util.zip.ZipFile(jar);
            for (int i = 0; i < tweakerPaths.size(); i++) {
                String path = tweakerPaths.get(i);
                ZipEntry ze = zf.getEntry(path);
                if (ze == null && path.startsWith("/")) ze = zf.getEntry(path.substring(1));
                if (ze == null) continue;
                InputStream in = zf.getInputStream(ze);
                try {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buf = new byte[256];
                    int n = in.read(buf);
                    if (n > 0) baos.write(buf, 0, n);
                    String head = SafetyGuard.stripBom(new String(baos.toByteArray(), "UTF-8"));
                    String[] lines = head.split("\\r?\\n");
                    for (int l = 0; l < lines.length; l++) {
                        String line = lines[l].trim();
                        if (line.length() == 0 || line.startsWith("#")) continue;
                        String[] parts = line.split("\\s+");
                        if (parts.length >= 3) {
                            String ns = parts[2].trim().toLowerCase(Locale.US);
                            if (!expectOfficial && ("official".equals(ns) || "named".equals(ns))) {
                                return "classTweaker/accessWidener namespace '" + ns + "' != runtime 'intermediary'";
                            }
                            if (expectOfficial && "intermediary".equals(ns)) {
                                return "classTweaker/accessWidener namespace 'intermediary' != runtime 'official'";
                            }
                        }
                        break;
                    }
                } finally {
                    try { in.close(); } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (zf != null) try { zf.close(); } catch (Throwable ignored) {}
        }
        return null;
    }

    /**
     * Detects unobfuscated MC 26.x mods accidentally mixed into an obfuscated MC 1.x profile (or vice versa)
     * via filename markers (e.g. -26.3- / +mc26.3) or fabric-api/minecraft recommends/depends metadata.
     */
    private static String checkCrossEraMcMismatch(String fileName, JSONObject fmj, String mcVersion) {
        if (mcVersion == null || mcVersion.length() == 0) return null;
        if (!isUnobfuscatedMc(mcVersion)) {
            if (fileName != null && fileName.matches("(?i).*[-_+](?:mc)?26\\.\\d+(?:[-_+.]|$).*")) {
                return "filename targets unobfuscated MC 26.x (profile is " + mcVersion + ")";
            }
            if (fmj != null) {
                JSONObject recommends = fmj.optJSONObject("recommends");
                if (recommends != null) {
                    String fapiRec = recommends.optString("fabric-api", "");
                    if (fapiRec.contains("+26.")) {
                        return "recommends MC 26.x fabric-api (" + fapiRec + ", profile is " + mcVersion + ")";
                    }
                }
                JSONObject depends = fmj.optJSONObject("depends");
                if (depends != null) {
                    String fapiDep = depends.optString("fabric-api", "");
                    if (fapiDep.contains("+26.")) {
                        return "depends on MC 26.x fabric-api (" + fapiDep + ", profile is " + mcVersion + ")";
                    }
                }
            }
        }
        return null;
    }

    /**
     * Full PC-style mod safety engine for mobile:
     * 1. Quarantines corrupt/empty jars (.corrupt) so core mods auto-repair.
     * 2. Detects strictly incompatible MC-version mods, ClassTweaker/AccessWidener namespace mismatches
     *    (e.g. MC 26.x "official" vs MC 1.x "intermediary"), and cross-era 26.x jars, auto-replacing them with
     *    compatible mcVersion builds from Modrinth or disabling them (.incompatible).
     * 3. Detects duplicate Fabric mod IDs and disables older duplicates (.duplicate).
     */
    /**
     * Renames unreadable/corrupt shader zips to {@code .corrupt} before launch. Valid packs and
     * disabled packs are untouched. This prevents Iris from crashing on a truncated download.
     */
    public static void sanitizeShaderpacks(Context ctx, File profileDir) {
        if (profileDir == null) return;
        File dir = new File(profileDir, "shaderpacks");
        File[] files = dir.listFiles();
        if (files == null) return;
        int quarantined = 0;
        boolean validShaderZip = false;
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (!f.isFile() || !f.getName().toLowerCase(Locale.US).endsWith(".zip")) continue;
            java.util.zip.ZipFile zf = null;
            try {
                zf = new java.util.zip.ZipFile(f);
                zf.entries();
                validShaderZip = true;
            } catch (Throwable t) {
                File q = new File(dir, f.getName() + ".corrupt");
                if (q.exists()) q.delete();
                if (f.renameTo(q)) quarantined++;
            } finally {
                if (zf != null) try { zf.close(); } catch (Throwable ignored) {}
            }
        }
        if (quarantined > 0) {
            LauncherLog.append(ctx, "SHADERS", "Quarantined " + quarantined + " corrupt shader pack(s)");
        }
        // Crash-loop breaker: the selected pack stays enabled in iris.properties /
        // options.txt after a crash, so the next launch crashes again before the
        // player can turn shaders off in-game. If the previous session for this
        // profile ended in a crash, deselect the pack so the game can start clean.
        if (validShaderZip && ctx != null) {
            try {
                JSONObject marker = CrossProcessFlags.read(ctx, CrossProcessFlags.SESSION_FILE);
                String status = marker != null ? marker.optString("status", "") : "";
                String markerDir = marker != null ? marker.optString("gameDir", "") : "";
                boolean crashed = status.length() > 0 && !"CLEAN_EXIT".equals(status)
                        && !"RUNNING".equals(status) && !"NATIVE_BOOTING".equals(status);
                boolean sameProfile = markerDir.length() == 0
                        || new File(markerDir).getAbsolutePath().equals(profileDir.getAbsolutePath());
                if (crashed && sameProfile && disableSelectedShaderPack(profileDir)) {
                    LauncherLog.append(ctx, "SHADERS", "Previous session crashed (" + status
                            + "); disabled selected shader pack to break the crash loop");
                }
            } catch (Throwable ignored) {}
        }
    }

    /** Removes the selected shader pack from Iris/OptiFine config so the next launch is vanilla-clean. */
    private static boolean disableSelectedShaderPack(File profileDir) {
        boolean changed = false;
        changed |= clearShaderSelection(new File(new File(profileDir, "config"), "iris.properties"), true);
        changed |= clearShaderSelection(new File(profileDir, "options.txt"), false);
        return changed;
    }

    private static boolean clearShaderSelection(File f, boolean irisProps) {
        if (f == null || !f.isFile()) return false;
        java.io.BufferedReader br = null;
        java.io.FileOutputStream fos = null;
        boolean changed = false;
        try {
            StringBuilder sb = new StringBuilder();
            br = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                String t = line.trim();
                String lower = t.toLowerCase(Locale.US);
                if (irisProps && lower.startsWith("enableshaderpack")) {
                    if (!lower.contains("false")) changed = true;
                    sb.append("enableShaderPack=false\n");
                    continue;
                }
                if (lower.startsWith("shaderpack=") || lower.startsWith("shaderpack:")) {
                    changed = true;
                    continue; // drop selection (Iris keeps the zip; nothing loads until re-picked)
                }
                sb.append(line).append("\n");
            }
            if (changed) {
                fos = new java.io.FileOutputStream(f);
                fos.write(sb.toString().getBytes("UTF-8"));
                fos.flush();
            }
        } catch (Throwable ignored) {
            return false;
        } finally {
            try { if (br != null) br.close(); } catch (Throwable ignored) {}
            try { if (fos != null) fos.close(); } catch (Throwable ignored) {}
        }
        return changed;
    }

    public static void sanitizeAndFixProfileMods(Context ctx, File modsDir, String mcVersion) {
        sanitizeAndFixProfileModsInternal(ctx, modsDir, mcVersion, true);
    }

    private static void sanitizeAndFixProfileModsInternal(Context ctx, File modsDir, String mcVersion, boolean allowAutoReplace) {
        if (modsDir == null || !modsDir.isDirectory()) return;
        File[] files = modsDir.listFiles();
        if (files == null || files.length == 0) return;

        Map<String, File> seenModIds = new LinkedHashMap<String, File>();
        List<String> autoReplaceIds = new ArrayList<String>();
        int fixed = 0;

        // Sort newest-first so the newest/freshly-installed mod wins duplicate checks.
        Arrays.sort(files, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                boolean aMatch = a.getName().contains(mcVersion);
                boolean bMatch = b.getName().contains(mcVersion);
                if (aMatch != bMatch) return aMatch ? -1 : 1;
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });

        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (!f.isFile()) continue;
            String name = f.getName();
            if (!name.toLowerCase(Locale.US).endsWith(".jar")) continue;

            // 1. Corrupt / truncated jar quarantine
            if (!isValidZipJar(f)) {
                File q = new File(modsDir, name + ".corrupt");
                if (q.exists()) q.delete();
                f.renameTo(q);
                fixed++;
                LauncherLog.append(ctx, "MOD_SAFETY", "Quarantined corrupt jar: " + name);
                continue;
            }

            JSONObject fmj = readFabricModJson(f);
            if (fmj == null) continue;
            String modId = fmj.optString("id", "").trim().toLowerCase(Locale.US);
            if (modId.length() == 0) continue;

            // 2. Incompatible MC version, AccessWidener/ClassTweaker namespace, or 26.x cross-era mismatch
            if (!"minevex-client".equals(modId) && !"fabric-api".equals(modId) && !"fabric".equals(modId)) {
                JSONObject depends = fmj.optJSONObject("depends");
                Object mcDep = depends != null ? depends.opt("minecraft") : null;
                String badReason = null;
                boolean canAutoReplace = false;
                if (isStrictlyIncompatibleMc(mcDep, mcVersion)) {
                    badReason = "requires MC " + mcDep + ", profile is " + mcVersion;
                } else {
                    String nsErr = checkClassTweakerNamespaceConflict(f, fmj, mcVersion);
                    if (nsErr != null) {
                        badReason = nsErr;
                        canAutoReplace = true;
                    } else {
                        String eraErr = checkCrossEraMcMismatch(name, fmj, mcVersion);
                        if (eraErr != null) {
                            badReason = eraErr;
                            canAutoReplace = true;
                        }
                    }
                }
                if (badReason != null) {
                    File q = new File(modsDir, name + ".incompatible");
                    if (q.exists()) q.delete();
                    f.renameTo(q);
                    fixed++;
                    LauncherLog.append(ctx, "MOD_SAFETY", "Disabled incompatible mod " + modId
                            + " (" + name + ": " + badReason + ")");
                    if (allowAutoReplace && canAutoReplace && !autoReplaceIds.contains(modId)) {
                        autoReplaceIds.add(modId);
                    }
                    continue;
                }
            }

            // 3. Duplicate mod ID quarantine
            if (seenModIds.containsKey(modId)) {
                File keeper = seenModIds.get(modId);
                File q = new File(modsDir, name + ".duplicate");
                if (q.exists()) q.delete();
                f.renameTo(q);
                fixed++;
                LauncherLog.append(ctx, "MOD_SAFETY", "Disabled duplicate mod '" + modId
                        + "': " + name + " (kept " + keeper.getName() + ")");
            } else {
                seenModIds.put(modId, f);
            }
        }

        // Auto-replace any quarantined 26.x/namespace-mismatched mods with genuine mcVersion builds from Modrinth,
        // then re-validate without recursion so a bad download is immediately rejected.
        if (allowAutoReplace && !autoReplaceIds.isEmpty()) {
            boolean replacedAny = false;
            for (int i = 0; i < autoReplaceIds.size(); i++) {
                String id = autoReplaceIds.get(i);
                if (tryAutoInstallMissingDep(ctx, modsDir, mcVersion, id)) {
                    replacedAny = true;
                }
            }
            if (replacedAny) {
                sanitizeAndFixProfileModsInternal(ctx, modsDir, mcVersion, false);
            }
        }
        if (fixed > 0) {
            LauncherLog.append(ctx, "MOD_SAFETY", "Mod safety pass fixed " + fixed + " issue(s) for MC " + mcVersion);
        }
    }

    /** Maps Fabric mod IDs whose Modrinth project slug differs from their fabric.mod.json id. */
    private static String mapFabricModIdToModrinthSlug(String modId) {
        if (modId == null) return "";
        String id = modId.trim().toLowerCase(Locale.US);
        if ("yet_another_config_lib_v3".equals(id) || "yet-another-config-lib".equals(id) || "yacl".equals(id)) return "yacl";
        if ("forgeconfigapiport".equals(id) || "forge-config-api-port".equals(id)) return "forge-config-api-port";
        if ("ukus-armor-hud".equals(id)) return "ukus-armor-hud";
        if ("ukulib".equals(id)) return "ukulib";
        if ("walksylib".equals(id)) return "walksylib";
        if ("cloth-config".equals(id) || "cloth-config2".equals(id)) return "cloth-config";
        if ("architectury".equals(id)) return "architectury-api";
        if ("owo".equals(id) || "owo-lib".equals(id)) return "owo-lib";
        if ("puzzleslib".equals(id)) return "puzzles-lib";
        if ("cardinal-components".equals(id) || "cardinal-components-base".equals(id)) return "cardinal-components-api";
        if ("supermartijn642corelib".equals(id)) return "supermartijn642s-core-lib";
        if ("supermartijn642configlib".equals(id)) return "supermartijn642s-config-lib";
        if ("completeconfig-base".equals(id) || "completeconfig".equals(id)) return "completeconfig";
        if ("fzzy_config".equals(id)) return "fzzy-config";
        if ("resourcefullib".equals(id)) return "resourceful-lib";
        if ("prism".equals(id)) return "prism-lib";
        if ("satin".equals(id)) return "satin-api";
        if ("polymer-core".equals(id) || "polymer-bundled".equals(id)) return "polymer";
        if ("balm-fabric".equals(id)) return "balm";
        if ("fabric".equals(id) || "fabric-api".equals(id)) return "fabric-api";
        if ("iris".equals(id)) return "iris";
        if ("sodium".equals(id)) return "sodium";
        if ("entity_model_features".equals(id)) return "entity-model-features";
        if ("entity_texture_features".equals(id)) return "entity-texture-features";
        if ("cape-provider".equals(id)) return "capes";
        return id.replace('_', '-');
    }

    private static boolean isBuiltInFabricDep(String depId, boolean hasFabricApi) {
        if (depId == null || depId.length() == 0) return true;
        String id = depId.trim().toLowerCase(Locale.US);
        if ("minecraft".equals(id) || "java".equals(id) || "fabricloader".equals(id)
                || "mixinextras".equals(id) || "org_jetbrains_annotations".equals(id)) {
            return true;
        }
        if (hasFabricApi && ("fabric".equals(id) || "fabric-api".equals(id) || id.startsWith("fabric-"))) {
            // fabric-language-kotlin / fabric-language-scala are separate mods, NOT inside fabric-api!
            if (id.startsWith("fabric-language-")) return false;
            return true;
        }
        return false;
    }

    /** Collects all provided mod IDs and their declared versions from a jar's fabric.mod.json AND nested Jar-in-Jar entries. */
    private static void collectProvidedModVersionsFromJar(File jar, Map<String, String> outVersions) {
        java.util.zip.ZipFile zf = null;
        try {
            zf = new java.util.zip.ZipFile(jar);
            ZipEntry rootEntry = zf.getEntry("fabric.mod.json");
            if (rootEntry == null) return;
            JSONObject rootFmj = readJsonFromStream(zf.getInputStream(rootEntry));
            if (rootFmj == null) return;
            addFmjProvidedVersions(rootFmj, outVersions);

            // Inspect nested Jar-in-Jar entries declared in fabric.mod.json "jars" array
            JSONArray nestedJars = rootFmj.optJSONArray("jars");
            if (nestedJars != null) {
                for (int i = 0; i < nestedJars.length(); i++) {
                    JSONObject je = nestedJars.optJSONObject(i);
                    if (je == null) continue;
                    String nestedPath = je.optString("file", "");
                    if (nestedPath.length() == 0) continue;
                    ZipEntry nestedZipEntry = zf.getEntry(nestedPath);
                    if (nestedZipEntry == null) continue;
                    java.util.zip.ZipInputStream zis = null;
                    try {
                        zis = new java.util.zip.ZipInputStream(zf.getInputStream(nestedZipEntry));
                        ZipEntry inner;
                        while ((inner = zis.getNextEntry()) != null) {
                            if ("fabric.mod.json".equals(inner.getName())) {
                                JSONObject innerFmj = readJsonFromStreamNoClose(zis);
                                if (innerFmj != null) addFmjProvidedVersions(innerFmj, outVersions);
                                break;
                            }
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        if (zis != null) try { zis.close(); } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (zf != null) try { zf.close(); } catch (Throwable ignored) {}
        }
    }

    private static void addFmjProvidedVersions(JSONObject fmj, Map<String, String> out) {
        String id = fmj.optString("id", "").trim().toLowerCase(Locale.US);
        String ver = fmj.optString("version", "").trim();
        if (id.length() > 0) out.put(id, ver);
        JSONArray provides = fmj.optJSONArray("provides");
        if (provides != null) {
            for (int i = 0; i < provides.length(); i++) {
                String p = provides.optString(i, "").trim().toLowerCase(Locale.US);
                if (p.length() > 0 && !out.containsKey(p)) out.put(p, ver);
            }
        }
    }

    private static JSONObject readJsonFromStream(InputStream in) {
        try {
            return readJsonFromStreamNoClose(in);
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
    }

    private static JSONObject readJsonFromStreamNoClose(InputStream in) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) baos.write(buf, 0, n);
            return new JSONObject(SafetyGuard.stripBom(new String(baos.toByteArray(), "UTF-8")));
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Attempts to resolve and install a missing Fabric mod ID from Modrinth (direct slug -> raw ID -> Modrinth search). */
    private static boolean tryAutoInstallMissingDep(Context ctx, File modsDir, String mcVersion, String missingId) {
        String mapped = mapFabricModIdToModrinthSlug(missingId);
        List<String> candidates = new ArrayList<String>();
        if (mapped.length() > 0) candidates.add(mapped);
        if (!missingId.equalsIgnoreCase(mapped)) candidates.add(missingId);
        String underscored = missingId.replace('-', '_');
        if (!candidates.contains(underscored)) candidates.add(underscored);

        for (int i = 0; i < candidates.size(); i++) {
            try {
                if (installFabricMod(modsDir, mcVersion, candidates.get(i))) {
                    LauncherLog.append(ctx, "MOD_DEPS", "Auto-installed missing dependency '" + missingId + "' via slug '" + candidates.get(i) + "'");
                    return true;
                }
            } catch (Throwable ignored) {}
        }

        // Fallback: search Modrinth for Fabric mods compatible with mcVersion matching this mod ID.
        try {
            String facets = "[[\"project_type:mod\"],[\"categories:fabric\"],[\"versions:" + mcVersion + "\"]]";
            String searchUrl = "https://api.modrinth.com/v2/search?query=" + URLEncoder.encode(missingId, "UTF-8")
                    + "&facets=" + URLEncoder.encode(facets, "UTF-8") + "&limit=4";
            JSONObject root = new JSONObject(SafetyGuard.stripBom(httpGetString(searchUrl)));
            JSONArray hits = root.optJSONArray("hits");
            if (hits != null) {
                String cleanMissing = missingId.replace("_", "").replace("-", "").toLowerCase(Locale.US);
                for (int i = 0; i < hits.length(); i++) {
                    JSONObject h = hits.optJSONObject(i);
                    if (h == null) continue;
                    String slug = h.optString("slug", "").trim();
                    String title = h.optString("title", "").trim();
                    String cleanSlug = slug.replace("_", "").replace("-", "").toLowerCase(Locale.US);
                    String cleanTitle = title.replace("_", "").replace("-", "").replace(" ", "").toLowerCase(Locale.US);
                    if (cleanSlug.equals(cleanMissing) || cleanTitle.equals(cleanMissing)
                            || cleanSlug.contains(cleanMissing) || cleanMissing.contains(cleanSlug)) {
                        try {
                            if (installFabricMod(modsDir, mcVersion, slug)) {
                                LauncherLog.append(ctx, "MOD_DEPS", "Auto-installed missing dependency '" + missingId + "' via Modrinth search ('" + slug + "')");
                                return true;
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /**
     * Scans all active Fabric mods in modsDir, auto-downloads any missing required dependencies from Modrinth
     * (including transitive deps), auto-repairs or disables inter-mod version mismatches (e.g. Iris requiring
     * Sodium 0.9.x while Sodium 0.8.14 is installed), and disables mods with unresolvable missing deps or breaks
     * so Fabric Loader boots cleanly instead of crashing with "Incompatible mods found!".
     */
    public static void resolveMissingFabricDependencies(Context ctx, File modsDir, String mcVersion, InstallProgress cb) {
        if (modsDir == null || !modsDir.isDirectory()) return;
        Set<String> attemptedDownloads = new HashSet<String>();
        Set<String> attemptedRepairs = new HashSet<String>();

        for (int pass = 0; pass < 3; pass++) {
            File[] files = modsDir.listFiles();
            if (files == null || files.length == 0) return;

            Map<String, String> providedVersions = new LinkedHashMap<String, String>();
            boolean hasFabricApi = hasValidFabricApiJar(modsDir);
            List<File> activeJars = new ArrayList<File>();

            for (int i = 0; i < files.length; i++) {
                File f = files[i];
                if (!f.isFile() || !f.getName().toLowerCase(Locale.US).endsWith(".jar")) continue;
                activeJars.add(f);
                collectProvidedModVersionsFromJar(f, providedVersions);
            }
            Set<String> provided = providedVersions.keySet();
            if (provided.contains("fabric-api") || provided.contains("fabric")) hasFabricApi = true;

            // Phase A: Detect inter-mod dependency version mismatches (e.g. Iris 1.11.7+mc26.3 requiring Sodium 0.9.x
            // while Sodium 0.8.14+mc1.21.11 is installed) and explicit "breaks" conflicts.
            boolean repairedOrQuarantinedMismatch = false;
            for (int i = 0; i < activeJars.size(); i++) {
                File f = activeJars.get(i);
                if (!f.isFile()) continue;
                JSONObject fmj = readFabricModJson(f);
                if (fmj == null) continue;
                String modId = fmj.optString("id", "").trim().toLowerCase(Locale.US);
                if ("minevex-client".equals(modId) || "fabric-api".equals(modId) || "fabric".equals(modId)) continue;

                String conflictReason = null;
                JSONObject deps = fmj.optJSONObject("depends");
                if (deps != null) {
                    Iterator<String> keys = deps.keys();
                    while (keys.hasNext()) {
                        String depKey = keys.next();
                        if (depKey == null) continue;
                        String depId = depKey.trim().toLowerCase(Locale.US);
                        if (isBuiltInFabricDep(depId, hasFabricApi)) continue;
                        String installedVer = providedVersions.get(depId);
                        if (installedVer == null || installedVer.length() == 0) continue;
                        Object constraint = deps.opt(depKey);
                        if (isStrictlyIncompatibleMc(constraint, installedVer)) {
                            conflictReason = "requires " + depId + " " + constraint + " (installed: " + installedVer + ")";
                            break;
                        }
                    }
                }
                if (conflictReason == null) {
                    JSONObject breaksObj = fmj.optJSONObject("breaks");
                    if (breaksObj != null) {
                        Iterator<String> bKeys = breaksObj.keys();
                        while (bKeys.hasNext()) {
                            String bKey = bKeys.next();
                            if (bKey == null) continue;
                            String bId = bKey.trim().toLowerCase(Locale.US);
                            if (bId.equals(modId) || isBuiltInFabricDep(bId, hasFabricApi)) continue;
                            String installedVer = providedVersions.get(bId);
                            if (installedVer == null || installedVer.length() == 0) continue;
                            Object bConstraint = breaksObj.opt(bKey);
                            // If installed version MATCHES the breaks range, this mod breaks the installed mod.
                            if (!isStrictlyIncompatibleMc(bConstraint, installedVer)) {
                                conflictReason = "breaks installed " + bId + " (" + installedVer + ")";
                                break;
                            }
                        }
                    }
                }

                if (conflictReason != null) {
                    File q = new File(modsDir, f.getName() + ".incompatible");
                    if (q.exists()) q.delete();
                    if (f.renameTo(q)) {
                        repairedOrQuarantinedMismatch = true;
                        LauncherLog.append(ctx, "MOD_DEPS", "Disabled version-mismatched mod '" + modId + "' ("
                                + f.getName() + ") — " + conflictReason);
                        // Try once to auto-install a compatible build of this mod for mcVersion from Modrinth.
                        if (pass < 2 && modId.length() > 0 && attemptedRepairs.add(modId)) {
                            emit(cb, 42, "Replacing incompatible " + modId + " for MC " + mcVersion + "...");
                            tryAutoInstallMissingDep(ctx, modsDir, mcVersion, modId);
                        }
                    }
                }
            }
            if (repairedOrQuarantinedMismatch) {
                sanitizeAndFixProfileMods(ctx, modsDir, mcVersion);
                continue;
            }

            // Phase B: Detect missing required dependencies.
            Set<String> missingDeps = new HashSet<String>();
            for (int i = 0; i < activeJars.size(); i++) {
                JSONObject fmj = readFabricModJson(activeJars.get(i));
                if (fmj == null) continue;
                JSONObject deps = fmj.optJSONObject("depends");
                if (deps == null) continue;
                Iterator<String> keys = deps.keys();
                while (keys.hasNext()) {
                    String depKey = keys.next();
                    if (depKey == null) continue;
                    String depId = depKey.trim().toLowerCase(Locale.US);
                    if (isBuiltInFabricDep(depId, hasFabricApi)) continue;
                    if (!provided.contains(depId)) {
                        missingDeps.add(depId);
                    }
                }
            }

            if (missingDeps.isEmpty()) return;

            boolean downloadedAny = false;
            if (pass < 2) {
                for (String missingId : missingDeps) {
                    if (!attemptedDownloads.add(missingId)) continue;
                    emit(cb, 42, "Auto-installing missing dependency: " + missingId + "...");
                    if (tryAutoInstallMissingDep(ctx, modsDir, mcVersion, missingId)) {
                        downloadedAny = true;
                    }
                }
                if (downloadedAny) {
                    sanitizeAndFixProfileMods(ctx, modsDir, mcVersion);
                    continue;
                }
            }

            // Final pass: if any user mod STILL has an unresolvable missing required dependency,
            // disable only that mod (.missingdep) so Fabric boots cleanly instead of crashing.
            int quarantined = 0;
            for (int i = 0; i < activeJars.size(); i++) {
                File f = activeJars.get(i);
                if (!f.isFile()) continue;
                JSONObject fmj = readFabricModJson(f);
                if (fmj == null) continue;
                String modId = fmj.optString("id", "").trim().toLowerCase(Locale.US);
                if ("minevex-client".equals(modId) || "fabric-api".equals(modId) || "fabric".equals(modId)) continue;
                JSONObject deps = fmj.optJSONObject("depends");
                if (deps == null) continue;
                StringBuilder missingForThis = new StringBuilder();
                Iterator<String> keys = deps.keys();
                while (keys.hasNext()) {
                    String depId = keys.next().trim().toLowerCase(Locale.US);
                    if (isBuiltInFabricDep(depId, hasFabricApi)) continue;
                    if (!provided.contains(depId)) {
                        if (missingForThis.length() > 0) missingForThis.append(", ");
                        missingForThis.append(depId);
                    }
                }
                if (missingForThis.length() > 0) {
                    File q = new File(modsDir, f.getName() + ".missingdep");
                    if (q.exists()) q.delete();
                    if (f.renameTo(q)) {
                        quarantined++;
                        LauncherLog.append(ctx, "MOD_DEPS", "Disabled mod '" + modId + "' (" + f.getName()
                                + ") — missing required dependency: " + missingForThis.toString());
                    }
                }
            }
            if (quarantined > 0) {
                LauncherLog.append(ctx, "MOD_DEPS", "Disabled " + quarantined + " mod(s) with unresolvable dependencies to prevent startup crash");
            }
            return;
        }
    }

    private static final String DELETED_MODS_FILE = ".minevex_deleted_mods.json";

    private static String normalizeModKey(String s) {
        if (s == null) return "";
        return s.trim().toLowerCase(Locale.US).replace('_', '-');
    }

    /** Loads the per-profile set of mods explicitly deleted by the user so auto-sync never re-downloads them. */
    public static Set<String> loadDeletedMods(File profileDir) {
        Set<String> out = new HashSet<String>();
        if (profileDir == null) return out;
        File f = new File(profileDir, DELETED_MODS_FILE);
        if (!f.isFile()) return out;
        try {
            FileInputStream fis = new FileInputStream(f);
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[2048];
                int n;
                while ((n = fis.read(buf)) != -1) baos.write(buf, 0, n);
                JSONArray arr = new JSONArray(new String(baos.toByteArray(), StandardCharsets.UTF_8));
                for (int i = 0; i < arr.length(); i++) {
                    String k = normalizeModKey(arr.optString(i, ""));
                    if (k.length() > 0) out.add(k);
                }
            } finally {
                fis.close();
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static void saveDeletedMods(File profileDir, Set<String> keys) {
        if (profileDir == null) return;
        try {
            if (!profileDir.exists()) profileDir.mkdirs();
            JSONArray arr = new JSONArray();
            for (String k : keys) {
                if (k != null && k.length() > 0) arr.put(k);
            }
            File target = new File(profileDir, DELETED_MODS_FILE);
            File tmp = new File(profileDir, DELETED_MODS_FILE + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            try {
                fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                fos.flush();
                try { fos.getFD().sync(); } catch (Throwable ignored) {}
            } finally {
                fos.close();
            }
            if (target.exists()) target.delete();
            if (!tmp.renameTo(target)) {
                copyFile(tmp, target);
                tmp.delete();
            }
        } catch (Throwable ignored) {}
    }

    /** Records a mod jar's fabric.mod.json ID, mapped Modrinth slug, and filename stem before deletion so it never comes back. */
    public static void recordDeletedMod(File modFile) {
        if (modFile == null || !modFile.isFile()) return;
        File modsDir = modFile.getParentFile();
        if (modsDir == null || !"mods".equalsIgnoreCase(modsDir.getName())) return;
        File profileDir = modsDir.getParentFile();
        if (profileDir == null) return;

        Set<String> deleted = loadDeletedMods(profileDir);
        JSONObject fmj = readFabricModJson(modFile);
        if (fmj != null) {
            String modId = normalizeModKey(fmj.optString("id", ""));
            if (modId.length() > 0 && !"fabric-api".equals(modId) && !"fabric".equals(modId) && !"minevex-client".equals(modId)) {
                deleted.add(modId);
                String mappedSlug = normalizeModKey(mapFabricModIdToModrinthSlug(modId));
                if (mappedSlug.length() > 0) deleted.add(mappedSlug);
                // Also record common slug alias for ferritecore -> ferrite-core
                if ("ferritecore".equals(modId)) deleted.add("ferrite-core");
            }
        }
        String fn = modFile.getName().toLowerCase(Locale.US)
                .replace(".jar.disabled", "").replace(".jar", "");
        if (fn.length() > 0) {
            deleted.add(normalizeModKey(fn));
            // Match known MINEVEX_FABRIC_STACK slugs by filename prefix (e.g. sodium-extra-0.6.jar -> sodium-extra)
            for (int i = 0; i < MINEVEX_FABRIC_STACK.length; i++) {
                String s = MINEVEX_FABRIC_STACK[i];
                if ("fabric-api".equals(s)) continue;
                String sNorm = normalizeModKey(s);
                String sNoDash = sNorm.replace("-", "");
                String fnNoDash = fn.replace("-", "").replace("_", "");
                if (fn.startsWith(sNorm) || fnNoDash.startsWith(sNoDash)) {
                    deleted.add(sNorm);
                }
            }
        }
        saveDeletedMods(profileDir, deleted);
    }

    /** Clears a slug/modId from the deleted-mods list when the user explicitly re-installs it from Modrinth. */
    public static void unrecordDeletedMod(File profileDir, String slug) {
        if (profileDir == null || slug == null || slug.trim().length() == 0) return;
        Set<String> deleted = loadDeletedMods(profileDir);
        if (deleted.isEmpty()) return;
        String norm = normalizeModKey(slug);
        boolean changed = deleted.remove(norm);
        changed |= deleted.remove(norm.replace("-", ""));
        if ("ferrite-core".equals(norm)) changed |= deleted.remove("ferritecore");
        if (changed) saveDeletedMods(profileDir, deleted);
    }

    /** Checks if a stack slug is either explicitly deleted by the user OR currently disabled (.jar.disabled). */
    private static boolean isModDeletedOrDisabledByUser(File profileDir, File modsDir, String slug, Set<String> deletedMods) {
        if ("fabric-api".equals(slug)) return false;
        String sNorm = normalizeModKey(slug);
        String sNoDash = sNorm.replace("-", "");
        if (deletedMods.contains(sNorm) || deletedMods.contains(sNoDash)) return true;
        if ("ferrite-core".equals(sNorm) && deletedMods.contains("ferritecore")) return true;

        // Also respect disabled mods (.jar.disabled) so toggling a mod OFF never triggers a re-download!
        if (modsDir != null && modsDir.isDirectory()) {
            File[] files = modsDir.listFiles();
            if (files != null) {
                for (int i = 0; i < files.length; i++) {
                    File f = files[i];
                    if (!f.isFile()) continue;
                    String fn = f.getName().toLowerCase(Locale.US);
                    if (!fn.endsWith(".jar.disabled")) continue;
                    String fnNoDash = fn.replace("-", "").replace("_", "");
                    if (fn.startsWith(sNorm) || fnNoDash.startsWith(sNoDash)) return true;
                    JSONObject fmj = readFabricModJson(f);
                    if (fmj != null) {
                        String id = normalizeModKey(fmj.optString("id", ""));
                        if (id.equals(sNorm) || id.replace("-", "").equals(sNoDash)
                                || normalizeModKey(mapFabricModIdToModrinthSlug(id)).equals(sNorm)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** Fingerprint of the mods folder for the scan cache: version/loader + name:size:mtime per file. */
    private static String modsDirFingerprint(File modsDir, String mcVersion, String loader) {
        StringBuilder sb = new StringBuilder();
        sb.append(mcVersion != null ? mcVersion : "").append('|').append(loader != null ? loader : "");
        File[] fs = modsDir != null ? modsDir.listFiles() : null;
        if (fs != null) {
            java.util.Arrays.sort(fs, new java.util.Comparator<File>() {
                @Override public int compare(File a, File b) { return a.getName().compareTo(b.getName()); }
            });
            for (File f : fs) {
                sb.append('\n').append(f.getName()).append(':').append(f.length()).append(':').append(f.lastModified());
            }
        }
        return sb.toString();
    }

    /** Ensures the bundled Minevex mod & full PC optimization stack load cleanly with mod safety checks. */
    /** Writes config/minevex-saved-accounts.json from the launcher accounts so the
     *  in-game account switcher always lists exactly the launcher's accounts. */
    private static void writeSavedAccountsFallback(LauncherStore store, File profileDir) {
        try {
            File cfg = new File(profileDir, "config");
            if (!cfg.exists()) cfg.mkdirs();
            org.json.JSONArray arr = new org.json.JSONArray();
            for (LauncherStore.Account a : store.getAccounts()) {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("id", a.id);
                o.put("username", a.username);
                o.put("uuid", a.uuid);
                o.put("type", a.type);
                if (a.accessToken != null && !a.accessToken.isEmpty() && !"0".equals(a.accessToken)) {
                    o.put("accessToken", a.accessToken);
                }
                arr.put(o);
            }
            org.json.JSONObject root = new org.json.JSONObject();
            root.put("accounts", arr);
            writeString(new File(cfg, "minevex-saved-accounts.json"), root.toString(2));
        } catch (Throwable ignored) {}
    }

    public static void syncMinevexOptimizationStack(LauncherStore store, LauncherStore.Profile profile, InstallProgress cb) throws Exception {
        if (!"fabric".equals(profile.loader)) return;
        File profileDir = store.getProfileDir(profile);
        File modsDir = new File(profileDir, "mods");
        if (!modsDir.exists()) modsDir.mkdirs();

        // First safety pass: clear corrupt/incompatible/duplicate jars before syncing core stack.
        // Minevex scan cache: opening every jar on every launch is slow; skip the pass
        // entirely when the mods folder fingerprint (names+sizes+mtimes+mcVersion) is unchanged.
        File scanMarker = new File(profileDir, ".mvx_modscan_v2");
        String fpBefore = modsDirFingerprint(modsDir, profile.mcVersion, profile.loader);
        String cachedScan = null;
        try { if (scanMarker.isFile()) cachedScan = readFileString(scanMarker); } catch (Throwable ignored) {}
        if (cachedScan == null || !fpBefore.trim().equals(cachedScan.trim())) {
            sanitizeAndFixProfileMods(store.getContext(), modsDir, profile.mcVersion);
            try { writeString(scanMarker, modsDirFingerprint(modsDir, profile.mcVersion, profile.loader)); } catch (Throwable ignored) {}
        }
        // A truncated shader zip can crash Iris during resource reload, so quarantine corrupt packs.
        sanitizeShaderpacks(store.getContext(), profileDir);
        // Canonical account list for the in-game switcher: the mod always reads
        // config/minevex-saved-accounts.json, so write it fresh every launch
        // instead of relying on state-file path hunting.
        writeSavedAccountsFallback(store, profileDir);
        // Every account's skin override (not just the launching account's) so the
        // in-game switcher heads match the 3D skin viewer / Accounts page sync.
        try {
            java.util.List<String> skinUsers = new java.util.ArrayList<>();
            for (LauncherStore.Account a : store.getAccounts()) skinUsers.add(a.username);
            SkinViewer3DView.syncAllProfileSkins(store.getContext(), profileDir, skinUsers);
        } catch (Throwable ignored) {}
        // Mali detection: VulkanMod needs VK_KHR_dynamic_rendering, which Mali
        // drivers (Vulkan 1.1) lack — auto-disable the Vulkan renderer mods so
        // the game starts on MobileGlues instead of crashing on every launch.
        try {
            int maliDisabled = ModPreflight.autoDisableVulkanOnMali(modsDir);
            if (maliDisabled > 0) {
                LauncherLog.append(store.getContext(), "VULKAN",
                        "Mali GPU detected with Vulkan renderer mod(s): auto-disabled " + maliDisabled
                                + " jar(s) (.disabled) and continuing on MobileGlues");
            }
        } catch (Throwable ignored) {}
        // Skin sync (every launch): write the ACTIVE account's own skin override into this
        // profile, tagged with its username, so single-player and multiplayer show the
        // skin of the account actually launching — not a previous account's.
        try {
            SkinViewer3DView.syncProfileSkinMeta(store.getContext(), profileDir,
                    store.getActiveAccount().username);
        } catch (Throwable ignored) {}

        // Auto-retire previously synced ImmediatelyFast JARs once on MobileGlues (fixes custom-prefix & chat screen freezes)
        File ifCleanMarker = new File(profileDir, ".mvx_if_mobile_clean_v1");
        if (!ifCleanMarker.exists() && modsDir != null && modsDir.isDirectory()) {
            File[] existing = modsDir.listFiles();
            if (existing != null) {
                for (int i = 0; i < existing.length; i++) {
                    File f = existing[i];
                    String fn = f.getName().toLowerCase(java.util.Locale.US);
                    if (f.isFile() && fn.endsWith(".jar") && fn.contains("immediatelyfast")) {
                        f.renameTo(new File(modsDir, f.getName() + ".disabled"));
                    }
                }
            }
            try { writeString(ifCleanMarker, "cleaned"); } catch (Throwable ignored) {}
        }

        // Always ensure bundled Fabric API is copied locally first (zero network download needed!)
        ensureBundledFabricApi(store.getContext(), getComponentsDir(store.getContext()), modsDir, profile.mcVersion);

        Set<String> deletedMods = loadDeletedMods(profileDir);
        int installed = 0;
        boolean safeMode = store.isSafeMode();
        boolean isModpackProfile = profile.id != null && profile.id.startsWith("pack-");
        boolean hasLocalFabricApi = hasValidFabricApiJar(modsDir);
        // Never overwrite/inject Minevex's default stack on top of an installed Modrinth modpack's pinned mods!
        String[] slugs = (safeMode || isModpackProfile) ? new String[] { "fabric-api" } : MINEVEX_FABRIC_STACK;
        emit(cb, 40, safeMode
                ? "Safe Mode: verifying Fabric API..."
                : (isModpackProfile ? "Verifying modpack Fabric API & mod compatibility..." : "Syncing " + profile.mcVersion + " optimization stack (Sodium, Lithium, EntityCulling)..."));
        for (int i = 0; i < slugs.length; i++) {
            String slug = slugs[i];
            if ("fabric-api".equals(slug) && hasLocalFabricApi) {
                continue;
            }
            // Never re-download mods that the user explicitly deleted or disabled!
            if (isModDeletedOrDisabledByUser(profileDir, modsDir, slug, deletedMods)) {
                continue;
            }
            try {
                if (installFabricMod(modsDir, profile.mcVersion, slug)) installed++;
            } catch (Exception e) {
                LauncherLog.append(store.getContext(), "MOD_SYNC",
                        "Skipped " + slug + " for MC " + profile.mcVersion + ": " + e.getMessage());
                if ("fabric-api".equals(slug) && !hasValidFabricApiJar(modsDir)) {
                    throw new Exception("Could not install Fabric API. Fabric Loader cannot start the Minevex mod without it: " + e.getMessage());
                }
            }
        }

        // Auto-resolve missing required dependencies for ALL user mods (e.g. ukus-armor-hud, yacl, walksylib, forgeconfigapiport)
        // and guard against unresolvable missing deps or incompatible MC versions.
        resolveMissingFabricDependencies(store.getContext(), modsDir, profile.mcVersion, cb);

        // Final safety pass: guarantee zero duplicate/incompatible mod IDs after dependency auto-install.
        sanitizeAndFixProfileMods(store.getContext(), modsDir, profile.mcVersion);
        emit(cb, 43, "Minevex optimization stack ready (" + installed + " new mod(s))");
    }

    /** Returns true if a non-corrupt fabric-api jar is already present in modsDir. */
    private static boolean hasValidFabricApiJar(File modsDir) {
        if (modsDir == null || !modsDir.isDirectory()) return false;
        File[] list = modsDir.listFiles();
        if (list == null) return false;
        for (int i = 0; i < list.length; i++) {
            File f = list[i];
            String n = f.getName().toLowerCase();
            if (f.isFile() && n.endsWith(".jar") && (n.startsWith("fabric-api") || n.startsWith("fabric_api")) && f.length() > 250000L) {
                return true;
            }
        }
        return false;
    }

    /** Copies the APK-bundled Fabric API jar into profile mods/ automatically when missing (no internet required). */
    private static void ensureBundledFabricApi(Context ctx, File componentsDir, File modsDir, String mcVersion) {
        if (!"1.21.11".equals(mcVersion)) return;
        if (hasValidFabricApiJar(modsDir)) return;
        try {
            String apiName = "fabric-api-0.141.6+1.21.11.jar";
            File bundledApi = new File(componentsDir, "minevex/" + apiName);
            if (!bundledApi.exists()) {
                unpackBundledComponents(ctx, componentsDir);
            }
            if (bundledApi.exists() && bundledApi.length() > 250000L) {
                if (!modsDir.exists()) modsDir.mkdirs();
                copyFile(bundledApi, new File(modsDir, apiName));
            }
        } catch (Throwable ignored) {}
    }

    public static File getJre21Dir(Context ctx) {
        return new File(new File(ctx.getFilesDir(), "runtimes"), "jre21");
    }

    public static File getJre25Dir(Context ctx) {
        return new File(new File(ctx.getFilesDir(), "runtimes"), "jre25");
    }

    public static File getJreDirForVersion(Context ctx, String mcVersion) {
        return requiresJava25(mcVersion) ? getJre25Dir(ctx) : getJre21Dir(ctx);
    }

    public static File getComponentsDir(Context ctx) {
        return new File(ctx.getFilesDir(), "components");
    }

    /** Verifies that the bundled LWJGL GLFW classes jar is present and contains the
     *  interface Minecraft 1.21.11 needs. A stale or partial jar from an older install
     *  can otherwise cause NoClassDefFoundError: org/lwjgl/glfw/GLFWErrorCallbackI. */
    public static boolean isLwjglGlfwJarValid(File jar) {
        if (jar == null || !jar.exists() || jar.length() < 1024) return false;
        java.util.zip.ZipFile zf = null;
        try {
            zf = new java.util.zip.ZipFile(jar);
            java.util.zip.ZipEntry e = zf.getEntry("org/lwjgl/glfw/GLFWErrorCallbackI.class");
            if (e == null || e.getSize() <= 0) return false;
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (zf != null) try { zf.close(); } catch (Exception ignored) {}
        }
    }

    /** Shared on-disk copy of the Mojang manifest, used when the network is unavailable. */
    public static File getManifestCacheFile(LauncherStore store) {
        return new File(store.getMinecraftDir(), MANIFEST_CACHE_NAME);
    }

    public static void writeManifestCache(LauncherStore store, String raw) {
        try {
            if (raw != null && raw.length() > 100) writeString(getManifestCacheFile(store), raw);
        } catch (Exception ignored) {
        }
    }

    /** Returns a validated cached manifest, or null when none is usable. */
    public static String readManifestCache(LauncherStore store) {
        File f = getManifestCacheFile(store);
        try {
            if (f.exists() && f.length() > 500) {
                String raw = SafetyGuard.stripBom(readFileString(f));
                new JSONObject(raw);
                return raw;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static boolean isJreDirValid(File dir) {
        if (dir == null) return false;
        File ready = new File(dir, ".ready");
        File modules = new File(dir, "lib/modules");
        File libjvm = new File(dir, "lib/server/libjvm.so");
        File javaBin = new File(dir, "bin/java");
        if (!ready.isFile() || !modules.isFile() || !libjvm.isFile() || !javaBin.isFile()) {
            return false;
        }
        // Catch truncated/aborted downloads so launcher never falsely claims Java is installed
        if (modules.length() < 15_000_000L || libjvm.length() < 5_000_000L) {
            return false;
        }
        if (!javaBin.canExecute()) {
            chmodJreFast(dir);
        }
        return true;
    }

    public static boolean isJre21Installed(Context ctx) {
        return isJreDirValid(getJre21Dir(ctx));
    }

    public static boolean isJre25Installed(Context ctx) {
        return isJreDirValid(getJre25Dir(ctx));
    }

    public static boolean isJreInstalledForVersion(Context ctx, String mcVersion) {
        return requiresJava25(mcVersion) ? isJre25Installed(ctx) : isJre21Installed(ctx);
    }

    /** Public re-entry point used when the game launch preflight finds no usable Java runtime. */
    public static void ensureJre21Installed(Context ctx) throws Exception {
        ensureJre21Installed(ctx, null);
    }

    public static void ensureJre21Installed(final Context ctx, final InstallProgress cb) throws Exception {
        if (isJre21Installed(ctx)) return;
        installArm64Jre(ctx, getJre21Dir(ctx), JRE21_MANIFEST_URL, 21, new InstallProgress() {
            @Override public void onProgress(int pct, String stage) {
                LauncherLog.append(ctx, "PREREQ", "Java 21 setup " + pct + "%: " + stage);
                if (cb != null) cb.onProgress(pct, stage);
            }
        });
    }

    public static void ensureJre25Installed(Context ctx) throws Exception {
        ensureJre25Installed(ctx, null);
    }

    public static void ensureJre25Installed(final Context ctx, final InstallProgress cb) throws Exception {
        if (isJre25Installed(ctx)) return;
        installArm64Jre(ctx, getJre25Dir(ctx), JRE25_MANIFEST_URL, 25, new InstallProgress() {
            @Override public void onProgress(int pct, String stage) {
                LauncherLog.append(ctx, "PREREQ", "Java 25 setup " + pct + "%: " + stage);
                if (cb != null) cb.onProgress(pct, stage);
            }
        });
    }

    public static void ensureJreInstalledForVersion(Context ctx, String mcVersion) throws Exception {
        if (requiresJava25(mcVersion)) {
            ensureJre25Installed(ctx, null);
        } else {
            ensureJre21Installed(ctx, null);
        }
    }

    /**
     * MobileGLUES is not bundled in jniLibs/assets and has no download URL in this project.
     * Only accept a native library that is physically present; never guess a file name.
     */
    public static String findMobileGluesLibrary(Context ctx) {
        RendererPluginHelper.ResolvedMobileGlues mg =
                RendererPluginHelper.resolveMobileGlues(ctx, ctx.getApplicationInfo().nativeLibraryDir);
        if (mg != null && mg.fullGlPath != null) return mg.fullGlPath;
        File[] files = new File(ctx.getApplicationInfo().nativeLibraryDir).listFiles();
        if (files == null) return null;
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            String name = f.getName();
            if (f.isFile() && name.endsWith(".so")
                    && name.toLowerCase(Locale.US).contains("mobileglues")) return f.getAbsolutePath();
        }
        return null;
    }

    /** Native library that backs each Java Renderer choice. */
    private static String rendererLibFor(String renderer) {
        if ("mobileglues".equals(renderer)) return "libmobileglues.so";
        if ("opengles3_ltw".equals(renderer)) return "libltw.so";
        if ("vulkan_zink".equals(renderer)) return "libOSMesa.so";
        if ("opengles2".equals(renderer)) return "libgl4es_114.so";
        return null;
    }

    private static boolean nativeLibExists(Context ctx, String lib) {
        try {
            if ("libmobileglues.so".equals(lib) && findMobileGluesLibrary(ctx) != null) return true;
            if (lib != null && lib.startsWith("/")) return new File(lib).isFile();
            return new File(ctx.getApplicationInfo().nativeLibraryDir, lib).isFile();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Evaluates Mojang JVM argument rules for Android/Linux ARM64 and appends only plain flags. */
    private static void appendJvmRuleArgs(JSONArray args, StringBuilder out) {
        if (args == null) return;
        for (int i = 0; i < args.length(); i++) {
            Object entry = args.opt(i);
            if (entry instanceof String) {
                appendPlainJvmArg((String) entry, out);
                continue;
            }
            if (!(entry instanceof JSONObject)) continue;
            JSONObject o = (JSONObject) entry;
            JSONArray rules = o.optJSONArray("rules");
            if (rules != null && !rulesAllowed(rules)) continue;
            Object value = o.opt("value");
            if (value instanceof String) {
                appendPlainJvmArg((String) value, out);
            } else if (value instanceof JSONArray) {
                JSONArray arr = (JSONArray) value;
                for (int j = 0; j < arr.length(); j++) {
                    Object v = arr.opt(j);
                    if (v instanceof String) appendPlainJvmArg((String) v, out);
                }
            }
        }
    }

    private static boolean rulesAllowed(JSONArray rules) {
        for (int i = 0; i < rules.length(); i++) {
            JSONObject rule = rules.optJSONObject(i);
            if (rule == null) continue;
            boolean match = osMatches(rule.optJSONObject("os"));
            String action = rule.optString("action", "allow");
            if ("allow".equals(action) && !match) return false;
            if ("deny".equals(action) && match) return false;
        }
        return true;
    }

    private static boolean osMatches(JSONObject os) {
        if (os == null) return true;
        String name = os.optString("name", "");
        if (name.length() > 0 && !"linux".equals(name) && !"android".equals(name)) return false;
        String arch = os.optString("arch", "");
        if (arch.length() > 0 && !"arm64".equals(arch) && !"aarch64".equals(arch)) return false;
        return true;
    }

    private static void appendPlainJvmArg(String arg, StringBuilder out) {
        if (arg == null || arg.length() == 0) return;
        if (arg.trim().startsWith("{") || arg.indexOf("${classpath}") >= 0) return;
        if ("-cp".equals(arg)) return;
        out.append(arg).append(' ');
    }

    public static LaunchSpec prepareCompleteInstallation(
            Context ctx,
            LauncherStore store,
            LauncherStore.Profile profile,
            String serverAddress,
            InstallProgress cb
    ) throws Exception {
        // Tune persistent HTTP Keep-Alive connection pool for 5x faster Mojang/CDN downloads
        System.setProperty("http.keepAlive", "true");
        System.setProperty("http.maxConnections", "24");

        LauncherLog.append(ctx, "INSTALL",
                "Start profile=" + profile.id + " mc=" + profile.mcVersion + " loader=" + profile.loader
                        + " preset=" + profile.preset + " server=" + serverAddress);

        // 1. Unpack bundled Android LWJGL3, Caciocavallo, Security & Minevex Core Mod
        emit(cb, 4, "Extracting Android LWJGL3 & native components...");
        File componentsDir = getComponentsDir(ctx);
        unpackBundledComponents(ctx, componentsDir);

        // 2. Ensure ARM64 OpenJDK runtime (Java 25 for MC 26.3+, Java 21 for MC 1.21.11) is installed locally
        boolean needJ25 = requiresJava25(profile.mcVersion);
        int jMajor = needJ25 ? 25 : 21;
        File jreDir = getJreDirForVersion(ctx, profile.mcVersion);
        if (!isJreInstalledForVersion(ctx, profile.mcVersion)) {
            LauncherLog.append(ctx, "INSTALL", "JRE" + jMajor + " not installed; installing now for MC " + profile.mcVersion);
            installArm64Jre(ctx, jreDir, needJ25 ? JRE25_MANIFEST_URL : JRE21_MANIFEST_URL, jMajor, cb);
            LauncherLog.append(ctx, "INSTALL", "JRE" + jMajor + " install finished ready=" + isJreInstalledForVersion(ctx, profile.mcVersion)
                    + " modules=" + new File(jreDir, "lib/modules").length());
        } else {
            LauncherLog.append(ctx, "INSTALL", "JRE" + jMajor + " verified modules=" + new File(jreDir, "lib/modules").length());
            emit(cb, 26, "ARM64 OpenJDK " + jMajor + " runtime verified");
        }

        if (needJ25) {
            ensureMc263ShaderNatives(ctx, cb);
        }

        // 3. Download Mojang version manifest & version JSON
        File mcDir = store.getMinecraftDir();
        File profileDir = store.getProfileDir(profile);
        MinecraftEngine.writeOptimizedOptionsTxt(profileDir, profile.preset);

        File verDir = new File(new File(mcDir, "versions"), profile.mcVersion);
        if (!verDir.exists()) verDir.mkdirs();
        File verJsonFile = new File(verDir, profile.mcVersion + ".json");
        File clientJar = new File(verDir, profile.mcVersion + ".jar");

        emit(cb, 30, "Fetching Mojang metadata for MC " + profile.mcVersion + "...");
        String verJsonRaw;
        if (verJsonFile.exists() && verJsonFile.length() > 500) {
            LauncherLog.append(ctx, "INSTALL", "Using cached version JSON bytes=" + verJsonFile.length());
            verJsonRaw = readFileString(verJsonFile);
        } else {
            LauncherLog.append(ctx, "INSTALL", "Downloading version JSON for " + profile.mcVersion);
            String manifestRaw;
            try {
                manifestRaw = httpGetJsonWithRetry(MOJANG_MANIFEST);
                writeManifestCache(store, manifestRaw);
            } catch (Exception e) {
                LauncherLog.append(ctx, "INSTALL", "Manifest fetch failed after " + MANIFEST_MAX_ATTEMPTS
                        + " attempts: " + describeError(e));
                String cached = readManifestCache(store);
                if (cached == null) {
                    throw new Exception("Failed to fetch Mojang manifest: " + describeError(e)
                            + ". Check your connection and try again.", e);
                }
                LauncherLog.append(ctx, "INSTALL", "Using cached version manifest after network failure");
                manifestRaw = cached;
            }
            JSONArray vers = new JSONObject(manifestRaw).getJSONArray("versions");
            String verUrl = null;
            for (int i = 0; i < vers.length(); i++) {
                JSONObject v = vers.getJSONObject(i);
                if (profile.mcVersion.equals(v.optString("id"))) {
                    verUrl = v.optString("url");
                    break;
                }
            }
            if (verUrl == null || !verUrl.startsWith("https://")) {
                throw new Exception("Minecraft version " + profile.mcVersion + " not found in Mojang manifest.");
            }
            try {
                verJsonRaw = httpGetJsonWithRetry(verUrl);
                writeString(verJsonFile, verJsonRaw);
            } catch (Exception e) {
                LauncherLog.append(ctx, "INSTALL", "Version JSON fetch failed after " + MANIFEST_MAX_ATTEMPTS
                        + " attempts: " + describeError(e));
                if (verJsonFile.exists() && verJsonFile.length() > 500) {
                    LauncherLog.append(ctx, "INSTALL", "Using cached version JSON after network failure");
                    verJsonRaw = readFileString(verJsonFile);
                } else {
                    throw new Exception("Failed to fetch Minecraft " + profile.mcVersion + " version JSON: "
                            + describeError(e) + ". Check your connection and try again.", e);
                }
            }
        }

        JSONObject verObj = new JSONObject(verJsonRaw);
        JSONObject jvObj = verObj.optJSONObject("javaVersion");
        int jsonJavaMajor = jvObj != null ? jvObj.optInt("majorVersion", 21) : 21;
        if (jsonJavaMajor > 25) {
            throw new Exception("Minecraft " + profile.mcVersion + " requires Java "
                    + jsonJavaMajor
                    + ", which exceeds Android OpenJDK 25. Switch your profile to 26.3 or 1.21.11.");
        }
        if (jsonJavaMajor >= 25 && jMajor < 25) {
            jMajor = 25;
            jreDir = getJre25Dir(ctx);
            if (!isJre25Installed(ctx)) {
                installArm64Jre(ctx, jreDir, JRE25_MANIFEST_URL, 25, cb);
            }
        }
        String mainClass = verObj.optString("mainClass", "net.minecraft.client.main.Main");

        // 4. Download client.jar
        if (!clientJar.exists() || clientJar.length() < 100000) {
            LauncherLog.append(ctx, "INSTALL", "Downloading client.jar existing=" + clientJar.length());
            String clientUrl = verObj.getJSONObject("downloads").getJSONObject("client").getString("url");
            emit(cb, 34, "Downloading Minecraft " + profile.mcVersion + " client.jar...");
            httpDownloadFile(clientUrl, clientJar);
            LauncherLog.append(ctx, "INSTALL", "client.jar done bytes=" + clientJar.length());
        } else {
            LauncherLog.append(ctx, "INSTALL", "Using cached client.jar bytes=" + clientJar.length());
        }

        // 5. Collect and download ALL Mojang + Fabric libraries
        File libsDir = new File(mcDir, "libraries");
        if (!libsDir.exists()) libsDir.mkdirs();

        // Map keyed by group:artifact so Fabric overrides older duplicate artifacts cleanly
        Map<String, File> cpMap = new LinkedHashMap<String, File>();
        List<LibDownload> toDownload = new ArrayList<LibDownload>();

        JSONArray mojangLibs = verObj.optJSONArray("libraries");
        if (mojangLibs != null) {
            for (int i = 0; i < mojangLibs.length(); i++) {
                JSONObject lib = mojangLibs.getJSONObject(i);
                if (!libraryAllowedOnLinux(lib)) continue;
                String name = lib.optString("name", "");
                // Skip desktop LWJGL jars that conflict with Android lwjgl-glfw-classes.jar
                // (core, glfw, sdl, opengl, freetype, stb, openal, jemalloc, tinyfd) & all native jars.
                // Allow pure-Java MC 26.3+ RenderPearl struct jars (lwjgl-vulkan, lwjgl-shaderc,
                // lwjgl-spvc, lwjgl-vma) AFTER lwjgl-glfw-classes.jar so ClientBootstrap's
                // VulkanFeatureSets/VulkanPNextStruct reflection initializes cleanly while our
                // first-on-classpath org.lwjgl.vulkan.VK stub selects OpenGL/MobileGlues.
                if (name.contains(":natives-")) {
                    continue;
                }
                if (name.startsWith("org.lwjgl:")
                        && !name.startsWith("org.lwjgl:lwjgl-vulkan:")
                        && !name.startsWith("org.lwjgl:lwjgl-shaderc:")
                        && !name.startsWith("org.lwjgl:lwjgl-spvc:")
                        && !name.startsWith("org.lwjgl:lwjgl-vma:")) {
                    continue;
                }
                JSONObject dl = lib.optJSONObject("downloads");
                if (dl == null) continue;
                JSONObject art = dl.optJSONObject("artifact");
                if (art == null) continue;
                String relPath = art.optString("path", "");
                String url = art.optString("url", "");
                if (relPath.length() == 0 || url.length() == 0) continue;

                File dest = new File(libsDir, relPath);
                cpMap.put(artifactKey(name, relPath), dest);
                if (!dest.exists() || dest.length() == 0) {
                    toDownload.add(new LibDownload(url, dest));
                }
            }
        }

        // 6. Sync Fabric Loader & Maven dependencies if loader == fabric
        if ("fabric".equals(profile.loader)) {
            emit(cb, 42, "Resolving Fabric Loader for MC " + profile.mcVersion + "...");
            File fabricJsonFile = new File(verDir, "fabric-" + profile.mcVersion + ".json");
            String fabricRaw = null;
            boolean cachedNeedsUpgrade = false;
            if (fabricJsonFile.exists() && fabricJsonFile.length() > 200) {
                fabricRaw = readFileString(fabricJsonFile);
                // Sodium Extra 0.9.7+ on MC 1.21.1 requires Fabric Loader >= 0.20.1; refresh older cached loader manifests.
                if (fabricRaw != null && !fabricRaw.contains("fabric-loader:0.20.") && !fabricRaw.contains("fabric-loader:0.21.")) {
                    cachedNeedsUpgrade = true;
                }
            }
            if (fabricRaw == null || cachedNeedsUpgrade) {
                try {
                    String loadersRaw = httpGetString(FABRIC_META + URLEncoder.encode(profile.mcVersion, "UTF-8"));
                    JSONArray loaders = new JSONArray(loadersRaw);
                    if (loaders.length() > 0) {
                        String lv = null;
                        for (int li = 0; li < loaders.length(); li++) {
                            JSONObject lo = loaders.getJSONObject(li).optJSONObject("loader");
                            if (lo != null && lo.optBoolean("stable", false)) {
                                lv = lo.optString("version", null);
                                break;
                            }
                        }
                        if (lv == null || lv.length() == 0) {
                            lv = loaders.getJSONObject(0).getJSONObject("loader").getString("version");
                        }
                        String fresh = httpGetString(FABRIC_META + URLEncoder.encode(profile.mcVersion, "UTF-8") + "/" + URLEncoder.encode(lv, "UTF-8") + "/profile/json");
                        if (fresh != null && fresh.length() > 200) {
                            fabricRaw = fresh;
                            writeString(fabricJsonFile, fabricRaw);
                        }
                    }
                } catch (Exception netErr) {
                    if (fabricRaw == null) throw netErr;
                }
            }
            if (fabricRaw != null) {
                JSONObject fabObj = new JSONObject(fabricRaw);
                String fabMain = fabObj.optString("mainClass", "");
                if (fabMain.length() > 0) mainClass = fabMain;
                JSONArray fabLibs = fabObj.optJSONArray("libraries");
                if (fabLibs != null) {
                    for (int i = 0; i < fabLibs.length(); i++) {
                        JSONObject lib = fabLibs.getJSONObject(i);
                        String name = lib.optString("name", "");
                        String baseUrl = lib.optString("url", "https://maven.fabricmc.net/");
                        if (!baseUrl.endsWith("/")) baseUrl = baseUrl + "/";
                        String relPath = mavenNameToPath(name);
                        if (relPath == null) continue;
                        File dest = new File(libsDir, relPath);
                        cpMap.put(artifactKey(name, relPath), dest);
                        if (!dest.exists() || dest.length() == 0) {
                            toDownload.add(new LibDownload(baseUrl + relPath, dest));
                        }
                    }
                }
            }

            // Copy the matching bundled Minevex Client Core mod for both supported
            // MC versions. Always overwrite so stale jars without the new UI,
            // splash screen or theme are never used.
            String coreJarName = null;
            if ("26.3".equals(profile.mcVersion)) coreJarName = "minevex-client-mod-26.3.jar";
            else if ("1.21.11".equals(profile.mcVersion)) coreJarName = "minevex-client-mod-1.21.11.jar";
            else if ("1.21.1".equals(profile.mcVersion)) coreJarName = "minevex-client-mod-1.21.1.jar";
            else if ("1.21.4".equals(profile.mcVersion)) coreJarName = "minevex-client-mod-1.21.4.jar";
            if (coreJarName != null) {
                File bundledMod = new File(componentsDir, "minevex/" + coreJarName);
                File modsDir = new File(profileDir, "mods");
                if (!modsDir.exists()) modsDir.mkdirs();
                File modDst = new File(modsDir, coreJarName);
                File modDisabled = new File(modsDir, coreJarName + ".disabled");
                if (bundledMod.exists() && !modDisabled.exists()) {
                    copyFile(bundledMod, modDst);
                }
            }

            // Auto-bundle Fabric API directly into profile mods/ so Fabric launches offline with zero download needed
            if ("fabric".equals(profile.loader)) {
                File modsDir = new File(profileDir, "mods");
                if (!modsDir.exists()) modsDir.mkdirs();
                ensureBundledFabricApi(ctx, componentsDir, modsDir, profile.mcVersion);
                syncMinevexOptimizationStack(store, profile, cb);
            }
        }

        // Download missing libraries concurrently (16 parallel HTTP keep-alive threads)
        if (!toDownload.isEmpty()) {
            downloadBatch(toDownload, cb, 45, 25, "Libraries", 16);
        } else {
            emit(cb, 70, "All Minecraft & loader libraries verified");
        }

        // 7. Download Mojang Asset Index & Game Assets
        File assetsDir = new File(mcDir, "assets");
        File indexesDir = new File(assetsDir, "indexes");
        File objectsDir = new File(assetsDir, "objects");
        if (!indexesDir.exists()) indexesDir.mkdirs();
        if (!objectsDir.exists()) objectsDir.mkdirs();

        JSONObject aiObj = verObj.getJSONObject("assetIndex");
        String assetIndexId = aiObj.getString("id");
        String assetIndexUrl = aiObj.getString("url");
        File indexFile = new File(indexesDir, assetIndexId + ".json");
        String indexRaw;
        if (indexFile.exists() && indexFile.length() > 100) {
            indexRaw = readFileString(indexFile);
        } else {
            emit(cb, 72, "Downloading asset index " + assetIndexId + "...");
            if (!assetIndexUrl.startsWith("https://")) {
                throw new Exception("Unsafe asset index URL for " + assetIndexId + ".");
            }
            try {
                indexRaw = httpGetJsonWithRetry(assetIndexUrl);
                writeString(indexFile, indexRaw);
            } catch (Exception e) {
                LauncherLog.append(ctx, "INSTALL", "Asset index fetch failed after " + MANIFEST_MAX_ATTEMPTS
                        + " attempts: " + describeError(e));
                if (indexFile.exists() && indexFile.length() > 100) {
                    LauncherLog.append(ctx, "INSTALL", "Using cached asset index after network failure");
                    indexRaw = readFileString(indexFile);
                } else {
                    throw new Exception("Failed to fetch asset index " + assetIndexId + ": "
                            + describeError(e) + ". Check your connection and try again.", e);
                }
            }
        }

        JSONObject objects = new JSONObject(indexRaw).getJSONObject("objects");
        File fastMarker = new File(verDir, ".assets_ready_" + assetIndexId);
        // Always verify objects on disk (exists + expected size). The old marker fast-path
        // trusted a one-time download forever: one failed/partial object (e.g. the unifont
        // font objects) was never repaired, so every launch hit "Default font failed to
        // load" and paid a second full resource reload on the Mojang splash.
        List<LibDownload> missingAssets = new ArrayList<LibDownload>();
        Iterator<String> keys = objects.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            // Fast Mobile Mode: skip 120+ non-English lang files and 50MB ambient music tracks
            // (keeps ALL textures, icons, shaders, and PvP/block/mob sound effects!)
            if (k.startsWith("minecraft/lang/") && !k.contains("en_") && !k.contains("fil_") && !k.contains("tl_")) {
                continue;
            }
            if (k.startsWith("minecraft/sounds/music/")) {
                continue;
            }
            JSONObject obj = objects.getJSONObject(k);
            String hash = obj.getString("hash");
            String prefix = hash.substring(0, 2);
            File objFile = new File(new File(objectsDir, prefix), hash);
            long expectedSize = obj.optLong("size", -1L);
            if (!objFile.exists() || objFile.length() == 0
                    || (expectedSize > 0 && objFile.length() != expectedSize)) {
                missingAssets.add(new LibDownload(RESOURCES_BASE + prefix + "/" + hash, objFile));
            }
        }

        if (missingAssets.isEmpty()) {
            LauncherLog.append(ctx, "INSTALL", "Assets verified complete total objects=" + objects.length());
            if (!fastMarker.exists()) writeString(fastMarker, "ok");
            emit(cb, 97, "Minecraft assets ready (cached)");
        } else {
            LauncherLog.append(ctx, "INSTALL", "Asset index " + assetIndexId + " missing/corrupt assets=" + missingAssets.size()
                    + " total objects=" + objects.length() + " (repairing)");
            downloadBatch(missingAssets, cb, 73, 24, "Game Assets", 20);
            // Only mark ready when the repair actually completed; any leftovers retry next launch.
            int stillMissing = 0;
            for (LibDownload d : missingAssets) {
                if (!d.dest.exists() || d.dest.length() == 0) stillMissing++;
            }
            if (stillMissing == 0) {
                writeString(fastMarker, "ok");
            } else {
                LauncherLog.append(ctx, "INSTALL", "Asset repair incomplete stillMissing=" + stillMissing + "; will retry next launch");
                try { fastMarker.delete(); } catch (Throwable ignored) {}
            }
        }

        // 8. Build Final Classpath: Android lwjgl-glfw-classes.jar FIRST, then libs, then client.jar
        File lwjglAndroidJar = new File(componentsDir, "lwjgl3/lwjgl-glfw-classes.jar");
        // The merged LWJGL jar must contain GLFWErrorCallbackI. Refresh it if it is missing or corrupt.
        if (!isLwjglGlfwJarValid(lwjglAndroidJar)) {
            try { lwjglAndroidJar.delete(); } catch (Exception ignored) {}
            try { unpackBundledComponents(ctx, componentsDir); } catch (Exception ignored) {}
        }
        if (!isLwjglGlfwJarValid(lwjglAndroidJar)) {
            throw new IllegalStateException(
                    "Bundled Android LWJGL3 runtime (lwjgl-glfw-classes.jar) is missing or corrupt at "
                            + lwjglAndroidJar.getAbsolutePath() + ". Please reinstall the latest Minevex APK.");
        }
        StringBuilder cp = new StringBuilder();
        File lwjglVulkanJar = new File(componentsDir, "lwjgl3/lwjgl-vulkan.jar");
        boolean wantsRealVulkan = false;
        if (profileDir != null) {
            File[] modFiles = new File(profileDir, "mods").listFiles();
            if (modFiles != null) {
                for (File mf : modFiles) {
                    if (!mf.isFile()) continue;
                    String fn = mf.getName().toLowerCase(Locale.US);
                    if (fn.endsWith(".jar") && (fn.contains("vulkanmod") || fn.contains("not-enough-vulkan")
                            || fn.contains("notenoughvulkan") || fn.contains("vulkandreno") || fn.contains("beryl"))) {
                        wantsRealVulkan = true;
                        break;
                    }
                }
            }
        }
        if (wantsRealVulkan && lwjglVulkanJar.isFile()) {
            // Vulkan rendering mods need the REAL org.lwjgl.vulkan.* classes and VK API.
            // With only the stub VK (create() no-op) they die with
            // NoClassDefFoundError: org/lwjgl/vulkan/VkApplicationInfo at startup.
            // Real jar first so its VK wins over the stub for these profiles only.
            cp.append(lwjglVulkanJar.getAbsolutePath()).append(':').append(lwjglAndroidJar.getAbsolutePath());
        } else {
            cp.append(lwjglAndroidJar.getAbsolutePath());
            // Other profiles keep stub-first (MC 26.3 OpenGL selection) and still get the
            // real classes afterwards for RenderPearl struct reflection (no-op if absent).
            if (lwjglVulkanJar.isFile()) cp.append(':').append(lwjglVulkanJar.getAbsolutePath());
        }
        for (File f : cpMap.values()) {
            if (f.exists()) {
                if (cp.length() > 0) cp.append(":");
                cp.append(f.getAbsolutePath());
            }
        }
        if (cp.length() > 0) cp.append(":");
        cp.append(clientJar.getAbsolutePath());

        // Minecraft 1.21.5+ (including 1.21.11) requires OpenGL 3.2/3.3+ core shader pipelines.
        // GL4ES (opengles2) and LTW (OpenGL 3.0) fail to compile mojang_logo & core shaders
        // on 1.21.5+ (producing a solid full-red splash screen crash). Always use bundled
        // MobileGLUES (OpenGL 4.0+ / GLSL 330-460) for 1.21.5+ whenever libmobileglues.so exists.
        String prefRenderer = store.getRendererMode();
        boolean legacy = isLegacyVersion(profile.mcVersion);
        boolean needsGl33 = requiresModernGl33(profile.mcVersion);
        String mobileGluesLib = legacy ? null : findMobileGluesLibrary(ctx);
        boolean hasShaderPack = false;
        if (!legacy && profileDir != null) {
            File[] spFiles = new File(profileDir, "shaderpacks").listFiles();
            if (spFiles != null) {
                for (File f : spFiles) {
                    if (f.isFile() && f.getName().toLowerCase(Locale.US).endsWith(".zip")) { hasShaderPack = true; break; }
                }
            }
        }
        String renderer;
        if (legacy) {
            renderer = "opengles2";
        } else if (prefRenderer == null || prefRenderer.length() == 0 || "auto".equals(prefRenderer)) {
            renderer = mobileGluesLib != null ? "mobileglues" : "opengles3_ltw";
        } else {
            // Respect an explicit Java Renderer choice when that backend is bundled. The user
            // needs this to escape a renderer stuck at 60 FPS, and the Settings page warns
            // that LTW/GL4ES may fail on modern Minecraft.
            String lib = rendererLibFor(prefRenderer);
            if (lib != null && nativeLibExists(ctx, lib)) {
                renderer = prefRenderer;
                if (hasShaderPack && mobileGluesLib != null && !"mobileglues".equals(renderer)
                        && !"vulkan_zink".equals(renderer)) {
                    // LTW (GL 3.0) / GL4ES (GL 2.x) cannot compile Iris shader pipelines:
                    // enabling a pack on them crashes/black-screens. MobileGlues is the
                    // shader-capable translation layer (same approach as Minevex 2).
                    LauncherLog.append(ctx, "INSTALL", "Shader pack present: forcing MobileGlues over explicit renderer " + renderer);
                    renderer = "mobileglues";
                }
                if (mobileGluesLib != null && "opengles3_ltw".equals(renderer)
                        && ModPreflight.isMaliDevice()) {
                    // LTW's GLSL translation stalls on Mali drivers at the logo/title shaders
                    // (render thread goes silent after the Sampler2 warning, leaving a solid
                    // red screen; verified on SM-A065F/Helio+Mali logs on 1.21.1). MobileGlues
                    // reaches the title screen on the same devices. Force it for this launch.
                    LauncherLog.append(ctx, "INSTALL", "LTW stalls on Mali GPUs (red screen at title shaders); using mobileglues for this launch");
                    renderer = "mobileglues";
                }
                if (needsGl33 && mobileGluesLib != null
                        && ("opengles2".equals(renderer) || "opengles3_ltw".equals(renderer))) {
                    // GL4ES/LTW cannot run 1.21.5+: GL4ES glMapBufferRange returns null for
                    // Minecraft's persistent buffer mapping (crash "Can't map buffer, opengl
                    // error 0" on the loading screen, reproduced on other launchers too), and
                    // both fail 1.21.5+ core shaders. Force MobileGlues for this launch like
                    // the shader-pack case above; saved preference stays untouched.
                    LauncherLog.append(ctx, "INSTALL", "Renderer " + renderer
                            + " cannot run MC " + profile.mcVersion
                            + " (1.21.5+ needs GL 3.3 core shaders / buffer mapping); using mobileglues for this launch");
                    renderer = "mobileglues";
                }
            } else {
                renderer = mobileGluesLib != null ? "mobileglues" : "opengles3_ltw";
                LauncherLog.append(ctx, "INSTALL", "Renderer " + prefRenderer
                        + " requested but " + (lib != null ? lib : "its native library") + " is not bundled; using " + renderer);
            }
        }
        // Automatic renderer switch: if this launch wants Vulkan (Zink renderer
        // selected, or a Vulkan renderer mod present) but the GPU is Mali —
        // whose driver lacks VK_KHR_dynamic_rendering and cannot run VulkanMod /
        // Zink — switch to the supported renderer (MobileGlues) for THIS launch.
        // The saved default renderer is left untouched; non-Vulkan launches
        // keep their default renderer exactly as before.
        boolean wantsVulkan = "vulkan_zink".equals(renderer) || wantsRealVulkan;
        if (wantsVulkan && !legacy && mobileGluesLib != null && ModPreflight.isMaliDevice()
                && !"mobileglues".equals(renderer)) {
            LauncherLog.append(ctx, "INSTALL", "Vulkan requested (renderer=" + renderer
                    + ", vulkanMod=" + wantsRealVulkan + ") on a Mali GPU: switching to supported renderer "
                    + "mobileglues for this launch (saved default unchanged)");
            renderer = "mobileglues";
        }
        LauncherLog.append(ctx, "INSTALL", "Renderer resolved pref=" + prefRenderer + " -> " + renderer
                + " needsGl33=" + needsGl33
                + " mobileGluesLib=" + (mobileGluesLib != null ? mobileGluesLib : "not bundled"));

        // Evaluate the JVM argument rules from the version JSON
        // before passing them on. Appending raw JSON objects breaks the JVM command line.
        StringBuilder versionJvm = new StringBuilder();
        JSONObject argsObj = verObj.optJSONObject("arguments");
        if (argsObj != null) appendJvmRuleArgs(argsObj.optJSONArray("jvm"), versionJvm);

        LaunchSpec spec = new LaunchSpec();
        spec.versionJvmArgs = versionJvm.toString().trim();
        spec.mcVersion = profile.mcVersion;
        spec.loader = profile.loader;
        spec.mainClass = mainClass;
        spec.classpath = cp.toString();
        spec.gameDir = profileDir.getAbsolutePath();
        spec.assetsDir = assetsDir.getAbsolutePath();
        spec.assetIndex = assetIndexId;
        spec.jreHome = jreDir.getAbsolutePath();
        spec.componentsDir = componentsDir.getAbsolutePath();
        spec.renderer = renderer;
        LauncherStore.Account activeAcc = store.getActiveAccount();
        if ("microsoft".equals(activeAcc.type)) {
            // A Microsoft access token expires after roughly a day. Launching with the
            // stale token still opens the game, but authlib rejects every online-server
            // join while the account UI keeps saying "Active Account". Refresh silently
            // before the spec is written so the game receives a valid session.
            try {
                LauncherStore.Account fresh = MicrosoftAuthMobile.ensureFreshAccount(activeAcc);
                if (fresh != null) {
                    store.upsertMicrosoftAccount(fresh);
                    activeAcc = fresh;
                }
            } catch (Exception e) {
                throw new IllegalStateException(
                    "Microsoft session expired. Sign in again under Accounts. ("
                        + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()) + ")", e);
            }
        } else if ("elyby".equals(activeAcc.type) && activeAcc.accessToken != null && activeAcc.accessToken.length() > 5) {
            try {
                org.json.JSONObject ref = ElyByAuth.refresh(activeAcc.accessToken, activeAcc.refreshToken);
                String newToken = ref.optString("accessToken", "");
                if (newToken.length() > 5) {
                    org.json.JSONObject sel = ref.optJSONObject("selectedProfile");
                    String newName = sel != null ? sel.optString("name", activeAcc.username) : activeAcc.username;
                    String newUuid = sel != null ? ElyByAuth.formatDashedUuid(sel.optString("id", activeAcc.uuid)) : activeAcc.uuid;
                    LauncherStore.Account updated = new LauncherStore.Account(
                            activeAcc.id, newName, "elyby", newUuid, newToken,
                            ref.optString("clientToken", activeAcc.refreshToken), System.currentTimeMillis());
                    store.upsertElyByAccount(updated);
                    activeAcc = updated;
                }
            } catch (Exception e) {
                LauncherLog.append(ctx, "AUTH", "Ely.by token refresh skipped/failed: " + e.getMessage());
            }
        }
        spec.username = activeAcc.username;
        spec.uuid = activeAcc.uuid.replace("-", "");
        boolean hasToken = ("microsoft".equals(activeAcc.type) || "elyby".equals(activeAcc.type))
                && activeAcc.accessToken != null && activeAcc.accessToken.length() > 5;
        spec.accessToken = hasToken ? activeAcc.accessToken : "0";
        spec.userType = "microsoft".equals(activeAcc.type) ? "msa"
                : ("elyby".equals(activeAcc.type) ? "mojang" : "legacy");
        int modJarCount = 0;
        try {
            File[] mf = new File(profileDir, "mods").listFiles();
            if (mf != null) {
                for (File f : mf) {
                    if (f.isFile() && f.getName().toLowerCase(Locale.US).endsWith(".jar")) modJarCount++;
                }
            }
        } catch (Throwable ignored) {}
        spec.heapMb = store.resolveLaunchHeapMbForModCount(modJarCount);
        spec.preset = profile.preset != null ? profile.preset : "balanced";
        spec.jvmFlags = store.getJvmArgs();
        spec.serverAddress = serverAddress != null ? serverAddress : "";
        spec.hudOpacityPct = store.getHudOpacityPct();
        spec.hudScalePct = store.getHudScalePct();
        spec.touchSensPct = store.getTouchSensitivityPct();
        spec.mouseMoveScalePct = store.getMouseMoveScalePct();
        spec.cursorSizePct = store.getCursorSizePct();
        spec.renderScalePct = store.getRenderScalePct();
        spec.asyncSurface = store.isAsyncSurfaceEnabled();
        spec.showHotbar = store.isShowHotbar();
        spec.showSprintSneak = store.isShowSprintSneak();
        spec.showDebugKeys = store.isShowDebugKeys();

        // Restore servers.dat from backup if missing/wiped after restart/update, and mirror valid servers.dat to backups.
        restoreServersDatIfMissing(ctx, profileDir);
        backupServersDat(ctx, profileDir);

        // Skin sync on EVERY launch (mirrors PC sync_launching_account_skin):
        // the normal Play path never ran syncMinevexOptimizationStack, so the
        // profile kept the previous account's meta/PNG when switching accounts
        // in the launcher without opening the skin viewer. Rewriting the
        // active account's meta (and every account's map entry) here makes a
        // plain account switch enough: the launching account's own uploaded
        // PNG / saved skinName / own skin is what the mod applies.
        try {
            java.util.List<String> skinUsers = new java.util.ArrayList<>();
            for (LauncherStore.Account a : store.getAccounts()) skinUsers.add(a.username);
            SkinViewer3DView.syncAllProfileSkins(ctx, profileDir, skinUsers);
            SkinViewer3DView.syncProfileSkinMeta(ctx, profileDir, store.getActiveAccount().username);
        } catch (Throwable ignored) {}

        // Ensure mobile-safe, hardware-adaptive max-FPS options.txt & Sodium configs (VSync OFF / Unlimited FPS).
        ensureMobileSafeOptions(ctx, profileDir, store.getHardwareInfo(), store.getRenderScalePct());
        // Keep client-mod mouse scaling neutral (100%) so GameActivity scales 1..600% live across
        // 3D gameplay, menus, hardware mice, and touch without inverting or requiring a restart.
        applyMouseSpeedToHudConfig(profileDir, 100);

        LauncherLog.append(ctx, "INSTALL", "READY mc=" + profile.mcVersion + " renderer=" + renderer
                + " main=" + mainClass + " heap=" + spec.heapMb + " cpBytes=" + cp.length()
                + " jvmArgs=" + versionJvm.toString().trim()
                + " user=" + spec.username + " type=" + spec.userType
                + " preset=" + spec.preset + " scale=" + spec.renderScalePct + "%"
                + " server=" + (spec.serverAddress == null || spec.serverAddress.isEmpty() ? "-" : spec.serverAddress)
                + " gameDir=" + spec.gameDir);
        emit(cb, 100, "Launching Minecraft " + profile.mcVersion + "...");
        return spec;
    }

    private static boolean isLegacyVersion(String ver) {
        if (ver == null) return false;
        return ver.startsWith("1.8") || ver.startsWith("1.12") || ver.startsWith("1.16");
    }

    /** Returns true for Minecraft 1.21.5+ (including 1.21.11, 1.22+, 26.x+) which require OpenGL 3.2/3.3+ shaders. */
    public static boolean requiresModernGl33(String ver) {
        if (ver == null) return false;
        String clean = ver.trim();
        String[] parts = clean.split("\\.");
        try {
            int major = parts.length > 0 ? Integer.parseInt(parts[0].replaceAll("[^0-9]", "")) : 0;
            int minor = parts.length > 1 ? Integer.parseInt(parts[1].replaceAll("[^0-9]", "")) : 0;
            int patch = parts.length > 2 ? Integer.parseInt(parts[2].replaceAll("[^0-9]", "")) : 0;
            if (major >= 2) return true;
            if (major == 1 && minor >= 22) return true;
            return major == 1 && minor == 21 && patch >= 5;
        } catch (Throwable ignored) {
            return clean.startsWith("1.21.1") || clean.startsWith("1.21.5") || clean.startsWith("1.21.6")
                    || clean.startsWith("1.21.7") || clean.startsWith("1.21.8") || clean.startsWith("1.21.9");
        }
    }

    private static String safeProfileBackupKey(File profileDir) {
        if (profileDir == null) return "default";
        String name = profileDir.getName();
        if (name == null || name.trim().isEmpty()) return "default";
        return name.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static File[] getServersBackupTargets(Context ctx, File profileDir) {
        String key = safeProfileBackupKey(profileDir);
        java.util.List<File> list = new java.util.ArrayList<File>();
        if (ctx != null) {
            File ext = ctx.getExternalFilesDir(null);
            if (ext != null) {
                File extBak = new File(new File(ext, ".minecraft"), "minevex_backups");
                list.add(new File(extBak, "servers_" + key + ".dat"));
                list.add(new File(extBak, "servers_global.dat"));
            }
            File intBak = new File(ctx.getFilesDir(), "minevex_backups");
            list.add(new File(intBak, "servers_" + key + ".dat"));
            list.add(new File(intBak, "servers_global.dat"));
        }
        return list.toArray(new File[0]);
    }

    private static boolean copyFileAtomic(File src, File dst) {
        if (src == null || dst == null || !src.isFile() || src.length() <= 16) return false;
        File dir = dst.getParentFile();
        if (dir != null && !dir.exists()) dir.mkdirs();
        File tmp = new File(dir, dst.getName() + ".tmp");
        FileInputStream in = null;
        FileOutputStream out = null;
        try {
            in = new FileInputStream(src);
            out = new FileOutputStream(tmp);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            try { out.getFD().sync(); } catch (Throwable ignored) {}
        } catch (Throwable t) {
            try { tmp.delete(); } catch (Throwable ignored) {}
            return false;
        } finally {
            if (in != null) try { in.close(); } catch (Throwable ignored) {}
            if (out != null) try { out.close(); } catch (Throwable ignored) {}
        }
        if (!tmp.renameTo(dst)) {
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) {
                try { tmp.delete(); } catch (Throwable ignored) {}
                return false;
            }
        }
        return true;
    }

    /** Atomically backs up <profileDir>/servers.dat to both external and internal durable backup mirrors. */
    public static void backupServersDat(Context ctx, File profileDir) {
        if (ctx == null || profileDir == null) return;
        try {
            File srv = new File(profileDir, "servers.dat");
            if (!srv.isFile() || srv.length() <= 16) return;
            for (File target : getServersBackupTargets(ctx, profileDir)) {
                copyFileAtomic(srv, target);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Restores <profileDir>/servers.dat from the newest valid backup if missing or truncated after restart/update. */
    public static void restoreServersDatIfMissing(Context ctx, File profileDir) {
        if (ctx == null || profileDir == null) return;
        try {
            File srv = new File(profileDir, "servers.dat");
            if (srv.isFile() && srv.length() > 16) return;
            // Prefer per-profile backup first, then newest global backup.
            File[] targets = getServersBackupTargets(ctx, profileDir);
            String key = safeProfileBackupKey(profileDir);
            File bestPerProfile = null;
            File bestGlobal = null;
            for (File f : targets) {
                if (f == null || !f.isFile() || f.length() <= 16) continue;
                boolean isPerProfile = f.getName().equals("servers_" + key + ".dat");
                if (isPerProfile) {
                    if (bestPerProfile == null || f.lastModified() > bestPerProfile.lastModified()) {
                        bestPerProfile = f;
                    }
                } else {
                    if (bestGlobal == null || f.lastModified() > bestGlobal.lastModified()) {
                        bestGlobal = f;
                    }
                }
            }
            File chosen = bestPerProfile != null ? bestPerProfile : bestGlobal;
            if (chosen != null && copyFileAtomic(chosen, srv)) {
                LauncherLog.append(ctx, "SERVERS", "Restored servers.dat (" + chosen.length() + "B) from " + chosen.getName());
            }
        } catch (Throwable ignored) {
        }
    }

    /** Seeds hardware-adaptive max-FPS options.txt + Sodium, Sodium Extra, and ImmediatelyFast configs automatically. */
    private static void ensureMobileSafeOptions(Context ctx, File profileDir, LauncherStore.HardwareInfo hw, int renderScalePct) {
        try {
            long totalRamMb = hw != null ? hw.totalRamMb : 4096L;
            int cpuCores = hw != null ? hw.cpuCores : Math.max(2, Runtime.getRuntime().availableProcessors());
            boolean isLowSpec = totalRamMb <= 3800L || cpuCores <= 4;
            boolean isHighSpec = totalRamMb >= 6000L && cpuCores >= 6;
            int targetRd = isLowSpec ? 4 : 5;
            int targetSim = isLowSpec ? 5 : 5; // MC 1.21.1+ rejects simulationDistance < 5 (option parse error + reset)
            int chunkThreads = isLowSpec ? 1 : 2; // cap meshing threads: 3+ starves the render thread while moving on mobile
            int renderAhead = isLowSpec ? 2 : 3;
            MinecraftEngine.writeEntityCrammingConfigs(profileDir, isLowSpec);

            File optFile = new File(profileDir, "options.txt");
            File optMarker = new File(profileDir, ".mvx_fps_preset_v15");
            boolean applyPresetV5 = !optMarker.exists();
            if (!optFile.exists()) {
                String defaults =
                    "fullscreen:false\n" +
                    "enableVsync:false\n" +
                    "maxFps:260\n" +
                    "inactivityFpsLimit:\"minimized\"\n" +
                    "graphicsMode:0\n" +
                    "ao:false\n" +
                    "prioritizeChunkUpdates:1\n" +
                    "renderDistance:" + targetRd + "\n" +
                    "simulationDistance:" + targetSim + "\n" +
                    "mipmapLevels:0\n" +
                    "biomeBlendRadius:0\n" +
                    "entityShadows:false\n" +
                    "entityDistanceScaling:0.5\n" +
                    "particles:2\n" +
                    "bobView:false\n" +
                    "renderClouds:\"false\"\n" +
                    "tutorialStep:none\n" +
                    "onboardAccessibility:false\n";
                writeString(optFile, defaults);
                writeString(optMarker, "ok");
            } else {
                String content = readFileString(optFile);
                // Only fullscreen is forced every launch (mobile windowed play is a
                // launcher requirement). Graphics mode is NOT forced here anymore:
                // doing so reset the player's in-game choice (Fabulous -> Fast)
                // on every launch. The one-time preset below still seeds Fast
                // graphics for new/upgraded profiles.
                String patched = content
                    .replace("fullscreen:true", "fullscreen:false");
                // Unlimited FPS is a hard launcher rule (VSync OFF + maxFps 260 on EVERY launch):
                // a one-time preset let options.txt drift back to enableVsync:true on 120Hz
                // devices, which capped presentation at 60 (measuredFps=60 vsync=true in logs)
                // no matter what the panel/surface votes requested.
                patched = upsertOption(patched, "enableVsync", "false");
                patched = upsertOption(patched, "maxFps", "260");
                // Chunk-update priority 2 ("nearby") spikes main-thread work while flying/
                // sprinting and reads as FPS drops while moving; 1 keeps those frames smoother.
                patched = upsertOption(patched, "prioritizeChunkUpdates", "1");
                // Auto-upgrade existing mobile profiles once to Unlimited FPS / VSync OFF / anti-chunk-stutter.
                if (applyPresetV5) {
                    patched = upsertOption(patched, "inactivityFpsLimit", "\"minimized\"");
                    patched = upsertOption(patched, "graphicsMode", "0");
                    patched = upsertOption(patched, "ao", "false");
                    patched = upsertOption(patched, "prioritizeChunkUpdates", "1");
                    patched = upsertOption(patched, "renderDistance", Integer.toString(targetRd));
                    patched = upsertOption(patched, "simulationDistance", Integer.toString(targetSim));
                    patched = upsertOption(patched, "particles", "2");
                    patched = upsertOption(patched, "renderClouds", "\"false\"");
                    patched = upsertOption(patched, "entityShadows", "false");
                    patched = upsertOption(patched, "entityDistanceScaling", "0.5");
                    patched = upsertOption(patched, "mipmapLevels", "0");
                    patched = upsertOption(patched, "biomeBlendRadius", "0");
                }
                if (!patched.equals(content)) {
                    writeString(optFile, patched);
                }
                // The marker was READ above but never WRITTEN anywhere: applyPresetV5 stayed
                // true forever, so every launch re-applied the preset and reset the player's
                // video settings. Write it now that the preset keys are in place.
                if (applyPresetV5) writeString(optMarker, "ok");
            }

            // Write hardware-adaptive Ultra-FPS Sodium, Sodium Extra & ImmediatelyFast configs.
            File cfgDir = new File(profileDir, "config");
            if (!cfgDir.exists()) cfgDir.mkdirs();

            // Dynamic FPS state configs are never written by the launcher (crashed 26.3
            // launches: shipped builds differ in frame_rate_target type and PowerState
            // enum members). Cleanup only: delete config/dynamic_fps.json when it matches
            // the signature of configs this launcher previously wrote (every state present
            // with target -1, number or object form) so broken installs self-heal.
            // After cleanup/merge below we only ensure the single stable scalar key
            // "uncap_menu_frame_rate": true (present since Dynamic FPS 3.x; the mod fills
            // in defaults for everything else). Without it the main menu is capped at
            // 60 FPS by design, which reads as a launcher FPS cap on 120Hz panels.
            try {
                File dynCfg = new File(cfgDir, "dynamic_fps.json");
                org.json.JSONObject dynRoot = null;
                if (dynCfg.isFile()) {
                    dynRoot = new org.json.JSONObject(readFileString(dynCfg));
                    org.json.JSONObject states = dynRoot.optJSONObject("states");
                    if (states != null && states.length() >= 6) {
                        boolean ours = true;
                        java.util.Iterator<String> keys = states.keys();
                        while (keys.hasNext()) {
                            org.json.JSONObject so = states.optJSONObject(keys.next());
                            if (so == null) { ours = false; break; }
                            Object frt = so.opt("frame_rate_target");
                            boolean unlimited = (frt instanceof Number && ((Number) frt).intValue() == -1)
                                    || (frt instanceof org.json.JSONObject && ((org.json.JSONObject) frt).optInt("value", 0) == -1);
                            if (!unlimited) { ours = false; break; }
                        }
                        if (ours) { dynCfg.delete(); dynRoot = null; }
                    }
                }
                if (dynRoot == null) dynRoot = new org.json.JSONObject();
                if (!dynRoot.optBoolean("uncap_menu_frame_rate", false)) {
                    dynRoot.put("uncap_menu_frame_rate", true);
                    writeString(dynCfg, dynRoot.toString(2));
                }
            } catch (Throwable ignored) {}

            File ifCfg = new File(cfgDir, "immediatelyfast.json");
            if (!ifCfg.exists() || applyPresetV5) {
                // Disable font_atlas_resizing & hud_batching on MobileGlues to prevent GPU pipeline freezes
                // whenever incoming chat messages or Unicode glyphs dynamically update the chat HUD.
                writeString(ifCfg, "{\n"
                    + "  \"font_atlas_resizing\": false,\n"
                    + "  \"map_atlas_generation\": true,\n"
                    + "  \"hud_batching\": false,\n"
                    + "  \"fast_text_lookup\": false,\n"
                    + "  \"fast_buffer_upload\": false,\n"
                    + "  \"experimental_sign_text_buffering\": false\n"
                    + "}\n");
            }

            File sodiumCfg = new File(cfgDir, "sodium-options.json");
            // Ensure Sodium does not abort on Android with "It appears that you are using Minevex Launcher"
            // (disables only desktop Windows/Nvidia/AMD context_creation workaround mixin; keeps 100% of Sodium's renderer!)
            File sodiumMixinsCfg = new File(cfgDir, "sodium-mixins.properties");
            try {
                String existingMixins = sodiumMixinsCfg.exists() ? readFileString(sodiumMixinsCfg) : "";
                if (!existingMixins.contains("mixin.workarounds.context_creation=false")) {
                    String nextMixins = existingMixins.trim().length() > 0
                        ? (existingMixins.trim() + "\nmixin.workarounds.context_creation=false\n")
                        : "# Minevex Android compatibility: keep full Sodium renderer without desktop Minevex Launcher abort\nmixin.workarounds.context_creation=false\n";
                    writeString(sodiumMixinsCfg, nextMixins);
                }
            } catch (Throwable ignored) {}
            if (applyPresetV5) {
                // One-time recovery: re-enable optimization mods that older Safe Mode disabled before sodium-mixins.properties existed
                File modsDirRec = new File(profileDir, "mods");
                if (modsDirRec.isDirectory()) {
                    File[] disFiles = modsDirRec.listFiles();
                    if (disFiles != null) {
                        for (int ri = 0; ri < disFiles.length; ri++) {
                            String fn = disFiles[ri].getName();
                            String fl = fn.toLowerCase(Locale.US);
                            if (fl.endsWith(".jar.disabled")
                                    && (fl.contains("sodium") || fl.contains("entityculling") || fl.contains("dynamic-fps"))) {
                                File restored = new File(modsDirRec, fn.substring(0, fn.length() - ".disabled".length()));
                                if (!restored.exists()) {
                                    disFiles[ri].renameTo(restored);
                                }
                            }
                        }
                    }
                }
            }
            if (!sodiumCfg.exists() || applyPresetV5) {
                writeString(sodiumCfg, "{\n"
                    + "  \"quality\": {\n"
                    + "    \"hidden_fluid_culling\": true,\n"
                    + "    \"improved_fluid_shaping\": false,\n"
                    + "    \"use_closest_point_entity_sort\": false,\n"
                    + "    \"pixel_filtering_mode\": \"NEAREST\"\n"
                    + "  },\n"
                    + "  \"performance\": {\n"
                    + "    \"chunk_builder_threads\": " + chunkThreads + ",\n"
                    + "    \"animate_only_visible_textures\": true,\n"
                    + "    \"use_entity_culling\": true,\n"
                    + "    \"use_fog_occlusion\": false,\n"
                    + "    \"use_block_face_culling\": true,\n"
                    + "    \"use_no_error_g_l_context\": false,\n"
                    + "    \"quad_splitting_mode\": \"OFF\"\n"
                    + "  },\n"
                    + "  \"advanced\": {\n"
                    + "    \"enable_memory_tracing\": false,\n"
                    + "    \"use_advanced_staging_buffers\": false,\n"
                    + "    \"cpu_render_ahead_limit\": " + renderAhead + "\n"
                    + "  },\n"
                    + "  \"debug\": {\n"
                    + "    \"terrain_sorting_enabled\": true\n"
                    + "  }\n"
                    + "}\n");
            } else {
                // Existing config is the player's: never force the device-default
                // thread count over their in-game choice (reported bug: setting
                // Sodium threads to 3 in-game reverted to 1/2 on next launch).
                // Only clamp values above the mobile safety ceiling of 2, where
                // extra meshing threads starve the render thread while moving.
                try {
                    org.json.JSONObject sodiumRoot = new org.json.JSONObject(readFileString(sodiumCfg));
                    org.json.JSONObject perf = sodiumRoot.optJSONObject("performance");
                    if (perf != null) {
                        int cur = perf.optInt("chunk_builder_threads", -1);
                        if (cur > 2) {
                            perf.put("chunk_builder_threads", 2);
                            writeString(sodiumCfg, sodiumRoot.toString(2));
                        }
                    }
                } catch (Throwable ignored) {}
            }

            File sxCfg = new File(cfgDir, "sodium-extra-options.json");
            if (!sxCfg.exists() || applyPresetV5) {
                writeString(sxCfg, "{\n"
                    + "  \"animation_settings\": { \"animation\": false, \"water\": false, \"lava\": false, \"fire\": false, \"portal\": false, \"block_animations\": false, \"sculk_sensor\": false },\n"
                    + "  \"particle_settings\": { \"particles\": false, \"rain_splash\": false, \"block_break\": false, \"block_breaking\": false },\n"
                    + "  \"detail_settings\": { \"sky\": true, \"sun\": true, \"moon\": true, \"stars\": true, \"rain_snow\": false, \"biome_colors\": true, \"sky_colors\": true },\n"
                    + "  \"render_settings\": { \"fog_distance\": 0, \"multi_dimension_fog_control\": false, \"light_updates\": true, \"item_frame\": true, \"armor_stand\": true, \"painting\": true, \"piston\": true, \"beacon_beam\": false, \"limit_beacon_beam_height\": true, \"enchanting_table_book\": false, \"item_frame_name_tag\": false, \"player_name_tag\": true },\n"
                    + "  \"extra_settings\": { \"overlay_corner\": \"TOP_LEFT\", \"text_contrast\": \"NONE\", \"show_fps\": false, \"show_f_p_s_extended\": false, \"show_coords\": false, \"reduce_resolution_on_mac\": true, \"use_adaptive_sync\": false, \"cloud_height\": 192, \"toasts\": true, \"advancement_toast\": true, \"recipe_toast\": false, \"system_toast\": true, \"tutorial_toast\": false, \"instant_sneak\": false, \"prevent_shaders\": false, \"steady_debug_hud\": true, \"steady_debug_hud_refresh_interval\": 1 }\n"
                    + "}\n");
            }
            File badOptCfg = new File(cfgDir, "badoptimizations.txt");
            if (badOptCfg.exists() && badOptCfg.length() < 500L) {
                // Remove old incomplete 4-line stub so BadOptimizations 3.x generates its full valid config.
                String boTxt = readFileString(badOptCfg);
                if (!boTxt.contains("ignore_mod_incompatibilities")) {
                    //noinspection ResultOfMethodCallIgnored
                    badOptCfg.delete();
                }
            }
            File ecCfg = new File(cfgDir, "entityculling.json");
            if (!ecCfg.exists() || applyPresetV5) {
                writeString(ecCfg, "{\n"
                    + "  \"configVersion\": 7,\n"
                    + "  \"renderNametagsThroughWalls\": false,\n"
                    + "  \"tracingDistance\": 64,\n"
                    + "  \"debugMode\": false,\n"
                    + "  \"sleepDelay\": 10,\n"
                    + "  \"hitboxLimit\": 32,\n"
                    + "  \"skipMarkerArmorStands\": true,\n"
                    + "  \"skipBlockEntityCulling\": false,\n"
                    + "  \"tickCulling\": true,\n"
                    + "  \"disableF3\": false\n"
                    + "}\n");
            }
            File mcCfg = new File(cfgDir, "moreculling.toml");
            boolean fixMcCfg = !mcCfg.exists() || applyPresetV5;
            if (!fixMcCfg) {
                try { fixMcCfg = readFileString(mcCfg).contains("\"check\""); } catch (Throwable ignored) {}
            }
            if (fixMcCfg) {
                writeString(mcCfg, "version = 1\n"
                    + "enableSodiumMenu = true\n"
                    + "cloudCulling = true\n"
                    + "signTextCulling = true\n"
                    + "rainCulling = true\n"
                    + "useBlockStateCulling = true\n"
                    + "useCustomItemFrameRenderer = true\n"
                    + "itemFrameMapCulling = true\n"
                    + "paintingCulling = true\n"
                    + "leavesCullingMode = \"CHECK\"\n"
                    + "leavesCullingAmount = 2\n"
                    + "endGatewayCulling = true\n"
                    + "beaconBeamCulling = true\n");
            }
            File modMenuCfg = new File(cfgDir, "modmenu.json");
            if (!modMenuCfg.exists() || applyPresetV5) {
                writeString(modMenuCfg, "{\n"
                    + "  \"mods_button_style\": \"classic\",\n"
                    + "  \"game_menu_button_style\": \"below_bugs\",\n"
                    + "  \"modify_title_screen\": true,\n"
                    + "  \"modify_game_menu\": true\n"
                    + "}\n");
            }
            if (applyPresetV5) {
                writeString(optMarker, "ok");
            }
            // Render-scale GUI compensation last, after every other options write.
            compensateGuiScaleForRenderScale(ctx, profileDir, renderScalePct);
            // Diagnostic log of effective options.txt VSync / maxFps / inactivityFpsLimit
            try {
                String finalOpt = readFileString(optFile);
                String optVsync = readOptionValue(finalOpt, "enableVsync", "unset");
                String optMaxFps = readOptionValue(finalOpt, "maxFps", "unset");
                String optInact = readOptionValue(finalOpt, "inactivityFpsLimit", "unset");
                net.kdt.pojavlaunch.utils.JREUtils.trace("[FPS_DIAG] options.txt enableVsync=" + optVsync + " maxFps=" + optMaxFps + " inactivityFpsLimit=" + optInact);
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
    }

    /** Minecraft's auto GUI-scale ceiling for a window size (320x240 minimum GUI area). */
    private static int mcMaxGuiScale(int w, int h) {
        int i = 1;
        while (i < 16 && w / (i + 1) >= 320 && h / (i + 1) >= 240) i++;
        return i;
    }

    /**
     * Keeps the GUI from shrinking when the render scale lowers the internal
     * resolution. The game sees the scaled (small) window, so its auto GUI
     * scale drops levels and the GUI/HUD literally gets smaller on screen —
     * users expect the picture to only get blurrier. Compensation: raise the
     * guiScale option by the number of levels lost between the full-size and
     * scaled window ceilings, capped at the scaled ceiling (Minecraft clamps
     * anything above it anyway, so this can never overshoot into a broken
     * layout). The player's own choice is tracked in a sidecar marker
     * (.minevex_gui_scale_comp = "base applied"): if the current value differs
     * from what we last wrote, the player changed it in Video Settings and we
     * adopt that as the new base. At 100% render scale the base is written
     * back untouched. Any failure is a silent no-op.
     */
    private static void compensateGuiScaleForRenderScale(Context ctx, File profileDir, int renderScalePct) {
        try {
            if (ctx == null || profileDir == null) return;
            File optFile = new File(profileDir, "options.txt");
            if (!optFile.isFile()) return;
            android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            int fullW = dm.widthPixels;
            int fullH = dm.heightPixels;
            if (fullW <= 0 || fullH <= 0) return;
            float scale = Math.max(0.40f, Math.min(1.0f, renderScalePct / 100f));
            int scaledW = Math.max(480, Math.round(fullW * scale));
            int scaledH = Math.max(270, Math.round(fullH * scale));
            int maxFull = mcMaxGuiScale(fullW, fullH);
            int maxScaled = mcMaxGuiScale(scaledW, scaledH);
            int lost = Math.max(0, maxFull - maxScaled);

            String content = readFileString(optFile);
            int cur = 0;
            try { cur = Integer.parseInt(readOptionValue(content, "guiScale", "0").trim()); }
            catch (Throwable ignored) { cur = 0; }

            File marker = new File(profileDir, ".minevex_gui_scale_comp");
            int base = -1;
            int appliedPrev = -1;
            try {
                if (marker.isFile()) {
                    String[] parts = readFileString(marker).trim().split("\\s+");
                    if (parts.length == 2) {
                        base = Integer.parseInt(parts[0]);
                        appliedPrev = Integer.parseInt(parts[1]);
                    }
                }
            } catch (Throwable ignored) { base = -1; appliedPrev = -1; }
            if (base < 0 || cur != appliedPrev) {
                // First run, or the player changed GUI scale in-game: adopt it.
                base = cur;
            }

            int target;
            if (scale >= 0.999f || lost == 0) {
                target = base;
            } else {
                int baseEff = (base == 0 ? maxFull : base);
                target = Math.min(baseEff + lost, maxScaled);
                if (target < 1) target = 1;
            }
            if (target != cur) {
                writeString(optFile, upsertOption(content, "guiScale", Integer.toString(target)));
            }
            writeString(marker, base + " " + target);
        } catch (Throwable ignored) {}
    }

    /**
     * Writes {@code mouseSpeedPct} (clamped 1-600) into profile {@code config/minevex-hud.json}
     * under "settings" without disturbing other HUD customization. Creates a minimal file when
     * none exists. The Minevex client mod reads this to scale mouse sensitivity.
     */
    private static void applyMouseSpeedToHudConfig(File profileDir, int pct) {
        try {
            if (profileDir == null) return;
            int clamped = Math.max(1, Math.min(600, pct));
            File cfgDir = new File(profileDir, "config");
            if (!cfgDir.exists()) cfgDir.mkdirs();
            File hud = new File(cfgDir, "minevex-hud.json");
            JSONObject root;
            if (hud.exists()) {
                String raw = readFileString(hud);
                try { root = new JSONObject(raw); } catch (Throwable t) { root = new JSONObject(); }
            } else {
                root = new JSONObject();
            }
            JSONObject settings = root.optJSONObject("settings");
            if (settings == null) settings = new JSONObject();
            settings.put("mouseSpeedPct", clamped);
            root.put("settings", settings);
            writeString(hud, root.toString(2));
        } catch (Throwable ignored) {}
    }

    private static String readOptionValue(String content, String key, String fallback) {
        if (content == null) return fallback;
        String prefix = key + ":";
        String[] lines = content.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].replace("\r", "");
            if (line.startsWith(prefix)) return line.substring(prefix.length()).trim();
        }
        return fallback;
    }

    private static String upsertOption(String content, String key, String value) {
        String prefix = key + ":";
        String[] lines = content.split("\n");
        StringBuilder sb = new StringBuilder(content.length() + 32);
        boolean found = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].replace("\r", "");
            if (line.startsWith(prefix)) {
                sb.append(prefix).append(value).append('\n');
                found = true;
            } else if (line.length() > 0) {
                sb.append(line).append('\n');
            }
        }
        if (!found) sb.append(prefix).append(value).append('\n');
        return sb.toString();
    }

    private static void installArm64Jre(final Context ctx, File jreDir, String manifestUrl, final int major, final InstallProgress cb) throws Exception {
        SafetyGuard.ensureFreeStorageMb(ctx.getFilesDir(), 350);
        if (!jreDir.exists()) jreDir.mkdirs();
        File tmpDir = new File(ctx.getCacheDir(), "jre" + major + "-dl");
        if (!tmpDir.exists()) tmpDir.mkdirs();

        // Fast Path: Native ARM64 Rust parallel downloader + SHA-256 + zip + gzip decompressor
        if (RustFastEngine.isAvailable()) {
            try {
                LauncherLog.append(ctx, "RUNTIME", "Using native RustFastEngine for ARM64 OpenJDK " + major);
                RustFastEngine.installJre(manifestUrl, jreDir, tmpDir, major, new RustFastEngine.ProgressSink() {
                    @Override public void onProgress(int pct, String stage) {
                        int scaled = 5 + (pct * 21) / 100; // Map 0..100 -> 5..26 for full install bar
                        emit(cb, scaled, stage);
                    }
                });
                if (new File(jreDir, ".ready").exists() && new File(jreDir, "lib/modules").exists()) {
                    LauncherLog.append(ctx, "RUNTIME", "RustFastEngine installed OpenJDK " + major + " cleanly");
                    return;
                }
            } catch (Throwable rustErr) {
                LauncherLog.append(ctx, "RUNTIME", "RustFastEngine fallback to Java for OpenJDK " + major + ": " + rustErr);
            }
        }

        emit(cb, 6, "Fetching ARM64 OpenJDK " + major + " runtime manifest...");
        String manifestRaw = SafetyGuard.stripBom(httpGetString(manifestUrl));
        JSONObject m = new JSONObject(manifestRaw);
        JSONObject core = m.getJSONObject("core");
        JSONArray parts = m.getJSONArray("modulesParts");

        // Download core zip + ALL module parts IN PARALLEL (4x faster first-time setup!)
        File coreZip = new File(tmpDir, "jre" + major + "-core.zip");
        List<LibDownload> jreBatch = new ArrayList<LibDownload>();
        jreBatch.add(new LibDownload(core.getString("url"), coreZip));

        List<File> partFiles = new ArrayList<File>();
        List<String> partShas = new ArrayList<String>();
        for (int i = 0; i < parts.length(); i++) {
            JSONObject p = parts.getJSONObject(i);
            File pf = new File(tmpDir, p.getString("file"));
            jreBatch.add(new LibDownload(p.getString("url"), pf));
            partFiles.add(pf);
            partShas.add(p.optString("sha256", ""));
        }

        emit(cb, 8, "Downloading Java " + major + " runtime (4 parallel streams)...");
        downloadBatch(jreBatch, cb, 8, 12, "Java " + major + " Runtime", 4);

        // Verify SHA-256 on core + every part
        String coreSha = core.optString("sha256", "");
        if (coreSha.length() > 0 && !SafetyGuard.verifyFileHash(coreZip, "SHA-256", coreSha)) {
            coreZip.delete();
            throw new SecurityException("Hash mismatch on Java " + major + " core package. Please retry.");
        }
        for (int i = 0; i < partFiles.size(); i++) {
            String ps = partShas.get(i);
            if (ps.length() > 0 && !SafetyGuard.verifyFileHash(partFiles.get(i), "SHA-256", ps)) {
                partFiles.get(i).delete();
                throw new SecurityException("Hash mismatch on Java " + major + " part " + (i + 1) + ". Please retry.");
            }
        }

        emit(cb, 21, "Extracting Java " + major + " binaries & libraries...");
        unzipFile(coreZip, jreDir);
        coreZip.delete();

        // Stream concatenated gzip parts directly into jre/lib/modules
        emit(cb, 23, "Decompressing Java " + major + " runtime modules...");
        List<InputStream> streams = new ArrayList<InputStream>();
        for (int i = 0; i < partFiles.size(); i++) {
            streams.add(new BufferedInputStream(new FileInputStream(partFiles.get(i)), 32768));
        }
        File modulesOut = new File(new File(jreDir, "lib"), "modules");
        if (modulesOut.getParentFile() != null && !modulesOut.getParentFile().exists()) {
            modulesOut.getParentFile().mkdirs();
        }
        GZIPInputStream gzin = new GZIPInputStream(new SequenceInputStream(Collections.enumeration(streams)), 32768);
        FileOutputStream fos = new FileOutputStream(modulesOut);
        byte[] buf = new byte[32768];
        int n;
        while ((n = gzin.read(buf)) != -1) {
            fos.write(buf, 0, n);
        }
        fos.flush();
        fos.close();
        gzin.close();

        for (int i = 0; i < partFiles.size(); i++) {
            partFiles.get(i).delete();
        }

        emit(cb, 25, "Verifying ARM64 OpenJDK " + major + " runtime...");
        chmodJreFast(jreDir);
        File libjvm = new File(jreDir, "lib/server/libjvm.so");
        if (modulesOut.length() < 15_000_000L || libjvm.length() < 5_000_000L) {
            throw new Exception("Java " + major + " install incomplete (modules=" + modulesOut.length()
                    + ", libjvm=" + libjvm.length() + "). Please retry.");
        }
        writeString(new File(jreDir, ".ready"), "jre" + major + "-arm64-ok");
        emit(cb, 26, "Java " + major + " verified and ready!");
    }

    /** Downloads & caches ARM64 Android libshaderc.so + libspirv-cross.so required by MC 26.3 RenderPearl GlslCompiler. */
    private static void ensureMc263ShaderNatives(Context ctx, InstallProgress cb) throws Exception {
        File natDir = new File(ctx.getFilesDir(), "runtimes/natives263");
        File sh = new File(natDir, "libshaderc.so");
        File sp = new File(natDir, "libspirv-cross.so");
        if (sh.exists() && sh.length() > 1_000_000L && sp.exists() && sp.length() > 100_000L) {
            return;
        }
        if (!natDir.exists()) natDir.mkdirs();
        emit(cb, 27, "Downloading MC 26.3 shader compiler natives (ARM64)...");
        File tmpZip = new File(ctx.getCacheDir(), "natives-26.3-arm64.zip.tmp");
        httpDownloadFile("https://minevex.site/downloads/natives-26.3-arm64.zip", tmpZip);
        java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(new FileInputStream(tmpZip));
        try {
            java.util.zip.ZipEntry ze;
            byte[] buf = new byte[32768];
            while ((ze = zin.getNextEntry()) != null) {
                String n = ze.getName();
                if (ze.isDirectory() || (!n.endsWith("libshaderc.so") && !n.endsWith("libspirv-cross.so"))) continue;
                String base = n.contains("/") ? n.substring(n.lastIndexOf('/') + 1) : n;
                File out = new File(natDir, base);
                FileOutputStream fos = new FileOutputStream(out);
                try {
                    int r;
                    while ((r = zin.read(buf)) != -1) fos.write(buf, 0, r);
                    fos.flush();
                } finally {
                    fos.close();
                }
                try { out.setReadable(true, false); out.setExecutable(true, false); } catch (Throwable ignored) {}
            }
        } finally {
            zin.close();
            //noinspection ResultOfMethodCallIgnored
            tmpZip.delete();
        }
        if (!sh.exists() || sh.length() < 1_000_000L || !sp.exists() || sp.length() < 100_000L) {
            throw new Exception("MC 26.3 shader compiler natives incomplete (shaderc=" + sh.length() + ", spvc=" + sp.length() + ").");
        }
        LauncherLog.append(ctx, "INSTALL", "MC 26.3 ARM64 shader natives ready shaderc=" + sh.length() + " spvc=" + sp.length());
        emit(cb, 28, "MC 26.3 shader compiler natives ready!");
    }

    private static void unpackBundledComponents(Context ctx, File dstRoot) throws Exception {
        if (!dstRoot.exists()) dstRoot.mkdirs();
        File stamp = new File(dstRoot, ".unpacked_v_" + LauncherStore.APP_VERSION + "_r2");
        File lwjglJar = new File(dstRoot, "lwjgl3/lwjgl-glfw-classes.jar");
        File lwjglVulkanJar = new File(dstRoot, "lwjgl3/lwjgl-vulkan.jar");
        File mod263 = new File(dstRoot, "minevex/minevex-client-mod-26.3.jar");
        File mod12111 = new File(dstRoot, "minevex/minevex-client-mod-1.21.11.jar");
        File mod1211 = new File(dstRoot, "minevex/minevex-client-mod-1.21.1.jar");
        File fab12111 = new File(dstRoot, "minevex/fabric-api-0.141.6+1.21.11.jar");
        File resolv = new File(dstRoot, "resolv.conf");
        if (stamp.isFile()
                && assetSizeMatches(ctx.getAssets(), "components/minevex/minevex-client-mod-26.3.jar", mod263)
                && assetSizeMatches(ctx.getAssets(), "components/minevex/minevex-client-mod-1.21.11.jar", mod12111)
                && assetSizeMatches(ctx.getAssets(), "components/minevex/minevex-client-mod-1.21.1.jar", mod1211)
                && lwjglJar.isFile() && lwjglJar.length() > 100_000L
                && lwjglVulkanJar.isFile() && lwjglVulkanJar.length() > 100_000L
                && mod263.isFile() && mod263.length() > 10_000L
                && mod12111.isFile() && mod12111.length() > 100_000L
                && mod1211.isFile() && mod1211.length() > 100_000L
                && fab12111.isFile() && fab12111.length() > 100_000L
                && resolv.isFile()) {
            return;
        }
        AssetManager am = ctx.getAssets();
        copyAssetTree(am, "components", dstRoot);

        // Direct fallback for critical jars so OEM AssetManager.list() quirks can never skip them.
        copySingleAssetQuietly(am, "components/lwjgl3/lwjgl-glfw-classes.jar", lwjglJar, true);
        copySingleAssetQuietly(am, "components/lwjgl3/lwjgl-vulkan.jar", lwjglVulkanJar, true);
        copySingleAssetQuietly(am, "components/minevex/minevex-client-mod-26.3.jar", mod263, true);
        copySingleAssetQuietly(am, "components/minevex/minevex-client-mod-1.21.11.jar", mod12111, true);
        copySingleAssetQuietly(am, "components/minevex/minevex-client-mod-1.21.1.jar", mod1211, true);
        copySingleAssetQuietly(am, "components/minevex/fabric-api-0.141.6+1.21.11.jar", fab12111, true);
        copySingleAssetQuietly(am, "components/security/log4j-rce-patch-1.12.xml",
                new File(dstRoot, "security/log4j-rce-patch-1.12.xml"), false);

        // Write clean resolv.conf for Java DNS lookups on Android
        if (!resolv.exists()) {
            writeString(resolv, "nameserver 1.1.1.1\nnameserver 8.8.8.8\n");
        }
        try { writeString(stamp, LauncherStore.APP_VERSION); } catch (Throwable ignored) {}
    }

    /** True when the extracted jar has the same byte size as the one bundled in the APK (same-version rebuilds must refresh stale jars). */
    private static boolean assetSizeMatches(AssetManager am, String assetPath, File extracted) {
        try (InputStream in = am.open(assetPath)) {
            long n = 0;
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) != -1) n += r;
            return extracted.isFile() && n == extracted.length();
        } catch (Throwable t) {
            return true;
        }
    }

    private static void copySingleAssetQuietly(AssetManager am, String assetPath, File dstFile, boolean overwrite) {
        if (!overwrite && dstFile.exists() && dstFile.length() > 0) return;
        InputStream in = null;
        FileOutputStream out = null;
        try {
            File p = dstFile.getParentFile();
            if (p != null && !p.exists()) p.mkdirs();
            in = am.open(assetPath);
            out = new FileOutputStream(dstFile);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            out.flush();
        } catch (Throwable ignored) {
        } finally {
            if (out != null) try { out.close(); } catch (Throwable ignored) {}
            if (in != null) try { in.close(); } catch (Throwable ignored) {}
        }
    }

    private static void copyAssetTree(AssetManager am, String assetPath, File dstDir) throws Exception {
        String[] children = am.list(assetPath);
        if (children == null || children.length == 0) {
            // Leaf file
            boolean forceRefresh = assetPath.endsWith("lwjgl-glfw-classes.jar");
            if (forceRefresh || !dstDir.exists() || dstDir.length() == 0) {
                File p = dstDir.getParentFile();
                if (p != null && !p.exists()) p.mkdirs();
                InputStream in = am.open(assetPath);
                FileOutputStream out = new FileOutputStream(dstDir);
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                out.flush();
                out.close();
                in.close();
            }
            return;
        }
        if (!dstDir.exists()) dstDir.mkdirs();
        for (int i = 0; i < children.length; i++) {
            copyAssetTree(am, assetPath + "/" + children[i], new File(dstDir, children[i]));
        }
    }

    private static void unzipFile(File zipFile, File destDir) throws Exception {
        ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile), 32768));
        byte[] buf = new byte[32768];
        ZipEntry ze;
        while ((ze = zis.getNextEntry()) != null) {
            File outFile = SafetyGuard.safeResolveChild(destDir, ze.getName());
            if (ze.isDirectory()) {
                outFile.mkdirs();
            } else {
                File p = outFile.getParentFile();
                if (p != null && !p.exists()) p.mkdirs();
                FileOutputStream fos = new FileOutputStream(outFile);
                int n;
                while ((n = zis.read(buf)) != -1) {
                    fos.write(buf, 0, n);
                }
                fos.flush();
                fos.close();
            }
            zis.closeEntry();
        }
        zis.close();
    }

    /** Fast targeted chmod (~25 executables/shared libs, < 5ms instead of walking entire JRE). */
    private static void chmodJreFast(File jreDir) {
        if (jreDir == null || !jreDir.isDirectory()) return;
        try { Os.chmod(jreDir.getAbsolutePath(), 0755); } catch (Throwable ignored) {}
        String[] subDirs = new String[] { "bin", "lib", "lib/server", "lib/jli" };
        for (int d = 0; d < subDirs.length; d++) {
            File sub = new File(jreDir, subDirs[d]);
            if (!sub.isDirectory()) continue;
            try { Os.chmod(sub.getAbsolutePath(), 0755); } catch (Throwable ignored) {}
            File[] files = sub.listFiles();
            if (files == null) continue;
            boolean isBin = "bin".equals(subDirs[d]);
            for (int i = 0; i < files.length; i++) {
                File f = files[i];
                if (!f.isFile()) continue;
                String name = f.getName();
                if (isBin || name.endsWith(".so") || "jspawnhelper".equals(name)) {
                    try { Os.chmod(f.getAbsolutePath(), 0755); } catch (Throwable ignored) {}
                }
            }
        }
    }

    private static boolean libraryAllowedOnLinux(JSONObject lib) {
        JSONArray rules = lib.optJSONArray("rules");
        if (rules == null || rules.length() == 0) return true;
        boolean allowed = false;
        for (int i = 0; i < rules.length(); i++) {
            JSONObject r = rules.optJSONObject(i);
            if (r == null) continue;
            String action = r.optString("action", "allow");
            JSONObject os = r.optJSONObject("os");
            boolean matches = (os == null) || "linux".equals(os.optString("name", ""));
            if (matches) {
                allowed = "allow".equals(action);
            }
        }
        return allowed;
    }

    private static String artifactKey(String mavenName, String fallbackPath) {
        if (mavenName != null && mavenName.length() > 0) {
            String[] p = mavenName.split(":");
            if (p.length >= 2) return p[0] + ":" + p[1];
        }
        return fallbackPath;
    }

    private static String mavenNameToPath(String name) {
        if (name == null) return null;
        String[] p = name.split(":");
        if (p.length < 3) return null;
        String group = p[0].replace('.', '/');
        String art = p[1];
        String ver = p[2];
        return group + "/" + art + "/" + ver + "/" + art + "-" + ver + ".jar";
    }

    private static void downloadBatch(List<LibDownload> items, InstallProgress cb, int basePct, int spanPct, String label, int threads) throws Exception {
        int total = items.size();
        AtomicInteger done = new AtomicInteger(0);
        AtomicInteger failed = new AtomicInteger(0);
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(2, Math.min(threads, total)));

        for (int i = 0; i < total; i++) {
            pool.execute(new BatchItemTask(items.get(i), done, failed, total, cb, basePct, spanPct, label));
        }
        pool.shutdown();
        pool.awaitTermination(30, TimeUnit.MINUTES);

        if (failed.get() > 0 && failed.get() > Math.max(5, total / 10)) {
            LauncherLog.append(null, "DOWNLOAD", label + " batch FAILED " + failed.get() + "/" + total + " files");
            throw new Exception(label + " download had " + failed.get() + " network errors. Check internet and retry.");
        }
        LauncherLog.append(null, "DOWNLOAD", label + " batch ok files=" + total + " failed=" + failed.get());
    }

    private static void emit(InstallProgress cb, int pct, String stage) {
        if (cb != null) cb.onProgress(pct, stage);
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
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code + " for " + urlStr);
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
     * Fetches a Mojang JSON document with bounded retries and short backoff. Called only from
     * installer worker threads. A socket closed mid response can end the stream without an
     * exception, so validate the JSON as part of each attempt.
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

    private static void httpDownloadFile(String urlStr, File dest) throws Exception {
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        int attempts = 0;
        Exception last = null;
        long delay = 1000;
        while (attempts < 5) {
            attempts++;
            File tmp = new File(dest.getAbsolutePath() + ".part");
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(45000);
                conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
                int code = conn.getResponseCode();
                if (code == 429 || code >= 500) {
                    throw new Exception("HTTP " + code + " (retryable)");
                }
                if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
                InputStream in = new BufferedInputStream(conn.getInputStream(), 32768);
                FileOutputStream out = new FileOutputStream(tmp);
                byte[] buf = new byte[32768];
                int n;
                long total = 0;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    total += n;
                }
                out.flush();
                out.close();
                in.close();
                conn.disconnect();
                conn = null;
                if (total <= 0) throw new Exception("Empty download");
                String lowerName = dest.getName().toLowerCase();
                if (lowerName.endsWith(".jar")) {
                    File destParent = dest.getParentFile();
                    boolean isModJar = destParent != null && "mods".equalsIgnoreCase(destParent.getName());
                    verifyJarIntegrity(tmp, isModJar);
                }
                if (dest.exists()) dest.delete();
                if (!tmp.renameTo(dest)) {
                    copyFile(tmp, dest);
                    tmp.delete();
                }
                return;
            } catch (Exception e) {
                last = e;
                if (conn != null) try { conn.disconnect(); } catch (Exception ignored) {}
                try { new File(dest.getAbsolutePath() + ".part").delete(); } catch (Exception ignored) {}
                if (attempts < 5) {
                    long jitter = (long) (Math.random() * 250);
                    try { Thread.sleep(Math.min(16000, delay) + jitter); } catch (InterruptedException ignored) {}
                    delay *= 2;
                }
            }
        }
        throw last != null ? last : new Exception("Download failed");
    }

    /** Verifies a downloaded .jar is a valid non-empty ZIP archive; only requires fabric.mod.json for Fabric mod jars inside mods/. */
    private static void verifyJarIntegrity(File jar, boolean requireFabricModJson) throws Exception {
        java.util.zip.ZipFile zf = null;
        try {
            zf = new java.util.zip.ZipFile(jar);
            java.util.Enumeration<? extends java.util.zip.ZipEntry> entries = zf.entries();
            int entryCount = 0;
            java.util.zip.ZipEntry fabricEntry = null;
            while (entries.hasMoreElements()) {
                java.util.zip.ZipEntry e = entries.nextElement();
                if (e.isDirectory()) continue;
                entryCount++;
                if ("fabric.mod.json".equals(e.getName())) fabricEntry = e;
            }
            if (entryCount <= 0) throw new Exception("Invalid JAR: empty archive");
            if (requireFabricModJson) {
                if (fabricEntry == null) throw new Exception("Invalid mod JAR: missing fabric.mod.json");
                java.io.InputStream in = zf.getInputStream(fabricEntry);
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                in.close();
                String meta = new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
                if (meta.indexOf("\"id\"") < 0) throw new Exception("Invalid fabric.mod.json");
            }
        } finally {
            if (zf != null) {
                try { zf.close(); } catch (Exception ignored) {}
            }
        }
    }

    private static void copyFile(File src, File dst) throws Exception {
        File p = dst.getParentFile();
        if (p != null && !p.exists()) p.mkdirs();
        FileInputStream in = new FileInputStream(src);
        FileOutputStream out = new FileOutputStream(dst);
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        out.flush();
        out.close();
        in.close();
    }

    private static String readFileString(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        in.close();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void writeString(File f, String s) throws Exception {
        File p = f.getParentFile();
        if (p != null && !p.exists()) p.mkdirs();
        FileOutputStream fos = new FileOutputStream(f);
        fos.write(s.getBytes(StandardCharsets.UTF_8));
        fos.flush();
        fos.close();
    }

    private static final class LibDownload {
        final String url;
        final File dest;
        LibDownload(String url, File dest) { this.url = url; this.dest = dest; }
    }

    private static final class BatchItemTask implements Runnable {
        private final LibDownload item;
        private final AtomicInteger done;
        private final AtomicInteger failed;
        private final int total;
        private final InstallProgress cb;
        private final int basePct;
        private final int spanPct;
        private final String label;

        BatchItemTask(LibDownload item, AtomicInteger done, AtomicInteger failed, int total,
                      InstallProgress cb, int basePct, int spanPct, String label) {
            this.item = item;
            this.done = done;
            this.failed = failed;
            this.total = total;
            this.cb = cb;
            this.basePct = basePct;
            this.spanPct = spanPct;
            this.label = label;
        }

        @Override
        public void run() {
            boolean ok = false;
            for (int attempt = 0; attempt < 2 && !ok; attempt++) {
                try {
                    httpDownloadFile(item.url, item.dest);
                    ok = true;
                } catch (Exception ignored) {
                }
            }
            if (!ok) failed.incrementAndGet();
            int cur = done.incrementAndGet();
            if (cur == total || cur % 6 == 0) {
                int pct = basePct + ((cur * spanPct) / Math.max(1, total));
                emit(cb, Math.min(99, pct), "Downloading " + label + " (" + cur + "/" + total + ")...");
            }
        }
    }
}
