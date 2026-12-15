package site.minevex.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Full 1:1 PC-matched pages for Minevex Launcher Android:
 * - Play & Profiles (PlayPage.tsx parity: aurora card banners, icon-only folder buttons, all 9 visual icon tiles)
 * - PvP HUD Studio (HudEditorPage.tsx parity: interactive draggable HUD viewport + Grid/Snap + Scale/Opacity/Color/Dark Box inspector + 18 modules)
 * - Your Accounts (AccountsPage.tsx parity: saved accounts with trash icon, Microsoft 4-square logo, Offline account + EULA)
 */
final class MobilePcPages {
    private MobilePcPages() {}

    /** Crisp 18dp Canvas chevron for collapsible rows (replaces tiny Unicode glyph). */
    static final class ChevronIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean expanded;

        ChevronIconView(Context ctx, boolean expanded) {
            super(ctx);
            this.expanded = expanded;
            paint.setColor(UiKit.MUTED);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(UiKit.dp(ctx, 1.8f));
        }

        void setExpanded(boolean expanded) {
            this.expanded = expanded;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float dx = Math.min(w, h) * 0.28f;
            float dy = Math.min(w, h) * 0.16f;
            Path p = new Path();
            if (expanded) {
                p.moveTo(cx - dx, cy + dy);
                p.lineTo(cx, cy - dy);
                p.lineTo(cx + dx, cy + dy);
            } else {
                p.moveTo(cx - dx, cy - dy);
                p.lineTo(cx, cy + dy);
                p.lineTo(cx + dx, cy - dy);
            }
            canvas.drawPath(p, paint);
        }
    }

    /** Crisp 4-square Microsoft logo (#F25022, #7FBA00, #00A4EF, #FFB900). */
    static final class MicrosoftLogoView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        MicrosoftLogoView(Context ctx) {
            super(ctx);
            p.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            float ox = (getWidth() - s) * 0.5f;
            float oy = (getHeight() - s) * 0.5f;
            float gap = Math.max(1.5f, s * 0.08f);
            float cell = (s - gap) * 0.5f;
            p.setColor(0xFFF25022);
            c.drawRect(ox, oy, ox + cell, oy + cell, p);
            p.setColor(0xFF7FBA00);
            c.drawRect(ox + cell + gap, oy, ox + s, oy + cell, p);
            p.setColor(0xFF00A4EF);
            c.drawRect(ox, oy + cell + gap, ox + cell, oy + s, p);
            p.setColor(0xFFFFB900);
            c.drawRect(ox + cell + gap, oy + cell + gap, ox + s, oy + s, p);
        }
    }

    /** Real Ely.by emerald-green rounded badge with crisp white geometric E monogram. */
    static final class ElyByLogoView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        private final android.graphics.RectF rect = new android.graphics.RectF();

        ElyByLogoView(Context ctx) {
            super(ctx);
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            if (s <= 0f) return;
            float ox = (getWidth() - s) * 0.5f;
            float oy = (getHeight() - s) * 0.5f;
            float u = s / 24f;

            // Emerald green base & faceted lighter upper highlight matching Ely.by brand mark
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF1F9D55);
            rect.set(ox + 1f * u, oy + 1f * u, ox + 23f * u, oy + 23f * u);
            c.drawRoundRect(rect, 5.5f * u, 5.5f * u, p);

            path.reset();
            path.moveTo(ox + 1f * u, oy + 12f * u);
            path.lineTo(ox + 1f * u, oy + 6.5f * u);
            path.quadTo(ox + 1f * u, oy + 1f * u, ox + 6.5f * u, oy + 1f * u);
            path.lineTo(ox + 17.5f * u, oy + 1f * u);
            path.quadTo(ox + 23f * u, oy + 1f * u, ox + 23f * u, oy + 6.5f * u);
            path.lineTo(ox + 23f * u, oy + 9.5f * u);
            path.close();
            p.setColor(0xFF2ECC71);
            c.drawPath(path, p);

            // Crisp white Ely.by stylized 'E' emblem
            p.setColor(0xFFFFFFFF);
            path.reset();
            // Spine + top wing
            path.moveTo(ox + 6.5f * u, oy + 5.8f * u);
            path.lineTo(ox + 17.8f * u, oy + 5.8f * u);
            path.lineTo(ox + 16.4f * u, oy + 9.2f * u);
            path.lineTo(ox + 10.2f * u, oy + 9.2f * u);
            path.lineTo(ox + 10.2f * u, oy + 10.6f * u);
            path.lineTo(ox + 15.6f * u, oy + 10.6f * u);
            path.lineTo(ox + 14.4f * u, oy + 13.7f * u);
            path.lineTo(ox + 10.2f * u, oy + 13.7f * u);
            path.lineTo(ox + 10.2f * u, oy + 15.0f * u);
            path.lineTo(ox + 17.5f * u, oy + 15.0f * u);
            path.lineTo(ox + 16.1f * u, oy + 18.4f * u);
            path.lineTo(ox + 6.5f * u, oy + 18.4f * u);
            path.close();
            c.drawPath(path, p);
        }
    }

    /** Sleek icon + label pill button matching PC proportions. */
    private static LinearLayout makeIconPillBtn(Context ctx, String iconName, String label, boolean primary, View.OnClickListener click) {
        LinearLayout btn = new LinearLayout(ctx);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(primary ? UiKit.accentBtnBg(ctx) : UiKit.ghostBtnBg(ctx));
        btn.setPadding(UiKit.dp(ctx, 10), UiKit.dp(ctx, 6), UiKit.dp(ctx, 10), UiKit.dp(ctx, 6));
        int fg = primary ? UiKit.ON_ACCENT : UiKit.TEXT;
        if (iconName != null) {
            UiKit.VectorIconView ic = new UiKit.VectorIconView(ctx, iconName, fg);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 13), UiKit.dp(ctx, 13));
            if (label != null && !label.isEmpty()) iLp.rightMargin = UiKit.dp(ctx, 5);
            btn.addView(ic, iLp);
        }
        if (label != null && !label.isEmpty()) {
            btn.addView(UiKit.text(ctx, label, 10f, fg, true));
        }
        UiKit.attachSpringTouch(btn);
        if (click != null) btn.setOnClickListener(click);
        return btn;
    }

    /** Sleek square icon-only button (matches PC folder/trash/reset icon buttons). */
    private static FrameLayout makeSquareIconBtn(Context ctx, String iconName, int iconColor, int bg, int border, int sizeDp, View.OnClickListener click) {
        FrameLayout box = new FrameLayout(ctx);
        box.setBackground(UiKit.rounded(ctx, bg, border, 8));
        UiKit.VectorIconView ic = new UiKit.VectorIconView(ctx, iconName, iconColor);
        int icPx = UiKit.dp(ctx, Math.max(12, sizeDp / 2));
        box.addView(ic, new FrameLayout.LayoutParams(icPx, icPx, Gravity.CENTER));
        UiKit.attachSpringTouch(box);
        if (click != null) box.setOnClickListener(click);
        return box;
    }

    // ==================== 1. PROFILES PAGE (FULL PC PLAYPAGE.TSX PARITY) ====================

    static void populateProfilesPage(final MainActivity act, final FrameLayout host) {
        if (host == null) return;
        host.removeAllViews();

        ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(UiKit.dp(act, 2), UiKit.dp(act, 2), UiKit.dp(act, 2), UiKit.dp(act, 26));
        scroll.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        host.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Header row
        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = UiKit.dp(act, 10);

        LinearLayout titleWrap = new LinearLayout(act);
        titleWrap.setOrientation(LinearLayout.VERTICAL);
        titleWrap.addView(UiKit.text(act, "Play & Profiles", 16.5f, UiKit.TEXT, true));
        titleWrap.addView(UiKit.text(act, "Configure Minecraft 26.3, 1.21.11 & 1.21.1 profiles, mod loaders, and launch directories.", 9.8f, UiKit.MUTED, false));
        head.addView(titleWrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout uploadBtn = makeIconPillBtn(act, "upload", "Upload Profile (.zip)", false, new View.OnClickListener() {
            @Override public void onClick(View v) { act.launchImportProfileZipPicker(); }
        });
        head.addView(uploadBtn);

        LinearLayout newBtn = makeIconPillBtn(act, "plus", "New Profile", true, new View.OnClickListener() {
            @Override public void onClick(View v) { act.showCreateProfileDialog(); }
        });
        LinearLayout.LayoutParams nbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nbLp.leftMargin = UiKit.dp(act, 7);
        head.addView(newBtn, nbLp);
        col.addView(head, hLp);

        // Sort supported profiles (26.3 / 1.21.11) first so disabled legacy ones don't clutter the front!
        final List<LauncherStore.Profile> rawProfiles = act.store.getProfiles();
        final List<LauncherStore.Profile> profiles = new java.util.ArrayList<LauncherStore.Profile>();
        for (int i = 0; i < rawProfiles.size(); i++) {
            if (LauncherStore.isSupportedMcVersion(rawProfiles.get(i).mcVersion)) profiles.add(rawProfiles.get(i));
        }
        for (int i = 0; i < rawProfiles.size(); i++) {
            if (!LauncherStore.isSupportedMcVersion(rawProfiles.get(i).mcVersion)) profiles.add(rawProfiles.get(i));
        }
        final LauncherStore.Profile active = act.store.getActiveProfile();

        HorizontalScrollView cardScroll = new HorizontalScrollView(act);
        cardScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout cardRow = new LinearLayout(act);
        cardRow.setOrientation(LinearLayout.HORIZONTAL);
        cardScroll.addView(cardRow);
        LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        csLp.bottomMargin = UiKit.dp(act, 12);

        for (int i = 0; i < profiles.size(); i++) {
            final LauncherStore.Profile p = profiles.get(i);
            final boolean isSupported = LauncherStore.isSupportedMcVersion(p.mcVersion);
            final boolean isActive = isSupported && p.id.equals(active.id);

            LinearLayout card = new LinearLayout(act);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(UiKit.rounded(act,
                    isActive ? UiKit.BG_ELEVATED : UiKit.BG_CARD,
                    isActive ? UiKit.ACCENT : UiKit.BORDER, 12));
            card.setClipToOutline(true);
            card.setAlpha(isSupported ? 1.0f : 0.48f);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    UiKit.dp(act, 196), ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) cLp.leftMargin = UiKit.dp(act, 9);

            // Real Minecraft Version Artwork Top Banner with rounded pill badges
            FrameLayout banner = new FrameLayout(act);
            ImageView bg = new ImageView(act);
            bg.setImageResource("26.3".equals(p.mcVersion) ? R.drawable.mc_version_26_3
                    : ("1.21.1".equals(p.mcVersion) ? R.drawable.mc_version_1_21_1 : R.drawable.mc_version_1_21_11));
            bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            banner.addView(bg, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            GradientDrawable scrim = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] { 0x4409090B, 0xEE141417 }
            );
            View scrimV = new View(act);
            scrimV.setBackground(scrim);
            banner.addView(scrimV, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            LinearLayout badgeRow = new LinearLayout(act);
            badgeRow.setOrientation(LinearLayout.HORIZONTAL);
            badgeRow.setGravity(Gravity.CENTER_VERTICAL);
            badgeRow.setPadding(UiKit.dp(act, 8), UiKit.dp(act, 7), UiKit.dp(act, 8), UiKit.dp(act, 4));
            String loaderName = "fabric".equals(p.loader) ? "Fabric" : "Vanilla";
            TextView verBadge = UiKit.text(act, loaderName + " " + p.mcVersion, 8.2f, UiKit.TEXT, true);
            verBadge.setBackground(UiKit.rounded(act, 0xCC09090B, 0x33FFFFFF, UiKit.RADIUS_PILL_DP));
            verBadge.setPadding(UiKit.dp(act, 7), UiKit.dp(act, 2), UiKit.dp(act, 7), UiKit.dp(act, 2));
            badgeRow.addView(verBadge);

            if (!isSupported) {
                badgeRow.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
                TextView disBadge = UiKit.text(act, "Disabled · 26.3 / 1.21.11", 7.8f, 0xFFFCA5A5, true);
                disBadge.setBackground(UiKit.rounded(act, 0xCC450A0A, 0x88EF4444, 5));
                disBadge.setPadding(UiKit.dp(act, 5), UiKit.dp(act, 2), UiKit.dp(act, 5), UiKit.dp(act, 2));
                badgeRow.addView(disBadge);
            }
            banner.addView(badgeRow, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
            card.addView(banner, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 48)));

            // Card Body (Icon + Name + RAM/Preset + Compact [▶ Play] + [📁] icon button)
            LinearLayout body = new LinearLayout(act);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 8), UiKit.dp(act, 10), UiKit.dp(act, 10));

            LinearLayout mid = new LinearLayout(act);
            mid.setOrientation(LinearLayout.HORIZONTAL);
            mid.setGravity(Gravity.CENTER_VERTICAL);
            MinecraftIcons.BlockIconView ic = new MinecraftIcons.BlockIconView(act, p.icon);
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(UiKit.dp(act, 24), UiKit.dp(act, 24));
            icLp.rightMargin = UiKit.dp(act, 8);
            mid.addView(ic, icLp);

            LinearLayout meta = new LinearLayout(act);
            meta.setOrientation(LinearLayout.VERTICAL);
            TextView nameTv = UiKit.text(act, p.name, 11.5f, UiKit.TEXT, true);
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            meta.addView(nameTv);
            String subTxt = isSupported
                    ? (String.format(Locale.US, "%.1f GB RAM · %s", act.store.getHeapMb() / 1024f, p.preset))
                    : "Disabled · 26.3 / 1.21.11 only";
            TextView subTv = UiKit.text(act, subTxt, 8.8f, UiKit.MUTED, false);
            subTv.setSingleLine(true);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            meta.addView(subTv);
            mid.addView(meta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            body.addView(mid);

            // Action row: compact [▶ Play] + [📁 Folder] + [🌐 Upload World]
            LinearLayout actRow = new LinearLayout(act);
            actRow.setOrientation(LinearLayout.HORIZONTAL);
            actRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            arLp.topMargin = UiKit.dp(act, 9);

            LinearLayout playBtn = makeIconPillBtn(act, isSupported ? "play" : null,
                    !isSupported ? "Disabled" : (isActive ? "Play" : "Select"),
                    isActive, new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (!isSupported) {
                                act.toast("MC " + p.mcVersion + " is disabled. Supported: 26.3 & 1.21.11.");
                                return;
                            }
                            act.store.setActiveProfile(p.id);
                            act.refreshHomeState();
                            if (isActive) {
                                act.startStandaloneLaunch(null);
                            } else {
                                populateProfilesPage(act, host);
                            }
                        }
                    });
            playBtn.setPadding(UiKit.dp(act, 8), UiKit.dp(act, 5), UiKit.dp(act, 8), UiKit.dp(act, 5));
            actRow.addView(playBtn, new LinearLayout.LayoutParams(0, UiKit.dp(act, 30), 1f));

            FrameLayout folderBtn = makeSquareIconBtn(act, "folder", UiKit.MUTED, UiKit.BG_SURFACE, UiKit.BORDER, 30,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            act.showProfileDirectoryBrowser(p, act.store.getProfileDir(p));
                        }
                    });
            LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(UiKit.dp(act, 30), UiKit.dp(act, 30));
            fLp.leftMargin = UiKit.dp(act, 6);
            actRow.addView(folderBtn, fLp);

            FrameLayout deleteBtn = makeSquareIconBtn(act, "trash", 0xFFF87171, 0x22EF4444, 0x55EF4444, 30,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            final List<LauncherStore.Profile> all = act.store.getProfiles();
                            if (all.size() <= 1) {
                                act.toast("Keep at least one profile.");
                                return;
                            }
                            new android.app.AlertDialog.Builder(act)
                                    .setTitle("Delete Profile")
                                    .setMessage("Delete \"" + p.name + "\" and its local profile folder?")
                                    .setNegativeButton("Cancel", null)
                                    .setPositiveButton("Delete", new android.content.DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(android.content.DialogInterface dialog, int which) {
                                            List<LauncherStore.Profile> kept = new ArrayList<LauncherStore.Profile>();
                                            for (int k = 0; k < all.size(); k++) {
                                                LauncherStore.Profile item = all.get(k);
                                                if (!item.id.equals(p.id)) kept.add(item);
                                            }
                                            if (kept.isEmpty()) {
                                                act.toast("Keep at least one profile.");
                                                return;
                                            }
                                            act.store.saveProfiles(kept);
                                            if (p.id.equals(act.store.getActiveProfile().id)) {
                                                act.store.setActiveProfile(kept.get(0).id);
                                            }
                                            final File dirToRemove = act.store.getProfileDir(p);
                                            new Thread(new Runnable() {
                                                @Override public void run() {
                                                    deleteProfileDirRecursive(dirToRemove);
                                                }
                                            }, "MinevexDeleteProfile").start();
                                            act.refreshHomeState();
                                            populateProfilesPage(act, host);
                                            act.toast("Deleted " + p.name);
                                        }
                                    })
                                    .show();
                        }
                    });
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(UiKit.dp(act, 30), UiKit.dp(act, 30));
            dLp.leftMargin = UiKit.dp(act, 6);
            actRow.addView(deleteBtn, dLp);

            body.addView(actRow, arLp);
            card.addView(body);
            cardRow.addView(card, cLp);
        }
        col.addView(cardScroll, csLp);

        // Bottom PC "Configure: <Active Profile>" Card with ALL 9 Visual Profile Icon Tiles!
        LinearLayout cfgCard = new LinearLayout(act);
        cfgCard.setOrientation(LinearLayout.VERTICAL);
        cfgCard.setBackground(UiKit.cardBg(act));
        cfgCard.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 12), UiKit.dp(act, 14), UiKit.dp(act, 12));

        LinearLayout cfgHead = new LinearLayout(act);
        cfgHead.setOrientation(LinearLayout.HORIZONTAL);
        cfgHead.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout cfgTitle = new LinearLayout(act);
        cfgTitle.setOrientation(LinearLayout.VERTICAL);
        cfgTitle.addView(UiKit.text(act, "Configure: " + active.name, 13.5f, UiKit.TEXT, true));
        TextView pathTv = UiKit.text(act, act.store.getProfileDir(active).getAbsolutePath(), 8.8f, UiKit.DIM, false);
        pathTv.setTypeface(Typeface.MONOSPACE);
        pathTv.setSingleLine(true);
        pathTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        cfgTitle.addView(pathTv);
        cfgHead.addView(cfgTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final EditText nameInput = new EditText(act);
        nameInput.setText(active.name);
        nameInput.setTextColor(UiKit.TEXT);
        nameInput.setHintTextColor(UiKit.DIM);
        nameInput.setTextSize(11.5f);
        nameInput.setSingleLine(true);
        nameInput.setBackground(UiKit.rounded(act, UiKit.BG_BASE, UiKit.BORDER, 8));
        nameInput.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 6), UiKit.dp(act, 10), UiKit.dp(act, 6));

        final String[] draftLoader = new String[] { active.loader };
        final String[] draftPreset = new String[] { active.preset };
        final String[] draftIcon = new String[] { active.icon };

        LinearLayout saveBtn = makeIconPillBtn(act, "save", "Save Changes", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                String n = nameInput.getText().toString().trim();
                if (!n.isEmpty()) active.name = n;
                active.loader = draftLoader[0];
                active.preset = draftPreset[0];
                active.icon = draftIcon[0];
                act.store.upsertProfile(active);
                act.refreshHomeState();
                act.toast("Saved profile " + active.name);
                populateProfilesPage(act, host);
            }
        });
        cfgHead.addView(saveBtn);

        LinearLayout launchBtn = makeIconPillBtn(act, "play", "Launch", true, new View.OnClickListener() {
            @Override public void onClick(View v) { act.startStandaloneLaunch(null); }
        });
        LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lbLp.leftMargin = UiKit.dp(act, 6);
        cfgHead.addView(launchBtn, lbLp);
        cfgCard.addView(cfgHead);

        // Two-column form inside Configure card
        LinearLayout cols = new LinearLayout(act);
        cols.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams colsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        colsLp.topMargin = UiKit.dp(act, 10);

        LinearLayout leftForm = new LinearLayout(act);
        leftForm.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lfLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f);
        lfLp.rightMargin = UiKit.dp(act, 12);

        leftForm.addView(UiKit.text(act, "Profile Name", 9.8f, UiKit.MUTED, true));
        LinearLayout.LayoutParams niLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 34));
        niLp.topMargin = UiKit.dp(act, 4);
        niLp.bottomMargin = UiKit.dp(act, 8);
        leftForm.addView(nameInput, niLp);

        leftForm.addView(UiKit.text(act, "Mod Loader (MC 1.21.11)", 9.8f, UiKit.MUTED, true));
        LinearLayout loaderRow = new LinearLayout(act);
        loaderRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lrLp.topMargin = UiKit.dp(act, 4);
        final TextView fabBtn = makeTinyPill(act, "Fabric (Recommended)", "fabric".equals(draftLoader[0]));
        final TextView vanBtn = makeTinyPill(act, "Vanilla", "vanilla".equals(draftLoader[0]));
        fabBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                draftLoader[0] = "fabric";
                styleTinyPill(act, fabBtn, true);
                styleTinyPill(act, vanBtn, false);
            }
        });
        vanBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                draftLoader[0] = "vanilla";
                styleTinyPill(act, fabBtn, false);
                styleTinyPill(act, vanBtn, true);
            }
        });
        loaderRow.addView(fabBtn);
        LinearLayout.LayoutParams vlLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlLp.leftMargin = UiKit.dp(act, 6);
        loaderRow.addView(vanBtn, vlLp);
        leftForm.addView(loaderRow, lrLp);
        cols.addView(leftForm, lfLp);

        LinearLayout rightForm = new LinearLayout(act);
        rightForm.setOrientation(LinearLayout.VERTICAL);

        rightForm.addView(UiKit.text(act, "Optimization Preset", 9.8f, UiKit.MUTED, true));
        LinearLayout preRow = new LinearLayout(act);
        preRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prLp.topMargin = UiKit.dp(act, 4);
        prLp.bottomMargin = UiKit.dp(act, 8);
        final String[] pKeys = new String[] { "low-end", "balanced", "competitive" };
        final String[] pLabs = new String[] { "Low-End", "Balanced", "Competitive" };
        final TextView[] pBtns = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            pBtns[i] = makeTinyPill(act, pLabs[i], pKeys[i].equals(draftPreset[0]));
            pBtns[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    draftPreset[0] = pKeys[idx];
                    for (int j = 0; j < 3; j++) styleTinyPill(act, pBtns[j], j == idx);
                }
            });
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) pl.leftMargin = UiKit.dp(act, 5);
            preRow.addView(pBtns[i], pl);
        }
        rightForm.addView(preRow, prLp);

        // ALL 9 Visual PC Profile Icon Tiles (Zero text names, actual pixel-art icons!)
        rightForm.addView(UiKit.text(act, "Profile Icon", 9.8f, UiKit.MUTED, true));
        HorizontalScrollView iconScroll = new HorizontalScrollView(act);
        iconScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout icRow = new LinearLayout(act);
        icRow.setOrientation(LinearLayout.HORIZONTAL);
        final String[] allIds = MinecraftIcons.ICON_IDS;
        final FrameLayout[] icTiles = new FrameLayout[allIds.length];
        for (int i = 0; i < allIds.length; i++) {
            final int idx = i;
            final String id = allIds[i];
            boolean sel = id.equals(draftIcon[0]) || ("minevex".equals(id) && "creeper".equals(draftIcon[0]));
            FrameLayout tile = new FrameLayout(act);
            tile.setBackground(UiKit.rounded(act,
                    sel ? UiKit.ACCENT_TINT : UiKit.BG_SURFACE,
                    sel ? UiKit.ACCENT : UiKit.BORDER, 8));
            tile.setPadding(UiKit.dp(act, 4), UiKit.dp(act, 4), UiKit.dp(act, 4), UiKit.dp(act, 4));
            MinecraftIcons.BlockIconView bIcon = new MinecraftIcons.BlockIconView(act, id);
            tile.addView(bIcon, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            UiKit.attachSpringTouch(tile);
            tile.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    draftIcon[0] = id;
                    for (int j = 0; j < icTiles.length; j++) {
                        boolean s = (j == idx);
                        icTiles[j].setBackground(UiKit.rounded(act,
                                s ? UiKit.ACCENT_TINT : UiKit.BG_SURFACE,
                                s ? UiKit.ACCENT : UiKit.BORDER, 8));
                    }
                }
            });
            icTiles[i] = tile;
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(UiKit.dp(act, 32), UiKit.dp(act, 32));
            if (i > 0) tLp.leftMargin = UiKit.dp(act, 5);
            icRow.addView(tile, tLp);
        }
        iconScroll.addView(icRow);
        LinearLayout.LayoutParams isLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        isLp.topMargin = UiKit.dp(act, 5);
        rightForm.addView(iconScroll, isLp);

        cols.addView(rightForm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f));
        cfgCard.addView(cols, colsLp);
        col.addView(cfgCard);
    }

    // ==================== 2. PVP HUD STUDIO (REAL DRAGGABLE PC HUD EDITOR) ====================

    private static final int[] HUD_SWATCHES = new int[] {
        0xFFF8FAFC, 0xFFA855F7, 0xFF34D399, 0xFF38BDF8, 0xFFFBBF24, 0xFFFB7185
    };
    private static final String[] HUD_SWATCH_HEX = new String[] {
        "#F8FAFC", "#A855F7", "#34D399", "#38BDF8", "#FBBF24", "#FB7185"
    };

    private static final class HudModItem {
        final String id;
        final String label;
        final String category; // "hud" or "visual"
        boolean enabled;
        float x;
        float y;
        float scale;
        float opacity;
        String color;
        boolean boxed;
        final float defX;
        final float defY;

        HudModItem(String id, String label, String cat, boolean en, float x, float y, String color, boolean boxed) {
            this.id = id; this.label = label; this.category = cat;
            this.enabled = en; this.x = x; this.y = y;
            this.defX = x; this.defY = y;
            this.scale = 1.0f; this.opacity = 0.85f;
            this.color = color; this.boxed = boxed;
        }
    }

    private static List<HudModItem> defaultHudModules() {
        List<HudModItem> list = new ArrayList<HudModItem>();
        // 26 Real On-Screen HUD Modules (ALL start OFF on fresh install so players opt in without lag)
        list.add(new HudModItem("fps", "FPS Counter", "hud", false, 3f, 5f, "#A855F7", true));
        list.add(new HudModItem("cps", "CPS Counter", "hud", false, 3f, 15f, "#34D399", true));
        list.add(new HudModItem("server", "Server & Ping", "hud", false, 63f, 5f, "#FFFFFF", true));
        list.add(new HudModItem("health-indicator", "Health Indicator", "hud", false, 35f, 70f, "#34D399", true));
        list.add(new HudModItem("coords", "Coordinates", "hud", false, 3f, 25f, "#38BDF8", true));
        list.add(new HudModItem("nether-coords", "Nether Coords", "hud", false, 3f, 34f, "#FB7185", true));
        list.add(new HudModItem("compass", "Compass", "hud", false, 36f, 4f, "#38BDF8", true));
        list.add(new HudModItem("keystrokes", "Keystrokes", "hud", false, 3f, 42f, "#A855F7", true));
        list.add(new HudModItem("armor", "Armor Status", "hud", false, 78f, 60f, "#34D399", true));
        list.add(new HudModItem("inventory", "Inventory HUD", "hud", false, 52f, 66f, "#A855F7", true));
        list.add(new HudModItem("toggle-sprint", "Toggle Sprint", "hud", false, 3f, 84f, "#34D399", true));
        list.add(new HudModItem("reach", "Reach Display", "hud", false, 36f, 84f, "#FBBF24", true));
        list.add(new HudModItem("combo", "Combo Counter", "hud", false, 56f, 84f, "#FB7185", true));
        list.add(new HudModItem("attack-cooldown", "Crit Charge", "hud", false, 41f, 54f, "#34D399", true));
        list.add(new HudModItem("totems", "Totem Counter", "hud", false, 78f, 44f, "#FBBF24", true));
        list.add(new HudModItem("crystals", "Crystal PvP HUD", "hud", false, 74f, 20f, "#A855F7", true));
        list.add(new HudModItem("arrows", "Arrow Counter", "hud", false, 78f, 34f, "#F8FAFC", true));
        list.add(new HudModItem("pearls", "Pearl & Gap HUD", "hud", false, 74f, 27f, "#A855F7", true));
        list.add(new HudModItem("potions", "Potion Effects", "hud", false, 76f, 12f, "#A855F7", true));
        list.add(new HudModItem("stopwatch", "Stopwatch", "hud", false, 34f, 14f, "#38BDF8", true));
        list.add(new HudModItem("session-stats", "Session Stats", "hud", false, 34f, 24f, "#34D399", true));
        list.add(new HudModItem("speed", "Speedometer", "hud", false, 3f, 54f, "#38BDF8", true));
        list.add(new HudModItem("biome", "Biome Display", "hud", false, 3f, 64f, "#38BDF8", true));
        list.add(new HudModItem("ram", "Memory Usage", "hud", false, 3f, 74f, "#34D399", true));
        list.add(new HudModItem("clock", "Real-Time Clock", "hud", false, 76f, 84f, "#A855F7", true));
        list.add(new HudModItem("crosshair", "Crosshair", "hud", false, 48f, 47f, "#A855F7", false));
        // 16 Real PvP & Performance Tools (ALL start OFF by default)
        list.add(new HudModItem("fullbright", "Fullbright (Max Gamma)", "visual", false, 0f, 0f, "#FBBF24", false));
        list.add(new HudModItem("low-fire", "Low Fire Overlay", "visual", false, 0f, 0f, "#FB7185", false));
        list.add(new HudModItem("low-shield", "Low Shield", "visual", false, 0f, 0f, "#38BDF8", false));
        list.add(new HudModItem("no-hurt-cam", "No Hurt Cam", "visual", false, 0f, 0f, "#34D399", false));
        list.add(new HudModItem("no-pumpkin", "No Pumpkin Blur", "visual", false, 0f, 0f, "#FBBF24", false));
        list.add(new HudModItem("clean-overlays", "Clean Overlays (No Vignette)", "visual", false, 0f, 0f, "#38BDF8", false));
        list.add(new HudModItem("toggle-sneak", "Toggle Sneak", "visual", false, 0f, 0f, "#38BDF8", false));
        list.add(new HudModItem("zoom", "Zoom (4x Smooth)", "visual", false, 0f, 0f, "#38BDF8", false));
        list.add(new HudModItem("freelook", "Freelook 360", "visual", false, 0f, 0f, "#A855F7", false));
        list.add(new HudModItem("reduce-particles", "Low Ambient Particles (FPS)", "visual", false, 0f, 0f, "#34D399", false));
        list.add(new HudModItem("no-block-particles", "No Block Break Dust (FPS)", "visual", false, 0f, 0f, "#A855F7", false));
        list.add(new HudModItem("no-fog", "No Fog (Clear + FPS)", "visual", false, 0f, 0f, "#38BDF8", false));
        list.add(new HudModItem("no-weather", "Clear Weather (No Rain FPS)", "visual", false, 0f, 0f, "#FBBF24", false));
        list.add(new HudModItem("no-clouds", "No Clouds (FPS Boost)", "visual", false, 0f, 0f, "#38BDF8", false));
        list.add(new HudModItem("no-view-bob", "No View Bobbing", "visual", false, 0f, 0f, "#38BDF8", false));
        list.add(new HudModItem("auto-memory-trim", "Auto RAM Cleaner", "visual", false, 0f, 0f, "#34D399", false));
        return list;
    }

    private static File getHudConfigFile(MainActivity act) {
        LauncherStore.Profile active = act.store.getActiveProfile();
        File cfgDir = new File(act.store.getProfileDir(active), "config");
        if (!cfgDir.exists()) cfgDir.mkdirs();
        return new File(cfgDir, "minevex-hud.json");
    }

    private static List<HudModItem> loadHudModules(MainActivity act) {
        List<HudModItem> list = defaultHudModules();
        Map<String, HudModItem> byId = new LinkedHashMap<String, HudModItem>();
        for (int i = 0; i < list.size(); i++) byId.put(list.get(i).id, list.get(i));
        File f = getHudConfigFile(act);
        if (!f.isFile()) return list;
        try {
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[(int) Math.min(f.length(), 128 * 1024)];
            int n = in.read(buf);
            in.close();
            if (n <= 0) return list;
            JSONObject root = new JSONObject(new String(buf, 0, n, StandardCharsets.UTF_8));
            Object modsObj = root.opt("modules");
            if (modsObj instanceof JSONObject) {
                JSONObject map = (JSONObject) modsObj;
                for (HudModItem item : list) {
                    JSONObject m = map.optJSONObject(item.id);
                    if (m == null && "server".equals(item.id)) m = map.optJSONObject("ping");
                    if (m == null && "potions".equals(item.id)) m = map.optJSONObject("potion-hud");
                    if (m != null) applySavedMod(item, m);
                }
            } else if (modsObj instanceof JSONArray) {
                JSONArray arr = (JSONArray) modsObj;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject m = arr.optJSONObject(i);
                    if (m == null) continue;
                    String id = m.optString("id", "");
                    if ("ping".equals(id)) id = "server";
                    if ("potion-hud".equals(id)) id = "potions";
                    HudModItem item = byId.get(id);
                    if (item != null) applySavedMod(item, m);
                }
            }
            JSONObject stObj = root.optJSONObject("settings");
            if (stObj != null) {
                syncSettingIn(stObj, byId, "fullbright", "fullbright");
                syncSettingIn(stObj, byId, "toggleSprint", "toggle-sprint");
                syncSettingIn(stObj, byId, "toggleSneak", "toggle-sneak");
                syncSettingIn(stObj, byId, "lowFire", "low-fire");
                syncSettingIn(stObj, byId, "lowShield", "low-shield");
                syncSettingIn(stObj, byId, "noHurtCam", "no-hurt-cam");
                syncSettingIn(stObj, byId, "noPumpkinBlur", "no-pumpkin");
                syncSettingIn(stObj, byId, "cleanOverlays", "clean-overlays");
                syncSettingIn(stObj, byId, "zoom", "zoom");
                syncSettingIn(stObj, byId, "freelook", "freelook");
                syncSettingIn(stObj, byId, "reduceParticles", "reduce-particles");
                syncSettingIn(stObj, byId, "noBlockParticles", "no-block-particles");
                syncSettingIn(stObj, byId, "noFog", "no-fog");
                syncSettingIn(stObj, byId, "noWeather", "no-weather");
                syncSettingIn(stObj, byId, "noClouds", "no-clouds");
                syncSettingIn(stObj, byId, "noViewBob", "no-view-bob");
                syncSettingIn(stObj, byId, "autoMemoryTrim", "auto-memory-trim");
            }
        } catch (Throwable ignored) {}
        return list;
    }

    private static void syncSettingIn(JSONObject stObj, Map<String, HudModItem> byId, String jsonKey, String modId) {
        if (stObj.has(jsonKey) && byId.containsKey(modId)) {
            byId.get(modId).enabled = stObj.optBoolean(jsonKey, byId.get(modId).enabled);
        }
    }

    private static void applySavedMod(HudModItem item, JSONObject m) {
        item.enabled = m.optBoolean("enabled", item.enabled);
        item.x = (float) m.optDouble("x", item.x);
        item.y = (float) m.optDouble("y", item.y);
        item.scale = (float) Math.max(0.6, Math.min(2.0, m.optDouble("scale", item.scale)));
        item.opacity = (float) Math.max(0.0, Math.min(1.0, m.optDouble("opacity", item.opacity)));
        String col = m.optString("color", item.color);
        if (col != null && col.startsWith("#")) item.color = col;
        item.boxed = m.optBoolean("boxed", item.boxed);
    }

    private static boolean saveHudModules(MainActivity act, List<HudModItem> list) {
        try {
            File f = getHudConfigFile(act);
            JSONObject root = new JSONObject();
            // Preserve existing in-game settings/toolSettings (capes, auras, zoomFov, fullbrightStrength, etc.)
            if (f.isFile()) {
                try {
                    FileInputStream in = new FileInputStream(f);
                    byte[] buf = new byte[(int) Math.min(f.length(), 128 * 1024)];
                    int n = in.read(buf);
                    in.close();
                    if (n > 0) root = new JSONObject(new String(buf, 0, n, StandardCharsets.UTF_8));
                } catch (Throwable ignored) {}
            }
            JSONArray modsArr = new JSONArray();
            JSONObject settings = root.optJSONObject("settings");
            if (settings == null) settings = new JSONObject();
            for (int i = 0; i < list.size(); i++) {
                HudModItem m = list.get(i);
                if ("toggle-sprint".equals(m.id)) settings.put("toggleSprint", m.enabled);
                if ("toggle-sneak".equals(m.id)) settings.put("toggleSneak", m.enabled);
                if ("fullbright".equals(m.id)) settings.put("fullbright", m.enabled);
                if ("low-fire".equals(m.id)) settings.put("lowFire", m.enabled);
                if ("low-shield".equals(m.id)) settings.put("lowShield", m.enabled);
                if ("no-hurt-cam".equals(m.id)) settings.put("noHurtCam", m.enabled);
                if ("no-pumpkin".equals(m.id)) settings.put("noPumpkinBlur", m.enabled);
                if ("clean-overlays".equals(m.id)) settings.put("cleanOverlays", m.enabled);
                if ("zoom".equals(m.id)) settings.put("zoom", m.enabled);
                if ("freelook".equals(m.id)) settings.put("freelook", m.enabled);
                if ("reduce-particles".equals(m.id)) settings.put("reduceParticles", m.enabled);
                if ("no-block-particles".equals(m.id)) settings.put("noBlockParticles", m.enabled);
                if ("no-fog".equals(m.id)) settings.put("noFog", m.enabled);
                if ("no-weather".equals(m.id)) settings.put("noWeather", m.enabled);
                if ("no-clouds".equals(m.id)) settings.put("noClouds", m.enabled);
                if ("no-view-bob".equals(m.id)) settings.put("noViewBob", m.enabled);
                if ("auto-memory-trim".equals(m.id)) settings.put("autoMemoryTrim", m.enabled);
                if ("potions".equals(m.id)) settings.put("potions", m.enabled);
                if ("stopwatch".equals(m.id)) settings.put("stopwatch", m.enabled);
                if ("session-stats".equals(m.id)) settings.put("sessionStats", m.enabled);
                if ("crosshair".equals(m.id)) settings.put("showCrosshair", m.enabled);
                JSONObject o = new JSONObject();
                o.put("id", m.id);
                o.put("label", m.label);
                o.put("enabled", m.enabled);
                o.put("x", Math.round(m.x * 10f) / 10.0);
                o.put("y", Math.round(m.y * 10f) / 10.0);
                o.put("color", m.color);
                o.put("scale", Math.round(m.scale * 100f) / 100.0);
                o.put("opacity", Math.round(m.opacity * 100f) / 100.0);
                o.put("boxed", m.boxed);
                modsArr.put(o);
            }
            root.put("modules", modsArr);
            root.put("settings", settings);
            FileOutputStream out = new FileOutputStream(f);
            out.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
            out.close();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Interactive touch-draggable PvP HUD Canvas rendering exact in-game MinevexClientMod boxes! */
    private static final class PvpHudCanvasView extends View {
        interface OnSelectionListener {
            void onChanged(HudModItem selected);
        }

        private final List<HudModItem> modules;
        private final OnSelectionListener listener;
        private HudModItem selected;
        private boolean showGrid = true;
        private boolean snapEnabled = true;

        private Bitmap bgBitmap;
        private Bitmap logoBitmap;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tmpRect = new RectF();
        private final Rect srcRect = new Rect();
        private final Rect dstRect = new Rect();
        private final Map<String, RectF> hitBoxes = new LinkedHashMap<String, RectF>();

        private HudModItem draggingItem;
        private float dragOffX;
        private float dragOffY;

        PvpHudCanvasView(Context ctx, List<HudModItem> modules, HudModItem initialSel, OnSelectionListener listener) {
            super(ctx);
            this.modules = modules;
            this.selected = initialSel;
            this.listener = listener;
            bgBitmap = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.minevex_hero_bg);
            logoBitmap = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.minevex_logo);
            textPaint.setTypeface(Typeface.MONOSPACE);
            subPaint.setTypeface(Typeface.MONOSPACE);
            borderPaint.setStyle(Paint.Style.STROKE);
        }

        void setSelected(HudModItem item) {
            this.selected = item;
            invalidate();
        }

        void setShowGrid(boolean g) { this.showGrid = g; invalidate(); }
        void setSnapEnabled(boolean s) { this.snapEnabled = s; }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth();
            int h = getHeight();
            if (w <= 4 || h <= 4) return;
            float dp = getResources().getDisplayMetrics().density;

            // 1. Aurora hero background cropped cleanly
            if (bgBitmap != null) {
                float viewRatio = (float) w / h;
                float bmpRatio = (float) bgBitmap.getWidth() / bgBitmap.getHeight();
                if (bmpRatio > viewRatio) {
                    int cw = (int) (bgBitmap.getHeight() * viewRatio);
                    int cx = (bgBitmap.getWidth() - cw) / 2;
                    srcRect.set(cx, 0, cx + cw, bgBitmap.getHeight());
                } else {
                    int ch = (int) (bgBitmap.getWidth() / viewRatio);
                    int cy = (bgBitmap.getHeight() - ch) / 2;
                    srcRect.set(0, cy, bgBitmap.getWidth(), cy + ch);
                }
                dstRect.set(0, 0, w, h);
                c.drawBitmap(bgBitmap, srcRect, dstRect, bgPaint);
            }
            boxPaint.setColor(0x9A070B16);
            c.drawRect(0, 0, w, h, boxPaint);

            // 2. Optional 10% Grid + Center Crosshair Guides
            if (showGrid) {
                gridPaint.setStrokeWidth(Math.max(1f, 0.7f * dp));
                gridPaint.setColor(0x16FFFFFF);
                for (int i = 1; i < 10; i++) {
                    float gx = w * (i / 10f);
                    float gy = h * (i / 10f);
                    c.drawLine(gx, 0, gx, h, gridPaint);
                    c.drawLine(0, gy, w, gy, gridPaint);
                }
                gridPaint.setColor(0x338B5CF6);
                c.drawLine(w * 0.5f, 0, w * 0.5f, h, gridPaint);
                c.drawLine(0, h * 0.5f, w, h * 0.5f, gridPaint);
            }

            // 3. Draw all enabled HUD widgets in exact in-game MinevexClientMod box style
            hitBoxes.clear();
            for (int i = 0; i < modules.size(); i++) {
                HudModItem m = modules.get(i);
                if (!"hud".equals(m.category) || !m.enabled) continue;
                drawWidget(c, m, w, h, dp);
            }
        }

        private void drawInGameBox(Canvas c, float x, float y, float bw, float bh, int bgAlpha, int accentCol, boolean withAccentBar, boolean isSel, float dp) {
            boxPaint.setColor(Color.argb(bgAlpha, 9, 11, 16));
            c.drawRect(x, y, x + bw, y + bh, boxPaint);
            borderPaint.setStrokeWidth(Math.max(1f, (isSel ? 1.4f : 0.85f) * dp));
            borderPaint.setColor(isSel ? UiKit.ACCENT : 0x2CFFFFFF);
            c.drawRect(x, y, x + bw, y + bh, borderPaint);
            if (withAccentBar) {
                boxPaint.setColor(accentCol);
                c.drawRect(x, y, x + Math.max(2f, 2f * dp), y + bh, boxPaint);
            }
        }

        private void drawWidget(Canvas c, HudModItem m, int w, int h, float dp) {
            float sc = Math.max(0.6f, Math.min(2.0f, m.scale));
            float wx = (m.x / 100f) * w;
            float wy = (m.y / 100f) * h;
            int accentCol = parseColorSafe(m.color, 0xFFA855F7);
            boolean isSel = (selected != null && selected.id.equals(m.id));
            int bgAlpha = (int) (Math.max(0.12f, m.opacity) * 212);

            float boxW, boxH;
            if ("keystrokes".equals(m.id)) {
                boxW = 68f * dp * sc;
                boxH = 62f * dp * sc;
            } else if ("server".equals(m.id)) {
                boxW = 114f * dp * sc;
                boxH = 26f * dp * sc;
            } else if ("armor".equals(m.id)) {
                boxW = 58f * dp * sc;
                boxH = 48f * dp * sc;
            } else if ("inventory".equals(m.id)) {
                boxW = 118f * dp * sc;
                boxH = 44f * dp * sc;
            } else if ("potions".equals(m.id)) {
                boxW = 74f * dp * sc;
                boxH = 34f * dp * sc;
            } else if ("session-stats".equals(m.id)) {
                boxW = 86f * dp * sc;
                boxH = 27f * dp * sc;
            } else if ("health-indicator".equals(m.id)) {
                boxW = 104f * dp * sc;
                boxH = 28f * dp * sc;
            } else if ("attack-cooldown".equals(m.id)) {
                boxW = 66f * dp * sc;
                boxH = 16f * dp * sc;
            } else if ("compass".equals(m.id)) {
                boxW = 92f * dp * sc;
                boxH = 16f * dp * sc;
            } else if ("crosshair".equals(m.id)) {
                boxW = 18f * dp * sc;
                boxH = 18f * dp * sc;
            } else {
                String[] pair = widgetLabelValue(m.id);
                textPaint.setTextSize(8.2f * dp * sc);
                textPaint.setFakeBoldText(true);
                float lw = textPaint.measureText(pair[0] + " ");
                float vw = textPaint.measureText(pair[1]);
                boxW = lw + vw + 15f * dp * sc;
                boxH = 18f * dp * sc;
            }

            wx = Math.max(3f * dp, Math.min(w - boxW - 3f * dp, wx));
            wy = Math.max(3f * dp, Math.min(h - boxH - 3f * dp, wy));
            RectF rect = new RectF(wx, wy, wx + boxW, wy + boxH);
            hitBoxes.put(m.id, new RectF(rect));

            if ("keystrokes".equals(m.id)) {
                drawKeystrokes(c, rect, sc, dp, bgAlpha, accentCol, isSel);
                return;
            }
            if ("armor".equals(m.id)) {
                drawArmorBoxes(c, rect, sc, dp, bgAlpha, accentCol, m.boxed, isSel);
                return;
            }
            if ("potions".equals(m.id)) {
                drawPotionBoxes(c, rect, sc, dp, bgAlpha, accentCol, m.boxed, isSel);
                return;
            }
            if ("inventory".equals(m.id)) {
                drawInventoryBox(c, rect, sc, dp, bgAlpha, accentCol, isSel);
                return;
            }
            if ("crosshair".equals(m.id)) {
                drawCrosshair(c, rect, sc, dp, accentCol, isSel);
                return;
            }
            if ("health-indicator".equals(m.id)) {
                if (m.boxed) {
                    drawInGameBox(c, rect.left, rect.top, rect.width(), rect.height(), bgAlpha, accentCol, true, isSel, dp);
                } else if (isSel) {
                    borderPaint.setStrokeWidth(1.3f * dp);
                    borderPaint.setColor(UiKit.ACCENT);
                    c.drawRect(rect, borderPaint);
                }
                float tx = rect.left + 6f * dp * sc;
                textPaint.setTextSize(7.5f * dp * sc);
                textPaint.setFakeBoldText(true);
                textPaint.setColor(0xFFF8FAFC);
                c.drawText("Steve", tx, rect.top + 9f * dp * sc, textPaint);
                subPaint.setTextSize(6.6f * dp * sc);
                subPaint.setColor(0xFF94A3B8);
                c.drawText("2.8m", rect.right - 20f * dp * sc, rect.top + 9f * dp * sc, subPaint);
                subPaint.setColor(0xFF34D399);
                c.drawText("15.5 / 20 +4 ❤", tx, rect.top + 17.5f * dp * sc, subPaint);
                float bx = tx;
                float by = rect.top + 21f * dp * sc;
                float bw = rect.width() - 10f * dp * sc;
                float bh = 3.2f * dp * sc;
                boxPaint.setColor(0xFF1E293B);
                c.drawRect(bx, by, bx + bw, by + bh, boxPaint);
                boxPaint.setColor(accentCol);
                c.drawRect(bx, by, bx + bw * 0.78f, by + bh, boxPaint);
                boxPaint.setColor(0xFFFBBF24);
                c.drawRect(bx, by, bx + bw * 0.2f, by + 1f * dp * sc, boxPaint);
                return;
            }
            if ("attack-cooldown".equals(m.id)) {
                if (m.boxed) {
                    drawInGameBox(c, rect.left, rect.top, rect.width(), rect.height(), bgAlpha, accentCol, true, isSel, dp);
                }
                textPaint.setTextSize(6.8f * dp * sc);
                textPaint.setFakeBoldText(true);
                textPaint.setColor(accentCol);
                c.drawText("CRIT READY", rect.left + 5.5f * dp * sc, rect.top + 8.5f * dp * sc, textPaint);
                boxPaint.setColor(accentCol);
                c.drawRect(rect.left + 5.5f * dp * sc, rect.top + 11.5f * dp * sc, rect.right - 4.5f * dp * sc, rect.top + 13.5f * dp * sc, boxPaint);
                return;
            }
            if ("compass".equals(m.id)) {
                boxPaint.setColor(Color.argb(bgAlpha, 9, 11, 16));
                c.drawRect(rect, boxPaint);
                borderPaint.setStrokeWidth(Math.max(1f, (isSel ? 1.4f : 0.85f) * dp));
                borderPaint.setColor(isSel ? UiKit.ACCENT : 0x2CFFFFFF);
                c.drawRect(rect, borderPaint);
                boxPaint.setColor(accentCol);
                c.drawRect(rect.left, rect.top, rect.right, rect.top + Math.max(2f, 1.8f * dp), boxPaint);
                textPaint.setTextSize(7.2f * dp * sc);
                textPaint.setFakeBoldText(true);
                textPaint.setColor(0xFFF8FAFC);
                String cl = "NW · N 358° · NE";
                float tw = textPaint.measureText(cl);
                float ty = rect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f + 0.8f * dp;
                c.drawText(cl, rect.centerX() - tw * 0.5f, ty, textPaint);
                return;
            }
            if ("server".equals(m.id)) {
                if (m.boxed) {
                    drawInGameBox(c, rect.left, rect.top, rect.width(), rect.height(), bgAlpha, accentCol, true, isSel, dp);
                } else if (isSel) {
                    borderPaint.setStrokeWidth(1.3f * dp);
                    borderPaint.setColor(UiKit.ACCENT);
                    c.drawRect(rect, borderPaint);
                }
                drawServerWidget(c, rect, sc, dp);
                return;
            }
            if ("session-stats".equals(m.id)) {
                if (m.boxed) {
                    drawInGameBox(c, rect.left, rect.top, rect.width(), rect.height(), bgAlpha, accentCol, true, isSel, dp);
                } else if (isSel) {
                    borderPaint.setStrokeWidth(1.3f * dp);
                    borderPaint.setColor(UiKit.ACCENT);
                    c.drawRect(rect, borderPaint);
                }
                float tx = rect.left + 6f * dp * sc;
                subPaint.setTextSize(7.2f * dp * sc);
                subPaint.setFakeBoldText(true);
                subPaint.setColor(0xFF94A3B8);
                c.drawText("SESSION", tx, rect.top + 10.5f * dp * sc, subPaint);
                textPaint.setTextSize(7.8f * dp * sc);
                textPaint.setFakeBoldText(true);
                textPaint.setColor(0xFFF8FAFC);
                c.drawText("12:34", tx + 35f * dp * sc, rect.top + 10.5f * dp * sc, textPaint);
                subPaint.setColor(0xFF94A3B8);
                c.drawText("DIST", tx, rect.top + 21f * dp * sc, subPaint);
                textPaint.setColor(0xFF34D399);
                c.drawText("1.4km", tx + 35f * dp * sc, rect.top + 21f * dp * sc, textPaint);
                return;
            }

            // Standard crisp in-game stat box: FPS / CPS / XYZ / SPRINT / TIME
            if (m.boxed) {
                drawInGameBox(c, rect.left, rect.top, rect.width(), rect.height(), bgAlpha, accentCol, true, isSel, dp);
            } else if (isSel) {
                borderPaint.setStrokeWidth(1.3f * dp);
                borderPaint.setColor(UiKit.ACCENT);
                c.drawRect(rect, borderPaint);
            }
            String[] pair = widgetLabelValue(m.id);
            textPaint.setTextSize(8.2f * dp * sc);
            textPaint.setFakeBoldText(true);
            float ty = rect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f;
            float lx = rect.left + 6.5f * dp * sc;
            textPaint.setColor(0xFF94A3B8);
            c.drawText(pair[0], lx, ty, textPaint);
            float lw = textPaint.measureText(pair[0] + " ");
            textPaint.setColor(0xFFF8FAFC);
            c.drawText(pair[1], lx + lw, ty, textPaint);
        }

        private void drawServerWidget(Canvas c, RectF r, float sc, float dp) {
            float icBox = 17f * dp * sc;
            float ix = r.left + 5.5f * dp * sc;
            float iy = r.centerY() - icBox * 0.5f;
            boxPaint.setColor(0xFF141824);
            c.drawRect(ix, iy, ix + icBox, iy + icBox, boxPaint);
            borderPaint.setStrokeWidth(Math.max(1f, 0.7f * dp));
            borderPaint.setColor(0x30FFFFFF);
            c.drawRect(ix, iy, ix + icBox, iy + icBox, borderPaint);
            if (logoBitmap != null) {
                float pad = 2f * dp * sc;
                tmpRect.set(ix + pad, iy + pad, ix + icBox - pad, iy + icBox - pad);
                c.drawBitmap(logoBitmap, null, tmpRect, bgPaint);
            }
            float tx = ix + icBox + 5f * dp * sc;
            textPaint.setTextSize(8.0f * dp * sc);
            textPaint.setFakeBoldText(true);
            textPaint.setColor(0xFFF8FAFC);
            c.drawText("mc.minevex.site", tx, r.top + 10.5f * dp * sc, textPaint);
            subPaint.setTextSize(6.8f * dp * sc);
            subPaint.setFakeBoldText(false);
            subPaint.setColor(0xFF34D399);
            c.drawText("Port 25565 · 24ms", tx, r.top + 20f * dp * sc, subPaint);
        }

        private void drawKeystrokes(Canvas c, RectF r, float sc, float dp, int bgAlpha, int accentCol, boolean isSel) {
            float gap = 2f * dp * sc;
            float kw = (r.width() - gap * 2f) / 3f;
            float kh = 15f * dp * sc;
            float y0 = r.top;
            int idleBg = Color.argb(bgAlpha, 9, 11, 16);
            int pressedBg = Color.argb(Math.min(240, bgAlpha + 25), Color.red(accentCol), Color.green(accentCol), Color.blue(accentCol));
            drawKeyCap(c, r.left + kw + gap, y0, kw, kh, "W", pressedBg, 0xFFFFFFFF, accentCol, sc, dp);
            float y1 = y0 + kh + gap;
            drawKeyCap(c, r.left, y1, kw, kh, "A", idleBg, 0xFFE2E8F0, 0x2CFFFFFF, sc, dp);
            drawKeyCap(c, r.left + kw + gap, y1, kw, kh, "S", idleBg, 0xFFE2E8F0, 0x2CFFFFFF, sc, dp);
            drawKeyCap(c, r.left + (kw + gap) * 2f, y1, kw, kh, "D", idleBg, 0xFFE2E8F0, 0x2CFFFFFF, sc, dp);
            float y2 = y1 + kh + gap;
            float mw = (r.width() - gap) * 0.5f;
            float mh = 13f * dp * sc;
            drawKeyCap(c, r.left, y2, mw, mh, "LMB", idleBg, 0xFFCBD5E1, 0x2CFFFFFF, sc * 0.85f, dp);
            drawKeyCap(c, r.left + mw + gap, y2, mw, mh, "RMB", idleBg, 0xFFCBD5E1, 0x2CFFFFFF, sc * 0.85f, dp);
            float y3 = y2 + mh + gap;
            drawKeyCap(c, r.left, y3, r.width(), 11f * dp * sc, "SPACE", idleBg, 0xFFCBD5E1, 0x2CFFFFFF, sc * 0.8f, dp);
            if (isSel) {
                borderPaint.setStrokeWidth(1.3f * dp);
                borderPaint.setColor(UiKit.ACCENT);
                c.drawRect(r.left - 2f, r.top - 2f, r.right + 2f, r.bottom + 2f, borderPaint);
            }
        }

        private void drawKeyCap(Canvas c, float x, float y, float w, float h, String lbl, int bg, int fg, int borderCol, float sc, float dp) {
            boxPaint.setColor(bg);
            c.drawRect(x, y, x + w, y + h, boxPaint);
            borderPaint.setStrokeWidth(Math.max(1f, 0.8f * dp));
            borderPaint.setColor(borderCol);
            c.drawRect(x, y, x + w, y + h, borderPaint);
            textPaint.setTextSize(7.2f * dp * sc);
            textPaint.setFakeBoldText(true);
            textPaint.setColor(fg);
            float tw = textPaint.measureText(lbl);
            float ty = y + h * 0.5f - (textPaint.descent() + textPaint.ascent()) * 0.5f;
            c.drawText(lbl, x + (w - tw) * 0.5f, ty, textPaint);
        }

        private void drawArmorBoxes(Canvas c, RectF r, float sc, float dp, int bgAlpha, int accentCol, boolean boxed, boolean isSel) {
            String[] pieces = new String[] { "Helm", "Chest", "Boots" };
            String[] durs = new String[] { "100%", "96%", "92%" };
            float gap = 2f * dp * sc;
            float rowH = (r.height() - gap * 2f) / 3f;
            for (int i = 0; i < 3; i++) {
                float ry = r.top + i * (rowH + gap);
                if (boxed) {
                    drawInGameBox(c, r.left, ry, r.width(), rowH, bgAlpha, accentCol, true, false, dp);
                }
                textPaint.setTextSize(7.2f * dp * sc);
                textPaint.setFakeBoldText(true);
                float ty = ry + rowH * 0.5f - (textPaint.descent() + textPaint.ascent()) * 0.5f;
                textPaint.setColor(0xFF94A3B8);
                c.drawText(pieces[i], r.left + 5.5f * dp * sc, ty, textPaint);
                textPaint.setColor(0xFF34D399);
                float dw = textPaint.measureText(durs[i]);
                c.drawText(durs[i], r.right - dw - 4f * dp * sc, ty, textPaint);
            }
            if (isSel) {
                borderPaint.setStrokeWidth(1.3f * dp);
                borderPaint.setColor(UiKit.ACCENT);
                c.drawRect(r.left - 2f, r.top - 2f, r.right + 2f, r.bottom + 2f, borderPaint);
            }
        }

        private void drawPotionBoxes(Canvas c, RectF r, float sc, float dp, int bgAlpha, int accentCol, boolean boxed, boolean isSel) {
            String[] names = new String[] { "Speed II", "Regen" };
            String[] times = new String[] { "45s", "12s" };
            float gap = 2f * dp * sc;
            float rowH = (r.height() - gap) * 0.5f;
            for (int i = 0; i < 2; i++) {
                float ry = r.top + i * (rowH + gap);
                if (boxed) {
                    drawInGameBox(c, r.left, ry, r.width(), rowH, bgAlpha, accentCol, true, false, dp);
                }
                textPaint.setTextSize(7.3f * dp * sc);
                textPaint.setFakeBoldText(true);
                float ty = ry + rowH * 0.5f - (textPaint.descent() + textPaint.ascent()) * 0.5f;
                textPaint.setColor(0xFFF8FAFC);
                c.drawText(names[i], r.left + 5.5f * dp * sc, ty, textPaint);
                textPaint.setColor(0xFFC084FC);
                float tw = textPaint.measureText(times[i]);
                c.drawText(times[i], r.right - tw - 4f * dp * sc, ty, textPaint);
            }
            if (isSel) {
                borderPaint.setStrokeWidth(1.3f * dp);
                borderPaint.setColor(UiKit.ACCENT);
                c.drawRect(r.left - 2f, r.top - 2f, r.right + 2f, r.bottom + 2f, borderPaint);
            }
        }

        private void drawInventoryBox(Canvas c, RectF r, float sc, float dp, int bgAlpha, int accentCol, boolean isSel) {
            // Exact in-game MinevexClientMod Inventory card: dark box + 2px top accent bar + 9x3 grid + 5 equip boxes
            boxPaint.setColor(Color.argb(bgAlpha, 9, 11, 16));
            c.drawRect(r, boxPaint);
            borderPaint.setStrokeWidth(Math.max(1f, (isSel ? 1.4f : 0.85f) * dp));
            borderPaint.setColor(isSel ? UiKit.ACCENT : 0x2CFFFFFF);
            c.drawRect(r, borderPaint);
            boxPaint.setColor(accentCol);
            c.drawRect(r.left, r.top, r.right, r.top + Math.max(2f, 1.8f * dp), boxPaint);

            textPaint.setTextSize(6.6f * dp * sc);
            textPaint.setFakeBoldText(true);
            textPaint.setColor(0xFFF8FAFC);
            c.drawText("Inventory", r.left + 4f * dp * sc, r.top + 9.5f * dp * sc, textPaint);
            subPaint.setTextSize(6.4f * dp * sc);
            subPaint.setColor(0xFF94A3B8);
            c.drawText("6/27", r.right - 18f * dp * sc, r.top + 9.5f * dp * sc, subPaint);

            // 9x3 recessed inventory slot boxes
            float gx = r.left + 4f * dp * sc;
            float gy = r.top + 12.5f * dp * sc;
            float cell = 8.4f * dp * sc;
            float gap = 1.4f * dp * sc;
            int[] sampleColors = new int[] { 0xFF38BDF8, 0xFF34D399, 0xFFFBBF24, 0xFFA855F7, 0xFFFB7185, 0xFFE2E8F0 };
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 9; col++) {
                    float sx = gx + col * (cell + gap);
                    float sy = gy + row * (cell + gap);
                    boxPaint.setColor(0x66161B28);
                    c.drawRect(sx, sy, sx + cell, sy + cell, boxPaint);
                    borderPaint.setStrokeWidth(Math.max(0.7f, 0.55f * dp));
                    borderPaint.setColor(0x24FFFFFF);
                    c.drawRect(sx, sy, sx + cell, sy + cell, borderPaint);
                    int idx = row * 9 + col;
                    if (idx < sampleColors.length) {
                        boxPaint.setColor(sampleColors[idx]);
                        float p = 1.8f * dp * sc;
                        c.drawRect(sx + p, sy + p, sx + cell - p, sy + cell - p, boxPaint);
                    }
                }
            }
            // Right mini equip column (4 armor + offhand)
            float ex = gx + 9 * (cell + gap) + 2.5f * dp * sc;
            float eqSz = 5.4f * dp * sc;
            for (int e = 0; e < 4; e++) {
                float ey = gy + e * (eqSz + 1.2f * dp * sc);
                boxPaint.setColor(0x88161B28);
                c.drawRect(ex, ey, ex + eqSz, ey + eqSz, boxPaint);
                borderPaint.setColor(0x30A855F7);
                c.drawRect(ex, ey, ex + eqSz, ey + eqSz, borderPaint);
            }
        }

        private void drawCrosshair(Canvas c, RectF r, float sc, float dp, int accentCol, boolean isSel) {
            float cx = r.centerX();
            float cy = r.centerY();
            float arm = 5.5f * dp * sc;
            float gap = 2.2f * dp * sc;
            boxPaint.setColor(0xFFF8FAFC);
            float th = Math.max(1.2f, 1.3f * dp * sc);
            c.drawRect(cx - arm, cy - th * 0.5f, cx - gap, cy + th * 0.5f, boxPaint);
            c.drawRect(cx + gap, cy - th * 0.5f, cx + arm, cy + th * 0.5f, boxPaint);
            c.drawRect(cx - th * 0.5f, cy - arm, cx + th * 0.5f, cy - gap, boxPaint);
            c.drawRect(cx - th * 0.5f, cy + gap, cx + th * 0.5f, cy + arm, boxPaint);
            boxPaint.setColor(accentCol);
            c.drawRect(cx - th * 0.6f, cy - th * 0.6f, cx + th * 0.6f, cy + th * 0.6f, boxPaint);
            if (isSel) {
                borderPaint.setStrokeWidth(1.2f * dp);
                borderPaint.setColor(UiKit.ACCENT);
                c.drawRect(r, borderPaint);
            }
        }

        private static String[] widgetLabelValue(String id) {
            if ("fps".equals(id)) return new String[] { "FPS", "240" };
            if ("cps".equals(id)) return new String[] { "CPS", "12 | 9" };
            if ("coords".equals(id)) return new String[] { "XYZ", "124 64 -88 (N)" };
            if ("nether-coords".equals(id)) return new String[] { "NETHER", "15, -11" };
            if ("toggle-sprint".equals(id)) return new String[] { "SPRINT", "Toggled" };
            if ("reach".equals(id)) return new String[] { "REACH", "2.84 b" };
            if ("combo".equals(id)) return new String[] { "COMBO", "4 Hits" };
            if ("totems".equals(id)) return new String[] { "TOTEMS", "3" };
            if ("crystals".equals(id)) return new String[] { "CPVP", "32C · 64O" };
            if ("arrows".equals(id)) return new String[] { "ARROWS", "64" };
            if ("pearls".equals(id)) return new String[] { "PVP", "16P · 8G" };
            if ("stopwatch".equals(id)) return new String[] { "TIME", "04:12" };
            if ("speed".equals(id)) return new String[] { "SPEED", "5.61 b/s" };
            if ("biome".equals(id)) return new String[] { "BIOME", "Plains" };
            if ("ram".equals(id)) return new String[] { "RAM", "48% (740MB)" };
            if ("clock".equals(id)) return new String[] { "CLOCK", "02:45 PM" };
            return new String[] { id.toUpperCase(Locale.US), "" };
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 4 || h <= 4) return false;
            float x = event.getX();
            float y = event.getY();

            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    draggingItem = null;
                    for (int i = modules.size() - 1; i >= 0; i--) {
                        HudModItem m = modules.get(i);
                        RectF r = hitBoxes.get(m.id);
                        if (r != null && r.contains(x, y)) {
                            draggingItem = m;
                            selected = m;
                            dragOffX = x - r.left;
                            dragOffY = y - r.top;
                            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                            if (listener != null) listener.onChanged(selected);
                            invalidate();
                            return true;
                        }
                    }
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (draggingItem != null) {
                        float nx = ((x - dragOffX) / w) * 100f;
                        float ny = ((y - dragOffY) / h) * 100f;
                        if (snapEnabled) {
                            nx = Math.round(nx / 2f) * 2f;
                            ny = Math.round(ny / 2f) * 2f;
                        }
                        draggingItem.x = Math.max(0f, Math.min(92f, nx));
                        draggingItem.y = Math.max(0f, Math.min(90f, ny));
                        invalidate();
                        if (listener != null) listener.onChanged(draggingItem);
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (draggingItem != null) {
                        draggingItem = null;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                        return true;
                    }
                    return false;
            }
            return super.onTouchEvent(event);
        }
    }

    private static int parseColorSafe(String hex, int fallback) {
        try { return Color.parseColor(hex); } catch (Throwable ignored) { return fallback; }
    }

    private static LinearLayout makeCompactHudBtn(Context ctx, String iconName, String label, boolean primary, View.OnClickListener click) {
        LinearLayout btn = new LinearLayout(ctx);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(primary ? UiKit.accentBtnBg(ctx) : UiKit.ghostBtnBg(ctx));
        btn.setPadding(UiKit.dp(ctx, 6), UiKit.dp(ctx, 4), UiKit.dp(ctx, 6), UiKit.dp(ctx, 4));
        int fg = primary ? UiKit.ON_ACCENT : UiKit.TEXT;
        if (iconName != null) {
            UiKit.VectorIconView ic = new UiKit.VectorIconView(ctx, iconName, fg);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 11), UiKit.dp(ctx, 11));
            if (label != null && !label.isEmpty()) iLp.rightMargin = UiKit.dp(ctx, 4);
            btn.addView(ic, iLp);
        }
        if (label != null && !label.isEmpty()) {
            btn.addView(UiKit.text(ctx, label, 8.3f, fg, true));
        }
        UiKit.attachSpringTouch(btn);
        if (click != null) btn.setOnClickListener(click);
        return btn;
    }

    static void populatePvpHudStudioPane(final MainActivity act, final FrameLayout host) {
        if (host == null) return;
        host.removeAllViews();

        final List<HudModItem> modules = loadHudModules(act);
        final HudModItem[] selectedRef = new HudModItem[] { modules.get(0) };
        final boolean[] showVisuals = new boolean[] { false };
        final boolean[] gridOn = new boolean[] { true };
        final boolean[] snapOn = new boolean[] { true };

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        host.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top Bar: Compact PvP HUD Studio controls
        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.bottomMargin = UiKit.dp(act, 5);

        LinearLayout tTitle = new LinearLayout(act);
        tTitle.setOrientation(LinearLayout.VERTICAL);
        tTitle.addView(UiKit.text(act, "PvP HUD Studio", 12.5f, UiKit.TEXT, true));
        tTitle.addView(UiKit.text(act, "Drag widgets on the live viewport or press Right Shift in-game.", 8.2f, UiKit.MUTED, false));
        top.addView(tTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final LinearLayout listCol = new LinearLayout(act);
        listCol.setOrientation(LinearLayout.VERTICAL);

        final TextView inspName = UiKit.text(act, "FPS Counter", 10f, UiKit.TEXT, true);
        final TextView inspPos = UiKit.text(act, "X 3.0% · Y 5.0%", 7.8f, UiKit.DIM, false);
        final UiKit.PillToggleView inspToggle = new UiKit.PillToggleView(act, true);
        final TextView inspScaleVal = UiKit.text(act, "1.00x", 8.2f, UiKit.ACCENT_LIGHT, true);
        final SeekBar inspScaleSeek = new SeekBar(act);
        inspScaleSeek.setMax(140);
        final TextView inspOpacVal = UiKit.text(act, "85%", 8.2f, UiKit.ACCENT_LIGHT, true);
        final SeekBar inspOpacSeek = new SeekBar(act);
        inspOpacSeek.setMax(100);
        final TextView darkBoxBtn = makeTinyPill(act, "Dark Box", true);
        darkBoxBtn.setTextSize(8.2f);
        darkBoxBtn.setPadding(UiKit.dp(act, 7), UiKit.dp(act, 3), UiKit.dp(act, 7), UiKit.dp(act, 3));
        final View[] swatchViews = new View[HUD_SWATCHES.length];

        final PvpHudCanvasView[] canvasHolder = new PvpHudCanvasView[1];
        final Runnable[] refreshInspectorRef = new Runnable[1];
        final Runnable[] renderListRef = new Runnable[1];

        refreshInspectorRef[0] = new Runnable() {
            @Override public void run() {
                HudModItem s = selectedRef[0];
                if (s == null) return;
                inspName.setText(s.label);
                inspPos.setText(String.format(Locale.US, "X %.1f%% · Y %.1f%%", s.x, s.y));
                inspToggle.setChecked(s.enabled, false);
                inspScaleVal.setText(String.format(Locale.US, "%.2fx", s.scale));
                inspScaleSeek.setProgress(Math.max(0, Math.min(140, Math.round((s.scale - 0.60f) * 100f))));
                inspOpacVal.setText(Math.round(s.opacity * 100f) + "%");
                inspOpacSeek.setProgress(Math.max(0, Math.min(100, Math.round(s.opacity * 100f))));
                styleTinyPill(act, darkBoxBtn, s.boxed);
                darkBoxBtn.setPadding(UiKit.dp(act, 7), UiKit.dp(act, 3), UiKit.dp(act, 7), UiKit.dp(act, 3));
                for (int i = 0; i < HUD_SWATCH_HEX.length; i++) {
                    if (swatchViews[i] != null) {
                        boolean eq = HUD_SWATCH_HEX[i].equalsIgnoreCase(s.color);
                        swatchViews[i].setBackground(UiKit.rounded(act, HUD_SWATCHES[i], eq ? 0xFFFFFFFF : 0x44FFFFFF, 9));
                    }
                }
            }
        };

        final PvpHudCanvasView hudCanvas = new PvpHudCanvasView(act, modules, selectedRef[0],
                new PvpHudCanvasView.OnSelectionListener() {
                    @Override public void onChanged(HudModItem sel) {
                        selectedRef[0] = sel;
                        refreshInspectorRef[0].run();
                    }
                });
        canvasHolder[0] = hudCanvas;

        // Preset group: Minimal | Competitive | Clean (compact)
        LinearLayout presetWrap = new LinearLayout(act);
        presetWrap.setOrientation(LinearLayout.HORIZONTAL);
        presetWrap.setBackground(UiKit.rounded(act, UiKit.BG_SURFACE, UiKit.BORDER, 6));
        int psp = UiKit.dp(act, 1);
        presetWrap.setPadding(psp, psp, psp, psp);
        String[] prLabels = new String[] { "Minimal", "Competitive", "Clean" };
        for (int i = 0; i < 3; i++) {
            final int pIdx = i;
            TextView pb = UiKit.text(act, prLabels[i], 8.2f, UiKit.MUTED, true);
            pb.setPadding(UiKit.dp(act, 6), UiKit.dp(act, 4), UiKit.dp(act, 6), UiKit.dp(act, 4));
            UiKit.attachSpringTouch(pb);
            pb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    for (HudModItem m : modules) {
                        if (pIdx == 0) { // Minimal
                            m.enabled = "fps".equals(m.id) || "server".equals(m.id) || "toggle-sprint".equals(m.id) || "fullbright".equals(m.id);
                        } else if (pIdx == 1) { // Competitive
                            m.enabled = "fps".equals(m.id) || "cps".equals(m.id) || "keystrokes".equals(m.id)
                                    || "server".equals(m.id) || "armor".equals(m.id) || "potions".equals(m.id)
                                    || "inventory".equals(m.id) || "toggle-sprint".equals(m.id) || "zoom".equals(m.id)
                                    || "fullbright".equals(m.id) || "hit-color".equals(m.id) || "low-fire".equals(m.id);
                        } else { // Clean
                            m.enabled = "fps".equals(m.id) || "coords".equals(m.id) || "stopwatch".equals(m.id)
                                    || "toggle-sprint".equals(m.id) || "fullbright".equals(m.id);
                        }
                    }
                    hudCanvas.invalidate();
                    refreshInspectorRef[0].run();
                    if (renderListRef[0] != null) renderListRef[0].run();
                    saveHudModules(act, modules);
                    act.toast("Applied " + prLabels[pIdx] + " HUD preset");
                }
            });
            presetWrap.addView(pb);
        }
        top.addView(presetWrap);

        // Compact Grid toggle pill
        final LinearLayout gridBtn = makeCompactHudBtn(act, "grid", "Grid", true, null);
        gridBtn.setBackground(UiKit.rounded(act, UiKit.ACCENT_TINT, UiKit.ACCENT, 6));
        gridBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                gridOn[0] = !gridOn[0];
                hudCanvas.setShowGrid(gridOn[0]);
                gridBtn.setBackground(gridOn[0]
                        ? UiKit.rounded(act, UiKit.ACCENT_TINT, UiKit.ACCENT, 6)
                        : UiKit.ghostBtnBg(act));
            }
        });
        LinearLayout.LayoutParams gbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gbLp.leftMargin = UiKit.dp(act, 4);
        top.addView(gridBtn, gbLp);

        // Compact Snap toggle pill
        final LinearLayout snapBtn = makeCompactHudBtn(act, "magnet", "Snap", true, null);
        snapBtn.setBackground(UiKit.rounded(act, 0xFF0E293B, 0xFF38BDF8, 6));
        snapBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                snapOn[0] = !snapOn[0];
                hudCanvas.setSnapEnabled(snapOn[0]);
                snapBtn.setBackground(snapOn[0]
                        ? UiKit.rounded(act, 0xFF0E293B, 0xFF38BDF8, 6)
                        : UiKit.ghostBtnBg(act));
            }
        });
        LinearLayout.LayoutParams snLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        snLp.leftMargin = UiKit.dp(act, 4);
        top.addView(snapBtn, snLp);

        // Compact Reset positions icon button
        FrameLayout resetAllBtn = makeSquareIconBtn(act, "reset", UiKit.MUTED, UiKit.BG_SURFACE, UiKit.BORDER, 22,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        for (HudModItem m : modules) {
                            m.x = m.defX; m.y = m.defY; m.scale = 1.0f; m.opacity = 0.85f;
                        }
                        hudCanvas.invalidate();
                        refreshInspectorRef[0].run();
                        act.toast("Reset HUD widget positions");
                    }
                });
        LinearLayout.LayoutParams raLp = new LinearLayout.LayoutParams(UiKit.dp(act, 22), UiKit.dp(act, 22));
        raLp.leftMargin = UiKit.dp(act, 4);
        top.addView(resetAllBtn, raLp);

        // Compact Save HUD button
        LinearLayout saveBtn = makeCompactHudBtn(act, "save", "Save HUD", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean ok = saveHudModules(act, modules);
                act.toast(ok ? "Saved PvP HUD to " + act.store.getActiveProfile().name : "Could not save HUD config");
            }
        });
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        svLp.leftMargin = UiKit.dp(act, 4);
        top.addView(saveBtn, svLp);
        root.addView(top, tLp);

        // 2-Column Body: Left Live Draggable Viewport (62%) | Right Compact Inspector + Module Switcher (38%)
        LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // LEFT: Draggable Viewport Frame
        LinearLayout leftCard = new LinearLayout(act);
        leftCard.setOrientation(LinearLayout.VERTICAL);
        leftCard.setBackground(UiKit.rounded(act, UiKit.BG_CARD, UiKit.BORDER, 10));
        leftCard.setClipToOutline(true);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.48f);
        lLp.rightMargin = UiKit.dp(act, 7);

        GradientDrawable topGlow = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] { UiKit.ACCENT, 0xFF3B82F6, UiKit.ACCENT_SOFT }
        );
        View glowBar = new View(act);
        glowBar.setBackground(topGlow);
        leftCard.addView(glowBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 2)));

        leftCard.addView(hudCanvas, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout tipBar = new LinearLayout(act);
        tipBar.setOrientation(LinearLayout.HORIZONTAL);
        tipBar.setGravity(Gravity.CENTER_VERTICAL);
        tipBar.setBackgroundColor(UiKit.BG_SURFACE);
        tipBar.setPadding(UiKit.dp(act, 8), UiKit.dp(act, 4), UiKit.dp(act, 8), UiKit.dp(act, 4));
        tipBar.addView(UiKit.text(act, "Tip: Touch & drag widgets directly on the preview.", 8.0f, UiKit.MUTED, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView rsTag = UiKit.text(act, "In-game: Right Shift", 7.8f, UiKit.TEXT_SECONDARY, true);
        rsTag.setBackground(UiKit.rounded(act, UiKit.BG_ELEVATED, UiKit.BORDER, 4));
        rsTag.setPadding(UiKit.dp(act, 5), UiKit.dp(act, 2), UiKit.dp(act, 5), UiKit.dp(act, 2));
        tipBar.addView(rsTag);
        leftCard.addView(tipBar);
        body.addView(leftCard, lLp);

        // RIGHT: Compact Inspector Card + Tabbed HUD Modules / PvP Visuals Switcher
        LinearLayout rightCard = new LinearLayout(act);
        rightCard.setOrientation(LinearLayout.VERTICAL);
        rightCard.setBackground(UiKit.cardBg(act));
        rightCard.setPadding(UiKit.dp(act, 8), UiKit.dp(act, 6), UiKit.dp(act, 8), UiKit.dp(act, 6));

        // Inspector Row 1: Widget Name + X/Y + Compact Toggle
        LinearLayout inspTop = new LinearLayout(act);
        inspTop.setOrientation(LinearLayout.HORIZONTAL);
        inspTop.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout inspTxt = new LinearLayout(act);
        inspTxt.setOrientation(LinearLayout.VERTICAL);
        inspTxt.addView(inspName);
        inspTxt.addView(inspPos);
        inspTop.addView(inspTxt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        inspToggle.setOnCheckedChangeListener(new UiKit.PillToggleView.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(UiKit.PillToggleView view, boolean checked) {
                if (selectedRef[0] != null) {
                    selectedRef[0].enabled = checked;
                    hudCanvas.invalidate();
                    if (renderListRef[0] != null) renderListRef[0].run();
                }
            }
        });
        inspTop.addView(inspToggle, new LinearLayout.LayoutParams(UiKit.dp(act, 30), UiKit.dp(act, 16)));
        rightCard.addView(inspTop);

        // Inspector Row 2: Scale & Opacity side-by-side sliders
        LinearLayout slidersRow = new LinearLayout(act);
        slidersRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams slrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slrLp.topMargin = UiKit.dp(act, 4);

        LinearLayout scCol = new LinearLayout(act);
        scCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout scHdr = new LinearLayout(act);
        scHdr.setOrientation(LinearLayout.HORIZONTAL);
        scHdr.addView(UiKit.text(act, "Scale", 8.0f, UiKit.MUTED, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        scHdr.addView(inspScaleVal);
        scCol.addView(scHdr);
        inspScaleSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (!fromUser || selectedRef[0] == null) return;
                selectedRef[0].scale = 0.60f + (p / 100f);
                inspScaleVal.setText(String.format(Locale.US, "%.2fx", selectedRef[0].scale));
                hudCanvas.invalidate();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        scCol.addView(inspScaleSeek, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 22)));
        LinearLayout.LayoutParams sccLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sccLp.rightMargin = UiKit.dp(act, 4);
        slidersRow.addView(scCol, sccLp);

        LinearLayout opCol = new LinearLayout(act);
        opCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout opHdr = new LinearLayout(act);
        opHdr.setOrientation(LinearLayout.HORIZONTAL);
        opHdr.addView(UiKit.text(act, "Opacity", 8.0f, UiKit.MUTED, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        opHdr.addView(inspOpacVal);
        opCol.addView(opHdr);
        inspOpacSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (!fromUser || selectedRef[0] == null) return;
                selectedRef[0].opacity = p / 100f;
                inspOpacVal.setText(p + "%");
                hudCanvas.invalidate();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        opCol.addView(inspOpacSeek, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 22)));
        slidersRow.addView(opCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rightCard.addView(slidersRow, slrLp);

        // Inspector Row 3: Compact Color Swatches + Reset icon + Dark Box toggle
        LinearLayout swRow = new LinearLayout(act);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams swrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swrLp.topMargin = UiKit.dp(act, 3);
        swrLp.bottomMargin = UiKit.dp(act, 5);

        for (int i = 0; i < HUD_SWATCHES.length; i++) {
            final int sIdx = i;
            View dot = new View(act);
            dot.setBackground(UiKit.rounded(act, HUD_SWATCHES[i], 0x44FFFFFF, 9));
            UiKit.attachSpringTouch(dot);
            dot.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (selectedRef[0] != null) {
                        selectedRef[0].color = HUD_SWATCH_HEX[sIdx];
                        hudCanvas.invalidate();
                        refreshInspectorRef[0].run();
                    }
                }
            });
            swatchViews[i] = dot;
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(UiKit.dp(act, 14), UiKit.dp(act, 14));
            if (i > 0) dLp.leftMargin = UiKit.dp(act, 4);
            swRow.addView(dot, dLp);
        }
        swRow.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));

        FrameLayout resetOneBtn = makeSquareIconBtn(act, "reset", UiKit.MUTED, UiKit.BG_SURFACE, UiKit.BORDER, 20,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        HudModItem s = selectedRef[0];
                        if (s != null) {
                            s.x = s.defX; s.y = s.defY; s.scale = 1.0f; s.opacity = 0.85f; s.boxed = true;
                            hudCanvas.invalidate();
                            refreshInspectorRef[0].run();
                        }
                    }
                });
        LinearLayout.LayoutParams roLp = new LinearLayout.LayoutParams(UiKit.dp(act, 20), UiKit.dp(act, 20));
        roLp.rightMargin = UiKit.dp(act, 4);
        swRow.addView(resetOneBtn, roLp);

        darkBoxBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (selectedRef[0] != null) {
                    selectedRef[0].boxed = !selectedRef[0].boxed;
                    hudCanvas.invalidate();
                    refreshInspectorRef[0].run();
                }
            }
        });
        swRow.addView(darkBoxBtn);
        rightCard.addView(swRow, swrLp);

        // Compact Segmented Tabs: HUD Modules | PvP Visuals
        LinearLayout seg = new LinearLayout(act);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(UiKit.rounded(act, UiKit.BG_SURFACE, UiKit.BORDER, 6));
        int sp = UiKit.dp(act, 1);
        seg.setPadding(sp, sp, sp, sp);

        int hudCount = 0;
        int visCount = 0;
        for (HudModItem m : modules) {
            if ("hud".equals(m.category)) hudCount++; else visCount++;
        }
        final TextView tabHud = UiKit.text(act, "HUD Modules (" + hudCount + ")", 8.4f, UiKit.TEXT, true);
        tabHud.setGravity(Gravity.CENTER);
        tabHud.setPadding(UiKit.dp(act, 5), UiKit.dp(act, 4), UiKit.dp(act, 5), UiKit.dp(act, 4));
        final TextView tabVis = UiKit.text(act, "PvP & Perf (" + visCount + ")", 8.4f, UiKit.MUTED, true);
        tabVis.setGravity(Gravity.CENTER);
        tabVis.setPadding(UiKit.dp(act, 5), UiKit.dp(act, 4), UiKit.dp(act, 5), UiKit.dp(act, 4));
        seg.addView(tabHud, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        seg.addView(tabVis, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.bottomMargin = UiKit.dp(act, 5);
        rightCard.addView(seg, segLp);

        ScrollView listScroll = new ScrollView(act);
        listScroll.setVerticalScrollBarEnabled(false);
        listScroll.addView(listCol);
        rightCard.addView(listScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        body.addView(rightCard, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        renderListRef[0] = new Runnable() {
            @Override public void run() {
                UiKit.applySegmentStyle(tabHud, !showVisuals[0]);
                UiKit.applySegmentStyle(tabVis, showVisuals[0]);
                listCol.removeAllViews();
                String wantCat = showVisuals[0] ? "visual" : "hud";
                for (int i = 0; i < modules.size(); i++) {
                    final HudModItem m = modules.get(i);
                    if (!wantCat.equals(m.category)) continue;
                    boolean isSel = (selectedRef[0] != null && selectedRef[0].id.equals(m.id));
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setBackground(UiKit.rounded(act,
                            isSel ? UiKit.BG_ELEVATED : UiKit.BG_SURFACE,
                            isSel ? UiKit.ACCENT : UiKit.BORDER, 6));
                    row.setPadding(UiKit.dp(act, 7), UiKit.dp(act, 4), UiKit.dp(act, 7), UiKit.dp(act, 4));
                    LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rLp.bottomMargin = UiKit.dp(act, 3);

                    row.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            selectedRef[0] = m;
                            hudCanvas.setSelected(m);
                            refreshInspectorRef[0].run();
                            renderListRef[0].run();
                        }
                    });
                    row.addView(UiKit.text(act, m.label, 9.0f, UiKit.TEXT, true),
                            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    UiKit.PillToggleView tog = new UiKit.PillToggleView(act, m.enabled);
                    tog.setOnCheckedChangeListener(new UiKit.PillToggleView.OnCheckedChangeListener() {
                        @Override public void onCheckedChanged(UiKit.PillToggleView view, boolean checked) {
                            m.enabled = checked;
                            selectedRef[0] = m;
                            hudCanvas.setSelected(m);
                            hudCanvas.invalidate();
                            refreshInspectorRef[0].run();
                            // Auto-save every toggle: toggling a module off must stick
                            // even if the player launches without tapping Save HUD.
                            saveHudModules(act, modules);
                        }
                    });
                    row.addView(tog, new LinearLayout.LayoutParams(
                            UiKit.dp(act, 28), UiKit.dp(act, 15)));
                    listCol.addView(row, rLp);
                }
            }
        };

        tabHud.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showVisuals[0] = false; renderListRef[0].run(); }
        });
        tabVis.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showVisuals[0] = true; renderListRef[0].run(); }
        });

        refreshInspectorRef[0].run();
        renderListRef[0].run();
    }

    // ==================== 3. APPROVED ACCOUNTS PAGE (2-COLUMN CLEAN SPLIT + DIRECT PROVIDER LOGOS) ====================

    private static int selectedAccountProvider = 1; // 0 = Microsoft, 1 = Ely.by, 2 = Offline

    private static View makeProviderLogo(MainActivity act, final String type, int dpSize) {
        if ("microsoft".equals(type)) {
            MicrosoftLogoView v = new MicrosoftLogoView(act);
            v.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(act, dpSize), UiKit.dp(act, dpSize)));
            return v;
        }
        if ("elyby".equals(type)) {
            ElyByLogoView v = new ElyByLogoView(act);
            v.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(act, dpSize), UiKit.dp(act, dpSize)));
            return v;
        }
        View v = new View(act) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c) {
                float w = getWidth(), h = getHeight();
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.6f, w * 0.11f));
                p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                p.setColor(0xFFD4D4D8);
                c.drawArc(new android.graphics.RectF(w * 0.16f, h * 0.42f, w * 0.84f, h * 1.05f), 225, 90, false, p);
                c.drawLine(w * 0.14f, h * 0.14f, w * 0.86f, h * 0.86f, p);
                p.setStyle(android.graphics.Paint.Style.FILL);
                c.drawCircle(w * 0.5f, h * 0.82f, w * 0.09f, p);
            }
        };
        v.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(act, dpSize), UiKit.dp(act, dpSize)));
        return v;
    }

    static void populateAccountsPage(final MainActivity act, final FrameLayout host) {
        if (host == null) return;
        host.removeAllViews();

        LinearLayout split = new LinearLayout(act);
        split.setOrientation(LinearLayout.HORIZONTAL);
        split.setPadding(UiKit.dp(act, 2), UiKit.dp(act, 2), UiKit.dp(act, 2), UiKit.dp(act, 4));
        host.addView(split, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // LEFT PANEL: Saved Accounts
        LinearLayout leftPanel = new LinearLayout(act);
        leftPanel.setOrientation(LinearLayout.VERTICAL);
        leftPanel.setBackground(UiKit.rounded(act, 0xE0111114, 0x1CFFFFFF, 18));
        leftPanel.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 12), UiKit.dp(act, 14), UiKit.dp(act, 12));
        LinearLayout.LayoutParams lpParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.0f);
        lpParams.rightMargin = UiKit.dp(act, 10);

        List<LauncherStore.Account> accounts = act.store.getAccounts();
        LauncherStore.Account active = act.store.getActiveAccount();

        LinearLayout leftHdr = new LinearLayout(act);
        leftHdr.setOrientation(LinearLayout.HORIZONTAL);
        leftHdr.setGravity(Gravity.CENTER_VERTICAL);
        leftHdr.addView(UiKit.text(act, "Accounts", 15f, 0xFFFFFFFF, true));
        TextView savedCount = UiKit.text(act, accounts.size() + " Saved", 9f, 0xFFA1A1AA, true);
        savedCount.setBackground(UiKit.rounded(act, 0x14FFFFFF, 0x1CFFFFFF, 999));
        savedCount.setPadding(UiKit.dp(act, 8), UiKit.dp(act, 2), UiKit.dp(act, 8), UiKit.dp(act, 2));
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scLp.leftMargin = UiKit.dp(act, 8);
        leftHdr.addView(savedCount, scLp);
        LinearLayout.LayoutParams lhLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lhLp.bottomMargin = UiKit.dp(act, 10);
        leftPanel.addView(leftHdr, lhLp);

        ScrollView listScroll = new ScrollView(act);
        listScroll.setVerticalScrollBarEnabled(false);
        LinearLayout listCol = new LinearLayout(act);
        listCol.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(listCol, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        for (int i = 0; i < accounts.size(); i++) {
            final LauncherStore.Account a = accounts.get(i);
            final boolean isAct = active != null && a.id.equals(active.id);
            final boolean isMs = "microsoft".equals(a.type);
            final boolean isEly = "elyby".equals(a.type);

            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(UiKit.rounded(act,
                    isAct ? 0x208B5CF6 : 0xB818181B,
                    isAct ? 0x9E8B5CF6 : 0x18FFFFFF, 14));
            row.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 9), UiKit.dp(act, 10), UiKit.dp(act, 9));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = UiKit.dp(act, 7);

            ImageView head = new ImageView(act);
            head.setScaleType(ImageView.ScaleType.CENTER_CROP);
            head.setBackground(UiKit.rounded(act, UiKit.BG_SURFACE, 0x29FFFFFF, 9));
            head.setClipToOutline(true);
            act.engine.loadSkinHead(a.username, head);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(UiKit.dp(act, 34), UiKit.dp(act, 34));
            hLp.rightMargin = UiKit.dp(act, 10);
            row.addView(head, hLp);

            LinearLayout info = new LinearLayout(act);
            info.setOrientation(LinearLayout.VERTICAL);
            info.addView(UiKit.text(act, a.username, 12.2f, 0xFFFFFFFF, true));

            LinearLayout provRow = new LinearLayout(act);
            provRow.setOrientation(LinearLayout.HORIZONTAL);
            provRow.setGravity(Gravity.CENTER_VERTICAL);
            View pLogo = makeProviderLogo(act, a.type, 10);
            LinearLayout.LayoutParams plLp = new LinearLayout.LayoutParams(UiKit.dp(act, 10), UiKit.dp(act, 10));
            plLp.rightMargin = UiKit.dp(act, 5);
            provRow.addView(pLogo, plLp);
            provRow.addView(UiKit.text(act, isMs ? "Microsoft" : (isEly ? "Ely.by" : "Offline Mode"), 9.5f, 0xFFA1A1AA, true));
            LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            prLp.topMargin = UiKit.dp(act, 2);
            info.addView(provRow, prLp);
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView useBtn = UiKit.text(act, isAct ? "✓ Active" : "Use", 9.8f, isAct ? 0xFFE9D5FF : 0xFFFAFAFA, true);
            useBtn.setBackground(UiKit.rounded(act, isAct ? 0x3D8B5CF6 : 0x16FFFFFF, isAct ? 0x80A78BFA : 0x24FFFFFF, 9));
            useBtn.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 5), UiKit.dp(act, 10), UiKit.dp(act, 5));
            if (!isAct) {
                UiKit.attachSpringTouch(useBtn);
                useBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        act.store.setActiveAccount(a.id);
                        act.refreshHomeState();
                        act.toast("Switched to " + a.username);
                        populateAccountsPage(act, host);
                    }
                });
            }
            row.addView(useBtn);

            if (accounts.size() > 1) {
                FrameLayout delBtn = makeSquareIconBtn(act, "trash", 0xFFA1A1AA, 0x0EFFFFFF, 0x1CFFFFFF, 28,
                        new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                act.store.removeAccount(a.id);
                                act.refreshHomeState();
                                act.toast("Removed " + a.username);
                                populateAccountsPage(act, host);
                            }
                        });
                LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(UiKit.dp(act, 28), UiKit.dp(act, 28));
                dl.leftMargin = UiKit.dp(act, 6);
                row.addView(delBtn, dl);
            }
            listCol.addView(row, rLp);
        }
        leftPanel.addView(listScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        split.addView(leftPanel, lpParams);

        // RIGHT PANEL: Add Account with 3 Clean Provider Logo Tabs + Direct Large Logo (No green wrapper box!)
        LinearLayout rightPanel = new LinearLayout(act);
        rightPanel.setOrientation(LinearLayout.VERTICAL);
        rightPanel.setBackground(UiKit.rounded(act, 0xE0111114, 0x1CFFFFFF, 18));
        rightPanel.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 12), UiKit.dp(act, 14), UiKit.dp(act, 12));
        LinearLayout.LayoutParams rpParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.05f);

        TextView addHdr = UiKit.text(act, "Add Account", 15f, 0xFFFFFFFF, true);
        LinearLayout.LayoutParams ahLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ahLp.bottomMargin = UiKit.dp(act, 10);
        rightPanel.addView(addHdr, ahLp);

        LinearLayout tabRow = new LinearLayout(act);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trLp.bottomMargin = UiKit.dp(act, 10);
        final String[] provKeys = new String[] { "microsoft", "elyby", "offline" };
        final String[] provNames = new String[] { "Microsoft", "Ely.by", "Offline" };
        for (int pi = 0; pi < 3; pi++) {
            final int idx = pi;
            boolean sel = (selectedAccountProvider == idx);
            LinearLayout pt = new LinearLayout(act);
            pt.setOrientation(LinearLayout.HORIZONTAL);
            pt.setGravity(Gravity.CENTER);
            pt.setBackground(UiKit.rounded(act, sel ? 0x1CFFFFFF : 0xC818181B, sel ? 0xA6A78BFA : 0x1AFFFFFF, 11));
            pt.setPadding(UiKit.dp(act, 6), UiKit.dp(act, 8), UiKit.dp(act, 6), UiKit.dp(act, 8));
            View ic = makeProviderLogo(act, provKeys[pi], 12);
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(UiKit.dp(act, 12), UiKit.dp(act, 12));
            icLp.rightMargin = UiKit.dp(act, 6);
            pt.addView(ic, icLp);
            pt.addView(UiKit.text(act, provNames[pi], 10f, sel ? 0xFFFFFFFF : 0xFFD4D4D8, true));
            UiKit.attachSpringTouch(pt);
            pt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selectedAccountProvider = idx;
                    populateAccountsPage(act, host);
                }
            });
            LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (pi < 2) ptLp.rightMargin = UiKit.dp(act, 6);
            tabRow.addView(pt, ptLp);
        }
        rightPanel.addView(tabRow, trLp);

        // Inner Provider Form Card (Direct Large Crisp Logo — ZERO colored wrapper box!)
        LinearLayout formBox = new LinearLayout(act);
        formBox.setOrientation(LinearLayout.VERTICAL);
        formBox.setBackground(UiKit.rounded(act, 0x9909090B, 0x16FFFFFF, 14));
        formBox.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 13), UiKit.dp(act, 14), UiKit.dp(act, 13));

        String activeKey = provKeys[selectedAccountProvider];
        LinearLayout fHdr = new LinearLayout(act);
        fHdr.setOrientation(LinearLayout.HORIZONTAL);
        fHdr.setGravity(Gravity.CENTER_VERTICAL);
        View bigLogo = makeProviderLogo(act, activeKey, 28);
        LinearLayout.LayoutParams blLp = new LinearLayout.LayoutParams(UiKit.dp(act, 28), UiKit.dp(act, 28));
        blLp.rightMargin = UiKit.dp(act, 10);
        fHdr.addView(bigLogo, blLp);
        LinearLayout fTitles = new LinearLayout(act);
        fTitles.setOrientation(LinearLayout.VERTICAL);
        String titleStr = selectedAccountProvider == 0 ? "Sign in with Microsoft"
                : selectedAccountProvider == 1 ? "Sign in with Ely.by" : "Add Offline Mode";
        String subStr = selectedAccountProvider == 0 ? "Official Xbox Live & Minecraft Java authentication."
                : selectedAccountProvider == 1 ? "Custom skins & capes synced automatically in-game."
                : "Local profile for single-player, LAN, and offline servers.";
        fTitles.addView(UiKit.text(act, titleStr, 12.5f, 0xFFFFFFFF, true));
        fTitles.addView(UiKit.text(act, subStr, 9.5f, 0xFFA1A1AA, false));
        fHdr.addView(fTitles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        formBox.addView(fHdr);

        if (selectedAccountProvider == 2) {
            final EditText offName = new EditText(act);
            offName.setHint("Username (3-16 chars)");
            offName.setHintTextColor(0xFF71717A);
            offName.setTextColor(UiKit.TEXT);
            offName.setTextSize(11.5f);
            offName.setSingleLine(true);
            offName.setBackground(UiKit.rounded(act, 0xE618181B, 0x20FFFFFF, 10));
            offName.setPadding(UiKit.dp(act, 11), UiKit.dp(act, 8), UiKit.dp(act, 11), UiKit.dp(act, 8));
            LinearLayout.LayoutParams onLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 36));
            onLp.topMargin = UiKit.dp(act, 12);
            formBox.addView(offName, onLp);

            formBox.addView(new View(act), new LinearLayout.LayoutParams(1, 0, 1f));

            TextView submitBtn = UiKit.text(act, "Add Offline Profile", 11.2f, 0xFFFFFFFF, true);
            submitBtn.setGravity(Gravity.CENTER);
            submitBtn.setBackground(UiKit.rounded(act, 0xFF7C3AED, 0x2EFFFFFF, 11));
            submitBtn.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 10), UiKit.dp(act, 12), UiKit.dp(act, 10));
            UiKit.attachSpringTouch(submitBtn);
            submitBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String raw = offName.getText().toString().trim();
                    if (raw.length() < 3 || raw.length() > 16) {
                        act.toast("Enter a username (3-16 characters)");
                        return;
                    }
                    LauncherStore.Account created = act.store.addOfflineAccount(raw);
                    act.refreshHomeState();
                    act.toast("Active offline account: " + created.username);
                    populateAccountsPage(act, host);
                }
            });
            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 38));
            sbLp.topMargin = UiKit.dp(act, 10);
            formBox.addView(submitBtn, sbLp);
        } else if (selectedAccountProvider == 1) {
            // Inline Ely.by Login directly inside the Accounts card (ZERO navy floating popup!)
            final EditText elyUser = new EditText(act);
            elyUser.setSingleLine(true);
            elyUser.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            elyUser.setHint("Ely.by username or email");
            elyUser.setHintTextColor(0xFF71717A);
            elyUser.setTextColor(UiKit.TEXT);
            elyUser.setTextSize(11f);
            elyUser.setBackground(UiKit.rounded(act, 0xE618181B, 0x20FFFFFF, 10));
            elyUser.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 7), UiKit.dp(act, 10), UiKit.dp(act, 7));
            LinearLayout.LayoutParams euLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 34));
            euLp.topMargin = UiKit.dp(act, 10);
            formBox.addView(elyUser, euLp);

            LinearLayout passRow = new LinearLayout(act);
            passRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 34));
            prLp.topMargin = UiKit.dp(act, 7);

            final EditText elyPass = new EditText(act);
            elyPass.setSingleLine(true);
            elyPass.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            elyPass.setHint("Password");
            elyPass.setHintTextColor(0xFF71717A);
            elyPass.setTextColor(UiKit.TEXT);
            elyPass.setTextSize(11f);
            elyPass.setBackground(UiKit.rounded(act, 0xE618181B, 0x20FFFFFF, 10));
            elyPass.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 7), UiKit.dp(act, 10), UiKit.dp(act, 7));
            LinearLayout.LayoutParams epLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            epLp.rightMargin = UiKit.dp(act, 6);
            passRow.addView(elyPass, epLp);

            final EditText elyTotp = new EditText(act);
            elyTotp.setSingleLine(true);
            elyTotp.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            elyTotp.setHint("2FA Code (optional)");
            elyTotp.setHintTextColor(0xFF71717A);
            elyTotp.setTextColor(UiKit.TEXT);
            elyTotp.setTextSize(10.8f);
            elyTotp.setBackground(UiKit.rounded(act, 0xE618181B, 0x20FFFFFF, 10));
            elyTotp.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 7), UiKit.dp(act, 10), UiKit.dp(act, 7));
            passRow.addView(elyTotp, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f));
            formBox.addView(passRow, prLp);

            final TextView elyErr = UiKit.text(act, "", 9.5f, 0xFFFCA5A5, false);
            elyErr.setVisibility(View.GONE);
            LinearLayout.LayoutParams eeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            eeLp.topMargin = UiKit.dp(act, 5);
            formBox.addView(elyErr, eeLp);

            formBox.addView(new View(act), new LinearLayout.LayoutParams(1, 0, 1f));

            final TextView submitBtn = UiKit.text(act, "Sign in with Ely.by", 11.2f, 0xFFFFFFFF, true);
            submitBtn.setGravity(Gravity.CENTER);
            submitBtn.setBackground(UiKit.rounded(act, 0xFF7C3AED, 0x2EFFFFFF, 11));
            submitBtn.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 9), UiKit.dp(act, 12), UiKit.dp(act, 9));
            UiKit.attachSpringTouch(submitBtn);
            submitBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    act.authenticateElyByInline(
                            elyUser.getText().toString(),
                            elyPass.getText().toString(),
                            elyTotp.getText().toString(),
                            submitBtn,
                            elyErr,
                            new Runnable() {
                                @Override public void run() { populateAccountsPage(act, host); }
                            }
                    );
                }
            });
            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 36));
            sbLp.topMargin = UiKit.dp(act, 8);
            formBox.addView(submitBtn, sbLp);
        } else {
            formBox.addView(new View(act), new LinearLayout.LayoutParams(1, 0, 1f));
            TextView submitBtn = UiKit.text(act, "Continue with Microsoft", 11.2f, 0xFFFFFFFF, true);
            submitBtn.setGravity(Gravity.CENTER);
            submitBtn.setBackground(UiKit.rounded(act, 0xFF7C3AED, 0x2EFFFFFF, 11));
            submitBtn.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 10), UiKit.dp(act, 12), UiKit.dp(act, 10));
            UiKit.attachSpringTouch(submitBtn);
            submitBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    act.showMicrosoftLoginDialog();
                }
            });
            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 38));
            sbLp.topMargin = UiKit.dp(act, 10);
            formBox.addView(submitBtn, sbLp);
        }

        rightPanel.addView(formBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        split.addView(rightPanel, rpParams);
    }

    private static TextView makeTinyPill(Context ctx, String label, boolean selected) {
        TextView tv = UiKit.text(ctx, label, 9.5f, selected ? UiKit.ON_ACCENT : UiKit.TEXT, true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiKit.dp(ctx, 10), UiKit.dp(ctx, 5), UiKit.dp(ctx, 10), UiKit.dp(ctx, 5));
        styleTinyPill(ctx, tv, selected);
        UiKit.attachSpringTouch(tv);
        return tv;
    }

    private static void styleTinyPill(Context ctx, TextView tv, boolean selected) {
        tv.setTextColor(selected ? UiKit.ON_ACCENT : UiKit.TEXT_SECONDARY);
        tv.setBackground(selected ? UiKit.accentBtnBg(ctx) : UiKit.ghostBtnBg(ctx));
    }

    private static void deleteProfileDirRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (int i = 0; i < kids.length; i++) {
                    deleteProfileDirRecursive(kids[i]);
                }
            }
        }
        try {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        } catch (Throwable ignored) {}
    }
}
