package site.minevex.client.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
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
@Mixin(Mouse.class)
public abstract class MouseMixin {
    @Accessor("cursorDeltaX")
    abstract void minevex$setCursorDeltaX(double value);

    @Accessor("cursorDeltaX")
    abstract double minevex$getCursorDeltaX();

    @Accessor("cursorDeltaY")
    abstract void minevex$setCursorDeltaY(double value);

    @Accessor("cursorDeltaY")
    abstract double minevex$getCursorDeltaY();

    @Inject(method = "updateMouse", at = @At("HEAD"))
    private void minevex$mouseLookRouting(double tickProgress, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.options == null) return;

        int speedPct = MinevexClientMod.CONFIG != null ? MinevexClientMod.CONFIG.mouseSpeedPct : 100;
        speedPct = Math.max(1, Math.min(300, speedPct));
        if (speedPct != 100) {
            double mouseScale = speedPct / 100.0D;
            minevex$setCursorDeltaX(minevex$getCursorDeltaX() * mouseScale);
            minevex$setCursorDeltaY(minevex$getCursorDeltaY() * mouseScale);
        }

        if (MinevexClientMod.isFreelookActive()) {
            double sensitivity = client.options.getMouseSensitivity().getValue();
            double f = sensitivity * 0.6000000238418579D + 0.20000000298023224D;
            double scale = f * f * f * 8.0D;
            if (client.options.getPerspective().isFirstPerson()
                    && client.player != null && client.player.isUsingSpyglass()) {
                scale = f * f * f;
            }
            double lookX = minevex$getCursorDeltaX() * scale;
            double lookY = minevex$getCursorDeltaY() * scale;
            if (MinevexClientMod.isZoomHeld()) {
                lookX *= 0.25D;
                lookY *= 0.25D;
            }
            if (client.options.getInvertMouseX().getValue()) lookX = -lookX;
            if (client.options.getInvertMouseY().getValue()) lookY = -lookY;
            MinevexClientMod.rotateFreelook(lookX, lookY);

            // Vanilla must see no delta, otherwise it rotates the player as well.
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
