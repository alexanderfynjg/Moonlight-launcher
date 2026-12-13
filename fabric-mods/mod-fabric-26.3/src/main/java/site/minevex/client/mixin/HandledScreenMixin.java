package site.minevex.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.DispenserScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.HopperScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexUiDraw;

/**
 * Applies the Minevex Dark Obsidian + Violet GUI Theme to vanilla in-game containers
 * (Player Inventory, Chests, Crafting Table, Shulkers, Hoppers, Furnaces, etc.)
 * whenever Minevex GUI Theme is enabled in Minevex Client Settings.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class HandledScreenMixin extends Screen {
    @Shadow
    protected int imageWidth;
    @Shadow
    protected int imageHeight;
    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;
    @Shadow
    protected int titleLabelX;
    @Shadow
    protected int titleLabelY;
    @Shadow
    protected int inventoryLabelX;
    @Shadow
    protected int inventoryLabelY;
    @Shadow
    @Final
    protected Component playerInventoryTitle;
    @Shadow
    @Final
    protected AbstractContainerMenu menu;

    protected HandledScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "extractSlots", at = @At("HEAD"), require = 0)
    private void minevex$applyContainerTheme(GuiGraphicsExtractor ctx, int mouseX, int mouseY, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.inventoryTheme) {
            return;
        }
        Object self = this;
        String cls = self.getClass().getName();
        if (!cls.startsWith("net.minecraft.client.gui.screens.inventory.")) {
            return;
        }

        boolean isFullReplace = (self instanceof InventoryScreen)
                || (self instanceof ContainerScreen)
                || (self instanceof CraftingScreen)
                || (self instanceof ShulkerBoxScreen)
                || (self instanceof HopperScreen)
                || (self instanceof DispenserScreen);

        // NOTE: AbstractContainerScreen.extractRenderState() already translates pose by (this.leftPos, this.topPos)
        // before invoking extractSlots(), so origin (0, 0) here IS the container's top-left corner!
        int w = this.imageWidth;
        int h = this.imageHeight;

        if (isFullReplace) {
            int bg = MinevexUiDraw.scaleAlpha(0xF20D0D10, MinevexUiDraw.menuOpacity());
            if (self instanceof InventoryScreen) {
                // Draw matte-obsidian around the vanilla 3D player viewport (26,8)-(75,78)
                // so the player model stays 100% crisp, never obscured, and never offset.
                ctx.fill(0, 0, w, 8, bg);
                ctx.fill(0, 78, w, h, bg);
                ctx.fill(0, 8, 26, 78, bg);
                ctx.fill(75, 8, w, 78, bg);
                MinevexClientMod.drawRectBorder(ctx, 25, 7, 51, 72, 0xFF27272A);
            } else {
                ctx.fill(0, 0, w, h, bg);
            }
            MinevexClientMod.drawRectBorder(ctx, 0, 0, w, h, 0xFF27272A);
            ctx.fill(1, 1, w - 1, 3, 0xFF8B5CF6);

            if (this.menu != null && this.menu.slots != null) {
                for (Slot slot : this.menu.slots) {
                    if (slot != null && slot.isActive()) {
                        int sx = slot.x - 1;
                        int sy = slot.y - 1;
                        ctx.fill(sx, sy, sx + 18, sy + 18, 0xE6141418);
                        MinevexClientMod.drawRectBorder(ctx, sx, sy, 18, 18, 0xFF2A2A32);
                    }
                }
            }

            if (self instanceof InventoryScreen) {
                drawMiniArrow(ctx, 137, 32);
            } else if (self instanceof CraftingScreen) {
                drawMiniArrow(ctx, 93, 39);
            }
        } else {
            ctx.fill(0, 0, w, h, MinevexUiDraw.scaleAlpha(0xA80D0D10, MinevexUiDraw.menuOpacity()));
            ctx.fill(1, 1, w - 1, 3, 0xFF8B5CF6);
            MinevexClientMod.drawRectBorder(ctx, 0, 0, w, h, 0xFF27272A);
            if (this.menu != null && this.menu.slots != null) {
                for (Slot slot : this.menu.slots) {
                    if (slot != null && slot.isActive()) {
                        MinevexClientMod.drawRectBorder(ctx, slot.x - 1, slot.y - 1, 18, 18, 0xFF2A2A32);
                    }
                }
            }
        }
    }

    private static void drawMiniArrow(GuiGraphicsExtractor ctx, int x, int y) {
        ctx.fill(x, y + 3, x + 10, y + 5, 0xFF8B5CF6);
        ctx.fill(x + 8, y + 1, x + 10, y + 7, 0xFFA78BFA);
        ctx.fill(x + 10, y + 2, x + 12, y + 6, 0xFFA78BFA);
        ctx.fill(x + 12, y + 3, x + 13, y + 5, 0xFFC4B5FD);
    }

    @Inject(method = "extractLabels", at = @At("HEAD"), cancellable = true, require = 0)
    private void minevex$drawLightContainerLabels(GuiGraphicsExtractor ctx, int mouseX, int mouseY, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.inventoryTheme) {
            return;
        }
        Object self = this;
        String cls = self.getClass().getName();
        if (!cls.startsWith("net.minecraft.client.gui.screens.inventory.") || self instanceof CreativeModeInventoryScreen) {
            return;
        }
        if (this.font != null) {
            ctx.text(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xFFF8FAFC);
            ctx.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFF94A3B8);
        }
        ci.cancel();
    }
}
