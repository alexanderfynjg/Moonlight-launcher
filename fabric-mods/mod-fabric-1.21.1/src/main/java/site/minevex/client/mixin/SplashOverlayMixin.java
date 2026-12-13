package site.minevex.client.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.SplashOverlay;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SplashOverlay.class)
public class SplashOverlayMixin {
    @Shadow @Final private MinecraftClient client;
    @Shadow private float progress;
    @Shadow private long reloadCompleteTime;

    @Inject(method = "render", at = @At("TAIL"))
    private void minevex$renderCustomSplash(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        int w = ctx.getScaledWindowWidth();
        int h = ctx.getScaledWindowHeight();

        float alpha = 1.0f;
        if (this.reloadCompleteTime > -1L) {
            float elapsed = (float) (Util.getMeasuringTimeMs() - this.reloadCompleteTime) / 900.0f;
            alpha = MathHelper.clamp(1.0f - elapsed, 0.0f, 1.0f);
        }
        if (alpha <= 0.02f) return;

        int a = MathHelper.clamp(Math.round(alpha * 255.0f), 0, 255);
        int bgColor = (a << 24) | 0x0B0D12;
        ctx.fill(0, 0, w, h, bgColor);

        // Crisp pixel-voxel Minevex 'V' emblem (pure fill, zero font/shader dependency)
        int cx = w / 2;
        int cy = h / 2 - 26;
        int s = 7;
        int purple = (a << 24) | 0xA855F7;
        int emerald = (a << 24) | 0x34D399;
        int mint = (a << 24) | 0xECFDF5;

        int ox = cx - (7 * s) / 2;
        int oy = cy - (6 * s) / 2;
        ctx.fill(ox, oy, ox + s, oy + s * 2, purple);
        ctx.fill(ox + s, oy + s * 2, ox + s * 2, oy + s * 4, purple);
        ctx.fill(ox + s * 2, oy + s * 4, ox + s * 3, oy + s * 5, purple);
        ctx.fill(ox + s * 6, oy, ox + s * 7, oy + s * 2, emerald);
        ctx.fill(ox + s * 5, oy + s * 2, ox + s * 6, oy + s * 4, emerald);
        ctx.fill(ox + s * 4, oy + s * 4, ox + s * 5, oy + s * 5, emerald);
        ctx.fill(ox + s * 3, oy + s * 5, ox + s * 4, oy + s * 6, mint);

        // Only draw text after shaders & fonts finish reloading so rendertype_text never errors
        if (this.reloadCompleteTime > -1L && this.client.textRenderer != null && a > 32) {
            try {
                int white = (a << 24) | 0xF8FAFC;
                ctx.drawCenteredTextWithShadow(this.client.textRenderer, "Minevex Client", cx, cy + 32, white);
            } catch (Throwable ignored) {
            }
        }

        // Sleek animated progress bar (pure fill)
        int barW = Math.min(240, w - 64);
        int barH = 4;
        int bx = cx - barW / 2;
        int by = cy + 54;
        int track = ((a / 4) << 24) | 0xFFFFFF;
        ctx.fill(bx, by, bx + barW, by + barH, track);
        int fillW = MathHelper.clamp(Math.round(barW * this.progress), 0, barW);
        if (fillW > 0) {
            int mid = fillW / 2;
            ctx.fill(bx, by, bx + mid, by + barH, purple);
            ctx.fill(bx + mid, by, bx + fillW, by + barH, emerald);
        }
    }
}
