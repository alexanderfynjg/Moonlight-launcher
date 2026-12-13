package site.minevex.client.mixin;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleType;
import net.minecraft.particle.ParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import site.minevex.client.MinevexClientMod;

/**
 * FPS Optimization: skips heavy ambient/environmental particles (smoke, rain, campfire, portal, ash, dripping,
 * bubbles, spores) while preserving combat-critical particles (crits, enchanted hits, sweeps, hearts, totems).
 */
@Mixin(ParticleManager.class)
public class ParticleManagerMixin {
    @Inject(
            method = "addParticle(Lnet/minecraft/particle/ParticleEffect;DDDDDD)Lnet/minecraft/client/particle/Particle;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void minevex$reduceAmbientParticles(ParticleEffect parameters, double x, double y, double z,
                                                double velocityX, double velocityY, double velocityZ,
                                                CallbackInfoReturnable<Particle> cir) {
        if (MinevexClientMod.CONFIG == null || parameters == null) {
            return;
        }
        ParticleType<?> type = parameters.getType();
        if (MinevexClientMod.CONFIG.noBlockParticles
                && (type == ParticleTypes.BLOCK || type == ParticleTypes.BLOCK_CRUMBLE)) {
            cir.setReturnValue(null);
            return;
        }
        if (!MinevexClientMod.CONFIG.reduceParticles) {
            return;
        }
        if (type == ParticleTypes.RAIN
                || type == ParticleTypes.SMOKE
                || type == ParticleTypes.LARGE_SMOKE
                || type == ParticleTypes.CAMPFIRE_COSY_SMOKE
                || type == ParticleTypes.CAMPFIRE_SIGNAL_SMOKE
                || type == ParticleTypes.ASH
                || type == ParticleTypes.WHITE_ASH
                || type == ParticleTypes.CRIMSON_SPORE
                || type == ParticleTypes.WARPED_SPORE
                || type == ParticleTypes.SPORE_BLOSSOM_AIR
                || type == ParticleTypes.FALLING_SPORE_BLOSSOM
                || type == ParticleTypes.UNDERWATER
                || type == ParticleTypes.BUBBLE
                || type == ParticleTypes.DRIPPING_WATER
                || type == ParticleTypes.FALLING_WATER
                || type == ParticleTypes.DRIPPING_LAVA
                || type == ParticleTypes.FALLING_LAVA
                || type == ParticleTypes.PORTAL
                || type == ParticleTypes.REVERSE_PORTAL
                || type == ParticleTypes.MYCELIUM) {
            cir.setReturnValue(null);
        }
    }
}
