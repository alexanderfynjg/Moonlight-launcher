package site.minevex.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import site.minevex.client.mixin.MinecraftClientSessionAccessor;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-Game Account Switcher for MC 26.3 hooked directly to PC (minevex-client-db.json) & Mobile (minevex_launcher_state.json).
 * Displays each saved account with Skin Head avatar, IGN, Account Type, Use button, and Delete button.
 */
public class MinevexAccountScreen extends Screen {
    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Identifier STEVE_SKIN = Identifier.fromNamespaceAndPath("minecraft", "textures/entity/player/wide/steve.png");
    private static final Map<String, Identifier> HEAD_CACHE = new ConcurrentHashMap<>();
    private static final java.util.Map<String, int[]> HEAD_SIZE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, Boolean> HEAD_LOADING = new ConcurrentHashMap<>();

    private final Screen parent;
    private String mode = "profiles"; // "profiles" | "offline" | "elyby"
    private EditBox usernameField;
    private EditBox elyLoginField;
    private EditBox elyPassField;
    private String statusMessage = "";
    private int statusColor = 0xFFA1A1AA;
    private final List<SavedAccount> savedAccounts = new ArrayList<>();
    private final Map<String, String> savedTokens = new HashMap<>();
    private final List<Path> loadedDbPaths = new ArrayList<>();
    private Path loadedTokensPath = null;
    private int profilePage = 0;

    private static final class SavedAccount {
        final String id;
        final String username;
        final String uuid;
        final String type;

        SavedAccount(String id, String username, String uuid, String type) {
            this.id = id;
            this.username = username;
            this.uuid = uuid;
            this.type = type;
        }
    }

    public MinevexAccountScreen(Screen parent) {
        super(Component.literal("Switch Account"));
        this.parent = parent;
        loadSavedLauncherAccounts();
    }

    private void loadSavedLauncherAccounts() {
        savedAccounts.clear();
        savedTokens.clear();
        loadedDbPaths.clear();
        loadedTokensPath = null;
        Set<String> seenKeys = new HashSet<>();

        try {
            String appData = System.getenv("APPDATA");
            if (appData != null && !appData.isEmpty()) {
                Path pcDir = Path.of(appData, "minevex-client");
                Path tokPath = pcDir.resolve("ms_tokens.json");
                if (Files.isRegularFile(tokPath)) {
                    loadedTokensPath = tokPath;
                    JsonObject tokRoot = JsonParser.parseString(Files.readString(tokPath, StandardCharsets.UTF_8)).getAsJsonObject();
                    for (Map.Entry<String, JsonElement> e : tokRoot.entrySet()) {
                        if (e.getValue().isJsonObject()) {
                            JsonObject to = e.getValue().getAsJsonObject();
                            if (to.has("mc_access_token")) {
                                savedTokens.put(e.getKey(), to.get("mc_access_token").getAsString());
                            }
                        }
                    }
                }
                for (String name : new String[] { "minevex-client-db.json", "minevex-db.json" }) {
                    Path dbPath = pcDir.resolve(name);
                    if (Files.isRegularFile(dbPath)) {
                        loadedDbPaths.add(dbPath);
                        parseAccountsArray(JsonParser.parseString(Files.readString(dbPath, StandardCharsets.UTF_8)).getAsJsonObject(), seenKeys);
                    }
                }
            }
        } catch (Exception ignored) {}

        try {
            LinkedHashSet<Path> mobileCandidates = new LinkedHashSet<>();
            try {
                Path gd = FabricLoader.getInstance().getGameDir();
                for (int up = 0; up <= 4 && gd != null; up++) {
                    mobileCandidates.add(gd.resolve("minevex_launcher_state.json"));
                    mobileCandidates.add(gd.resolve(".minecraft").resolve("minevex_launcher_state.json"));
                    gd = gd.getParent();
                }
            } catch (Throwable ignored) {}
            mobileCandidates.add(Path.of("/storage/emulated/0/Android/data/site.minevex.launcher/files/.minecraft/minevex_launcher_state.json"));
            mobileCandidates.add(Path.of("/data/user/0/site.minevex.launcher/files/minevex_launcher_state.json"));
            mobileCandidates.add(Path.of("/storage/emulated/0/Android/data/site.minevex.launcher/files/minevex_launcher_state.json"));
            Path home = Path.of(System.getProperty("user.home", "."));
            for (int up = 0; up <= 3 && home != null; up++) {
                mobileCandidates.add(home.resolve("minevex_launcher_state.json"));
                home = home.getParent();
            }
            for (Path cand : mobileCandidates) {
                try {
                    if (cand != null && Files.isRegularFile(cand)) {
                        if (!loadedDbPaths.contains(cand)) loadedDbPaths.add(cand);
                        parseAccountsArray(JsonParser.parseString(Files.readString(cand, StandardCharsets.UTF_8)).getAsJsonObject(), seenKeys);
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}

        try {
            Path fallbackDb = FabricLoader.getInstance().getConfigDir().resolve("minevex-saved-accounts.json");
            if (Files.isRegularFile(fallbackDb)) {
                if (!loadedDbPaths.contains(fallbackDb)) loadedDbPaths.add(fallbackDb);
                parseAccountsArray(JsonParser.parseString(Files.readString(fallbackDb, StandardCharsets.UTF_8)).getAsJsonObject(), seenKeys);
            }
        } catch (Exception ignored) {}

        for (SavedAccount a : savedAccounts) {
            prefetchSkinHead(a.username);
        }
    }

    private SavedAccount saveAccountToStorage(String rawName, String optionalUuid, String type, String accessToken) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.length() < 3 || name.length() > 16 || !name.matches("[A-Za-z0-9_]+")) {
            statusMessage = "Username must be 3-16 letters, numbers, or underscores.";
            statusColor = 0xFFFB7185;
            return null;
        }
        String cleanType = (type != null && !type.isBlank()) ? type : "offline";
        String uuidStr;
        try {
            if (optionalUuid != null && !optionalUuid.isBlank()) {
                String hex = optionalUuid.replace("-", "");
                if (hex.length() == 32) {
                    uuidStr = hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16) + "-" + hex.substring(16, 20) + "-" + hex.substring(20);
                } else {
                    uuidStr = UUID.fromString(optionalUuid).toString();
                }
            } else {
                uuidStr = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)).toString();
            }
        } catch (Exception e) {
            uuidStr = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)).toString();
        }
        String accId = cleanType + "-" + name.toLowerCase() + "-" + Long.toHexString(System.currentTimeMillis());
        for (SavedAccount existing : savedAccounts) {
            if (existing.username.equalsIgnoreCase(name)) {
                if (!existing.id.isEmpty()) accId = existing.id;
                break;
            }
        }
        SavedAccount saved = new SavedAccount(accId, name, uuidStr, cleanType);
        savedAccounts.removeIf(a -> a.username.equalsIgnoreCase(name));
        savedAccounts.add(0, saved);
        if (accessToken != null && !accessToken.isBlank() && !"0".equals(accessToken)) {
            savedTokens.put(accId, accessToken);
        }
        prefetchSkinHead(name);

        List<Path> targets = new ArrayList<>(loadedDbPaths);
        if (targets.isEmpty()) {
            try {
                Path fallbackDb = FabricLoader.getInstance().getConfigDir().resolve("minevex-saved-accounts.json");
                Files.createDirectories(fallbackDb.getParent());
                targets.add(fallbackDb);
                loadedDbPaths.add(fallbackDb);
            } catch (Exception ignored) {}
        }

        for (Path dbPath : targets) {
            try {
                JsonObject root = Files.isRegularFile(dbPath)
                        ? JsonParser.parseString(Files.readString(dbPath, StandardCharsets.UTF_8)).getAsJsonObject()
                        : new JsonObject();
                JsonArray oldArr = (root.has("accounts") && root.get("accounts").isJsonArray())
                        ? root.getAsJsonArray("accounts") : new JsonArray();
                JsonArray nextArr = new JsonArray();
                JsonObject entry = new JsonObject();
                entry.addProperty("id", accId);
                entry.addProperty("username", name);
                entry.addProperty("uuid", uuidStr);
                entry.addProperty("type", cleanType);
                entry.addProperty("createdAt", System.currentTimeMillis());
                if (accessToken != null && !accessToken.isBlank() && !"0".equals(accessToken)) {
                    entry.addProperty("accessToken", accessToken);
                }
                nextArr.add(entry);
                for (JsonElement el : oldArr) {
                    if (el.isJsonObject()) {
                        JsonObject o = el.getAsJsonObject();
                        String u = o.has("username") && !o.get("username").isJsonNull() ? o.get("username").getAsString() : "";
                        if (name.equalsIgnoreCase(u)) continue;
                    }
                    nextArr.add(el);
                }
                root.add("accounts", nextArr);
                Files.writeString(dbPath, PRETTY_GSON.toJson(root), StandardCharsets.UTF_8);
            } catch (Exception ignored) {}
        }
        return saved;
    }

    private void parseAccountsArray(JsonObject root, Set<String> seenKeys) {
        if (root == null || !root.has("accounts") || !root.get("accounts").isJsonArray()) return;
        JsonArray arr = root.getAsJsonArray("accounts");
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            String id = obj.has("id") && !obj.get("id").isJsonNull() ? obj.get("id").getAsString() : "";
            String name = obj.has("username") && !obj.get("username").isJsonNull() ? obj.get("username").getAsString() : "";
            String uuid = obj.has("uuid") && !obj.get("uuid").isJsonNull() ? obj.get("uuid").getAsString() : "";
            String type = obj.has("type") && !obj.get("type").isJsonNull() ? obj.get("type").getAsString() : "offline";
            if (obj.has("accessToken") && !obj.get("accessToken").isJsonNull() && !id.isEmpty()) {
                savedTokens.put(id, obj.get("accessToken").getAsString());
            }
            if (!name.isBlank()) {
                String dedup = (!id.isEmpty() ? id : name.trim().toLowerCase());
                if (seenKeys.add(dedup)) {
                    savedAccounts.add(new SavedAccount(id, name.trim(), uuid, type));
                }
            }
        }
    }

    private void deleteSavedAccount(SavedAccount target) {
        if (target == null) return;
        savedAccounts.removeIf(a ->
                (!target.id.isEmpty() && target.id.equals(a.id))
                        || a.username.equalsIgnoreCase(target.username));

        for (Path dbPath : loadedDbPaths) {
            try {
                if (!Files.isRegularFile(dbPath)) continue;
                JsonObject root = JsonParser.parseString(Files.readString(dbPath, StandardCharsets.UTF_8)).getAsJsonObject();
                if (!root.has("accounts") || !root.get("accounts").isJsonArray()) continue;
                JsonArray oldArr = root.getAsJsonArray("accounts");
                JsonArray nextArr = new JsonArray();
                for (JsonElement el : oldArr) {
                    if (!el.isJsonObject()) {
                        nextArr.add(el);
                        continue;
                    }
                    JsonObject obj = el.getAsJsonObject();
                    String id = obj.has("id") && !obj.get("id").isJsonNull() ? obj.get("id").getAsString() : "";
                    String uname = obj.has("username") && !obj.get("username").isJsonNull() ? obj.get("username").getAsString() : "";
                    boolean match = (!target.id.isEmpty() && target.id.equals(id)) || target.username.equalsIgnoreCase(uname);
                    if (!match) nextArr.add(obj);
                }
                root.add("accounts", nextArr);
                Files.writeString(dbPath, PRETTY_GSON.toJson(root), StandardCharsets.UTF_8);
            } catch (Exception ignored) {}
        }

        if (loadedTokensPath != null && !target.id.isEmpty() && Files.isRegularFile(loadedTokensPath)) {
            try {
                JsonObject tokRoot = JsonParser.parseString(Files.readString(loadedTokensPath, StandardCharsets.UTF_8)).getAsJsonObject();
                if (tokRoot.has(target.id)) {
                    tokRoot.remove(target.id);
                    Files.writeString(loadedTokensPath, PRETTY_GSON.toJson(tokRoot), StandardCharsets.UTF_8);
                }
            } catch (Exception ignored) {}
        }

        statusMessage = "Deleted account " + target.username;
        statusColor = 0xFFFB7185;
        init();
    }

    private static void prefetchSkinHead(String username) {
        if (username == null || username.isBlank()) return;
        String key = username.toLowerCase();
        if (HEAD_CACHE.containsKey(key) || HEAD_LOADING.putIfAbsent(key, Boolean.TRUE) != null) return;
        Thread t = new Thread(() -> {
            try {
                String safeKey = key.replaceAll("[^a-z0-9_]", "_");
                // Effective skin for THIS account row: uploaded PNG / saved skin-name
                // override only when the profile metadata was synced for this account;
                // otherwise the account's own skin. Keeps switcher heads in sync with
                // what will actually be worn in single-player and multiplayer.
                String effectiveName = username;
                Path uploadedSkin = null;
                // Per-account skin sync for ALL accounts (launcher writes
                // config/minevex-skins.json + minevex-skin-cache/<lower>.png at
                // launch): uploaded PNG > skinName > own skin — same precedence
                // as the launcher skin viewer / Accounts page heads.
                try {
                    Path mapPath = FabricLoader.getInstance().getConfigDir().resolve("minevex-skins.json");
                    if (Files.isRegularFile(mapPath)) {
                        JsonObject mapRoot = JsonParser.parseString(Files.readString(mapPath, StandardCharsets.UTF_8)).getAsJsonObject();
                        if (mapRoot.has(key) && mapRoot.get(key).isJsonObject()) {
                            JsonObject entry = mapRoot.getAsJsonObject(key);
                            String pngRel = entry.has("png") && entry.get("png").isJsonPrimitive() ? entry.get("png").getAsString() : "";
                            String entryName = entry.has("skinName") && entry.get("skinName").isJsonPrimitive() ? entry.get("skinName").getAsString() : "";
                            if (!pngRel.trim().isEmpty()) {
                                Path pngFile = FabricLoader.getInstance().getConfigDir().resolve(pngRel.trim());
                                if (Files.isRegularFile(pngFile)) uploadedSkin = pngFile;
                            }
                            if (uploadedSkin == null && !entryName.trim().isEmpty()) effectiveName = entryName.trim();
                        }
                    }
                } catch (Throwable ignored) {}
                // Active-account meta (single slot) only when no per-account entry matched.
                if (uploadedSkin == null && username.equals(effectiveName)) {
                try {
                    Path metaPath = FabricLoader.getInstance().getConfigDir().resolve("minevex-skin.json");
                    if (Files.isRegularFile(metaPath)) {
                        JsonObject mroot = JsonParser.parseString(Files.readString(metaPath, StandardCharsets.UTF_8)).getAsJsonObject();
                        String metaUser = mroot.has("username") && mroot.get("username").isJsonPrimitive() ? mroot.get("username").getAsString() : "";
                        if (metaUser.isEmpty() || metaUser.equalsIgnoreCase(username)) {
                            Path up = FabricLoader.getInstance().getConfigDir().resolve("minevex-custom-skin.png");
                            String metaName = mroot.has("skinName") && mroot.get("skinName").isJsonPrimitive() ? mroot.get("skinName").getAsString() : "";
                            if (Files.isRegularFile(up)) uploadedSkin = up;
                            else if (!metaName.trim().isEmpty()) effectiveName = metaName.trim();
                        }
                    }
                } catch (Throwable ignored) {}
                }
                try {
                    Path localSkin = uploadedSkin != null ? uploadedSkin
                            : FabricLoader.getInstance().getConfigDir().resolve("minevex-skin-cache")
                                    .resolve(effectiveName.toLowerCase(Locale.ROOT) + ".png");
                    if (Files.isRegularFile(localSkin)) {
                        try (InputStream in = Files.newInputStream(localSkin)) {
                            NativeImage full = NativeImage.read(in);
                            if (full != null && full.getWidth() >= 64 && full.getHeight() >= 32) {
                                NativeImage head = new NativeImage(16, 16, true);
                                for (int y = 0; y < 8; y++) {
                                    for (int x = 0; x < 8; x++) {
                                        int base = full.getPixel(8 + x, 8 + y);
                                        int hat = full.getPixel(40 + x, 8 + y);
                                        int col = ((hat >>> 24) & 0xFF) > 128 ? hat : base;
                                        head.setPixel(x * 2, y * 2, col);
                                        head.setPixel(x * 2 + 1, y * 2, col);
                                        head.setPixel(x * 2, y * 2 + 1, col);
                                        head.setPixel(x * 2 + 1, y * 2 + 1, col);
                                    }
                                }
                                full.close();
                                Minecraft mc = Minecraft.getInstance();
                                if (mc != null) {
                                    mc.execute(() -> {
                                        try {
                                            Identifier id = Identifier.fromNamespaceAndPath("minevex-client", "dynamic/head_" + safeKey);
                                            mc.getTextureManager().register(id, new DynamicTexture(() -> "mvx_head_" + safeKey, head));
                                            HEAD_CACHE.put(key, id);
                                            HEAD_SIZE.put(key, new int[] { head.getWidth(), head.getHeight() });
                                        } catch (Throwable ignored) {}
                                    });
                                    return;
                                }
                            }
                            if (full != null) full.close();
                        }
                    }
                } catch (Throwable ignored) {}

                String url = "https://mc-heads.net/avatar/" + URLEncoder.encode(effectiveName, StandardCharsets.UTF_8) + "/32";
                HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
                conn.setConnectTimeout(3500);
                conn.setReadTimeout(3500);
                conn.setRequestProperty("User-Agent", "MinevexClient/1.0");
                if (conn.getResponseCode() == 200) {
                    try (InputStream in = conn.getInputStream()) {
                        NativeImage img = NativeImage.read(in);
                        Minecraft mc = Minecraft.getInstance();
                        if (mc != null && img != null) {
                            mc.execute(() -> {
                                try {
                                    Identifier id = Identifier.fromNamespaceAndPath("minevex-client", "dynamic/head_" + safeKey);
                                    mc.getTextureManager().register(id, new DynamicTexture(() -> "mvx_head_" + safeKey, img));
                                    HEAD_CACHE.put(key, id);
                                    HEAD_SIZE.put(key, new int[] { img.getWidth(), img.getHeight() });
                                } catch (Throwable ignored) {}
                            });
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }, "mvx-head-" + key);
        t.setDaemon(true);
        t.start();
    }

    private void applyAccountSwitch(String rawName, String optionalUuid, String accessToken) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.length() < 3 || name.length() > 16 || !name.matches("[A-Za-z0-9_]+")) {
            statusMessage = "Username must be 3-16 letters, numbers, or underscores.";
            statusColor = 0xFFFB7185;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        UUID uuid;
        try {
            if (optionalUuid != null && !optionalUuid.isBlank()) {
                String hex = optionalUuid.replace("-", "");
                if (hex.length() == 32) {
                    optionalUuid = hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16) + "-" + hex.substring(16, 20) + "-" + hex.substring(20);
                }
                uuid = UUID.fromString(optionalUuid);
            } else {
                uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        }

        String tok = (accessToken != null && !accessToken.isBlank()) ? accessToken : "0";
        User nextUser = new User(name, uuid, tok, Optional.empty(), Optional.empty());
        ((MinecraftClientSessionAccessor) mc).minevex$setSession(nextUser);

        statusMessage = "Switched active account to " + name;
        statusColor = 0xFF22C55E;
        if (mc.player != null) {
            MinevexClientMod.sendClientNotice(mc, "Switched account to " + name);
        }
        mc.gui.setScreen(parent);
    }

    private void loginElyByInGame(String login, String password) {
        if (login == null || login.isBlank() || password == null || password.isBlank()) {
            statusMessage = "Enter Ely.by username/email and password.";
            statusColor = 0xFFFB7185;
            return;
        }
        statusMessage = "Signing in with Ely.by...";
        statusColor = 0xFFA1A1AA;
        Thread t = new Thread(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) URI.create("https://authserver.ely.by/auth/authenticate").toURL().openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                conn.setRequestProperty("Content-Type", "application/json");
                JsonObject req = new JsonObject();
                req.addProperty("username", login.trim());
                req.addProperty("password", password);
                req.addProperty("clientToken", "minevex-ingame-" + System.currentTimeMillis());
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(req.toString().getBytes(StandardCharsets.UTF_8));
                }
                int code = conn.getResponseCode();
                InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
                String respStr = is != null ? new String(is.readAllBytes(), StandardCharsets.UTF_8) : "{}";
                JsonObject resp = JsonParser.parseString(respStr).getAsJsonObject();
                Minecraft mc = Minecraft.getInstance();
                if (code >= 200 && code < 300 && resp.has("selectedProfile")) {
                    JsonObject sp = resp.getAsJsonObject("selectedProfile");
                    String uname = sp.get("name").getAsString();
                    String uid = sp.get("id").getAsString();
                    String tok = resp.get("accessToken").getAsString();
                    if (mc != null) mc.execute(() -> {
                        saveAccountToStorage(uname, uid, "elyby", tok);
                        applyAccountSwitch(uname, uid, tok);
                    });
                } else {
                    String err = resp.has("errorMessage") ? resp.get("errorMessage").getAsString() : ("Ely.by error HTTP " + code);
                    if (mc != null) mc.execute(() -> { statusMessage = err; statusColor = 0xFFFB7185; });
                }
            } catch (Exception e) {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null) mc.execute(() -> { statusMessage = "Ely.by failed: " + e.getMessage(); statusColor = 0xFFFB7185; });
            }
        }, "mvx-elyby-auth");
        t.setDaemon(true);
        t.start();
    }

    @Override
    protected void init() {
        this.clearWidgets();
        int cardW = Math.min(392, this.width - 28);
        int cardX = (this.width - cardW) / 2;
        int pageSize = 5;
        int totalPages = Math.max(1, (savedAccounts.size() + pageSize - 1) / pageSize);
        if (profilePage >= totalPages) profilePage = totalPages - 1;
        if (profilePage < 0) profilePage = 0;
        int startIdx = profilePage * pageSize;
        int visibleSaved = Math.min(pageSize, Math.max(0, savedAccounts.size() - startIdx));
        boolean showPager = "profiles".equals(mode) && totalPages > 1;
        int cardH = "profiles".equals(mode) ? Math.max(176, 102 + visibleSaved * 36 + (showPager ? 24 : 0)) : 186;
        int cardY = Math.max(36, (this.height - cardH) / 2);

        int tabY = cardY + 38;
        int tabW = (cardW - 40) / 3;
        this.addRenderableWidget(Button.builder(
                Component.literal("profiles".equals(mode) ? "• Profiles" : "Profiles"),
                b -> { mode = "profiles"; init(); }
        ).bounds(cardX + 16, tabY, tabW, 18).build());
        this.addRenderableWidget(Button.builder(
                Component.literal("offline".equals(mode) ? "• + Offline" : "+ Offline"),
                b -> { mode = "offline"; init(); }
        ).bounds(cardX + 20 + tabW, tabY, tabW, 18).build());
        this.addRenderableWidget(Button.builder(
                Component.literal("elyby".equals(mode) ? "• Ely.by" : "Ely.by"),
                b -> { mode = "elyby"; init(); }
        ).bounds(cardX + 24 + tabW * 2, tabY, tabW, 18).build());

        int bodyY = tabY + 25;
        if ("profiles".equals(mode)) {
            String currentName = (this.minecraft != null && this.minecraft.getUser() != null)
                    ? this.minecraft.getUser().getName() : "";
            int rowX = cardX + 16;
            int rowW = cardW - 32;
            int delW = 28;
            int useW = 46;
            for (int i = 0; i < visibleSaved; i++) {
                SavedAccount acc = savedAccounts.get(startIdx + i);
                boolean isCurrent = acc.username.equalsIgnoreCase(currentName);
                int rowY = bodyY + i * 36;
                int delX = rowX + rowW - delW - 5;
                int useX = delX - useW - 5;

                Button useBtn = Button.builder(
                        Component.literal(isCurrent ? "Active" : "Use"),
                        btn -> applyAccountSwitch(acc.username, acc.uuid, savedTokens.get(acc.id))
                ).bounds(useX, rowY + 7, useW, 18).build();
                useBtn.active = !isCurrent;
                this.addRenderableWidget(useBtn);

                this.addRenderableWidget(Button.builder(
                        Component.literal("×"),
                        btn -> deleteSavedAccount(acc)
                ).bounds(delX, rowY + 7, delW, 18).build());
            }
            if (showPager) {
                int pagerY = bodyY + visibleSaved * 36 + 2;
                Button prevBtn = Button.builder(Component.literal("< Prev"), b -> { profilePage--; init(); })
                        .bounds(rowX, pagerY, 64, 18).build();
                prevBtn.active = profilePage > 0;
                this.addRenderableWidget(prevBtn);
                Button nextBtn = Button.builder(Component.literal("Next >"), b -> { profilePage++; init(); })
                        .bounds(rowX + rowW - 64, pagerY, 64, 18).build();
                nextBtn.active = profilePage < totalPages - 1;
                this.addRenderableWidget(nextBtn);
            }
        } else if ("offline".equals(mode)) {
            this.usernameField = new EditBox(this.font, cardX + 16, bodyY + 6, cardW - 32, 20, Component.literal("Username"));
            this.usernameField.setMaxLength(16);
            this.usernameField.setHint(Component.literal("Offline IGN (3-16 chars)..."));
            this.addRenderableWidget(this.usernameField);
            int halfW = (cardW - 38) / 2;
            this.addRenderableWidget(Button.builder(
                    Component.literal("Add & Save"),
                    btn -> {
                        SavedAccount acc = saveAccountToStorage(this.usernameField.getValue(), null, "offline", "0");
                        if (acc != null) {
                            statusMessage = "Saved offline account " + acc.username;
                            statusColor = 0xFF22C55E;
                            profilePage = 0;
                            mode = "profiles";
                            init();
                        }
                    }
            ).bounds(cardX + 16, bodyY + 32, halfW, 20).build());
            this.addRenderableWidget(Button.builder(
                    Component.literal("Add & Use"),
                    btn -> {
                        SavedAccount acc = saveAccountToStorage(this.usernameField.getValue(), null, "offline", "0");
                        if (acc != null) {
                            applyAccountSwitch(acc.username, acc.uuid, "0");
                        }
                    }
            ).bounds(cardX + 22 + halfW, bodyY + 32, halfW, 20).build());
        } else {
            this.elyLoginField = new EditBox(this.font, cardX + 16, bodyY + 2, cardW - 32, 20, Component.literal("Ely.by Login"));
            this.elyLoginField.setMaxLength(64);
            this.elyLoginField.setHint(Component.literal("Ely.by username or email..."));
            this.addRenderableWidget(this.elyLoginField);

            this.elyPassField = new EditBox(this.font, cardX + 16, bodyY + 26, cardW - 116, 20, Component.literal("Password"));
            this.elyPassField.setMaxLength(64);
            this.elyPassField.setHint(Component.literal("Password..."));
            this.addRenderableWidget(this.elyPassField);

            this.addRenderableWidget(Button.builder(
                    Component.literal("Sign In"),
                    btn -> loginElyByInGame(this.elyLoginField.getValue(), this.elyPassField.getValue())
            ).bounds(cardX + cardW - 94, bodyY + 26, 78, 20).build());
        }

        this.addRenderableWidget(Button.builder(
                Component.literal("Back"),
                btn -> this.onClose()
        ).bounds(cardX + 16, cardY + cardH - 28, cardW - 32, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        ctx.fillGradient(0, 0, this.width, this.height, 0xCC09090B, 0xEE09090B);
        String cur = (this.minecraft != null && this.minecraft.getUser() != null)
                ? this.minecraft.getUser().getName() : "Player";
        MinevexUiDraw.drawTopBar(ctx, this.font, this.width, "Active: " + cur);

        int cardW = Math.min(392, this.width - 28);
        int cardX = (this.width - cardW) / 2;
        int pageSize = 5;
        int totalPages = Math.max(1, (savedAccounts.size() + pageSize - 1) / pageSize);
        int safePage = Math.max(0, Math.min(profilePage, totalPages - 1));
        int startIdx = safePage * pageSize;
        int visibleSaved = Math.min(pageSize, Math.max(0, savedAccounts.size() - startIdx));
        boolean showPager = "profiles".equals(mode) && totalPages > 1;
        int cardH = "profiles".equals(mode) ? Math.max(176, 102 + visibleSaved * 36 + (showPager ? 24 : 0)) : 186;
        int cardY = Math.max(36, (this.height - cardH) / 2);

        MinevexUiDraw.drawGlassCard(ctx, cardX, cardY, cardW, cardH);
        ctx.text(this.font, "Switch Account", cardX + 16, cardY + 12, 0xFFFAFAFA, true);
        ctx.text(this.font, "Current: " + cur + " · Offline / Microsoft / Ely.by", cardX + 16, cardY + 24, 0xFFA1A1AA, true);

        if ("profiles".equals(mode)) {
            int bodyY = cardY + 63;
            int rowX = cardX + 16;
            int rowW = cardW - 32;
            if (visibleSaved == 0) {
                ctx.centeredText(this.font, "No saved profiles yet. Tap + Offline or Ely.by to add one.", this.width / 2, bodyY + 22, 0xFFA1A1AA);
            }
            for (int i = 0; i < visibleSaved; i++) {
                SavedAccount acc = savedAccounts.get(startIdx + i);
                int rowY = bodyY + i * 36;
                // Screenshot-parity row: purple-outlined tile for the active
                // account, 22px synced skin head, bold name, type line below.
                MinevexUiDraw.drawNineSlice(ctx,
                        acc.username.equalsIgnoreCase(cur) ? MinevexUiDraw.CHROME_CARD_ACTIVE : MinevexUiDraw.CHROME_CARD,
                        rowX, rowY, rowW, 32);

                int hx = rowX + 7;
                int hy = rowY + 5;
                Identifier headTex = HEAD_CACHE.get(acc.username.toLowerCase());
                if (headTex != null) {
                    int[] hs = HEAD_SIZE.get(acc.username.toLowerCase());
                    int hw = hs != null ? hs[0] : 16;
                    int hh = hs != null ? hs[1] : 16;
                    ctx.blit(RenderPipelines.GUI_TEXTURED, headTex, hx, hy, 0f, 0f, 22, 22, hw, hh, hw, hh);
                } else {
                    ctx.blit(RenderPipelines.GUI_TEXTURED, STEVE_SKIN, hx, hy, 8f, 8f, 22, 22, 8, 8, 64, 64);
                    ctx.blit(RenderPipelines.GUI_TEXTURED, STEVE_SKIN, hx, hy, 40f, 8f, 22, 22, 8, 8, 64, 64);
                }

                String typeLabel = "microsoft".equals(acc.type) ? "Microsoft" : ("elyby".equals(acc.type) ? "Ely.by" : "Offline Mode");
                int maxNameW = Math.max(60, rowW - 140);
                String dispName = this.font.plainSubstrByWidth(acc.username, maxNameW);
                ctx.text(this.font, dispName, rowX + 36, rowY + 6, 0xFFFAFAFA, true);
                ctx.text(this.font, typeLabel, rowX + 36, rowY + 18, 0xFF94A3B8, true);
            }
        }

        super.extractRenderState(ctx, mouseX, mouseY, delta);

        if (!statusMessage.isEmpty()) {
            ctx.centeredText(this.font, statusMessage, this.width / 2, cardY + cardH + 8, statusColor);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }
}
