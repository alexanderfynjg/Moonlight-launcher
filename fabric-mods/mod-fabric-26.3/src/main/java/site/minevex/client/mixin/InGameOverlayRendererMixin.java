package site.minevex.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Lowers the first-person fire overlay when Low Fire PvP mode is enabled so flames never block combat visibility.
 */
@Mixin(ScreenEffectRenderer.class)
public class InGameOverlayRendererMixin {
    @Inject(method = "submitFire", at = @At("HEAD"), require = 0)
    private static void minevex$lowFireStart(PoseStack matrices, SubmitNodeCollector collector,
                                             TextureAtlasSprite sprite, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.lowFire) {
            matrices.pushPose();
            matrices.translate(0.0F, -0.28F, 0.0F);
        }
    }

    @Inject(method = "submitFire", at = @At("RETURN"), require = 0)
    private static void minevex$lowFireEnd(PoseStack matrices, SubmitNodeCollector collector,
                                           TextureAtlasSprite sprite, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.lowFire) {
            matrices.popPose();
        }
    }
}
