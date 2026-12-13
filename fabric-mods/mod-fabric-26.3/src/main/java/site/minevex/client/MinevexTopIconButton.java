package site.minevex.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.io.File;

/**
 * Compact 20x20 icon-only top-bar button with smooth hover glow, subtle icon lift,
 * and a small smooth-animated hover label pill (e.g. "Open Settings", "Open Profile Folder").
 */
public final class MinevexTopIconButton extends Button {

    public enum IconKind {
        FOLDER,
        COSMETICS,
        SETTINGS,
        HUD
    }

    private final IconKind kind;
    private final String hoverLabel;
    private float hoverAnim = 0.0f;
    private long lastFrameNs = 0L;

    public MinevexTopIconButton(int x, int y, IconKind kind, String hoverLabel, OnPress onPress) {
        super(x, y, 20, 20, Component.empty(), onPress, DEFAULT_NARRATION);
        this.kind = kind;
        this.hoverLabel = hoverLabel;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float deltaTicks) {
        long now = System.nanoTime();
        float dt = lastFrameNs == 0L ? 0.016f : Math.min(0.05f, (now - lastFrameNs) / 1_000_000_000.0f);
        lastFrameNs = now;

        boolean hovered = this.active && this.isHoveredOrFocused();
        float target = hovered ? 1.0f : 0.0f;
        float speed = hovered ? 16.0f : 12.0f;
        hoverAnim += (target - hoverAnim) * Math.min(1.0f, dt * speed);
        if (Math.abs(target - hoverAnim) < 0.008f) {
            hoverAnim = target;
        }

        int x = this.getX();
        int y = this.getY();
        int w = this.getWidth();
        int h = this.getHeight();

        int bgTop = MinevexUiDraw.lerpColor(0xE816161B, 0xF523232B, hoverAnim);
        int bgBot = MinevexUiDraw.lerpColor(0xE8101014, 0xF51A1A21, hoverAnim);
        int accentBorder = switch (kind) {
            case FOLDER -> 0xFFA1A1AA;
            case COSMETICS -> 0xFFF43F5E;
            case SETTINGS -> 0xFF8B5CF6;
            case HUD -> 0xFFA78BFA;
        };
        int border = MinevexUiDraw.lerpColor(0xFF27272A, accentBorder, hoverAnim);

        MinevexUiDraw.drawRoundedRect(ctx, x, y + 1, w, h, 0x48000000);
        MinevexUiDraw.drawRoundedRect(ctx, x, y, w, h, bgBot);
        ctx.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, bgTop, bgBot);
        if (hoverAnim > 0.02f) {
            int topSheen = (Math.round(52 * hoverAnim) << 24) | (accentBorder & 0xFFFFFF);
            ctx.fill(x + 2, y + 1, x + w - 2, y + 2, topSheen);
        }
        MinevexUiDraw.drawRoundedOutline(ctx, x, y, w, h, border);

        int lift = hoverAnim > 0.55f ? -1 : 0;
        int atlasIdx = switch (kind) {
            case FOLDER -> MinevexUiDraw.ICON_FOLDER;
            case COSMETICS -> MinevexUiDraw.ICON_COSMETICS_BLOCKED;
            case SETTINGS -> MinevexUiDraw.ICON_SLIDERS;
            case HUD -> MinevexUiDraw.ICON_HUD;
        };
        MinevexUiDraw.drawSmoothAtlasIcon(ctx, atlasIdx, x + 3, y + 3 + lift, 14);
    }

    /** Renders the small smooth-animated hover pill underneath this icon when hovered. */
    public void renderAnimatedTooltip(GuiGraphicsExtractor ctx, Font tr, int screenW) {
        if (tr == null || hoverLabel == null || hoverLabel.isEmpty() || hoverAnim <= 0.02f) {
            return;
        }
        // Smooth cubic ease-out for crisp micro-animation
        float inv = 1.0f - hoverAnim;
        float ease = 1.0f - inv * inv * inv;
        int alphaBg = Math.max(10, Math.min(238, Math.round(236 * ease)));
        int alphaBorder = Math.max(12, Math.min(255, Math.round(240 * ease)));
        int alphaText = Math.max(20, Math.min(255, Math.round(255 * ease)));

        int tw = tr.width(hoverLabel);
        int pillW = tw + 10;
        int pillH = 14;
        int slideY = Math.round((1.0f - ease) * -3.5f);
        int py = this.getY() + this.getHeight() + 4 + slideY;
        int px = this.getX() + (this.getWidth() - pillW) / 2;
        px = Math.max(6, Math.min(screenW - pillW - 6, px));

        int accentRgb = switch (kind) {
            case FOLDER -> 0xFBBF24;
            case COSMETICS -> 0xC084FC;
            case SETTINGS -> 0x38BDF8;
            case HUD -> 0x34D399;
        };

        int bgCol = (alphaBg << 24) | 0x0B1120;
        int borderCol = (alphaBorder << 24) | accentRgb;
        int textCol = (alphaText << 24) | 0xF8FAFC;
        int shadowCol = (Math.round(80 * ease) << 24);

        MinevexUiDraw.drawRoundedRect(ctx, px, py + 1, pillW, pillH, shadowCol);
        MinevexUiDraw.drawRoundedRect(ctx, px, py, pillW, pillH, bgCol);
        MinevexUiDraw.drawRoundedOutline(ctx, px, py, pillW, pillH, borderCol);
        ctx.text(tr, hoverLabel, px + 5, py + 3, textCol);
    }

    /** Renders hover tooltips for every MinevexTopIconButton in the given screen on top of all UI. */
    public static void renderAllTooltips(Screen screen, GuiGraphicsExtractor ctx, Font tr, int screenW) {
        if (screen == null || ctx == null || tr == null) return;
        for (GuiEventListener el : screen.children()) {
            if (el instanceof MinevexTopIconButton btn && btn.visible) {
                btn.renderAnimatedTooltip(ctx, tr, screenW);
            }
        }
    }

    /** Opens the active Minecraft profile directory on PC, or copies/announces it on mobile. */
    public static void openProfileDirectory(Minecraft mc) {
        if (mc == null || mc.gameDirectory == null) return;
        File dir = mc.gameDirectory;
        if (!dir.exists()) {
            try { dir.mkdirs(); } catch (Throwable ignored) {}
        }
        try {
            com.mojang.blaze3d.Blaze3D.openUri(dir.toURI());
        } catch (Throwable ignored) {
            try {
                if (mc.keyboardHandler != null) {
                    mc.keyboardHandler.setClipboard(dir.getAbsolutePath());
                }
            } catch (Throwable ignored2) {}
        }
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("§d[Minevex] §7Profile folder: §f" + dir.getAbsolutePath()));
        }
    }
}
