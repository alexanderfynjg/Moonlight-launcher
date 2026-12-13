package site.minevex.client.mixin;

import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexCosmeticsScreen;
import site.minevex.client.MinevexHudScreen;
import site.minevex.client.MinevexToolsScreen;
import site.minevex.client.MinevexTopIconButton;
import site.minevex.client.MinevexUiDraw;

@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
    @Unique
    private static final Identifier MINEVEX_TITLE_BG = Identifier.fromNamespaceAndPath("minevex-client", "textures/gui/title_bg.png");

    @Unique
    private Button minevex$joinBtn;
    @Unique
    private Button minevex$webBtn;
    @Unique
    private MinevexTopIconButton minevex$folderBtn;
    @Unique
    private MinevexTopIconButton minevex$cosmeticsBtn;
    @Unique
    private MinevexTopIconButton minevex$settingsBtn;
    @Unique
    private MinevexTopIconButton minevex$hudBtn;
    @Unique
    private boolean minevex$aligned = false;

    @Shadow
    private SplashRenderer splash;

    protected TitleScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void minevex$addTitleActions(CallbackInfo ci) {
        this.minevex$aligned = false;
        this.minevex$joinBtn = null;
        this.minevex$webBtn = null;

        if (MinevexClientMod.CONFIG.customTitleScreen) {
            this.splash = null;
            int cx = this.width / 2;
            int leftX = cx - 100;
            int initY = Math.min(this.height / 4 + 48, Math.max(92, this.height - 150));

            this.minevex$joinBtn = Button.builder(
                    Component.literal("Join MinevexSMP"),
                    btn -> {
                        if (this.minecraft != null) {
                            ServerData info = new ServerData("MinevexSMP", "mc.minevex.site", ServerData.Type.OTHER);
                            ConnectScreen.startConnecting(this, this.minecraft, ServerAddress.parseString("mc.minevex.site"), info, false, null);
                        }
                    }
            ).bounds(leftX, initY, 118, 20).build();
            this.addRenderableWidget(this.minevex$joinBtn);

            this.minevex$webBtn = Button.builder(
                    Component.literal("minevex.site"),
                    btn -> com.mojang.blaze3d.Blaze3D.openUri(java.net.URI.create("https://minevex.site"))
            ).bounds(leftX + 122, initY, 78, 20).build();
            this.addRenderableWidget(this.minevex$webBtn);
        }

        // Compact icon-only top-right action bar with smooth animated hover labels
        int rightEdge = this.width - 10;
        this.minevex$hudBtn = new MinevexTopIconButton(
                rightEdge - 20, 7,
                MinevexTopIconButton.IconKind.HUD, "Open HUD Editor",
                btn -> {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new MinevexHudScreen(MinevexClientMod.CONFIG, this));
                    }
                }
        );
        this.minevex$settingsBtn = new MinevexTopIconButton(
                rightEdge - 44, 7,
                MinevexTopIconButton.IconKind.SETTINGS, "Minevex Mod Menu",
                btn -> {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new MinevexToolsScreen(MinevexClientMod.CONFIG, this));
                    }
                }
        );
        this.minevex$cosmeticsBtn = new MinevexTopIconButton(
                rightEdge - 68, 7,
                MinevexTopIconButton.IconKind.COSMETICS, "Cosmetics Store (Coming Soon)",
                btn -> {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new MinevexCosmeticsScreen(MinevexClientMod.CONFIG, this));
                    }
                }
        );
        this.minevex$folderBtn = new MinevexTopIconButton(
                rightEdge - 92, 7,
                MinevexTopIconButton.IconKind.FOLDER, "Open Profile Folder",
                btn -> MinevexTopIconButton.openProfileDirectory(this.minecraft)
        );
        this.addRenderableWidget(this.minevex$folderBtn);
        this.addRenderableWidget(this.minevex$cosmeticsBtn);
        this.addRenderableWidget(this.minevex$settingsBtn);
        this.addRenderableWidget(this.minevex$hudBtn);
    }

    @Unique
    private void minevex$alignButtonsOnce() {
        if (this.minevex$aligned) return;
        this.minevex$aligned = true;

        int rightEdge = this.width - 10;
        if (this.minevex$folderBtn != null) this.minevex$folderBtn.setPosition(rightEdge - 92, 7);
        if (this.minevex$cosmeticsBtn != null) this.minevex$cosmeticsBtn.setPosition(rightEdge - 68, 7);
        if (this.minevex$settingsBtn != null) this.minevex$settingsBtn.setPosition(rightEdge - 44, 7);
        if (this.minevex$hudBtn != null) this.minevex$hudBtn.setPosition(rightEdge - 20, 7);

        if (!MinevexClientMod.CONFIG.customTitleScreen) {
            return;
        }

        AbstractButton singleBtn = null;
        AbstractButton multiBtn = null;
        AbstractButton realmsBtn = null;
        AbstractButton modsBtn = null;
        AbstractButton optionsBtn = null;
        AbstractButton quitBtn = null;
        AbstractButton langBtn = null;
        AbstractButton accessBtn = null;
        java.util.List<AbstractButton> extraIconBtns = new java.util.ArrayList<>();

        int cx = this.width / 2;
        for (GuiEventListener el : this.children()) {
            if (!(el instanceof AbstractButton cw)) continue;
            if (cw == this.minevex$joinBtn || cw == this.minevex$webBtn || cw == this.minevex$folderBtn || cw == this.minevex$hudBtn || cw == this.minevex$settingsBtn || cw == this.minevex$cosmeticsBtn) continue;
            String msg = cw.getMessage() != null ? cw.getMessage().getString().toLowerCase() : "";
            if (msg.contains("realms")) {
                realmsBtn = cw;
                cw.visible = true;
                cw.active = true;
            } else if (msg.contains("singleplayer")) {
                singleBtn = cw;
            } else if (msg.contains("multiplayer")) {
                multiBtn = cw;
            } else if (msg.startsWith("mods")) {
                modsBtn = cw;
            } else if (msg.contains("options")) {
                optionsBtn = cw;
            } else if (msg.contains("quit")) {
                quitBtn = cw;
            } else if (msg.contains("language")) {
                langBtn = cw;
            } else if (msg.contains("accessibility")) {
                accessBtn = cw;
            } else if (cw.getY() >= this.height - 50) {
                cw.visible = false;
                cw.active = false;
            } else if (cw.getWidth() <= 32 || msg.contains("friend")) {
                // Dock third-party mod icon buttons (e.g. Friends / WorldHost / ReplayMod) cleanly out of the card!
                extraIconBtns.add(cw);
            }
        }

        int leftX = cx - 100;
        int totalRows = 3 + ((realmsBtn != null || modsBtn != null) ? 1 : 0);
        int totalH = totalRows * 24 + 4 + 20;
        int baseY = Math.max(58, Math.min((this.height - totalH) / 2 + 6, this.height - totalH - 28));

        // Dock extra mod icon buttons cleanly outside the right edge of the matte card
        int extraBaseY = baseY + totalRows * 24 + 4;
        for (int i = 0; i < extraIconBtns.size(); i++) {
            AbstractButton eb = extraIconBtns.get(i);
            eb.setPosition(cx + 114, Math.max(40, extraBaseY - i * 24));
        }

        if (this.minevex$joinBtn != null) {
            this.minevex$joinBtn.setPosition(leftX, baseY);
            this.minevex$joinBtn.setWidth(118);
        }
        if (this.minevex$webBtn != null) {
            this.minevex$webBtn.setPosition(leftX + 122, baseY);
            this.minevex$webBtn.setWidth(78);
        }

        int nextY = baseY + 24;
        if (singleBtn != null) {
            singleBtn.setPosition(leftX, nextY);
            singleBtn.setWidth(200);
            nextY += 24;
        }
        if (multiBtn != null) {
            multiBtn.setPosition(leftX, nextY);
            multiBtn.setWidth(200);
            nextY += 24;
        }
        if (realmsBtn != null && modsBtn != null) {
            realmsBtn.setPosition(leftX, nextY);
            realmsBtn.setWidth(98);
            modsBtn.setPosition(leftX + 102, nextY);
            modsBtn.setWidth(98);
            nextY += 24;
        } else if (realmsBtn != null) {
            realmsBtn.setPosition(leftX, nextY);
            realmsBtn.setWidth(200);
            nextY += 24;
        } else if (modsBtn != null) {
            modsBtn.setPosition(leftX, nextY);
            modsBtn.setWidth(200);
            nextY += 24;
        }

        // Fit [Lang(20)] [Options(74)] [Quit(74)] [Access(20)] = 200px cleanly INSIDE the glass card!
        int footerY = nextY + 4;
        if (langBtn != null) {
            langBtn.setPosition(leftX, footerY);
            langBtn.setWidth(20);
        }
        if (optionsBtn != null) {
            optionsBtn.setPosition(leftX + 24, footerY);
            optionsBtn.setWidth(74);
        }
        if (quitBtn != null) {
            quitBtn.setPosition(leftX + 102, footerY);
            quitBtn.setWidth(74);
        }
        if (accessBtn != null) {
            accessBtn.setPosition(leftX + 180, footerY);
            accessBtn.setWidth(20);
        }
    }

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void minevex$renderCustomBackdrop(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        this.minevex$alignButtonsOnce();

        if (MinevexClientMod.CONFIG.minevexBackground) {
            MinevexUiDraw.drawAnimatedPanoramaBackground(ctx, this.width, this.height, 0x5E09090B, 0xBC09090B);
        }

        if (MinevexClientMod.CONFIG.minevexGuiTheme) {
            String playerName = (this.minecraft != null && this.minecraft.getUser() != null)
                    ? this.minecraft.getUser().getName() : "minevex.site";
            MinevexUiDraw.drawTopBar(ctx, this.font, this.width, playerName, 112);
        }

        if (MinevexClientMod.CONFIG.customTitleScreen && MinevexClientMod.CONFIG.minevexGuiTheme) {
            int minX = Integer.MAX_VALUE;
            int minY = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int maxY = Integer.MIN_VALUE;
            for (GuiEventListener el : this.children()) {
                if (el instanceof AbstractButton cw && cw.visible && cw.getY() >= 40) {
                    int center = cw.getX() + cw.getWidth() / 2;
                    if (Math.abs(center - this.width / 2) <= 130) {
                        minX = Math.min(minX, cw.getX());
                        minY = Math.min(minY, cw.getY());
                        maxX = Math.max(maxX, cw.getX() + cw.getWidth());
                        maxY = Math.max(maxY, cw.getY() + cw.getHeight());
                    }
                }
            }
            if (minX < maxX && minY < maxY) {
                int padX = 16;
                int padTop = 14;
                int padBot = 14;
                MinevexUiDraw.drawGlassCard(ctx, minX - padX, minY - padTop, (maxX - minX) + padX * 2, (maxY - minY) + padTop + padBot);
            }
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void minevex$renderTopIconTooltips(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        MinevexTopIconButton.renderAllTooltips(this, ctx, this.font, this.width);
    }
}
