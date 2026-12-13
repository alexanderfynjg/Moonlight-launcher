package site.minevex.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import site.minevex.client.MinevexClientMod;

/**
 * Conflict-free Fullbright gamma boost compatible with Vanilla, Sodium, Iris,
 * BadOptimizations, and Mobile GLES without redirecting inside Lightmap.update().
 */
@Mixin(OptionInstance.class)
public class SimpleOptionMixin<T> {
    @SuppressWarnings("unchecked")
    @Inject(method = "get", at = @At("RETURN"), cancellable = true, require = 0)
    private void minevex$boostGammaValue(CallbackInfoReturnable<T> cir) {
        if (!MinevexClientMod.IN_LIGHTMAP_UPDATE) return;
        if (MinevexClientMod.CONFIG == null || !MinevexClientMod.CONFIG.fullbright) return;
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.options == null) return;
        if ((Object) this != (Object) client.options.gamma()) return;
        float strength = MinevexClientMod.CONFIG.toolSettings != null
                ? Math.max(0.0F, Math.min(1.0F, MinevexClientMod.CONFIG.toolSettings.fullbrightStrength))
                : 1.0F;
        double base = (cir.getReturnValue() instanceof Double d) ? d : 1.0;
        double boosted = Math.max(base, 15.0 * strength);
        cir.setReturnValue((T) Double.valueOf(boosted));
    }
}
