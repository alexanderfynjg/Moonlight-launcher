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
                MinevexTopIconButton.IconKind.COSMETICS, "Cosmetics Store (Coming Soon)",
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

        // Right-aligned matte-obsidian pause panel (keeps blurred gameplay visible on the left!)
        int btnW = Math.min(182, Math.max(150, this.width / 3));
        int padX = 14;
        int panelW = btnW + padX * 2;
        int panelX = this.width >= 380 ? (this.width - panelW - 18) : ((this.width - panelW) / 2);

        // Pair secondary buttons 2-per-row when needed so all buttons fit cleanly on compact/mobile heights
        int headerH = 42;
        int rowStep = 23;
        boolean pairMiddle = middleBtns.size() > 4 || (this.height < 290 && middleBtns.size() > 2);
        int middleRows = pairMiddle ? ((middleBtns.size() + 1) / 2) : middleBtns.size();
        int totalRows = (backBtn != null ? 1 : 0) + middleRows + (disconnectBtn != null ? 1 : 0);
        int panelH = headerH + totalRows * rowStep + (disconnectBtn != null ? 8 : 0) + 12;
        int panelY = Math.max(40, (this.height - panelH) / 2 + 12);

        int bx = panelX + padX;
        int curY = panelY + headerH;

        if (backBtn != null) {
            backBtn.setPosition(bx, curY);
            backBtn.setWidth(btnW);
            curY += rowStep + 2;
        }

        if (pairMiddle) {
            int halfW = (btnW - 4) / 2;
            for (int i = 0; i < middleBtns.size(); i++) {
                PressableWidget mw = middleBtns.get(i);
                boolean isLastOdd = (i == middleBtns.size() - 1) && (middleBtns.size() % 2 == 1);
                if (isLastOdd) {
                    mw.setPosition(bx, curY);
                    mw.setWidth(btnW);
                    curY += rowStep;
                } else if (i % 2 == 0) {
                    mw.setPosition(bx, curY);
                    mw.setWidth(halfW);
                } else {
                    mw.setPosition(bx + halfW + 4, curY);
                    mw.setWidth(btnW - halfW - 4);
                    curY += rowStep;
                }
            }
        } else {
            for (PressableWidget mw : middleBtns) {
                mw.setPosition(bx, curY);
                mw.setWidth(btnW);
                curY += rowStep;
            }
        }

        if (disconnectBtn != null) {
            curY += 6;
            disconnectBtn.setPosition(bx, curY);
            disconnectBtn.setWidth(btnW);
            curY += rowStep;
        }

        this.minevex$panelX = panelX;
        this.minevex$panelY = panelY;
        this.minevex$panelW = panelW;
        this.minevex$panelH = Math.max(panelH, (curY - panelY) + 10);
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

        // Subtle atmospheric veil so live blurred world stays cleanly visible on the left
        ctx.fillGradient(0, 0, this.width, this.height, 0x4409090B, 0x8C09090B);

        String playerName = (this.client != null && this.client.getSession() != null)
                ? this.client.getSession().getUsername() : "Player";
        MinevexUiDraw.drawTopBar(ctx, this.textRenderer, this.width, playerName, 112);

        // Right-aligned Matte-Obsidian Pause Panel
        if (this.minevex$panelW > 0 && this.minevex$panelH > 0) {
            MinevexUiDraw.drawGlassCard(ctx, this.minevex$panelX, this.minevex$panelY, this.minevex$panelW, this.minevex$panelH);

            if (this.textRenderer != null) {
                int hx = this.minevex$panelX + 14;
                int hy = this.minevex$panelY + 10;
                String sessionTitle = "Singleplayer World";
                String sessionSub = "Local Session";
                if (this.client != null && !this.client.isInSingleplayer()) {
                    ServerInfo info = this.client.getCurrentServerEntry();
                    if (info != null) {
                        sessionTitle = (info.name != null && !info.name.isEmpty()) ? info.name : "Multiplayer Server";
                        sessionSub = (info.address != null && !info.address.isEmpty()) ? info.address : "Connected";
                    } else {
                        sessionTitle = "Multiplayer Server";
                        sessionSub = "Connected";
                    }
                }
                int maxTitleW = this.minevex$panelW - 28;
                if (this.textRenderer.getWidth(sessionTitle) > maxTitleW) {
                    while (sessionTitle.length() > 2 && this.textRenderer.getWidth(sessionTitle + "..") > maxTitleW) {
                        sessionTitle = sessionTitle.substring(0, sessionTitle.length() - 1);
                    }
                    sessionTitle = sessionTitle + "..";
                }
                if (this.textRenderer.getWidth(sessionSub) > maxTitleW - 10) {
                    while (sessionSub.length() > 2 && this.textRenderer.getWidth(sessionSub + "..") > maxTitleW - 10) {
                        sessionSub = sessionSub.substring(0, sessionSub.length() - 1);
                    }
                    sessionSub = sessionSub + "..";
                }
                ctx.drawTextWithShadow(this.textRenderer, sessionTitle, hx, hy, 0xFFFAFAFA);
                ctx.fill(hx, hy + 14, hx + 4, hy + 18, 0xFF22C55E);
                ctx.drawTextWithShadow(this.textRenderer, sessionSub, hx + 8, hy + 12, 0xFFA1A1AA);
            }
        }

        // Bottom-left Live Status Mini-Cards (FPS/RAM + Active Player Profile) when space allows
        if (this.width >= 400 && this.textRenderer != null) {
            int cardW = 156;
            int cardX = 14;

            // Card 1: Performance Telemetry (FPS + JVM RAM)
            int perfY = this.height - 76;
            MinevexUiDraw.drawRoundedRect(ctx, cardX, perfY, cardW, 30, 0xDD111115);
            MinevexUiDraw.drawRoundedOutline(ctx, cardX, perfY, cardW, 30, 0xFF27272A);
            int fps = this.client != null ? this.client.getCurrentFps() : 0;
            Runtime rt = Runtime.getRuntime();
            long usedMb = Math.max(0L, (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L));
            long maxMb = Math.max(1L, rt.maxMemory() / (1024L * 1024L));
            int ramPct = (int) Math.min(100L, (usedMb * 100L) / maxMb);
            MinevexUiDraw.drawSmoothAtlasIcon(ctx, 1, cardX + 7, perfY + 7, 16);
            ctx.drawTextWithShadow(this.textRenderer, fps + " FPS", cardX + 28, perfY + 6, 0xFFFAFAFA);
            ctx.drawTextWithShadow(this.textRenderer, "RAM " + ramPct + "% · " + usedMb + "MB", cardX + 28, perfY + 17, 0xFFA1A1AA);

            // Card 2: Active Player Profile Card
            int profY = this.height - 42;
            MinevexUiDraw.drawRoundedRect(ctx, cardX, profY, cardW, 30, 0xDD111115);
            MinevexUiDraw.drawRoundedOutline(ctx, cardX, profY, cardW, 30, 0xFF27272A);
            MinevexUiDraw.drawSmoothAtlasIcon(ctx, MinevexUiDraw.ICON_MINEVEX_V, cardX + 7, profY + 7, 16);
            ctx.drawTextWithShadow(this.textRenderer, playerName, cardX + 28, profY + 6, 0xFFFAFAFA);
            ctx.drawTextWithShadow(this.textRenderer, "Minevex Client", cardX + 28, profY + 17, 0xFFA78BFA);
        }
    }
}
