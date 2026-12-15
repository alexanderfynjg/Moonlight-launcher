package site.minevex.launcher;

import android.content.Context;
import android.os.StatFs;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.RandomAccessFile;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import org.json.JSONObject;

/**
 * Security, integrity, storage, and crash diagnostics guard for Minevex Launcher Android.
 * Prevents path traversal (Zip-Slip), untrusted HTTP/host downloads, corrupt files, and silent crashes.
 */
public final class SafetyGuard {
    private static final String[] TRUSTED_HOSTS = new String[] {
        "minevex.site",
        "www.minevex.site",
        "piston-meta.mojang.com",
        "piston-data.mojang.com",
        "launchermeta.mojang.com",
        "launcher.mojang.com",
        "libraries.minecraft.net",
        "resources.download.minecraft.net",
        "meta.fabricmc.net",
        "maven.fabricmc.net",
        "api.modrinth.com",
        "cdn.modrinth.com",
        "cdn-raw.modrinth.com",
        "github.com",
        "raw.githubusercontent.com",
        "objects.githubusercontent.com",
        "repo1.maven.org"
    };

    public static final class ErrorReport {
        public String category;
        public String summary;
        public String suggestedFix;
        public String technicalDetail;
    }

    private SafetyGuard() {}

    /**
     * Strict allowlist for launcher self-updates: official HTTPS APKs under
     * minevex.site/downloads/, or the official GitHub Releases of this project
     * (kervvsacer-eng/minevex-launcher) where oversized APKs are published.
     */
    public static boolean isTrustedMinevexApkUrl(String urlStr) {
        if (urlStr == null || urlStr.trim().length() == 0) return false;
        try {
            URI uri = new URI(urlStr.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            String path = uri.getPath();
            if (scheme == null || !"https".equalsIgnoreCase(scheme)) return false;
            if (uri.getRawUserInfo() != null) return false;
            if (host == null || path == null) return false;
            String lh = host.toLowerCase(Locale.US);
            String lp = path.toLowerCase(Locale.US);
            if (lp.contains("..") || lp.contains("%2e") || lp.contains("\\") || !lp.endsWith(".apk")) return false;
            if ("minevex.site".equals(lh) || "www.minevex.site".equals(lh)) {
                return path.startsWith("/downloads/");
            }
            return "github.com".equals(lh)
                    && lp.startsWith("/kervvsacer-eng/minevex-launcher/releases/download/");
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isTrustedDownloadUrl(String urlStr) {
        if (urlStr == null || urlStr.trim().length() == 0) return false;
        try {
            URI uri = new URI(urlStr.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || !"https".equalsIgnoreCase(scheme)) return false;
            if (host == null || host.length() == 0) return false;
            String lh = host.toLowerCase(Locale.US);
            for (int i = 0; i < TRUSTED_HOSTS.length; i++) {
                String allowed = TRUSTED_HOSTS[i];
                if (lh.equals(allowed) || lh.endsWith("." + allowed)) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    public static File safeResolveChild(File rootDir, String relativePath) throws Exception {
        if (rootDir == null || relativePath == null) {
            throw new SecurityException("Blocked invalid null path");
        }
        String norm = relativePath.replace('\\', '/').trim();
        if (norm.length() == 0 || norm.startsWith("/") || norm.contains("\0") || norm.contains(":")) {
            throw new SecurityException("Blocked unsafe path: " + relativePath);
        }
        String[] segs = norm.split("/");
        for (int i = 0; i < segs.length; i++) {
            if ("..".equals(segs[i])) {
                throw new SecurityException("Blocked path traversal attempt: " + relativePath);
            }
        }
        File rootCanon = rootDir.getCanonicalFile();
        File targetCanon = new File(rootCanon, norm).getCanonicalFile();
        String rootPrefix = rootCanon.getAbsolutePath();
        if (!rootPrefix.endsWith(File.separator)) rootPrefix = rootPrefix + File.separator;
        String targetPath = targetCanon.getAbsolutePath();
        if (!targetPath.equals(rootCanon.getAbsolutePath()) && !targetPath.startsWith(rootPrefix)) {
            throw new SecurityException("Blocked archive path outside sandbox: " + relativePath);
        }
        return targetCanon;
    }

    public static boolean verifyFileHash(File file, String algorithm, String expectedHex) {
        if (file == null || !file.exists() || expectedHex == null || expectedHex.trim().length() == 0) {
            return true;
        }
        try {
            MessageDigest md = MessageDigest.getInstance(algorithm);
            BufferedInputStream in = new BufferedInputStream(new FileInputStream(file), 32768);
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) != -1) {
                md.update(buf, 0, n);
            }
            in.close();
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (int i = 0; i < digest.length; i++) {
                int v = digest[i] & 0xFF;
                if (v < 16) sb.append('0');
                sb.append(Integer.toHexString(v));
            }
            return sb.toString().equalsIgnoreCase(expectedHex.trim());
        } catch (Exception e) {
            return false;
        }
    }

    public static void ensureFreeStorageMb(File dir, long minMb) throws Exception {
        if (dir == null) return;
        if (!dir.exists()) dir.mkdirs();
        try {
            StatFs sf = new StatFs(dir.getAbsolutePath());
            long freeMb = sf.getAvailableBytes() / (1024L * 1024L);
            if (freeMb < minMb) {
                throw new Exception("Low storage space: " + freeMb + " MB free, at least " + minMb + " MB required.");
            }
        } catch (IllegalArgumentException ignored) {
        }
    }

    public static String stripBom(String raw) {
        if (raw == null) return "";
        if (raw.length() > 0 && raw.charAt(0) == '\uFEFF') {
            return raw.substring(1);
        }
        return raw;
    }

    /**
     * Evidence-based crash diagnosis. A category is reported only when an exact
     * artifact (path, exception text, signal, or metadata field) in the supplied
     * context, message, or log supports it. Nothing is inferred about a mod or its
     * origin without verification.
     */
    public static ErrorReport diagnoseError(String context, String message, String rawLog) {
        return diagnoseError(context, message, rawLog, null, null);
    }

    /**
     * Same diagnosis, with optional launcher-known facts. {@code claimedArchive} is the
     * archive the launcher was processing, and {@code recordedDownloadSource} is source
     * metadata the launcher actually recorded. Both may be null; they are never guessed.
     */
    public static ErrorReport diagnoseError(String context, String message, String rawLog,
                                            File claimedArchive, String recordedDownloadSource) {
        String ctx = context != null ? context : "";
        String msg = message != null ? message : "";
        String log = rawLog != null ? rawLog : "";

        Evidence ev = new Evidence(ctx, msg, log, claimedArchive, recordedDownloadSource);
        Diagnosis d = new Diagnosis();

        String oom = ev.line("(?i)outofmemoryerror|out of memory|gc overhead limit exceeded|cannot allocate memory|lowmemorykiller");
        String jvm = ev.line("(?i)could not create the java virtual machine|error occurred during initialization of vm|unrecognized (vm )?option|could not reserve enough space|failed to start jvm|jvm startup|jre21[^\\n]*(missing|failed|not found)|prereq[^\\n]*(missing|failed)");
        String loader = ev.line("(?i)unsatisfiedlinkerror|dlopen failed|cannot locate symbol|failed to load native library|failed to load library");
        String renderer = ev.line("(?i)(glfw|egl|opengl|libltw|libgl4es|gles|vulkan|failed to load required shader|couldn't compile pipeline|couldn't find source for fragment shader)[^\\n]*(failed|error|exception|rejected|unsupported|cannot|unable|not available|createcontext|initializ|shader|pipeline)");
        String dependency = ev.line("(?i)missing dependency|unmet dependency|moddependencyexception|depends on[^\\n]*mod|requires[^\\n]*(fabric-api|fabric api|mod)|no such mod|fabric-api[^\\n]*(missing|required|not found)");
        String compatibility = ev.line("(?i)modresolutionexception|incompatible|conflicting|mixin[^\\n]*(failed|error)|mixinapplyerror|requires minecraft|loader version|duplicate mod id");
        String signal = ev.line("(?i)signal\\s+\\d+\\s*\\(SIG(SEGV|ABRT|BUS|ILL|FPE)\\)|fatal signal|\\bSIG(SEGV|ABRT|BUS|ILL|FPE)\\b|backtrace:");
        String crash = ev.line("(?i)(\\b[a-z]+exception\\b|\\bthrowable\\b|uncaught|fatal|process stopped|process[^\\n]*died|exit code|\\banr\\b|crashed)");

        d.addEvidence(label("Out of memory", oom));
        d.addEvidence(label("JVM startup", jvm));
        d.addEvidence(label("Native library loading", loader));
        d.addEvidence(label("Renderer initialization", renderer));
        d.addEvidence(label("Missing dependency", dependency));
        d.addEvidence(label("Mod compatibility", compatibility));
        d.addEvidence(label("Native fatal signal", signal));

        boolean installContext = ev.lineIn(ctx + "\n" + msg, "(?i)\\b(install|installing|download|downloading|extract|extracting|unzip|mrpack)\\b") != null
                || ev.lineIn(log, "(?i)(download failed|failed to download|install failed|extraction failed|unzip failed|network error)") != null;

        ArchiveCheck check = null;
        File archive = ev.claimedArchive;
        if (archive != null && (ev.explicitArchive || installContext)) {
            check = verifyModArchive(archive);
            d.addEvidence(check.evidence);
        }

        String sourceLine = ev.recordedSourceLine();
        boolean sourceRecorded = sourceLine != null;
        boolean sourceTrusted = sourceRecorded && isTrustedDownloadUrl(sourceValue(sourceLine));
        if (sourceLine != null) {
            d.addEvidence("Recorded download source metadata: " + sourceLine);
        } else if (check != null) {
            d.addEvidence("Recorded download source metadata: none found for " + archive.getAbsolutePath());
        }

        if (oom != null) {
            d.set("Out of memory",
                    "The supplied log contains an out-of-memory condition.",
                    "Reduce memory pressure before launching, and check the exact exception in the evidence below.");
        } else if (jvm != null) {
            d.set("JVM startup failure",
                    "The Java VM reported a startup failure before Minecraft began.",
                    "Check the exact VM error in the evidence below and verify the bundled runtime files are intact.");
        } else if (loader != null) {
            d.set("Native library loading failure",
                    "A native library could not be loaded, as stated by the supplied log.",
                    "Check the exact loader error in the evidence below and retry after confirming the runtime libraries are present.");
        } else if (renderer != null) {
            d.set("Renderer initialization failure",
                    "The supplied log contains a renderer initialization failure.",
                    "Review the exact renderer error in the evidence below and retry with the recorded graphics settings.");
        } else if (dependency != null) {
            d.set("Missing dependency",
                    "The supplied log reports a missing mod dependency.",
                    "Install the dependency named in the evidence below for the matching Minecraft version.");
        } else if (compatibility != null) {
            d.set("Mod compatibility issue",
                    "The supplied log reports a mod compatibility conflict.",
                    "Compare the exact mod names and version requirements in the evidence below.");
        } else if (check != null && check.corrupted) {
            d.set("Corrupted archive",
                    "Archive verification failed for " + archive.getAbsolutePath() + ".",
                    "Re-download the archive and retry. The failed verification step is listed in the evidence below.");
        } else if (check != null && !sourceRecorded) {
            d.set("Unverified download source",
                    "No download-source metadata was recorded for " + archive.getAbsolutePath()
                            + "; its origin could not be verified.",
                    "Record or verify the download source for this archive before retrying.");
        } else if (check != null && !sourceTrusted) {
            d.set("Unverified download source",
                    "The recorded download source for " + archive.getAbsolutePath() + " is not a verified source.",
                    "Confirm the recorded download source in the evidence below before retrying.");
        } else if (signal != null || crash != null) {
            d.set("Unknown crash",
                    "A crash was detected, but the available evidence does not identify a specific cause.",
                    "Copy the full report and inspect the exact evidence line below.");
        } else {
            d.set("Cause not determined",
                    "There is not enough evidence to determine a cause.",
                    "Provide the full launcher and game log, then run the inspector again.");
            d.addEvidence("No evidence: no file path, exception text, native signal, or metadata field was found in the supplied context, message, or log.");
        }

        ErrorReport rep = new ErrorReport();
        rep.category = d.category;
        rep.summary = d.summary;
        rep.suggestedFix = d.suggestedFix;

        StringBuilder det = new StringBuilder();
        det.append("Evidence:\n").append(d.evidence.toString()).append("\n");
        if (context != null) det.append("Context: ").append(context).append("\n");
        if (message != null) det.append("Message: ").append(message).append("\n");
        if (rawLog != null && rawLog.trim().length() > 0) {
            det.append("\n--- Diagnostics Tail ---\n");
            String trimmed = rawLog.trim();
            if (trimmed.length() > 2400) {
                det.append(trimmed.substring(trimmed.length() - 2400));
            } else {
                det.append(trimmed);
            }
        }
        rep.technicalDetail = det.toString();
        return rep;
    }

    private static String label(String kind, String evidenceLine) {
        return evidenceLine != null ? kind + " evidence: " + evidenceLine : null;
    }

    private static final class Diagnosis {
        String category;
        String summary;
        String suggestedFix;
        final StringBuilder evidence = new StringBuilder();

        void addEvidence(String text) {
            if (text == null || text.trim().length() == 0) return;
            if (evidence.length() > 0) evidence.append("\n");
            evidence.append(text);
        }

        void set(String category, String summary, String suggestedFix) {
            this.category = category;
            this.summary = summary;
            this.suggestedFix = suggestedFix;
        }
    }

    private static final class Evidence {
        final String context;
        final String message;
        final String log;
        final String combined;
        final File claimedArchive;
        final boolean explicitArchive;
        final String recordedDownloadSource;

        Evidence(String context, String message, String log, File claimedArchive, String recordedDownloadSource) {
            this.context = context;
            this.message = message;
            this.log = log;
            this.combined = context + "\n" + message + "\n" + log;
            this.explicitArchive = claimedArchive != null;
            String found = findArchivePath(combined);
            this.claimedArchive = claimedArchive != null ? claimedArchive : (found != null ? new File(found) : null);
            this.recordedDownloadSource = recordedDownloadSource;
        }

        String line(String regex) {
            return lineIn(combined, regex);
        }

        String lineIn(String text, String regex) {
            if (text == null || text.length() == 0) return null;
            Pattern p = Pattern.compile(regex);
            String[] lines = text.split("\\r?\\n");
            for (int i = 0; i < lines.length; i++) {
                if (p.matcher(lines[i]).find()) return lines[i].trim();
            }
            return null;
        }

        String recordedSourceLine() {
            if (recordedDownloadSource != null && recordedDownloadSource.trim().length() > 0) {
                return "launcher-recorded field: " + recordedDownloadSource.trim();
            }
            return line("(?i)(downloadsource|download_source|sourceurl|source_url|download source|download url)\\s*[=:]\\s*\\S+");
        }
    }

    private static String sourceValue(String recordedLine) {
        if (recordedLine == null) return "";
        for (int i = 0; i < recordedLine.length(); i++) {
            char c = recordedLine.charAt(i);
            if (c == '=' || c == ':') return recordedLine.substring(i + 1).trim();
        }
        return "";
    }

    private static boolean isPathBreak(char c) {
        return Character.isWhitespace(c) || c == '"' || c == '\'' || c == '(' || c == ')'
                || c == '[' || c == ']' || c == '{' || c == '}' || c == ';' || c == ',';
    }

    private static String findArchivePath(String text) {
        String lower = text.toLowerCase(Locale.US);
        String[] exts = new String[] { ".jar", ".zip", ".mrpack" };
        for (int e = 0; e < exts.length; e++) {
            int idx = lower.indexOf(exts[e]);
            while (idx >= 0) {
                int start = idx;
                while (start > 0 && !isPathBreak(text.charAt(start - 1))) start--;
                String candidate = text.substring(start, idx + exts[e].length()).trim();
                if (candidate.indexOf('/') >= 0 || candidate.indexOf('\\') >= 0) return candidate;
                idx = lower.indexOf(exts[e], idx + exts[e].length());
            }
        }
        return null;
    }

    private static final class ArchiveCheck {
        boolean checked;
        boolean corrupted;
        String evidence;
    }

    private static boolean isSafeEntryName(String name) {
        if (name == null || name.length() == 0) return false;
        String norm = name.replace('\\', '/');
        if (norm.startsWith("/") || norm.contains("\0") || norm.contains(":")) return false;
        String[] segs = norm.split("/");
        for (int i = 0; i < segs.length; i++) {
            if ("..".equals(segs[i])) return false;
        }
        return true;
    }

    private static boolean hasCentralDirectory(File archive) {
        try {
            long len = archive.length();
            if (len < 22) return false;
            int tail = (int) Math.min(len, 65557L);
            RandomAccessFile raf = new RandomAccessFile(archive, "r");
            try {
                raf.seek(len - tail);
                byte[] buf = new byte[tail];
                raf.readFully(buf);
                for (int i = buf.length - 22; i >= 0; i--) {
                    if ((buf[i] & 0xFF) == 0x50 && (buf[i + 1] & 0xFF) == 0x4B
                            && (buf[i + 2] & 0xFF) == 0x05 && (buf[i + 3] & 0xFF) == 0x06) return true;
                }
            } finally {
                raf.close();
            }
            return false;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static byte[] readEntry(ZipFile zip, ZipEntry entry) throws IOException {
        InputStream in = zip.getInputStream(entry);
        if (in == null) throw new IOException("No input stream for entry " + entry.getName());
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    private static String checkFabricMetadata(String jsonText) {
        try {
            JSONObject obj = new JSONObject(jsonText);
            String[] required = new String[] { "schemaVersion", "id", "version" };
            for (int i = 0; i < required.length; i++) {
                String value = obj.optString(required[i], "");
                if (value == null || value.trim().length() == 0) {
                    return "Invalid fabric.mod.json metadata: missing or empty required field '" + required[i] + "'";
                }
            }
            return null;
        } catch (Exception e) {
            return "Invalid fabric.mod.json metadata: " + e.toString();
        }
    }

    private static ArchiveCheck verifyModArchive(File archive) {
        ArchiveCheck r = new ArchiveCheck();
        String path = archive.getAbsolutePath();
        r.checked = true;
        if (!archive.exists()) {
            r.evidence = "Archive path: " + path + " | Result: file not found; integrity not verified";
            return r;
        }
        if (!archive.isFile()) {
            r.evidence = "Archive path: " + path + " | Result: not a regular file; integrity not verified";
            return r;
        }
        if (!archive.canRead()) {
            r.evidence = "Archive path: " + path + " | Result: file not readable; integrity not verified";
            return r;
        }
        if (archive.length() == 0) {
            r.corrupted = true;
            r.evidence = "Archive path: " + path + " | Result: empty file (size = 0 bytes)";
            return r;
        }
        if (!hasCentralDirectory(archive)) {
            r.corrupted = true;
            r.evidence = "Archive path: " + path + " | Result: no ZIP end-of-central-directory signature found";
            return r;
        }

        ZipFile zip = null;
        try {
            zip = new ZipFile(archive);
            int fileCount = 0;
            byte[] modJson = null;
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry ze = entries.nextElement();
                String name = ze.getName();
                if (!isSafeEntryName(name)) {
                    r.corrupted = true;
                    r.evidence = "Archive path: " + path + " | Unsafe archive entry path: " + name;
                    return r;
                }
                if (ze.isDirectory()) continue;
                fileCount++;
                byte[] data = readEntry(zip, ze);
                if (ze.getSize() >= 0 && data.length != ze.getSize()) {
                    r.corrupted = true;
                    r.evidence = "Archive path: " + path + " | Entry size mismatch for " + name
                            + ": expected " + ze.getSize() + ", read " + data.length;
                    return r;
                }
                if ("fabric.mod.json".equals(name)) modJson = data;
            }
            if (modJson == null) {
                r.corrupted = true;
                r.evidence = "Archive path: " + path + " | Missing fabric.mod.json at archive root (checked "
                        + fileCount + " file entries)";
                return r;
            }
            String metaProblem = checkFabricMetadata(new String(modJson, StandardCharsets.UTF_8));
            if (metaProblem != null) {
                r.corrupted = true;
                r.evidence = "Archive path: " + path + " | " + metaProblem;
                return r;
            }
            r.corrupted = false;
            r.evidence = "Archive path: " + path + " | Verified: central directory present, " + fileCount
                    + " file entries read without error, no traversal entries, fabric.mod.json at root with required metadata fields";
        } catch (ZipException ze) {
            r.corrupted = true;
            r.evidence = "Archive path: " + path + " | ZipException: " + ze.getMessage();
        } catch (IOException ioe) {
            r.corrupted = true;
            r.evidence = "Archive path: " + path + " | IOException while reading entry: " + ioe.toString();
        } catch (Exception e) {
            r.corrupted = true;
            r.evidence = "Archive path: " + path + " | Verification failure: " + e.toString();
        } finally {
            if (zip != null) {
                try {
                    zip.close();
                } catch (IOException ignored) {
                }
            }
        }
        return r;
    }

    public static void installCrashHandler(Context ctx) {
        File crashFile = new File(ctx.getFilesDir(), "last_crash.txt");
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new SafeCrashHandler(crashFile, prev, ctx));
    }

    public static String consumeLastCrashReport(Context ctx) {
        File f = new File(ctx.getFilesDir(), "last_crash.txt");
        if (!f.exists() || f.length() == 0) return null;
        try {
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            in.close();
            f.delete();
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            f.delete();
            return null;
        }
    }

    private static final class SafeCrashHandler implements Thread.UncaughtExceptionHandler {
        private final File crashFile;
        private final Thread.UncaughtExceptionHandler previous;
        private final android.content.Context context;

        SafeCrashHandler(File crashFile, Thread.UncaughtExceptionHandler previous, android.content.Context context) {
            this.crashFile = crashFile;
            this.previous = previous;
            this.context = context;
        }

        @Override
        public void uncaughtException(Thread t, Throwable e) {
            try {
                StringWriter sw = new StringWriter();
                PrintWriter pw = new PrintWriter(sw);
                pw.println("Thread: " + t.getName());
                e.printStackTrace(pw);
                pw.flush();
                File parent = crashFile.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                FileOutputStream fos = new FileOutputStream(crashFile);
                fos.write(sw.toString().getBytes(StandardCharsets.UTF_8));
                fos.flush();
                fos.close();
            } catch (Throwable ignored) {
            }
            try {
                LauncherLog.append(context, "CRASH", "Thread " + t.getName() + " :: " + e.toString());
            } catch (Throwable ignored) {
            }
            if (previous != null) {
                previous.uncaughtException(t, e);
            }
        }
    }
}
