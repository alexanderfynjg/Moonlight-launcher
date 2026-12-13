package site.minevex.client.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.entry.RegistryEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import site.minevex.client.MinevexClientMod;

/**
 * Vanilla only reads the night vision strength when the player actually has the potion effect.
 * Reporting the effect for the local player lets the existing GameRenderer mixin apply the
 * fullbright lightmap instead of doing nothing.
 */
@Mixin(LivingEntity.class)
public abstract class FullbrightStatusMixin {
    @Inject(
            method = "hasStatusEffect(Lnet/minecraft/registry/entry/RegistryEntry;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void minevex$fakeNightVision(RegistryEntry<StatusEffect> effect,
                                         CallbackInfoReturnable<Boolean> cir) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (MinevexClientMod.CONFIG.fullbright
                && effect == StatusEffects.NIGHT_VISION
                && client != null
                && (Object) this == client.player) {
            cir.setReturnValue(true);
        }
    }
}
