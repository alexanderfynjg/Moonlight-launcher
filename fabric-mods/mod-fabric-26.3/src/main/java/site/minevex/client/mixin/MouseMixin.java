package site.minevex.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Handles raw mouse delta before vanilla turns it into player rotation.
 * Hold-zoom scales the delta; freelook consumes it entirely and zeroes it so
 * the player's yaw/pitch never change while the detached camera is active.
 */
@Mixin(MouseHandler.class)
public abstract class MouseMixin {
    @Accessor("accumulatedDX")
    abstract void minevex$setCursorDeltaX(double value);

    @Accessor("accumulatedDX")
    abstract double minevex$getCursorDeltaX();

    @Accessor("accumulatedDY")
    abstract void minevex$setCursorDeltaY(double value);

    @Accessor("accumulatedDY")
    abstract double minevex$getCursorDeltaY();

    @Unique private float minevex$savedYaw;
    @Unique private float minevex$savedPitch;
    @Unique private boolean minevex$savedLook;

    @Inject(method = "turnPlayer", at = @At("RETURN"), require = 0)
    private void minevex$restorePlayerLook(double movementTime, CallbackInfo ci) {
        if (!minevex$savedLook) return;
        minevex$savedLook = false;
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null) return;
        if (!MinevexClientMod.isFreelookActive()) return;
        // Second guarantee: even if some input path bypassed the turn cancel, the body
        // returns to its original yaw/pitch so movement stays straight.
        client.player.setYRot(minevex$savedYaw);
        client.player.setXRot(minevex$savedPitch);
    }

    @Inject(method = "turnPlayer", at = @At("HEAD"), require = 0)
    private void minevex$mouseLookRouting(double movementTime, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.options == null) return;
        minevex$savedLook = MinevexClientMod.isFreelookActive() && client.player != null;
        if (minevex$savedLook) {
            minevex$savedYaw = client.player.getYRot();
            minevex$savedPitch = client.player.getXRot();
        }

        int speedPct = MinevexClientMod.CONFIG != null ? MinevexClientMod.CONFIG.mouseSpeedPct : 100;
        speedPct = Math.max(1, Math.min(300, speedPct));
        if (speedPct != 100) {
            double mouseScale = speedPct / 100.0D;
            minevex$setCursorDeltaX(minevex$getCursorDeltaX() * mouseScale);
            minevex$setCursorDeltaY(minevex$getCursorDeltaY() * mouseScale);
        }

        if (MinevexClientMod.isFreelookActive()) {
            double sensitivity = client.options.sensitivity().get();
            double f = sensitivity * 0.6000000238418579D + 0.20000000298023224D;
            double scale = f * f * f * 8.0D;
            if (client.options.getCameraType().isFirstPerson()
                    && client.player != null && client.player.isScoping()) {
                scale = f * f * f;
            }
            double lookX = minevex$getCursorDeltaX() * scale;
            double lookY = minevex$getCursorDeltaY() * scale;
            if (MinevexClientMod.isZoomHeld()) {
                lookX *= 0.25D;
                lookY *= 0.25D;
            }
            if (client.options.invertMouseX().get()) lookX = -lookX;
            if (client.options.invertMouseY().get()) lookY = -lookY;
            MinevexClientMod.rotateFreelook(lookX, lookY);

            minevex$setCursorDeltaX(0.0D);
            minevex$setCursorDeltaY(0.0D);
            return;
        }

        if (MinevexClientMod.isZoomHeld()) {
            minevex$setCursorDeltaX(minevex$getCursorDeltaX() * 0.25);
            minevex$setCursorDeltaY(minevex$getCursorDeltaY() * 0.25);
        }
    }
}
