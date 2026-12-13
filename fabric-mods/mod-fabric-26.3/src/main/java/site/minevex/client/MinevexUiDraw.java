package site.minevex.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Shared dark-glass UI drawing helpers for Minevex Client menus (Title, Pause, Settings, Containers, HUD).
 */
public final class MinevexUiDraw {
    private MinevexUiDraw() {}

    public static final Identifier MENU_BG = Identifier.fromNamespaceAndPath("minevex-client", "textures/gui/title_bg.png");
    public static final Identifier TOPBAR_BRAND = Identifier.fromNamespaceAndPath("minevex-client", "textures/gui/minevex_topbar_brand.png");
    public static final Identifier MOD_ICONS_ATLAS = Identifier.fromNamespaceAndPath("minevex-client", "textures/gui/minevex_mod_icons.png");

    public static final int ICON_SLIDERS = 55;
    public static final int ICON_COSMETICS_BLOCKED = 56;
    public static final int ICON_FOLDER = 57;
    public static final int ICON_HUD = 58;
    public static final int ICON_CAPE = 59;
    public static final int ICON_AURA = 60;
    public static final int ICON_TAG = 61;
    public static final int ICON_BLOCK_BADGE = 62;
    public static final int ICON_MINEVEX_V = 63;

    /** Renders a silky-smooth anti-aliased icon from our 512x512 (8x8 grid of 64x64) vector PNG atlas. */
    public static void drawSmoothAtlasIcon(GuiGraphicsExtractor ctx, int iconIdx, int x, int y, int drawSize) {
        int safe = Math.max(0, Math.min(63, iconIdx));
        int u = (safe % 8) * 64;
        int v = (safe / 8) * 64;
        ctx.blit(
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
    public static void drawBackdropWash(GuiGraphicsExtractor ctx, int w, int h, int startArgb, int endArgb) {
        float opacity = menuOpacity();
        ctx.fillGradient(0, 0, w, h, scaleAlpha(startArgb, opacity), scaleAlpha(endArgb, opacity));
    }

    /** Draws a crisp 1px-clipped rounded rectangle (Lunar/Feather client style, zero texture overhead). */
    public static void drawRoundedRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int color) {
        if (w <= 2 || h <= 2) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }
        ctx.fill(x + 1, y, x + w - 1, y + h, color);
        ctx.fill(x, y + 1, x + 1, y + h - 1, color);
        ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /** Draws a crisp 1px rounded outline matching {@link #drawRoundedRect}. */
    public static void drawRoundedOutline(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int color) {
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
    public static void drawAnimatedPanoramaBackground(GuiGraphicsExtractor ctx, int w, int h, int washTop, int washBottom) {
        double sec = (System.currentTimeMillis() % 1_200_000L) / 1000.0;
        // Gentle zoom breathing (1.10x to 1.16x) and slow panoramic drift
        double zoom = 1.13 + 0.03 * Math.sin(sec * 0.22);
        int texW = Math.max(w + 20, (int) Math.round(w * zoom));
        int texH = Math.max(h + 20, (int) Math.round(h * zoom));
        float maxU = Math.max(1f, texW - w);
        float maxV = Math.max(1f, texH - h);
        float u = (float) ((0.5 + 0.45 * Math.sin(sec * 0.14)) * maxU);
        float v = (float) ((0.5 + 0.35 * Math.cos(sec * 0.11)) * maxV);

        ctx.blit(RenderPipelines.GUI_TEXTURED, MENU_BG, 0, 0, u, v, w, h, texW, texH);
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
    public static void drawMenuBackground(GuiGraphicsExtractor ctx, int w, int h, boolean bgOn) {
        Minecraft mc = Minecraft.getInstance();
        boolean inWorld = mc != null && mc.level != null;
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

    public static void drawMiniEmblemWithShadow(GuiGraphicsExtractor ctx, int x, int y, int s) {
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

    public static void drawMiniEmblem(GuiGraphicsExtractor ctx, int x, int y, int s) {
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

    public static void drawTopBar(GuiGraphicsExtractor ctx, Font tr, int screenW, String rightSubtitle) {
        drawTopBar(ctx, tr, screenW, rightSubtitle, 118);
    }

    public static void drawTopBar(GuiGraphicsExtractor ctx, Font tr, int screenW, String rightSubtitle, int rightInset) {
        int barH = 34;
        ctx.fillGradient(0, 0, screenW, barH, 0xEC09090B, 0xDF0E0E12);
        // Subtle Minevex purple top hairline + matte hairline divider
        ctx.fill(0, 0, screenW, 1, 0xCC8B5CF6);
        ctx.fill(0, barH, screenW, barH + 1, 0xFF27272A);

        // Top-left Minevex brand logo + name rendered in real MinevexClient.ttf font (512x64 -> 144x18)
        ctx.blit(
                RenderPipelines.GUI_TEXTURED,
                TOPBAR_BRAND,
                10, 8,
                0.0f, 0.0f,
                144, 18,
                512, 64,
                512, 64
        );
        if (tr != null && rightSubtitle != null && !rightSubtitle.isEmpty()) {
            int sw = tr.width(rightSubtitle);
            int subX = screenW - sw - rightInset;
            if (subX > 168) {
                ctx.text(tr, rightSubtitle, subX, 13, 0xFFA1A1AA);
            }
        }
    }

    public static void drawGlassCard(GuiGraphicsExtractor ctx, int x, int y, int w, int h) {
        // Soft layered outer shadow
        drawRoundedRect(ctx, x - 3, y - 1, w + 6, h + 5, 0x4C000000);
        drawRoundedRect(ctx, x - 1, y, w + 2, h + 2, 0x6E000000);
        // Matte-obsidian gray/black glass surface
        drawRoundedRect(ctx, x, y, w, h, 0xE20F0F13);
        ctx.fillGradient(x + 1, y + 2, x + w - 1, y + h - 1, 0x1627272A, 0x0009090B);
        // Crisp neutral hairline border + subtle top purple accent
        drawRoundedOutline(ctx, x, y, w, h, 0xFF27272A);
        ctx.fill(x + 2, y + 1, x + w - 2, y + 2, 0x18FFFFFF);
        ctx.fill(x + 2, y, x + w - 2, y + 2, 0xFF8B5CF6);
    }

    public static void drawContainerSlot(GuiGraphicsExtractor ctx, int x, int y) {
        // 18x18 obsidian recessed slot matching Minevex Client palette
        ctx.fill(x, y, x + 18, y + 18, 0x990A0F1E);
        ctx.fill(x, y, x + 18, y + 1, 0xFF1A2338);
        ctx.fill(x, y, x + 1, y + 18, 0xFF1A2338);
        ctx.fill(x, y + 17, x + 18, y + 18, 0xFF28344E);
        ctx.fill(x + 17, y, x + 18, y + 18, 0xFF28344E);
    }

    /** Crisp pixel folder icon for "Open Profile Folder" buttons. */
    public static void drawFolderIcon(GuiGraphicsExtractor ctx, int cx, int cy, int col) {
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
    public static void drawCosmeticsIcon(GuiGraphicsExtractor ctx, int cx, int cy, int col) {
        // Stylized waving cape silhouette with central Minevex diamond accent
        ctx.fill(cx - 4, cy - 5, cx + 4, cy - 4, col);
        ctx.fill(cx - 4, cy - 4, cx + 4, cy + 2, col);
        ctx.fill(cx - 5, cy + 2, cx + 5, cy + 5, col);
        ctx.fill(cx - 1, cy - 2, cx + 1, cy + 2, 0xFF0F172A);
        ctx.fill(cx, cy - 1, cx + 1, cy + 1, 0xFF38BDF8);
    }

    /** Crisp pixel gear icon for "Open Settings" buttons. */
    public static void drawSettingsGearIcon(GuiGraphicsExtractor ctx, int cx, int cy, int col) {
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
    public static void drawHudGridIcon(GuiGraphicsExtractor ctx, int cx, int cy, int col) {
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
