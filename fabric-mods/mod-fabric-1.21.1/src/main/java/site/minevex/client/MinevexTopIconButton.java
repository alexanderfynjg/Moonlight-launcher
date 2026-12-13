package site.minevex.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.io.File;

/**
 * Compact 20x20 icon-only top-bar button with smooth hover glow, subtle icon lift,
 * and a small smooth-animated hover label pill (e.g. "Open Settings", "Open Profile Folder").
 */
public final class MinevexTopIconButton extends ButtonWidget {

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

    public MinevexTopIconButton(int x, int y, IconKind kind, String hoverLabel, PressAction onPress) {
        super(x, y, 20, 20, net.minecraft.text.Text.empty(), onPress, DEFAULT_NARRATION_SUPPLIER);
        this.kind = kind;
        this.hoverLabel = hoverLabel;
    }

    @Override
    protected void renderWidget(DrawContext ctx, int mouseX, int mouseY, float deltaTicks) {
        long now = System.nanoTime();
        float dt = lastFrameNs == 0L ? 0.016f : Math.min(0.05f, (now - lastFrameNs) / 1_000_000_000.0f);
        lastFrameNs = now;

        boolean hovered = this.active && this.isSelected();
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

        // Sleek dark rounded-square utility button with monochrome icons (Cape emblem, NOT hanger!)
        MinevexUiDraw.drawNineSlice(ctx, hoverAnim > 0.05f ? MinevexUiDraw.CHROME_BTN_HOVER : MinevexUiDraw.CHROME_BTN, x, y, w, h);

        int lift = hoverAnim > 0.55f ? -1 : 0;
        switch (kind) {
            case FOLDER -> MinevexUiDraw.drawBtnIcon(ctx, MinevexUiDraw.BTN_ICON_FOLDER, x + 4, y + 4 + lift, 12);
            case COSMETICS -> MinevexUiDraw.drawBtnIcon(ctx, MinevexUiDraw.BTN_ICON_COSMETICS, x + 4, y + 4 + lift, 12);
            case SETTINGS -> MinevexUiDraw.drawBtnIcon(ctx, MinevexUiDraw.BTN_ICON_SLIDERS, x + 4, y + 4 + lift, 12);
            case HUD -> MinevexUiDraw.drawSmoothAtlasIcon(ctx, MinevexUiDraw.ICON_HUD, x + 4, y + 4 + lift, 12);
        }
    }

    /** Renders the small smooth-animated hover pill underneath this icon when hovered. */
    public void renderAnimatedTooltip(DrawContext ctx, TextRenderer tr, int screenW) {
        if (tr == null || hoverLabel == null || hoverLabel.isEmpty() || hoverAnim <= 0.02f) {
            return;
        }
        float inv = 1.0f - hoverAnim;
        float ease = 1.0f - inv * inv * inv;
        int alphaText = Math.max(20, Math.min(255, Math.round(255 * ease)));

        int tw = tr.getWidth(hoverLabel);
        int pillW = tw + 12;
        int pillH = 16;
        int slideY = Math.round((1.0f - ease) * -3.0f);
        int py = this.getY() + this.getHeight() + 5 + slideY;
        int px = this.getX() + (this.getWidth() - pillW) / 2;
        px = Math.max(6, Math.min(screenW - pillW - 6, px));

        int textCol = (alphaText << 24) | 0xF8FAFC;
        MinevexUiDraw.drawNineSlice(ctx, MinevexUiDraw.CHROME_TOP_PILL, px, py, pillW, pillH);
        ctx.drawTextWithShadow(tr, hoverLabel, px + 6, py + 4, textCol);
    }

    /** Renders hover tooltips for every MinevexTopIconButton in the given screen on top of all UI. */
    public static void renderAllTooltips(Screen screen, DrawContext ctx, TextRenderer tr, int screenW) {
        if (screen == null || ctx == null || tr == null) return;
        for (Element el : screen.children()) {
            if (el instanceof MinevexTopIconButton btn && btn.visible) {
                btn.renderAnimatedTooltip(ctx, tr, screenW);
            }
        }
    }

    /** Opens the active Minecraft profile directory on PC, or copies/announces it on mobile. */
    public static void openProfileDirectory(MinecraftClient mc) {
        if (mc == null || mc.runDirectory == null) return;
        File dir = mc.runDirectory;
        if (!dir.exists()) {
            try { dir.mkdirs(); } catch (Throwable ignored) {}
        }
        try {
            Util.getOperatingSystem().open(dir);
        } catch (Throwable ignored) {
            try {
                if (mc.keyboard != null) {
                    mc.keyboard.setClipboard(dir.getAbsolutePath());
                }
            } catch (Throwable ignored2) {}
        }
        if (mc.player != null) {
            mc.player.sendMessage(net.minecraft.text.Text.literal("§d[Minevex] §7Profile folder: §f" + dir.getAbsolutePath()), false);
        }
    }
}
