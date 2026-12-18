package site.minevex.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Manages client-side custom player skin loading (by username from launcher/config)
 * and procedurally generated 3D Minevex capes registered directly with Minecraft's TextureManager.
 */
public final class MinevexSkinAndCosmetics {
    private static final ExecutorService SKIN_POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "MinevexSkinLoader");
        t.setDaemon(true);
        return t;
    });

    private static volatile String activeSkinName = "";
    private static volatile String pendingSkinName = "";
    private static volatile AssetInfo.TextureAsset loadedSkinAsset = null;
    private static volatile Boolean loadedSkinSlim = null;
    private static volatile Identifier loadedSkinTextureId = null;
    private static volatile int loadedSkinTexW = 64;
    private static volatile int loadedSkinTexH = 64;

    public static Identifier getLoadedSkinTextureId() { return loadedSkinTextureId; }
    public static int getLoadedSkinTexW() { return loadedSkinTexW; }
    public static int getLoadedSkinTexH() { return loadedSkinTexH; }
    private static volatile long profileSkinModified = Long.MIN_VALUE;
    private static volatile String profileSkinName = "";
    private static volatile String profileSkinAccount = "";
    private static volatile boolean profileSkinMetaPresent = false;

    private static final Map<String, AssetInfo.TextureAsset> CAPE_CACHE = new HashMap<>();
    private static final Map<String, Identifier> CAPE_ID_CACHE = new HashMap<>();

    public static Identifier getShowcaseSkinTextureId(String fallbackUsername) {
        getCustomSkinAsset();
        if (loadedSkinTextureId != null) return loadedSkinTextureId;
        if (fallbackUsername != null && !fallbackUsername.isBlank()) {
            String clean = fallbackUsername.trim().replaceAll("[^a-zA-Z0-9_]", "");
            if (!clean.isEmpty()) {
                String target = "name:" + clean.toLowerCase(Locale.ROOT);
                if (!target.equals(pendingSkinName) && !target.equals(activeSkinName)) {
                    pendingSkinName = target;
                    SKIN_POOL.submit(() -> fetchAndRegisterSkin(target, clean));
                }
            }
        }
        return Identifier.of("minecraft", "textures/entity/player/wide/steve.png");
    }

    public static Identifier getEquippedCapeTextureId() {
        String id = MinevexClientMod.CONFIG.equippedCape;
        if (id == null || id.isEmpty() || "none".equals(id)) return null;
        getCapeAssetById(id);
        return CAPE_ID_CACHE.get(id);
    }

    private MinevexSkinAndCosmetics() {}

    /** Returns a TextureAsset override for the local player's custom skin name, or null if none. */
    public static AssetInfo.TextureAsset getCustomSkinAsset() {
        refreshProfileSkinMeta();
        String currentUser = currentUsername();
        boolean overrideForCurrent = !profileSkinMetaPresent || profileSkinAccount.isEmpty()
                || profileSkinAccount.equalsIgnoreCase(currentUser);
        File uploadedSkin = FabricLoader.getInstance().getConfigDir().resolve("minevex-custom-skin.png").toFile();
        if (uploadedSkin.isFile() && uploadedSkin.length() > 64L && overrideForCurrent) {
            String target = "file:" + uploadedSkin.lastModified() + ":" + uploadedSkin.length();
            if (target.equals(activeSkinName) && loadedSkinAsset != null) return loadedSkinAsset;
            if (!target.equals(pendingSkinName)) {
                pendingSkinName = target;
                activeSkinName = "";
                loadedSkinAsset = null;
                loadedSkinSlim = null;
                SKIN_POOL.submit(() -> fetchAndRegisterSkinFile(target, uploadedSkin));
            }
            return loadedSkinAsset;
        }

        String desired = selectedSkinName();
        if (desired == null) desired = "";
        desired = desired.trim().replaceAll("[^a-zA-Z0-9_]", "");
        if (desired.isEmpty()) {
            activeSkinName = "";
            pendingSkinName = "";
            loadedSkinAsset = null;
            loadedSkinSlim = null;
            return null;
        }
        String target = "name:" + desired.toLowerCase(Locale.ROOT);
        if (target.equals(activeSkinName) && loadedSkinAsset != null) {
            return loadedSkinAsset;
        }
        if (!target.equals(pendingSkinName)) {
            pendingSkinName = target;
            activeSkinName = "";
            loadedSkinAsset = null;
            loadedSkinSlim = null;
            final String targetName = desired;
            SKIN_POOL.submit(() -> fetchAndRegisterSkin(target, targetName));
        }
        return loadedSkinAsset;
    }

    private static String selectedSkinName() {
        refreshProfileSkinMeta();
        if (!profileSkinMetaPresent) {
            String configured = MinevexClientMod.CONFIG.customSkinName;
            return configured != null ? configured : "";
        }
        String current = currentUsername();
        if (!profileSkinAccount.isEmpty() && !current.isEmpty()
                && !profileSkinAccount.equalsIgnoreCase(current)) {
            // Override was synced for a different account: use this account's own skin.
            return current;
        }
        return profileSkinName;
    }

    private static void refreshProfileSkinMeta() {
        Path metadata = FabricLoader.getInstance().getConfigDir().resolve("minevex-skin.json");
        try {
            if (!Files.isRegularFile(metadata)) {
                profileSkinModified = -1L;
                profileSkinName = "";
                profileSkinAccount = "";
                profileSkinMetaPresent = false;
                return;
            }
            long modified = Files.getLastModifiedTime(metadata).toMillis();
            if (modified != profileSkinModified) {
                synchronized (MinevexSkinAndCosmetics.class) {
                    if (modified != profileSkinModified) {
                        JsonObject root = JsonParser.parseString(Files.readString(metadata)).getAsJsonObject();
                        JsonElement name = root.get("skinName");
                        profileSkinName = name != null && name.isJsonPrimitive() ? name.getAsString() : "";
                        JsonElement user = root.get("username");
                        profileSkinAccount = user != null && user.isJsonPrimitive() ? user.getAsString() : "";
                        profileSkinModified = modified;
                    }
                }
            }
            profileSkinMetaPresent = true;
        } catch (Throwable ignored) {
            profileSkinMetaPresent = false;
        }
    }

    private static String currentUsername() {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null && mc.getSession() != null && mc.getSession().getUsername() != null) {
                return mc.getSession().getUsername().trim();
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static boolean isSlimSkin(NativeImage image) {
        if (image == null || image.getWidth() < 64 || image.getHeight() < 64) return false;
        try {
            return (image.getColorArgb(54, 20) >>> 24) < 16
                    && (image.getColorArgb(55, 20) >>> 24) < 16
                    && (image.getColorArgb(54, 31) >>> 24) < 16;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    public static <T> T getCustomSkinModel(T defaultModel) {
        if (defaultModel == null || loadedSkinSlim == null) return defaultModel;
        try {
            String wanted = loadedSkinSlim ? "SLIM" : "WIDE";
            for (Object model : defaultModel.getClass().getEnumConstants()) {
                if (wanted.equals(model.toString())) return (T) model;
            }
        } catch (Throwable ignored) {}
        return defaultModel;
    }

    private static void fetchAndRegisterSkin(String target, String playerName) {
        Path cacheDir = FabricLoader.getInstance().getConfigDir().resolve("minevex-skin-cache");
        Path cacheFile = cacheDir.resolve(playerName.toLowerCase(Locale.ROOT) + ".png");
        byte[] cachedBytes = null;
        // Try local offline disk cache first so skins render immediately even without internet
        try {
            if (Files.isRegularFile(cacheFile) && Files.size(cacheFile) > 64L) {
                cachedBytes = Files.readAllBytes(cacheFile);
                NativeImage cachedImg = decodeSkin(cachedBytes);
                if (cachedImg != null) registerSkinAsset(target, playerName, convertLegacyIfNeeded(cachedImg));
            }
        } catch (Throwable ignored) {}
        byte[] pngBytes = fetchLatestSkin(playerName);
        if (pngBytes == null || Arrays.equals(cachedBytes, pngBytes)) return;
        NativeImage img = decodeSkin(pngBytes);
        if (img == null) return;
        try {
            try {
                Files.createDirectories(cacheDir);
                Files.write(cacheFile, pngBytes);
            } catch (Throwable ignored) {}
            registerSkinAsset(target, playerName, convertLegacyIfNeeded(img));
        } catch (Throwable ignored) {
            img.close();
        }
    }

    private static byte[] fetchLatestSkin(String playerName) {
        String encoded = URLEncoder.encode(playerName, StandardCharsets.UTF_8);
        try {
            String profile = new String(fetchSkinUrl("https://api.mojang.com/users/profiles/minecraft/" + encoded), StandardCharsets.UTF_8);
            JsonObject profileJson = JsonParser.parseString(profile).getAsJsonObject();
            String uuid = profileJson.has("id") ? profileJson.get("id").getAsString() : "";
            if (uuid.length() >= 32) {
                String session = new String(fetchSkinUrl("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid), StandardCharsets.UTF_8);
                JsonObject sessionJson = JsonParser.parseString(session).getAsJsonObject();
                JsonElement properties = sessionJson.get("properties");
                if (properties != null && properties.isJsonArray() && properties.getAsJsonArray().size() > 0) {
                    String value = properties.getAsJsonArray().get(0).getAsJsonObject().get("value").getAsString();
                    String decoded = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
                    JsonObject textures = JsonParser.parseString(decoded).getAsJsonObject().getAsJsonObject("textures");
                    JsonObject skin = textures != null ? textures.getAsJsonObject("SKIN") : null;
                    String skinUrl = skin != null ? skin.get("url").getAsString() : "";
                    if (skinUrl.startsWith("http://")) skinUrl = "https://" + skinUrl.substring(7);
                    if (skinUrl.startsWith("https://")) {
                        byte[] bytes = fetchSkinUrl(skinUrl);
                        NativeImage validation = decodeSkin(bytes);
                        if (validation != null) {
                            validation.close();
                            return bytes;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        String[] urls = new String[] {
            // mc-heads first: it is the exact source the launcher preview uses,
            // so the in-game skin matches the preview. (ely.by served a
            // different user's skin for the same name when tried first.)
            "https://mc-heads.net/skin/" + encoded,
            "https://minotar.net/skin/" + encoded,
            "https://mineskin.eu/skin/" + encoded,
            "https://skinsystem.ely.by/skins/" + encoded + ".png"
        };
        for (String url : urls) {
            try {
                byte[] bytes = fetchSkinUrl(url);
                NativeImage validation = decodeSkin(bytes);
                if (validation != null) {
                    validation.close();
                    return bytes;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static byte[] fetchSkinUrl(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(5000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 MinevexLauncherAndroid");
        try {
            if (conn.getResponseCode() != 200) return null;
            try (InputStream in = conn.getInputStream()) {
                return in.readAllBytes();
            }
        } finally {
            conn.disconnect();
        }
    }

    private static boolean isSkinSize(int w, int h) {
        return w >= 64 && w % 64 == 0 && (h == w || h == w / 2);
    }

    private static NativeImage decodeSkin(byte[] bytes) {
        if (bytes == null || bytes.length < 64) return null;
        try {
            NativeImage image = NativeImage.read(new ByteArrayInputStream(bytes));
            if (!isSkinSize(image.getWidth(), image.getHeight())) {
                image.close();
                return null;
            }
            return image;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Normalizes a skin image to the modern 64px layout: HD skins (128px) are
     *  downscaled by nearest-neighbour sampling, then legacy 64x32 skins are
     *  converted (left arm/leg are mirrored copies of the right ones). */
    private static NativeImage convertLegacyIfNeeded(NativeImage img) {
        if (img == null) return null;
        NativeImage cur = img;
        int w = cur.getWidth();
        if (w != 64 && w > 64 && w % 64 == 0) {
            int factor = w / 64;
            int nh = Math.max(1, cur.getHeight() / factor);
            NativeImage scaled = new NativeImage(64, nh, true);
            for (int y = 0; y < nh; y++) {
                for (int x = 0; x < 64; x++) {
                    scaled.setColorArgb(x, y, cur.getColorArgb(x * factor, y * factor));
                }
            }
            cur.close();
            cur = scaled;
        }
        if (cur.getHeight() != 32) return cur;
        NativeImage out = new NativeImage(64, 64, true);
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 64; x++) {
                int c = cur.getColorArgb(x, y);
                out.setColorArgb(x, y, c);
                if (y >= 16) {
                    if (x >= 40 && x < 56) out.setColorArgb(87 - x, y + 32, c); // right arm -> left arm (mirrored)
                    if (x >= 4 && x < 20) out.setColorArgb(39 - x, y + 32, c);  // right leg -> left leg (mirrored)
                }
            }
        }
        cur.close();
        return out;
    }

    private static void fetchAndRegisterSkinFile(String target, File file) {
        try (InputStream in = new FileInputStream(file)) {
            NativeImage img = NativeImage.read(in);
            if (!isSkinSize(img.getWidth(), img.getHeight())) {
                img.close();
                return;
            }
            registerSkinAsset(target, "custom", convertLegacyIfNeeded(img));
        } catch (Throwable ignored) {
        }
    }

    private static void registerSkinAsset(String target, String label, NativeImage img) {
        final boolean slim = isSlimSkin(img);
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) {
            img.close();
            return;
        }
        mc.execute(() -> {
            if (!target.equals(pendingSkinName)) {
                img.close();
                return;
            }
            try {
                Identifier id = Identifier.of("minevex-client", "dynamic/skin_" + Integer.toHexString(target.hashCode()));
                NativeImageBackedTexture tex = new NativeImageBackedTexture(() -> "minevex_skin_" + label, img);
                mc.getTextureManager().registerTexture(id, tex);
                loadedSkinTextureId = id;
                loadedSkinTexW = Math.max(16, img.getWidth());
                loadedSkinTexH = Math.max(16, img.getHeight());
                loadedSkinAsset = new AssetInfo.TextureAssetInfo(id, id);
                loadedSkinSlim = slim;
                activeSkinName = target;
            } catch (Throwable ignored) {
                img.close();
            }
        });
    }

    /** Returns a procedurally generated crisp 64x32 Minevex 3D cape texture asset for the local player, or null if none equipped. */
    public static AssetInfo.TextureAsset getEquippedCapeAsset() {
        return getCapeAssetById(MinevexClientMod.CONFIG.equippedCape);
    }

    /** Returns a procedurally generated crisp 64x32 Minevex 3D cape texture asset for any cape ID (shared across local & remote Minevex players). */
    public static AssetInfo.TextureAsset getCapeAssetById(String id) {
        if (id == null || id.isEmpty() || "none".equals(id)) return null;
        AssetInfo.TextureAsset cached = CAPE_CACHE.get(id);
        if (cached != null) return cached;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.getTextureManager() == null) return null;

        int topCol;
        int midCol;
        int botCol;
        int trimCol;
        int emblemCol;
        int bandCol;
        switch (id) {
            case "nebula_cape" -> {
                topCol = 0xFF3B0764; midCol = 0xFF6D28D9; botCol = 0xFF090D1A;
                trimCol = 0xFFC4B5FD; emblemCol = 0xFFF8FAFC; bandCol = 0xFF38BDF8;
            }
            case "cyber_cape" -> {
                topCol = 0xFF082F49; midCol = 0xFF0E7490; botCol = 0xFF070B16;
                trimCol = 0xFF38BDF8; emblemCol = 0xFFF8FAFC; bandCol = 0xFF22D3EE;
            }
            case "emerald_cape" -> {
                topCol = 0xFF064E3B; midCol = 0xFF059669; botCol = 0xFF070B16;
                trimCol = 0xFF34D399; emblemCol = 0xFFF8FAFC; bandCol = 0xFF10B981;
            }
            default -> { // obsidian_cape
                topCol = 0xFF1E1B4B; midCol = 0xFF151C2E; botCol = 0xFF070B16;
                trimCol = 0xFF8B5CF6; emblemCol = 0xFFF8FAFC; bandCol = 0xFFA78BFA;
            }
        }

        try {
            // Crisp 2x HD 128x64 cape texture (20x32 cape faces matching Mobile/PC 3D Minevex capes 1:1!)
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, 128, 64, false);
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 128; x++) {
                    img.setColorArgb(x, y, botCol);
                }
            }
            // Front cape face UV (2x scale): x=2..21, y=2..33; Back/Inner face UV: x=24..43, y=2..33
            paintHdCapeFace(img, 2, 2, 20, 32, topCol, midCol, botCol, trimCol, emblemCol, bandCol, true);
            paintHdCapeFace(img, 24, 2, 20, 32, topCol, midCol, botCol, trimCol, emblemCol, bandCol, false);

            Identifier texId = Identifier.of("minevex-client", "dynamic/cape_" + id);
            NativeImageBackedTexture tex = new NativeImageBackedTexture(() -> "minevex_cape_" + id, img);
            mc.getTextureManager().registerTexture(texId, tex);
            AssetInfo.TextureAsset asset = new AssetInfo.TextureAssetInfo(texId, texId);
            CAPE_CACHE.put(id, asset);
            CAPE_ID_CACHE.put(id, texId);
            return asset;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void paintHdCapeFace(NativeImage img, int ox, int oy, int w, int h,
                                        int topCol, int midCol, int botCol, int trimCol,
                                        int emblemCol, int bandCol, boolean drawEmblem) {
        for (int dy = 0; dy < h; dy++) {
            float f = dy / (float) Math.max(1, h - 1);
            int grad = (f < 0.45f)
                    ? MinevexUiDraw.lerpColor(topCol, midCol, f / 0.45f)
                    : MinevexUiDraw.lerpColor(midCol, botCol, (f - 0.45f) / 0.55f);
            if (!drawEmblem) grad = MinevexUiDraw.lerpColor(grad, 0xFF070B16, 0.45f);
            for (int dx = 0; dx < w; dx++) {
                int col = grad;
                if (drawEmblem && dy >= 4 && dy < 26) {
                    int xShift = (dy / 2) % w;
                    if (dx >= xShift && dx < xShift + 4) {
                        col = MinevexUiDraw.lerpColor(col, bandCol, 0.25f);
                    }
                }
                img.setColorArgb(ox + dx, oy + dy, col);
            }
        }
        if (drawEmblem) {
            // Crisp outer border trim
            for (int dx = 0; dx < w; dx++) {
                img.setColorArgb(ox + dx, oy, trimCol);
                img.setColorArgb(ox + dx, oy + h - 2, trimCol);
                img.setColorArgb(ox + dx, oy + h - 1, trimCol);
            }
            for (int dy = 0; dy < h; dy++) {
                img.setColorArgb(ox, oy + dy, trimCol);
                img.setColorArgb(ox + w - 1, oy + dy, trimCol);
            }
            // Inner subtle frame accent lines
            int frameCol = MinevexUiDraw.lerpColor(midCol, trimCol, 0.45f);
            for (int dx = 2; dx < w - 2; dx++) {
                img.setColorArgb(ox + dx, oy + 2, frameCol);
                img.setColorArgb(ox + dx, oy + h - 4, frameCol);
            }
            // Crown diamond accent above V
            fillRect(img, ox + 9, oy + 6, 2, 2, trimCol);
            // Iconic bold crisp Minevex V emblem
            fillRect(img, ox + 4, oy + 9, 3, 4, emblemCol);
            fillRect(img, ox + 5, oy + 13, 3, 3, emblemCol);
            fillRect(img, ox + 6, oy + 16, 3, 3, emblemCol);
            fillRect(img, ox + 7, oy + 19, 3, 2, emblemCol);
            fillRect(img, ox + 13, oy + 9, 3, 4, emblemCol);
            fillRect(img, ox + 12, oy + 13, 3, 3, emblemCol);
            fillRect(img, ox + 11, oy + 16, 3, 3, emblemCol);
            fillRect(img, ox + 10, oy + 19, 3, 2, emblemCol);
            // Glowing accent tip at bottom of V
            fillRect(img, ox + 8, oy + 21, 4, 2, bandCol);
            fillRect(img, ox + 9, oy + 23, 2, 1, bandCol);
        }
    }

    private static void fillRect(NativeImage img, int x, int y, int w, int h, int argb) {
        for (int dy = 0; dy < h; dy++) {
            for (int dx = 0; dx < w; dx++) {
                img.setColorArgb(x + dx, y + dy, argb);
            }
        }
    }
}
