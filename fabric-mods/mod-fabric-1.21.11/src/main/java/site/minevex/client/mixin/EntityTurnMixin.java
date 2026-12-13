package site.minevex.client.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * While Freelook is active, all look input for the local player is routed to the
 * detached camera instead of the player. This covers mouse, touch and gamepad paths,
 * so the body keeps its original yaw and WASD movement stays straight even when the
 * camera looks behind the player.
 */
@Mixin(Entity.class)
public abstract class EntityTurnMixin {
    @Inject(method = "changeLookDirection(DD)V", at = @At("HEAD"), cancellable = true)
    private void minevex$freezePlayerLook(double yawDelta, double pitchDelta, CallbackInfo ci) {
        if (!MinevexClientMod.isFreelookActive()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || (Object) this != client.player) return;
        MinevexClientMod.rotateFreelook(yawDelta, pitchDelta);
        ci.cancel();
    }
}
