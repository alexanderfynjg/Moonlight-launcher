package site.minevex.client.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.Generic3x3ContainerScreen;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.HopperScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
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
@Mixin(HandledScreen.class)
public abstract class HandledScreenMixin extends Screen {
    @Shadow
    protected int backgroundWidth;
    @Shadow
    protected int backgroundHeight;
    @Shadow
    protected int x;
    @Shadow
    protected int y;
    @Shadow
    protected int titleX;
    @Shadow
    protected int titleY;
    @Shadow
    protected int playerInventoryTitleX;
    @Shadow
    protected int playerInventoryTitleY;
    @Shadow
    @Final
    protected Text playerInventoryTitle;
    @Shadow
    @Final
    protected ScreenHandler handler;

    protected HandledScreenMixin(Text title) {
        super(title);
    }

    @Inject(method = "drawSlots", at = @At("HEAD"))
    private void minevex$applyContainerTheme(DrawContext ctx, int mouseX, int mouseY, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.inventoryTheme) {
            return;
        }
        Object self = this;
        String cls = self.getClass().getName();
        if (!cls.startsWith("net.minecraft.client.gui.screen.ingame.")) {
            return;
        }

        boolean isFullReplace = (self instanceof InventoryScreen)
                || (self instanceof GenericContainerScreen)
                || (self instanceof CraftingScreen)
                || (self instanceof ShulkerBoxScreen)
                || (self instanceof HopperScreen)
                || (self instanceof Generic3x3ContainerScreen);

        // NOTE: HandledScreen.render() already translates the matrix by (this.x, this.y)
        // before invoking drawSlots(), so origin (0, 0) here IS the container's top-left corner!
        int w = this.backgroundWidth;
        int h = this.backgroundHeight;

        if (isFullReplace) {
            int bg = MinevexUiDraw.scaleAlpha(0xF20D0D10, MinevexUiDraw.menuOpacity());
            if (self instanceof InventoryScreen) {
                // Draw matte-obsidian around the vanilla 3D player viewport (26,8)-(75,78)
                // so the player model stays 100% crisp, never obscured, and never offset.
                ctx.fill(0, 0, w, 8, bg);
                ctx.fill(0, 78, w, h, bg);
                ctx.fill(0, 8, 26, 78, bg);
                ctx.fill(75, 8, w, 78, bg);
                // Crisp dark border around player viewport
                MinevexClientMod.drawRectBorder(ctx, 25, 7, 51, 72, 0xFF27272A);
            } else {
                ctx.fill(0, 0, w, h, bg);
            }
            // Matte-obsidian frame + signature Minevex purple top hairline
            MinevexClientMod.drawRectBorder(ctx, 0, 0, w, h, 0xFF27272A);
            ctx.fill(1, 1, w - 1, 3, 0xFF8B5CF6);

            if (this.handler != null && this.handler.slots != null) {
                for (Slot slot : this.handler.slots) {
                    if (slot != null && slot.isEnabled()) {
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
            // Specialized containers (Furnace, Brewing, Enchanting, Anvil, Smithing, Villager, Beacon):
            // matte-obsidian wash + purple accent + recessed slot frames so vanilla progress gauges stay visible.
            ctx.fill(0, 0, w, h, MinevexUiDraw.scaleAlpha(0xA80D0D10, MinevexUiDraw.menuOpacity()));
            ctx.fill(1, 1, w - 1, 3, 0xFF8B5CF6);
            MinevexClientMod.drawRectBorder(ctx, 0, 0, w, h, 0xFF27272A);
            if (this.handler != null && this.handler.slots != null) {
                for (Slot slot : this.handler.slots) {
                    if (slot != null && slot.isEnabled()) {
                        MinevexClientMod.drawRectBorder(ctx, slot.x - 1, slot.y - 1, 18, 18, 0xFF2A2A32);
                    }
                }
            }
        }
    }

    private static void drawMiniArrow(DrawContext ctx, int x, int y) {
        ctx.fill(x, y + 3, x + 10, y + 5, 0xFF8B5CF6);
        ctx.fill(x + 8, y + 1, x + 10, y + 7, 0xFFA78BFA);
        ctx.fill(x + 10, y + 2, x + 12, y + 6, 0xFFA78BFA);
        ctx.fill(x + 12, y + 3, x + 13, y + 5, 0xFFC4B5FD);
    }

    @Inject(method = "drawForeground", at = @At("HEAD"), cancellable = true)
    private void minevex$drawLightContainerLabels(DrawContext ctx, int mouseX, int mouseY, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.inventoryTheme) {
            return;
        }
        Object self = this;
        String cls = self.getClass().getName();
        if (!cls.startsWith("net.minecraft.client.gui.screen.ingame.") || self instanceof CreativeInventoryScreen) {
            return;
        }
        if (this.textRenderer != null) {
            ctx.drawTextWithShadow(this.textRenderer, this.title, this.titleX, this.titleY, 0xFFF8FAFC);
            ctx.drawTextWithShadow(this.textRenderer, this.playerInventoryTitle, this.playerInventoryTitleX, this.playerInventoryTitleY, 0xFF94A3B8);
        }
        ci.cancel();
    }
}
