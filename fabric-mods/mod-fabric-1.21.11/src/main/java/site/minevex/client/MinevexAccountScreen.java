package site.minevex.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.session.Session;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Upgraded In-Game Account Switcher:
 * - Lists saved launcher profiles (PC & Mobile) with IGN, Skin Head avatar, and account type (Microsoft, Ely.by, Offline).
 * - Supports instant profile switching AND in-game Offline or Ely.by sign-in.
 */
public class MinevexAccountScreen extends Screen {
    private static final Map<String, Identifier> HEAD_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> HEAD_LOADING = new ConcurrentHashMap<>();

    private final Screen parent;
    private String mode = "profiles"; // "profiles" | "offline" | "elyby"
    private TextFieldWidget usernameField;
    private TextFieldWidget elyLoginField;
    private TextFieldWidget elyPassField;
    private String statusMessage = "";
    private int statusColor = 0xFFA1A1AA;
    private final List<SavedAccount> savedAccounts = new ArrayList<>();
    private final Map<String, String> savedTokens = new HashMap<>();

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
        super(Text.literal("Switch Account"));
        this.parent = parent;
        loadSavedLauncherAccounts();
    }

    private void loadSavedLauncherAccounts() {
        savedAccounts.clear();
        savedTokens.clear();
        // 1. PC Launcher DB (%APPDATA%/minevex-client/minevex-db.json + ms_tokens.json)
        try {
            String appData = System.getenv("APPDATA");
            if (appData != null && !appData.isEmpty()) {
                Path tokPath = Path.of(appData, "minevex-client", "ms_tokens.json");
                if (Files.exists(tokPath)) {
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
                Path dbPath = Path.of(appData, "minevex-client", "minevex-db.json");
                if (Files.exists(dbPath)) {
                    parseAccountsArray(JsonParser.parseString(Files.readString(dbPath, StandardCharsets.UTF_8)).getAsJsonObject());
                }
            }
        } catch (Exception ignored) {}

        // 2. Mobile Launcher State (minevex_launcher_state.json in parent files dir)
        if (savedAccounts.isEmpty()) {
            try {
                Path home = Path.of(System.getProperty("user.home", "."));
                Path[] candidates = new Path[] {
                    home.resolve("minevex_launcher_state.json"),
                    home.getParent() != null ? home.getParent().resolve("minevex_launcher_state.json") : home,
                    home.getParent() != null && home.getParent().getParent() != null
                        ? home.getParent().getParent().resolve("minevex_launcher_state.json") : home,
                };
                for (Path cand : candidates) {
                    if (cand != null && Files.isRegularFile(cand)) {
                        parseAccountsArray(JsonParser.parseString(Files.readString(cand, StandardCharsets.UTF_8)).getAsJsonObject());
                        if (!savedAccounts.isEmpty()) break;
                    }
                }
            } catch (Exception ignored) {}
        }

        for (SavedAccount a : savedAccounts) {
            prefetchSkinHead(a.username);
        }
    }

    private void parseAccountsArray(JsonObject root) {
        if (root == null || !root.has("accounts") || !root.get("accounts").isJsonArray()) return;
        JsonArray arr = root.getAsJsonArray("accounts");
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            String id = obj.has("id") ? obj.get("id").getAsString() : "";
            String name = obj.has("username") ? obj.get("username").getAsString() : "";
            String uuid = obj.has("uuid") ? obj.get("uuid").getAsString() : "";
            String type = obj.has("type") ? obj.get("type").getAsString() : "offline";
            if (obj.has("accessToken") && !id.isEmpty()) {
                savedTokens.put(id, obj.get("accessToken").getAsString());
            }
            if (!name.isBlank()) {
                savedAccounts.add(new SavedAccount(id, name.trim(), uuid, type));
            }
        }
    }

    private static void prefetchSkinHead(String username) {
        if (username == null || username.isBlank()) return;
        String key = username.toLowerCase();
        if (HEAD_CACHE.containsKey(key) || HEAD_LOADING.putIfAbsent(key, Boolean.TRUE) != null) return;
        Thread t = new Thread(() -> {
            try {
                String url = "https://mc-heads.net/avatar/" + URLEncoder.encode(username, StandardCharsets.UTF_8) + "/16";
                HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
                conn.setConnectTimeout(3500);
                conn.setReadTimeout(3500);
                conn.setRequestProperty("User-Agent", "MinevexClient/1.0");
                if (conn.getResponseCode() == 200) {
                    try (InputStream in = conn.getInputStream()) {
                        NativeImage img = NativeImage.read(in);
                        MinecraftClient mc = MinecraftClient.getInstance();
                        if (mc != null && img != null) {
                            mc.execute(() -> {
                                try {
                                    Identifier id = Identifier.of("minevex-client", "dynamic/head_" + key.replaceAll("[^a-z0-9_]", "_"));
                                    mc.getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "mvx_head_" + key, img));
                                    HEAD_CACHE.put(key, id);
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
        MinecraftClient mc = MinecraftClient.getInstance();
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
        Session nextSession = new Session(name, uuid, tok, Optional.empty(), Optional.empty());
        ((MinecraftClientSessionAccessor) mc).minevex$setSession(nextSession);

        statusMessage = "Switched active account to " + name;
        statusColor = 0xFF22C55E;
        if (mc.player != null) {
            MinevexClientMod.sendClientNotice(mc, "Switched account to " + name);
        }
        mc.setScreen(parent);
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
                MinecraftClient mc = MinecraftClient.getInstance();
                if (code >= 200 && code < 300 && resp.has("selectedProfile")) {
                    JsonObject sp = resp.getAsJsonObject("selectedProfile");
                    String uname = sp.get("name").getAsString();
                    String uid = sp.get("id").getAsString();
                    String tok = resp.get("accessToken").getAsString();
                    if (mc != null) mc.execute(() -> applyAccountSwitch(uname, uid, tok));
                } else {
                    String err = resp.has("errorMessage") ? resp.get("errorMessage").getAsString() : ("Ely.by error HTTP " + code);
                    if (mc != null) mc.execute(() -> { statusMessage = err; statusColor = 0xFFFB7185; });
                }
            } catch (Exception e) {
                MinecraftClient mc = MinecraftClient.getInstance();
                if (mc != null) mc.execute(() -> { statusMessage = "Ely.by failed: " + e.getMessage(); statusColor = 0xFFFB7185; });
            }
        }, "mvx-elyby-auth");
        t.setDaemon(true);
        t.start();
    }

    @Override
    protected void init() {
        this.clearChildren();
        int cardW = Math.min(368, this.width - 32);
        int cardX = (this.width - cardW) / 2;
        int visibleSaved = Math.min(5, savedAccounts.size());
        int cardH = "profiles".equals(mode) ? Math.max(166, 98 + visibleSaved * 26) : 172;
        int cardY = Math.max(38, (this.height - cardH) / 2);

        // Mode Tabs: [Profiles] [Offline] [Ely.by]
        int tabY = cardY + 38;
        int tabW = (cardW - 40) / 3;
        this.addDrawableChild(ButtonWidget.builder(
                Text.literal("profiles".equals(mode) ? "• Profiles" : "Profiles"),
                b -> { mode = "profiles"; init(); }
        ).dimensions(cardX + 16, tabY, tabW, 18).build());
        this.addDrawableChild(ButtonWidget.builder(
                Text.literal("offline".equals(mode) ? "• Offline" : "Offline"),
                b -> { mode = "offline"; init(); }
        ).dimensions(cardX + 20 + tabW, tabY, tabW, 18).build());
        this.addDrawableChild(ButtonWidget.builder(
                Text.literal("elyby".equals(mode) ? "• Ely.by" : "Ely.by"),
                b -> { mode = "elyby"; init(); }
        ).dimensions(cardX + 24 + tabW * 2, tabY, tabW, 18).build());

        int bodyY = tabY + 26;
        if ("profiles".equals(mode)) {
            String currentName = (this.client != null && this.client.getSession() != null)
                    ? this.client.getSession().getUsername() : "";
            for (int i = 0; i < visibleSaved; i++) {
                SavedAccount acc = savedAccounts.get(i);
                boolean isCurrent = acc.username.equalsIgnoreCase(currentName);
                String typeTag = "microsoft".equals(acc.type) ? "Microsoft" : ("elyby".equals(acc.type) ? "Ely.by" : "Offline");
                String label = "      " + acc.username + "  [" + typeTag + "]" + (isCurrent ? "  ✓" : "");
                this.addDrawableChild(ButtonWidget.builder(
                        Text.literal(label),
                        btn -> applyAccountSwitch(acc.username, acc.uuid, savedTokens.get(acc.id))
                ).dimensions(cardX + 16, bodyY + i * 26, cardW - 32, 22).build());
            }
        } else if ("offline".equals(mode)) {
            int btnW = 78;
            this.usernameField = new TextFieldWidget(this.textRenderer, cardX + 16, bodyY + 12, cardW - 38 - btnW, 20, Text.literal("Username"));
            this.usernameField.setMaxLength(16);
            this.usernameField.setPlaceholder(Text.literal("Offline IGN (3-16 chars)..."));
            this.addDrawableChild(this.usernameField);
            this.addDrawableChild(ButtonWidget.builder(
                    Text.literal("Switch"),
                    btn -> applyAccountSwitch(this.usernameField.getText(), null, "0")
            ).dimensions(cardX + cardW - 16 - btnW, bodyY + 12, btnW, 20).build());
        } else {
            this.elyLoginField = new TextFieldWidget(this.textRenderer, cardX + 16, bodyY + 2, cardW - 32, 20, Text.literal("Ely.by Login"));
            this.elyLoginField.setMaxLength(64);
            this.elyLoginField.setPlaceholder(Text.literal("Ely.by username or email..."));
            this.addDrawableChild(this.elyLoginField);

            this.elyPassField = new TextFieldWidget(this.textRenderer, cardX + 16, bodyY + 26, cardW - 116, 20, Text.literal("Password"));
            this.elyPassField.setMaxLength(64);
            this.elyPassField.setPlaceholder(Text.literal("Password..."));
            this.addDrawableChild(this.elyPassField);

            this.addDrawableChild(ButtonWidget.builder(
                    Text.literal("Sign In"),
                    btn -> loginElyByInGame(this.elyLoginField.getText(), this.elyPassField.getText())
            ).dimensions(cardX + cardW - 94, bodyY + 26, 78, 20).build());
        }

        this.addDrawableChild(ButtonWidget.builder(
                Text.literal("Back"),
                btn -> this.close()
        ).dimensions(cardX + 16, cardY + cardH - 28, cardW - 32, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fillGradient(0, 0, this.width, this.height, 0xCC09090B, 0xEE09090B);
        String cur = (this.client != null && this.client.getSession() != null)
                ? this.client.getSession().getUsername() : "Player";
        MinevexUiDraw.drawTopBar(ctx, this.textRenderer, this.width, "Active: " + cur);

        int cardW = Math.min(368, this.width - 32);
        int cardX = (this.width - cardW) / 2;
        int visibleSaved = Math.min(5, savedAccounts.size());
        int cardH = "profiles".equals(mode) ? Math.max(166, 98 + visibleSaved * 26) : 172;
        int cardY = Math.max(38, (this.height - cardH) / 2);

        MinevexUiDraw.drawGlassCard(ctx, cardX, cardY, cardW, cardH);
        ctx.drawTextWithShadow(this.textRenderer, "Switch Account", cardX + 16, cardY + 12, 0xFFFAFAFA);
        ctx.drawTextWithShadow(this.textRenderer, "Current: " + cur + " · Offline / Microsoft / Ely.by", cardX + 16, cardY + 24, 0xFFA1A1AA);

        super.render(ctx, mouseX, mouseY, delta);

        // Draw 16x16 Skin Head icons on top of each profile row button!
        if ("profiles".equals(mode)) {
            int bodyY = cardY + 64;
            if (visibleSaved == 0) {
                ctx.drawCenteredTextWithShadow(this.textRenderer, "No saved profiles found. Use Offline or Ely.by tab.", this.width / 2, bodyY + 18, 0xFFA1A1AA);
            }
            for (int i = 0; i < visibleSaved; i++) {
                SavedAccount acc = savedAccounts.get(i);
                int hx = cardX + 20;
                int hy = bodyY + i * 26 + 3;
                Identifier headTex = HEAD_CACHE.get(acc.username.toLowerCase());
                if (headTex != null) {
                    ctx.drawTexture(RenderPipelines.GUI_TEXTURED, headTex, hx, hy, 0f, 0f, 16, 16, 16, 16);
                } else {
                    int accent = "microsoft".equals(acc.type) ? 0xFF22C55E : ("elyby".equals(acc.type) ? 0xFF10B981 : 0xFF8B5CF6);
                    ctx.fill(hx, hy, hx + 16, hy + 16, accent);
                    ctx.fill(hx + 3, hy + 5, hx + 6, hy + 8, 0xFF09090B);
                    ctx.fill(hx + 10, hy + 5, hx + 13, hy + 8, 0xFF09090B);
                }
            }
        }

        if (!statusMessage.isEmpty()) {
            ctx.drawCenteredTextWithShadow(this.textRenderer, statusMessage, this.width / 2, cardY + cardH + 8, statusColor);
        }
    }

    @Override
    public void close() {
        if (this.client != null) {
            this.client.setScreen(parent);
        }
    }
}
