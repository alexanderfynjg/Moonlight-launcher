package site.minevex.launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.Random;

/**
 * Minevex AI pet ("Vexy"): a draggable pixel fox that floats over the launcher,
 * walks and jumps around on its own, can be thrown anywhere, gets hungry/sleepy,
 * shows emotions, and chats by text or voice via the Minevex AI assistant endpoint
 * (API keys stay server-side; local canned replies are the offline fallback).
 */
public final class PetCompanion {

    public static final int REQ_VOICE = 9217;

    private static final String PREFS = "minevex_pet_v1";
    private static final int BOX_W_DP = 184;
    private static final int BOX_H_DP = 196;
    private static final int FOX_DP = 40;
    private static final int MOOD_HAPPY = 0;
    private static final int MOOD_EXCITED = 1;
    private static final int MOOD_SLEEPY = 2;
    private static final int MOOD_HUNGRY = 3;
    private static PetCompanion current;
    private static View playAnchor;

    private final Activity act;
    private final FrameLayout root;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random rnd = new Random();

    private FrameLayout box;
    private ImageView fox;
    private TextView bubble;
    private LinearLayout quickRow;
    private LinearLayout chatPanel;
    private android.widget.EditText chatInput;
    private TextView chatTitle;

    /** Settings chat-preview sink: receives the same reply the bubble shows. */
    public interface PreviewReplyListener {
        void onReply(String reply);
    }
    private int hunger = 85;
    private long lastDecayMs;
    private int mood = MOOD_HAPPY;
    private long moodUntilMs;

    private float downRawX;
    private float downRawY;
    private float startTx;
    private float startTy;
    private long downTimeMs;
    private float lastX;
    private float lastY;
    private long lastT;
    private float velX;
    private float velY;
    private boolean dragging;
    private boolean flinging;
    private boolean walking;

    private static final int FRAME_IDLE = 0;
    private static final int FRAME_BLINK = 1;
    private static final int FRAME_STEP_A = 2;
    private static final int FRAME_STEP_B = 3;
    private int foxFrame = FRAME_IDLE;
    private Runnable blinkTask;
    private boolean chatOpen;
    /** Persistent "stay where you are" mode (survives launcher restarts). */
    private boolean staying;
    private long lastTapUpMs;

    private Runnable hideBubbleTask;
    private Runnable idleTask;
    private Runnable wanderTask;
    private Runnable flingTask;
    private ValueAnimator walkAnimator;
    private ObjectAnimator bobAnimator;

    private PetCompanion(Activity act, FrameLayout root) {
        this.act = act;
        this.root = root;
        this.prefs = act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        this.hunger = prefs.getInt("hunger", 85);
        this.lastDecayMs = prefs.getLong("last_decay_ms", System.currentTimeMillis());
    }

    /** The pet only appears when the user opts in (Settings, default OFF). */
    public static PetCompanion attach(Activity act, FrameLayout root) {
        if (act == null || root == null) return null;
        if (current != null) return current;
        if (!act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).getBoolean("enabled", false)) return null;
        PetCompanion pet = new PetCompanion(act, root);
        current = pet;
        pet.build();
        return pet;
    }

    /** Removes the pet from the launcher (Settings toggle OFF). */
    public static void detach() {
        PetCompanion pet = current;
        if (pet == null) return;
        current = null;
        if (pet.idleTask != null) pet.handler.removeCallbacks(pet.idleTask);
        if (pet.wanderTask != null) pet.handler.removeCallbacks(pet.wanderTask);
        if (pet.hideBubbleTask != null) pet.handler.removeCallbacks(pet.hideBubbleTask);
        pet.stopWalkAndFling();
        pet.destroySpeechRecognizer();
        if (pet.bobAnimator != null) pet.bobAnimator.cancel();
        if (pet.box != null && pet.box.getParent() == pet.root) pet.root.removeView(pet.box);
    }

    /** Lets the pet walk over and hop onto the PLAY button now and then. */
    public static void setPlayAnchor(View anchor) {
        playAnchor = anchor;
    }

    public static final int REQ_MIC = 9218;

    /** After the mic-permission prompt: granted -> open the listener right away. */
    public static void handleMicPermissionResult(int requestCode, int[] grantResults) {
        if (requestCode != REQ_MIC || current == null) return;
        boolean granted = grantResults != null && grantResults.length > 0
                && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (granted) {
            current.launchRecognizer();
        } else {
            current.showBubble("No microphone permission — type to me instead!", 4500);
        }
    }

    /** Forwards the system speech-recognition result. Returns true if consumed. */
    public static boolean handleVoiceResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_VOICE) return false;
        PetCompanion pet = current;
        if (pet == null) return true;
        if (resultCode == Activity.RESULT_OK && data != null) {
            ArrayList<String> matches = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (matches != null && !matches.isEmpty() && matches.get(0) != null && matches.get(0).trim().length() > 0) {
                pet.askAi(matches.get(0).trim());
            } else {
                pet.showBubble("I didn't catch that. Try typing or speaking again!", 3500);
            }
        }
        return true;
    }

    private void build() {
        box = new FrameLayout(act);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                UiKit.dp(act, BOX_W_DP), UiKit.dp(act, BOX_H_DP), Gravity.TOP | Gravity.START);
        box.setLayoutParams(lp);
        box.setClipChildren(false);

        bubble = new TextView(act);
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(11f);
        bubble.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 7), UiKit.dp(act, 10), UiKit.dp(act, 7));
        bubble.setBackground(UiKit.rounded(act, 0xF2141417, 0x33FFFFFF, 12));
        bubble.setMaxWidth(UiKit.dp(act, 170));
        if (android.os.Build.VERSION.SDK_INT >= 21) bubble.setElevation(UiKit.dp(act, 6));
        bubble.setVisibility(View.INVISIBLE);
        bubble.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        // BOTTOM gravity (not TOP): bottomMargin is ignored under TOP gravity,
        // which left the bubble at the top of the 196dp box, ~150dp above the fox.
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        blp.bottomMargin = UiKit.dp(act, FOX_DP + 6);
        box.addView(bubble, blp);

        fox = new ImageView(act);
        fox.setImageResource(R.drawable.fox_pet);
        fox.setScaleType(ImageView.ScaleType.FIT_CENTER);
        fox.setContentDescription(petName() + ", your Minevex AI pet. Tap to talk, drag or throw me anywhere, long-press for food and care.");
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                UiKit.dp(act, FOX_DP), UiKit.dp(act, FOX_DP), Gravity.BOTTOM | Gravity.END);
        box.addView(fox, flp);

        // Double-tap quick actions: in-place mini box above the fox (Feed food
        // icon + Talk chat icon), same look as PC — no system dialog.
        quickRow = new LinearLayout(act);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.setGravity(Gravity.CENTER);
        quickRow.setVisibility(View.GONE);
        FrameLayout.LayoutParams qlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        qlp.bottomMargin = UiKit.dp(act, FOX_DP + 8);
        quickRow.setLayoutParams(qlp);
        LinearLayout.LayoutParams q1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        q1.rightMargin = UiKit.dp(act, 8);
        quickRow.addView(quickActionButton("food", "Feed", new Runnable() {
            @Override public void run() { feed(); }
        }), q1);
        quickRow.addView(quickActionButton("chat", "Talk", new Runnable() {
            @Override public void run() { talkDialog(); }
        }));
        box.addView(quickRow);

        // Inline chat panel (PC parity): lives inside the pet box itself, so
        // typing and the reply bubble share one surface — no separate popup.
        chatPanel = buildChatPanel();
        FrameLayout.LayoutParams cpLp = new FrameLayout.LayoutParams(
                UiKit.dp(act, 232), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        cpLp.topMargin = UiKit.dp(act, 52);
        chatPanel.setLayoutParams(cpLp);
        box.addView(chatPanel);

        fox.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                float rx = e.getRawX();
                float ry = e.getRawY();
                long now = System.currentTimeMillis();
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        stopWalkAndFling();
                        hideQuickActions();
                        dragging = true;
                        downRawX = rx;
                        downRawY = ry;
                        startTx = box.getTranslationX();
                        startTy = box.getTranslationY();
                        downTimeMs = now;
                        lastX = rx;
                        lastY = ry;
                        lastT = now;
                        velX = 0;
                        velY = 0;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float nx = startTx + (rx - downRawX);
                        float ny = startTy + (ry - downRawY);
                        box.setTranslationX(clampX(nx));
                        box.setTranslationY(clampY(ny));
                        long dt = Math.max(1L, now - lastT);
                        if (dt <= 120) {
                            velX = (rx - lastX) / dt;
                            velY = (ry - lastY) / dt;
                        }
                        lastX = rx;
                        lastY = ry;
                        lastT = now;
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        dragging = false;
                        float moved = Math.abs(rx - downRawX) + Math.abs(ry - downRawY);
                        long heldMs = now - downTimeMs;
                        if (moved < UiKit.dp(act, 10)) {
                            if (heldMs >= 500) showCareMenu();
                            else if (now - lastTapUpMs < 350) {
                                // Double-tap: quick actions (Feed / Talk icons).
                                lastTapUpMs = 0;
                                showQuickActions();
                            } else {
                                lastTapUpMs = now;
                                onPetTap();
                            }
                        } else {
                            float speed = (float) Math.hypot(velX, velY);
                            if (speed > 0.45f && e.getActionMasked() == MotionEvent.ACTION_UP) {
                                startFling(velX, velY);
                            } else {
                                savePos();
                            }
                        }
                        return true;
                    }
                    default:
                        return true;
                }
            }
        });

        root.addView(box);

        root.post(new Runnable() {
            @Override public void run() {
                float sx = prefs.getFloat("pos_x", Float.NaN);
                float sy = prefs.getFloat("pos_y", Float.NaN);
                if (!Float.isNaN(sx) && !Float.isNaN(sy)) {
                    box.setTranslationX(clampX(sx));
                    box.setTranslationY(clampY(sy));
                } else {
                    box.setTranslationX(clampX(root.getWidth() - box.getWidth() - UiKit.dp(act, 10)));
                    box.setTranslationY(clampY(root.getHeight() - box.getHeight() - UiKit.dp(act, 86)));
                }
                applyDecay();
                refreshMood(true);
                staying = prefs.getBoolean("stay", false);
                if (!staying) startBob();
                if (!prefs.getBoolean("greeted_v1", false)) {
                    prefs.edit().putBoolean("greeted_v1", true).apply();
                    showBubble("Hi! I'm " + petName() + ", your Minevex AI pet! Drag or throw me anywhere, tap me to talk, hold me for snacks.", 5600);
                }
                scheduleIdle();
                scheduleBlink();
                scheduleWander(9000);
            }
        });
    }

    // ---------- positioning / motion ----------

    // Bounds are computed for the FOX itself (bottom-end of the 184x196dp box),
    // not the whole box: clamping by the box made throws stop/bounce ~150dp
    // before the fox visually reached any screen edge ("nabangga agad").
    private float foxLeftInBox() {
        int boxW = box != null ? box.getWidth() : UiKit.dp(act, BOX_W_DP);
        int foxW = fox != null && fox.getWidth() > 0 ? fox.getWidth() : UiKit.dp(act, FOX_DP);
        return Math.max(0, boxW - foxW);
    }

    private float foxTopInBox() {
        int boxH = box != null ? box.getHeight() : UiKit.dp(act, BOX_H_DP);
        int foxH = fox != null && fox.getHeight() > 0 ? fox.getHeight() : UiKit.dp(act, FOX_DP);
        return Math.max(0, boxH - foxH);
    }

    private float clampX(float x) {
        float minX = -foxLeftInBox();
        float foxW = fox != null && fox.getWidth() > 0 ? fox.getWidth() : UiKit.dp(act, FOX_DP);
        float maxX = Math.max(minX, root.getWidth() - foxLeftInBox() - foxW);
        return Math.max(minX, Math.min(maxX, x));
    }

    private float clampY(float y) {
        float minY = -foxTopInBox();
        float foxH = fox != null && fox.getHeight() > 0 ? fox.getHeight() : UiKit.dp(act, FOX_DP);
        float maxY = Math.max(minY, root.getHeight() - foxTopInBox() - foxH);
        return Math.max(minY, Math.min(maxY, y));
    }

    private void savePos() {
        if (box == null) return;
        prefs.edit().putFloat("pos_x", box.getTranslationX()).putFloat("pos_y", box.getTranslationY()).apply();
    }

    private void stopWalkAndFling() {
        if (walkAnimator != null && walkAnimator.isRunning()) walkAnimator.cancel();
        walking = false;
        if (flingTask != null) handler.removeCallbacks(flingTask);
        flinging = false;
        if (box != null) box.setRotation(0f);
    }

    private void startFling(float vx, float vy) {
        flinging = true;
        final float[] v = new float[] { vx, vy };
        final long[] lastFrame = new long[] { System.currentTimeMillis() };
        flingTask = new Runnable() {
            @Override public void run() {
                if (!flinging || box == null) return;
                long now = System.currentTimeMillis();
                float dt = Math.max(1f, now - lastFrame[0]);
                lastFrame[0] = now;
                float nx = box.getTranslationX() + v[0] * dt;
                float ny = box.getTranslationY() + v[1] * dt;
                float foxLeft = foxLeftInBox();
                float foxTop = foxTopInBox();
                float foxW = fox != null && fox.getWidth() > 0 ? fox.getWidth() : UiKit.dp(act, FOX_DP);
                float foxH = fox != null && fox.getHeight() > 0 ? fox.getHeight() : UiKit.dp(act, FOX_DP);
                float minX = -foxLeft;
                float minY = -foxTop;
                float maxX = Math.max(minX, root.getWidth() - foxLeft - foxW);
                float maxY = Math.max(minY, root.getHeight() - foxTop - foxH);
                if (nx < minX) { nx = minX; v[0] = Math.abs(v[0]) * 0.55f; }
                if (nx > maxX) { nx = maxX; v[0] = -Math.abs(v[0]) * 0.55f; }
                if (ny < minY) { ny = minY; v[1] = Math.abs(v[1]) * 0.55f; }
                if (ny > maxY) { ny = maxY; v[1] = -Math.abs(v[1]) * 0.55f; }
                box.setTranslationX(nx);
                box.setTranslationY(ny);
                box.setRotation(Math.max(-26f, Math.min(26f, v[0] * 14f)));
                double decay = Math.pow(0.5, dt / 1000.0);
                v[0] *= decay;
                v[1] *= decay;
                if (Math.hypot(v[0], v[1]) < 0.035) {
                    flinging = false;
                    box.animate().rotation(0f).setDuration(180).start();
                    savePos();
                    setMood(MOOD_EXCITED, 2500);
                    showBubble(pick(new String[] {
                            "Wheee! I flew!", "Safe landing!", "Throw me again, throw me again!" }), 2600);
                    return;
                }
                handler.postDelayed(this, 16);
            }
        };
        handler.post(flingTask);
    }

    private void scheduleWander(long delayMs) {
        if (wanderTask != null) handler.removeCallbacks(wanderTask);
        wanderTask = new Runnable() {
            @Override public void run() {
                if (act == null || act.isFinishing() || box == null || !box.isAttachedToWindow()) return;
                if (chatOpen) {
                    // Paused while the user is typing in the chat dialog.
                    scheduleWander(4000);
                    return;
                }
                if (staying) {
                    // "Stay where you are" mode (persisted): never wander off.
                    scheduleWander(4000);
                    return;
                }
                if (!dragging && !flinging && !walking && root.getWidth() > 0) {
                    if (rnd.nextFloat() < 0.15f) {
                        // Sit and look around like a real pet instead of walking.
                        jump();

                        scheduleWander(7000 + rnd.nextInt(7000));
                        return;
                    }
                    float tx;
                    float ty;
                    boolean toPlay = false;
                    View anchor = playAnchor;
                    if (anchor != null && anchor.isAttachedToWindow() && anchor.getVisibility() == View.VISIBLE
                            && anchor.getWidth() > 0 && rnd.nextFloat() < 0.30f) {
                        // Walk over and hop up onto the PLAY button, then jump with joy.
                        int[] aloc = new int[2];
                        anchor.getLocationInWindow(aloc);
                        int[] rloc = new int[2];
                        root.getLocationInWindow(rloc);
                        float ax = aloc[0] - rloc[0];
                        float ay = aloc[1] - rloc[1];
                        float foxHPx = UiKit.dp(act, FOX_DP);
                        tx = clampX(ax + anchor.getWidth() / 2f - box.getWidth() / 2f);
                        ty = clampY(ay + UiKit.dp(act, 10) - foxHPx);
                        toPlay = true;
                    } else {
                        float maxX = Math.max(0f, root.getWidth() - box.getWidth() - UiKit.dp(act, 8));
                        float maxY = Math.max(0f, root.getHeight() - box.getHeight() - UiKit.dp(act, 8));
                        tx = UiKit.dp(act, 8) + rnd.nextFloat() * Math.max(1f, maxX);
                        ty = UiKit.dp(act, 8) + rnd.nextFloat() * Math.max(1f, maxY);
                    }
                    float dist = (float) Math.hypot(tx - box.getTranslationX(), ty - box.getTranslationY());
                    if (dist > UiKit.dp(act, 110) || toPlay) walkTo(tx, ty, dist, toPlay);
                }
                scheduleWander(7000 + rnd.nextInt(7000));
            }
        };
        handler.postDelayed(wanderTask, delayMs);
    }

    private void walkTo(final float tx, final float ty, float distPx, final boolean toPlay) {
        final float sx = box.getTranslationX();
        final float sy = box.getTranslationY();
        float speed = mood == MOOD_HUNGRY ? 0.11f : mood == MOOD_SLEEPY ? 0.09f : 0.20f; // px per ms
        long duration = Math.max(450L, (long) (distPx / speed));
        final float hop = Math.min(UiKit.dp(act, 42), distPx * 0.10f);
        walking = true;
        if (bobAnimator != null) bobAnimator.cancel();
        walkAnimator = ValueAnimator.ofFloat(0f, 1f);
        walkAnimator.setDuration(duration);
        walkAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        walkAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                if (!walking || box == null) return;
                float t = (Float) a.getAnimatedValue();
                box.setTranslationX(sx + (tx - sx) * t);
                box.setTranslationY(sy + (ty - sy) * t - (float) Math.sin(Math.PI * t) * hop);
                fox.setRotation((float) Math.sin(t * Math.PI * 6) * 4f);
                // Little stepping bob while walking (replaces idle bob until arrival).
                float stepCycle = distPx / Math.max(1f, UiKit.dp(act, 18));
                fox.setTranslationY(-Math.abs((float) Math.sin(t * stepCycle * Math.PI)) * UiKit.dp(act, 2));
                // Alternate the paw frames so the feet actually stride.
                int phase = (int) Math.floor(t * stepCycle) % 2;
                setFoxFrame(phase == 0 ? FRAME_STEP_A : FRAME_STEP_B);
            }
        });
        walkAnimator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                walking = false;
                if (box != null) {
                    box.setTranslationX(tx);
                    box.setTranslationY(ty);
                    if (fox != null) { fox.setRotation(0f); fox.setTranslationY(0f); }
                    setFoxFrame(FRAME_IDLE);
                    startBob();
                    savePos();
                    applyDecay();
                    refreshMood(false);
                    if (toPlay) {
                        jump();
                        setMood(MOOD_EXCITED, 3000);
                        setTimeoutRefreshMood(3500);

                    } else if (rnd.nextFloat() < 0.35f) jump();
                }
            }
            @Override public void onAnimationCancel(Animator a) {
                walking = false;
                if (fox != null) { fox.setRotation(0f); fox.setTranslationY(0f); }
                setFoxFrame(FRAME_IDLE);
                startBob();
            }
        });
        walkAnimator.start();
    }

    private void jump() {
        if (fox == null) return;
        float hopPx = UiKit.dp(act, 34);
        ObjectAnimator up = ObjectAnimator.ofFloat(fox, "translationY", 0f, -hopPx);
        up.setDuration(180);
        ObjectAnimator down = ObjectAnimator.ofFloat(fox, "translationY", -hopPx, 0f);
        down.setDuration(200);
        ObjectAnimator squash = ObjectAnimator.ofFloat(fox, "scaleY", 1f, 0.88f, 1f);
        squash.setDuration(380);
        squash.setStartDelay(340);
        up.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) { down.start(); }
        });
        up.start();
        squash.start();
    }

    private void startBob() {
        if (fox == null) return;
        if (bobAnimator != null) bobAnimator.cancel();
        if (staying) {
            // Stay mode: planted in place, no idle bobbing.
            fox.setTranslationY(0f);
            fox.setRotation(0f);
            return;
        }
        float amp = mood == MOOD_SLEEPY ? UiKit.dp(act, 2) : mood == MOOD_EXCITED ? UiKit.dp(act, 7) : UiKit.dp(act, 4);
        long dur = mood == MOOD_SLEEPY ? 1700L : mood == MOOD_EXCITED ? 480L : 900L;
        bobAnimator = ObjectAnimator.ofFloat(fox, "translationY", 0f, -amp);
        bobAnimator.setDuration(dur);
        bobAnimator.setRepeatCount(ValueAnimator.INFINITE);
        bobAnimator.setRepeatMode(ValueAnimator.REVERSE);
        bobAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        bobAnimator.start();
        fox.setRotation(mood == MOOD_SLEEPY ? 5f : 0f);
    }

    // ---------- hunger / mood / emotions ----------

    private void applyDecay() {
        long now = System.currentTimeMillis();
        long elapsedMin = Math.max(0L, (now - lastDecayMs) / 60000L);
        if (elapsedMin > 0) {
            hunger = Math.max(0, hunger - (int) Math.ceil(elapsedMin * 0.25));
            lastDecayMs = now;
            saveState();
        }
    }

    private void saveState() {
        prefs.edit().putInt("hunger", hunger).putLong("last_decay_ms", lastDecayMs).apply();
    }

    private void setFoxFrame(int frame) {
        if (fox == null || frame == foxFrame) return;
        foxFrame = frame;
        int res = frame == FRAME_BLINK ? R.drawable.fox_pet_blink
                : frame == FRAME_STEP_A ? R.drawable.fox_pet_step_a
                : frame == FRAME_STEP_B ? R.drawable.fox_pet_step_b
                : R.drawable.fox_pet;
        fox.setImageResource(res);
    }

    /** Periodic blink (closed-eye frame for ~140ms), paused while walking. */
    private void scheduleBlink() {
        if (blinkTask != null) handler.removeCallbacks(blinkTask);
        blinkTask = new Runnable() {
            @Override public void run() {
                if (act == null || act.isFinishing() || box == null || !box.isAttachedToWindow()) return;
                if (!walking && !flinging) {
                    setFoxFrame(FRAME_BLINK);
                    handler.postDelayed(new Runnable() {
                        @Override public void run() { if (!walking) setFoxFrame(FRAME_IDLE); }
                    }, 140);
                }
                handler.postDelayed(this, 2400 + rnd.nextInt(2800));
            }
        };
        handler.postDelayed(blinkTask, 2400 + rnd.nextInt(2800));
    }

    /** Display name in Settings (default "Vexo"), editable by the user. */
    private String petName() {
        String n = prefs.getString("pet_name", "Vexo");
        return n != null && n.trim().length() > 0 ? n.trim() : "Vexo";
    }

    /** Re-reads the Settings name into live UI strings after a rename. */
    public static void refreshName() {
        if (current != null && current.fox != null) {
            current.fox.setContentDescription(current.petName()
                    + ", your Minevex AI pet. Tap to talk, drag or throw me anywhere, long-press for food and care.");
            current.refreshChatLabels();
        }
    }

    private void setMood(int newMood, long forMs) {
        mood = newMood;
        moodUntilMs = forMs > 0 ? System.currentTimeMillis() + forMs : 0L;
        refreshFoxMood();
        startBob();
    }

    private void refreshMood(boolean force) {
        if (!force && mood == MOOD_EXCITED && System.currentTimeMillis() < moodUntilMs) return;
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        int computed;
        if (hunger < 20) computed = MOOD_HUNGRY;
        else if (h < 5) computed = MOOD_SLEEPY;
        else computed = MOOD_HAPPY;
        if (computed != mood || force) {
            mood = computed;
            moodUntilMs = 0L;
            refreshFoxMood();
            startBob();
        }
    }

    private void refreshFoxMood() {
        if (fox == null) return;
        fox.setAlpha(mood == MOOD_HUNGRY ? 0.68f : mood == MOOD_SLEEPY ? 0.85f : 1f);
    }

    // ---------- bubble speech ----------

    /** Makes http(s) URLs in bubble text directly tappable (opens the browser). */
    private CharSequence linkifyBubble(String text) {
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(text);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://[^\\s]+").matcher(text);
        while (m.find()) {
            sb.setSpan(new android.text.style.URLSpan(m.group()), m.start(), m.end(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    private void showBubble(String text, long millis) {
        if (bubble == null || text == null || text.length() == 0) return;
        bubble.setText(linkifyBubble(text));
        bubble.setVisibility(View.VISIBLE);
        if (hideBubbleTask != null) handler.removeCallbacks(hideBubbleTask);
        hideBubbleTask = new Runnable() {
            @Override public void run() {
                if (bubble != null) bubble.setVisibility(View.INVISIBLE);
            }
        };
        handler.postDelayed(hideBubbleTask, millis);
    }

    private void scheduleIdle() {
        if (idleTask != null) handler.removeCallbacks(idleTask);
        idleTask = new Runnable() {
            @Override public void run() {
                if (act == null || act.isFinishing() || box == null || !box.isAttachedToWindow()) return;
                applyDecay();
                refreshMood(false);
                // Speech is tap/chat-triggered only: decay + mood still refresh
                // here, but no spontaneous lines (they buried her chat replies).
                handler.postDelayed(this, 16000 + rnd.nextInt(12000));
            }
        };
        handler.postDelayed(idleTask, 14000);
    }

    private String pick(String[] lines) {
        return lines[rnd.nextInt(lines.length)];
    }

    private static final String[] IDLE_LINES = {
            "Watching you play... you're doing great!",
            "Did you know? Long-press me for snacks.",
            "I love wandering around the launcher with you.",
            "Throw me anywhere — I always land on my paws!",
            "I'm your AI pet. Tap me, then choose Talk — by voice, text, or both!",
            "Shiny shaders, smooth FPS... good choices!",
            "Psst. The search box in Mods now finds your installed mods too.",
    };

    private static final String[] HUNGRY_LINES = {
            "I'm so hungry... long-press me and pick Feed, please?",
            "My tummy is rumbling. Snacks?",
            "Too hungry to walk fast... feed me?",
            "A berry/apple would make my day...",
    };

    private static final String[] FED_LINES = {
            "Yum! Thank you!",
            "Nom nom nom. Delicious!",
            "Best snack ever. I feel strong again!",
    };

    private static final String[] PET_LINES = {
            "Hehe, that tickles!",
            "You're my favorite human.",
            "Happy fox noises!",
            "Best day ever!",
    };

    // ---------- interactions ----------

    private void onPetTap() {
        applyDecay();
        refreshMood(false);
        bounce();
        if (mood == MOOD_HUNGRY) {
            showBubble(pick(HUNGRY_LINES), 4200);
        } else if (mood == MOOD_SLEEPY) {
            showBubble("Zzz... five more minutes... okay, hi!", 3800);
        } else {
            showBubble(greetingLine(), 4200);
        }
    }

    private String greetingLine() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (h < 5) return "Up at this hour? I'm here with you.";
        if (h < 12) return pick(new String[] {
                "Good morning! Ready to play?", "Morning! Let's get some FPS today." });
        if (h < 18) return pick(new String[] {
                "Good afternoon! Hold me for a snack menu.", "Hey hey! What's the plan today?" });
        return pick(new String[] {
                "Good evening! One more world before bed?", "Night gaming hits different, right?" });
    }

    private android.view.View quickActionButton(String icon, String label, final Runnable action) {
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 10), UiKit.dp(act, 14), UiKit.dp(act, 10));
        UiKit.VectorIconView iv = new UiKit.VectorIconView(act, icon, 0xFFFFFFFF);
        iv.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(act, 26), UiKit.dp(act, 26)));
        col.addView(iv);
        TextView tv = new TextView(act);
        tv.setText(label);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(11f);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = UiKit.dp(act, 4);
        tv.setLayoutParams(tlp);
        col.addView(tv);
        col.setBackground(UiKit.rounded(act, 0xE6111114, UiKit.ACCENT, 14));
        col.setClickable(true);
        col.setFocusable(true);
        col.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                hideQuickActions();
                action.run();
            }
        });
        return col;
    }

    private void hideQuickActions() {
        if (quickRow != null) quickRow.setVisibility(View.GONE);
    }

    /** Double-tap: in-place mini box above the fox (Feed food-icon + Talk chat-icon), same look as PC. */
    private void showQuickActions() {
        if (quickRow == null) return;
        if (quickRow.getVisibility() == View.VISIBLE) {
            quickRow.setVisibility(View.GONE);
            return;
        }
        if (bubble != null) bubble.setVisibility(View.INVISIBLE);
        quickRow.setVisibility(View.VISIBLE);
    }

    private void showCareMenu() {
        applyDecay();
        refreshMood(false);
        PopupMenu menu = new PopupMenu(act, fox);
        menu.getMenu().add(0, 1, 0, "Feed  (hunger " + hunger + "%)");
        menu.getMenu().add(0, 2, 0, "Pet " + petName());
        menu.getMenu().add(0, 3, 0, "Talk to " + petName() + " — type (AI)");
        menu.getMenu().add(0, 5, 0, staying ? "Wander again" : "Stay here");
        menu.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override public boolean onMenuItemClick(android.view.MenuItem item) {
                if (item.getItemId() == 1) feed();
                else if (item.getItemId() == 2) petVexy();
                else if (item.getItemId() == 3) talkDialog();
                else if (item.getItemId() == 5) setStaying(!staying);
                return true;
            }
        });
        menu.show();
    }

    private void feed() {
        hunger = Math.min(100, hunger + 35);
        lastDecayMs = System.currentTimeMillis();
        saveState();
        setMood(MOOD_EXCITED, 6000);
        setTimeoutRefreshMood(6500);
        jump();
        spawnHearts();
        showBubble(pick(FED_LINES) + "  (Hunger " + hunger + "%)", 4200);
    }

    private void petVexy() {
        setMood(MOOD_EXCITED, 5000);
        setTimeoutRefreshMood(5500);
        jump();
        spawnHearts();
        showBubble(pick(PET_LINES), 3800);
    }

    private void setTimeoutRefreshMood(long delayMs) {
        handler.postDelayed(new Runnable() {
            @Override public void run() { refreshMood(true); }
        }, delayMs);
    }

    private void bounce() {
        if (fox == null) return;
        fox.animate().scaleX(1.10f).scaleY(1.10f).setDuration(110).withEndAction(new Runnable() {
            @Override public void run() {
                if (fox != null) fox.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
            }
        }).start();
    }

    private void spawnHearts() {
        if (box == null) return;
        for (int i = 0; i < 3; i++) {
            final TextView heart = new TextView(act);
            heart.setText("♥");
            heart.setTextColor(0xFFF472B6);
            heart.setTextSize(16f);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.END);
            lp.rightMargin = UiKit.dp(act, 18 + rnd.nextInt(36));
            lp.bottomMargin = UiKit.dp(act, FOX_DP - 8);
            heart.setLayoutParams(lp);
            box.addView(heart);
            heart.animate().translationY(-UiKit.dp(act, 42)).alpha(0f).setDuration(950).withEndAction(new Runnable() {
                @Override public void run() { if (heart.getParent() == box) box.removeView(heart); }
            }).start();
        }
    }

    // ---------- voice input (system recognizer; reply stays a text bubble) ----------

    private void startVoice() {
        // Ask for the microphone right away so the pet can actually hear the user.
        if (android.os.Build.VERSION.SDK_INT >= 23
                && act.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            showBubble("I need microphone permission to hear you...", 3500);
            act.requestPermissions(new String[] { android.Manifest.permission.RECORD_AUDIO }, REQ_MIC);
            return;
        }
        launchRecognizer();
    }

    private android.speech.SpeechRecognizer speechRecognizer;

    private void destroySpeechRecognizer() {
        if (speechRecognizer != null) {
            try { speechRecognizer.destroy(); } catch (Throwable ignored) {}
            speechRecognizer = null;
        }
    }

    /** In-launcher voice chat: listens in-app (no external Google voice activity). */
    private void launchRecognizer() {
        try {
            destroySpeechRecognizer();
            if (!android.speech.SpeechRecognizer.isRecognitionAvailable(act)) {
                showBubble("Voice recognition isn't available on this device. Type instead!", 4500);
                return;
            }
            showBubble("Listening...", 4000);
            speechRecognizer = android.speech.SpeechRecognizer.createSpeechRecognizer(act);
            speechRecognizer.setRecognitionListener(new android.speech.RecognitionListener() {
                @Override public void onReadyForSpeech(android.os.Bundle params) {}
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onError(int error) {
                    destroySpeechRecognizer();
                    if (error == android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        showBubble("I'm still listening to the previous one — try again in a sec.", 3500);
                    } else {
                        showBubble("I didn't catch that. Try typing or speaking again!", 4000);
                    }
                }
                @Override public void onResults(android.os.Bundle results) {
                    ArrayList<String> matches = results != null
                            ? results.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION) : null;
                    destroySpeechRecognizer();
                    if (matches != null && !matches.isEmpty() && matches.get(0) != null && matches.get(0).trim().length() > 0) {
                        askAi(matches.get(0).trim());
                    } else {
                        showBubble("I didn't catch that. Try typing or speaking again!", 4000);
                    }
                }
                @Override public void onPartialResults(android.os.Bundle partialResults) {}
                @Override public void onEvent(int eventType, android.os.Bundle params) {}
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, act.getPackageName());
            speechRecognizer.startListening(intent);
        } catch (Exception e) {
            destroySpeechRecognizer();
            showBubble("Voice input isn't available on this device. Type instead — long-press me > Talk (type)!", 4500);
        }
    }

    // ---------- chat: real AI endpoint with local fallback ----------

    /** PC-style chat panel inside the pet box: title + close, input, Send, Mic. */
    private LinearLayout buildChatPanel() {
        LinearLayout panel = new LinearLayout(act);
        panel.setOrientation(LinearLayout.VERTICAL);
        // Glass panel (PC parity): translucent fill + hairline border + elevation.
        // The near-black fill belongs to the chat INPUT only (petInputBg below).
        panel.setBackground(UiKit.rounded(act, 0xED16181D, 0x26FFFFFF, 12));
        if (android.os.Build.VERSION.SDK_INT >= 21) panel.setElevation(UiKit.dp(act, 8));
        panel.setPadding(UiKit.dp(act, 8), UiKit.dp(act, 8), UiKit.dp(act, 8), UiKit.dp(act, 8));
        panel.setVisibility(View.GONE);
        panel.setClickable(true);
        panel.setFocusable(true);

        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        chatTitle = new TextView(act);
        chatTitle.setText("Talk to " + petName());
        chatTitle.setTextColor(0xFFFFFFFF);
        chatTitle.setTextSize(11f);
        chatTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        head.addView(chatTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView closeBtn = new TextView(act);
        closeBtn.setText("✕");
        closeBtn.setTextColor(0xFF94A3B8);
        closeBtn.setTextSize(12f);
        closeBtn.setPadding(UiKit.dp(act, 6), UiKit.dp(act, 2), UiKit.dp(act, 6), UiKit.dp(act, 2));
        closeBtn.setClickable(true);
        closeBtn.setFocusable(true);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeInlineChat(); }
        });
        head.addView(closeBtn);
        panel.addView(head);

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        chatInput = new android.widget.EditText(act);
        chatInput.setHint("Ask " + petName() + " anything...");
        chatInput.setSingleLine(true);
        chatInput.setTextSize(11f);
        chatInput.setTextColor(0xFFFFFFFF);
        chatInput.setHintTextColor(0xFF71717A);
        chatInput.setBackground(UiKit.petInputBg(act));
        chatInput.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 7), UiKit.dp(act, 10), UiKit.dp(act, 7));
        chatInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView tv, int actionId, android.view.KeyEvent event) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                    sendInlineChat();
                    return true;
                }
                return false;
            }
        });
        row.addView(chatInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView sendBtn = new TextView(act);
        sendBtn.setText("Send");
        sendBtn.setTextColor(0xFFFFFFFF);
        sendBtn.setTextSize(11f);
        sendBtn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setBackground(UiKit.rounded(act, 0xFF7C3AED, 0, 8));
        sendBtn.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 7), UiKit.dp(act, 10), UiKit.dp(act, 7));
        sendBtn.setClickable(true);
        sendBtn.setFocusable(true);
        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendInlineChat(); }
        });
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.leftMargin = UiKit.dp(act, 6);
        row.addView(sendBtn, sbLp);

        TextView micBtn = new TextView(act);
        micBtn.setText("Mic");
        micBtn.setTextColor(0xFFE4E4E7);
        micBtn.setTextSize(11f);
        micBtn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        micBtn.setGravity(Gravity.CENTER);
        micBtn.setBackground(UiKit.rounded(act, 0x1AFFFFFF, 0x24FFFFFF, 8));
        micBtn.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 7), UiKit.dp(act, 10), UiKit.dp(act, 7));
        micBtn.setClickable(true);
        micBtn.setFocusable(true);
        micBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closeInlineChat();
                startVoice();
            }
        });
        LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mbLp.leftMargin = UiKit.dp(act, 6);
        row.addView(micBtn, mbLp);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = UiKit.dp(act, 6);
        panel.addView(row, rowLp);
        return panel;
    }

    /** Opens the in-box chat panel (same entry points as the old popup). */
    private void talkDialog() {
        if (chatPanel == null || chatInput == null) return;
        chatOpen = true;
        if (bobAnimator != null) bobAnimator.cancel();
        hideQuickActions();
        if (bubble != null) bubble.setVisibility(View.INVISIBLE);
        refreshChatLabels();
        // Keep the 232dp panel on-screen: anchor by box position instead of
        // always END (which clipped the title/input when the pet was dragged
        // near the left edge — "exo" instead of "Talk to Vexo").
        try {
            FrameLayout.LayoutParams cp = (FrameLayout.LayoutParams) chatPanel.getLayoutParams();
            float density = act.getResources().getDisplayMetrics().density;
            float txDp = box != null ? box.getTranslationX() / density : 0f;
            float swDp = act.getResources().getDisplayMetrics().widthPixels / density;
            int gravity;
            if (txDp < 48f) gravity = Gravity.TOP | Gravity.START;
            else if (txDp + BOX_W_DP > swDp - 48f) gravity = Gravity.TOP | Gravity.END;
            else gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            cp.gravity = gravity;
            cp.leftMargin = 0;
            cp.rightMargin = 0;
            chatPanel.setLayoutParams(cp);
        } catch (Throwable ignored) {}
        chatPanel.setVisibility(View.VISIBLE);
        chatInput.requestFocus();
        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                act.getSystemService(Activity.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(chatInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
    }

    private void closeInlineChat() {
        chatOpen = false;
        if (chatPanel != null) chatPanel.setVisibility(View.GONE);
        if (chatInput != null) chatInput.setText("");
        startBob();
    }

    private void sendInlineChat() {
        String msg = chatInput != null ? chatInput.getText().toString().trim() : "";
        closeInlineChat(); // reply lands in the bubble right above the fox
        if (msg.length() > 0) askAi(msg);
    }

    private void refreshChatLabels() {
        if (chatTitle != null) chatTitle.setText("Talk to " + petName());
        if (chatInput != null) chatInput.setHint("Ask " + petName() + " anything...");
    }

    /** Settings preview: routes a message through the live pet (if attached)
     *  and mirrors the bubble reply to the caller. Returns false when the pet
     *  is not attached (Settings toggle OFF), so callers can say so inline. */
    public static boolean askAiPreview(String msg, PreviewReplyListener preview) {
        PetCompanion pet = current;
        if (pet == null || msg == null || msg.trim().length() == 0) return false;
        pet.askAi(msg.trim(), preview);
        return true;
    }

    private boolean isGreeting(String msg) {
        String q = msg.trim().toLowerCase(Locale.US);
        return q.equals("hi") || q.equals("hello") || q.equals("hey") || q.equals("yo")
                || q.equals("kamusta") || q.equals("kumusta") || q.equals("musta")
                || q.startsWith("hi ") || q.startsWith("hello") || q.startsWith("hey ") || q.startsWith("yo ")
                || q.startsWith("kamusta") || q.startsWith("kumusta") || q.startsWith("musta ")
                || q.startsWith("good morning") || q.startsWith("good afternoon") || q.startsWith("good evening")
                || q.startsWith("good day");
    }

    private String greetingReply() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String timeGreeting = h < 5 ? "Up late with me?"
                : h < 12 ? "Good morning!"
                : h < 18 ? "Good afternoon!" : "Good evening!";
        return pick(new String[] {
                "Hi! I'm " + petName() + "! Great to see you.",
                "Hello hello! " + petName() + " at your service.",
                timeGreeting + " I'm " + petName() + " — ready when you are!",
        });
    }

    private String normalizeCmd(String msg) {
        return msg.trim().toLowerCase(Locale.US).replaceAll("[^a-z ]", " ").replaceAll("\\s+", " ").trim();
    }

    private boolean isStayCommand(String msg) {
        String q = normalizeCmd(msg);
        return q.equals("stay") || q.startsWith("stay ") || q.contains("stay where")
                || q.contains("stay here") || q.contains("stay put") || q.contains("stay still")
                || q.contains("stay lang") || q.contains("dont move") || q.contains("do not move")
                || q.contains("stop moving") || q.contains("tigil ka")
                || q.contains("wag kang gumalaw") || q.contains("huwag kang gumalaw");
    }

    private boolean isMoveCommand(String msg) {
        String q = normalizeCmd(msg);
        return q.contains("come here") || q.contains("follow me") || q.contains("you can move")
                || q.contains("start moving") || q.contains("move around") || q.contains("ok move")
                || q.contains("wander") || q.contains("gumala ka") || q.contains("sige gumalaw");
    }

    /** Toggles persistent stay mode; saved to prefs so it survives restarts. */
    private void setStaying(boolean v) {
        staying = v;
        prefs.edit().putBoolean("stay", v).apply();
        if (v) {
            stopWalkAndFling();
            if (bobAnimator != null) bobAnimator.cancel();
            if (fox != null) { fox.setTranslationY(0f); fox.setRotation(0f); }
            setFoxFrame(FRAME_IDLE);
            savePos();
            bounce();
            showBubble("Okay! I'll stay right here until you say move.", 4000);
        } else {
            bounce();
            showBubble("Yay, I can wander again!", 3500);
            if (!chatOpen) startBob();
            scheduleWander(2500);
        }
    }

    private void askAi(final String rawMsg) {
        askAi(rawMsg, null);
    }

    private void askAi(final String rawMsg, final PreviewReplyListener preview) {
        final String userText = rawMsg.length() > 300 ? rawMsg.substring(0, 300) : rawMsg;
        if (isStayCommand(userText)) {
            setStaying(true);
            setMood(MOOD_EXCITED, 3000);
            setTimeoutRefreshMood(3500);
            notifyPreview(preview, "Okay! I'll stay right here until you say move.");
            return;
        }
        if (isMoveCommand(userText)) {
            setStaying(false);
            setMood(MOOD_EXCITED, 3000);
            setTimeoutRefreshMood(3500);
            notifyPreview(preview, "Yay, I can wander again!");
            return;
        }
        if (isGreeting(userText)) {
            // Greetings are answered instantly by name — never leave the player
            // staring at a "..." thinking bubble for a simple hello.
            bounce();
            setMood(MOOD_EXCITED, 3000);
            setTimeoutRefreshMood(3500);
            String greeting = greetingReply();
            showBubble(greeting, 4500);
            notifyPreview(preview, greeting);
            return;
        }
        showBubble("...", 16000);
        notifyPreview(preview, "...");
        bounce();
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                String reply = null;
                try {
                    reply = fetchAiReply(userText);
                } catch (Throwable ignored) {}
                final String local = reply == null || reply.length() == 0 ? localReply(userText.toLowerCase(Locale.US)) : reply;
                handler.post(new Runnable() {
                    @Override public void run() {
                        setMood(MOOD_EXCITED, 4000);
                        setTimeoutRefreshMood(4500);
                        showBubble(local, 7000);
                        notifyPreview(preview, local);
                    }
                });
            }
        }, "minevex-pet-ai");
        t.setDaemon(true);
        t.start();
    }

    private static void notifyPreview(PreviewReplyListener preview, String reply) {
        if (preview != null && reply != null) preview.onReply(reply);
    }

    /** Repairs broken page fragments the AI sometimes emits, e.g. "(download/mobile)". */
    private String fixBrokenLinks(String r) {
        if (r == null) return "";
        r = r.replaceAll("(?i)\\(\\s*/?download/mobile\\s*\\)", "https://minevex.site/client/mobile");
        r = r.replaceAll("(?i)(?<![\\w/.-])/?download/mobile\\b", "https://minevex.site/client/mobile");
        r = r.replaceAll("(?i)\\(\\s*(https://minevex\\.site/[^)\\s]+)\\s*\\)", "$1");
        return r;
    }

    /** Calls the Minevex AI assistant endpoint (keys stay server-side). Returns null on any failure. */
    private String fetchAiReply(String userText) throws Exception {
        String persona = "You are " + petName() + ", a cute pixel fox pet living inside the Minevex Android launcher app. "
                + "Reply in 1-2 short friendly sentences as a plain text chat message (you are text-only, never voice). "
                + "If you mention a website page, always write the FULL url starting with https://minevex.site "
                + "(mobile download page: https://minevex.site/client/mobile). Never write partial paths like (download/mobile) or markdown links. "
                + "Player says: " + userText;
        JSONObject body = new JSONObject();
        body.put("message", persona);
        HttpURLConnection conn = (HttpURLConnection) new URL("https://minevex.site/api/ai/assistant").openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(15000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("User-Agent", "Minevex-Launcher-Android/" + LauncherStore.APP_VERSION);
        OutputStream os = conn.getOutputStream();
        os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        os.flush();
        os.close();
        int code = conn.getResponseCode();
        BufferedReader br = new BufferedReader(new InputStreamReader(
                code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream(), StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        conn.disconnect();
        if (code < 200 || code >= 300) return null;
        String reply = new JSONObject(sb.toString()).optString("reply", "").trim()
                .replace("**", "").replace("`", "").trim();
        reply = fixBrokenLinks(reply);
        if (reply.length() == 0) return null;
        if (reply.length() > 280) reply = reply.substring(0, 277).trim() + "...";
        return reply;
    }

    private String localReply(String q) {
        if (q.contains("hello") || q.contains("hi") || q.contains("hey") || q.contains("yo")
                || q.contains("kamusta") || q.contains("kumusta") || q.contains("musta")) {
            return greetingReply();
        }
        if (q.contains("who are you") || q.contains("your name")) {
            return "I'm " + petName() + " — your Minevex AI pet fox. I float, I snack, I cheer you on.";
        }
        if (q.contains("play") || q.contains("game") || q.contains("minecraft")) {
            return "Hit the big PLAY button and let's go! Pick a profile you love first.";
        }
        if (q.contains("fps") || q.contains("lag") || q.contains("slow")) {
            return "For more FPS: lower the render scale a bit, use MobileGlues on 1.21.11, and keep only the mods you need. In-game settings matter most!";
        }
        if (q.contains("shader") || q.contains("iris")) {
            return "Shaders go in shaderpacks/. Import Hub > Shaders puts them in the right place now — and if a pack crashes the game, we auto-disable it so you can launch again.";
        }
        if (q.contains("vulkan") || q.contains("vulkanmod")) {
            return "VulkanMod works now: real LWJGL Vulkan classes are bundled. Use the Zink renderer — on Adreno I load Turnip automatically. On Mali, Sodium + MobileGlues is the stable path.";
        }
        if (q.contains("update") || q.contains("version")) {
            return "You're on Minevex " + LauncherStore.APP_VERSION + ". Check the Updates tab for anything newer!";
        }
        if (q.contains("hungry") || q.contains("food") || q.contains("eat") || q.contains("feed")) {
            return "I'm at " + hunger + "% hunger. Long-press me and pick Feed!";
        }
        if (q.contains("joke")) {
            return pick(new String[] {
                    "Why did the fox cross the Minecraft world? To get to the other biome!",
                    "What do you call a fox with shaders? A well-rendered fox.",
                    "I would tell you a UDP joke, but you might not get it in one tick."});
        }
        if (q.contains("bye")) {
            return "Bye for now! I'll be walking around here when you return.";
        }
        if (q.contains("thank")) {
            return "Anytime! That's what pet AIs are for.";
        }
        return pick(new String[] {
                "Interesting! Tell me more while I float here.",
                "I ran that through my tiny fox brain: sounds like a plan!",
                "Got it! By the way, tap PLAY when you're ready to jump in.",
                "My AI ears heard that. Try asking me about FPS, shaders, Vulkan, or updates!"});
    }
}
