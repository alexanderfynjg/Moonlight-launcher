package site.minevex.client;

import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Schema-driven settings panel opened by right-clicking a Minevex Tools card or a
 * HUD editor box. Every tool declares its own rows; changes are saved immediately.
 * Zoom intentionally keeps using the original zoomFov / zoomDurationMs keys in settings.
 */
public class MinevexToolSettingsScreen extends Screen {
    private enum Kind { TOGGLE, INT, FLOAT }

    private static final class Row {
        final String labelKey;
        final String field;
        final Kind kind;
        final float min;
        final float max;
        final String unit;
        final String moduleId;

        Row(String labelKey, String field, Kind kind, float min, float max, String unit, String moduleId) {
            this.labelKey = labelKey;
            this.field = field;
            this.kind = kind;
            this.min = min;
            this.max = max;
            this.unit = unit;
            this.moduleId = moduleId;
        }
    }

    private final MinevexHudConfig config;
    private final Screen parent;
    private final String toolId;
    private final List<Row> rows;
    private Row draggingRow = null;

    public MinevexToolSettingsScreen(MinevexHudConfig config, Screen parent) {
        this(config, parent, "zoom");
    }

    public MinevexToolSettingsScreen(MinevexHudConfig config, Screen parent, String toolId) {
        super(Component.translatable("minevex.tool." + toolId));
        this.config = config;
        this.parent = parent;
        this.toolId = toolId == null ? "zoom" : toolId;
        this.rows = buildRows(this.toolId);
    }

    private static void addToggle(List<Row> rows, String labelKey, String field) {
        rows.add(new Row(labelKey, field, Kind.TOGGLE, 0, 1, "", null));
    }

    private static void addInt(List<Row> rows, String labelKey, String field, int min, int max, String unit) {
        rows.add(new Row(labelKey, field, Kind.INT, min, max, unit, null));
    }

    private static void addFloat(List<Row> rows, String labelKey, String field, float min, float max, String unit) {
        rows.add(new Row(labelKey, field, Kind.FLOAT, min, max, unit, null));
    }

    private static void addScale(List<Row> rows, String moduleId) {
        rows.add(new Row("minevex.tool.scale", "scale", Kind.FLOAT, 0.5F, 2.0F, "", moduleId));
    }

    private List<Row> buildRows(String id) {
        List<Row> out = new ArrayList<>();
        switch (id) {
            case "zoom" -> {
                addInt(out, "minevex.zoom.fov", "zoomFov", 10, 90, " deg");
                addInt(out, "minevex.zoom.duration", "zoomDurationMs", 0, 1000, " ms");
            }
            case "hitboxes" -> addInt(out, "minevex.tool.hitboxMaxDistance", "hitboxMaxDistance", 0, 256, " blocks");
            case "freelook" -> {
                addToggle(out, "Freelook Mode", "freelookHold");
                addFloat(out, "minevex.tool.freelookSensitivity", "freelookSensitivity", 0.1F, 5.0F, "x");
            }
            case "fullbright" -> addFloat(out, "minevex.tool.fullbrightStrength", "fullbrightStrength", 0.0F, 1.0F, "");
            case "toggleSprint", "toggle-sprint" -> {
                addToggle(out, "minevex.tool.sprintShowChip", "sprintShowChip");
                addScale(out, "toggle-sprint");
            }
            case "potions" -> {
                addInt(out, "minevex.tool.potionsMaxRows", "potionsMaxRows", 1, 12, " rows");
                addScale(out, "potions");
            }
            case "stopwatch" -> {
                addToggle(out, "minevex.tool.stopwatchShowHours", "stopwatchShowHours");
                addScale(out, "stopwatch");
            }
            case "session-stats" -> {
                addToggle(out, "minevex.tool.sessionShowDistance", "sessionShowDistance");
                addScale(out, "session-stats");
            }
            case "crosshair" -> {
                addInt(out, "minevex.tool.crosshairLength", "crosshairLength", 2, 12, " px");
                addScale(out, "crosshair");
            }
            case "inventory", "inventoryHud", "inventoryShowArmor", "inventoryShowDurabilityNumbers" -> {
                addToggle(out, "minevex.tool.inventoryShowCount", "inventoryShowCount");
                addScale(out, "inventory");
            }
            case "fps" -> {
                addToggle(out, "minevex.tool.fpsShowLabel", "fpsShowLabel");
                addScale(out, "fps");
            }
            case "cps" -> addInt(out, "minevex.tool.cpsWindowMs", "cpsWindowMs", 250, 5000, " ms");
            case "server" -> {
                addToggle(out, "minevex.tool.serverShowPing", "serverShowPing");
                addScale(out, "server");
            }
            case "coords" -> {
                addToggle(out, "minevex.tool.coordsShowFacing", "coordsShowFacing");
                addScale(out, "coords");
            }
            case "keystrokes" -> {
                addToggle(out, "minevex.tool.keystrokesShowMouse", "keystrokesShowMouse");
                addScale(out, "keystrokes");
            }
            case "armor" -> {
                addToggle(out, "minevex.tool.armorShowDurability", "armorShowDurability");
                addScale(out, "armor");
            }
            case "minevexBackground", "minevexGuiTheme", "inventoryTheme", "customTitleScreen" ->
                    addFloat(out, "minevex.tool.menuBackgroundOpacity", "menuBackgroundOpacity", 0.0F, 1.0F, "");
            default -> {
                // Cards with no numeric tuning still open this panel with a clear hint.
            }
        }
        return out;
    }

    private int panelW() {
        return Math.min(420, this.width - 32);
    }

    private int panelH() {
        return 54 + Math.max(1, rows.size()) * 30 + 40;
    }

    private int panelX() {
        return (this.width - panelW()) / 2;
    }

    private int panelY() {
        return Math.max(44, (this.height - panelH()) / 2 + 8);
    }

    private int sliderX() {
        return panelX() + 18;
    }

    private int sliderW() {
        return panelW() - 36;
    }

    private int rowLabelY(int index) {
        return panelY() + 54 + index * 30;
    }

    private int rowTrackY(int index) {
        return rowLabelY(index) + 16;
    }

    private int toggleX() {
        return sliderX() + sliderW() - 40;
    }

    private int backY() {
        return panelY() + 54 + Math.max(1, rows.size()) * 30 + 6;
    }

    private boolean sliderHit(double mx, double my, int trackY) {
        return mx >= sliderX() && mx <= sliderX() + sliderW()
                && my >= trackY - 3 && my <= trackY + 8;
    }

    private boolean toggleHit(double mx, double my, int index) {
        int y = rowLabelY(index);
        return mx >= toggleX() && mx <= toggleX() + 40 && my >= y - 2 && my <= y + 16;
    }

    private boolean backHit(double mx, double my) {
        return mx >= sliderX() && mx <= sliderX() + sliderW()
                && my >= backY() && my <= backY() + 20;
    }

    private float getNumber(Row row) {
        MinevexHudConfig.ToolSettings t = config.toolSettings;
        return switch (row.field) {
            case "zoomFov" -> config.zoomFov;
            case "zoomDurationMs" -> config.zoomDurationMs;
            case "hitboxMaxDistance" -> t.hitboxMaxDistance;
            case "freelookSensitivity" -> t.freelookSensitivity;
            case "fullbrightStrength" -> t.fullbrightStrength;
            case "potionsMaxRows" -> t.potionsMaxRows;
            case "crosshairLength" -> t.crosshairLength;
            case "cpsWindowMs" -> t.cpsWindowMs;
            case "menuBackgroundOpacity" -> t.menuBackgroundOpacity;
            case "scale" -> {
                MinevexHudConfig.HudModule m = config.modules.get(row.moduleId);
                yield m == null ? 1.0F : m.scale;
            }
            default -> 0.0F;
        };
    }

    private void setNumber(Row row, float value) {
        MinevexHudConfig.ToolSettings t = config.toolSettings;
        switch (row.field) {
            case "zoomFov" -> config.zoomFov = Math.max(10.0F, Math.min(90.0F, value));
            case "zoomDurationMs" -> config.zoomDurationMs = Math.round(value);
            case "hitboxMaxDistance" -> t.hitboxMaxDistance = Math.round(value);
            case "freelookSensitivity" -> t.freelookSensitivity = value;
            case "fullbrightStrength" -> t.fullbrightStrength = value;
            case "potionsMaxRows" -> t.potionsMaxRows = Math.round(value);
            case "crosshairLength" -> t.crosshairLength = Math.round(value);
            case "cpsWindowMs" -> t.cpsWindowMs = Math.round(value);
            case "menuBackgroundOpacity" -> t.menuBackgroundOpacity = value;
            case "scale" -> {
                MinevexHudConfig.HudModule m = config.modules.get(row.moduleId);
                if (m != null) m.scale = Math.max(0.5F, Math.min(2.0F, value));
            }
            default -> {
            }
        }
        config.toolSettings.clamp();
    }

    private boolean getBool(Row row) {
        MinevexHudConfig.ToolSettings t = config.toolSettings;
        return switch (row.field) {
            case "sprintShowChip" -> t.sprintShowChip;
            case "stopwatchShowHours" -> t.stopwatchShowHours;
            case "sessionShowDistance" -> t.sessionShowDistance;
            case "inventoryShowCount" -> t.inventoryShowCount;
            case "fpsShowLabel" -> t.fpsShowLabel;
            case "serverShowPing" -> t.serverShowPing;
            case "coordsShowFacing" -> t.coordsShowFacing;
            case "keystrokesShowMouse" -> t.keystrokesShowMouse;
            case "armorShowDurability" -> t.armorShowDurability;
            case "freelookHold" -> config.freelookHold;
            default -> false;
        };
    }

    private void setBool(Row row, boolean value) {
        MinevexHudConfig.ToolSettings t = config.toolSettings;
        switch (row.field) {
            case "sprintShowChip" -> t.sprintShowChip = value;
            case "stopwatchShowHours" -> t.stopwatchShowHours = value;
            case "sessionShowDistance" -> t.sessionShowDistance = value;
            case "inventoryShowCount" -> t.inventoryShowCount = value;
            case "fpsShowLabel" -> t.fpsShowLabel = value;
            case "serverShowPing" -> t.serverShowPing = value;
            case "coordsShowFacing" -> t.coordsShowFacing = value;
            case "keystrokesShowMouse" -> t.keystrokesShowMouse = value;
            case "armorShowDurability" -> t.armorShowDurability = value;
            case "freelookHold" -> config.freelookHold = value;
            default -> {
            }
        }
    }

    private String formatValue(Row row) {
        float value = getNumber(row);
        if (row.kind == Kind.INT) return Math.round(value) + row.unit;
        if ("scale".equals(row.field)) return String.format("%.2fx", value);
        if ("menuBackgroundOpacity".equals(row.field) || "fullbrightStrength".equals(row.field)) {
            return Math.round(value * 100.0F) + "%";
        }
        if ("freelookSensitivity".equals(row.field)) return String.format("%.2fx", value);
        return String.format("%.1f", value) + row.unit;
    }

    private void drawSlider(GuiGraphicsExtractor ctx, Row row, int index, int mx, int my) {
        int labelY = rowLabelY(index);
        int trackY = rowTrackY(index);
        String label = Component.translatable(row.labelKey).getString() + "  " + formatValue(row);
        float progress = (getNumber(row) - row.min) / (row.max - row.min);
        ctx.text(this.font, label, sliderX(), labelY, 0xFFCBD5E1);
        ctx.fill(sliderX(), trackY, sliderX() + sliderW(), trackY + 5, 0xFF12192B);
        MinevexClientMod.drawRectBorder(ctx, sliderX(), trackY, sliderW(), 5, 0xFF334155);
        int fillW = Math.max(0, Math.min(sliderW(), Math.round(progress * sliderW())));
        ctx.fill(sliderX(), trackY, sliderX() + fillW, trackY + 5, 0xFF8B5CF6);
        int knobX = sliderX() + fillW - 3;
        boolean hover = sliderHit(mx, my, trackY);
        ctx.fill(knobX, trackY - 2, knobX + 6, trackY + 7, hover ? 0xFFC4B5FD : 0xFFF8FAFC);
    }

    private void drawToggle(GuiGraphicsExtractor ctx, Row row, int index, int mx, int my) {
        int y = rowLabelY(index);
        boolean enabled = getBool(row);
        boolean hover = toggleHit(mx, my, index);
        boolean freelookMode = "freelookHold".equals(row.field);
        String label = freelookMode ? "Freelook Mode" : Component.translatable(row.labelKey).getString();
        String value = freelookMode ? (enabled ? "HOLD" : "TOGGLE") : (enabled ? "ON" : "OFF");
        ctx.text(this.font, label, sliderX(), y + 2, 0xFFCBD5E1);
        int tx = toggleX();
        ctx.fill(tx, y, tx + 40, y + 14, enabled ? 0x3822C55E : 0x1AFFFFFF);
        MinevexClientMod.drawRectBorder(ctx, tx, y, 40, 14,
                hover ? 0xAA8B5CF6 : enabled ? 0x8822C55E : 0x33FFFFFF);
        ctx.centeredText(this.font, value,
                tx + 20, y + 3, enabled ? 0xFF34D399 : 0xFF94A3B8);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        MinevexUiDraw.drawMenuBackground(ctx, this.width, this.height, config.minevexBackground);
        MinevexUiDraw.drawTopBar(ctx, this.font, this.width, "minevex.site", 200);

        int px = panelX();
        int py = panelY();
        MinevexUiDraw.drawGlassCard(ctx, px, py, panelW(), panelH());

        ctx.text(this.font, Component.translatable("minevex.tool." + toolId).getString(),
                px + 18, py + 14, 0xFFF8FAFC);
        ctx.text(this.font, Component.translatable("minevex.tool.hint").getString(),
                px + 18, py + 30, 0xFF94A3B8);

        if (rows.isEmpty()) {
            ctx.text(this.font, Component.translatable("minevex.tool.empty").getString(),
                    sliderX(), py + 60, 0xFF64748B);
        }
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.kind == Kind.TOGGLE) {
                drawToggle(ctx, row, i, mouseX, mouseY);
            } else {
                drawSlider(ctx, row, i, mouseX, mouseY);
            }
        }

        boolean backHover = backHit(mouseX, mouseY);
        ctx.fill(sliderX(), backY(), sliderX() + sliderW(), backY() + 20,
                backHover ? 0xFF232F4A : 0xFF161E32);
        MinevexClientMod.drawRectBorder(ctx, sliderX(), backY(), sliderW(), 20,
                backHover ? 0xAA8B5CF6 : 0x33FFFFFF);
        ctx.centeredText(this.font,
                Component.translatable("minevex.tool.back").getString(),
                sliderX() + sliderW() / 2, backY() + 6, 0xFFE2E8F0);
    }

    private void applySlider(Row row, double mx) {
        float progress = (float) Math.max(0.0, Math.min(1.0, (mx - sliderX()) / (double) sliderW()));
        setNumber(row, row.min + progress * (row.max - row.min));
        config.save();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(click, doubled);
        double mx = click.x();
        double my = click.y();

        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.kind == Kind.TOGGLE) {
                if (toggleHit(mx, my, i)) {
                    setBool(row, !getBool(row));
                    config.save();
                    return true;
                }
            } else if (sliderHit(mx, my, rowTrackY(i))) {
                draggingRow = row;
                applySlider(row, mx);
                return true;
            }
        }
        if (backHit(mx, my)) {
            onClose();
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double offsetX, double offsetY) {
        if (draggingRow != null) {
            applySlider(draggingRow, click.x());
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (draggingRow != null) {
            draggingRow = null;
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
