package site.minevex.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;

/**
 * Low Shield PvP tool: lowers the held shield in first-person view so it never blocks combat vision.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public class HeldItemRendererMixin {
    @Inject(method = "submitArmWithItem", at = @At("HEAD"), require = 0)
    private void minevex$lowShieldStart(PlayerRenderState playerState,
                                        FirstPersonHandsAndItemsRenderState handsState,
                                        float partialTick, float xRot,
                                        InteractionHand hand, float swingProgress,
                                        ItemStack item, float equipProgress,
                                        PoseStack matrices, SubmitNodeCollector collector, int light,
                                        CallbackInfo ci) {
        if (MinevexClientMod.CONFIG != null && MinevexClientMod.CONFIG.lowShield
                && item != null && item.is(Items.SHIELD)) {
            matrices.translate(0.0F, -0.18F, 0.0F);
        }
    }
}
