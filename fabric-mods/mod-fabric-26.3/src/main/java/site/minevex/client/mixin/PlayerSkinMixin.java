package site.minevex.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.core.ClientAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import site.minevex.client.MinevexClientPresence;
import site.minevex.client.MinevexSkinAndCosmetics;

/**
 * Applies the local player's custom Minevex skin (typed in Launcher Skin Viewer)
 * and equipped 3D waving Minevex Cape — AND renders other Minevex Client players'
 * equipped capes live in multiplayer (synced via MinevexClientPresence, PC & Mobile).
 */
@Mixin(AbstractClientPlayer.class)
public abstract class PlayerSkinMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void minevex$applyCustomSkinAndCape(CallbackInfoReturnable<PlayerSkin> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        PlayerSkin orig = cir.getReturnValue();
        if (orig == null) return;

        boolean isLocal = mc.player != null && (Object) this == mc.player;
        if (isLocal) {
            ClientAsset.Texture customBody = MinevexSkinAndCosmetics.getCustomSkinAsset();
            ClientAsset.Texture customCape = MinevexSkinAndCosmetics.getEquippedCapeAsset();
            if (customBody == null && customCape == null) return;

            ClientAsset.Texture body = customBody != null ? customBody : orig.body();
            ClientAsset.Texture cape = customCape != null ? customCape : orig.cape();
            ClientAsset.Texture elytra = customCape != null ? customCape : orig.elytra();
                cir.setReturnValue(new PlayerSkin(body, cape, elytra,
                    customBody != null ? MinevexSkinAndCosmetics.getCustomSkinModel(orig.model()) : orig.model(), orig.secure()));
            return;
        }

        // Remote Minevex Client player: render their equipped Minevex cape if enabled
        if (!site.minevex.client.MinevexClientMod.CONFIG.showOtherPlayersCosmetics) return;
        AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
        if (self.getGameProfile() == null) return;
        String remoteName = self.getGameProfile().name();
        String remoteCapeId = MinevexClientPresence.getEquippedCape(remoteName);
        if (remoteCapeId == null || remoteCapeId.isEmpty() || "none".equals(remoteCapeId)) return;

        ClientAsset.Texture remoteCape = MinevexSkinAndCosmetics.getCapeAssetById(remoteCapeId);
        if (remoteCape == null) return;
        cir.setReturnValue(new PlayerSkin(orig.body(), remoteCape, remoteCape, orig.model(), orig.secure()));
    }
}
