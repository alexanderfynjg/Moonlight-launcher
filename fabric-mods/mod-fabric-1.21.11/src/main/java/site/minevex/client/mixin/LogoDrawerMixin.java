package site.minevex.client.mixin;

import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.LogoDrawer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ColorHelper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Replaces the default gray MINECRAFT JAVA EDITION title logo with the custom 3D beveled
 * MINEVEX CLIENT EDITION emblem banner with subtle floating motion when Custom Title UI is enabled.
 */
@Mixin(LogoDrawer.class)
public abstract class LogoDrawerMixin {
    @Unique
    private static final Identifier MINEVEX_TITLE_LOGO = Identifier.of("minevex-client", "textures/gui/minevex_title_logo.png");

    @Shadow
    @Final
    private boolean ignoreAlpha;

    @Inject(method = "draw(Lnet/minecraft/client/gui/DrawContext;IFI)V", at = @At("HEAD"), cancellable = true)
    private void minevex$drawCustomLogo(DrawContext ctx, int screenWidth, float alpha, int y, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.customTitleScreen) {
            return;
        }
        // Clean dedicated Minevex Main Menu uses the crisp top-left MinevexClient font brand lockup (no center banner clutter).
        ci.cancel();
    }
}
