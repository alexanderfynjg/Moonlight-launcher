package site.minevex.client.mixin;

import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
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
@Mixin(LogoRenderer.class)
public abstract class LogoDrawerMixin {
    @Unique
    private static final Identifier MINEVEX_TITLE_LOGO = Identifier.fromNamespaceAndPath("minevex-client", "textures/gui/minevex_title_logo.png");

    @Shadow
    @Final
    private boolean keepLogoThroughFade;

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IFI)V", at = @At("HEAD"), cancellable = true)
    private void minevex$drawCustomLogo(GuiGraphicsExtractor ctx, int screenWidth, float alpha, int y, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.customTitleScreen) {
            return;
        }
        // Clean dedicated Minevex Main Menu uses the crisp top-left MinevexClient font brand lockup (no center banner clutter).
        ci.cancel();
    }
}
