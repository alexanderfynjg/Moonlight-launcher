package site.minevex.client.mixin;

import net.minecraft.client.gui.hud.InGameOverlayRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Lowers the first-person fire overlay when Low Fire PvP mode is enabled so flames never block combat visibility.
 */
@Mixin(InGameOverlayRenderer.class)
public class InGameOverlayRendererMixin {
    @Inject(
            method = "renderFireOverlay(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;Lnet/minecraft/client/texture/Sprite;)V",
            at = @At("HEAD")
    )
    private static void minevex$lowFireStart(MatrixStack matrices, VertexConsumerProvider vertexConsumers,
                                             Sprite sprite, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.lowFire) {
            matrices.push();
            matrices.translate(0.0F, -0.28F, 0.0F);
        }
    }

    @Inject(
            method = "renderFireOverlay(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;Lnet/minecraft/client/texture/Sprite;)V",
            at = @At("RETURN")
    )
    private static void minevex$lowFireEnd(MatrixStack matrices, VertexConsumerProvider vertexConsumers,
                                           Sprite sprite, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.lowFire) {
            matrices.pop();
        }
    }
}
