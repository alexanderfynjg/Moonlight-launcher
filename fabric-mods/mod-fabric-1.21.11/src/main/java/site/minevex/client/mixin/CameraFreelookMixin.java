package site.minevex.client.mixin;

import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Keeps freelook in ordinary third person, the same view you get with F5. Vanilla still
 * sets the camera position, but this mixin swaps in the freelook rotation before vanilla
 * computes the third-person offset (clipToSpace / moveBy). Consequently the camera orbits
 * the player at the usual distance and can look straight behind, while the player's own
 * yaw/pitch, and therefore its body and head, are never modified.
 */
@Mixin(Camera.class)
public abstract class CameraFreelookMixin {
    @Invoker("setRotation")
    protected abstract void callSetRotation(float yaw, float pitch);

    /**
     * Runs inside Camera.update, after vanilla has copied the player's yaw/pitch and the
     * camera eye position, but before the third-person offset is calculated. Overriding the
     * rotation here means both the offset direction and the final view direction follow the
     * freelook angles. The camera therefore stays attached to the player instead of sitting
     * at one fixed point and pivoting in place like a freecam.
     */
    @Inject(
            method = "update(Lnet/minecraft/world/World;Lnet/minecraft/entity/Entity;ZZF)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/render/Camera;clipToSpace(F)F")
    )
    private void minevex$useFreelookRotationForThirdPersonPosition(World world, Entity entity,
                                                                    boolean thirdPerson, boolean frontView,
                                                                    float tickProgress, CallbackInfo ci) {
        if (!MinevexClientMod.isFreelookActive()) return;
        Camera self = (Camera) (Object) this;
        MinevexClientMod.initFreelookRotation(self.getYaw(), self.getPitch());
        callSetRotation(MinevexClientMod.getFreelookYaw(), MinevexClientMod.getFreelookPitch());
    }

    /**
     * Safety net for any path that skips the third-person block (for example a first-person
     * camera while freelook is enabled). It only re-applies the rotation; position is always
     * left to vanilla so the camera can never detach from the player.
     */
    @Inject(
            method = "update(Lnet/minecraft/world/World;Lnet/minecraft/entity/Entity;ZZF)V",
            at = @At("RETURN")
    )
    private void minevex$applyFreelookCameraRotation(World world, Entity entity,
                                                      boolean thirdPerson, boolean frontView,
                                                      float tickProgress, CallbackInfo ci) {
        if (!MinevexClientMod.isFreelookActive()) return;
        callSetRotation(MinevexClientMod.getFreelookYaw(), MinevexClientMod.getFreelookPitch());
    }
}
