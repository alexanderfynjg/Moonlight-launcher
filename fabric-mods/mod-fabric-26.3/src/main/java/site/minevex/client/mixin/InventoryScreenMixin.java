package site.minevex.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Renders the "Crafting" header in crisp light slate on the dark Minevex Inventory GUI.
 */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin extends AbstractContainerScreen<InventoryMenu> {
    protected InventoryScreenMixin(InventoryMenu handler, Inventory inventory, Component title) {
        super(handler, inventory, title);
    }

    @Inject(method = "extractLabels", at = @At("HEAD"), cancellable = true, require = 0)
    private void minevex$drawLightCraftingLabel(GuiGraphicsExtractor ctx, int mouseX, int mouseY, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.inventoryTheme) {
            return;
        }
        if (this.font != null) {
            ctx.text(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xFFF8FAFC);
        }
        ci.cancel();
    }
}
