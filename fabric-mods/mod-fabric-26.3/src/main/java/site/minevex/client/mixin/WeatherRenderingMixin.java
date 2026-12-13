package site.minevex.client.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Performance & PvP visibility tool: skips extracting/rendering heavy rain/snow precipitation curtains.
 */
@Mixin(WeatherEffectRenderer.class)
public class WeatherRenderingMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true, require = 0)
    private void minevex$noWeather(ClientLevel level, float partialTick, Vec3 cameraPos,
                                   WeatherRenderState state, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.noWeather) {
            ci.cancel();
        }
    }
}
