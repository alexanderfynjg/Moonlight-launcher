package site.minevex.client.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo;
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
@Mixin(AbstractClientPlayerEntity.class)
public abstract class PlayerSkinMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void minevex$applyCustomSkinAndCape(CallbackInfoReturnable<SkinTextures> cir) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) {
            return;
        }
        SkinTextures orig = cir.getReturnValue();
        if (orig == null) return;

        boolean isLocal = mc.player != null && (Object) this == mc.player;
        if (isLocal) {
            AssetInfo.TextureAsset customBody = MinevexSkinAndCosmetics.getCustomSkinAsset();
            AssetInfo.TextureAsset customCape = MinevexSkinAndCosmetics.getEquippedCapeAsset();
            if (customBody == null && customCape == null) return;

            AssetInfo.TextureAsset body = customBody != null ? customBody : orig.body();
            AssetInfo.TextureAsset cape = customCape != null ? customCape : orig.cape();
            AssetInfo.TextureAsset elytra = customCape != null ? customCape : orig.elytra();
                cir.setReturnValue(new SkinTextures(body, cape, elytra,
                    customBody != null ? MinevexSkinAndCosmetics.getCustomSkinModel(orig.model()) : orig.model(), orig.secure()));
            return;
        }

        // Remote Minevex Client player: render their equipped Minevex cape if enabled
        if (!site.minevex.client.MinevexClientMod.CONFIG.showOtherPlayersCosmetics) return;
        AbstractClientPlayerEntity self = (AbstractClientPlayerEntity) (Object) this;
        if (self.getGameProfile() == null) return;
        String remoteName = self.getGameProfile().name();
        String remoteCapeId = MinevexClientPresence.getEquippedCape(remoteName);
        if (remoteCapeId == null || remoteCapeId.isEmpty() || "none".equals(remoteCapeId)) return;

        AssetInfo.TextureAsset remoteCape = MinevexSkinAndCosmetics.getCapeAssetById(remoteCapeId);
        if (remoteCape == null) return;
        cir.setReturnValue(new SkinTextures(orig.body(), remoteCape, remoteCape, orig.model(), orig.secure()));
    }
}
