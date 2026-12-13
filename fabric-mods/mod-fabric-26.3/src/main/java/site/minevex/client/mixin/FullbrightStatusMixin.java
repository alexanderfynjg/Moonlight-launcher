package site.minevex.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.core.Holder;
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
            method = "hasEffect",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void minevex$fakeNightVision(Holder<MobEffect> effect,
                                         CallbackInfoReturnable<Boolean> cir) {
        Minecraft client = Minecraft.getInstance();
        if (MinevexClientMod.CONFIG.fullbright
                && effect == MobEffects.NIGHT_VISION
                && client != null
                && (Object) this == client.player) {
            cir.setReturnValue(true);
        }
    }
}
