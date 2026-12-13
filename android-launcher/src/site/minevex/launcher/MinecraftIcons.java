package site.minevex.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Crisp pixel-art Minecraft block & item icon renderer for profiles and modpacks.
 * Zero external image decoding overhead and razor-sharp at any display density.
 */
public final class MinecraftIcons {
    public static final String[] ICON_IDS = new String[] {
        "grass", "sword", "obsidian", "pearl", "minevex", "command", "redstone", "tnt", "star"
    };

    public static final String[] ICON_LABELS = new String[] {
        "Terrain Block", "Crystal Blade", "Obsidian", "Ender Sphere", "Minevex Core", "Logic Core", "Redstone", "Blaster Block", "Astral Star"
    };

    private MinecraftIcons() {}

    public static final class BlockIconView extends View {
        private String iconId;
        private final Paint paint;
        private final RectF rect;

        public BlockIconView(Context ctx, String iconId) {
            super(ctx);
            this.iconId = iconId != null ? iconId : "grass";
            this.paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            this.paint.setStyle(Paint.Style.FILL);
            this.rect = new RectF();
        }

        public void setIconId(String id) {
            this.iconId = id != null ? id : "grass";
            invalidate();
        }

        private void px(Canvas c, float ox, float oy, float u, int gx, int gy, int gw, int gh, int color) {
            paint.setColor(color);
            c.drawRect(ox + gx * u, oy + gy * u, ox + (gx + gw) * u, oy + (gy + gh) * u, paint);
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth();
            float h = getHeight();
            float s = Math.min(w, h);
            float ox = (w - s) * 0.5f;
            float oy = (h - s) * 0.5f;
            float u = s / 8f;

            // Subtle dark backing rounded square
            paint.setColor(0xFF0F172A);
            rect.set(ox, oy, ox + s, oy + s);
            c.drawRoundRect(rect, s * 0.18f, s * 0.18f, paint);

            float pad = s * 0.10f;
            float inner = s - pad * 2f;
            float iox = ox + pad;
            float ioy = oy + pad;
            float iu = inner / 8f;

            if ("sword".equals(iconId)) {
                px(c, iox, ioy, iu, 6, 0, 2, 2, 0xFF67E8F9);
                px(c, iox, ioy, iu, 5, 1, 2, 2, 0xFF22D3EE);
                px(c, iox, ioy, iu, 4, 2, 2, 2, 0xFF06B6D4);
                px(c, iox, ioy, iu, 3, 3, 2, 2, 0xFF0891B2);
                px(c, iox, ioy, iu, 1, 4, 3, 1, 0xFFF59E0B);
                px(c, iox, ioy, iu, 3, 5, 1, 2, 0xFFF59E0B);
                px(c, iox, ioy, iu, 1, 6, 2, 1, 0xFF92400E);
                px(c, iox, ioy, iu, 0, 7, 2, 1, 0xFF78350F);
            } else if ("obsidian".equals(iconId)) {
                px(c, iox, ioy, iu, 0, 0, 8, 8, 0xFF1E1B2E);
                px(c, iox, ioy, iu, 1, 1, 2, 2, 0xFF3B0764);
                px(c, iox, ioy, iu, 5, 2, 2, 2, 0xFF581C87);
                px(c, iox, ioy, iu, 2, 5, 3, 2, 0xFF4C1D95);
                px(c, iox, ioy, iu, 6, 6, 1, 1, 0xFFA855F7);
                px(c, iox, ioy, iu, 2, 2, 1, 1, 0xFFC084FC);
            } else if ("pearl".equals(iconId)) {
                px(c, iox, ioy, iu, 2, 1, 4, 6, 0xFF0F766E);
                px(c, iox, ioy, iu, 1, 2, 6, 4, 0xFF14B8A6);
                px(c, iox, ioy, iu, 2, 2, 4, 4, 0xFF2DD4BF);
                px(c, iox, ioy, iu, 3, 3, 2, 2, 0xFF042F2E);
                px(c, iox, ioy, iu, 2, 2, 1, 1, 0xFFCCFBF1);
            } else if ("minevex".equals(iconId) || "creeper".equals(iconId)) {
                // Original Minevex Core V emblem matching PC MinecraftIcon.tsx
                px(c, iox, ioy, iu, 0, 0, 8, 8, 0xFF15192B);
                px(c, iox, ioy, iu, 0, 0, 8, 1, 0xFF312E81);
                px(c, iox, ioy, iu, 0, 7, 8, 1, 0xFF312E81);
                px(c, iox, ioy, iu, 1, 1, 1, 3, 0xFFA78BFA);
                px(c, iox, ioy, iu, 6, 1, 1, 3, 0xFFA78BFA);
                px(c, iox, ioy, iu, 2, 3, 1, 2, 0xFF8B5CF6);
                px(c, iox, ioy, iu, 5, 3, 1, 2, 0xFF8B5CF6);
                px(c, iox, ioy, iu, 3, 5, 2, 2, 0xFF38BDF8);
                px(c, iox, ioy, iu, 3, 1, 2, 1, 0xFFE0E7FF);
            } else if ("command".equals(iconId)) {
                px(c, iox, ioy, iu, 0, 0, 8, 8, 0xFFC27849);
                px(c, iox, ioy, iu, 1, 1, 6, 6, 0xFFA15D35);
                px(c, iox, ioy, iu, 2, 2, 4, 4, 0xFF1E293B);
                px(c, iox, ioy, iu, 3, 2, 2, 1, 0xFF38BDF8);
                px(c, iox, ioy, iu, 2, 3, 1, 2, 0xFF22C55E);
                px(c, iox, ioy, iu, 5, 3, 1, 2, 0xFFEF4444);
                px(c, iox, ioy, iu, 3, 5, 2, 1, 0xFFFACC15);
            } else if ("redstone".equals(iconId)) {
                px(c, iox, ioy, iu, 0, 0, 8, 8, 0xFF991B1B);
                px(c, iox, ioy, iu, 1, 1, 6, 6, 0xFFDC2626);
                px(c, iox, ioy, iu, 2, 2, 2, 2, 0xFFF87171);
                px(c, iox, ioy, iu, 5, 4, 2, 2, 0xFFEF4444);
                px(c, iox, ioy, iu, 1, 5, 2, 2, 0xFFB91C1C);
            } else if ("tnt".equals(iconId)) {
                px(c, iox, ioy, iu, 0, 0, 8, 8, 0xFFDC2626);
                px(c, iox, ioy, iu, 0, 2, 8, 4, 0xFFF8FAFC);
                px(c, iox, ioy, iu, 1, 3, 1, 2, 0xFF0F172A);
                px(c, iox, ioy, iu, 3, 3, 2, 2, 0xFF0F172A);
                px(c, iox, ioy, iu, 6, 3, 1, 2, 0xFF0F172A);
                px(c, iox, ioy, iu, 0, 0, 2, 2, 0xFFB91C1C);
                px(c, iox, ioy, iu, 6, 6, 2, 2, 0xFFB91C1C);
            } else if ("star".equals(iconId)) {
                px(c, iox, ioy, iu, 3, 0, 2, 8, 0xFFE0E7FF);
                px(c, iox, ioy, iu, 0, 3, 8, 2, 0xFFE0E7FF);
                px(c, iox, ioy, iu, 2, 2, 4, 4, 0xFFC4B5FD);
                px(c, iox, ioy, iu, 3, 3, 2, 2, 0xFFFFFFFF);
            } else {
                // Classic Grass Block
                px(c, iox, ioy, iu, 0, 0, 8, 8, 0xFF7C4D2B);
                px(c, iox, ioy, iu, 1, 4, 2, 2, 0xFF6B3F21);
                px(c, iox, ioy, iu, 5, 5, 2, 2, 0xFF5D361B);
                px(c, iox, ioy, iu, 0, 0, 8, 2, 0xFF4ADE80);
                px(c, iox, ioy, iu, 0, 2, 2, 1, 0xFF22C55E);
                px(c, iox, ioy, iu, 3, 2, 2, 2, 0xFF22C55E);
                px(c, iox, ioy, iu, 6, 2, 2, 1, 0xFF16A34A);
            }
        }
    }
}
