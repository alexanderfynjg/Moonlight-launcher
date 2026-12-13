package site.minevex.client.mixin;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexUiDraw;

@Mixin(OptionsScreen.class)
public abstract class OptionsScreenMixin extends Screen {
    protected OptionsScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void minevex$addOptionsChrome(CallbackInfo ci) {
        this.addRenderableOnly((ctx, mouseX, mouseY, delta) -> {
            if (!MinevexClientMod.CONFIG.minevexGuiTheme) return;
            // Crisp 2px purple top accent bar + mini Minevex emblem on Options screen
            ctx.fill(0, 0, this.width, 2, 0xFF8B5CF6);
            MinevexUiDraw.drawMiniEmblem(ctx, 10, 9, 2);
        });
    }
}
