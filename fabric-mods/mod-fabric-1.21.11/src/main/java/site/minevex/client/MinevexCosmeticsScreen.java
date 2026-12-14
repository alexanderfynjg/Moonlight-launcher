package site.minevex.client;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * Minevex Client Cosmetics Wardrobe:
 * - Free Capes, Auras, and Tags are unlocked and equippable with real rendered artwork.
 * - Dedicated Paid Cosmetics Store tab displays upcoming premium items with a Coming Soon badge.
 */
public class MinevexCosmeticsScreen extends Screen {
    private static final String[] CATEGORIES = new String[]{"Capes", "Auras", "Tags", "Store"};

    private static final String[][][] ITEMS = new String[][][]{
            // 0: Capes (FREE)
            {
                    {"obsidian_cape", "Obsidian Cape", "Deep dark gradient with violet trim", "0xFF8B5CF6"},
                    {"nebula_cape", "Nebula Cape", "Cosmic violet & cyan starlight weave", "0xFFA78BFA"},
                    {"cyber_cape", "Cyber Cyan Cape", "High-contrast neon cyan PvP cape", "0xFF38BDF8"},
                    {"emerald_cape", "MinevexSMP Cape", "Signature MinevexSMP emerald crest", "0xFF34D399"},
            },
            // 1: Auras (FREE)
            {
                    {"amethyst_halo", "Amethyst Cosmic", "Glowing violet-cyan ribbons & halo", "0xFFC084FC"},
                    {"dragon_void", "Void Dragon", "Swirling purple-magenta dragon helix", "0xFFA855F7"},
                    {"frost_ring", "Frost Wind", "Sweeping ice-cyan wind ribbons", "0xFF38BDF8"},
                    {"solar_spark", "Solar Flame", "Radiant golden flame spirals", "0xFFFBBF24"},
                    {"thunder_pulse", "Electric Storm", "Crackling neon lightning arcs", "0xFF0EA5E9"},
                    {"sakura_bloom", "Sakura Starlight", "Ethereal pink blossom halo", "0xFFF472B6"},
            },
            // 2: Tags (FREE)
            {
                    {"tag_mvx", "[MINEVEX]", "Classic violet client badge", "0xFFA78BFA"},
                    {"tag_pvp", "[PVP]", "Competitive emerald PvP badge", "0xFF34D399"},
                    {"tag_og", "[OG]", "Founder gold badge", "0xFFFBBF24"},
            },
            // 3: Paid Cosmetics Store (COMING SOON)
            {
                    {"paid_wings", "Celestial Wings", "Animated prismatic wings", "0xFFF43F5E"},
                    {"paid_cloak", "Phantom Cloak", "Shadow-ember animated cloak", "0xFFF43F5E"},
                    {"paid_crown", "Void Crown", "Floating obsidian royal crown", "0xFFF43F5E"},
                    {"paid_katana", "Aurora Katana", "Back-mounted glowing blade", "0xFFF43F5E"},
                    {"paid_halo", "Eclipse Halo", "Dual-ring eclipse aura", "0xFFF43F5E"},
                    {"paid_emblem", "Founder Emblem", "Exclusive supporter crest", "0xFFF43F5E"},
            }
    };

    private final MinevexHudConfig config;
    private final Screen parent;
    private int activeCat = 0;
    private double scrollOffset = 0.0;
    private boolean draggingList = false;
    private boolean didDragMove = false;
    private double dragStartY = 0.0;
    private double dragStartScroll = 0.0;

    private static final int CARD_H = 82;
    private static final int CARD_GAP = 6;

    public MinevexCosmeticsScreen(MinevexHudConfig config, Screen parent) {
        super(Text.literal("Minevex Cosmetics"));
        this.config = config;
        this.parent = parent;
    }

    private String getEquipped(int cat) {
        if (cat == 0) return config.equippedCape;
        if (cat == 1) return config.equippedAura;
        if (cat == 2) return config.equippedTag;
        return "none";
    }

    private void setEquipped(int cat, String id) {
        if (cat < 0 || cat > 2) return;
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

        int panelW = Math.min(548, this.width - 28);
        int panelH = Math.min(340, Math.max(220, this.height - 46));
        int panelX = (this.width - panelW) / 2;
        int panelY = Math.max(30, (this.height - panelH) / 2 + 4);
        boolean isStore = activeCat == 3;

        MinevexUiDraw.drawGlassCard(ctx, panelX, panelY, panelW, panelH);

        // Header
        ctx.drawTextWithShadow(this.textRenderer, "§fMinevex Cosmetics", panelX + 14, panelY + 11, 0xFFFAFAFA);
        ctx.drawTextWithShadow(this.textRenderer,
                isStore ? "§7Paid Store cosmetics — launching soon" : "§7Free wardrobe unlocked — click any item to equip",
                panelX + 14, panelY + 23, 0xFFA1A1AA);

        // Top-right Paid Store pill (matched to Mod Menu obsidian + purple styling, small caps)
        int badgeW = 104;
        int badgeX = panelX + panelW - badgeW - 14;
        int badgeY = panelY + 12;
        MinevexUiDraw.drawNineSlice(ctx, isStore ? MinevexUiDraw.CHROME_BTN_PRIMARY : MinevexUiDraw.CHROME_BTN, badgeX, badgeY, badgeW, 18);
        MinevexUiDraw.drawSmoothAtlasIcon(ctx, MinevexUiDraw.ICON_BLOCK_BADGE, badgeX + 6, badgeY + 4, 10);
        ctx.drawTextWithShadow(this.textRenderer, "Store Soon", badgeX + 20, badgeY + 5, isStore ? 0xFFFFFFFF : 0xFFA1A1AA);

        // 4 Category Tabs: Capes | Auras | Tags | Store (unified with Mod Menu theme!)
        int tabY = panelY + 42;
        int tabX = panelX + 14;
        for (int i = 0; i < CATEGORIES.length; i++) {
            int tw = (i == 3) ? 72 : 64;
            boolean sel = i == activeCat;
            boolean hov = mouseX >= tabX && mouseX <= tabX + tw && mouseY >= tabY && mouseY <= tabY + 18;
            int tile = sel ? MinevexUiDraw.CHROME_BTN_PRIMARY
                    : (hov ? MinevexUiDraw.CHROME_BTN_HOVER : MinevexUiDraw.CHROME_BTN);
            MinevexUiDraw.drawNineSlice(ctx, tile, tabX, tabY, tw, 18);
            if (i == 3) {
                MinevexUiDraw.drawSmoothAtlasIcon(ctx, MinevexUiDraw.ICON_BLOCK_BADGE, tabX + 6, tabY + 4, 10);
                ctx.drawTextWithShadow(this.textRenderer, CATEGORIES[i], tabX + 20, tabY + 5, sel ? 0xFFFFFFFF : 0xFFA1A1AA);
            } else {
                ctx.drawCenteredTextWithShadow(this.textRenderer, CATEGORIES[i], tabX + tw / 2, tabY + 5, sel ? 0xFFFFFFFF : 0xFFA1A1AA);
            }
            tabX += tw + 5;
        }

        // Left: 3-Column Real-Artwork Card Grid | Right: Equipped Look & Settings Card
        int contentY = tabY + 24;
        int contentH = Math.max(114, panelH - 96);
        int rightW = 162;
        int listX = panelX + 14;
        int leftW = panelW - rightW - 36;

        String[][] list = ITEMS[activeCat];
        String eq = getEquipped(activeCat);
        int cols = leftW >= 290 ? 3 : 2;
        int rows = (list.length + cols - 1) / cols;
        int totalH = rows * CARD_H + Math.max(0, rows - 1) * CARD_GAP;
        int maxScroll = Math.max(0, totalH - contentH);
        scrollOffset = Math.max(0.0, Math.min(maxScroll, scrollOffset));
        int scrollBarW = maxScroll > 0 ? 4 : 0;
        int usableW = leftW - (maxScroll > 0 ? 8 : 0);
        int cardW = (usableW - CARD_GAP * (cols - 1)) / cols;

        ctx.enableScissor(listX, contentY, listX + leftW, contentY + contentH);
        for (int i = 0; i < list.length; i++) {
            int col = i % cols;
            int row = i / cols;
            int cx = listX + col * (cardW + CARD_GAP);
            int cy = contentY - (int) Math.round(scrollOffset) + row * (CARD_H + CARD_GAP);
            if (cy + CARD_H < contentY || cy > contentY + contentH) continue;

            String id = list[i][0];
            String name = list[i][1];
            boolean equipped = !isStore && id.equals(eq);
            boolean hov = mouseX >= cx && mouseX <= cx + cardW
                    && mouseY >= Math.max(contentY, cy) && mouseY <= Math.min(contentY + contentH, cy + CARD_H);

            int cardTile = equipped ? MinevexUiDraw.CHROME_CARD_ACTIVE : (hov ? MinevexUiDraw.CHROME_CARD_HOVER : MinevexUiDraw.CHROME_CARD);
            MinevexUiDraw.drawNineSlice(ctx, cardTile, cx, cy, cardW, CARD_H);

            // Real rendered Cape / Aura / Tag / Store artwork (128x128 -> 34x34)
            int artSize = 34;
            MinevexUiDraw.drawCosmeticArt(ctx, MinevexUiDraw.cosmeticArtIndexFor(id), cx + (cardW - artSize) / 2, cy + 5, artSize);

            if (isStore) {
                MinevexUiDraw.drawSmoothAtlasIcon(ctx, MinevexUiDraw.ICON_BLOCK_BADGE, cx + cardW - 15, cy + 5, 10);
            }

            // Centered item name
            String lbl = name;
            int maxW = cardW - 10;
            if (this.textRenderer.getWidth(lbl) > maxW) {
                while (lbl.length() > 2 && this.textRenderer.getWidth(lbl + "..") > maxW) {
                    lbl = lbl.substring(0, lbl.length() - 1);
                }
                lbl = lbl + "..";
            }
            ctx.drawCenteredTextWithShadow(this.textRenderer, lbl, cx + cardW / 2, cy + 43, equipped ? 0xFFFAFAFA : 0xFFE4E4E7);

            // Bottom action pill: EQUIP (Purple) / EQUIPPED (Muted Gray) / COMING SOON (Store)
            int bx = cx + 6;
            int bw = cardW - 12;
            int by = cy + CARD_H - 21;
            if (isStore) {
                MinevexUiDraw.drawNineSlice(ctx, MinevexUiDraw.CHROME_BTN_MUTED, bx, by, bw, 15);
                ctx.drawCenteredTextWithShadow(this.textRenderer, "Coming Soon", bx + bw / 2, by + 4, 0xFFA1A1AA);
            } else {
                // Violet = equipped/active, same rule as the mod menu pills.
                int pillTile = equipped ? (hov ? MinevexUiDraw.CHROME_BTN_PRIMARY_HOVER : MinevexUiDraw.CHROME_BTN_PRIMARY)
                        : MinevexUiDraw.CHROME_BTN_MUTED;
                MinevexUiDraw.drawNineSlice(ctx, pillTile, bx, by, bw, 15);
                ctx.drawCenteredTextWithShadow(this.textRenderer, equipped ? "Equipped" : "Equip",
                        bx + bw / 2, by + 4, equipped ? 0xFFA1A1AA : 0xFFFFFFFF);
            }
        }
        ctx.disableScissor();

        if (maxScroll > 0) {
            int trackX = listX + leftW - scrollBarW;
            ctx.fill(trackX, contentY, trackX + scrollBarW, contentY + contentH, 0xFF18181D);
            int thumbH = Math.max(24, (int) Math.round((double) contentH * contentH / Math.max(1, totalH)));
            int thumbY = contentY + (int) Math.round((scrollOffset / maxScroll) * (contentH - thumbH));
            ctx.fill(trackX, thumbY, trackX + scrollBarW, thumbY + thumbH, 0xFF8B5CF6);
        }

        // Right Equipped Look & Visibility Settings Panel
        int rx = panelX + 14 + leftW + 10;
        MinevexUiDraw.drawNineSlice(ctx, MinevexUiDraw.CHROME_CARD, rx, contentY, rightW, contentH);

        String playerName = (this.client != null && this.client.getSession() != null)
                ? this.client.getSession().getUsername() : "Player";
        ctx.drawCenteredTextWithShadow(this.textRenderer, "Equipped Look", rx + rightW / 2, contentY + 7, 0xFFFAFAFA);
        ctx.drawCenteredTextWithShadow(this.textRenderer, playerName, rx + rightW / 2, contentY + 18, 0xFFA78BFA);

        int lx = rx + 10;
        ctx.drawTextWithShadow(this.textRenderer, "Cape:", lx, contentY + 32, 0xFF71717A);
        ctx.drawTextWithShadow(this.textRenderer, formatId(config.equippedCape), lx + 34, contentY + 32, 0xFFE4E4E7);
        ctx.drawTextWithShadow(this.textRenderer, "Aura:", lx, contentY + 43, 0xFF71717A);
        ctx.drawTextWithShadow(this.textRenderer, formatId(config.equippedAura), lx + 34, contentY + 43, 0xFFE4E4E7);
        ctx.drawTextWithShadow(this.textRenderer, "Tag:", lx, contentY + 54, 0xFF71717A);
        ctx.drawTextWithShadow(this.textRenderer, formatId(config.equippedTag), lx + 34, contentY + 54, 0xFFE4E4E7);

        // Others' Cosmetics toggle button (clamped cleanly below Tag so it never overlaps!)
        int ux = rx + 10;
        int uw = rightW - 20;
        int ty = Math.max(contentY + 70, contentY + contentH - 44);
        boolean tOn = config.showOtherPlayersCosmetics;
        boolean tHov = mouseX >= ux && mouseX <= ux + uw && mouseY >= ty && mouseY <= ty + 19;
        MinevexUiDraw.drawNineSlice(ctx, tOn ? (tHov ? MinevexUiDraw.CHROME_BTN_PRIMARY_HOVER : MinevexUiDraw.CHROME_BTN_PRIMARY)
                : (tHov ? MinevexUiDraw.CHROME_BTN_HOVER : MinevexUiDraw.CHROME_BTN_MUTED), ux, ty, uw, 19);
        ctx.drawCenteredTextWithShadow(this.textRenderer, tOn ? "Others: On" : "Others: Off",
                ux + uw / 2, ty + 6, tOn ? 0xFFFFFFFF : 0xFFA1A1AA);

        // Unequip All button
        int uy = ty + 22;
        boolean uHov = mouseX >= ux && mouseX <= ux + uw && mouseY >= uy && mouseY <= uy + 19;
        MinevexUiDraw.drawNineSlice(ctx, uHov ? MinevexUiDraw.CHROME_BTN_DANGER_HOVER : MinevexUiDraw.CHROME_BTN_DANGER, ux, uy, uw, 19);
        ctx.drawCenteredTextWithShadow(this.textRenderer, "Unequip All", ux + uw / 2, uy + 6, uHov ? 0xFFFDA4AF : 0xFFA1A1AA);

        // Bottom Done button
        int backW = 110;
        int backX = panelX + panelW - backW - 14;
        int backY = panelY + panelH - 28;
        boolean bHov = mouseX >= backX && mouseX <= backX + backW && mouseY >= backY && mouseY <= backY + 20;
        MinevexUiDraw.drawNineSlice(ctx, bHov ? MinevexUiDraw.CHROME_BTN_PRIMARY_HOVER : MinevexUiDraw.CHROME_BTN_PRIMARY, backX, backY, backW, 20);
        ctx.drawCenteredTextWithShadow(this.textRenderer, "Done", backX + backW / 2, backY + 6, 0xFFFFFFFF);
    }

    private static String formatId(String id) {
        if (id == null || id.isEmpty() || "none".equals(id)) return "None";
        String clean = id.replace('_', ' ');
        return clean.length() > 14 ? clean.substring(0, 12) + ".." : clean;
    }

    private int getMaxScroll() {
        int panelW = Math.min(548, this.width - 28);
        int panelH = Math.min(340, Math.max(220, this.height - 46));
        int contentH = Math.max(114, panelH - 96);
        int leftW = panelW - 162 - 36;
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

        int panelW = Math.min(548, this.width - 28);
        int panelH = Math.min(340, Math.max(220, this.height - 46));
        int panelX = (this.width - panelW) / 2;
        int panelY = Math.max(30, (this.height - panelH) / 2 + 4);

        // Top-right Paid Store badge switches to Store tab
        int badgeW = 104;
        int badgeX = panelX + panelW - badgeW - 14;
        int badgeY = panelY + 12;
        if (mx >= badgeX && mx <= badgeX + badgeW && my >= badgeY && my <= badgeY + 18) {
            activeCat = 3;
            scrollOffset = 0.0;
            return true;
        }

        // Category tabs
        int tabY = panelY + 42;
        int tabX = panelX + 14;
        for (int i = 0; i < CATEGORIES.length; i++) {
            int tw = (i == 3) ? 72 : 64;
            if (mx >= tabX && mx <= tabX + tw && my >= tabY && my <= tabY + 18) {
                activeCat = i;
                scrollOffset = 0.0;
                return true;
            }
            tabX += tw + 5;
        }

        int contentY = tabY + 24;
        int contentH = Math.max(114, panelH - 96);
        int rightW = 162;
        int listX = panelX + 14;
        int leftW = panelW - rightW - 36;

        // Free cosmetic card equip click / drag scroll
        if (mx >= listX && mx <= listX + leftW && my >= contentY && my <= contentY + contentH) {
            draggingList = true;
            didDragMove = false;
            dragStartY = my;
            dragStartScroll = scrollOffset;
            return true;
        }

        // Show Other Players' Cosmetics toggle
        int rx = panelX + 14 + leftW + 10;
        int ux = rx + 10;
        int uw = rightW - 20;
        int ty = Math.max(contentY + 70, contentY + contentH - 44);
        if (mx >= ux && mx <= ux + uw && my >= ty && my <= ty + 19) {
            config.showOtherPlayersCosmetics = !config.showOtherPlayersCosmetics;
            config.save();
            return true;
        }

        // Unequip All
        int uy = ty + 22;
        if (mx >= ux && mx <= ux + uw && my >= uy && my <= uy + 19) {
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
            double dy = click.y() - dragStartY;
            if (Math.abs(dy) > 4.0) didDragMove = true;
            int maxScroll = getMaxScroll();
            if (maxScroll > 0 && didDragMove) {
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
            if (!didDragMove && activeCat >= 0 && activeCat <= 2) {
                double mx = click.x();
                double my = click.y();
                int panelW = Math.min(548, this.width - 28);
                int panelH = Math.min(340, Math.max(220, this.height - 46));
                int panelX = (this.width - panelW) / 2;
                int panelY = Math.max(30, (this.height - panelH) / 2 + 4);
                int contentY = panelY + 66;
                int contentH = Math.max(114, panelH - 96);
                int leftW = panelW - 162 - 36;
                int listX = panelX + 14;
                int cols = leftW >= 290 ? 3 : 2;
                int maxScroll = getMaxScroll();
                int usableW = leftW - (maxScroll > 0 ? 8 : 0);
                int cardW = (usableW - CARD_GAP * (cols - 1)) / cols;
                String[][] list = ITEMS[activeCat];
                if (my >= contentY && my <= contentY + contentH) {
                    for (int i = 0; i < list.length; i++) {
                        int col = i % cols;
                        int row = i / cols;
                        int cx = listX + col * (cardW + CARD_GAP);
                        int cy = contentY - (int) Math.round(scrollOffset) + row * (CARD_H + CARD_GAP);
                        if (mx >= cx && mx <= cx + cardW && my >= cy && my <= cy + CARD_H) {
                            setEquipped(activeCat, list[i][0]);
                            break;
                        }
                    }
                }
            }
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
