package site.minevex.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexHudConfig;
import site.minevex.client.MinevexUiDraw;

/**
 * Replaces the bright gray hotbar background with a sleek Minevex obsidian dark bar
 * and violet selected-slot highlight ONCE per frame right before hotbar slot 0 renders.
 */
@Mixin(Hud.class)
public abstract class InGameHudMixin {
    @Unique
    private boolean minevex$hotbarDrawn = false;

    @Inject(method = "extractItemHotbar", at = @At("HEAD"), require = 0)
    private void minevex$resetHotbarFlag(GuiGraphicsExtractor ctx, DeltaTracker tickCounter, CallbackInfo ci) {
        this.minevex$hotbarDrawn = false;
    }

    /** The custom crosshair replaces the vanilla one only when its module is enabled. */
    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true, require = 0)
    private void minevex$suppressVanillaCrosshair(GuiGraphicsExtractor ctx, DeltaTracker tickCounter, CallbackInfo ci) {
        MinevexHudConfig.HudModule m = MinevexClientMod.CONFIG.modules.get("crosshair");
        if (m != null && m.enabled) ci.cancel();
    }

    /** No Pumpkin Blur + Clean Overlays (powder snow frost blur). */
    @Inject(method = "extractTextureOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void minevex$cleanScreenOverlays(GuiGraphicsExtractor ctx, Identifier texture, float opacity, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG == null || texture == null) return;
        String path = texture.getPath();
        if (MinevexClientMod.CONFIG.noPumpkinBlur && path.contains("pumpkinblur")) {
            ci.cancel();
            return;
        }
        if (MinevexClientMod.CONFIG.cleanOverlays && path.contains("powder_snow")) {
            ci.cancel();
        }
    }

    /** Clean Overlays: disables dark corner vignette for clearer PvP vision & lower GPU fillrate. */
    @Inject(method = "extractVignette", at = @At("HEAD"), cancellable = true, require = 0)
    private void minevex$noVignette(GuiGraphicsExtractor ctx, Entity entity, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.cleanOverlays) {
            ci.cancel();
        }
    }

    @Inject(
            method = "extractItemHotbar",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/Hud;extractSlot(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IILnet/minecraft/client/DeltaTracker;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;I)V",
                    ordinal = 0
            ),
            require = 0
    )
    private void minevex$drawDarkHotbarTheme(GuiGraphicsExtractor ctx, DeltaTracker tickCounter, CallbackInfo ci) {
        if (this.minevex$hotbarDrawn) {
            return;
        }
        this.minevex$hotbarDrawn = true;
        if (!MinevexClientMod.CONFIG.inventoryTheme) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc != null ? mc.player : null;
        if (player == null) return;

        int sw = ctx.guiWidth();
        int sh = ctx.guiHeight();
        int cx = sw / 2;
        int bx = cx - 91;
        int by = sh - 22;

        // Sleek obsidian hotbar container + subtle purple top accent
        ctx.fill(bx, by, bx + 182, by + 22, MinevexUiDraw.scaleAlpha(0xDF0B1020, MinevexUiDraw.menuOpacity()));
        MinevexClientMod.drawRectBorder(ctx, bx, by, 182, 22, 0xFF26314A);

        // 9 recessed slot dividers
        for (int i = 0; i < 9; i++) {
            int sx = bx + 2 + i * 20;
            ctx.fill(sx, by + 2, sx + 18, by + 20, 0xCC0E1526);
            MinevexClientMod.drawRectBorder(ctx, sx, by + 2, 18, 18, 0xFF1E293B);
        }

        // Bright violet glow on active selected hotbar slot
        int sel = player.getInventory().getSelectedSlot();
        if (sel >= 0 && sel < 9) {
            int selX = bx + 1 + sel * 20;
            ctx.fill(selX, by + 1, selX + 20, by + 21, 0x458B5CF6);
            MinevexClientMod.drawRectBorder(ctx, selX, by + 1, 20, 20, 0xFF8B5CF6);
            ctx.fill(selX + 1, by, selX + 19, by + 2, 0xFFC4B5FD);
        }

        // Sleek dark obsidian offhand slot if offhand item is equipped
        if (!player.getOffhandItem().isEmpty()) {
            HumanoidArm offArm = player.getMainArm().getOpposite();
            int ox = (offArm == HumanoidArm.LEFT) ? (cx - 91 - 29) : (cx + 91 + 7);
            ctx.fill(ox, by, ox + 22, by + 22, MinevexUiDraw.scaleAlpha(0xDF0B1020, MinevexUiDraw.menuOpacity()));
            MinevexClientMod.drawRectBorder(ctx, ox, by, 22, 22, 0xFF8B5CF6);
        }
    }
}
