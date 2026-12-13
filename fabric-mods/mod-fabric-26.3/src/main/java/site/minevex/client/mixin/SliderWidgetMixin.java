package site.minevex.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexUiDraw;

@Mixin(AbstractSliderButton.class)
public abstract class SliderWidgetMixin extends AbstractWidget {
    @Shadow
    protected double value;

    protected SliderWidgetMixin(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void minevex$renderModernSlider(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.minevexGuiTheme) {
            return;
        }
        int x = this.getX();
        int y = this.getY();
        int w = this.getWidth();
        int h = this.getHeight();
        boolean hovered = this.active && this.isHoveredOrFocused();

        int trackBg = 0xE60B1120;
        int border = hovered ? 0xFFA78BFA : 0xFF28354D;

        // Rounded track background
        MinevexUiDraw.drawRoundedRect(ctx, x, y, w, h, trackBg);

        // Filled purple-indigo gradient value portion
        int fillW = Mth.clamp((int) Math.round(this.value * (w - 2)), 0, Math.max(0, w - 2));
        if (fillW > 0) {
            ctx.fillGradient(
                    x + 1, y + 1, x + 1 + fillW, y + h - 1,
                    hovered ? 0xBB8B5CF6 : 0x887C3AED,
                    hovered ? 0xBB6366F1 : 0x884F46E5
            );
        }

        // Crisp rounded outline + subtle top highlight
        MinevexUiDraw.drawRoundedOutline(ctx, x, y, w, h, border);
        ctx.fill(x + 2, y + 1, x + w - 2, y + 2, 0x16FFFFFF);

        // Sleek thumb handle with violet inner core
        int handleW = 6;
        int hx = x + 1 + (int) Math.round(this.value * Math.max(0, w - handleW - 2));
        ctx.fill(hx, y + 2, hx + handleW, y + h - 2, hovered ? 0xFFFFFFFF : 0xFFE2E8F0);
        ctx.fill(hx + 2, y + 4, hx + handleW - 2, y + h - 4, 0xFF8B5CF6);

        // Centered crisp label clipped strictly within the slider bounds
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.font != null && this.getMessage() != null) {
            int textColor = this.active ? 0xFFF8FAFC : 0xFF64748B;
            ctx.enableScissor(x + 4, y, x + Math.max(5, w - 4), y + h);
            ctx.centeredText(mc.font, this.getMessage(), x + w / 2, y + (h - 8) / 2, textColor);
            ctx.disableScissor();
        }

        ci.cancel();
    }
}
