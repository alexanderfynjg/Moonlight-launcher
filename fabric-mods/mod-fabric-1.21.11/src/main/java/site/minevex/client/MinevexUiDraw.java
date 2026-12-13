package site.minevex.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/**
 * Shared dark-glass UI drawing helpers for Minevex Client menus (Title, Pause, Settings, Containers, HUD).
 */
public final class MinevexUiDraw {
    private MinevexUiDraw() {}

    public static final Identifier MENU_BG = Identifier.of("minevex-client", "textures/gui/title_bg.png");
    public static final Identifier TOPBAR_BRAND = Identifier.of("minevex-client", "textures/gui/minevex_topbar_brand.png");
    public static final Identifier MOD_ICONS_ATLAS = Identifier.of("minevex-client", "textures/gui/minevex_mod_icons.png");
    public static final Identifier UI_CHROME = Identifier.of("minevex-client", "textures/gui/minevex_ui_chrome.png");
    public static final Identifier COSMETICS_ART = Identifier.of("minevex-client", "textures/gui/minevex_cosmetics_art.png");
    public static final Identifier BTN_ICONS = Identifier.of("minevex-client", "textures/gui/minevex_btn_icons.png");

    // 9-slice tile indices inside minevex_ui_chrome.png (256x256, 4x4 grid of 64x64)
    public static final int CHROME_MODAL = 0;
    public static final int CHROME_CARD = 1;
    public static final int CHROME_CARD_HOVER = 2;
    public static final int CHROME_CARD_ACTIVE = 3;
    public static final int CHROME_BTN = 4;
    public static final int CHROME_BTN_HOVER = 5;
    public static final int CHROME_BTN_PRIMARY = 6;
    public static final int CHROME_BTN_PRIMARY_HOVER = 7;
    public static final int CHROME_BTN_DANGER = 8;
    public static final int CHROME_BTN_DANGER_HOVER = 9;
    public static final int CHROME_BTN_MUTED = 10;
    public static final int CHROME_TOP_PILL = 11;

    // Gray monochrome button icons inside minevex_btn_icons.png (256x128, 8x4 grid of 32x32)
    public static final int BTN_ICON_USER = 0;
    public static final int BTN_ICON_USERS = 1;
    public static final int BTN_ICON_PLAY = 2;
    public static final int BTN_ICON_GLOBE = 3;
    public static final int BTN_ICON_GRID = 4;
    public static final int BTN_ICON_GEAR = 5;
    public static final int BTN_ICON_POWER = 6;
    public static final int BTN_ICON_COSMETICS = 7;
    public static final int BTN_ICON_TROPHY = 8;
    public static final int BTN_ICON_CHART = 9;
    public static final int BTN_ICON_BUG = 10;
    public static final int BTN_ICON_SEARCH = 11;
    public static final int BTN_ICON_FOLDER = 12;
    public static final int BTN_ICON_SLIDERS = 13;
    public static final int BTN_ICON_LANG = 14;
    public static final int BTN_ICON_ACCESS = 15;
    public static final int BTN_ICON_FPS = 16;
    public static final int BTN_ICON_RAM = 17;

    public static final int ICON_SLIDERS = 55;
    public static final int ICON_COSMETICS_BLOCKED = 56;
    public static final int ICON_FOLDER = 57;
    public static final int ICON_HUD = 58;
    public static final int ICON_CAPE = 59;
    public static final int ICON_AURA = 60;
    public static final int ICON_TAG = 61;
    public static final int ICON_BLOCK_BADGE = 62;
    public static final int ICON_MINEVEX_V = 63;

    /** Renders a true anti-aliased 9-slice sleek rounded dark card/button from minevex_ui_chrome.png. */
    public static void drawNineSlice(DrawContext ctx, int tileIdx, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return;
        int safe = Math.max(0, Math.min(11, tileIdx));
        int tx = (safe % 4) * 64;
        int ty = (safe / 4) * 64;
        int sc = 16;
        int dc = Math.max(2, Math.min(8, Math.min(w / 2, h / 2)));
        int midW = Math.max(0, w - dc * 2);
        int midH = Math.max(0, h - dc * 2);
        int smW = 64 - sc * 2;
        int smH = 64 - sc * 2;

        // 4 corners
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, UI_CHROME, x, y, tx, ty, dc, dc, sc, sc, 256, 256);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, UI_CHROME, x + w - dc, y, tx + 64 - sc, ty, dc, dc, sc, sc, 256, 256);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, UI_CHROME, x, y + h - dc, tx, ty + 64 - sc, dc, dc, sc, sc, 256, 256);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, UI_CHROME, x + w - dc, y + h - dc, tx + 64 - sc, ty + 64 - sc, dc, dc, sc, sc, 256, 256);
        // Edges & center
        if (midW > 0) {
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, UI_CHROME, x + dc, y, tx + sc, ty, midW, dc, smW, sc, 256, 256);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, UI_CHROME, x + dc, y + h - dc, tx + sc, ty + 64 - sc, midW, dc, smW, sc, 256, 256);
        }
        if (midH > 0) {
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, UI_CHROME, x, y + dc, tx, ty + sc, dc, midH, sc, smH, 256, 256);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, UI_CHROME, x + w - dc, y + dc, tx + 64 - sc, ty + sc, dc, midH, sc, smH, 256, 256);
        }
        if (midW > 0 && midH > 0) {
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, UI_CHROME, x + dc, y + dc, tx + sc, ty + sc, midW, midH, smW, smH, 256, 256);
        }
    }

    /** Renders a crisp gray monochrome button icon from minevex_btn_icons.png (256x128, 8x4 of 32x32). */
    public static void drawBtnIcon(DrawContext ctx, int iconIdx, int x, int y, int drawSize) {
        if (iconIdx < 0) return;
        int safe = Math.max(0, Math.min(31, iconIdx));
        int u = (safe % 8) * 32;
        int v = (safe / 8) * 32;
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, BTN_ICONS, x, y, (float) u, (float) v, drawSize, drawSize, 32, 32, 256, 128);
    }

    public static int btnIconForLabel(String rawLower) {
        if (rawLower == null || rawLower.isEmpty()) return -1;
        if (rawLower.contains("singleplayer")) return BTN_ICON_USER;
        if (rawLower.contains("multiplayer")) return BTN_ICON_USERS;
        if (rawLower.contains("minevexsmp") || rawLower.contains("back to game") || rawLower.equals("join server")) return BTN_ICON_PLAY;
        if (rawLower.contains("realms") || rawLower.contains("minevex.site") || rawLower.contains("open to lan")) return BTN_ICON_GLOBE;
        if (rawLower.equals("mods") || rawLower.contains("minevex mods") || rawLower.contains("mod menu")) return BTN_ICON_GRID;
        if (rawLower.contains("options") || rawLower.contains("settings")) return BTN_ICON_GEAR;
        if (rawLower.contains("cosmetics") || rawLower.contains("wardrobe") || rawLower.contains("customize")) return BTN_ICON_COSMETICS;
        if (rawLower.contains("quit") || rawLower.contains("disconnect")) return BTN_ICON_POWER;
        if (rawLower.contains("advancement")) return BTN_ICON_TROPHY;
        if (rawLower.contains("statistic")) return BTN_ICON_CHART;
        if (rawLower.contains("bug") || rawLower.contains("feedback")) return BTN_ICON_BUG;
        return -1;
    }

    /** Renders real bespoke 128x128 Cape, Aura, Tag, or Store preview artwork from minevex_cosmetics_art.png. */
    public static void drawCosmeticArt(DrawContext ctx, int artIdx, int x, int y, int drawSize) {
        int safe = Math.max(0, Math.min(15, artIdx));
        int u = (safe % 4) * 128;
        int v = (safe / 4) * 128;
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, COSMETICS_ART, x, y, (float) u, (float) v, drawSize, drawSize, 128, 128, 512, 512);
    }

    public static int cosmeticArtIndexFor(String id) {
        if (id == null) return 0;
        return switch (id) {
            case "obsidian_cape" -> 0;
            case "nebula_cape" -> 1;
            case "cyber_cape" -> 2;
            case "emerald_cape" -> 3;
            case "amethyst_halo" -> 4;
            case "dragon_void" -> 5;
            case "frost_ring" -> 6;
            case "solar_spark" -> 7;
            case "thunder_pulse" -> 8;
            case "sakura_bloom" -> 9;
            case "tag_mvx" -> 10;
            case "tag_pvp" -> 11;
            case "tag_og" -> 12;
            case "paid_wings", "paid_katana" -> 13;
            case "paid_cloak", "paid_crown" -> 14;
            default -> 15;
        };
    }

    /** Renders a silky-smooth anti-aliased icon from our 512x512 (8x8 grid of 64x64) vector PNG atlas. */
    public static void drawSmoothAtlasIcon(DrawContext ctx, int iconIdx, int x, int y, int drawSize) {
        int safe = Math.max(0, Math.min(63, iconIdx));
        int u = (safe % 8) * 64;
        int v = (safe / 8) * 64;
        ctx.drawTexture(
                RenderPipelines.GUI_TEXTURED,
                MOD_ICONS_ATLAS,
                x, y,
                (float) u, (float) v,
                drawSize, drawSize,
                64, 64,
                512, 512
        );
    }

    /** Maps every Minevex tool key to its bespoke non-pixelated icon index in minevex_mod_icons.png. */
    public static int iconIndexForTool(String key) {
        if (key == null) return ICON_MINEVEX_V;
        return switch (key) {
            case "lowFire" -> 0;
            case "fps" -> 1;
            case "cps" -> 2;
            case "rustNativeBoost" -> 3;
            case "dynamicFps" -> 4;
            case "fullbright" -> 5;
            case "reduceParticles" -> 6;
            case "noBlockParticles" -> 7;
            case "noFog" -> 8;
            case "noWeather" -> 9;
            case "noClouds" -> 10;
            case "cleanOverlays" -> 11;
            case "autoMemoryTrim" -> 12;
            case "noViewBob" -> 13;
            case "health-indicator" -> 14;
            case "toggleSprint" -> 15;
            case "toggleSneak" -> 16;
            case "lowShield" -> 17;
            case "noHurtCam" -> 18;
            case "noPumpkinBlur" -> 19;
            case "attack-cooldown" -> 20;
            case "reach" -> 21;
            case "combo" -> 22;
            case "totems" -> 23;
            case "crystals" -> 24;
            case "arrows" -> 25;
            case "pearls" -> 26;
            case "hitboxes" -> 27;
            case "hitboxEyeLevel" -> 28;
            case "hitboxLookVector" -> 29;
            case "freelook" -> 30;
            case "zoom" -> 31;
            case "coords" -> 32;
            case "nether-coords" -> 33;
            case "biome" -> 34;
            case "clock" -> 35;
            case "compass" -> 36;
            case "speed" -> 37;
            case "ram" -> 38;
            case "server" -> 39;
            case "keystrokes" -> 40;
            case "armor" -> 41;
            case "inventoryHud" -> 42;
            case "potions" -> 43;
            case "stopwatch" -> 44;
            case "session-stats" -> 45;
            case "crosshair" -> 46;
            case "clientTabBadge" -> 47;
            case "discordRpc" -> 48;
            case "minevexBackground" -> 49;
            case "minevexGuiTheme" -> 50;
            case "inventoryTheme" -> 51;
            case "customTitleScreen" -> 52;
            case "inventoryShowArmor" -> 53;
            case "inventoryShowDurabilityNumbers" -> 54;
            default -> ICON_MINEVEX_V;
        };
    }

    /** Backdrop opacity from the per-tool settings, always in 0..1. */
    public static float menuOpacity() {
        return Math.max(0.0f, Math.min(1.0f, MinevexClientMod.CONFIG.toolSettings.menuBackgroundOpacity));
    }

    /** Applies the backdrop opacity to an ARGB color without touching its RGB channels. */
    public static int scaleAlpha(int argb, float opacity) {
        int a = (argb >>> 24) & 0xFF;
        return ((Math.round(a * Math.max(0.0f, Math.min(1.0f, opacity))) & 0xFF) << 24) | (argb & 0xFFFFFF);
    }

    /** Obsidian wash used above the custom texture on menu backdrops. */
    public static void drawBackdropWash(DrawContext ctx, int w, int h, int startArgb, int endArgb) {
        float opacity = menuOpacity();
        ctx.fillGradient(0, 0, w, h, scaleAlpha(startArgb, opacity), scaleAlpha(endArgb, opacity));
    }

    /** Draws a crisp 1px-clipped rounded rectangle (Lunar/Feather client style, zero texture overhead). */
    public static void drawRoundedRect(DrawContext ctx, int x, int y, int w, int h, int color) {
        if (w <= 2 || h <= 2) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }
        ctx.fill(x + 1, y, x + w - 1, y + h, color);
        ctx.fill(x, y + 1, x + 1, y + h - 1, color);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /** Draws a crisp 1px rounded outline matching {@link #drawRoundedRect}. */
    public static void drawRoundedOutline(DrawContext ctx, int x, int y, int w, int h, int color) {
        if (w <= 2 || h <= 2) return;
        ctx.fill(x + 1, y, x + w - 1, y + 1, color);
        ctx.fill(x + 1, y + h - 1, x + w - 1, y + h, color);
        ctx.fill(x, y + 1, x + 1, y + h - 1, color);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /**
     * Smoothly animated panoramic background (slow horizontal Ken Burns pan + gentle breathing zoom
     * + drifting amethyst/cyan aurora star particles) for the Title Screen & out-of-world menus.
     */
    public static void drawAnimatedPanoramaBackground(DrawContext ctx, int w, int h, int washTop, int washBottom) {
        double sec = (System.currentTimeMillis() % 1_200_000L) / 1000.0;
        // Gentle zoom breathing (1.10x to 1.16x) and slow panoramic drift
        double zoom = 1.13 + 0.03 * Math.sin(sec * 0.22);
        int texW = Math.max(w + 20, (int) Math.round(w * zoom));
        int texH = Math.max(h + 20, (int) Math.round(h * zoom));
        float maxU = Math.max(1f, texW - w);
        float maxV = Math.max(1f, texH - h);
        float u = (float) ((0.5 + 0.45 * Math.sin(sec * 0.14)) * maxU);
        float v = (float) ((0.5 + 0.35 * Math.cos(sec * 0.11)) * maxV);

        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, MENU_BG, 0, 0, u, v, w, h, texW, texH);
        drawBackdropWash(ctx, w, h, washTop, washBottom);

        // Subtle animated aurora shimmer wave at the top
        float auroraPulse = (float) (0.7 + 0.3 * Math.sin(sec * 0.8));
        ctx.fillGradient(0, 0, w, Math.min(120, h / 3),
                scaleAlpha(0x308B5CF6, menuOpacity() * auroraPulse), 0x00000000);

        // 32 lightweight floating amethyst/cyan star particles (zero allocation)
        for (int i = 0; i < 32; i++) {
            double seed = i * 1.61803398875;
            double speed = 6.0 + (i % 5) * 3.2;
            double pxNorm = ((seed * 13.37) % 1.0 + 1.0) % 1.0;
            double sway = Math.sin(sec * (0.4 + (i % 3) * 0.2) + seed * 6.0) * 14.0;
            int px = (int) (pxNorm * w + sway);
            int py = (int) ((h - ((sec * speed + seed * 97.0) % (h + 24))) + 12);
            if (px < 0 || px >= w || py < 0 || py >= h) continue;
            double twinkle = 0.35 + 0.65 * (0.5 + 0.5 * Math.sin(sec * (1.4 + (i % 4) * 0.45) + seed * 9.0));
            int alpha = Math.max(20, Math.min(185, (int) Math.round(165 * twinkle * menuOpacity())));
            int rgb = (i % 3 == 0) ? 0xA78BFA : ((i % 3 == 1) ? 0x38BDF8 : 0xF8FAFC);
            int sz = (i % 5 == 0) ? 2 : 1;
            ctx.fill(px, py, px + sz, py + sz, (alpha << 24) | rgb);
        }
    }

    /**
     * Shared menu backdrop:
     * - Inside a live Minecraft world (ESC, in-game Settings, Mod Menu, Cosmetics): transparent tinted glass
     *   so the live world remains visible behind the menu.
     * - Out of world (Title Screen / Main Menu): smoothly animated panoramic Minevex artwork.
     */
    public static void drawMenuBackground(DrawContext ctx, int w, int h, boolean bgOn) {
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean inWorld = mc != null && mc.world != null;
        if (inWorld) {
            // Crisp translucent dark glass wash over live gameplay (keeps world visible!)
            drawBackdropWash(ctx, w, h, 0x5C070B16, 0x8C070B16);
            ctx.fillGradient(0, 0, w, Math.min(84, h / 4), scaleAlpha(0x1E8B5CF6, menuOpacity()), 0x00000000);
            return;
        }
        if (bgOn) {
            drawAnimatedPanoramaBackground(ctx, w, h, 0x82070B16, 0xDF070B16);
        } else {
            drawBackdropWash(ctx, w, h, 0xFF070B16, 0xFF0F172A);
            ctx.fillGradient(0, 0, w, Math.min(110, h / 3), scaleAlpha(0x288B5CF6, menuOpacity()), 0x00000000);
        }
    }

    public static void drawMiniEmblemWithShadow(DrawContext ctx, int x, int y, int s) {
        int shadow = 0xE604060A;
        int sx = x + 1;
        int sy = y + 1;
        // Dark drop shadow shifted (+1,+1) behind both wings & tip so emblem pops sharply in TAB
        ctx.fill(sx, sy, sx + s, sy + s * 2, shadow);
        ctx.fill(sx + s, sy + s * 2, sx + s * 2, sy + s * 4, shadow);
        ctx.fill(sx + s * 2, sy + s * 4, sx + s * 3, sy + s * 5, shadow);
        ctx.fill(sx + s * 6, sy, sx + s * 7, sy + s * 2, shadow);
        ctx.fill(sx + s * 5, sy + s * 2, sx + s * 6, sy + s * 4, shadow);
        ctx.fill(sx + s * 4, sy + s * 4, sx + s * 5, sy + s * 5, shadow);
        ctx.fill(sx + s * 3, sy + s * 5, sx + s * 4, sy + s * 6, shadow);
        drawMiniEmblem(ctx, x, y, s);
    }

    public static void drawMiniEmblem(DrawContext ctx, int x, int y, int s) {
        int purple = 0xFF8B5CF6;
        int cyan = 0xFF38BDF8;
        int white = 0xFFF8FAFC;
        // Left wing
        ctx.fill(x, y, x + s, y + s * 2, purple);
        ctx.fill(x + s, y + s * 2, x + s * 2, y + s * 4, purple);
        ctx.fill(x + s * 2, y + s * 4, x + s * 3, y + s * 5, purple);
        // Right wing
        ctx.fill(x + s * 6, y, x + s * 7, y + s * 2, cyan);
        ctx.fill(x + s * 5, y + s * 2, x + s * 6, y + s * 4, cyan);
        ctx.fill(x + s * 4, y + s * 4, x + s * 5, y + s * 5, cyan);
        // Tip
        ctx.fill(x + s * 3, y + s * 5, x + s * 4, y + s * 6, white);
    }

    public static void drawTopBar(DrawContext ctx, TextRenderer tr, int screenW, String rightSubtitle) {
        drawTopBar(ctx, tr, screenW, rightSubtitle, 118);
    }

    public static void drawTopBar(DrawContext ctx, TextRenderer tr, int screenW, String rightSubtitle, int rightInset) {
        // Floating rounded-glass brand pill on top-left (matches Minevex PC & Mobile Launcher header!)
        drawNineSlice(ctx, CHROME_TOP_PILL, 8, 5, 156, 24);
        ctx.drawTexture(
                RenderPipelines.GUI_TEXTURED,
                TOPBAR_BRAND,
                14, 9,
                0.0f, 0.0f,
                140, 17,
                512, 64,
                512, 64
        );
        // Floating rounded-glass player/utility pill on top-right
        int subW = (tr != null && rightSubtitle != null && !rightSubtitle.isEmpty()) ? tr.getWidth(rightSubtitle) : 0;
        int pillW = Math.max(106, rightInset + subW + (subW > 0 ? 14 : 0));
        int pillX = screenW - pillW - 6;
        if (pillX > 172) {
            drawNineSlice(ctx, CHROME_TOP_PILL, pillX, 5, pillW, 24);
            if (tr != null && subW > 0) {
                ctx.drawTextWithShadow(tr, rightSubtitle, pillX + 10, 13, 0xFFD4D4D8);
            }
        }
    }

    public static void drawGlassCard(DrawContext ctx, int x, int y, int w, int h) {
        // Smooth anti-aliased frosted-obsidian glass modal (16px rounded corners, zero boxy edges!)
        drawNineSlice(ctx, CHROME_MODAL, x, y, w, h);
    }

    /**
     * Renders the player's real skin (64x64 base + outer layers), real equipped HD Cape,
     * and live animated equipped Aura directly in the open Main Menu scene (works 100% offline!).
     */
    public static void drawPlayerShowcase(DrawContext ctx, int cx, int feetY, int pxScale,
                                          Identifier skinTex, Identifier capeTex, String auraId) {
        int s = Math.max(2, Math.min(4, pxScale));
        double t = (System.currentTimeMillis() % 60000L) / 1000.0;
        int bob = (int) Math.round(Math.sin(t * 2.2) * 1.5);
        int headW = 8 * s, headH = 8 * s;
        int bodyW = 8 * s, bodyH = 12 * s;
        int armW = 4 * s, armH = 12 * s;
        int legW = 4 * s, legH = 12 * s;

        int legY = feetY - legH + bob;
        int bodyY = legY - bodyH;
        int headY = bodyY - headH;
        int bodyX = cx - bodyW / 2;

        // Soft ground shadow directly beneath feet
        ctx.fill(cx - bodyW - 2, feetY - 1, cx + bodyW + 2, feetY + 2, 0x55000000);
        ctx.fill(cx - bodyW + 3, feetY - 2, cx + bodyW - 3, feetY + 3, 0x66000000);

        // 1. Live animated Aura back rings & floating particles (works 100% offline!)
        boolean hasAura = auraId != null && !auraId.isEmpty() && !"none".equals(auraId);
        int auraPrimary = 0xFFA78BFA;
        int auraSecondary = 0xFF38BDF8;
        if (hasAura) {
            switch (auraId) {
                case "dragon_void" -> { auraPrimary = 0xFFA855F7; auraSecondary = 0xFFE879F9; }
                case "frost_ring" -> { auraPrimary = 0xFF38BDF8; auraSecondary = 0xFFE0F2FE; }
                case "solar_spark" -> { auraPrimary = 0xFFFBBF24; auraSecondary = 0xFFF97316; }
                case "thunder_pulse" -> { auraPrimary = 0xFF0EA5E9; auraSecondary = 0xFFBAE6FD; }
                case "sakura_bloom" -> { auraPrimary = 0xFFF472B6; auraSecondary = 0xFFFBCFE8; }
                default -> { auraPrimary = 0xFFC084FC; auraSecondary = 0xFF38BDF8; }
            }
            drawAuraOrbit(ctx, cx, bodyY + bodyH / 2, bodyW + 14, 7, t * 1.8, auraPrimary, false);
            drawAuraOrbit(ctx, cx, feetY - 4, bodyW + 18, 6, -t * 1.4, auraSecondary, false);
        }

        // 2. Real equipped HD Cape gently swaying behind the character (128x64 texture, front UV 2,2 size 20x32)
        if (capeTex != null) {
            int capeW = (int) Math.round(10 * s * 0.96);
            int capeH = (int) Math.round(16 * s * 0.98);
            int swayX = (int) Math.round(Math.sin(t * 2.4) * 2.0);
            int capeX = cx - bodyW / 2 + 4 * s + swayX;
            int capeY = bodyY + 1;
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, capeTex, capeX, capeY, 2.0f, 2.0f, capeW, capeH, 20, 32, 128, 64);
        }

        // 3. Real Player Skin (64x64 base + outer overlay layers!)
        if (skinTex != null) {
            // Right & Left Legs (base + outer pants)
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX, legY, 4.0f, 20.0f, legW, legH, 4, 12, 64, 64);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX + legW, legY, 20.0f, 52.0f, legW, legH, 4, 12, 64, 64);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX, legY, 4.0f, 36.0f, legW, legH, 4, 12, 64, 64);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX + legW, legY, 4.0f, 52.0f, legW, legH, 4, 12, 64, 64);

            // Torso (base + outer jacket)
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX, bodyY, 20.0f, 20.0f, bodyW, bodyH, 8, 12, 64, 64);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX, bodyY, 20.0f, 36.0f, bodyW, bodyH, 8, 12, 64, 64);

            // Arms (base + outer sleeves)
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX - armW, bodyY, 44.0f, 20.0f, armW, armH, 4, 12, 64, 64);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX + bodyW, bodyY, 36.0f, 52.0f, armW, armH, 4, 12, 64, 64);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX - armW, bodyY, 44.0f, 36.0f, armW, armH, 4, 12, 64, 64);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX + bodyW, bodyY, 52.0f, 52.0f, armW, armH, 4, 12, 64, 64);

            // Head (base + outer hat layer)
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX, headY, 8.0f, 8.0f, headW, headH, 8, 8, 64, 64);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, skinTex, bodyX - 1, headY - 1, 40.0f, 8.0f, headW + 2, headH + 2, 8, 8, 64, 64);
        }

        // 4. Foreground Aura orbit arcs & floating glowing particles in front of player
        if (hasAura) {
            drawAuraOrbit(ctx, cx, bodyY + bodyH / 2, bodyW + 14, 7, t * 1.8, auraPrimary, true);
            drawAuraOrbit(ctx, cx, feetY - 4, bodyW + 18, 6, -t * 1.4, auraSecondary, true);
            for (int p = 0; p < 6; p++) {
                double ang = t * 1.3 + p * 1.05;
                int px = cx + (int) Math.round(Math.cos(ang) * (bodyW + 12 + (p % 2) * 6));
                int py = headY + 6 + (int) Math.round(((t * 14 + p * 19) % (headH + bodyH + legH - 10)));
                int col = (p % 2 == 0) ? auraPrimary : auraSecondary;
                ctx.fill(px, py, px + 2, py + 2, col);
            }
        }
    }

    private static void drawAuraOrbit(DrawContext ctx, int cx, int cy, int rx, int ry, double phase, int argb, boolean frontHalf) {
        int steps = 28;
        int soft = (0x88 << 24) | (argb & 0xFFFFFF);
        for (int i = 0; i < steps; i++) {
            double a = (i / (double) steps) * Math.PI * 2.0 + phase;
            double sinA = Math.sin(a);
            if (frontHalf ? (sinA < 0.0) : (sinA >= 0.0)) continue;
            int px = cx + (int) Math.round(Math.cos(a) * rx);
            int py = cy + (int) Math.round(sinA * ry);
            ctx.fill(px, py, px + 2, py + 2, frontHalf ? argb : soft);
        }
    }

    public static void drawContainerSlot(DrawContext ctx, int x, int y) {
        // 18x18 obsidian recessed slot matching Minevex Client palette
        ctx.fill(x, y, x + 18, y + 18, 0x990A0F1E);
        ctx.fill(x, y, x + 18, y + 1, 0xFF1A2338);
        ctx.fill(x, y, x + 1, y + 18, 0xFF1A2338);
        ctx.fill(x, y + 17, x + 18, y + 18, 0xFF28344E);
        ctx.fill(x + 17, y, x + 18, y + 18, 0xFF28344E);
    }

    /** Crisp pixel folder icon for "Open Profile Folder" buttons. */
    public static void drawFolderIcon(DrawContext ctx, int cx, int cy, int col) {
        int dim = lerpColor(col, 0xFF0F172A, 0.30f);
        // Folder tab
        ctx.fill(cx - 5, cy - 4, cx - 1, cy - 3, col);
        // Folder body
        ctx.fill(cx - 5, cy - 3, cx + 5, cy + 4, dim);
        ctx.fill(cx - 5, cy - 1, cx + 5, cy + 4, col);
        // Subtle inner cutout line
        ctx.fill(cx - 4, cy - 2, cx + 4, cy - 1, 0x55070B16);
    }

    /** Crisp pixel cape/gem icon for "Open Cosmetics" buttons. */
    public static void drawCosmeticsIcon(DrawContext ctx, int cx, int cy, int col) {
        // Stylized waving cape silhouette with central Minevex diamond accent
        ctx.fill(cx - 4, cy - 5, cx + 4, cy - 4, col);
        ctx.fill(cx - 4, cy - 4, cx + 4, cy + 2, col);
        ctx.fill(cx - 5, cy + 2, cx + 5, cy + 5, col);
        ctx.fill(cx - 1, cy - 2, cx + 1, cy + 2, 0xFF0F172A);
        ctx.fill(cx, cy - 1, cx + 1, cy + 1, 0xFF38BDF8);
    }

    /** Crisp pixel gear icon for "Open Settings" buttons. */
    public static void drawSettingsGearIcon(DrawContext ctx, int cx, int cy, int col) {
        ctx.fill(cx - 3, cy - 3, cx + 3, cy + 3, col);
        ctx.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFF0F172A);
        // 4 cardinal teeth
        ctx.fill(cx - 1, cy - 5, cx + 1, cy - 3, col);
        ctx.fill(cx - 1, cy + 3, cx + 1, cy + 5, col);
        ctx.fill(cx - 5, cy - 1, cx - 3, cy + 1, col);
        ctx.fill(cx + 3, cy - 1, cx + 5, cy + 1, col);
        // 4 diagonal teeth
        ctx.fill(cx - 4, cy - 4, cx - 2, cy - 2, col);
        ctx.fill(cx + 2, cy - 4, cx + 4, cy - 2, col);
        ctx.fill(cx - 4, cy + 2, cx - 2, cy + 4, col);
        ctx.fill(cx + 2, cy + 2, cx + 4, cy + 4, col);
    }

    /** Crisp HUD layout frames icon for "Open HUD Editor" buttons. */
    public static void drawHudGridIcon(DrawContext ctx, int cx, int cy, int col) {
        drawRoundedOutline(ctx, cx - 5, cy - 4, 10, 8, col);
        ctx.fill(cx - 3, cy - 2, cx, cy, col);
        ctx.fill(cx + 1, cy - 2, cx + 3, cy + 2, col);
        ctx.fill(cx - 3, cy + 1, cx, cy + 2, 0xFF38BDF8);
    }

    public static int lerpColor(int a, int b, float t) {
        if (t <= 0f) return a;
        if (t >= 1f) return b;
        int aa = (a >>> 24) & 0xFF, ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        int oa = Math.round(aa + (ba - aa) * t);
        int or = Math.round(ar + (br - ar) * t);
        int og = Math.round(ag + (bg - ag) * t);
        int ob = Math.round(ab + (bb - ab) * t);
        return (oa << 24) | (or << 16) | (og << 8) | ob;
    }
}
