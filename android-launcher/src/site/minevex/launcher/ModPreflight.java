package site.minevex.launcher;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Pre-launch scan for mod combinations that are known to crash the game. Pure inspection:
 * nothing is changed until the player picks a fix in the alert dialog.
 */
final class ModPreflight {
    private ModPreflight() {}

    static final class Issue {
        String id;
        boolean critical;
        String title;
        String message;
        List<String> suggestions = new ArrayList<String>();
        /** Label of the one-tap fix, null when there is nothing safe to disable. */
        String fixLabel;
        /** Enabled jar names the fix renames to ".disabled". */
        List<String> disableFiles = new ArrayList<String>();
    }

    static final String[] ALL_IDS = new String[] {
            "duplicate-mods", "vulkan-meteor", "vulkan-shader-mods", "vulkan-sodium", "vulkan-android",
            "optifine-sodium", "ixeris-android", "c2me-android", "newer-minecraft-mods", "fabric-api-missing"
    };

    static String ignoreKey(String id) {
        return "preflight_ignore_" + id;
    }

    private static List<String> enabledJars(File modsDir) {
        List<String> out = new ArrayList<String>();
        File[] files = modsDir == null ? null : modsDir.listFiles();
        if (files == null) return out;
        for (int i = 0; i < files.length; i++) {
            String n = files[i].getName();
            if (files[i].isFile() && n.toLowerCase(Locale.ROOT).endsWith(".jar")) out.add(n);
        }
        Collections_sort(out);
        return out;
    }

    private static void Collections_sort(List<String> l) {
        java.util.Collections.sort(l);
    }

    private static List<String> matching(List<String> jars, String... needles) {
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < jars.size(); i++) {
            String l = jars.get(i).toLowerCase(Locale.ROOT);
            for (int k = 0; k < needles.length; k++) {
                if (l.contains(needles[k])) { out.add(jars.get(i)); break; }
            }
        }
        return out;
    }

    private static String join(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(items.get(i));
        }
        return sb.toString();
    }

    private static Issue issue(String id, boolean critical, String title, String message,
                               String fixLabel, List<String> disable, String... suggestions) {
        Issue it = new Issue();
        it.id = id;
        it.critical = critical;
        it.title = title;
        it.message = message;
        it.fixLabel = fixLabel;
        if (disable != null) it.disableFiles.addAll(disable);
        it.suggestions.addAll(Arrays.asList(suggestions));
        return it;
    }

    static List<Issue> scan(File modsDir, String mcVersion, String loader) {
        List<Issue> issues = new ArrayList<Issue>();
        if (loader == null || !"fabric".equalsIgnoreCase(loader)) return issues;
        List<String> jars = enabledJars(modsDir);
        if (jars.isEmpty()) return issues;

        List<String> vulkan = matching(jars, "vulkanmod", "not-enough-vulkan", "notenoughvulkan");
        boolean hasVulkanMod = !matching(jars, "vulkanmod").isEmpty();
        List<String> meteor = matching(jars, "meteor-client");
        List<String> shaders = matching(jars, "iris", "oculus");
        boolean sodium = false;
        for (int i = 0; i < jars.size(); i++) {
            String l = jars.get(i).toLowerCase(Locale.ROOT);
            if (l.contains("sodium") && !l.contains("vulkan")) { sodium = true; break; }
        }

        boolean vulkanRuleFired = false;
        if (hasVulkanMod && !meteor.isEmpty()) {
            vulkanRuleFired = true;
            issues.add(issue("vulkan-meteor", true,
                    "VulkanMod will not work with Meteor Client",
                    "VulkanMod replaces Minecraft's renderer and cannot compile Meteor Client's shaders. The game usually shows a blank red window or crashes while loading resources.",
                    "Continue without Vulkan", vulkan,
                    "Continue without VulkanMod (it is only renamed to .disabled, not deleted).",
                    "Or remove Meteor Client from the profile if you want to keep VulkanMod.",
                    "For more FPS without Vulkan, use Sodium + Lithium + FerriteCore."));
        }
        if (hasVulkanMod && !shaders.isEmpty()) {
            vulkanRuleFired = true;
            issues.add(issue("vulkan-shader-mods", false,
                    "Shader mods do not work with VulkanMod",
                    "Iris/Oculus shader packs need the OpenGL renderer. With VulkanMod installed they will not load and can crash the game on start.",
                    "Continue without Vulkan", vulkan,
                    "Continue without VulkanMod to use shaders.",
                    "Or remove Iris/Oculus if you prefer VulkanMod."));
        }
        if (hasVulkanMod && sodium) {
            vulkanRuleFired = true;
            issues.add(issue("vulkan-sodium", true,
                    "VulkanMod and Sodium cannot run together",
                    "Both mods replace the renderer. Installing both causes mixin conflicts and startup crashes.",
                    "Continue without Vulkan", vulkan,
                    "Continue without VulkanMod and keep Sodium (most compatible).",
                    "Or remove Sodium and Sodium Extra to use VulkanMod only."));
        }
        if (hasVulkanMod && !vulkanRuleFired) {
            issues.add(issue("vulkan-android", true,
                    "VulkanMod is not supported on Android",
                    "Minevex on Android renders through an OpenGL ES layer (MobileGlues/Zink). VulkanMod needs a real desktop Vulkan device, so the game fails during startup.",
                    "Continue without Vulkan", vulkan,
                    "Continue without VulkanMod. Use Sodium + Lithium for FPS instead.",
                    "Pick a different renderer in Settings if the game still does not start."));
        }

        List<String> optifine = matching(jars, "optifine", "optifabric");
        if (!optifine.isEmpty() && sodium) {
            issues.add(issue("optifine-sodium", true,
                    "OptiFine and Sodium are incompatible",
                    "OptiFine and Sodium both rewrite rendering code, so Fabric stops with a mixin error.",
                    "Continue without OptiFine", optifine,
                    "Continue without OptiFine/OptiFabric and use Sodium + Iris instead."));
        }

        List<String> ixeris = matching(jars, "ixeris");
        if (!ixeris.isEmpty()) {
            issues.add(issue("ixeris-android", true,
                    "Ixeris is incompatible with Android GLFW",
                    "Ixeris moves GLFW event polling off the main render thread, which causes native SIGSEGV crashes inside the Android graphics bridge once you join a world or server.",
                    "Disable Ixeris", ixeris,
                    "Disable Ixeris (renamed to .disabled) to prevent in-world native crashes."));
        }

        List<String> c2me = matching(jars, "c2me");
        if (!c2me.isEmpty()) {
            issues.add(issue("c2me-android", false,
                    "C2ME can cause high memory crashes on Android",
                    "C2ME spawns aggressive multi-threaded chunk workers that frequently exceed mobile RAM limits and trigger native crashes when loading worlds or busy servers.",
                    "Disable C2ME", c2me,
                    "Disable C2ME on Android and keep Lithium + Sodium + FerriteCore for smooth FPS."));
        }

        boolean isMc26 = mcVersion != null && (mcVersion.startsWith("26.") || mcVersion.startsWith("1.26."));
        if (!isMc26) {
            List<String> newer = new ArrayList<String>();
            for (int i = 0; i < jars.size(); i++) {
                String l = jars.get(i).toLowerCase(Locale.ROOT);
                if (l.contains("+26.") || l.contains("-26.") || l.contains("_26.") || l.contains("mc26")) newer.add(jars.get(i));
            }
            if (!newer.isEmpty()) {
                issues.add(issue("newer-minecraft-mods", true,
                        "Mods built for a newer Minecraft version",
                        "These files look like Minecraft 26.x builds and will crash on " + mcVersion + ": " + join(newer) + ".",
                        "Continue without these mods", newer,
                        "Continue without them, or reinstall a " + mcVersion + " build from the Mods tab."));
            }
        }

        // Duplicate mod detector: inspect fabric.mod.json "id" inside each enabled .jar.
        // Duplicate Fabric mod IDs crash Fabric Loader on startup.
        java.util.Map<String, List<File>> byModId = new java.util.LinkedHashMap<String, List<File>>();
        for (int i = 0; i < jars.size(); i++) {
            File jf = new File(modsDir, jars.get(i));
            String modId = readFabricModId(jf);
            if (modId != null && modId.length() > 0) {
                List<File> group = byModId.get(modId);
                if (group == null) {
                    group = new ArrayList<File>();
                    byModId.put(modId, group);
                }
                group.add(jf);
            }
        }
        List<String> dupFiles = new ArrayList<String>();
        List<String> dupIds = new ArrayList<String>();
        for (java.util.Map.Entry<String, List<File>> entry : byModId.entrySet()) {
            List<File> group = entry.getValue();
            if (group.size() > 1) {
                dupIds.add(entry.getKey());
                // Keep the most recently modified jar; disable older duplicate copies.
                File keep = group.get(0);
                for (int k = 1; k < group.size(); k++) {
                    if (group.get(k).lastModified() > keep.lastModified()) keep = group.get(k);
                }
                for (int k = 0; k < group.size(); k++) {
                    if (group.get(k) != keep) dupFiles.add(group.get(k).getName());
                }
            }
        }
        if (!dupFiles.isEmpty()) {
            issues.add(issue("duplicate-mods", true,
                    "Duplicate mods detected (" + join(dupIds) + ")",
                    "Multiple copies of the same mod are installed (" + join(dupFiles) + "). Fabric Loader will crash on startup when duplicate mod IDs exist.",
                    "Disable duplicate mods", dupFiles,
                    "Tap 'Disable duplicate mods' to keep the newest copy and rename older duplicates to .disabled."));
        }

        boolean hasFabricApi = !matching(jars, "fabric-api").isEmpty();
        if (!hasFabricApi && jars.size() > 1) {
            issues.add(issue("fabric-api-missing", false,
                    "Fabric API is missing",
                    "Most Fabric mods need Fabric API. Without it the game can stop on startup with a missing class error.",
                    null, null,
                    "Open the Mods tab, search \"Fabric API\" and install it for " + mcVersion + ".",
                    "Ignore this warning if none of your mods require it."));
        }
        return issues;
    }

    static String normalizeToken(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    static String readFabricModId(File jarFile) {
        if (jarFile == null || !jarFile.isFile()) return null;
        java.util.zip.ZipFile zf = null;
        try {
            zf = new java.util.zip.ZipFile(jarFile);
            java.util.zip.ZipEntry ze = zf.getEntry("fabric.mod.json");
            if (ze == null) return null;
            java.io.InputStream in = zf.getInputStream(ze);
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int r;
            while ((r = in.read(buf)) != -1) baos.write(buf, 0, r);
            in.close();
            org.json.JSONObject obj = new org.json.JSONObject(baos.toString("UTF-8"));
            String id = obj.optString("id", "").trim();
            return id.length() > 0 ? id.toLowerCase(Locale.ROOT) : null;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (zf != null) try { zf.close(); } catch (Throwable ignored) {}
        }
    }

    /** Downloaded Mods Detector: returns true if a Modrinth slug/title is already present in modsDir. */
    static boolean isModInstalled(File modsDir, String slug, String title) {
        if (modsDir == null || !modsDir.isDirectory()) return false;
        File[] files = modsDir.listFiles();
        if (files == null || files.length == 0) return false;
        String normSlug = normalizeToken(slug);
        String normTitle = normalizeToken(title);
        if (normSlug.length() < 3 && normTitle.length() < 3) return false;
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (!f.isFile()) continue;
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (!n.endsWith(".jar")) continue;
            String normFile = normalizeToken(n.substring(0, n.length() - 4));
            if ((normSlug.length() >= 3 && normFile.contains(normSlug))
                    || (normTitle.length() >= 4 && normFile.contains(normTitle))) {
                return true;
            }
            String modId = readFabricModId(f);
            if (modId != null) {
                String normId = normalizeToken(modId);
                if ((normSlug.length() >= 3 && (normId.equals(normSlug) || normSlug.equals(normId)))
                        || (normTitle.length() >= 4 && normId.equals(normTitle))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Renames the files in the given issues to ".disabled". Returns how many were renamed. */
    static int applyFixes(File modsDir, List<Issue> issues) {
        int n = 0;
        for (int i = 0; i < issues.size(); i++) {
            Issue it = issues.get(i);
            for (int k = 0; k < it.disableFiles.size(); k++) {
                File from = new File(modsDir, it.disableFiles.get(k));
                File to = new File(modsDir, it.disableFiles.get(k) + ".disabled");
                if (from.isFile() && from.renameTo(to)) n++;
            }
        }
        return n;
    }
}
