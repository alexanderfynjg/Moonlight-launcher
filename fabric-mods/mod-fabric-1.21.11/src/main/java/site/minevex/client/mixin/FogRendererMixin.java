package site.minevex.client.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import net.minecraft.client.render.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import site.minevex.client.MinevexClientMod;

/**
 * Performance & PvP visibility tool: disables world/terrain fog by substituting FogType.NONE.
 */
@Mixin(FogRenderer.class)
public class FogRendererMixin {
    @ModifyVariable(
            method = "getFogBuffer(Lnet/minecraft/client/render/fog/FogRenderer$FogType;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;",
            at = @At("HEAD"),
            argsOnly = true
    )
    private FogRenderer.FogType minevex$noWorldFog(FogRenderer.FogType type) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.noFog
                && type == FogRenderer.FogType.WORLD) {
            return FogRenderer.FogType.NONE;
        }
        return type;
    }
}
