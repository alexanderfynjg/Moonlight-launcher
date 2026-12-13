package site.minevex.client.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.gui.widget.TextWidget;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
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

import java.util.ArrayList;
import java.util.List;

@Mixin(GameMenuScreen.class)
public abstract class GameMenuScreenMixin extends Screen {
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
    private int minevex$panelX = 0;
    @Unique
    private int minevex$panelY = 0;
    @Unique
    private int minevex$panelW = 0;
    @Unique
    private int minevex$panelH = 0;

    protected GameMenuScreenMixin(Text title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void minevex$addHudButton(CallbackInfo ci) {
        this.minevex$aligned = false;
        if (MinevexClientMod.CONFIG.minevexGuiTheme) {
            for (Element el : this.children()) {
                if (el instanceof TextWidget tw) {
                    tw.visible = false;
                }
            }
        }
        int rightEdge = this.width - 10;
        this.minevex$folderBtn = new MinevexTopIconButton(
                rightEdge - 92, 7,
                MinevexTopIconButton.IconKind.FOLDER, "Open Profile Folder",
                btn -> MinevexTopIconButton.openProfileDirectory(this.client)
        );
        this.minevex$cosmeticsBtn = new MinevexTopIconButton(
                rightEdge - 68, 7,
                MinevexTopIconButton.IconKind.COSMETICS, "Minevex Cosmetics",
                btn -> {
                    if (this.client != null) {
                        this.client.setScreen(new MinevexCosmeticsScreen(MinevexClientMod.CONFIG, this));
                    }
                }
        );
        this.minevex$settingsBtn = new MinevexTopIconButton(
                rightEdge - 44, 7,
                MinevexTopIconButton.IconKind.SETTINGS, "Minevex Mod Menu",
                btn -> {
                    if (this.client != null) {
                        this.client.setScreen(new MinevexToolsScreen(MinevexClientMod.CONFIG, this));
                    }
                }
        );
        this.minevex$hudBtn = new MinevexTopIconButton(
                rightEdge - 20, 7,
                MinevexTopIconButton.IconKind.HUD, "Open HUD Editor",
                btn -> {
                    if (this.client != null) {
                        this.client.setScreen(new MinevexHudScreen(MinevexClientMod.CONFIG, this));
                    }
                }
        );
        this.addDrawableChild(this.minevex$folderBtn);
        this.addDrawableChild(this.minevex$cosmeticsBtn);
        this.addDrawableChild(this.minevex$settingsBtn);
        this.addDrawableChild(this.minevex$hudBtn);
    }

    @Unique
    private void minevex$alignPauseButtonsOnce() {
        if (this.minevex$aligned || !MinevexClientMod.CONFIG.minevexGuiTheme) return;
        this.minevex$aligned = true;

        int rightEdge = this.width - 10;
        if (this.minevex$folderBtn != null) this.minevex$folderBtn.setPosition(rightEdge - 92, 7);
        if (this.minevex$cosmeticsBtn != null) this.minevex$cosmeticsBtn.setPosition(rightEdge - 68, 7);
        if (this.minevex$settingsBtn != null) this.minevex$settingsBtn.setPosition(rightEdge - 44, 7);
        if (this.minevex$hudBtn != null) this.minevex$hudBtn.setPosition(rightEdge - 20, 7);

        PressableWidget backBtn = null;
        PressableWidget disconnectBtn = null;
        List<PressableWidget> middleBtns = new ArrayList<>();

        for (Element el : this.children()) {
            if (!(el instanceof PressableWidget cw) || !cw.visible) continue;
            if (cw == this.minevex$folderBtn || cw == this.minevex$cosmeticsBtn || cw == this.minevex$settingsBtn || cw == this.minevex$hudBtn) continue;
            String msg = cw.getMessage() != null ? cw.getMessage().getString().toLowerCase() : "";
            if (msg.contains("back to game")) {
                backBtn = cw;
            } else if (msg.contains("disconnect") || msg.contains("save and quit")) {
                disconnectBtn = cw;
            } else {
                middleBtns.add(cw);
            }
        }

        // 100% Original Minevex Centered Solid Matte Pause Hub + External FPS/RAM Side Card
        int btnW = Math.min(204, Math.max(172, this.width - 56));
        int padX = 14;
        int panelW = btnW + padX * 2;
        int panelX = (this.width - panelW) / 2;

        int headerH = 30;
        int btnH = this.height >= 260 ? 22 : 20;
        int rowStep = btnH + 4;
        boolean pairMiddle = middleBtns.size() >= 2;
        int middleRows = pairMiddle ? ((middleBtns.size() + 1) / 2) : middleBtns.size();
        int totalRows = (backBtn != null ? 1 : 0) + middleRows + (disconnectBtn != null ? 1 : 0);
        int panelH = headerH + totalRows * rowStep + (disconnectBtn != null ? 8 : 0) + 12;
        int panelY = Math.max(36, (this.height - panelH) / 2 + 4);

        int bx = panelX + padX;
        int curY = panelY + headerH;

        if (backBtn != null) {
            backBtn.setPosition(bx, curY);
            backBtn.setWidth(btnW);
            backBtn.setHeight(btnH + 1);
            curY += rowStep + 2;
        }

        if (pairMiddle) {
            int halfW = (btnW - 6) / 2;
            for (int i = 0; i < middleBtns.size(); i++) {
                PressableWidget mw = middleBtns.get(i);
                boolean isLastOdd = (i == middleBtns.size() - 1) && (middleBtns.size() % 2 == 1);
                if (isLastOdd) {
                    mw.setPosition(bx, curY);
                    mw.setWidth(btnW);
                    mw.setHeight(btnH);
                    curY += rowStep;
                } else if (i % 2 == 0) {
                    mw.setPosition(bx, curY);
                    mw.setWidth(halfW);
                    mw.setHeight(btnH);
                } else {
                    mw.setPosition(bx + halfW + 6, curY);
                    mw.setWidth(btnW - halfW - 6);
                    mw.setHeight(btnH);
                    curY += rowStep;
                }
            }
        } else {
            for (PressableWidget mw : middleBtns) {
                mw.setPosition(bx, curY);
                mw.setWidth(btnW);
                mw.setHeight(btnH);
                curY += rowStep;
            }
        }

        if (disconnectBtn != null) {
            curY += 6;
            disconnectBtn.setPosition(bx, curY);
            disconnectBtn.setWidth(btnW);
            disconnectBtn.setHeight(btnH + 1);
            curY += rowStep;
        }

        this.minevex$panelX = panelX;
        this.minevex$panelY = panelY;
        this.minevex$panelW = panelW;
        this.minevex$panelH = Math.max(panelH, (curY - panelY) + 12);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void minevex$renderTopIconTooltips(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        MinevexTopIconButton.renderAllTooltips(this, ctx, this.textRenderer, this.width);
    }

    @Inject(method = "renderBackground", at = @At("TAIL"))
    private void minevex$renderPauseCard(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!MinevexClientMod.CONFIG.minevexGuiTheme) {
            return;
        }
        this.minevex$alignPauseButtonsOnce();

        // Transparent subtle midnight-blue wash over live in-game world (keeps world clearly visible!)
        ctx.fillGradient(0, 0, this.width, this.height, 0x3E0B1D40, 0x62081532);

        // SOLID matte obsidian Pause Card (NOT transparent!)
        if (this.minevex$panelW > 0 && this.minevex$panelH > 0) {
            MinevexUiDraw.drawGlassCard(ctx, this.minevex$panelX, this.minevex$panelY, this.minevex$panelW, this.minevex$panelH);

            if (this.textRenderer != null) {
                ctx.drawCenteredTextWithShadow(this.textRenderer, "Game Paused",
                        this.minevex$panelX + this.minevex$panelW / 2, this.minevex$panelY + 11, 0xFFFAFAFA);

                // Outside right side of card: solid dark telemetry card with FPS icon & RAM icon!
                int sideW = 84;
                int sideX = this.minevex$panelX + this.minevex$panelW + 8;
                int sideY = this.minevex$panelY + 6;
                if (sideX + sideW <= this.width - 8) {
                    MinevexUiDraw.drawNineSlice(ctx, MinevexUiDraw.CHROME_CARD, sideX, sideY, sideW, 38);
                    int fps = this.client != null ? this.client.getCurrentFps() : 0;
                    Runtime rt = Runtime.getRuntime();
                    long usedMb = Math.max(0L, (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L));
                    long maxMb = Math.max(1L, rt.maxMemory() / (1024L * 1024L));
                    int ramPct = (int) Math.min(100L, (usedMb * 100L) / maxMb);
                    MinevexUiDraw.drawBtnIcon(ctx, MinevexUiDraw.BTN_ICON_FPS, sideX + 7, sideY + 6, 10);
                    ctx.drawTextWithShadow(this.textRenderer, fps + " FPS", sideX + 21, sideY + 7, 0xFFFAFAFA);
                    MinevexUiDraw.drawBtnIcon(ctx, MinevexUiDraw.BTN_ICON_RAM, sideX + 7, sideY + 21, 10);
                    ctx.drawTextWithShadow(this.textRenderer, "RAM " + ramPct + "%", sideX + 21, sideY + 22, 0xFFA1A1AA);
                }
            }
        }
    }
}
