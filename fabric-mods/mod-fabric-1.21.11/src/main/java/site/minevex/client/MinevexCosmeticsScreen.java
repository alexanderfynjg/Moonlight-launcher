package site.minevex.client;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * Minevex Client Cosmetics Wardrobe (matte obsidian & purple box-card design).
 * Displays Cosmetics Store preview cards (Coming Soon) and manages visibility settings.
 */
public class MinevexCosmeticsScreen extends Screen {
    private static final String[] CATEGORIES = new String[]{"Capes", "Auras", "Tags"};

    private static final String[][][] ITEMS = new String[][][]{
            // Capes
            {
                    {"obsidian_cape", "Obsidian Cape", "Deep dark gradient with violet trim", "0xFF8B5CF6"},
                    {"nebula_cape", "Nebula Cape", "Cosmic violet & cyan starlight weave", "0xFFA78BFA"},
                    {"cyber_cape", "Cyber Cyan Cape", "High-contrast neon cyan PvP cape", "0xFF38BDF8"},
                    {"emerald_cape", "MinevexSMP Cape", "Signature MinevexSMP emerald crest", "0xFF34D399"},
            },
            // Auras (emissive glowing ribbons, halos & side particles)
            {
                    {"amethyst_halo", "Amethyst Cosmic", "Glowing violet-cyan ribbons & halo", "0xFFC084FC"},
                    {"dragon_void", "Void Dragon", "Swirling purple-magenta dragon helix", "0xFFA855F7"},
                    {"frost_ring", "Frost Wind", "Sweeping ice-cyan wind ribbons", "0xFF38BDF8"},
                    {"solar_spark", "Solar Flame", "Radiant golden flame spirals", "0xFFFBBF24"},
                    {"thunder_pulse", "Electric Storm", "Crackling neon lightning arcs", "0xFF0EA5E9"},
                    {"sakura_bloom", "Sakura Starlight", "Ethereal pink blossom halo", "0xFFF472B6"},
            },
            // Tags
            {
                    {"tag_mvx", "[MINEVEX]", "Classic violet client badge", "0xFFA78BFA"},
                    {"tag_pvp", "[PVP]", "Competitive emerald PvP badge", "0xFF34D399"},
                    {"tag_og", "[OG]", "Founder gold badge", "0xFFFBBF24"},
            }
    };

    private final MinevexHudConfig config;
    private final Screen parent;
    private int activeCat = 0;
    private double scrollOffset = 0.0;
    private boolean draggingList = false;
    private double dragStartY = 0.0;
    private double dragStartScroll = 0.0;

    private static final int CARD_H = 74;
    private static final int CARD_GAP = 6;

    public MinevexCosmeticsScreen(MinevexHudConfig config, Screen parent) {
        super(Text.literal("Minevex Cosmetics"));
        this.config = config;
        this.parent = parent;
    }

    private String getEquipped(int cat) {
        if (cat == 0) return config.equippedCape;
        if (cat == 1) return config.equippedAura;
        return config.equippedTag;
    }

    private void setEquipped(int cat, String id) {
        String cur = getEquipped(cat);
        String next = id.equals(cur) ? "none" : id;
        if (cat == 0) config.equippedCape = next;
        else if (cat == 1) config.equippedAura = next;
        else config.equippedTag = next;
        config.save();
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        MinevexUiDraw.drawMenuBackground(ctx, this.width, this.height, config.minevexBackground);
        MinevexUiDraw.drawTopBar(ctx, this.textRenderer, this.width, "Minevex Wardrobe", 160);

        int panelW = Math.min(540, this.width - 28);
        int panelH = Math.min(340, this.height - 70);
        int panelX = (this.width - panelW) / 2;
        int panelY = Math.max(44, (this.height - panelH) / 2 + 8);

        MinevexUiDraw.drawGlassCard(ctx, panelX, panelY, panelW, panelH);

        // Header + Coming Soon badge + category tabs
        ctx.drawTextWithShadow(this.textRenderer, "§fMinevex Cosmetics", panelX + 14, panelY + 11, 0xFFFAFAFA);
        ctx.drawTextWithShadow(this.textRenderer, "§7Store cosmetics are coming soon", panelX + 14, panelY + 23, 0xFFA1A1AA);

        int badgeW = 114;
        int badgeX = panelX + panelW - badgeW - 14;
        int badgeY = panelY + 12;
        MinevexUiDraw.drawRoundedRect(ctx, badgeX, badgeY, badgeW, 18, 0xFF1F1216);
        MinevexUiDraw.drawRoundedOutline(ctx, badgeX, badgeY, badgeW, 18, 0xFFF43F5E);
        MinevexUiDraw.drawSmoothAtlasIcon(ctx, MinevexUiDraw.ICON_BLOCK_BADGE, badgeX + 5, badgeY + 3, 12);
        ctx.drawTextWithShadow(this.textRenderer, "COMING SOON", badgeX + 21, badgeY + 5, 0xFFFDA4AF);

        int tabY = panelY + 42;
        int tabX = panelX + 14;
        for (int i = 0; i < CATEGORIES.length; i++) {
            int tw = 70;
            boolean sel = i == activeCat;
            boolean hov = mouseX >= tabX && mouseX <= tabX + tw && mouseY >= tabY && mouseY <= tabY + 18;
            MinevexUiDraw.drawRoundedRect(ctx, tabX, tabY, tw, 18, sel ? 0xFF8B5CF6 : (hov ? 0xFF222228 : 0xFF141418));
            MinevexUiDraw.drawRoundedOutline(ctx, tabX, tabY, tw, 18, sel ? 0xFFC4B5FD : 0xFF27272A);
            ctx.drawCenteredTextWithShadow(this.textRenderer, CATEGORIES[i], tabX + tw / 2, tabY + 5, sel ? 0xFFFFFFFF : 0xFFA1A1AA);
            tabX += tw + 6;
        }

        // Left: 3-Column Square Box-Card Grid | Right: Store Coming Soon & Visibility Settings
        int contentY = tabY + 26;
        int contentH = panelH - 104;
        int rightW = 160;
        int listX = panelX + 14;
        int leftW = panelW - rightW - 36;

        String[][] list = ITEMS[activeCat];
        int cols = leftW >= 290 ? 3 : 2;
        int rows = (list.length + cols - 1) / cols;
        int totalH = rows * CARD_H + Math.max(0, rows - 1) * CARD_GAP;
        int maxScroll = Math.max(0, totalH - contentH);
        scrollOffset = Math.max(0.0, Math.min(maxScroll, scrollOffset));
        int scrollBarW = maxScroll > 0 ? 5 : 0;
        int usableW = leftW - (maxScroll > 0 ? 9 : 0);
        int cardW = (usableW - CARD_GAP * (cols - 1)) / cols;
        int catIcon = activeCat == 0 ? MinevexUiDraw.ICON_CAPE : (activeCat == 1 ? MinevexUiDraw.ICON_AURA : MinevexUiDraw.ICON_TAG);

        ctx.enableScissor(listX, contentY, listX + leftW, contentY + contentH);
        for (int i = 0; i < list.length; i++) {
            int col = i % cols;
            int row = i / cols;
            int cx = listX + col * (cardW + CARD_GAP);
            int cy = contentY - (int) Math.round(scrollOffset) + row * (CARD_H + CARD_GAP);
            if (cy + CARD_H < contentY || cy > contentY + contentH) continue;

            String name = list[i][1];
            int accent = (int) Long.parseLong(list[i][3].substring(2), 16);
            boolean hov = mouseX >= cx && mouseX <= cx + cardW
                    && mouseY >= Math.max(contentY, cy) && mouseY <= Math.min(contentY + contentH, cy + CARD_H);

            MinevexUiDraw.drawRoundedRect(ctx, cx, cy, cardW, CARD_H, hov ? 0xFF1A1A20 : 0xFF121216);
            MinevexUiDraw.drawRoundedOutline(ctx, cx, cy, cardW, CARD_H, hov ? 0xFF3F3F46 : 0xFF27272A);
            ctx.fill(cx + 2, cy, cx + cardW - 2, cy + 2, accent);

            // Top-center smooth cosmetic icon + top-right circle-block badge
            int icSize = 22;
            MinevexUiDraw.drawSmoothAtlasIcon(ctx, catIcon, cx + (cardW - icSize) / 2, cy + 8, icSize);
            MinevexUiDraw.drawSmoothAtlasIcon(ctx, MinevexUiDraw.ICON_BLOCK_BADGE, cx + cardW - 15, cy + 5, 11);

            // Centered item name
            String lbl = name;
            int maxW = cardW - 10;
            if (this.textRenderer.getWidth(lbl) > maxW) {
                while (lbl.length() > 2 && this.textRenderer.getWidth(lbl + "..") > maxW) {
                    lbl = lbl.substring(0, lbl.length() - 1);
                }
                lbl = lbl + "..";
            }
            ctx.drawCenteredTextWithShadow(this.textRenderer, lbl, cx + cardW / 2, cy + 35, 0xFFE4E4E7);

            // Bottom locked Coming Soon pill
            int bx = cx + 6;
            int bw = cardW - 12;
            int by = cy + CARD_H - 21;
            MinevexUiDraw.drawRoundedRect(ctx, bx, by, bw, 15, 0xFF18181D);
            MinevexUiDraw.drawRoundedOutline(ctx, bx, by, bw, 15, 0xFF2E2E36);
            ctx.drawCenteredTextWithShadow(this.textRenderer, "LOCKED", bx + bw / 2, by + 4, 0xFF71717A);
        }
        ctx.disableScissor();

        // Sleek scrollbar track + thumb when grid overflows viewport
        if (maxScroll > 0) {
            int trackX = listX + leftW - scrollBarW;
            MinevexUiDraw.drawRoundedRect(ctx, trackX, contentY, scrollBarW, contentH, 0xFF18181D);
            int thumbH = Math.max(24, (int) Math.round((double) contentH * contentH / Math.max(1, totalH)));
            int thumbY = contentY + (int) Math.round((scrollOffset / maxScroll) * (contentH - thumbH));
            MinevexUiDraw.drawRoundedRect(ctx, trackX, thumbY, scrollBarW, thumbH, 0xFF8B5CF6);
        }

        // Right Store Info & Visibility Settings Card
        int rx = panelX + 14 + leftW + 10;
        MinevexUiDraw.drawRoundedRect(ctx, rx, contentY, rightW, contentH, 0xFF0E0E12);
        MinevexUiDraw.drawRoundedOutline(ctx, rx, contentY, rightW, contentH, 0xFF27272A);
        MinevexUiDraw.drawSmoothAtlasIcon(ctx, MinevexUiDraw.ICON_COSMETICS_BLOCKED, rx + (rightW - 26) / 2, contentY + 12, 26);
        ctx.drawCenteredTextWithShadow(this.textRenderer, "Cosmetics Store", rx + rightW / 2, contentY + 44, 0xFFFAFAFA);
        ctx.drawCenteredTextWithShadow(this.textRenderer, "Coming Soon", rx + rightW / 2, contentY + 57, 0xFFF43F5E);
        ctx.drawCenteredTextWithShadow(this.textRenderer, "minevex.site/store", rx + rightW / 2, contentY + 74, 0xFF71717A);

        String playerName = (this.client != null && this.client.getSession() != null)
                ? this.client.getSession().getUsername() : "Player";
        ctx.drawCenteredTextWithShadow(this.textRenderer, playerName, rx + rightW / 2, contentY + 94, 0xFFA78BFA);

        // Show Other Players' Cosmetics toggle button inside right card
        int ux = rx + 10;
        int uw = rightW - 20;
        int ty = contentY + contentH - 54;
        boolean tOn = config.showOtherPlayersCosmetics;
        boolean tHov = mouseX >= ux && mouseX <= ux + uw && mouseY >= ty && mouseY <= ty + 20;
        MinevexUiDraw.drawRoundedRect(ctx, ux, ty, uw, 20, tOn ? (tHov ? 0xFF9F7AEA : 0xFF8B5CF6) : (tHov ? 0xFF222228 : 0xFF18181D));
        MinevexUiDraw.drawRoundedOutline(ctx, ux, ty, uw, 20, tOn ? 0xFFC4B5FD : 0xFF3F3F46);
        ctx.drawCenteredTextWithShadow(this.textRenderer, tOn ? "Others' Cosmetics: ON" : "Others' Cosmetics: OFF", ux + uw / 2, ty + 6, tOn ? 0xFFFFFFFF : 0xFFA1A1AA);

        // Clear Cosmetics button inside right card
        int uy = contentY + contentH - 28;
        boolean uHov = mouseX >= ux && mouseX <= ux + uw && mouseY >= uy && mouseY <= uy + 20;
        MinevexUiDraw.drawRoundedRect(ctx, ux, uy, uw, 20, uHov ? 0xFF2A141A : 0xFF16161B);
        MinevexUiDraw.drawRoundedOutline(ctx, ux, uy, uw, 20, uHov ? 0xFFF43F5E : 0xFF2E2E36);
        ctx.drawCenteredTextWithShadow(this.textRenderer, "Unequip All", ux + uw / 2, uy + 6, 0xFFA1A1AA);

        // Bottom Done button
        int backW = 110;
        int backX = panelX + panelW - backW - 14;
        int backY = panelY + panelH - 28;
        boolean bHov = mouseX >= backX && mouseX <= backX + backW && mouseY >= backY && mouseY <= backY + 20;
        MinevexUiDraw.drawRoundedRect(ctx, backX, backY, backW, 20, bHov ? 0xFF9F7AEA : 0xFF8B5CF6);
        MinevexUiDraw.drawRoundedOutline(ctx, backX, backY, backW, 20, 0xFFC4B5FD);
        ctx.drawCenteredTextWithShadow(this.textRenderer, "Done", backX + backW / 2, backY + 6, 0xFFFFFFFF);
    }

    private static String formatId(String id) {
        if (id == null || id.isEmpty() || "none".equals(id)) return "None";
        return id.replace('_', ' ');
    }

    private int getMaxScroll() {
        int panelW = Math.min(540, this.width - 28);
        int panelH = Math.min(340, this.height - 70);
        int contentH = panelH - 104;
        int leftW = panelW - 160 - 36;
        int cols = leftW >= 290 ? 3 : 2;
        String[][] list = ITEMS[activeCat];
        int rows = (list.length + cols - 1) / cols;
        int totalH = rows * CARD_H + Math.max(0, rows - 1) * CARD_GAP;
        return Math.max(0, totalH - contentH);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int maxScroll = getMaxScroll();
        if (maxScroll > 0) {
            scrollOffset = Math.max(0.0, Math.min(maxScroll, scrollOffset - verticalAmount * 24.0));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() != 0) return super.mouseClicked(click, doubled);
        double mx = click.x();
        double my = click.y();

        int panelW = Math.min(540, this.width - 28);
        int panelH = Math.min(340, this.height - 70);
        int panelX = (this.width - panelW) / 2;
        int panelY = Math.max(44, (this.height - panelH) / 2 + 8);

        // Category tabs
        int tabY = panelY + 42;
        int tabX = panelX + 14;
        for (int i = 0; i < CATEGORIES.length; i++) {
            int tw = 70;
            if (mx >= tabX && mx <= tabX + tw && my >= tabY && my <= tabY + 18) {
                activeCat = i;
                scrollOffset = 0.0;
                return true;
            }
            tabX += tw + 6;
        }

        int contentY = tabY + 26;
        int contentH = panelH - 104;
        int rightW = 160;
        int listX = panelX + 14;
        int leftW = panelW - rightW - 36;

        // Scrollable grid area (preview only until Cosmetics Store launches)
        if (mx >= listX && mx <= listX + leftW && my >= contentY && my <= contentY + contentH) {
            draggingList = true;
            dragStartY = my;
            dragStartScroll = scrollOffset;
            return true;
        }

        // Show Other Players' Cosmetics toggle
        int rx = panelX + 14 + leftW + 10;
        int ux = rx + 10;
        int uw = rightW - 20;
        int ty = contentY + contentH - 54;
        if (mx >= ux && mx <= ux + uw && my >= ty && my <= ty + 20) {
            config.showOtherPlayersCosmetics = !config.showOtherPlayersCosmetics;
            config.save();
            return true;
        }

        // Unequip All
        int uy = contentY + contentH - 28;
        if (mx >= ux && mx <= ux + uw && my >= uy && my <= uy + 20) {
            config.equippedCape = "none";
            config.equippedAura = "none";
            config.equippedTag = "none";
            config.save();
            return true;
        }

        // Done button
        int backW = 110;
        int backX = panelX + panelW - backW - 14;
        int backY = panelY + panelH - 28;
        if (mx >= backX && mx <= backX + backW && my >= backY && my <= backY + 20) {
            close();
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        if (draggingList && click.button() == 0) {
            int maxScroll = getMaxScroll();
            double dy = click.y() - dragStartY;
            if (maxScroll > 0) {
                scrollOffset = Math.max(0.0, Math.min(maxScroll, dragStartScroll - dy));
            }
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (draggingList && click.button() == 0) {
            draggingList = false;
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public void close() {
        config.save();
        if (this.client != null) {
            this.client.setScreen(parent);
        }
    }
}
