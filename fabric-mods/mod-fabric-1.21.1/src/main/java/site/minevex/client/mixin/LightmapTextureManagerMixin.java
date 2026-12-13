package site.minevex.client.mixin;

import net.minecraft.client.render.LightmapTextureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import site.minevex.client.MinevexClientMod;

@Mixin(LightmapTextureManager.class)
public class LightmapTextureManagerMixin {
    @Shadow
    private boolean dirty;

    @Unique
    private boolean minevex$lastFullbright = false;

    @Unique
    private float minevex$lastStrength = -1.0F;

    @Inject(method = "update(F)V", at = @At("HEAD"), require = 0)
    private void minevex$keepLightmapFresh(float delta, CallbackInfo ci) {
        MinevexClientMod.IN_LIGHTMAP_UPDATE = true;
        boolean fb = MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.fullbright;
        float strength = (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.toolSettings != null)
                ? MinevexClientMod.CONFIG.toolSettings.fullbrightStrength : 1.0F;
        if (fb || fb != minevex$lastFullbright || Math.abs(strength - minevex$lastStrength) > 0.001F) {
            this.dirty = true;
            minevex$lastFullbright = fb;
            minevex$lastStrength = strength;
        }
    }

    @Inject(method = "update(F)V", at = @At("RETURN"), require = 0)
    private void minevex$endLightmapUpdate(float delta, CallbackInfo ci) {
        MinevexClientMod.IN_LIGHTMAP_UPDATE = false;
    }

    @Inject(method = "getBrightness(FI)F", at = @At("HEAD"), cancellable = true, require = 0)
    private static void minevex$fullbright(float ambientLight, int lightLevel, CallbackInfoReturnable<Float> cir) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.fullbright) {
            float strength = MinevexClientMod.CONFIG.toolSettings != null
                    ? Math.max(0.0F, Math.min(1.0F, MinevexClientMod.CONFIG.toolSettings.fullbrightStrength))
                    : 1.0F;
            cir.setReturnValue(strength);
        }
    }
}
