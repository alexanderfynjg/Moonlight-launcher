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
                || raw.contains("customize look")
                || raw.equals("join server")
                || raw.equals("switch")
                || raw.contains("save & close");
        boolean isDanger = raw.contains("disconnect")
                || raw.contains("quit game")
                || raw.contains("save and quit")
                || raw.equals("delete");

        boolean isToggleOn = raw.endsWith(": on") || raw.endsWith(" on") || raw.contains("enabled");
        boolean isToggleOff = raw.endsWith(": off") || raw.endsWith(" off") || raw.contains("disabled");

        int tileIdx;
        if (!this.active) {
            tileIdx = MinevexUiDraw.CHROME_BTN_MUTED;
        } else if (isPrimary) {
            tileIdx = hovered ? MinevexUiDraw.CHROME_BTN_PRIMARY_HOVER : MinevexUiDraw.CHROME_BTN_PRIMARY;
        } else if (isDanger) {
            tileIdx = hovered ? MinevexUiDraw.CHROME_BTN_DANGER_HOVER : MinevexUiDraw.CHROME_BTN_DANGER;
        } else if (isToggleOn) {
            tileIdx = MinevexUiDraw.CHROME_CARD_ACTIVE;
        } else {
            tileIdx = hovered ? MinevexUiDraw.CHROME_BTN_HOVER : MinevexUiDraw.CHROME_BTN;
        }

        MinevexUiDraw.drawNineSlice(ctx, tileIdx, x, y, w, h);

        // Status dot for ON/OFF toggle buttons
        if (this.active && w >= 72 && (isToggleOn || isToggleOff)) {
            int dotColor = isToggleOn ? 0xFFA78BFA : 0xFF71717A;
            int dy = y + (h - 4) / 2;
            ctx.fill(x + w - 9, dy, x + w - 5, dy + 4, dotColor);
        }

        // Draw crisp label + gray monochrome vector icon on non-icon buttons.
        // Icon-only buttons still need a visible icon instead of an empty slot.
        boolean isIconOnly = (w <= 24) || ((Object) this instanceof TextIconButtonWidget);
        if (isIconOnly && mc != null && mc.textRenderer != null) {
            MinevexUiDraw.drawBtnIcon(ctx, MinevexUiDraw.BTN_ICON_GRID,
                    x + (w - 10) / 2, y + (h - 10) / 2, 10);
        }
        if (!isIconOnly && mc != null && mc.textRenderer != null && this.getMessage() != null) {
            int fg = !this.active ? 0xFF71717A : (hovered ? 0xFFFFFFFF : 0xFFFAFAFA);
            int btnIcon = w >= 64 ? MinevexUiDraw.btnIconForLabel(raw) : -1;
            if (btnIcon >= 0) {
                int tw = mc.textRenderer.getWidth(this.getMessage());
                int iconSize = 10;
                int totalW = iconSize + 5 + tw;
                int startX = Math.max(x + 7, x + (w - totalW) / 2);
                MinevexUiDraw.drawBtnIcon(ctx, btnIcon, startX, y + (h - iconSize) / 2, iconSize);
                ctx.drawTextWithShadow(mc.textRenderer, this.getMessage(), startX + iconSize + 5, y + (h - 8) / 2, fg);
            } else {
                ctx.drawCenteredTextWithShadow(mc.textRenderer, this.getMessage(), x + w / 2, y + (h - 8) / 2, fg);
            }
        }
        ci.cancel();
    }
}
