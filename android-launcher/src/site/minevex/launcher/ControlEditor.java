package site.minevex.launcher;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.SparseArray;
import android.util.SparseBooleanArray;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import net.kdt.pojavlaunch.LwjglGlfwKeycode;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.lwjgl.glfw.CallbackBridge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Full control-layout editor for the Minevex Android launcher.
 * Lets players rename, remap, resize, restyle, clone, delete and reposition every
 * touch control (including new buttons, drawers and D-pad joysticks) while keeping
 * the Minevex dark/violet theme.
 */
public final class ControlEditor {
    private static final String KEY_LAYOUT = "minevex_control_layout_v1";
    private static final String TYPE_BUTTON = "button";
    public static final String TYPE_JOYSTICK = "joystick";
    private static final String TYPE_DRAWER = "drawer";

    public static final class Def {
        public String id;
        public String name = "BUTTON";
        public String type = TYPE_BUTTON;
        public int key1 = -1;
        public int key2 = -1;
        public int key3 = -1;
        public int key4 = -1;

        public int getKeySlot(int slot) {
            if (slot == 1) return key1;
            if (slot == 2) return key2;
            if (slot == 3) return key3;
            if (slot == 4) return key4;
            return -1;
        }

        public void setKeySlot(int slot, int code) {
            if (slot == 1) key1 = code;
            else if (slot == 2) key2 = code;
            else if (slot == 3) key3 = code;
            else if (slot == 4) key4 = code;
        }
        public boolean toggleable = false;
        public boolean passthrough = false;
        public boolean swipeable = false;
        public int bgColor = 0x8C151C2E;
        public int strokeColor = 0x88334155;
        public float strokeWidthDp = 1f;
        public float cornerRadiusDp = 11f;
        public float opacity = 1f;
        public boolean inGame = true;
        public boolean inMenu = false;
        public int gravity = Gravity.START | Gravity.BOTTOM;
        public float marginHDp = 16f;
        public float marginVDp = 24f;
        public float tx = 0f;
        public float ty = 0f;
        public int wDp = 48;
        public int hDp = 48;

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id); o.put("name", name); o.put("type", type);
                o.put("key1", key1); o.put("key2", key2); o.put("key3", key3); o.put("key4", key4);
                o.put("toggleable", toggleable); o.put("passthrough", passthrough); o.put("swipeable", swipeable);
                o.put("bgColor", bgColor); o.put("strokeColor", strokeColor);
                o.put("strokeWidthDp", strokeWidthDp); o.put("cornerRadiusDp", cornerRadiusDp);
                o.put("opacity", opacity); o.put("inGame", inGame); o.put("inMenu", inMenu);
                o.put("gravity", gravity); o.put("marginHDp", marginHDp); o.put("marginVDp", marginVDp);
                o.put("tx", tx); o.put("ty", ty); o.put("wDp", wDp); o.put("hDp", hDp);
            } catch (JSONException ignored) {}
            return o;
        }

        static Def fromJson(JSONObject o) {
            Def d = new Def();
            d.id = o.optString("id", "key_" + System.currentTimeMillis());
            d.name = o.optString("name", "BUTTON");
            d.type = o.optString("type", TYPE_BUTTON);
            d.key1 = parseJsonKey(o, "key1");
            d.key2 = parseJsonKey(o, "key2");
            d.key3 = parseJsonKey(o, "key3");
            d.key4 = parseJsonKey(o, "key4");
            d.toggleable = o.optBoolean("toggleable", false);
            d.passthrough = o.optBoolean("passthrough", false);
            d.swipeable = o.optBoolean("swipeable", false);
            d.bgColor = o.optInt("bgColor", d.bgColor);
            d.strokeColor = o.optInt("strokeColor", d.strokeColor);
            d.strokeWidthDp = (float) o.optDouble("strokeWidthDp", d.strokeWidthDp);
            d.cornerRadiusDp = (float) o.optDouble("cornerRadiusDp", d.cornerRadiusDp);
            d.opacity = (float) o.optDouble("opacity", d.opacity);
            d.inGame = o.optBoolean("inGame", true);
            d.inMenu = o.optBoolean("inMenu", false);
            d.gravity = o.optInt("gravity", d.gravity);
            d.marginHDp = (float) o.optDouble("marginHDp", d.marginHDp);
            d.marginVDp = (float) o.optDouble("marginVDp", d.marginVDp);
            d.tx = (float) o.optDouble("tx", 0);
            d.ty = (float) o.optDouble("ty", 0);
            d.wDp = o.optInt("wDp", d.wDp);
            d.hDp = o.optInt("hDp", d.hDp);
            return d;
        }

        private static int parseJsonKey(JSONObject o, String field) {
            Object raw = o.opt(field);
            if (raw instanceof Number) return ((Number) raw).intValue();
            if (raw instanceof String) {
                String s = ((String) raw).trim();
                if (s.isEmpty()) return -1;
                try { return Integer.parseInt(s); } catch (NumberFormatException ignored) {}
                return ImportManager.mapMinecraftKeyString(s);
            }
            return -1;
        }
    }

    /** Special launcher action keycodes usable in any of the 4 keybind slots. */
    public static final int SPECIAL_KEY_KEYBOARD = 10001;
    public static final int SPECIAL_KEY_TOGGLE_GUI = 10002;

    // Full keyboard + mouse GLFW keycode catalog with categories for the Minevex searchable keybind picker.
    private static final String[] KEY_NAMES = {
        // Special Launcher Actions
        "Keyboard (Phone)", "GUI (Toggle Buttons)",
        // Mouse
        "L Mouse", "R Mouse", "M Mouse", "Mouse 4", "Mouse 5",
        // Letters A-Z
        "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M",
        "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z",
        // Numbers 0-9
        "0", "1", "2", "3", "4", "5", "6", "7", "8", "9",
        // Function Keys F1-F12
        "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12",
        // Control & Navigation
        "Space", "Left Shift", "Right Shift", "Left Ctrl", "Right Ctrl", "Left Alt", "Right Alt",
        "Tab", "Esc", "Enter", "Backspace", "Caps Lock",
        "Insert", "Delete", "Home", "End", "Page Up", "Page Down",
        "Up", "Down", "Left", "Right", "Print Screen", "Pause",
        // Symbols
        "Grave (`)", "Minus (-)", "Equal (=)", "Left Bracket ([)", "Right Bracket (])",
        "Backslash (\\)", "Semicolon (;)", "Apostrophe (')", "Comma (,)", "Period (.)", "Slash (/)",
        // Numpad
        "Numpad 0", "Numpad 1", "Numpad 2", "Numpad 3", "Numpad 4",
        "Numpad 5", "Numpad 6", "Numpad 7", "Numpad 8", "Numpad 9",
        "Numpad .", "Numpad /", "Numpad *", "Numpad -", "Numpad +", "Numpad Enter",
        // Unbound
        "Unspecified"
    };
    private static final int[] KEY_CODES = {
        // Special Launcher Actions
        SPECIAL_KEY_KEYBOARD, SPECIAL_KEY_TOGGLE_GUI,
        // Mouse
        0, 1, 2, 3, 4,
        // Letters A-Z
        65, 66, 67, 68, 69, 70, 71, 72, 73, 74, 75, 76, 77,
        78, 79, 80, 81, 82, 83, 84, 85, 86, 87, 88, 89, 90,
        // Numbers 0-9
        48, 49, 50, 51, 52, 53, 54, 55, 56, 57,
        // Function Keys F1-F12
        290, 291, 292, 293, 294, 295, 296, 297, 298, 299, 300, 301,
        // Control & Navigation
        32, 340, 344, 341, 345, 342, 346,
        258, 256, 257, 259, 280,
        260, 261, 268, 269, 266, 267,
        265, 264, 263, 262, 283, 284,
        // Symbols
        96, 45, 61, 91, 93,
        92, 59, 39, 44, 46, 47,
        // Numpad
        320, 321, 322, 323, 324,
        325, 326, 327, 328, 329,
        330, 331, 332, 333, 334, 335,
        // Unbound
        -1
    };
    private static final String[] KEY_CATS = {
        // Special Launcher Actions
        "Special", "Special",
        // Mouse
        "Mouse", "Mouse", "Mouse", "Mouse", "Mouse",
        // Letters A-Z
        "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters",
        "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters", "Letters",
        // Numbers 0-9
        "Numbers", "Numbers", "Numbers", "Numbers", "Numbers", "Numbers", "Numbers", "Numbers", "Numbers", "Numbers",
        // Function Keys F1-F12
        "F-Keys", "F-Keys", "F-Keys", "F-Keys", "F-Keys", "F-Keys", "F-Keys", "F-Keys", "F-Keys", "F-Keys", "F-Keys", "F-Keys",
        // Control & Navigation
        "Control", "Control", "Control", "Control", "Control", "Control", "Control",
        "Control", "Control", "Control", "Control", "Control",
        "Control", "Control", "Control", "Control", "Control", "Control",
        "Control", "Control", "Control", "Control", "Control", "Control",
        // Symbols
        "Symbols", "Symbols", "Symbols", "Symbols", "Symbols",
        "Symbols", "Symbols", "Symbols", "Symbols", "Symbols", "Symbols",
        // Numpad
        "Numpad", "Numpad", "Numpad", "Numpad", "Numpad",
        "Numpad", "Numpad", "Numpad", "Numpad", "Numpad",
        "Numpad", "Numpad", "Numpad", "Numpad", "Numpad", "Numpad",
        // Unbound
        "Control"
    };

    private boolean hudHidden = false;
    private boolean lastMenuMode = false;

    public static boolean hasGuiToggleKey(Def d) {
        if (d == null) return false;
        return d.key1 == SPECIAL_KEY_TOGGLE_GUI || d.key2 == SPECIAL_KEY_TOGGLE_GUI
            || d.key3 == SPECIAL_KEY_TOGGLE_GUI || d.key4 == SPECIAL_KEY_TOGGLE_GUI;
    }

    /** Formats a GLFW / special keycode as a Minecraft key.keyboard.* / key.mouse.* identifier. */
    public static String toMinecraftKeyString(int code) {
        if (code == SPECIAL_KEY_KEYBOARD) return "key.minevex.keyboard";
        if (code == SPECIAL_KEY_TOGGLE_GUI) return "key.minevex.gui";
        if (code == 0) return "key.mouse.left";
        if (code == 1) return "key.mouse.right";
        if (code == 2) return "key.mouse.middle";
        if (code == 3) return "key.mouse.4";
        if (code == 4) return "key.mouse.5";
        if (code >= 65 && code <= 90) return "key.keyboard." + (char) ('a' + (code - 65));
        if (code >= 48 && code <= 57) return "key.keyboard." + (char) ('0' + (code - 48));
        if (code >= 290 && code <= 301) return "key.keyboard.f" + (code - 289);
        if (code >= 320 && code <= 329) return "key.keyboard.keypad." + (code - 320);
        switch (code) {
            case 32: return "key.keyboard.space";
            case 256: return "key.keyboard.escape";
            case 257: return "key.keyboard.enter";
            case 258: return "key.keyboard.tab";
            case 259: return "key.keyboard.backspace";
            case 260: return "key.keyboard.insert";
            case 261: return "key.keyboard.delete";
            case 262: return "key.keyboard.right";
            case 263: return "key.keyboard.left";
            case 264: return "key.keyboard.down";
            case 265: return "key.keyboard.up";
            case 266: return "key.keyboard.page.up";
            case 267: return "key.keyboard.page.down";
            case 268: return "key.keyboard.home";
            case 269: return "key.keyboard.end";
            case 280: return "key.keyboard.caps.lock";
            case 283: return "key.keyboard.print.screen";
            case 284: return "key.keyboard.pause";
            case 340: return "key.keyboard.left.shift";
            case 341: return "key.keyboard.left.control";
            case 342: return "key.keyboard.left.alt";
            case 344: return "key.keyboard.right.shift";
            case 345: return "key.keyboard.right.control";
            case 346: return "key.keyboard.right.alt";
            case 96: return "key.keyboard.grave.accent";
            case 45: return "key.keyboard.minus";
            case 61: return "key.keyboard.equal";
            case 91: return "key.keyboard.left.bracket";
            case 93: return "key.keyboard.right.bracket";
            case 92: return "key.keyboard.backslash";
            case 59: return "key.keyboard.semicolon";
            case 39: return "key.keyboard.apostrophe";
            case 44: return "key.keyboard.comma";
            case 46: return "key.keyboard.period";
            case 47: return "key.keyboard.slash";
            case 330: return "key.keyboard.keypad.decimal";
            case 331: return "key.keyboard.keypad.divide";
            case 332: return "key.keyboard.keypad.multiply";
            case 333: return "key.keyboard.keypad.subtract";
            case 334: return "key.keyboard.keypad.add";
            case 335: return "key.keyboard.keypad.enter";
            default: return "key.keyboard.unknown";
        }
    }

    public void setHudHidden(boolean hidden) {
        this.hudHidden = hidden;
        updateMenuControlVisuals(lastMenuMode);
    }

    private final GameActivity act;
    private final FrameLayout layer;
    private final FrameLayout root;
    private final SharedPreferences prefs;
    private final MinecraftInstaller.LaunchSpec spec;
    private final List<Def> defs = new ArrayList<Def>();
    private final Map<String, View> views = new HashMap<String, View>();
    private final Map<String, ControlTouch> touches = new HashMap<String, ControlTouch>();
    private final Map<String, Boolean> toggleState = new HashMap<String, Boolean>();
    private final Map<String, View> drawerPanels = new HashMap<String, View>();
    // Multi-touch pointer tracking: unlimited simultaneous fingers + zero stuck keys
    private final SparseArray<Def> activePointerDefs = new SparseArray<Def>();
    private final SparseArray<DpadView> activeDpadPointers = new SparseArray<DpadView>();
    // Minevex/Minevex-style swipeable gesture tracking: finger stays in swipe mode across gaps until ACTION_UP
    private final SparseBooleanArray swipeActivePointers = new SparseBooleanArray();
    private final SparseArray<Def> lastSwipeToggleDef = new SparseArray<Def>();
    private final Map<String, Integer> heldRefCounts = new HashMap<String, Integer>();
    // Per-keycode active hold count so overlapping multi-key buttons (e.g. Crystal PvP 3:[51,RMB] -> 4:[52,RMB])
    // never cancel each other's shared mouse button or trigger Minecraft's 200ms right-click hold delay.
    private final android.util.SparseIntArray keyHoldCounts = new android.util.SparseIntArray();
    private final int[] tmpLoc = new int[2];
    // Attribute-swap macro state: steps are spaced 55ms apart (just over one
    // Minecraft tick+poll) because same-tick keybind batches can never
    // interleave slot-switch and attack. 55ms keeps every step in its own
    // tick while making swipe anchor/pearl sequences noticeably faster than
    // the previous 80ms spacing (players reported having to slow swipes down).
    private final android.os.Handler macroHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final long MACRO_STEP_MS = 55L;
    private int macroSeqToken = 0;
    private boolean macroSeqActive = false;
    private boolean macroReleaseDeferred = false;
    private String macroOwnerId = null;
    private int[] macroHeldCodes = new int[0];
    private int[] macroStepCodes = new int[0];
    private boolean[] macroStepHold = new boolean[0];
    private int macroStepTotal = 0;
    private int macroNextStep = 0;

    /** Fires the previous sequence's not-yet-fired steps immediately, in order.
     *  Called when a new macro starts (e.g. swiping from a pearl button to a
     *  wind-charge button): cancelling the pending steps via token++ silently
     *  ate the pearl throw, so only the wind charge ever fired on a swipe. */
    private void flushPendingMacroSteps() {
        if (!macroSeqActive && !macroReleaseDeferred) return;
        if (macroNextStep < macroStepTotal) {
            LauncherLog.append(act, "MODSYNC", "macro flush owner=" + macroOwnerId
                    + " remaining=" + (macroStepTotal - macroNextStep));
        }
        for (int s = macroNextStep; s < macroStepTotal; s++) {
            boolean last = (s == macroStepTotal - 1);
            fireMacroStep(macroStepCodes[s], macroStepHold[s], last);
            macroNextStep = s + 1;
        }
    }

    private String selectedId;
    private boolean editMode = false;
    private boolean snapping = true;
    private float snapDp = 8f;
    private FrameLayout panel;
    private FrameLayout keyPickerOverlay;
    private View resizeHandleView;
    private LinearLayout floatingActionBar;
    private LinearLayout props;
    private boolean panelOnRight = true;
    private int panelWidthPx = 0;
    private float startRawX, startRawY, startTx, startTy;
    private boolean layerBoundsListenerAttached = false;

    public ControlEditor(GameActivity act, FrameLayerHolder holder, MinecraftInstaller.LaunchSpec spec) {
        this.act = act;
        this.layer = holder.layer;
        this.root = holder.root;
        this.prefs = holder.prefs;
        this.spec = spec;
    }

    /** Simple holder so GameActivity can pass the two FrameLayouts and prefs cleanly. */
    public static final class FrameLayerHolder {
        public final FrameLayout layer;
        public final FrameLayout root;
        public final SharedPreferences prefs;
        public FrameLayerHolder(FrameLayout layer, FrameLayout root, SharedPreferences prefs) {
            this.layer = layer; this.root = root; this.prefs = prefs;
        }
    }

    public boolean isEditMode() { return editMode; }

    /** Allows tapping either half of the screen in edit mode to smoothly glide the panel out of the way. */
    public void onBackgroundTap(float touchX) {
        if (!editMode || panel == null) return;
        int rootW = root.getWidth();
        if (rootW <= 0) return;
        boolean tappedRight = touchX > (rootW * 0.5f);
        if (tappedRight && panelOnRight) {
            dockPanel(false, true);
        } else if (!tappedRight && !panelOnRight) {
            dockPanel(true, true);
        }
    }

    /** Read-only summary used by the in-game sheet; mapping itself stays in this editor. */
    public String keyMapSummary() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < defs.size(); i++) {
            Def d = defs.get(i);
            if (sb.length() > 0) sb.append(" · ");
            sb.append(d.name).append(": ").append(keyName(d.key1));
        }
        return sb.toString();
    }

    private static boolean hasAnySavedControlFile(Context ctx) {
        if (ctx == null) return false;
        java.io.File[] files = new java.io.File[] {
            getPersistentControlProfilesFile(ctx),
            getBackupFile(getPersistentControlProfilesFile(ctx)),
            getInternalControlProfilesFile(ctx),
            getBackupFile(getInternalControlProfilesFile(ctx)),
            getPersistentControlsFile(ctx),
            getInternalControlsFile(ctx)
        };
        for (java.io.File f : files) {
            if (f != null && f.isFile() && f.length() > 10) return true;
        }
        return false;
    }

    private boolean isMc26Profile() {
        return spec != null && spec.mcVersion != null
                && (spec.mcVersion.startsWith("26.") || spec.mcVersion.startsWith("1.26."));
    }

    private void ensureMc263DefaultProfile() {
        if (!isMc26Profile() || act == null) return;
        try {
            JSONObject root = loadProfilesStore(act, prefs);
            JSONArray list = root.optJSONArray("profiles");
            if (list == null) {
                list = new JSONArray();
                root.put("profiles", list);
            }
            boolean has263 = false;
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.optJSONObject(i);
                if (o != null && "mc-26-3-default".equals(o.optString("id", ""))) {
                    has263 = true;
                    break;
                }
            }
            boolean changed = false;
            if (!has263) {
                JSONObject p263 = new JSONObject();
                p263.put("id", "mc-26-3-default");
                p263.put("name", "Minevex 26.3 Default");
                p263.put("controls", defaultControls263JsonArray());
                p263.put("updatedAt", System.currentTimeMillis());
                list.put(p263);
                changed = true;
            }
            if (!prefs.getBoolean("mvx_263_default_ctrl_v1", false)) {
                root.put("activeId", "mc-26-3-default");
                prefs.edit().putBoolean("mvx_263_default_ctrl_v1", true).commit();
                changed = true;
            }
            if (changed) {
                saveProfilesStore(act, prefs, root);
            }
        } catch (Throwable ignored) {}
    }

    public void build() {
        ensureMc263DefaultProfile();
        load();
        if (defs.isEmpty()) {
            defs.addAll(isMc26Profile() ? defaultDefs263() : defaultDefs());
            // Never overwrite an existing saved control layout file on disk if load() hit a transient read glitch.
            if (!hasAnySavedControlFile(act)) {
                save();
            }
        } else if (!prefs.getBoolean("mvx_pri_passthrough_v1", false)) {
            boolean changed = false;
            for (int i = 0; i < defs.size(); i++) {
                Def d = defs.get(i);
                if ("key_pri".equals(d.id) || "key_sec".equals(d.id)) {
                    d.passthrough = true;
                    changed = true;
                }
            }
            if (changed) save();
            prefs.edit().putBoolean("mvx_pri_passthrough_v1", true).commit();
        }
        if (!prefs.getBoolean("mvx_gui_btn_v91", false)) {
            boolean hasGui = false;
            for (int i = 0; i < defs.size(); i++) {
                if (hasGuiToggleKey(defs.get(i))) { hasGui = true; break; }
            }
            if (!hasGui) {
                Def gui = make("key_gui", "GUI", SPECIAL_KEY_TOGGLE_GUI, 38, 28, Gravity.TOP | Gravity.END, 14, 14);
                gui.inGame = true;
                gui.inMenu = true;
                defs.add(gui);
                save();
            }
            prefs.edit().putBoolean("mvx_gui_btn_v91", true).commit();
        }
        if (repairControlVisibilityForProfile()) {
            save();
        }
        rebuildViews();
    }

    private List<Def> defaultDefs263() {
        List<Def> out = new ArrayList<Def>();
        // Left movement cluster (gameplay)
        out.add(make("key_w", "W", 87, 44, 44, Gravity.START | Gravity.BOTTOM, 60, 106));
        out.add(make("key_a", "A", 65, 44, 44, Gravity.START | Gravity.BOTTOM, 12, 58));
        out.add(make("key_s", "S", 83, 44, 44, Gravity.START | Gravity.BOTTOM, 60, 58));
        out.add(make("key_d", "D", 68, 44, 44, Gravity.START | Gravity.BOTTOM, 108, 58));
        if (spec == null || spec.showSprintSneak) {
            Def spr = make("key_sprint", "SPR", 341, 38, 30, Gravity.START | Gravity.BOTTOM, 12, 112);
            spr.toggleable = false; out.add(spr);
            Def snk = make("key_sneak", "SNK", 340, 38, 30, Gravity.START | Gravity.BOTTOM, 112, 112);
            snk.toggleable = false; snk.inMenu = true; out.add(snk);
        }
        // Top-left utility keys (ESC, CHAT+Keyboard, RSHIFT for Minevex 26.3 Menu — visible in both game & menus!)
        Def esc = make("key_esc_263", "ESC", 256, 40, 30, Gravity.START | Gravity.TOP, 12, 14);
        esc.inGame = true; esc.inMenu = true; out.add(esc);
        Def chat = make("key_chat_263", "CHAT", 84, 44, 30, Gravity.START | Gravity.TOP, 12, 50);
        chat.key2 = SPECIAL_KEY_KEYBOARD; chat.inGame = true; chat.inMenu = true; out.add(chat);
        Def mods = make("key_rshift_263", "MODS", 344, 44, 30, Gravity.START | Gravity.TOP, 12, 86);
        mods.inGame = true; mods.inMenu = true; out.add(mods);
        // Right action cluster
        out.add(make("key_jump", "JUMP", 32, 48, 48, Gravity.END | Gravity.BOTTOM, 14, 56));
        Def pri = make("key_pri", "PRI", 0, 48, 48, Gravity.END | Gravity.BOTTOM, 68, 108);
        pri.passthrough = true; pri.inMenu = true; out.add(pri);
        Def sec = make("key_sec", "SEC", 1, 48, 48, Gravity.END | Gravity.BOTTOM, 14, 110);
        sec.passthrough = true; sec.inMenu = true; out.add(sec);
        Def inv = make("key_inv", "INV", 69, 38, 30, Gravity.END | Gravity.BOTTOM, 70, 58);
        inv.inMenu = true; out.add(inv);
        Def drop = make("key_drop", "Q", 81, 38, 30, Gravity.END | Gravity.BOTTOM, 116, 58);
        drop.inMenu = true; out.add(drop);
        Def gui = make("key_gui", "GUI", SPECIAL_KEY_TOGGLE_GUI, 40, 28, Gravity.TOP | Gravity.END, 14, 14);
        gui.inGame = true; gui.inMenu = true; out.add(gui);
        return out;
    }

    private List<Def> defaultDefs() {
        List<Def> out = new ArrayList<Def>();
        out.add(make("key_w", "W", 87, 42, 42, Gravity.START | Gravity.BOTTOM, 58, 102));
        out.add(make("key_a", "A", 65, 42, 42, Gravity.START | Gravity.BOTTOM, 12, 56));
        out.add(make("key_s", "S", 83, 42, 42, Gravity.START | Gravity.BOTTOM, 58, 56));
        out.add(make("key_d", "D", 68, 42, 42, Gravity.START | Gravity.BOTTOM, 104, 56));
        if (spec == null || spec.showSprintSneak) {
            Def spr = make("key_sprint", "SPR", 341, 36, 30, Gravity.START | Gravity.BOTTOM, 12, 108);
            spr.toggleable = false; out.add(spr);
            Def snk = make("key_sneak", "SNK", 340, 36, 30, Gravity.START | Gravity.BOTTOM, 110, 108);
            snk.toggleable = false; snk.inMenu = true; out.add(snk);
        }
        out.add(make("key_jump", "JUMP", 32, 46, 46, Gravity.END | Gravity.BOTTOM, 14, 56));
        Def pri = make("key_pri", "PRI", 0, 46, 46, Gravity.END | Gravity.BOTTOM, 66, 106);
        pri.passthrough = true; pri.inMenu = true; out.add(pri);
        Def sec = make("key_sec", "SEC", 1, 46, 46, Gravity.END | Gravity.BOTTOM, 14, 108);
        sec.passthrough = true; sec.inMenu = true; out.add(sec);
        Def inv = make("key_inv", "INV", 69, 36, 30, Gravity.END | Gravity.BOTTOM, 68, 58);
        inv.inMenu = true; out.add(inv);
        Def drop = make("key_drop", "Q", 81, 36, 30, Gravity.END | Gravity.BOTTOM, 114, 58);
        drop.inMenu = true; out.add(drop);
        Def gui = make("key_gui", "GUI", SPECIAL_KEY_TOGGLE_GUI, 38, 28, Gravity.TOP | Gravity.END, 14, 14);
        gui.inGame = true; gui.inMenu = true; out.add(gui);
        return out;
    }

    private Def make(String id, String name, int code, int w, int h, int gravity, float mh, float mv) {
        Def d = new Def();
        d.id = id; d.name = name; d.key1 = code; d.wDp = w; d.hDp = h;
        d.gravity = gravity; d.marginHDp = mh; d.marginVDp = mv;
        return d;
    }

    private Def find(String id) {
        for (int i = 0; i < defs.size(); i++) if (id.equals(defs.get(i).id)) return defs.get(i);
        return null;
    }

    /**
     * Returns the key code currently bound in any control to {@code wantedKeyName}
     * (matching F1, F5, Mouse, W, etc.) or {@code fallback} when no control uses it.
     * Lets in-game shortcuts track user rebinds instead of hardcoding a key.
     */
    public int findBoundKeyCode(String wantedKeyName, int fallback) {
        if (wantedKeyName == null || wantedKeyName.length() == 0) return fallback;
        String wanted = wantedKeyName.trim();
        for (int i = 0; i < defs.size(); i++) {
            Def d = defs.get(i);
            if (d == null) continue;
            for (int slot = 1; slot <= 4; slot++) {
                int code = d.getKeySlot(slot);
                if (code < 0) continue;
                if (wanted.equalsIgnoreCase(keyName(code))) return code;
            }
        }
        return fallback;
    }

    private void rebuildViews() {
        layer.removeAllViews();
        views.clear();
        touches.clear();
        drawerPanels.clear();
        for (int i = 0; i < defs.size(); i++) {
            Def d = defs.get(i);
            View v = createView(d);
            views.put(d.id, v);
            layer.addView(v, layoutParams(d));
            applyDef(d, v);
        }
        if (!layerBoundsListenerAttached) {
            layerBoundsListenerAttached = true;
            layer.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int left, int top, int right, int bottom,
                        int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    clampControlsToLayerBounds();
                }
            });
        }
        layer.post(new Runnable() {
            @Override public void run() { clampControlsToLayerBounds(); }
        });
    }

    /** Clamps every control view safely inside controlsLayer without corrupting saved coordinates. */
    public void clampControlsToLayerBounds() {
        if (layer == null) return;
        int rw = layer.getWidth();
        int rh = layer.getHeight();
        if (rw <= 0 || rh <= 0) return;
        float den = density();
        for (int i = 0; i < defs.size(); i++) {
            Def d = defs.get(i);
            View v = views.get(d.id);
            if (v == null || v.getWidth() <= 0 || v.getHeight() <= 0) continue;
            float nx = d.tx * den;
            float ny = d.ty * den;
            float minTx = -v.getLeft();
            float maxTx = rw - v.getWidth() - v.getLeft();
            float minTy = -v.getTop();
            float maxTy = rh - v.getHeight() - v.getTop();
            if (maxTx >= minTx) nx = Math.max(minTx, Math.min(nx, maxTx));
            if (maxTy >= minTy) ny = Math.max(minTy, Math.min(ny, maxTy));
            v.setTranslationX(nx);
            v.setTranslationY(ny);
        }
    }

    private FrameLayout.LayoutParams layoutParams(Def d) {
        int w = UiKit.dp(act, d.wDp);
        int h = UiKit.dp(act, d.hDp);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, d.gravity);
        if ((d.gravity & Gravity.START) == Gravity.START) lp.leftMargin = UiKit.dp(act, d.marginHDp);
        if ((d.gravity & Gravity.END) == Gravity.END) lp.rightMargin = UiKit.dp(act, d.marginHDp);
        if ((d.gravity & Gravity.TOP) == Gravity.TOP) lp.topMargin = UiKit.dp(act, d.marginVDp);
        if ((d.gravity & Gravity.BOTTOM) == Gravity.BOTTOM) lp.bottomMargin = UiKit.dp(act, d.marginVDp);
        return lp;
    }

    private View createView(Def d) {
        if (TYPE_JOYSTICK.equals(d.type)) {
            return new DpadView(act, d);
        }
        TextView tv = UiKit.text(act, "", UiKit.TEXT_BODY_SP, UiKit.TEXT, true);
        tv.setGravity(Gravity.CENTER);
        tv.setTag(d.id);
        ControlTouch touch = new ControlTouch(d);
        touches.put(d.id, touch);
        tv.setOnTouchListener(touch);
        return tv;
    }

    /** Called by GameActivity's legacy key views before the editor was introduced. */
    public boolean touch(View v, String id, MotionEvent e) {
        ControlTouch t = touches.get(id);
        if (t == null) {
            Def d = find(id);
            if (d == null) return false;
            t = new ControlTouch(d);
            touches.put(id, t);
        }
        return t.onTouch(v, e);
    }

    private float density() {
        return Math.max(0.5f, act.getResources().getDisplayMetrics().density);
    }

    private float resolvedAlpha(Def d) {
        if (d == null) return 1f;
        float o = Math.max(0f, Math.min(1f, d.opacity));
        if (o <= 0.005f) return editMode ? 0.58f : 0f;
        return o;
    }

    private float pressedAlpha(Def d) {
        if (d == null) return 1f;
        float o = Math.max(0f, Math.min(1f, d.opacity));
        if (o <= 0.005f) return 0f;
        return Math.min(1f, o + 0.2f);
    }

    private void applyDef(Def d, View v) {
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            tv.setText(d.name);
            float sp = Math.max(8f, Math.min(18f, Math.min(d.wDp, d.hDp) * 0.24f));
            tv.setTextSize(sp);
            if (!editMode && d.opacity <= 0.005f) {
                v.setBackground(null);
            } else if (editMode && d.opacity <= 0.005f) {
                int fill = ((d.bgColor >>> 24) < 0x30) ? 0x99161822 : d.bgColor;
                int stroke = ((d.strokeColor >>> 24) < 0x40) ? 0xCC94A3B8 : d.strokeColor;
                float sw = Math.max(1.2f, d.strokeWidthDp);
                v.setBackground(UiKit.roundedStroke(act, fill, stroke, d.cornerRadiusDp, sw));
            } else {
                v.setBackground(UiKit.roundedStroke(act, d.bgColor, d.strokeColor,
                    d.cornerRadiusDp, d.strokeWidthDp));
            }
        }
        float den = density();
        v.setAlpha(resolvedAlpha(d));
        v.setTranslationX(d.tx * den);
        v.setTranslationY(d.ty * den);
        FrameLayout.LayoutParams lp = layoutParams(d);
        v.setLayoutParams(lp);
        boolean isGuiBtn = hasGuiToggleKey(d);
        if (editMode) {
            v.setVisibility(View.VISIBLE);
        } else if (hudHidden && !isGuiBtn) {
            v.setVisibility(View.GONE);
        } else {
            boolean showHere = lastMenuMode ? d.inMenu : d.inGame;
            v.setVisibility(showHere ? View.VISIBLE : View.GONE);
        }
    }

    private void applyAll() {
        for (int i = 0; i < defs.size(); i++) {
            View v = views.get(defs.get(i).id);
            if (v != null) applyDef(defs.get(i), v);
        }
        clampControlsToLayerBounds();
    }

    // ------------------------------- EDIT MODE -------------------------------

    public void setEditMode(boolean on) {
        editMode = on;
        releaseAllHeldKeys();
        closeKeyPicker();
        if (on) {
            if (panel == null) buildPanel();
            panel.animate().cancel();
            panel.setVisibility(View.VISIBLE);
            panel.setAlpha(0f);
            dockPanel(panelOnRight, false);
            panel.animate().alpha(1f).setDuration(180).start();
            if (selectedId == null && !defs.isEmpty()) select(defs.get(0).id);
            refreshProps();
            panel.requestFocus();
        } else {
            hideEditorIme();
            if (panel != null) {
                panel.animate().cancel();
                panel.animate().alpha(0f).setDuration(150).withEndAction(new Runnable() {
                    @Override public void run() {
                        if (!editMode && panel != null) panel.setVisibility(View.GONE);
                    }
                }).start();
            }
            selectedId = null;
            hideEditHandles();
            save();
            if (act != null) act.applyImmersive();
        }
        applyAll();
    }

    private void hideEditorIme() {
        try {
            View focus = act != null ? act.getCurrentFocus() : null;
            android.view.inputmethod.InputMethodManager imm = act != null
                ? (android.view.inputmethod.InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE)
                : null;
            if (imm != null) {
                android.os.IBinder token = focus != null ? focus.getWindowToken()
                    : (root != null ? root.getWindowToken() : null);
                if (token != null) imm.hideSoftInputFromWindow(token, 0);
            }
            if (focus != null) focus.clearFocus();
        } catch (Throwable ignored) {}
    }

    public boolean isJoystickModeEnabled() {
        for (int i = 0; i < defs.size(); i++) {
            if (TYPE_JOYSTICK.equals(defs.get(i).type)) return true;
        }
        return false;
    }

    /** 1-tap Joystick Mode toggle: swaps W/A/S/D keys for a smooth analog thumbstick with auto-sprint (and back). */
    public boolean toggleJoystickMode() {
        releaseAllHeldKeys();
        if (isJoystickModeEnabled()) {
            for (int i = defs.size() - 1; i >= 0; i--) {
                if (TYPE_JOYSTICK.equals(defs.get(i).type)) defs.remove(i);
            }
            if (find("key_w") == null) defs.add(make("key_w", "W", 87, 42, 42, Gravity.START | Gravity.BOTTOM, 58, 102));
            if (find("key_a") == null) defs.add(make("key_a", "A", 65, 42, 42, Gravity.START | Gravity.BOTTOM, 12, 56));
            if (find("key_s") == null) defs.add(make("key_s", "S", 83, 42, 42, Gravity.START | Gravity.BOTTOM, 58, 56));
            if (find("key_d") == null) defs.add(make("key_d", "D", 68, 42, 42, Gravity.START | Gravity.BOTTOM, 104, 56));
            rebuildViews();
            save();
            if (editMode) refreshProps();
            return false;
        } else {
            for (int i = defs.size() - 1; i >= 0; i--) {
                String id = defs.get(i).id;
                if ("key_w".equals(id) || "key_a".equals(id) || "key_s".equals(id) || "key_d".equals(id)) {
                    defs.remove(i);
                }
            }
            Def joy = make("joy_minevex", "JOYSTICK", -1, 134, 134, Gravity.START | Gravity.BOTTOM, 18, 42);
            joy.type = TYPE_JOYSTICK;
            joy.wDp = 134;
            joy.hDp = 134;
            defs.add(joy);
            rebuildViews();
            save();
            if (editMode) { select(joy.id); refreshProps(); }
            return true;
        }
    }

    private void hideEditHandles() {
        if (resizeHandleView != null) {
            try { root.removeView(resizeHandleView); } catch (Throwable ignored) {}
            resizeHandleView = null;
        }
        if (floatingActionBar != null) {
            try { root.removeView(floatingActionBar); } catch (Throwable ignored) {}
            floatingActionBar = null;
        }
    }

    private void updateEditHandles(final Def d, final View target) {
        if (!editMode || d == null || target == null) {
            hideEditHandles();
            return;
        }
        if (resizeHandleView == null) {
            resizeHandleView = new ResizeHandleView(act);
            int sz = UiKit.dp(act, 34);
            root.addView(resizeHandleView, new FrameLayout.LayoutParams(sz, sz, Gravity.TOP | Gravity.START));
        }
        if (floatingActionBar == null) {
            floatingActionBar = new LinearLayout(act);
            floatingActionBar.setOrientation(LinearLayout.HORIZONTAL);
            floatingActionBar.setGravity(Gravity.CENTER_VERTICAL);
            root.addView(floatingActionBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        }
        floatingActionBar.removeAllViews();
        TextView delPill = UiKit.text(act, "Delete", 11f, Color.WHITE, true);
        delPill.setBackground(UiKit.rounded(act, 0xEE2C2F36, 0xFF475569, 8));
        delPill.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 6), UiKit.dp(act, 12), UiKit.dp(act, 6));
        delPill.setOnClickListener(new DeleteClick(d));
        TextView clonePill = UiKit.text(act, "Clone", 11f, Color.WHITE, true);
        clonePill.setBackground(UiKit.rounded(act, 0xEE2C2F36, 0xFF475569, 8));
        clonePill.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 6), UiKit.dp(act, 12), UiKit.dp(act, 6));
        clonePill.setOnClickListener(new CloneClick(d));
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cpLp.leftMargin = UiKit.dp(act, 6);
        floatingActionBar.addView(delPill);
        floatingActionBar.addView(clonePill, cpLp);

        resizeHandleView.setOnTouchListener(new ResizeHandleTouch(d, target));
        positionEditHandles(target);
        target.post(new Runnable() {
            @Override public void run() {
                if (editMode && selectedId != null && selectedId.equals(d.id)) {
                    positionEditHandles(target);
                }
            }
        });
    }

    private void positionEditHandles(View target) {
        if (target == null || root == null) return;
        int[] rLoc = new int[2];
        int[] tLoc = new int[2];
        root.getLocationOnScreen(rLoc);
        target.getLocationOnScreen(tLoc);
        float left = tLoc[0] - rLoc[0];
        float top = tLoc[1] - rLoc[1];
        float w = target.getWidth();
        float h = target.getHeight();
        if (w <= 0 || h <= 0) return;
        int rootW = Math.max(1, root.getWidth());
        int rootH = Math.max(1, root.getHeight());
        if (resizeHandleView != null) {
            int hs = UiKit.dp(act, 34);
            float hx = Math.max(0f, Math.min(rootW - hs, left + w - UiKit.dp(act, 4)));
            float hy = Math.max(0f, Math.min(rootH - hs, top + h - UiKit.dp(act, 4)));
            resizeHandleView.setX(hx);
            resizeHandleView.setY(hy);
            resizeHandleView.bringToFront();
        }
        if (floatingActionBar != null) {
            floatingActionBar.measure(
                View.MeasureSpec.makeMeasureSpec(rootW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(rootH, View.MeasureSpec.AT_MOST)
            );
            int bw = floatingActionBar.getMeasuredWidth();
            int bh = floatingActionBar.getMeasuredHeight();
            float bx = Math.max(UiKit.dp(act, 4), Math.min(rootW - bw - UiKit.dp(act, 4), left + (w - bw) * 0.5f));
            float by = top - bh - UiKit.dp(act, 8);
            if (by < UiKit.dp(act, 4)) by = Math.min(rootH - bh - UiKit.dp(act, 4), top + h + UiKit.dp(act, 10));
            floatingActionBar.setX(bx);
            floatingActionBar.setY(by);
            floatingActionBar.bringToFront();
        }
    }

    /** Mint-green teardrop resize handle drawn at the bottom-right corner of the selected button. */
    private final class ResizeHandleView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path drop = new android.graphics.Path();

        ResizeHandleView(Context ctx) {
            super(ctx);
            fill.setColor(0xFF5EEAD4);
            fill.setStyle(Paint.Style.FILL);
            shadow.setColor(0x66000000);
            shadow.setStyle(Paint.Style.FILL);
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float s = Math.min(getWidth(), getHeight());
            float pad = s * 0.16f;
            float r = (s - pad * 2f) * 0.5f;
            float cx = s * 0.5f;
            float cy = s * 0.5f;
            // Teardrop pointing to top-left (the button's bottom-right corner) for smooth drag resizing.
            drop.reset();
            drop.moveTo(pad, pad);
            drop.lineTo(cx, pad);
            drop.arcTo(new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), -90f, 270f, false);
            drop.close();
            c.save();
            c.translate(0f, UiKit.dp(act, 1));
            c.drawPath(drop, shadow);
            c.restore();
            c.drawPath(drop, fill);
        }
    }

    /** Smooth real-time width & height drag resizer (hold green teardrop handle and drag anywhere). */
    private final class ResizeHandleTouch implements View.OnTouchListener {
        private final Def d;
        private final View target;
        private float startX, startY;
        private int startWDp, startHDp;

        ResizeHandleTouch(Def d, View target) { this.d = d; this.target = target; }

        @Override public boolean onTouch(View v, MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                startX = e.getRawX();
                startY = e.getRawY();
                startWDp = d.wDp;
                startHDp = d.hDp;
                if (panel != null && editMode) panel.setAlpha(0.18f);
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                float den = density();
                int dw = Math.round((e.getRawX() - startX) / den);
                int dh = Math.round((e.getRawY() - startY) / den);
                int newW = Math.max(20, Math.min(220, startWDp + dw));
                int newH = Math.max(20, Math.min(220, startHDp + dh));
                if (TYPE_JOYSTICK.equals(d.type)) {
                    int sq = Math.max(64, Math.min(220, Math.max(newW, newH)));
                    newW = sq;
                    newH = sq;
                }
                if (newW != d.wDp || newH != d.hDp) {
                    d.wDp = newW;
                    d.hDp = newH;
                    applyDef(d, target);
                    target.requestLayout();
                    target.post(new Runnable() {
                        @Override public void run() { positionEditHandles(target); }
                    });
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (panel != null && editMode) panel.setAlpha(1f);
                save();
                refreshProps();
                positionEditHandles(target);
                return true;
            }
            return true;
        }
    }

    private void dockPanel(boolean onRight, boolean animate) {
        if (panel == null) return;
        panelOnRight = onRight;
        int rootW = root.getWidth();
        if (rootW <= 0) rootW = act.getResources().getDisplayMetrics().widthPixels;
        int margin = UiKit.dp(act, 6);
        int pw = panelWidthPx > 0 ? panelWidthPx : Math.min(UiKit.dp(act, 256), Math.round(rootW * 0.38f));
        float targetX = onRight ? Math.max(margin, rootW - pw - margin) : margin;
        if (animate) {
            panel.animate()
                .translationX(targetX)
                .setDuration(240)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
                .start();
        } else {
            panel.animate().cancel();
            panel.setTranslationX(targetX);
        }
    }

    private void select(final String id) {
        selectedId = id;
        applyAll();
        final View v = views.get(id);
        if (v != null) {
            final Def d = find(id);
            v.setBackground(UiKit.roundedStroke(act, d != null ? d.bgColor : 0x8C151C2E,
                UiKit.ACCENT, d != null ? d.cornerRadiusDp : 11f, 2f));
            // Auto-flip Controls panel smoothly to the opposite side so the selected key is never covered.
            int rootW = root.getWidth();
            if (rootW > 0 && v.getWidth() > 0) {
                float centerX = v.getX() + v.getWidth() * 0.5f;
                boolean keyOnRight = centerX > (rootW * 0.5f);
                if (keyOnRight && panelOnRight) {
                    dockPanel(false, true);
                } else if (!keyOnRight && !panelOnRight) {
                    dockPanel(true, true);
                }
                if (editMode) updateEditHandles(d, v);
            } else {
                // Newly added button not laid out yet: wait one layout frame before positioning handles & docking panel.
                v.post(new Runnable() {
                    @Override public void run() {
                        if (!id.equals(selectedId)) return;
                        int rw = root != null ? root.getWidth() : 0;
                        if (rw > 0 && v.getWidth() > 0) {
                            float cx = v.getX() + v.getWidth() * 0.5f;
                            boolean onRight = cx > (rw * 0.5f);
                            if (onRight && panelOnRight) dockPanel(false, true);
                            else if (!onRight && !panelOnRight) dockPanel(true, true);
                        }
                        if (editMode) updateEditHandles(d, v);
                    }
                });
            }
        } else {
            hideEditHandles();
        }
    }

    private void buildPanel() {
        DisplayMetrics dm = act.getResources().getDisplayMetrics();
        int w = Math.min(UiKit.dp(act, 260), Math.round(dm.widthPixels * 0.36f));
        panelWidthPx = w;
        panel = new FrameLayout(act);
        panel.setFocusableInTouchMode(true);
        panel.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        // Translucent frosted glass matching the Minevex PC & Mobile glass docks
        panel.setBackground(UiKit.roundedStroke(act, 0xDC101014, 0x32FFFFFF, 16f, 1f));
        panel.setElevation(UiKit.dp(act, 10));
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 10), UiKit.dp(act, 10), UiKit.dp(act, 8));
        TextView title = UiKit.text(act, "Controls", 13.5f, 0xFFFFFFFF, true);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView flipBtn = pill("Flip", new FlipSideClick());
        hdr.addView(flipBtn);
        col.addView(hdr, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View hdrDiv = new View(act);
        hdrDiv.setBackgroundColor(0x1FFFFFFF);
        col.addView(hdrDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 1)));

        props = new LinearLayout(act);
        props.setOrientation(LinearLayout.VERTICAL);
        props.setPadding(0, UiKit.dp(act, 4), 0, UiKit.dp(act, 8));
        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(props, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View footDiv = new View(act);
        footDiv.setBackgroundColor(0x1FFFFFFF);
        col.addView(footDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 1)));

        LinearLayout actions = new LinearLayout(act);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        actions.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 8), UiKit.dp(act, 10), UiKit.dp(act, 10));
        TextView saveOnlyBtn = UiKit.text(act, "Save", 12.5f, Color.WHITE, true);
        saveOnlyBtn.setGravity(Gravity.CENTER);
        saveOnlyBtn.setBackground(UiKit.roundedStroke(act, 0xFF7C3AED, 0x44FFFFFF, 10f, 1f));
        saveOnlyBtn.setTextColor(0xFFFFFFFF);
        saveOnlyBtn.setPadding(UiKit.dp(act, 20), UiKit.dp(act, 9), UiKit.dp(act, 20), UiKit.dp(act, 9));
        saveOnlyBtn.setOnClickListener(new SaveExitClick());
        UiKit.attachSpringTouch(saveOnlyBtn);
        actions.addView(saveOnlyBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(actions, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        panel.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START | Gravity.FILL_VERTICAL);
        int m = UiKit.dp(act, 8);
        lp.topMargin = m;
        lp.bottomMargin = m;
        root.addView(panel, lp);
        dockPanel(true, false);
        panel.setVisibility(View.GONE);
    }

    private final class FlipSideClick implements View.OnClickListener {
        @Override public void onClick(View v) { dockPanel(!panelOnRight, true); }
    }

    private void refreshProps() {
        if (props == null) return;
        props.removeAllViews();

        // Active Control Layout switcher strip (frosted glass surface)
        LinearLayout layoutStrip = new LinearLayout(act);
        layoutStrip.setOrientation(LinearLayout.HORIZONTAL);
        layoutStrip.setGravity(Gravity.CENTER_VERTICAL);
        layoutStrip.setBackground(UiKit.roundedStroke(act, 0x1EFFFFFF, 0x2EFFFFFF, 10f, 1f));
        layoutStrip.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 6), UiKit.dp(act, 6), UiKit.dp(act, 6));
        TextView layoutLbl = UiKit.text(act, getActiveLayoutName(), 10.5f, 0xFFF3F4F6, true);
        layoutLbl.setSingleLine(true);
        layoutLbl.setEllipsize(android.text.TextUtils.TruncateAt.END);
        layoutStrip.addView(layoutLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        layoutStrip.addView(pill("Switch", new View.OnClickListener() {
            @Override public void onClick(View v) { showLayoutSwitcherDialog(null); }
        }));
        layoutStrip.addView(pill("+ New", new View.OnClickListener() {
            @Override public void onClick(View v) { showCreateLayoutDialog(null); }
        }));
        LinearLayout.LayoutParams lsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lsLp.leftMargin = UiKit.dp(act, 10);
        lsLp.rightMargin = UiKit.dp(act, 10);
        lsLp.topMargin = UiKit.dp(act, 4);
        lsLp.bottomMargin = UiKit.dp(act, 6);
        props.addView(layoutStrip, lsLp);

        LinearLayout addRow = new LinearLayout(act);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams eqLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        eqLp.leftMargin = UiKit.dp(act, 2); eqLp.rightMargin = UiKit.dp(act, 2);
        TextView addKeyBtn = pill("+ Key", new AddButtonClick());
        TextView addDrwBtn = pill("+ Drawer", new AddDrawerClick());
        TextView addStkBtn = pill("+ Stick", new AddJoystickClick());
        addRow.addView(addKeyBtn, eqLp);
        addRow.addView(addDrwBtn, new LinearLayout.LayoutParams(eqLp));
        addRow.addView(addStkBtn, new LinearLayout.LayoutParams(eqLp));
        props.addView(wrap(addRow));

        final Def d = find(selectedId);
        if (d == null) {
            TextView hint = UiKit.text(act,
                "Tap any key on screen to move, remap, resize, or delete it.",
                10.5f, 0xFFA1A1AA, false);
            hint.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 10), UiKit.dp(act, 12), UiKit.dp(act, 8));
            props.addView(hint);
            return;
        }

        section("Selected · " + (d.name != null && d.name.length() > 0 ? d.name : "Key"));

        // Balanced Delete & Clone action bar
        LinearLayout topActions = new LinearLayout(act);
        topActions.setOrientation(LinearLayout.HORIZONTAL);
        TextView delBtn = pill("Delete Key", new DeleteClick(d));
        delBtn.setBackground(UiKit.roundedStroke(act, 0x557F1D1D, 0x88F87171, 9f, 1f));
        delBtn.setTextColor(0xFFFECACA);
        TextView clnBtn = pill("Clone", new CloneClick(d));
        topActions.addView(delBtn, new LinearLayout.LayoutParams(eqLp));
        topActions.addView(clnBtn, new LinearLayout.LayoutParams(eqLp));
        props.addView(wrap(topActions));

        final EditText nameEdit = new EditText(act);
        nameEdit.setText(d.name);
        nameEdit.setTextColor(UiKit.TEXT);
        nameEdit.setHint("Button name");
        nameEdit.setSingleLine(true);
        nameEdit.setBackground(UiKit.inputBg(act));
        nameEdit.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 8), UiKit.dp(act, 10), UiKit.dp(act, 8));
        props.addView(field("Name", nameEdit));
        nameEdit.setOnFocusChangeListener(new NameFocusListener(this, d, nameEdit));

        final EditText wEdit = numberField(d.wDp);
        final EditText hEdit = numberField(d.hDp);

        // Live Button Scale Slider + Quick - / + buttons (instant visual resize in Edit Mode)
        final TextView scaleLabel = UiKit.text(act, "Button Scale · " + d.wDp + " × " + d.hDp + " dp",
            UiKit.TEXT_CAPTION_SP, UiKit.TEXT, true);
        final SeekBar scaleBar = new SeekBar(act);
        scaleBar.setMax(120); // 20dp .. 140dp
        scaleBar.setProgress(Math.max(0, Math.min(120, d.wDp - 20)));
        final float aspectRatio = d.wDp > 0 ? ((float) d.hDp / (float) d.wDp) : 1f;
        scaleBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                int newW = Math.max(20, Math.min(140, 20 + p));
                int newH = Math.max(20, Math.min(140, Math.round(newW * aspectRatio)));
                d.wDp = newW;
                d.hDp = newH;
                scaleLabel.setText("Button Scale · " + d.wDp + " × " + d.hDp + " dp");
                wEdit.setText(Integer.toString(d.wDp));
                hEdit.setText(Integer.toString(d.hDp));
                View btnView = views.get(d.id);
                if (btnView != null) applyDef(d, btnView);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { save(); }
        });
        LinearLayout scaleBox = new LinearLayout(act);
        scaleBox.setOrientation(LinearLayout.VERTICAL);
        scaleBox.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 6), UiKit.dp(act, 12), UiKit.dp(act, 4));
        LinearLayout scaleHeader = new LinearLayout(act);
        scaleHeader.setOrientation(LinearLayout.HORIZONTAL);
        scaleHeader.setGravity(Gravity.CENTER_VERTICAL);
        scaleHeader.addView(scaleLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView minusBtn = pill("−", new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.wDp = Math.max(20, d.wDp - 4);
                d.hDp = Math.max(20, Math.round(d.wDp * aspectRatio));
                scaleBar.setProgress(Math.max(0, Math.min(120, d.wDp - 20)));
                scaleLabel.setText("Button Scale · " + d.wDp + " × " + d.hDp + " dp");
                wEdit.setText(Integer.toString(d.wDp));
                hEdit.setText(Integer.toString(d.hDp));
                View btnView = views.get(d.id);
                if (btnView != null) applyDef(d, btnView);
                save();
            }
        });
        TextView plusBtn = pill("+", new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.wDp = Math.min(140, d.wDp + 4);
                d.hDp = Math.min(140, Math.round(d.wDp * aspectRatio));
                scaleBar.setProgress(Math.max(0, Math.min(120, d.wDp - 20)));
                scaleLabel.setText("Button Scale · " + d.wDp + " × " + d.hDp + " dp");
                wEdit.setText(Integer.toString(d.wDp));
                hEdit.setText(Integer.toString(d.hDp));
                View btnView = views.get(d.id);
                if (btnView != null) applyDef(d, btnView);
                save();
            }
        });
        scaleHeader.addView(minusBtn);
        scaleHeader.addView(plusBtn);
        scaleBox.addView(scaleHeader, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scaleBox.addView(scaleBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        props.addView(scaleBox);

        LinearLayout sizeRow = new LinearLayout(act);
        sizeRow.setOrientation(LinearLayout.HORIZONTAL);
        sizeRow.addView(field("Width (dp)", wEdit), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sizeRow.addView(field("Height (dp)", hEdit), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        props.addView(wrap(sizeRow));
        View.OnClickListener sizeApply = new SizeApplyListener(this, d, wEdit, hEdit);
        wEdit.setOnFocusChangeListener(new FocusApply(sizeApply));
        hEdit.setOnFocusChangeListener(new FocusApply(sizeApply));

        LinearLayout mapRow1 = new LinearLayout(act);
        mapRow1.setOrientation(LinearLayout.HORIZONTAL);
        TextView map1 = pill(keyName(d.key1) + "  ▾", new MapClick(d, 1));
        TextView map2 = pill(keyName(d.key2) + "  ▾", new MapClick(d, 2));
        mapRow1.addView(field("Keybind 1", map1), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mapRow1.addView(field("Keybind 2", map2), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        props.addView(wrap(mapRow1));

        LinearLayout mapRow2 = new LinearLayout(act);
        mapRow2.setOrientation(LinearLayout.HORIZONTAL);
        TextView map3 = pill(keyName(d.key3) + "  ▾", new MapClick(d, 3));
        TextView map4 = pill(keyName(d.key4) + "  ▾", new MapClick(d, 4));
        mapRow2.addView(field("Keybind 3", map3), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mapRow2.addView(field("Keybind 4", map4), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        props.addView(wrap(mapRow2));

        LinearLayout flags = new LinearLayout(act);
        flags.setOrientation(LinearLayout.VERTICAL);
        flags.addView(check("Toggleable", d.toggleable, new CheckClick(d, "toggleable")));
        flags.addView(check("Mouse Passthrough", d.passthrough, new CheckClick(d, "passthrough")));
        flags.addView(check("Swipeable", d.swipeable, new CheckClick(d, "swipeable")));
        props.addView(wrap(flags));

        LinearLayout colors = new LinearLayout(act);
        colors.setOrientation(LinearLayout.HORIZONTAL);
        TextView bgBtn = pill("BG Color", new ColorClick(d, "bg"));
        bgBtn.setBackground(UiKit.roundedStroke(act, d.bgColor, UiKit.ACCENT, 8, 1.5f));
        TextView stBtn = pill("Stroke Color", new ColorClick(d, "stroke"));
        stBtn.setBackground(UiKit.roundedStroke(act, 0xFF151C2E, d.strokeColor, 8, 2f));
        colors.addView(bgBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        colors.addView(stBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        props.addView(wrap(colors));

        props.addView(slider("Stroke Width", (int) (d.strokeWidthDp * 10), 120, new Slide(d, "strokeWidthDp")));
        props.addView(slider("Corner Radius", (int) d.cornerRadiusDp, 40, new Slide(d, "cornerRadiusDp")));
        props.addView(slider("Button Opacity", (int) (d.opacity * 100), 100, new Slide(d, "opacity")));

        LinearLayout vis = new LinearLayout(act);
        vis.setOrientation(LinearLayout.VERTICAL);
        vis.addView(check("In-Game", d.inGame, new CheckClick(d, "inGame")));
        vis.addView(check("In-Menu", d.inMenu, new CheckClick(d, "inMenu")));
        props.addView(field("Visibility", vis));

        section("Control Layout");
        LinearLayout scaleAllRow = new LinearLayout(act);
        scaleAllRow.setOrientation(LinearLayout.HORIZONTAL);
        scaleAllRow.addView(pill("All Keys −10%", new View.OnClickListener() {
            @Override public void onClick(View v) {
                for (int i = 0; i < defs.size(); i++) {
                    Def item = defs.get(i);
                    item.wDp = Math.max(20, Math.round(item.wDp * 0.9f));
                    item.hDp = Math.max(20, Math.round(item.hDp * 0.9f));
                }
                applyAll(); save(); refreshProps();
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        scaleAllRow.addView(pill("All Keys +10%", new View.OnClickListener() {
            @Override public void onClick(View v) {
                for (int i = 0; i < defs.size(); i++) {
                    Def item = defs.get(i);
                    item.wDp = Math.min(140, Math.round(item.wDp * 1.1f));
                    item.hDp = Math.min(140, Math.round(item.hDp * 1.1f));
                }
                applyAll(); save(); refreshProps();
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        props.addView(wrap(scaleAllRow));
        props.addView(check("Button Snapping", snapping, new ToggleSnappingListener(this)));
        props.addView(slider("Snapping Distance", (int) snapDp, 24, new SnapDistanceListener(this)));

        LinearLayout editActions = new LinearLayout(act);
        editActions.setOrientation(LinearLayout.HORIZONTAL);
        editActions.addView(pill("Delete", new DeleteClick(d)));
        editActions.addView(pill("Clone", new CloneClick(d)));
        props.addView(wrap(editActions));
    }

    private void section(String text) {
        TextView t = UiKit.text(act, text, UiKit.TEXT_BODY_SP, UiKit.ACCENT, true);
        t.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 14), UiKit.dp(act, 12), UiKit.dp(act, 6));
        props.addView(t);
    }

    private LinearLayout field(String label, View v) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 4), UiKit.dp(act, 12), UiKit.dp(act, 6));
        box.addView(UiKit.text(act, label, UiKit.TEXT_CAPTION_SP, UiKit.MUTED, false));
        box.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private LinearLayout wrap(View v) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 3), UiKit.dp(act, 12), UiKit.dp(act, 3));
        box.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return box;
    }

    private EditText numberField(int value) {
        EditText e = new EditText(act);
        e.setText(Integer.toString(value));
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setTextColor(UiKit.TEXT);
        e.setBackground(UiKit.inputBg(act));
        e.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 8), UiKit.dp(act, 10), UiKit.dp(act, 8));
        return e;
    }

    /** Boolean settings now use the PC pill toggle instead of a checkbox glyph. */
    private LinearLayout check(String label, boolean on, View.OnClickListener l) {
        return UiKit.toggleLine(act, label, on, l);
    }

    private LinearLayout slider(String label, int progress, int max, SeekBar.OnSeekBarChangeListener l) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 6), UiKit.dp(act, 12), UiKit.dp(act, 4));
        box.addView(UiKit.text(act, label, UiKit.TEXT_CAPTION_SP, UiKit.MUTED, false));
        SeekBar sb = new SeekBar(act);
        sb.setMax(max);
        sb.setProgress(progress);
        sb.setOnSeekBarChangeListener(l);
        box.addView(sb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private TextView pill(String text, View.OnClickListener l) {
        TextView t = UiKit.text(act, text, 10.5f, 0xFFF4F4F5, true);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setBackground(UiKit.roundedStroke(act, 0x24FFFFFF, 0x2EFFFFFF, 9f, 1f));
        t.setPadding(UiKit.dp(act, 9), UiKit.dp(act, 7), UiKit.dp(act, 9), UiKit.dp(act, 7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = UiKit.dp(act, 3); lp.rightMargin = UiKit.dp(act, 3);
        t.setLayoutParams(lp);
        t.setOnClickListener(l);
        UiKit.attachSpringTouch(t);
        return t;
    }

    private static int clampInt(String raw, int min, int max) {
        try {
            int v = Integer.parseInt(raw.trim());
            return Math.max(min, Math.min(max, v));
        } catch (Exception e) { return min; }
    }

    private String keyName(int code) {
        if (code < 0) return "Unspecified";
        for (int i = 0; i < KEY_CODES.length; i++) if (KEY_CODES[i] == code) return KEY_NAMES[i];
        return "Key " + code;
    }

    // ------------------------------- UNLIMITED MULTI-TOUCH & DRAG -------------------------------

    public boolean isKeyPickerOpen() {
        return keyPickerOverlay != null && keyPickerOverlay.getVisibility() == View.VISIBLE;
    }

    public boolean isPointInDrawer(float rawX, float rawY) {
        for (View box : drawerPanels.values()) {
            if (box == null || box.getVisibility() != View.VISIBLE) continue;
            box.getLocationOnScreen(tmpLoc);
            if (rawX >= tmpLoc[0] && rawX <= tmpLoc[0] + box.getWidth()
                    && rawY >= tmpLoc[1] && rawY <= tmpLoc[1] + box.getHeight()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMenuUtilityKey(int code) {
        if (code == SPECIAL_KEY_KEYBOARD || code == SPECIAL_KEY_TOGGLE_GUI) return true;
        if (code == 0 || code == 1) return true; // L Mouse (PRI) & R Mouse (SEC)
        if (code == LwjglGlfwKeycode.GLFW_KEY_T
                || code == 47 // Slash (/)
                || code == LwjglGlfwKeycode.GLFW_KEY_ESCAPE
                || code == LwjglGlfwKeycode.GLFW_KEY_ENTER
                || code == 335 // Numpad Enter
                || code == LwjglGlfwKeycode.GLFW_KEY_TAB
                || code == LwjglGlfwKeycode.GLFW_KEY_BACKSPACE
                || code == LwjglGlfwKeycode.GLFW_KEY_E
                || code == LwjglGlfwKeycode.GLFW_KEY_Q
                || code == LwjglGlfwKeycode.GLFW_KEY_LEFT_SHIFT
                || code == LwjglGlfwKeycode.GLFW_KEY_RIGHT_SHIFT) {
            return true;
        }
        if (code >= 262 && code <= 265) return true; // Arrow keys
        if (code >= 290 && code <= 301) return true; // F1-F12
        return false;
    }

    private static boolean shouldShowInMenuByDefault(Def d) {
        if (d == null) return false;
        if (TYPE_JOYSTICK.equals(d.type)) return false;
        if (isDefaultGameplayOnlyId(d.id)) return false;
        if (isMenuUtilityKey(d.key1) || isMenuUtilityKey(d.key2)
                || isMenuUtilityKey(d.key3) || isMenuUtilityKey(d.key4)) {
            return true;
        }
        String nm = d.name != null ? d.name.trim().toUpperCase(Locale.ROOT) : "";
        return "ESC".equals(nm) || "CHAT".equals(nm) || "PRI".equals(nm) || "SEC".equals(nm)
                || "INV".equals(nm) || "Q".equals(nm) || "SNK".equals(nm) || "SNEAK".equals(nm)
                || "TAB".equals(nm) || "GUI".equals(nm) || "KBD".equals(nm) || "KEYBOARD".equals(nm)
                || nm.contains("SHIFT") || nm.equals("F3") || nm.equals("F5") || nm.equals("F1");
    }

    /**
     * Repairs custom/imported control profiles where buttons were saved with inMenu=false (leaving only
     * the auto-added GUI button visible outside of grabbed gameplay) or both inGame & inMenu disabled.
     */
    private boolean repairControlVisibilityForProfile() {
        boolean changed = false;
        boolean forceMenuUtilityRepair = prefs != null && !prefs.getBoolean("mvx_menu_keys_repair_v107", false);
        int nonGuiInMenuCount = 0;
        for (int i = 0; i < defs.size(); i++) {
            Def d = defs.get(i);
            if (!d.inGame && !d.inMenu) {
                d.inGame = true;
                changed = true;
            }
            if (!hasGuiToggleKey(d) && d.inMenu) {
                nonGuiInMenuCount++;
            }
        }
        // Auto-enable In-Menu on menu/utility keys (ESC, Chat, Right Shift, PRI, SEC, INV, Q, SNK,
        // Keyboard, etc.) if no non-GUI button is visible in menus OR on the one-time v107 profile repair.
        if ((nonGuiInMenuCount == 0 || forceMenuUtilityRepair) && defs.size() > 1) {
            for (int i = 0; i < defs.size(); i++) {
                Def d = defs.get(i);
                if (!hasGuiToggleKey(d) && !d.inMenu && shouldShowInMenuByDefault(d)) {
                    d.inMenu = true;
                    changed = true;
                }
            }
            if (forceMenuUtilityRepair) {
                prefs.edit().putBoolean("mvx_menu_keys_repair_v107", true).commit();
            }
        }
        return changed;
    }

    private static boolean isDefaultGameplayOnlyId(String id) {
        if (id == null) return false;
        // Keep PRI (L-Click), SEC (R-Click / Split), and SNK (Shift-Click) usable in Inventory/Menus.
        return "key_w".equals(id) || "key_a".equals(id) || "key_s".equals(id) || "key_d".equals(id)
                || "key_sprint".equals(id) || "key_jump".equals(id);
    }

    /** Returns true if this control should remain visible & clickable while Chat / Inventory / Menus are open. */
    public boolean isControlActiveInMenu(Def d) {
        return d != null && d.inMenu;
    }

    /** Updates visibility for menu/inventory/GUI vs in-game and HUD-hidden state (strictly respects In-Menu & In-Game toggles). */
    public void updateMenuControlVisuals(boolean menuMode) {
        this.lastMenuMode = menuMode;
        if (editMode) return;
        for (int i = 0; i < defs.size(); i++) {
            Def d = defs.get(i);
            View v = views.get(d.id);
            if (v == null) continue;
            boolean isGuiBtn = hasGuiToggleKey(d);
            if (isGuiBtn && v instanceof TextView) {
                TextView tv = (TextView) v;
                if (hudHidden) {
                    tv.setText("SHOW");
                    tv.setBackground(UiKit.roundedStroke(act, UiKit.ACCENT, 0xFFC4B5FD,
                        d.cornerRadiusDp, Math.max(1.5f, d.strokeWidthDp)));
                } else {
                    tv.setText(d.name);
                    tv.setBackground(UiKit.roundedStroke(act, d.bgColor, d.strokeColor,
                        d.cornerRadiusDp, d.strokeWidthDp));
                }
            }
            if (hudHidden && !isGuiBtn) {
                v.setVisibility(View.GONE);
                continue;
            }
            boolean vis = menuMode ? d.inMenu : d.inGame;
            v.setVisibility(vis ? View.VISIBLE : View.GONE);
            if (v instanceof TextView && !isGuiBtn) {
                if (d.opacity <= 0.005f) v.setBackground(null);
                else v.setBackground(UiKit.roundedStroke(act, d.bgColor, d.strokeColor, d.cornerRadiusDp, d.strokeWidthDp));
            }
            v.setAlpha(resolvedAlpha(d));
        }
    }

    /** Hit-tests all visible controls using exact rendered screen bounds, strictly respecting In-Game vs In-Menu visibility. */
    public Def findControlAtScreen(float rawX, float rawY) {
        if (editMode || layer.getVisibility() != View.VISIBLE) return null;
        boolean grabbing = CallbackBridge.isGrabbing();
        for (int i = defs.size() - 1; i >= 0; i--) {
            Def d = defs.get(i);
            boolean isGuiBtn = hasGuiToggleKey(d);
            if (hudHidden && !isGuiBtn) continue;
            if (grabbing) {
                if (!d.inGame) continue;
            } else {
                if (!d.inMenu) continue;
            }
            View v = views.get(d.id);
            if (v == null || v.getVisibility() != View.VISIBLE || v.getWidth() <= 0 || v.getHeight() <= 0) continue;
            v.getLocationOnScreen(tmpLoc);
            if (rawX >= tmpLoc[0] && rawX <= tmpLoc[0] + v.getWidth()
                    && rawY >= tmpLoc[1] && rawY <= tmpLoc[1] + v.getHeight()) {
                return d;
            }
        }
        return null;
    }

    /** Registers a finger down on a control button/D-pad with zero latency and unlimited simultaneous fingers. */
    public void pointerDownOnControl(int pointerId, Def d, float rawX, float rawY) {
        if (d == null) return;
        View v = views.get(d.id);
        if (v instanceof DpadView) {
            DpadView dp = (DpadView) v;
            activeDpadPointers.put(pointerId, dp);
            dp.updateFromScreen(rawX, rawY);
            return;
        }
        if (d.swipeable && !TYPE_JOYSTICK.equals(d.type) && !TYPE_DRAWER.equals(d.type)) {
            swipeActivePointers.put(pointerId, true);
        }
        if (d.toggleable) {
            // Duplicate-DOWN guard: the same finger must never flip a toggle twice.
            if (lastSwipeToggleDef.get(pointerId) == d) return;
            lastSwipeToggleDef.put(pointerId, d);
            boolean cur = Boolean.TRUE.equals(toggleState.get(d.id));
            boolean next = !cur;
            toggleState.put(d.id, next);
            send(d, next);
            if (v != null) {
                v.setBackground(UiKit.roundedStroke(act, next ? UiKit.ACCENT : d.bgColor,
                    d.strokeColor, d.cornerRadiusDp, d.strokeWidthDp));
            }
            if (TYPE_DRAWER.equals(d.type) && v != null) {
                if (next) showDrawer(v, d); else hideDrawer(d);
            }
            return;
        }
        activePointerDefs.put(pointerId, d);
        Integer prev = heldRefCounts.get(d.id);
        int nextCount = (prev == null ? 0 : prev.intValue()) + 1;
        heldRefCounts.put(d.id, nextCount);
        if (nextCount == 1) {
            send(d, true);
            if (v != null) v.setAlpha(pressedAlpha(d));
        }
    }

    private void releaseControlForPointer(int pointerId, Def d) {
        Integer prev = heldRefCounts.get(d.id);
        int nextCount = (prev == null ? 0 : prev.intValue()) - 1;
        if (nextCount <= 0) {
            heldRefCounts.remove(d.id);
            send(d, false);
            View v = views.get(d.id);
            if (v != null) v.setAlpha(resolvedAlpha(d));
        } else {
            heldRefCounts.put(d.id, nextCount);
        }
    }

    private boolean isDefHeldByAnyPointer(Def d) {
        for (int i = 0; i < activePointerDefs.size(); i++) {
            if (activePointerDefs.valueAt(i) == d) return true;
        }
        return false;
    }

    private void pressControlForPointer(int pointerId, Def d) {
        activePointerDefs.put(pointerId, d);
        Integer prev = heldRefCounts.get(d.id);
        int nextCount = (prev == null ? 0 : prev.intValue()) + 1;
        heldRefCounts.put(d.id, nextCount);
        if (nextCount == 1) {
            send(d, true);
            View v = views.get(d.id);
            if (v != null) v.setAlpha(pressedAlpha(d));
        }
    }

    public void pointerMoveOnControl(int pointerId, float rawX, float rawY) {
        DpadView dp = activeDpadPointers.get(pointerId);
        if (dp != null) {
            dp.updateFromScreen(rawX, rawY);
            return;
        }
        Def current = activePointerDefs.get(pointerId);
        Def target = findControlAtScreen(rawX, rawY);
        boolean validTarget = (target != null && target.swipeable
                && !TYPE_JOYSTICK.equals(target.type) && !TYPE_DRAWER.equals(target.type));

        if (!swipeActivePointers.get(pointerId, false)) {
            // Finger started on a non-swipeable button (e.g. Crystal PvP slot 3 with isSwipeable=false):
            // if the finger slides directly onto a DIFFERENT swipeable button (e.g. slot 4 crystal),
            // seamlessly release the previous button and engage swipe mode onto the target with zero delay.
            if (validTarget && target != current) {
                swipeActivePointers.put(pointerId, true);
            } else {
                return;
            }
        }

        if (!validTarget) {
            // Finger slid into the gap between buttons (or off a swipeable button):
            // release the previous key so nothing sticks, while KEEPING swipeActivePointers active
            // so sliding onto the next swipeable button immediately triggers it (Minevex/Minevex behavior).
            if (current != null) {
                activePointerDefs.remove(pointerId);
                releaseControlForPointer(pointerId, current);
            }
            lastSwipeToggleDef.remove(pointerId);
            return;
        }

        if (target.toggleable) {
            if (current != null) {
                activePointerDefs.remove(pointerId);
                releaseControlForPointer(pointerId, current);
            }
            if (lastSwipeToggleDef.get(pointerId) != target) {
                lastSwipeToggleDef.put(pointerId, target);
                boolean cur = Boolean.TRUE.equals(toggleState.get(target.id));
                boolean next = !cur;
                toggleState.put(target.id, next);
                send(target, next);
                View tv = views.get(target.id);
                if (tv != null) {
                    tv.setBackground(UiKit.roundedStroke(act, next ? UiKit.ACCENT : target.bgColor,
                        target.strokeColor, target.cornerRadiusDp, target.strokeWidthDp));
                }
            }
            return;
        }

        lastSwipeToggleDef.remove(pointerId);
        if (target == current) return;
        if (current != null) {
            activePointerDefs.remove(pointerId);
            releaseControlForPointer(pointerId, current);
            LauncherLog.append(act, "SIGNAL", "swipe " + current.id + " -> " + target.id);
        }
        pressControlForPointer(pointerId, target);
    }

    public void pointerUpOnControl(int pointerId) {
        swipeActivePointers.delete(pointerId);
        lastSwipeToggleDef.remove(pointerId);
        DpadView dp = activeDpadPointers.get(pointerId);
        if (dp != null) {
            activeDpadPointers.remove(pointerId);
            boolean stillHeld = false;
            for (int i = 0; i < activeDpadPointers.size(); i++) {
                if (activeDpadPointers.valueAt(i) == dp) { stillHeld = true; break; }
            }
            if (!stillHeld) dp.releaseAll();
            return;
        }
        Def d = activePointerDefs.get(pointerId);
        if (d == null) return;
        activePointerDefs.remove(pointerId);
        Integer prev = heldRefCounts.get(d.id);
        int nextCount = (prev == null ? 0 : prev.intValue()) - 1;
        if (nextCount <= 0) {
            heldRefCounts.remove(d.id);
            send(d, false);
            View v = views.get(d.id);
            if (v != null) v.setAlpha(resolvedAlpha(d));
        } else {
            heldRefCounts.put(d.id, nextCount);
        }
    }

    /** Failsafe: forces every non-toggled held button & D-pad to release so a key can never stay stuck running. */
    public void releaseAllHeldKeys() {
        // A sequential macro whose finger already lifted (release deferred)
        // must finish: cancelling its token here killed mid-sequence steps on
        // every quick tap, forcing players to long-press anchor/macro buttons
        // for the full sequence to land. The macro releases its own held
        // codes when the last step fires (see fireMacroStep).
        if (macroSeqActive && macroReleaseDeferred) return;
        macroSeqToken++;
        macroSeqActive = false;
        macroReleaseDeferred = false;
        macroOwnerId = null;
        macroHeldCodes = new int[0];
        swipeActivePointers.clear();
        lastSwipeToggleDef.clear();
        for (int i = 0; i < activeDpadPointers.size(); i++) {
            DpadView dp = activeDpadPointers.valueAt(i);
            if (dp != null) dp.releaseAll();
        }
        activeDpadPointers.clear();
        activePointerDefs.clear();
        if (!heldRefCounts.isEmpty()) {
            List<String> keys = new ArrayList<String>(heldRefCounts.keySet());
            heldRefCounts.clear();
            for (int i = 0; i < keys.size(); i++) {
                Def d = find(keys.get(i));
                if (d != null) {
                    send(d, false);
                    View v = views.get(d.id);
                    if (v != null) v.setAlpha(resolvedAlpha(d));
                }
            }
        }
        for (int i = 0; i < keyHoldCounts.size(); i++) {
            int code = keyHoldCounts.keyAt(i);
            if (keyHoldCounts.valueAt(i) > 0) sendCode(code, false);
        }
        keyHoldCounts.clear();
    }

    private final class ControlTouch implements View.OnTouchListener {
        private final Def def;
        ControlTouch(Def def) { this.def = def; }

        @Override public boolean onTouch(View v, MotionEvent e) {
            if (editMode) return dragTouch(v, def, e);
            if (!def.inGame) return true;
            // Fallback multi-pointer handling if a touch reaches the view directly.
            int action = e.getActionMasked();
            int idx = e.getActionIndex();
            int pid = e.getPointerId(idx);
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                pointerDownOnControl(pid, def, e.getRawX(), e.getRawY());
            } else if (action == MotionEvent.ACTION_MOVE) {
                pointerMoveOnControl(pid, e.getRawX(), e.getRawY());
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                pointerUpOnControl(pid);
            } else if (action == MotionEvent.ACTION_CANCEL) {
                releaseAllHeldKeys();
            }
            return true;
        }
    }

    private boolean dragTouch(View v, Def d, MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            select(d.id);
            startRawX = e.getRawX(); startRawY = e.getRawY();
            startTx = v.getTranslationX(); startTy = v.getTranslationY();
            refreshProps();
        } else if (action == MotionEvent.ACTION_MOVE) {
            float nx = startTx + (e.getRawX() - startRawX);
            float ny = startTy + (e.getRawY() - startRawY);
            if (snapping) {
                float step = snapDp * density();
                if (step >= 1f) {
                    nx = Math.round(nx / step) * step;
                    ny = Math.round(ny / step) * step;
                }
            }
            // Clamp cleanly to exact 0px screen edges so every button can be placed flush on any edge
            // without ever snapping back or getting lost offscreen.
            int rw = layer.getWidth();
            int rh = layer.getHeight();
            if (rw > 0 && v.getWidth() > 0) {
                float minTx = -v.getLeft();
                float maxTx = rw - v.getWidth() - v.getLeft();
                if (nx < minTx) nx = minTx;
                if (nx > maxTx) nx = maxTx;
            }
            if (rh > 0 && v.getHeight() > 0) {
                float minTy = -v.getTop();
                float maxTy = rh - v.getHeight() - v.getTop();
                if (ny < minTy) ny = minTy;
                if (ny > maxTy) ny = maxTy;
            }
            v.setTranslationX(nx); v.setTranslationY(ny);
            positionEditHandles(v);
            if (panel != null && panel.getVisibility() == View.VISIBLE && panel.getAlpha() > 0.3f) {
                panel.setAlpha(0.18f);
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            float den = density();
            d.tx = v.getTranslationX() / den;
            d.ty = v.getTranslationY() / den;
            if (panel != null && editMode) panel.setAlpha(1f);
            positionEditHandles(v);
            save();
        }
        return true;
    }

    private void hideDrawer(Def d) {
        View panel = drawerPanels.remove(d.id);
        if (panel != null) layer.removeView(panel);
    }

    private void showDrawer(View anchor, Def d) {
        hideDrawer(d);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setBackground(UiKit.rounded(act, UiKit.BG_CARD, UiKit.ACCENT, UiKit.RADIUS_PANEL_DP));
        int[] codes = { LwjglGlfwKeycode.GLFW_KEY_F3, LwjglGlfwKeycode.GLFW_KEY_F5,
                LwjglGlfwKeycode.GLFW_KEY_TAB, LwjglGlfwKeycode.GLFW_KEY_E };
        String[] names = { "F3", "F5", "TAB", "E" };
        for (int i = 0; i < codes.length; i++) {
            TextView t = UiKit.text(act, names[i], UiKit.TEXT_CAPTION_SP, UiKit.TEXT, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 10), UiKit.dp(act, 10), UiKit.dp(act, 10));
            t.setOnTouchListener(new DrawerKeyTouch(codes[i]));
            box.addView(t);
        }
        int aw = anchor.getWidth() > 0 ? anchor.getWidth() : UiKit.dp(act, d.wDp);
        int x = anchor.getLeft() + (int) anchor.getTranslationX();
        int y = anchor.getTop() + (int) anchor.getTranslationY() - UiKit.dp(act, 52);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Math.max(0, x - UiKit.dp(act, 60));
        lp.topMargin = Math.max(0, y);
        layer.addView(box, lp);
        drawerPanels.put(d.id, box);
    }

    private static final class DrawerKeyTouch implements View.OnTouchListener {
        private final int code;
        DrawerKeyTouch(int code) { this.code = code; }
        @Override public boolean onTouch(View v, MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                CallbackBridge.sendUiKeyPress(code, true);
                CallbackBridge.sendUiKeyPress(code, false);
            }
            return true;
        }
    }

    private static void sendCode(int code, boolean down) {
        if (code < 0 || code == SPECIAL_KEY_KEYBOARD || code == SPECIAL_KEY_TOGGLE_GUI) return;
        // A touch control button is an explicit UI action. It must keep working when
        // raw screen gestures are disabled.
        if (code <= 4) CallbackBridge.sendUiMouseButton(code, down);
        else CallbackBridge.sendUiKeyPress(code, down);
    }

    private void send(Def d, boolean down) {
        int[] raw = { d.key1, d.key2, d.key3, d.key4 };
        boolean hasKeyboard = false;
        boolean hasGuiToggle = false;
        boolean hasOtherKey = false;
        int[] unique = new int[4];
        int uniqueCount = 0;
        for (int i = 0; i < 4; i++) {
            int c = raw[i];
            if (c == SPECIAL_KEY_KEYBOARD) { hasKeyboard = true; continue; }
            if (c == SPECIAL_KEY_TOGGLE_GUI) { hasGuiToggle = true; continue; }
            if (c < 0) continue;
            hasOtherKey = true;
            boolean dup = false;
            for (int j = 0; j < uniqueCount; j++) {
                if (unique[j] == c) { dup = true; break; }
            }
            if (!dup) unique[uniqueCount++] = c;
        }

        if (down) {
            boolean hasMouseKey = false;
            boolean hasSlotKey = false;
            for (int i = 0; i < uniqueCount; i++) {
                if (unique[i] <= 4) hasMouseKey = true;
                else if (unique[i] >= 49 && unique[i] <= 57) hasSlotKey = true; // GLFW_KEY_1..9
            }
            if (hasMouseKey && hasSlotKey) {
                // Attribute-swap / sequential macro: fire in assigned key1..key4 order, but
                // spaced MACRO_STEP_MS apart. Firing the whole batch in one instant never worked:
                // Minecraft consumes attack clicks and hotbar-slot clicks in fixed separate loops
                // per tick, so a same-tick [slot -> attack -> slot -> attack] batch collapses into
                // attacks with one item and no swap. Spacing puts each step in its own tick/poll so
                // the slot is actually selected before its attack lands. A quick tap still runs the
                // full sequence: the release is deferred until the last step fires (see below).
                startSequentialMacro(d, raw);
            } else {
            // Keyboard keys FIRST (e.g. hotbar slot 3/4/6), then mouse clicks (LMB/RMB),
            // so Minecraft always switches to the target slot BEFORE firing the click.
            for (int i = 0; i < uniqueCount; i++) {
                int c = unique[i];
                if (c <= 4) continue;
                int prev = keyHoldCounts.get(c, 0);
                keyHoldCounts.put(c, prev + 1);
                sendCode(c, true);
            }
            for (int i = 0; i < uniqueCount; i++) {
                int c = unique[i];
                if (c > 4) continue;
                int prev = keyHoldCounts.get(c, 0);
                // If another overlapping button already holds this mouse button (e.g. Crystal PvP 3->4),
                // emit UP->DOWN immediately so Minecraft resets its 4-tick rightClickDelay to 0!
                if (prev > 0) sendCode(c, false);
                keyHoldCounts.put(c, prev + 1);
                sendCode(c, true);
            }
            }
        } else {
            // Macro still running: finish the sequence first, UP keys when the last step lands.
            if (macroSeqActive && macroOwnerId != null && macroOwnerId.equals(d.id)) {
                macroReleaseDeferred = true;
            } else {
                // Release mouse clicks FIRST, then keyboard keys, only sending UP when no other button holds the key.
                for (int i = 0; i < uniqueCount; i++) {
                    int c = unique[i];
                    if (c <= 4) releaseHeldCode(c);
                }
                for (int i = 0; i < uniqueCount; i++) {
                    int c = unique[i];
                    if (c > 4) releaseHeldCode(c);
                }
            }
        }
        if (hasGuiToggle && down && act != null) {
            act.toggleHideHud();
        }
        if (hasKeyboard && down && act != null) {
            // If combined with Chat (T) or another key on the same button, wait 75ms so Minecraft opens Chat first, then pop up the phone keyboard!
            // If bound alone, toggle the phone keyboard immediately.
            act.openSoftKeyboardFromKeybind(!hasOtherKey, hasOtherKey ? 75L : 0L);
        }
    }

    /** Decrement one hold count; send key UP only when the last holder releases. */
    private void releaseHeldCode(int c) {
        int next = Math.max(0, keyHoldCounts.get(c, 0) - 1);
        if (next == 0) {
            keyHoldCounts.delete(c);
            sendCode(c, false);
        } else {
            keyHoldCounts.put(c, next);
        }
    }

    private void fireMacroStep(int c, boolean countHold, boolean isLast) {
        LauncherLog.append(act, "MODSYNC", "macro step owner=" + macroOwnerId + " code=" + c + " last=" + isLast);
        if (c <= 4) {
            int prev = keyHoldCounts.get(c, 0);
            if (prev > 0) sendCode(c, false); // reset click / re-press between switches
            if (countHold) keyHoldCounts.put(c, prev + 1);
            sendCode(c, true);
            // LEFT steps pulse (up after 55ms): a held LMB is a *charge* attack
            // in modern Minecraft (e.g. a spear jab with Lunge only triggers on
            // a tap, not while held). RIGHT/MIDDLE steps instead HOLD the button
            // down: vanilla use is poll-based per tick
            // (keyUse.isDown() && rightClickDelay == 0), so a held right-click
            // throws the pearl on the next poll and the follow-up wind charge
            // lands as soon as the 4-tick rightClickDelay expires while still
            // held - exactly like holding RMB on PC. A 55ms pulse can fall
            // entirely inside that delay window and be swallowed. The only
            // RIGHT pulse case is when the finger already left (deferred /
            // swipe-flushed step): then UP is scheduled 55ms after DOWN so the
            // click still spans a game poll instead of collapsing into the
            // same millisecond (the pearl-catch swipe bug).
            if (c == 0 || macroReleaseDeferred) {
                final int pulseCode = c;
                macroHandler.postDelayed(new Runnable() {
                    @Override public void run() {
                        // Hold-count guarded so a stale pulse can never release
                        // a newer press of the same button.
                        int cur = keyHoldCounts.get(pulseCode, 0);
                        if (cur <= 1) {
                            keyHoldCounts.delete(pulseCode);
                            sendCode(pulseCode, false);
                        } else {
                            keyHoldCounts.put(pulseCode, cur - 1);
                        }
                    }
                }, 55L);
            }
        } else {
            int prev = keyHoldCounts.get(c, 0);
            keyHoldCounts.put(c, prev + 1);
            sendCode(c, true);
        }
        boolean seen = false;
        for (int h : macroHeldCodes) if (h == c) { seen = true; break; }
        if (!seen) {
            int[] grown = new int[macroHeldCodes.length + 1];
            System.arraycopy(macroHeldCodes, 0, grown, 0, macroHeldCodes.length);
            grown[macroHeldCodes.length] = c;
            macroHeldCodes = grown;
        }
        if (isLast) {
            macroSeqActive = false;
            if (macroReleaseDeferred) {
                macroReleaseDeferred = false;
                macroOwnerId = null;
                int[] held = macroHeldCodes;
                macroHeldCodes = new int[0];
                // Mouse steps are NOT released here: releasing them now would
                // collapse DOWN+UP into one millisecond on a swipe flush and
                // the game poll would swallow the click. LEFT already has its
                // scheduled pulse-up (see fireMacroStep). RIGHT/MIDDLE get a
                // delayed release instead: if their step fired while the finger
                // was still down (no pulse scheduled), this lands the UP 55ms
                // after sequence end (across a poll, no leak); if a pulse is
                // already scheduled it harmlessly decrements to an empty count.
                for (int h : held) if (h > 4) releaseHeldCode(h);
                for (int h : held) {
                    if (h == 1 || h == 2) {
                        final int codeH = h;
                        macroHandler.postDelayed(new Runnable() {
                            @Override public void run() { releaseHeldCode(codeH); }
                        }, 55L);
                    }
                }
            }
        }
    }

    private void startSequentialMacro(Def d, int[] raw) {
        // Swiped here from a previous macro button: fire its remaining steps
        // first (pearl throw) instead of cancelling them with the token bump.
        flushPendingMacroSteps();
        // Clean slate if a previous sequence is still running (rapid re-press): cancel its
        // pending steps and UP whatever it already pressed so hold counts cannot leak.
        macroSeqToken++;
        if ((macroSeqActive || macroReleaseDeferred) && macroHeldCodes.length > 0) {
            int[] held = macroHeldCodes;
            for (int h : held) if (h <= 4) releaseHeldCode(h);
            for (int h : held) if (h > 4) releaseHeldCode(h);
        }
        macroHeldCodes = new int[0];
        macroReleaseDeferred = false;
        macroSeqActive = true;
        macroOwnerId = d.id;
        final int token = macroSeqToken;
        // Steps in assigned order; keyboard codes deduped (first occurrence wins), mouse kept
        // per occurrence so [slot -> attack -> slot -> attack] re-presses between switches.
        int[] steps = new int[4];
        boolean[] countHold = new boolean[4];
        int stepCount = 0;
        int[] mouseSeen = new int[4];
        int mouseSeenCount = 0;
        for (int i = 0; i < 4; i++) {
            int c = raw[i];
            if (c < 0 || c == SPECIAL_KEY_KEYBOARD || c == SPECIAL_KEY_TOGGLE_GUI) continue;
            if (c > 4) {
                boolean dup = false;
                for (int j = 0; j < stepCount; j++) if (steps[j] == c) { dup = true; break; }
                if (dup) continue;
                steps[stepCount] = c;
                countHold[stepCount] = true;
                stepCount++;
            } else {
                boolean rePress = false;
                for (int j = 0; j < mouseSeenCount; j++) if (mouseSeen[j] == c) { rePress = true; break; }
                if (!rePress) mouseSeen[mouseSeenCount++] = c;
                steps[stepCount] = c;
                countHold[stepCount] = !rePress;
                stepCount++;
            }
        }
        final int total = stepCount;
        LauncherLog.append(act, "MODSYNC", "macro start owner=" + d.id + " steps=" + java.util.Arrays.toString(steps));
        macroStepCodes = steps;
        macroStepHold = countHold;
        macroStepTotal = total;
        macroNextStep = 0;
        for (int s = 0; s < total; s++) {
            final int code = steps[s];
            final boolean hold = countHold[s];
            final boolean last = s == total - 1;
            final int stepIdx = s;
            if (s == 0) {
                fireMacroStep(code, hold, last);
                macroNextStep = 1;
            } else {
                macroHandler.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (token != macroSeqToken) return; // superseded / released-all
                        fireMacroStep(code, hold, last);
                        if (macroStepTotal == total) macroNextStep = stepIdx + 1;
                    }
                }, s * MACRO_STEP_MS);
            }
        }
    }

    /** Smooth circular analog Joystick with 360° 8-direction W/A/S/D and top Auto-Sprint zone. */
    private final class DpadView extends View {
        private final Def def;
        private final Paint ringFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knobFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knobBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sprintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float normX = 0f;
        private float normY = 0f;
        private boolean heldW = false, heldA = false, heldS = false, heldD = false, heldSprint = false;

        DpadView(Context ctx, Def def) { super(ctx); this.def = def; }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth(), h = getHeight();
            float cx = w * 0.5f, cy = h * 0.5f;
            float outerR = Math.min(w, h) * 0.46f;
            float knobR = outerR * 0.36f;

            // Outer translucent circular base
            ringFill.setColor(def.bgColor);
            ringFill.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy, outerR, ringFill);

            ringStroke.setColor(heldSprint ? 0xFF5EEAD4 : def.strokeColor);
            ringStroke.setStyle(Paint.Style.STROKE);
            ringStroke.setStrokeWidth(Math.max(UiKit.dp(act, 1), UiKit.dp(act, Math.max(1f, def.strokeWidthDp))));
            c.drawCircle(cx, cy, outerR, ringStroke);

            // Subtle inner deadzone ring + top Auto-Sprint indicator dot
            ringStroke.setAlpha(85);
            c.drawCircle(cx, cy, outerR * 0.24f, ringStroke);
            sprintPaint.setStyle(Paint.Style.FILL);
            sprintPaint.setColor(heldSprint ? 0xFF5EEAD4 : 0x8894A3B8);
            c.drawCircle(cx, cy - outerR * 0.84f, UiKit.dp(act, heldSprint ? 4 : 3), sprintPaint);

            // Smooth draggable thumbstick knob
            float travel = outerR - knobR * 0.72f;
            float kx = cx + normX * travel;
            float ky = cy + normY * travel;
            boolean active = (heldW || heldA || heldS || heldD);
            knobFill.setColor(heldSprint ? 0xDD2DD4BF : (active ? 0xDD8B5CF6 : 0xCC334155));
            knobFill.setStyle(Paint.Style.FILL);
            c.drawCircle(kx, ky, knobR, knobFill);

            knobBorder.setColor(active ? 0xFFFFFFFF : 0xAA94A3B8);
            knobBorder.setStyle(Paint.Style.STROKE);
            knobBorder.setStrokeWidth(UiKit.dp(act, 2));
            c.drawCircle(kx, ky, knobR, knobBorder);
        }

        private void applyVector(float dx, float dy) {
            float dist = (float) Math.hypot(dx, dy);
            if (dist > 1f) {
                dx /= dist;
                dy /= dist;
                dist = 1f;
            }
            normX = dx;
            normY = dy;

            boolean wOn = false, sOn = false, aOn = false, dOn = false, sprOn = false;
            if (dist >= 0.22f) {
                double deg = Math.toDegrees(Math.atan2(dy, dx)); // -90 = up, 90 = down, 0 = right, +-180 = left
                // Forward (W): -157.5 .. -22.5
                wOn = (deg <= -22.5 && deg >= -157.5);
                // Backward (S): 22.5 .. 157.5
                sOn = (deg >= 22.5 && deg <= 157.5);
                // Right (D): -67.5 .. 67.5
                dOn = (deg >= -67.5 && deg <= 67.5);
                // Left (A): >= 112.5 or <= -112.5
                aOn = (deg >= 112.5 || deg <= -112.5);
                // Auto-Sprint: push thumbstick past 80% upward in the forward cone
                sprOn = wOn && dist >= 0.80f && deg <= -45.0 && deg >= -135.0;
            }
            setKey(87, wOn, heldW); heldW = wOn;
            setKey(83, sOn, heldS); heldS = sOn;
            setKey(65, aOn, heldA); heldA = aOn;
            setKey(68, dOn, heldD); heldD = dOn;
            setKey(341, sprOn, heldSprint); heldSprint = sprOn;
            invalidate();
        }

        private void setKey(int code, boolean next, boolean prev) {
            if (next != prev) CallbackBridge.sendUiKeyPress(code, next);
        }

        void updateFromScreen(float rawX, float rawY) {
            getLocationOnScreen(tmpLoc);
            float w = Math.max(1f, getWidth());
            float h = Math.max(1f, getHeight());
            float cx = tmpLoc[0] + w * 0.5f;
            float cy = tmpLoc[1] + h * 0.5f;
            float r = Math.max(1f, Math.min(w, h) * 0.44f);
            applyVector((rawX - cx) / r, (rawY - cy) / r);
        }

        void releaseAll() {
            normX = 0f;
            normY = 0f;
            setKey(87, false, heldW); heldW = false;
            setKey(83, false, heldS); heldS = false;
            setKey(65, false, heldA); heldA = false;
            setKey(68, false, heldD); heldD = false;
            setKey(341, false, heldSprint); heldSprint = false;
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (editMode) return dragTouch(this, def, e);
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_MOVE) {
                float w = Math.max(1f, getWidth());
                float h = Math.max(1f, getHeight());
                float r = Math.max(1f, Math.min(w, h) * 0.44f);
                applyVector((e.getX() - w * 0.5f) / r, (e.getY() - h * 0.5f) / r);
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_CANCEL) {
                releaseAll();
                return true;
            }
            return true;
        }
    }

    // ------------------------------- ACTIONS -------------------------------

    private final class AddButtonClick implements View.OnClickListener {
        @Override public void onClick(View v) {
            // Spawn visibly in open center with unbound key (-1) instead of GLFW_KEY_E (Inventory),
            // so pressing the new key never accidentally opens Inventory and dims/blocks the screen.
            Def d = make("key_custom_" + System.currentTimeMillis(), "NEW", -1, 48, 48,
                Gravity.CENTER, 0, 0);
            d.inGame = true;
            d.inMenu = true;
            d.tx = panelOnRight ? -70f : 70f;
            d.ty = 0f;
            defs.add(d); views.put(d.id, createView(d)); layer.addView(views.get(d.id), layoutParams(d));
            applyDef(d, views.get(d.id)); select(d.id); save(); refreshProps();
            if (panel != null) panel.requestFocus();
            Toast.makeText(act, "Button added — drag to place & tap Keybind 1 to assign a key", Toast.LENGTH_SHORT).show();
        }
    }

    private final class AddJoystickClick implements View.OnClickListener {
        @Override public void onClick(View v) {
            boolean nowJoy = toggleJoystickMode();
            Toast.makeText(act, nowJoy
                ? "Analog Joystick ON (push top rim for Auto-Sprint!)"
                : "Switched back to W/A/S/D keys", Toast.LENGTH_SHORT).show();
        }
    }

    private final class AddDrawerClick implements View.OnClickListener {
        @Override public void onClick(View v) {
            Def d = make("drawer_" + System.currentTimeMillis(), "DRAWER", 258, 56, 44,
                Gravity.CENTER, 0, 0);
            d.tx = panelOnRight ? -70f : 70f;
            d.ty = 0f;
            d.type = TYPE_DRAWER; d.toggleable = true; d.key2 = 292;
            defs.add(d); views.put(d.id, createView(d)); layer.addView(views.get(d.id), layoutParams(d));
            applyDef(d, views.get(d.id)); select(d.id); save(); refreshProps();
            if (panel != null) panel.requestFocus();
        }
    }

    private final class DeleteClick implements View.OnClickListener {
        private final Def d;
        DeleteClick(Def d) { this.d = d; }
        @Override public void onClick(View v) {
            View view = views.remove(d.id);
            if (view != null) layer.removeView(view);
            defs.remove(d);
            selectedId = defs.isEmpty() ? null : defs.get(0).id;
            hideEditHandles();
            save(); applyAll(); refreshProps();
            if (editMode && selectedId != null) select(selectedId);
        }
    }

    private final class CloneClick implements View.OnClickListener {
        private final Def d;
        CloneClick(Def d) { this.d = d; }
        @Override public void onClick(View v) {
            Def copy = Def.fromJson(d.toJson());
            copy.id = "key_copy_" + System.currentTimeMillis();
            copy.name = d.name + " COPY";
            copy.tx = d.tx + 8f;
            copy.ty = d.ty - 8f;
            defs.add(copy); views.put(copy.id, createView(copy));
            layer.addView(views.get(copy.id), layoutParams(copy));
            applyDef(copy, views.get(copy.id)); select(copy.id); save(); refreshProps();
        }
    }

    private final class MapClick implements View.OnClickListener {
        private final Def d; private final int slot;
        MapClick(Def d, int slot) { this.d = d; this.slot = slot; }
        @Override public void onClick(View v) {
            openKeyPicker(d, slot);
        }
    }

    public void closeKeyPicker() {
        hideEditorIme();
        if (keyPickerOverlay != null) {
            try { keyPickerOverlay.animate().cancel(); } catch (Throwable ignored) {}
            try { root.removeView(keyPickerOverlay); } catch (Throwable ignored) {}
            keyPickerOverlay = null;
        }
        if (act != null) act.applyImmersive();
    }

    /** Custom Minevex dark-glass Keybind Picker with live search bar, category chips & full 105+ key grid. */
    private void openKeyPicker(final Def def, final int slot) {
        closeKeyPicker();
        final int currentCode = def.getKeySlot(slot);
        final String[] activeCat = new String[] { "All" };

        FrameLayout backdrop = new FrameLayout(act);
        backdrop.setBackgroundColor(0x40050814);
        backdrop.setClickable(true);
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeKeyPicker(); }
        });

        DisplayMetrics dm = act.getResources().getDisplayMetrics();
        int cardW = Math.min(UiKit.dp(act, 430), Math.round(dm.widthPixels * 0.86f));
        int cardH = Math.min(UiKit.dp(act, 340), Math.round(dm.heightPixels * 0.88f));

        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setFocusableInTouchMode(true);
        card.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        card.setBackground(UiKit.rounded(act, 0xF50B1020, UiKit.ACCENT, 14));
        card.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 10), UiKit.dp(act, 12), UiKit.dp(act, 10));
        card.setClickable(true);

        // Header row: title + Clear + Close
        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = UiKit.text(act, "Keybind " + slot + " · " + def.name,
            12.5f, UiKit.TEXT, true);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView clearBtn = UiKit.text(act, "Clear", 10.5f, 0xFFFCA5A5, true);
        clearBtn.setBackground(UiKit.roundedStroke(act, 0xFF3F1622, 0xFFEF4444, 7, 1));
        clearBtn.setPadding(UiKit.dp(act, 9), UiKit.dp(act, 5), UiKit.dp(act, 9), UiKit.dp(act, 5));
        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                def.setKeySlot(slot, -1);
                save(); refreshProps(); closeKeyPicker();
            }
        });
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clrLp.rightMargin = UiKit.dp(act, 6);
        hdr.addView(clearBtn, clrLp);

        TextView closeBtn = UiKit.text(act, "✕", 11.5f, UiKit.TEXT, true);
        closeBtn.setBackground(UiKit.ghostBtnBg(act));
        closeBtn.setPadding(UiKit.dp(act, 9), UiKit.dp(act, 5), UiKit.dp(act, 9), UiKit.dp(act, 5));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeKeyPicker(); }
        });
        hdr.addView(closeBtn);
        card.addView(hdr, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Live Search Box
        final EditText searchBox = new EditText(act);
        searchBox.setHint("Search any key (e.g. G, F5, Shift, Mouse, Numpad, Space)...");
        searchBox.setHintTextColor(UiKit.MUTED);
        searchBox.setTextColor(UiKit.TEXT);
        searchBox.setTextSize(11.5f);
        searchBox.setSingleLine(true);
        searchBox.setBackground(UiKit.inputBg(act));
        searchBox.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 7), UiKit.dp(act, 10), UiKit.dp(act, 7));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = UiKit.dp(act, 7);
        card.addView(searchBox, sbLp);

        // Category Filter Row
        android.widget.HorizontalScrollView catScroll = new android.widget.HorizontalScrollView(act);
        catScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout catRow = new LinearLayout(act);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        final String[] cats = new String[] { "All", "Special", "Mouse", "Letters", "Numbers", "F-Keys", "Control", "Symbols", "Numpad" };
        final TextView[] catViews = new TextView[cats.length];

        // Scrollable 3-column Key Grid
        ScrollView gridScroll = new ScrollView(act);
        final LinearLayout gridBox = new LinearLayout(act);
        gridBox.setOrientation(LinearLayout.VERTICAL);
        gridScroll.addView(gridBox, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable rebuildGrid = new Runnable() {
            @Override public void run() {
                gridBox.removeAllViews();
                String q = searchBox.getText() != null ? searchBox.getText().toString().trim().toLowerCase(Locale.US) : "";
                String cat = activeCat[0];
                List<Integer> matched = new ArrayList<Integer>();
                for (int i = 0; i < KEY_NAMES.length; i++) {
                    if (KEY_CODES[i] < 0) continue;
                    boolean catOk = "All".equals(cat) || cat.equals(KEY_CATS[i]);
                    if (!catOk && q.length() == 0) continue;
                    if (q.length() > 0) {
                        String nm = KEY_NAMES[i].toLowerCase(Locale.US);
                        String ct = KEY_CATS[i].toLowerCase(Locale.US);
                        String mcKey = toMinecraftKeyString(KEY_CODES[i]).toLowerCase(Locale.US);
                        boolean aliasHit = (KEY_CODES[i] == SPECIAL_KEY_KEYBOARD
                                && ("kbd".contains(q) || "type".contains(q) || "chat".contains(q) || "ime".contains(q)))
                                || (KEY_CODES[i] == SPECIAL_KEY_TOGGLE_GUI
                                && ("gui".contains(q) || "hud".contains(q) || "hide".contains(q) || "toggle".contains(q)))
                                || (KEY_CODES[i] == LwjglGlfwKeycode.GLFW_KEY_T && "chat".contains(q))
                                || mcKey.contains(q);
                        if (!nm.contains(q) && !ct.contains(q) && !aliasHit) continue;
                    }
                    matched.add(i);
                }
                if (matched.isEmpty()) {
                    TextView empty = UiKit.text(act, "No keybind matched \"" + q + "\"", 11f, UiKit.MUTED, false);
                    empty.setGravity(Gravity.CENTER);
                    empty.setPadding(0, UiKit.dp(act, 20), 0, UiKit.dp(act, 20));
                    gridBox.addView(empty, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    return;
                }
                int cols = 4;
                for (int r = 0; r < matched.size(); r += cols) {
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    for (int c = 0; c < cols; c++) {
                        int idx = r + c;
                        LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(0, UiKit.dp(act, 34), 1f);
                        cellLp.setMargins(UiKit.dp(act, 2), UiKit.dp(act, 2), UiKit.dp(act, 2), UiKit.dp(act, 2));
                        if (idx >= matched.size()) {
                            row.addView(new View(act), cellLp);
                            continue;
                        }
                        final int keyIdx = matched.get(idx);
                        final int code = KEY_CODES[keyIdx];
                        final String label = KEY_NAMES[keyIdx];
                        boolean selected = (code == currentCode);
                        TextView btn = UiKit.text(act, label, 10.5f, selected ? Color.WHITE : UiKit.TEXT, true);
                        btn.setGravity(Gravity.CENTER);
                        btn.setSingleLine(true);
                        btn.setBackground(selected
                            ? UiKit.accentBtnBg(act)
                            : UiKit.roundedStroke(act, 0xFF151C2E, 0xFF28354F, 7, 1));
                        btn.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                def.setKeySlot(slot, code);
                                if (isMenuUtilityKey(code)) {
                                    def.inMenu = true;
                                }
                                save(); refreshProps(); closeKeyPicker();
                            }
                        });
                        row.addView(btn, cellLp);
                    }
                    gridBox.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
            }
        };

        for (int i = 0; i < cats.length; i++) {
            final String cName = cats[i];
            final TextView chip = UiKit.text(act, cName, 10f, UiKit.TEXT, true);
            chip.setPadding(UiKit.dp(act, 9), UiKit.dp(act, 4), UiKit.dp(act, 9), UiKit.dp(act, 4));
            chip.setBackground(i == 0 ? UiKit.accentBtnBg(act) : UiKit.ghostBtnBg(act));
            chip.setTextColor(i == 0 ? UiKit.ON_ACCENT : UiKit.TEXT_SECONDARY);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = UiKit.dp(act, 4);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    activeCat[0] = cName;
                    for (int k = 0; k < catViews.length; k++) {
                        catViews[k].setBackground(cats[k].equals(cName) ? UiKit.accentBtnBg(act) : UiKit.ghostBtnBg(act));
                    catViews[k].setTextColor(cats[k].equals(cName) ? UiKit.ON_ACCENT : UiKit.TEXT_SECONDARY);
                    }
                    rebuildGrid.run();
                }
            });
            catViews[i] = chip;
            catRow.addView(chip, clp);
        }
        catScroll.addView(catRow);
        LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        csLp.topMargin = UiKit.dp(act, 6);
        csLp.bottomMargin = UiKit.dp(act, 6);
        card.addView(catScroll, csLp);

        card.addView(gridScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { rebuildGrid.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        rebuildGrid.run();

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(cardW, cardH, Gravity.CENTER);
        backdrop.addView(card, cardLp);
        backdrop.setAlpha(0f);
        root.addView(backdrop, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        backdrop.bringToFront();
        card.requestFocus();
        backdrop.animate().alpha(1f).setDuration(140).start();
        keyPickerOverlay = backdrop;
    }

    private final class ColorClick implements View.OnClickListener {
        private final Def d; private final String which;
        ColorClick(Def d, String which) { this.d = d; this.which = which; }
        @Override public void onClick(View v) {
            openColorPicker(d, which);
        }
    }

    /** Interactive 360-degree HSV Color Wheel Circle: drag finger/cursor anywhere on the circle to pick hue & saturation. */
    private static final class ColorWheelView extends View {
        interface OnHueSatChanged { void onChange(float hue, float sat); }
        private final Paint wheelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint satPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knobOuter = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knobInner = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float cx, cy, radius;
        private float hue = 260f;
        private float sat = 0.7f;
        private final OnHueSatChanged listener;

        ColorWheelView(Context ctx, float initHue, float initSat, OnHueSatChanged listener) {
            super(ctx);
            this.hue = initHue;
            this.sat = initSat;
            this.listener = listener;
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(UiKit.dp(ctx, 2));
            borderPaint.setColor(0xFF334155);
            knobOuter.setStyle(Paint.Style.STROKE);
            knobOuter.setStrokeWidth(UiKit.dp(ctx, 2.5f));
            knobOuter.setColor(0xFFFFFFFF);
            knobInner.setStyle(Paint.Style.STROKE);
            knobInner.setStrokeWidth(UiKit.dp(ctx, 1.5f));
            knobInner.setColor(0xFF090D18);
        }

        void setHueSat(float h, float s) {
            this.hue = h;
            this.sat = Math.max(0f, Math.min(1f, s));
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            cx = w * 0.5f;
            cy = h * 0.5f;
            radius = Math.max(10f, Math.min(w, h) * 0.5f - UiKit.dp(getContext(), 6));
            int[] rainbow = new int[] {
                0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF,
                0xFF0000FF, 0xFFFF00FF, 0xFFFF0000
            };
            wheelPaint.setShader(new SweepGradient(cx, cy, rainbow, null));
            satPaint.setShader(new RadialGradient(cx, cy, radius, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawCircle(cx, cy, radius, wheelPaint);
            canvas.drawCircle(cx, cy, radius, satPaint);
            canvas.drawCircle(cx, cy, radius, borderPaint);
            double rad = Math.toRadians(hue);
            float kx = cx + (float) (Math.cos(rad) * sat * radius);
            float ky = cy + (float) (Math.sin(rad) * sat * radius);
            float kr = UiKit.dp(getContext(), 7);
            canvas.drawCircle(kx, ky, kr + UiKit.dp(getContext(), 1.2f), knobInner);
            canvas.drawCircle(kx, ky, kr, knobOuter);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
                float dx = e.getX() - cx;
                float dy = e.getY() - cy;
                float dist = (float) Math.hypot(dx, dy);
                float s = Math.max(0f, Math.min(1f, dist / Math.max(1f, radius)));
                float h = (float) Math.toDegrees(Math.atan2(dy, dx));
                if (h < 0f) h += 360f;
                hue = h;
                sat = s;
                invalidate();
                if (listener != null) listener.onChange(hue, sat);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            return true;
        }
    }

    /** Custom Minevex Color Picker UI with 360° Color Wheel Circle, Brightness/Alpha sliders, swatches & live preview. */
    private void openColorPicker(final Def def, final String which) {
        closeKeyPicker();
        final boolean isBg = "bg".equals(which);
        final int initColor = isBg ? def.bgColor : def.strokeColor;
        final float[] hsv = new float[3];
        Color.colorToHSV(initColor, hsv);
        final int[] alphaRef = new int[] { Color.alpha(initColor) };
        final int[] curColor = new int[] { initColor };
        final boolean[] updatingHex = new boolean[] { false };

        FrameLayout backdrop = new FrameLayout(act);
        backdrop.setBackgroundColor(0x40050814);
        backdrop.setClickable(true);
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeKeyPicker(); }
        });

        DisplayMetrics dm = act.getResources().getDisplayMetrics();
        int cardW = Math.min(UiKit.dp(act, 450), Math.round(dm.widthPixels * 0.88f));
        int cardH = Math.min(UiKit.dp(act, 340), Math.round(dm.heightPixels * 0.90f));

        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setFocusableInTouchMode(true);
        card.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        card.setBackground(UiKit.rounded(act, 0xF50B1020, UiKit.ACCENT, 14));
        card.setPadding(UiKit.dp(act, 12), UiKit.dp(act, 10), UiKit.dp(act, 12), UiKit.dp(act, 10));
        card.setClickable(true);

        // Header
        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = UiKit.text(act, (isBg ? "Background Color" : "Stroke Color") + " · " + def.name,
            12.5f, UiKit.TEXT, true);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeBtn = UiKit.text(act, "✕", 11.5f, UiKit.TEXT, true);
        closeBtn.setBackground(UiKit.ghostBtnBg(act));
        closeBtn.setPadding(UiKit.dp(act, 9), UiKit.dp(act, 5), UiKit.dp(act, 9), UiKit.dp(act, 5));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeKeyPicker(); }
        });
        hdr.addView(closeBtn);
        card.addView(hdr, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Main horizontal split: Left = Color Wheel Circle + Live Button Preview | Right = Brightness, Opacity, Hex & 12 Swatches
        LinearLayout split = new LinearLayout(act);
        split.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams splitLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        splitLp.topMargin = UiKit.dp(act, 8);

        // Left side: Color wheel circle + live preview button
        LinearLayout leftCol = new LinearLayout(act);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setGravity(Gravity.CENTER_HORIZONTAL);

        final TextView previewBtn = UiKit.text(act, def.name, 11f, UiKit.TEXT, true);
        previewBtn.setGravity(Gravity.CENTER);
        final EditText hexInput = new EditText(act);
        hexInput.setSingleLine(true);
        hexInput.setTextColor(UiKit.TEXT);
        hexInput.setTextSize(10.5f);
        hexInput.setBackground(UiKit.inputBg(act));
        hexInput.setPadding(UiKit.dp(act, 8), UiKit.dp(act, 5), UiKit.dp(act, 8), UiKit.dp(act, 5));

        final TextView brightLbl = UiKit.text(act, "Brightness " + Math.round(hsv[2] * 100f) + "%", 10f, UiKit.MUTED, false);
        final TextView alphaLbl = UiKit.text(act, "Opacity " + Math.round((alphaRef[0] / 255f) * 100f) + "%", 10f, UiKit.MUTED, false);
        final SeekBar brightBar = new SeekBar(act);
        brightBar.setMax(100);
        brightBar.setProgress(Math.round(hsv[2] * 100f));
        final SeekBar alphaBar = new SeekBar(act);
        alphaBar.setMax(255);
        alphaBar.setProgress(alphaRef[0]);

        final Runnable syncPreview = new Runnable() {
            @Override public void run() {
                curColor[0] = Color.HSVToColor(alphaRef[0], hsv);
                int previewBg = isBg ? curColor[0] : def.bgColor;
                int previewSt = isBg ? def.strokeColor : curColor[0];
                previewBtn.setBackground(UiKit.roundedStroke(act, previewBg, previewSt, def.cornerRadiusDp, def.strokeWidthDp));
                brightLbl.setText("Brightness " + Math.round(hsv[2] * 100f) + "%");
                alphaLbl.setText("Opacity " + Math.round((alphaRef[0] / 255f) * 100f) + "%");
                if (!updatingHex[0]) {
                    updatingHex[0] = true;
                    hexInput.setText(String.format(Locale.US, "#%08X", curColor[0]));
                    updatingHex[0] = false;
                }
            }
        };

        int wheelSize = Math.min(UiKit.dp(act, 165), Math.round(cardH * 0.56f));
        final ColorWheelView wheel = new ColorWheelView(act, hsv[0], hsv[1], new ColorWheelView.OnHueSatChanged() {
            @Override public void onChange(float h, float s) {
                hsv[0] = h;
                hsv[1] = s;
                if (hsv[2] < 0.08f) {
                    hsv[2] = 0.85f;
                    brightBar.setProgress(85);
                }
                if (alphaRef[0] < 20) {
                    alphaRef[0] = 200;
                    alphaBar.setProgress(200);
                }
                syncPreview.run();
            }
        });
        leftCol.addView(wheel, new LinearLayout.LayoutParams(wheelSize, wheelSize));

        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(UiKit.dp(act, 92), UiKit.dp(act, 36));
        pvLp.topMargin = UiKit.dp(act, 8);
        leftCol.addView(previewBtn, pvLp);

        LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lcLp.rightMargin = UiKit.dp(act, 12);
        split.addView(leftCol, lcLp);

        // Right side: Sliders + Hex + 12 quick presets
        ScrollView rightScroll = new ScrollView(act);
        LinearLayout rightCol = new LinearLayout(act);
        rightCol.setOrientation(LinearLayout.VERTICAL);

        rightCol.addView(brightLbl);
        brightBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean f) {
                if (!f) return;
                hsv[2] = p / 100f;
                syncPreview.run();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        rightCol.addView(brightBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams alLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alLp.topMargin = UiKit.dp(act, 4);
        rightCol.addView(alphaLbl, alLp);
        alphaBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean f) {
                if (!f) return;
                alphaRef[0] = p;
                syncPreview.run();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        rightCol.addView(alphaBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView hexLbl = UiKit.text(act, "Hex (#AARRGGBB)", 10f, UiKit.MUTED, false);
        LinearLayout.LayoutParams hlLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlLp.topMargin = UiKit.dp(act, 4);
        rightCol.addView(hexLbl, hlLp);
        hexInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (updatingHex[0]) return;
                try {
                    String raw = s.toString().trim();
                    if (raw.length() == 7 || raw.length() == 9) {
                        int parsed = Color.parseColor(raw);
                        Color.colorToHSV(parsed, hsv);
                        alphaRef[0] = Color.alpha(parsed);
                        brightBar.setProgress(Math.round(hsv[2] * 100f));
                        alphaBar.setProgress(alphaRef[0]);
                        wheel.setHueSat(hsv[0], hsv[1]);
                        updatingHex[0] = true;
                        syncPreview.run();
                        updatingHex[0] = false;
                    }
                } catch (Throwable ignored) {}
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        rightCol.addView(hexInput, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 12 Quick Presets (2 rows x 6)
        TextView swLbl = UiKit.text(act, "Quick Presets", 10f, UiKit.MUTED, false);
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slLp.topMargin = UiKit.dp(act, 6);
        rightCol.addView(swLbl, slLp);

        int[] presets = new int[] {
            0xFF8B5CF6, 0xFF38BDF8, 0xFF22C55E, 0xFFFACC15, 0xFFEF4444, 0xFFEC4899,
            0xFFFFFFFF, 0xFF94A3B8, 0x8C151C2E, 0xCC0B1020, 0xFF000000, 0x00000000
        };
        for (int r = 0; r < 2; r++) {
            LinearLayout swRow = new LinearLayout(act);
            swRow.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 6; c++) {
                final int preset = presets[r * 6 + c];
                View sw = new View(act);
                sw.setBackground(UiKit.roundedStroke(act, preset, 0xFF64748B, 6, 1f));
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, UiKit.dp(act, 24), 1f);
                sLp.setMargins(UiKit.dp(act, 2), UiKit.dp(act, 3), UiKit.dp(act, 2), UiKit.dp(act, 2));
                sw.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Color.colorToHSV(preset, hsv);
                        alphaRef[0] = Color.alpha(preset);
                        brightBar.setProgress(Math.round(hsv[2] * 100f));
                        alphaBar.setProgress(alphaRef[0]);
                        wheel.setHueSat(hsv[0], hsv[1]);
                        syncPreview.run();
                    }
                });
                swRow.addView(sw, sLp);
            }
            rightCol.addView(swRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        rightScroll.addView(rightCol, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        split.addView(rightScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        card.addView(split, splitLp);

        // Footer: Reset + Apply
        LinearLayout footer = new LinearLayout(act);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = UiKit.dp(act, 8);

        TextView resetBtn = pill("Reset", new View.OnClickListener() {
            @Override public void onClick(View v) {
                int defCol = isBg ? 0x8C151C2E : 0x88334155;
                Color.colorToHSV(defCol, hsv);
                alphaRef[0] = Color.alpha(defCol);
                brightBar.setProgress(Math.round(hsv[2] * 100f));
                alphaBar.setProgress(alphaRef[0]);
                wheel.setHueSat(hsv[0], hsv[1]);
                syncPreview.run();
            }
        });
        TextView applyBtn = UiKit.text(act, "Apply Color", 11f, Color.WHITE, true);
        applyBtn.setBackground(UiKit.accentBtnBg(act));
        applyBtn.setTextColor(UiKit.ON_ACCENT);
        applyBtn.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 7), UiKit.dp(act, 14), UiKit.dp(act, 7));
        applyBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (isBg) def.bgColor = curColor[0]; else def.strokeColor = curColor[0];
                View btnView = views.get(def.id);
                if (btnView != null) applyDef(def, btnView);
                save(); refreshProps(); closeKeyPicker();
            }
        });
        footer.addView(resetBtn);
        LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        apLp.leftMargin = UiKit.dp(act, 8);
        footer.addView(applyBtn, apLp);
        card.addView(footer, fLp);

        syncPreview.run();

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(cardW, cardH, Gravity.CENTER);
        backdrop.addView(card, cardLp);
        backdrop.setAlpha(0f);
        root.addView(backdrop, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        backdrop.bringToFront();
        card.requestFocus();
        backdrop.animate().alpha(1f).setDuration(140).start();
        keyPickerOverlay = backdrop;
    }

    private static final class NameFocusListener implements View.OnFocusChangeListener {
        private final ControlEditor editor;
        private final Def def;
        private final EditText input;
        NameFocusListener(ControlEditor editor, Def def, EditText input) { this.editor = editor; this.def = def; this.input = input; }
        @Override public void onFocusChange(View v, boolean hasFocus) {
            if (hasFocus) return;
            def.name = input.getText().toString().trim();
            if (def.name.length() == 0) def.name = "BUTTON";
            editor.applyDef(def, editor.views.get(def.id));
            editor.refreshProps();
        }
    }

    private static final class SizeApplyListener implements View.OnClickListener {
        private final ControlEditor editor;
        private final Def def;
        private final EditText width;
        private final EditText height;
        SizeApplyListener(ControlEditor editor, Def def, EditText width, EditText height) {
            this.editor = editor; this.def = def; this.width = width; this.height = height;
        }
        @Override public void onClick(View v) {
            def.wDp = clampInt(width.getText().toString(), 24, 220);
            def.hDp = clampInt(height.getText().toString(), 24, 220);
            editor.applyDef(def, editor.views.get(def.id));
            editor.save();
        }
    }

    private static final class ToggleSnappingListener implements View.OnClickListener {
        private final ControlEditor editor;
        ToggleSnappingListener(ControlEditor editor) { this.editor = editor; }
        @Override public void onClick(View v) { editor.snapping = !editor.snapping; editor.refreshProps(); }
    }

    private static final class SnapDistanceListener implements SeekBar.OnSeekBarChangeListener {
        private final ControlEditor editor;
        SnapDistanceListener(ControlEditor editor) { this.editor = editor; }
        @Override public void onProgressChanged(SeekBar s, int p, boolean f) { editor.snapDp = Math.max(1, p); }
        @Override public void onStartTrackingTouch(SeekBar s) {}
        @Override public void onStopTrackingTouch(SeekBar s) { editor.save(); }
    }

    private static final class MapPickListener implements DialogInterface.OnClickListener {
        private final ControlEditor editor;
        private final Def def;
        private final int slot;
        MapPickListener(ControlEditor editor, Def def, int slot) { this.editor = editor; this.def = def; this.slot = slot; }
        @Override public void onClick(DialogInterface dialog, int which) {
            int code = KEY_CODES[which];
            def.setKeySlot(slot, code);
            editor.save(); editor.refreshProps();
        }
    }

    private static final class ClearMappingListener implements DialogInterface.OnClickListener {
        private final ControlEditor editor;
        private final Def def;
        private final int slot;
        ClearMappingListener(ControlEditor editor, Def def, int slot) { this.editor = editor; this.def = def; this.slot = slot; }
        @Override public void onClick(DialogInterface dialog, int which) {
            def.setKeySlot(slot, -1);
            editor.save(); editor.refreshProps();
        }
    }

    private static final class ApplyColorListener implements DialogInterface.OnClickListener {
        private final ControlEditor editor;
        private final Def def;
        private final String which;
        private final EditText input;
        ApplyColorListener(ControlEditor editor, Def def, String which, EditText input) {
            this.editor = editor; this.def = def; this.which = which; this.input = input;
        }
        @Override public void onClick(DialogInterface dialog, int id) {
            try {
                int c = Color.parseColor(input.getText().toString().trim());
                if ("bg".equals(which)) def.bgColor = c; else def.strokeColor = c;
                editor.applyDef(def, editor.views.get(def.id));
                editor.save(); editor.refreshProps();
            } catch (Exception e) {
                Toast.makeText(editor.act, "Invalid hex color", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private static final class LinearLL extends LinearLayout {
        LinearLL(Context ctx) { super(ctx); setOrientation(LinearLayout.HORIZONTAL); }
    }

    private static final class SwatchClick implements View.OnClickListener {
        private final EditText target; private final int color;
        SwatchClick(EditText target, int color) { this.target = target; this.color = color; }
        @Override public void onClick(View v) {
            target.setText(String.format(Locale.US, "#%08X", color));
        }
    }

    private static final class FocusApply implements View.OnFocusChangeListener {
        private final View.OnClickListener action;
        FocusApply(View.OnClickListener action) { this.action = action; }
        @Override public void onFocusChange(View v, boolean hasFocus) { if (!hasFocus) action.onClick(v); }
    }

    private final class CheckClick implements View.OnClickListener {
        private final Def d; private final String field;
        CheckClick(Def d, String field) { this.d = d; this.field = field; }
        @Override public void onClick(View v) {
            if ("toggleable".equals(field)) d.toggleable = !d.toggleable;
            else if ("passthrough".equals(field)) d.passthrough = !d.passthrough;
            else if ("swipeable".equals(field)) d.swipeable = !d.swipeable;
            else if ("inGame".equals(field)) d.inGame = !d.inGame;
            else if ("inMenu".equals(field)) d.inMenu = !d.inMenu;
            applyAll(); save(); refreshProps();
        }
    }

    private final class Slide implements SeekBar.OnSeekBarChangeListener {
        private final Def d; private final String field;
        Slide(Def d, String field) { this.d = d; this.field = field; }
        @Override public void onProgressChanged(SeekBar s, int p, boolean f) {
            if ("strokeWidthDp".equals(field)) d.strokeWidthDp = p / 10f;
            else if ("cornerRadiusDp".equals(field)) d.cornerRadiusDp = p;
            else if ("opacity".equals(field)) d.opacity = p / 100f;
            if (f) applyDef(d, views.get(d.id));
        }
        @Override public void onStartTrackingTouch(SeekBar s) {}
        @Override public void onStopTrackingTouch(SeekBar s) { applyDef(d, views.get(d.id)); save(); }
    }

    private final class SaveClick implements View.OnClickListener {
        @Override public void onClick(View v) { save(); Toast.makeText(act, "Control layout saved", Toast.LENGTH_SHORT).show(); }
    }

    private final class LoadClick implements View.OnClickListener {
        @Override public void onClick(View v) {
            load();
            if (defs.isEmpty()) defs.addAll(defaultDefs());
            rebuildViews();
            act.buildHotbar();
            save(); refreshProps();
            Toast.makeText(act, "Control layout loaded", Toast.LENGTH_SHORT).show();
        }
    }

    private final class ResetDefaultsClick implements View.OnClickListener {
        @Override public void onClick(View v) {
            defs.clear();
            defs.addAll(isMc26Profile() ? defaultDefs263() : defaultDefs());
            selectedId = defs.isEmpty() ? null : defs.get(0).id;
            rebuildViews();
            act.buildHotbar();
            save(); refreshProps();
            Toast.makeText(act, isMc26Profile() ? "Controls reset to Minevex 26.3 defaults" : "Controls reset to defaults", Toast.LENGTH_SHORT).show();
        }
    }

    private final class SaveExitClick implements View.OnClickListener {
        @Override public void onClick(View v) {
            save();
            Toast.makeText(act, "Controls saved to storage", Toast.LENGTH_SHORT).show();
            act.editorDone();
        }
    }

    private final class ExitClick implements View.OnClickListener {
        @Override public void onClick(View v) { save(); act.editorDone(); }
    }

    /** Metadata summary of one saved touch control layout profile. */
    public static final class ControlProfileMeta {
        public String id;
        public String name;
        public int controlCount;
        public boolean active;
    }

    private static JSONArray defaultControls263JsonArray() {
        JSONArray arr = new JSONArray();
        try {
            Object[][] base = new Object[][] {
                { "key_w", "W", 87, -1, 44, 44, Gravity.START | Gravity.BOTTOM, 60f, 106f, false, false, false },
                { "key_a", "A", 65, -1, 44, 44, Gravity.START | Gravity.BOTTOM, 12f, 58f, false, false, false },
                { "key_s", "S", 83, -1, 44, 44, Gravity.START | Gravity.BOTTOM, 60f, 58f, false, false, false },
                { "key_d", "D", 68, -1, 44, 44, Gravity.START | Gravity.BOTTOM, 108f, 58f, false, false, false },
                { "key_sprint", "SPR", 341, -1, 38, 30, Gravity.START | Gravity.BOTTOM, 12f, 112f, false, false, false },
                { "key_sneak", "SNK", 340, -1, 38, 30, Gravity.START | Gravity.BOTTOM, 112f, 112f, false, false, true },
                { "key_esc_263", "ESC", 256, -1, 40, 30, Gravity.START | Gravity.TOP, 12f, 14f, false, false, true },
                { "key_chat_263", "CHAT", 84, SPECIAL_KEY_KEYBOARD, 44, 30, Gravity.START | Gravity.TOP, 12f, 50f, false, false, true },
                { "key_rshift_263", "MODS", 344, -1, 44, 30, Gravity.START | Gravity.TOP, 12f, 86f, false, false, true },
                { "key_jump", "JUMP", 32, -1, 48, 48, Gravity.END | Gravity.BOTTOM, 14f, 56f, false, false, false },
                { "key_pri", "PRI", 0, -1, 48, 48, Gravity.END | Gravity.BOTTOM, 68f, 108f, false, true, true },
                { "key_sec", "SEC", 1, -1, 48, 48, Gravity.END | Gravity.BOTTOM, 14f, 110f, false, true, true },
                { "key_inv", "INV", 69, -1, 38, 30, Gravity.END | Gravity.BOTTOM, 70f, 58f, false, false, true },
                { "key_drop", "Q", 81, -1, 38, 30, Gravity.END | Gravity.BOTTOM, 116f, 58f, false, false, true },
                { "key_gui", "GUI", SPECIAL_KEY_TOGGLE_GUI, -1, 40, 28, Gravity.TOP | Gravity.END, 14f, 14f, false, false, true }
            };
            for (int i = 0; i < base.length; i++) {
                Def d = new Def();
                d.id = (String) base[i][0];
                d.name = (String) base[i][1];
                d.key1 = ((Integer) base[i][2]).intValue();
                d.key2 = ((Integer) base[i][3]).intValue();
                d.wDp = ((Integer) base[i][4]).intValue();
                d.hDp = ((Integer) base[i][5]).intValue();
                d.gravity = ((Integer) base[i][6]).intValue();
                d.marginHDp = ((Float) base[i][7]).floatValue();
                d.marginVDp = ((Float) base[i][8]).floatValue();
                d.toggleable = ((Boolean) base[i][9]).booleanValue();
                d.passthrough = ((Boolean) base[i][10]).booleanValue();
                d.inMenu = ((Boolean) base[i][11]).booleanValue();
                d.inGame = true;
                arr.put(d.toJson());
            }
        } catch (Throwable ignored) {}
        return arr;
    }

    private static JSONArray defaultControlsJsonArray() {
        JSONArray arr = new JSONArray();
        try {
            Object[][] base = new Object[][] {
                { "key_w", "W", 87, 42, 42, Gravity.START | Gravity.BOTTOM, 58f, 102f, false, false, false },
                { "key_a", "A", 65, 42, 42, Gravity.START | Gravity.BOTTOM, 12f, 56f, false, false, false },
                { "key_s", "S", 83, 42, 42, Gravity.START | Gravity.BOTTOM, 58f, 56f, false, false, false },
                { "key_d", "D", 68, 42, 42, Gravity.START | Gravity.BOTTOM, 104f, 56f, false, false, false },
                { "key_sprint", "SPR", 341, 36, 30, Gravity.START | Gravity.BOTTOM, 12f, 108f, false, false, false },
                { "key_sneak", "SNK", 340, 36, 30, Gravity.START | Gravity.BOTTOM, 110f, 108f, false, false, true },
                { "key_jump", "JUMP", 32, 46, 46, Gravity.END | Gravity.BOTTOM, 14f, 56f, false, false, false },
                { "key_pri", "PRI", 0, 46, 46, Gravity.END | Gravity.BOTTOM, 66f, 106f, false, true, true },
                { "key_sec", "SEC", 1, 46, 46, Gravity.END | Gravity.BOTTOM, 14f, 108f, false, true, true },
                { "key_inv", "INV", 69, 36, 30, Gravity.END | Gravity.BOTTOM, 68f, 58f, false, false, true },
                { "key_drop", "Q", 81, 36, 30, Gravity.END | Gravity.BOTTOM, 114f, 58f, false, false, true }
            };
            for (int i = 0; i < base.length; i++) {
                Def d = new Def();
                d.id = (String) base[i][0];
                d.name = (String) base[i][1];
                d.key1 = ((Integer) base[i][2]).intValue();
                d.wDp = ((Integer) base[i][3]).intValue();
                d.hDp = ((Integer) base[i][4]).intValue();
                d.gravity = ((Integer) base[i][5]).intValue();
                d.marginHDp = ((Float) base[i][6]).floatValue();
                d.marginVDp = ((Float) base[i][7]).floatValue();
                d.toggleable = ((Boolean) base[i][8]).booleanValue();
                d.passthrough = ((Boolean) base[i][9]).booleanValue();
                d.inMenu = ((Boolean) base[i][10]).booleanValue();
                arr.put(d.toJson());
            }
        } catch (Throwable ignored) {}
        return arr;
    }

    /** Primary persistent control layout file in external app storage (.minecraft/minevex_controls.json). */
    public static java.io.File getPersistentControlsFile(Context ctx) {
        java.io.File base = ctx.getExternalFilesDir(null);
        if (base == null) base = ctx.getFilesDir();
        java.io.File mc = new java.io.File(base, ".minecraft");
        if (!mc.exists()) mc.mkdirs();
        return new java.io.File(mc, "minevex_controls.json");
    }

    /** Multi-profile persistent file (.minecraft/minevex_control_profiles.json). */
    public static java.io.File getPersistentControlProfilesFile(Context ctx) {
        java.io.File base = ctx.getExternalFilesDir(null);
        if (base == null) base = ctx.getFilesDir();
        java.io.File mc = new java.io.File(base, ".minecraft");
        if (!mc.exists()) mc.mkdirs();
        return new java.io.File(mc, "minevex_control_profiles.json");
    }

    /** Secondary internal mirror so layouts survive even if external storage is temporarily unavailable. */
    private static java.io.File getInternalControlsFile(Context ctx) {
        return new java.io.File(ctx.getFilesDir(), "minevex_controls.json");
    }

    private static java.io.File getInternalControlProfilesFile(Context ctx) {
        return new java.io.File(ctx.getFilesDir(), "minevex_control_profiles.json");
    }

    private static java.io.File getBackupFile(java.io.File file) {
        if (file == null) return null;
        return new java.io.File(file.getParentFile(), file.getName() + ".bak");
    }

    private static long computeStoreUpdatedAt(JSONObject root, java.io.File src) {
        long best = root != null ? root.optLong("updatedAt", 0L) : 0L;
        if (root != null) {
            JSONArray list = root.optJSONArray("profiles");
            if (list != null) {
                for (int i = 0; i < list.length(); i++) {
                    JSONObject p = list.optJSONObject(i);
                    if (p != null) {
                        long t = p.optLong("updatedAt", 0L);
                        if (t > best) best = t;
                    }
                }
            }
        }
        if (best <= 0L && src != null) best = src.lastModified();
        return best;
    }

    /**
     * Reads the newest valid profiles store without seeding or writing anything.
     * External, external backup, internal mirror and internal backup are all compared
     * so cross-process writes and transient storage glitches never reset controls.
     */
    private static JSONObject readBestProfilesStore(Context ctx) {
        java.io.File extFile = getPersistentControlProfilesFile(ctx);
        java.io.File intFile = getInternalControlProfilesFile(ctx);
        java.io.File[] candidates = new java.io.File[] {
            extFile, getBackupFile(extFile), intFile, getBackupFile(intFile)
        };
        JSONObject bestRoot = null;
        long bestTs = -1L;
        for (java.io.File f : candidates) {
            String raw = readUtf8Safe(f);
            if (raw == null || raw.length() < 5) continue;
            try {
                JSONObject candidate = new JSONObject(raw);
                JSONArray list = candidate.optJSONArray("profiles");
                if (list == null || list.length() == 0) continue;
                if (candidate.optString("activeId", "").length() == 0) {
                    candidate.put("activeId", list.getJSONObject(0).optString("id", "default-1"));
                }
                long ts = computeStoreUpdatedAt(candidate, f);
                if (bestRoot == null || ts > bestTs) {
                    bestRoot = candidate;
                    bestTs = ts;
                }
            } catch (Throwable ignored) {}
        }
        return bestRoot;
    }

    private static synchronized JSONObject loadProfilesStore(Context ctx, SharedPreferences prefs) {
        JSONObject bestRoot = readBestProfilesStore(ctx);
        if (bestRoot != null) {
            return bestRoot;
        }

        // First-time migration: preserve user's existing minevex_controls.json as "Default Control 1"
        // and seed "Default Control 2" so multiple switchable control profiles are immediately available.
        JSONArray existingArr = null;
        String legacy = readLegacyLayoutJson(ctx, prefs);
        if (legacy != null && legacy.length() >= 3) {
            try { existingArr = new JSONArray(legacy); } catch (Throwable ignored) {}
        }
        if (existingArr == null || existingArr.length() == 0) {
            existingArr = defaultControlsJsonArray();
        }
        JSONObject root = new JSONObject();
        JSONArray profiles = new JSONArray();
        try {
            long now = System.currentTimeMillis();
            JSONObject p1 = new JSONObject();
            p1.put("id", "default-1");
            p1.put("name", "Default Control 1");
            p1.put("updatedAt", now);
            p1.put("controls", existingArr);
            profiles.put(p1);

            JSONObject p2 = new JSONObject();
            p2.put("id", "default-2");
            p2.put("name", "Default Control 2");
            p2.put("updatedAt", now);
            p2.put("controls", defaultControlsJsonArray());
            profiles.put(p2);

            root.put("updatedAt", now);
            root.put("activeId", "default-1");
            root.put("profiles", profiles);
            saveProfilesStore(ctx, prefs, root);
        } catch (Throwable ignored) {}
        return root;
    }

    /**
     * Union of the on-disk store and the incoming store, keyed by profile id. A profile
     * with a newer updatedAt wins, so a process holding an older snapshot cannot revert
     * keybinds or button keys that another process just saved. New profiles are kept.
     */
    private static JSONObject mergeProfilesStore(JSONObject current, JSONObject incoming) {
        if (current == null) return incoming;
        if (incoming == null) return current;
        java.util.LinkedHashMap<String, JSONObject> byId = new java.util.LinkedHashMap<>();
        JSONArray curList = current.optJSONArray("profiles");
        if (curList != null) {
            for (int i = 0; i < curList.length(); i++) {
                JSONObject p = curList.optJSONObject(i);
                if (p == null) continue;
                String id = p.optString("id", "");
                if (id.length() == 0) id = "cur-" + i;
                byId.put(id, p);
            }
        }
        JSONArray incList = incoming.optJSONArray("profiles");
        if (incList != null) {
            for (int i = 0; i < incList.length(); i++) {
                JSONObject p = incList.optJSONObject(i);
                if (p == null) continue;
                String id = p.optString("id", "");
                if (id.length() == 0) id = "inc-" + i;
                JSONObject old = byId.get(id);
                if (old == null || p.optLong("updatedAt", 0L) >= old.optLong("updatedAt", 0L)) {
                    byId.put(id, p);
                }
            }
        }
        JSONObject result = new JSONObject();
        JSONArray merged = new JSONArray();
        for (JSONObject p : byId.values()) merged.put(p);
        long curRev = computeStoreUpdatedAt(current, null);
        long incRev = computeStoreUpdatedAt(incoming, null);
        try {
            result.put("profiles", merged);
            result.put("activeId", incRev >= curRev
                    ? incoming.optString("activeId", current.optString("activeId", ""))
                    : current.optString("activeId", ""));
            result.put("updatedAt", Math.max(curRev, incRev));
        } catch (Throwable ignored) {}
        return result;
    }

    private static synchronized void saveProfilesStore(Context ctx, SharedPreferences prefs, JSONObject root) {
        if (root == null) return;
        // Merge against the newest on-disk state before writing. Stamping the incoming
        // snapshot with "now" unconditionally made stale processes look newest and revert edits.
        JSONObject current = readBestProfilesStore(ctx);
        JSONObject merged = mergeProfilesStore(current, root);
        long currentRev = computeStoreUpdatedAt(current, null);
        long incomingRev = computeStoreUpdatedAt(root, null);
        try {
            merged.put("updatedAt", Math.max(System.currentTimeMillis(), Math.max(currentRev, incomingRev) + 1L));
        } catch (Throwable ignored) {}
        String serialized = merged.toString();
        writeAtomicUtf8(getPersistentControlProfilesFile(ctx), serialized);
        writeAtomicUtf8(getInternalControlProfilesFile(ctx), serialized);

        // Mirror active profile's controls array into minevex_controls.json + SharedPreferences for backwards compat.
        JSONObject activeObj = findProfileObj(merged, merged.optString("activeId", ""));
        if (activeObj != null) {
            JSONArray ctrl = activeObj.optJSONArray("controls");
            if (ctrl != null) {
                String activeJson = ctrl.toString();
                writeAtomicUtf8(getPersistentControlsFile(ctx), activeJson);
                writeAtomicUtf8(getInternalControlsFile(ctx), activeJson);
                if (prefs != null) {
                    prefs.edit().putString(KEY_LAYOUT, activeJson).commit();
                }
            }
        }
    }

    private static JSONObject findProfileObj(JSONObject root, String id) {
        if (root == null) return null;
        JSONArray list = root.optJSONArray("profiles");
        if (list == null || list.length() == 0) return null;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null && id != null && id.equals(o.optString("id", ""))) return o;
        }
        return list.optJSONObject(0);
    }

    public static synchronized List<ControlProfileMeta> listProfiles(Context ctx, SharedPreferences prefs) {
        List<ControlProfileMeta> out = new ArrayList<ControlProfileMeta>();
        JSONObject root = loadProfilesStore(ctx, prefs);
        String activeId = root.optString("activeId", "");
        JSONArray list = root.optJSONArray("profiles");
        if (list == null) return out;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o == null) continue;
            ControlProfileMeta m = new ControlProfileMeta();
            m.id = o.optString("id", "layout-" + i);
            m.name = o.optString("name", "Control " + (i + 1));
            JSONArray c = o.optJSONArray("controls");
            m.controlCount = c != null ? c.length() : 0;
            m.active = m.id.equals(activeId);
            out.add(m);
        }
        return out;
    }

    public static synchronized String getActiveProfileName(Context ctx, SharedPreferences prefs) {
        JSONObject root = loadProfilesStore(ctx, prefs);
        JSONObject active = findProfileObj(root, root.optString("activeId", ""));
        return active != null ? active.optString("name", "Default Control 1") : "Default Control 1";
    }

    public static synchronized boolean switchProfile(Context ctx, SharedPreferences prefs, String profileId) {
        if (profileId == null || profileId.length() == 0) return false;
        JSONObject root = loadProfilesStore(ctx, prefs);
        JSONArray list = root.optJSONArray("profiles");
        if (list == null) return false;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null && profileId.equals(o.optString("id", ""))) {
                try {
                    root.put("activeId", profileId);
                    saveProfilesStore(ctx, prefs, root);
                    return true;
                } catch (Throwable ignored) { return false; }
            }
        }
        return false;
    }

    public static synchronized ControlProfileMeta createProfile(Context ctx, SharedPreferences prefs, String name, boolean cloneCurrent) {
        JSONObject root = loadProfilesStore(ctx, prefs);
        JSONArray list = root.optJSONArray("profiles");
        if (list == null) list = new JSONArray();
        String cleanName = name != null ? name.trim() : "";
        if (cleanName.length() == 0) cleanName = "Control " + (list.length() + 1);
        if (cleanName.length() > 36) cleanName = cleanName.substring(0, 36);

        JSONArray controlsCopy = null;
        if (cloneCurrent) {
            JSONObject active = findProfileObj(root, root.optString("activeId", ""));
            if (active != null && active.optJSONArray("controls") != null) {
                try { controlsCopy = new JSONArray(active.optJSONArray("controls").toString()); } catch (Throwable ignored) {}
            }
        }
        if (controlsCopy == null || controlsCopy.length() == 0) {
            controlsCopy = defaultControlsJsonArray();
        }
        String newId = "ctrl-" + System.currentTimeMillis() + "-" + list.length();
        try {
            JSONObject obj = new JSONObject();
            obj.put("id", newId);
            obj.put("name", cleanName);
            obj.put("updatedAt", System.currentTimeMillis());
            obj.put("controls", controlsCopy);
            list.put(obj);
            root.put("profiles", list);
            root.put("activeId", newId);
            saveProfilesStore(ctx, prefs, root);
            ControlProfileMeta m = new ControlProfileMeta();
            m.id = newId; m.name = cleanName; m.controlCount = controlsCopy.length(); m.active = true;
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Creates a brand-new named profile from an imported .json layout without overwriting existing layouts. */
    public static synchronized ControlProfileMeta createImportedProfile(Context ctx, SharedPreferences prefs, String name, JSONArray importedControls) {
        JSONObject root = loadProfilesStore(ctx, prefs);
        JSONArray list = root.optJSONArray("profiles");
        if (list == null) list = new JSONArray();
        String cleanName = name != null ? name.trim() : "";
        if (cleanName.length() == 0) cleanName = "Imported Control " + (list.length() + 1);
        if (cleanName.length() > 36) cleanName = cleanName.substring(0, 36);
        String newId = "imp-" + System.currentTimeMillis() + "-" + list.length();
        try {
            JSONArray safeArr = importedControls != null ? new JSONArray(importedControls.toString()) : defaultControlsJsonArray();
            JSONObject obj = new JSONObject();
            obj.put("id", newId);
            obj.put("name", cleanName);
            obj.put("updatedAt", System.currentTimeMillis());
            obj.put("controls", safeArr);
            list.put(obj);
            root.put("profiles", list);
            root.put("activeId", newId);
            saveProfilesStore(ctx, prefs, root);
            ControlProfileMeta m = new ControlProfileMeta();
            m.id = newId; m.name = cleanName; m.controlCount = safeArr.length(); m.active = true;
            return m;
        } catch (Throwable t) {
            android.util.Log.e("MinevexControls", "createImportedProfile failed", t);
            return null;
        }
    }

    public static synchronized boolean renameProfile(Context ctx, SharedPreferences prefs, String profileId, String newName) {
        if (profileId == null || newName == null || newName.trim().length() == 0) return false;
        String clean = newName.trim();
        if (clean.length() > 36) clean = clean.substring(0, 36);
        JSONObject root = loadProfilesStore(ctx, prefs);
        JSONArray list = root.optJSONArray("profiles");
        if (list == null) return false;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null && profileId.equals(o.optString("id", ""))) {
                try {
                    o.put("name", clean);
                    o.put("updatedAt", System.currentTimeMillis());
                    saveProfilesStore(ctx, prefs, root);
                    return true;
                } catch (Throwable ignored) { return false; }
            }
        }
        return false;
    }

    public static synchronized boolean deleteProfile(Context ctx, SharedPreferences prefs, String profileId) {
        JSONObject root = loadProfilesStore(ctx, prefs);
        JSONArray list = root.optJSONArray("profiles");
        if (list == null || list.length() <= 1) return false;
        JSONArray next = new JSONArray();
        boolean removed = false;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o == null) continue;
            if (profileId != null && profileId.equals(o.optString("id", ""))) {
                removed = true;
                continue;
            }
            next.put(o);
        }
        if (!removed || next.length() == 0) return false;
        try {
            root.put("profiles", next);
            if (profileId != null && profileId.equals(root.optString("activeId", ""))) {
                root.put("activeId", next.getJSONObject(0).optString("id", "default-1"));
            }
            saveProfilesStore(ctx, prefs, root);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static synchronized void resetActiveProfileToDefaults(Context ctx, SharedPreferences prefs) {
        JSONObject root = loadProfilesStore(ctx, prefs);
        JSONObject active = findProfileObj(root, root.optString("activeId", ""));
        if (active == null) return;
        try {
            active.put("controls", defaultControlsJsonArray());
            active.put("updatedAt", System.currentTimeMillis());
            saveProfilesStore(ctx, prefs, root);
        } catch (Throwable ignored) {}
    }

    /** Atomically persists active control layout JSON into the active profile + legacy mirrors + SharedPreferences. */
    public static synchronized void persistLayoutJson(Context ctx, SharedPreferences prefs, String json) {
        if (json == null || json.length() < 2) return;
        try {
            JSONArray arr = new JSONArray(json);
            JSONObject root = loadProfilesStore(ctx, prefs);
            JSONObject active = findProfileObj(root, root.optString("activeId", ""));
            if (active != null) {
                active.put("controls", arr);
                active.put("updatedAt", System.currentTimeMillis());
                saveProfilesStore(ctx, prefs, root);
                return;
            }
        } catch (Throwable ignored) {}
        writeAtomicUtf8(getPersistentControlsFile(ctx), json);
        writeAtomicUtf8(getInternalControlsFile(ctx), json);
        if (prefs != null) {
            prefs.edit().putString(KEY_LAYOUT, json).commit();
        }
    }

    private static String readLegacyLayoutJson(Context ctx, SharedPreferences prefs) {
        String ext = readUtf8Safe(getPersistentControlsFile(ctx));
        if (ext != null && ext.length() >= 3) return ext;
        String internal = readUtf8Safe(getInternalControlsFile(ctx));
        if (internal != null && internal.length() >= 3) return internal;
        String raw = prefs != null ? prefs.getString(KEY_LAYOUT, "") : "";
        return (raw != null && raw.length() >= 3) ? raw : "";
    }

    /** Reads active control layout JSON from multi-profile persistent storage (cross-process safe across :game restarts & APK updates). */
    public static synchronized String readPersistedLayoutJson(Context ctx, SharedPreferences prefs) {
        JSONObject root = loadProfilesStore(ctx, prefs);
        JSONObject active = findProfileObj(root, root.optString("activeId", ""));
        if (active != null && active.optJSONArray("controls") != null) {
            return active.optJSONArray("controls").toString();
        }
        return readLegacyLayoutJson(ctx, prefs);
    }

    public String getActiveLayoutName() {
        return getActiveProfileName(act, prefs);
    }

    /** Auto-saves current layout, switches to another saved layout profile, and rebuilds on-screen keys live! */
    public boolean switchToProfileLive(String profileId) {
        save();
        if (!switchProfile(act, prefs, profileId)) return false;
        load();
        if (defs.isEmpty()) defs.addAll(defaultDefs());
        if (repairControlVisibilityForProfile()) save();
        selectedId = defs.isEmpty() ? null : defs.get(0).id;
        rebuildViews();
        act.buildHotbar();
        if (editMode) refreshProps();
        return true;
    }

    /** Opens a sleek dark switcher dialog in-game to switch, create, rename, or delete saved control layouts without losing any controls. */
    public void showLayoutSwitcherDialog(final Runnable onChanged) {
        final List<ControlProfileMeta> profiles = listProfiles(act, prefs);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 10), UiKit.dp(act, 16), UiKit.dp(act, 6));

        TextView sub = UiKit.text(act,
            "Switch control layouts anytime — every layout stays saved separately so nothing gets lost.",
            10.5f, UiKit.MUTED, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.bottomMargin = UiKit.dp(act, 10);
        box.addView(sub, subLp);

        ScrollView scroll = new ScrollView(act);
        LinearLayout listBox = new LinearLayout(act);
        listBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listBox);
        box.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(act, 200)));

        final AlertDialog[] dlgRef = new AlertDialog[1];
        for (int i = 0; i < profiles.size(); i++) {
            final ControlProfileMeta m = profiles.get(i);
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(UiKit.rounded(act,
                m.active ? 0xFF1F1638 : 0xFF121826,
                m.active ? 0xFF8B5CF6 : 0xFF283449, 10));
            row.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 8), UiKit.dp(act, 8), UiKit.dp(act, 8));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = UiKit.dp(act, 6);

            LinearLayout info = new LinearLayout(act);
            info.setOrientation(LinearLayout.VERTICAL);
            info.addView(UiKit.text(act, (m.active ? "✓ " : "") + m.name, 12f,
                m.active ? 0xFFF5F3FF : UiKit.TEXT, true));
            info.addView(UiKit.text(act, m.controlCount + " keys" + (m.active ? " · Active" : " · Tap to switch"),
                9.8f, m.active ? 0xFFC4B5FD : UiKit.MUTED, false));
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!m.active) {
                        switchToProfileLive(m.id);
                        Toast.makeText(act, "Switched to " + m.name, Toast.LENGTH_SHORT).show();
                        if (onChanged != null) onChanged.run();
                    }
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                }
            });

            TextView renameBtn = pill("Rename", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    showRenameLayoutDialog(m, onChanged);
                }
            });
            row.addView(renameBtn);

            if (profiles.size() > 1) {
                TextView delBtn = pill("×", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (deleteProfile(act, prefs, m.id)) {
                            load();
                            if (defs.isEmpty()) defs.addAll(defaultDefs());
                            rebuildViews();
                            act.buildHotbar();
                            if (editMode) refreshProps();
                            Toast.makeText(act, "Deleted " + m.name, Toast.LENGTH_SHORT).show();
                            if (onChanged != null) onChanged.run();
                            if (dlgRef[0] != null) dlgRef[0].dismiss();
                            showLayoutSwitcherDialog(onChanged);
                        }
                    }
                });
                delBtn.setTextColor(0xFFFCA5A5);
                row.addView(delBtn);
            }
            listBox.addView(row, rLp);
        }

        AlertDialog dlg = new AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Control Layouts (" + profiles.size() + ")")
            .setView(box)
            .setPositiveButton("+ New Layout", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    showCreateLayoutDialog(onChanged);
                }
            })
            .setNegativeButton("Close", null)
            .create();
        dlgRef[0] = dlg;
        dlg.show();
    }

    private void showCreateLayoutDialog(final Runnable onChanged) {
        final EditText input = new EditText(act);
        input.setHint("e.g. Crystal PvP, Default Control 3");
        input.setText("Default Control " + (listProfiles(act, prefs).size() + 1));
        input.setSelection(input.getText().length());
        input.setTextColor(UiKit.TEXT);
        input.setSingleLine(true);
        LinearLayout wrapBox = new LinearLayout(act);
        wrapBox.setOrientation(LinearLayout.VERTICAL);
        wrapBox.setPadding(UiKit.dp(act, 18), UiKit.dp(act, 10), UiKit.dp(act, 18), UiKit.dp(act, 4));
        wrapBox.addView(input);

        new AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("New Control Layout")
            .setView(wrapBox)
            .setPositiveButton("Clone Current", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    save();
                    ControlProfileMeta created = createProfile(act, prefs, input.getText().toString(), true);
                    if (created != null) {
                        load();
                        rebuildViews();
                        act.buildHotbar();
                        if (editMode) refreshProps();
                        Toast.makeText(act, "Created & switched to " + created.name, Toast.LENGTH_SHORT).show();
                        if (onChanged != null) onChanged.run();
                    }
                }
            })
            .setNeutralButton("Fresh Default", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    save();
                    ControlProfileMeta created = createProfile(act, prefs, input.getText().toString(), false);
                    if (created != null) {
                        load();
                        if (defs.isEmpty()) defs.addAll(defaultDefs());
                        rebuildViews();
                        act.buildHotbar();
                        if (editMode) refreshProps();
                        Toast.makeText(act, "Created & switched to " + created.name, Toast.LENGTH_SHORT).show();
                        if (onChanged != null) onChanged.run();
                    }
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void showRenameLayoutDialog(final ControlProfileMeta target, final Runnable onChanged) {
        final EditText input = new EditText(act);
        input.setText(target.name);
        input.setSelection(input.getText().length());
        input.setTextColor(UiKit.TEXT);
        input.setSingleLine(true);
        LinearLayout wrapBox = new LinearLayout(act);
        wrapBox.setPadding(UiKit.dp(act, 18), UiKit.dp(act, 10), UiKit.dp(act, 18), UiKit.dp(act, 4));
        wrapBox.addView(input);

        new AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Rename Layout")
            .setView(wrapBox)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    if (renameProfile(act, prefs, target.id, input.getText().toString())) {
                        if (editMode) refreshProps();
                        if (onChanged != null) onChanged.run();
                        Toast.makeText(act, "Layout renamed", Toast.LENGTH_SHORT).show();
                    }
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private static void writeAtomicUtf8(java.io.File target, String content) {
        if (target == null || content == null) return;
        java.io.File parent = target.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        // Keep a .bak copy of the previous valid file before atomic swap so a mid-write crash can never lose layouts.
        if (target.isFile() && target.length() > 4 && !target.getName().endsWith(".bak")) {
            java.io.File bak = getBackupFile(target);
            java.io.File bakTmp = new java.io.File(parent, bak.getName() + ".tmp");
            java.io.FileInputStream in = null;
            java.io.FileOutputStream out = null;
            try {
                in = new java.io.FileInputStream(target);
                out = new java.io.FileOutputStream(bakTmp);
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
                try { out.getFD().sync(); } catch (Throwable ignored) {}
                out.close(); out = null;
                in.close(); in = null;
                if (!bakTmp.renameTo(bak)) {
                    if (bak.exists()) bak.delete();
                    bakTmp.renameTo(bak);
                }
            } catch (Throwable ignored) {
                try { bakTmp.delete(); } catch (Throwable ignored2) {}
            } finally {
                if (in != null) try { in.close(); } catch (Throwable ignored) {}
                if (out != null) try { out.close(); } catch (Throwable ignored) {}
            }
        }
        java.io.File tmp = new java.io.File(parent, target.getName() + ".tmp");
        java.io.FileOutputStream fos = null;
        try {
            fos = new java.io.FileOutputStream(tmp);
            fos.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            fos.flush();
            try { fos.getFD().sync(); } catch (Throwable ignored) {}
            fos.close();
            fos = null;
            // On POSIX/Android, renameTo atomically replaces target without a deletion gap.
            if (!tmp.renameTo(target)) {
                if (target.exists()) target.delete();
                tmp.renameTo(target);
            }
        } catch (Throwable t) {
            android.util.Log.e("MinevexControls", "writeAtomicUtf8 failed for " + target, t);
            try { tmp.delete(); } catch (Throwable ignored2) {}
        } finally {
            if (fos != null) try { fos.close(); } catch (Throwable ignored) {}
        }
    }

    private static String readUtf8Safe(java.io.File file) {
        if (file == null || !file.isFile() || file.length() <= 2) return null;
        java.io.FileInputStream fis = null;
        try {
            fis = new java.io.FileInputStream(file);
            byte[] data = new byte[(int) Math.min(file.length(), 4L * 1024L * 1024L)];
            int off = 0, n;
            while (off < data.length && (n = fis.read(data, off, data.length - off)) != -1) {
                off += n;
            }
            return new String(data, 0, off, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (fis != null) try { fis.close(); } catch (Throwable ignored) {}
        }
    }

    public void save() {
        if (defs.isEmpty() && hasAnySavedControlFile(act)) return;
        JSONArray arr = new JSONArray();
        for (int i = 0; i < defs.size(); i++) arr.put(defs.get(i).toJson());
        persistLayoutJson(act, prefs, arr.toString());
    }

    private void load() {
        defs.clear();
        String raw = readPersistedLayoutJson(act, prefs);
        if (raw == null || raw.length() < 3) return;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                Def d = Def.fromJson(arr.getJSONObject(i));
                // Sneak/sprint must stay momentary: they share the key with Minecraft's
                // own ToggleKeyMapping, and a launcher-side hold-toggle desyncs from
                // it (press flips in MC, our UP is swallowed, next tap only turns our
                // visual off). Momentary hold works with MC toggle ON and OFF.
                if (d.toggleable && ("key_sneak".equals(d.id) || "key_sprint".equals(d.id)
                        || "SNK".equals(d.name) || "SPR".equals(d.name) || "SNEAK".equals(d.name) || "SPRINT".equals(d.name))) {
                    d.toggleable = false;
                }
                defs.add(d);
            }
        } catch (Exception e) {
            defs.clear();
        }
    }
}
