package site.minevex.client;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * Modern 4-column scrollable square-box icon grid Mod Menu for Minevex Client.
 * Features category filter tabs, crisp procedural vector/pixel icons per tool,
 * dedicated gear settings button + Enabled/Disabled pill on each card, and visible violet scrollbar.
 */
public class MinevexToolsScreen extends Screen {
    private static final String[] TABS = new String[]{"All", "HUD", "PvP", "Optimize", "Theme"};

    private static final String[][] DEFS = new String[][]{
            {"rustNativeBoost", "Rust Boost", "Optimize"},
            {"dynamicFps", "Dynamic FPS", "Optimize"},
            {"fullbright", "Fullbright", "Optimize"},
            {"reduceParticles", "Low Particles", "Optimize"},
            {"noBlockParticles", "No Break Dust", "Optimize"},
            {"noFog", "No Fog", "Optimize"},
            {"noWeather", "Clear Weather", "Optimize"},
            {"noClouds", "No Clouds", "Optimize"},
            {"cleanOverlays", "Clean Overlays", "Optimize"},
            {"autoMemoryTrim", "RAM Cleaner", "Optimize"},
            {"noViewBob", "No View Bob", "Optimize"},
            {"health-indicator", "Health HUD", "PvP"},
            {"toggleSprint", "Toggle Sprint", "PvP"},
            {"toggleSneak", "Toggle Sneak", "PvP"},
            {"lowFire", "Low Fire", "PvP"},
            {"lowShield", "Low Shield", "PvP"},
            {"noHurtCam", "No Hurt Cam", "PvP"},
            {"noPumpkinBlur", "No Pumpkin", "PvP"},
            {"attack-cooldown", "Crit Charge", "PvP"},
            {"reach", "Reach Display", "PvP"},
            {"combo", "Combo Counter", "PvP"},
            {"totems", "Totem Counter", "PvP"},
            {"crystals", "Crystal HUD", "PvP"},
            {"arrows", "Arrow Counter", "PvP"},
            {"pearls", "Pearl & Gap", "PvP"},
            {"hitboxes", "Hitboxes", "PvP"},
            {"hitboxEyeLevel", "Eye Line", "PvP"},
            {"hitboxLookVector", "Sight Ray", "PvP"},
            {"freelook", "Freelook", "PvP"},
            {"zoom", "Zoom", "PvP"},
            {"fps", "FPS", "HUD"},
            {"cps", "CPS", "HUD"},
            {"coords", "Coordinates", "HUD"},
            {"nether-coords", "Nether Coords", "HUD"},
            {"biome", "Biome HUD", "HUD"},
            {"clock", "Clock HUD", "HUD"},
            {"compass", "Compass", "HUD"},
            {"speed", "Speedometer", "HUD"},
            {"ram", "Memory HUD", "Optimize"},
            {"server", "Server IP", "HUD"},
            {"keystrokes", "Keystrokes", "HUD"},
            {"armor", "Armor HUD", "HUD"},
            {"inventoryHud", "Inv Viewer", "HUD"},
            {"potions", "Potions", "HUD"},
            {"stopwatch", "Stopwatch", "HUD"},
            {"session-stats", "Session", "HUD"},
            {"crosshair", "Crosshair", "HUD"},
            {"clientTabBadge", "TAB Name Text", "Theme"},
            {"discordRpc", "Discord RPC", "Theme"},
            {"minevexBackground", "Background", "Theme"},
            {"minevexGuiTheme", "GUI Theme", "Theme"},
            {"inventoryTheme", "Inv Theme", "Theme"},
            {"customTitleScreen", "Title UI", "Theme"},
            {"inventoryShowArmor", "Inv Armor", "HUD"},
            {"inventoryShowDurabilityNumbers", "Durability %", "HUD"}
    };

    private final MinevexHudConfig config;
    private final Screen parent;
    private int activeTab = 0;
    private int scroll = 0;
    private boolean draggingScroll = false;
    private float folderHoverAnim = 0.0f;
    private float cosHoverAnim = 0.0f;
    private long lastHoverNs = 0L;
    private TextFieldWidget searchField;
    private String searchQuery = "";

    private static class ToolCard {
        final String key;
        final String title;
        final int x, y, w, h;
        final int gearX, gearY, gearW, gearH;
        final int togX, togY, togW, togH;

        ToolCard(String key, String title, int x, int y, int w, int h) {
            this.key = key;
            this.title = title;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.gearW = 18;
            this.gearH = 16;
            this.gearX = x + 6;
            this.gearY = y + h - 22;
            this.togX = gearX + gearW + 4;
            this.togY = gearY;
            this.togW = Math.max(36, w - gearW - 16);
            this.togH = 16;
        }

        boolean hit(double mx, double my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }

        boolean hitGear(double mx, double my) {
            return mx >= gearX && mx <= gearX + gearW && my >= gearY && my <= gearY + gearH;
        }
    }

    public MinevexToolsScreen(MinevexHudConfig config, Screen parent) {
        super(Text.literal("Minevex Mod Menu"));
        this.config = config;
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        int panelW = getPanelW();
        int panelX = (this.width - panelW) / 2;
        int panelY = getPanelY();
        int searchW = Math.min(168, Math.max(96, panelW - 310));
        int searchX = panelX + panelW - 14 - searchW;
        int searchY = panelY + 38;
        this.searchField = new TextFieldWidget(this.textRenderer, searchX + 18, searchY + 5, Math.max(40, searchW - 32), 12, Text.literal("Search mods"));
        this.searchField.setDrawsBackground(false);
        this.searchField.setMaxLength(32);
        this.searchField.setText(this.searchQuery);
        this.searchField.setChangedListener(val -> {
            this.searchQuery = val == null ? "" : val;
            this.scroll = 0;
        });
        this.addSelectableChild(this.searchField);
    }

    private int getPanelW() {
        return Math.min(548, this.width - 24);
    }

    private int getPanelH() {
        return Math.min(340, this.height - 58);
    }

    private int getPanelY() {
        return Math.max(40, (this.height - getPanelH()) / 2 + 8);
    }

    private int getCardAreaTop() {
        return getPanelY() + 62;
    }

    private int getCardAreaBottom() {
        return getPanelY() + getPanelH() - 36;
    }

    private int getCols(int panelW) {
        if (panelW >= 460) return 4;
        if (panelW >= 340) return 3;
        return 2;
    }

    private List<String[]> filteredDefs() {
        List<String[]> out = new ArrayList<>();
        String tab = TABS[activeTab];
        String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase();
        for (String[] def : DEFS) {
            if (!"All".equals(tab) && !tab.equals(def[2])) continue;
            if (!q.isEmpty()) {
                boolean match = def[1].toLowerCase().contains(q)
                        || def[0].toLowerCase().contains(q)
                        || def[2].toLowerCase().contains(q);
                if (!match) continue;
            }
            out.add(def);
        }
        return out;
    }

    private int getContentHeight(int panelW) {
        int cols = getCols(panelW);
        int rows = (filteredDefs().size() + cols - 1) / cols;
        return Math.max(0, rows * 89 - 7);
    }

    private int getMaxScroll() {
        int panelW = getPanelW();
        int viewH = Math.max(1, getCardAreaBottom() - getCardAreaTop());
        return Math.max(0, getContentHeight(panelW) - viewH);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scroll = Math.max(0, Math.min(getMaxScroll(), scroll - (int) Math.round(verticalAmount * 26)));
        return true;
    }

    private List<ToolCard> computeCards(int panelX) {
        List<ToolCard> cards = new ArrayList<>();
        int panelW = getPanelW();
        int cols = getCols(panelW);
        int gap = 7;
        int innerW = panelW - 36; // leaves clean space on right for violet scrollbar
        int cardW = (innerW - gap * (cols - 1)) / cols;
        int cardH = 82;
        List<String[]> defs = filteredDefs();
        for (int i = 0; i < defs.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            int cx = panelX + 14 + col * (cardW + gap);
            int cy = getCardAreaTop() - scroll + row * (cardH + 7);
            cards.add(new ToolCard(defs.get(i)[0], defs.get(i)[1], cx, cy, cardW, cardH));
        }
        return cards;
    }

    private boolean isEnabled(String key) {
        switch (key) {
            case "minevexBackground": return config.minevexBackground;
            case "minevexGuiTheme": return config.minevexGuiTheme;
            case "inventoryTheme": return config.inventoryTheme;
            case "customTitleScreen": return config.customTitleScreen;
            case "inventoryHud": return moduleEnabled("inventory");
            case "inventoryShowArmor": return config.inventoryShowArmor;
            case "inventoryShowDurabilityNumbers": return config.inventoryShowDurabilityNumbers;
            case "fullbright": return config.fullbright;
            case "toggleSprint": return config.toggleSprint;
            case "rustNativeBoost": return config.rustNativeBoost;
            case "dynamicFps": return config.dynamicFps;
            case "lowFire": return config.lowFire;
            case "noHurtCam": return config.noHurtCam;
            case "reduceParticles": return config.reduceParticles;
            case "noViewBob": return config.noViewBob;
            case "autoMemoryTrim": return config.autoMemoryTrim;
            case "toggleSneak": return config.toggleSneak;
            case "lowShield": return config.lowShield;
            case "noPumpkinBlur": return config.noPumpkinBlur;
            case "cleanOverlays": return config.cleanOverlays;
            case "noFog": return config.noFog;
            case "noWeather": return config.noWeather;
            case "noClouds": return config.noClouds;
            case "noBlockParticles": return config.noBlockParticles;
            case "attack-cooldown": return moduleEnabled("attack-cooldown");
            case "crystals": return moduleEnabled("crystals");
            case "biome": return moduleEnabled("biome");
            case "clock": return moduleEnabled("clock");
            case "nether-coords": return moduleEnabled("nether-coords");
            case "health-indicator": return moduleEnabled("health-indicator");
            case "reach": return moduleEnabled("reach");
            case "combo": return moduleEnabled("combo");
            case "totems": return moduleEnabled("totems");
            case "arrows": return moduleEnabled("arrows");
            case "pearls": return moduleEnabled("pearls");
            case "speed": return moduleEnabled("speed");
            case "ram": return moduleEnabled("ram");
            case "compass": return moduleEnabled("compass");
            case "clientTabBadge": return config.clientTabBadge;
            case "discordRpc": return config.discordRpc;
            case "hitboxes": return config.hitboxes;
            case "hitboxEyeLevel": return config.hitboxEyeLevel;
            case "hitboxLookVector": return config.hitboxLookVector;
            case "freelook": return config.freelook;
            case "zoom": return config.zoom;
            case "fps": return moduleEnabled("fps");
            case "cps": return moduleEnabled("cps");
            case "server": return moduleEnabled("server");
            case "keystrokes": return moduleEnabled("keystrokes");
            case "armor": return moduleEnabled("armor");
            case "potions": return moduleEnabled("potions");
            case "stopwatch": return moduleEnabled("stopwatch");
            case "session-stats": return moduleEnabled("session-stats");
            case "crosshair": return moduleEnabled("crosshair");
            case "coords": return moduleEnabled("coords");
            default: return false;
        }
    }

    private boolean moduleEnabled(String id) {
        MinevexHudConfig.HudModule m = config.modules.get(id);
        return m != null && m.enabled;
    }

    private void toggleSetting(String key) {
        switch (key) {
            case "minevexBackground": config.minevexBackground = !config.minevexBackground; break;
            case "minevexGuiTheme": config.minevexGuiTheme = !config.minevexGuiTheme; break;
            case "inventoryTheme": config.inventoryTheme = !config.inventoryTheme; break;
            case "customTitleScreen": config.customTitleScreen = !config.customTitleScreen; break;
            case "inventoryHud": config.setModuleEnabled("inventory", !moduleEnabled("inventory")); break;
            case "inventoryShowArmor": config.inventoryShowArmor = !config.inventoryShowArmor; break;
            case "inventoryShowDurabilityNumbers": config.inventoryShowDurabilityNumbers = !config.inventoryShowDurabilityNumbers; break;
            case "fullbright": config.fullbright = !config.fullbright; break;
            case "toggleSprint": config.setModuleEnabled("toggle-sprint", !config.toggleSprint); break;
            case "rustNativeBoost":
                config.rustNativeBoost = !config.rustNativeBoost;
                MinevexNativeEngine.initAndApply(config.rustNativeBoost);
                break;
            case "dynamicFps": config.dynamicFps = !config.dynamicFps; break;
            case "lowFire": config.lowFire = !config.lowFire; break;
            case "noHurtCam": config.noHurtCam = !config.noHurtCam; break;
            case "reduceParticles": config.reduceParticles = !config.reduceParticles; break;
            case "noViewBob": config.noViewBob = !config.noViewBob; break;
            case "autoMemoryTrim": config.autoMemoryTrim = !config.autoMemoryTrim; break;
            case "toggleSneak": config.toggleSneak = !config.toggleSneak; break;
            case "lowShield": config.lowShield = !config.lowShield; break;
            case "noPumpkinBlur": config.noPumpkinBlur = !config.noPumpkinBlur; break;
            case "cleanOverlays": config.cleanOverlays = !config.cleanOverlays; break;
            case "noFog": config.noFog = !config.noFog; break;
            case "noWeather": config.noWeather = !config.noWeather; break;
            case "noClouds": config.noClouds = !config.noClouds; break;
            case "noBlockParticles": config.noBlockParticles = !config.noBlockParticles; break;
            case "attack-cooldown": config.setModuleEnabled("attack-cooldown", !moduleEnabled("attack-cooldown")); break;
            case "crystals": config.setModuleEnabled("crystals", !moduleEnabled("crystals")); break;
            case "biome": config.setModuleEnabled("biome", !moduleEnabled("biome")); break;
            case "clock": config.setModuleEnabled("clock", !moduleEnabled("clock")); break;
            case "nether-coords": config.setModuleEnabled("nether-coords", !moduleEnabled("nether-coords")); break;
            case "health-indicator": config.setModuleEnabled("health-indicator", !moduleEnabled("health-indicator")); break;
            case "reach": config.setModuleEnabled("reach", !moduleEnabled("reach")); break;
            case "combo": config.setModuleEnabled("combo", !moduleEnabled("combo")); break;
            case "totems": config.setModuleEnabled("totems", !moduleEnabled("totems")); break;
            case "arrows": config.setModuleEnabled("arrows", !moduleEnabled("arrows")); break;
            case "pearls": config.setModuleEnabled("pearls", !moduleEnabled("pearls")); break;
            case "speed": config.setModuleEnabled("speed", !moduleEnabled("speed")); break;
            case "ram": config.setModuleEnabled("ram", !moduleEnabled("ram")); break;
            case "compass": config.setModuleEnabled("compass", !moduleEnabled("compass")); break;
            case "clientTabBadge": config.clientTabBadge = !config.clientTabBadge; break;
            case "discordRpc":
                config.discordRpc = !config.discordRpc;
                MinevexDiscordRpc.setEnabled(config.discordRpc);
                break;
            case "hitboxes": config.hitboxes = !config.hitboxes; break;
            case "hitboxEyeLevel": config.hitboxEyeLevel = !config.hitboxEyeLevel; break;
            case "hitboxLookVector": config.hitboxLookVector = !config.hitboxLookVector; break;
            case "freelook":
                if (!config.freelookHold) MinevexClientMod.setFreelook(!config.freelook, this.client);
                break;
            case "zoom": config.zoom = !config.zoom; break;
            case "fps": config.setModuleEnabled("fps", !moduleEnabled("fps")); break;
            case "cps": config.setModuleEnabled("cps", !moduleEnabled("cps")); break;
            case "server": config.setModuleEnabled("server", !moduleEnabled("server")); break;
            case "keystrokes": config.setModuleEnabled("keystrokes", !moduleEnabled("keystrokes")); break;
            case "armor": config.setModuleEnabled("armor", !moduleEnabled("armor")); break;
            case "potions": config.setModuleEnabled("potions", !moduleEnabled("potions")); break;
            case "stopwatch": config.setModuleEnabled("stopwatch", !moduleEnabled("stopwatch")); break;
            case "session-stats": config.setModuleEnabled("session-stats", !moduleEnabled("session-stats")); break;
            case "crosshair": config.setModuleEnabled("crosshair", !moduleEnabled("crosshair")); break;
            case "coords": config.setModuleEnabled("coords", !moduleEnabled("coords")); break;
            default: break;
        }
        config.save();
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        MinevexUiDraw.drawMenuBackground(ctx, this.width, this.height, config.minevexBackground);
        MinevexUiDraw.drawTopBar(ctx, this.textRenderer, this.width, "minevex.site", 160);

        int panelW = getPanelW();
        int panelH = getPanelH();
        int panelX = (this.width - panelW) / 2;
        int panelY = getPanelY();
        scroll = Math.max(0, Math.min(getMaxScroll(), scroll));

        MinevexUiDraw.drawGlassCard(ctx, panelX, panelY, panelW, panelH);

        // Header Row: Title + Compact Icon-Only Profile Folder & Cosmetics buttons with smooth hover pills
        ctx.drawTextWithShadow(this.textRenderer, "§fMinevex Mod Menu", panelX + 14, panelY + 11, 0xFFF8FAFC);
        ctx.drawTextWithShadow(this.textRenderer, "§7Scroll for more | Click Sliders for settings", panelX + 14, panelY + 23, 0xFFA1A1AA);

        long nowNs = System.nanoTime();
        float dt = lastHoverNs == 0L ? 0.016f : Math.min(0.05f, (nowNs - lastHoverNs) / 1_000_000_000.0f);
        lastHoverNs = nowNs;

        int iconSize = 20;
        int cosX = panelX + panelW - iconSize - 14;
        int cosY = panelY + 10;
        int dirX = cosX - iconSize - 5;
        int dirY = cosY;

        boolean cosHov = mouseX >= cosX && mouseX <= cosX + iconSize && mouseY >= cosY && mouseY <= cosY + iconSize;
        boolean dirHov = mouseX >= dirX && mouseX <= dirX + iconSize && mouseY >= dirY && mouseY <= dirY + iconSize;

        cosHoverAnim += ((cosHov ? 1.0f : 0.0f) - cosHoverAnim) * Math.min(1.0f, dt * 15.0f);
        if (Math.abs((cosHov ? 1.0f : 0.0f) - cosHoverAnim) < 0.008f) cosHoverAnim = cosHov ? 1.0f : 0.0f;
        folderHoverAnim += ((dirHov ? 1.0f : 0.0f) - folderHoverAnim) * Math.min(1.0f, dt * 15.0f);
        if (Math.abs((dirHov ? 1.0f : 0.0f) - folderHoverAnim) < 0.008f) folderHoverAnim = dirHov ? 1.0f : 0.0f;

        MinevexUiDraw.drawNineSlice(ctx, dirHov ? MinevexUiDraw.CHROME_BTN_HOVER : MinevexUiDraw.CHROME_BTN, dirX, dirY, iconSize, iconSize);
        MinevexUiDraw.drawBtnIcon(ctx, MinevexUiDraw.BTN_ICON_FOLDER, dirX + 4, dirY + 4 + (folderHoverAnim > 0.55f ? -1 : 0), 12);

        MinevexUiDraw.drawNineSlice(ctx, cosHov ? MinevexUiDraw.CHROME_BTN_HOVER : MinevexUiDraw.CHROME_BTN, cosX, cosY, iconSize, iconSize);
        MinevexUiDraw.drawBtnIcon(ctx, MinevexUiDraw.BTN_ICON_COSMETICS, cosX + 4, cosY + 4 + (cosHoverAnim > 0.55f ? -1 : 0), 12);

        // Category Filter Tabs (sleek rounded-box pills)
        int tabY = panelY + 38;
        int tabX = panelX + 14;
        for (int i = 0; i < TABS.length; i++) {
            int tw = Math.max(42, this.textRenderer.getWidth(TABS[i]) + 14);
            boolean sel = i == activeTab;
            boolean hov = mouseX >= tabX && mouseX <= tabX + tw && mouseY >= tabY && mouseY <= tabY + 18;
            MinevexUiDraw.drawNineSlice(ctx, sel ? MinevexUiDraw.CHROME_BTN_PRIMARY : (hov ? MinevexUiDraw.CHROME_BTN_HOVER : MinevexUiDraw.CHROME_BTN), tabX, tabY, tw, 18);
            ctx.drawCenteredTextWithShadow(this.textRenderer, TABS[i], tabX + tw / 2, tabY + 5, sel ? 0xFFFFFFFF : 0xFFA1A1AA);
            tabX += tw + 4;
        }

        // Right-aligned live Search Bar on the tabs row
        int searchW = Math.max(84, (panelX + panelW - 14) - tabX - 4);
        int searchX = panelX + panelW - 14 - searchW;
        int searchY = tabY;
        boolean searchFocused = this.searchField != null && this.searchField.isFocused();
        MinevexUiDraw.drawNineSlice(ctx, searchFocused ? MinevexUiDraw.CHROME_CARD_ACTIVE : MinevexUiDraw.CHROME_BTN_MUTED, searchX, searchY, searchW, 18);
        MinevexUiDraw.drawBtnIcon(ctx, MinevexUiDraw.BTN_ICON_SEARCH, searchX + 5, searchY + 4, 10);
        if (this.searchField != null) {
            this.searchField.setX(searchX + 18);
            this.searchField.setY(searchY + 5);
            this.searchField.setWidth(Math.max(36, searchW - 32));
            this.searchField.render(ctx, mouseX, mouseY, delta);
            if (this.searchQuery.isEmpty() && !searchFocused) {
                ctx.drawTextWithShadow(this.textRenderer, "Search mods...", searchX + 18, searchY + 5, 0xFF71717A);
            } else if (!this.searchQuery.isEmpty()) {
                ctx.drawTextWithShadow(this.textRenderer, "x", searchX + searchW - 11, searchY + 5, 0xFFA1A1AA);
            }
        }

        // Clipped 4-Column Sleek Rounded-Box Card Grid
        int top = getCardAreaTop();
        int bottom = getCardAreaBottom();
        ctx.enableScissor(panelX + 10, top, panelX + panelW - 18, bottom);
        List<ToolCard> cards = computeCards(panelX);
        if (cards.isEmpty()) {
            ctx.drawCenteredTextWithShadow(this.textRenderer, "No mods match \"" + searchQuery + "\"", panelX + panelW / 2, top + 40, 0xFFA1A1AA);
        }
        for (ToolCard c : cards) {
            if (c.y + c.h < top || c.y > bottom) continue;
            boolean enabled = isEnabled(c.key);
            boolean inView = mouseY >= top && mouseY <= bottom;
            boolean hov = inView && c.hit(mouseX, mouseY);
            boolean gearHov = inView && c.hitGear(mouseX, mouseY);

            int cardTile = enabled ? MinevexUiDraw.CHROME_CARD_ACTIVE : (hov ? MinevexUiDraw.CHROME_CARD_HOVER : MinevexUiDraw.CHROME_CARD);
            MinevexUiDraw.drawNineSlice(ctx, cardTile, c.x, c.y, c.w, c.h);

            // Top-Center smooth anti-aliased custom icon
            int icSize = 24;
            int icX = c.x + (c.w - icSize) / 2;
            int icY = c.y + 9;
            MinevexUiDraw.drawSmoothAtlasIcon(ctx, MinevexUiDraw.iconIndexForTool(c.key), icX, icY, icSize);

            // Centered mod name directly beneath the icon
            String label = c.title;
            int maxW = c.w - 10;
            if (this.textRenderer.getWidth(label) > maxW) {
                while (label.length() > 1 && this.textRenderer.getWidth(label + "..") > maxW) {
                    label = label.substring(0, label.length() - 1);
                }
                label = label + "..";
            }
            ctx.drawCenteredTextWithShadow(this.textRenderer, label, c.x + c.w / 2, c.y + 39, enabled ? 0xFFFAFAFA : 0xFFD4D4D8);

            // Bottom-left 3-Line Sliders Settings button
            MinevexUiDraw.drawNineSlice(ctx, gearHov ? MinevexUiDraw.CHROME_BTN_HOVER : MinevexUiDraw.CHROME_BTN, c.gearX, c.gearY, c.gearW, c.gearH);
            MinevexUiDraw.drawSmoothAtlasIcon(ctx, MinevexUiDraw.ICON_SLIDERS, c.gearX + 3, c.gearY + 2, 12);

            // Bottom-right ENABLE (Minevex Purple) / DISABLE (dark muted gray text)
            // Violet = the module is ON. (It was inverted: the muted pill was shown when enabled.)
            int pillTile = enabled ? (hov && !gearHov ? MinevexUiDraw.CHROME_BTN_PRIMARY_HOVER : MinevexUiDraw.CHROME_BTN_PRIMARY) : MinevexUiDraw.CHROME_BTN_MUTED;
            int pillTxt = enabled ? 0xFFA1A1AA : 0xFFFFFFFF;
            MinevexUiDraw.drawNineSlice(ctx, pillTile, c.togX, c.togY, c.togW, c.togH);
            ctx.drawCenteredTextWithShadow(this.textRenderer, enabled ? "Disable" : "Enable",
                    c.togX + c.togW / 2, c.togY + 4, pillTxt);
        }
        ctx.disableScissor();

        // Visible Violet Scrollbar Track & Thumb on Right Edge
        int maxScroll = getMaxScroll();
        int sbX = panelX + panelW - 12;
        int sbH = Math.max(10, bottom - top);
        ctx.fill(sbX, top, sbX + 4, bottom, 0xFF18181D);
        if (maxScroll > 0) {
            int contentH = getContentHeight(panelW);
            int thumbH = Math.max(22, Math.round(sbH * (sbH / (float) Math.max(sbH, contentH))));
            int thumbY = top + Math.round((sbH - thumbH) * (scroll / (float) maxScroll));
            ctx.fill(sbX, thumbY, sbX + 4, thumbY + thumbH, 0xFF8B5CF6);
        } else {
            ctx.fill(sbX, top, sbX + 4, bottom, 0x448B5CF6);
        }

        // Bottom Action Bar
        int actY = panelY + panelH - 28;
        int actW = (panelW - 40) / 3;
        drawActionBtn(ctx, panelX + 14, actY, actW, 20, "HUD Editor", mouseX, mouseY, 0xFF18181D, 0xFFE4E4E7);
        drawActionBtn(ctx, panelX + 20 + actW, actY, actW, 20, "Reset Defaults", mouseX, mouseY, 0xFF18181D, 0xFFE4E4E7);
        drawActionBtn(ctx, panelX + 26 + actW * 2, actY, actW, 20, "Save & Close", mouseX, mouseY, 0xFF8B5CF6, 0xFFFFFFFF);

        // Smooth animated floating hover pills for header icon buttons
        if (folderHoverAnim > 0.02f) {
            drawMiniHoverPill(ctx, dirX + 10, dirY + 24, "Open Profile Folder", 0xA1A1AA, folderHoverAnim);
        }
        if (cosHoverAnim > 0.02f) {
            drawMiniHoverPill(ctx, cosX + 10, cosY + 24, "Minevex Cosmetics", 0xA78BFA, cosHoverAnim);
        }
    }

    private void drawMiniHoverPill(DrawContext ctx, int anchorCenterX, int baseY, String label, int accentRgb, float anim) {
        float inv = 1.0f - anim;
        float ease = 1.0f - inv * inv * inv;
        int tw = this.textRenderer.getWidth(label);
        int pw = tw + 10;
        int ph = 14;
        int px = Math.max(6, Math.min(this.width - pw - 6, anchorCenterX - pw / 2));
        int py = baseY + Math.round((1.0f - ease) * -3.5f);
        int bg = (Math.max(10, Math.round(236 * ease)) << 24) | 0x0B1120;
        int border = (Math.max(12, Math.round(240 * ease)) << 24) | accentRgb;
        int fg = (Math.max(20, Math.round(255 * ease)) << 24) | 0xF8FAFC;
        MinevexUiDraw.drawRoundedRect(ctx, px, py, pw, ph, bg);
        MinevexUiDraw.drawRoundedOutline(ctx, px, py, pw, ph, border);
        ctx.drawTextWithShadow(this.textRenderer, label, px + 5, py + 3, fg);
    }

    private void drawMiniGear(DrawContext ctx, int cx, int cy, int col) {
        ctx.fill(cx - 2, cy - 2, cx + 3, cy + 3, col);
        ctx.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFF151E33);
        ctx.fill(cx, cy - 4, cx + 1, cy - 2, col);
        ctx.fill(cx, cy + 3, cx + 1, cy + 5, col);
        ctx.fill(cx - 4, cy, cx - 2, cy + 1, col);
        ctx.fill(cx + 3, cy, cx + 5, cy + 1, col);
    }

    /** Unique procedural geometric icon for every single tool — crisp at every GUI scale, zero duplicates. */
    private void drawToolIcon(DrawContext ctx, String key, int cx, int cy, int col) {
        switch (key) {
            case "fps" -> {
                // Rising bar-chart waveform
                ctx.fill(cx - 8, cy + 2, cx - 5, cy + 7, 0xFF34D399);
                ctx.fill(cx - 3, cy - 2, cx, cy + 7, 0xFF34D399);
                ctx.fill(cx + 2, cy - 6, cx + 5, cy + 7, 0xFF38BDF8);
                ctx.fill(cx + 7, cy - 4, cx + 9, cy + 7, 0xFFA855F7);
                ctx.fill(cx - 9, cy + 7, cx + 10, cy + 8, col);
            }
            case "cps" -> {
                // Gaming mouse with lit LMB
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 6, cy - 8, 12, 16, col);
                ctx.fill(cx - 5, cy - 7, cx, cy - 1, 0xFF38BDF8);
                ctx.fill(cx, cy - 7, cx + 1, cy, col);
                ctx.fill(cx - 5, cy - 1, cx + 5, cy, col);
            }
            case "rustNativeBoost" -> {
                // Rust CPU core chip with pins
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 7, cy - 7, 14, 14, col);
                ctx.fill(cx - 4, cy - 4, cx + 4, cy + 4, 0xFF8B5CF6);
                ctx.fill(cx - 1, cy - 2, cx + 1, cy + 2, 0xFFF8FAFC);
                ctx.fill(cx - 10, cy - 3, cx - 7, cy - 2, col);
                ctx.fill(cx - 10, cy + 2, cx - 7, cy + 3, col);
                ctx.fill(cx + 7, cy - 3, cx + 10, cy - 2, col);
                ctx.fill(cx + 7, cy + 2, cx + 10, cy + 3, col);
            }
            case "dynamicFps" -> {
                // Eco speedometer dial with needle
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 9, cy - 5, 18, 11, 0xFF34D399);
                ctx.fill(cx - 7, cy + 4, cx + 7, cy + 5, 0xFF1E293B);
                ctx.fill(cx - 1, cy + 2, cx + 2, cy + 4, 0xFFF8FAFC);
                ctx.fill(cx + 1, cy - 1, cx + 4, cy + 2, 0xFF38BDF8);
                ctx.fill(cx + 4, cy - 3, cx + 6, cy - 1, 0xFF38BDF8);
            }
            case "fullbright" -> {
                // Golden sun with 8-way rays
                ctx.fill(cx - 4, cy - 4, cx + 4, cy + 4, 0xFFFBBF24);
                ctx.fill(cx - 1, cy - 9, cx + 1, cy - 6, 0xFFFBBF24);
                ctx.fill(cx - 1, cy + 6, cx + 1, cy + 9, 0xFFFBBF24);
                ctx.fill(cx - 9, cy - 1, cx - 6, cy + 1, 0xFFFBBF24);
                ctx.fill(cx + 6, cy - 1, cx + 9, cy + 1, 0xFFFBBF24);
                ctx.fill(cx - 7, cy - 7, cx - 5, cy - 5, 0xFFFDE68A);
                ctx.fill(cx + 5, cy - 7, cx + 7, cy - 5, 0xFFFDE68A);
                ctx.fill(cx - 7, cy + 5, cx - 5, cy + 7, 0xFFFDE68A);
                ctx.fill(cx + 5, cy + 5, cx + 7, cy + 7, 0xFFFDE68A);
            }
            case "hitboxes" -> {
                // 3D wireframe bounding cube
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 8, cy - 6, 12, 14, 0xFF22E5FF);
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 4, cy - 9, 12, 14, 0x8838BDF8);
            }
            case "hitboxEyeLevel" -> {
                // Horizontal rose eye-level ring + centered eye pupil
                ctx.fill(cx - 9, cy, cx + 9, cy + 2, 0xFFFB7185);
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 5, cy - 5, 10, 7, col);
                ctx.fill(cx - 1, cy - 3, cx + 2, cy - 1, 0xFFFB7185);
            }
            case "hitboxLookVector" -> {
                // Diagonal sight ray vector arrow from origin dot
                ctx.fill(cx - 8, cy + 4, cx - 4, cy + 8, 0xFFF8FAFC);
                ctx.fill(cx - 4, cy + 2, cx - 1, cy + 5, 0xFF38BDF8);
                ctx.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFF38BDF8);
                ctx.fill(cx + 2, cy - 4, cx + 5, cy - 1, 0xFF38BDF8);
                ctx.fill(cx + 3, cy - 7, cx + 8, cy - 5, 0xFF38BDF8);
                ctx.fill(cx + 6, cy - 7, cx + 8, cy - 2, 0xFF38BDF8);
            }
            case "freelook" -> {
                // 360-degree orbit camera ring + lens
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 9, cy - 6, 18, 12, 0xFFA78BFA);
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 4, cy - 3, 8, 6, 0xFF38BDF8);
                ctx.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFFF8FAFC);
            }
            case "coords" -> {
                // Compass cross with blue center pin
                ctx.fill(cx, cy - 8, cx + 1, cy + 8, col);
                ctx.fill(cx - 8, cy, cx + 8, cy + 1, col);
                ctx.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFF38BDF8);
            }
            case "server" -> {
                // 4 ascending network ping bars
                ctx.fill(cx - 8, cy + 4, cx - 5, cy + 8, 0xFF34D399);
                ctx.fill(cx - 3, cy + 1, cx, cy + 8, 0xFF34D399);
                ctx.fill(cx + 2, cy - 3, cx + 5, cy + 8, 0xFF34D399);
                ctx.fill(cx + 7, cy - 7, cx + 10, cy + 8, 0xFF38BDF8);
            }
            case "stopwatch" -> {
                // Round stopwatch with top crown & hands
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 7, cy - 6, 14, 14, col);
                ctx.fill(cx - 2, cy - 9, cx + 2, cy - 7, col);
                ctx.fill(cx, cy - 4, cx + 1, cy + 1, 0xFF34D399);
                ctx.fill(cx, cy, cx + 4, cy + 1, 0xFF34D399);
            }
            case "session-stats" -> {
                // Gold trophy cup
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 6, cy - 7, 12, 9, 0xFFFBBF24);
                ctx.fill(cx - 8, cy - 5, cx - 6, cy - 1, 0xFFFBBF24);
                ctx.fill(cx + 6, cy - 5, cx + 8, cy - 1, 0xFFFBBF24);
                ctx.fill(cx - 1, cy + 2, cx + 1, cy + 6, 0xFFFBBF24);
                ctx.fill(cx - 4, cy + 6, cx + 4, cy + 8, 0xFFFDE68A);
            }
            case "crosshair" -> {
                // Precision reticle + center pip
                ctx.fill(cx, cy - 7, cx + 1, cy - 2, col);
                ctx.fill(cx, cy + 3, cx + 1, cy + 8, col);
                ctx.fill(cx - 7, cy, cx - 2, cy + 1, col);
                ctx.fill(cx + 3, cy, cx + 8, cy + 1, col);
                ctx.fill(cx, cy, cx + 1, cy + 1, 0xFF34D399);
            }
            case "clientTabBadge" -> {
                MinevexUiDraw.drawMiniEmblemWithShadow(ctx, cx - 7, cy - 6, 2);
            }
            case "discordRpc" -> {
                // Indigo Discord visor badge
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 9, cy - 6, 18, 12, 0xFF818CF8);
                ctx.fill(cx - 5, cy - 2, cx - 2, cy + 1, 0xFFE0E7FF);
                ctx.fill(cx + 2, cy - 2, cx + 5, cy + 1, 0xFFE0E7FF);
                ctx.fill(cx - 4, cy + 3, cx + 4, cy + 4, col);
            }
            case "keystrokes" -> {
                // WASD keycap cluster
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 3, cy - 8, 6, 6, 0xFF8B5CF6);
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 10, cy, 6, 6, col);
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 3, cy, 6, 6, col);
                MinevexUiDraw.drawRoundedOutline(ctx, cx + 4, cy, 6, 6, col);
            }
            case "inventoryHud" -> {
                // 3x2 inventory slot grid
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 9, cy - 6, 18, 12, col);
                ctx.fill(cx - 3, cy - 5, cx - 2, cy + 5, col);
                ctx.fill(cx + 3, cy - 5, cx + 4, cy + 5, col);
                ctx.fill(cx - 8, cy, cx + 8, cy + 1, col);
            }
            case "inventoryTheme" -> {
                // Dark themed chest with purple clasp
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 8, cy - 6, 16, 12, 0xFFA855F7);
                ctx.fill(cx - 7, cy - 1, cx + 7, cy, 0xFF8B5CF6);
                ctx.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xFFF8FAFC);
            }
            case "armor" -> {
                // Cyan shield emblem
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 6, cy - 7, 12, 12, 0xFF38BDF8);
                ctx.fill(cx - 3, cy + 5, cx + 3, cy + 7, 0xFF38BDF8);
                ctx.fill(cx - 1, cy + 7, cx + 1, cy + 8, 0xFF38BDF8);
            }
            case "inventoryShowArmor" -> {
                // Armor chestplate silhouette
                ctx.fill(cx - 7, cy - 6, cx - 3, cy - 1, 0xFF38BDF8);
                ctx.fill(cx + 3, cy - 6, cx + 7, cy - 1, 0xFF38BDF8);
                ctx.fill(cx - 4, cy - 4, cx + 4, cy + 6, 0xFF38BDF8);
                ctx.fill(cx - 2, cy - 6, cx + 2, cy - 4, 0xFF0B1120);
            }
            case "inventoryShowDurabilityNumbers" -> {
                // Green durability progress bar + percentage pip
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 9, cy - 3, 18, 7, col);
                ctx.fill(cx - 7, cy - 1, cx + 3, cy + 2, 0xFF34D399);
                ctx.fill(cx + 5, cy - 1, cx + 7, cy + 2, 0xFFFBBF24);
            }
            case "potions" -> {
                // Bubbling potion flask
                ctx.fill(cx - 2, cy - 8, cx + 2, cy - 5, col);
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 5, cy - 5, 10, 12, col);
                ctx.fill(cx - 4, cy, cx + 4, cy + 6, 0xFFC084FC);
            }
            case "toggleSprint" -> {
                // Double-chevron sprint arrows (>>)
                ctx.fill(cx - 7, cy - 4, cx - 5, cy - 2, 0xFF34D399);
                ctx.fill(cx - 5, cy - 2, cx - 2, cy + 2, 0xFF34D399);
                ctx.fill(cx - 7, cy + 2, cx - 5, cy + 4, 0xFF34D399);
                ctx.fill(cx + 1, cy - 4, cx + 3, cy - 2, 0xFF34D399);
                ctx.fill(cx + 3, cy - 2, cx + 6, cy + 2, 0xFF34D399);
                ctx.fill(cx + 1, cy + 2, cx + 3, cy + 4, 0xFF34D399);
            }
            case "zoom" -> {
                // Magnifying glass lens & handle
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 7, cy - 7, 11, 11, col);
                ctx.fill(cx + 3, cy + 3, cx + 8, cy + 5, col);
                ctx.fill(cx + 5, cy + 5, cx + 8, cy + 8, col);
            }
            case "health-indicator" -> {
                // Crisp pixel heart + mini HP bar
                ctx.fill(cx - 6, cy - 6, cx - 1, cy - 1, 0xFFFB7185);
                ctx.fill(cx + 1, cy - 6, cx + 6, cy - 1, 0xFFFB7185);
                ctx.fill(cx - 5, cy - 2, cx + 5, cy + 2, 0xFFFB7185);
                ctx.fill(cx - 3, cy + 2, cx + 3, cy + 4, 0xFFFB7185);
                ctx.fill(cx - 1, cy + 4, cx + 1, cy + 6, 0xFFFB7185);
                ctx.fill(cx - 7, cy + 7, cx + 7, cy + 9, 0xFF1E293B);
                ctx.fill(cx - 7, cy + 7, cx + 3, cy + 9, 0xFF34D399);
            }
            case "lowFire" -> {
                // Compact lowered flame emblem
                ctx.fill(cx - 5, cy + 1, cx + 5, cy + 7, 0xFFF97316);
                ctx.fill(cx - 3, cy - 3, cx + 3, cy + 3, 0xFFFBBF24);
                ctx.fill(cx - 1, cy - 6, cx + 1, cy - 2, 0xFFFEF08A);
                ctx.fill(cx - 7, cy + 7, cx + 7, cy + 8, 0xFF8B5CF6);
            }
            case "noHurtCam" -> {
                // Camera frame with emerald stability dot
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 8, cy - 5, 16, 10, col);
                ctx.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xFF34D399);
            }
            case "reach" -> {
                // Double-headed distance ruler arrow
                ctx.fill(cx - 7, cy - 1, cx + 7, cy + 1, 0xFFFBBF24);
                ctx.fill(cx - 8, cy - 3, cx - 6, cy + 3, 0xFFFBBF24);
                ctx.fill(cx + 6, cy - 3, cx + 8, cy + 3, 0xFFFBBF24);
            }
            case "combo" -> {
                // Stacked lightning hit counters
                ctx.fill(cx - 6, cy - 5, cx + 2, cy - 2, 0xFFFB7185);
                ctx.fill(cx - 3, cy - 1, cx + 5, cy + 2, 0xFFA855F7);
                ctx.fill(cx, cy + 3, cx + 7, cy + 6, 0xFF38BDF8);
            }
            case "totems" -> {
                // Golden totem emblem with emerald eyes
                ctx.fill(cx - 4, cy - 6, cx + 4, cy + 6, 0xFFFBBF24);
                ctx.fill(cx - 7, cy - 2, cx + 7, cy + 1, 0xFFF59E0B);
                ctx.fill(cx - 3, cy - 4, cx - 1, cy - 2, 0xFF34D399);
                ctx.fill(cx + 1, cy - 4, cx + 3, cy - 2, 0xFF34D399);
            }
            case "compass" -> {
                // Horizontal compass bar with violet center needle
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 9, cy - 4, 18, 8, col);
                ctx.fill(cx - 1, cy - 3, cx + 1, cy + 3, 0xFFA855F7);
                ctx.fill(cx - 6, cy - 1, cx - 4, cy + 1, 0xFF38BDF8);
                ctx.fill(cx + 4, cy - 1, cx + 6, cy + 1, 0xFF38BDF8);
            }
            case "reduceParticles" -> {
                // Clean minimal floating dust/spark dots
                ctx.fill(cx - 5, cy - 4, cx - 2, cy - 1, 0xFF38BDF8);
                ctx.fill(cx + 2, cy - 5, cx + 5, cy - 2, 0xFFA855F7);
                ctx.fill(cx - 1, cy + 2, cx + 2, cy + 5, 0xFF34D399);
            }
            case "autoMemoryTrim" -> {
                // RAM chip module with emerald status pins
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 7, cy - 5, 14, 10, 0xFF34D399);
                ctx.fill(cx - 4, cy - 2, cx + 4, cy + 2, 0xFF8B5CF6);
                ctx.fill(cx - 5, cy + 5, cx - 3, cy + 7, col);
                ctx.fill(cx - 1, cy + 5, cx + 1, cy + 7, col);
                ctx.fill(cx + 3, cy + 5, cx + 5, cy + 7, col);
            }
            case "noViewBob" -> {
                // Flat steady horizon line
                ctx.fill(cx - 8, cy - 1, cx + 8, cy + 1, 0xFF38BDF8);
                ctx.fill(cx - 2, cy - 3, cx + 2, cy + 3, 0xFFF8FAFC);
            }
            case "arrows" -> {
                // Diagonal bow arrow icon
                ctx.fill(cx - 5, cy + 3, cx + 5, cy + 5, 0xFFE2E8F0);
                ctx.fill(cx + 2, cy + 1, cx + 6, cy + 7, 0xFFFBBF24);
                ctx.fill(cx - 6, cy + 1, cx - 3, cy + 7, 0xFF94A3B8);
            }
            case "pearls" -> {
                // Glowing cyan-violet ender pearl orb
                MinevexUiDraw.drawRoundedRect(ctx, cx - 6, cy - 6, 12, 12, 0xFF0F766E);
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 6, cy - 6, 12, 12, 0xFF34D399);
                ctx.fill(cx - 3, cy - 3, cx + 1, cy + 1, 0xFFA855F7);
            }
            case "speed" -> {
                // Speedometer gauge arc + needle
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 7, cy - 5, 14, 10, 0xFF38BDF8);
                ctx.fill(cx, cy, cx + 5, cy - 3, 0xFF34D399);
                ctx.fill(cx - 1, cy, cx + 1, cy + 2, 0xFFF8FAFC);
            }
            case "ram" -> {
                // Memory usage bars
                ctx.fill(cx - 7, cy - 4, cx + 7, cy + 4, 0xFF1E293B);
                ctx.fill(cx - 6, cy - 3, cx + 2, cy + 3, 0xFF34D399);
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 7, cy - 4, 14, 8, 0xFF8B5CF6);
            }
            case "toggleSneak" -> {
                // Crouched arrow chevron badge
                ctx.fill(cx - 6, cy - 2, cx + 6, cy + 1, 0xFF38BDF8);
                ctx.fill(cx - 4, cy + 1, cx + 4, cy + 4, 0xFF38BDF8);
                ctx.fill(cx - 2, cy + 4, cx + 2, cy + 6, 0xFFA855F7);
            }
            case "lowShield" -> {
                // Compact lowered shield emblem
                ctx.fill(cx - 5, cy - 3, cx + 5, cy + 4, 0xFF64748B);
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 5, cy - 3, 10, 7, 0xFFE2E8F0);
                ctx.fill(cx - 3, cy + 4, cx + 3, cy + 6, 0xFF8B5CF6);
            }
            case "noPumpkinBlur" -> {
                // Clear pumpkin frame with emerald check
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 6, cy - 5, 12, 10, 0xFFF97316);
                ctx.fill(cx - 2, cy - 7, cx + 2, cy - 5, 0xFF34D399);
                ctx.fill(cx - 2, cy - 1, cx + 2, cy + 2, 0xFF34D399);
            }
            case "cleanOverlays" -> {
                // Crystal clear viewport rectangle
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 8, cy - 6, 16, 12, 0xFF38BDF8);
                ctx.fill(cx - 5, cy - 3, cx + 5, cy + 3, 0x3338BDF8);
            }
            case "noFog" -> {
                // Clear sun horizon with crisp sky
                ctx.fill(cx - 3, cy - 6, cx + 3, cy - 1, 0xFFFBBF24);
                ctx.fill(cx - 8, cy + 2, cx + 8, cy + 4, 0xFF38BDF8);
            }
            case "noWeather" -> {
                // Bright sun over dry ground
                ctx.fill(cx - 4, cy - 5, cx + 4, cy + 3, 0xFFFBBF24);
                ctx.fill(cx - 6, cy - 2, cx + 6, cy, 0xFFFEF08A);
            }
            case "noClouds" -> {
                // Clean open sky box
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 8, cy - 5, 16, 10, 0xFF60A5FA);
                ctx.fill(cx - 5, cy - 1, cx + 5, cy + 1, 0xFF38BDF8);
            }
            case "noBlockParticles" -> {
                // Clean solid cube without shatter dust
                ctx.fill(cx - 5, cy - 5, cx + 5, cy + 5, 0xFF334155);
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 5, cy - 5, 10, 10, 0xFFA855F7);
            }
            case "attack-cooldown" -> {
                // Swing charge bar at full emerald
                ctx.fill(cx - 8, cy - 2, cx + 8, cy + 3, 0xFF1E293B);
                ctx.fill(cx - 7, cy - 1, cx + 7, cy + 2, 0xFF34D399);
            }
            case "crystals" -> {
                // End Crystal diamond gem
                ctx.fill(cx - 2, cy - 6, cx + 2, cy + 6, 0xFFC084FC);
                ctx.fill(cx - 6, cy - 2, cx + 6, cy + 2, 0xFFA855F7);
                ctx.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xFFF8FAFC);
            }
            case "biome" -> {
                // Leaf & terrain biome badge
                ctx.fill(cx - 6, cy - 4, cx + 6, cy + 1, 0xFF34D399);
                ctx.fill(cx - 6, cy + 1, cx + 6, cy + 5, 0xFF92400E);
            }
            case "clock" -> {
                // Clock dial with hands
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 6, cy - 6, 12, 12, 0xFFA855F7);
                ctx.fill(cx - 1, cy - 4, cx + 1, cy + 1, 0xFFF8FAFC);
                ctx.fill(cx, cy, cx + 4, cy + 2, 0xFF38BDF8);
            }
            case "nether-coords" -> {
                // Crimson portal frame icon
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 6, cy - 6, 12, 12, 0xFF7C3AED);
                ctx.fill(cx - 4, cy - 4, cx + 4, cy + 4, 0x88C084FC);
            }
            case "minevexBackground" -> {
                // Panorama mountain landscape frame
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 9, cy - 6, 18, 12, col);
                ctx.fill(cx - 7, cy + 2, cx - 2, cy + 5, 0xFF8B5CF6);
                ctx.fill(cx - 5, cy, cx - 3, cy + 2, 0xFF8B5CF6);
                ctx.fill(cx, cy + 1, cx + 7, cy + 5, 0xFF38BDF8);
                ctx.fill(cx + 2, cy - 2, cx + 5, cy + 1, 0xFF38BDF8);
            }
            case "minevexGuiTheme" -> {
                // Layered window UI theme icon
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 9, cy - 6, 18, 12, col);
                ctx.fill(cx - 8, cy - 5, cx + 8, cy - 2, 0xFF8B5CF6);
                ctx.fill(cx - 6, cy, cx + 2, cy + 2, 0xFF38BDF8);
                ctx.fill(cx - 6, cy + 3, cx + 5, cy + 4, col);
            }
            case "customTitleScreen" -> {
                // Star/home title layout icon
                ctx.fill(cx - 1, cy - 8, cx + 1, cy + 8, 0xFFC084FC);
                ctx.fill(cx - 8, cy - 1, cx + 8, cy + 1, 0xFFC084FC);
                ctx.fill(cx - 3, cy - 3, cx + 3, cy + 3, 0xFFF8FAFC);
            }
            default -> {
                MinevexUiDraw.drawRoundedOutline(ctx, cx - 7, cy - 6, 14, 12, col);
                ctx.fill(cx - 4, cy - 3, cx + 4, cy - 1, 0xFF8B5CF6);
                ctx.fill(cx - 4, cy + 1, cx + 2, cy + 3, col);
            }
        }
    }

    private void drawTruncated(DrawContext ctx, String text, int x, int y, int maxW, int color) {
        String value = text;
        while (value.length() > 1 && this.textRenderer.getWidth(value) > maxW) {
            value = value.substring(0, value.length() - 1);
        }
        ctx.drawTextWithShadow(this.textRenderer, value, x, y, color);
    }

    private void drawActionBtn(DrawContext ctx, int x, int y, int w, int h, String label, int mx, int my, int baseBg, int fg) {
        boolean hov = mx >= x && mx <= x + w && my >= y && my <= y + h;
        boolean primary = baseBg == 0xFF8B5CF6 || baseBg == 0xFF7C3AED;
        int tile = primary ? (hov ? MinevexUiDraw.CHROME_BTN_PRIMARY_HOVER : MinevexUiDraw.CHROME_BTN_PRIMARY)
                : (hov ? MinevexUiDraw.CHROME_BTN_HOVER : MinevexUiDraw.CHROME_BTN);
        MinevexUiDraw.drawNineSlice(ctx, tile, x, y, w, h);
        ctx.drawCenteredTextWithShadow(this.textRenderer, label, x + w / 2, y + 6, fg);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = click.x();
        double my = click.y();
        int panelW = getPanelW();
        int panelX = (this.width - panelW) / 2;
        int panelY = getPanelY();
        int top = getCardAreaTop();
        int bottom = getCardAreaBottom();

        if (click.button() == 1 && my >= top && my <= bottom) {
            for (ToolCard c : computeCards(panelX)) {
                if (c.y + c.h < top || c.y > bottom) continue;
                if (c.hit(mx, my)) {
                    if (this.client != null) {
                        this.client.setScreen(new MinevexToolSettingsScreen(config, this, c.key));
                    }
                    return true;
                }
            }
            return super.mouseClicked(click, doubled);
        }
        if (click.button() != 0) return super.mouseClicked(click, doubled);

        // Profile Folder & Cosmetics icon header buttons
        int iconSize = 20;
        int cosX = panelX + panelW - iconSize - 14;
        int cosY = panelY + 10;
        int dirX = cosX - iconSize - 5;
        int dirY = cosY;
        if (mx >= dirX && mx <= dirX + iconSize && my >= dirY && my <= dirY + iconSize) {
            MinevexTopIconButton.openProfileDirectory(this.client);
            return true;
        }
        if (mx >= cosX && mx <= cosX + iconSize && my >= cosY && my <= cosY + iconSize) {
            if (this.client != null) {
                this.client.setScreen(new MinevexCosmeticsScreen(config, this));
            }
            return true;
        }

        // Category Filter Tabs + Search Bar hit testing
        int tabY = panelY + 38;
        int tabX = panelX + 14;
        for (int i = 0; i < TABS.length; i++) {
            int tw = Math.max(42, this.textRenderer.getWidth(TABS[i]) + 14);
            if (mx >= tabX && mx <= tabX + tw && my >= tabY && my <= tabY + 18) {
                activeTab = i;
                scroll = 0;
                if (this.searchField != null) this.searchField.setFocused(false);
                this.setFocused(null);
                return true;
            }
            tabX += tw + 4;
        }

        int searchW = Math.max(84, (panelX + panelW - 14) - tabX - 4);
        int searchX = panelX + panelW - 14 - searchW;
        if (mx >= searchX && mx <= searchX + searchW && my >= tabY && my <= tabY + 18) {
            if (!this.searchQuery.isEmpty() && mx >= searchX + searchW - 16) {
                this.searchQuery = "";
                if (this.searchField != null) this.searchField.setText("");
                this.scroll = 0;
            }
            if (this.searchField != null) {
                this.setFocused(this.searchField);
                this.searchField.setFocused(true);
            }
            return true;
        } else if (this.searchField != null && this.searchField.isFocused()) {
            this.searchField.setFocused(false);
            this.setFocused(null);
        }

        // Scrollbar click/drag
        int sbX = panelX + panelW - 14;
        if (mx >= sbX - 2 && mx <= sbX + 10 && my >= top && my <= bottom && getMaxScroll() > 0) {
            draggingScroll = true;
            float ratio = (float) Math.max(0.0, Math.min(1.0, (my - top) / (double) Math.max(1, bottom - top)));
            scroll = Math.round(ratio * getMaxScroll());
            return true;
        }

        // Card clicks (gear opens settings, rest toggles ON/OFF)
        if (my >= top && my <= bottom) {
            for (ToolCard c : computeCards(panelX)) {
                if (c.y + c.h < top || c.y > bottom) continue;
                if (c.hitGear(mx, my)) {
                    if (this.client != null) {
                        this.client.setScreen(new MinevexToolSettingsScreen(config, this, c.key));
                    }
                    return true;
                }
                if (c.hit(mx, my)) {
                    toggleSetting(c.key);
                    return true;
                }
            }
        }

        // Bottom Action Bar
        int actY = panelY + getPanelH() - 28;
        int actW = (panelW - 40) / 3;
        if (my >= actY && my <= actY + 20) {
            if (mx >= panelX + 14 && mx <= panelX + 14 + actW) {
                if (this.client != null) this.client.setScreen(new MinevexHudScreen(config, this));
                return true;
            }
            if (mx >= panelX + 20 + actW && mx <= panelX + 20 + actW * 2) {
                config.resetClientSettings();
                config.save();
                return true;
            }
            if (mx >= panelX + 26 + actW * 2 && mx <= panelX + 26 + actW * 3) {
                close();
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        if (draggingScroll && getMaxScroll() > 0) {
            int top = getCardAreaTop();
            int bottom = getCardAreaBottom();
            float ratio = (float) Math.max(0.0, Math.min(1.0, (click.y() - top) / (double) Math.max(1, bottom - top)));
            scroll = Math.round(ratio * getMaxScroll());
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        draggingScroll = false;
        return super.mouseReleased(click);
    }

    @Override
    public void close() {
        config.save();
        if (this.client != null) {
            this.client.setScreen(parent);
        }
    }
}
