package site.minevex.client.mixin;

import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import site.minevex.client.MinevexClientMod;

/**
 * Performance & PvP visibility tool: disables world/terrain fog by substituting FogMode.NONE.
 */
@Mixin(FogRenderer.class)
public class FogRendererMixin {
    @ModifyVariable(method = "getBuffer", at = @At("HEAD"), argsOnly = true, require = 0)
    private FogRenderer.FogMode minevex$noWorldFog(FogRenderer.FogMode mode) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.noFog
                && mode == FogRenderer.FogMode.WORLD) {
            return FogRenderer.FogMode.NONE;
        }
        return mode;
    }
}
