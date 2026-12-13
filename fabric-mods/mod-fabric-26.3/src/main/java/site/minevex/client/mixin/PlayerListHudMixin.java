package site.minevex.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexClientPresence;
import site.minevex.client.MinevexUiDraw;

/**
 * Displays the Minevex Client logo badge & optional cosmetic tag prefix in the TAB player list
 * for both the local player and all other online Minevex Client players on the same server.
 */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerListHudMixin {

    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void minevex$prependClientPrefix(PlayerInfo entry, CallbackInfoReturnable<Component> cir) {
        if (!MinevexClientMod.CONFIG.clientTabBadge) return;
        if (!MinevexClientPresence.isMinevexPlayer(entry)) return;
        Component orig = cir.getReturnValue();
        if (orig == null) return;

        // Reserve clean space right before the player's rank/name for the pixel Minevex logo emblem
        MutableComponent badge = Component.literal("   ");

        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = mc != null && mc.player != null && entry.getProfile() != null
                && mc.player.getGameProfile() != null
                && entry.getProfile().name().equalsIgnoreCase(mc.player.getGameProfile().name());
        String tag = (isLocal || MinevexClientMod.CONFIG.showOtherPlayersCosmetics)
                ? MinevexClientPresence.getEquippedTag(entry) : "none";
        if ("tag_mvx".equals(tag)) {
            badge.append(Component.literal("[MINEVEX] ").withStyle(s -> s.withColor(0xC084FC).withBold(true)));
        } else if ("tag_pvp".equals(tag)) {
            badge.append(Component.literal("[PVP] ").withStyle(s -> s.withColor(0x34D399).withBold(true)));
        } else if ("tag_og".equals(tag)) {
            badge.append(Component.literal("[OG] ").withStyle(s -> s.withColor(0xFBBF24).withBold(true)));
        }

        cir.setReturnValue(badge.append(orig));
    }

    @Inject(method = "extractPingIcon", at = @At("TAIL"))
    private void minevex$drawTabLogoEmblem(GuiGraphicsExtractor ctx, int width, int x, int y, PlayerInfo entry, CallbackInfo ci) {
        // The logo emblem is always on for Minevex players. Only the optional text tag can be disabled.
        if (!MinevexClientPresence.isMinevexPlayer(entry)) return;
        // Draw crisp shadowed Minevex logo right before the player's rank/name in TAB
        Minecraft mc = Minecraft.getInstance();
        boolean hasHead = mc != null && (mc.isLocalServer()
                || (mc.getConnection() != null && mc.getConnection().onlineMode()));
        int logoX = x + (hasHead ? 10 : 1);
        MinevexUiDraw.drawMiniEmblemWithShadow(ctx, logoX, y + 1, 1);
    }
}
