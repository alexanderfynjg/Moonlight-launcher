package site.minevex.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import site.minevex.client.MinevexClientMod;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    // MC 26.3 renamed getNightVisionScale to nightVisionScale and calls endsWithin(200)
    // on a null effect whenever the player has no night vision, crashing the render frame.
    @Inject(method = "nightVisionScale", at = @At("HEAD"), cancellable = true, require = 1)
    private static void minevex$safeNightVision(LivingEntity entity, float partialTick,
                                                        CallbackInfoReturnable<Float> cir) {
        if (entity == null || entity.getEffect(MobEffects.NIGHT_VISION) == null) {
            cir.setReturnValue(1.0F);
            return;
        }
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.fullbright) {
            cir.setReturnValue(Math.max(0.0F, Math.min(1.0F,
                    MinevexClientMod.CONFIG.toolSettings.fullbrightStrength)));
        }
    }

    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true, require = 0)
    private void minevex$noHurtCam(CameraRenderState camState, PoseStack matrices, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.noHurtCam) {
            ci.cancel();
        }
    }

    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true, require = 0)
    private void minevex$noViewBob(CameraRenderState camState, PoseStack matrices, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.noViewBob) {
            ci.cancel();
        }
    }
}
