package site.minevex.client.mixin;

import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.SplashTextRenderer;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.minevex.client.MinevexClientMod;
import site.minevex.client.MinevexCosmeticsScreen;
import site.minevex.client.MinevexHudScreen;
import site.minevex.client.MinevexSkinAndCosmetics;
import site.minevex.client.MinevexToolsScreen;
import site.minevex.client.MinevexTopIconButton;
import site.minevex.client.MinevexUiDraw;

@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
    @Unique
    private ButtonWidget minevex$joinBtn;
    @Unique
    private ButtonWidget minevex$customizeBtn;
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
    @Unique
    private int minevex$brandX = 24;
    @Unique
    private int minevex$brandY = 48;
    @Unique
    private int minevex$showcaseCx = 0;
    @Unique
    private int minevex$showcaseFeetY = 0;
    @Unique
    private int minevex$showcaseScale = 3;
    @Unique
    private float minevex$skinYaw = 0.0f;
    @Unique
    private boolean minevex$draggingSkin = false;
    @Unique
    private double minevex$lastDragX = 0.0;
    @Unique
    private long minevex$lastFrameNs = 0L;

    @Shadow
    private SplashTextRenderer splashText;

    protected TitleScreenMixin(Text title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void minevex$addTitleActions(CallbackInfo ci) {
        this.minevex$aligned = false;
        this.minevex$joinBtn = null;
        this.minevex$customizeBtn = null;

        if (MinevexClientMod.CONFIG.customTitleScreen) {
            this.splashText = null;
            this.minevex$joinBtn = ButtonWidget.builder(
                    Text.literal("Join MinevexSMP"),
                    btn -> {
                        if (this.client != null) {
                            ServerInfo info = new ServerInfo("MinevexSMP", "mc.minevex.site", ServerInfo.ServerType.OTHER);
                            ConnectScreen.connect(this, this.client, ServerAddress.parse("mc.minevex.site"), info, false, null);
                        }
                    }
            ).dimensions(24, 150, 178, 25).build();
            this.addDrawableChild(this.minevex$joinBtn);

            this.minevex$customizeBtn = ButtonWidget.builder(
                    Text.literal("Customize Look"),
                    btn -> {
                        if (this.client != null) {
                            this.client.setScreen(new MinevexCosmeticsScreen(MinevexClientMod.CONFIG, this));
                        }
                    }
            ).dimensions(this.width - 140, this.height - 80, 114, 22).build();
            this.addDrawableChild(this.minevex$customizeBtn);
        }

        int rightEdge = this.width - 10;
        this.minevex$hudBtn = new MinevexTopIconButton(
                rightEdge - 20, 8,
                MinevexTopIconButton.IconKind.HUD, "HUD Editor",
                btn -> {
                    if (this.client != null) {
                        this.client.setScreen(new MinevexHudScreen(MinevexClientMod.CONFIG, this));
                    }
                }
        );
        this.minevex$settingsBtn = new MinevexTopIconButton(
                rightEdge - 44, 8,
                MinevexTopIconButton.IconKind.SETTINGS, "Minevex Mod Menu",
                btn -> {
                    if (this.client != null) {
                        this.client.setScreen(new MinevexToolsScreen(MinevexClientMod.CONFIG, this));
                    }
                }
        );
        this.minevex$cosmeticsBtn = new MinevexTopIconButton(
                rightEdge - 68, 8,
                MinevexTopIconButton.IconKind.COSMETICS, "Minevex Cosmetics",
                btn -> {
                    if (this.client != null) {
                        this.client.setScreen(new MinevexCosmeticsScreen(MinevexClientMod.CONFIG, this));
                    }
                }
        );
        this.minevex$folderBtn = new MinevexTopIconButton(
                rightEdge - 92, 8,
                MinevexTopIconButton.IconKind.FOLDER, "Profile Folder",
                btn -> MinevexTopIconButton.openProfileDirectory(this.client)
        );
        this.addDrawableChild(this.minevex$folderBtn);
        this.addDrawableChild(this.minevex$cosmeticsBtn);
        this.addDrawableChild(this.minevex$settingsBtn);
        this.addDrawableChild(this.minevex$hudBtn);
    }

    @Unique
    private void minevex$alignButtonsOnce() {
        if (this.minevex$aligned) return;
        this.minevex$aligned = true;

        int rightEdge = this.width - 10;
        if (this.minevex$folderBtn != null) this.minevex$folderBtn.setPosition(rightEdge - 92, 8);
        if (this.minevex$cosmeticsBtn != null) this.minevex$cosmeticsBtn.setPosition(rightEdge - 68, 8);
        if (this.minevex$settingsBtn != null) this.minevex$settingsBtn.setPosition(rightEdge - 44, 8);
        if (this.minevex$hudBtn != null) this.minevex$hudBtn.setPosition(rightEdge - 20, 8);

        if (!MinevexClientMod.CONFIG.customTitleScreen) {
            return;
        }

        PressableWidget singleBtn = null;
        PressableWidget multiBtn = null;
        PressableWidget realmsBtn = null;
        PressableWidget modsBtn = null;
        PressableWidget optionsBtn = null;
        PressableWidget quitBtn = null;
        PressableWidget langBtn = null;
        PressableWidget accessBtn = null;
        java.util.List<PressableWidget> extraIconBtns = new java.util.ArrayList<>();

        for (Element el : this.children()) {
            if (!(el instanceof PressableWidget cw)) continue;
            if (cw == this.minevex$joinBtn || cw == this.minevex$customizeBtn
                    || cw == this.minevex$folderBtn || cw == this.minevex$hudBtn
                    || cw == this.minevex$settingsBtn || cw == this.minevex$cosmeticsBtn) continue;
            String msg = cw.getMessage() != null ? cw.getMessage().getString().toLowerCase() : "";
            if (msg.contains("realms")) {
                realmsBtn = cw;
                cw.setMessage(Text.literal("Realms"));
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
                extraIconBtns.add(cw);
            }
        }

        // Split Left-Side Tall Plush Cards + Right-Side Open-Scene Player Showcase
        boolean wide = this.width >= 380;
        int mainW = wide ? Math.min(180, Math.max(152, this.width / 3)) : Math.min(196, this.width - 32);
        int gap = 6;
        int halfW = (mainW - gap) / 2;
        int leftX = wide ? Math.max(22, this.width / 16) : ((this.width - mainW) / 2);
        int btnH = this.height >= 260 ? 24 : 21;
        int rowStep = btnH + 5;

        int rows = 2 + ((realmsBtn != null || modsBtn != null) ? 1 : 0) + 1 + 1; // Single, Multi, Realms|Mods, JoinSMP, Options|Quit
        int stackH = rows * rowStep;
        int baseY = Math.max(58, (this.height - stackH) / 2 + 8);
        this.minevex$brandX = leftX;
        this.minevex$brandY = Math.max(24, baseY - 26);

        int curY = baseY;
        if (singleBtn != null) {
            singleBtn.setPosition(leftX, curY);
            singleBtn.setWidth(mainW);
            singleBtn.setHeight(btnH);
            curY += rowStep;
        }
        if (multiBtn != null) {
            multiBtn.setPosition(leftX, curY);
            multiBtn.setWidth(mainW);
            multiBtn.setHeight(btnH);
            curY += rowStep;
        }
        if (realmsBtn != null && modsBtn != null) {
            realmsBtn.setPosition(leftX, curY);
            realmsBtn.setWidth(halfW);
            realmsBtn.setHeight(btnH);
            modsBtn.setPosition(leftX + halfW + gap, curY);
            modsBtn.setWidth(mainW - halfW - gap);
            modsBtn.setHeight(btnH);
            curY += rowStep;
        } else if (realmsBtn != null) {
            realmsBtn.setPosition(leftX, curY);
            realmsBtn.setWidth(mainW);
            realmsBtn.setHeight(btnH);
            curY += rowStep;
        } else if (modsBtn != null) {
            modsBtn.setPosition(leftX, curY);
            modsBtn.setWidth(mainW);
            modsBtn.setHeight(btnH);
            curY += rowStep;
        }
        if (this.minevex$joinBtn != null) {
            this.minevex$joinBtn.setPosition(leftX, curY);
            this.minevex$joinBtn.setWidth(mainW);
            this.minevex$joinBtn.setHeight(btnH);
            curY += rowStep + 3;
        }
        if (optionsBtn != null && quitBtn != null) {
            optionsBtn.setPosition(leftX, curY);
            optionsBtn.setWidth(halfW);
            optionsBtn.setHeight(btnH - 2);
            quitBtn.setPosition(leftX + halfW + gap, curY);
            quitBtn.setWidth(mainW - halfW - gap);
            quitBtn.setHeight(btnH - 2);
        } else if (optionsBtn != null) {
            optionsBtn.setPosition(leftX, curY);
            optionsBtn.setWidth(mainW);
            optionsBtn.setHeight(btnH - 2);
        } else if (quitBtn != null) {
            quitBtn.setPosition(leftX, curY);
            quitBtn.setWidth(mainW);
            quitBtn.setHeight(btnH - 2);
        }

        // Right-side open-scene player showcase geometry (no enclosing card box!)
        if (wide) {
            int rightStart = leftX + mainW + 24;
            this.minevex$showcaseCx = rightStart + (this.width - rightStart - 18) / 2;
            this.minevex$showcaseScale = this.height >= 310 ? 3 : 2;
            int charH = 32 * this.minevex$showcaseScale;
            this.minevex$showcaseFeetY = Math.min(this.height - 62, (this.height + charH) / 2 - 4);
            if (this.minevex$customizeBtn != null) {
                int cw = 114;
                this.minevex$customizeBtn.visible = true;
                this.minevex$customizeBtn.active = true;
                this.minevex$customizeBtn.setPosition(this.minevex$showcaseCx - cw / 2, this.minevex$showcaseFeetY + 12);
                this.minevex$customizeBtn.setWidth(cw);
                this.minevex$customizeBtn.setHeight(21);
            }
        } else if (this.minevex$customizeBtn != null) {
            this.minevex$customizeBtn.visible = false;
            this.minevex$customizeBtn.active = false;
        }

        // Language & Accessibility tucked cleanly in top-right beside utility icons
        if (langBtn != null) {
            langBtn.setPosition(rightEdge - 116, 8);
            langBtn.setWidth(20);
            langBtn.setHeight(20);
        }
        if (accessBtn != null) {
            accessBtn.setPosition(rightEdge - 140, 8);
            accessBtn.setWidth(20);
            accessBtn.setHeight(20);
        }

        int cornerY = this.height - 34;
        for (int i = 0; i < extraIconBtns.size(); i++) {
            PressableWidget eb = extraIconBtns.get(i);
            eb.setPosition(10 + i * 24, cornerY);
        }
    }

    @Inject(method = "renderBackground", at = @At("TAIL"))
    private void minevex$renderCustomBackdrop(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        this.minevex$alignButtonsOnce();

        if (MinevexClientMod.CONFIG.minevexBackground) {
            MinevexUiDraw.drawAnimatedPanoramaBackground(ctx, this.width, this.height, 0x4E09090B, 0xA809090B);
        }

        if (MinevexClientMod.CONFIG.customTitleScreen && MinevexClientMod.CONFIG.minevexGuiTheme) {
            // Left column brand mark (MinevexClient.ttf)
            ctx.drawTexture(
                    RenderPipelines.GUI_TEXTURED,
                    MinevexUiDraw.TOPBAR_BRAND,
                    this.minevex$brandX, this.minevex$brandY,
                    0.0f, 0.0f,
                    152, 19,
                    512, 64,
                    512, 64
            );

            // Right side open-scene live Skin + real HD Cape + real animated Aura (works offline, NO card box!)
            if (this.width >= 380 && this.minevex$showcaseCx > 0) {
                String playerName = (this.client != null && this.client.getSession() != null)
                        ? this.client.getSession().getUsername() : "Player";
                String tag = MinevexClientMod.CONFIG.equippedTag;
                String display = playerName;
                if (tag != null && !tag.isEmpty() && !"none".equals(tag)) {
                    String badge = switch (tag) {
                        case "tag_pvp" -> "§a[PvP] §f";
                        case "tag_og" -> "§6[OG] §f";
                        default -> "§d[Minevex] §f";
                    };
                    display = badge + playerName;
                }
                int charH = 32 * this.minevex$showcaseScale;
                int nameY = this.minevex$showcaseFeetY - charH - 16;
                if (this.textRenderer != null) {
                    ctx.drawCenteredTextWithShadow(this.textRenderer, display, this.minevex$showcaseCx, nameY, 0xFFFAFAFA);
                }

                long nowNs = System.nanoTime();
                float dt = this.minevex$lastFrameNs == 0L ? 0.016f : Math.min(0.05f, (nowNs - this.minevex$lastFrameNs) / 1_000_000_000.0f);
                this.minevex$lastFrameNs = nowNs;
                if (this.minevex$draggingSkin) {
                    long win = GLFW.glfwGetCurrentContext();
                    boolean held = win != 0L && GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
                    if (!held) {
                        this.minevex$draggingSkin = false;
                    } else {
                        this.minevex$skinYaw += (float) ((mouseX - this.minevex$lastDragX) * 1.85);
                        this.minevex$lastDragX = mouseX;
                    }
                } else if (Math.abs(this.minevex$skinYaw) > 0.25f) {
                    this.minevex$skinYaw += (0.0f - this.minevex$skinYaw) * Math.min(1.0f, dt * 8.5f);
                } else {
                    this.minevex$skinYaw = 0.0f;
                }

                Identifier skinTex = MinevexSkinAndCosmetics.getShowcaseSkinTextureId(playerName);
                Identifier capeTex = MinevexSkinAndCosmetics.getEquippedCapeTextureId();
                MinevexUiDraw.drawPlayerShowcase(
                        ctx,
                        this.minevex$showcaseCx,
                        this.minevex$showcaseFeetY,
                        this.minevex$showcaseScale,
                        skinTex,
                        capeTex,
                        MinevexClientMod.CONFIG.equippedAura,
                        this.minevex$skinYaw
                );
            }
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void minevex$onSkinDragStart(Click click, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
        if (click != null && click.button() == 0
                && MinevexClientMod.CONFIG.customTitleScreen
                && MinevexClientMod.CONFIG.minevexGuiTheme
                && this.width >= 380 && this.minevex$showcaseCx > 0) {
            int charH = 32 * this.minevex$showcaseScale;
            int halfHitW = Math.max(36, 12 * this.minevex$showcaseScale);
            double mx = click.x();
            double my = click.y();
            if (mx >= this.minevex$showcaseCx - halfHitW && mx <= this.minevex$showcaseCx + halfHitW
                    && my >= this.minevex$showcaseFeetY - charH - 10 && my <= this.minevex$showcaseFeetY + 6) {
                this.minevex$draggingSkin = true;
                this.minevex$lastDragX = mx;
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void minevex$renderTopIconTooltips(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        MinevexTopIconButton.renderAllTooltips(this, ctx, this.textRenderer, this.width);
    }
}
