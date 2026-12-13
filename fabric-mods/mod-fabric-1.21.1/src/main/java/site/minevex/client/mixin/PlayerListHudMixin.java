package site.minevex.client.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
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
@Mixin(PlayerListHud.class)
public abstract class PlayerListHudMixin {

    @Inject(method = "getPlayerName", at = @At("RETURN"), cancellable = true)
    private void minevex$prependClientPrefix(PlayerListEntry entry, CallbackInfoReturnable<Text> cir) {
        if (!MinevexClientMod.CONFIG.clientTabBadge) return;
        if (!MinevexClientPresence.isMinevexPlayer(entry)) return;
        Text orig = cir.getReturnValue();
        if (orig == null) return;

        // Reserve clean space right before the player's rank/name for the pixel Minevex logo emblem
        MutableText badge = Text.literal("   ");

        MinecraftClient mc = MinecraftClient.getInstance();
        boolean isLocal = mc != null && mc.player != null && entry.getProfile() != null
                && mc.player.getGameProfile() != null
                && entry.getProfile().getName().equalsIgnoreCase(mc.player.getGameProfile().getName());
        String tag = (isLocal || MinevexClientMod.CONFIG.showOtherPlayersCosmetics)
                ? MinevexClientPresence.getEquippedTag(entry) : "none";
        if ("tag_mvx".equals(tag)) {
            badge.append(Text.literal("[MINEVEX] ").styled(s -> s.withColor(0xC084FC).withBold(true)));
        } else if ("tag_pvp".equals(tag)) {
            badge.append(Text.literal("[PVP] ").styled(s -> s.withColor(0x34D399).withBold(true)));
        } else if ("tag_og".equals(tag)) {
            badge.append(Text.literal("[OG] ").styled(s -> s.withColor(0xFBBF24).withBold(true)));
        }

        cir.setReturnValue(badge.append(orig));
    }

    @Inject(method = "renderLatencyIcon", at = @At("TAIL"))
    private void minevex$drawTabLogoEmblem(DrawContext ctx, int width, int x, int y, PlayerListEntry entry, CallbackInfo ci) {
        // The logo emblem is always on for Minevex players. Only the optional text tag can be disabled.
        if (!MinevexClientPresence.isMinevexPlayer(entry)) return;
        // Draw crisp shadowed Minevex logo right before the player's rank/name in TAB
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean hasHead = mc != null && (mc.isInSingleplayer()
                || (mc.getNetworkHandler() != null && mc.getNetworkHandler().getConnection().isEncrypted()));
        int logoX = x + (hasHead ? 10 : 1);
        MinevexUiDraw.drawMiniEmblemWithShadow(ctx, logoX, y + 1, 1);
    }
}
