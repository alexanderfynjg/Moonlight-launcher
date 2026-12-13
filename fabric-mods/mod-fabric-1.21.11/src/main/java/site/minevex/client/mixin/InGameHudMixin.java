package site.minevex.client.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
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
@Mixin(InGameHud.class)
public abstract class InGameHudMixin {
    @Shadow
    @Final
    private MinecraftClient client;

    @Unique
    private boolean minevex$hotbarDrawn = false;

    @Shadow
    protected abstract PlayerEntity getCameraPlayer();

    @Inject(method = "renderHotbar", at = @At("HEAD"))
    private void minevex$resetHotbarFlag(DrawContext ctx, RenderTickCounter tickCounter, CallbackInfo ci) {
        this.minevex$hotbarDrawn = false;
    }

    /** The custom crosshair replaces the vanilla one only when its module is enabled. */
    @Inject(
            method = "renderCrosshair(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/client/render/RenderTickCounter;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void minevex$suppressVanillaCrosshair(DrawContext ctx, RenderTickCounter tickCounter, CallbackInfo ci) {
        MinevexHudConfig.HudModule m = MinevexClientMod.CONFIG.modules.get("crosshair");
        if (m != null && m.enabled) ci.cancel();
    }

    /** No Pumpkin Blur + Clean Overlays (powder snow frost blur). */
    @Inject(
            method = "renderOverlay(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/util/Identifier;F)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void minevex$cleanScreenOverlays(DrawContext ctx, Identifier texture, float opacity, CallbackInfo ci) {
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
    @Inject(
            method = "renderVignetteOverlay(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/entity/Entity;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void minevex$noVignette(DrawContext ctx, Entity entity, CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.cleanOverlays) {
            ci.cancel();
        }
    }

    @Inject(
            method = "renderHotbar",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/hud/InGameHud;renderHotbarItem(Lnet/minecraft/client/gui/DrawContext;IILnet/minecraft/client/render/RenderTickCounter;Lnet/minecraft/entity/player/PlayerEntity;Lnet/minecraft/item/ItemStack;I)V",
                    ordinal = 0
            )
    )
    private void minevex$drawDarkHotbarTheme(DrawContext ctx, RenderTickCounter tickCounter, CallbackInfo ci) {
        if (this.minevex$hotbarDrawn) {
            return;
        }
        this.minevex$hotbarDrawn = true;
        if (!MinevexClientMod.CONFIG.inventoryTheme) {
            return;
        }
        PlayerEntity player = this.getCameraPlayer();
        if (player == null) return;

        int sw = ctx.getScaledWindowWidth();
        int sh = ctx.getScaledWindowHeight();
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
        if (!player.getOffHandStack().isEmpty()) {
            Arm offArm = player.getMainArm().getOpposite();
            int ox = (offArm == Arm.LEFT) ? (cx - 91 - 29) : (cx + 91 + 7);
            ctx.fill(ox, by, ox + 22, by + 22, MinevexUiDraw.scaleAlpha(0xDF0B1020, MinevexUiDraw.menuOpacity()));
            MinevexClientMod.drawRectBorder(ctx, ox, by, 22, 22, 0xFF8B5CF6);
        }
    }
}
