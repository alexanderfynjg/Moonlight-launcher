package site.minevex.client.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Renders the "Crafting" header in crisp light slate on the dark Minevex Inventory GUI.
 */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin extends HandledScreen<PlayerScreenHandler> {
    protected InventoryScreenMixin(PlayerScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
    }

    @Inject(method = "drawForeground", at = @At("HEAD"), cancellable = true)
    private void minevex$drawLightCraftingLabel(DrawContext ctx, int mouseX, int mouseY, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.inventoryTheme) {
            return;
        }
        if (this.textRenderer != null) {
            ctx.drawTextWithShadow(this.textRenderer, this.title, this.titleX, this.titleY, 0xFFF8FAFC);
        }
        ci.cancel();
    }
}
