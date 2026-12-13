package site.minevex.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public class MinevexHudConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("minevex-hud.json");

    public static class HudModule {
        public String id;
        public String label;
        public boolean enabled;
        public float x; // percentage 0..100
        public float y; // percentage 0..100
        public int color;
        public float scale = 1.0f;
        /** Launcher HUD editor styling. Defaults keep the in-game look of older configs. */
        public float opacity = 1.0f;
        public int bgColor; // 0 = transparent / no custom box
        public boolean boxed;

        public HudModule(String id, String label, boolean enabled, float x, float y, int color) {
            this(id, label, enabled, x, y, color, 1.0f);
        }

        public HudModule(String id, String label, boolean enabled, float x, float y, int color, float scale) {
            this.id = id;
            this.label = label;
            this.enabled = enabled;
            this.x = x;
            this.y = y;
            this.color = color;
            this.scale = clampScale(scale);
        }
    }

    /**
     * Per-tool tuning, persisted in its own root "toolSettings" JSON object.
     * Each field is edited from that tool's own right-click settings panel.
     */
    public static class ToolSettings {
        public int hitboxMaxDistance = 0; // 0 = unlimited
        public float freelookSensitivity = 1.0F;
        public float fullbrightStrength = 1.0F;
        public boolean sprintShowChip = true;
        public int potionsMaxRows = 8;
        public boolean stopwatchShowHours = false;
        public boolean sessionShowDistance = true;
        public int crosshairLength = 7;
        public boolean inventoryShowCount = true;
        public boolean fpsShowLabel = true;
        public int cpsWindowMs = 1000;
        public boolean serverShowPing = true;
        public boolean coordsShowFacing = true;
        public boolean keystrokesShowMouse = true;
        public boolean armorShowDurability = true;
        public float menuBackgroundOpacity = 1.0F;

        public void clamp() {
            hitboxMaxDistance = clampInt(hitboxMaxDistance, 0, 256);
            freelookSensitivity = clampFloat(freelookSensitivity, 0.1F, 5.0F, 1.0F);
            fullbrightStrength = clampFloat(fullbrightStrength, 0.0F, 1.0F, 1.0F);
            potionsMaxRows = clampInt(potionsMaxRows, 1, 12);
            crosshairLength = clampInt(crosshairLength, 2, 12);
            cpsWindowMs = clampInt(cpsWindowMs, 250, 5000);
            menuBackgroundOpacity = clampFloat(menuBackgroundOpacity, 0.0F, 1.0F, 1.0F);
        }

        private static int clampInt(int value, int min, int max) {
            return Math.max(min, Math.min(max, value));
        }

        private static float clampFloat(float value, float min, float max, float fallback) {
            if (Float.isNaN(value)) return fallback;
            return Math.max(min, Math.min(max, value));
        }
    }

    public final Map<String, HudModule> modules = new LinkedHashMap<>();
    public ToolSettings toolSettings = new ToolSettings();
    public boolean toggleSprint = false;
    public boolean fullbright = false;
    public boolean unfocusedFpsThrottle = false;

    // In-game Minevex Client Settings (toggleable anytime from Settings screen)
    public boolean minevexBackground = true;
    public boolean minevexGuiTheme = true;
    public boolean inventoryTheme = true;
    public boolean customTitleScreen = true;
    public boolean inventoryShowArmor = true;
    public boolean inventoryShowDurabilityNumbers = true;

    // Tools added in the Minevex Tools screen. All start OFF so new installs never lag.
    public boolean hitboxes = false;
    public boolean freelook = false;
    /** Freelook key mode: false = toggle, true = hold to use, release auto-off. */
    public boolean freelookHold = false;
    public boolean zoom = false;
    // Zoom tool tuning. Runtime animation state is intentionally NOT stored here.
    public float zoomFov = 30.0F;
    public int zoomDurationMs = 250;
    public boolean showCrosshair = false;
    public boolean sessionStats = false;
    public boolean potions = false;
    public boolean stopwatch = false;
    // Toggleable performance & cosmetic options (all start OFF by default)
    public boolean rustNativeBoost = false;
    public boolean dynamicFps = false;
    public boolean lowFire = false;
    public boolean noHurtCam = false;
    public boolean reduceParticles = false;
    public boolean noViewBob = false;
    public boolean autoMemoryTrim = false;
    public boolean toggleSneak = false;
    public boolean lowShield = false;
    public boolean noPumpkinBlur = false;
    public boolean cleanOverlays = false;
    public boolean noFog = false;
    /** Mouse speed multiplier percent, clamped 1-300. 100 = normal vanilla speed. */
    public int mouseSpeedPct = 100;
    public boolean noWeather = false;
    public boolean noClouds = false;
    public boolean noBlockParticles = false;
    public boolean clientTabBadge = true;
    public boolean discordRpc = true;
    public boolean hitboxEyeLevel = true;
    public boolean hitboxLookVector = true;
    public String equippedCape = "none";
    public String equippedAura = "none";
    public String equippedTag = "none";
    public String customSkinName = "";
    public boolean showOtherPlayersCosmetics = true;

    public MinevexHudConfig() {
        resetDefaults();
    }

    public void resetDefaults() {
        modules.clear();
        add("fps", "FPS Counter", false, 1.5f, 2.0f, 0xFFF8FAFC);
        add("cps", "CPS Counter", false, 1.5f, 8.0f, 0xFFF8FAFC);
        add("server", "Server IP & Ping", false, 1.5f, 14.0f, 0xFFF8FAFC);
        add("coords", "Coordinates", false, 1.5f, 22.0f, 0xFFF8FAFC);
        add("keystrokes", "Keystrokes", false, 84.0f, 2.0f, 0xFFCBD5E1);
        add("armor", "Armor HUD", false, 84.0f, 74.0f, 0xFFF8FAFC);
        add("inventory", "Inventory Viewer", false, 1.5f, 52.0f, 0xFFF8FAFC, 0.75f);
        add("toggle-sprint", "Toggle Sprint", false, 1.5f, 92.0f, 0xFFF8FAFC);
        add("potions", "Potion Status", false, 24.0f, 2.0f, 0xFFF8FAFC);
        add("stopwatch", "Stopwatch", false, 24.0f, 16.0f, 0xFFF8FAFC);
        add("session-stats", "Session Stats", false, 24.0f, 28.0f, 0xFFF8FAFC);
        add("crosshair", "Crosshair", false, 49.0f, 49.0f, 0xFFF8FAFC);
        add("health-indicator", "Health Indicator", false, 38.0f, 74.0f, 0xFF34D399);
        add("reach", "Reach Display", false, 38.0f, 86.0f, 0xFFFBBF24);
        add("combo", "Combo Counter", false, 56.0f, 86.0f, 0xFFFB7185);
        add("totems", "Totem Counter", false, 84.0f, 56.0f, 0xFFFBBF24);
        add("compass", "Compass", false, 40.0f, 2.0f, 0xFF38BDF8);
        add("arrows", "Arrow Counter", false, 84.0f, 44.0f, 0xFFE2E8F0);
        add("pearls", "Pearl & Gap HUD", false, 84.0f, 32.0f, 0xFFA855F7);
        add("speed", "Speedometer", false, 1.5f, 30.0f, 0xFF38BDF8);
        add("ram", "Memory Usage", false, 1.5f, 38.0f, 0xFF34D399);
        add("attack-cooldown", "Attack Charge", false, 44.0f, 54.0f, 0xFF34D399);
        add("crystals", "Crystal PvP HUD", false, 84.0f, 20.0f, 0xFFC084FC);
        add("biome", "Biome Display", false, 1.5f, 46.0f, 0xFF38BDF8);
        add("clock", "Real-Time Clock", false, 84.0f, 92.0f, 0xFFA855F7);
        add("nether-coords", "Nether Coords", false, 1.5f, 26.0f, 0xFFFB7185);
    }

    public void resetClientSettings() {
        this.minevexBackground = true;
        this.minevexGuiTheme = true;
        this.inventoryTheme = true;
        this.customTitleScreen = true;
        this.inventoryShowArmor = true;
        this.inventoryShowDurabilityNumbers = true;
        this.toggleSprint = false;
        this.fullbright = false;
        this.hitboxes = false;
        this.freelook = false;
        this.freelookHold = false;
        this.zoom = false;
        this.zoomFov = 30.0F;
        this.zoomDurationMs = 250;
        this.showCrosshair = false;
        this.sessionStats = false;
        this.potions = false;
        this.stopwatch = false;
        this.lowFire = false;
        this.noHurtCam = false;
        this.reduceParticles = false;
        this.noViewBob = false;
        this.autoMemoryTrim = false;
        this.toggleSneak = false;
        this.lowShield = false;
        this.noPumpkinBlur = false;
        this.cleanOverlays = false;
        this.noFog = false;
        this.mouseSpeedPct = 100;
        this.noWeather = false;
        this.noClouds = false;
        this.noBlockParticles = false;
        this.toolSettings = new ToolSettings();
        HudModule inv = modules.get("inventory");
        if (inv != null) inv.scale = 0.75f;
    }

    private void add(String id, String label, boolean enabled, float x, float y, int color) {
        add(id, label, enabled, x, y, color, 1.0f);
    }

    private void add(String id, String label, boolean enabled, float x, float y, int color, float scale) {
        modules.put(id, new HudModule(id, label, enabled, x, y, color, scale));
    }

    private static float clampScale(float value) {
        if (Float.isNaN(value)) return 1.0f;
        return Math.max(0.5f, Math.min(2.0f, value));
    }

    private static boolean readBool(JsonObject obj, String key, boolean fallback) {
        try {
            JsonElement el = obj.get(key);
            return el != null && el.isJsonPrimitive() ? el.getAsBoolean() : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static float readFloat(JsonObject obj, String key, float fallback) {
        try {
            JsonElement el = obj.get(key);
            return el != null && el.isJsonPrimitive() ? el.getAsFloat() : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static int readInt(JsonObject obj, String key, int fallback) {
        try {
            JsonElement el = obj.get(key);
            return el != null && el.isJsonPrimitive() ? el.getAsInt() : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    /**
     * Reads a launcher HUD editor color. Accepts #RRGGBB, #AARRGGBB and numeric
     * ARGB. "transparent" (and malformed values) resolve to 0 for backgrounds.
     */
    private static int readColor(JsonObject obj, String key, int fallback) {
        try {
            JsonElement el = obj.get(key);
            if (el == null || !el.isJsonPrimitive()) return fallback;
            if (el.getAsJsonPrimitive().isNumber()) return el.getAsInt();
            String s = el.getAsString().trim();
            if (s.startsWith("#")) s = s.substring(1);
            if (s.isEmpty() || s.equalsIgnoreCase("transparent")) return 0;
            if (s.length() == 6) return 0xFF000000 | Integer.parseUnsignedInt(s, 16);
            if (s.length() == 8) return Integer.parseUnsignedInt(s, 16);
        } catch (Exception ignored) {
            // Fall through to the caller's default.
        }
        return fallback;
    }

    private static String hexColor(int argb) {
        return String.format(java.util.Locale.ROOT, "#%06X", argb & 0xFFFFFF);
    }

    private static float hudOpacity(float value) {
        if (Float.isNaN(value)) return 1.0f;
        return Math.max(0.25f, Math.min(1.0f, value));
    }

    /** Keeps module flags and their matching HUD chip state in sync when loading older configs. */
    public void syncToolFlags() {
        sync("potions", potions);
        sync("stopwatch", stopwatch);
        sync("session-stats", sessionStats);
        sync("crosshair", showCrosshair);
    }

    private void sync(String id, boolean enabled) {
        HudModule m = modules.get(id);
        if (m != null && enabled) m.enabled = true;
    }

    public void setModuleEnabled(String id, boolean enabled) {
        HudModule m = modules.get(id);
        if (m == null) return;
        m.enabled = enabled;
        switch (id) {
            case "potions" -> this.potions = enabled;
            case "stopwatch" -> this.stopwatch = enabled;
            case "session-stats" -> this.sessionStats = enabled;
            case "crosshair" -> this.showCrosshair = enabled;
            case "toggle-sprint" -> this.toggleSprint = enabled;
            case "inventory" -> {
                // Intentionally no theme flag here, the viewer has its own settings.
            }
            default -> {
            }
        }
    }

    public void load() {
        if (!Files.exists(CONFIG_PATH)) {
            save();
            return;
        }
        try {
            String raw = Files.readString(CONFIG_PATH);
            JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
            // Older configs may predate the coordinates module. Make sure it exists so
            // the tools card can toggle it; a saved enabled state is read back below.
            if (!modules.containsKey("coords")) {
                add("coords", "Coordinates", true, 1.5f, 22.0f, 0xFFF8FAFC);
            }
            if (root.has("modules") && root.get("modules").isJsonArray()) {
                JsonArray arr = root.getAsJsonArray("modules");
                boolean sawExplicitServer = false;
                for (JsonElement el : arr) {
                    if (el.isJsonObject() && el.getAsJsonObject().has("id")
                            && "server".equals(el.getAsJsonObject().get("id").getAsString())) {
                        sawExplicitServer = true;
                        break;
                    }
                }
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) continue;
                    JsonObject obj = el.getAsJsonObject();
                    String id = obj.has("id") ? obj.get("id").getAsString() : "";
                    if (id.equals("ping")) {
                        if (sawExplicitServer) continue;
                        id = "server";
                    }
                    HudModule m = modules.get(id);
                    if (m != null) {
                        m.enabled = readBool(obj, "enabled", m.enabled);
                        m.x = Math.max(0f, Math.min(95f, readFloat(obj, "x", m.x)));
                        m.y = Math.max(0f, Math.min(95f, readFloat(obj, "y", m.y)));
                        m.scale = clampScale(readFloat(obj, "scale", m.scale));
                        m.color = readColor(obj, "color", m.color);
                        if (m.color == 0) m.color = 0xFFF8FAFC; // invisible text is never useful
                        m.opacity = hudOpacity(readFloat(obj, "opacity", m.opacity));
                        int bg = readColor(obj, "bgColor", m.bgColor);
                        m.bgColor = bg;
                        // A launcher-picked background implies a box unless boxed is explicit.
                        m.boxed = readBool(obj, "boxed", obj.has("bgColor") && bg != 0);
                    }
                    if (id.equals("fullbright")) {
                        this.fullbright = readBool(obj, "enabled", this.fullbright);
                    }
                    if (id.equals("toggle-sprint")) {
                        this.toggleSprint = readBool(obj, "enabled", this.toggleSprint);
                    }
                }
            } else if (root.has("modules") && root.get("modules").isJsonObject()) {
                // Legacy Mobile HUD Studio object-map format support
                JsonObject map = root.getAsJsonObject("modules");
                for (Map.Entry<String, JsonElement> entry : map.entrySet()) {
                    if (!entry.getValue().isJsonObject()) continue;
                    JsonObject obj = entry.getValue().getAsJsonObject();
                    String id = entry.getKey();
                    if ("ping".equals(id)) id = "server";
                    if ("potion-hud".equals(id)) id = "potions";
                    HudModule m = modules.get(id);
                    if (m != null) {
                        m.enabled = readBool(obj, "enabled", m.enabled);
                        m.x = Math.max(0f, Math.min(95f, readFloat(obj, "x", m.x)));
                        m.y = Math.max(0f, Math.min(95f, readFloat(obj, "y", m.y)));
                        m.scale = clampScale(readFloat(obj, "scale", m.scale));
                        m.color = readColor(obj, "color", m.color);
                        if (m.color == 0) m.color = 0xFFF8FAFC;
                        m.opacity = hudOpacity(readFloat(obj, "opacity", m.opacity));
                        int bg = readColor(obj, "bgColor", m.bgColor);
                        m.bgColor = bg;
                        m.boxed = readBool(obj, "boxed", obj.has("bgColor") && bg != 0);
                    }
                    if ("fullbright".equals(id)) this.fullbright = readBool(obj, "enabled", this.fullbright);
                    if ("toggle-sprint".equals(id)) this.toggleSprint = readBool(obj, "enabled", this.toggleSprint);
                    if ("zoom".equals(id)) this.zoom = readBool(obj, "enabled", this.zoom);
                    if ("freelook".equals(id)) this.freelook = readBool(obj, "enabled", this.freelook);
                }
            }
            // Fallback for root-level flags saved by older launcher versions
            if (root.has("fullbright") && !root.has("settings")) {
                this.fullbright = readBool(root, "fullbright", this.fullbright);
            }
            if (root.has("toggleSprint") && !root.has("settings")) {
                this.toggleSprint = readBool(root, "toggleSprint", this.toggleSprint);
            }
            if (root.has("settings") && root.get("settings").isJsonObject()) {
                JsonObject st = root.getAsJsonObject("settings");
                this.minevexBackground = readBool(st, "minevexBackground", this.minevexBackground);
                this.minevexGuiTheme = readBool(st, "minevexGuiTheme", this.minevexGuiTheme);
                this.inventoryTheme = readBool(st, "inventoryTheme", this.inventoryTheme);
                this.customTitleScreen = readBool(st, "customTitleScreen", this.customTitleScreen);
                this.inventoryShowArmor = readBool(st, "inventoryShowArmor", this.inventoryShowArmor);
                this.inventoryShowDurabilityNumbers = readBool(st, "inventoryShowDurabilityNumbers", this.inventoryShowDurabilityNumbers);
                this.toggleSprint = readBool(st, "toggleSprint", this.toggleSprint);
                this.fullbright = readBool(st, "fullbright", this.fullbright);
                this.hitboxes = readBool(st, "hitboxes", this.hitboxes);
                this.freelook = readBool(st, "freelook", this.freelook);
                this.freelookHold = readBool(st, "freelookHold", this.freelookHold);
                this.zoom = readBool(st, "zoom", this.zoom);
                float fov = readFloat(st, "zoomFov", this.zoomFov);
                this.zoomFov = Float.isNaN(fov) ? 30.0F : Math.max(10.0F, Math.min(90.0F, fov));
                this.zoomDurationMs = Math.max(0, Math.min(1000, readInt(st, "zoomDurationMs", this.zoomDurationMs)));
                this.showCrosshair = readBool(st, "showCrosshair", this.showCrosshair);
                this.sessionStats = readBool(st, "sessionStats", this.sessionStats);
                this.potions = readBool(st, "potions", this.potions);
                this.stopwatch = readBool(st, "stopwatch", this.stopwatch);
                this.rustNativeBoost = readBool(st, "rustNativeBoost", this.rustNativeBoost);
                this.dynamicFps = readBool(st, "dynamicFps", this.dynamicFps);
                this.lowFire = readBool(st, "lowFire", this.lowFire);
                this.noHurtCam = readBool(st, "noHurtCam", this.noHurtCam);
                this.reduceParticles = readBool(st, "reduceParticles", this.reduceParticles);
                this.noViewBob = readBool(st, "noViewBob", this.noViewBob);
                this.autoMemoryTrim = readBool(st, "autoMemoryTrim", this.autoMemoryTrim);
                this.toggleSneak = readBool(st, "toggleSneak", this.toggleSneak);
                this.lowShield = readBool(st, "lowShield", this.lowShield);
                this.noPumpkinBlur = readBool(st, "noPumpkinBlur", this.noPumpkinBlur);
                this.cleanOverlays = readBool(st, "cleanOverlays", this.cleanOverlays);
                this.noFog = readBool(st, "noFog", this.noFog);
                this.noWeather = readBool(st, "noWeather", this.noWeather);
                this.noClouds = readBool(st, "noClouds", this.noClouds);
                this.mouseSpeedPct = Math.max(1, Math.min(300, readInt(st, "mouseSpeedPct", this.mouseSpeedPct)));
                this.noBlockParticles = readBool(st, "noBlockParticles", this.noBlockParticles);
                this.clientTabBadge = readBool(st, "clientTabBadge", this.clientTabBadge);
                this.discordRpc = readBool(st, "discordRpc", this.discordRpc);
                this.hitboxEyeLevel = readBool(st, "hitboxEyeLevel", this.hitboxEyeLevel);
                this.hitboxLookVector = readBool(st, "hitboxLookVector", this.hitboxLookVector);
                if (st.has("equippedCape")) this.equippedCape = st.get("equippedCape").getAsString();
                if (st.has("showOtherPlayersCosmetics")) this.showOtherPlayersCosmetics = st.get("showOtherPlayersCosmetics").getAsBoolean();
                if (st.has("equippedAura")) this.equippedAura = st.get("equippedAura").getAsString();
                if (st.has("equippedTag")) this.equippedTag = st.get("equippedTag").getAsString();
                if (st.has("customSkinName")) this.customSkinName = st.get("customSkinName").getAsString();
            }
            if (root.has("toolSettings") && root.get("toolSettings").isJsonObject()) {
                JsonObject ts = root.getAsJsonObject("toolSettings");
                ToolSettings t = this.toolSettings;
                t.hitboxMaxDistance = readInt(ts, "hitboxMaxDistance", t.hitboxMaxDistance);
                t.freelookSensitivity = readFloat(ts, "freelookSensitivity", t.freelookSensitivity);
                t.fullbrightStrength = readFloat(ts, "fullbrightStrength", t.fullbrightStrength);
                t.sprintShowChip = readBool(ts, "sprintShowChip", t.sprintShowChip);
                t.potionsMaxRows = readInt(ts, "potionsMaxRows", t.potionsMaxRows);
                t.stopwatchShowHours = readBool(ts, "stopwatchShowHours", t.stopwatchShowHours);
                t.sessionShowDistance = readBool(ts, "sessionShowDistance", t.sessionShowDistance);
                t.crosshairLength = readInt(ts, "crosshairLength", t.crosshairLength);
                t.inventoryShowCount = readBool(ts, "inventoryShowCount", t.inventoryShowCount);
                t.fpsShowLabel = readBool(ts, "fpsShowLabel", t.fpsShowLabel);
                t.cpsWindowMs = readInt(ts, "cpsWindowMs", t.cpsWindowMs);
                t.serverShowPing = readBool(ts, "serverShowPing", t.serverShowPing);
                t.coordsShowFacing = readBool(ts, "coordsShowFacing", t.coordsShowFacing);
                t.keystrokesShowMouse = readBool(ts, "keystrokesShowMouse", t.keystrokesShowMouse);
                t.armorShowDurability = readBool(ts, "armorShowDurability", t.armorShowDurability);
                t.menuBackgroundOpacity = readFloat(ts, "menuBackgroundOpacity", t.menuBackgroundOpacity);
            }
            // Mobile users reported FPS and Server IP being off after older saved configs.
            // These two readouts are the core overlay, so always keep them visible.
            HudModule fps = modules.get("fps");
            if (fps != null) fps.enabled = true;
            HudModule server = modules.get("server");
            if (server != null) server.enabled = true;
            this.toolSettings.clamp();
            syncToolFlags();
        } catch (Exception ignored) {
            // Malformed configs must never prevent the client from starting.
        }
    }

    public void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            JsonObject root = new JsonObject();
            root.addProperty("preset", "custom");
            JsonArray arr = new JsonArray();
            for (HudModule m : modules.values()) {
                JsonObject obj = new JsonObject();
                obj.addProperty("id", m.id);
                obj.addProperty("label", m.label);
                obj.addProperty("enabled", m.enabled);
                obj.addProperty("x", m.x);
                obj.addProperty("y", m.y);
                obj.addProperty("scale", m.scale);
                obj.addProperty("color", hexColor(m.color == 0 ? 0xFFF8FAFC : m.color));
                obj.addProperty("opacity", hudOpacity(m.opacity));
                obj.addProperty("bgColor", m.bgColor == 0 ? "transparent" : hexColor(m.bgColor));
                obj.addProperty("boxed", m.boxed);
                arr.add(obj);
            }
            JsonObject fb = new JsonObject();
            fb.addProperty("id", "fullbright");
            fb.addProperty("label", "Fullbright");
            fb.addProperty("enabled", fullbright);
            fb.addProperty("x", 0);
            fb.addProperty("y", 0);
            fb.addProperty("scale", 1.0f);
            arr.add(fb);
            root.add("modules", arr);

            JsonObject st = new JsonObject();
            st.addProperty("minevexBackground", minevexBackground);
            st.addProperty("minevexGuiTheme", minevexGuiTheme);
            st.addProperty("inventoryTheme", inventoryTheme);
            st.addProperty("customTitleScreen", customTitleScreen);
            st.addProperty("inventoryShowArmor", inventoryShowArmor);
            st.addProperty("inventoryShowDurabilityNumbers", inventoryShowDurabilityNumbers);
            st.addProperty("rustNativeBoost", rustNativeBoost);
            st.addProperty("dynamicFps", dynamicFps);
            st.addProperty("lowFire", lowFire);
            st.addProperty("noHurtCam", noHurtCam);
            st.addProperty("reduceParticles", reduceParticles);
            st.addProperty("noViewBob", noViewBob);
            st.addProperty("autoMemoryTrim", autoMemoryTrim);
            st.addProperty("toggleSneak", toggleSneak);
            st.addProperty("lowShield", lowShield);
            st.addProperty("noPumpkinBlur", noPumpkinBlur);
            st.addProperty("cleanOverlays", cleanOverlays);
            st.addProperty("noFog", noFog);
            st.addProperty("noWeather", noWeather);
            st.addProperty("noClouds", noClouds);
            st.addProperty("mouseSpeedPct", Math.max(1, Math.min(300, mouseSpeedPct)));
            st.addProperty("noBlockParticles", noBlockParticles);
            st.addProperty("clientTabBadge", clientTabBadge);
            st.addProperty("discordRpc", discordRpc);
            st.addProperty("hitboxEyeLevel", hitboxEyeLevel);
            st.addProperty("hitboxLookVector", hitboxLookVector);
            st.addProperty("equippedCape", equippedCape != null ? equippedCape : "none");
            st.addProperty("showOtherPlayersCosmetics", showOtherPlayersCosmetics);
            st.addProperty("equippedAura", equippedAura != null ? equippedAura : "none");
            st.addProperty("equippedTag", equippedTag != null ? equippedTag : "none");
            st.addProperty("customSkinName", customSkinName != null ? customSkinName : "");
            st.addProperty("toggleSprint", toggleSprint);
            st.addProperty("fullbright", fullbright);
            st.addProperty("hitboxes", hitboxes);
            st.addProperty("freelook", freelook);
            st.addProperty("freelookHold", freelookHold);
            st.addProperty("zoom", zoom);
            st.addProperty("zoomFov", zoomFov);
            st.addProperty("zoomDurationMs", zoomDurationMs);
            st.addProperty("showCrosshair", showCrosshair);
            st.addProperty("sessionStats", sessionStats);
            st.addProperty("potions", potions);
            st.addProperty("stopwatch", stopwatch);
            root.add("settings", st);

            JsonObject ts = new JsonObject();
            ToolSettings t = this.toolSettings;
            ts.addProperty("hitboxMaxDistance", t.hitboxMaxDistance);
            ts.addProperty("freelookSensitivity", t.freelookSensitivity);
            ts.addProperty("fullbrightStrength", t.fullbrightStrength);
            ts.addProperty("sprintShowChip", t.sprintShowChip);
            ts.addProperty("potionsMaxRows", t.potionsMaxRows);
            ts.addProperty("stopwatchShowHours", t.stopwatchShowHours);
            ts.addProperty("sessionShowDistance", t.sessionShowDistance);
            ts.addProperty("crosshairLength", t.crosshairLength);
            ts.addProperty("inventoryShowCount", t.inventoryShowCount);
            ts.addProperty("fpsShowLabel", t.fpsShowLabel);
            ts.addProperty("cpsWindowMs", t.cpsWindowMs);
            ts.addProperty("serverShowPing", t.serverShowPing);
            ts.addProperty("coordsShowFacing", t.coordsShowFacing);
            ts.addProperty("keystrokesShowMouse", t.keystrokesShowMouse);
            ts.addProperty("armorShowDurability", t.armorShowDurability);
            ts.addProperty("menuBackgroundOpacity", t.menuBackgroundOpacity);
            root.add("toolSettings", ts);

            Files.writeString(CONFIG_PATH, GSON.toJson(root));
        } catch (Exception ignored) {
            // Config writing is best effort.
        }
    }
}
