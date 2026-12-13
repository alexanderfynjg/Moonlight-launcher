package site.minevex.client.mixin;

import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

@Mixin(LightmapRenderStateExtractor.class)
public class LightmapTextureManagerMixin {
    @Shadow
    private boolean needsUpdate;

    @Unique
    private boolean minevex$lastFullbright = false;

    @Unique
    private float minevex$lastStrength = -1.0F;

    @Inject(method = "extract", at = @At("HEAD"), require = 0)
    private void minevex$keepLightmapFresh(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        MinevexClientMod.IN_LIGHTMAP_UPDATE = true;
        boolean fb = MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.fullbright;
        float strength = (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.toolSettings != null)
                ? MinevexClientMod.CONFIG.toolSettings.fullbrightStrength : 1.0F;
        if (fb || fb != minevex$lastFullbright || Math.abs(strength - minevex$lastStrength) > 0.001F) {
            this.needsUpdate = true;
            minevex$lastFullbright = fb;
            minevex$lastStrength = strength;
        }
    }

    @Inject(method = "extract", at = @At("RETURN"), require = 0)
    private void minevex$endLightmapUpdate(LightmapRenderState state, float partialTick, CallbackInfo ci) {
        MinevexClientMod.IN_LIGHTMAP_UPDATE = false;
    }
}
