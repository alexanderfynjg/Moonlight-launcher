package site.minevex.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexHudConfig;

/**
 * Handles Freelook camera rotation + smooth animated Hold-Zoom FOV on MC 26.3's Camera.
 *
 * <p>Freelook works by replacing the yaw/pitch arguments of Camera.setRotation while it is
 * active. Vanilla calls setRotation before it computes the third-person offset, so the F5
 * camera orbits with the freelook view and the player's own body/head never rotate.
 */
@Mixin(Camera.class)
public abstract class CameraFreelookMixin {
    @Unique
    private float minevex$zoomAmount = 0.0F;
    @Unique
    private float minevex$zoomTarget = 0.0F;
    @Unique
    private float minevex$zoomFrom = 0.0F;
    @Unique
    private long minevex$zoomStartNanos = 0L;

    @ModifyVariable(method = "setRotation(FF)V", at = @At("HEAD"), argsOnly = true, index = 1, require = 1)
    private float minevex$overrideFreelookYaw(float yaw) {
        if (!MinevexClientMod.isFreelookActive()) return yaw;
        return MinevexClientMod.getFreelookYaw();
    }

    @ModifyVariable(method = "setRotation(FF)V", at = @At("HEAD"), argsOnly = true, index = 2, require = 1)
    private float minevex$overrideFreelookPitch(float pitch) {
        if (!MinevexClientMod.isFreelookActive()) return pitch;
        return MinevexClientMod.getFreelookPitch();
    }

    @Inject(method = "calculateFov(F)F", at = @At("RETURN"), cancellable = true, require = 0)
    private void minevex$animatedZoomFov(float partialTick, CallbackInfoReturnable<Float> cir) {
        float baseFov = cir.getReturnValue();
        MinevexHudConfig config = MinevexClientMod.CONFIG;
        if (config == null || !config.zoom) {
            minevex$zoomTarget = 0.0F;
            minevex$zoomAmount = 0.0F;
            return;
        }
        float target = MinevexClientMod.isZoomHeld() ? 1.0F : 0.0F;
        if (target != minevex$zoomTarget) {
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
            progress = Math.max(0.0F, Math.min(1.0F, (float) (elapsedNanos / 1_000_000.0) / (float) durationMs));
        }
        minevex$zoomAmount = minevex$zoomFrom + (minevex$zoomTarget - minevex$zoomFrom) * progress;
        if (minevex$zoomAmount <= 0.0001F) return;
        cir.setReturnValue(baseFov + (config.zoomFov - baseFov) * minevex$zoomAmount);
    }
}
