package site.minevex.client.mixin;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import site.minevex.client.MinevexClientMod;

/**
 * Ends the main-menu showcase drag. mouseReleased is declared on Screen, not on TitleScreen,
 * so the injection must live here - otherwise the drag flag never clears and the character
 * keeps following the mouse after the button is released.
 */
@Mixin(Screen.class)
public abstract class ScreenDragReleaseMixin {
    @Inject(method = "mouseReleased", at = @At("HEAD"))
    private void minevex$clearTitleSkinDrag(MouseButtonEvent click, CallbackInfoReturnable<Boolean> cir) {
        if (click != null && click.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            MinevexClientMod.titleSkinDragging = false;
        }
    }
}
