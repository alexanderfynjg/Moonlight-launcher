package site.minevex.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Interactive 360-degree 3D Minecraft character renderer matching PC SkinViewer3D.tsx:
 * - Faces forward by default (yaw = 0) with smooth arm Wave animation
 * - Smooth unrestricted 360-degree horizontal rotation + wide vertical tilt to inspect head/face/cape
 * - Real pixel-art textured Minecraft Capes (Nebula, Cyber, Emerald, Obsidian) with border trim & Minevex V emblem
 * - Loads real 64x64/64x32 player skin from Minotar & MC-Heads with crisp fallback
 */
public final class SkinViewer3DView extends View {
    public static final String[] CAPE_IDS = new String[] { "nebula", "cyber", "emerald", "obsidian", "none" };
    public static final String[] CAPE_LABELS = new String[] { "Cape: Nebula", "Cape: Cyber", "Cape: Emerald", "Cape: Obsidian", "Cape: Off" };

    private static final Map<String, Bitmap> SKIN_CACHE = new HashMap<String, Bitmap>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Bitmap skinBitmap;
    private Bitmap cachedFaceSource;
    private final Map<String, Bitmap> faceCache = new HashMap<String, Bitmap>();
    private final Bitmap[] capeBackTextures = new Bitmap[4];
    private final Bitmap[] capeInnerTextures = new Bitmap[4];

    private String currentUsername = "";
    private float yaw = -0.52f;    // -0.52 rad (-30 deg) = facing FORWARD at a clean 3/4 side angle!
    private float pitch = 0.06f;   // subtle room floor perspective
    private float restYaw = -0.52f;
    private float restPitch = 0.06f;
    private boolean springBackToWindow = false;
    private boolean showRoomFloorShadow = false;
    private boolean waveEnabled = false;
    private boolean hatEnabled = true;
    private int capeIndex = 4;    // 4 = Off by default on Home so custom skins/hoodies stay clean; toggleable in Skin Studio

    private float lastTouchX;
    private float lastTouchY;
    private boolean dragging = false;

    private final Paint facePaint = new Paint();
    private final Paint shadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint platformPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix triMatrix = new Matrix();
    private final Path quadPath = new Path();
    private final RectF platformRect = new RectF();
    private final List<Quad> quads = new ArrayList<Quad>(96);
    private long startTimeMs = System.currentTimeMillis();
    private boolean running = false;
    private boolean manuallyPaused = false;
    private boolean windowVisible = true;

    private final Runnable frameTicker = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            invalidate();
            postDelayed(this, 33);
        }
    };

    private void updateTickerState() {
        boolean shouldRun = isAttachedToWindow() && windowVisible && getVisibility() == VISIBLE && !manuallyPaused;
        if (shouldRun == running) return;
        running = shouldRun;
        removeCallbacks(frameTicker);
        if (running) {
            post(frameTicker);
        }
    }

    public void setAnimationPaused(boolean paused) {
        if (this.manuallyPaused == paused) return;
        this.manuallyPaused = paused;
        updateTickerState();
    }

    /** Enables Home-screen window scene mode: floor contact shadow + smooth spring-back to window pose on touch release. */
    public void setSpringBackToWindow(boolean enabled) {
        this.springBackToWindow = enabled;
        this.showRoomFloorShadow = enabled;
        if (enabled) {
            this.restYaw = -0.52f;
            this.restPitch = 0.06f;
            this.yaw = restYaw;
            this.pitch = restPitch;
        }
        invalidate();
    }

    /** Detects Slim (Alex 3px-arm) vs Classic (Steve 4px-arm) Minecraft skins so Slim arms never have a transparent hole. */
    private static boolean isSlimSkin(Bitmap sk) {
        if (sk == null || sk.getWidth() < 64 || sk.getHeight() < 64) return false;
        try {
            int a1 = Color.alpha(sk.getPixel(54, 20));
            int a2 = Color.alpha(sk.getPixel(55, 20));
            int a3 = Color.alpha(sk.getPixel(54, 31));
            return a1 < 16 && a2 < 16 && a3 < 16;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public SkinViewer3DView(Context ctx) {
        super(ctx);
        facePaint.setFilterBitmap(false);
        facePaint.setAntiAlias(false);
        facePaint.setDither(false);
        skinBitmap = createFallbackSkin(ctx);
        for (int i = 0; i < 4; i++) {
            capeBackTextures[i] = createCapeBitmap(i, false);
            capeInnerTextures[i] = createCapeBitmap(i, true);
        }
    }

    public static File getCustomSkinFile(Context ctx, String username) {
        String key = (username != null && !username.trim().isEmpty())
                ? username.trim().toLowerCase().replaceAll("[^a-z0-9_\\-]", "_")
                : "steve";
        File dir = new File(ctx.getFilesDir(), "custom_skins");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, key + ".png");
    }

    public static String getSavedSkinName(Context ctx, String username) {
        String key = (username != null && !username.trim().isEmpty()) ? username.trim().toLowerCase() : "steve";
        return ctx.getSharedPreferences("minevex_custom_skins_v1", Context.MODE_PRIVATE).getString("name_" + key, "");
    }

    public static void setSavedSkinName(Context ctx, String username, String skinName) {
        String key = (username != null && !username.trim().isEmpty()) ? username.trim().toLowerCase() : "steve";
        String clean = skinName == null ? "" : skinName.trim();
        ctx.getSharedPreferences("minevex_custom_skins_v1", Context.MODE_PRIVATE).edit()
                .putString("name_" + key, clean).apply();
        // Setting a skin username overrides uploaded PNG just like PC SkinViewer3D.tsx
        File f = getCustomSkinFile(ctx, username);
        if (f.exists()) f.delete();
        SKIN_CACHE.remove(key);
    }

    public static void saveCustomSkinBitmap(Context ctx, String username, Bitmap bmp) throws Exception {
        File dst = getCustomSkinFile(ctx, username);
        FileOutputStream fos = new FileOutputStream(dst);
        try {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.flush();
        } finally {
            fos.close();
        }
        String key = (username != null && !username.trim().isEmpty()) ? username.trim().toLowerCase() : "steve";
        SKIN_CACHE.put(key, bmp);
    }

    public static void clearCustomSkin(Context ctx, String username) {
        String key = (username != null && !username.trim().isEmpty()) ? username.trim().toLowerCase() : "steve";
        File f = getCustomSkinFile(ctx, username);
        if (f.exists()) f.delete();
        ctx.getSharedPreferences("minevex_custom_skins_v1", Context.MODE_PRIVATE).edit()
                .remove("name_" + key).apply();
        SKIN_CACHE.remove(key);
    }

    /**
     * Writes one account's skin override into a profile's config, tagged with the owning
     * username. Uploaded PNG wins over saved skin-name (same precedence as the preview).
     * The in-game mod ignores the override when the session username does not match.
     */
    public static void syncProfileSkinMeta(Context ctx, File profileDir, String username) {
        String user = (username != null && !username.trim().isEmpty()) ? username.trim() : "Steve";
        File custom = getCustomSkinFile(ctx, user);
        if (custom.isFile() && custom.length() > 64) {
            writeProfileSkinMeta(ctx, profileDir, user, "", custom.getAbsolutePath());
        } else {
            writeProfileSkinMeta(ctx, profileDir, user, getSavedSkinName(ctx, user), null);
        }
    }

    /**
     * Syncs EVERY account's skin override into the profile config so the in-game
     * account switcher shows each row's real synced head (same precedence as
     * this viewer: uploaded PNG > saved skinName > account's own skin):
     *   config/minevex-skins.json  { "<lower>": {"skinName": "...",
     *                                "png": "minevex-skin-cache/<lower>.png"} }
     *   config/minevex-skin-cache/<lower>.png  (uploaded PNG copy, when present)
     * Only accounts WITH an override get an entry; the mod falls back to the
     * active-account meta (minevex-skin.json) and then mc-heads for the rest.
     * Mirrors PC sync_all_account_skins_to_profile (same file contract).
     */
    public static void syncAllProfileSkins(Context ctx, File profileDir, java.util.List<String> usernames) {
        try {
            if (profileDir == null || usernames == null) return;
            File cfgDir = new File(profileDir, "config");
            File cacheDir = new File(cfgDir, "minevex-skin-cache");
            if (!cacheDir.exists()) cacheDir.mkdirs();
            org.json.JSONObject map = new org.json.JSONObject();
            for (String user : usernames) {
                if (user == null || user.trim().isEmpty()) continue;
                String key = user.trim().toLowerCase(java.util.Locale.US).replaceAll("[^a-z0-9_\\-]", "_");
                org.json.JSONObject entry = new org.json.JSONObject();
                File custom = getCustomSkinFile(ctx, user);
                if (custom.isFile() && custom.length() > 64) {
                    try {
                        Files.copy(custom.toPath(), new File(cacheDir, key + ".png").toPath(),
                                StandardCopyOption.REPLACE_EXISTING);
                        entry.put("png", "minevex-skin-cache/" + key + ".png");
                    } catch (Throwable ignored) {}
                }
                String skinName = getSavedSkinName(ctx, user);
                if (skinName != null && !skinName.trim().isEmpty()) {
                    entry.put("skinName", skinName.trim());
                }
                if (entry.length() > 0) map.put(key, entry);
            }
            FileOutputStream fos = new FileOutputStream(new File(cfgDir, "minevex-skins.json"));
            try {
                fos.write(map.toString(2).getBytes(StandardCharsets.UTF_8));
            } finally {
                fos.close();
            }
        } catch (Throwable ignored) {}
    }

    public static void writeProfileSkinMeta(Context ctx, File profileDir, String username,
                                            String skinName, String customPngPath) {
        try {
            File cfgDir = new File(profileDir, "config");
            if (!cfgDir.exists()) cfgDir.mkdirs();
            File profileSkin = new File(cfgDir, "minevex-custom-skin.png");
            String savedSkinPath = "";
            if (customPngPath != null && !customPngPath.trim().isEmpty()) {
                File source = new File(customPngPath);
                if (!source.getCanonicalPath().equals(profileSkin.getCanonicalPath())) {
                    Files.copy(source.toPath(), profileSkin.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                savedSkinPath = profileSkin.getName();
            } else if (profileSkin.exists()) {
                profileSkin.delete();
            }
            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("username", username == null ? "" : username.trim());
            obj.put("skinName", skinName == null ? "" : skinName);
            obj.put("customSkinPath", savedSkinPath);
            FileOutputStream fos = new FileOutputStream(new File(cfgDir, "minevex-skin.json"));
            try {
                fos.write(obj.toString(2).getBytes(StandardCharsets.UTF_8));
            } finally {
                fos.close();
            }
        } catch (Throwable ignored) {}
    }

    public void applyCustomSkinBitmap(Bitmap bmp) {
        if (bmp == null) return;
        this.skinBitmap = bmp;
        this.cachedFaceSource = null;
        this.faceCache.clear();
        invalidate();
    }

    public void reloadSkin() {
        String prev = this.currentUsername;
        this.currentUsername = "";
        setUsername(prev);
    }

    public void setUsername(final String username) {
        final String clean = (username != null && !username.trim().isEmpty()) ? username.trim() : "Steve";
        if (clean.equals(currentUsername)) return;
        currentUsername = clean;
        final String key = clean.toLowerCase();

        // 1. Local uploaded custom PNG skin (exact match to PC SkinViewer3D.tsx)
        File customPng = getCustomSkinFile(getContext(), clean);
        if (customPng.isFile() && customPng.length() > 64) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inScaled = false;
            Bitmap localBmp = BitmapFactory.decodeFile(customPng.getAbsolutePath(), opts);
            if (localBmp != null && localBmp.getWidth() >= 32 && localBmp.getHeight() >= 32) {
                SKIN_CACHE.put(key, localBmp);
                skinBitmap = localBmp;
                cachedFaceSource = null;
                faceCache.clear();
                invalidate();
                return;
            }
        }

        // 2. Saved skin username override or account username
        final String customName = getSavedSkinName(getContext(), clean);
        final String lookupName = (customName != null && !customName.isEmpty()) ? customName : clean;
        final String cacheKey = lookupName.toLowerCase();
        Bitmap cached = SKIN_CACHE.get(cacheKey);
        if (cached != null) {
            skinBitmap = cached;
            cachedFaceSource = null;
            faceCache.clear();
            invalidate();
            return;
        }
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = fetchSkinBitmap(lookupName);
                if (bmp != null) {
                    SKIN_CACHE.put(cacheKey, bmp);
                    final Bitmap ready = bmp;
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            if (clean.equals(currentUsername)) {
                                skinBitmap = ready;
                                cachedFaceSource = null;
                                faceCache.clear();
                                invalidate();
                            }
                        }
                    });
                }
            }
        }, "minevex-skin3d");
        t.setDaemon(true);
        t.start();
    }

    public boolean isWaveEnabled() { return waveEnabled; }
    public void setWaveEnabled(boolean enabled) {
        this.waveEnabled = enabled;
        invalidate();
    }

    public boolean isHatEnabled() { return hatEnabled; }
    public void setHatEnabled(boolean enabled) {
        this.hatEnabled = enabled;
        invalidate();
    }

    public String getCapeLabel() { return CAPE_LABELS[capeIndex]; }
    public void cycleCape() {
        capeIndex = (capeIndex + 1) % CAPE_IDS.length;
        invalidate();
    }

    public void resetRotation() {
        yaw = 2.42f;
        pitch = 0.05f;
        invalidate();
    }

    public void setWindowView() {
        yaw = 2.42f;
        pitch = 0.05f;
        waveEnabled = false;
        invalidate();
    }

    public void setFrontView() {
        yaw = 0.12f;
        pitch = 0.06f;
        invalidate();
    }

    /** Live-previews any Minecraft player skin in 3D without modifying saved preferences. */
    public void previewRemoteUsername(final String mcUser) {
        final String lookup = (mcUser != null && !mcUser.trim().isEmpty()) ? mcUser.trim() : "Steve";
        final String cacheKey = lookup.toLowerCase();
        Bitmap cached = SKIN_CACHE.get(cacheKey);
        if (cached != null) {
            skinBitmap = cached;
            cachedFaceSource = null;
            faceCache.clear();
            invalidate();
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                Bitmap loaded = fetchSkinBitmap(lookup);
                if (loaded != null && loaded.getWidth() >= 32 && loaded.getHeight() >= 32) {
                    SKIN_CACHE.put(cacheKey, loaded);
                    final Bitmap finalBmp = loaded;
                    MAIN.post(new Runnable() {
                        @Override public void run() {
                            skinBitmap = finalBmp;
                            cachedFaceSource = null;
                            faceCache.clear();
                            invalidate();
                        }
                    });
                }
            }
        }, "mvx-skin-preview").start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        windowVisible = (getWindowVisibility() == VISIBLE);
        updateTickerState();
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        removeCallbacks(frameTicker);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        windowVisible = (visibility == VISIBLE);
        updateTickerState();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updateTickerState();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    float dx = event.getX() - lastTouchX;
                    float dy = event.getY() - lastTouchY;
                    lastTouchX = event.getX();
                    lastTouchY = event.getY();
                    // Unrestricted smooth 360-degree horizontal rotation + wide vertical tilt
                    yaw += dx * 0.018f;
                    pitch = Math.max(-1.15f, Math.min(1.15f, pitch - dy * 0.014f));
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
        }
        return super.onTouchEvent(event);
    }

    private static final class Quad {
        float x0, y0, x1, y1, x2, y2, x3, y3;
        float depth;
        float shade;
        Bitmap tex;
        int solidColor;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 4 || h <= 4) return;

        float cx = w * 0.5f;
        // Balanced Minecraft character proportions (32 units tall, 16 units wide):
        // Sized cleanly so head & feet never clip behind Home pills or Skin Studio controls.
        float unit = showRoomFloorShadow
                ? Math.min(w / 22.0f, h / 40.5f)
                : Math.min(w / 23.0f, h / 45.0f);
        // Bottom of boots is at y = +18*unit; plant boots flush on floor in Home, or centered above buttons in Skin Studio.
        float cy = showRoomFloorShadow ? (h - 18.4f * unit) : (h * 0.455f);

        // Smooth spring-back toward window pose when user releases touch on Home screen
        if (springBackToWindow && !dragging) {
            float twoPi = (float) (Math.PI * 2.0);
            float diffY = ((restYaw - yaw + (float) Math.PI) % twoPi + twoPi) % twoPi - (float) Math.PI;
            if (Math.abs(diffY) > 0.004f) {
                yaw += diffY * 0.14f;
            } else {
                yaw = restYaw;
            }
            float diffP = restPitch - pitch;
            if (Math.abs(diffP) > 0.004f) {
                pitch += diffP * 0.14f;
            } else {
                pitch = restPitch;
            }
        }

        // Grounded floor contact + diagonal sunbeam shadow directly beneath the boots on the floorboards
        if (showRoomFloorShadow) {
            float footY = cy + 18.0f * unit;
            platformRect.set(cx - 10.5f * unit, footY - 2.0f * unit, cx + 8.5f * unit, footY + 2.8f * unit);
            platformPaint.setShader(new RadialGradient(
                cx - 1.0f * unit, footY + 0.3f * unit, Math.max(14f, 10.5f * unit),
                new int[] { 0xD8090502, 0x77120B06, 0x00120B06 },
                new float[] { 0f, 0.55f, 1f },
                Shader.TileMode.CLAMP
            ));
            canvas.save();
            canvas.rotate(-8f, cx, footY);
            canvas.drawOval(platformRect, platformPaint);
            canvas.restore();
            platformPaint.setShader(null);
        }

        float t = (System.currentTimeMillis() - startTimeMs) / 1000f;
        float breath = (float) Math.sin(t * 2.2f) * 0.18f;
        float headNod = (float) Math.sin(t * 1.5f) * 0.035f;
        float waveZ = waveEnabled ? (2.35f + (float) Math.sin(t * 6.0f) * 0.36f) : 0.025f;
        float waveX = waveEnabled ? -0.35f : 0f;

        quads.clear();
        Bitmap sk = skinBitmap != null ? skinBitmap : createFallbackSkin(getContext());
        boolean is64x64 = sk.getHeight() >= 64;
        boolean slim = isSlimSkin(sk);
        int armTexW = slim ? 3 : 4;
        float armBoxW = slim ? 3f : 4f;
        float armCenterX = slim ? 5.45f : 5.95f;

        // Head: 8x8x8 at (0, -10 + breath, 0) + Hat second layer
        addTexturedBox(sk, 8, 8, 8, 0, -10f + breath, 0, headNod, 0f, 0f, 0, 0, 8, 8, 8, cx, cy, unit);
        if (hatEnabled) {
            addTexturedBox(sk, 8.7f, 8.7f, 8.7f, 0, -10f + breath, 0, headNod, 0f, 0f, 32, 0, 8, 8, 8, cx, cy, unit);
        }

        // Body: 8x12x4 at (0, 0, 0) + 64x64 Jacket outer layer (prevents base Steve pixels showing through!)
        addTexturedBox(sk, 8, 12, 4, 0, 0f + breath * 0.4f, 0, 0f, 0f, 0f, 16, 16, 8, 12, 4, cx, cy, unit);
        if (is64x64 && hatEnabled && hasVisiblePixels(sk, 16, 32, 24, 16)) {
            addTexturedBox(sk, 8.48f, 12.48f, 4.48f, 0, 0f + breath * 0.4f, 0, 0f, 0f, 0f, 16, 32, 8, 12, 4, cx, cy, unit);
        }

        // Right Arm (viewer's left — flush shoulder, auto Slim 3px / Classic 4px UV + Right Sleeve outer layer)
        float raRx = (float) Math.sin(t * 2.0f) * 0.04f;
        addPivotedBox(sk, armBoxW, 12, 4, -armCenterX, -4f + breath * 0.4f, 0f, 0f, 4f, 0f,
                raRx, 0f, 0.025f,
                40, 16, armTexW, 12, 4, cx, cy, unit);
        if (is64x64 && hatEnabled && hasVisiblePixels(sk, 40, 32, 16, 16)) {
            addPivotedBox(sk, armBoxW + 0.48f, 12.48f, 4.48f, -armCenterX, -4f + breath * 0.4f, 0f, 0f, 4f, 0f,
                    raRx, 0f, 0.025f,
                    40, 32, armTexW, 12, 4, cx, cy, unit);
        }

        // Left Arm (viewer's right — flush shoulder, auto Slim 3px / Classic 4px UV + Left Sleeve outer layer)
        int laU = is64x64 ? 32 : 40;
        int laV = is64x64 ? 48 : 16;
        addPivotedBox(sk, armBoxW, 12, 4, armCenterX, -4f + breath * 0.4f, 0f, 0f, 4f, 0f,
                waveX, 0f, -waveZ,
                laU, laV, armTexW, 12, 4, cx, cy, unit);
        if (is64x64 && hatEnabled && hasVisiblePixels(sk, 48, 48, 16, 16)) {
            addPivotedBox(sk, armBoxW + 0.48f, 12.48f, 4.48f, armCenterX, -4f + breath * 0.4f, 0f, 0f, 4f, 0f,
                    waveX, 0f, -waveZ,
                    48, 48, armTexW, 12, 4, cx, cy, unit);
        }

        // Right Leg & Left Leg + 64x64 Right/Left Pants outer layers
        addTexturedBox(sk, 4, 12, 4, -2f, 12f, 0f, 0f, 0f, 0f, 0, 16, 4, 12, 4, cx, cy, unit);
        if (is64x64 && hatEnabled && hasVisiblePixels(sk, 0, 32, 16, 16)) {
            addTexturedBox(sk, 4.46f, 12.46f, 4.46f, -2f, 12f, 0f, 0f, 0f, 0f, 0, 32, 4, 12, 4, cx, cy, unit);
        }
        int llU = is64x64 ? 16 : 0;
        int llV = is64x64 ? 48 : 16;
        addTexturedBox(sk, 4, 12, 4, 2f, 12f, 0f, 0f, 0f, 0f, llU, llV, 4, 12, 4, cx, cy, unit);
        if (is64x64 && hatEnabled && hasVisiblePixels(sk, 0, 48, 16, 16)) {
            addTexturedBox(sk, 4.46f, 12.46f, 4.46f, 2f, 12f, 0f, 0f, 0f, 0f, 0, 48, 4, 12, 4, cx, cy, unit);
        }

        // Real Detailed Pixel-Art Textured Minecraft Cape (10x16x1 Minecraft units, flowing cleanly BEHIND shoulders!)
        // Negative rx tilts bottom vertices toward -Z (away from back & legs) so it never clips into torso/legs.
        if (capeIndex >= 0 && capeIndex < 4) {
            float capeFlow = -(0.20f + (float) Math.sin(t * 2.5f) * 0.045f);
            int edgeColor = getCapeEdgeColor(capeIndex);
            addTexturedCapeBox(10f, 16f, 0.9f, 0f, -5.8f + breath * 0.4f, -2.55f,
                    0f, 8.0f, -0.55f, capeFlow, 0f, 0f,
                    capeBackTextures[capeIndex], capeInnerTextures[capeIndex], edgeColor, cx, cy, unit);
        }

        Collections.sort(quads, new Comparator<Quad>() {
            @Override
            public int compare(Quad a, Quad b) {
                return Float.compare(a.depth, b.depth);
            }
        });

        for (int i = 0; i < quads.size(); i++) {
            Quad q = quads.get(i);
            if (q.tex != null) {
                drawTexturedQuad(canvas, q);
            } else {
                quadPath.reset();
                quadPath.moveTo(q.x0, q.y0);
                quadPath.lineTo(q.x1, q.y1);
                quadPath.lineTo(q.x2, q.y2);
                quadPath.lineTo(q.x3, q.y3);
                quadPath.close();
                shadePaint.setStyle(Paint.Style.FILL);
                shadePaint.setColor(q.solidColor);
                canvas.drawPath(quadPath, shadePaint);
            }
            if (q.shade > 0.01f) {
                quadPath.reset();
                quadPath.moveTo(q.x0, q.y0);
                quadPath.lineTo(q.x1, q.y1);
                quadPath.lineTo(q.x2, q.y2);
                quadPath.lineTo(q.x3, q.y3);
                quadPath.close();
                shadePaint.setStyle(Paint.Style.FILL);
                shadePaint.setColor(Color.argb((int) (q.shade * 255), 4, 6, 14));
                canvas.drawPath(quadPath, shadePaint);
            }
        }
    }

    private static boolean hasVisiblePixels(Bitmap sk, int x, int y, int w, int h) {
        if (sk == null) return false;
        int maxX = Math.min(sk.getWidth(), x + w);
        int maxY = Math.min(sk.getHeight(), y + h);
        for (int py = Math.max(0, y); py < maxY; py += 2) {
            for (int px = Math.max(0, x); px < maxX; px += 2) {
                if (Color.alpha(sk.getPixel(px, py)) > 24) return true;
            }
        }
        return false;
    }

    private int getCapeEdgeColor(int idx) {
        if (idx == 1) return 0xFF0E7490; // Cyber
        if (idx == 2) return 0xFF065F46; // Emerald
        if (idx == 3) return 0xFF1E1B4B; // Obsidian
        return 0xFF4C1D95;               // Nebula
    }

    /** Generates a real 10x16 pixel-art Minecraft Cape bitmap matching PC SkinViewer3D.tsx! */
    private static Bitmap createCapeBitmap(int styleIdx, boolean inner) {
        int w = 20, h = 32; // crisp 2x Minecraft cape pixels (10x16 -> 20x32)
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();

        int topCol, midCol, botCol, trimCol, emblemCol, bandCol;
        if (styleIdx == 1) { // Cyber
            topCol = 0xFF082F49; midCol = 0xFF0E7490; botCol = 0xFF070B16;
            trimCol = 0xFF38BDF8; emblemCol = 0xFFF8FAFC; bandCol = 0xFF22D3EE;
        } else if (styleIdx == 2) { // Emerald
            topCol = 0xFF064E3B; midCol = 0xFF059669; botCol = 0xFF070B16;
            trimCol = 0xFF34D399; emblemCol = 0xFFF8FAFC; bandCol = 0xFF10B981;
        } else if (styleIdx == 3) { // Obsidian
            topCol = 0xFF1E1B4B; midCol = 0xFF151C2E; botCol = 0xFF070B16;
            trimCol = 0xFF8B5CF6; emblemCol = 0xFFA78BFA; bandCol = 0xFF4C1D95;
        } else { // Nebula (Signature Minevex Violet/Indigo)
            topCol = 0xFF3B0764; midCol = 0xFF6D28D9; botCol = 0xFF090D1A;
            trimCol = 0xFFC4B5FD; emblemCol = 0xFFF8FAFC; bandCol = 0xFF38BDF8;
        }

        // Smooth pixel-stepped vertical gradient
        for (int y = 0; y < h; y++) {
            float f = y / (float) (h - 1);
            int col = (f < 0.45f)
                    ? blendColor(topCol, midCol, f / 0.45f)
                    : blendColor(midCol, botCol, (f - 0.45f) / 0.55f);
            if (inner) col = blendColor(col, 0xFF070B16, 0.45f);
            p.setColor(col);
            c.drawRect(0, y, w, y + 1, p);
        }

        if (!inner) {
            // Subtle diagonal aurora light bands
            p.setColor(Color.argb(65, Color.red(bandCol), Color.green(bandCol), Color.blue(bandCol)));
            for (int y = 4; y < 26; y++) {
                int xShift = (y / 2) % w;
                c.drawRect(xShift, y, Math.min(w, xShift + 4), y + 1, p);
            }

            // Crisp outer pixel border trim
            p.setColor(trimCol);
            c.drawRect(0, 0, w, 1, p);
            c.drawRect(0, h - 2, w, h, p);
            c.drawRect(0, 0, 1, h, p);
            c.drawRect(w - 1, 0, w, h, p);

            // Inner subtle frame line
            p.setColor(Color.argb(90, Color.red(trimCol), Color.green(trimCol), Color.blue(trimCol)));
            c.drawRect(2, 2, w - 2, 3, p);
            c.drawRect(2, h - 4, w - 2, h - 3, p);

            // Iconic Minevex V pixel emblem centered on the cape!
            p.setColor(emblemCol);
            // Left stroke of V
            c.drawRect(4, 9, 7, 13, p);
            c.drawRect(5, 13, 8, 16, p);
            c.drawRect(6, 16, 9, 19, p);
            c.drawRect(7, 19, 10, 21, p);
            // Right stroke of V
            c.drawRect(13, 9, 16, 13, p);
            c.drawRect(12, 13, 15, 16, p);
            c.drawRect(11, 16, 14, 19, p);
            c.drawRect(10, 19, 13, 21, p);
            // Bottom point of V (accent glow)
            p.setColor(bandCol);
            c.drawRect(8, 21, 12, 23, p);
            c.drawRect(9, 23, 11, 24, p);
            // Crown diamond accent above V
            p.setColor(trimCol);
            c.drawRect(9, 6, 11, 8, p);
        }
        return b;
    }

    private static int blendColor(int c1, int c2, float f) {
        float k = Math.max(0f, Math.min(1f, f));
        int r = (int) (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k);
        int g = (int) (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k);
        int b = (int) (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k);
        return Color.rgb(r, g, b);
    }

    private void drawTexturedQuad(Canvas canvas, Quad q) {
        float bw = q.tex.getWidth();
        float bh = q.tex.getHeight();
        float[] src1 = new float[] { 0, 0, bw, 0, bw, bh };
        float[] dst1 = new float[] { q.x0, q.y0, q.x1, q.y1, q.x2, q.y2 };
        if (triMatrix.setPolyToPoly(src1, 0, dst1, 0, 3)) {
            canvas.save();
            quadPath.reset();
            quadPath.moveTo(q.x0, q.y0);
            quadPath.lineTo(q.x1, q.y1);
            quadPath.lineTo(q.x2, q.y2);
            quadPath.close();
            canvas.clipPath(quadPath);
            canvas.drawBitmap(q.tex, triMatrix, facePaint);
            canvas.restore();
        }
        float[] src2 = new float[] { 0, 0, bw, bh, 0, bh };
        float[] dst2 = new float[] { q.x0, q.y0, q.x2, q.y2, q.x3, q.y3 };
        if (triMatrix.setPolyToPoly(src2, 0, dst2, 0, 3)) {
            canvas.save();
            quadPath.reset();
            quadPath.moveTo(q.x0, q.y0);
            quadPath.lineTo(q.x2, q.y2);
            quadPath.lineTo(q.x3, q.y3);
            quadPath.close();
            canvas.clipPath(quadPath);
            canvas.drawBitmap(q.tex, triMatrix, facePaint);
            canvas.restore();
        }
    }

    private void addTexturedBox(Bitmap skin, float bw, float bh, float bd,
                                float tx, float ty, float tz,
                                float rx, float ry, float rz,
                                int uvX, int uvY, int tw, int th, int td,
                                float cx, float cy, float unit) {
        addPivotedBox(skin, bw, bh, bd, tx, ty, tz, 0, 0, 0, rx, ry, rz, uvX, uvY, tw, th, td, cx, cy, unit);
    }

    private void addPivotedBox(Bitmap skin, float bw, float bh, float bd,
                               float px, float py, float pz,
                               float ox, float oy, float oz,
                               float rx, float ry, float rz,
                               int uvX, int uvY, int tw, int th, int td,
                               float cx, float cy, float unit) {
        float hw = bw * 0.5f, hh = bh * 0.5f, hd = bd * 0.5f;
        float[][] local = new float[][] {
            { ox - hw, oy - hh, oz + hd }, { ox + hw, oy - hh, oz + hd },
            { ox + hw, oy + hh, oz + hd }, { ox - hw, oy + hh, oz + hd },
            { ox + hw, oy - hh, oz - hd }, { ox - hw, oy - hh, oz - hd },
            { ox - hw, oy + hh, oz - hd }, { ox + hw, oy + hh, oz - hd }
        };

        float[][] world = new float[8][3];
        float[][] proj = new float[8][3];
        for (int i = 0; i < 8; i++) {
            float[] v = rotateLocal(local[i][0], local[i][1], local[i][2], rx, ry, rz);
            v[0] += px; v[1] += py; v[2] += pz;
            float[] cam = rotateCamera(v[0], v[1], v[2]);
            world[i] = cam;
            float persp = 96f / (96f - cam[2]);
            proj[i][0] = cx + cam[0] * unit * persp;
            proj[i][1] = cy + cam[1] * unit * persp;
            proj[i][2] = cam[2];
        }

        emitFace(proj, world, 0, 1, 2, 3, cropSafe(skin, uvX + td, uvY + td, tw, th), 0, 0.00f);
        emitFace(proj, world, 4, 5, 6, 7, cropSafe(skin, uvX + td + tw + td, uvY + td, tw, th), 0, 0.14f);
        emitFace(proj, world, 5, 0, 3, 6, cropSafe(skin, uvX, uvY + td, td, th), 0, 0.10f);
        emitFace(proj, world, 1, 4, 7, 2, cropSafe(skin, uvX + td + tw, uvY + td, td, th), 0, 0.10f);
        emitFace(proj, world, 5, 4, 1, 0, cropSafe(skin, uvX + td, uvY, tw, td), 0, 0.04f);
        emitFace(proj, world, 3, 2, 7, 6, cropSafe(skin, uvX + td + tw, uvY, tw, td), 0, 0.22f);
    }

    private void addTexturedCapeBox(float bw, float bh, float bd,
                                    float px, float py, float pz,
                                    float ox, float oy, float oz,
                                    float rx, float ry, float rz,
                                    Bitmap backTex, Bitmap innerTex, int edgeCol,
                                    float cx, float cy, float unit) {
        float hw = bw * 0.5f, hh = bh * 0.5f, hd = bd * 0.5f;
        float[][] local = new float[][] {
            { ox - hw, oy - hh, oz + hd }, { ox + hw, oy - hh, oz + hd },
            { ox + hw, oy + hh, oz + hd }, { ox - hw, oy + hh, oz + hd },
            { ox + hw, oy - hh, oz - hd }, { ox - hw, oy - hh, oz - hd },
            { ox - hw, oy + hh, oz - hd }, { ox + hw, oy + hh, oz - hd }
        };
        float[][] world = new float[8][3];
        float[][] proj = new float[8][3];
        for (int i = 0; i < 8; i++) {
            float[] v = rotateLocal(local[i][0], local[i][1], local[i][2], rx, ry, rz);
            v[0] += px; v[1] += py; v[2] += pz;
            float[] cam = rotateCamera(v[0], v[1], v[2]);
            world[i] = cam;
            float persp = 96f / (96f - cam[2]);
            proj[i][0] = cx + cam[0] * unit * persp;
            proj[i][1] = cy + cam[1] * unit * persp;
            proj[i][2] = cam[2];
        }
        emitFace(proj, world, 0, 1, 2, 3, innerTex, edgeCol, 0.12f);
        emitFace(proj, world, 4, 5, 6, 7, backTex, edgeCol, 0.00f);
        emitFace(proj, world, 5, 0, 3, 6, null, edgeCol, 0.18f);
        emitFace(proj, world, 1, 4, 7, 2, null, edgeCol, 0.18f);
        emitFace(proj, world, 5, 4, 1, 0, null, edgeCol, 0.08f);
        emitFace(proj, world, 3, 2, 7, 6, null, edgeCol, 0.25f);
    }

    private void emitFace(float[][] proj, float[][] world, int a, int b, int c, int d,
                          Bitmap tex, int solidColor, float shade) {
        float ax = proj[b][0] - proj[a][0];
        float ay = proj[b][1] - proj[a][1];
        float bx = proj[c][0] - proj[a][0];
        float by = proj[c][1] - proj[a][1];
        // Depth sorting below already handles occlusion. Culling by 2D winding made arms and
        // hands vanish at certain rotation angles, so only skip truly degenerate faces.
        if (Math.abs(ax * by - ay * bx) < 0.01f) return;

        Quad q = new Quad();
        q.x0 = proj[a][0]; q.y0 = proj[a][1];
        q.x1 = proj[b][0]; q.y1 = proj[b][1];
        q.x2 = proj[c][0]; q.y2 = proj[c][1];
        q.x3 = proj[d][0]; q.y3 = proj[d][1];
        q.depth = (world[a][2] + world[b][2] + world[c][2] + world[d][2]) * 0.25f;
        q.tex = tex;
        q.solidColor = solidColor;
        q.shade = shade;
        quads.add(q);
    }

    private float[] rotateLocal(float x, float y, float z, float rx, float ry, float rz) {
        if (rz != 0f) {
            float cs = (float) Math.cos(rz), sn = (float) Math.sin(rz);
            float nx = x * cs - y * sn;
            float ny = x * sn + y * cs;
            x = nx; y = ny;
        }
        if (rx != 0f) {
            float cs = (float) Math.cos(rx), sn = (float) Math.sin(rx);
            float ny = y * cs - z * sn;
            float nz = y * sn + z * cs;
            y = ny; z = nz;
        }
        if (ry != 0f) {
            float cs = (float) Math.cos(ry), sn = (float) Math.sin(ry);
            float nx = x * cs + z * sn;
            float nz = -x * sn + z * cs;
            x = nx; z = nz;
        }
        return new float[] { x, y, z };
    }

    private float[] rotateCamera(float x, float y, float z) {
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
        float x1 = x * cy + z * sy;
        float z1 = -x * sy + z * cy;
        float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        float y2 = y * cp - z1 * sp;
        float z2 = y * sp + z1 * cp;
        return new float[] { x1, y2, z2 };
    }

    private Bitmap cropSafe(Bitmap src, int x, int y, int w, int h) {
        if (src == null) return null;
        if (src != cachedFaceSource) {
            faceCache.clear();
            cachedFaceSource = src;
        }
        String key = x + "," + y + "," + w + "," + h;
        Bitmap cached = faceCache.get(key);
        if (cached != null) return cached;
        // HD skins (128x128 etc.) store the same 64-wide layout at 2x: scale
        // the 64-space crop rect into bitmap pixels, otherwise every face
        // samples the top-left quadrant and the box looks broken.
        float kx = src.getWidth() / 64f;
        float ky = src.getHeight() >= 64 ? src.getHeight() / 64f : 1f;
        int sx = Math.max(0, Math.min(src.getWidth() - 1, Math.round(x * kx)));
        int sy = Math.max(0, Math.min(src.getHeight() - 1, Math.round(y * ky)));
        int sw = Math.max(1, Math.min(Math.round(w * kx), src.getWidth() - sx));
        int sh = Math.max(1, Math.min(Math.round(h * ky), src.getHeight() - sy));
        Bitmap out = Bitmap.createBitmap(src, sx, sy, sw, sh);
        faceCache.put(key, out);
        return out;
    }

    private static Bitmap fetchSkinBitmap(String username) {
        String encoded;
        try {
            encoded = java.net.URLEncoder.encode(username, "UTF-8");
        } catch (Throwable e) {
            encoded = username;
        }
        // 1. Official Mojang profile -> direct textures.minecraft.net PNG (highest reliability!)
        try {
            String profileJson = fetchSmallText("https://api.mojang.com/users/profiles/minecraft/" + encoded);
            if (profileJson != null && profileJson.contains("\"id\"")) {
                org.json.JSONObject po = new org.json.JSONObject(profileJson);
                String uuid = po.optString("id", "").trim();
                if (uuid.length() >= 32) {
                    String sessJson = fetchSmallText("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid);
                    if (sessJson != null && sessJson.contains("\"value\"")) {
                        org.json.JSONObject so = new org.json.JSONObject(sessJson);
                        org.json.JSONArray props = so.optJSONArray("properties");
                        if (props != null && props.length() > 0) {
                            String b64 = props.getJSONObject(0).optString("value", "");
                            if (b64.length() > 8) {
                                String decoded = new String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT), java.nio.charset.StandardCharsets.UTF_8);
                                org.json.JSONObject texObj = new org.json.JSONObject(decoded)
                                        .optJSONObject("textures");
                                org.json.JSONObject skinObj = texObj != null ? texObj.optJSONObject("SKIN") : null;
                                String skinUrl = skinObj != null ? skinObj.optString("url", "") : "";
                                if (skinUrl.startsWith("http://")) skinUrl = "https://" + skinUrl.substring(7);
                                if (skinUrl.startsWith("https://")) {
                                    Bitmap mojangBmp = downloadBitmap(skinUrl);
                                    if (mojangBmp != null) return mojangBmp;
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 2. Fallback mirrors (Ely.by skinsystem + MineSkin + MC-Heads + Minotar)
        String[] urls = new String[] {
            "https://skinsystem.ely.by/skins/" + encoded + ".png",
            "https://mineskin.eu/skin/" + encoded,
            "https://mc-heads.net/skin/" + encoded,
            "https://minotar.net/skin/" + encoded
        };
        for (int i = 0; i < urls.length; i++) {
            Bitmap raw = downloadBitmap(urls[i]);
            if (raw != null) return raw;
        }
        return null;
    }

    private static String fetchSmallText(String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 MinevexLauncherAndroid");
            if (conn.getResponseCode() == 200) {
                InputStream in = conn.getInputStream();
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[2048];
                int n;
                while ((n = in.read(buf)) > 0 && bos.size() < 65536) bos.write(buf, 0, n);
                in.close();
                return bos.toString("UTF-8");
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static Bitmap downloadBitmap(String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 MinevexLauncherAndroid");
            if (conn.getResponseCode() == 200) {
                InputStream in = conn.getInputStream();
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inScaled = false;
                Bitmap raw = BitmapFactory.decodeStream(in, null, opts);
                in.close();
                if (raw != null && raw.getWidth() >= 64 && raw.getHeight() >= 32) {
                    return raw;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static Bitmap cachedDefaultSteve;

    private static Bitmap createFallbackSkin(Context ctx) {
        if (cachedDefaultSteve != null && !cachedDefaultSteve.isRecycled()) {
            return cachedDefaultSteve;
        }
        if (ctx != null) {
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inScaled = false;
                Bitmap resBmp = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.default_steve_skin, opts);
                if (resBmp != null && resBmp.getWidth() >= 64 && resBmp.getHeight() >= 64) {
                    cachedDefaultSteve = resBmp;
                    return resBmp;
                }
            } catch (Throwable ignored) {}
        }
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setColor(0xFFB98D6C);
        c.drawRect(0, 0, 32, 16, p);
        p.setColor(0xFF2F1F12);
        c.drawRect(8, 0, 16, 10, p);
        c.drawRect(24, 8, 32, 16, p);
        p.setColor(0xFF009EA8);
        c.drawRect(16, 16, 40, 32, p);
        c.drawRect(40, 16, 56, 24, p);
        c.drawRect(32, 48, 48, 56, p);
        p.setColor(0xFFB98D6C);
        c.drawRect(40, 24, 56, 32, p);
        c.drawRect(32, 56, 48, 64, p);
        p.setColor(0xFF403684);
        c.drawRect(0, 16, 16, 30, p);
        c.drawRect(16, 48, 32, 62, p);
        p.setColor(0xFF6C6C70);
        c.drawRect(0, 30, 16, 32, p);
        c.drawRect(16, 62, 32, 64, p);
        cachedDefaultSteve = b;
        return b;
    }
}
