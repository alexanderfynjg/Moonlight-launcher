package site.minevex.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.EditWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.TabButton;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexAccountScreen;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexHudScreen;
import site.minevex.client.MinevexSettingsScreen;
import site.minevex.client.MinevexUiDraw;

import java.util.List;

/**
 * Applies the custom Minevex background and dark obsidian panel framing across
 * Singleplayer (Select World, Create New World, Edit World), Multiplayer, Options,
 * and sub-option menus, controlled cleanly by Minevex Client Settings.
 */
@Mixin(Screen.class)
public abstract class ScreenBackdropMixin {
    @Unique
    private static final Identifier MINEVEX_MENU_BG = Identifier.fromNamespaceAndPath("minevex-client", "textures/gui/title_bg.png");

    @Shadow
    public int width;
    @Shadow
    public int height;
    @Shadow
    protected Minecraft minecraft;

    @Shadow
    public abstract List<? extends GuiEventListener> children();

    @Inject(method = "extractPanorama", at = @At("HEAD"), cancellable = true)
    private void minevex$replacePanoramaWithCustomBg(GuiGraphicsExtractor ctx, float delta, CallbackInfo ci) {
        Object self = this;
        if (self instanceof TitleScreen) return;
        if (!MinevexClientMod.CONFIG.minevexBackground) return;
        MinevexUiDraw.drawAnimatedPanoramaBackground(ctx, this.width, this.height, 0x80070B16, 0xDA070B16);
        ci.cancel();
    }

    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void minevex$forceMultiplayerBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta,
                                                    CallbackInfo ci) {
        Object self = this;
        if (!(self instanceof JoinMultiplayerScreen)) return;
        boolean bg = MinevexClientMod.CONFIG.minevexBackground;
        // Respect the toggle. When Minevex Background is off, let the vanilla
        // multiplayer background render normally.
        if (!bg) return;
        MinevexUiDraw.drawAnimatedPanoramaBackground(ctx, this.width, this.height, 0x84070B16, 0xDC070B16);
        ci.cancel();
    }

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void minevex$renderCustomMenuBackdrop(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        Object self = this;
        // Skip screens that handle their own specialized backdrop or third-party GUIs
        if (self instanceof TitleScreen
                || self instanceof PauseScreen
                || self instanceof AbstractContainerScreen
                || self instanceof MinevexHudScreen
                || self instanceof MinevexSettingsScreen
                || self instanceof MinevexAccountScreen) {
            return;
        }
        String cls = self.getClass().getName();
        if (cls.contains("sodium") || cls.contains("caffeinemc") || cls.contains("ChatScreen") || cls.contains("DeathScreen")) {
            return;
        }
        if (!cls.startsWith("net.minecraft.client.gui.screens.")) {
            return;
        }

        boolean bgOn = MinevexClientMod.CONFIG.minevexBackground;
        boolean themeOn = MinevexClientMod.CONFIG.minevexGuiTheme;
        if (!bgOn && !themeOn) {
            return;
        }

        // 1. Out of world: animated Minevex panorama. Inside a world: transparent tinted glass so gameplay stays visible!
        MinevexUiDraw.drawMenuBackground(ctx, this.width, this.height, bgOn);

        if (!themeOn) {
            return;
        }

        boolean isCreateWorld = self instanceof CreateWorldScreen;
        boolean isSelectWorld = self instanceof SelectWorldScreen;
        boolean isEditWorld = self instanceof EditWorldScreen;
        boolean isOptions = self instanceof OptionsScreen;

        // 2. Clean dark obsidian top header strip & bottom footer strip
        int headerH = isCreateWorld ? 26 : 30;
        ctx.fill(0, 0, this.width, headerH, 0xE20B1020);
        ctx.fill(0, 0, this.width, 2, 0xFF8B5CF6);
        ctx.fill(0, headerH, this.width, headerH + 1, 0xFF1E293B);
        MinevexUiDraw.drawMiniEmblem(ctx, 10, isCreateWorld ? 7 : 9, 2);

        if (isCreateWorld || isSelectWorld || isEditWorld) {
            int footY = this.height - 36;
            ctx.fill(0, footY, this.width, this.height, 0xE20B1020);
            ctx.fill(0, footY, this.width, footY + 1, 0xFF1E293B);
        }

        // 3. Frame centered form controls cleanly inside a Minevex obsidian glass card
        if (isOptions || isCreateWorld || isEditWorld) {
            int minX = Integer.MAX_VALUE;
            int minY = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int maxY = Integer.MIN_VALUE;
            for (GuiEventListener el : this.children()) {
                if (el instanceof TabButton) continue;
                if (el instanceof AbstractWidget cw && cw.visible && cw.getY() >= headerH + 4 && cw.getY() < this.height - 40) {
                    minX = Math.min(minX, cw.getX());
                    minY = Math.min(minY, cw.getY());
                    maxX = Math.max(maxX, cw.getX() + cw.getWidth());
                    maxY = Math.max(maxY, cw.getY() + cw.getHeight());
                }
            }
            if (minX < maxX && minY < maxY) {
                int padX = 22;
                int padTop = isCreateWorld ? 22 : 14;
                int padBot = 16;
                int cardY = Math.max(headerH + 6, minY - padTop);
                int cardH = Math.min(this.height - 42 - cardY, (maxY - cardY) + padBot);
                if (cardH > 32) {
                    MinevexUiDraw.drawGlassCard(ctx, minX - padX, cardY, (maxX - minX) + padX * 2, cardH);
                }
            }
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void minevex$keyboardArrowScroll(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (event == null) return;
        int k = event.key();
        double delta = (k == 265) ? 2.5 : (k == 264) ? -2.5 : (k == 266) ? 7.0 : (k == 267) ? -7.0 : 0.0;
        if (delta == 0.0) return;
        Screen self = (Screen) (Object) this;
        if (self instanceof ChatScreen) return;
        if (self.getFocused() instanceof EditBox) return;
        if (self.mouseScrolled(this.width / 2.0, this.height / 2.0, 0.0, delta)) {
            cir.setReturnValue(true);
        }
    }
}
