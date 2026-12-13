package site.minevex.client.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.gui.widget.TextIconButtonWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexUiDraw;

@Mixin(PressableWidget.class)
public abstract class PressableWidgetMixin extends ClickableWidget {
    @Unique
    private float minevex$hoverAnim = 0.0f;

    protected PressableWidgetMixin(int x, int y, int width, int height, Text message) {
        super(x, y, width, height, message);
    }

    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true)
    private void minevex$drawModernButton(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.minevexGuiTheme) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        Screen current = mc != null ? mc.currentScreen : null;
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
        boolean hovered = this.active && this.isSelected();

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

        // Draw crisp label on non-icon buttons (1.21.1 renderWidget covers both button chrome + label)
        boolean isIconOnly = (w <= 24) || ((Object) this instanceof TextIconButtonWidget);
        if (!isIconOnly && mc != null && mc.textRenderer != null && this.getMessage() != null) {
            int fg = !this.active ? 0xFF71717A : (hovered ? 0xFFFFFFFF : 0xFFFAFAFA);
            ctx.drawCenteredTextWithShadow(mc.textRenderer, this.getMessage(), x + w / 2, y + (h - 8) / 2, fg);
        }
        ci.cancel();
    }
}
