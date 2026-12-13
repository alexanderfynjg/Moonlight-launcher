package site.minevex.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.TabButton;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Replaces vanilla TabButton rendering (e.g. Create New World Game | World | More tabs)
 * with crisp Minevex dark obsidian tabs when Minevex GUI Theme is enabled.
 */
@Mixin(TabButton.class)
public abstract class TabButtonWidgetMixin extends AbstractWidget {
    @Shadow
    public abstract boolean isSelected();

    protected TabButtonWidgetMixin(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void minevex$renderCleanTab(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.minevexGuiTheme) {
            return;
        }
        int x = this.getX();
        int y = this.getY();
        int w = this.getWidth();
        int h = this.getHeight();
        boolean current = this.isSelected();
        boolean hovered = this.isHovered();

        int bg = current ? 0xEE182136 : (hovered ? 0xDD151D30 : 0xCC0D1324);
        int border = current ? 0xFF8B5CF6 : (hovered ? 0xFF334155 : 0xFF1E293B);

        ctx.fill(x, y, x + w, y + h, bg);
        ctx.fill(x, y, x + w, y + 1, border);
        ctx.fill(x, y, x + 1, y + h, border);
        ctx.fill(x + w - 1, y, x + w, y + h, border);

        if (current) {
            // Crisp purple underline on active tab
            ctx.fill(x + 1, y + h - 2, x + w - 1, y + h, 0xFF8B5CF6);
        } else {
            ctx.fill(x, y + h - 1, x + w, y + h, 0xFF1E293B);
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.font != null && this.getMessage() != null) {
            int fg = current ? 0xFFF8FAFC : (hovered ? 0xFFE2E8F0 : 0xFF94A3B8);
            ctx.centeredText(mc.font, this.getMessage(), x + w / 2, y + (h - 8) / 2, fg);
        }

        ci.cancel();
    }
}
