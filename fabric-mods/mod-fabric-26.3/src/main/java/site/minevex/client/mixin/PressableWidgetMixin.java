package site.minevex.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexUiDraw;

@Mixin(AbstractButton.class)
public abstract class PressableWidgetMixin extends AbstractWidget {
    @Unique
    private float minevex$hoverAnim = 0.0f;

    protected PressableWidgetMixin(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Inject(method = "extractDefaultSprite", at = @At("HEAD"), cancellable = true)
    private void minevex$drawModernButton(GuiGraphicsExtractor ctx, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.minevexGuiTheme) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Screen current = mc != null ? mc.gui.screen() : null;
        if (current == null) {
            return;
        }
        // Keep third-party Sodium/ModMenu custom screens cleanly untouched only if needed;
        // style all standard Minecraft and Minevex menus uniformly.
        String clsName = current.getClass().getName();
        if (clsName.contains("sodium") || clsName.contains("caffeinemc")) {
            return;
        }

        int x = this.getX();
        int y = this.getY();
        int w = this.getWidth();
        int h = this.getHeight();
        boolean hovered = this.active && this.isHoveredOrFocused();

        float target = hovered ? 1.0f : 0.0f;
        this.minevex$hoverAnim += (target - this.minevex$hoverAnim) * 0.24f;
        if (Math.abs(target - this.minevex$hoverAnim) < 0.01f) {
            this.minevex$hoverAnim = target;
        }

        String raw = this.getMessage() != null ? this.getMessage().getString().toLowerCase() : "";
        boolean isPrimary = raw.contains("minevexsmp")
                || raw.contains("back to game")
                || raw.equals("join server")
                || raw.equals("switch")
                || raw.contains("save & close");
        boolean isDanger = raw.contains("disconnect")
                || raw.contains("quit game")
                || raw.contains("save and quit")
                || raw.equals("delete");

        boolean isToggleOn = raw.endsWith(": on") || raw.endsWith(" on") || raw.contains("enabled");
        boolean isToggleOff = raw.endsWith(": off") || raw.endsWith(" off") || raw.contains("disabled");

        int bgTop;
        int bgBot;
        int border;
        if (!this.active) {
            bgTop = 0xAA121216;
            bgBot = 0xAA0C0C10;
            border = 0xFF27272A;
        } else if (isPrimary) {
            bgTop = MinevexUiDraw.lerpColor(0xF58B5CF6, 0xFF9F7AEA, this.minevex$hoverAnim);
            bgBot = MinevexUiDraw.lerpColor(0xF57C3AED, 0xFF8B5CF6, this.minevex$hoverAnim);
            border = MinevexUiDraw.lerpColor(0xFFA78BFA, 0xFFDDD6FE, this.minevex$hoverAnim);
        } else if (isDanger) {
            bgTop = MinevexUiDraw.lerpColor(0xE61D1216, 0xF53B1421, this.minevex$hoverAnim);
            bgBot = MinevexUiDraw.lerpColor(0xE6140D11, 0xF5290E18, this.minevex$hoverAnim);
            border = MinevexUiDraw.lerpColor(0xFF4C1D2D, 0xFFF43F5E, this.minevex$hoverAnim);
        } else if (isToggleOn) {
            bgTop = MinevexUiDraw.lerpColor(0xE61E1830, 0xF5292042, this.minevex$hoverAnim);
            bgBot = MinevexUiDraw.lerpColor(0xE6161224, 0xF51F1834, this.minevex$hoverAnim);
            border = MinevexUiDraw.lerpColor(0xFF7C3AED, 0xFFA78BFA, this.minevex$hoverAnim);
        } else {
            bgTop = MinevexUiDraw.lerpColor(0xE618181D, 0xF524242C, this.minevex$hoverAnim);
            bgBot = MinevexUiDraw.lerpColor(0xE6121216, 0xF51B1B22, this.minevex$hoverAnim);
            border = MinevexUiDraw.lerpColor(0xFF2E2E36, 0xFF8B5CF6, this.minevex$hoverAnim);
        }

        // Soft drop shadow + matte rounded body
        MinevexUiDraw.drawRoundedRect(ctx, x, y + 1, w, h, 0x44000000);
        MinevexUiDraw.drawRoundedRect(ctx, x, y, w, h, bgBot);
        ctx.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, bgTop, bgBot);
        if (this.active) {
            ctx.fill(x + 2, y + 1, x + w - 2, y + 2, isPrimary ? 0x3DFFFFFF : 0x16FFFFFF);
        }
        MinevexUiDraw.drawRoundedOutline(ctx, x, y, w, h, border);

        // Animated violet hover accent indicator on left edge for standard buttons
        if (this.active && !isPrimary && !isDanger && this.minevex$hoverAnim > 0.05f && w > 32) {
            int barAlpha = Math.round(255 * this.minevex$hoverAnim) << 24;
            int accent = 0x008B5CF6 | barAlpha;
            ctx.fill(x + 1, y + 3, x + 3, y + h - 3, accent);
        }

        // Status dot for ON/OFF toggle buttons
        if (this.active && w >= 72 && (isToggleOn || isToggleOff)) {
            int dotColor = isToggleOn ? 0xFFA78BFA : 0xFF71717A;
            int dy = y + (h - 4) / 2;
            ctx.fill(x + w - 9, dy, x + w - 5, dy + 4, dotColor);
        }

        // Do NOT draw text here: vanilla AbstractButton.drawLabel(...) renders the label
        // immediately after drawButton(...) with proper scissor clipping and marquee scrolling,
        // preventing double-drawn overlapping text on long options (e.g. Accessibility Settings).
        ci.cancel();
    }
}
