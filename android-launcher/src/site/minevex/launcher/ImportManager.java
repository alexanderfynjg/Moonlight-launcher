package site.minevex.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.DisplayMetrics;
import android.view.Gravity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Handles importing full Minecraft profiles from .zip archives (auto-extracted safely into a new profile)
 * and importing on-screen touch control layouts (.json) from Minevex or compatible Android launcher formats.
 */
public final class ImportManager {

    public static final class ProfileImportResult {
        public LauncherStore.Profile profile;
        public int filesExtracted;
        public int modsCount;
        public int resourcePacksCount;
    }

    public static final class ControlsImportResult {
        public String sourceFormat;
        public int controlCount;
        public String profileName;
    }

    public static final class ImportedFileResult {
        public String fileName;
        public long sizeBytes;
        public File destFile;
        public boolean shaderPack;
    }

    public static final class ModsZipImportResult {
        public String archiveName;
        public int jarsExtracted;
        public int skippedEntries;
        public List<String> fileNames = new ArrayList<String>();
    }

    public static final class SchematicImportResult {
        public int count;
        public List<String> fileNames = new ArrayList<String>();
        public boolean syncedToWorldEdit;
    }

    /** Imports a user's own downloaded Fabric/Java mod (.jar) directly into the active profile's mods/ folder. */
    public static ImportedFileResult importModJar(Context ctx, LauncherStore store, Uri uri) throws Exception {
        String rawName = resolveDisplayName(ctx, uri, "custom-mod.jar");
        LauncherLog.append(ctx, "IMPORT", "modJar start file=" + rawName);
        if (!rawName.toLowerCase().endsWith(".jar")) {
            throw new Exception("Only .jar files can be imported as mods (selected: " + rawName + ").");
        }
        LauncherStore.Profile prof = store.getActiveProfile();
        File modsDir = new File(store.getProfileDir(prof), "mods");
        if (!modsDir.exists()) modsDir.mkdirs();
        return copyValidatedArchive(ctx, uri, modsDir, rawName, ".jar");
    }

    /** Imports a bulk Mods pack (.zip) by extracting every valid .jar mod inside into the active profile's mods/ folder. */
    public static ModsZipImportResult importModsZip(Context ctx, LauncherStore store, Uri uri) throws Exception {
        String rawName = resolveDisplayName(ctx, uri, "mods-pack.zip");
        if (!rawName.toLowerCase(Locale.US).endsWith(".zip")) {
            throw new Exception("Only .zip archives can be imported via Upload Mods (.zip) (selected: " + rawName + ").");
        }
        LauncherStore.Profile prof = store.getActiveProfile();
        File modsDir = new File(store.getProfileDir(prof), "mods");
        if (!modsDir.exists()) modsDir.mkdirs();

        ModsZipImportResult res = new ModsZipImportResult();
        res.archiveName = rawName;
        LauncherLog.append(ctx, "IMPORT", "modsZip start file=" + rawName);

        InputStream rawIn = null;
        ZipInputStream zis = null;
        try {
            rawIn = ctx.getContentResolver().openInputStream(uri);
            if (rawIn == null) throw new Exception("Could not open selected .zip file.");
            zis = new ZipInputStream(new BufferedInputStream(rawIn, 32768));
            byte[] buf = new byte[32768];
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                try {
                    if (ze.isDirectory()) continue;
                    String entryName = ze.getName();
                    if (entryName == null) continue;
                    String norm = entryName.replace('\\', '/');
                    if (norm.contains("__MACOSX/") || norm.startsWith(".")) {
                        res.skippedEntries++;
                        continue;
                    }
                    int slash = norm.lastIndexOf('/');
                    String baseName = slash >= 0 ? norm.substring(slash + 1) : norm;
                    if (baseName.startsWith("._") || !baseName.toLowerCase(Locale.US).endsWith(".jar")) {
                        res.skippedEntries++;
                        continue;
                    }
                    String safeName = baseName.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
                    if (safeName.length() <= 4) {
                        res.skippedEntries++;
                        continue;
                    }
                    File dest = SafetyGuard.safeResolveChild(modsDir, safeName);
                    File tmp = new File(modsDir, safeName + ".tmp");
                    FileOutputStream fos = new FileOutputStream(tmp);
                    byte[] head = new byte[4];
                    int headLen = 0;
                    long total = 0;
                    int n;
                    try {
                        while ((n = zis.read(buf)) != -1) {
                            if (headLen < 4) {
                                int take = Math.min(4 - headLen, n);
                                System.arraycopy(buf, 0, head, headLen, take);
                                headLen += take;
                            }
                            total += n;
                            if (total > 150L * 1024L * 1024L) {
                                throw new Exception("Mod entry too large: " + safeName);
                            }
                            fos.write(buf, 0, n);
                        }
                    } finally {
                        try { fos.close(); } catch (Throwable ignored) {}
                    }
                    boolean isZipMagic = headLen >= 2 && head[0] == 'P' && head[1] == 'K';
                    if (!isZipMagic || total < 64) {
                        try { tmp.delete(); } catch (Throwable ignored) {}
                        res.skippedEntries++;
                        continue;
                    }
                    if (dest.exists()) dest.delete();
                    if (!tmp.renameTo(dest)) {
                        try { tmp.delete(); } catch (Throwable ignored) {}
                        throw new Exception("Failed to write mod: " + safeName);
                    }
                    res.jarsExtracted++;
                    res.fileNames.add(safeName);
                } finally {
                    try { zis.closeEntry(); } catch (Throwable ignored) {}
                }
            }
        } finally {
            try { if (zis != null) zis.close(); } catch (Throwable ignored) {}
            try { if (rawIn != null) rawIn.close(); } catch (Throwable ignored) {}
        }
        if (res.jarsExtracted == 0) {
            throw new Exception("No valid .jar mod files were found inside \"" + rawName + "\".");
        }
        return res;
    }

    public static boolean isSchematicExtension(String fileName) {
        if (fileName == null) return false;
        String lower = fileName.toLowerCase(Locale.US);
        return lower.endsWith(".litematic") || lower.endsWith(".schem")
                || lower.endsWith(".schematic") || lower.endsWith(".nbt");
    }

    /** Imports a schematic (.litematic, .schem, .schematic, .nbt) or a .zip bundle of schematics into schematics/. */
    public static SchematicImportResult importSchematicFile(Context ctx, LauncherStore store, Uri uri, boolean alsoWorldEdit) throws Exception {
        String rawName = resolveDisplayName(ctx, uri, "build.litematic");
        LauncherLog.append(ctx, "IMPORT", "schematic start file=" + rawName);
        String lower = rawName.toLowerCase(Locale.US);
        LauncherStore.Profile prof = store.getActiveProfile();
        File profDir = store.getProfileDir(prof);
        File schemDir = new File(profDir, "schematics");
        if (!schemDir.exists()) schemDir.mkdirs();
        File weDir = alsoWorldEdit ? new File(new File(new File(profDir, "config"), "worldedit"), "schematics") : null;
        if (weDir != null && !weDir.exists()) weDir.mkdirs();

        SchematicImportResult res = new SchematicImportResult();
        res.syncedToWorldEdit = alsoWorldEdit;

        if (lower.endsWith(".zip")) {
            InputStream rawIn = null;
            ZipInputStream zis = null;
            try {
                rawIn = ctx.getContentResolver().openInputStream(uri);
                if (rawIn == null) throw new Exception("Could not open schematic .zip file.");
                zis = new ZipInputStream(new BufferedInputStream(rawIn, 32768));
                byte[] buf = new byte[32768];
                ZipEntry ze;
                while ((ze = zis.getNextEntry()) != null) {
                    try {
                        if (ze.isDirectory() || ze.getName() == null) continue;
                        String norm = ze.getName().replace('\\', '/');
                        if (norm.contains("__MACOSX/")) continue;
                        int slash = norm.lastIndexOf('/');
                        String baseName = slash >= 0 ? norm.substring(slash + 1) : norm;
                        if (baseName.startsWith("._") || !isSchematicExtension(baseName)) continue;
                        String safeName = baseName.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
                        File dest = SafetyGuard.safeResolveChild(schemDir, safeName);
                        FileOutputStream fos = new FileOutputStream(dest);
                        try {
                            int n;
                            while ((n = zis.read(buf)) != -1) fos.write(buf, 0, n);
                        } finally {
                            try { fos.close(); } catch (Throwable ignored) {}
                        }
                        if (weDir != null && (safeName.toLowerCase(Locale.US).endsWith(".schem")
                                || safeName.toLowerCase(Locale.US).endsWith(".schematic"))) {
                            copyRawFile(dest, SafetyGuard.safeResolveChild(weDir, safeName));
                        }
                        res.count++;
                        res.fileNames.add(safeName);
                    } finally {
                        try { zis.closeEntry(); } catch (Throwable ignored) {}
                    }
                }
            } finally {
                try { if (zis != null) zis.close(); } catch (Throwable ignored) {}
                try { if (rawIn != null) rawIn.close(); } catch (Throwable ignored) {}
            }
            if (res.count == 0) {
                throw new Exception("No .litematic / .schem / .schematic / .nbt files found inside \"" + rawName + "\".");
            }
            return res;
        }

        if (!isSchematicExtension(rawName)) {
            throw new Exception("Unsupported schematic file: " + rawName + ". Supported: .litematic, .schem, .schematic, .nbt, or .zip.");
        }
        String safeName = rawName.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        File dest = SafetyGuard.safeResolveChild(schemDir, safeName);
        InputStream in = null;
        FileOutputStream out = null;
        try {
            in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) throw new Exception("Could not open schematic file.");
            out = new FileOutputStream(dest);
            byte[] buf = new byte[32768];
            int n;
            long total = 0;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > 120L * 1024L * 1024L) throw new Exception("Schematic file exceeds 120 MB limit.");
                out.write(buf, 0, n);
            }
        } finally {
            try { if (out != null) out.close(); } catch (Throwable ignored) {}
            try { if (in != null) in.close(); } catch (Throwable ignored) {}
        }
        if (weDir != null && (safeName.toLowerCase(Locale.US).endsWith(".schem")
                || safeName.toLowerCase(Locale.US).endsWith(".schematic"))) {
            copyRawFile(dest, SafetyGuard.safeResolveChild(weDir, safeName));
        }
        res.count = 1;
        res.fileNames.add(safeName);
        return res;
    }

    private static void copyRawFile(File src, File dst) {
        FileInputStream fis = null;
        FileOutputStream fos = null;
        try {
            fis = new FileInputStream(src);
            fos = new FileOutputStream(dst);
            byte[] buf = new byte[32768];
            int n;
            while ((n = fis.read(buf)) != -1) fos.write(buf, 0, n);
        } catch (Throwable ignored) {
        } finally {
            try { if (fos != null) fos.close(); } catch (Throwable ignored) {}
            try { if (fis != null) fis.close(); } catch (Throwable ignored) {}
        }
    }

    /** Imports a user's own downloaded Texture Pack / Resource Pack (.zip) into the active profile's resourcepacks/ folder. */
    public static ImportedFileResult importResourcePackZip(Context ctx, LauncherStore store, Uri uri) throws Exception {
        String rawName = resolveDisplayName(ctx, uri, "texture-pack.zip");
        LauncherLog.append(ctx, "IMPORT", "resourcePack start file=" + rawName);
        if (!rawName.toLowerCase().endsWith(".zip")) {
            throw new Exception("Only .zip files can be imported as Texture Packs (selected: " + rawName + ").");
        }
        LauncherStore.Profile prof = store.getActiveProfile();
        File rpDir = new File(store.getProfileDir(prof), "resourcepacks");
        if (!rpDir.exists()) rpDir.mkdirs();
        ImportedFileResult res = copyValidatedArchive(ctx, uri, rpDir, rawName, ".zip");
        // Safety net: a shader pack picked here must never land in resourcepacks/ (Iris reads shaderpacks/).
        if (isShaderPackZip(res.destFile)) {
            File spDir = new File(store.getProfileDir(prof), "shaderpacks");
            if (!spDir.exists()) spDir.mkdirs();
            File dest = SafetyGuard.safeResolveChild(spDir, res.fileName);
            if (dest.exists()) dest.delete();
            if (!res.destFile.renameTo(dest)) {
                throw new Exception("This looks like a shader pack, but it could not be moved into shaderpacks/.");
            }
            res.destFile = dest;
            res.shaderPack = true;
        }
        return res;
    }

    /** Imports a user's own downloaded Shader Pack (.zip, e.g. Iris/OptiFine) into the active profile's shaderpacks/ folder. */
    public static ImportedFileResult importShaderPackZip(Context ctx, LauncherStore store, Uri uri) throws Exception {
        String rawName = resolveDisplayName(ctx, uri, "shader-pack.zip");
        LauncherLog.append(ctx, "IMPORT", "shaderPack start file=" + rawName);
        if (!rawName.toLowerCase().endsWith(".zip")) {
            throw new Exception("Only .zip files can be imported as Shaders (selected: " + rawName + ").");
        }
        LauncherStore.Profile prof = store.getActiveProfile();
        File spDir = new File(store.getProfileDir(prof), "shaderpacks");
        if (!spDir.exists()) spDir.mkdirs();
        ImportedFileResult res = copyValidatedArchive(ctx, uri, spDir, rawName, ".zip");
        if (!isShaderPackZip(res.destFile)) {
            res.destFile.delete();
            throw new Exception("\"" + res.fileName + "\" is not a shader pack (no shaders/ folder inside). "
                    + "If this is a texture pack, import it via Texture Packs instead.");
        }
        res.shaderPack = true;
        return res;
    }

    /** True for OptiFine/Iris shader zips: a shaders/ folder and no pack.mcmeta (resource packs have pack.mcmeta). */
    private static boolean isShaderPackZip(File f) {
        ZipFile zf = null;
        try {
            zf = new ZipFile(f);
            boolean hasShaders = false;
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                String n = en.nextElement().getName().replace('\\', '/').toLowerCase(Locale.US);
                if (n.endsWith("pack.mcmeta")) return false;
                if (n.startsWith("shaders/") || n.contains("/shaders/")) hasShaders = true;
            }
            return hasShaders;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (zf != null) try { zf.close(); } catch (Throwable ignored) {}
        }
    }

    private static ImportedFileResult copyValidatedArchive(Context ctx, Uri uri, File targetDir, String rawName, String requiredExt) throws Exception {
        String safeName = rawName.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (safeName.length() == 0 || safeName.startsWith(".")) safeName = "imported_" + System.currentTimeMillis() + requiredExt;
        if (!safeName.toLowerCase().endsWith(requiredExt)) safeName = safeName + requiredExt;
        File dest = SafetyGuard.safeResolveChild(targetDir, safeName);
        File tmp = new File(targetDir, safeName + ".tmp");

        InputStream in = null;
        FileOutputStream out = null;
        long total = 0;
        byte[] head = new byte[4];
        int headLen = 0;
        try {
            in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) throw new Exception("Could not open selected file.");
            out = new FileOutputStream(tmp);
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (headLen < 4) {
                    int take = Math.min(4 - headLen, n);
                    System.arraycopy(buf, 0, head, headLen, take);
                    headLen += take;
                }
                total += n;
                if (total > 250L * 1024L * 1024L) {
                    throw new Exception("File exceeds 250 MB safety limit.");
                }
                out.write(buf, 0, n);
            }
            out.flush();
        } catch (Exception e) {
            try { tmp.delete(); } catch (Throwable ignored) {}
            throw e;
        } finally {
            if (out != null) try { out.close(); } catch (Throwable ignored) {}
            if (in != null) try { in.close(); } catch (Throwable ignored) {}
        }

        if (total < 22 || headLen < 4 || head[0] != 0x50 || head[1] != 0x4B || head[2] != 0x03 || head[3] != 0x04) {
            tmp.delete();
            throw new Exception("Invalid archive: file is not a valid " + requiredExt.toUpperCase() + " package.");
        }
        if (dest.exists()) dest.delete();
        if (!tmp.renameTo(dest)) {
            tmp.delete();
            throw new Exception("Could not save imported file into " + targetDir.getName() + "/.");
        }

        ImportedFileResult res = new ImportedFileResult();
        res.fileName = safeName;
        res.sizeBytes = total;
        res.destFile = dest;
        return res;
    }

    private ImportManager() {}

    public static String resolveDisplayName(Context ctx, Uri uri, String fallback) {
        if (ctx == null || uri == null) return fallback;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null);
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && n.trim().length() > 0) return n.trim();
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
        String last = uri.getLastPathSegment();
        if (last != null && last.length() > 0) {
            int slash = last.lastIndexOf('/');
            if (slash >= 0) last = last.substring(slash + 1);
            if (last.length() > 0) return last;
        }
        return fallback;
    }

    /** Imports a .zip file only, auto-extracts it into a new Minevex profile, and activates it. */
    public static ProfileImportResult importProfileZip(Context ctx, LauncherStore store, Uri uri) throws Exception {
        String displayName = resolveDisplayName(ctx, uri, "ImportedProfile.zip");
        LauncherLog.append(ctx, "IMPORT", "profileZip start file=" + displayName);
        if (!displayName.toLowerCase().endsWith(".zip")) {
            throw new Exception("Only .zip files are supported for Profile Upload (selected: " + displayName + ").");
        }

        File tmpZip = new File(ctx.getCacheDir(), "import_profile_" + System.currentTimeMillis() + ".zip");
        InputStream in = null;
        FileOutputStream fos = null;
        try {
            in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) throw new Exception("Could not open selected .zip file.");
            fos = new FileOutputStream(tmpZip);
            byte[] buf = new byte[32768];
            int n;
            long total = 0;
            byte[] head = new byte[4];
            int headRead = 0;
            while ((n = in.read(buf)) != -1) {
                if (headRead < 4) {
                    int take = Math.min(4 - headRead, n);
                    System.arraycopy(buf, 0, head, headRead, take);
                    headRead += take;
                }
                fos.write(buf, 0, n);
                total += n;
            }
            fos.flush();
            if (total < 22 || headRead < 2 || head[0] != 'P' || head[1] != 'K') {
                throw new Exception("Invalid file: only valid .zip archives are allowed.");
            }
        } finally {
            if (fos != null) try { fos.close(); } catch (Throwable ignored) {}
            if (in != null) try { in.close(); } catch (Throwable ignored) {}
        }

        ZipFile zf = null;
        try {
            zf = new ZipFile(tmpZip);
            // Detect single common wrapper folder (e.g. "MyProfile/mods/...") and MC version hint
            String commonRoot = null;
            boolean sameRoot = true;
            int totalFiles = 0;
            String detectedMc = "1.21.11";
            Enumeration<? extends ZipEntry> scan = zf.entries();
            while (scan.hasMoreElements()) {
                ZipEntry ze = scan.nextElement();
                String raw = ze.getName().replace('\\', '/');
                while (raw.startsWith("/")) raw = raw.substring(1);
                if (raw.length() == 0 || raw.startsWith("__MACOSX/")) continue;
                if (!ze.isDirectory()) totalFiles++;
                int slash = raw.indexOf('/');
                if (slash > 0) {
                    String root = raw.substring(0, slash);
                    if (commonRoot == null) commonRoot = root;
                    else if (!commonRoot.equals(root)) sameRoot = false;
                } else if (!ze.isDirectory()) {
                    sameRoot = false;
                }
                // Check for modrinth.index.json MC version hint
                if (raw.endsWith("modrinth.index.json") && !ze.isDirectory()) {
                    try {
                        String txt = readZipEntryString(zf, ze);
                        JSONObject idx = new JSONObject(txt);
                        JSONObject deps = idx.optJSONObject("dependencies");
                        if (deps != null) {
                            String mv = deps.optString("minecraft", "");
                            if ("26.3".equals(mv) || (mv.length() >= 3 && !mv.startsWith("26."))) detectedMc = mv;
                        }
                    } catch (Throwable ignored) {}
                }
            }
            if (totalFiles <= 0) {
                throw new Exception("The selected .zip archive is empty.");
            }
            // Don't strip if the single root IS a Minecraft subfolder like "mods" or "resourcepacks"
            Set<String> mcRoots = new HashSet<String>();
            mcRoots.add("mods"); mcRoots.add("config"); mcRoots.add("resourcepacks");
            mcRoots.add("saves"); mcRoots.add("shaderpacks"); mcRoots.add("screenshots");
            mcRoots.add("overrides");
            String stripPrefix = (sameRoot && commonRoot != null && !mcRoots.contains(commonRoot.toLowerCase()))
                ? (commonRoot + "/") : "";

            String baseName = displayName;
            if (baseName.toLowerCase().endsWith(".zip")) {
                baseName = baseName.substring(0, baseName.length() - 4);
            }
            baseName = baseName.replace('_', ' ').replace('-', ' ').trim();
            if (baseName.length() == 0) baseName = "Imported Profile";
            if (baseName.length() > 32) baseName = baseName.substring(0, 32).trim();

            String id = "zip-" + System.currentTimeMillis();
            LauncherStore.Profile prof = new LauncherStore.Profile(id, baseName, detectedMc, "fabric", "balanced", "chest");
            File profileDir = store.getProfileDir(prof);
            if (!profileDir.exists()) profileDir.mkdirs();
            String canonicalRoot = profileDir.getCanonicalPath() + File.separator;

            int extracted = 0;
            int modsCount = 0;
            int rpCount = 0;
            byte[] buf = new byte[32768];
            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry ze = entries.nextElement();
                String rel = ze.getName().replace('\\', '/');
                while (rel.startsWith("/")) rel = rel.substring(1);
                if (rel.length() == 0 || rel.startsWith("__MACOSX/") || rel.endsWith(".DS_Store")) continue;
                if (stripPrefix.length() > 0 && rel.startsWith(stripPrefix)) {
                    rel = rel.substring(stripPrefix.length());
                }
                if (rel.startsWith("overrides/")) {
                    rel = rel.substring("overrides/".length());
                }
                if (rel.length() == 0) continue;

                File outFile = new File(profileDir, rel);
                String outCanon = outFile.getCanonicalPath();
                if (!outCanon.startsWith(canonicalRoot)) {
                    continue; // Block Zip-Slip path traversal
                }
                if (ze.isDirectory()) {
                    outFile.mkdirs();
                    continue;
                }
                File parent = outFile.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                InputStream zis = zf.getInputStream(ze);
                FileOutputStream out = new FileOutputStream(outFile);
                try {
                    int r;
                    while ((r = zis.read(buf)) != -1) out.write(buf, 0, r);
                    out.flush();
                } finally {
                    try { out.close(); } catch (Throwable ignored) {}
                    try { zis.close(); } catch (Throwable ignored) {}
                }
                extracted++;
                String lowerRel = rel.toLowerCase();
                if (lowerRel.startsWith("mods/") && lowerRel.endsWith(".jar")) modsCount++;
                if (lowerRel.startsWith("resourcepacks/") && lowerRel.endsWith(".zip")) rpCount++;
            }

            store.upsertProfile(prof);
            store.setActiveProfile(prof.id);

            ProfileImportResult res = new ProfileImportResult();
            res.profile = prof;
            res.filesExtracted = extracted;
            res.modsCount = modsCount;
            res.resourcePacksCount = rpCount;
            return res;
        } finally {
            if (zf != null) try { zf.close(); } catch (Throwable ignored) {}
            try { tmpZip.delete(); } catch (Throwable ignored) {}
        }
    }

    private static final int MAX_IMPORTED_CONTROLS = 120;
    private static final int MAX_CONTROLS_JSON_BYTES = 8 * 1024 * 1024; // 8 MB safety cap

    /** Imports touch controls (.json) from Minevex, Minevex Launcher, MojoLauncher, or Minevex (v1 & v2). */
    public static ControlsImportResult importControlsJson(Context ctx, Uri uri) throws Exception {
        String raw = readUriString(ctx, uri);
        LauncherLog.append(ctx, "IMPORT", "controlsJson start bytes=" + (raw != null ? raw.length() : 0));
        if (raw == null) throw new Exception("Selected JSON file is empty.");
        // Strip UTF-8 BOM if present (common in Telegram/Discord/Android file exports)
        if (raw.length() > 0 && raw.charAt(0) == '\uFEFF') raw = raw.substring(1);
        String trimmed = raw.trim();
        if (trimmed.length() < 2 || (!trimmed.startsWith("{") && !trimmed.startsWith("["))) {
            throw new Exception("Selected file is not a valid JSON controls layout.");
        }
        DisplayMetrics dm = new DisplayMetrics();
        try {
            android.view.WindowManager wm = (android.view.WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null && wm.getDefaultDisplay() != null) {
                wm.getDefaultDisplay().getRealMetrics(dm);
            } else {
                dm = ctx.getResources().getDisplayMetrics();
            }
        } catch (Throwable ignored) {
            dm = ctx.getResources().getDisplayMetrics();
        }
        if (dm.widthPixels <= 0 || dm.heightPixels <= 0) dm = ctx.getResources().getDisplayMetrics();
        float density = Math.max(1f, dm.density);
        float screenW = Math.max(dm.widthPixels, dm.heightPixels);
        float screenH = Math.min(dm.widthPixels, dm.heightPixels);

        JSONArray outDefs = new JSONArray();
        String source = "Minevex";
        boolean isExternalDynamicLayout = false;

        if (trimmed.startsWith("[")) {
            JSONArray arr = new JSONArray(trimmed);
            for (int i = 0; i < arr.length() && outDefs.length() < MAX_IMPORTED_CONTROLS; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                outDefs.put(normalizeMinevexDef(o, i, screenW, screenH, density));
            }
        } else {
            JSONObject root = new JSONObject(trimmed);
            if (root.has("mControlDataList") || root.has("mJoystickDataList") || root.has("mDrawerDataList")) {
                source = "Minevex / Mojo / Minevex (v1)";
                isExternalDynamicLayout = true;
                convertExternalV1Controls(root, outDefs, screenW, screenH, density);
            } else if (root.has("layers") && root.optJSONArray("layers") != null) {
                source = "Minevex";
                convertExternalV2Layers(root, outDefs, screenW, screenH, density);
            } else if (root.has("styles") || root.has("viewData") || root.has("buttonList")) {
                source = "Minevex / External Controls (v2)";
                convertExternalButtonList(root, outDefs, screenW, screenH, density);
            } else if (root.has("profiles") && root.optJSONArray("profiles") != null) {
                source = "Minevex Control Profiles";
                JSONArray profs = root.optJSONArray("profiles");
                String activeId = root.optString("activeId", "");
                JSONObject chosen = profs.length() > 0 ? profs.optJSONObject(0) : null;
                for (int i = 0; i < profs.length(); i++) {
                    JSONObject p = profs.optJSONObject(i);
                    if (p != null && activeId.equals(p.optString("id", ""))) { chosen = p; break; }
                }
                JSONArray arr = chosen != null ? chosen.optJSONArray("controls") : null;
                if (arr != null) {
                    for (int i = 0; i < arr.length() && outDefs.length() < MAX_IMPORTED_CONTROLS; i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o != null) outDefs.put(normalizeMinevexDef(o, i, screenW, screenH, density));
                    }
                }
            } else if (root.has("controls") || root.has("buttons")) {
                JSONArray arr = root.has("controls") ? root.optJSONArray("controls") : root.optJSONArray("buttons");
                if (arr != null) {
                    for (int i = 0; i < arr.length() && outDefs.length() < MAX_IMPORTED_CONTROLS; i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o != null) outDefs.put(normalizeMinevexDef(o, i, screenW, screenH, density));
                    }
                }
            } else {
                throw new Exception("Unrecognized controls JSON format. Supported: Minevex, Minevex Launcher, MojoLauncher, and Minevex (v1 & v2).");
            }
        }

        if (outDefs.length() == 0) {
            throw new Exception("No touch buttons were found inside this JSON file.");
        }
        dedupeControlIds(outDefs);
        if (isExternalDynamicLayout) {
            clampImportedControlsToScreen(outDefs, screenW, screenH, density);
        } else {
            fitImportedControlsToScreen(outDefs, screenW, screenH, density);
        }

        SharedPreferences prefs = ctx.getSharedPreferences("minevex_keybinds_v1", Context.MODE_PRIVATE);
        String importName = resolveDisplayName(ctx, uri, "Imported Control.json");
        if (importName != null) {
            importName = importName.replace(".json", "").replace(".JSON", "").trim();
        }
        if (importName == null || importName.length() == 0) importName = "Imported Control";
        ControlEditor.ControlProfileMeta created = ControlEditor.createImportedProfile(ctx, prefs, importName, outDefs);
        if (created == null) {
            throw new Exception("Imported controls could not be saved as a new layout (storage write failed). Existing layouts were not changed.");
        }
        prefs.edit().putBoolean("mvx_pri_passthrough_v1", true).commit();

        ControlsImportResult res = new ControlsImportResult();
        res.sourceFormat = source;
        res.controlCount = outDefs.length();
        res.profileName = created != null ? created.name : importName;
        return res;
    }

    /**
     * Imported layouts from other launchers can repeat ids. The editor treats equal ids as the
     * same control, so repeated buttons would move or resize together. Keep every button but
     * give duplicates a unique suffix.
     */
    private static void dedupeControlIds(JSONArray defs) {
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < defs.length(); i++) {
            JSONObject d = defs.optJSONObject(i);
            if (d == null) continue;
            String id = d.optString("id", "");
            if (id.length() > 0 && seen.add(id)) continue;
            String base = id.length() > 0 ? id : ("imp_" + i);
            String next;
            int n = 2;
            do { next = base + "_" + n++; } while (!seen.add(next));
            try { d.put("id", next); } catch (Throwable ignored) {}
        }
    }

    private static String sanitizeControlName(String raw, String fallback) {
        if (raw == null) return fallback;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length() && sb.length() < 24; i++) {
            char c = raw.charAt(i);
            if (c >= 32 && c != 127) sb.append(c);
        }
        String out = sb.toString().trim();
        return out.length() > 0 ? out : fallback;
    }

    /** Safely converts external button dimension (dp, scaledAt dp, or raw px) to bounded Minevex dp (22..140dp). */
    private static int safeButtonDp(double rawVal, float scaleFactor, float density, float screenSpanPx, int minDp, int maxDp, int fallbackDp) {
        if (Double.isNaN(rawVal) || Double.isInfinite(rawVal) || rawVal <= 0.0) return fallbackDp;
        double v = rawVal;
        // Raw pixel values (> 220) are converted to dp first BEFORE clamping!
        if (v > 220.0) {
            v = v / Math.max(1f, density);
        } else if (v <= 1.0) {
            // Normalized ratio (0..1) of screen span
            v = (v * screenSpanPx) / Math.max(1f, density);
        } else if (scaleFactor > 0.2f && scaleFactor < 4.0f) {
            v = v * scaleFactor;
        }
        return Math.max(minDp, Math.min(maxDp, (int) Math.round(v)));
    }

    private static JSONObject normalizeMinevexDef(JSONObject o, int idx, float screenW, float screenH, float density) throws Exception {
        JSONObject d = new JSONObject(o.toString());
        if (!d.has("id") || d.optString("id", "").length() == 0) d.put("id", "imp_" + idx + "_" + System.currentTimeMillis());
        d.put("name", sanitizeControlName(d.optString("name", "KEY"), "KEY"));
        String type = d.optString("type", "button");
        if (!"button".equals(type) && !ControlEditor.TYPE_JOYSTICK.equals(type) && !"drawer".equals(type)) {
            type = "button";
        }
        d.put("type", type);
        int maxDim = ControlEditor.TYPE_JOYSTICK.equals(type) ? 180 : 140;
        int minDim = ControlEditor.TYPE_JOYSTICK.equals(type) ? 72 : 20;
        int wDp = Math.max(minDim, Math.min(maxDim, d.optInt("wDp", 48)));
        int hDp = Math.max(minDim, Math.min(maxDim, d.optInt("hDp", 48)));
        d.put("wDp", wDp);
        d.put("hDp", hDp);
        d.put("opacity", Math.max(0.0, Math.min(1.0, d.optDouble("opacity", 1.0))));
        d.put("strokeWidthDp", Math.max(0.0, Math.min(10.0, d.optDouble("strokeWidthDp", 1.5))));
        d.put("cornerRadiusDp", Math.max(0.0, Math.min(40.0, d.optDouble("cornerRadiusDp", 10.0))));
        // Keep translated positions strictly within visible landscape bounds
        if (d.has("tx")) {
            double maxTx = Math.max(0.0, (screenW / density) - wDp);
            d.put("tx", Math.max(0.0, Math.min(maxTx, d.optDouble("tx", 0.0))));
        }
        if (d.has("ty")) {
            double maxTy = Math.max(0.0, (screenH / density) - hDp);
            d.put("ty", Math.max(0.0, Math.min(maxTy, d.optDouble("ty", 0.0))));
        }
        return d;
    }

    /** Converts Minevex Launcher, MojoLauncher, and Minevex v1 JSON (mControlDataList + mDrawerDataList + mJoystickDataList). */
    private static void convertExternalV1Controls(JSONObject root, JSONArray out, float screenW, float screenH, float density) throws Exception {
        double scaledAt = root.optDouble("scaledAt", 100.0);
        // In Minevex Launcher / Minevex, button widths/heights in JSON are ALREADY saved at `scaledAt`%.
        // Dividing by scaledAt shrank layouts saved at scaledAt=133% down to 75% on 360dp phones!
        // Match upstream Minevex/Minevex 1:1: scale only gently by phone height ratio relative to 360dp baseline,
        // and pass preferred_scale = sourceScaledAt * heightRatio so `(px(N) / scaledAt * ${preferred_scale})` stays exact.
        float sourceScaledAt = (scaledAt >= 25.0 && scaledAt <= 300.0) ? (float) scaledAt : 100.0f;
        float heightRatio = Math.max(0.85f, Math.min(1.18f, (screenH / Math.max(1f, density)) / 360.0f));
        float scaleFactor = heightRatio;
        float preferredScalePct = sourceScaledAt * heightRatio;

        JSONArray list = root.optJSONArray("mControlDataList");
        if (list != null) {
            for (int i = 0; i < list.length() && out.length() < MAX_IMPORTED_CONTROLS; i++) {
                JSONObject b = list.optJSONObject(i);
                if (b == null) continue;
                // Preserve opacity == 0.0 buttons: pro Crystal PvP / Minevex layouts intentionally play with invisible muscle-memory buttons.
                out.put(convertExternalButtonObj(b, "ext_btn_" + i, screenW, screenH, density, scaleFactor, preferredScalePct, -1f, -1f));
            }
        }

        // Full support for Minevex / Mojo / Minevex v1 drawers (mDrawerDataList) so drawer buttons are never lost!
        JSONArray drawers = root.optJSONArray("mDrawerDataList");
        if (drawers != null) {
            for (int i = 0; i < drawers.length() && out.length() < MAX_IMPORTED_CONTROLS; i++) {
                JSONObject dr = drawers.optJSONObject(i);
                if (dr == null) continue;
                JSONObject props = dr.optJSONObject("properties");
                float basePxX = 20f * density;
                float basePxY = 20f * density;
                int baseWDp = 48;
                int baseHDp = 48;
                if (props != null) {
                    baseWDp = safeButtonDp(props.optDouble("width", 48.0), scaleFactor, density, screenW, 20, 180, 48);
                    baseHDp = safeButtonDp(props.optDouble("height", 48.0), scaleFactor, density, screenH, 20, 180, 48);
                    basePxX = evalDynamicPos(props.optString("dynamicX", ""), (float) props.optDouble("x", basePxX),
                            screenW, screenH, baseWDp * density, baseHDp * density, density, preferredScalePct);
                    basePxY = evalDynamicPos(props.optString("dynamicY", ""), (float) props.optDouble("y", basePxY),
                            screenW, screenH, baseWDp * density, baseHDp * density, density, preferredScalePct);
                }
                String orient = dr.optString("orientation", "RIGHT").toUpperCase();
                JSONArray subBtns = dr.optJSONArray("buttonProperties");
                if (subBtns != null) {
                    for (int k = 0; k < subBtns.length() && out.length() < MAX_IMPORTED_CONTROLS; k++) {
                        JSONObject sb = subBtns.optJSONObject(k);
                        if (sb == null) continue;
                        float stepX = (baseWDp + 4) * density * k;
                        float stepY = (baseHDp + 4) * density * k;
                        float fx = basePxX;
                        float fy = basePxY;
                        if ("LEFT".equals(orient)) fx = basePxX - stepX;
                        else if ("UP".equals(orient)) fy = basePxY - stepY;
                        else if ("DOWN".equals(orient)) fy = basePxY + stepY;
                        else fx = basePxX + stepX;
                        out.put(convertExternalButtonObj(sb, "ext_drw_" + i + "_" + k, screenW, screenH, density, scaleFactor, preferredScalePct, fx, fy));
                    }
                }
            }
        }

        JSONArray joys = root.optJSONArray("mJoystickDataList");
        if (joys != null) {
            for (int i = 0; i < joys.length() && out.length() < MAX_IMPORTED_CONTROLS; i++) {
                JSONObject j = joys.optJSONObject(i);
                if (j == null) continue;
                JSONObject d = makeBaseDef("ext_joy_" + i, "JOYSTICK", ControlEditor.TYPE_JOYSTICK);
                int szDp = safeButtonDp(j.optDouble("width", 132.0), scaleFactor, density, screenH, 72, 180, 132);
                d.put("wDp", szDp);
                d.put("hDp", szDp);
                float pxX = evalDynamicPos(j.optString("dynamicX", ""), (float) j.optDouble("x", 24f * density),
                        screenW, screenH, szDp * density, szDp * density, density, preferredScalePct);
                float pxY = evalDynamicPos(j.optString("dynamicY", ""), (float) j.optDouble("y", screenH - (szDp + 24f) * density),
                        screenW, screenH, szDp * density, szDp * density, density, preferredScalePct);
                pxX = Math.max(0f, Math.min(Math.max(0f, screenW - szDp * density), pxX));
                pxY = Math.max(0f, Math.min(Math.max(0f, screenH - szDp * density), pxY));
                d.put("gravity", Gravity.TOP | Gravity.START);
                d.put("marginHDp", 0);
                d.put("marginVDp", 0);
                d.put("tx", pxX / density);
                d.put("ty", pxY / density);
                d.put("opacity", Math.max(0.2f, Math.min(1f, (float) j.optDouble("opacity", 0.9))));
                out.put(d);
            }
        }
    }

    private static JSONObject convertExternalButtonObj(JSONObject b, String id, float screenW, float screenH,
                                                    float density, float scaleFactor, float preferredScalePct,
                                                    float fallbackPxX, float fallbackPxY) throws Exception {
        JSONObject d = makeBaseDef(id, sanitizeControlName(b.optString("name", "BTN"), "BTN"), "button");
        JSONArray kc = b.optJSONArray("keycodes");
        int[] mapped = new int[] { -1, -1, -1, -1 };
        int slot = 0;
        if (kc != null) {
            for (int k = 0; k < kc.length() && slot < 4; k++) {
                int code = mapMinevexKeycode(kc.optInt(k, 0));
                if (code >= 0) mapped[slot++] = code;
            }
        }
        d.put("key1", mapped[0]);
        d.put("key2", mapped[1]);
        d.put("key3", mapped[2]);
        d.put("key4", mapped[3]);

        int wDp = safeButtonDp(b.optDouble("width", 50.0), scaleFactor, density, screenW, 18, 180, 50);
        int hDp = safeButtonDp(b.optDouble("height", 50.0), scaleFactor, density, screenH, 18, 180, 50);
        d.put("wDp", wDp);
        d.put("hDp", hDp);

        float rawX = (float) b.optDouble("x", fallbackPxX >= 0f ? fallbackPxX : 0.0);
        float rawY = (float) b.optDouble("y", fallbackPxY >= 0f ? fallbackPxY : 0.0);
        if (rawX > 0f && rawX <= 1f && b.optString("dynamicX", "").length() == 0) rawX *= screenW;
        if (rawY > 0f && rawY <= 1f && b.optString("dynamicY", "").length() == 0) rawY *= screenH;

        float pxX = evalDynamicPos(b.optString("dynamicX", ""), rawX, screenW, screenH, wDp * density, hDp * density, density, preferredScalePct);
        float pxY = evalDynamicPos(b.optString("dynamicY", ""), rawY, screenW, screenH, wDp * density, hDp * density, density, preferredScalePct);
        // Leave unclamped here so fitImportedControlsToScreen() can see the true bounding box and proportionally
        // rescale layouts authored on larger/different-aspect-ratio screens instead of piling buttons on the edge.
        d.put("gravity", Gravity.TOP | Gravity.START);
        d.put("marginHDp", 0);
        d.put("marginVDp", 0);
        d.put("tx", pxX / density);
        d.put("ty", pxY / density);

        d.put("toggleable", b.optBoolean("isToggle", false));
        d.put("passthrough", b.optBoolean("passThruEnabled", false) || b.optBoolean("passThru", false));
        d.put("swipeable", b.optBoolean("isSwipeable", false));
        d.put("inGame", b.optBoolean("displayInGame", true));
        d.put("inMenu", b.optBoolean("displayInMenu", true));
        if (b.has("bgColor")) d.put("bgColor", b.optInt("bgColor", 0x8C151C2E));
        if (b.has("strokeColor")) d.put("strokeColor", b.optInt("strokeColor", 0x88334155));
        d.put("strokeWidthDp", Math.max(0f, Math.min(10f, (float) b.optDouble("strokeWidth", 1.5))));
        d.put("cornerRadiusDp", Math.max(0f, Math.min(40f, (float) b.optDouble("cornerRadius", 10.0))));
        d.put("opacity", Math.max(0f, Math.min(1f, (float) b.optDouble("opacity", 1.0))));
        return d;
    }

    /** Converts Minevex layer-based JSON layouts (layers[].normalButtons, styles[], clickEvents[]). */
    private static void convertExternalV2Layers(JSONObject root, JSONArray out, float screenW, float screenH, float density) throws Exception {
        // Index optional styles by id for visual fidelity
        java.util.HashMap<String, JSONObject> styleMap = new java.util.HashMap<String, JSONObject>();
        JSONArray styles = root.optJSONArray("styles");
        if (styles != null) {
            for (int i = 0; i < styles.length(); i++) {
                JSONObject st = styles.optJSONObject(i);
                if (st != null) {
                    // Real Minevex styles are keyed by uuid; older exports use id.
                    String sid = st.optString("uuid", st.optString("id", ""));
                    if (sid.length() > 0) styleMap.put(sid, st);
                    String alt = st.optString("id", "");
                    if (alt.length() > 0 && !alt.equals(sid)) styleMap.put(alt, st);
                }
            }
        }

        JSONArray layers = root.optJSONArray("layers");
        if (layers == null) return;
        int btnIdx = 0;
        for (int li = 0; li < layers.length() && out.length() < MAX_IMPORTED_CONTROLS; li++) {
            JSONObject layer = layers.optJSONObject(li);
            if (layer == null) continue;
            String layerVis = layer.optString("visibilityType", "ALWAYS").toUpperCase();
            boolean layerInGame = !"IN_MENU".equals(layerVis);
            boolean layerInMenu = !"IN_GAME".equals(layerVis);

            JSONArray btns = layer.optJSONArray("normalButtons");
            if (btns == null) btns = layer.optJSONArray("buttons");
            if (btns == null) btns = layer.optJSONArray("controls");
            if (btns != null) {
                for (int bi = 0; bi < btns.length() && out.length() < MAX_IMPORTED_CONTROLS; bi++) {
                    JSONObject b = btns.optJSONObject(bi);
                    if (b == null) continue;
                    String label = extractLocalizedText(b.opt("text"), b.optString("name", "BTN"));
                    JSONObject d = makeBaseDef("zl2_btn_" + (btnIdx++), sanitizeControlName(label, "BTN"), "button");

                    // Position: Minevex 2 stores position.{x,y} in 0..10000 (basis points), 0..100 (%), or 0..1
                    JSONObject pos = b.optJSONObject("position");
                    double rawX = pos != null ? pos.optDouble("x", 5000.0) : b.optDouble("x", 0.5);
                    double rawY = pos != null ? pos.optDouble("y", 5000.0) : b.optDouble("y", 0.5);
                    float xRatio = normalizeRatio(rawX);
                    float yRatio = normalizeRatio(rawY);

                    // Size: Minevex 2 stores size.{widthPercentage, heightPercentage} (0..10000 or 0..100) or widthDp/heightDp
                    int wDp = 48;
                    int hDp = 48;
                    JSONObject sz = b.optJSONObject("buttonSize");
                    if (sz == null) sz = b.optJSONObject("size");
                    if (sz != null) {
                        if (sz.has("widthDp") || sz.has("heightDp")) {
                            wDp = safeButtonDp(sz.optDouble("widthDp", 48.0), 1f, density, screenW, 22, 140, 48);
                            hDp = safeButtonDp(sz.optDouble("heightDp", 48.0), 1f, density, screenH, 22, 140, 48);
                        } else {
                            float wRef = "SCREEN_HEIGHT".equalsIgnoreCase(sz.optString("widthReference", "SCREEN_WIDTH")) ? screenH : screenW;
                            float hRef = "SCREEN_WIDTH".equalsIgnoreCase(sz.optString("heightReference", "SCREEN_HEIGHT")) ? screenW : screenH;
                            float wp = normalizeRatio(sz.optDouble("widthPercentage", 800.0));
                            float hp = normalizeRatio(sz.optDouble("heightPercentage", 1400.0));
                            wDp = Math.max(22, Math.min(140, Math.round((wp * wRef) / density)));
                            hDp = Math.max(22, Math.min(140, Math.round((hp * hRef) / density)));
                        }
                    } else if (b.has("width") || b.has("height")) {
                        wDp = safeButtonDp(b.optDouble("width", 48.0), 1f, density, screenW, 22, 140, 48);
                        hDp = safeButtonDp(b.optDouble("height", 48.0), 1f, density, screenH, 22, 140, 48);
                    }
                    d.put("wDp", wDp);
                    d.put("hDp", hDp);

                    float pxX = Math.max(0f, Math.min(Math.max(0f, screenW - wDp * density), xRatio * screenW - wDp * density * 0.5f));
                    float pxY = Math.max(0f, Math.min(Math.max(0f, screenH - hDp * density), yRatio * screenH - hDp * density * 0.5f));
                    d.put("gravity", Gravity.TOP | Gravity.START);
                    d.put("marginHDp", 0);
                    d.put("marginVDp", 0);
                    d.put("tx", pxX / density);
                    d.put("ty", pxY / density);

                    // Extract keycodes from clickEvents / events / keycodes
                    int[] mapped = new int[] { -1, -1, -1, -1 };
                    int slot = 0;
                    JSONArray clickEvents = b.optJSONArray("clickEvents");
                    if (clickEvents == null) clickEvents = b.optJSONArray("events");
                    if (clickEvents != null) {
                        for (int ei = 0; ei < clickEvents.length() && slot < 4; ei++) {
                            JSONObject ev = clickEvents.optJSONObject(ei);
                            int code;
                            if (ev != null) {
                                code = mapMinevexEventToKeycode(ev);
                            } else {
                                String s = clickEvents.optString(ei, "");
                                code = s.length() > 0 ? mapMinecraftKeyString(s) : -1;
                            }
                            if (code >= 0) mapped[slot++] = code;
                        }
                    }
                    JSONArray kc = b.optJSONArray("keycodes");
                    if (slot == 0 && kc != null) {
                        for (int k = 0; k < kc.length() && slot < 4; k++) {
                            int code = mapMinevexKeycode(kc.optInt(k, 0));
                            if (code >= 0) mapped[slot++] = code;
                        }
                    }
                    d.put("key1", mapped[0]);
                    d.put("key2", mapped[1]);
                    d.put("key3", mapped[2]);
                    d.put("key4", mapped[3]);

                    d.put("toggleable", b.optBoolean("isToggleable", b.optBoolean("isToggle", false)));
                    d.put("passthrough", b.optBoolean("isPassThrough", b.optBoolean("passThruEnabled", false)));
                    d.put("swipeable", b.optBoolean("isSwipable", b.optBoolean("isSwipeable", false)));
                    String vis = b.optString("visibilityType", layerVis).toUpperCase();
                    d.put("inGame", layerInGame && !"IN_MENU".equals(vis));
                    d.put("inMenu", layerInMenu && !"IN_GAME".equals(vis));

                    // Apply Minevex 2 style if present (real Minevex: buttonStyle uuid / nested object)
                    String styleRef = b.optString("buttonStyle", "");
                    if (styleRef.length() == 0) styleRef = b.optString("styleId", "");
                    JSONObject st = styleMap.get(styleRef);
                    if (st == null) st = b.optJSONObject("buttonStyle");
                    if (st != null) {
                        JSONObject light = st.optJSONObject("lightStyle");
                        JSONObject dark = st.optJSONObject("darkStyle");
                        JSONObject activeSt = dark != null ? dark : (light != null ? light : st);
                        JSONObject nested = activeSt.optJSONObject("buttonStyle");
                        if (nested != null) activeSt = nested;
                        if (activeSt.has("backgroundColor")) d.put("bgColor", activeSt.optInt("backgroundColor", 0x8C151C2E));
                        else if (activeSt.has("fillColor")) d.put("bgColor", activeSt.optInt("fillColor", 0x8C151C2E));
                        if (activeSt.has("borderColor")) d.put("strokeColor", activeSt.optInt("borderColor", 0x88334155));
                        else if (activeSt.has("strokeColor")) d.put("strokeColor", activeSt.optInt("strokeColor", 0x88334155));
                        if (activeSt.has("borderWidth")) d.put("strokeWidthDp", Math.max(0f, Math.min(10f, (float) activeSt.optDouble("borderWidth", 1.5))));
                        if (activeSt.has("borderRadius")) d.put("cornerRadiusDp", Math.max(0f, Math.min(40f, (float) activeSt.optDouble("borderRadius", 10.0))));
                    }
                    if (b.has("opacity")) {
                        double op = b.optDouble("opacity", 1.0);
                        if (op > 1.0) op = op / 100.0;
                        d.put("opacity", Math.max(0.0, Math.min(1.0, op)));
                    }
                    out.put(d);
                }
            }

            // Also import Minevex 2 joysticks if present in the layer (real Minevex key: joystickButtons)
            JSONArray joys = layer.optJSONArray("joystickButtons");
            if (joys == null) joys = layer.optJSONArray("joysticks");
            if (joys != null) {
                for (int ji = 0; ji < joys.length() && out.length() < MAX_IMPORTED_CONTROLS; ji++) {
                    JSONObject j = joys.optJSONObject(ji);
                    if (j == null) continue;
                    JSONObject d = makeBaseDef("zl2_joy_" + li + "_" + ji, "JOYSTICK", ControlEditor.TYPE_JOYSTICK);
                    JSONObject pos = j.optJSONObject("position");
                    float xRatio = normalizeRatio(pos != null ? pos.optDouble("x", 1500.0) : j.optDouble("x", 0.15));
                    float yRatio = normalizeRatio(pos != null ? pos.optDouble("y", 7500.0) : j.optDouble("y", 0.75));
                    int szDp = 132;
                    d.put("wDp", szDp);
                    d.put("hDp", szDp);
                    float pxX = Math.max(0f, Math.min(Math.max(0f, screenW - szDp * density), xRatio * screenW - szDp * density * 0.5f));
                    float pxY = Math.max(0f, Math.min(Math.max(0f, screenH - szDp * density), yRatio * screenH - szDp * density * 0.5f));
                    d.put("gravity", Gravity.TOP | Gravity.START);
                    d.put("marginHDp", 0);
                    d.put("marginVDp", 0);
                    d.put("tx", pxX / density);
                    d.put("ty", pxY / density);
                    d.put("opacity", 0.9);
                    out.put(d);
                }
            }
        }
    }

    /**
     * Device-independent final pass: layouts made on a tablet (or a very different aspect ratio)
     * are uniformly shrunk to fit the current screen. Relative positions and spacing are kept,
    /**
     * Softly clamps individual Minevex/Minevex dynamic controls inside the screen bounds without
     * uniformly shrinking or pulling right-edge/bottom-edge anchored buttons inward.
     */
    private static void clampImportedControlsToScreen(JSONArray defs, float screenW, float screenH, float density) {
        if (defs == null || defs.length() == 0 || density <= 0f) return;
        float maxScreenW = Math.max(1f, screenW / density);
        float maxScreenH = Math.max(1f, screenH / density);
        for (int i = 0; i < defs.length(); i++) {
            JSONObject d = defs.optJSONObject(i);
            if (d == null) continue;
            try {
                int w = Math.max(18, Math.min((int) Math.floor(maxScreenW), d.optInt("wDp", 48)));
                int h = Math.max(18, Math.min((int) Math.floor(maxScreenH), d.optInt("hDp", 48)));
                float x = (float) d.optDouble("tx", 0);
                float y = (float) d.optDouble("ty", 0);
                float nx = Math.max(0f, Math.min(Math.max(0f, maxScreenW - w), x));
                float ny = Math.max(0f, Math.min(Math.max(0f, maxScreenH - h), y));
                d.put("wDp", w);
                d.put("hDp", h);
                d.put("tx", nx);
                d.put("ty", ny);
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Scales imported absolute-coordinate layouts down proportionally when needed
     * so an iPad layout no longer overlaps or runs off a phone. It never enlarges.
     */
    private static void fitImportedControlsToScreen(JSONArray defs, float screenW, float screenH, float density) {
        if (defs == null || defs.length() == 0 || density <= 0f) return;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < defs.length(); i++) {
            JSONObject d = defs.optJSONObject(i);
            if (d == null) continue;
            float x = (float) d.optDouble("tx", 0);
            float y = (float) d.optDouble("ty", 0);
            float w = Math.max(1f, (float) d.optDouble("wDp", 48));
            float h = Math.max(1f, (float) d.optDouble("hDp", 48));
            minX = Math.min(minX, x); minY = Math.min(minY, y);
            maxX = Math.max(maxX, x + w); maxY = Math.max(maxY, y + h);
        }
        if (minX == Float.MAX_VALUE || maxX <= minX || maxY <= minY) return;
        float availW = Math.max(1f, (screenW / density) - 4f);
        float availH = Math.max(1f, (screenH / density) - 4f);
        float contentW = maxX - minX;
        float contentH = maxY - minY;
        float scale = Math.min(1f, Math.min(availW / contentW, availH / contentH));
        boolean outOfBounds = minX < 0f || minY < 0f || maxX > availW + 4f || maxY > availH + 4f;
        if (scale >= 0.999f && !outOfBounds) return;
        float margin = 2f;
        float offsetX = (scale < 0.999f || minX < 0f || maxX > availW + 4f) ? (margin - minX * scale) : 0f;
        float offsetY = (scale < 0.999f || minY < 0f || maxY > availH + 4f) ? (margin - minY * scale) : 0f;
        for (int i = 0; i < defs.length(); i++) {
            JSONObject d = defs.optJSONObject(i);
            if (d == null) continue;
            try {
                float x = (float) d.optDouble("tx", 0);
                float y = (float) d.optDouble("ty", 0);
                int w = Math.max(18, Math.min(180, Math.round((float) d.optDouble("wDp", 48) * scale)));
                int h = Math.max(18, Math.min(180, Math.round((float) d.optDouble("hDp", 48) * scale)));
                float nx = Math.max(0f, Math.min(Math.max(0f, (screenW / density) - w), x * scale + offsetX));
                float ny = Math.max(0f, Math.min(Math.max(0f, (screenH / density) - h), y * scale + offsetY));
                d.put("tx", nx);
                d.put("ty", ny);
                d.put("wDp", w);
                d.put("hDp", h);
            } catch (Throwable ignored) {}
        }
    }

    private static float normalizeRatio(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return 0.5f;
        if (v < 0.0) return 0f;
        if (v <= 1.0) return (float) v;
        if (v <= 100.0) return (float) (v / 100.0);
        if (v <= 1000.0) return (float) (v / 1000.0);
        return Math.min(1f, (float) (v / 10000.0));
    }

    private static String extractLocalizedText(Object textObj, String fallback) {
        if (textObj == null) return fallback;
        if (textObj instanceof String) return (String) textObj;
        if (textObj instanceof JSONObject) {
            JSONObject o = (JSONObject) textObj;
            String s = o.optString("default", "");
            if (s.length() == 0) s = o.optString("en_us", "");
            if (s.length() == 0) s = o.optString("en", "");
            if (s.length() == 0 && o.keys().hasNext()) {
                s = o.optString(o.keys().next(), "");
            }
            return s.length() > 0 ? s : fallback;
        }
        return fallback;
    }

    private static int mapMinevexEventToKeycode(JSONObject ev) {
        String type = ev.optString("type", "").toLowerCase();
        String key = ev.optString("key", ev.optString("keyCode", "")).trim();
        if (type.contains("keyboard") && key.length() == 0) return ControlEditor.SPECIAL_KEY_KEYBOARD;
        if (key.length() > 0) {
            int mapped = mapMinecraftKeyString(key);
            if (mapped >= 0) return mapped;
            try {
                return mapMinevexKeycode(Integer.parseInt(key));
            } catch (NumberFormatException ignored) {}
        }
        if (ev.has("keycode")) return mapMinevexKeycode(ev.optInt("keycode", 0));
        return -1;
    }

    /** Maps Minecraft / Minevex key strings (e.g. "key.keyboard.w", "key.mouse.left") to GLFW keycodes. */
    static int mapMinecraftKeyString(String raw) {
        if (raw == null) return -1;
        String k = raw.trim().toLowerCase();
        if (k.startsWith("key.minevex.")) {
            String mv = k.substring("key.minevex.".length());
            if ("keyboard".equals(mv) || "kbd".equals(mv)) return ControlEditor.SPECIAL_KEY_KEYBOARD;
            if ("gui".equals(mv) || "toggle_gui".equals(mv) || "hide_hud".equals(mv)) return ControlEditor.SPECIAL_KEY_TOGGLE_GUI;
            return -1;
        }
        if (k.startsWith("glfw_mouse_button_")) {
            String m = k.substring("glfw_mouse_button_".length());
            if ("left".equals(m) || "1".equals(m)) return 0;
            if ("right".equals(m) || "2".equals(m)) return 1;
            if ("middle".equals(m) || "3".equals(m)) return 2;
            if ("4".equals(m)) return 3;
            if ("5".equals(m)) return 4;
            return -1;
        }
        if (k.startsWith("glfw_key_")) {
            // GLFW_KEY_W / GLFW_KEY_LEFT_SHIFT / GLFW_KEY_KP_0 -> w / left.shift / keypad.0
            String rest = k.substring("glfw_key_".length());
            k = rest.startsWith("kp_") ? ("keypad." + rest.substring(3)) : rest.replace('_', '.');
        }
        if (k.startsWith("key.mouse.")) {
            String m = k.substring("key.mouse.".length());
            if ("left".equals(m) || "0".equals(m)) return 0;
            if ("right".equals(m) || "1".equals(m)) return 1;
            if ("middle".equals(m) || "2".equals(m)) return 2;
            if ("4".equals(m) || "3".equals(m) && k.endsWith(".4")) return 3;
            if ("5".equals(m)) return 4;
            return -1;
        }
        if (k.startsWith("key.keyboard.")) k = k.substring("key.keyboard.".length());
        if (k.length() == 1) {
            char c = k.charAt(0);
            if (c >= 'a' && c <= 'z') return 65 + (c - 'a'); // GLFW_KEY_A..Z
            if (c >= '0' && c <= '9') return 48 + (c - '0'); // GLFW_KEY_0..9
        }
        if ("space".equals(k)) return 32;
        if ("escape".equals(k) || "esc".equals(k)) return 256;
        if ("enter".equals(k) || "return".equals(k)) return 257;
        if ("tab".equals(k)) return 258;
        if ("backspace".equals(k)) return 259;
        if ("insert".equals(k)) return 260;
        if ("delete".equals(k)) return 261;
        if ("right".equals(k)) return 262;
        if ("left".equals(k)) return 263;
        if ("down".equals(k)) return 264;
        if ("up".equals(k)) return 265;
        if ("page.up".equals(k) || "pageup".equals(k)) return 266;
        if ("page.down".equals(k) || "pagedown".equals(k)) return 267;
        if ("home".equals(k)) return 268;
        if ("end".equals(k)) return 269;
        if ("caps.lock".equals(k) || "capslock".equals(k)) return 280;
        if ("print.screen".equals(k) || "printscreen".equals(k)) return 283;
        if ("pause".equals(k)) return 284;
        if ("left.shift".equals(k) || "lshift".equals(k) || "shift".equals(k)) return 340;
        if ("left.control".equals(k) || "lctrl".equals(k) || "ctrl".equals(k)) return 341;
        if ("left.alt".equals(k) || "lalt".equals(k) || "alt".equals(k)) return 342;
        if ("right.shift".equals(k) || "rshift".equals(k)) return 344;
        if ("right.control".equals(k) || "rctrl".equals(k)) return 345;
        if ("right.alt".equals(k) || "ralt".equals(k)) return 346;
        if ("grave.accent".equals(k) || "grave".equals(k)) return 96;
        if ("minus".equals(k)) return 45;
        if ("equal".equals(k)) return 61;
        if ("left.bracket".equals(k)) return 91;
        if ("right.bracket".equals(k)) return 93;
        if ("slash".equals(k)) return 47;
        if ("backslash".equals(k)) return 92;
        if ("comma".equals(k)) return 44;
        if ("period".equals(k)) return 46;
        if ("semicolon".equals(k)) return 59;
        if ("apostrophe".equals(k)) return 39;
        if (k.startsWith("keypad.")) {
            String kp = k.substring("keypad.".length());
            if (kp.length() == 1 && kp.charAt(0) >= '0' && kp.charAt(0) <= '9') return 320 + (kp.charAt(0) - '0');
            if ("decimal".equals(kp)) return 330;
            if ("divide".equals(kp)) return 331;
            if ("multiply".equals(kp)) return 332;
            if ("subtract".equals(kp)) return 333;
            if ("add".equals(kp)) return 334;
            if ("enter".equals(kp)) return 335;
        }
        if ("gui".equals(k) || "toggle_gui".equals(k)) return ControlEditor.SPECIAL_KEY_TOGGLE_GUI;
        if ("keyboard".equals(k)) return ControlEditor.SPECIAL_KEY_KEYBOARD;
        if (k.startsWith("f") && k.length() <= 3) {
            try {
                int fn = Integer.parseInt(k.substring(1));
                if (fn >= 1 && fn <= 12) return 289 + fn; // GLFW_KEY_F1=290..F12=301
            } catch (NumberFormatException ignored) {}
        }
        return -1;
    }

    private static void convertExternalButtonList(JSONObject root, JSONArray out, float screenW, float screenH, float density) throws Exception {
        JSONArray buttons = root.optJSONArray("buttonList");
        if (buttons == null && root.has("viewData")) {
            JSONObject vd = root.optJSONObject("viewData");
            if (vd != null) buttons = vd.optJSONArray("buttonList");
        }
        if (buttons == null) return;
        for (int i = 0; i < buttons.length() && out.length() < MAX_IMPORTED_CONTROLS; i++) {
            JSONObject b = buttons.optJSONObject(i);
            if (b == null) continue;
            String label = extractLocalizedText(b.opt("text"), b.optString("name", "BTN"));
            JSONObject d = makeBaseDef("ext2_btn_" + i, sanitizeControlName(label, "BTN"), "button");
            float xPct = normalizeRatio(b.optDouble("x", 0.5));
            float yPct = normalizeRatio(b.optDouble("y", 0.5));
            int wDp = safeButtonDp(b.optDouble("sizeX", b.optDouble("width", 50.0)), 1f, density, screenW, 22, 140, 50);
            int hDp = safeButtonDp(b.optDouble("sizeY", b.optDouble("height", 50.0)), 1f, density, screenH, 22, 140, 50);
            d.put("wDp", wDp);
            d.put("hDp", hDp);
            d.put("gravity", Gravity.TOP | Gravity.START);
            d.put("marginHDp", 0);
            d.put("marginVDp", 0);
            float pxX = Math.max(0f, Math.min(Math.max(0f, screenW - wDp * density), xPct * screenW - wDp * density * 0.5f));
            float pxY = Math.max(0f, Math.min(Math.max(0f, screenH - hDp * density), yPct * screenH - hDp * density * 0.5f));
            d.put("tx", pxX / density);
            d.put("ty", pxY / density);
            JSONArray keys = b.optJSONArray("keycodes");
            if (keys == null && b.has("event")) {
                JSONObject ev = b.optJSONObject("event");
                if (ev != null) keys = ev.optJSONArray("outputKeycodes");
            }
            if (keys != null) {
                int slot = 0;
                for (int k = 0; k < keys.length() && slot < 4; k++) {
                    Object item = keys.opt(k);
                    int mapped = (item instanceof String) ? mapMinecraftKeyString((String) item) : mapMinevexKeycode(keys.optInt(k, 0));
                    if (mapped >= 0) d.put("key" + (++slot), mapped);
                }
            }
            d.put("inGame", b.optBoolean("displayInGame", true));
            d.put("inMenu", b.optBoolean("displayInMenu", true));
            out.put(d);
        }
    }

    private static JSONObject makeBaseDef(String id, String name, String type) throws Exception {
        JSONObject d = new JSONObject();
        d.put("id", id);
        d.put("name", name != null && name.trim().length() > 0 ? name.trim() : "BTN");
        d.put("type", type);
        d.put("key1", -1); d.put("key2", -1); d.put("key3", -1); d.put("key4", -1);
        d.put("toggleable", false); d.put("passthrough", false); d.put("swipeable", false);
        d.put("bgColor", 0x8C151C2E); d.put("strokeColor", 0x88334155);
        d.put("strokeWidthDp", 1.5); d.put("cornerRadiusDp", 10.0);
        d.put("opacity", 1.0); d.put("inGame", true); d.put("inMenu", true);
        d.put("gravity", Gravity.TOP | Gravity.START);
        d.put("marginHDp", 0); d.put("marginVDp", 0);
        d.put("tx", 0); d.put("ty", 0);
        d.put("wDp", 48); d.put("hDp", 48);
        return d;
    }

    /** Maps Minevex Launcher / MojoLauncher / Minevex v1 ControlData special & GLFW keycodes cleanly. */
    private static int mapMinevexKeycode(int code) {
        if (code == 0) return -1; // Minevex GLFW_KEY_UNKNOWN (unbound slot — NEVER map to Left Mouse!)
        if (code == -1) return ControlEditor.SPECIAL_KEY_KEYBOARD; // SPECIALBTN_KEYBOARD
        if (code == -3) return 0; // SPECIALBTN_MOUSEPRI (Left Mouse)
        if (code == -4) return 1; // SPECIALBTN_MOUSESEC (Right Mouse)
        if (code == -6) return 2; // SPECIALBTN_MOUSEMID (Middle Mouse)
        if (code == -9) return 256; // SPECIALBTN_MENU (Escape)
        if (code < 0) return -1; // Other launcher-specific special buttons safely unbound
        return code;
    }

    /** Evaluates Minevex / Mojo / Minevex dynamicX/dynamicY expressions (supports $dp, dp(), min/max/abs, screen_width, etc.). */
    private static float evalDynamicPos(String expr, float fallbackPx, float screenW, float screenH,
                                        float btnW, float btnH, float density, float preferredScale) {
        if (expr == null || expr.trim().length() == 0) return fallbackPx;
        try {
            String s = expr
                .replace("${screen_width}", Float.toString(screenW))
                .replace("$screen_width", Float.toString(screenW))
                .replace("${screen_height}", Float.toString(screenH))
                .replace("$screen_height", Float.toString(screenH))
                .replace("${width}", Float.toString(btnW))
                .replace("$width", Float.toString(btnW))
                .replace("${height}", Float.toString(btnH))
                .replace("$height", Float.toString(btnH))
                .replace("${preferred_scale}", Float.toString(preferredScale))
                .replace("$preferred_scale", Float.toString(preferredScale))
                .replace("${margin}", Float.toString(2f * density))
                .replace("$margin", Float.toString(2f * density))
                .replace("${dp}", Float.toString(density))
                .replace("$dp", Float.toString(density))
                .replace("${right}", Float.toString(screenW - btnW))
                .replace("${bottom}", Float.toString(screenH - btnH))
                .replace("${top}", "0")
                .replace("${left}", "0");
            double v = evalSimpleMath(s, density);
            if (Double.isNaN(v) || Double.isInfinite(v)) return fallbackPx;
            return (float) v;
        } catch (Throwable ignored) {
            return fallbackPx;
        }
    }

    // Minimal recursive-descent arithmetic evaluator (+, -, *, /, parentheses, dp(), min(), max(), abs()).
    private static double evalSimpleMath(final String s, final float density) {
        final int[] pos = { 0 };
        return parseExpr(s, pos, density);
    }

    private static double parseExpr(String s, int[] pos, float density) {
        double x = parseTerm(s, pos, density);
        while (true) {
            skipWs(s, pos);
            if (pos[0] >= s.length()) break;
            char c = s.charAt(pos[0]);
            if (c == '+') { pos[0]++; x += parseTerm(s, pos, density); }
            else if (c == '-') { pos[0]++; x -= parseTerm(s, pos, density); }
            else break;
        }
        return x;
    }

    private static double parseTerm(String s, int[] pos, float density) {
        double x = parseFactor(s, pos, density);
        while (true) {
            skipWs(s, pos);
            if (pos[0] >= s.length()) break;
            char c = s.charAt(pos[0]);
            if (c == '*') { pos[0]++; x *= parseFactor(s, pos, density); }
            else if (c == '/') { pos[0]++; double d = parseFactor(s, pos, density); x = (d == 0.0) ? 0.0 : (x / d); }
            else break;
        }
        return x;
    }

    private static double parseFactor(String s, int[] pos, float density) {
        skipWs(s, pos);
        if (pos[0] >= s.length()) return 0.0;
        char c = s.charAt(pos[0]);
        if (c == '+') { pos[0]++; return parseFactor(s, pos, density); }
        if (c == '-') { pos[0]++; return -parseFactor(s, pos, density); }
        if (c == '(') {
            pos[0]++;
            double x = parseExpr(s, pos, density);
            skipWs(s, pos);
            if (pos[0] < s.length() && s.charAt(pos[0]) == ')') pos[0]++;
            return x;
        }
        // Support Minevex/Minevex math helpers: dp(x), px(x), abs(x), min(a,b), max(a,b)
        if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
            int fStart = pos[0];
            while (pos[0] < s.length() && Character.isLetterOrDigit(s.charAt(pos[0]))) pos[0]++;
            String fn = s.substring(fStart, pos[0]).toLowerCase();
            skipWs(s, pos);
            if (pos[0] < s.length() && s.charAt(pos[0]) == '(') {
                pos[0]++;
                double a = parseExpr(s, pos, density);
                double b = 0.0;
                boolean hasB = false;
                skipWs(s, pos);
                if (pos[0] < s.length() && s.charAt(pos[0]) == ',') {
                    pos[0]++;
                    b = parseExpr(s, pos, density);
                    hasB = true;
                }
                skipWs(s, pos);
                if (pos[0] < s.length() && s.charAt(pos[0]) == ')') pos[0]++;
                // In Minevex Launcher's ControlData evaluator, BOTH dp(x) and px(x) convert dp -> pixels (Tools.dpToPx(x) = x * density)!
                if ("dp".equals(fn)) return a * density;
                if ("px".equals(fn)) return a * density;
                if ("abs".equals(fn)) return Math.abs(a);
                if ("min".equals(fn) && hasB) return Math.min(a, b);
                if ("max".equals(fn) && hasB) return Math.max(a, b);
                return a;
            }
            return 0.0;
        }
        int start = pos[0];
        while (pos[0] < s.length()) {
            char ch = s.charAt(pos[0]);
            if ((ch >= '0' && ch <= '9') || ch == '.') pos[0]++;
            else break;
        }
        if (pos[0] == start) return 0.0;
        return Double.parseDouble(s.substring(start, pos[0]));
    }

    private static void skipWs(String s, int[] pos) {
        while (pos[0] < s.length() && s.charAt(pos[0]) <= ' ') pos[0]++;
    }

    private static String readZipEntryString(ZipFile zf, ZipEntry ze) throws Exception {
        InputStream in = zf.getInputStream(ze);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        try {
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    // ==================== OFFLINE FAST WORLD IMPORTER (.zip / .mcworld) ====================

    public static final class WorldImportResult {
        public String worldName;
        public int filesCopied;
        public long totalBytes;
        public String targetPath;
    }

    public static WorldImportResult importWorldZip(Context ctx, LauncherStore store, Uri uri) throws Exception {
        if (uri == null) throw new Exception("No world archive selected.");
        LauncherStore.Profile active = store.getActiveProfile();
        File profileDir = store.getProfileDir(active);
        File savesDir = new File(profileDir, "saves");
        if (!savesDir.exists()) savesDir.mkdirs();

        String displayName = resolveDisplayName(ctx, uri, "ImportedWorld.zip");
        if (displayName == null || displayName.trim().length() == 0) displayName = "ImportedWorld.zip";
        LauncherLog.append(ctx, "IMPORT", "worldZip start file=" + displayName);
        String lower = displayName.toLowerCase();
        if (!lower.endsWith(".zip") && !lower.endsWith(".mcworld")) {
            throw new Exception("Select a Minecraft world archive (.zip or .mcworld).");
        }

        // Copy stream to cache file with large 256KB buffer so 2GB+ worlds never OOM
        File tmpZip = new File(ctx.getCacheDir(), "mvx_world_import_" + System.currentTimeMillis() + ".zip");
        byte[] buf = new byte[262144];
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("Unable to read selected world file.");
        FileOutputStream fos = new FileOutputStream(tmpZip);
        try {
            int n;
            while ((n = in.read(buf)) != -1) {
                fos.write(buf, 0, n);
            }
            fos.flush();
        } finally {
            try { fos.close(); } catch (Throwable ignored) {}
            try { in.close(); } catch (Throwable ignored) {}
        }

        ZipFile zf = null;
        try {
            zf = new ZipFile(tmpZip);
            String levelPrefix = null;
            Enumeration<? extends ZipEntry> scan = zf.entries();
            while (scan.hasMoreElements()) {
                ZipEntry ze = scan.nextElement();
                String norm = ze.getName().replace('\\', '/');
                while (norm.startsWith("/")) norm = norm.substring(1);
                if (norm.contains("__MACOSX/") || ze.isDirectory()) continue;
                String nl = norm.toLowerCase();
                if ("level.dat".equals(nl)) {
                    levelPrefix = "";
                    break;
                } else if (nl.endsWith("/level.dat")) {
                    levelPrefix = norm.substring(0, norm.length() - "level.dat".length());
                    break;
                }
            }
            if (levelPrefix == null) {
                throw new Exception("Archive is not a valid Minecraft world (missing level.dat).");
            }

            String desired = displayName.replaceAll("(?i)\\.(zip|mcworld)$", "");
            if (levelPrefix.length() > 0) {
                String trimmed = levelPrefix.substring(0, levelPrefix.length() - 1);
                int sl = trimmed.lastIndexOf('/');
                String folderPart = sl >= 0 ? trimmed.substring(sl + 1) : trimmed;
                if (folderPart.trim().length() > 0) desired = folderPart.trim();
            }
            desired = desired.replaceAll("[^A-Za-z0-9 _().-]", "_").trim();
            if (desired.length() == 0) desired = "Imported World";

            File dest = new File(savesDir, desired);
            int suffix = 2;
            while (dest.exists() && suffix < 1000) {
                dest = new File(savesDir, desired + " (" + suffix + ")");
                suffix++;
            }
            if (!dest.exists()) dest.mkdirs();

            String canonicalRoot = dest.getCanonicalPath() + File.separator;
            int filesCopied = 0;
            long totalBytes = 0L;
            Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry ze = entries.nextElement();
                String norm = ze.getName().replace('\\', '/');
                while (norm.startsWith("/")) norm = norm.substring(1);
                if (norm.contains("__MACOSX/")) continue;
                String rel;
                if (levelPrefix.length() == 0) {
                    rel = norm;
                } else if (norm.startsWith(levelPrefix)) {
                    rel = norm.substring(levelPrefix.length());
                } else {
                    continue;
                }
                if (rel.length() == 0 || rel.contains("..")) continue;
                File out = new File(dest, rel);
                if (!out.getCanonicalPath().startsWith(canonicalRoot)) continue;
                if (ze.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                if (out.getParentFile() != null && !out.getParentFile().exists()) {
                    out.getParentFile().mkdirs();
                }
                InputStream zin = zf.getInputStream(ze);
                FileOutputStream zout = new FileOutputStream(out);
                try {
                    int n;
                    while ((n = zin.read(buf)) != -1) {
                        zout.write(buf, 0, n);
                        totalBytes += n;
                    }
                    zout.flush();
                } finally {
                    try { zout.close(); } catch (Throwable ignored) {}
                    try { zin.close(); } catch (Throwable ignored) {}
                }
                filesCopied++;
            }

            WorldImportResult res = new WorldImportResult();
            res.worldName = dest.getName();
            res.filesCopied = filesCopied;
            res.totalBytes = totalBytes;
            res.targetPath = dest.getAbsolutePath();
            return res;
        } finally {
            if (zf != null) try { zf.close(); } catch (Throwable ignored) {}
            tmpZip.delete();
        }
    }

    // ==================== DIRECT MOD ASSET IMPORTER (LITEMATICA, WORLDEDIT, AXIOM, REPLAYMOD, ETC.) ====================

    public static final class ModImporterInfo {
        public final String id;
        public final String modName;
        public final String relDir;
        public final String[] exts;
        public final int fileCount;

        public ModImporterInfo(String id, String modName, String relDir, String[] exts, int fileCount) {
            this.id = id;
            this.modName = modName;
            this.relDir = relDir;
            this.exts = exts;
            this.fileCount = fileCount;
        }
    }

    private static final String[][] MOD_IMPORTER_SPECS = new String[][] {
        { "litematica", "Litematica / Schematics", "schematics", "litematica,forgematica,syncmatica,schematica,create,structurize,effortless", "litematic,schem,schematic,nbt,zip" },
        { "worldedit", "WorldEdit / FAWE", "config/worldedit/schematics", "worldedit,fawe", "schem,schematic,litematic,zip" },
        { "axiom", "Axiom Blueprints", "config/axiom/blueprints", "axiom", "bp,litematic,schem,schematic,zip" },
        { "replaymod", "ReplayMod", "replay_recordings", "replaymod", "mcpr,zip" },
        { "flashback", "Flashback Replays", "flashback/replays", "flashback", "zip" },
        { "emotecraft", "Emotecraft", "emotes", "emotecraft", "emotecraft,json,zip" },
        { "voicechat", "Voice / Audio", "audio", "audioplayer,soundboard,voicechat,plasmovoice", "mp3,wav,ogg,zip" },
        { "xaero", "Xaero's Map", "xaero", "xaero", "zip" },
    };

    public static java.util.List<ModImporterInfo> detectModImporters(File profileDir) {
        java.util.List<ModImporterInfo> out = new java.util.ArrayList<ModImporterInfo>();
        if (profileDir == null) return out;
        File modsDir = new File(profileDir, "mods");
        File[] jars = modsDir.isDirectory() ? modsDir.listFiles() : null;
        if (jars == null || jars.length == 0) return out;

        for (int s = 0; s < MOD_IMPORTER_SPECS.length; s++) {
            String[] sp = MOD_IMPORTER_SPECS[s];
            String[] pats = sp[3].split(",");
            boolean matched = false;
            for (int j = 0; j < jars.length && !matched; j++) {
                String fn = jars[j].getName().toLowerCase();
                if (!fn.endsWith(".jar")) continue;
                for (int p = 0; p < pats.length; p++) {
                    if (fn.contains(pats[p])) { matched = true; break; }
                }
            }
            if (!matched) continue;
            File target = new File(profileDir, sp[2]);
            File[] existing = target.isDirectory() ? target.listFiles() : null;
            int cnt = 0;
            if (existing != null) {
                for (int k = 0; k < existing.length; k++) if (existing[k].isFile()) cnt++;
            }
            out.add(new ModImporterInfo(sp[0], sp[1], sp[2], sp[4].split(","), cnt));
        }
        return out;
    }

    public static String importModAssetDirect(Context ctx, LauncherStore store, String importerId, Uri uri) throws Exception {
        if (uri == null) throw new Exception("No file selected.");
        String[] spec = null;
        for (int i = 0; i < MOD_IMPORTER_SPECS.length; i++) {
            if (MOD_IMPORTER_SPECS[i][0].equals(importerId)) { spec = MOD_IMPORTER_SPECS[i]; break; }
        }
        if (spec == null) throw new Exception("Unknown mod importer: " + importerId);
        LauncherLog.append(ctx, "IMPORT", "modAsset start importer=" + importerId);

        LauncherStore.Profile active = store.getActiveProfile();
        File profileDir = store.getProfileDir(active);
        File targetDir = new File(profileDir, spec[2]);
        if (!targetDir.exists()) targetDir.mkdirs();

        String displayName = resolveDisplayName(ctx, uri, "ImportedWorld.zip");
        if (displayName == null || displayName.trim().length() == 0) displayName = "imported_asset";
        displayName = displayName.replace('/', '_').replace('\\', '_').trim();
        File dest = new File(targetDir, displayName);

        byte[] buf = new byte[131072];
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("Cannot open selected file.");
        FileOutputStream fos = new FileOutputStream(dest);
        try {
            int n;
            while ((n = in.read(buf)) != -1) fos.write(buf, 0, n);
            fos.flush();
        } finally {
            try { fos.close(); } catch (Throwable ignored) {}
            try { in.close(); } catch (Throwable ignored) {}
        }
        return displayName + " -> " + spec[2] + "/";
    }

    private static String readUriString(Context ctx, Uri uri) throws Exception {
        InputStream in = null;
        if ("file".equals(uri.getScheme())) {
            // Some OEM pickers (Xiaomi Mi File Manager, older Samsung) return file:// URIs.
            in = new FileInputStream(new File(uri.getPath()));
        } else {
            try { in = ctx.getContentResolver().openInputStream(uri); } catch (Throwable ignored) {}
            if (in == null) {
                // Provider cannot stream (common on Xiaomi/Samsung download providers):
                // fall back to the real file path from the _data column / document id.
                File f = resolveFilePathFromUri(ctx, uri);
                if (f != null && f.exists()) in = new FileInputStream(f);
            }
        }
        if (in == null) throw new Exception("Could not open selected file. Try picking it again from Files/Downloads (some phone file managers block reading).");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        try {
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > MAX_CONTROLS_JSON_BYTES) throw new Exception("Controls JSON file is too large (>8 MB).");
            }
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
        byte[] bytes = out.toByteArray();
        // Shares via some file managers/PC tools arrive as UTF-16; plain UTF-8 decoding garbles them.
        if (bytes.length >= 2 && ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE
                || (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF)) {
            return new String(bytes, StandardCharsets.UTF_16);
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /** Best-effort real file path behind a content URI, for providers that refuse streaming. */
    private static File resolveFilePathFromUri(Context ctx, Uri uri) {
        try {
            Cursor c = ctx.getContentResolver().query(uri,
                    new String[] { android.provider.MediaStore.MediaColumns.DATA }, null, null, null);
            if (c != null) {
                try {
                    if (c.moveToFirst()) {
                        String p = c.getString(0);
                        if (p != null && p.length() > 0) return new File(p);
                    }
                } finally { try { c.close(); } catch (Throwable ignored) {} }
            }
        } catch (Throwable ignored) {}
        try {
            String docId = android.provider.DocumentsContract.getDocumentId(uri);
            if (docId != null) {
                if (docId.startsWith("raw:")) return new File(docId.substring(4));
                int colon = docId.indexOf(':');
                if (colon > 0) {
                    String volume = docId.substring(0, colon);
                    String rel = docId.substring(colon + 1);
                    return new File("primary".equals(volume)
                            ? "/storage/emulated/0/" + rel : "/storage/" + volume + "/" + rel);
                }
            }
        } catch (Throwable ignored) {}
        try {
            String p = Uri.decode(uri.getPath());
            int idx = p != null ? p.indexOf("/storage/") : -1;
            if (idx >= 0) return new File(p.substring(idx));
        } catch (Throwable ignored) {}
        return null;
    }
}
