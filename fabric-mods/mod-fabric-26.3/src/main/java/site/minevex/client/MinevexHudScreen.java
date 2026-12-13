package site.minevex.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Map;

/**
 * Smooth 60+ FPS Minevex-themed in-game HUD Editor (Right Shift).
 * Uses frame-rate-independent drag smoothing, magnetic center/module snap guides,
 * and a matching Minevex top glass bar - with zero runtime overhead during gameplay
 * because this Screen only exists while actively editing the HUD.
 */
public class MinevexHudScreen extends Screen {
    private static final float MIN_SCALE = 0.5f;
    private static final float MAX_SCALE = 2.0f;
    private static final double SCALE_PIXELS = 120.0;
    private static final int GRIP_SIZE = 9;
    private static final float SNAP_THRESHOLD_PX = 6.0f;

    private final MinevexHudConfig config;
    private final Screen parent;

    private String draggingId = null;
    private String selectedId = null;
    private boolean resizing = false;
    private boolean snapEnabled = true;

    private float dragOffsetX = 0f;
    private float dragOffsetY = 0f;
    private float targetPctX = 0f;
    private float targetPctY = 0f;
    private float resizeStartScale = 1.0f;
    private float targetScale = 1.0f;
    private double resizeStartX = 0;
    private double resizeStartY = 0;
    private long lastFrameNs = 0L;

    private int activeSnapGuideX = -1;
    private int activeSnapGuideY = -1;

    // Top bar button hitboxes (computed dynamically from screen width)
    private int snapBtnX, snapBtnW;
    private int resetBtnX, resetBtnW;
    private int toolsBtnX, toolsBtnW;
    private int doneBtnX, doneBtnW;

    public MinevexHudScreen(MinevexHudConfig config) {
        this(config, null, true);
    }

    public MinevexHudScreen(MinevexHudConfig config, Screen parent) {
        this(config, parent, true);
    }

    public MinevexHudScreen(MinevexHudConfig config, Screen parent, boolean compact) {
        super(Component.literal("Minevex HUD Editor"));
        this.config = config;
        this.parent = parent;
    }

    private int moduleX(MinevexHudConfig.HudModule m) {
        if ("crosshair".equals(m.id)) {
            int[] sz = moduleSize(Minecraft.getInstance(), m);
            return this.width / 2 - sz[0] / 2;
        }
        return Math.round((m.x / 100f) * this.width);
    }

    private int moduleY(MinevexHudConfig.HudModule m) {
        if ("crosshair".equals(m.id)) {
            int[] sz = moduleSize(Minecraft.getInstance(), m);
            return this.height / 2 - sz[1] / 2;
        }
        return Math.round((m.y / 100f) * this.height);
    }

    private int[] moduleSize(Minecraft mc, MinevexHudConfig.HudModule m) {
        return MinevexClientMod.getWidgetSize(mc, m.id, true);
    }

    private int gripX(int px, int[] sz) {
        return px + sz[0] + 2 - GRIP_SIZE;
    }

    private int gripY(int py, int[] sz) {
        return py + sz[1] + 2 - GRIP_SIZE;
    }

    private boolean inGrip(double mx, double my, int px, int py, int[] sz) {
        int gx = gripX(px, sz);
        int gy = gripY(py, sz);
        return mx >= gx - 2 && mx <= gx + GRIP_SIZE + 1 && my >= gy - 2 && my <= gy + GRIP_SIZE + 1;
    }

    private void layoutTopButtons() {
        int right = this.width - 10;
        doneBtnW = 54;
        doneBtnX = right - doneBtnW;
        toolsBtnW = 66;
        toolsBtnX = doneBtnX - toolsBtnW - 5;
        resetBtnW = 46;
        resetBtnX = toolsBtnX - resetBtnW - 5;
        snapBtnW = 64;
        snapBtnX = resetBtnX - snapBtnW - 5;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        long nowNs = System.nanoTime();
        float dt = lastFrameNs == 0L ? 0.016f : Math.min(0.05f, (nowNs - lastFrameNs) / 1_000_000_000.0f);
        lastFrameNs = nowNs;

        // Smooth frame-rate-independent interpolation while dragging/resizing (buttery 60/120/144 FPS!)
        if (draggingId != null) {
            MinevexHudConfig.HudModule dm = config.modules.get(draggingId);
            if (dm != null) {
                float alpha = 1.0f - (float) Math.exp(-32.0 * dt);
                if (resizing) {
                    dm.scale += (targetScale - dm.scale) * alpha;
                    if (Math.abs(targetScale - dm.scale) < 0.002f) dm.scale = targetScale;
                } else {
                    dm.x += (targetPctX - dm.x) * alpha;
                    dm.y += (targetPctY - dm.y) * alpha;
                    if (Math.abs(targetPctX - dm.x) < 0.01f) dm.x = targetPctX;
                    if (Math.abs(targetPctY - dm.y) < 0.01f) dm.y = targetPctY;
                }
            }
        }

        // Translucent Minevex glass backdrop + subtle alignment grid
        MinevexUiDraw.drawMenuBackground(ctx, this.width, this.height, config.minevexBackground);
        int gridCol = 0x10A78BFA;
        for (int gx = 32; gx < this.width; gx += 32) {
            ctx.fill(gx, 35, gx + 1, this.height, gridCol);
        }
        for (int gy = 64; gy < this.height; gy += 32) {
            ctx.fill(0, gy, this.width, gy + 1, gridCol);
        }
        // Center crosshairs
        ctx.fill(this.width / 2, 35, this.width / 2 + 1, this.height, 0x26A78BFA);
        ctx.fill(0, this.height / 2, this.width, this.height / 2 + 1, 0x2638BDF8);

        // Active magnetic snap guides (glowing violet & cyan lines)
        if (draggingId != null && !resizing) {
            if (activeSnapGuideX >= 0) {
                ctx.fill(activeSnapGuideX - 1, 35, activeSnapGuideX + 2, this.height, 0x33A855F7);
                ctx.fill(activeSnapGuideX, 35, activeSnapGuideX + 1, this.height, 0xDDA855F7);
            }
            if (activeSnapGuideY >= 0) {
                ctx.fill(0, activeSnapGuideY - 1, this.width, activeSnapGuideY + 2, 0x3338BDF8);
                ctx.fill(0, activeSnapGuideY, this.width, activeSnapGuideY + 1, 0xDD38BDF8);
            }
        }

        // Render live HUD modules
        MinevexClientMod.renderHudModules(ctx, mc, true);

        // Render crisp Minevex-themed selection frames & resize grips
        MinevexHudConfig.HudModule activeHud = null;
        for (MinevexHudConfig.HudModule m : config.modules.values()) {
            if (!m.enabled) continue;
            int px = moduleX(m);
            int py = moduleY(m);
            int[] sz = moduleSize(mc, m);
            boolean isDragging = m.id.equals(draggingId);
            boolean isSel = m.id.equals(selectedId);
            boolean hoveringBox = mouseY > 36 && mouseX >= px - 3 && mouseX <= px + sz[0] + 3
                    && mouseY >= py - 3 && mouseY <= py + sz[1] + 3;
            if (isDragging || (activeHud == null && hoveringBox)) activeHud = m;

            int border = isDragging ? 0xFFC084FC : (isSel ? 0xDD8B5CF6 : (hoveringBox ? 0xCC38BDF8 : 0x4094A3B8));
            if (isDragging) {
                MinevexUiDraw.drawRoundedRect(ctx, px - 4, py - 4, sz[0] + 8, sz[1] + 8, 0x248B5CF6);
            } else if (hoveringBox) {
                MinevexUiDraw.drawRoundedRect(ctx, px - 3, py - 3, sz[0] + 6, sz[1] + 6, 0x1638BDF8);
            }
            MinevexUiDraw.drawRoundedOutline(ctx, px - 2, py - 2, sz[0] + 4, sz[1] + 4, border);

            // Corner ticks on hover/selected
            if (isDragging || isSel || hoveringBox) {
                ctx.fill(px - 2, py - 2, px + 2, py - 1, border);
                ctx.fill(px - 2, py - 2, px - 1, py + 2, border);
                ctx.fill(px + sz[0] - 2, py - 2, px + sz[0] + 2, py - 1, border);
                ctx.fill(px + sz[0] + 1, py - 2, px + sz[0] + 2, py + 2, border);
            }

            // Sleek corner resize grip
            int gx = gripX(px, sz);
            int gy = gripY(py, sz);
            boolean gripActive = isDragging && resizing;
            boolean gripHover = mouseY > 36 && inGrip(mouseX, mouseY, px, py, sz);
            int gripCol = gripActive ? 0xFF38BDF8 : (gripHover ? 0xFFC084FC : 0x888B5CF6);
            MinevexUiDraw.drawRoundedRect(ctx, gx, gy, GRIP_SIZE, GRIP_SIZE, 0xE60B1120);
            MinevexUiDraw.drawRoundedOutline(ctx, gx, gy, GRIP_SIZE, GRIP_SIZE, gripCol);
            ctx.fill(gx + 3, gy + GRIP_SIZE - 4, gx + GRIP_SIZE - 3, gy + GRIP_SIZE - 3, gripCol);
            ctx.fill(gx + GRIP_SIZE - 4, gy + 3, gx + GRIP_SIZE - 3, gy + GRIP_SIZE - 3, gripCol);
        }

        // Official Minevex Top Bar + Sleek Action Controls
        MinevexUiDraw.drawTopBar(ctx, this.font, this.width, "HUD Editor", 268);
        layoutTopButtons();
        drawTopPill(ctx, snapBtnX, 7, snapBtnW, 20, snapEnabled ? "Snap: ON" : "Snap: OFF", mouseX, mouseY,
                snapEnabled ? 0xFF15313E : 0xFF131C30, snapEnabled ? 0xFF38BDF8 : 0xFF28354D,
                snapEnabled ? 0xFFBAE6FD : 0xFF94A3B8);
        drawTopPill(ctx, resetBtnX, 7, resetBtnW, 20, "Reset", mouseX, mouseY, 0xFF131C30, 0xFF28354D, 0xFFE2E8F0);
        drawTopPill(ctx, toolsBtnX, 7, toolsBtnW, 20, "Mod Menu", mouseX, mouseY, 0xFF131C30, 0xFF28354D, 0xFFE2E8F0);
        drawTopPill(ctx, doneBtnX, 7, doneBtnW, 20, "Done", mouseX, mouseY, 0xFF7C3AED, 0xFFC4B5FD, 0xFFFFFFFF);

        // Compact Minevex Floating Bottom Status Pill
        String footer = activeHud != null
                ? String.format("%s  |  X %.1f%%  |  Y %.1f%%  |  Scale %.2fx  |  Right-click for settings",
                activeHud.id.toUpperCase(), activeHud.x, activeHud.y, activeHud.scale)
                : "Drag to move  |  Corner resizes  |  Right-click module settings  |  ESC to save";
        int fw = this.font.width(footer);
        int pw = fw + 18;
        int fx = (this.width - pw) / 2;
        int fy = Math.max(40, this.height - 24);
        MinevexUiDraw.drawRoundedRect(ctx, fx, fy, pw, 18, 0xE60B1120);
        MinevexUiDraw.drawRoundedOutline(ctx, fx, fy, pw, 18, activeHud != null ? 0xAA8B5CF6 : 0xFF28354D);
        ctx.centeredText(this.font, footer, fx + pw / 2, fy + 5,
                activeHud != null ? 0xFFF8FAFC : 0xFFCBD5E1);
    }

    private void drawTopPill(GuiGraphicsExtractor ctx, int x, int y, int w, int h, String label,
                             int mouseX, int mouseY, int bg, int border, int fg) {
        boolean hov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        boolean primary = "Done".equals(label);
        boolean active = label.startsWith("Snap: ON");
        int tile = primary
                ? (hov ? MinevexUiDraw.CHROME_BTN_PRIMARY_HOVER : MinevexUiDraw.CHROME_BTN_PRIMARY)
                : active ? MinevexUiDraw.CHROME_CARD_ACTIVE
                : (hov ? MinevexUiDraw.CHROME_BTN_HOVER : MinevexUiDraw.CHROME_BTN);
        MinevexUiDraw.drawNineSlice(ctx, tile, x, y, w, h);
        ctx.centeredText(this.font, label, x + w / 2, y + (h - 9) / 2 + 1,
                primary || active || hov ? 0xFFFFFFFF : fg);
    }

    private boolean hitRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        double mx = click.x();
        double my = click.y();
        Minecraft mc = Minecraft.getInstance();
        layoutTopButtons();

        // Top bar pill clicks
        if (click.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && my <= 34) {
            if (hitRect(mx, my, snapBtnX, 7, snapBtnW, 20)) {
                snapEnabled = !snapEnabled;
                return true;
            }
            if (hitRect(mx, my, resetBtnX, 7, resetBtnW, 20)) {
                config.resetDefaults();
                config.save();
                return true;
            }
            if (hitRect(mx, my, toolsBtnX, 7, toolsBtnW, 20)) {
                config.save();
                if (this.minecraft != null) {
                    this.minecraft.gui.setScreen(new MinevexToolsScreen(config, this.parent));
                }
                return true;
            }
            if (hitRect(mx, my, doneBtnX, 7, doneBtnW, 20)) {
                onClose();
                return true;
            }
            return true;
        }

        if (click.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
            for (MinevexHudConfig.HudModule m : config.modules.values()) {
                if (!m.enabled) continue;
                int px = moduleX(m);
                int py = moduleY(m);
                int[] sz = moduleSize(mc, m);
                if (mx >= px - 3 && mx <= px + sz[0] + 3 && my >= py - 3 && my <= py + sz[1] + 3) {
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new MinevexToolSettingsScreen(config, this, m.id));
                    }
                    return true;
                }
            }
            return super.mouseClicked(click, doubled);
        }
        if (click.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(click, doubled);

        for (MinevexHudConfig.HudModule m : config.modules.values()) {
            if (!m.enabled) continue;
            int px = moduleX(m);
            int py = moduleY(m);
            int[] sz = moduleSize(mc, m);

            if (inGrip(mx, my, px, py, sz)) {
                draggingId = m.id;
                selectedId = m.id;
                resizing = true;
                resizeStartScale = m.scale;
                targetScale = m.scale;
                resizeStartX = mx;
                resizeStartY = my;
                return true;
            }
            if ("crosshair".equals(m.id)) continue;
            if (mx >= px - 3 && mx <= px + sz[0] + 3 && my >= py - 3 && my <= py + sz[1] + 3) {
                draggingId = m.id;
                selectedId = m.id;
                resizing = false;
                dragOffsetX = (float) (mx - px);
                dragOffsetY = (float) (my - py);
                targetPctX = m.x;
                targetPctY = m.y;
                activeSnapGuideX = -1;
                activeSnapGuideY = -1;
                return true;
            }
        }

        selectedId = null;
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double offsetX, double offsetY) {
        if (draggingId != null) {
            MinevexHudConfig.HudModule m = config.modules.get(draggingId);
            if (m != null) {
                if (resizing) {
                    double dx = click.x() - resizeStartX;
                    double dy = click.y() - resizeStartY;
                    double delta = Math.abs(dx) >= Math.abs(dy) ? dx : dy;
                    float next = resizeStartScale + (float) (delta / SCALE_PIXELS);
                    targetScale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, next));
                    return true;
                }
                if (this.width > 0 && this.height > 0) {
                    Minecraft mc = Minecraft.getInstance();
                    int[] sz = moduleSize(mc, m);
                    float rawPxX = (float) (click.x() - dragOffsetX);
                    float rawPxY = (float) (click.y() - dragOffsetY);
                    activeSnapGuideX = -1;
                    activeSnapGuideY = -1;

                    if (snapEnabled) {
                        // Magnetic center alignment
                        float centerPxX = this.width * 0.5f - sz[0] * 0.5f;
                        float centerPxY = this.height * 0.5f - sz[1] * 0.5f;
                        if (Math.abs(rawPxX - centerPxX) <= SNAP_THRESHOLD_PX) {
                            rawPxX = centerPxX;
                            activeSnapGuideX = this.width / 2;
                        }
                        if (Math.abs(rawPxY - centerPxY) <= SNAP_THRESHOLD_PX) {
                            rawPxY = centerPxY;
                            activeSnapGuideY = this.height / 2;
                        }
                        // Magnetic alignment with other enabled modules' edges
                        for (Map.Entry<String, MinevexHudConfig.HudModule> entry : config.modules.entrySet()) {
                            MinevexHudConfig.HudModule other = entry.getValue();
                            if (!other.enabled || other.id.equals(m.id)) continue;
                            int ox = moduleX(other);
                            int oy = moduleY(other);
                            if (activeSnapGuideX < 0 && Math.abs(rawPxX - ox) <= SNAP_THRESHOLD_PX) {
                                rawPxX = ox;
                                activeSnapGuideX = ox;
                            }
                            if (activeSnapGuideY < 0 && Math.abs(rawPxY - oy) <= SNAP_THRESHOLD_PX) {
                                rawPxY = oy;
                                activeSnapGuideY = oy;
                            }
                        }
                    }

                    float minY = 38.0f;
                    rawPxX = Math.max(4f, Math.min(this.width - Math.max(20, sz[0]) - 4f, rawPxX));
                    rawPxY = Math.max(minY, Math.min(this.height - Math.max(16, sz[1]) - 26f, rawPxY));

                    targetPctX = Math.max(0.4f, Math.min(96f, (rawPxX / this.width) * 100f));
                    targetPctY = Math.max(1.0f, Math.min(95f, (rawPxY / this.height) * 100f));
                    return true;
                }
            }
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (draggingId != null) {
            MinevexHudConfig.HudModule dm = config.modules.get(draggingId);
            if (dm != null) {
                if (resizing) {
                    dm.scale = targetScale;
                } else {
                    dm.x = targetPctX;
                    dm.y = targetPctY;
                }
            }
            draggingId = null;
            resizing = false;
            activeSnapGuideX = -1;
            activeSnapGuideY = -1;
            config.save();
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public void onClose() {
        config.save();
        if (this.minecraft != null && this.parent != null) {
            this.minecraft.gui.setScreen(this.parent);
        } else {
            super.onClose();
        }
    }
}
