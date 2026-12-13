package site.minevex.client.mixin;

import net.minecraft.client.option.CloudRenderMode;
import net.minecraft.client.render.CloudRenderer;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Performance tool: skips 3D cloud mesh rendering for cleaner sky and higher FPS.
 */
@Mixin(CloudRenderer.class)
public class CloudRendererMixin {
    @Inject(
            method = "renderClouds(ILnet/minecraft/client/option/CloudRenderMode;FLnet/minecraft/util/math/Vec3d;JF)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void minevex$noClouds(int color, CloudRenderMode mode, float cloudHeight,
                                  Vec3d cameraPos, long time, float tickProgress, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.noClouds) {
            ci.cancel();
        }
    }
}
