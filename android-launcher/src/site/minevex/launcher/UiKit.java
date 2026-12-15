package site.minevex.launcher;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Shared visual language for the Minevex launcher.
 *
 * The tokens below match the PC client palette: obsidian base, slate hairline
 * borders, violet accent and the same muted text hierarchy.
 */
public final class UiKit {
    // Surfaces and borders. Monochrome obsidian-zinc palette matching PC client.
    public static final int BG_BASE = 0xFF09090B;
    public static final int BG_SURFACE = 0xFF111114;
    public static final int BG_CARD = 0xFF161619;
    public static final int BG_ELEVATED = 0xFF222226;
    public static final int BORDER = 0xFF27272A;
    public static final int BORDER_HOVER = 0xFF3F3F46;
    public static final int BORDER_BRIGHT = 0xFF52525B;

    // Signature Minevex purple accent paired with monochrome surfaces.
    public static final int ACCENT = 0xFF8B5CF6;
    public static final int ACCENT_HOVER = 0xFF7C3AED;
    public static final int ACCENT_LIGHT = 0xFFA78BFA;
    public static final int ACCENT_SOFT = 0xFFC4B5FD;
    public static final int ACCENT_TINT = 0x338B5CF6;
    public static final int ACCENT_WASH = 0x1A8B5CF6;
    public static final int PILL_TRACK_OFF = 0x24FFFFFF;

    // Text hierarchy.
    public static final int TEXT = 0xFFFAFAFA;
    public static final int TEXT_SECONDARY = 0xFFE4E4E7;
    public static final int TEXT_TERTIARY = 0xFFD4D4D8;
    public static final int MUTED = 0xFFA1A1AA;
    public static final int MUTED_LOW = 0xFF888891;
    public static final int DIM = 0xFF71717A;
    public static final int GREEN = 0xFF22C55E;
    public static final int DANGER = 0xFFFB7185;

    // PC rounded-2xl (16px) cards, rounded-xl (12px) panels/buttons, rounded-lg (8px) chips.
    public static final float RADIUS_CARD_DP = 14f;
    public static final float RADIUS_PANEL_DP = 10f;
    public static final float RADIUS_CHIP_DP = 8f;
    public static final float RADIUS_PILL_DP = 999f;
    public static final int HAIRLINE_PX = 1;
    public static final int TOGGLE_DURATION_MS = 150;
    public static final String TOGGLE_TAG = "mvx_pill_toggle";

    // PC text-[10/11px], text-xs (12px), text-sm (14px), text-lg (18px).
    public static final float TEXT_MICRO_SP = 10f;
    public static final float TEXT_CAPTION_SP = 11f;
    public static final float TEXT_BODY_SP = 12f;
    public static final float TEXT_SUBTITLE_SP = 14f;
    public static final float TEXT_TITLE_SP = 16f;
    public static final float TEXT_HEADING_SP = 18f;

    // PC px-5 py-4 cards and space-y-2.5 sections, in density-friendly dp.
    public static final float CARD_PAD_H_DP = 16f;
    public static final float CARD_PAD_V_DP = 12f;
    public static final float SECTION_GAP_DP = 10f;

    private UiKit() {}

    public static int dp(Context ctx, float value) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, value, ctx.getResources().getDisplayMetrics()
        ));
    }

    /** Rounded shape with a true 1px hairline border, matching PC CSS borders. */
    public static GradientDrawable rounded(Context ctx, int fillColor, int strokeColor, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(ctx, radiusDp));
        if (strokeColor != 0) {
            gd.setStroke(HAIRLINE_PX, strokeColor);
        }
        return gd;
    }

    /** Variant for cases that intentionally need a thicker stroke (for example custom controls). */
    public static GradientDrawable roundedStroke(Context ctx, int fillColor, int strokeColor, float radiusDp, float strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(dp(ctx, radiusDp));
        if (strokeColor != 0 && strokeDp > 0) {
            gd.setStroke(Math.max(HAIRLINE_PX, dp(ctx, strokeDp)), strokeColor);
        }
        return gd;
    }

    /** mvx-card: #151C2E surface, #243047 hairline, rounded-2xl. */
    public static GradientDrawable cardBg(Context ctx) {
        return rounded(ctx, BG_CARD, BORDER, RADIUS_CARD_DP);
    }

    /** PC .mvx-card glass: #141417 at 90% alpha, white/9% hairline, rounded-2xl.
     *  Android has no backdrop-blur for plain views, so the translucent fill over
     *  the launcher background is the closest stable equivalent (no extra layer). */
    public static GradientDrawable glassCardBg(Context ctx) {
        return rounded(ctx, 0xE6141417, 0x17FFFFFF, 16f);
    }

    /** PC pet name input: #0E0E11 fill, white/8% hairline, rounded-lg. */
    public static GradientDrawable petInputBg(Context ctx) {
        return rounded(ctx, 0xFF0E0E11, 0x14FFFFFF, 8f);
    }

    /** mvx-panel / mvx-input: #101827 surface, #243047 hairline, rounded-xl. */
    public static GradientDrawable surfaceBg(Context ctx) {
        return rounded(ctx, BG_SURFACE, BORDER, RADIUS_PANEL_DP);
    }

    public static GradientDrawable panelBg(Context ctx) {
        return surfaceBg(ctx);
    }

    public static GradientDrawable elevatedBg(Context ctx) {
        return rounded(ctx, BG_ELEVATED, BORDER, RADIUS_CHIP_DP);
    }

    public static GradientDrawable chipBg(Context ctx) {
        return rounded(ctx, BG_SURFACE, BORDER_HOVER, RADIUS_CHIP_DP);
    }

    /** Primary button: Minevex signature violet accent gradient, rounded-xl, matching PC. */
    public static GradientDrawable accentBtnBg(Context ctx) {
        GradientDrawable gd = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[] { 0xFF8B5CF6, 0xFF7C3AED }
        );
        gd.setCornerRadius(dp(ctx, RADIUS_PANEL_DP));
        gd.setStroke(HAIRLINE_PX, 0x44FFFFFF);
        return gd;
    }

    /** Primary button text color (crisp white on Minevex purple). */
    public static final int ON_ACCENT = 0xFFFAFAFA;

    private static volatile android.graphics.Typeface sMinevexFont;
    private static volatile android.graphics.Typeface sMinevexBoldFont;
    private static volatile boolean sMinevexFontLoaded;

    /** Loads the bundled MinevexClient-Regular.ttf font from assets/fonts/. */
    public static android.graphics.Typeface minevexFont(Context ctx, boolean bold) {
        if (!sMinevexFontLoaded && ctx != null) {
            sMinevexFontLoaded = true;
            try {
                sMinevexFont = android.graphics.Typeface.createFromAsset(ctx.getAssets(), "fonts/MinevexClient-Regular.ttf");
                sMinevexBoldFont = android.graphics.Typeface.create(sMinevexFont, android.graphics.Typeface.BOLD);
            } catch (Throwable ignored) {
                sMinevexFont = null;
                sMinevexBoldFont = null;
            }
        }
        if (bold) return sMinevexBoldFont != null ? sMinevexBoldFont : android.graphics.Typeface.DEFAULT_BOLD;
        return sMinevexFont != null ? sMinevexFont : android.graphics.Typeface.DEFAULT;
    }

    /** mvx-btn-ghost: #1C253B fill, #243047 hairline, rounded-xl. */
    public static GradientDrawable ghostBtnBg(Context ctx) {
        return rounded(ctx, BG_ELEVATED, BORDER, RADIUS_PANEL_DP);
    }

    public static GradientDrawable inputBg(Context ctx) {
        return rounded(ctx, BG_BASE, BORDER, RADIUS_PANEL_DP);
    }

    /** Standard text factory so every construction site uses crisp sans-serif hierarchy. */
    public static TextView text(Context ctx, String value, float sp, int color, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(value);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return tv;
    }

    /** Uppercase 11px section heading with the PC 0.14em tracking. */
    public static TextView sectionLabel(Context ctx, String value) {
        TextView tv = text(ctx, value.toUpperCase(Locale.US), TEXT_CAPTION_SP, DIM, true);
        tv.setLetterSpacing(0.14f);
        return tv;
    }

    /** Style an existing TextView as an uppercase section label. */
    public static void styleSectionLabel(TextView tv) {
        tv.setText(tv.getText().toString().toUpperCase(Locale.US));
        tv.setTextSize(TEXT_CAPTION_SP);
        tv.setTextColor(DIM);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setLetterSpacing(0.14f);
    }

    /** Apply the PC card treatment to an existing view without rebuilding it. */
    public static void applyCardStyle(View v) {
        v.setBackground(cardBg(v.getContext()));
    }

    /** PC primary / ghost button treatment for existing TextViews. */
    public static void applyButtonStyle(TextView tv, boolean primary) {
        Context ctx = tv.getContext();
        tv.setTextSize(9.5f);
        tv.setTextColor(primary ? ON_ACCENT : TEXT_SECONDARY);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(primary ? accentBtnBg(ctx) : ghostBtnBg(ctx));
        tv.setPadding(dp(ctx, 8), dp(ctx, 4), dp(ctx, 8), dp(ctx, 4));
        attachSpringTouch(tv);
    }

    /** Selected segment uses a violet wash; idle segments stay on the ghost surface. */
    public static void applySegmentStyle(TextView tv, boolean selected) {
        Context ctx = tv.getContext();
        tv.setTextSize(9.8f);
        tv.setTextColor(selected ? TEXT : MUTED);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setBackground(selected ? rounded(ctx, ACCENT_TINT, ACCENT, RADIUS_CHIP_DP)
            : rounded(ctx, BG_SURFACE, BORDER, RADIUS_CHIP_DP));
    }

    /** A full PC settings row: card surface, label/subtitle and a pill toggle. */
    public static LinearLayout toggleRow(Context ctx, String label, String subtitle, boolean checked,
                                         PillToggleView.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(cardBg(ctx));
        int padH = dp(ctx, CARD_PAD_H_DP);
        row.setPadding(padH, dp(ctx, CARD_PAD_V_DP), padH, dp(ctx, CARD_PAD_V_DP));

        LinearLayout copy = new LinearLayout(ctx);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.addView(text(ctx, label, TEXT_SUBTITLE_SP, TEXT, true),
            new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        if (subtitle != null && !subtitle.isEmpty()) {
            copy.addView(text(ctx, subtitle, TEXT_BODY_SP, MUTED_LOW, false),
                new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        row.addView(copy, new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        PillToggleView toggle = new PillToggleView(ctx, checked);
        toggle.setTag(TOGGLE_TAG);
        if (listener != null) toggle.setOnCheckedChangeListener(listener);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
            dp(ctx, PillToggleView.TRACK_WIDTH_DP), dp(ctx, PillToggleView.TRACK_HEIGHT_DP));
        tp.leftMargin = dp(ctx, 12);
        row.addView(toggle, tp);
        return row;
    }

    /** Compact inline variant for dense settings panels such as the control editor. */
    public static LinearLayout toggleLine(Context ctx, String label, boolean checked,
                                          View.OnClickListener click) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 4), dp(ctx, 8), dp(ctx, 4), dp(ctx, 8));
        row.addView(text(ctx, label, TEXT_BODY_SP, MUTED, false),
            new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        PillToggleView toggle = new PillToggleView(ctx, checked);
        toggle.setTag(TOGGLE_TAG);
        if (click != null) toggle.setOnClickListener(click);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
            dp(ctx, PillToggleView.TRACK_WIDTH_DP), dp(ctx, PillToggleView.TRACK_HEIGHT_DP));
        tp.leftMargin = dp(ctx, 10);
        row.addView(toggle, tp);
        return row;
    }

    /** Update a row built by toggleRow/toggleLine without animating on refresh. */
    public static void setToggleLineChecked(View row, boolean checked) {
        if (row == null) return;
        PillToggleView toggle = (PillToggleView) row.findViewWithTag(TOGGLE_TAG);
        if (toggle != null) toggle.setChecked(checked, false);
    }

    public static void attachSpringTouch(View v) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnTouchListener(new SpringTouchListener());
    }

    public static void animatePageIn(View v) {
        v.setAlpha(0f);
        v.setTranslationX(dp(v.getContext(), 14));
        v.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(210)
            .setInterpolator(new DecelerateInterpolator(2.0f))
            .start();
    }

    /**
     * PC PillToggle port: 44x24dp track, 20dp thumb, violet when on,
     * white/14% track and slate thumb when off, 150ms ease.
     */
    public static final class PillToggleView extends View {
        public static final float TRACK_WIDTH_DP = 44f;
        public static final float TRACK_HEIGHT_DP = 24f;

        public interface OnCheckedChangeListener {
            void onCheckedChanged(PillToggleView view, boolean checked);
        }

        private final ArgbEvaluator evaluator = new ArgbEvaluator();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private boolean checked;
        private float progress;
        private boolean pressed;
        private int widthPx;
        private int heightPx;
        private int thumbSizePx;
        private int thumbInsetPx;
        private int trackRadiusPx;
        private int thumbRadiusPx;
        private ValueAnimator animator;
        private OnCheckedChangeListener listener;
        private int trackOnColor = ACCENT;
        private int trackOffColor = PILL_TRACK_OFF;

        /** Per-instance track tint (e.g. green for mod enable toggles, PC parity). */
        public void setTrackColors(int onColor, int offColor) {
            this.trackOnColor = onColor;
            this.trackOffColor = offColor;
            invalidate();
        }

        public PillToggleView(Context ctx) {
            this(ctx, false);
        }

        public PillToggleView(Context ctx, boolean checked) {
            super(ctx);
            setClickable(true);
            this.checked = checked;
            this.progress = checked ? 1f : 0f;
            widthPx = dp(ctx, TRACK_WIDTH_DP);
            heightPx = dp(ctx, TRACK_HEIGHT_DP);
            thumbSizePx = dp(ctx, 20f);
            thumbInsetPx = dp(ctx, 2f);
            trackRadiusPx = dp(ctx, 12f);
            thumbRadiusPx = dp(ctx, 10f);
        }

        public void setOnCheckedChangeListener(OnCheckedChangeListener listener) {
            this.listener = listener;
        }

        public boolean isChecked() {
            return checked;
        }

        public void setChecked(boolean value) {
            setChecked(value, true);
        }

        public void setChecked(boolean value, boolean animate) {
            if (checked == value && animator == null) return;
            checked = value;
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            final float target = value ? 1f : 0f;
            if (!animate) {
                progress = target;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(progress, target);
            animator.setDuration(TOGGLE_DURATION_MS);
            animator.setInterpolator(new DecelerateInterpolator(2f));
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator animation) {
                    progress = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            animator.start();
        }

        public void toggle() {
            setChecked(!checked, true);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(
                resolveSize(Math.max(widthPx, getSuggestedMinimumWidth()), widthSpec),
                resolveSize(Math.max(heightPx, getSuggestedMinimumHeight()), heightSpec));
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth() > 0 ? getWidth() : widthPx;
            float h = getHeight() > 0 ? getHeight() : heightPx;
            float r = h * 0.5f;
            float inset = Math.max(2f, h * 0.13f);
            float ts = Math.max(4f, h - 2f * inset);
            float tr = ts * 0.5f;

            int track = (Integer) evaluator.evaluate(progress, trackOffColor, trackOnColor);
            paint.setColor(track);
            rect.set(0f, 0f, w, h);
            c.drawRoundRect(rect, r, r, paint);

            if (pressed) {
                paint.setColor(0x14FFFFFF);
                c.drawRoundRect(rect, r, r, paint);
            }

            int thumbColor = (Integer) evaluator.evaluate(progress, MUTED, TEXT);
            paint.setColor(thumbColor);
            float x = inset + (w - ts - 2f * inset) * progress;
            rect.set(x, inset, x + ts, inset + ts);
            c.drawRoundRect(rect, tr, tr, paint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                pressed = true;
                invalidate();
                return true;
            }
            if (action == MotionEvent.ACTION_UP) {
                pressed = false;
                performClick();
                invalidate();
                return true;
            }
            if (action == MotionEvent.ACTION_CANCEL) {
                pressed = false;
                invalidate();
                return true;
            }
            return super.onTouchEvent(event);
        }

        @Override public boolean performClick() {
            toggle();
            if (listener != null) listener.onCheckedChanged(this, checked);
            return super.performClick();
        }
    }

    public static final class SpringTouchListener implements View.OnTouchListener {
        @Override
        public boolean onTouch(View v, MotionEvent event) {
            // No scale animation. It adds visible lag on low-end devices and can make a
            // quick tap feel like it was missed. Click handling stays with the view.
            return false;
        }
    }

    public static final class VectorIconView extends View {
        private String iconName;
        private int strokeColor;
        private final Paint paint;
        private final Path path;
        private final RectF rect;

        public VectorIconView(Context ctx, String iconName, int color) {
            super(ctx);
            this.iconName = iconName;
            this.strokeColor = color;
            this.paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            this.paint.setStrokeJoin(Paint.Join.ROUND);
            this.path = new Path();
            this.rect = new RectF();
        }

        public void setIconColor(int color) {
            this.strokeColor = color;
            invalidate();
        }

        public void setIcon(String iconName) {
            this.iconName = iconName != null ? iconName : "";
            invalidate();
        }

        public void setStrokeColor(int color) {
            this.strokeColor = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth();
            float h = getHeight();
            float s = Math.min(w, h);
            float ox = (w - s) * 0.5f;
            float oy = (h - s) * 0.5f;
            float u = s / 24f;

            paint.setColor(strokeColor);
            paint.setStrokeWidth(Math.max(1.8f, 1.9f * u));
            paint.setStyle(Paint.Style.STROKE);
            path.reset();

            if ("home".equals(iconName)) {
                path.moveTo(ox + 3 * u, oy + 10.5f * u);
                path.lineTo(ox + 12 * u, oy + 3 * u);
                path.lineTo(ox + 21 * u, oy + 10.5f * u);
                path.moveTo(ox + 5.5f * u, oy + 9.5f * u);
                path.lineTo(ox + 5.5f * u, oy + 20 * u);
                path.lineTo(ox + 18.5f * u, oy + 20 * u);
                path.lineTo(ox + 18.5f * u, oy + 9.5f * u);
                c.drawPath(path, paint);
            } else if ("search".equals(iconName)) {
                // Clean Lucide-style magnifying glass icon
                c.drawCircle(ox + 10.5f * u, oy + 10.5f * u, 6.5f * u, paint);
                c.drawLine(ox + 15.2f * u, oy + 15.2f * u, ox + 20.0f * u, oy + 20.0f * u, paint);
            } else if ("layers".equals(iconName)) {
                path.moveTo(ox + 12 * u, oy + 3 * u);
                path.lineTo(ox + 21 * u, oy + 7.5f * u);
                path.lineTo(ox + 12 * u, oy + 12 * u);
                path.lineTo(ox + 3 * u, oy + 7.5f * u);
                path.close();
                path.moveTo(ox + 3 * u, oy + 12.5f * u);
                path.lineTo(ox + 12 * u, oy + 17 * u);
                path.lineTo(ox + 21 * u, oy + 12.5f * u);
                path.moveTo(ox + 3 * u, oy + 16.5f * u);
                path.lineTo(ox + 12 * u, oy + 21 * u);
                path.lineTo(ox + 21 * u, oy + 16.5f * u);
                c.drawPath(path, paint);
            } else if ("blocks".equals(iconName)) {
                rect.set(ox + 3 * u, oy + 3 * u, ox + 10.5f * u, oy + 10.5f * u);
                c.drawRoundRect(rect, 2 * u, 2 * u, paint);
                rect.set(ox + 13.5f * u, oy + 3 * u, ox + 21 * u, oy + 10.5f * u);
                c.drawRoundRect(rect, 2 * u, 2 * u, paint);
                rect.set(ox + 3 * u, oy + 13.5f * u, ox + 10.5f * u, oy + 21 * u);
                c.drawRoundRect(rect, 2 * u, 2 * u, paint);
                rect.set(ox + 13.5f * u, oy + 13.5f * u, ox + 21 * u, oy + 21 * u);
                c.drawRoundRect(rect, 2 * u, 2 * u, paint);
            } else if ("sliders".equals(iconName)) {
                c.drawLine(ox + 4 * u, oy + 7 * u, ox + 20 * u, oy + 7 * u, paint);
                c.drawLine(ox + 4 * u, oy + 12 * u, ox + 20 * u, oy + 12 * u, paint);
                c.drawLine(ox + 4 * u, oy + 17 * u, ox + 20 * u, oy + 17 * u, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(ox + 9 * u, oy + 7 * u, 2.2f * u, paint);
                c.drawCircle(ox + 15 * u, oy + 12 * u, 2.2f * u, paint);
                c.drawCircle(ox + 10 * u, oy + 17 * u, 2.2f * u, paint);
            } else if ("refresh".equals(iconName)) {
                // Exact Lucide RefreshCw geometry: balanced upper & lower clockwise arcs with crisp L-arrowheads
                rect.set(ox + 3.5f * u, oy + 3.5f * u, ox + 20.5f * u, oy + 20.5f * u);
                c.drawArc(rect, 200, 145, false, paint);
                path.moveTo(ox + 20.5f * u, oy + 4.5f * u);
                path.lineTo(ox + 20.5f * u, oy + 9.2f * u);
                path.lineTo(ox + 15.8f * u, oy + 9.2f * u);
                c.drawPath(path, paint);
                path.reset();
                c.drawArc(rect, 20, 145, false, paint);
                path.moveTo(ox + 3.5f * u, oy + 19.5f * u);
                path.lineTo(ox + 3.5f * u, oy + 14.8f * u);
                path.lineTo(ox + 8.2f * u, oy + 14.8f * u);
                c.drawPath(path, paint);
            } else if ("check".equals(iconName)) {
                // Exact Lucide Check geometry (replaces AI-looking raw Unicode ✓ text)
                path.moveTo(ox + 4.5f * u, oy + 12.5f * u);
                path.lineTo(ox + 9.5f * u, oy + 17.5f * u);
                path.lineTo(ox + 19.5f * u, oy + 6.5f * u);
                c.drawPath(path, paint);
            } else if ("shirt".equals(iconName)) {
                // Exact Lucide Shirt geometry (matches PC 3D Skins icon)
                path.moveTo(ox + 8.5f * u, oy + 4 * u);
                path.lineTo(ox + 4 * u, oy + 6 * u);
                path.lineTo(ox + 2.5f * u, oy + 11 * u);
                path.lineTo(ox + 6 * u, oy + 12 * u);
                path.lineTo(ox + 6 * u, oy + 20 * u);
                path.lineTo(ox + 18 * u, oy + 20 * u);
                path.lineTo(ox + 18 * u, oy + 12 * u);
                path.lineTo(ox + 21.5f * u, oy + 11 * u);
                path.lineTo(ox + 20 * u, oy + 6 * u);
                path.lineTo(ox + 15.5f * u, oy + 4 * u);
                path.quadTo(ox + 12 * u, oy + 7.2f * u, ox + 8.5f * u, oy + 4 * u);
                c.drawPath(path, paint);
            } else if ("folder_input".equals(iconName)) {
                // Exact Lucide FolderInput geometry (matches PC Import Hub icon)
                path.moveTo(ox + 3 * u, oy + 9.5f * u);
                path.lineTo(ox + 3 * u, oy + 6 * u);
                path.lineTo(ox + 9.5f * u, oy + 6 * u);
                path.lineTo(ox + 11.5f * u, oy + 8.5f * u);
                path.lineTo(ox + 21 * u, oy + 8.5f * u);
                path.lineTo(ox + 21 * u, oy + 19 * u);
                path.lineTo(ox + 3 * u, oy + 19 * u);
                path.lineTo(ox + 3 * u, oy + 16.5f * u);
                c.drawPath(path, paint);
                path.reset();
                c.drawLine(ox + 2.5f * u, oy + 13 * u, ox + 12.5f * u, oy + 13 * u, paint);
                path.moveTo(ox + 9.5f * u, oy + 10 * u);
                path.lineTo(ox + 12.5f * u, oy + 13 * u);
                path.lineTo(ox + 9.5f * u, oy + 16 * u);
                c.drawPath(path, paint);
            } else if ("users".equals(iconName)) {
                // Exact Lucide Users geometry (matches PC Accounts icon)
                c.drawCircle(ox + 9.2f * u, oy + 8 * u, 3.2f * u, paint);
                rect.set(ox + 3 * u, oy + 14.5f * u, ox + 15.4f * u, oy + 23 * u);
                c.drawArc(rect, 185, 170, false, paint);
                c.drawCircle(ox + 16.2f * u, oy + 8.8f * u, 2.5f * u, paint);
                rect.set(ox + 12.8f * u, oy + 15 * u, ox + 21.5f * u, oy + 22.5f * u);
                c.drawArc(rect, 270, 85, false, paint);
            } else if ("cosmetics_blocked".equals(iconName)) {
                // Crisp Lucide Store (shop storefront) icon + rose circle-slash (⊘) Coming Soon overlay (matches PC!)
                // Storefront awning roof
                path.moveTo(ox + 3.2f * u, oy + 9.2f * u);
                path.lineTo(ox + 5.0f * u, oy + 4.2f * u);
                path.lineTo(ox + 17.8f * u, oy + 4.2f * u);
                path.lineTo(ox + 19.6f * u, oy + 9.2f * u);
                path.close();
                c.drawPath(path, paint);
                // Storefront walls & base
                c.drawLine(ox + 4.8f * u, oy + 9.5f * u, ox + 4.8f * u, oy + 19.2f * u, paint);
                c.drawLine(ox + 18.0f * u, oy + 9.5f * u, ox + 18.0f * u, oy + 14.0f * u, paint);
                c.drawLine(ox + 3.6f * u, oy + 19.2f * u, ox + 13.5f * u, oy + 19.2f * u, paint);
                // Shop doorway
                rect.set(ox + 8.6f * u, oy + 13.2f * u, ox + 13.0f * u, oy + 19.2f * u);
                c.drawRect(rect, paint);
                // Solid dark badge backing + crisp rose circle-block (⊘) in bottom-right corner
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFF09090B);
                c.drawCircle(ox + 17.8f * u, oy + 17.8f * u, 5.2f * u, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(0xFFF43F5E);
                paint.setStrokeWidth(Math.max(1.5f, 1.7f * u));
                c.drawCircle(ox + 17.8f * u, oy + 17.8f * u, 4.1f * u, paint);
                c.drawLine(ox + 15.0f * u, oy + 15.0f * u, ox + 20.6f * u, oy + 20.6f * u, paint);
                paint.setColor(strokeColor);
                paint.setStrokeWidth(Math.max(1.8f, 1.9f * u));
            } else if ("play".equals(iconName)) {
                paint.setStyle(Paint.Style.FILL);
                path.moveTo(ox + 6.5f * u, oy + 4.5f * u);
                path.lineTo(ox + 19.5f * u, oy + 12 * u);
                path.lineTo(ox + 6.5f * u, oy + 19.5f * u);
                path.close();
                c.drawPath(path, paint);
            } else if ("play_outline".equals(iconName)) {
                path.moveTo(ox + 6.5f * u, oy + 4.5f * u);
                path.lineTo(ox + 19.5f * u, oy + 12 * u);
                path.lineTo(ox + 6.5f * u, oy + 19.5f * u);
                path.close();
                c.drawPath(path, paint);
            } else if ("terminal".equals(iconName)) {
                path.moveTo(ox + 4.5f * u, oy + 7.5f * u);
                path.lineTo(ox + 10.5f * u, oy + 12.5f * u);
                path.lineTo(ox + 4.5f * u, oy + 17.5f * u);
                c.drawPath(path, paint);
                c.drawLine(ox + 12.5f * u, oy + 17.5f * u, ox + 20 * u, oy + 17.5f * u, paint);
            } else if ("video".equals(iconName)) {
                // Crisp video camera / screen recorder icon matching Console terminal icon
                rect.set(ox + 3.2f * u, oy + 6.5f * u, ox + 15.2f * u, oy + 17.5f * u);
                c.drawRoundRect(rect, 2.2f * u, 2.2f * u, paint);
                path.moveTo(ox + 15.5f * u, oy + 10.2f * u);
                path.lineTo(ox + 20.8f * u, oy + 7.4f * u);
                path.lineTo(ox + 20.8f * u, oy + 16.6f * u);
                path.lineTo(ox + 15.5f * u, oy + 13.8f * u);
                c.drawPath(path, paint);
            } else if ("user".equals(iconName)) {
                c.drawCircle(ox + 12 * u, oy + 8 * u, 3.6f * u, paint);
                rect.set(ox + 5 * u, oy + 14.5f * u, ox + 19 * u, oy + 23 * u);
                c.drawArc(rect, 180, 180, false, paint);
            } else if ("download".equals(iconName)) {
                c.drawLine(ox + 12 * u, oy + 4 * u, ox + 12 * u, oy + 15 * u, paint);
                path.moveTo(ox + 7.5f * u, oy + 11 * u);
                path.lineTo(ox + 12 * u, oy + 15.5f * u);
                path.lineTo(ox + 16.5f * u, oy + 11 * u);
                path.moveTo(ox + 4.5f * u, oy + 19.5f * u);
                path.lineTo(ox + 19.5f * u, oy + 19.5f * u);
                c.drawPath(path, paint);
            } else if ("gauge".equals(iconName)) {
                rect.set(ox + 3.5f * u, oy + 4.5f * u, ox + 20.5f * u, oy + 21.5f * u);
                c.drawArc(rect, 150, 240, false, paint);
                c.drawLine(ox + 12 * u, oy + 13 * u, ox + 16.5f * u, oy + 8.5f * u, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(ox + 12 * u, oy + 13 * u, 1.8f * u, paint);
            } else if ("settings".equals(iconName)) {
                c.drawCircle(ox + 12 * u, oy + 12 * u, 3.0f * u, paint);
                c.drawCircle(ox + 12 * u, oy + 12 * u, 6.4f * u, paint);
                c.drawLine(ox + 12 * u, oy + 2.8f * u, ox + 12 * u, oy + 5.6f * u, paint);
                c.drawLine(ox + 12 * u, oy + 18.4f * u, ox + 12 * u, oy + 21.2f * u, paint);
                c.drawLine(ox + 2.8f * u, oy + 12 * u, ox + 5.6f * u, oy + 12 * u, paint);
                c.drawLine(ox + 18.4f * u, oy + 12 * u, ox + 21.2f * u, oy + 12 * u, paint);
                c.drawLine(ox + 5.5f * u, oy + 5.5f * u, ox + 7.5f * u, oy + 7.5f * u, paint);
                c.drawLine(ox + 16.5f * u, oy + 16.5f * u, ox + 18.5f * u, oy + 18.5f * u, paint);
                c.drawLine(ox + 18.5f * u, oy + 5.5f * u, ox + 16.5f * u, oy + 7.5f * u, paint);
                c.drawLine(ox + 7.5f * u, oy + 16.5f * u, ox + 5.5f * u, oy + 18.5f * u, paint);
            } else if ("fullscreen".equals(iconName)) {
                // Four corner brackets: enter/exit fullscreen.
                path.moveTo(ox + 4 * u, oy + 9 * u);
                path.lineTo(ox + 4 * u, oy + 4 * u);
                path.lineTo(ox + 9 * u, oy + 4 * u);
                path.moveTo(ox + 15 * u, oy + 4 * u);
                path.lineTo(ox + 20 * u, oy + 4 * u);
                path.lineTo(ox + 20 * u, oy + 9 * u);
                path.moveTo(ox + 20 * u, oy + 15 * u);
                path.lineTo(ox + 20 * u, oy + 20 * u);
                path.lineTo(ox + 15 * u, oy + 20 * u);
                path.moveTo(ox + 9 * u, oy + 20 * u);
                path.lineTo(ox + 4 * u, oy + 20 * u);
                path.lineTo(ox + 4 * u, oy + 15 * u);
                c.drawPath(path, paint);
            } else if ("gyro".equals(iconName)) {
                // Balanced dual-ring gyroscope orbital icon with center dot.
                c.drawCircle(ox + 12 * u, oy + 12 * u, 8.2f * u, paint);
                rect.set(ox + 3.8f * u, oy + 8.8f * u, ox + 20.2f * u, oy + 15.2f * u);
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(ox + 12 * u, oy + 12 * u, 1.8f * u, paint);
            } else if ("tune".equals(iconName)) {
                // Three vertical sliders with knobs.
                c.drawLine(ox + 7 * u, oy + 4 * u, ox + 7 * u, oy + 20 * u, paint);
                c.drawLine(ox + 12 * u, oy + 4 * u, ox + 12 * u, oy + 20 * u, paint);
                c.drawLine(ox + 17 * u, oy + 4 * u, ox + 17 * u, oy + 20 * u, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(ox + 7 * u, oy + 9 * u, 2 * u, paint);
                c.drawCircle(ox + 12 * u, oy + 15 * u, 2 * u, paint);
                c.drawCircle(ox + 17 * u, oy + 7 * u, 2 * u, paint);
            } else if ("invert".equals(iconName)) {
                // Two opposing arrows: swap / reverse direction.
                c.drawLine(ox + 4 * u, oy + 9 * u, ox + 18 * u, oy + 9 * u, paint);
                c.drawLine(ox + 20 * u, oy + 15 * u, ox + 6 * u, oy + 15 * u, paint);
                path.moveTo(ox + 15 * u, oy + 6 * u);
                path.lineTo(ox + 19.5f * u, oy + 9 * u);
                path.lineTo(ox + 15 * u, oy + 12 * u);
                path.moveTo(ox + 9 * u, oy + 12 * u);
                path.lineTo(ox + 4.5f * u, oy + 15 * u);
                path.lineTo(ox + 9 * u, oy + 18 * u);
                c.drawPath(path, paint);
            } else if ("folder".equals(iconName)) {
                path.moveTo(ox + 3 * u, oy + 6.5f * u);
                path.lineTo(ox + 9.5f * u, oy + 6.5f * u);
                path.lineTo(ox + 11.5f * u, oy + 9 * u);
                path.lineTo(ox + 21 * u, oy + 9 * u);
                path.lineTo(ox + 21 * u, oy + 19 * u);
                path.lineTo(ox + 3 * u, oy + 19 * u);
                path.close();
                c.drawPath(path, paint);
            } else if ("log".equals(iconName)) {
                rect.set(ox + 4.5f * u, oy + 3 * u, ox + 19.5f * u, oy + 21 * u);
                c.drawRoundRect(rect, 2 * u, 2 * u, paint);
                c.drawLine(ox + 8 * u, oy + 8.5f * u, ox + 16 * u, oy + 8.5f * u, paint);
                c.drawLine(ox + 8 * u, oy + 12.5f * u, ox + 16 * u, oy + 12.5f * u, paint);
                c.drawLine(ox + 8 * u, oy + 16.5f * u, ox + 13 * u, oy + 16.5f * u, paint);
            } else if ("grid".equals(iconName)) {
                rect.set(ox + 3.5f * u, oy + 3.5f * u, ox + 20.5f * u, oy + 20.5f * u);
                c.drawRoundRect(rect, 2 * u, 2 * u, paint);
                c.drawLine(ox + 9.2f * u, oy + 3.5f * u, ox + 9.2f * u, oy + 20.5f * u, paint);
                c.drawLine(ox + 14.8f * u, oy + 3.5f * u, ox + 14.8f * u, oy + 20.5f * u, paint);
                c.drawLine(ox + 3.5f * u, oy + 9.2f * u, ox + 20.5f * u, oy + 9.2f * u, paint);
                c.drawLine(ox + 3.5f * u, oy + 14.8f * u, ox + 20.5f * u, oy + 14.8f * u, paint);
            } else if ("magnet".equals(iconName)) {
                path.moveTo(ox + 6 * u, oy + 4 * u);
                path.lineTo(ox + 6 * u, oy + 13 * u);
                rect.set(ox + 6 * u, oy + 7 * u, ox + 18 * u, oy + 19 * u);
                path.arcTo(rect, 180, -180, false);
                path.lineTo(ox + 18 * u, oy + 4 * u);
                c.drawPath(path, paint);
                c.drawLine(ox + 4.5f * u, oy + 8 * u, ox + 7.5f * u, oy + 8 * u, paint);
                c.drawLine(ox + 16.5f * u, oy + 8 * u, ox + 19.5f * u, oy + 8 * u, paint);
            } else if ("save".equals(iconName)) {
                path.moveTo(ox + 5 * u, oy + 3.5f * u);
                path.lineTo(ox + 16.5f * u, oy + 3.5f * u);
                path.lineTo(ox + 20.5f * u, oy + 7.5f * u);
                path.lineTo(ox + 20.5f * u, oy + 20.5f * u);
                path.lineTo(ox + 3.5f * u, oy + 20.5f * u);
                path.lineTo(ox + 3.5f * u, oy + 3.5f * u);
                path.close();
                c.drawPath(path, paint);
                rect.set(ox + 7 * u, oy + 13 * u, ox + 17 * u, oy + 20.5f * u);
                c.drawRect(rect, paint);
                rect.set(ox + 7 * u, oy + 3.5f * u, ox + 14.5f * u, oy + 8.5f * u);
                c.drawRect(rect, paint);
            } else if ("download".equals(iconName)) {
                c.drawLine(ox + 12 * u, oy + 4.5f * u, ox + 12 * u, oy + 15.5f * u, paint);
                path.moveTo(ox + 7.5f * u, oy + 11 * u);
                path.lineTo(ox + 12 * u, oy + 15.5f * u);
                path.lineTo(ox + 16.5f * u, oy + 11 * u);
                path.moveTo(ox + 4.5f * u, oy + 19.5f * u);
                path.lineTo(ox + 19.5f * u, oy + 19.5f * u);
                c.drawPath(path, paint);
            } else if ("upload".equals(iconName)) {
                c.drawLine(ox + 12 * u, oy + 15.5f * u, ox + 12 * u, oy + 4.5f * u, paint);
                path.moveTo(ox + 7.5f * u, oy + 9 * u);
                path.lineTo(ox + 12 * u, oy + 4.5f * u);
                path.lineTo(ox + 16.5f * u, oy + 9 * u);
                path.moveTo(ox + 4.5f * u, oy + 19.5f * u);
                path.lineTo(ox + 19.5f * u, oy + 19.5f * u);
                c.drawPath(path, paint);
            } else if ("paw".equals(iconName)) {
                // Filled paw print: main pad + four toes (matches the PC PawPrint icon).
                paint.setStyle(Paint.Style.FILL);
                rect.set(ox + 7.5f * u, oy + 12.5f * u, ox + 16.5f * u, oy + 20 * u);
                c.drawOval(rect, paint);
                c.drawCircle(ox + 5 * u, oy + 11 * u, 1.8f * u, paint);
                c.drawCircle(ox + 9 * u, oy + 8 * u, 1.9f * u, paint);
                c.drawCircle(ox + 15 * u, oy + 8 * u, 1.9f * u, paint);
                c.drawCircle(ox + 19 * u, oy + 11 * u, 1.8f * u, paint);
            } else if ("shield".equals(iconName)) {
                path.moveTo(ox + 12 * u, oy + 3 * u);
                path.lineTo(ox + 19.5f * u, oy + 6 * u);
                path.lineTo(ox + 19.5f * u, oy + 12 * u);
                path.quadTo(ox + 19.5f * u, oy + 18 * u, ox + 12 * u, oy + 21 * u);
                path.quadTo(ox + 4.5f * u, oy + 18 * u, ox + 4.5f * u, oy + 12 * u);
                path.lineTo(ox + 4.5f * u, oy + 6 * u);
                path.close();
                c.drawPath(path, paint);
                path.reset();
                path.moveTo(ox + 8.5f * u, oy + 12.2f * u);
                path.lineTo(ox + 11 * u, oy + 14.8f * u);
                path.lineTo(ox + 16 * u, oy + 9.5f * u);
                c.drawPath(path, paint);
            } else if ("plus".equals(iconName)) {
                c.drawLine(ox + 12 * u, oy + 5 * u, ox + 12 * u, oy + 19 * u, paint);
                c.drawLine(ox + 5 * u, oy + 12 * u, ox + 19 * u, oy + 12 * u, paint);
            } else if ("trash".equals(iconName)) {
                c.drawLine(ox + 4.5f * u, oy + 6.5f * u, ox + 19.5f * u, oy + 6.5f * u, paint);
                c.drawLine(ox + 9.5f * u, oy + 4 * u, ox + 14.5f * u, oy + 4 * u, paint);
                rect.set(ox + 6.5f * u, oy + 6.5f * u, ox + 17.5f * u, oy + 20 * u);
                c.drawRoundRect(rect, 1.5f * u, 1.5f * u, paint);
                c.drawLine(ox + 10 * u, oy + 10.5f * u, ox + 10 * u, oy + 16.5f * u, paint);
                c.drawLine(ox + 14 * u, oy + 10.5f * u, ox + 14 * u, oy + 16.5f * u, paint);
            } else if ("copy".equals(iconName)) {
                rect.set(ox + 8.5f * u, oy + 8.5f * u, ox + 19.5f * u, oy + 19.5f * u);
                c.drawRoundRect(rect, 2 * u, 2 * u, paint);
                path.moveTo(ox + 15.5f * u, oy + 8.5f * u);
                path.lineTo(ox + 15.5f * u, oy + 5 * u);
                path.lineTo(ox + 5 * u, oy + 5 * u);
                path.lineTo(ox + 5 * u, oy + 15.5f * u);
                path.lineTo(ox + 8.5f * u, oy + 15.5f * u);
                c.drawPath(path, paint);
            } else if ("cape".equals(iconName)) {
                // Crisp Minecraft cape silhouette icon (collar clasp + flowing cloak + V mark)
                path.moveTo(ox + 7.5f * u, oy + 4 * u);
                path.lineTo(ox + 16.5f * u, oy + 4 * u);
                path.lineTo(ox + 18.5f * u, oy + 20 * u);
                path.lineTo(ox + 5.5f * u, oy + 20 * u);
                path.close();
                c.drawPath(path, paint);
                path.reset();
                path.moveTo(ox + 9.5f * u, oy + 9.5f * u);
                path.lineTo(ox + 12 * u, oy + 14.5f * u);
                path.lineTo(ox + 14.5f * u, oy + 9.5f * u);
                c.drawPath(path, paint);
            } else if ("reset".equals(iconName)) {
                rect.set(ox + 4.5f * u, oy + 4.5f * u, ox + 19.5f * u, oy + 19.5f * u);
                c.drawArc(rect, 150, 270, false, paint);
                path.moveTo(ox + 4.5f * u, oy + 4.5f * u);
                path.lineTo(ox + 4.5f * u, oy + 9.5f * u);
                path.lineTo(ox + 9.5f * u, oy + 9.5f * u);
                c.drawPath(path, paint);
            } else if ("globe".equals(iconName)) {
                // World globe: outer circle + horizontal equator + curved meridians.
                c.drawCircle(ox + 12 * u, oy + 12 * u, 8.5f * u, paint);
                c.drawLine(ox + 3.5f * u, oy + 12 * u, ox + 20.5f * u, oy + 12 * u, paint);
                c.drawLine(ox + 12 * u, oy + 3.5f * u, ox + 12 * u, oy + 20.5f * u, paint);
                rect.set(ox + 7.5f * u, oy + 3.5f * u, ox + 16.5f * u, oy + 20.5f * u);
                c.drawOval(rect, paint);
            } else if ("edit".equals(iconName)) {
                // Crisp diagonal pencil for Edit Keys.
                path.moveTo(ox + 4.5f * u, oy + 19.5f * u);
                path.lineTo(ox + 5.5f * u, oy + 14.5f * u);
                path.lineTo(ox + 16.0f * u, oy + 4.0f * u);
                path.lineTo(ox + 20.0f * u, oy + 8.0f * u);
                path.lineTo(ox + 9.5f * u, oy + 18.5f * u);
                path.close();
                c.drawPath(path, paint);
                c.drawLine(ox + 13.8f * u, oy + 6.2f * u, ox + 17.8f * u, oy + 10.2f * u, paint);
            } else if ("mouse".equals(iconName)) {
                rect.set(ox + 6.5f * u, oy + 3.5f * u, ox + 17.5f * u, oy + 20.5f * u);
                c.drawRoundRect(rect, 5.5f * u, 5.5f * u, paint);
                c.drawLine(ox + 12 * u, oy + 7 * u, ox + 12 * u, oy + 10.5f * u, paint);
            } else if ("joystick".equals(iconName)) {
                // Arcade stick handle + ball + base.
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(ox + 12 * u, oy + 6.5f * u, 2.8f * u, paint);
                paint.setStyle(Paint.Style.STROKE);
                c.drawLine(ox + 12 * u, oy + 9.2f * u, ox + 12 * u, oy + 16.5f * u, paint);
                rect.set(ox + 5.5f * u, oy + 16.5f * u, ox + 18.5f * u, oy + 20 * u);
                c.drawRoundRect(rect, 1.8f * u, 1.8f * u, paint);
            } else if ("keyboard".equals(iconName)) {
                rect.set(ox + 2.8f * u, oy + 6 * u, ox + 21.2f * u, oy + 18 * u);
                c.drawRoundRect(rect, 2 * u, 2 * u, paint);
                c.drawLine(ox + 6 * u, oy + 9.8f * u, ox + 7.5f * u, oy + 9.8f * u, paint);
                c.drawLine(ox + 10.5f * u, oy + 9.8f * u, ox + 12 * u, oy + 9.8f * u, paint);
                c.drawLine(ox + 15 * u, oy + 9.8f * u, ox + 16.5f * u, oy + 9.8f * u, paint);
                c.drawLine(ox + 7 * u, oy + 14.5f * u, ox + 17 * u, oy + 14.5f * u, paint);
            } else if ("eye".equals(iconName) || "eye_off".equals(iconName)) {
                path.moveTo(ox + 3 * u, oy + 12 * u);
                path.quadTo(ox + 12 * u, oy + 4.5f * u, ox + 21 * u, oy + 12 * u);
                path.quadTo(ox + 12 * u, oy + 19.5f * u, ox + 3 * u, oy + 12 * u);
                path.close();
                c.drawPath(path, paint);
                c.drawCircle(ox + 12 * u, oy + 12 * u, 2.8f * u, paint);
                if ("eye_off".equals(iconName)) {
                    c.drawLine(ox + 4 * u, oy + 19 * u, ox + 20 * u, oy + 5 * u, paint);
                }
            } else if ("monitor".equals(iconName)) {
                rect.set(ox + 3.5f * u, oy + 4.5f * u, ox + 20.5f * u, oy + 16 * u);
                c.drawRoundRect(rect, 1.8f * u, 1.8f * u, paint);
                c.drawLine(ox + 12 * u, oy + 16 * u, ox + 12 * u, oy + 19.5f * u, paint);
                c.drawLine(ox + 8 * u, oy + 19.5f * u, ox + 16 * u, oy + 19.5f * u, paint);
            } else if ("chevron_right".equals(iconName) || "chevron_down".equals(iconName)) {
                if ("chevron_right".equals(iconName)) {
                    path.moveTo(ox + 9.5f * u, oy + 6.5f * u);
                    path.lineTo(ox + 15 * u, oy + 12 * u);
                    path.lineTo(ox + 9.5f * u, oy + 17.5f * u);
                } else {
                    path.moveTo(ox + 6.5f * u, oy + 9.5f * u);
                    path.lineTo(ox + 12 * u, oy + 15 * u);
                    path.lineTo(ox + 17.5f * u, oy + 9.5f * u);
                }
                c.drawPath(path, paint);
            } else if ("food".equals(iconName)) {
                // Filled apple with stem + leaf (pet feed action).
                paint.setStyle(Paint.Style.FILL);
                rect.set(ox + 6.5f * u, oy + 8.5f * u, ox + 17.5f * u, oy + 20f * u);
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.STROKE);
                path.reset();
                path.moveTo(ox + 12 * u, oy + 8.5f * u);
                path.quadTo(ox + 12 * u, oy + 4.5f * u, ox + 14.5f * u, oy + 3.5f * u);
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                rect.set(ox + 14.5f * u, oy + 2.5f * u, ox + 19.5f * u, oy + 5.5f * u);
                c.drawOval(rect, paint);
                paint.setStyle(Paint.Style.STROKE);
            } else if ("chat".equals(iconName)) {
                // Speech bubble with tail + typing dots (pet talk action).
                rect.set(ox + 3.5f * u, oy + 5f * u, ox + 20.5f * u, oy + 16f * u);
                c.drawRoundRect(rect, 3.5f * u, 3.5f * u, paint);
                path.reset();
                path.moveTo(ox + 8f * u, oy + 16f * u);
                path.lineTo(ox + 8f * u, oy + 20.5f * u);
                path.lineTo(ox + 12.5f * u, oy + 16f * u);
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(ox + 8 * u, oy + 10.5f * u, 1.3f * u, paint);
                c.drawCircle(ox + 12 * u, oy + 10.5f * u, 1.3f * u, paint);
                c.drawCircle(ox + 16 * u, oy + 10.5f * u, 1.3f * u, paint);
                paint.setStyle(Paint.Style.STROKE);
            } else if ("search".equals(iconName)) {
                // Clean Lucide-style magnifying glass icon
                c.drawCircle(ox + 10.5f * u, oy + 10.5f * u, 6.5f * u, paint);
                c.drawLine(ox + 15.2f * u, oy + 15.2f * u, ox + 20.0f * u, oy + 20.0f * u, paint);
            } else if ("layers".equals(iconName)) {
                path.moveTo(ox + 12 * u, oy + 4 * u);
                path.lineTo(ox + 20 * u, oy + 8.5f * u);
                path.lineTo(ox + 12 * u, oy + 13 * u);
                path.lineTo(ox + 4 * u, oy + 8.5f * u);
                path.close();
                path.moveTo(ox + 4 * u, oy + 12.2f * u);
                path.lineTo(ox + 12 * u, oy + 16.5f * u);
                path.lineTo(ox + 20 * u, oy + 12.2f * u);
                path.moveTo(ox + 4 * u, oy + 16f * u);
                path.lineTo(ox + 12 * u, oy + 20.3f * u);
                path.lineTo(ox + 20 * u, oy + 16f * u);
                c.drawPath(path, paint);
            }
        }
    }
}
