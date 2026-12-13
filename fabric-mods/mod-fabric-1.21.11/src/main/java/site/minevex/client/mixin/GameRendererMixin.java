package site.minevex.client.mixin;

import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexHudConfig;

/**
 * Fullbright is driven by the NightVisionFactor uniform in LightmapTextureManager.update.
 * Zoom blends the vanilla FOV towards the configured zoom FOV over the configured duration,
 * both when the key is pressed and when it is released. Animation state lives on the
 * renderer instance only and is never written to the config file.
 */
@Mixin(GameRenderer.class)
public class GameRendererMixin {
    // 0 = normal FOV, 1 = zoom FOV. These are runtime-only transition values.
    private float minevex$zoomAmount = 0.0F;
    private float minevex$zoomTarget = 0.0F;
    private float minevex$zoomFrom = 0.0F;
    private long minevex$zoomStartNanos = 0L;

    @Inject(
            method = "getNightVisionStrength(Lnet/minecraft/entity/LivingEntity;F)F",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void minevex$fullbrightNightVision(LivingEntity entity, float tickProgress,
                                                        CallbackInfoReturnable<Float> cir) {
        if (MinevexClientMod.CONFIG.fullbright) {
            cir.setReturnValue(Math.max(0.0F, Math.min(1.0F,
                    MinevexClientMod.CONFIG.toolSettings.fullbrightStrength)));
        }
    }

    @Inject(
            method = "getFov(Lnet/minecraft/client/render/Camera;FZ)F",
            at = @At("RETURN"),
            cancellable = true
    )
    private void minevex$animatedZoomFov(Camera camera, float tickDelta, boolean changingFov,
                                         CallbackInfoReturnable<Float> cir) {
        float baseFov = cir.getReturnValue();
        MinevexHudConfig config = MinevexClientMod.CONFIG;
        if (config == null || !config.zoom) {
            minevex$zoomTarget = 0.0F;
            minevex$zoomAmount = 0.0F;
            return;
        }

        float target = MinevexClientMod.isZoomHeld() ? 1.0F : 0.0F;
        if (target != minevex$zoomTarget) {
            // A new transition always starts from the value currently on screen.
            minevex$zoomTarget = target;
            minevex$zoomFrom = minevex$zoomAmount;
            minevex$zoomStartNanos = System.nanoTime();
        }

        int durationMs = Math.max(0, Math.min(1000, config.zoomDurationMs));
        float progress;
        if (durationMs <= 0 || minevex$zoomStartNanos == 0L) {
            progress = 1.0F;
        } else {
            long elapsedNanos = System.nanoTime() - minevex$zoomStartNanos;
            progress = (float) (elapsedNanos / 1_000_000.0) / (float) durationMs;
            progress = Math.max(0.0F, Math.min(1.0F, progress));
        }
        minevex$zoomAmount = minevex$zoomFrom + (minevex$zoomTarget - minevex$zoomFrom) * progress;

        if (minevex$zoomAmount <= 0.0001F) {
            return;
        }
        cir.setReturnValue(baseFov + (config.zoomFov - baseFov) * minevex$zoomAmount);
    }

    @Inject(
            method = "tiltViewWhenHurt(Lnet/minecraft/client/util/math/MatrixStack;F)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void minevex$noHurtCam(MatrixStack matrices, float tickProgress, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.noHurtCam) {
            ci.cancel();
        }
    }

    @Inject(
            method = "bobView(Lnet/minecraft/client/util/math/MatrixStack;F)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void minevex$noViewBob(MatrixStack matrices, float tickProgress, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.noViewBob) {
            ci.cancel();
        }
    }
}
