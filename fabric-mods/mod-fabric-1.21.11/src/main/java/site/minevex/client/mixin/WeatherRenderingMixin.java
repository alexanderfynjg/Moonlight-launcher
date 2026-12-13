package site.minevex.client.mixin;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WeatherRendering;
import net.minecraft.client.render.state.WeatherRenderState;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Performance & PvP visibility tool: skips rendering heavy rain/snow precipitation curtains.
 */
@Mixin(WeatherRendering.class)
public class WeatherRenderingMixin {
    @Inject(
            method = "renderPrecipitation(Lnet/minecraft/client/render/VertexConsumerProvider;Lnet/minecraft/util/math/Vec3d;Lnet/minecraft/client/render/state/WeatherRenderState;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void minevex$noWeather(VertexConsumerProvider vertexConsumers, Vec3d pos,
                                   WeatherRenderState state, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.noWeather) {
            ci.cancel();
        }
    }
}
