package site.minevex.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Allows Sodium 0.6+ / 0.8+ to run cleanly on Minevex Launcher for Android (MobileGlues GL 4.0).
 * Sodium's PostLaunchChecks.isUsingPojavLauncher() hard-crashes whenever POJAV_RENDERER is present;
 * @Pseudo + require = 0 makes this a zero-cost no-op when Sodium is not installed.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.compatibility.checks.PostLaunchChecks", remap = false)
public final class SodiumPostLaunchChecksMixin {

    @Inject(method = "isUsingPojavLauncher", at = @At("HEAD"), cancellable = true, require = 0)
    private static void minevex$allowMobileGluesSodium(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }
}
