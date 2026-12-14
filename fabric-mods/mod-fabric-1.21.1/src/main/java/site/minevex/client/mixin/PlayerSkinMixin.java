package site.minevex.client.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import site.minevex.client.MinevexClientPresence;
import site.minevex.client.MinevexSkinAndCosmetics;

/**
 * Applies the local player's custom Minevex skin and equipped 3D waving Minevex Cape,
 * and renders other Minevex Client players' equipped capes when enabled.
 */
@Mixin(AbstractClientPlayerEntity.class)
public abstract class PlayerSkinMixin {
    @Inject(method = "getSkinTextures", at = @At("RETURN"), cancellable = true)
    private void minevex$applyCustomSkinAndCape(CallbackInfoReturnable<SkinTextures> cir) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) {
            return;
        }
        SkinTextures orig = cir.getReturnValue();
        if (orig == null) return;

        boolean isLocal = mc.player != null && (Object) this == mc.player;
        if (isLocal) {
            Identifier customBody = MinevexSkinAndCosmetics.getCustomSkinId();
            Identifier customCape = MinevexSkinAndCosmetics.getEquippedCapeId();
            if (customBody == null && customCape == null) return;

            Identifier body = customBody != null ? customBody : orig.texture();
            Identifier cape = customCape != null ? customCape : orig.capeTexture();
            Identifier elytra = customCape != null ? customCape : orig.elytraTexture();
                cir.setReturnValue(new SkinTextures(body, orig.textureUrl(), cape, elytra,
                    customBody != null ? MinevexSkinAndCosmetics.getCustomSkinModel(orig.model()) : orig.model(), orig.secure()));
            return;
        }

        if (!site.minevex.client.MinevexClientMod.CONFIG.showOtherPlayersCosmetics) return;
        AbstractClientPlayerEntity self = (AbstractClientPlayerEntity) (Object) this;
        if (self.getGameProfile() == null) return;
        String remoteName = self.getGameProfile().getName();
        String remoteCapeId = MinevexClientPresence.getEquippedCape(remoteName);
        if (remoteCapeId == null || remoteCapeId.isEmpty() || "none".equals(remoteCapeId)) return;

        Identifier remoteCape = MinevexSkinAndCosmetics.getCapeIdByName(remoteCapeId);
        if (remoteCape == null) return;
        cir.setReturnValue(new SkinTextures(orig.texture(), orig.textureUrl(), remoteCape, remoteCape, orig.model(), orig.secure()));
    }
}
