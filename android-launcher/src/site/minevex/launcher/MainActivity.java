package site.minevex.launcher;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;

public final class MainActivity extends Activity {
    private static final int TAB_HOME = 0;
    private static final int TAB_PROFILES = 1;
    private static final int TAB_VERSIONS = 2;
    private static final int TAB_MODS = 3;
    private static final int TAB_HUD = 4;
    private static final int TAB_OPTIMIZE = 5;
    private static final int TAB_ACCOUNTS = 6;
    private static final int TAB_SETTINGS = 7;
    private static final int TAB_UPDATES = 8;
    private static final int TAB_IMPORT = 9;

    private static final int REQ_IMPORT_PROFILE_ZIP = 9101;
    private static final int REQ_IMPORT_CONTROLS_JSON = 9102;
    private static final int REQ_IMPORT_MOD_JAR = 9103;
    private static final int REQ_IMPORT_TEXTURE_ZIP = 9104;
    private static final int REQ_IMPORT_MODS_ZIP = 9105;
    private static final int REQ_IMPORT_SCHEMATIC = 9106;
    private static final int REQ_IMPORT_WORLD_ZIP = 9107;
    private static final int REQ_IMPORT_MOD_ASSET = 9108;
    private static final int REQ_SCREEN_RECORD = 9109;
    private static final int REQ_PICK_CUSTOM_SKIN = 9110;
    private static final int REQ_IMPORT_SHADER_ZIP = 9111;

    private String pendingDirectImporterId = "";
    private LinearLayout topRecPill;
    private UiKit.VectorIconView topRecIcon;
    private TextView topRecLabel;
    private TextView topRecPauseBtn;
    private TextView topRecStopBtn;
    private final android.os.Handler recHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable recUiTicker = new Runnable() {
        @Override public void run() {
            updateRecorderTopBarUi();
            if (ScreenRecorderService.isRecording) {
                recHandler.postDelayed(this, 500L);
            }
        }
    };

    private static final int MODS_INSTALLED = 0;
    private static final int MODS_BROWSE = 1;
    private static final int MODS_PACKS = 2;
    private static final int MODS_TEXTURES = 3;
    private static final int MODS_SCHEMATICS = 4;
    private static final int MODS_SHADERS = 5;

    private static final String[] NAV_ICONS = new String[] {
        "home", "play_outline", "layers", "blocks", "sliders", "gauge", "users", "settings"
    };
    private static final String[] NAV_LABELS = new String[] {
        "Home", "Profiles", "Versions", "Mods", "HUD", "Optimize", "Accounts", "Settings"
    };

    private static final String PREFS_SETTINGS = "minevex_settings_v1";
    private static final String PREF_ANON_TELEMETRY = "anonymous_telemetry";
    private static final String PREF_CHECK_UPDATES_ON_START = "check_updates_on_start";
    private static final String PREF_TELEMETRY_USE_FIRED = "client_use_fired";

    // Guarantees a distinct launch spec file name even for two launches in the same millisecond.
    private static final java.util.concurrent.atomic.AtomicLong LAUNCH_SPEC_SEQ =
            new java.util.concurrent.atomic.AtomicLong();

    // A RUNNING/NATIVE_BOOTING marker older than this is a dead session, not a live game.
    private static final long STALE_SESSION_MS = 15L * 60L * 1000L;

    // Stage used for the marker written before starting :game, so the gap between
    // startActivity() and GameActivity.onCreate() cannot accept a second launch.
    private static final String STAGE_LAUNCH_INTENT = "LaunchIntentSent";

    LauncherStore store;
    MinecraftEngine engine;

    private int currentTab = TAB_HOME;
    private int modsMode = MODS_INSTALLED;
    // Content kind last picked (MODS_BROWSE=mods, MODS_PACKS, MODS_TEXTURES,
    // MODS_SHADERS, MODS_SCHEMATICS). Browse/Installed are the MODE axis and
    // Packs/Textures/Shaders/Schematics the KIND axis: switching kind keeps the
    // current mode (Installed stays in Installed instead of jumping to search).
    private int modsKind = MODS_BROWSE;
    private int pendingModsScrollY = -1;
    private boolean hudShowTouch = false;
    private boolean isBusy = false;
    private boolean isUpdatingApk = false;

    // Rail views (Exact 8-tab PC sidebar + bottom version Updates tile)
    private View railIndicator;
    private View railIndicatorTarget;
    private View updateDot;
    private final LinearLayout[] navItems = new LinearLayout[8];
    private final UiKit.VectorIconView[] navIcons = new UiKit.VectorIconView[8];
    private final TextView[] navTexts = new TextView[8];
    private LinearLayout navUpdatesTile;
    private UiKit.VectorIconView navUpdatesIcon;
    private TextView navUpdatesText;

    // Page containers
    private View globalScrim;
    private FrameLayout contentHost;
    private final View[] pages = new View[10];
    private TextView importTargetProfileLabel;
    private int lastNonImportTab = TAB_HOME;
    private FrameLayout profilesPageHost;
    private FrameLayout accountsPageHost;
    private FrameLayout pvpHudStudioHost;
    private FrameLayout settingsPageHost;

    // HUD page sub-tab views
    private TextView hudSubStudioBtn;
    private TextView hudSubTouchBtn;
    private LinearLayout hudTouchPane;

    // Home dynamic views
    private TextView homeAccountName;
    private ImageView homeAccountHead;
    private TextView homeAccountTypeBadge;
    private ImageView homeHeroAvatar;
    private TextView homeHeroBadgeName;
    private SkinViewer3DView homeSkin3d;
    private ImageView homeServerIcon;
    private TextView homeServerPlayersBadge;
    private TextView homeHeroTargetPill;
    private TextView homeHeroVerText;
    private TextView homeHeroLoaderPill;
    private TextView homeHeroJavaText;
    private LinearLayout homeProgressWrap;
    private TextView homeVersionNoticePill;
    private TextView homeRuntimeNoticePill;
    private boolean jrePromptConfirmed = false;
    private boolean modPreflightPassed = false;
    private TextView homeDockVersionBadge;
    private MinecraftIcons.BlockIconView homeDockProfileIcon;
    private TextView homeDockProfileName;
    private TextView homeDockProfileMeta;
    private LinearLayout homeProfilesStrip;
    private final TextView[] presetTabs = new TextView[5];
    private TextView homeProgressText;
    private ProgressBar homeProgressBar;
    private LinearLayout homePlayBtn;
    private TextView homePlayLabel;
    private TextView homeLaunchSub;
    private TextView modsProfileSub;

    // Versions dynamic views
    private LinearLayout profilesListContainer;
    private LinearLayout versionsListContainer;
    private TextView versionsStatusText;

    // Mods & Modpacks dynamic views
    private TextView modsTabInstalledBtn;
    private TextView modsTabBrowseBtn;
    private TextView modsTabBrowseShortcutBtn;
    private TextView modsTabPacksBtn;
    private TextView modsTabTexturesBtn;
    private TextView modsTabShadersBtn;
    private TextView modsTabSchematicsBtn;
    private LinearLayout modsUploadSchemBtn;
    private TextView modsAutoCompatBadge;
    private LinearLayout modsBrowseBar;
    private LinearLayout modsQuickChips;
    private EditText modsSearchInput;
    private java.util.List<MinecraftEngine.InstalledMod> lastInstalledMods;
    private boolean installedFilterRender;
    private ProgressBar modsProgressBar;
    private ScrollView modsScrollView;
    private LinearLayout modsListContainer;
    private TextView modsStatusText;
    private TextView modsMoreBtn;
    private TextView modsStackStatus;
    private int modsOffset = 0;
    private int modsTotalHits = 0;
    private boolean modsLoadingMore = false;
    private String modsSource = "modrinth";
    private String modsSort = "relevance";
    private TextView modsSourceBtn;
    private TextView modsSortBtn;
    private UiKit.VectorIconView modsSourceIcon;
    private UiKit.VectorIconView modsSortIcon;
    private LinearLayout modsPickerPanel;
    private LinearLayout modsSourcePanel;
    private LinearLayout modsSortPanel;
    private ScrollView modsRailScroll;
    private String modsPickerOpen = "";

    // Floating Update Overlay views
    private FrameLayout appOverlayRoot;
    private LinearLayout floatingUpdateCard;
    private TextView floatUpdTitle;
    private TextView floatUpdSub;
    private ProgressBar floatUpdProgress;
    private TextView floatUpdBtn;
    private static long lastUpdateCheckMs = 0L;

    // Optimize & HUD Customizer dynamic views
    private TextView optSubJvmBtn;
    private TextView optSubHudBtn;
    private LinearLayout optJvmPane;
    private LinearLayout optHudPane;
    private TextView optHeapValue;
    private SeekBar optHeapSeek;
    private EditText optJvmInput;
    private TextView optPreviewCmd;

    private TextView hudOpacityVal;
    private TextView hudScaleVal;
    private TextView hudSensVal;
    private TextView hudRenderVal;
    private final TextView[] rendererBtns = new TextView[5];
    private final TextView[] settingsRendererBtns = new TextView[5];
    private static final String[] RENDERER_KEYS =
            new String[] { "auto", "mobileglues", "opengles3_ltw", "opengles2", "vulkan_zink" };
    private static final String[] RENDERER_LABELS =
            new String[] { "Auto", "MobileGlues", "LTW GL3", "GL4ES", "Zink" };
    private View togHotbarBtn;
    private View togSprintBtn;
    private View togDebugBtn;
    private LinearLayout hudControlLayoutsBox;
    private TextView hudActiveLayoutBadge;

    // Updates dynamic views
    private TextView updStatusBadge;
    private TextView updTitleText;
    private TextView updSummaryText;
    private TextView updMetaText;
    private TextView updProgressText;
    private ProgressBar updProgressBar;
    private LinearLayout updChangesContainer;
    private TextView updDownloadBtn;
    private TextView updSkipBtn;
    private EditText updShaInput;
    private TextView updShaBtn;
    private File pendingInstallApk;
    private MinecraftEngine.UpdatePayload lastUpdatePayload;

    // Settings sheet views (rebuilt each time the sheet opens)
    private TextView setRuntimeStatus;
    private TextView setRuntimeAction;
    private TextView setTelemetryToggle;
    private TextView setUpdateToggle;
    private Dialog settingsDialog;
    private boolean runtimeInstalling = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SafetyGuard.installCrashHandler(this);
        String tamperReason = RustFastEngine.verifyAppIntegrity(this);
        if (tamperReason != null) {
            android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this);
            b.setTitle("Unofficial / Modified APK Blocked");
            b.setMessage("This copy of Minevex Launcher failed integrity verification (" + tamperReason + ").\n\nPlease download the official signed APK from https://minevex.site/client/mobile");
            b.setCancelable(false);
            b.setPositiveButton("Exit", new android.content.DialogInterface.OnClickListener() {
                @Override public void onClick(android.content.DialogInterface d, int w) { finishAffinity(); }
            });
            b.show();
            return;
        }
        LauncherLog.append(this, "APP", "onCreate launcher version " + LauncherStore.APP_VERSION);
        LogcatCapture.start(this);
        LauncherControl.fetchAsync(this, new LauncherControl.Callback() {
            @Override public void onFetched() {
                runOnUiThread(new Runnable() {
                    @Override public void run() { showLauncherControlDialogs(); }
                });
            }
        });

        // Best-effort telemetry is started in the post-first-frame block below
        // (see appOverlayRoot.post): it is not needed to draw the first frame.

        configureFullscreenWindow();

        store = new LauncherStore(this);
        engine = new MinecraftEngine(store);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // Approved Minimal Floating Top Bar (Brand + Account Pill left, Compact Tools Pill right)
        root.addView(buildGlobalTopBar());

        // Main Workspace: full-bleed content canvas + floating left/right vertical obsidian glass docks + bottom-right PLAY CTA
        FrameLayout workspace = new FrameLayout(this);
        workspace.setClipChildren(false);
        workspace.setClipToPadding(false);
        LinearLayout.LayoutParams wsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        workspace.setLayoutParams(wsLp);

        contentHost = new FrameLayout(this);
        contentHost.setClipChildren(false);
        contentHost.setClipToPadding(false);
        int pad = UiKit.dp(this, 10);
        contentHost.setPadding(pad, UiKit.dp(this, 2), pad, UiKit.dp(this, 8));
        workspace.addView(contentHost, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        attachSideDocks(workspace);
        root.addView(workspace);

        // Lazy pages: only Home is built before the first frame. Building all 9 pages
        // upfront (thousands of views + drawable decodes on the main thread) made cold
        // start take tens of seconds on slower devices. Other pages build on first
        // selectTab() via ensurePageBuilt().
        pages[TAB_HOME] = buildHomePage();
        pages[TAB_HOME].setVisibility(View.VISIBLE);
        contentHost.addView(pages[TAB_HOME], new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        appOverlayRoot = new FrameLayout(this);
        appOverlayRoot.setBackgroundColor(UiKit.BG_BASE);
        ImageView globalBg = new ImageView(this);
        globalBg.setImageResource(R.drawable.minevex_hero_bg);
        globalBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        appOverlayRoot.addView(globalBg, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        globalScrim = new View(this);
        globalScrim.setBackground(new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { 0x5809090B, 0x0A09090B, 0xBB09090B }
        ));
        appOverlayRoot.addView(globalScrim, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        appOverlayRoot.addView(root, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        buildFloatingUpdateCard();
        setContentView(appOverlayRoot);
        // Minevex AI pet fox floats over the launcher (draggable, feedable, chatty).
        // Disabled by default — PetCompanion.attach() checks the Settings opt-in.
        PetCompanion.attach(this, appOverlayRoot);
        PetCompanion.setPlayAnchor(homePlayBtn);
        // Clear stale safeMode from earlier native renderer failures so optimization mods sync cleanly on 1.21.1/1.21.11/26.3.
        android.content.SharedPreferences initSp = getSharedPreferences("minevex_init_flags", MODE_PRIVATE);
        if (!initSp.getBoolean("clear_stale_safemode_v1", false)) {
            store.setSafeMode(false);
            initSp.edit().putBoolean("clear_stale_safemode_v1", true).apply();
        }
        boolean openUpdatesFromNotif = getIntent() != null
                && getIntent().getBooleanExtra(UpdateNotificationService.EXTRA_OPEN_UPDATES, false);
        selectTab(openUpdatesFromNotif ? TAB_UPDATES : TAB_HOME, false);
        refreshHomeState();

        // Defer non-critical startup work until after the first frame is queued so
        // cold start is not blocked behind it.
        // Android can destroy the main process/task while GameActivity (:game) is in
        // front and then restore MainActivity with a fresh onCreate. While that game
        // session is still active, keep the restore passive: no duplicate update check
        // and no stale crash dialog on top of the running game.
        if (appOverlayRoot != null) {
            appOverlayRoot.post(new Runnable() {
                @Override public void run() {
                    // Best-effort telemetry, once per install, only when the user opted in.
                    // The flag is persisted because Android can restore this activity in a fresh
                    // main process after the game process boots; a static flag alone would fire a
                    // second client_use session on that restore.
                    MobileTelemetry.start(MainActivity.this);
                    maybeFireClientUseTelemetry();
                    UpdateNotificationService.scheduleBackgroundChecks(MainActivity.this);
                    if (!isGameSessionActive()) {
                        if (isCheckUpdatesOnStartup()) checkUpdatesSilently();
                        String prevCrash = SafetyGuard.consumeLastCrashReport(MainActivity.this);
                        if (prevCrash != null && prevCrash.length() > 0) {
                            showErrorDialog("Previous Session Crash", "Minevex Launcher caught an unexpected error in the last session.", prevCrash);
                        }
                    }
                }
            });
        }
    }

    /** Builds a tab page on first use and attaches it hidden; no-op if already built. */
    private void ensurePageBuilt(int tab) {
        if (tab < 0 || tab >= pages.length || pages[tab] != null || contentHost == null) return;
        View page;
        switch (tab) {
            case TAB_PROFILES: page = buildProfilesPage(); break;
            case TAB_VERSIONS: page = buildVersionsPage(); break;
            case TAB_MODS: page = buildModsPage(); break;
            case TAB_HUD: page = buildHudPage(); break;
            case TAB_OPTIMIZE: page = buildOptimizePage(); break;
            case TAB_ACCOUNTS: page = buildAccountsPage(); break;
            case TAB_SETTINGS: page = buildSettingsPage(); break;
            case TAB_UPDATES: page = buildUpdatesPage(); break;
            case TAB_IMPORT: page = buildImportHubPage(); break;
            default: return;
        }
        if (page == null) return;
        pages[tab] = page;
        page.setVisibility(View.GONE);
        contentHost.addView(page, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(UpdateNotificationService.EXTRA_OPEN_UPDATES, false)) {
            selectTab(TAB_UPDATES, true);
            checkUpdatesSilently();
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // The game switches the panel to its high-refresh display mode (sometimes a
        // different resolution). On return our window size/insets change, but the
        // programmatic UI keeps px sizes from create time — force a full relayout
        // instead of leaving a shrunken layout on a stale black surface.
        applyFullscreenMode();
        if (appOverlayRoot != null) {
            appOverlayRoot.requestLayout();
            appOverlayRoot.invalidate();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Return-from-game guarantees (the game runs in :game and votes for its
        // own high-refresh display mode; both effects must not stick here):
        // 1) our window carries no preferred-mode vote,
        // 2) the current tab page is actually visible (a GONE page over the
        //    black decor background is exactly the reported black screen),
        // 3) log the resulting sizes/mode so any recurrence is provable.
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            if (lp != null) {
                lp.preferredDisplayModeId = 0;
                lp.preferredRefreshRate = 0f;
                getWindow().setAttributes(lp);
            }
        } catch (Throwable ignored) {}
        try { getWindow().getDecorView().setVisibility(View.VISIBLE); } catch (Throwable ignored) {}
        if (currentTab >= 0 && currentTab < pages.length && pages[currentTab] != null
                && pages[currentTab].getVisibility() != View.VISIBLE) {
            pages[currentTab].setVisibility(View.VISIBLE);
        }
        try {
            int modeId = -1;
            if (Build.VERSION.SDK_INT >= 23 && getWindowManager() != null
                    && getWindowManager().getDefaultDisplay() != null
                    && getWindowManager().getDefaultDisplay().getMode() != null) {
                modeId = getWindowManager().getDefaultDisplay().getMode().getModeId();
            }
            LauncherLog.append(this, "RESUME", "root=" + (appOverlayRoot == null ? -1 : appOverlayRoot.getWidth())
                    + "x" + (appOverlayRoot == null ? -1 : appOverlayRoot.getHeight())
                    + " tab=" + currentTab + " pageVis=" + (currentTab >= 0 && currentTab < pages.length && pages[currentTab] != null
                            ? pages[currentTab].getVisibility() : -99)
                    + " displayModeId=" + modeId);
        } catch (Throwable ignored) {}
        // Returning from GameActivity (:game): re-assert window attrs and force a
        // relayout so a stale dark/black surface or old window size cannot stick.
        applyFullscreenMode();
        if (appOverlayRoot != null) {
            appOverlayRoot.requestLayout();
            appOverlayRoot.invalidate();
            appOverlayRoot.post(new Runnable() {
                @Override public void run() {
                    // Window size settles a frame later after a display-mode switch.
                    if (appOverlayRoot != null) {
                        appOverlayRoot.requestLayout();
                        appOverlayRoot.invalidate();
                    }
                    applyImmersiveFlags();
                }
            });
        }
        if (homeSkin3d != null && !isBusy) homeSkin3d.setAnimationPaused(false);
        // Some skins/Vendor layers set FLAG_SECURE globally, which makes screen recorders
        // and TikTok Live refuse to capture the launcher with a security message.
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE); } catch (Throwable ignored) {}
        if (pendingInstallApk != null && pendingInstallApk.exists()) {
            if (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls()) {
                File toInstall = pendingInstallApk;
                pendingInstallApk = null;
                try {
                    ApkUpdater.installViaPackageInstaller(this, toInstall);
                    toast("Installing Minevex Launcher update...");
                } catch (Exception e) {
                    showErrorDialog("Update Install Error", e.getMessage(), "");
                }
            }
        }
        checkPreviousGameCrash();
        if (!isGameSessionActive() && isCheckUpdatesOnStartup()
                && System.currentTimeMillis() - lastUpdateCheckMs > 60000L) {
            checkUpdatesSilently();
        }
    }

    @Override
    protected void onPause() {
        if (homeSkin3d != null) homeSkin3d.setAnimationPaused(true);
        super.onPause();
    }

    private void buildFloatingUpdateCard() {
        floatingUpdateCard = new LinearLayout(this);
        floatingUpdateCard.setOrientation(LinearLayout.VERTICAL);
        floatingUpdateCard.setBackground(UiKit.rounded(this, 0xFA111114, 0xFF27272A, 14));
        int pad = UiKit.dp(this, 13);
        floatingUpdateCard.setPadding(pad, UiKit.dp(this, 10), pad, UiKit.dp(this, 12));
        if (Build.VERSION.SDK_INT >= 21) {
            floatingUpdateCard.setElevation(UiKit.dp(this, 18));
        }
        floatingUpdateCard.setVisibility(View.GONE);

        // Signature top Minevex purple accent bar
        View accentLine = new View(this);
        accentLine.setBackground(UiKit.rounded(this, UiKit.ACCENT, 0, 2));
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(UiKit.dp(this, 42), UiKit.dp(this, 3));
        acLp.bottomMargin = UiKit.dp(this, 8);
        floatingUpdateCard.addView(accentLine, acLp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView updTag = makeText("UPDATE", 8.5f, 0xFFFFFFFF, true);
        updTag.setBackground(UiKit.rounded(this, UiKit.ACCENT, 0, 6));
        updTag.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 2), UiKit.dp(this, 6), UiKit.dp(this, 2));
        LinearLayout.LayoutParams utLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        utLp.rightMargin = UiKit.dp(this, 8);
        top.addView(updTag, utLp);

        floatUpdTitle = makeText("Update Available", 12.2f, 0xFFFAFAFA, true);
        top.addView(floatUpdTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeX = makeText("Later", 10f, 0xFFA1A1AA, true);
        closeX.setBackground(UiKit.rounded(this, 0xFF18181D, 0xFF27272A, 7));
        closeX.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 3), UiKit.dp(this, 8), UiKit.dp(this, 3));
        closeX.setOnClickListener(new DismissFloatingUpdateListener(this));
        top.addView(closeX);
        floatingUpdateCard.addView(top);

        floatUpdSub = makeText("A new signed Minevex Client APK is ready.", 10.5f, 0xFFA1A1AA, false);
        floatUpdSub.setMaxLines(2);
        floatUpdSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = UiKit.dp(this, 6);
        floatingUpdateCard.addView(floatUpdSub, sLp);

        floatUpdProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        floatUpdProgress.setMax(100);
        if (Build.VERSION.SDK_INT >= 21) {
            floatUpdProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(UiKit.ACCENT));
        }
        floatUpdProgress.setVisibility(View.GONE);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 6));
        pLp.topMargin = UiKit.dp(this, 8);
        floatingUpdateCard.addView(floatUpdProgress, pLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aLp.topMargin = UiKit.dp(this, 10);

        TextView detailsBtn = makeCompactButton("Changelog", false);
        detailsBtn.setOnClickListener(new OpenUpdatesTabListener(this));
        LinearLayout.LayoutParams dtLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dtLp.rightMargin = UiKit.dp(this, 6);
        actions.addView(detailsBtn, dtLp);

        floatUpdBtn = makeCompactButton("Update Now", true);
        floatUpdBtn.setOnClickListener(new StartApkUpdateListener(this));
        actions.addView(floatUpdBtn);
        floatingUpdateCard.addView(actions, aLp);

        FrameLayout.LayoutParams fLp = new FrameLayout.LayoutParams(UiKit.dp(this, 326), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        fLp.rightMargin = UiKit.dp(this, 14);
        fLp.bottomMargin = UiKit.dp(this, 14);
        appOverlayRoot.addView(floatingUpdateCard, fLp);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersiveFlags();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (engine != null) engine.shutdown();
    }

    private boolean isFullscreenEnabled() {
        if (store != null) return store.isFullscreenEnabled();
        return CrossProcessFlags.getBoolean(this, CrossProcessFlags.KEY_FULLSCREEN, true);
    }

    private void configureFullscreenWindow() {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        applyFullscreenMode();
    }

    /** Applies the current fullscreen preference without re-requesting window features. */
    private void applyFullscreenMode() {
        Window w = getWindow();
        boolean enabled = isFullscreenEnabled();
        if (Build.VERSION.SDK_INT >= 30) {
            try { w.setDecorFitsSystemWindows(false); } catch (Throwable ignored) {}
        }
        // Toggle the flag so WindowManager re-runs layout/frame assignment on
        // resume (a no-change setFlags can leave a stale black surface after
        // the game window's display/insets changes).
        w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        w.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        try {
            w.setStatusBarColor(0xFF000000);
            w.setNavigationBarColor(0xFF000000);
            w.getDecorView().setBackgroundColor(UiKit.BG_BASE);
        } catch (Throwable ignored) {}
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = enabled
                    ? (Build.VERSION.SDK_INT >= 30
                        ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES)
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER;
            w.setAttributes(lp);
        }
        applyImmersiveFlags();
    }

    @SuppressWarnings("deprecation")
    private void applyImmersiveFlags() {
        Window window = getWindow();
        if (window == null) return;
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                android.view.WindowInsetsController c = window.getInsetsController();
                if (c != null) {
                    c.hide(android.view.WindowInsets.Type.statusBars()
                            | android.view.WindowInsets.Type.navigationBars());
                    c.setSystemBarsBehavior(
                            android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                }
            } catch (Throwable ignored) {}
        }
        window.getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
        );
    }

    private void attachSideDocks(FrameLayout workspace) {
        railIndicator = new View(this);
        railIndicator.setVisibility(View.GONE);

        int dockW = UiKit.dp(this, 64);
        int itemH = UiKit.dp(this, 42);

        // LEFT VERTICAL TRANSLUCENT FROSTED GLASS DOCK (Primary Nav: Home, Versions, Mods, Accounts, Settings)
        LinearLayout leftDock = new LinearLayout(this);
        leftDock.setOrientation(LinearLayout.VERTICAL);
        leftDock.setGravity(Gravity.CENTER_HORIZONTAL);
        leftDock.setBackground(makeFrostedGlassDockBg());
        int dp4 = UiKit.dp(this, 4);
        leftDock.setPadding(dp4, dp4, dp4, dp4);

        // RIGHT VERTICAL TRANSLUCENT FROSTED GLASS DOCK (Tools: Import, HUD, Profiles, Skins — identical glass theme)
        LinearLayout rightDock = new LinearLayout(this);
        rightDock.setOrientation(LinearLayout.VERTICAL);
        rightDock.setGravity(Gravity.CENTER_HORIZONTAL);
        rightDock.setBackground(makeFrostedGlassDockBg());
        rightDock.setPadding(dp4, dp4, dp4, dp4);

        for (int i = 0; i < 8; i++) {
            boolean isPrimary = (i == TAB_HOME || i == TAB_VERSIONS || i == TAB_MODS || i == TAB_ACCOUNTS || i == TAB_SETTINGS);
            boolean isRightTool = (i == TAB_HUD || i == TAB_PROFILES);
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 3), UiKit.dp(this, 4), UiKit.dp(this, 3));
            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, itemH
            );
            itemLp.topMargin = UiKit.dp(this, 1);
            itemLp.bottomMargin = UiKit.dp(this, 1);
            item.setLayoutParams(itemLp);

            UiKit.VectorIconView icon = new UiKit.VectorIconView(this, NAV_ICONS[i], 0xF2FFFFFF);
            item.addView(icon, new LinearLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14)));

            TextView label = makeText(NAV_LABELS[i], 8.2f, 0xF2FFFFFF, true);
            label.setSingleLine(true);
            label.setShadowLayer(4f, 0f, 1.5f, 0xD0000000);
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            lblLp.topMargin = UiKit.dp(this, 2);
            item.addView(label, lblLp);

            UiKit.attachSpringTouch(item);
            item.setOnClickListener(new TabClickListener(this, i));

            navItems[i] = item;
            navIcons[i] = icon;
            navTexts[i] = label;
            if (isPrimary) {
                leftDock.addView(item);
            } else if (!isRightTool) {
                item.setVisibility(View.GONE);
            }
        }

        // Populate Right Vertical Dock in clean order: Import, HUD, Profiles, Skins
        rightDock.addView(makeSideToolTile("folder_input", "Import", itemH, new View.OnClickListener() {
            @Override public void onClick(View v) { showUnifiedImportHubDialog(); }
        }));
        if (navItems[TAB_HUD] != null) rightDock.addView(navItems[TAB_HUD]);
        if (navItems[TAB_PROFILES] != null) rightDock.addView(navItems[TAB_PROFILES]);
        rightDock.addView(makeSideToolTile("shirt", "Skins", itemH, new View.OnClickListener() {
            @Override public void onClick(View v) { showSkinStudioDialog(null); }
        }));

        // Keep Updates tile fields initialized (accessible via top-right circular icon button)
        navUpdatesTile = new LinearLayout(this);
        navUpdatesTile.setVisibility(View.GONE);
        navUpdatesIcon = new UiKit.VectorIconView(this, "refresh", 0xFFE4E4E7);
        updateDot = new View(this);
        updateDot.setBackground(UiKit.rounded(this, UiKit.GREEN, 0, 4));
        updateDot.setVisibility(View.GONE);
        navUpdatesText = makeText("v" + LauncherStore.APP_VERSION, 7.8f, 0xFFE4E4E7, true);

        FrameLayout.LayoutParams leftLp = new FrameLayout.LayoutParams(
            dockW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL
        );
        leftLp.leftMargin = UiKit.dp(this, 8);
        workspace.addView(leftDock, leftLp);

        FrameLayout.LayoutParams rightLp = new FrameLayout.LayoutParams(
            dockW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL
        );
        rightLp.rightMargin = UiKit.dp(this, 8);
        rightLp.bottomMargin = UiKit.dp(this, 24);
        workspace.addView(rightDock, rightLp);

        // Bottom-Right Primary CTA: Clean Minevex Purple PLAY button
        homePlayBtn = new LinearLayout(this);
        homePlayBtn.setOrientation(LinearLayout.HORIZONTAL);
        homePlayBtn.setGravity(Gravity.CENTER);
        GradientDrawable playPillBg = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[] { 0xFF8B5CF6, 0xFF7C3AED }
        );
        playPillBg.setCornerRadius(UiKit.dp(this, 16));
        playPillBg.setStroke(UiKit.HAIRLINE_PX, 0x33FFFFFF);
        homePlayBtn.setBackground(playPillBg);
        homePlayBtn.setElevation(0f);
        homePlayBtn.setPadding(UiKit.dp(this, 18), UiKit.dp(this, 0), UiKit.dp(this, 20), UiKit.dp(this, 0));
        UiKit.VectorIconView dpIc = new UiKit.VectorIconView(this, "play", 0xFFFFFFFF);
        LinearLayout.LayoutParams dpIcLp = new LinearLayout.LayoutParams(UiKit.dp(this, 12), UiKit.dp(this, 12));
        dpIcLp.rightMargin = UiKit.dp(this, 7);
        homePlayBtn.addView(dpIc, dpIcLp);
        homePlayLabel = makeText("PLAY", 12.0f, 0xFFFFFFFF, true);
        homePlayLabel.setSingleLine(true);
        homePlayLabel.setMaxLines(1);
        homePlayLabel.setEllipsize(TextUtils.TruncateAt.END);
        homePlayLabel.setLetterSpacing(0.10f);
        homePlayBtn.addView(homePlayLabel);
        UiKit.attachSpringTouch(homePlayBtn);
        homePlayBtn.setOnClickListener(new LaunchPlayClickListener(this, null));

        FrameLayout.LayoutParams playLp = new FrameLayout.LayoutParams(
            UiKit.dp(this, 146), UiKit.dp(this, 44), Gravity.END | Gravity.BOTTOM
        );
        playLp.rightMargin = UiKit.dp(this, 10);
        playLp.bottomMargin = UiKit.dp(this, 8);
        workspace.addView(homePlayBtn, playLp);
    }

    private GradientDrawable makeFrostedGlassDockBg() {
        GradientDrawable g = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { 0x6E2A221D, 0x7A181416, 0x82100E12 }
        );
        g.setCornerRadius(UiKit.dp(this, 18));
        g.setStroke(Math.max(1, UiKit.dp(this, 1)), 0x42FFFFFF);
        return g;
    }

    private LinearLayout makeSideToolTile(String iconName, String title, int heightPx, View.OnClickListener click) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 3), UiKit.dp(this, 4), UiKit.dp(this, 3));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, heightPx);
        lp.topMargin = UiKit.dp(this, 1);
        lp.bottomMargin = UiKit.dp(this, 1);
        tile.setLayoutParams(lp);
        UiKit.VectorIconView ic = new UiKit.VectorIconView(this, iconName, 0xF2FFFFFF);
        tile.addView(ic, new LinearLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14)));
        TextView lbl = makeText(title, 8.2f, 0xF2FFFFFF, true);
        lbl.setSingleLine(true);
        lbl.setShadowLayer(4f, 0f, 1.5f, 0xD0000000);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        tLp.topMargin = UiKit.dp(this, 2);
        tile.addView(lbl, tLp);
        UiKit.attachSpringTouch(tile);
        tile.setOnClickListener(click);
        return tile;
    }

    // ==================== APPROVED MINIMAL FLOATING TOP BAR ====================

    private View buildGlobalTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 4));
        bar.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 48)
        ));

        // Left: Combined Frosted-Obsidian Brand + Account Switcher Capsule
        final LinearLayout brandAccPill = new LinearLayout(this);
        brandAccPill.setOrientation(LinearLayout.HORIZONTAL);
        brandAccPill.setGravity(Gravity.CENTER_VERTICAL);
        brandAccPill.setBackground(UiKit.rounded(this, 0x940C0C10, 0x26FFFFFF, UiKit.RADIUS_PILL_DP));
        brandAccPill.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 5), UiKit.dp(this, 11), UiKit.dp(this, 5));

        LinearLayout brandGroup = new LinearLayout(this);
        brandGroup.setOrientation(LinearLayout.HORIZONTAL);
        brandGroup.setGravity(Gravity.CENTER_VERTICAL);
        ImageView bmLogo = new ImageView(this);
        bmLogo.setImageResource(R.drawable.minevex_logo);
        bmLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams bmLp = new LinearLayout.LayoutParams(UiKit.dp(this, 17), UiKit.dp(this, 17));
        bmLp.rightMargin = UiKit.dp(this, 6);
        brandGroup.addView(bmLogo, bmLp);
        TextView bmTxt = makeText("Minevex Client", 11.5f, 0xFFFFFFFF, true);
        bmTxt.setTypeface(UiKit.minevexFont(this, true));
        bmTxt.setLetterSpacing(0.06f);
        brandGroup.addView(bmTxt);
        brandGroup.setOnClickListener(new TabClickListener(this, TAB_HOME));
        brandAccPill.addView(brandGroup);

        View vDiv = new View(this);
        vDiv.setBackgroundColor(0x2BFFFFFF);
        LinearLayout.LayoutParams vdLp = new LinearLayout.LayoutParams(UiKit.dp(this, 1), UiKit.dp(this, 16));
        vdLp.leftMargin = UiKit.dp(this, 9);
        vdLp.rightMargin = UiKit.dp(this, 9);
        brandAccPill.addView(vDiv, vdLp);

        LinearLayout accGroup = new LinearLayout(this);
        accGroup.setOrientation(LinearLayout.HORIZONTAL);
        accGroup.setGravity(Gravity.CENTER_VERTICAL);
        UiKit.attachSpringTouch(accGroup);
        accGroup.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAccountDropdownPopup(brandAccPill); }
        });

        homeAccountHead = new ImageView(this);
        homeAccountHead.setAdjustViewBounds(true);
        homeAccountHead.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, 0x33FFFFFF, 6));
        homeAccountHead.setClipToOutline(true);
        accGroup.addView(homeAccountHead, new LinearLayout.LayoutParams(UiKit.dp(this, 19), UiKit.dp(this, 19)));

        homeAccountName = makeText(store.getUsername(), 10.8f, UiKit.TEXT, true);
        homeAccountName.setMaxLines(1);
        homeAccountName.setEllipsize(TextUtils.TruncateAt.END);
        homeAccountName.setMaxWidth(UiKit.dp(this, 108));
        LinearLayout.LayoutParams accNameLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        accNameLp.leftMargin = UiKit.dp(this, 6);
        accGroup.addView(homeAccountName, accNameLp);

        homeAccountTypeBadge = makeText("Offline", 8.2f, 0xFFD4D4D8, true);
        homeAccountTypeBadge.setBackground(UiKit.rounded(this, 0x1AFFFFFF, 0x22FFFFFF, 999));
        homeAccountTypeBadge.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 1), UiKit.dp(this, 6), UiKit.dp(this, 1));
        LinearLayout.LayoutParams offLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        offLp.leftMargin = UiKit.dp(this, 6);
        accGroup.addView(homeAccountTypeBadge, offLp);

        MobilePcPages.ChevronIconView accChev = new MobilePcPages.ChevronIconView(this, false);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(UiKit.dp(this, 11), UiKit.dp(this, 11));
        chLp.leftMargin = UiKit.dp(this, 5);
        accGroup.addView(accChev, chLp);

        brandAccPill.addView(accGroup);
        bar.addView(brandAccPill);

        // Discord join pill in the TOP BAR, right beside the account capsule
        // (moved out of the Home hero stage where it floated over the scene).
        LinearLayout discordPill = new LinearLayout(this);
        discordPill.setOrientation(LinearLayout.HORIZONTAL);
        discordPill.setGravity(Gravity.CENTER_VERTICAL);
        discordPill.setBackground(UiKit.rounded(this, 0xFF5865F2, 0xFF5865F2, 999));
        discordPill.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 5), UiKit.dp(this, 13), UiKit.dp(this, 5));
        ImageView discordIc = new ImageView(this);
        discordIc.setImageResource(R.drawable.ic_discord);
        LinearLayout.LayoutParams diLp = new LinearLayout.LayoutParams(UiKit.dp(this, 16), UiKit.dp(this, 16));
        diLp.rightMargin = UiKit.dp(this, 6);
        discordPill.addView(discordIc, diLp);
        discordPill.addView(makeText("Join Discord", 10.5f, 0xFFFFFFFF, true));
        UiKit.attachSpringTouch(discordPill);
        discordPill.setOnClickListener(new OpenDiscordClickListener(this));
        LinearLayout.LayoutParams discBarLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        discBarLp.leftMargin = UiKit.dp(this, 8);
        bar.addView(discordPill, discBarLp);

        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        // Right: Unified Compact Frosted-Obsidian Tools Capsule (Rec + Icon-Only Quick Tools)
        LinearLayout toolsPill = new LinearLayout(this);
        toolsPill.setOrientation(LinearLayout.HORIZONTAL);
        toolsPill.setGravity(Gravity.CENTER_VERTICAL);
        toolsPill.setBackground(UiKit.rounded(this, 0x940C0C10, 0x26FFFFFF, UiKit.RADIUS_PILL_DP));
        toolsPill.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 3), UiKit.dp(this, 5), UiKit.dp(this, 3));

        topRecPill = new LinearLayout(this);
        topRecPill.setOrientation(LinearLayout.HORIZONTAL);
        topRecPill.setGravity(Gravity.CENTER_VERTICAL);
        topRecPill.setBackground(UiKit.rounded(this, 0x14FFFFFF, 0, 999));
        topRecPill.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 8), UiKit.dp(this, 4));
        UiKit.attachSpringTouch(topRecPill);
        topRecIcon = new UiKit.VectorIconView(this, "video", 0xFFFB7185);
        LinearLayout.LayoutParams riLp = new LinearLayout.LayoutParams(UiKit.dp(this, 11), UiKit.dp(this, 11));
        riLp.rightMargin = UiKit.dp(this, 4);
        topRecPill.addView(topRecIcon, riLp);
        topRecLabel = makeText("Rec", 9.5f, 0xFFF4F4F5, true);
        topRecPill.addView(topRecLabel);
        topRecPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMobileScreenRecording(); }
        });
        topRecPill.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                showMobileRecorderSettingsDialog();
                return true;
            }
        });
        LinearLayout.LayoutParams recLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        recLp.rightMargin = UiKit.dp(this, 3);
        toolsPill.addView(topRecPill, recLp);

        topRecPauseBtn = makeText("Pause", 9.2f, 0xFFFDE68A, true);
        topRecPauseBtn.setBackground(UiKit.rounded(this, 0x33F59E0B, 0x88F59E0B, 999));
        topRecPauseBtn.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 4), UiKit.dp(this, 7), UiKit.dp(this, 4));
        topRecPauseBtn.setVisibility(View.GONE);
        topRecPauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent pi = new Intent(MainActivity.this, ScreenRecorderService.class);
                pi.setAction(ScreenRecorderService.ACTION_PAUSE_TOGGLE);
                startService(pi);
                recHandler.postDelayed(recUiTicker, 150L);
            }
        });
        toolsPill.addView(topRecPauseBtn);

        topRecStopBtn = makeText("Stop", 9.2f, 0xFFFFFFFF, true);
        topRecStopBtn.setBackground(UiKit.rounded(this, 0xFFE11D48, 0, 999));
        topRecStopBtn.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 4), UiKit.dp(this, 7), UiKit.dp(this, 4));
        topRecStopBtn.setVisibility(View.GONE);
        topRecStopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stopMobileScreenRecording(); }
        });
        toolsPill.addView(topRecStopBtn);

        final String[] toolIcons = new String[] { "cosmetics_blocked", "terminal", "refresh" };
        final View.OnClickListener[] toolActions = new View.OnClickListener[] {
            new View.OnClickListener() { @Override public void onClick(View v) { toast("Cosmetics Store — Coming Soon!"); } },
            new OpenDebugConsoleClickListener(this),
            new TabClickListener(this, TAB_UPDATES),
        };
        for (int ti = 0; ti < toolIcons.length; ti++) {
            FrameLayout icBtn = new FrameLayout(this);
            UiKit.VectorIconView ic = new UiKit.VectorIconView(this, toolIcons[ti], 0xFFE4E4E7);
            icBtn.addView(ic, new FrameLayout.LayoutParams(UiKit.dp(this, 13), UiKit.dp(this, 13), Gravity.CENTER));
            UiKit.attachSpringTouch(icBtn);
            icBtn.setOnClickListener(toolActions[ti]);
            toolsPill.addView(icBtn, new LinearLayout.LayoutParams(UiKit.dp(this, 27), UiKit.dp(this, 27)));
        }
        bar.addView(toolsPill);

        return bar;
    }

    /** Crisp vector logo badge for Microsoft, Ely.by, and Offline Mode (replaces plain status dots). */
    private View buildProviderLogoView(final String type, int sizeDp) {
        int px = UiKit.dp(this, sizeDp);
        View v = new View(this) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c) {
                float w = getWidth(), h = getHeight();
                if ("microsoft".equals(type)) {
                    float gap = Math.max(1f, w * 0.08f);
                    float sq = (w - gap) * 0.5f;
                    p.setStyle(android.graphics.Paint.Style.FILL);
                    p.setColor(0xFFF25022); c.drawRect(0, 0, sq, sq, p);
                    p.setColor(0xFF7FBA00); c.drawRect(sq + gap, 0, w, sq, p);
                    p.setColor(0xFF00A4EF); c.drawRect(0, sq + gap, sq, h, p);
                    p.setColor(0xFFFFB900); c.drawRect(sq + gap, sq + gap, w, h, p);
                } else if ("elyby".equals(type)) {
                    p.setStyle(android.graphics.Paint.Style.FILL);
                    p.setColor(0xFF26B968);
                    c.drawRoundRect(new android.graphics.RectF(0, 0, w, h), w * 0.24f, h * 0.24f, p);
                    p.setColor(0xFFFFFFFF);
                    float l = w * 0.28f, r = w * 0.76f, t = h * 0.22f, b = h * 0.78f, th = h * 0.13f;
                    c.drawRect(l, t, l + w * 0.16f, b, p);
                    c.drawRect(l, t, r, t + th, p);
                    c.drawRect(l, (t + b - th) * 0.5f, r - w * 0.06f, (t + b + th) * 0.5f, p);
                    c.drawRect(l, b - th, r, b, p);
                } else {
                    // Offline Mode Wi-Fi Off vector emblem
                    p.setStyle(android.graphics.Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1.5f, w * 0.12f));
                    p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                    p.setColor(0xFFA1A1AA);
                    c.drawArc(new android.graphics.RectF(w * 0.18f, h * 0.42f, w * 0.82f, h * 1.05f), 225, 90, false, p);
                    c.drawLine(w * 0.14f, h * 0.14f, w * 0.86f, h * 0.86f, p);
                    p.setStyle(android.graphics.Paint.Style.FILL);
                    c.drawCircle(w * 0.5f, h * 0.82f, w * 0.09f, p);
                }
            }
        };
        v.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        return v;
    }

    /** Anchored frosted-obsidian Account Switcher Dropdown (matching approved preview with Microsoft, Ely.by, Offline logos). */
    private void showAccountDropdownPopup(View anchor) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiKit.rounded(this, 0xEA0E0E12, 0x2BFFFFFF, 16));
        box.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 9), UiKit.dp(this, 9), UiKit.dp(this, 9));

        final android.widget.PopupWindow popup = new android.widget.PopupWindow(
            box, UiKit.dp(this, 272), ViewGroup.LayoutParams.WRAP_CONTENT, true
        );
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
        popup.setOutsideTouchable(true);
        popup.setElevation(UiKit.dp(this, 16));

        TextView hdr = makeText("SWITCH ACCOUNT", 8.5f, 0xFF71717A, true);
        hdr.setLetterSpacing(0.14f);
        hdr.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 2), UiKit.dp(this, 6), UiKit.dp(this, 6));
        box.addView(hdr);

        List<LauncherStore.Account> all = store.getAccounts();
        LauncherStore.Account active = store.getActiveAccount();
        for (int i = 0; i < all.size(); i++) {
            final LauncherStore.Account acc = all.get(i);
            boolean isCur = active != null && acc.id.equals(active.id);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 7), UiKit.dp(this, 8), UiKit.dp(this, 7));
            if (isCur) row.setBackground(UiKit.rounded(this, 0x18FFFFFF, 0x22FFFFFF, 11));
            UiKit.attachSpringTouch(row);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    store.setActiveAccount(acc.id);
                    refreshHomeState();
                    popup.dismiss();
                }
            });

            ImageView av = new ImageView(this);
            av.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, 0x26FFFFFF, 7));
            av.setClipToOutline(true);
            engine.loadSkinHead(acc.username, av);
            LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(UiKit.dp(this, 26), UiKit.dp(this, 26));
            avLp.rightMargin = UiKit.dp(this, 9);
            row.addView(av, avLp);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.addView(makeText(acc.username, 11.2f, UiKit.TEXT, true));
            LinearLayout typeRow = new LinearLayout(this);
            typeRow.setOrientation(LinearLayout.HORIZONTAL);
            typeRow.setGravity(Gravity.CENTER_VERTICAL);
            View logo = buildProviderLogoView(acc.type, 10);
            LinearLayout.LayoutParams lgLp = new LinearLayout.LayoutParams(UiKit.dp(this, 10), UiKit.dp(this, 10));
            lgLp.rightMargin = UiKit.dp(this, 5);
            typeRow.addView(logo, lgLp);
            String tLabel = "microsoft".equals(acc.type) ? "Microsoft" : "elyby".equals(acc.type) ? "Ely.by" : "Offline Mode";
            typeRow.addView(makeText(tLabel, 9.2f, 0xFFA1A1AA, false));
            info.addView(typeRow);
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (isCur) {
                FrameLayout chk = new FrameLayout(this);
                chk.setBackground(UiKit.rounded(this, 0x3D8B5CF6, 0x88A78BFA, 999));
                chk.addView(new UiKit.VectorIconView(this, "check", 0xFFE9D5FF),
                    new FrameLayout.LayoutParams(UiKit.dp(this, 10), UiKit.dp(this, 10), Gravity.CENTER));
                row.addView(chk, new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18)));
            }
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = UiKit.dp(this, 3);
            box.addView(row, rLp);
        }

        View sep = new View(this);
        sep.setBackgroundColor(0x1AFFFFFF);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 1));
        sepLp.topMargin = UiKit.dp(this, 4);
        sepLp.bottomMargin = UiKit.dp(this, 6);
        box.addView(sep, sepLp);

        // Add Account primary row with Microsoft + Ely.by + Offline logos
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        addRow.setBackground(UiKit.rounded(this, 0x288B5CF6, 0x558B5CF6, 10));
        addRow.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 7), UiKit.dp(this, 9), UiKit.dp(this, 7));
        UiKit.attachSpringTouch(addRow);
        addRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { popup.dismiss(); selectTab(TAB_ACCOUNTS, true); }
        });
        UiKit.VectorIconView addIc = new UiKit.VectorIconView(this, "plus", 0xFFC4B5FD);
        LinearLayout.LayoutParams aiLp = new LinearLayout.LayoutParams(UiKit.dp(this, 12), UiKit.dp(this, 12));
        aiLp.rightMargin = UiKit.dp(this, 8);
        addRow.addView(addIc, aiLp);
        addRow.addView(makeText("Add Account", 10.8f, 0xFFF5F3FF, true),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String[] provs = new String[] { "microsoft", "elyby", "offline" };
        for (int pi = 0; pi < provs.length; pi++) {
            View pl = buildProviderLogoView(provs[pi], 11);
            LinearLayout.LayoutParams plLp = new LinearLayout.LayoutParams(UiKit.dp(this, 11), UiKit.dp(this, 11));
            if (pi > 0) plLp.leftMargin = UiKit.dp(this, 5);
            addRow.addView(pl, plLp);
        }
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arLp.bottomMargin = UiKit.dp(this, 3);
        box.addView(addRow, arLp);

        // Customize 3D Skin
        LinearLayout skRow = new LinearLayout(this);
        skRow.setOrientation(LinearLayout.HORIZONTAL);
        skRow.setGravity(Gravity.CENTER_VERTICAL);
        skRow.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 7), UiKit.dp(this, 9), UiKit.dp(this, 7));
        UiKit.attachSpringTouch(skRow);
        skRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { popup.dismiss(); showSkinStudioDialog(null); }
        });
        UiKit.VectorIconView skIc = new UiKit.VectorIconView(this, "user", 0xFFA1A1AA);
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(UiKit.dp(this, 12), UiKit.dp(this, 12));
        siLp.rightMargin = UiKit.dp(this, 8);
        skRow.addView(skIc, siLp);
        skRow.addView(makeText("Customize 3D Skin", 10.8f, 0xFFE4E4E7, true));
        box.addView(skRow);

        // Manage Accounts
        LinearLayout mgRow = new LinearLayout(this);
        mgRow.setOrientation(LinearLayout.HORIZONTAL);
        mgRow.setGravity(Gravity.CENTER_VERTICAL);
        mgRow.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 7), UiKit.dp(this, 9), UiKit.dp(this, 7));
        UiKit.attachSpringTouch(mgRow);
        mgRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { popup.dismiss(); selectTab(TAB_ACCOUNTS, true); }
        });
        UiKit.VectorIconView mgIc = new UiKit.VectorIconView(this, "sliders", 0xFFA1A1AA);
        LinearLayout.LayoutParams miLp = new LinearLayout.LayoutParams(UiKit.dp(this, 12), UiKit.dp(this, 12));
        miLp.rightMargin = UiKit.dp(this, 8);
        mgRow.addView(mgIc, miLp);
        mgRow.addView(makeText("Manage Accounts", 10.8f, 0xFFE4E4E7, true));
        box.addView(mgRow);

        popup.showAsDropDown(anchor, UiKit.dp(this, 48), UiKit.dp(this, 6));
    }

    /** Anchored frosted-obsidian Home Profile Switcher Dropdown (matching PC HomePage.tsx). */
    private void showHomeProfileDropdownPopup(View anchor) {
        if (anchor == null) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiKit.rounded(this, 0xF5111114, 0x2EFFFFFF, 16));
        int p = UiKit.dp(this, 8);
        box.setPadding(p, p, p, p);

        final android.widget.PopupWindow popup = new android.widget.PopupWindow(
            box,
            UiKit.dp(this, 268),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        );
        popup.setOutsideTouchable(true);
        popup.setTouchable(true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
        if (Build.VERSION.SDK_INT >= 21) popup.setElevation(UiKit.dp(this, 20));

        TextView hdr = makeText("SWITCH PROFILE", 9.5f, 0xFF71717A, true);
        hdr.setLetterSpacing(0.10f);
        hdr.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 2), UiKit.dp(this, 8), UiKit.dp(this, 6));
        box.addView(hdr);

        ScrollView listScroll = new ScrollView(this);
        LinearLayout listCol = new LinearLayout(this);
        listCol.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(listCol);

        final LauncherStore.Profile active = store.getActiveProfile();
        List<LauncherStore.Profile> all = store.getProfiles();
        for (int i = 0; i < all.size(); i++) {
            final LauncherStore.Profile prof = all.get(i);
            final boolean supported = LauncherStore.isSupportedMcVersion(prof.mcVersion);
            final boolean isCurr = active != null && prof.id.equals(active.id);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 8), UiKit.dp(this, 10), UiKit.dp(this, 8));
            row.setBackground(UiKit.rounded(this, isCurr ? 0x22FFFFFF : 0x00000000, isCurr ? 0x33FFFFFF : 0x00000000, 10));
            if (!supported) row.setAlpha(0.45f);
            UiKit.attachSpringTouch(row);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!supported) {
                        toast("MC " + prof.mcVersion + " is disabled. Supported: 1.21.1, 1.21.11 and 26.3.");
                        return;
                    }
                    popup.dismiss();
                    store.setActiveProfile(prof.id);
                    refreshHomeState();
                    toast("Switched to " + prof.name + " (" + prof.mcVersion + ")");
                }
            });

            MinecraftIcons.BlockIconView ic = new MinecraftIcons.BlockIconView(this, prof.icon != null ? prof.icon : "sword");
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18));
            icLp.rightMargin = UiKit.dp(this, 9);
            row.addView(ic, icLp);

            TextView nameTv = makeText(prof.name, 11.5f, isCurr ? 0xFFFFFFFF : 0xFFD4D4D8, isCurr);
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(nameTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView verTv = makeText(prof.mcVersion, 10f, isCurr ? 0xFFC4B5FD : 0xFFA1A1AA, true);
            verTv.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vLp.leftMargin = UiKit.dp(this, 8);
            row.addView(verTv, vLp);

            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = UiKit.dp(this, 2);
            listCol.addView(row, rLp);
        }

        int maxListH = UiKit.dp(this, 172);
        listCol.measure(
            View.MeasureSpec.makeMeasureSpec(UiKit.dp(this, 252), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int listH = Math.min(maxListH, Math.max(UiKit.dp(this, 40), listCol.getMeasuredHeight()));
        box.addView(listScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, listH));

        View sep = new View(this);
        sep.setBackgroundColor(0x1EFFFFFF);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 1));
        sLp.topMargin = UiKit.dp(this, 4);
        sLp.bottomMargin = UiKit.dp(this, 4);
        box.addView(sep, sLp);

        LinearLayout manageRow = new LinearLayout(this);
        manageRow.setOrientation(LinearLayout.HORIZONTAL);
        manageRow.setGravity(Gravity.CENTER_VERTICAL);
        manageRow.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        UiKit.attachSpringTouch(manageRow);
        manageRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                popup.dismiss();
                selectTab(TAB_PROFILES, true);
            }
        });
        UiKit.VectorIconView slIc = new UiKit.VectorIconView(this, "sliders", 0xFFA1A1AA);
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(UiKit.dp(this, 12), UiKit.dp(this, 12));
        slLp.rightMargin = UiKit.dp(this, 8);
        manageRow.addView(slIc, slLp);
        manageRow.addView(makeText("Manage Profiles & Versions", 10.8f, 0xFFE4E4E7, true));
        box.addView(manageRow);

        box.measure(
            View.MeasureSpec.makeMeasureSpec(UiKit.dp(this, 268), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int[] loc = new int[2];
        anchor.getLocationInWindow(loc);
        int popH = box.getMeasuredHeight();
        int popY = Math.max(UiKit.dp(this, 12), loc[1] - popH - UiKit.dp(this, 8));
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, Math.max(UiKit.dp(this, 12), loc[0]), popY);
    }

    // ==================== PAGE 0: APPROVED CLEAN WINDOW HOME ====================

    private View buildHomePage() {
        FrameLayout stage = new FrameLayout(this);
        stage.setClipChildren(false);
        stage.setClipToPadding(false);

        // Grounded 3D Player Character standing BIG and firmly planted on the wooden bedroom floor
        // beside the lower-left hero. Always compute landscape dimensions so cold-start portrait
        // metrics never shrink the title or cause hit-rect overlap on longer names like "Minevex 1.21.1".
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenW = Math.max(dm.widthPixels, dm.heightPixels);
        int screenH = Math.min(dm.widthPixels, dm.heightPixels);
        int skinH = Math.max(UiKit.dp(this, 185), Math.min(UiKit.dp(this, 246), Math.round(screenH * 0.54f)));
        int skinW = Math.max(UiKit.dp(this, 160), Math.round(skinH * 0.78f));

        // Clean side-by-side bottom hero row: left focal column (weight=1) NEVER overlaps skinStage
        // and NEVER clips switchBtn/editBtn touch bounds for any profile name length (1.21.1, 1.21.11, 26.3).
        LinearLayout bottomHeroRow = new LinearLayout(this);
        bottomHeroRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomHeroRow.setGravity(Gravity.BOTTOM);
        bottomHeroRow.setClipChildren(false);
        bottomHeroRow.setClipToPadding(false);
        stage.addView(bottomHeroRow, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ));

        // (Discord pill now lives in the global top bar beside the account capsule.)

        // Ultra-Clean Lower-Left Hero (padded right of the left glass dock so profile title is never covered)
        LinearLayout focal = new LinearLayout(this);
        focal.setOrientation(LinearLayout.VERTICAL);
        focal.setGravity(Gravity.START | Gravity.BOTTOM);
        focal.setClipChildren(false);
        focal.setClipToPadding(false);
        focal.setPadding(UiKit.dp(this, 80), 0, UiKit.dp(this, 12), UiKit.dp(this, 10));
        LinearLayout.LayoutParams focalLp = new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        );
        bottomHeroRow.addView(focal, focalLp);

        final LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setClipChildren(false);
        titleRow.setClipToPadding(false);

        homeDockProfileName = makeText(store.getActiveProfile().name, 22.5f, 0xFFFFFFFF, true);
        homeDockProfileName.setSingleLine(true);
        homeDockProfileName.setMaxLines(1);
        homeDockProfileName.setEllipsize(TextUtils.TruncateAt.END);
        homeDockProfileName.setMaxWidth(Math.min(UiKit.dp(this, 240), Math.round(screenW * 0.36f)));
        homeDockProfileName.setShadowLayer(12f, 0f, 3f, 0xAA000000);
        homeDockProfileName.setClickable(true);
        homeDockProfileName.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showHomeProfileDropdownPopup(titleRow); }
        });
        titleRow.addView(homeDockProfileName, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        FrameLayout switchBtn = new FrameLayout(this);
        switchBtn.setBackground(UiKit.rounded(this, 0xA80C0C10, 0x33FFFFFF, 999));
        MobilePcPages.ChevronIconView chev = new MobilePcPages.ChevronIconView(this, false);
        switchBtn.addView(chev, new FrameLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14), Gravity.CENTER));
        UiKit.attachSpringTouch(switchBtn);
        switchBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showHomeProfileDropdownPopup(titleRow); }
        });
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36));
        swLp.leftMargin = UiKit.dp(this, 10);
        titleRow.addView(switchBtn, swLp);

        FrameLayout editBtn = new FrameLayout(this);
        editBtn.setBackground(UiKit.rounded(this, 0xA80C0C10, 0x33FFFFFF, 999));
        UiKit.VectorIconView editIc = new UiKit.VectorIconView(this, "sliders", 0xFFF4F4F5);
        editBtn.addView(editIc, new FrameLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14), Gravity.CENTER));
        UiKit.attachSpringTouch(editBtn);
        editBtn.setOnClickListener(new TabClickListener(this, TAB_PROFILES));
        LinearLayout.LayoutParams edLp = new LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36));
        edLp.leftMargin = UiKit.dp(this, 8);
        titleRow.addView(editBtn, edLp);
        focal.addView(titleRow, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout skinStage = new LinearLayout(this);
        skinStage.setOrientation(LinearLayout.VERTICAL);
        skinStage.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        skinStage.setClipChildren(false);

        homeHeroBadgeName = makeText(store.getUsername(), 10.5f, 0xFFFFFFFF, true);
        homeHeroBadgeName.setBackground(UiKit.rounded(this, 0x8A09090B, 0x22FFFFFF, 7));
        homeHeroBadgeName.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 2), UiKit.dp(this, 9), UiKit.dp(this, 2));
        homeHeroBadgeName.setShadowLayer(4f, 0f, 1f, 0xCC000000);
        LinearLayout.LayoutParams ignLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        ignLp.bottomMargin = -UiKit.dp(this, 10);
        skinStage.addView(homeHeroBadgeName, ignLp);

        homeSkin3d = new SkinViewer3DView(this);
        homeSkin3d.setSpringBackToWindow(true);
        homeSkin3d.setUsername(store.getUsername());
        skinStage.addView(homeSkin3d, new LinearLayout.LayoutParams(skinW, skinH));

        LinearLayout.LayoutParams skinLp = new LinearLayout.LayoutParams(
            skinW + UiKit.dp(this, 12), ViewGroup.LayoutParams.WRAP_CONTENT
        );
        skinLp.rightMargin = Math.max(UiKit.dp(this, 44), Math.round(screenW * 0.12f));
        skinLp.bottomMargin = -UiKit.dp(this, 8);
        bottomHeroRow.addView(skinStage, skinLp);

        // Clean Neutral Metadata Row: 26.3 | [Fabric] | Java 25 (Fabric is neutral frosted gray/white, NOT purple!)
        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrLp.topMargin = UiKit.dp(this, 6);

        homeHeroVerText = makeText("26.3", 11.5f, 0xE6FAFAFA, true);
        homeHeroVerText.setShadowLayer(6f, 0f, 1f, 0xAA000000);
        metaRow.addView(homeHeroVerText);

        TextView sep1 = makeText("  |  ", 11f, 0x55FFFFFF, false);
        metaRow.addView(sep1);

        homeHeroLoaderPill = makeText("Fabric", 10.5f, 0xFFFFFFFF, true);
        homeHeroLoaderPill.setBackground(UiKit.rounded(this, 0x24FFFFFF, 0x38FFFFFF, 6));
        homeHeroLoaderPill.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 2), UiKit.dp(this, 8), UiKit.dp(this, 2));
        metaRow.addView(homeHeroLoaderPill);

        TextView sep2 = makeText("  |  ", 11f, 0x55FFFFFF, false);
        metaRow.addView(sep2);

        homeHeroJavaText = makeText("Java 25", 11.5f, 0xE6FAFAFA, true);
        homeHeroJavaText.setShadowLayer(6f, 0f, 1f, 0xAA000000);
        metaRow.addView(homeHeroJavaText);
        focal.addView(metaRow, mrLp);

        // Optional Runtime Notice Pill (only visible when Java runtime is missing)
        homeRuntimeNoticePill = makeText("", 9f, 0xFFFDE68A, true);
        homeRuntimeNoticePill.setBackground(UiKit.rounded(this, 0xCC271B09, 0x88F59E0B, 999));
        homeRuntimeNoticePill.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 3), UiKit.dp(this, 10), UiKit.dp(this, 3));
        homeRuntimeNoticePill.setVisibility(View.GONE);
        homeRuntimeNoticePill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                LauncherStore.Profile ap = store.getActiveProfile();
                int req = "26.3".equals(ap != null ? ap.mcVersion : "1.21.11") ? 25 : 21;
                manualInstallJre(req, null);
            }
        });
        LinearLayout.LayoutParams rnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rnLp.topMargin = UiKit.dp(this, 6);
        focal.addView(homeRuntimeNoticePill, rnLp);

        // Launch Progress Strip — hidden when idle so Home stays 100% clean (only appears while launching!)
        homeProgressWrap = new LinearLayout(this);
        homeProgressWrap.setOrientation(LinearLayout.VERTICAL);
        homeProgressWrap.setVisibility(View.GONE);
        homeProgressText = makeText("", 9.5f, 0xFFE4E4E7, false);
        homeProgressWrap.addView(homeProgressText, new LinearLayout.LayoutParams(UiKit.dp(this, 240), ViewGroup.LayoutParams.WRAP_CONTENT));
        homeProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        homeProgressBar.setMax(100);
        homeProgressBar.setProgress(0);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(UiKit.dp(this, 240), UiKit.dp(this, 4));
        pbLp.topMargin = UiKit.dp(this, 3);
        homeProgressWrap.addView(homeProgressBar, pbLp);
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pwLp.topMargin = UiKit.dp(this, 6);
        focal.addView(homeProgressWrap, pwLp);

        // Detached legacy references kept non-null for existing callbacks
        homeHeroTargetPill = makeText("", 9.5f, 0xFFD4D4D8, true);
        homeLaunchSub = makeText("", 9.5f, UiKit.MUTED, false);
        homeHeroAvatar = new ImageView(this);
        homeVersionNoticePill = makeText("", 8.5f, UiKit.GREEN, true);
        homeServerIcon = new ImageView(this);
        homeServerPlayersBadge = makeText("", 9f, UiKit.GREEN, true);
        homeDockVersionBadge = makeText("Up to date", 8.5f, UiKit.GREEN, true);
        homeDockProfileIcon = new MinecraftIcons.BlockIconView(this, "sword");
        homeDockProfileMeta = makeText("", 9.5f, UiKit.MUTED, false);
        homeProfilesStrip = new LinearLayout(this);

        return stage;
    }

    // ==================== PAGE 1: PROFILES (FULL PC PLAYPAGE.TSX) ====================

    private View buildProfilesPage() {
        profilesPageHost = new FrameLayout(this);
        return profilesPageHost;
    }

    // ==================== PAGE 2: APPROVED VERSIONS PAGE (BOX CARDS + COMPACT HEADER) ====================

    private View buildVersionsPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        // Compact 1-Line Header (Versions + Import .zip + New Profile + Refresh)
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hLp.bottomMargin = UiKit.dp(this, 8);

        head.addView(makeText("Versions", 19f, 0xFFFFFFFF, true));
        versionsStatusText = makeText("", 9.5f, UiKit.MUTED, false);
        versionsStatusText.setVisibility(View.GONE);
        head.addView(versionsStatusText);
        head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        TextView impBtn = makeCompactButton("Import .zip", false);
        impBtn.setBackground(UiKit.rounded(this, 0xCC18181B, 0x22FFFFFF, 10));
        impBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6));
        impBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showUnifiedImportHubDialog(); }
        });
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ibLp.rightMargin = UiKit.dp(this, 6);
        head.addView(impBtn, ibLp);

        TextView newProfBtn = makeCompactButton("+ New Profile", false);
        newProfBtn.setBackground(UiKit.rounded(this, 0xCC18181B, 0x22FFFFFF, 10));
        newProfBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6));
        newProfBtn.setOnClickListener(new TabClickListener(this, TAB_PROFILES));
        LinearLayout.LayoutParams npLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        npLp.rightMargin = UiKit.dp(this, 6);
        head.addView(newProfBtn, npLp);

        TextView reloadBtn = makeCompactButton("Refresh", false);
        reloadBtn.setBackground(UiKit.rounded(this, 0xCC18181B, 0x22FFFFFF, 10));
        reloadBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6));
        reloadBtn.setOnClickListener(new RefreshVersionsClickListener(this));
        head.addView(reloadBtn);
        page.addView(head, hLp);

        // Keep hidden container so any legacy refresh calls remain null-safe
        profilesListContainer = new LinearLayout(this);
        profilesListContainer.setOrientation(LinearLayout.VERTICAL);

        ScrollView verScroll = new ScrollView(this);
        versionsListContainer = new LinearLayout(this);
        versionsListContainer.setOrientation(LinearLayout.VERTICAL);
        verScroll.addView(versionsListContainer);
        page.addView(verScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        return page;
    }

    // ==================== PAGE 3: APPROVED ULTRA-COMPACT MODS PAGE (80%+ CARD VIEWPORT!) ====================

    private View buildModsPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        // SINGLE COMPACT 38dp TOOLBAR ROW (Browse | Installed | Packs | Textures | Shaders + Inline Search + Stack + Import)
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        tbLp.bottomMargin = UiKit.dp(this, 7);

        LinearLayout typeSeg = new LinearLayout(this);
        typeSeg.setOrientation(LinearLayout.HORIZONTAL);
        typeSeg.setBackground(UiKit.rounded(this, 0xE0111114, 0x1CFFFFFF, 11));
        int sp = UiKit.dp(this, 3);
        typeSeg.setPadding(sp, sp, sp, sp);

        modsTabBrowseBtn = makeText("Browse", 9.5f, UiKit.MUTED, true);
        modsTabBrowseBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 5), UiKit.dp(this, 8), UiKit.dp(this, 5));
        modsTabBrowseBtn.setOnClickListener(new SwitchModsBrowseListener(this));
        typeSeg.addView(modsTabBrowseBtn);

        modsTabInstalledBtn = makeText("Installed", 9.5f, UiKit.TEXT, true);
        modsTabInstalledBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 5), UiKit.dp(this, 8), UiKit.dp(this, 5));
        modsTabInstalledBtn.setOnClickListener(new SwitchModsInstalledListener(this));
        typeSeg.addView(modsTabInstalledBtn);

        modsTabPacksBtn = makeText("Packs", 9.5f, UiKit.MUTED, true);
        modsTabPacksBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 5), UiKit.dp(this, 8), UiKit.dp(this, 5));
        modsTabPacksBtn.setOnClickListener(new SwitchModsKindListener(this, MODS_PACKS));
        typeSeg.addView(modsTabPacksBtn);

        modsTabTexturesBtn = makeText("Textures", 9.5f, UiKit.MUTED, true);
        modsTabTexturesBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 5), UiKit.dp(this, 8), UiKit.dp(this, 5));
        modsTabTexturesBtn.setOnClickListener(new SwitchModsKindListener(this, MODS_TEXTURES));
        typeSeg.addView(modsTabTexturesBtn);

        modsTabShadersBtn = makeText("Shaders", 9.5f, UiKit.MUTED, true);
        modsTabShadersBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 5), UiKit.dp(this, 8), UiKit.dp(this, 5));
        modsTabShadersBtn.setOnClickListener(new SwitchModsKindListener(this, MODS_SHADERS));
        typeSeg.addView(modsTabShadersBtn);

        modsTabSchematicsBtn = makeText("Schematics", 9.5f, UiKit.MUTED, true);
        modsTabSchematicsBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 5), UiKit.dp(this, 8), UiKit.dp(this, 5));
        modsTabSchematicsBtn.setVisibility(View.GONE);
        modsTabSchematicsBtn.setOnClickListener(new SwitchModsKindListener(this, MODS_SCHEMATICS));
        typeSeg.addView(modsTabSchematicsBtn);

        LinearLayout.LayoutParams tsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tsLp.rightMargin = UiKit.dp(this, 7);
        toolbar.addView(typeSeg, tsLp);

        // Inline Search Input directly inside the single toolbar row!
        modsBrowseBar = new LinearLayout(this);
        modsBrowseBar.setOrientation(LinearLayout.HORIZONTAL);
        modsBrowseBar.setGravity(Gravity.CENTER_VERTICAL);
        modsBrowseBar.setBackground(UiKit.rounded(this, 0xE0111114, 0x1FFFFFFF, 11));
        modsBrowseBar.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 2), UiKit.dp(this, 4), UiKit.dp(this, 2));

        modsSearchInput = new EditText(this);
        modsSearchInput.setHint("Search Modrinth...");
        modsSearchInput.setHintTextColor(0xFF71717A);
        modsSearchInput.setTextColor(UiKit.TEXT);
        modsSearchInput.setTextSize(10.5f);
        modsSearchInput.setSingleLine(true);
        modsSearchInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        modsSearchInput.setBackground(null);
        modsSearchInput.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4));
        modsSearchInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (event != null && event.getAction() == android.view.KeyEvent.ACTION_UP) return true;
                v.clearFocus();
                try {
                    android.view.inputmethod.InputMethodManager imm =
                            (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                } catch (Throwable ignored) {}
                if (modsMode == MODS_INSTALLED || modsMode == MODS_SCHEMATICS) {
                    // Local lists filter live via the TextWatcher below; nothing to fetch.
                } else runModSearch(null);
                return true;
            }
        });
        // Live local search for Installed/Schematics lists (no rescan, no network).
        modsSearchInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (installedFilterRender) return;
                if (modsMode == MODS_INSTALLED && lastInstalledMods != null) {
                    installedFilterRender = true;
                    try { onInstalledModsLoaded(lastInstalledMods); } finally { installedFilterRender = false; }
                } else if (modsMode == MODS_SCHEMATICS) {
                    loadSchematicsList();
                }
            }
        });
        modsBrowseBar.addView(modsSearchInput, new LinearLayout.LayoutParams(0, UiKit.dp(this, 30), 1f));

        FrameLayout searchBtn = new FrameLayout(this);
        searchBtn.setBackground(UiKit.rounded(this, 0xFF7C3AED, 0, 8));
        UiKit.VectorIconView searchIc = new UiKit.VectorIconView(this, "search", 0xFFFFFFFF);
        FrameLayout.LayoutParams siLp = new FrameLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14), Gravity.CENTER);
        searchBtn.addView(searchIc, siLp);
        searchBtn.setContentDescription("Search");
        searchBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                modsSearchInput.clearFocus();
                try {
                    android.view.inputmethod.InputMethodManager imm =
                            (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (imm != null) imm.hideSoftInputFromWindow(modsSearchInput.getWindowToken(), 0);
                } catch (Throwable ignored) {}
                if (modsMode == MODS_INSTALLED || modsMode == MODS_SCHEMATICS) {
                    // Local filter already applied live; search button just closes the keyboard.
                } else runModSearch(null);
            }
        });
        modsBrowseBar.addView(searchBtn, new LinearLayout.LayoutParams(UiKit.dp(this, 30), UiKit.dp(this, 26)));
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 34), 1f);
        bbLp.rightMargin = UiKit.dp(this, 7);
        toolbar.addView(modsBrowseBar, bbLp);

        // Compact Stack Pill (replaces massive Optimization Stack banner! Tap = Restore/Sync, Long-press = Compat Check)
        LinearLayout stackPill = new LinearLayout(this);
        stackPill.setOrientation(LinearLayout.HORIZONTAL);
        stackPill.setGravity(Gravity.CENTER_VERTICAL);
        stackPill.setBackground(UiKit.rounded(this, 0x5514532D, 0x554ADE80, 10));
        stackPill.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 6), UiKit.dp(this, 9), UiKit.dp(this, 6));
        UiKit.VectorIconView stackChk = new UiKit.VectorIconView(this, "check", 0xFFBBF7D0);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(UiKit.dp(this, 10), UiKit.dp(this, 10));
        scLp.rightMargin = UiKit.dp(this, 4);
        stackPill.addView(stackChk, scLp);
        modsAutoCompatBadge = makeText("Stack", 9f, 0xFFBBF7D0, true);
        stackPill.addView(modsAutoCompatBadge);
        stackPill.setOnClickListener(new SyncStackClickListener(this));
        stackPill.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { runAutoCompatibilityCheck(true); return true; }
        });
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acLp.rightMargin = UiKit.dp(this, 6);
        toolbar.addView(stackPill, acLp);

        // Compact Import Button (opens Unified Import Hub: Mods, Textures, Shaders, Worlds, Litematica, Controls)
        LinearLayout importBtn = new LinearLayout(this);
        importBtn.setOrientation(LinearLayout.HORIZONTAL);
        importBtn.setGravity(Gravity.CENTER_VERTICAL);
        importBtn.setBackground(UiKit.rounded(this, 0xE0111114, 0x22FFFFFF, 10));
        importBtn.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        UiKit.VectorIconView impIc = new UiKit.VectorIconView(this, "upload", 0xFFF4F4F5);
        LinearLayout.LayoutParams iiLp = new LinearLayout.LayoutParams(UiKit.dp(this, 11), UiKit.dp(this, 11));
        iiLp.rightMargin = UiKit.dp(this, 5);
        importBtn.addView(impIc, iiLp);
        importBtn.addView(makeText("Import", 9.2f, 0xFFF4F4F5, true));
        UiKit.attachSpringTouch(importBtn);
        importBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showUnifiedImportHubDialog(); }
        });
        toolbar.addView(importBtn);

        page.addView(toolbar, tbLp);

        // Source + sort live in the right-side rail next to the cards (like
        // the PC glass panel), NOT in a row on top. Built with the body row
        // below so the list column and the rail share the same height.

        // Detached legacy references kept non-null so existing callbacks never NPE
        LauncherStore.Profile apInit = store.getActiveProfile();
        modsProfileSub = makeText("Profile: " + apInit.name, 9.5f, UiKit.MUTED, false);
        modsStackStatus = makeText("", 9.5f, UiKit.TEXT, true);
        modsTabBrowseShortcutBtn = makeText("Browse", 9.5f, UiKit.MUTED, true);
        modsStatusText = makeText("", 9.5f, UiKit.MUTED, false);
        modsUploadSchemBtn = new LinearLayout(this);
        modsUploadSchemBtn.setVisibility(View.GONE);
        modsQuickChips = new LinearLayout(this);
        modsQuickChips.setVisibility(View.GONE);

        // Body row: cards on the left, source/sort rail on the right (PC-style
        // sticky side panel). The rail stays put while the card list scrolls.
        LinearLayout bodyRow = new LinearLayout(this);
        bodyRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mainColLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        mainColLp.rightMargin = UiKit.dp(this, 8);
        bodyRow.addView(mainCol, mainColLp);

        modsProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        modsProgressBar.setMax(100);
        modsProgressBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams mpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 4));
        mpLp.bottomMargin = UiKit.dp(this, 4);
        mainCol.addView(modsProgressBar, mpLp);

        // Full-Height Breathable Scrollable Mod Cards Container (80%+ of screen!)
        FrameLayout listCard = new FrameLayout(this);
        listCard.setBackground(UiKit.rounded(this, 0x00000000, 0, 0));
        listCard.setPadding(0, 0, 0, 0);
        modsScrollView = new ScrollView(this);
        modsListContainer = new LinearLayout(this);
        modsListContainer.setOrientation(LinearLayout.VERTICAL);
        modsScrollView.addView(modsListContainer);
        if (Build.VERSION.SDK_INT >= 23) {
            modsScrollView.setOnScrollChangeListener(new ModsScrollListener(this));
        }
        listCard.addView(modsScrollView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        mainCol.addView(listCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // --- Right rail: Download from + Source/Sort dropdowns (like PC) ---
        // The rail content lives in a ScrollView: opening a dropdown expands it
        // in place, and on short screens (landscape) the rail can now scroll
        // instead of cutting the lower rows off.
        modsRailScroll = new ScrollView(this);
        modsRailScroll.setBackground(UiKit.glassCardBg(this));
        modsRailScroll.setVerticalScrollBarEnabled(true);
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10));
        TextView railTitle = makeText("Download from", 11f, UiKit.TEXT, true);
        rail.addView(railTitle);
        TextView railSub = makeText("Matched to your MC version and loader before downloading.", 8.5f, UiKit.MUTED, false);
        LinearLayout.LayoutParams railSubLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        railSubLp.topMargin = UiKit.dp(this, 2);
        railSubLp.bottomMargin = UiKit.dp(this, 10);
        rail.addView(railSub, railSubLp);

        TextView srcLabel = makeText("SOURCE", 8f, UiKit.DIM, true);
        LinearLayout.LayoutParams railLblLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        railLblLp.bottomMargin = UiKit.dp(this, 4);
        rail.addView(srcLabel, railLblLp);

        LinearLayout sourceBtn = new LinearLayout(this);
        sourceBtn.setOrientation(LinearLayout.HORIZONTAL);
        sourceBtn.setGravity(Gravity.CENTER_VERTICAL);
        sourceBtn.setBackground(UiKit.rounded(this, 0x1A0A0A0D, 0x17FFFFFF, 11));
        sourceBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 7), UiKit.dp(this, 8), UiKit.dp(this, 7));
        // Brand-colored marks: Modrinth green / CurseForge orange.
        modsSourceIcon = new UiKit.VectorIconView(this, "modrinth", 0xFF1BD96A);
        sourceBtn.addView(modsSourceIcon, new LinearLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14)));
        modsSourceBtn = makeText("Modrinth", 9.5f, UiKit.TEXT, true);
        // Not single-line: long labels wrap to two lines instead of being cut off.
        LinearLayout.LayoutParams ssbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ssbLp.leftMargin = UiKit.dp(this, 6);
        sourceBtn.addView(modsSourceBtn, ssbLp);
        UiKit.VectorIconView srcChev = new UiKit.VectorIconView(this, "chevron_down", UiKit.MUTED);
        sourceBtn.addView(srcChev, new LinearLayout.LayoutParams(UiKit.dp(this, 11), UiKit.dp(this, 11)));
        UiKit.attachSpringTouch(sourceBtn);
        sourceBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleModsPicker("source"); }
        });
        LinearLayout.LayoutParams sourceBtnLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sourceBtnLp.bottomMargin = UiKit.dp(this, 6);
        rail.addView(sourceBtn, sourceBtnLp);

        modsSourcePanel = new LinearLayout(this);
        modsSourcePanel.setOrientation(LinearLayout.VERTICAL);
        modsSourcePanel.setVisibility(View.GONE);
        LinearLayout.LayoutParams srcPanelLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srcPanelLp.bottomMargin = UiKit.dp(this, 6);
        rail.addView(modsSourcePanel, srcPanelLp);

        TextView sortLabelTxt = makeText("SORT BY", 8f, UiKit.DIM, true);
        LinearLayout.LayoutParams railLblLp2 = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        railLblLp2.bottomMargin = UiKit.dp(this, 4);
        rail.addView(sortLabelTxt, railLblLp2);

        LinearLayout sortBtn = new LinearLayout(this);
        sortBtn.setOrientation(LinearLayout.HORIZONTAL);
        sortBtn.setGravity(Gravity.CENTER_VERTICAL);
        sortBtn.setBackground(UiKit.rounded(this, 0x1A0A0A0D, 0x17FFFFFF, 11));
        sortBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 7), UiKit.dp(this, 8), UiKit.dp(this, 7));
        modsSortIcon = new UiKit.VectorIconView(this, modsSortIconName(), UiKit.MUTED);
        sortBtn.addView(modsSortIcon, new LinearLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14)));
        modsSortBtn = makeText("Most relevant", 9.5f, UiKit.TEXT, true);
        // Not single-line: "Most downloaded" wraps instead of being cut off.
        LinearLayout.LayoutParams sortLblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sortLblLp.leftMargin = UiKit.dp(this, 6);
        sortBtn.addView(modsSortBtn, sortLblLp);
        UiKit.VectorIconView sortChev = new UiKit.VectorIconView(this, "chevron_down", UiKit.MUTED);
        sortBtn.addView(sortChev, new LinearLayout.LayoutParams(UiKit.dp(this, 11), UiKit.dp(this, 11)));
        UiKit.attachSpringTouch(sortBtn);
        sortBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleModsPicker("sort"); }
        });
        LinearLayout.LayoutParams sortBtnLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sortBtnLp.bottomMargin = UiKit.dp(this, 6);
        rail.addView(sortBtn, sortBtnLp);

        modsSortPanel = new LinearLayout(this);
        modsSortPanel.setOrientation(LinearLayout.VERTICAL);
        modsSortPanel.setVisibility(View.GONE);
        LinearLayout.LayoutParams sortPanelLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sortPanelLp.bottomMargin = UiKit.dp(this, 6);
        rail.addView(modsSortPanel, sortPanelLp);

        TextView railNote = makeText("Duplicates and incompatible files are skipped. Mod data comes from Modrinth and CurseForge; Minevex is not affiliated with them.", 8f, UiKit.DIM, false);
        rail.addView(railNote);

        modsRailScroll.addView(rail, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams railLp = new LinearLayout.LayoutParams(
            UiKit.dp(this, 140), ViewGroup.LayoutParams.MATCH_PARENT);
        bodyRow.addView(modsRailScroll, railLp);
        page.addView(bodyRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        return page;
    }

    // ==================== PAGE 4: HUD (PC PVP HUD STUDIO + MOBILE TOUCH CONTROLS) ====================

    private View buildHudPage() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        tbLp.bottomMargin = UiKit.dp(this, 8);

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, UiKit.BORDER, 8));
        int sp = UiKit.dp(this, 2);
        seg.setPadding(sp, sp, sp, sp);

        hudSubStudioBtn = makeText("PvP HUD Studio", 9.5f, UiKit.TEXT, true);
        hudSubStudioBtn.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 4), UiKit.dp(this, 9), UiKit.dp(this, 4));
        hudSubStudioBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchHudSubTab(false); }
        });
        seg.addView(hudSubStudioBtn);

        hudSubTouchBtn = makeText("Touch Controls & Renderer", 9.5f, UiKit.MUTED, true);
        hudSubTouchBtn.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 4), UiKit.dp(this, 9), UiKit.dp(this, 4));
        hudSubTouchBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { switchHudSubTab(true); }
        });
        seg.addView(hudSubTouchBtn);
        topBar.addView(seg);
        root.addView(topBar, tbLp);

        FrameLayout host = new FrameLayout(this);
        root.addView(host, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        pvpHudStudioHost = new FrameLayout(this);
        host.addView(pvpHudStudioHost, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        hudTouchPane = buildHudCustomizerPane();
        hudTouchPane.setVisibility(View.GONE);
        host.addView(hudTouchPane, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        switchHudSubTab(false);
        return root;
    }

    void switchHudSubTab(boolean showTouch) {
        hudShowTouch = showTouch;
        UiKit.applySegmentStyle(hudSubStudioBtn, !showTouch);
        UiKit.applySegmentStyle(hudSubTouchBtn, showTouch);
        pvpHudStudioHost.setVisibility(showTouch ? View.GONE : View.VISIBLE);
        hudTouchPane.setVisibility(showTouch ? View.VISIBLE : View.GONE);
        if (!showTouch) {
            MobilePcPages.populatePvpHudStudioPane(this, pvpHudStudioHost);
        } else {
            refreshHudCustomizerUi();
        }
    }

    // ==================== PAGE 5: OPTIMIZE (DEDICATED PC PERFORMANCE & JVM) ====================

    private View buildOptimizePage() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hLp.bottomMargin = UiKit.dp(this, 8);

        LinearLayout hLeft = new LinearLayout(this);
        hLeft.setOrientation(LinearLayout.VERTICAL);
        hLeft.addView(makeText("Performance & Optimization", 17f, UiKit.TEXT, true));
        hLeft.addView(makeText("Tune JVM memory, G1GC flags, and Android performance presets.", 10.2f, UiKit.MUTED, false));
        header.addView(hLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout presetBar = new LinearLayout(this);
        presetBar.setOrientation(LinearLayout.HORIZONTAL);
        presetBar.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, UiKit.BORDER, 9));
        int pPad = UiKit.dp(this, 3);
        presetBar.setPadding(pPad, pPad, pPad, pPad);
        String[] presetLabels = new String[] { "4GB Boost", "Low-End", "Balanced", "PvP", "Best" };
        String[] presetKeys = new String[] { "ultra-low", "low-end", "balanced", "competitive", "best" };
        for (int i = 0; i < 5; i++) {
            TextView seg = makeText(presetLabels[i], 10f, UiKit.MUTED, true);
            seg.setGravity(Gravity.CENTER);
            seg.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
            seg.setOnClickListener(new PresetClickListener(this, presetKeys[i]));
            presetTabs[i] = seg;
            presetBar.addView(seg);
        }
        header.addView(presetBar);
        root.addView(header, hLp);

        LinearLayout jvmPane = buildJvmOptimizePane();
        root.addView(jvmPane, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    // ==================== PAGE 6: ACCOUNTS (FULL PC ACCOUNTSPAGE.TSX) ====================

    private View buildAccountsPage() {
        accountsPageHost = new FrameLayout(this);
        return accountsPageHost;
    }

    private LinearLayout buildJvmOptimizePane() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.HORIZONTAL);
        LauncherStore.HardwareInfo hw = store.getHardwareInfo();

        LinearLayout leftCard = new LinearLayout(this);
        leftCard.setOrientation(LinearLayout.VERTICAL);
        leftCard.setBackground(UiKit.cardBg(this));
        leftCard.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
        LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.48f);
        lcLp.rightMargin = UiKit.dp(this, 10);

        leftCard.addView(makeText("Device Telemetry", 14f, UiKit.TEXT, true));
        leftCard.addView(makeText(hw.deviceName + " · Android " + hw.androidVersion, 10.5f, UiKit.MUTED, false));

        LinearLayout statsBox = new LinearLayout(this);
        statsBox.setOrientation(LinearLayout.VERTICAL);
        statsBox.setBackground(UiKit.surfaceBg(this));
        statsBox.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sbLp.topMargin = UiKit.dp(this, 6);
        statsBox.addView(makeText("CPU: " + hw.cpuCores + " cores · RAM: " + hw.availRamMb + " / " + hw.totalRamMb + " MB", 11f, UiKit.TEXT, false));
        statsBox.addView(makeText("Safe Heap Limit: " + hw.recommendedHeapMb + " MB (max " + hw.maxSafeHeapMb + " MB)", 10.5f, UiKit.GREEN, false));
        leftCard.addView(statsBox, sbLp);

        LinearLayout heapHead = new LinearLayout(this);
        heapHead.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams hhLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hhLp.topMargin = UiKit.dp(this, 8);
        heapHead.addView(makeText("JVM Memory (-Xmx)", 11f, UiKit.TEXT, true),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        int selectedHeapMb = Math.min(store.getHeapMb(), hw.maxSafeHeapMb);
        if (selectedHeapMb != store.getHeapMb()) store.setHeapMb(selectedHeapMb);
        optHeapValue = makeText(selectedHeapMb + " MB", 11.5f, UiKit.ACCENT, true);
        heapHead.addView(optHeapValue);
        leftCard.addView(heapHead, hhLp);

        optHeapSeek = new SeekBar(this);
        int maxSteps = Math.max(2, (hw.maxSafeHeapMb - 512) / 128);
        optHeapSeek.setMax(maxSteps);
        optHeapSeek.setProgress(Math.max(0, Math.min(maxSteps, (selectedHeapMb - 512) / 128)));
        optHeapSeek.setOnSeekBarChangeListener(new HeapSeekListener(this));
        leftCard.addView(optHeapSeek);

        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        prLp.topMargin = UiKit.dp(this, 6);
        TextView pUni = makeCompactButton("Universal G1GC", false);
        pUni.setOnClickListener(new JvmPresetClickListener(this, LauncherStore.JVM_UNIVERSAL, hw.recommendedHeapMb));
        presetRow.addView(pUni);

        TextView pLow = makeCompactButton("Low-End Safe", false);
        LinearLayout.LayoutParams plLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        plLp.leftMargin = UiKit.dp(this, 6);
        pLow.setOnClickListener(new JvmPresetClickListener(this, LauncherStore.JVM_LOW_END, Math.min(1024, hw.recommendedHeapMb)));
        presetRow.addView(pLow, plLp);
        leftCard.addView(presetRow, prLp);
        pane.addView(leftCard, lcLp);

        LinearLayout rightCard = new LinearLayout(this);
        rightCard.setOrientation(LinearLayout.VERTICAL);
        rightCard.setBackground(UiKit.cardBg(this));
        rightCard.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
        LinearLayout.LayoutParams rcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.52f);

        rightCard.addView(makeText("Full Startup JVM Flags", 14f, UiKit.TEXT, true));
        optJvmInput = new EditText(this);
        optJvmInput.setText(store.getJvmArgs());
        optJvmInput.setTextColor(UiKit.TEXT);
        optJvmInput.setTextSize(10f);
        optJvmInput.setTypeface(Typeface.MONOSPACE);
        optJvmInput.setGravity(Gravity.TOP | Gravity.START);
        optJvmInput.setBackground(UiKit.surfaceBg(this));
        optJvmInput.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 8), UiKit.dp(this, 8), UiKit.dp(this, 8));
        LinearLayout.LayoutParams jiLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        jiLp.topMargin = UiKit.dp(this, 6);
        rightCard.addView(optJvmInput, jiLp);

        optPreviewCmd = makeText(store.getFullStartupCommand(), 9.5f, UiKit.MUTED, false);
        optPreviewCmd.setTypeface(Typeface.MONOSPACE);
        optPreviewCmd.setMaxLines(2);
        optPreviewCmd.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pvLp.topMargin = UiKit.dp(this, 5);
        rightCard.addView(optPreviewCmd, pvLp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiKit.dp(this, 6);
        TextView saveBtn = makeCompactButton("Save & Apply", true);
        saveBtn.setOnClickListener(new SaveOptimizeClickListener(this));
        btnRow.addView(saveBtn);
        TextView copyFlagsBtn = makeCompactButton("Copy Flags", false);
        LinearLayout.LayoutParams cfLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cfLp.leftMargin = UiKit.dp(this, 8);
        copyFlagsBtn.setOnClickListener(new CopyFlagsClickListener(this));
        btnRow.addView(copyFlagsBtn, cfLp);
        rightCard.addView(btnRow, brLp);

        pane.addView(rightCard, rcLp);
        return pane;
    }

    private LinearLayout buildHudCustomizerPane() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.HORIZONTAL);

        // Left Card: Saved Control Layouts (Multi-Profile Switcher) + Sliders (scrollable for all phone sizes)
        ScrollView leftScroll = new ScrollView(this);
        leftScroll.setBackground(UiKit.cardBg(this));
        leftScroll.setFillViewport(true);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.52f);
        lLp.rightMargin = UiKit.dp(this, 10);

        // Multi-Control Layout Switcher Header
        LinearLayout clHdr = new LinearLayout(this);
        clHdr.setOrientation(LinearLayout.HORIZONTAL);
        clHdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout clTitleCol = new LinearLayout(this);
        clTitleCol.setOrientation(LinearLayout.VERTICAL);
        clTitleCol.addView(makeText("Control Layouts", 13.5f, UiKit.TEXT, true));
        hudActiveLayoutBadge = makeText("Switch controls without losing your setup", 9.8f, UiKit.TEXT_SECONDARY, false);
        clTitleCol.addView(hudActiveLayoutBadge);
        clHdr.addView(clTitleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView newLayoutBtn = makeCompactButton("+ New", true);
        newLayoutBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showCreateControlLayoutDialog(); }
        });
        clHdr.addView(newLayoutBtn);
        left.addView(clHdr);

        hudControlLayoutsBox = new LinearLayout(this);
        hudControlLayoutsBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clbLp.topMargin = UiKit.dp(this, 6);
        clbLp.bottomMargin = UiKit.dp(this, 10);
        left.addView(hudControlLayoutsBox, clbLp);

        left.addView(makeText("Touch HUD & Resolution", 13f, UiKit.TEXT, true));

        hudOpacityVal = addSliderRow(left, "Button Opacity", store.getHudOpacityPct() + "%", 0, 100, store.getHudOpacityPct(), 0);
        hudScaleVal = addSliderRow(left, "Button Scale", store.getHudScalePct() + "%", 70, 140, store.getHudScalePct(), 1);
        hudSensVal = addSliderRow(left, "Camera Sensitivity", store.getTouchSensitivityPct() + "%", 40, 220, store.getTouchSensitivityPct(), 2);
        hudRenderVal = addSliderRow(left, "Game Render Scale (FPS)", store.getRenderScalePct() + "%", 40, 100, store.getRenderScalePct(), 3);
        leftScroll.addView(left);
        pane.addView(leftScroll, lLp);

        // Right Card: Scrollable Graphics Renderer Selector + HUD Module Toggles + Action Buttons (zero bottom clipping!)
        ScrollView rightScroll = new ScrollView(this);
        rightScroll.setFillViewport(true);
        rightScroll.setVerticalScrollBarEnabled(false);
        rightScroll.setBackground(UiKit.cardBg(this));
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.48f);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));

        right.addView(makeText("Graphics Renderer", 13f, UiKit.TEXT, true));
        right.addView(makeText("MobileGlues for 1.21.11 / 26.3 · Zink for Vulkan · GL4ES for 1.8.9", 9.6f, UiKit.MUTED, false));

        LinearLayout rendGrid = buildRendererButtonRow(rendererBtns);
        LinearLayout.LayoutParams rgLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rgLp.topMargin = UiKit.dp(this, 7);
        right.addView(rendGrid, rgLp);

        TextView togHdr = makeText("Visible On-Screen Keybind Groups", 11f, UiKit.TEXT, true);
        LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        thLp.topMargin = UiKit.dp(this, 10);
        thLp.bottomMargin = UiKit.dp(this, 5);
        right.addView(togHdr, thLp);

        LinearLayout togRow = new LinearLayout(this);
        togRow.setOrientation(LinearLayout.VERTICAL);
        togHotbarBtn = UiKit.toggleLine(this, "Hotbar 1-9", store.isShowHotbar(),
                new ToggleHudOptionListener(this, 0));
        togRow.addView(togHotbarBtn);

        togSprintBtn = UiKit.toggleLine(this, "Sprint/Sneak", store.isShowSprintSneak(),
                new ToggleHudOptionListener(this, 1));
        togRow.addView(togSprintBtn);

        togDebugBtn = UiKit.toggleLine(this, "F3 / F5", store.isShowDebugKeys(),
                new ToggleHudOptionListener(this, 2));
        togRow.addView(togDebugBtn);
        right.addView(togRow);

        right.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 36));
        arLp.topMargin = UiKit.dp(this, 8);

        TextView importCtrlBtn = makeCompactButton("Import Layout", true);
        importCtrlBtn.setGravity(Gravity.CENTER);
        importCtrlBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { launchImportControlsJsonPicker(); }
        });
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        icLp.rightMargin = UiKit.dp(this, 6);
        actRow.addView(importCtrlBtn, icLp);

        TextView resetKeysBtn = makeCompactButton("Reset Keys", false);
        resetKeysBtn.setGravity(Gravity.CENTER);
        resetKeysBtn.setOnClickListener(new ResetKeysClickListener(this));
        actRow.addView(resetKeysBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        right.addView(actRow, arLp);

        rightScroll.addView(right, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        pane.addView(rightScroll, rLp);
        refreshHudCustomizerUi();
        return pane;
    }

    private TextView addSliderRow(LinearLayout parent, String label, String initialVal, int min, int max, int cur, int kind) {
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.topMargin = UiKit.dp(this, 6);
        hdr.addView(makeText(label, 10.5f, UiKit.MUTED, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView valTv = makeText(initialVal, 11f, UiKit.ACCENT, true);
        hdr.addView(valTv);
        parent.addView(hdr, hLp);

        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(Math.max(0, Math.min(max - min, cur - min)));
        sb.setOnSeekBarChangeListener(new HudSliderListener(this, min, kind, valTv));
        parent.addView(sb);
        return valTv;
    }

    // ==================== PAGE 4: IN-APP APK UPDATER ====================

    private View buildUpdatesPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout leftCard = new LinearLayout(this);
        leftCard.setOrientation(LinearLayout.VERTICAL);
        leftCard.setBackground(UiKit.cardBg(this));
        leftCard.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 12), UiKit.dp(this, 14), UiKit.dp(this, 12));
        LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.45f);
        lcLp.rightMargin = UiKit.dp(this, 10);

        LinearLayout brandHdr = new LinearLayout(this);
        brandHdr.setOrientation(LinearLayout.HORIZONTAL);
        brandHdr.setGravity(Gravity.CENTER_VERTICAL);
        ImageView updLogo = new ImageView(this);
        updLogo.setImageResource(R.drawable.minevex_logo);
        LinearLayout.LayoutParams ulLp = new LinearLayout.LayoutParams(UiKit.dp(this, 32), UiKit.dp(this, 32));
        ulLp.rightMargin = UiKit.dp(this, 10);
        brandHdr.addView(updLogo, ulLp);

        LinearLayout brandTxt = new LinearLayout(this);
        brandTxt.setOrientation(LinearLayout.VERTICAL);
        brandTxt.addView(makeText("Minevex Launcher", 14.5f, UiKit.TEXT, true));
        brandTxt.addView(makeText("Installed: v" + LauncherStore.APP_VERSION + " (Standalone)", 10.5f, UiKit.MUTED, false));
        brandHdr.addView(brandTxt);
        leftCard.addView(brandHdr);

        updStatusBadge = makeText("Checking minevex.site...", 11f, UiKit.TEXT, true);
        updStatusBadge.setBackground(UiKit.rounded(this, UiKit.BG_ELEVATED, UiKit.BORDER, UiKit.RADIUS_PANEL_DP));
        updStatusBadge.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = UiKit.dp(this, 10);
        leftCard.addView(updStatusBadge, stLp);

        updMetaText = makeText("Connected to minevex.site/api/client/mobile/updates", 10f, UiKit.MUTED, false);
        LinearLayout.LayoutParams mtLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mtLp.topMargin = UiKit.dp(this, 6);
        leftCard.addView(updMetaText, mtLp);

        // Staged / direct build installer by SHA-256 (downloads, verifies & auto-launches Android installer)
        LinearLayout shaBox = new LinearLayout(this);
        shaBox.setOrientation(LinearLayout.VERTICAL);
        shaBox.setBackground(UiKit.rounded(this, UiKit.BG_ELEVATED, UiKit.BORDER, UiKit.RADIUS_PANEL_DP));
        shaBox.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 7), UiKit.dp(this, 9), UiKit.dp(this, 7));
        LinearLayout.LayoutParams shaBoxLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shaBoxLp.topMargin = UiKit.dp(this, 8);
        shaBox.addView(makeText("Install Build by SHA-256 (Auto-Install)", 10f, UiKit.TEXT, true));

        LinearLayout shaRow = new LinearLayout(this);
        shaRow.setOrientation(LinearLayout.HORIZONTAL);
        shaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.topMargin = UiKit.dp(this, 5);

        updShaInput = new EditText(this);
        updShaInput.setHint("Paste 64-char SHA-256...");
        updShaInput.setHintTextColor(UiKit.MUTED);
        updShaInput.setTextColor(UiKit.TEXT);
        updShaInput.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f);
        updShaInput.setTypeface(Typeface.MONOSPACE);
        updShaInput.setSingleLine(true);
        updShaInput.setBackground(UiKit.rounded(this, 0xFF090C14, UiKit.BORDER, 8));
        updShaInput.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 6), UiKit.dp(this, 8), UiKit.dp(this, 6));
        shaRow.addView(updShaInput, new LinearLayout.LayoutParams(0, UiKit.dp(this, 32), 1f));

        updShaBtn = makeCompactButton("Install", true);
        updShaBtn.setGravity(Gravity.CENTER);
        updShaBtn.setOnClickListener(new InstallShaApkClickListener(this));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(UiKit.dp(this, 70), UiKit.dp(this, 32));
        sbLp.leftMargin = UiKit.dp(this, 6);
        shaRow.addView(updShaBtn, sbLp);
        shaBox.addView(shaRow, srLp);
        leftCard.addView(shaBox, shaBoxLp);

        leftCard.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        updProgressText = makeText("", 10f, UiKit.MUTED, false);
        updProgressText.setVisibility(View.GONE);
        leftCard.addView(updProgressText);

        updProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        updProgressBar.setMax(100);
        updProgressBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams upbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 6));
        upbLp.topMargin = UiKit.dp(this, 3);
        upbLp.bottomMargin = UiKit.dp(this, 8);
        leftCard.addView(updProgressBar, upbLp);

        updDownloadBtn = makeCompactButton("Install Update In-App", true);
        updDownloadBtn.setGravity(Gravity.CENTER);
        updDownloadBtn.setVisibility(View.GONE);
        updDownloadBtn.setOnClickListener(new InstallApkUpdateClickListener(this));
        LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 38));
        dlLp.bottomMargin = UiKit.dp(this, 6);
        leftCard.addView(updDownloadBtn, dlLp);

        LinearLayout bottomBtns = new LinearLayout(this);
        bottomBtns.setOrientation(LinearLayout.HORIZONTAL);
        TextView checkBtn = makeCompactButton("Check Now", false);
        checkBtn.setGravity(Gravity.CENTER);
        checkBtn.setOnClickListener(new CheckUpdatesClickListener(this));
        bottomBtns.addView(checkBtn, new LinearLayout.LayoutParams(0, UiKit.dp(this, 34), 1f));

        updSkipBtn = makeCompactButton("Skip Version", false);
        updSkipBtn.setGravity(Gravity.CENTER);
        updSkipBtn.setVisibility(View.GONE);
        updSkipBtn.setOnClickListener(new SkipUpdateClickListener(this));
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 34), 1f);
        skLp.leftMargin = UiKit.dp(this, 6);
        bottomBtns.addView(updSkipBtn, skLp);
        leftCard.addView(bottomBtns);

        page.addView(leftCard, lcLp);

        LinearLayout rightCard = new LinearLayout(this);
        rightCard.setOrientation(LinearLayout.VERTICAL);
        rightCard.setBackground(UiKit.cardBg(this));
        rightCard.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 12), UiKit.dp(this, 14), UiKit.dp(this, 12));
        LinearLayout.LayoutParams rcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.55f);

        updTitleText = makeText("Release Changelogs", 14.5f, UiKit.TEXT, true);
        updSummaryText = makeText("Updates are always optional and SHA-256 verified before Android installs them.", 10.5f, UiKit.MUTED, false);
        rightCard.addView(updTitleText);
        rightCard.addView(updSummaryText);

        ScrollView sv = new ScrollView(this);
        updChangesContainer = new LinearLayout(this);
        updChangesContainer.setOrientation(LinearLayout.VERTICAL);
        sv.addView(updChangesContainer);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        svLp.topMargin = UiKit.dp(this, 8);
        rightCard.addView(sv, svLp);

        page.addView(rightCard, rcLp);
        return page;
    }

    // ==================== STATE, NAVIGATION & HUD SETTINGS ====================

    void selectTab(int tab, boolean animate) {
        if (tab != TAB_IMPORT) lastNonImportTab = tab;
        currentTab = tab;
        ensurePageBuilt(tab);
        if (globalScrim != null) {
            globalScrim.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                tab == TAB_HOME
                    ? new int[] { 0x5809090B, 0x0A09090B, 0xBB09090B }
                    : new int[] { 0xCC09090B, 0xE609090B, 0xF509090B }
            ));
        }
        if (contentHost != null) {
            int sidePad = UiKit.dp(this, tab == TAB_HOME ? 10 : 78);
            contentHost.setPadding(sidePad, UiKit.dp(this, 2), sidePad, UiKit.dp(this, 8));
        }
        if (homePlayBtn != null) {
            homePlayBtn.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; i < 8; i++) {
            boolean active = (i == tab);
            if (navIcons[i] != null) navIcons[i].setIconColor(active ? 0xFFDDD6FE : 0xF2FFFFFF);
            if (navTexts[i] != null) navTexts[i].setTextColor(active ? 0xFFFFFFFF : 0xF2FFFFFF);
            if (navItems[i] != null) {
                navItems[i].setBackground(active ? UiKit.rounded(this, 0x488B5CF6, 0x99C4B5FD, 13) : null);
            }
        }
        if (navUpdatesTile != null) {
            boolean updActive = (tab == TAB_UPDATES);
            if (navUpdatesIcon != null) navUpdatesIcon.setIconColor(updActive ? UiKit.ACCENT_LIGHT : UiKit.MUTED);
            if (navUpdatesText != null) navUpdatesText.setTextColor(updActive ? UiKit.TEXT : UiKit.MUTED);
            navUpdatesTile.setBackground(updActive
                ? UiKit.rounded(this, 0x338B5CF6, 0x888B5CF6, 10)
                : null);
        }
        for (int i = 0; i < pages.length; i++) {
            if (pages[i] != null) {
                pages[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
                if (i == tab && animate) UiKit.animatePageIn(pages[i]);
            }
        }
        View indicatorTarget = (tab == TAB_UPDATES && navUpdatesTile != null)
            ? navUpdatesTile
            : navItems[Math.max(0, Math.min(7, tab))];
        railIndicatorTarget = indicatorTarget;
        if (indicatorTarget != null && railIndicator != null && railIndicator.getParent() instanceof View) {
            indicatorTarget.post(new GlideIndicatorRunnable(railIndicator, indicatorTarget));
        }

        if (tab == TAB_HOME) {
            refreshHomeState();
        } else if (tab == TAB_PROFILES) {
            MobilePcPages.populateProfilesPage(this, profilesPageHost);
        } else if (tab == TAB_VERSIONS) {
            if (versionsListContainer.getChildCount() == 0) loadMojangVersions();
        } else if (tab == TAB_MODS) {
            LauncherStore.Profile ap = store.getActiveProfile();
            if (modsProfileSub != null) {
                modsProfileSub.setText("Profile: " + ap.name + " (" + ap.mcVersion + " · " + ap.loader + ")");
            }
            switchModsMode(modsMode);
        } else if (tab == TAB_HUD) {
            switchHudSubTab(hudShowTouch);
        } else if (tab == TAB_OPTIMIZE) {
            optJvmInput.setText(store.getJvmArgs());
            optPreviewCmd.setText(store.getFullStartupCommand());
            refreshHomeState();
        } else if (tab == TAB_ACCOUNTS) {
            MobilePcPages.populateAccountsPage(this, accountsPageHost);
        } else if (tab == TAB_UPDATES) {
            if (lastUpdatePayload == null && isCheckUpdatesOnStartup()) checkUpdatesSilently();
        } else if (tab == TAB_SETTINGS) {
            populateSettingsPage();
            refreshRendererButtons();
        } else if (tab == TAB_IMPORT) {
            LauncherStore.Profile ap = store.getActiveProfile();
            if (importTargetProfileLabel != null && ap != null) {
                importTargetProfileLabel.setText("Target Profile: " + ap.name);
            }
        }
    }

    void switchOptSubTab(boolean showHud) {
        if (showHud) {
            selectTab(TAB_HUD, true);
        }
    }

    void refreshHudCustomizerUi() {
        refreshRendererButtons();
        UiKit.setToggleLineChecked(togHotbarBtn, store.isShowHotbar());
        UiKit.setToggleLineChecked(togSprintBtn, store.isShowSprintSneak());
        UiKit.setToggleLineChecked(togDebugBtn, store.isShowDebugKeys());
        renderControlLayoutsList();
    }

    /** Builds one row of renderer choices and stores the buttons in {@code target}. */
    private LinearLayout buildRendererButtonRow(TextView[] target) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.HORIZONTAL);
        String current = store != null ? store.getRendererMode() : "auto";
        for (int i = 0; i < RENDERER_LABELS.length; i++) {
            TextView b = makeText(RENDERER_LABELS[i], 10f, UiKit.MUTED, true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 7), UiKit.dp(this, 4), UiKit.dp(this, 7));
            UiKit.applySegmentStyle(b, RENDERER_KEYS[i].equals(current));
            b.setOnClickListener(new RendererPickListener(this, RENDERER_KEYS[i]));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) blp.leftMargin = UiKit.dp(this, 4);
            target[i] = b;
            grid.addView(b, blp);
        }
        return grid;
    }

    /** Keeps every renderer picker (HUD tab and Settings) on the same selection. */
    void refreshRendererButtons() {
        String current = store.getRendererMode();
        for (int i = 0; i < RENDERER_KEYS.length; i++) {
            if (rendererBtns[i] != null) {
                UiKit.applySegmentStyle(rendererBtns[i], RENDERER_KEYS[i].equals(current));
            }
            if (settingsRendererBtns[i] != null) {
                UiKit.applySegmentStyle(settingsRendererBtns[i], RENDERER_KEYS[i].equals(current));
            }
        }
    }

    /** Shows the current and maximum panel refresh rate next to the renderer picker. */
    private String displayRefreshSummary() {
        try {
            android.view.Display d = getWindowManager() != null ? getWindowManager().getDefaultDisplay() : null;
            if (d == null) return "Display refresh rate unavailable";
            float now = d.getRefreshRate();
            float max = now;
            android.view.Display.Mode[] modes = d.getSupportedModes();
            if (modes != null) {
                for (int i = 0; i < modes.length; i++) max = Math.max(max, modes[i].getRefreshRate());
            }
            return "Display: " + Math.round(now) + " Hz now, " + Math.round(max) + " Hz max";
        } catch (Throwable t) {
            return "Display refresh rate unavailable";
        }
    }

    private SharedPreferences getKeybindPrefs() {
        return getSharedPreferences("minevex_keybinds_v1", MODE_PRIVATE);
    }

    void renderControlLayoutsList() {
        if (hudControlLayoutsBox == null) return;
        hudControlLayoutsBox.removeAllViews();
        final SharedPreferences kp = getKeybindPrefs();
        final List<ControlEditor.ControlProfileMeta> list = ControlEditor.listProfiles(this, kp);
        if (hudActiveLayoutBadge != null) {
            hudActiveLayoutBadge.setText("Active: " + ControlEditor.getActiveProfileName(this, kp) + " · " + list.size() + " saved");
        }
        for (int i = 0; i < list.size(); i++) {
            final ControlEditor.ControlProfileMeta m = list.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(UiKit.rounded(this,
                m.active ? 0xFF1F1638 : UiKit.BG_SURFACE,
                m.active ? UiKit.ACCENT : UiKit.BORDER, 9));
            row.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 6), UiKit.dp(this, 7));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = UiKit.dp(this, 5);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            LinearLayout titleRow = new LinearLayout(this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            if (m.active) {
                UiKit.VectorIconView actChk = new UiKit.VectorIconView(this, "check", 0xFFA78BFA);
                LinearLayout.LayoutParams chkLp = new LinearLayout.LayoutParams(UiKit.dp(this, 11), UiKit.dp(this, 11));
                chkLp.rightMargin = UiKit.dp(this, 5);
                titleRow.addView(actChk, chkLp);
            }
            TextView nameTv = makeText(m.name, 11.5f, m.active ? 0xFFF5F3FF : UiKit.TEXT, true);
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            titleRow.addView(nameTv);
            info.addView(titleRow);
            info.addView(makeText(m.controlCount + " keys" + (m.active ? " · Active" : " · Tap to switch"),
                9.5f, m.active ? UiKit.TEXT : UiKit.MUTED, false));
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!m.active && ControlEditor.switchProfile(MainActivity.this, kp, m.id)) {
                        toast("Switched controls to " + m.name);
                        renderControlLayoutsList();
                    }
                }
            });

            TextView moreBtn = makeCompactButton("⋯", false);
            moreBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 8), UiKit.dp(this, 4));
            moreBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showControlLayoutOptionsDialog(m, list.size()); }
            });
            row.addView(moreBtn);
            hudControlLayoutsBox.addView(row, rLp);
        }
    }

    private void showCreateControlLayoutDialog() {
        final SharedPreferences kp = getKeybindPrefs();
        final EditText input = new EditText(this);
        input.setHint("e.g. Default Control 3, Crystal PvP");
        input.setText("Default Control " + (ControlEditor.listProfiles(this, kp).size() + 1));
        input.setSelection(input.getText().length());
        input.setTextColor(UiKit.TEXT);
        input.setSingleLine(true);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(UiKit.dp(this, 18), UiKit.dp(this, 10), UiKit.dp(this, 18), UiKit.dp(this, 4));
        wrap.addView(input);

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("New Control Layout")
            .setView(wrap)
            .setPositiveButton("Clone Current", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    ControlEditor.ControlProfileMeta m = ControlEditor.createProfile(MainActivity.this, kp, input.getText().toString(), true);
                    if (m != null) {
                        toast("Created & switched to " + m.name);
                        renderControlLayoutsList();
                    }
                }
            })
            .setNeutralButton("Fresh Default", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    ControlEditor.ControlProfileMeta m = ControlEditor.createProfile(MainActivity.this, kp, input.getText().toString(), false);
                    if (m != null) {
                        toast("Created & switched to " + m.name);
                        renderControlLayoutsList();
                    }
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void showControlLayoutOptionsDialog(final ControlEditor.ControlProfileMeta m, int totalCount) {
        final SharedPreferences kp = getKeybindPrefs();
        final String[] opts = totalCount > 1
            ? new String[] { "Use This Layout", "Duplicate Layout", "Rename", "Delete" }
            : new String[] { "Use This Layout", "Duplicate Layout", "Rename" };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(m.name)
            .setItems(opts, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int which) {
                    if (which == 0) {
                        if (ControlEditor.switchProfile(MainActivity.this, kp, m.id)) {
                            toast("Switched controls to " + m.name);
                            renderControlLayoutsList();
                        }
                    } else if (which == 1) {
                        ControlEditor.switchProfile(MainActivity.this, kp, m.id);
                        ControlEditor.ControlProfileMeta copy = ControlEditor.createProfile(MainActivity.this, kp, m.name + " Copy", true);
                        if (copy != null) {
                            toast("Duplicated to " + copy.name);
                            renderControlLayoutsList();
                        }
                    } else if (which == 2) {
                        final EditText in = new EditText(MainActivity.this);
                        in.setText(m.name);
                        in.setSelection(in.getText().length());
                        in.setTextColor(UiKit.TEXT);
                        in.setSingleLine(true);
                        LinearLayout w = new LinearLayout(MainActivity.this);
                        w.setPadding(UiKit.dp(MainActivity.this, 18), UiKit.dp(MainActivity.this, 10), UiKit.dp(MainActivity.this, 18), UiKit.dp(MainActivity.this, 4));
                        w.addView(in);
                        new AlertDialog.Builder(MainActivity.this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle("Rename Layout")
                            .setView(w)
                            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d2, int w2) {
                                    if (ControlEditor.renameProfile(MainActivity.this, kp, m.id, in.getText().toString())) {
                                        toast("Renamed layout");
                                        renderControlLayoutsList();
                                    }
                                }
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                    } else if (which == 3) {
                        if (ControlEditor.deleteProfile(MainActivity.this, kp, m.id)) {
                            toast("Deleted " + m.name);
                            renderControlLayoutsList();
                        }
                    }
                }
            })
            .show();
    }

    void refreshHomeState() {
        LauncherStore.Account acc = store.getActiveAccount();
        homeAccountName.setText(acc.username);
        if (homeHeroBadgeName != null) homeHeroBadgeName.setText(acc.username);
        if (homeSkin3d != null) homeSkin3d.setUsername(acc.username);
        if (homeAccountHead != null) engine.loadSkinHead(acc.username, homeAccountHead);
        if (homeHeroAvatar != null) engine.loadSkinHead(acc.username, homeHeroAvatar);
        if ("microsoft".equals(acc.type)) {
            homeAccountTypeBadge.setText("Microsoft");
        } else if ("elyby".equals(acc.type)) {
            homeAccountTypeBadge.setText("Ely.by");
        } else {
            homeAccountTypeBadge.setText("Offline");
        }
        homeAccountTypeBadge.setTextColor(0xFFD4D4D8);
        homeAccountTypeBadge.setBackground(UiKit.rounded(this, 0x1AFFFFFF, 0x22FFFFFF, 999));

        LauncherStore.Profile p = store.getActiveProfile();
        homeDockProfileIcon.setIconId(p.icon);
        String loaderLabel = "fabric".equals(p.loader) ? "Fabric" : "Vanilla";
        int reqJavaHome = "26.3".equals(p.mcVersion) ? 25 : 21;
        if (homeHeroVerText != null) homeHeroVerText.setText(p.mcVersion);
        if (homeHeroLoaderPill != null) homeHeroLoaderPill.setText(loaderLabel);
        if (homeHeroJavaText != null) homeHeroJavaText.setText("Java " + reqJavaHome);
        if (homeProgressWrap != null) {
            homeProgressWrap.setVisibility((isBusy || runtimeInstalling) ? View.VISIBLE : View.GONE);
        }
        homeHeroTargetPill.setText(p.mcVersion + "  |  " + loaderLabel + "  |  Java " + reqJavaHome);
        if (homeLaunchSub != null) {
            LauncherStore.HardwareInfo hwNow = store.getHardwareInfo();
            homeLaunchSub.setText(String.format("RAM %.1f GB  ·  %s", hwNow.totalRamMb / 1024.0, "mc.minevex.site"));
        }
        if (modsProfileSub != null) {
            modsProfileSub.setText("Profile: " + p.name + " (" + p.mcVersion + " · " + p.loader + ")");
        }
        homeDockProfileName.setText(p.name);
        homeDockProfileName.requestLayout();
        homeDockProfileMeta.setText(loaderLabel + " " + p.mcVersion);

        // Render PC-style selectable profile cards strip inside Home hero
        if (homeProfilesStrip != null) {
            homeProfilesStrip.removeAllViews();
            List<LauncherStore.Profile> all = store.getProfiles();
            for (int i = 0; i < all.size(); i++) {
                final LauncherStore.Profile prof = all.get(i);
                final boolean supported = LauncherStore.isSupportedMcVersion(prof.mcVersion);
                final boolean isActive = supported && prof.id.equals(p.id);
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackground(UiKit.rounded(this,
                    isActive ? 0xDD1A1536 : 0xCC141417,
                    isActive ? UiKit.ACCENT : UiKit.BORDER, 10));
                card.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6));
                card.setAlpha(supported ? 1f : 0.42f);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                );
                if (i > 0) cLp.leftMargin = UiKit.dp(this, 7);

                MinecraftIcons.BlockIconView ic = new MinecraftIcons.BlockIconView(this, prof.icon);
                LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(UiKit.dp(this, 22), UiKit.dp(this, 22));
                icLp.rightMargin = UiKit.dp(this, 7);
                card.addView(ic, icLp);

                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.addView(makeText(prof.name, 10f, UiKit.TEXT, true));
                String pLoader = "fabric".equals(prof.loader) ? "Fabric" : "Vanilla";
                col.addView(makeText(pLoader + " " + prof.mcVersion, 8.5f, isActive ? UiKit.ACCENT_LIGHT : UiKit.MUTED, false));
                card.addView(col);

                UiKit.attachSpringTouch(card);
                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!supported) {
                            toast("MC " + prof.mcVersion + " is disabled. Supported: 26.3, 1.21.11, and 1.21.1.");
                            return;
                        }
                        store.setActiveProfile(prof.id);
                        refreshHomeState();
                    }
                });
                homeProfilesStrip.addView(card, cLp);
            }
        }

        int reqJava = MinecraftInstaller.requiresJava25(p.mcVersion) ? 25 : 21;
        boolean jreReady = MinecraftInstaller.isJreInstalledForVersion(this, p.mcVersion);
        if (homeRuntimeNoticePill != null) {
            homeRuntimeNoticePill.setText("Java " + reqJava + " Runtime required (Rust FastDL) — Tap to download or press LAUNCH GAME");
            homeRuntimeNoticePill.setVisibility(jreReady ? View.GONE : View.VISIBLE);
        }
        if (!isBusy && !runtimeInstalling && homeProgressText != null) {
            if (!jreReady) {
                homeProgressText.setText("Java " + reqJava + " Runtime not installed · Auto-downloads on LAUNCH GAME");
                homeProgressText.setTextColor(0xFFFCD34D);
            } else {
                homeProgressText.setTextColor(UiKit.MUTED);
                CharSequence cur = homeProgressText.getText();
                if (cur != null && cur.toString().startsWith("Java ")) {
                    homeProgressText.setText("Ready to sync & launch");
                }
            }
        }

        String[] keys = new String[] { "ultra-low", "low-end", "balanced", "competitive", "best" };
        for (int i = 0; i < 5; i++) {
            if (presetTabs[i] != null) {
                boolean sel = keys[i].equals(p.preset);
                UiKit.applySegmentStyle(presetTabs[i], sel);
            }
        }
    }

    private String formatPreset(String p) {
        if ("ultra-low".equals(p)) return "4GB Boost";
        if ("low-end".equals(p)) return "Low-End";
        if ("competitive".equals(p)) return "Competitive";
        if ("best".equals(p)) return "Best Startup";
        return "Balanced";
    }

    void applyPreset(String presetKey) {
        LauncherStore.Profile p = store.getActiveProfile();
        p.preset = presetKey;
        if ("best".equals(presetKey)) {
            int[] tuning = store.applyBestStartupTuning();
            store.setJvmArgs(LauncherStore.JVM_UNIVERSAL);
            store.upsertProfile(p);
            MinecraftEngine.writeOptimizedOptionsTxt(store.getProfileDir(p), presetKey);
            refreshHomeState();
            toast("Best Startup for this device: " + tuning[0] + " MB heap, " + tuning[1] + "% render scale");
            return;
        }
        if ("ultra-low".equals(presetKey)) {
            store.setRenderScalePct(75);
            store.setJvmArgs(LauncherStore.JVM_LOW_END + " -XX:SoftRefLRUPolicyMSPerMB=0 -XX:MaxGCPauseMillis=25");
        } else if ("low-end".equals(presetKey)) {
            store.setJvmArgs(LauncherStore.JVM_LOW_END);
        } else {
            store.setJvmArgs(LauncherStore.JVM_UNIVERSAL);
        }
        store.upsertProfile(p);
        MinecraftEngine.writeOptimizedOptionsTxt(store.getProfileDir(p), presetKey);
        refreshHomeState();
        toast("Applied " + formatPreset(presetKey) + " optimization preset");
    }

    void openLatestLog() {
        try {
            File f = LauncherLog.file(this);
            if (!f.exists()) {
                LauncherLog.append(this, "LOG", "Open log pressed; file not created yet");
                toast("No log yet. Open the app or press PLAY first.");
                return;
            }
            Uri uri = Uri.parse("content://" + MinevexFileProvider.AUTHORITY + "/latest.log");
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "text/plain");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        } catch (Exception e) {
            toast("Could not open log: " + e.getMessage());
        }
    }

    private FrameLayout makeTopIconTile(String iconName, int tintColor, final String tooltipText, View.OnClickListener click) {
        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(UiKit.rounded(this, UiKit.BG_CARD, UiKit.BORDER, 9));
        int sz = UiKit.dp(this, 32);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sz, sz);
        lp.leftMargin = UiKit.dp(this, 6);
        tile.setLayoutParams(lp);
        UiKit.VectorIconView iv = new UiKit.VectorIconView(this, iconName, tintColor);
        int icSz = UiKit.dp(this, 16);
        tile.addView(iv, new FrameLayout.LayoutParams(icSz, icSz, Gravity.CENTER));
        UiKit.attachSpringTouch(tile);
        tile.setOnClickListener(click);
        tile.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                toast(tooltipText);
                return true;
            }
        });
        return tile;
    }

    void onServerStatus(boolean online, int players, int maxPlayers, String icon) {
        if (homeServerPlayersBadge != null) {
            if (online) {
                String txt = maxPlayers > 0 ? ("● " + players + "/" + maxPlayers + " online") : ("● " + players + " online");
                homeServerPlayersBadge.setText(txt);
                homeServerPlayersBadge.setTextColor(UiKit.GREEN);
                homeServerPlayersBadge.setBackground(UiKit.rounded(this, 0x3322C55E, 0x8822C55E, 6));
            } else {
                homeServerPlayersBadge.setText("● Offline");
                homeServerPlayersBadge.setTextColor(0xFFFCA5A5);
                homeServerPlayersBadge.setBackground(UiKit.rounded(this, 0x33EF4444, 0x88EF4444, 6));
            }
        }
        onServerIcon(icon);
    }

    void onServerIcon(String icon) {
        if (homeServerIcon == null || icon == null || icon.length() == 0) return;
        android.graphics.Bitmap bmp = DataImageLoader.decode(icon);
        if (bmp != null) {
            homeServerIcon.setImageBitmap(bmp);
            DataImageLoader.save(this, bmp);
        }
    }

    // ==================== STANDALONE LAUNCH & ERROR DIAGNOSTICS ====================

    private int launchGeneration = 0;
    private String busyProfileKey = "";

    private static boolean requiresJava25(String mcVersion) {
        if (mcVersion == null) return false;
        String v = mcVersion.trim();
        String[] parts = v.split("\\.");
        if (parts.length == 0) return false;
        try {
            int first = Integer.parseInt(parts[0].replaceAll("[^0-9].*", ""));
            if (first >= 26) return true;
            if (first == 1 && parts.length >= 2) {
                int second = Integer.parseInt(parts[1].replaceAll("[^0-9].*", ""));
                if (second >= 26) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    void startStandaloneLaunch(final String serverAddress) {
        final LauncherStore.Profile active = store.getActiveProfile();
        String appBlock = LauncherControl.appBlockReason(this);
        if (appBlock != null) {
            showErrorDialog("Version Disabled", "This launcher version can no longer be used.\n\n" + appBlock, "");
            return;
        }
        String mcBlock = LauncherControl.mcBlockReason(this, active.mcVersion);
        if (mcBlock != null) {
            showErrorDialog("Version Disabled", "Minecraft " + active.mcVersion + " is currently disabled.\n\n" + mcBlock, "");
            return;
        }
        // MC 26.3 is now natively supported via ARM64 OpenJDK 25! Only warn on unsupported legacy/untested versions.
        if (!LauncherStore.isSupportedMcVersion(active.mcVersion)) {
            LauncherLog.append(this, "PREFLIGHT", "Blocked unsupported MC version on Android: " + active.mcVersion);
            LinearLayout warnBody = new LinearLayout(this);
            warnBody.setOrientation(LinearLayout.VERTICAL);
            warnBody.addView(makeText(
                "Minecraft " + active.mcVersion + " is not in the verified Minevex Android matrix.\n\n"
                + "Supported versions: Minecraft 26.3 (Java 25 + Full Optimizer) and Minecraft 1.21.11 (Java 21 + Minevex Core).",
                11.5f, UiKit.TEXT, false));
            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            btns.setGravity(Gravity.END);
            btns.setPadding(0, UiKit.dp(this, 14), 0, 0);
            TextView cancelBtn = makeCompactButton("Cancel", false);
            TextView switchBtn = makeCompactButton("Switch to 1.21.11 (STABLE)", true);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.leftMargin = UiKit.dp(this, 8);
            btns.addView(cancelBtn);
            btns.addView(switchBtn, sLp);
            warnBody.addView(btns);
            final Dialog dlg = showMinevexDialog("Unsupported Version", "Use Minecraft 26.3 or 1.21.11", warnBody);
            cancelBtn.setOnClickListener(new DismissDialogListener(dlg));
            switchBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dlg.dismiss();
                    active.mcVersion = "1.21.11";
                    store.upsertProfile(active);
                    renderProfilesList();
                    refreshHomeState();
                    toast("Switched " + active.name + " to Minecraft 1.21.11 (STABLE). Launching...");
                    startStandaloneLaunch(serverAddress);
                }
            });
            return;
        }
        final String reqKey = active.id + "|" + active.mcVersion + "|" + active.loader;
        if (isBusy) {
            if (reqKey.equals(busyProfileKey)) {
                LauncherLog.append(this, "PLAY", "Duplicate launch ignored: install busy profile=" + active.id
                        + " mc=" + active.mcVersion + " renderer=" + store.getRendererMode());
                return;
            }
            LauncherLog.append(this, "PLAY", "Superseding busy install (" + busyProfileKey + ") with new target (" + reqKey + ")");
            launchGeneration++;
            isBusy = false;
        }

        final boolean skipModPreflight;
        if (modPreflightPassed) {
            modPreflightPassed = false;
            skipModPreflight = true;
        } else {
            skipModPreflight = false;
        }

        jrePromptConfirmed = false;
        isBusy = true;
        busyProfileKey = reqKey;
        final int myGen = ++launchGeneration;
        if (homeSkin3d != null) homeSkin3d.setAnimationPaused(true);
        if (homeProgressWrap != null) homeProgressWrap.setVisibility(View.VISIBLE);
        homePlayLabel.setText("...");
        homePlayBtn.setAlpha(0.78f);
        homeProgressBar.setProgress(2);
        homeProgressText.setText("Checking mods & runtime...");

        // Offload ALL disk/zip/log/IPC preflight off the Main UI Thread so PLAY never lags or ANRs!
        final MainActivity act = this;
        Thread preflightThread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    if (!skipModPreflight) {
                        try {
                            final File modsDirForScan = new File(store.getProfileDir(active), "mods");
                            List<ModPreflight.Issue> found = ModPreflight.scan(modsDirForScan, active.mcVersion, active.loader);
                            // Mali + VulkanMod is auto-detected and auto-fixed (no dialog every
                            // launch): disable the Vulkan renderer mods and continue on MobileGlues.
                            for (int i = 0; i < found.size(); i++) {
                                if ("vulkan-mali-android".equals(found.get(i).id)) {
                                    int n = ModPreflight.autoDisableVulkanOnMali(modsDirForScan);
                                    if (n > 0) {
                                        LauncherLog.append(act, "PREFLIGHT", "Mali GPU + Vulkan renderer mod detected: auto-disabled "
                                                + n + " jar(s) (.disabled), continuing on MobileGlues");
                                    }
                                    found.remove(i);
                                    i--;
                                }
                            }
                            final List<ModPreflight.Issue> shown = new java.util.ArrayList<ModPreflight.Issue>();
                            for (int i = 0; i < found.size(); i++) {
                                if (!settingsPrefs().getBoolean(ModPreflight.ignoreKey(found.get(i).id), false)) shown.add(found.get(i));
                            }
                            if (!shown.isEmpty()) {
                                LauncherLog.append(act, "PREFLIGHT", "Mod warnings shown: " + shown.size() + " first=" + shown.get(0).id);
                                runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        if (myGen != launchGeneration) return;
                                        isBusy = false;
                                        homePlayLabel.setText("LAUNCH GAME");
                                        homePlayBtn.setAlpha(1f);
                                        homeProgressBar.setProgress(0);
                                        homeProgressText.setText("Mod check requires review");
                                        if (homeSkin3d != null) homeSkin3d.setAnimationPaused(false);
                                        showModPreflightDialog(active, modsDirForScan, shown, serverAddress);
                                    }
                                });
                                return;
                            }
                        } catch (Throwable t) {
                            LauncherLog.append(act, "PREFLIGHT", "Mod scan skipped: " + t);
                        }
                    }

                    LogcatCapture.inspectGameExit(act, null, true);
                    if (isGameSessionActive()) {
                        org.json.JSONObject marker = CrossProcessFlags.read(act, CrossProcessFlags.SESSION_FILE);
                        long ts = marker == null ? 0L : marker.optLong("timestamp", 0L);
                        long age = ts > 0 ? (System.currentTimeMillis() - ts) : Long.MAX_VALUE;
                        boolean stale = age > 120000L;
                        if (!stale) {
                            try {
                                android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                                if (am != null) {
                                    List<android.app.ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
                                    boolean foundGame = false;
                                    if (procs != null) {
                                        for (android.app.ActivityManager.RunningAppProcessInfo p : procs) {
                                            if (p != null && (getPackageName() + ":game").equals(p.processName)) {
                                                foundGame = true;
                                                break;
                                            }
                                        }
                                    }
                                    if (!foundGame) stale = true;
                                }
                            } catch (Throwable ignored) {}
                        }
                        if (stale) {
                            LauncherLog.append(act, "PLAY", "Stale game session cleared: ageMs=" + age
                                    + " profile=" + active.id + " mc=" + active.mcVersion);
                            CrossProcessFlags.delete(act, CrossProcessFlags.SESSION_FILE);
                        } else {
                            LauncherLog.append(act, "PLAY", "Duplicate launch ignored: active session profile=" + active.id
                                    + " mc=" + active.mcVersion + " renderer=" + store.getRendererMode());
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    if (myGen != launchGeneration) return;
                                    isBusy = false;
                                    if (homeProgressWrap != null) homeProgressWrap.setVisibility(View.GONE);
                                    homePlayLabel.setText("PLAY");
                                    homePlayBtn.setAlpha(1f);
                                    homeProgressBar.setProgress(0);
                                    if (homeSkin3d != null) homeSkin3d.setAnimationPaused(false);
                                    toast("A game is already launching or running. If it crashed, wait a moment and try again.");
                                }
                            });
                            return;
                        }
                    }

                    final String preflightError = preflightLaunchEnvironment(active);
                    if (preflightError != null) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (myGen != launchGeneration) return;
                                if (homeSkin3d != null) homeSkin3d.setAnimationPaused(false);
                                failLaunchPreflight(preflightError);
                            }
                        });
                        return;
                    }

                    final boolean jreMissing = !MinecraftInstaller.isJreInstalledForVersion(act, active.mcVersion);
                    final int reqJavaMajor = MinecraftInstaller.requiresJava25(active.mcVersion) ? 25 : 21;
                    LauncherLog.append(act, "PLAY", "Play pressed: profile=" + active.id + " name=" + active.name
                            + " mc=" + active.mcVersion + " loader=" + active.loader + " preset=" + active.preset
                            + " renderer=" + resolveLaunchRenderer(active) + " jre" + reqJavaMajor + "=" + !jreMissing
                            + " jarExists=" + store.getVersionJar(active.mcVersion).exists()
                            + " jarBytes=" + store.getVersionJar(active.mcVersion).length()
                            + " safeMode=" + store.isSafeMode()
                            + " jreWillDownload=" + jreMissing);
                    if (jreMissing) {
                        LauncherLog.append(act, "PREFLIGHT", "Java " + reqJavaMajor + " runtime missing; triggering existing installer"
                                + " download path (no :game start until ready)");
                    }

                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (myGen != launchGeneration || isFinishing()) return;
                            homePlayLabel.setText(jreMissing ? ("JAVA " + reqJavaMajor + "...") : "INSTALLING...");
                            homeProgressBar.setProgress(3);
                            homeProgressText.setText(jreMissing
                                    ? ("Auto-downloading Java " + reqJavaMajor + " via Rust FastDL...")
                                    : "Starting fast parallel install...");
                            engine.prepareAndLaunchStandalone(act, active, serverAddress, new StandaloneLaunchCb(act, myGen));
                        }
                    });
                } catch (final Throwable t) {
                    LauncherLog.append(act, "LAUNCH_ERROR", "Preflight thread error: " + t);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (myGen != launchGeneration) return;
                            onLaunchError(t.getMessage() != null ? t.getMessage() : t.toString());
                        }
                    });
                }
            }
        }, "minevex-play-preflight");
        preflightThread.setDaemon(true);
        preflightThread.start();
    }

    private void showModPreflightDialog(final LauncherStore.Profile active, final File modsDir,
                                        final List<ModPreflight.Issue> issues, final String serverAddress) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final List<android.widget.CheckBox> boxes = new java.util.ArrayList<android.widget.CheckBox>();
        boolean anyFix = false;
        String firstFix = null;
        int fixCount = 0;
        for (int i = 0; i < issues.size(); i++) {
            ModPreflight.Issue it = issues.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(UiKit.rounded(this, 0xFF111C33, UiKit.BORDER, 8));
            int p = UiKit.dp(this, 9);
            card.setPadding(p, p, p, p);
            card.addView(makeText((it.critical ? "WILL LIKELY CRASH" : "WARNING"), 9f,
                    it.critical ? 0xFFFB7185 : 0xFFFBBF24, true));
            card.addView(makeText(it.title, 12.5f, UiKit.TEXT, true));
            TextView msg = makeText(it.message, 10.5f, UiKit.MUTED, false);
            msg.setPadding(0, UiKit.dp(this, 3), 0, UiKit.dp(this, 4));
            card.addView(msg);
            StringBuilder sug = new StringBuilder("Suggested fixes:");
            for (int k = 0; k < it.suggestions.size(); k++) sug.append("\n- ").append(it.suggestions.get(k));
            card.addView(makeText(sug.toString(), 10.5f, 0xFFCBD5E1, false));
            android.widget.CheckBox cb = new android.widget.CheckBox(this);
            cb.setText("Do not ask me about this again");
            cb.setTextSize(10.5f);
            cb.setTextColor(UiKit.MUTED);
            boxes.add(cb);
            card.addView(cb);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = UiKit.dp(this, 6);
            list.addView(card, clp);
            if (it.fixLabel != null && !it.disableFiles.isEmpty()) {
                anyFix = true;
                fixCount++;
                if (firstFix == null) firstFix = it.fixLabel;
            }
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(list);
        int maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.5f);
        body.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END);
        btns.setPadding(0, UiKit.dp(this, 10), 0, 0);
        TextView cancelBtn = makeCompactButton("Cancel", false);
        TextView playBtn = makeCompactButton("Continue playing", false);
        btns.addView(cancelBtn);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = UiKit.dp(this, 8);
        btns.addView(playBtn, gap);
        TextView fixBtn = null;
        if (anyFix) {
            fixBtn = makeCompactButton(fixCount == 1 ? firstFix : "Apply fixes & play", true);
            LinearLayout.LayoutParams gap2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            gap2.leftMargin = UiKit.dp(this, 8);
            btns.addView(fixBtn, gap2);
        }
        body.addView(btns);

        final Dialog dlg = showMinevexDialog("Heads up before you play",
                issues.size() == 1 ? "We found a mod problem that can crash the game"
                        : "We found " + issues.size() + " mod problems that can crash the game", body);
        cancelBtn.setOnClickListener(new DismissDialogListener(dlg));
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                saveModPreflightIgnores(issues, boxes);
                dlg.dismiss();
                modPreflightPassed = true;
                startStandaloneLaunch(serverAddress);
            }
        });
        if (fixBtn != null) {
            fixBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    saveModPreflightIgnores(issues, boxes);
                    int n = ModPreflight.applyFixes(modsDir, issues);
                    LauncherLog.append(MainActivity.this, "PREFLIGHT", "Disabled " + n + " mod file(s) by player choice");
                    if (n > 0) toast(n + " mod file(s) disabled (.disabled). Re-enable them any time in the profile folder.");
                    dlg.dismiss();
                    modPreflightPassed = true;
                    startStandaloneLaunch(serverAddress);
                }
            });
        }
    }

    private void saveModPreflightIgnores(List<ModPreflight.Issue> issues, List<android.widget.CheckBox> boxes) {
        android.content.SharedPreferences.Editor ed = settingsPrefs().edit();
        for (int i = 0; i < issues.size() && i < boxes.size(); i++) {
            if (boxes.get(i).isChecked()) ed.putBoolean(ModPreflight.ignoreKey(issues.get(i).id), true);
        }
        ed.apply();
    }

    private void showThirdPartyLicensesDialog() {
        StringBuilder sb = new StringBuilder();
        String[] assetFiles = new String[] { "THIRD_PARTY_NOTICES.md", "LICENSE-GPL3.txt" };
        for (int i = 0; i < assetFiles.length; i++) {
            try {
                java.io.InputStream in = getAssets().open(assetFiles[i]);
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8"));
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
                br.close();
                sb.append('\n');
            } catch (Throwable ignored) {}
        }
        String text = sb.length() > 0 ? sb.toString() : "Third-party license notices are available at https://minevex.site/dmca";
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        TextView tv = makeText(text, 9.8f, UiKit.MUTED, false);
        tv.setTextIsSelectable(true);
        sv.addView(tv);
        int maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.55f);
        body.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));
        TextView okBtn = makeCompactButton("Close", true);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.gravity = Gravity.END;
        bLp.topMargin = UiKit.dp(this, 8);
        body.addView(okBtn, bLp);
        Dialog dlg = showMinevexDialog("Third-Party Licenses & Attribution",
                "Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.", body);
        okBtn.setOnClickListener(new DismissDialogListener(dlg));
    }

    void resetModPreflightIgnores() {
        android.content.SharedPreferences.Editor ed = settingsPrefs().edit();
        for (int i = 0; i < ModPreflight.ALL_IDS.length; i++) ed.remove(ModPreflight.ignoreKey(ModPreflight.ALL_IDS[i]));
        ed.apply();
        toast("Mod warnings will show again before launch");
    }

    /** On-device checks only. No network work runs on the UI thread. */
    private String preflightLaunchEnvironment(LauncherStore.Profile profile) {
        File jreDir = MinecraftInstaller.getJreDirForVersion(this, profile.mcVersion);
        boolean jreReady = MinecraftInstaller.isJreInstalledForVersion(this, profile.mcVersion);
        LauncherLog.append(this, "PREFLIGHT", "jreDir=" + jreDir.getAbsolutePath()
                + " ready=" + jreReady
                + " marker=" + new File(jreDir, ".ready").exists()
                + " modulesBytes=" + new File(jreDir, "lib/modules").length());

        String renderer = resolveLaunchRenderer(profile);
        String requiredLib = rendererLibraryFor(renderer);
        String nativeDir = getApplicationInfo().nativeLibraryDir;
        File rendererLib = new File(nativeDir, requiredLib);
        LauncherLog.append(this, "PREFLIGHT", "renderer=" + renderer
                + " requiredLib=" + requiredLib
                + " path=" + rendererLib.getAbsolutePath()
                + " exists=" + rendererLib.isFile()
                + " nativeLibDir=" + nativeDir);
        if (!rendererLib.isFile()) {
            return "Required renderer library " + requiredLib + " is missing from this installation ("
                    + rendererLib.getAbsolutePath() + "). OpenGL/renderer libraries are bundled in "
                    + "the Minevex Mobile APK and are not downloaded at runtime. Fix: uninstall and "
                    + "reinstall the official ARM64 Minevex Mobile APK for this device, then press "
                    + "PLAY again. Do not use a modified or split APK.";
        }
        return null;
    }

    /** Mirrors MinecraftInstaller's renderer resolution so the check targets the exact same native library. */
    private String resolveLaunchRenderer(LauncherStore.Profile profile) {
        String pref = store.getRendererMode();
        String mcVer = profile != null ? profile.mcVersion : "";
        boolean legacy = mcVer.startsWith("1.8") || mcVer.startsWith("1.12") || mcVer.startsWith("1.16");
        if (legacy) return "opengles2";
        boolean hasMobileGlues = new File(getApplicationInfo().nativeLibraryDir, "libmobileglues.so").isFile();
        if ("auto".equals(pref) || pref == null || pref.length() == 0) {
            return hasMobileGlues ? "mobileglues" : "opengles3_ltw";
        }
        // Mirror MinecraftInstaller: with a shader pack present, LTW/GL4ES cannot run Iris
        // pipelines (crash on enable), so MobileGlues wins over an explicit LTW/GL4ES pick.
        if (hasMobileGlues && profile != null && store != null
                && ("opengles3_ltw".equals(pref) || "opengles2".equals(pref))) {
            File[] spFiles = new File(store.getProfileDir(profile), "shaderpacks").listFiles();
            if (spFiles != null) {
                for (File f : spFiles) {
                    if (f.isFile() && f.getName().toLowerCase(java.util.Locale.US).endsWith(".zip")) return "mobileglues";
                }
            }
        }
        // Mirror MinecraftInstaller: honor an explicit choice when its native library exists.
        String lib = rendererLibraryFor(pref);
        if (lib != null && new File(getApplicationInfo().nativeLibraryDir, lib).isFile()) return pref;
        return hasMobileGlues ? "mobileglues" : "opengles3_ltw";
    }

    /** Matches JREUtils.loadGraphicsLibrary(): one .so per renderer, loaded from nativeLibDir. */
    private static String rendererLibraryFor(String renderer) {
        if ("mobileglues".equals(renderer)) return "libmobileglues.so";
        if ("opengles3_ltw".equals(renderer)) return "libltw.so";
        if ("vulkan_zink".equals(renderer)) return "libOSMesa.so";
        return "libgl4es_114.so";
    }

    private void failLaunchPreflight(String message) {
        isBusy = false;
        if (homeProgressWrap != null) homeProgressWrap.setVisibility(View.GONE);
        homePlayLabel.setText("PLAY");
        homePlayBtn.setAlpha(1f);
        homeProgressBar.setProgress(0);
        homeProgressText.setText("Setup required: " + message);
        LauncherLog.append(this, "PREFLIGHT_ERROR", message);
        showErrorDialog("Runtime Setup Required", message,
                "renderer=" + resolveLaunchRenderer(store.getActiveProfile())
                        + " nativeLibDir=" + getApplicationInfo().nativeLibraryDir);
    }

    void showJreMissingDialog(final String serverAddress) {
        final int reqMajor = MinecraftInstaller.requiresJava25(store.getActiveProfile().mcVersion) ? 25 : 21;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(makeText(
            "Java " + reqMajor + " Runtime is NOT installed on your device yet.\n\n"
            + "Minevex Mobile will download and install ARM64 OpenJDK " + reqMajor + " using the native Rust FastDL engine (~60 MB one-time download).\n\n"
            + "Keep the launcher open on Wi-Fi or stable data until the install finishes.",
            11.5f, UiKit.TEXT, false));
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = UiKit.dp(this, 12);
        TextView cancelBtn = makeCompactButton("Cancel", false);
        TextView installBtn = makeCompactButton("Download Java " + reqMajor + " & Play", true);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        iLp.leftMargin = UiKit.dp(this, 8);
        btns.addView(cancelBtn);
        btns.addView(installBtn, iLp);
        body.addView(btns, bLp);
        final Dialog dlg = showMinevexDialog("Java " + reqMajor + " Runtime Not Installed", "One-time Rust FastDL setup", body);
        cancelBtn.setOnClickListener(new DismissDialogListener(dlg));
        installBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { dlg.dismiss(); } catch (Exception ignored) {}
                jrePromptConfirmed = true;
                startStandaloneLaunch(serverAddress);
            }
        });
    }

    void onLaunchProgress(int pct, String stage) {
        homeProgressBar.setProgress(pct);
        homeProgressText.setText(stage);
        if (pct >= 98) homePlayLabel.setText("BOOTING...");
    }

    void onLaunchReady(MinecraftInstaller.LaunchSpec spec) {
        if (homeProgressWrap != null) homeProgressWrap.setVisibility(View.GONE);
        homePlayLabel.setText("PLAY");
        homePlayBtn.setAlpha(1f);
        homeProgressBar.setProgress(100);
        homeProgressText.setText("Launching Minecraft " + spec.mcVersion + "...");
        if (homeSkin3d != null) homeSkin3d.setAnimationPaused(true);

        LauncherStore.Profile active = store.getActiveProfile();
        boolean markerWritten = false;
        try {
            // Launch-only guard: cap this spec's heap to a safe share of currently
            // available memory. The saved heap preference is left untouched.
            spec.heapMb = store.resolveLaunchHeapMb();

            // Every launch owns its own spec file. The timestamp plus sequence keeps two
            // launches in the same millisecond from sharing one path.
            String specName = "current_launch_spec_" + System.currentTimeMillis() + "_"
                    + LAUNCH_SPEC_SEQ.incrementAndGet() + ".json";
            File specFile = new File(getFilesDir(), specName);
            java.io.FileOutputStream fos = new java.io.FileOutputStream(specFile);
            try {
                fos.write(spec.toJson().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                fos.flush();
            } finally {
                fos.close();
            }

            // Claim the session before starting :game. GameActivity overwrites this marker
            // with its own RUNNING state once it is alive; until then this blocks a second
            // PLAY from launching another GameActivity in the startup gap.
            writeLaunchIntentMarker(spec, active);
            markerWritten = true;

            Intent intent = new Intent(this, GameActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            intent.putExtra(GameActivity.EXTRA_LAUNCH_SPEC, specFile.getAbsolutePath());
            startActivity(intent);
            LauncherLog.append(this, "PLAY", "Launch intent sent: profile=" + active.id
                    + " mc=" + spec.mcVersion + " renderer=" + spec.renderer
                    + " loader=" + spec.loader + " spec=" + specFile.getName());
            if (homePlayBtn != null) {
                homePlayBtn.postDelayed(new Runnable() {
                    @Override public void run() { isBusy = false; }
                }, 1500L);
            } else {
                isBusy = false;
            }
        } catch (Exception e) {
            // Nothing owns the session now: release both the button and the marker so PLAY
            // can be pressed again without restarting the app.
            if (markerWritten) clearLaunchIntentMarker();
            isBusy = false;
            LauncherLog.append(this, "LAUNCH_ERROR", "Launch intent failed: profile=" + active.id
                    + " mc=" + spec.mcVersion + " renderer=" + spec.renderer);
            showErrorDialog("Launch Error", e.getMessage(), e.toString());
        }
    }

    void onLaunchError(String msg) {
        isBusy = false;
        if (homeProgressWrap != null) homeProgressWrap.setVisibility(View.GONE);
        homePlayLabel.setText("PLAY");
        homePlayBtn.setAlpha(1f);
        homeProgressText.setText("Error: " + msg);
        if (homeSkin3d != null) homeSkin3d.setAnimationPaused(false);
        LauncherLog.append(this, "LAUNCH_ERROR", msg);
        showErrorDialog("Install / Launch Error", msg, "");
    }

    /** Admin-pushed launcher control: blocking Minevex card for disabled app versions,
     *  otherwise the newest unseen launcher announcement (once per dismissal). */
    void showLauncherControlDialogs() {
        if (isFinishing() || isDestroyed()) return;
        String appBlock = LauncherControl.appBlockReason(this);
        if (appBlock != null) {
            showLauncherNotice(
                "VERSION DISABLED",
                "This version can no longer be used",
                "Minevex Launcher " + LauncherStore.APP_VERSION + " is disabled by the Minevex team.\n\n" + appBlock
                    + "\n\nPlease update to the latest release to keep playing.",
                0xFFFB7185, 0x33F43F5E, 0x66F43F5E,
                "Open download page", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://minevex.site/client/mobile")));
                        } catch (Throwable ignored) {}
                    }
                },
                "Close", new View.OnClickListener() {
                    @Override public void onClick(View v) { finishAffinity(); }
                },
                false, null);
            return;
        }
        for (final String[] ann : LauncherControl.announcements(this)) {
            if (!LauncherControl.isAnnDismissed(this, ann[0])) {
                String type = ann.length > 3 && ann[3] != null ? ann[3].toLowerCase() : "info";
                int fg = 0xFFC4B5FD, bg = UiKit.ACCENT_WASH, border = UiKit.ACCENT;
                String pill = "UPDATE";
                if ("maintenance".equals(type)) { fg = 0xFFFCD34D; bg = 0x1AF59E0B; border = 0x66F59E0B; pill = "MAINTENANCE"; }
                else if ("warning".equals(type)) { fg = 0xFFFB7185; bg = 0x1AF43F5E; border = 0x66F43F5E; pill = "WARNING"; }
                else if ("update".equals(type)) { pill = "UPDATE"; }
                else { fg = 0xFF7DD3FC; bg = 0x1A38BDF8; border = 0x6638BDF8; pill = "INFO"; }
                final String annId = ann[0];
                showLauncherNotice(
                    pill,
                    ann[1],
                    ann[2],
                    fg, bg, border,
                    "Got it", null, null, null,
                    true, new Runnable() {
                        @Override public void run() {
                            LauncherControl.dismissAnnouncement(MainActivity.this, annId);
                        }
                    });
                break; // one at a time; next launch shows the next unseen one
            }
        }
    }

    /** Minevex-styled notice card (same obsidian/violet language as showMinevexDialog,
     *  plus a type pill, panel body and PC-style footer buttons). primary/secondary
     *  listeners run after dismiss when non-null; onDismiss always runs on close. */
    private void showLauncherNotice(final String pill, String title, String bodyText,
                                    int pillFg, int pillBg, int pillBorder,
                                    String primaryLabel, final View.OnClickListener primaryAction,
                                    String secondaryLabel, final View.OnClickListener secondaryAction,
                                    boolean cancelable, final Runnable onDismiss) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.rounded(this, 0xFF111115, 0x26FFFFFF, 14));
        card.setClipToOutline(true);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(this, 14);
        inner.setPadding(pad, UiKit.dp(this, 12), pad, pad);

        // Eyebrow + type pill row (matches PC announcement banner chip).
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView eyebrow = makeText("MINEVEX LAUNCHER", 9f, UiKit.DIM, true);
        eyebrow.setLetterSpacing(0.14f);
        topRow.addView(eyebrow, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView pillTv = makeText(pill, 8.5f, pillFg, true);
        pillTv.setBackground(UiKit.rounded(this, pillBg, pillBorder, 999));
        pillTv.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 3), UiKit.dp(this, 8), UiKit.dp(this, 3));
        topRow.addView(pillTv);
        inner.addView(topRow);

        TextView heading = makeText(title, 16f, UiKit.TEXT, true);
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.topMargin = UiKit.dp(this, 8);
        inner.addView(heading, headLp);

        // Body panel: surface fill + hairline, scrollable for long announcements.
        ScrollView scroller = new ScrollView(this);
        scroller.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, UiKit.BORDER, UiKit.RADIUS_PANEL_DP));
        TextView bodyTv = makeText(bodyText, 11.5f, UiKit.TEXT_SECONDARY, false);
        bodyTv.setLineSpacing(0f, 1.25f);
        bodyTv.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 10), UiKit.dp(this, 11), UiKit.dp(this, 10));
        scroller.addView(bodyTv, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scLp.topMargin = UiKit.dp(this, 10);
        scLp.height = Math.min(UiKit.dp(this, 220), Math.max(UiKit.dp(this, 54), bodyText.length() > 260 ? UiKit.dp(this, 220) : ViewGroup.LayoutParams.WRAP_CONTENT));
        inner.addView(scroller, scLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = UiKit.dp(this, 12);
        inner.addView(actions, actLp);
        card.addView(inner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(card);
        dialog.setCancelable(cancelable);
        dialog.setCanceledOnTouchOutside(cancelable);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            int width = Math.min(UiKit.dp(this, 360), (int) (metrics.widthPixels * 0.86f));
            win.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface d) {
                if (onDismiss != null) onDismiss.run();
            }
        });

        if (secondaryLabel != null) {
            TextView secBtn = makeCompactButton(secondaryLabel, false);
            LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            secLp.rightMargin = UiKit.dp(this, 8);
            actions.addView(secBtn, secLp);
            secBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dialog.dismiss();
                    if (secondaryAction != null) secondaryAction.onClick(v);
                }
            });
        }
        TextView primBtn = makeCompactButton(primaryLabel, true);
        actions.addView(primBtn);
        primBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialog.dismiss();
                if (primaryAction != null) primaryAction.onClick(v);
            }
        });
        dialog.show();
    }

    void showErrorDialog(String context, String message, String rawLog) {
        LauncherLog.append(this, "DIALOG", context + " :: " + message);
        SafetyGuard.ErrorReport rep = diagnoseFromEvidence(context, message, rawLog);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        TextView headline = new TextView(this);
        headline.setText(message);
        headline.setTextColor(0xFFFCA5A5);
        headline.setTextSize(11.5f);
        headline.setBackground(UiKit.rounded(this, 0x55212A3A, 0xFF7F1D2E, UiKit.RADIUS_PANEL_DP));
        headline.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 8), UiKit.dp(this, 9), UiKit.dp(this, 8));
        body.addView(headline);

        TextView fixLabel = makeText("Suggested Fix", 11f, UiKit.ACCENT, true);
        LinearLayout.LayoutParams flLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flLp.topMargin = UiKit.dp(this, 10);
        body.addView(fixLabel, flLp);
        TextView fix = makeText(rep.summary + "\n" + rep.suggestedFix, 11f, 0xFFCBD5E1, false);
        body.addView(fix, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroller = new ScrollView(this);
        scroller.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, UiKit.BORDER, UiKit.RADIUS_PANEL_DP));
        TextView detail = makeText(rep.technicalDetail, 9.5f, 0xFF94A3B8, false);
        detail.setTypeface(android.graphics.Typeface.MONOSPACE);
        detail.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 8), UiKit.dp(this, 8), UiKit.dp(this, 8));
        scroller.addView(detail, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scLp.topMargin = UiKit.dp(this, 8);
        body.addView(scroller, scLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, UiKit.dp(this, 10), 0, 0);
        TextView copyBtn = makeCompactButton("Copy Error Report", false);
        copyBtn.setBackground(UiKit.rounded(this, 0xFF16A34A, 0xFF22C55E, 9));
        copyBtn.setTextColor(0xFFFFFFFF);
        TextView closeBtn = makeCompactButton("Close", false);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.rightMargin = UiKit.dp(this, 6);
        actions.addView(copyBtn, cbLp);
        actions.addView(closeBtn);
        body.addView(actions);

        Dialog dialog = showFullScreenLogsDialog("Error · " + rep.category, rep.summary, body);
        copyBtn.setOnClickListener(new CopyReportClickListener(this, rep.technicalDetail, dialog));
        closeBtn.setOnClickListener(new DismissDialogListener(dialog));
    }

    // ==================== PC-STYLE ACCOUNT MANAGER (MINEVEX OBSIDIAN GLASS) ====================

    void showAccountManagerDialog() {
        List<LauncherStore.Account> accounts = store.getAccounts();
        LauncherStore.Account active = store.getActiveAccount();

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, UiKit.dp(this, 10), 0, 0);

        // Active Account Hero Card
        LinearLayout heroCard = new LinearLayout(this);
        heroCard.setOrientation(LinearLayout.HORIZONTAL);
        heroCard.setGravity(Gravity.CENTER_VERTICAL);
        heroCard.setBackground(UiKit.rounded(this, 0xFF111C33, UiKit.ACCENT, 12));
        heroCard.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        heroLp.bottomMargin = UiKit.dp(this, 10);

        FrameLayout heroHeadWrap = new FrameLayout(this);
        heroHeadWrap.setBackground(UiKit.rounded(this, UiKit.BG_BASE, UiKit.ACCENT, UiKit.RADIUS_PANEL_DP));
        heroHeadWrap.setPadding(UiKit.dp(this, 2), UiKit.dp(this, 2), UiKit.dp(this, 2), UiKit.dp(this, 2));
        heroHeadWrap.setClipToOutline(true);
        ImageView heroHead = new ImageView(this);
        heroHead.setScaleType(ImageView.ScaleType.CENTER_CROP);
        engine.loadSkinHead(active.username, heroHead);
        heroHeadWrap.addView(heroHead, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams hhLp = new LinearLayout.LayoutParams(UiKit.dp(this, 44), UiKit.dp(this, 44));
        hhLp.rightMargin = UiKit.dp(this, 12);
        heroCard.addView(heroHeadWrap, hhLp);

        LinearLayout heroMeta = new LinearLayout(this);
        heroMeta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout nameLine = new LinearLayout(this);
        nameLine.setOrientation(LinearLayout.HORIZONTAL);
        nameLine.setGravity(Gravity.CENTER_VERTICAL);
        nameLine.addView(makeText(active.username, 14f, UiKit.TEXT, true));
        TextView activeChip = makeText("ACTIVE", 9f, 0xFF052E16, true);
        activeChip.setBackground(UiKit.rounded(this, UiKit.GREEN, 0, 5));
        activeChip.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 1), UiKit.dp(this, 6), UiKit.dp(this, 1));
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acLp.leftMargin = UiKit.dp(this, 8);
        nameLine.addView(activeChip, acLp);
        heroMeta.addView(nameLine);
        String heroAccSubtitle = "microsoft".equals(active.type) ? "Microsoft Account · Online Skins"
                : ("elyby".equals(active.type) ? "Ely.by Account · Skins & Session" : "Offline Account · Local Profile");
        int heroAccColor = ("microsoft".equals(active.type) || "elyby".equals(active.type)) ? UiKit.GREEN : 0xFF94A3B8;
        heroMeta.addView(makeText(heroAccSubtitle, 10.5f, heroAccColor, false));
        heroCard.addView(heroMeta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView heroRenameBtn = null;
        if ("offline".equals(active.type)) {
            heroRenameBtn = makeCompactButton("Change Name", false);
            heroCard.addView(heroRenameBtn);
        }
        body.addView(heroCard, heroLp);

        // Add Account Action Row
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arLp.bottomMargin = UiKit.dp(this, 10);

        TextView msBtn = makeCompactButton("+ Microsoft Login", true);
        msBtn.setGravity(Gravity.CENTER);
        addRow.addView(msBtn, new LinearLayout.LayoutParams(0, UiKit.dp(this, 36), 1f));

        TextView elyBtn = makeCompactButton("+ Ely.by Login", false);
        elyBtn.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams elLp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 36), 1f);
        elLp.leftMargin = UiKit.dp(this, 8);
        addRow.addView(elyBtn, elLp);

        TextView offBtn = makeCompactButton("+ Add Offline", false);
        offBtn.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams obLp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 36), 1f);
        obLp.leftMargin = UiKit.dp(this, 8);
        addRow.addView(offBtn, obLp);
        body.addView(addRow, arLp);

        TextView listHdr = makeText("SAVED ACCOUNTS (" + accounts.size() + ")", UiKit.TEXT_CAPTION_SP, UiKit.DIM, true);
        UiKit.styleSectionLabel(listHdr);
        LinearLayout.LayoutParams lhLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lhLp.bottomMargin = UiKit.dp(this, 6);
        body.addView(listHdr, lhLp);

        ScrollView sv = new ScrollView(this);
        LinearLayout listCol = new LinearLayout(this);
        listCol.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listCol, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 155)));

        Dialog dialog = showMinevexDialog("Minevex Accounts", "Manage Microsoft, Ely.by & Offline Minecraft profiles", body);
        if (heroRenameBtn != null) {
            heroRenameBtn.setOnClickListener(new OpenRenameAccountClickListener(this, active, dialog));
        }
        msBtn.setOnClickListener(new OpenMsLoginClickListener(this, dialog));
        elyBtn.setOnClickListener(new OpenElyLoginClickListener(this, dialog));
        offBtn.setOnClickListener(new OpenAddOfflineClickListener(this, dialog));

        for (int i = 0; i < accounts.size(); i++) {
            LauncherStore.Account a = accounts.get(i);
            boolean isSel = a.id.equals(active.id);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(UiKit.rounded(this, isSel ? 0xFF1A243C : UiKit.BG_SURFACE, isSel ? UiKit.ACCENT : UiKit.BORDER, UiKit.RADIUS_PANEL_DP));
            row.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 8), UiKit.dp(this, 10), UiKit.dp(this, 8));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = UiKit.dp(this, 6);

            FrameLayout headFrame = new FrameLayout(this);
            headFrame.setBackground(UiKit.rounded(this, UiKit.BG_BASE, isSel ? UiKit.ACCENT : UiKit.BORDER, 7));
            headFrame.setClipToOutline(true);
            ImageView head = new ImageView(this);
            head.setScaleType(ImageView.ScaleType.CENTER_CROP);
            engine.loadSkinHead(a.username, head);
            headFrame.addView(head, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            row.addView(headFrame, new LinearLayout.LayoutParams(UiKit.dp(this, 32), UiKit.dp(this, 32)));

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            infoLp.leftMargin = UiKit.dp(this, 10);
            info.addView(makeText(a.username, 12.5f, UiKit.TEXT, true));
            String rowSub = "microsoft".equals(a.type) ? "Microsoft Authenticated"
                    : ("elyby".equals(a.type) ? "Ely.by Authenticated" : "Offline Account");
            int rowSubColor = ("microsoft".equals(a.type) || "elyby".equals(a.type)) ? UiKit.GREEN : UiKit.MUTED;
            info.addView(makeText(rowSub, 10f, rowSubColor, false));
            row.addView(info, infoLp);
            row.setOnClickListener(new SelectAccountRowListener(this, a.id, dialog));

            if (!isSel) {
                TextView useBtn = makeCompactButton("Switch", true);
                useBtn.setOnClickListener(new SelectAccountRowListener(this, a.id, dialog));
                LinearLayout.LayoutParams ubLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                ubLp.rightMargin = UiKit.dp(this, 6);
                row.addView(useBtn, ubLp);
            }
            if ("offline".equals(a.type)) {
                TextView renBtn = makeCompactButton("Rename", false);
                renBtn.setOnClickListener(new OpenRenameAccountClickListener(this, a, dialog));
                row.addView(renBtn);
            }
            if (accounts.size() > 1) {
                TextView rmBtn = makeCompactButton("X", false);
                rmBtn.setTextColor(0xFFF87171);
                LinearLayout.LayoutParams rmLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rmLp.leftMargin = UiKit.dp(this, 6);
                rmBtn.setOnClickListener(new RemoveAccountClickListener(this, a.id, dialog));
                row.addView(rmBtn, rmLp);
            }
            listCol.addView(row, rLp);
        }
    }

    void showOfflineNameDialog(LauncherStore.Account renameTarget) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(makeText("Letters, numbers, and underscores only (3 to 16 characters).", 11f, UiKit.MUTED, false));

        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint("Minecraft username (3-16 chars)");
        input.setHintTextColor(UiKit.DIM);
        input.setTextColor(UiKit.TEXT);
        input.setBackground(UiKit.surfaceBg(this));
        input.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
        if (renameTarget != null) input.setText(renameTarget.username);
        body.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, UiKit.dp(this, 14), 0, 0);
        TextView cancel = makeCompactButton("Cancel", false);
        TextView save = makeCompactButton("Save", true);
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveLp.leftMargin = UiKit.dp(this, 8);
        actions.addView(cancel);
        actions.addView(save, saveLp);
        body.addView(actions);

        Dialog dialog = showMinevexDialog(renameTarget != null ? "Rename Offline Account" : "Add Offline Account",
            "Minevex Client local profile", body);
        save.setOnClickListener(new SaveOfflineAccountListener(this, renameTarget, input, dialog));
        cancel.setOnClickListener(new DismissDialogListener(dialog));
    }

    /** Inline Ely.by sign-in used directly inside the Accounts page (zero floating popup dialog). */
    void authenticateElyByInline(final String user, final String pass, final String totp,
            final TextView submitBtn, final TextView errText, final Runnable onDone) {
        if (user == null || user.trim().length() == 0 || pass == null || pass.length() == 0) {
            if (errText != null) {
                errText.setText("Enter your Ely.by username/email and password.");
                errText.setVisibility(View.VISIBLE);
            }
            return;
        }
        final String cleanUser = user.trim();
        final String cleanTotp = totp != null ? totp.trim() : "";
        final String effectivePass = cleanTotp.length() > 0 ? (pass + ":" + cleanTotp) : pass;
        if (errText != null) errText.setVisibility(View.GONE);
        if (submitBtn != null) {
            submitBtn.setEnabled(false);
            submitBtn.setText("Signing in...");
        }
        final String clientTok = java.util.UUID.randomUUID().toString();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    org.json.JSONObject res = ElyByAuth.authenticate(cleanUser, effectivePass, clientTok);
                    org.json.JSONObject prof = res.optJSONObject("selectedProfile");
                    String token = res.optString("accessToken", "");
                    if (prof == null || token.length() < 5) {
                        throw new Exception("No Minecraft profile returned by Ely.by.");
                    }
                    final String mcName = prof.optString("name", cleanUser);
                    String rawUuid = prof.optString("id", store.getOfflineUuid(mcName));
                    String dashedUuid = ElyByAuth.formatDashedUuid(rawUuid);
                    String outClient = res.optString("clientToken", clientTok);
                    final LauncherStore.Account acc = new LauncherStore.Account(
                            "elyby_" + rawUuid.replace("-", ""),
                            mcName,
                            "elyby",
                            dashedUuid,
                            token,
                            outClient,
                            System.currentTimeMillis()
                    );
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            store.upsertElyByAccount(acc);
                            refreshHomeState();
                            toast("Signed in with Ely.by as " + mcName);
                            if (onDone != null) onDone.run();
                        }
                    });
                } catch (final Exception ex) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (submitBtn != null) {
                                submitBtn.setEnabled(true);
                                submitBtn.setText("Sign in with Ely.by");
                            }
                            String msg = ex.getMessage() != null ? ex.getMessage() : "Sign-in failed";
                            if (msg.toLowerCase(java.util.Locale.US).contains("invalid credentials")) {
                                msg += " — check email/username, password & 2FA code.";
                            }
                            if (errText != null) {
                                errText.setText(msg);
                                errText.setVisibility(View.VISIBLE);
                            } else {
                                toast(msg);
                            }
                        }
                    });
                }
            }
        }, "mvx-elyby-inline").start();
    }

    void showElyByLoginDialog() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        LinearLayout brandRow = new LinearLayout(this);
        brandRow.setOrientation(LinearLayout.HORIZONTAL);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        MobilePcPages.ElyByLogoView elyMark = new MobilePcPages.ElyByLogoView(this);
        LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(UiKit.dp(this, 22), UiKit.dp(this, 22));
        emLp.rightMargin = UiKit.dp(this, 9);
        brandRow.addView(elyMark, emLp);
        brandRow.addView(makeText("Sign in with your Ely.by account", 11.5f, UiKit.TEXT, true));
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.bottomMargin = UiKit.dp(this, 10);
        body.addView(brandRow, brLp);

        final EditText userInput = new EditText(this);
        userInput.setSingleLine(true);
        userInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        userInput.setHint("Ely.by username or email");
        userInput.setHintTextColor(UiKit.DIM);
        userInput.setTextColor(UiKit.TEXT);
        userInput.setTextSize(12f);
        userInput.setBackground(UiKit.surfaceBg(this));
        userInput.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uLp.bottomMargin = UiKit.dp(this, 8);
        body.addView(userInput, uLp);

        final EditText passInput = new EditText(this);
        passInput.setSingleLine(true);
        passInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passInput.setHint("Password");
        passInput.setHintTextColor(UiKit.DIM);
        passInput.setTextColor(UiKit.TEXT);
        passInput.setTextSize(12f);
        passInput.setBackground(UiKit.surfaceBg(this));
        passInput.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLp.bottomMargin = UiKit.dp(this, 8);
        body.addView(passInput, pLp);

        final EditText totpInput = new EditText(this);
        totpInput.setSingleLine(true);
        totpInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        totpInput.setHint("2FA Code (only if enabled on Ely.by)");
        totpInput.setHintTextColor(UiKit.DIM);
        totpInput.setTextColor(UiKit.TEXT);
        totpInput.setTextSize(11.5f);
        totpInput.setBackground(UiKit.surfaceBg(this));
        totpInput.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 9), UiKit.dp(this, 12), UiKit.dp(this, 9));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.bottomMargin = UiKit.dp(this, 6);
        body.addView(totpInput, tLp);

        final TextView errText = makeText("", 10f, 0xFFFCA5A5, false);
        errText.setVisibility(View.GONE);
        body.addView(errText);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, UiKit.dp(this, 12), 0, 0);
        TextView cancel = makeCompactButton("Cancel", false);
        final TextView signIn = makeCompactButton("Sign in with Ely.by", true);
        signIn.setBackground(UiKit.rounded(this, 0xFF1F9D55, 0xFF2ECC71, 8));
        signIn.setTextColor(0xFFFFFFFF);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.leftMargin = UiKit.dp(this, 8);
        actions.addView(cancel);
        actions.addView(signIn, sLp);
        body.addView(actions);

        final Dialog dlg = showMinevexDialog("Ely.by Account", "Authenticate via authserver.ely.by", body);
        try {
            if (dlg.getWindow() != null) {
                dlg.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
                dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
        } catch (Throwable ignored) {}
        cancel.setOnClickListener(new DismissDialogListener(dlg));
        signIn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String user = userInput.getText().toString().trim();
                final String pass = passInput.getText().toString();
                final String totp = totpInput.getText().toString().trim();
                if (user.length() == 0 || pass.length() == 0) {
                    errText.setText("Enter your Ely.by username/email and password.");
                    errText.setVisibility(View.VISIBLE);
                    return;
                }
                final String effectivePass = totp.length() > 0 ? (pass + ":" + totp) : pass;
                errText.setVisibility(View.GONE);
                signIn.setEnabled(false);
                signIn.setText("Signing in...");
                final String clientTok = java.util.UUID.randomUUID().toString();
                new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            org.json.JSONObject res = ElyByAuth.authenticate(user, effectivePass, clientTok);
                            org.json.JSONObject prof = res.optJSONObject("selectedProfile");
                            String token = res.optString("accessToken", "");
                            if (prof == null || token.length() < 5) {
                                throw new Exception("No Minecraft profile returned by Ely.by.");
                            }
                            final String mcName = prof.optString("name", user);
                            String rawUuid = prof.optString("id", store.getOfflineUuid(mcName));
                            String dashedUuid = ElyByAuth.formatDashedUuid(rawUuid);
                            String outClient = res.optString("clientToken", clientTok);
                            final LauncherStore.Account acc = new LauncherStore.Account(
                                    "elyby_" + rawUuid.replace("-", ""),
                                    mcName,
                                    "elyby",
                                    dashedUuid,
                                    token,
                                    outClient,
                                    System.currentTimeMillis()
                            );
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    store.upsertElyByAccount(acc);
                                    refreshHomeState();
                                    if (accountsPageHost != null) {
                                        MobilePcPages.populateAccountsPage(MainActivity.this, accountsPageHost);
                                    }
                                    toast("Signed in with Ely.by as " + mcName);
                                    dlg.dismiss();
                                }
                            });
                        } catch (final Exception ex) {
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    signIn.setEnabled(true);
                                    signIn.setText("Sign in with Ely.by");
                                    String msg = ex.getMessage() != null ? ex.getMessage() : "Sign-in failed";
                                    if (msg.toLowerCase(java.util.Locale.US).contains("invalid credentials")) {
                                        msg += "\nUse your Ely.by email or username, check the 2FA code, and make sure the Ely.by account has a Minecraft profile.";
                                    }
                                    errText.setText(msg);
                                    errText.setVisibility(View.VISIBLE);
                                }
                            });
                        }
                    }
                }, "ElyByAuthThread").start();
            }
        });
    }

    void showMicrosoftLoginDialog() {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackground(UiKit.rounded(this, UiKit.BG_CARD, UiKit.BORDER, 14));
        shell.setClipToOutline(true);

        // Crisp PC-style header with Microsoft 4-square logo & Cancel button
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setBackgroundColor(UiKit.BG_SURFACE);
        hdr.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));

        MobilePcPages.MicrosoftLogoView msLogo = new MobilePcPages.MicrosoftLogoView(this);
        LinearLayout.LayoutParams mlLp = new LinearLayout.LayoutParams(UiKit.dp(this, 16), UiKit.dp(this, 16));
        mlLp.rightMargin = UiKit.dp(this, 8);
        hdr.addView(msLogo, mlLp);

        hdr.addView(makeText("Sign in with Microsoft", 13f, UiKit.TEXT, true),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeBtn = makeCompactButton("Cancel", false);
        closeBtn.setOnClickListener(new DismissDialogListener(dlg));
        hdr.addView(closeBtn);
        shell.addView(hdr, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        final WebView web = new WebView(this);
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setJavaScriptCanOpenWindowsAutomatically(true);
        ws.setSupportMultipleWindows(false);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        // Strip "; wv" token so Microsoft OAuth treats this as a standard Chrome mobile session
        String ua = ws.getUserAgentString();
        if (ua != null) {
            ws.setUserAgentString(ua.replace("; wv", "").replace("Version/4.0 ", ""));
        }
        android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.setWebChromeClient(new android.webkit.WebChromeClient());
        web.setWebViewClient(new MsOAuthWebClient(this, dlg));
        web.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, android.view.MotionEvent event) {
                if ((event.getAction() == android.view.MotionEvent.ACTION_DOWN
                        || event.getAction() == android.view.MotionEvent.ACTION_UP) && !v.hasFocus()) {
                    v.requestFocus();
                }
                return false;
            }
        });
        shell.addView(web, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ));

        dlg.setContentView(shell);
        dlg.show();

        // CRITICAL Android fix: clear FLAG_ALT_FOCUSABLE_IM & enable SOFT_INPUT_ADJUST_RESIZE
        // so the Android soft keyboard ALWAYS pops up when tapping Microsoft email/password inputs!
        Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            win.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            win.setLayout((int) (dm.widthPixels * 0.90f), (int) (dm.heightPixels * 0.92f));
        }
        web.requestFocus(View.FOCUS_DOWN);
        web.loadUrl(MicrosoftAuthMobile.AUTH_URL);
    }

    void onMicrosoftAuthCode(String code) {
        toast("Authenticating with Xbox Live & Minecraft...");
        MicrosoftAuthMobile.exchangeAuthCode(code, new MsAuthResultCb(this));
    }

    // ==================== SETTINGS SHEET (PC-STYLE, ANDROID-HONEST) ====================

    private android.content.SharedPreferences settingsPrefs() {
        return getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE);
    }

    private boolean isAnonymousTelemetryEnabled() {
        return settingsPrefs().getBoolean(PREF_ANON_TELEMETRY, false);
    }

    private boolean isCheckUpdatesOnStartup() {
        return settingsPrefs().getBoolean(PREF_CHECK_UPDATES_ON_START, true);
    }

    /** Only fires client_use after the user opted in; keeps the once-per-install marker. */
    private void maybeFireClientUseTelemetry() {
        if (!isAnonymousTelemetryEnabled()) return;
        android.content.SharedPreferences telePrefs =
                getSharedPreferences("minevex_telemetry_v1", Context.MODE_PRIVATE);
        if (telePrefs.getBoolean(PREF_TELEMETRY_USE_FIRED, false)) return;
        telePrefs.edit().putBoolean(PREF_TELEMETRY_USE_FIRED, true).apply();
        MobileTelemetry.fire(MobileTelemetry.EVENT_CLIENT_USE);
    }

    private LinearLayout makeSettingsCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.cardBg(this));
        int padH = UiKit.dp(this, 14);
        int padV = UiKit.dp(this, 12);
        card.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiKit.dp(this, 10);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView makeRuntimeStatusText(boolean ready) {
        boolean j25 = MinecraftInstaller.isJre25Installed(this);
        boolean j21 = MinecraftInstaller.isJre21Installed(this);
        String label = "JVM 25: " + (j25 ? "OK" : "Missing") + " · JVM 21: " + (j21 ? "OK" : "Missing");
        TextView tv = makeText(label, 10.5f, (j25 || j21) ? UiKit.GREEN : 0xFFF87171, true);
        applyRuntimeStatusStyle(tv, j25 || j21);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiKit.dp(this, 5);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void applyRuntimeStatusStyle(TextView tv, boolean ready) {
        tv.setTextColor(ready ? UiKit.GREEN : 0xFFF87171);
        tv.setBackground(UiKit.rounded(this, ready ? 0xFF0F291E : 0xFF2B1218,
                ready ? UiKit.GREEN : 0xFFEF4444, 5));
        tv.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 3), UiKit.dp(this, 7), UiKit.dp(this, 3));
    }

    private void refreshRuntimeStatusText() {
        if (setRuntimeStatus == null) return;
        boolean j25 = MinecraftInstaller.isJre25Installed(this);
        boolean j21 = MinecraftInstaller.isJre21Installed(this);
        setRuntimeStatus.setText("JVM 25: " + (j25 ? "OK" : "Missing") + " · JVM 21: " + (j21 ? "OK" : "Missing"));
        applyRuntimeStatusStyle(setRuntimeStatus, j25 || j21);
    }

    private TextView makeToggleButton(boolean on) {
        TextView tv = makeCompactButton(on ? "ON" : "OFF", on);
        tv.setMinWidth(UiKit.dp(this, 42));
        tv.setGravity(Gravity.CENTER);
        return tv;
    }

    private void applyToggleStyle(TextView tv, boolean on) {
        tv.setText(on ? "ON" : "OFF");
        tv.setTextColor(on ? UiKit.ON_ACCENT : UiKit.TEXT_SECONDARY);
        tv.setBackground(on ? UiKit.accentBtnBg(this)
                : UiKit.rounded(this, UiKit.BG_ELEVATED, UiKit.BORDER, UiKit.RADIUS_PANEL_DP));
    }

    private void startSettingsGroup(LinearLayout card) {
        card.setTag(null);
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 8)));
        card.addView(gap);
    }

    private void addSettingsAction(LinearLayout card, View action) {
        LinearLayout row = (LinearLayout) card.getTag();
        if (row == null || row.getParent() != card) {
            row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.START);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = UiKit.dp(this, 5);
            card.addView(row, lp);
            card.setTag(row);
        }
        ViewGroup.LayoutParams ap = action.getLayoutParams();
        if (ap == null) {
            ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        row.addView(action, ap);
    }

    private View makeIconAction(String icon, String label, View.OnClickListener listener) {
        LinearLayout action = new LinearLayout(this);
        action.setOrientation(LinearLayout.HORIZONTAL);
        action.setGravity(Gravity.CENTER_VERTICAL);
        action.setBackground(UiKit.rounded(this, UiKit.BG_ELEVATED, UiKit.BORDER, UiKit.RADIUS_CHIP_DP));
        int padV = UiKit.dp(this, 5);
        int padH = UiKit.dp(this, 8);
        action.setPadding(padH, padV, padH, padV);
        UiKit.VectorIconView iv = new UiKit.VectorIconView(this, icon, UiKit.ACCENT_SOFT);
        int size = UiKit.dp(this, 18);
        iv.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        action.addView(iv);
        TextView text = UiKit.text(this, label, UiKit.TEXT_CAPTION_SP, UiKit.TEXT_SECONDARY, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = UiKit.dp(this, 6);
        action.addView(text, tlp);
        action.setClickable(true);
        action.setFocusable(true);
        action.setContentDescription(label);
        action.setOnClickListener(listener);
        UiKit.attachSpringTouch(action);
        return action;
    }

    private boolean settingsAdvancedExpanded = false;
    private boolean gyroSettingsExpanded = false;

    private View buildSettingsPage() {
        settingsPageHost = new FrameLayout(this);
        settingsPageHost.setBackgroundColor(0x00000000);
        return settingsPageHost;
    }

    void showSettingsDialog() {
        selectTab(TAB_SETTINGS, true);
    }

    private void addPcSectionHeader(LinearLayout parent, String title, boolean first) {
        TextView tv = UiKit.sectionLabel(this, title);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = UiKit.dp(this, 4);
        lp.topMargin = first ? UiKit.dp(this, 2) : UiKit.dp(this, 14);
        lp.bottomMargin = UiKit.dp(this, 7);
        parent.addView(tv, lp);
    }

    private LinearLayout makePcSettingCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.cardBg(this));
        int padH = UiKit.dp(this, 16);
        int padV = UiKit.dp(this, 13);
        card.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiKit.dp(this, 9);
        card.setLayoutParams(lp);
        return card;
    }

    private LinearLayout makePcSettingRow(String iconName, String title, String subtitle, View rightControl) {
        LinearLayout card = makePcSettingCard();
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);

        if (iconName != null) {
            UiKit.VectorIconView iv = new UiKit.VectorIconView(this, iconName, UiKit.MUTED);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18));
            ilp.rightMargin = UiKit.dp(this, 14);
            card.addView(iv, ilp);
        }

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.addView(makeText(title, 13.5f, UiKit.TEXT, true));
        if (subtitle != null && subtitle.length() > 0) {
            TextView sub = makeText(subtitle, 10.5f, UiKit.MUTED_LOW, false);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = UiKit.dp(this, 2);
            textCol.addView(sub, slp);
        }
        card.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (rightControl != null) {
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.leftMargin = UiKit.dp(this, 12);
            card.addView(rightControl, rlp);
        }
        return card;
    }

    private LinearLayout makePcToggleRow(String iconName, String title, String subtitle,
                                         boolean checked, UiKit.PillToggleView.OnCheckedChangeListener listener) {
        UiKit.PillToggleView toggle = new UiKit.PillToggleView(this, checked);
        toggle.setTag(UiKit.TOGGLE_TAG);
        toggle.setOnCheckedChangeListener(listener);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                UiKit.dp(this, UiKit.PillToggleView.TRACK_WIDTH_DP),
                UiKit.dp(this, UiKit.PillToggleView.TRACK_HEIGHT_DP));
        toggle.setLayoutParams(tlp);
        LinearLayout card = makePcSettingRow(iconName, title, subtitle, null);
        tlp.leftMargin = UiKit.dp(this, 12);
        card.addView(toggle, tlp);
        return card;
    }

    private TextView presetGyroButton(int pct) {
        TextView b = makeCompactButton(pct + "%", false);
        b.setGravity(Gravity.CENTER);
        b.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6));
        return b;
    }

    private static final class GyroPresetClickListener implements View.OnClickListener {
        private final SeekBar bar;
        private final int pct;
        GyroPresetClickListener(SeekBar bar, int pct) { this.bar = bar; this.pct = pct; }
        @Override public void onClick(View v) {
            bar.setProgress(Math.max(0, Math.min(275, pct - 25)));
        }
    }

    private LinearLayout makeSpacedBtnGroup(View... views) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < views.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = UiKit.dp(this, 8);
            row.addView(views[i], lp);
        }
        return row;
    }

    void populateSettingsPage() {
        if (settingsPageHost == null) return;
        settingsPageHost.removeAllViews();

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int padH = UiKit.dp(this, 14);
        page.setPadding(padH, UiKit.dp(this, 8), padH, UiKit.dp(this, 8));

        // PC-style Settings Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleWrap = new LinearLayout(this);
        titleWrap.setOrientation(LinearLayout.VERTICAL);
        titleWrap.addView(makeText("Settings", 18f, UiKit.TEXT, true));
        TextView subHdr = makeText("Customize launcher behavior, performance, runtime, and controls.", 11f, UiKit.MUTED, false);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shLp.topMargin = UiKit.dp(this, 2);
        titleWrap.addView(subHdr, shLp);
        header.addView(titleWrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView openOptTop = makeCompactButton("Optimize & FPS", true);
        openOptTop.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        openOptTop.setOnClickListener(new TabClickListener(this, TAB_OPTIMIZE));
        LinearLayout.LayoutParams ooLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ooLp.rightMargin = UiKit.dp(this, 6);
        header.addView(openOptTop, ooLp);

        TextView openHudTop = makeCompactButton("HUD Customizer", false);
        openHudTop.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        openHudTop.setOnClickListener(new CloseAndOpenHudClickListener(this));
        header.addView(openHudTop);

        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.bottomMargin = UiKit.dp(this, 10);
        page.addView(header, hdrLp);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, 0, 0, UiKit.dp(this, 18));
        sv.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ==================== GENERAL ====================
        addPcSectionHeader(col, "GENERAL", true);

        col.addView(makePcToggleRow(
                "fullscreen",
                "Enable Full Screen",
                "On = edge-to-edge full screen. Off = pure black side bar around notch (status clock & nav buttons stay hidden).",
                store.isFullscreenEnabled(),
                new UiKit.PillToggleView.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(UiKit.PillToggleView view, boolean checked) {
                        store.setFullscreenEnabled(checked);
                        applyFullscreenMode();
                        toast(checked ? "Full screen enabled" : "Full screen disabled");
                    }
                }));

        // AI Pet Fox — one PC-identical glass (.mvx-card) box: paw icon, title
        // with the live pet name + BETA badge, inline name input (PC
        // .mvx-input styling, no popup), toggle, and an inline chat preview
        // whose bubble updates in place. Same box, same styling as PC.
        {
            final LinearLayout petCard = makePcSettingCard();
            petCard.setBackground(UiKit.glassCardBg(this));

            LinearLayout petHead = new LinearLayout(this);
            petHead.setOrientation(LinearLayout.HORIZONTAL);
            petHead.setGravity(Gravity.CENTER_VERTICAL);
            UiKit.VectorIconView pawIc = new UiKit.VectorIconView(this, "paw", UiKit.MUTED);
            LinearLayout.LayoutParams pawLp = new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18));
            pawLp.rightMargin = UiKit.dp(this, 12);
            petHead.addView(pawIc, pawLp);

            String curPetName = getSharedPreferences("minevex_pet_v1", MODE_PRIVATE)
                    .getString("pet_name", "Vexo");
            if (curPetName == null || curPetName.trim().length() == 0) curPetName = "Vexo";
            curPetName = curPetName.trim();
            LinearLayout petCopy = new LinearLayout(this);
            petCopy.setOrientation(LinearLayout.VERTICAL);
            LinearLayout petTitleRow = new LinearLayout(this);
            petTitleRow.setOrientation(LinearLayout.HORIZONTAL);
            petTitleRow.setGravity(Gravity.CENTER_VERTICAL);
            final TextView petTitle = makeText("AI Pet Fox (" + curPetName + ")", 13.5f, UiKit.TEXT, true);
            petTitleRow.addView(petTitle);
            TextView betaBadge = makeText("BETA", 8f, 0xFFFBBF24, true);
            betaBadge.setBackground(UiKit.rounded(this, 0x1AF59E0B, 0x66F59E0B, 6));
            betaBadge.setPadding(UiKit.dp(this, 5), UiKit.dp(this, 1), UiKit.dp(this, 5), UiKit.dp(this, 1));
            LinearLayout.LayoutParams betaLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            betaLp.leftMargin = UiKit.dp(this, 6);
            petTitleRow.addView(betaBadge, betaLp);
            petCopy.addView(petTitleRow);
            petCopy.addView(makeText(
                    "Off by default. Turn on to show your pet companion over the launcher — she walks around, jumps onto PLAY, gets hungry, and chats by text or voice. Rename her anytime.",
                    10.5f, UiKit.MUTED_LOW, false));
            petHead.addView(petCopy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            UiKit.PillToggleView petToggle = new UiKit.PillToggleView(this, store.isPetEnabled());
            petToggle.setTag(UiKit.TOGGLE_TAG);
            petToggle.setOnCheckedChangeListener(new UiKit.PillToggleView.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(UiKit.PillToggleView view, boolean checked) {
                    store.setPetEnabled(checked);
                    if (checked) {
                        PetCompanion.attach(MainActivity.this, appOverlayRoot);
                        toast("Your pet is awake! Long-press for food and chat.");
                    } else {
                        PetCompanion.detach();
                        toast("Pet tucked away. Turn this on anytime to bring her back.");
                    }
                }
            });
            LinearLayout.LayoutParams petToggleLp = new LinearLayout.LayoutParams(
                    UiKit.dp(this, UiKit.PillToggleView.TRACK_WIDTH_DP),
                    UiKit.dp(this, UiKit.PillToggleView.TRACK_HEIGHT_DP));
            petToggleLp.leftMargin = UiKit.dp(this, 12);
            petToggle.setLayoutParams(petToggleLp);
            petHead.addView(petToggle, petToggleLp);
            petCard.addView(petHead, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // Chat preview bubble (PC speech-bubble styling): shows the live
            // pet reply right here in the settings box — no extra popup.
            final TextView petPreview = makeText(
                    "Hi! I'm " + curPetName + ", your Minevex AI pet!", 11f, 0xFFFFFFFF, false);
            petPreview.setBackground(UiKit.rounded(this, 0xF2111114, 0x808B5CF6, 12));
            petPreview.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
            LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            previewLp.topMargin = UiKit.dp(this, 10);
            petCard.addView(petPreview, previewLp);

            // Inline name input + chat row, PC inputs (dark #0E0E11, rounded-lg).
            LinearLayout petInputs = new LinearLayout(this);
            petInputs.setOrientation(LinearLayout.HORIZONTAL);
            petInputs.setGravity(Gravity.CENTER_VERTICAL);
            final android.widget.EditText petNameInput = new android.widget.EditText(this);
            petNameInput.setText(curPetName);
            petNameInput.setHint("Pet name");
            petNameInput.setSingleLine(true);
            petNameInput.setTextSize(12f);
            petNameInput.setTextColor(0xFFFFFFFF);
            petNameInput.setHintTextColor(UiKit.DIM);
            petNameInput.setBackground(UiKit.petInputBg(this));
            petNameInput.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 8));
            petNameInput.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void afterTextChanged(android.text.Editable s) {
                    String nm = s.toString();
                    if (nm.length() > 16) {
                        nm = nm.substring(0, 16);
                        petNameInput.setText(nm);
                        petNameInput.setSelection(nm.length());
                        return;
                    }
                    String shown = nm.trim().length() > 0 ? nm.trim() : "Vexo";
                    getSharedPreferences("minevex_pet_v1", MODE_PRIVATE)
                            .edit().putString("pet_name", shown).apply();
                    PetCompanion.refreshName();
                    petTitle.setText("AI Pet Fox (" + shown + ")");
                    petPreview.setText("Hi! I'm " + shown + ", your Minevex AI pet!");
                }
            });
            petInputs.addView(petNameInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final android.widget.EditText petChatInput = new android.widget.EditText(this);
            petChatInput.setHint("Ask me anything...");
            petChatInput.setSingleLine(true);
            petChatInput.setTextSize(12f);
            petChatInput.setTextColor(0xFFFFFFFF);
            petChatInput.setHintTextColor(UiKit.DIM);
            petChatInput.setBackground(UiKit.petInputBg(this));
            petChatInput.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 8));
            petChatInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
            final Runnable sendPetChat = new Runnable() {
                @Override public void run() {
                    String msg = petChatInput.getText().toString().trim();
                    if (msg.length() == 0) return;
                    petChatInput.setText("");
                    boolean routed = PetCompanion.askAiPreview(msg, new PetCompanion.PreviewReplyListener() {
                        @Override public void onReply(String reply) { petPreview.setText(reply); }
                    });
                    if (!routed) {
                        petPreview.setText("Turn on AI Pet Fox above, then talk to me here!");
                    }
                }
            };
            petChatInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent e) {
                    if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                        sendPetChat.run();
                        return true;
                    }
                    return false;
                }
            });
            LinearLayout.LayoutParams chatLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
            chatLp.leftMargin = UiKit.dp(this, 8);
            petInputs.addView(petChatInput, chatLp);

            TextView petSendBtn = makeCompactButton("Send", true);
            petSendBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { sendPetChat.run(); }
            });
            LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sendLp.leftMargin = UiKit.dp(this, 8);
            petInputs.addView(petSendBtn, sendLp);

            LinearLayout.LayoutParams inputsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            inputsLp.topMargin = UiKit.dp(this, 10);
            petCard.addView(petInputs, inputsLp);
            col.addView(petCard);
        }

        col.addView(makePcToggleRow(
                "sliders",
                "Capture-Friendly Surface (TextureView)",
                "Off by default. Only needed for screen recording & TikTok Live - turning it on can cap FPS to 60.",
                store.isAsyncSurfaceEnabled(),
                new UiKit.PillToggleView.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(final UiKit.PillToggleView view, boolean checked) {
                        if (!checked) {
                            store.setAsyncSurfaceEnabled(false);
                            toast("Switched to Direct SurfaceView (90/120Hz+)");
                            return;
                        }
                        // Turning it ON can cap the frame rate at 60 on many devices, so it needs
                        // an explicit confirmation. The pill stays OFF until the user accepts.
                        view.setChecked(false, false);
                        new android.app.AlertDialog.Builder(MainActivity.this,
                                android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle("Capture-Friendly Surface")
                            .setMessage("Turning this on can cap your FPS to 60 FPS.\n\n"
                                    + "It is only needed for screen recording or TikTok Live. "
                                    + "Keep it off for the highest FPS.")
                            .setPositiveButton("Turn On Anyway", new android.content.DialogInterface.OnClickListener() {
                                @Override public void onClick(android.content.DialogInterface d, int w) {
                                    store.setAsyncSurfaceEnabled(true);
                                    view.setChecked(true, false);
                                    toast("TextureView ON - FPS may be capped at 60");
                                }
                            })
                            .setNegativeButton("Cancel", new android.content.DialogInterface.OnClickListener() {
                                @Override public void onClick(android.content.DialogInterface d, int w) {
                                    view.setChecked(false, false);
                                }
                            })
                            .show();
                    }
                }));

        // Java Renderer: explicit backend choice, including the ones that can unlock >60 FPS.
        LinearLayout rendererCard = makePcSettingCard();
        LinearLayout rendererHead = new LinearLayout(this);
        rendererHead.setOrientation(LinearLayout.HORIZONTAL);
        rendererHead.setGravity(Gravity.CENTER_VERTICAL);
        UiKit.VectorIconView rendererIc = new UiKit.VectorIconView(this, "gauge", UiKit.MUTED);
        LinearLayout.LayoutParams rendererIcLp = new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18));
        rendererIcLp.rightMargin = UiKit.dp(this, 12);
        rendererHead.addView(rendererIc, rendererIcLp);
        LinearLayout rendererCopy = new LinearLayout(this);
        rendererCopy.setOrientation(LinearLayout.VERTICAL);
        rendererCopy.addView(makeText("Java Renderer", 13.5f, UiKit.TEXT, true));
        rendererCopy.addView(makeText("Choose the graphics backend for Minecraft. Applies on next launch.", 10.5f, UiKit.MUTED_LOW, false));
        rendererCopy.addView(makeText(displayRefreshSummary(), 10f, UiKit.MUTED, false));
        rendererHead.addView(rendererCopy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rendererCard.addView(rendererHead, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout settingsRendGrid = buildRendererButtonRow(settingsRendererBtns);
        LinearLayout.LayoutParams srgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srgLp.topMargin = UiKit.dp(this, 8);
        rendererCard.addView(settingsRendGrid, srgLp);
        col.addView(rendererCard);

        TextView grantBtn = makeCompactButton("Grant Permissions", true);
        grantBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        grantBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { requestLauncherRuntimePermissions(true); }
        });
        col.addView(makePcSettingRow(
                "user",
                "Voice Chat & Notification Permissions",
                "Allow microphone access for Simple Voice Chat and launcher notifications.",
                grantBtn));

        // ==================== INPUT CONTROLS ====================
        addPcSectionHeader(col, "INPUT CONTROLS", false);

        // Mouse Speed 1-600%
        int mouseSpeed = store.getMouseSpeedPct();
        LinearLayout mouseSpeedCard = makePcSettingCard();
        LinearLayout mouseSpeedHead = new LinearLayout(this);
        mouseSpeedHead.setOrientation(LinearLayout.HORIZONTAL);
        mouseSpeedHead.setGravity(Gravity.CENTER_VERTICAL);
        UiKit.VectorIconView mouseSpeedIc = new UiKit.VectorIconView(this, "magnet", UiKit.MUTED);
        LinearLayout.LayoutParams msIcLp = new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18));
        msIcLp.rightMargin = UiKit.dp(this, 12);
        mouseSpeedHead.addView(mouseSpeedIc, msIcLp);
        LinearLayout mouseSpeedCopy = new LinearLayout(this);
        mouseSpeedCopy.setOrientation(LinearLayout.VERTICAL);
        mouseSpeedCopy.addView(makeText("Mouse Speed", 13.5f, UiKit.TEXT, true));
        mouseSpeedCopy.addView(makeText("Mouse sensitivity multiplier, 1% to 600%.", 10.5f, UiKit.MUTED_LOW, false));
        mouseSpeedHead.addView(mouseSpeedCopy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView mouseSpeedValPill = makeText(mouseSpeed + "%", 10.5f, UiKit.ACCENT_SOFT, true);
        mouseSpeedValPill.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        mouseSpeedValPill.setBackground(UiKit.rounded(this, UiKit.BG_BASE, UiKit.BORDER, 8));
        mouseSpeedValPill.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
        mouseSpeedHead.addView(mouseSpeedValPill);
        mouseSpeedCard.addView(mouseSpeedHead, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final SeekBar mouseSpeedBar = new SeekBar(this);
        mouseSpeedBar.setMax(599); // 1% .. 600% (2x headroom; saved values unchanged)
        mouseSpeedBar.setProgress(mouseSpeed - 1);
        mouseSpeedBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int pct = 1 + p;
                store.setMouseSpeedPct(pct);
                mouseSpeedValPill.setText(pct + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        LinearLayout.LayoutParams mouseSpeedBarLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mouseSpeedBarLp.topMargin = UiKit.dp(this, 8);
        mouseSpeedCard.addView(mouseSpeedBar, mouseSpeedBarLp);
        col.addView(mouseSpeedCard);

        col.addView(makePcToggleRow(
                "sliders",
                "Touch Screen Support",
                "Off = mouse and keyboard only, like a PC. On = touch buttons can click, right click and select hotbar.",
                store.isTouchSupportEnabled(),
                new UiKit.PillToggleView.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(UiKit.PillToggleView view, boolean checked) {
                        store.setTouchSupportEnabled(checked);
                        toast(checked ? "Touch controls enabled" : "Mouse and keyboard only");
                    }
                }));

        // Touch gesture scope: hotbar taps and hit/place taps are separate modes.
        // Hotbar only: slot taps work, attack/place screen taps are off.
        // Hit & Place only: attack/place screen taps work, slot taps are off.
        LinearLayout gestureCard = makePcSettingCard();
        LinearLayout gestureCopy = new LinearLayout(this);
        gestureCopy.setOrientation(LinearLayout.VERTICAL);
        gestureCopy.addView(makeText("Touch Gestures", 13.5f, UiKit.TEXT, true));
        gestureCopy.addView(makeText("Both = hotbar taps + hit/place taps. Hotbar only switches the hit/place taps off. Hit & Place only switches the hotbar taps off.", 10.5f, UiKit.MUTED_LOW, false));
        gestureCard.addView(gestureCopy, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout gestureBar = new LinearLayout(this);
        gestureBar.setOrientation(LinearLayout.HORIZONTAL);
        gestureBar.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, UiKit.BORDER, 9));
        int gPad = UiKit.dp(this, 3);
        gestureBar.setPadding(gPad, gPad, gPad, gPad);
        LinearLayout.LayoutParams gestureBarLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gestureBarLp.topMargin = UiKit.dp(this, 10);
        String[] gestureLabels = new String[] { "Both", "Hotbar only", "Hit & Place" };
        final TextView[] gestureSegs = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int mode = i;
            TextView seg = makeText(gestureLabels[i], 10.5f, UiKit.MUTED, true);
            seg.setGravity(Gravity.CENTER);
            seg.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 6), UiKit.dp(this, 8), UiKit.dp(this, 6));
            seg.setOnTouchListener(new UiKit.SpringTouchListener());
            seg.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    store.setTouchGestureMode(mode);
                    for (int j = 0; j < 3; j++) {
                        if (gestureSegs[j] != null) UiKit.applySegmentStyle(gestureSegs[j], j == mode);
                    }
                    toast(mode == 1 ? "Hotbar only: hit/place taps off"
                            : mode == 2 ? "Hit & Place only: hotbar taps off"
                            : "Touch both on");
                }
            });
            gestureSegs[i] = seg;
            gestureBar.addView(seg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        for (int j = 0; j < 3; j++) UiKit.applySegmentStyle(gestureSegs[j], j == store.getTouchGestureMode());
        gestureCard.addView(gestureBar, gestureBarLp);
        col.addView(gestureCard);

        final LinearLayout gyroCard = makePcSettingCard();
        // The Gyro header with its on/off toggle must always be visible, otherwise gyro
        // can never be enabled when it starts OFF. Only the tuning rows below collapse.
        final LinearLayout gyroSettings = new LinearLayout(this);
        gyroSettings.setOrientation(LinearLayout.VERTICAL);
        gyroSettings.setVisibility(gyroSettingsExpanded && store.isGyroSupportEnabled() ? View.VISIBLE : View.GONE);

        LinearLayout gyroHead = new LinearLayout(this);
        gyroHead.setOrientation(LinearLayout.HORIZONTAL);
        gyroHead.setGravity(Gravity.CENTER_VERTICAL);
        UiKit.VectorIconView gyroIc = new UiKit.VectorIconView(this, "gyro", UiKit.MUTED);
        LinearLayout.LayoutParams gyroIcLp = new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18));
        gyroIcLp.rightMargin = UiKit.dp(this, 12);
        gyroHead.addView(gyroIc, gyroIcLp);
        LinearLayout gyroCopy = new LinearLayout(this);
        gyroCopy.setOrientation(LinearLayout.VERTICAL);
        gyroCopy.addView(makeText("Gyro Support", 13.5f, UiKit.TEXT, true));
        gyroCopy.addView(makeText("Turn the phone to look around. Requires a gyroscope sensor.", 10.5f, UiKit.MUTED_LOW, false));
        gyroHead.addView(gyroCopy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        UiKit.PillToggleView gyroToggle = new UiKit.PillToggleView(this, store.isGyroSupportEnabled());
        gyroToggle.setTag(UiKit.TOGGLE_TAG);
        gyroToggle.setLayoutParams(new LinearLayout.LayoutParams(
                UiKit.dp(this, UiKit.PillToggleView.TRACK_WIDTH_DP),
                UiKit.dp(this, UiKit.PillToggleView.TRACK_HEIGHT_DP)));
        gyroToggle.setOnCheckedChangeListener(new UiKit.PillToggleView.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(UiKit.PillToggleView view, boolean checked) {
                store.setGyroSupportEnabled(checked);
                gyroSettings.setVisibility(checked && gyroSettingsExpanded ? View.VISIBLE : View.GONE);
                toast(checked ? "Gyro enabled" : "Gyro disabled");
            }
        });
        gyroHead.addView(gyroToggle);

        final UiKit.VectorIconView gyroGear = new UiKit.VectorIconView(this, "settings",
                (gyroSettingsExpanded && store.isGyroSupportEnabled()) ? UiKit.TEXT : UiKit.MUTED);
        LinearLayout.LayoutParams gyroGearLp = new LinearLayout.LayoutParams(UiKit.dp(this, 24), UiKit.dp(this, 24));
        gyroGearLp.leftMargin = UiKit.dp(this, 10);
        gyroGear.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4));
        gyroGear.setBackground(UiKit.rounded(this, UiKit.BG_ELEVATED, UiKit.BORDER, UiKit.RADIUS_CHIP_DP));
        gyroGear.setClickable(true);
        gyroGear.setFocusable(true);
        gyroGear.setContentDescription("Gyro settings");
        gyroGear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                gyroSettingsExpanded = !gyroSettingsExpanded;
                boolean vis = gyroSettingsExpanded && store.isGyroSupportEnabled();
                gyroSettings.setVisibility(vis ? View.VISIBLE : View.GONE);
                gyroGear.setIconColor(vis ? UiKit.TEXT : UiKit.MUTED);
            }
        });
        gyroHead.addView(gyroGear, gyroGearLp);
        gyroCard.addView(gyroHead, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int gyroSens = store.getGyroSensitivityPct();
        final TextView gyroValPill = makeText(gyroSens + "%", 10.5f, UiKit.ACCENT_SOFT, true);
        gyroValPill.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        gyroValPill.setBackground(UiKit.rounded(this, UiKit.BG_BASE, UiKit.BORDER, 8));
        gyroValPill.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
        LinearLayout gyroSensHead = new LinearLayout(this);
        gyroSensHead.setOrientation(LinearLayout.HORIZONTAL);
        gyroSensHead.setGravity(Gravity.CENTER_VERTICAL);
        gyroSensHead.addView(makeText("Sensitivity", 11.5f, UiKit.TEXT_SECONDARY, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        gyroSensHead.addView(gyroValPill);
        gyroSettings.addView(gyroSensHead, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final SeekBar gyroBar = new SeekBar(this);
        gyroBar.setMax(275);
        gyroBar.setProgress(gyroSens - 25);
        gyroBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int pct = 25 + p;
                store.setGyroSensitivityPct(pct);
                gyroValPill.setText(pct + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        LinearLayout.LayoutParams gyroBarLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gyroBarLp.topMargin = UiKit.dp(this, 8);
        gyroSettings.addView(gyroBar, gyroBarLp);

        LinearLayout gyroPresets = makeSpacedBtnGroup(
                presetGyroButton(50), presetGyroButton(100), presetGyroButton(200));
        for (int gi = 0; gi < gyroPresets.getChildCount(); gi++) {
            gyroPresets.getChildAt(gi).setOnClickListener(new GyroPresetClickListener(gyroBar,
                    gi == 0 ? 50 : (gi == 1 ? 100 : 200)));
        }
        gyroSettings.addView(gyroPresets, gyroBarLp);

        gyroSettings.addView(makePcToggleRow(
                "invert",
                "Invert Gyro",
                "Reverse the look direction when you tilt the phone.",
                store.isGyroInverted(),
                new UiKit.PillToggleView.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(UiKit.PillToggleView view, boolean checked) {
                        store.setGyroInverted(checked);
                    }
                }));
        gyroCard.addView(gyroSettings, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(gyroCard);

        // ==================== PERFORMANCE ====================
        addPcSectionHeader(col, "PERFORMANCE", false);

        // Game Resolution Scale card
        LinearLayout resCard = makePcSettingCard();
        int curScale = store.getRenderScalePct();
        final int dispW = Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
        final int dispH = Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);

        LinearLayout resHead = new LinearLayout(this);
        resHead.setOrientation(LinearLayout.HORIZONTAL);
        resHead.setGravity(Gravity.CENTER_VERTICAL);
        UiKit.VectorIconView resIc = new UiKit.VectorIconView(this, "gauge", UiKit.MUTED);
        LinearLayout.LayoutParams riLp = new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18));
        riLp.rightMargin = UiKit.dp(this, 14);
        resHead.addView(resIc, riLp);
        LinearLayout resCopy = new LinearLayout(this);
        resCopy.setOrientation(LinearLayout.VERTICAL);
        resCopy.addView(makeText("Game Resolution Scale", 13.5f, UiKit.TEXT, true));
        resCopy.addView(makeText("Recommended: 65% to 80% on mobile GPUs. Lower boosts FPS further.", 10.5f, UiKit.MUTED_LOW, false));
        resHead.addView(resCopy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView resValPill = makeText(
                curScale + "% · " + Math.round(dispW * curScale / 100f) + "×" + Math.round(dispH * curScale / 100f),
                10.5f, UiKit.ACCENT_SOFT, true);
        resValPill.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        resValPill.setBackground(UiKit.rounded(this, UiKit.BG_BASE, UiKit.BORDER, 8));
        resValPill.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
        resHead.addView(resValPill);
        resCard.addView(resHead, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final SeekBar resBar = new SeekBar(this);
        resBar.setMax(60); // 40% .. 100%
        resBar.setProgress(Math.max(0, Math.min(60, curScale - 40)));
        final int[] presetVals = new int[] { 50, 65, 80, 100 };
        final String[] presetLabels = new String[] { "50% FPS", "65% Balanced", "80% Sharp", "100% Native" };
        final TextView[] presetBtns = new TextView[presetVals.length];

        resBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int pct = Math.max(40, Math.min(100, 40 + p));
                store.setRenderScalePct(pct);
                resValPill.setText(pct + "% · " + Math.round(dispW * pct / 100f) + "×" + Math.round(dispH * pct / 100f));
                if (hudRenderVal != null) hudRenderVal.setText(pct + "%");
                for (int k = 0; k < presetBtns.length; k++) {
                    if (presetBtns[k] != null) UiKit.applyButtonStyle(presetBtns[k], presetVals[k] == pct);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { refreshHomeState(); }
        });
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rbLp.topMargin = UiKit.dp(this, 10);
        resCard.addView(resBar, rbLp);

        LinearLayout resPresets = new LinearLayout(this);
        resPresets.setOrientation(LinearLayout.HORIZONTAL);
        for (int pi = 0; pi < presetVals.length; pi++) {
            final int pv = presetVals[pi];
            TextView pb = makeCompactButton(presetLabels[pi], pv == curScale);
            pb.setGravity(Gravity.CENTER);
            pb.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 6), UiKit.dp(this, 8), UiKit.dp(this, 6));
            pb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    resBar.setProgress(Math.max(0, Math.min(60, pv - 40)));
                    refreshHomeState();
                }
            });
            presetBtns[pi] = pb;
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (pi > 0) pLp.leftMargin = UiKit.dp(this, 6);
            resPresets.addView(pb, pLp);
        }
        LinearLayout.LayoutParams rpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rpLp.topMargin = UiKit.dp(this, 8);
        resCard.addView(resPresets, rpLp);
        col.addView(resCard);

        // JVM Memory & Renderer rows (clean PC-style rows)
        LauncherStore.HardwareInfo hw = store.getHardwareInfo();
        TextView optBtn = makeCompactButton("Optimize / JVM", false);
        optBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        optBtn.setOnClickListener(new CloseAndOpenOptimizeClickListener(this));
        col.addView(makePcSettingRow(
                "gauge",
                "Default Memory Allocation (-Xmx" + store.getHeapMb() + "M)",
                "Recommended: " + hw.recommendedHeapMb + " MB · Max safe: " + hw.maxSafeHeapMb + " MB",
                optBtn));

        TextView hudBtn = makeCompactButton("Open HUD", false);
        hudBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        hudBtn.setOnClickListener(new CloseAndOpenHudClickListener(this));
        col.addView(makePcSettingRow(
                "sliders",
                "Touch HUD & Renderer",
                "Active renderer: " + settingsRendererLabel(store.getRendererMode()),
                hudBtn));

        // Collapsible Advanced Java & Storage Options (exact PC Settings pattern!)
        final LinearLayout advCard = makePcSettingCard();
        LinearLayout advHeader = new LinearLayout(this);
        advHeader.setOrientation(LinearLayout.HORIZONTAL);
        advHeader.setGravity(Gravity.CENTER_VERTICAL);
        final MobilePcPages.ChevronIconView advChevron = new MobilePcPages.ChevronIconView(this, settingsAdvancedExpanded);
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18));
        chLp.rightMargin = UiKit.dp(this, 14);
        advHeader.addView(advChevron, chLp);
        TextView advTitleTv = makeText("Advanced Java & Storage Options", 13.5f, UiKit.TEXT, true);
        advTitleTv.setSingleLine(false);
        advHeader.addView(advTitleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        setRuntimeStatus = makeRuntimeStatusText(MinecraftInstaller.isJre21Installed(this));
        LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rsLp.leftMargin = UiKit.dp(this, 10);
        advHeader.addView(setRuntimeStatus, rsLp);
        advCard.addView(advHeader, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final LinearLayout advBody = new LinearLayout(this);
        advBody.setOrientation(LinearLayout.VERTICAL);
        advBody.setVisibility(settingsAdvancedExpanded ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        abLp.topMargin = UiKit.dp(this, 12);

        advBody.addView(makeText(
                "ARM64 OpenJDK 25 (MC 26.3) & OpenJDK 21 (MC 1.21.11) · Engine: "
                + (RustFastEngine.isAvailable() ? "Rust Native FastDL" : "Java Parallel"),
                10f, UiKit.MUTED, false));
        LinearLayout jreBtnRow = new LinearLayout(this);
        jreBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView dlJ25Btn = makeCompactButton(
                runtimeInstalling ? "Installing..." : (MinecraftInstaller.isJre25Installed(this) ? "Reinstall JVM 25 (Rust)" : "Download JVM 25 (Rust)"),
                true);
        dlJ25Btn.setEnabled(!runtimeInstalling);
        dlJ25Btn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        dlJ25Btn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { manualInstallJre(25, null); }
        });
        jreBtnRow.addView(dlJ25Btn);

        setRuntimeAction = makeCompactButton(
                runtimeInstalling ? "Installing..." : (MinecraftInstaller.isJre21Installed(this) ? "Reinstall JVM 21" : "Download JVM 21"),
                false);
        setRuntimeAction.setEnabled(!runtimeInstalling);
        setRuntimeAction.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        setRuntimeAction.setOnClickListener(new RetryRuntimeInstallClickListener(this));
        LinearLayout.LayoutParams ra2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ra2Lp.leftMargin = UiKit.dp(this, 8);
        jreBtnRow.addView(setRuntimeAction, ra2Lp);

        LinearLayout.LayoutParams raLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        raLp.topMargin = UiKit.dp(this, 6);
        raLp.bottomMargin = UiKit.dp(this, 12);
        advBody.addView(jreBtnRow, raLp);

        advBody.addView(makeText("Minecraft Data Directory", 11.5f, UiKit.TEXT, true));
        TextView dataPath = makeText(store.getMinecraftDir().getAbsolutePath(), 9.8f, UiKit.TEXT_SECONDARY, false);
        dataPath.setTypeface(Typeface.MONOSPACE);
        dataPath.setSingleLine(true);
        dataPath.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        dataPath.setTextIsSelectable(true);
        dataPath.setBackground(UiKit.rounded(this, UiKit.BG_BASE, UiKit.BORDER, 8));
        dataPath.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        LinearLayout.LayoutParams dpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dpLp.topMargin = UiKit.dp(this, 4);
        dpLp.bottomMargin = UiKit.dp(this, 10);
        advBody.addView(dataPath, dpLp);

        TextView browseDirBtn = makeCompactButton("Profile Folder", false);
        browseDirBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        browseDirBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                LauncherStore.Profile ap = store.getActiveProfile();
                showProfileDirectoryBrowser(ap, store.getProfileDir(ap));
            }
        });
        TextView openLogBtn = makeCompactButton("latest.log", false);
        openLogBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        openLogBtn.setOnClickListener(new OpenLogClickListener(this));
        TextView debugBtn = makeCompactButton("Debug Center", true);
        debugBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        debugBtn.setOnClickListener(new OpenDebugConsoleClickListener(this));
        TextView resetWarnBtn = makeCompactButton("Reset Mod Warnings", false);
        resetWarnBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        resetWarnBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { resetModPreflightIgnores(); }
        });
        advBody.addView(makeSpacedBtnGroup(browseDirBtn, openLogBtn, debugBtn, resetWarnBtn));
        advCard.addView(advBody, abLp);

        advHeader.setClickable(true);
        advHeader.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                settingsAdvancedExpanded = !settingsAdvancedExpanded;
                advBody.setVisibility(settingsAdvancedExpanded ? View.VISIBLE : View.GONE);
                advChevron.setExpanded(settingsAdvancedExpanded);
            }
        });
        col.addView(advCard);

        // ==================== IMPORTS & CONTROLS ====================
        addPcSectionHeader(col, "IMPORTS & CONTROLS", false);

        TextView upZipBtn = makeCompactButton("Upload .zip", false);
        upZipBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        upZipBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { launchImportProfileZipPicker(); }
        });
        TextView upJsonBtn = makeCompactButton("Import .json", false);
        upJsonBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        upJsonBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { launchImportControlsJsonPicker(); }
        });
        col.addView(makePcSettingRow(
                "download",
                "Import Profile & Touch Controls",
                "Extract a profile archive (.zip) or import a custom touch layout (.json).",
                makeSpacedBtnGroup(upZipBtn, upJsonBtn)));

        // ==================== UPDATES & PRIVACY ====================
        addPcSectionHeader(col, "UPDATES & PRIVACY", false);

        TextView updBtn = makeCompactButton("Open Updates", false);
        updBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        updBtn.setOnClickListener(new CloseAndOpenUpdatesClickListener(this));
        col.addView(makePcSettingRow(
                "refresh",
                "Minevex Launcher v" + LauncherStore.APP_VERSION,
                "Android ARM64 standalone build · Connected to minevex.site.",
                updBtn));

        col.addView(makePcToggleRow(
                "download",
                "Check Updates on Startup",
                "Automatically check minevex.site for newer Android launcher releases when opening the app.",
                isCheckUpdatesOnStartup(),
                new UiKit.PillToggleView.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(UiKit.PillToggleView view, boolean checked) {
                        settingsPrefs().edit().putBoolean(PREF_CHECK_UPDATES_ON_START, checked).apply();
                    }
                }));

        col.addView(makePcToggleRow(
                "settings",
                "Anonymous Telemetry (Opt-In)",
                "Send anonymous client usage counts (version & random ID) to help improve Minevex.",
                isAnonymousTelemetryEnabled(),
                new UiKit.PillToggleView.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(UiKit.PillToggleView view, boolean checked) {
                        settingsPrefs().edit().putBoolean(PREF_ANON_TELEMETRY, checked).apply();
                    }
                }));

        // ==================== LEGAL & ATTRIBUTION ====================
        addPcSectionHeader(col, "LEGAL & ATTRIBUTION", false);

        TextView licBtn = makeCompactButton("Licenses", false);
        licBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        licBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showThirdPartyLicensesDialog(); }
        });
        TextView privBtn = makeCompactButton("Privacy Policy", false);
        privBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        privBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://minevex.site/privacy")));
                } catch (Throwable ignored) {}
            }
        });
        col.addView(makePcSettingRow(
                "blocks",
                "Not an official Minecraft product",
                "Not approved by or associated with Mojang or Microsoft. Includes GPLv3 & open-source notices.",
                makeSpacedBtnGroup(licBtn, privBtn)));

        page.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        settingsPageHost.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    void launchImportProfileZipPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                "application/zip", "application/x-zip-compressed"
            });
            startActivityForResult(i, REQ_IMPORT_PROFILE_ZIP);
        } catch (Throwable t) {
            toast("Unable to open file picker: " + t.getMessage());
        }
    }

    void launchImportControlsJsonPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            // Use plain */* so Android SAF file pickers (Xiaomi/Samsung/Pixel) never grey out .json files from Minevex/Minevex/Mojo folders
            i.setType("*/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, REQ_IMPORT_CONTROLS_JSON);
        } catch (Throwable t) {
            // Some OEM builds have no ACTION_OPEN_DOCUMENT handler (or it crashes):
            // fall back to ACTION_GET_CONTENT, which every device ships.
            try {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivityForResult(i, REQ_IMPORT_CONTROLS_JSON);
            } catch (Throwable t2) {
                toast("Unable to open file picker: " + t2.getMessage());
            }
        }
    }

    void launchImportModJarPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                "application/java-archive", "application/x-java-archive", "application/octet-stream", "*/*"
            });
            startActivityForResult(i, REQ_IMPORT_MOD_JAR);
        } catch (Throwable t) {
            toast("Unable to open file picker: " + t.getMessage());
        }
    }

    void launchImportTextureZipPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                "application/zip", "application/x-zip-compressed"
            });
            startActivityForResult(i, REQ_IMPORT_TEXTURE_ZIP);
        } catch (Throwable t) {
            toast("Unable to open file picker: " + t.getMessage());
        }
    }

    void launchImportShaderZipPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                "application/zip", "application/x-zip-compressed"
            });
            startActivityForResult(i, REQ_IMPORT_SHADER_ZIP);
        } catch (Throwable t) {
            toast("Unable to open file picker: " + t.getMessage());
        }
    }

    void launchImportModsZipPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {
                "application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"
            });
            startActivityForResult(i, REQ_IMPORT_MODS_ZIP);
        } catch (Throwable t) {
            toast("Unable to open file picker: " + t.getMessage());
        }
    }

    void launchImportSchematicPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, REQ_IMPORT_SCHEMATIC);
        } catch (Throwable t) {
            toast("Unable to open schematic picker: " + t.getMessage());
        }
    }

    void launchWorldZipPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_IMPORT_WORLD_ZIP);
        } catch (Throwable t) {
            toast("Unable to open world picker: " + t.getMessage());
        }
    }

    void launchModAssetPicker(String importerId) {
        pendingDirectImporterId = importerId != null ? importerId : "";
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_IMPORT_MOD_ASSET);
        } catch (Throwable t) {
            toast("Unable to open file picker: " + t.getMessage());
        }
    }

    void toggleMobileScreenRecording() {
        if (ScreenRecorderService.isRecording) {
            stopMobileScreenRecording();
            return;
        }
        android.content.SharedPreferences sp = getSharedPreferences("mvx_recorder_prefs", MODE_PRIVATE);
        boolean wantMic = sp.getBoolean("rec_mic", true);
        if (wantMic && android.os.Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { android.Manifest.permission.RECORD_AUDIO }, 9210);
            toast("Grant microphone permission, then tap REC again (or long-press REC to disable Mic).");
            return;
        }
        try {
            android.media.projection.MediaProjectionManager mpm =
                (android.media.projection.MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            if (mpm == null) { toast("Screen recording unavailable on this device."); return; }
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_SCREEN_RECORD);
        } catch (Throwable t) {
            toast("Unable to start recorder: " + t.getMessage());
        }
    }

    void stopMobileScreenRecording() {
        Intent si = new Intent(this, ScreenRecorderService.class);
        si.setAction(ScreenRecorderService.ACTION_STOP);
        startService(si);
        recHandler.postDelayed(new Runnable() {
            @Override public void run() {
                updateRecorderTopBarUi();
                if (ScreenRecorderService.lastSavedDisplay != null && ScreenRecorderService.lastSavedDisplay.length() > 0) {
                    toast("Video saved to " + ScreenRecorderService.lastSavedDisplay + " (Gallery / Photos)");
                }
            }
        }, 350L);
    }

    void updateRecorderTopBarUi() {
        if (topRecLabel == null || topRecPill == null) return;
        if (ScreenRecorderService.isRecording) {
            int sec = ScreenRecorderService.getElapsedSeconds();
            int m = sec / 60;
            int s = sec % 60;
            String tm = String.format(java.util.Locale.US, "%02d:%02d", m, s);
            topRecLabel.setText(ScreenRecorderService.isPaused ? ("PAUSED " + tm) : tm);
            topRecLabel.setTextColor(ScreenRecorderService.isPaused ? 0xFFFDE68A : 0xFFFDA4AF);
            if (topRecIcon != null) topRecIcon.setStrokeColor(ScreenRecorderService.isPaused ? 0xFFF59E0B : 0xFFF43F5E);
            topRecPill.setBackground(UiKit.rounded(this,
                ScreenRecorderService.isPaused ? 0x33F59E0B : 0x33E11D48,
                ScreenRecorderService.isPaused ? 0xFFF59E0B : 0xFFF43F5E, 8));
            if (topRecPauseBtn != null) {
                topRecPauseBtn.setText(ScreenRecorderService.isPaused ? "Resume" : "Pause");
                topRecPauseBtn.setVisibility(View.VISIBLE);
            }
            if (topRecStopBtn != null) topRecStopBtn.setVisibility(View.VISIBLE);
        } else {
            topRecLabel.setText("Rec");
            topRecLabel.setTextColor(UiKit.TEXT_SECONDARY);
            if (topRecIcon != null) topRecIcon.setStrokeColor(0xFFFDA4AF);
            topRecPill.setBackground(UiKit.rounded(this, UiKit.BG_CARD, UiKit.BORDER, 8));
            if (topRecPauseBtn != null) topRecPauseBtn.setVisibility(View.GONE);
            if (topRecStopBtn != null) topRecStopBtn.setVisibility(View.GONE);
        }
    }

    void showMobileRecorderSettingsDialog() {
        final android.content.SharedPreferences sp = getSharedPreferences("mvx_recorder_prefs", MODE_PRIVATE);
        int curRes = sp.getInt("rec_res", 720);
        int curFps = sp.getInt("rec_fps", 30);
        int curBr = sp.getInt("rec_bitrate", 5_000_000);
        final boolean[] micOn = new boolean[] { sp.getBoolean("rec_mic", true) };

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(makeText("Videos save automatically to Movies/Minevex so they show in Gallery / Photos & Videos.", 10f, UiKit.MUTED, false));

        final TextView resPill = makeCompactButton(curRes + "p", true);
        body.addView(makeChoiceRow("Resolution", new String[] { "1080p", "720p", "480p" }, resPill));

        final TextView fpsPill = makeCompactButton(curFps + " FPS", true);
        body.addView(makeChoiceRow("Frame Rate", new String[] { "60 FPS", "30 FPS" }, fpsPill));

        String qLbl = curBr >= 7_000_000 ? "High" : (curBr <= 3_000_000 ? "Low" : "Medium");
        final TextView qualPill = makeCompactButton(qLbl, true);
        body.addView(makeChoiceRow("Video Quality", new String[] { "High", "Medium", "Low" }, qualPill));

        final TextView micPill = makeCompactButton(micOn[0] ? "Mic: ON" : "Mic: OFF", micOn[0]);
        micPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                micOn[0] = !micOn[0];
                micPill.setText(micOn[0] ? "Mic: ON" : "Mic: OFF");
                micPill.setBackground(UiKit.rounded(MainActivity.this,
                    micOn[0] ? UiKit.ACCENT_TINT : UiKit.BG_SURFACE,
                    micOn[0] ? UiKit.ACCENT : UiKit.BORDER, 8));
            }
        });
        LinearLayout micRow = new LinearLayout(this);
        micRow.setOrientation(LinearLayout.HORIZONTAL);
        micRow.setGravity(Gravity.CENTER_VERTICAL);
        micRow.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 4));
        micRow.addView(makeText("Record Microphone (Simultaneous)", 11f, UiKit.TEXT, true),
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        micRow.addView(micPill);
        body.addView(micRow);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, UiKit.dp(this, 14), 0, 0);
        TextView closeBtn = makeCompactButton("Close", false);
        TextView saveBtn = makeCompactButton("Save Settings", true);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.leftMargin = UiKit.dp(this, 8);
        actions.addView(closeBtn);
        actions.addView(saveBtn, sLp);
        body.addView(actions);

        final Dialog dlg = showMinevexDialog("Screen Recorder Settings", "Tap REC to start/stop · Long-press REC for settings", body);
        closeBtn.setOnClickListener(new DismissDialogListener(dlg));
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int r = "1080p".equals(resPill.getText().toString()) ? 1080 : ("480p".equals(resPill.getText().toString()) ? 480 : 720);
                int f = resPill != null && fpsPill.getText().toString().startsWith("60") ? 60 : 30;
                String q = qualPill.getText().toString();
                int b = "High".equals(q) ? 8_000_000 : ("Low".equals(q) ? 2_500_000 : 5_000_000);
                sp.edit().putInt("rec_res", r).putInt("rec_fps", f).putInt("rec_bitrate", b).putBoolean("rec_mic", micOn[0]).apply();
                dlg.dismiss();
                toast("Recorder settings saved (" + r + "p · " + f + " FPS · " + q + ")");
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        PetCompanion.handleMicPermissionResult(requestCode, grantResults);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (PetCompanion.handleVoiceResult(requestCode, resultCode, data)) return;
        if (requestCode == REQ_SCREEN_RECORD) {
            if (resultCode != RESULT_OK || data == null) {
                toast("Screen recording cancelled.");
                return;
            }
            android.content.SharedPreferences sp = getSharedPreferences("mvx_recorder_prefs", MODE_PRIVATE);
            Intent si = new Intent(this, ScreenRecorderService.class);
            si.setAction(ScreenRecorderService.ACTION_START);
            si.putExtra(ScreenRecorderService.EXTRA_RESULT_CODE, resultCode);
            si.putExtra(ScreenRecorderService.EXTRA_RESULT_DATA, data);
            si.putExtra(ScreenRecorderService.EXTRA_RES_HEIGHT, sp.getInt("rec_res", 720));
            si.putExtra(ScreenRecorderService.EXTRA_FPS, sp.getInt("rec_fps", 30));
            si.putExtra(ScreenRecorderService.EXTRA_BITRATE, sp.getInt("rec_bitrate", 5_000_000));
            si.putExtra(ScreenRecorderService.EXTRA_RECORD_MIC, sp.getBoolean("rec_mic", true));
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(si);
            else startService(si);
            toast("Recording started! Saves automatically to Movies/Minevex.");
            recHandler.postDelayed(recUiTicker, 300L);
            return;
        }
        if (resultCode != RESULT_OK || data == null || (data.getData() == null && data.getClipData() == null)) return;
        final Uri uri = data.getData();
        // Multi-select results arrive in ClipData (getData() may be null/OEM-dependent).
        final java.util.List<Uri> importUris = new java.util.ArrayList<>();
        try {
            if (data.getClipData() != null) {
                for (int ci = 0; ci < data.getClipData().getItemCount(); ci++) {
                    Uri u = data.getClipData().getItemAt(ci).getUri();
                    if (u != null) importUris.add(u);
                }
            }
        } catch (Throwable ignored) {}
        if (importUris.isEmpty() && uri != null) importUris.add(uri);
        if (requestCode == REQ_IMPORT_PROFILE_ZIP) {
            toast("Extracting profile .zip...");
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        final ImportManager.ProfileImportResult res =
                            ImportManager.importProfileZip(MainActivity.this, store, uri);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                renderProfilesList();
                                refreshHomeState();
                                String summary = "Profile \"" + res.profile.name + "\" imported and activated!\n"
                                    + "• Minecraft: " + res.profile.mcVersion + " (" + res.profile.loader + ")\n"
                                    + "• Extracted files: " + res.filesExtracted + "\n"
                                    + "• Mods: " + res.modsCount + " · Resource Packs: " + res.resourcePacksCount;
                                showMessageDialog("Profile Imported (.zip)", summary);
                                selectTab(TAB_VERSIONS, true);
                            }
                        });
                    } catch (final Throwable e) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                showErrorDialog("Profile Import Failed",
                                    "Could not import profile .zip archive. Only valid .zip files are allowed.",
                                    String.valueOf(e.getMessage()));
                            }
                        });
                    }
                }
            }, "minevex-import-zip");
            t.setDaemon(true);
            t.start();
        } else if (requestCode == REQ_IMPORT_CONTROLS_JSON) {
            toast("Importing controls .json...");
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        final ImportManager.ControlsImportResult res =
                            ImportManager.importControlsJson(MainActivity.this, uri);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                String summary = "Saved as new Control Layout: \"" + res.profileName + "\" (your other layouts stay safe!)\n"
                                    + "• Source Format: " + res.sourceFormat + "\n"
                                    + "• Controls Imported: " + res.controlCount + "\n"
                                    + "You can switch layouts anytime in HUD -> Control Layouts or in-game Quick Menu.";
                                renderControlLayoutsList();
                                showMessageDialog("Controls Imported (.json)", summary);
                            }
                        });
                    } catch (final Throwable e) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                showErrorDialog("Controls Import Failed",
                                    "Could not parse controls .json file. Supports Minevex and compatible Android launcher JSON layouts.",
                                    String.valueOf(e.getMessage()));
                            }
                        });
                    }
                }
            }, "minevex-import-controls");
            t.setDaemon(true);
            t.start();
        } else if (requestCode == REQ_IMPORT_MOD_JAR) {
            toast("Importing mod (.jar)...");
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    int ok = 0;
                    String firstErr = null;
                    StringBuilder names = new StringBuilder();
                    for (Uri u : importUris) {
                        try {
                            ImportManager.ImportedFileResult res =
                                ImportManager.importModJar(MainActivity.this, store, u);
                            ok++;
                            if (names.length() > 0) names.append(", ");
                            names.append(res.fileName);
                        } catch (Throwable e) {
                            if (firstErr == null) firstErr = String.valueOf(e.getMessage());
                        }
                    }
                    final int okCount = ok;
                    final String okNames = names.toString();
                    final String errMsg = firstErr;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (okCount > 0) {
                                refreshSchematicControlsVisibility();
                                if (modsMode == MODS_INSTALLED) loadInstalledModsList();
                                toast(okCount == 1 ? "Mod imported: " + okNames : "Imported " + okCount + " mods");
                                runAutoCompatibilityCheck(true);
                            } else {
                                showErrorDialog("Mod Upload Failed",
                                    "Only valid .jar mod files can be imported.",
                                    errMsg);
                            }
                        }
                    });
                }
            }, "minevex-import-mod");
            t.setDaemon(true);
            t.start();
        } else if (requestCode == REQ_IMPORT_MODS_ZIP) {
            toast("Extracting mods from .zip...");
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    int ok = 0;
                    int jars = 0;
                    String firstErr = null;
                    for (Uri u : importUris) {
                        try {
                            ImportManager.ModsZipImportResult res =
                                ImportManager.importModsZip(MainActivity.this, store, u);
                            ok++;
                            jars += res.jarsExtracted;
                        } catch (Throwable e) {
                            if (firstErr == null) firstErr = String.valueOf(e.getMessage());
                        }
                    }
                    final int okCount = ok;
                    final int jarCount = jars;
                    final String errMsg = firstErr;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (okCount > 0) {
                                refreshSchematicControlsVisibility();
                                if (modsMode == MODS_INSTALLED) loadInstalledModsList();
                                else switchModsMode(MODS_INSTALLED);
                                toast("Imported " + jarCount + " mod(s) from " + okCount + " archive(s)");
                                runAutoCompatibilityCheck(true);
                            } else {
                                showErrorDialog("Mods (.zip) Upload Failed",
                                    "Could not import mods from .zip archive.",
                                    errMsg);
                            }
                        }
                    });
                }
            }, "minevex-import-mods-zip");
            t.setDaemon(true);
            t.start();
        } else if (requestCode == REQ_IMPORT_SCHEMATIC) {
            toast("Importing schematic...");
            final boolean hasWe = hasWorldEditMod(store.getActiveProfile());
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    int ok = 0;
                    int total = 0;
                    boolean syncedWe = false;
                    String firstErr = null;
                    for (Uri u : importUris) {
                        try {
                            ImportManager.SchematicImportResult res =
                                ImportManager.importSchematicFile(MainActivity.this, store, u, hasWe);
                            ok++;
                            total += res.count;
                            syncedWe |= res.syncedToWorldEdit;
                        } catch (Throwable e) {
                            if (firstErr == null) firstErr = String.valueOf(e.getMessage());
                        }
                    }
                    final int okCount = ok;
                    final int totalCount = total;
                    final boolean syncedFinal = syncedWe;
                    final String errMsg = firstErr;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (okCount > 0) {
                                refreshSchematicControlsVisibility();
                                if (modsMode == MODS_SCHEMATICS) loadSchematicsList();
                                toast("Imported " + totalCount + " schematic(s) to schematics/"
                                    + (syncedFinal ? " (+ WorldEdit)" : ""));
                            } else {
                                showErrorDialog("Schematic Upload Failed",
                                    "Supports .litematic, .schem, .schematic, .nbt, or .zip containing schematics.",
                                    errMsg);
                            }
                        }
                    });
                }
            }, "minevex-import-schematic");
            t.setDaemon(true);
            t.start();
        } else if (requestCode == REQ_IMPORT_WORLD_ZIP) {
            toast("Importing world offline (.zip)...");
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        final ImportManager.WorldImportResult res =
                            ImportManager.importWorldZip(MainActivity.this, store, uri);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                toast("World imported: " + res.worldName + " (" + res.filesCopied + " files -> saves/)");
                            }
                        });
                    } catch (final Throwable e) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                showErrorDialog("World Upload Failed",
                                    "Select a valid Minecraft world .zip/.mcworld archive containing level.dat.",
                                    String.valueOf(e.getMessage()));
                            }
                        });
                    }
                }
            }, "minevex-import-world");
            t.setDaemon(true);
            t.start();
        } else if (requestCode == REQ_IMPORT_MOD_ASSET) {
            final String impId = pendingDirectImporterId;
            toast("Importing file directly to mod folder...");
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        final String summary = ImportManager.importModAssetDirect(MainActivity.this, store, impId, uri);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (modsMode == MODS_INSTALLED) loadInstalledModsList();
                                toast("Imported: " + summary);
                            }
                        });
                    } catch (final Throwable e) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                showErrorDialog("Direct Mod Import Failed", "Could not copy file to mod folder.", String.valueOf(e.getMessage()));
                            }
                        });
                    }
                }
            }, "minevex-import-mod-asset");
            t.setDaemon(true);
            t.start();
        } else if (requestCode == REQ_IMPORT_TEXTURE_ZIP) {
            toast("Importing texture pack (.zip)...");
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    int ok = 0;
                    String firstErr = null;
                    StringBuilder names = new StringBuilder();
                    for (Uri u : importUris) {
                        try {
                            ImportManager.ImportedFileResult res =
                                ImportManager.importResourcePackZip(MainActivity.this, store, u);
                            ok++;
                            if (names.length() > 0) names.append(", ");
                            names.append(res.fileName);
                        } catch (Throwable e) {
                            if (firstErr == null) firstErr = String.valueOf(e.getMessage());
                        }
                    }
                    final int okCount = ok;
                    final String okNames = names.toString();
                    final String errMsg = firstErr;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (okCount > 0) {
                                if (modsMode == MODS_INSTALLED) loadInstalledModsList();
                                toast(okCount == 1 ? "Texture pack imported: " + okNames : "Imported " + okCount + " texture packs");
                            } else {
                                showErrorDialog("Texture Pack Upload Failed",
                                    "Only valid .zip resource pack files can be imported.",
                                    errMsg);
                            }
                        }
                    });
                }
            }, "minevex-import-tex");
            t.setDaemon(true);
            t.start();
        } else if (requestCode == REQ_IMPORT_SHADER_ZIP) {
            toast("Importing shader pack (.zip)...");
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    int ok = 0;
                    String firstErr = null;
                    StringBuilder names = new StringBuilder();
                    for (Uri u : importUris) {
                        try {
                            ImportManager.ImportedFileResult res =
                                ImportManager.importShaderPackZip(MainActivity.this, store, u);
                            ok++;
                            if (names.length() > 0) names.append(", ");
                            names.append(res.fileName);
                        } catch (Throwable e) {
                            if (firstErr == null) firstErr = String.valueOf(e.getMessage());
                        }
                    }
                    final int okCount = ok;
                    final String okNames = names.toString();
                    final String errMsg = firstErr;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (okCount > 0) {
                                if (modsMode == MODS_INSTALLED) loadInstalledModsList();
                                toast(okCount == 1 ? "Shader pack imported: " + okNames + " -> shaderpacks/" : "Imported " + okCount + " shader packs");
                            } else {
                                showErrorDialog("Shader Pack Upload Failed",
                                    "Only valid .zip Iris/OptiFine shader packs (with a shaders/ folder) can be imported.",
                                    errMsg);
                            }
                        }
                    });
                }
            }, "minevex-import-shader");
            t.setDaemon(true);
            t.start();
        } else if (requestCode == REQ_PICK_CUSTOM_SKIN) {
            handlePickedCustomSkin(uri);
        }
    }

    void launchCustomSkinPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/png");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "image/png", "image/*" });
            startActivityForResult(intent, REQ_PICK_CUSTOM_SKIN);
        } catch (Throwable t) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.setType("image/*");
            startActivityForResult(fallback, REQ_PICK_CUSTOM_SKIN);
        }
    }

    void showCustomSkinNameDialog(final TextView labelTarget) {
        final String curUser = store.getUsername();
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(makeText("Enter a Minecraft username to use their skin, or upload your own PNG skin.", 11f, UiKit.MUTED, false));
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setSingleLine(true);
        input.setHint("MC username (e.g. Dream, Steve)");
        String existing = SkinViewer3DView.getSavedSkinName(this, curUser);
        input.setText(existing != null && !existing.isEmpty() ? existing : curUser);
        input.setTextColor(UiKit.TEXT);
        input.setHintTextColor(UiKit.MUTED);
        input.setBackground(UiKit.rounded(this, UiKit.BG_BASE, UiKit.BORDER, 8));
        input.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 8), UiKit.dp(this, 10), UiKit.dp(this, 8));
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inLp.topMargin = UiKit.dp(this, 10);
        body.addView(input, inLp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiKit.dp(this, 12);

        TextView uploadBtn = makeCompactButton("Upload PNG", false);
        TextView resetBtn = makeCompactButton("Reset", false);
        TextView applyBtn = makeCompactButton("Apply", true);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.leftMargin = UiKit.dp(this, 6);
        btnRow.addView(uploadBtn);
        btnRow.addView(resetBtn, spLp);
        btnRow.addView(applyBtn, spLp);
        body.addView(btnRow, brLp);

        final Dialog dlg = showMinevexDialog("Custom Skin", "Matches PC Skin Customizer", body);
        uploadBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { dlg.dismiss(); } catch (Exception ignored) {}
                launchCustomSkinPicker();
            }
        });
        resetBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { dlg.dismiss(); } catch (Exception ignored) {}
                SkinViewer3DView.clearCustomSkin(MainActivity.this, curUser);
                syncCustomSkinMetaToProfile("", null);
                if (labelTarget != null) labelTarget.setText("Skin");
                if (homeSkin3d != null) homeSkin3d.reloadSkin();
                if (homeAccountHead != null) engine.loadSkinHead(curUser, homeAccountHead);
                if (homeHeroAvatar != null) engine.loadSkinHead(curUser, homeHeroAvatar);
                toast("Reset to default account skin");
            }
        });
        applyBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String clean = input.getText().toString().trim().replaceAll("[^A-Za-z0-9_]", "");
                try { dlg.dismiss(); } catch (Exception ignored) {}
                SkinViewer3DView.setSavedSkinName(MainActivity.this, curUser, clean);
                if (labelTarget != null) labelTarget.setText(clean.isEmpty() ? "Skin" : clean);
                if (homeSkin3d != null) homeSkin3d.reloadSkin();
                if (homeAccountHead != null) engine.loadSkinHead(curUser, homeAccountHead);
                if (homeHeroAvatar != null) engine.loadSkinHead(curUser, homeHeroAvatar);
                syncCustomSkinMetaToProfile(clean, null);
                toast(clean.isEmpty() ? "Skin reset" : ("Skin set to " + clean));
            }
        });
    }

    private void handlePickedCustomSkin(final Uri uri) {
        final String curUser = store.getUsername();
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                    opts.inScaled = false;
                    java.io.InputStream is = getContentResolver().openInputStream(uri);
                    if (is == null) throw new Exception("Could not open selected image.");
                    final android.graphics.Bitmap bmp;
                    try {
                        bmp = android.graphics.BitmapFactory.decodeStream(is, null, opts);
                    } finally {
                        is.close();
                    }
                    if (bmp == null) throw new Exception("Selected file is not a valid PNG/image.");
                    if (bmp.getWidth() != 64 || (bmp.getHeight() != 64 && bmp.getHeight() != 32)) {
                        throw new Exception("Invalid Minecraft skin dimensions (" + bmp.getWidth() + "x" + bmp.getHeight() + "). Use 64x64 or 64x32 PNG.");
                    }
                    SkinViewer3DView.saveCustomSkinBitmap(MainActivity.this, curUser, bmp);
                    File profileCfgDir = new File(store.getProfileDir(store.getActiveProfile()), "config");
                    if (!profileCfgDir.exists()) profileCfgDir.mkdirs();
                    File profileSkin = new File(profileCfgDir, "minevex-custom-skin.png");
                    java.io.FileOutputStream fos = new java.io.FileOutputStream(profileSkin);
                    try {
                        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos);
                        fos.flush();
                    } finally {
                        fos.close();
                    }
                    syncCustomSkinMetaToProfile("", profileSkin.getAbsolutePath());
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (homeSkin3d != null) homeSkin3d.applyCustomSkinBitmap(bmp);
                            if (homeAccountHead != null) engine.loadSkinHead(curUser, homeAccountHead);
                            if (homeHeroAvatar != null) engine.loadSkinHead(curUser, homeHeroAvatar);
                            toast("Custom skin uploaded (" + bmp.getWidth() + "x" + bmp.getHeight() + ")!");
                        }
                    });
                } catch (final Throwable e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            showErrorDialog("Custom Skin Upload Failed",
                                    "Please select a valid 64x64 or 64x32 Minecraft skin PNG file.",
                                    String.valueOf(e.getMessage()));
                        }
                    });
                }
            }
        }, "minevex-custom-skin");
        t.setDaemon(true);
        t.start();
    }

    private void syncCustomSkinMetaToProfile(String skinName, String customPngPath) {
        // Tagged with the owning username so the mod only applies it to that account.
        SkinViewer3DView.writeProfileSkinMeta(this, store.getProfileDir(store.getActiveProfile()),
                store.getUsername(), skinName, customPngPath);
        LauncherLog.append(this, "SKINSYNC", "profile=" + store.getActiveProfile().name
                + " user=" + store.getUsername()
                + " skinName=" + (skinName == null ? "" : skinName)
                + " customPng=" + (customPngPath == null ? "none" : "yes"));
    }

    void showMessageDialog(String title, String message) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, UiKit.dp(this, 6), 0, UiKit.dp(this, 4));
        TextView tv = makeText(message, 11.5f, UiKit.TEXT, false);
        tv.setLineSpacing(UiKit.dp(this, 3), 1f);
        body.addView(tv);
        showMinevexDialog(title, "Minevex Launcher", body);
    }

    void dismissSettingsDialog() {
        if (settingsDialog != null) {
            settingsDialog.dismiss();
            settingsDialog = null;
        }
    }

    private static String settingsRendererLabel(String mode) {
        if (mode == null || mode.length() == 0 || "auto".equals(mode)) {
            return "Auto (MobileGLUES GL4 / LTW / GL4ES)";
        }
        if ("opengles3_ltw".equals(mode)) return "LTW GL3 (OpenGL ES 3)";
        if ("opengles2".equals(mode)) return "GL4ES (OpenGL ES 2)";
        if ("vulkan_zink".equals(mode)) return "Zink (Vulkan)";
        if ("mobileglues".equals(mode)) return "MobileGLUES";
        return mode;
    }

    void retryRuntimeInstall() {
        manualInstallJre(21, null);
    }

    void manualInstallJre(final int major, final TextView liveStatusView) {
        if (runtimeInstalling) {
            toast("A JVM runtime download is already running...");
            return;
        }
        runtimeInstalling = true;
        LauncherLog.append(this, "SIGNAL", "runtime install start java=" + major);
        refreshRuntimeStatusText();
        if (setRuntimeAction != null) {
            setRuntimeAction.setText("Installing...");
            setRuntimeAction.setEnabled(false);
        }
        if (homeProgressText != null && !isBusy) {
            homeProgressText.setText("Downloading Java " + major + " via Rust FastDL...");
            homeProgressText.setTextColor(0xFF38BDF8);
        }
        if (liveStatusView != null) {
            liveStatusView.setText("Starting Rust FastDL for Java " + major + "...");
            liveStatusView.setTextColor(0xFF38BDF8);
        }
        toast("Downloading ARM64 Java " + major + " via Rust FastDL...");
        LauncherLog.append(this, "RUNTIME", "Manual JRE " + major + " install requested (Rust=" + RustFastEngine.isAvailable() + ")");
        final MainActivity act = this;
        Thread worker = new Thread(new Runnable() {
            @Override public void run() {
                Throwable failure = null;
                try {
                    // Force fresh install if user clicked Reinstall
                    File marker = new File(major == 25 ? MinecraftInstaller.getJre25Dir(act) : MinecraftInstaller.getJre21Dir(act), ".ready");
                    if (marker.exists()) marker.delete();
                    MinecraftInstaller.InstallProgress prog = new MinecraftInstaller.InstallProgress() {
                        @Override public void onProgress(final int pct, final String stage) {
                            act.runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    int dispPct = Math.min(100, Math.max(0, (pct - 5) * 100 / 21));
                                    if (homeProgressBar != null && !isBusy) homeProgressBar.setProgress(dispPct);
                                    if (homeProgressText != null && !isBusy) homeProgressText.setText(stage);
                                    if (liveStatusView != null) liveStatusView.setText(dispPct + "% · " + stage);
                                }
                            });
                        }
                    };
                    if (major == 25) {
                        MinecraftInstaller.ensureJre25Installed(act, prog);
                    } else {
                        MinecraftInstaller.ensureJre21Installed(act, prog);
                    }
                } catch (Throwable t) {
                    failure = t;
                }
                final Throwable err = failure;
                act.runOnUiThread(new Runnable() {
                    @Override public void run() { act.onRuntimeInstallFinished(major, err, liveStatusView); }
                });
            }
        }, "minevex-runtime-install-" + major);
        worker.setDaemon(true);
        worker.start();
    }

    void onRuntimeInstallFinished(int major, Throwable error, TextView liveStatusView) {
        runtimeInstalling = false;
        refreshRuntimeStatusText();
        if (setRuntimeAction != null) {
            setRuntimeAction.setText(MinecraftInstaller.isJre21Installed(this) ? "Reinstall JVM 21" : "Download JVM 21");
            setRuntimeAction.setEnabled(true);
        }
        boolean ok = (major == 25) ? MinecraftInstaller.isJre25Installed(this) : MinecraftInstaller.isJre21Installed(this);
        if (error == null && ok) {
            LauncherLog.append(this, "RUNTIME", "Java " + major + " runtime verified after manual install");
            if (homeProgressBar != null && !isBusy) homeProgressBar.setProgress(100);
            if (liveStatusView != null) {
                liveStatusView.setText("Java " + major + " installed & verified (Rust FastDL)");
                liveStatusView.setTextColor(UiKit.GREEN);
            }
            refreshHomeState();
            loadMojangVersions();
            toast("Java " + major + " runtime installed and verified!");
            return;
        }
        String detail = error == null ? "Runtime still not verified" : String.valueOf(error.getMessage());
        LauncherLog.append(this, "RUNTIME", "Java " + major + " install failed: " + detail);
        if (liveStatusView != null) {
            liveStatusView.setText("Failed: " + detail);
            liveStatusView.setTextColor(0xFFF87171);
        }
        showErrorDialog("Java " + major + " Install Failed",
                "The verified ARM64 JRE " + major + " installer did not finish. Check storage and connection, then retry.",
                detail);
    }

    void manualDownloadVersion(final String mcVersion, final String loader, final TextView statusTarget) {
        if (isBusy || runtimeInstalling) {
            toast("Another download or launch is already running...");
            return;
        }
        isBusy = true;
        final int reqJ = MinecraftInstaller.requiresJava25(mcVersion) ? 25 : 21;
        if (statusTarget != null) {
            statusTarget.setText("Downloading MC " + mcVersion + " + JVM " + reqJ + " (Rust FastDL)...");
            statusTarget.setTextColor(0xFF38BDF8);
        }
        toast("Downloading Minecraft " + mcVersion + " + Java " + reqJ + "...");
        final MainActivity act = this;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                Throwable err = null;
                try {
                    LauncherStore.Profile temp = store.getActiveProfile();
                    LauncherStore.Profile target = new LauncherStore.Profile(
                            temp.id, temp.name, mcVersion, loader, temp.preset, temp.icon);
                    MinecraftInstaller.prepareCompleteInstallation(act, store, target, null, new MinecraftInstaller.InstallProgress() {
                        @Override public void onProgress(final int pct, final String stage) {
                            act.runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    if (homeProgressBar != null) homeProgressBar.setProgress(pct);
                                    if (homeProgressText != null) homeProgressText.setText(stage);
                                    if (statusTarget != null) statusTarget.setText(pct + "% · " + stage);
                                }
                            });
                        }
                    });
                } catch (Throwable ex) {
                    err = ex;
                }
                final Throwable finalErr = err;
                act.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        isBusy = false;
                        if (finalErr == null) {
                            toast("Minecraft " + mcVersion + " & Java " + reqJ + " ready!");
                            refreshHomeState();
                            loadMojangVersions();
                        } else {
                            if (statusTarget != null) {
                                statusTarget.setText("Download failed: " + finalErr.getMessage());
                                statusTarget.setTextColor(0xFFF87171);
                            }
                            showErrorDialog("Download MC " + mcVersion + " Failed",
                                    "Could not complete download. Check connection and storage.",
                                    String.valueOf(finalErr.getMessage()));
                        }
                    }
                });
            }
        }, "minevex-manual-ver-dl-" + mcVersion);
        t.setDaemon(true);
        t.start();
    }

    // ==================== VERSIONS, PROFILES & MINECRAFT ICONS ====================

    void renderProfilesList() {
        if (profilesPageHost != null) {
            MobilePcPages.populateProfilesPage(this, profilesPageHost);
        }
        if (profilesListContainer == null) return;
        profilesListContainer.removeAllViews();
        List<LauncherStore.Profile> list = store.getProfiles();
        LauncherStore.Profile active = store.getActiveProfile();

        for (int i = 0; i < list.size(); i++) {
            LauncherStore.Profile p = list.get(i);
            boolean isSupported = LauncherStore.isSupportedMcVersion(p.mcVersion);
            boolean isSel = isSupported && p.id.equals(active.id);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(UiKit.rounded(this, isSel ? UiKit.BG_ELEVATED : UiKit.BG_SURFACE,
                isSel ? UiKit.ACCENT : UiKit.BORDER, 9));
            row.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
            row.setAlpha(isSupported ? 1.0f : 0.42f);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            rLp.bottomMargin = UiKit.dp(this, 6);

            // Tap Minecraft icon to change icon anytime!
            MinecraftIcons.BlockIconView iconView = new MinecraftIcons.BlockIconView(this, p.icon);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(UiKit.dp(this, 30), UiKit.dp(this, 30));
            ivLp.rightMargin = UiKit.dp(this, 8);
            if (isSupported) iconView.setOnClickListener(new PickIconClickListener(this, p));
            row.addView(iconView, ivLp);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.addView(makeText(p.name + (isSupported ? "" : "  [DISABLED]"), 12f,
                isSupported ? UiKit.TEXT : UiKit.MUTED, true));
            info.addView(makeText("MC " + p.mcVersion + " · " + p.loader + " · " + formatPreset(p.preset)
                + (isSupported ? "" : " · Unsupported (Only 1.21.11 allowed)"), 9.5f,
                isSupported ? UiKit.MUTED : 0xFFFCA5A5, false));
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView dirBtn = makeCompactButton("Folder", false);
            LinearLayout.LayoutParams dirLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            dirLp.rightMargin = UiKit.dp(this, 8);
            final LauncherStore.Profile profRef = p;
            dirBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    showProfileDirectoryBrowser(profRef, store.getProfileDir(profRef));
                }
            });
            row.addView(dirBtn, dirLp);

            row.addView(makeText(!isSupported ? "Disabled" : (isSel ? "Active" : "Select"),
                10f, !isSupported ? UiKit.MUTED : (isSel ? UiKit.GREEN : UiKit.TEXT), true));
            if (isSupported) {
                UiKit.attachSpringTouch(row);
                row.setOnClickListener(new SelectProfileClickListener(this, p.id));
            } else {
                final String blockedVer = p.mcVersion;
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Toast.makeText(MainActivity.this,
                            "MC " + blockedVer + " is disabled. Only Minecraft 1.21.11 is currently supported.",
                            Toast.LENGTH_SHORT).show();
                    }
                });
            }
            profilesListContainer.addView(row, rLp);
        }
    }

    /** Built-in profile file directory viewer so players can inspect their profile folder & subfolders on any Android device. */
    void showProfileDirectoryBrowser(final LauncherStore.Profile profile, final File dir) {
        if (profile == null) return;
        final File rootDir = store.getProfileDir(profile);
        final File targetDir = (dir != null && dir.isDirectory()) ? dir : rootDir;
        if (!targetDir.exists()) targetDir.mkdirs();

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        TextView pathTv = makeText(targetDir.getAbsolutePath(), 9.5f, 0xFF38BDF8, false);
        pathTv.setTypeface(Typeface.MONOSPACE);
        pathTv.setTextIsSelectable(true);
        pathTv.setBackground(UiKit.rounded(this, UiKit.BG_BASE, UiKit.BORDER, 6));
        pathTv.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 6), UiKit.dp(this, 8), UiKit.dp(this, 6));
        body.addView(pathTv);

        LinearLayout topBtns = new LinearLayout(this);
        topBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        tbLp.topMargin = UiKit.dp(this, 6);
        tbLp.bottomMargin = UiKit.dp(this, 6);

        final Dialog[] dlgHolder = new Dialog[1];
        boolean canGoUp = !targetDir.getAbsolutePath().equals(rootDir.getAbsolutePath()) && targetDir.getParentFile() != null;
        if (canGoUp) {
            TextView upBtn = makeCompactButton(".. Up", false);
            LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            uLp.rightMargin = UiKit.dp(this, 6);
            upBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                    showProfileDirectoryBrowser(profile, targetDir.getParentFile());
                }
            });
            topBtns.addView(upBtn, uLp);
        }

        TextView copyPathBtn = makeCompactButton("Copy Path", false);
        copyPathBtn.setOnClickListener(new CopyTextClickListener(this, targetDir.getAbsolutePath(), "Copied profile folder path"));
        topBtns.addView(copyPathBtn);
        body.addView(topBtns, tbLp);

        ScrollView listScroll = new ScrollView(this);
        LinearLayout listCol = new LinearLayout(this);
        listCol.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(listCol);

        File[] entries = targetDir.listFiles();
        if (entries == null || entries.length == 0) {
            listCol.addView(makeText("Folder is empty. Mods, resourcepacks, saves, and configs will appear here.", 10.5f, UiKit.MUTED, false));
        } else {
            java.util.Arrays.sort(entries, new java.util.Comparator<File>() {
                @Override public int compare(File a, File b) {
                    if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            for (int i = 0; i < entries.length; i++) {
                final File f = entries[i];
                LinearLayout itemRow = new LinearLayout(this);
                itemRow.setOrientation(LinearLayout.HORIZONTAL);
                itemRow.setGravity(Gravity.CENTER_VERTICAL);
                itemRow.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, UiKit.BORDER, 7));
                itemRow.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 7), UiKit.dp(this, 9), UiKit.dp(this, 7));
                LinearLayout.LayoutParams irLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                );
                irLp.bottomMargin = UiKit.dp(this, 5);

                String prefix = f.isDirectory() ? "[DIR] " : "";
                TextView nameTv = makeText(prefix + f.getName(), 11f, f.isDirectory() ? 0xFFFBBF24 : UiKit.TEXT, f.isDirectory());
                itemRow.addView(nameTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                String meta = f.isDirectory() ? "Open ›" : MinecraftEngine.formatFileSize(f.length());
                itemRow.addView(makeText(meta, 9.5f, f.isDirectory() ? UiKit.ACCENT : UiKit.MUTED, f.isDirectory()));

                if (f.isDirectory()) {
                    itemRow.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                            showProfileDirectoryBrowser(profile, f);
                        }
                    });
                }
                listCol.addView(itemRow, irLp);
            }
        }
        body.addView(listScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 190)));

        dlgHolder[0] = showMinevexDialog("Profile Files · " + profile.name,
            "Minecraft " + profile.mcVersion + " (" + profile.loader + ")", body);
    }

    void showIconPickerForProfile(LauncherStore.Profile profile) {
        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        b.setTitle("Choose Minecraft Icon · " + profile.name);
        b.setItems(MinecraftIcons.ICON_LABELS, new ApplyProfileIconListener(this, profile));
        b.setNegativeButton("Cancel", null);
        b.show();
    }

    void loadMojangVersions() {
        // Runtime-install completion can fire before the Versions page is built.
        if (versionsStatusText == null || versionsListContainer == null) return;
        versionsStatusText.setText("Fetching official Mojang Java releases...");
        versionsListContainer.removeAllViews();
        versionsListContainer.addView(makeText("Loading releases from piston-meta.mojang.com...", 11f, UiKit.MUTED, false));
        engine.fetchMojangVersions(new VersionsLoadedCb(this));
    }

    void onVersionsLoaded(List<MinecraftEngine.VersionItem> list, String error) {
        if (versionsListContainer == null || versionsStatusText == null) return;
        versionsListContainer.removeAllViews();
        if (error != null) {
            versionsStatusText.setText(error);
            showErrorDialog("Version Manifest Error", error, "");
            return;
        }

        final LauncherStore.Profile active = store.getActiveProfile();
        final boolean hasJ25 = MinecraftInstaller.isJre25Installed(this);
        final boolean hasJ21 = MinecraftInstaller.isJre21Installed(this);
        final TextView jreStatusLine = makeText(
            "Java 21: " + (hasJ21 ? "Ready" : "Missing") + "  ·  Java 25: " + (hasJ25 ? "Ready" : "Missing"),
            9.5f, (hasJ25 && hasJ21) ? UiKit.GREEN : 0xFFFCD34D, true
        );

        // Approved 3-Column Square/Portrait Box Cards Row (1.21.11, 26.3, and 1.21.1 Trial Chambers!)
        final String[] supportedIds = new String[] { "1.21.11", "26.3", "1.21.1" };
        LinearLayout verGridRow = new LinearLayout(this);
        verGridRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams vgLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        vgLp.bottomMargin = UiKit.dp(this, 10);

        for (int vi = 0; vi < supportedIds.length; vi++) {
            final String targetVer = supportedIds[vi];
            final boolean is263 = "26.3".equals(targetVer);
            final boolean is1211 = "1.21.1".equals(targetVer);
            MinecraftEngine.VersionItem vItem = null;
            for (int i = 0; i < list.size(); i++) {
                if (targetVer.equals(list.get(i).id)) { vItem = list.get(i); break; }
            }
            if (vItem == null) {
                vItem = new MinecraftEngine.VersionItem();
                vItem.id = targetVer;
                vItem.releaseDate = is263 ? "2026-09-15" : (is1211 ? "2024-08-08" : "2025-12-09");
                vItem.installed = false;
            }
            final boolean isThisActive = targetVer.equals(active.mcVersion);
            final String blockReason = LauncherControl.mcBlockReason(this, targetVer);

            FrameLayout cardFrame = new FrameLayout(this);
            if (blockReason != null) cardFrame.setAlpha(0.55f);
            cardFrame.setBackground(UiKit.rounded(this, 0xFF111114, isThisActive ? 0xB88B5CF6 : 0x22FFFFFF, 18));
            cardFrame.setClipToOutline(true);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 214), 1f);
            if (vi < supportedIds.length - 1) cLp.rightMargin = UiKit.dp(this, 10);

            ImageView verArt = new ImageView(this);
            verArt.setImageResource(is263 ? R.drawable.mc_version_26_3
                    : (is1211 ? R.drawable.mc_version_1_21_1 : R.drawable.mc_version_1_21_11));
            verArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cardFrame.addView(verArt, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 132)
            ));

            GradientDrawable verScrim = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] { 0x2E09090B, 0x0009090B, 0xEA111114, 0xFF111114 }
            );
            View verScrimView = new View(this);
            verScrimView.setBackground(verScrim);
            cardFrame.addView(verScrimView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 138)
            ));

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 10), UiKit.dp(this, 11), UiKit.dp(this, 11));
            cardFrame.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ));

            // Top badges row
            LinearLayout badgesRow = new LinearLayout(this);
            badgesRow.setOrientation(LinearLayout.HORIZONTAL);
            badgesRow.setGravity(Gravity.CENTER_VERTICAL);
            // 1.21.11 = Recommended (latest stable); 1.21.1 = Best FPS (lightest
            // on mobile GPUs, the pick for low-end devices chasing max FPS).
            TextView relBadge = makeText(blockReason != null ? "Disabled" : (is263 ? "Latest" : (is1211 ? "Best FPS" : "Recommended")), 8.5f, 0xFFFAFAFA, true);
            relBadge.setBackground(UiKit.rounded(this, 0xB809090B, 0x24FFFFFF, 999));
            relBadge.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 2), UiKit.dp(this, 8), UiKit.dp(this, 2));
            badgesRow.addView(relBadge);
            badgesRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
            if (isThisActive) {
                badgesRow.addView(makeCheckBadge("Active", 0xFFFFFFFF, 0xD87C3AED, 0x40FFFFFF));
            } else if (vItem.installed) {
                badgesRow.addView(makeCheckBadge("Installed", 0xFFBBF7D0, 0xB814532D, 0x594ADE80));
            }
            card.addView(badgesRow);

            card.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

            card.addView(makeText("Minecraft " + targetVer, 15.5f, 0xFFFFFFFF, true));
            LinearLayout metaRow = new LinearLayout(this);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView fabricTag = makeText("Fabric", 8.5f, 0xFFE4E4E7, true);
            fabricTag.setBackground(UiKit.rounded(this, 0x17FFFFFF, 0x24FFFFFF, 5));
            fabricTag.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 1), UiKit.dp(this, 6), UiKit.dp(this, 1));
            metaRow.addView(fabricTag);
            metaRow.addView(makeText(
                is263 ? " · Java 25 · Synced Stack" : (is1211 ? " · Java 21 · Best FPS" : " · Java 21 · Vulkan & Realms"),
                9f, 0xFFA1A1AA, false
            ));
            LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mrLp.topMargin = UiKit.dp(this, 3);
            mrLp.bottomMargin = UiKit.dp(this, 9);
            card.addView(metaRow, mrLp);

            // Bottom Action Row: Use / Selected + Quick Mods + Offline DL
            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout useBtn = makeVectorActionButton(
                isThisActive ? "check" : "play",
                isThisActive ? "Selected" : "Use " + targetVer,
                isThisActive ? 0xFFFAFAFA : 0xFFFFFFFF,
                isThisActive ? 0x14FFFFFF : 0xFF7C3AED,
                isThisActive ? 0x29FFFFFF : 0x2EFFFFFF
            );
            useBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 7), UiKit.dp(this, 8), UiKit.dp(this, 7));
            useBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (blockReason != null) {
                        showErrorDialog("Version Disabled", "Minecraft " + targetVer + " is currently disabled.\n\n" + blockReason, "");
                        return;
                    }
                    // Prefer dedicated isolated profile for this version so 26.3, 1.21.11, and 1.21.1 keep clean synced mods!
                    LauncherStore.Profile matched = null;
                    List<LauncherStore.Profile> allP = store.getProfiles();
                    for (int pi = 0; pi < allP.size(); pi++) {
                        LauncherStore.Profile cand = allP.get(pi);
                        if (targetVer.equals(cand.mcVersion) && "fabric".equals(cand.loader)) {
                            matched = cand;
                            break;
                        }
                    }
                    if (matched != null) {
                        store.setActiveProfile(matched.id);
                    } else {
                        String pid = "pvp-" + targetVer.replace('.', '-');
                        LauncherStore.Profile np = new LauncherStore.Profile(pid, "Minevex " + targetVer, targetVer, "fabric", "competitive", "sword");
                        store.upsertProfile(np);
                        store.setActiveProfile(np.id);
                    }
                    refreshHomeState();
                    toast("Selected Minecraft " + targetVer + " · Fabric");
                    onVersionsLoaded(list, null);
                }
            });
            btnRow.addView(useBtn, new LinearLayout.LayoutParams(0, UiKit.dp(this, 32), 1f));

            FrameLayout modsIcBtn = new FrameLayout(this);
            modsIcBtn.setBackground(UiKit.rounded(this, 0x10FFFFFF, 0x1CFFFFFF, 10));
            modsIcBtn.addView(new UiKit.VectorIconView(this, "layers", 0xFFD4D4D8),
                new FrameLayout.LayoutParams(UiKit.dp(this, 13), UiKit.dp(this, 13), Gravity.CENTER));
            UiKit.attachSpringTouch(modsIcBtn);
            modsIcBtn.setOnClickListener(new TabClickListener(this, TAB_MODS));
            LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(UiKit.dp(this, 32), UiKit.dp(this, 32));
            mbLp.leftMargin = UiKit.dp(this, 5);
            btnRow.addView(modsIcBtn, mbLp);

            FrameLayout dlIcBtn = new FrameLayout(this);
            dlIcBtn.setBackground(UiKit.rounded(this, 0x10FFFFFF, 0x1CFFFFFF, 10));
            dlIcBtn.addView(new UiKit.VectorIconView(this, "download", 0xFFD4D4D8),
                new FrameLayout.LayoutParams(UiKit.dp(this, 13), UiKit.dp(this, 13), Gravity.CENTER));
            UiKit.attachSpringTouch(dlIcBtn);
            dlIcBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { manualDownloadVersion(targetVer, "fabric", jreStatusLine); }
            });
            LinearLayout.LayoutParams dbLp = new LinearLayout.LayoutParams(UiKit.dp(this, 32), UiKit.dp(this, 32));
            dbLp.leftMargin = UiKit.dp(this, 5);
            btnRow.addView(dlIcBtn, dbLp);

            card.addView(btnRow);
            verGridRow.addView(cardFrame, cLp);
        }

        versionsListContainer.addView(verGridRow, vgLp);

        // Compact Custom Instance / Import Strip directly beneath the 3 version cards
        LinearLayout createStrip = new LinearLayout(this);
        createStrip.setOrientation(LinearLayout.HORIZONTAL);
        createStrip.setGravity(Gravity.CENTER_VERTICAL);
        createStrip.setBackground(UiKit.rounded(this, 0xB8111114, 0x22FFFFFF, 14));
        createStrip.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 9), UiKit.dp(this, 12), UiKit.dp(this, 9));
        LinearLayout csText = new LinearLayout(this);
        csText.setOrientation(LinearLayout.VERTICAL);
        csText.addView(makeText("Custom Instance & Imports", 12f, 0xFFFAFAFA, true));
        csText.addView(makeText("Create a custom profile or import modpacks & offline worlds.", 9f, 0xFFA1A1AA, false));
        createStrip.addView(csText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView ccNew = makeCompactButton("+ New Profile", false);
        ccNew.setBackground(UiKit.rounded(this, 0x14FFFFFF, 0x24FFFFFF, 9));
        ccNew.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6));
        ccNew.setOnClickListener(new TabClickListener(this, TAB_PROFILES));
        LinearLayout.LayoutParams cnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cnLp.rightMargin = UiKit.dp(this, 6);
        createStrip.addView(ccNew, cnLp);

        TextView ccImp = makeCompactButton("Import Hub", true);
        ccImp.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6));
        ccImp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showUnifiedImportHubDialog(); }
        });
        createStrip.addView(ccImp);

        LinearLayout.LayoutParams csStripLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        csStripLp.bottomMargin = UiKit.dp(this, 10);
        versionsListContainer.addView(createStrip, csStripLp);

        // Compact Single-Line JVM Runtime Footer Strip (below the cards so cards stay front & center!)
        LinearLayout jreBar = new LinearLayout(this);
        jreBar.setOrientation(LinearLayout.HORIZONTAL);
        jreBar.setGravity(Gravity.CENTER_VERTICAL);
        jreBar.setBackground(UiKit.rounded(this, 0xCC111114, 0x18FFFFFF, 14));
        jreBar.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 8));
        jreBar.addView(makeText("Runtimes:  ", 10f, 0xFFE4E4E7, true));
        jreBar.addView(jreStatusLine, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView dlJ21 = makeCompactButton(hasJ21 ? "Reinstall J21" : "Install J21", false);
        dlJ21.setBackground(UiKit.rounded(this, 0x10FFFFFF, 0x20FFFFFF, 8));
        dlJ21.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 5), UiKit.dp(this, 9), UiKit.dp(this, 5));
        dlJ21.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { manualInstallJre(21, jreStatusLine); }
        });
        LinearLayout.LayoutParams j21Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        j21Lp.rightMargin = UiKit.dp(this, 6);
        jreBar.addView(dlJ21, j21Lp);

        TextView dlJ25 = makeCompactButton(hasJ25 ? "Reinstall J25" : "Install J25", false);
        dlJ25.setBackground(UiKit.rounded(this, 0x10FFFFFF, 0x20FFFFFF, 8));
        dlJ25.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 5), UiKit.dp(this, 9), UiKit.dp(this, 5));
        dlJ25.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { manualInstallJre(25, jreStatusLine); }
        });
        jreBar.addView(dlJ25);
        versionsListContainer.addView(jreBar);
    }

    void useVersionForActiveProfile(String mcVersion) {
        String mcBlock = LauncherControl.mcBlockReason(this, mcVersion);
        if (mcBlock != null) {
            showErrorDialog("Version Disabled", "Minecraft " + mcVersion + " is currently disabled.\n\n" + mcBlock, "");
            return;
        }
        if (!LauncherStore.isSupportedMcVersion(mcVersion)) {
            toast("Unsupported version " + mcVersion + ". Please use 26.3 or 1.21.11.");
            return;
        }
        LauncherStore.Profile p = store.getActiveProfile();
        LauncherLog.append(this, "VERSION", "Switch active profile " + p.name + " from " + p.mcVersion + " to " + mcVersion);
        p.mcVersion = mcVersion;
        store.upsertProfile(p);
        renderProfilesList();
        refreshHomeState();
        selectTab(TAB_HOME, true);
        toast("Switched to MC " + mcVersion + ". Press PLAY to launch.");
    }

    // ==================== MODS & MODPACKS MANAGER ====================

    /** Kind-axis pick (Packs/Textures/Shaders/Schematics): keeps the current
     *  Browse/Installed mode instead of always jumping to Modrinth search. */
    void switchModsKind(int kindMode) {
        modsKind = kindMode;
        if (kindMode == MODS_SCHEMATICS) {
            switchModsMode(MODS_SCHEMATICS);
        } else if (modsMode == MODS_INSTALLED) {
            pendingModsScrollY = -1; // land at the top of this kind's section, not mid-mods-list
            switchModsMode(MODS_INSTALLED); // stay installed; sections include this kind
        } else {
            switchModsMode(kindMode); // browsing this kind
        }
    }

    /** Mode-axis pick: Browse for the currently selected kind. */
    void switchModsShowBrowse() {
        if (modsKind == MODS_SCHEMATICS) return; // schematics are installed-only
        switchModsMode(modsKind);
    }

    /** Mode-axis pick: Installed for the currently selected kind (packs install
     *  as profiles, so they fall back to installed mods). */
    void switchModsShowInstalled() {
        if (modsKind == MODS_PACKS) modsKind = MODS_BROWSE;
        switchModsMode(modsKind == MODS_SCHEMATICS ? MODS_SCHEMATICS : MODS_INSTALLED);
    }

    void switchModsMode(int mode) {
        modsMode = mode;
        // Keep the kind axis in sync when a kind mode is entered directly
        // (shortcuts, search results); INSTALLED leaves modsKind untouched.
        if (mode == MODS_PACKS || mode == MODS_TEXTURES || mode == MODS_SHADERS
                || mode == MODS_SCHEMATICS || mode == MODS_BROWSE) {
            modsKind = mode;
        }
        refreshSchematicControlsVisibility();
        // Dual-axis highlighting: mode buttons follow Browse/Installed family,
        // kind buttons follow the selected kind — both can be active together.
        boolean browseFam = mode == MODS_BROWSE || mode == MODS_PACKS || mode == MODS_TEXTURES || mode == MODS_SHADERS;
        boolean instFam = mode == MODS_INSTALLED || mode == MODS_SCHEMATICS;
        UiKit.applySegmentStyle(modsTabInstalledBtn, instFam);
        UiKit.applySegmentStyle(modsTabBrowseBtn, browseFam);
        if (modsTabBrowseShortcutBtn != null) UiKit.applySegmentStyle(modsTabBrowseShortcutBtn, browseFam);
        UiKit.applySegmentStyle(modsTabPacksBtn, modsKind == MODS_PACKS);
        if (modsTabTexturesBtn != null) UiKit.applySegmentStyle(modsTabTexturesBtn, modsKind == MODS_TEXTURES);
        if (modsTabShadersBtn != null) UiKit.applySegmentStyle(modsTabShadersBtn, modsKind == MODS_SHADERS);
        if (modsTabSchematicsBtn != null) UiKit.applySegmentStyle(modsTabSchematicsBtn, mode == MODS_SCHEMATICS);

        modsBrowseBar.setVisibility(View.VISIBLE);
        modsQuickChips.setVisibility(View.GONE);
        modsQuickChips.removeAllViews();

        if (mode == MODS_INSTALLED) {
            if (modsSearchInput != null) modsSearchInput.setHint("Search installed mods...");
            loadInstalledModsList();
        } else if (mode == MODS_SCHEMATICS) {
            if (modsSearchInput != null) modsSearchInput.setHint("Search installed schematics...");
            loadSchematicsList();
        } else {
            modsSearchInput.setText("");
            String srcLabel = "curseforge".equals(modsSource) ? "CurseForge" : "Modrinth";
            if (mode == MODS_PACKS) {
                modsSearchInput.setHint("Search " + srcLabel + " Modpacks");
            } else if (mode == MODS_TEXTURES) {
                modsSearchInput.setHint("Search " + srcLabel + " Texture Packs");
            } else if (mode == MODS_SHADERS) {
                modsSearchInput.setHint("Search " + srcLabel + " Shaders");
            } else {
                modsSearchInput.setHint("Search " + srcLabel + " Fabric mods");
            }
            // Immediately clear Installed mods list and load real Modrinth catalog
            runModSearch("");
        }
    }

    /** Detects if the active profile has Litematica, WorldEdit, Axiom, Create, Schematica, or any schematic mod installed. */
    String detectSchematicModName(LauncherStore.Profile p) {
        if (p == null) return null;
        File modsDir = new File(store.getProfileDir(p), "mods");
        File[] files = modsDir.listFiles();
        if (files == null) return null;
        for (int i = 0; i < files.length; i++) {
            String n = files[i].getName().toLowerCase(java.util.Locale.US);
            if (!n.endsWith(".jar")) continue;
            if (n.contains("litematica") || n.contains("forgematica") || n.contains("syncmatica")) return "Litematica";
            if (n.contains("worldedit") || n.contains("fawe")) return "WorldEdit";
            if (n.contains("axiom")) return "Axiom";
            if (n.contains("schematica") || n.contains("schematic")) return "Schematic Mod";
            if (n.contains("structurize")) return "Structurize";
            if (n.contains("create")) return "Create";
            if (n.contains("effortless")) return "Effortless";
        }
        return null;
    }

    boolean hasWorldEditMod(LauncherStore.Profile p) {
        if (p == null) return false;
        File modsDir = new File(store.getProfileDir(p), "mods");
        File[] files = modsDir.listFiles();
        if (files == null) return false;
        for (int i = 0; i < files.length; i++) {
            String n = files[i].getName().toLowerCase(java.util.Locale.US);
            if (n.endsWith(".jar") && (n.contains("worldedit") || n.contains("fawe"))) return true;
        }
        return false;
    }

    void refreshSchematicControlsVisibility() {
        LauncherStore.Profile p = store.getActiveProfile();
        String modName = detectSchematicModName(p);
        File schemDir = new File(store.getProfileDir(p), "schematics");
        File[] existing = schemDir.isDirectory() ? schemDir.listFiles() : null;
        boolean hasFiles = existing != null && existing.length > 0;
        boolean show = (modName != null || hasFiles);
        if (modsTabSchematicsBtn != null) modsTabSchematicsBtn.setVisibility(show ? View.VISIBLE : View.GONE);
        if (modsUploadSchemBtn != null) modsUploadSchemBtn.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    void runAutoCompatibilityCheck(boolean showPopupIfIssues) {
        final LauncherStore.Profile ap = store.getActiveProfile();
        final File mDir = new File(store.getProfileDir(ap), "mods");
        final List<ModPreflight.Issue> issues = ModPreflight.scan(mDir, ap.mcVersion, ap.loader);
        if (modsAutoCompatBadge != null) {
            modsAutoCompatBadge.setBackground(null);
            View pillParent = modsAutoCompatBadge.getParent() instanceof View ? (View) modsAutoCompatBadge.getParent() : null;
            if (issues.isEmpty()) {
                modsAutoCompatBadge.setText("Clean");
                modsAutoCompatBadge.setTextColor(0xFFBBF7D0);
                if (pillParent != null) pillParent.setBackground(UiKit.rounded(this, 0x5514532D, 0x554ADE80, 10));
            } else {
                modsAutoCompatBadge.setText(issues.size() + " Issue" + (issues.size() == 1 ? "" : "s"));
                modsAutoCompatBadge.setTextColor(0xFFFDA4AF);
                if (pillParent != null) pillParent.setBackground(UiKit.rounded(this, 0x554C0519, 0x66FB7185, 10));
            }
        }
        if (showPopupIfIssues && !issues.isEmpty()) {
            showModPreflightDialog(ap, mDir, issues, null);
        }
    }

    void loadSchematicsList() {
        if (modsMode != MODS_SCHEMATICS) return;
        modsListContainer.removeAllViews();
        LauncherStore.Profile p = store.getActiveProfile();
        String detectedMod = detectSchematicModName(p);
        final File schemDir = new File(store.getProfileDir(p), "schematics");
        if (!schemDir.exists()) schemDir.mkdirs();

        // Info + Upload Schematic banner
        LinearLayout topCard = new LinearLayout(this);
        topCard.setOrientation(LinearLayout.HORIZONTAL);
        topCard.setGravity(Gravity.CENTER_VERTICAL);
        topCard.setBackground(UiKit.rounded(this, 0xFF0E1B2A, 0xFF38BDF8, 10));
        topCard.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 9), UiKit.dp(this, 12), UiKit.dp(this, 9));
        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.addView(makeText("Schematics Manager" + (detectedMod != null ? " (" + detectedMod + " Detected)" : ""), 11.5f, 0xFFE0F2FE, true));
        infoCol.addView(makeText("Supports .litematic, .schem, .schematic, .nbt & .zip bundles -> saved to schematics/.", 9f, UiKit.MUTED, false));
        topCard.addView(infoCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView upBtn = makeText("+ Upload Schematic", 9.8f, 0xFF09090B, true);
        upBtn.setBackground(UiKit.rounded(this, 0xFF38BDF8, 0, 7));
        upBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6));
        UiKit.attachSpringTouch(upBtn);
        upBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { launchImportSchematicPicker(); }
        });
        topCard.addView(upBtn);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tcLp.bottomMargin = UiKit.dp(this, 8);
        modsListContainer.addView(topCard, tcLp);

        File[] all = schemDir.listFiles();
        java.util.List<File> schems = new java.util.ArrayList<File>();
        if (all != null) {
            for (int i = 0; i < all.length; i++) {
                if (all[i].isFile() && ImportManager.isSchematicExtension(all[i].getName())) {
                    schems.add(all[i]);
                }
            }
        }
        final String schemQuery = modsSearchInput != null
                ? modsSearchInput.getText().toString().trim().toLowerCase(java.util.Locale.US) : "";
        if (schemQuery.length() > 0) {
            java.util.Iterator<File> sit = schems.iterator();
            while (sit.hasNext()) {
                if (!sit.next().getName().toLowerCase(java.util.Locale.US).contains(schemQuery)) sit.remove();
            }
        }
        modsStatusText.setText(p.name + " · " + schems.size() + " schematic(s) in schematics/");
        if (schems.isEmpty()) {
            TextView empty = makeText(schemQuery.length() > 0
                    ? "No schematics match \"" + schemQuery + "\""
                    : "No schematics installed yet. Tap + Upload Schematic to add .litematic or .schem files.", 11f, UiKit.MUTED, false);
            empty.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 16), UiKit.dp(this, 8), UiKit.dp(this, 16));
            modsListContainer.addView(empty);
            return;
        }
        for (int i = 0; i < schems.size(); i++) {
            final File sf = schems.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(UiKit.rounded(this, UiKit.BG_CARD, UiKit.BORDER, 9));
            row.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 8), UiKit.dp(this, 11), UiKit.dp(this, 8));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(makeText(sf.getName(), 11.2f, UiKit.TEXT, true));
            col.addView(makeText(MinecraftEngine.formatFileSize(sf.length()) + " · schematics/" + sf.getName(), 9f, UiKit.MUTED, false));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView del = makeText("Delete", 9.5f, 0xFFFDA4AF, true);
            del.setBackground(UiKit.rounded(this, 0xFF2A1219, 0xFFFB7185, 7));
            del.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 5), UiKit.dp(this, 9), UiKit.dp(this, 5));
            UiKit.attachSpringTouch(del);
            del.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (sf.delete()) {
                        toast("Deleted schematic: " + sf.getName());
                        loadSchematicsList();
                    }
                }
            });
            row.addView(del);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = UiKit.dp(this, 6);
            modsListContainer.addView(row, rLp);
        }

        // Preserve Mods ScrollView position after Enable/Disable toggle or Delete so it never jumps back to top!
        if (pendingModsScrollY >= 0 && modsScrollView != null) {
            final int restoreY = pendingModsScrollY;
            pendingModsScrollY = -1;
            modsScrollView.post(new Runnable() {
                @Override public void run() {
                    if (modsScrollView != null) modsScrollView.scrollTo(0, restoreY);
                }
            });
        }
    }

    void loadInstalledModsList() {
        ensurePageBuilt(TAB_MODS);
        LauncherStore.Profile p = store.getActiveProfile();
        modsStatusText.setText("Scanning " + p.name + " mods folder...");
        if (pendingModsScrollY < 0) {
            modsListContainer.removeAllViews();
        }
        engine.scanInstalledMods(p, new InstalledModsCb(this));
    }

    /** Centered empty state for a kind with nothing installed: folder icon +
     *  "This folder doesn't have any ..." text, instead of a blank list. */
    private LinearLayout buildEmptyKindView(String kindLabel, String hint) {
        LinearLayout empty = new LinearLayout(this);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 36), UiKit.dp(this, 16), UiKit.dp(this, 24));
        UiKit.VectorIconView folderIc = new UiKit.VectorIconView(this, "folder", UiKit.MUTED);
        folderIc.setAlpha(0.55f);
        LinearLayout.LayoutParams ficLp = new LinearLayout.LayoutParams(UiKit.dp(this, 46), UiKit.dp(this, 46));
        ficLp.bottomMargin = UiKit.dp(this, 10);
        empty.addView(folderIc, ficLp);
        TextView t = makeText("This folder doesn't have any " + kindLabel + " yet", 13f, UiKit.TEXT, true);
        t.setGravity(Gravity.CENTER);
        empty.addView(t);
        TextView s = makeText(hint, 11f, UiKit.MUTED, false);
        s.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sLp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp2.topMargin = UiKit.dp(this, 4);
        empty.addView(s, sLp2);
        return empty;
    }

    /** PC classifyModFile port: Performance/PvP/Visual/Utility/Other by keyword. */
    private static String classifyModCategory(String text) {
        String l = text == null ? "" : text.toLowerCase(java.util.Locale.US);
        if (l.contains("sodium") || l.contains("lithium") || l.contains("ferrite") || l.contains("cull")
                || l.contains("fast") || l.contains("fps") || l.contains("optim") || l.contains("krypton")
                || l.contains("starlight") || l.contains("noisium") || l.contains("c2me")) return "Performance";
        if (l.contains("pvp") || l.contains("minevex") || l.contains("armor") || l.contains("toggle")
                || l.contains("sprint") || l.contains("keystroke") || l.contains("cps") || l.contains("zoom")
                || l.contains("freelook") || l.contains("tiptap")) return "PvP";
        if (l.contains("iris") || l.contains("shader") || l.contains("cape") || l.contains("cosmetic")
                || l.contains("sound") || l.contains("anim") || l.contains("visual") || l.contains("fog")
                || l.contains("fullbright") || l.contains("reese")) return "Visual";
        if (l.contains("modmenu") || l.contains("fabric-api") || l.contains("cloth") || l.contains("config")
                || l.contains("jei") || l.contains("rei") || l.contains("emi") || l.contains("voice")
                || l.contains("map") || l.contains("litematica") || l.contains("appleskin")) return "Utility";
        return "Other";
    }

    private TextView makeTagChip(String label) {
        TextView chip = makeText(label, 9f, UiKit.MUTED, false);
        chip.setBackground(UiKit.rounded(this, UiKit.BG_ELEVATED, UiKit.BORDER, 5));
        chip.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 2), UiKit.dp(this, 6), UiKit.dp(this, 2));
        chip.setSingleLine(true);
        return chip;
    }

    /** Icon-only delete button matching PC's dark-red trash chip. */
    private FrameLayout makeDeleteIconButton(View.OnClickListener listener) {
        FrameLayout b = new FrameLayout(this);
        b.setBackground(UiKit.rounded(this, 0xFF3A1518, 0x66F87171, 999));
        b.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 7), UiKit.dp(this, 7), UiKit.dp(this, 7));
        UiKit.VectorIconView ic = new UiKit.VectorIconView(this, "trash", 0xFFF87171);
        ic.setLayoutParams(new FrameLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14), Gravity.CENTER));
        b.addView(ic);
        b.setClickable(true);
        b.setFocusable(true);
        if (listener != null) b.setOnClickListener(listener);
        return b;
    }

    /** Browse-card style installed item (mirrors the Modrinth browse cards):
     *  icon tile + title/size pill, filename under the title, status pill at
     *  bottom-left and toggle/delete at bottom-right. */
    private LinearLayout buildInstalledCard(String title, String fileLine, String category, long sizeBytes,
            android.graphics.Bitmap icon, boolean enabled, boolean showStatus,
            View toggleView, View deleteView) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.rounded(this, 0xDD141417, enabled ? UiKit.BORDER : 0xFF1E293B, UiKit.RADIUS_CARD_DP));
        card.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 10), UiKit.dp(this, 11), UiKit.dp(this, 10));
        card.setMinimumHeight(UiKit.dp(this, 136));
        card.setAlpha(enabled ? 1f : 0.62f);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        // PC parity: bare rounded icon with no bordered tile behind it.
        FrameLayout iconFrame = new FrameLayout(this);
        iconFrame.setBackground(UiKit.rounded(this, 0x00000000, 0, UiKit.RADIUS_PANEL_DP));
        iconFrame.setClipToOutline(true);
        LinearLayout.LayoutParams ifLp = new LinearLayout.LayoutParams(UiKit.dp(this, 38), UiKit.dp(this, 38));
        ifLp.rightMargin = UiKit.dp(this, 8);
        if (icon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(icon);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iconFrame.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            MinecraftIcons.BlockIconView fb = new MinecraftIcons.BlockIconView(this, "command");
            iconFrame.addView(fb, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        topRow.addView(iconFrame, ifLp);

        LinearLayout headerCol = new LinearLayout(this);
        headerCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout titleDlRow = new LinearLayout(this);
        titleDlRow.setOrientation(LinearLayout.HORIZONTAL);
        titleDlRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleTv = makeText(title, 11.5f, UiKit.TEXT, true);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleDlRow.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout sizeBadge = new LinearLayout(this);
        sizeBadge.setOrientation(LinearLayout.HORIZONTAL);
        sizeBadge.setGravity(Gravity.CENTER_VERTICAL);
        sizeBadge.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, 0, 6));
        sizeBadge.setPadding(UiKit.dp(this, 5), UiKit.dp(this, 2), UiKit.dp(this, 6), UiKit.dp(this, 2));
        UiKit.VectorIconView szIc = new UiKit.VectorIconView(this, "download", UiKit.MUTED);
        LinearLayout.LayoutParams szIcLp = new LinearLayout.LayoutParams(UiKit.dp(this, 9), UiKit.dp(this, 9));
        szIcLp.rightMargin = UiKit.dp(this, 3);
        sizeBadge.addView(szIc, szIcLp);
        sizeBadge.addView(makeText(MinecraftEngine.formatFileSize(sizeBytes), 9f, UiKit.TEXT_SECONDARY, true));
        LinearLayout.LayoutParams szBLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        szBLp.leftMargin = UiKit.dp(this, 5);
        titleDlRow.addView(sizeBadge, szBLp);
        headerCol.addView(titleDlRow);

        TextView fileTv = makeText(fileLine, 9.2f, UiKit.MUTED, false);
        fileTv.setMaxLines(1);
        fileTv.setEllipsize(TextUtils.TruncateAt.END);
        headerCol.addView(fileTv);
        topRow.addView(headerCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(topRow);

        if (category != null && category.length() > 0) {
            LinearLayout chipRow = new LinearLayout(this);
            chipRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipLp.topMargin = UiKit.dp(this, 8);
            chipRow.addView(makeTagChip(category));
            card.addView(chipRow, chipLp);
        }

        LinearLayout footerRow = new LinearLayout(this);
        footerRow.setOrientation(LinearLayout.HORIZONTAL);
        footerRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ftLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ftLp.topMargin = UiKit.dp(this, 10);
        if (showStatus) {
            View statusBadge;
            if (enabled) {
                // PC parity: transparent fill, solid green outline pill.
                statusBadge = makeCheckBadge("Enabled", 0xFF4ADE80, 0x00000000, 0xFF22C55E);
            } else {
                statusBadge = makeText("Disabled", 9.5f, UiKit.MUTED, true);
                statusBadge.setBackground(UiKit.rounded(this, UiKit.BG_ELEVATED, UiKit.BORDER, UiKit.RADIUS_CHIP_DP));
            }
            statusBadge.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 5), UiKit.dp(this, 9), UiKit.dp(this, 5));
            footerRow.addView(statusBadge);
        }
        footerRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        if (toggleView != null) {
            LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tbLp.leftMargin = UiKit.dp(this, 8);
            footerRow.addView(toggleView, tbLp);
        }
        if (deleteView != null) {
            LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlLp.leftMargin = UiKit.dp(this, 6);
            footerRow.addView(deleteView, dlLp);
        }
        card.addView(footerRow, ftLp);
        return card;
    }

    void onInstalledModsLoaded(List<MinecraftEngine.InstalledMod> mods) {
        if (modsMode != MODS_INSTALLED) return;
        lastInstalledMods = mods;
        modsListContainer.removeAllViews();
        // Live local search filter (search box in Installed mode). Stats below still
        // use the full list; only the rows are filtered.
        final String installedQuery = modsSearchInput != null
                ? modsSearchInput.getText().toString().trim().toLowerCase(java.util.Locale.US) : "";
        final java.util.List<MinecraftEngine.InstalledMod> visibleMods;
        if (installedQuery.length() > 0) {
            java.util.List<MinecraftEngine.InstalledMod> filtered = new java.util.ArrayList<MinecraftEngine.InstalledMod>();
            for (int i = 0; i < mods.size(); i++) {
                MinecraftEngine.InstalledMod mm = mods.get(i);
                String hay = ((mm.displayName != null ? mm.displayName : "") + " "
                        + (mm.fileName != null ? mm.fileName : "")).toLowerCase(java.util.Locale.US);
                if (hay.contains(installedQuery)) filtered.add(mm);
            }
            visibleMods = filtered;
        } else {
            visibleMods = mods;
        }
        LauncherStore.Profile p = store.getActiveProfile();

        long totalBytes = 0L;
        for (int i = 0; i < mods.size(); i++) totalBytes += mods.get(i).sizeBytes;
        String[] stackKeys = { "minevex-client-mod", "fabric-api", "modmenu", "cloth-config",
            "lithium", "ferrite", "moreculling", "badoptimizations" };
        int activeStack = 0;
        for (int k = 0; k < stackKeys.length; k++) {
            for (int i = 0; i < mods.size(); i++) {
                if (mods.get(i).fileName.toLowerCase().contains(stackKeys[k])) { activeStack++; break; }
            }
        }
        if (modsStackStatus != null) {
            modsStackStatus.setText("Minevex Mobile Optimization Stack (" + activeStack + "/" + stackKeys.length + " Active)");
        }
        if (modsAutoCompatBadge != null) {
            modsAutoCompatBadge.setText("Stack " + activeStack + "/" + stackKeys.length);
        }
        modsTabInstalledBtn.setText("Installed (" + mods.size() + ")");
        modsStatusText.setText(p.name + " · " + mods.size() + " mods · " + MinecraftEngine.formatFileSize(totalBytes));
        refreshSchematicControlsVisibility();
        if (!installedFilterRender) runAutoCompatibilityCheck(false);

        // Direct Mod File Importer strip (auto-detected for Litematica, WorldEdit, Axiom, ReplayMod, Flashback, Emotecraft, VoiceChat, Xaero)
        final List<ImportManager.ModImporterInfo> detectedImporters = ImportManager.detectModImporters(store.getProfileDir(p));
        if (!detectedImporters.isEmpty()) {
            LinearLayout impCard = new LinearLayout(this);
            impCard.setOrientation(LinearLayout.VERTICAL);
            impCard.setBackground(UiKit.rounded(this, 0xCC0D1B2A, 0x5538BDF8, UiKit.RADIUS_PANEL_DP));
            impCard.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 9), UiKit.dp(this, 12), UiKit.dp(this, 9));
            impCard.addView(makeText("Direct Mod File Importer (" + detectedImporters.size() + " mod folder(s) detected)", 11.2f, 0xFFE0F2FE, true));
            android.widget.HorizontalScrollView hScroll = new android.widget.HorizontalScrollView(this);
            hScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout chipRow = new LinearLayout(this);
            chipRow.setOrientation(LinearLayout.HORIZONTAL);
            chipRow.setPadding(0, UiKit.dp(this, 6), 0, 0);
            for (int ii = 0; ii < detectedImporters.size(); ii++) {
                final ImportManager.ModImporterInfo imp = detectedImporters.get(ii);
                TextView btn = makeText("+ " + imp.modName + " (" + imp.fileCount + ")", 9.5f, 0xFF09090B, true);
                btn.setBackground(UiKit.rounded(this, 0xFF38BDF8, 0, 7));
                btn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 6));
                UiKit.attachSpringTouch(btn);
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { launchModAssetPicker(imp.id); }
                });
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (ii > 0) blp.leftMargin = UiKit.dp(this, 7);
                chipRow.addView(btn, blp);
            }
            hScroll.addView(chipRow);
            impCard.addView(hScroll);
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            icLp.bottomMargin = UiKit.dp(this, 8);
            modsListContainer.addView(impCard, icLp);
        }

        // Automatic Incompatible & Duplicate Mods Detector banner right inside Installed Mods
        final File activeModsDir = new File(store.getProfileDir(p), "mods");
        final List<ModPreflight.Issue> detectedIssues = ModPreflight.scan(activeModsDir, p.mcVersion, p.loader);
        if (!detectedIssues.isEmpty()) {
            LinearLayout warnBanner = new LinearLayout(this);
            warnBanner.setOrientation(LinearLayout.HORIZONTAL);
            warnBanner.setGravity(Gravity.CENTER_VERTICAL);
            warnBanner.setBackground(UiKit.rounded(this, 0xCC2A1219, 0xFFFB7185, UiKit.RADIUS_PANEL_DP));
            warnBanner.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
            LinearLayout wCopy = new LinearLayout(this);
            wCopy.setOrientation(LinearLayout.VERTICAL);
            wCopy.addView(makeText("Mod Conflict / Duplicate Detected (" + detectedIssues.size() + ")", 12f, 0xFFFDA4AF, true));
            StringBuilder summary = new StringBuilder();
            for (int wi = 0; wi < detectedIssues.size(); wi++) {
                if (wi > 0) summary.append(" · ");
                summary.append(detectedIssues.get(wi).title);
            }
            wCopy.addView(makeText(summary.toString(), 10f, UiKit.TEXT_SECONDARY, false));
            warnBanner.addView(wCopy, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView fixNowBtn = makeCompactButton("Fix Now", true);
            fixNowBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
            fixNowBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    int fixed = ModPreflight.applyFixes(activeModsDir, detectedIssues);
                    toast(fixed > 0 ? "Fixed " + fixed + " conflicting/duplicate mod(s)" : "Review warnings in compatibility dialog");
                    if (fixed > 0) loadInstalledModsList();
                    else showModPreflightDialog(p, activeModsDir, detectedIssues, null);
                }
            });
            LinearLayout.LayoutParams fnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fnLp.leftMargin = UiKit.dp(this, 8);
            warnBanner.addView(fixNowBtn, fnLp);
            LinearLayout.LayoutParams wbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wbLp.bottomMargin = UiKit.dp(this, 8);
            modsListContainer.addView(warnBanner, wbLp);
        }

        // Kind-filtered Installed view (PC parity): picking Textures/Shaders while
        // in Installed shows only that kind's section, not the full stack.
        boolean showModsSection = modsKind == MODS_BROWSE;
        if (mods.isEmpty() && showModsSection) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 24), UiKit.dp(this, 16), UiKit.dp(this, 24));
            empty.addView(makeText("No mods installed in " + p.name + " yet", 13f, UiKit.TEXT, true));
            TextView sub = makeText("Install individual Fabric mods or 1-tap full Modrinth Modpacks (.mrpack) into their own profile.", 11f, UiKit.MUTED, false);
            sub.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = UiKit.dp(this, 4);
            sLp.bottomMargin = UiKit.dp(this, 12);
            empty.addView(sub, sLp);

            LinearLayout actRow = new LinearLayout(this);
            actRow.setOrientation(LinearLayout.HORIZONTAL);
            TextView goMods = makeCompactButton("Browse Mods", true);
            goMods.setOnClickListener(new SwitchModsModeListener(this, MODS_BROWSE));
            actRow.addView(goMods);
            TextView goPacks = makeCompactButton("Browse Modpacks", false);
            LinearLayout.LayoutParams gpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            gpLp.leftMargin = UiKit.dp(this, 8);
            goPacks.setOnClickListener(new SwitchModsModeListener(this, MODS_PACKS));
            actRow.addView(goPacks, gpLp);
            empty.addView(actRow);
            modsListContainer.addView(empty);
            return;
        }

        if (visibleMods.isEmpty() && installedQuery.length() > 0) {
            TextView noneMatch = makeText("No installed mods match \"" + installedQuery + "\"", 11.5f, UiKit.MUTED, true);
            noneMatch.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 16), UiKit.dp(this, 8), UiKit.dp(this, 16));
            modsListContainer.addView(noneMatch);
        }

        // 2-column Box Card Grid for installed mods (same look as Browse cards).
        LinearLayout installedRow = null;
        for (int i = 0; showModsSection && i < visibleMods.size(); i++) {
            MinecraftEngine.InstalledMod m = visibleMods.get(i);
            if (i % 2 == 0) {
                installedRow = new LinearLayout(this);
                installedRow.setOrientation(LinearLayout.HORIZONTAL);
                installedRow.setBaselineAligned(false);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.bottomMargin = UiKit.dp(this, 8);
                modsListContainer.addView(installedRow, rowLp);
            }
            // PC-parity bare pill switch (green when enabled) + icon-only delete chip.
            UiKit.PillToggleView toggleBtn = new UiKit.PillToggleView(this, m.enabled);
            toggleBtn.setTag(UiKit.TOGGLE_TAG);
            toggleBtn.setTrackColors(0xFF22C55E, 0xFF3F3F46);
            toggleBtn.setOnCheckedChangeListener((view, checked) -> toggleModFile(m.file));
            toggleBtn.setLayoutParams(new LinearLayout.LayoutParams(
                    UiKit.dp(this, UiKit.PillToggleView.TRACK_WIDTH_DP),
                    UiKit.dp(this, UiKit.PillToggleView.TRACK_HEIGHT_DP)));
            View delBtn = makeDeleteIconButton(new DeleteModClickListener(this, m.file, m.displayName));
            String fileLine = (m.version != null && m.version.length() > 0 ? "v" + m.version + " · " : "") + m.fileName;
            LinearLayout card = buildInstalledCard(m.displayName, fileLine, classifyModCategory(m.fileName), m.sizeBytes, m.icon, m.enabled, true, toggleBtn, delBtn);
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % 2 == 0) cardLp.rightMargin = UiKit.dp(this, 8);
            installedRow.addView(card, cardLp);
        }
        if (showModsSection && visibleMods.size() % 2 == 1 && installedRow != null) {
            installedRow.addView(new View(this), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        // Preserve Mods ScrollView position after Enable/Disable toggle or Delete so it never jumps back to top!
        if (pendingModsScrollY >= 0 && modsScrollView != null) {
            final int restoreY = pendingModsScrollY;
            pendingModsScrollY = -1;
            modsScrollView.post(new Runnable() {
                @Override public void run() {
                    if (modsScrollView != null) modsScrollView.scrollTo(0, restoreY);
                }
            });
        }

        // Also list Installed Texture Packs (resourcepacks/*.zip) with 1-tap Delete!
        File rpDir = new File(store.getProfileDir(store.getActiveProfile()), "resourcepacks");
        File[] rpFiles = rpDir.isDirectory() ? rpDir.listFiles() : null;
        java.util.ArrayList<File> packs = new java.util.ArrayList<File>();
        if (rpFiles != null) {
            for (int i = 0; i < rpFiles.length; i++) {
                if (rpFiles[i].isFile() && rpFiles[i].getName().toLowerCase().endsWith(".zip")) {
                    packs.add(rpFiles[i]);
                }
            }
        }
        if (installedQuery.length() > 0) {
            java.util.Iterator<File> pit = packs.iterator();
            while (pit.hasNext()) {
                if (!pit.next().getName().toLowerCase(java.util.Locale.US).contains(installedQuery)) pit.remove();
            }
        }
        if (packs.size() > 0 && (modsKind == MODS_BROWSE || modsKind == MODS_TEXTURES)) {
            TextView rpHdr = makeText("INSTALLED TEXTURE PACKS (" + packs.size() + ")", UiKit.TEXT_CAPTION_SP, UiKit.ACCENT_SOFT, true);
            UiKit.styleSectionLabel(rpHdr);
            LinearLayout.LayoutParams rhLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rhLp.topMargin = UiKit.dp(this, 10);
            rhLp.bottomMargin = UiKit.dp(this, 5);
            modsListContainer.addView(rpHdr, rhLp);

            LinearLayout packRow = null;
            for (int i = 0; i < packs.size(); i++) {
                final File pf = packs.get(i);
                if (i % 2 == 0) {
                    packRow = new LinearLayout(this);
                    packRow.setOrientation(LinearLayout.HORIZONTAL);
                    packRow.setBaselineAligned(false);
                    LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rowLp.bottomMargin = UiKit.dp(this, 8);
                    modsListContainer.addView(packRow, rowLp);
                }
                View delBtn = makeDeleteIconButton(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (pf.delete()) {
                            toast("Removed texture pack: " + pf.getName());
                            loadInstalledModsList();
                        } else {
                            toast("Could not remove texture pack");
                        }
                    }
                });
                LinearLayout card = buildInstalledCard(pf.getName().replace(".zip", ""),
                        "resourcepacks/" + pf.getName(), "Resource Pack", pf.length(), null, true, false, null, delBtn);
                LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i % 2 == 0) cardLp.rightMargin = UiKit.dp(this, 8);
                packRow.addView(card, cardLp);
            }
            if (packs.size() % 2 == 1 && packRow != null) {
                packRow.addView(new View(this), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
        }

        // Also list Installed Shader Packs (shaderpacks/*.zip) with 1-tap Delete,
        // same Browse-style cards — Installed mode hooks every content type.
        File spDir = new File(store.getProfileDir(store.getActiveProfile()), "shaderpacks");
        File[] spFiles = spDir.isDirectory() ? spDir.listFiles() : null;
        java.util.ArrayList<File> shaders = new java.util.ArrayList<File>();
        if (spFiles != null) {
            for (int i = 0; i < spFiles.length; i++) {
                if (spFiles[i].isFile() && spFiles[i].getName().toLowerCase(java.util.Locale.US).endsWith(".zip")) {
                    shaders.add(spFiles[i]);
                }
            }
        }
        if (installedQuery.length() > 0) {
            java.util.Iterator<File> sit = shaders.iterator();
            while (sit.hasNext()) {
                if (!sit.next().getName().toLowerCase(java.util.Locale.US).contains(installedQuery)) sit.remove();
            }
        }
        if (shaders.size() > 0 && (modsKind == MODS_BROWSE || modsKind == MODS_SHADERS)) {
            TextView spHdr = makeText("INSTALLED SHADER PACKS (" + shaders.size() + ")", UiKit.TEXT_CAPTION_SP, UiKit.ACCENT_SOFT, true);
            UiKit.styleSectionLabel(spHdr);
            LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            shLp.topMargin = UiKit.dp(this, 10);
            shLp.bottomMargin = UiKit.dp(this, 5);
            modsListContainer.addView(spHdr, shLp);

            LinearLayout shaderRow = null;
            for (int i = 0; i < shaders.size(); i++) {
                final File pf = shaders.get(i);
                if (i % 2 == 0) {
                    shaderRow = new LinearLayout(this);
                    shaderRow.setOrientation(LinearLayout.HORIZONTAL);
                    shaderRow.setBaselineAligned(false);
                    LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rowLp.bottomMargin = UiKit.dp(this, 8);
                    modsListContainer.addView(shaderRow, rowLp);
                }
                View delBtn = makeDeleteIconButton(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (pf.delete()) {
                            toast("Removed shader pack: " + pf.getName());
                            loadInstalledModsList();
                        } else {
                            toast("Could not remove shader pack");
                        }
                    }
                });
                LinearLayout card = buildInstalledCard(pf.getName().replace(".zip", ""),
                        "shaderpacks/" + pf.getName(), "Shader Pack", pf.length(), null, true, false, null, delBtn);
                LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i % 2 == 0) cardLp.rightMargin = UiKit.dp(this, 8);
                shaderRow.addView(card, cardLp);
            }
            if (shaders.size() % 2 == 1 && shaderRow != null) {
                shaderRow.addView(new View(this), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
        }

        // Empty kind view (centered icon + text) when the selected kind has nothing.
        if (modsKind == MODS_TEXTURES && packs.isEmpty()) {
            modsListContainer.addView(buildEmptyKindView("texture packs", "Browse Textures above or Import a .zip to add one."));
        } else if (modsKind == MODS_SHADERS && shaders.isEmpty()) {
            modsListContainer.addView(buildEmptyKindView("shader packs", "Browse Shaders above or Import a .zip to add one."));
        }
    }

    void toggleModFile(File f) {
        pendingModsScrollY = modsScrollView != null ? modsScrollView.getScrollY() : -1;
        if (engine.toggleInstalledMod(f)) {
            LauncherLog.append(this, "MODSYNC", "toggle " + f.getName()
                    + " -> " + (f.getName().endsWith(".disabled") ? "enabled" : "disabled"));
            loadInstalledModsList();
        } else {
            pendingModsScrollY = -1;
            LauncherLog.append(this, "MODSYNC", "toggle FAILED " + f.getName());
            toast("Could not toggle mod file");
        }
    }

    void deleteModFile(File f, String name) {
        pendingModsScrollY = modsScrollView != null ? modsScrollView.getScrollY() : -1;
        if (engine.deleteInstalledMod(f)) {
            LauncherLog.append(this, "MODSYNC", "deleted " + name + " (" + f.getName() + ")");
            toast("Removed " + name);
            loadInstalledModsList();
        } else {
            pendingModsScrollY = -1;
            LauncherLog.append(this, "MODSYNC", "delete FAILED " + name);
            toast("Could not delete mod");
        }
    }

    private String modsSortLabel(String s) {
        if ("downloads".equals(s)) return "Most downloaded";
        if ("newest".equals(s)) return "Newest first";
        if ("name".equals(s)) return "Name A-Z";
        return "Most relevant";
    }

    /** Minevex sort glyph per sort id (custom spark/stack/hourglass/name set). */
    private String modsSortIconName() {
        if ("downloads".equals(modsSort)) return "sort_stack";
        if ("newest".equals(modsSort)) return "sort_hour";
        if ("name".equals(modsSort)) return "sort_name";
        return "sort_spark";
    }

    private void updateModsPickerLabels() {
        boolean cf = "curseforge".equals(modsSource);
        if (modsSourceBtn != null) modsSourceBtn.setText(cf ? "CurseForge" : "Modrinth");
        if (modsSourceIcon != null) {
            modsSourceIcon.setIcon(cf ? "curseforge" : "modrinth");
            // Brand colors: Modrinth green / CurseForge orange.
            modsSourceIcon.setIconColor(cf ? 0xFFF16436 : 0xFF1BD96A);
        }
        if (modsSortBtn != null) modsSortBtn.setText(modsSortLabel(modsSort));
        if (modsSortIcon != null) {
            modsSortIcon.setIcon(modsSortIconName());
            modsSortIcon.setIconColor(UiKit.MUTED);
        }
    }

    private void toggleModsPicker(String which) {
        // Each dropdown lives in the right rail directly under its own button
        // (PC-style side panel), never a top row or a popup dialog.
        LinearLayout panel = "source".equals(which) ? modsSourcePanel : modsSortPanel;
        LinearLayout other = "source".equals(which) ? modsSortPanel : modsSourcePanel;
        if (panel == null) return;
        if (other != null) {
            other.setVisibility(View.GONE);
            other.removeAllViews();
        }
        modsPickerPanel = panel;
        if (which.equals(modsPickerOpen)) {
            modsPickerOpen = "";
            panel.setVisibility(View.GONE);
            panel.removeAllViews();
            return;
        }
        modsPickerOpen = which;
        panel.removeAllViews();
        panel.setVisibility(View.VISIBLE);
        panel.setBackground(UiKit.rounded(this, 0xF0141417, 0x22FFFFFF, 11));
        int pad = UiKit.dp(this, 5);
        panel.setPadding(pad, pad, pad, pad);
        if ("source".equals(which)) buildSourcePickerRows();
        else buildSortPickerRows();
        // Bring the opened dropdown into view inside the scrollable rail
        // (it expands below its button, which can be past the fold).
        if (modsRailScroll != null) {
            panel.post(new Runnable() {
                @Override public void run() {
                    if (modsRailScroll != null) modsRailScroll.smoothScrollTo(0, panel.getTop());
                }
            });
        }
    }

    private void buildSourcePickerRows() {
        String[] ids = new String[] { "modrinth", "curseforge" };
        String[] labels = new String[] { "Modrinth", "CurseForge" };
        for (int i = 0; i < ids.length; i++) {
            final int idx = i;
            boolean selected = ids[i].equals(modsSource);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(UiKit.rounded(this, selected ? 0x338B5CF6 : 0x0015151A,
                    selected ? 0xFF8B5CF6 : 0x0022FFFF, 9));
            row.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 7), UiKit.dp(this, 8), UiKit.dp(this, 7));
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = UiKit.dp(this, 3);
            // Real brand shapes in brand colors (Modrinth green / CurseForge orange).
            int brandColor = "curseforge".equals(ids[i]) ? 0xFFF16436 : 0xFF1BD96A;
            UiKit.VectorIconView ic = new UiKit.VectorIconView(this, ids[i], brandColor);
            row.addView(ic, new LinearLayout.LayoutParams(UiKit.dp(this, 15), UiKit.dp(this, 15)));
            TextView lbl = makeText(labels[i], 10f, UiKit.TEXT, true);
            // Wraps instead of truncating inside the narrow rail.
            LinearLayout.LayoutParams txLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            txLp.leftMargin = UiKit.dp(this, 8);
            row.addView(lbl, txLp);
            if (selected) {
                UiKit.VectorIconView chk = new UiKit.VectorIconView(this, "check", UiKit.MUTED);
                row.addView(chk, new LinearLayout.LayoutParams(UiKit.dp(this, 13), UiKit.dp(this, 13)));
            }
            UiKit.attachSpringTouch(row);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    modsSource = ids[idx];
                    updateModsPickerLabels();
                    toggleModsPicker("source"); // closes
                    if (modsMode == MODS_BROWSE || modsMode == MODS_PACKS || modsMode == MODS_TEXTURES || modsMode == MODS_SHADERS) {
                        runModSearch(null);
                    }
                }
            });
            modsSourcePanel.addView(row, rowLp);
        }
    }

    private void buildSortPickerRows() {
        String[] ids = new String[] { "relevance", "downloads", "newest", "name" };
        // Custom Minevex glyph family (spark / stacked chevrons / hourglass /
        // A-Z arrow) - plain gray, no colors, no stock circle icons.
        String[] icons = new String[] { "sort_spark", "sort_stack", "sort_hour", "sort_name" };
        for (int i = 0; i < ids.length; i++) {
            final int idx = i;
            boolean selected = ids[i].equals(modsSort);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(UiKit.rounded(this, selected ? 0x338B5CF6 : 0x0015151A,
                    selected ? 0xFF8B5CF6 : 0x0022FFFF, 9));
            row.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 7), UiKit.dp(this, 8), UiKit.dp(this, 7));
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = UiKit.dp(this, 3);
            UiKit.VectorIconView ic = new UiKit.VectorIconView(this, icons[i], UiKit.MUTED);
            row.addView(ic, new LinearLayout.LayoutParams(UiKit.dp(this, 14), UiKit.dp(this, 14)));
            TextView lbl = makeText(modsSortLabel(ids[i]), 10f, UiKit.TEXT, true);
            // Wraps instead of truncating ("Most downloaded" in the narrow rail).
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lblLp.leftMargin = UiKit.dp(this, 8);
            row.addView(lbl, lblLp);
            if (selected) {
                UiKit.VectorIconView chk = new UiKit.VectorIconView(this, "check", UiKit.MUTED);
                row.addView(chk, new LinearLayout.LayoutParams(UiKit.dp(this, 13), UiKit.dp(this, 13)));
            }
            UiKit.attachSpringTouch(row);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    modsSort = ids[idx];
                    updateModsPickerLabels();
                    toggleModsPicker("sort"); // closes
                    if (modsMode == MODS_BROWSE || modsMode == MODS_PACKS || modsMode == MODS_TEXTURES || modsMode == MODS_SHADERS) {
                        runModSearch(null);
                    }
                }
            });
            modsSortPanel.addView(row, rowLp);
        }
    }

    void runModSearch(String forcedQuery) {
        String q = forcedQuery != null ? forcedQuery : modsSearchInput.getText().toString().trim();
        if (forcedQuery != null) modsSearchInput.setText(forcedQuery);
        modsOffset = 0;
        modsTotalHits = 0;
        modsLoadingMore = false;
        modsListContainer.removeAllViews();
        boolean cf = "curseforge".equals(modsSource);
        String srcName = cf ? "CurseForge" : "Modrinth";
        LauncherStore.Profile p = store.getActiveProfile();
        if (modsMode == MODS_PACKS) {
            modsStatusText.setText("Searching " + srcName + " Fabric modpacks...");
            modsListContainer.addView(makeText("Querying " + srcName + " Modpacks API...", 11f, UiKit.MUTED, false));
            if (cf) {
                engine.searchCurseforge(q, p.mcVersion, "modpack", 0, modsSort, new ModsLoadedCb(this, MODS_PACKS, false));
            } else {
                engine.searchModrinthModpacksSorted(q, 0, modsSort, new ModsLoadedCb(this, MODS_PACKS, false));
            }
        } else if (modsMode == MODS_TEXTURES) {
            modsStatusText.setText("Searching " + srcName + " Texture Packs for MC " + p.mcVersion + "...");
            modsListContainer.addView(makeText("Querying " + srcName + " Resource Packs API...", 11f, UiKit.MUTED, false));
            if (cf) {
                engine.searchCurseforge(q, p.mcVersion, "resourcepack", 0, modsSort, new ModsLoadedCb(this, MODS_TEXTURES, false));
            } else {
                engine.searchModrinthResourcePacksSorted(q, p.mcVersion, 0, modsSort, new ModsLoadedCb(this, MODS_TEXTURES, false));
            }
        } else if (modsMode == MODS_SHADERS) {
            modsStatusText.setText("Searching " + srcName + " Shaders for MC " + p.mcVersion + "...");
            modsListContainer.addView(makeText("Querying " + srcName + " Shaders API...", 11f, UiKit.MUTED, false));
            if (cf) {
                engine.searchCurseforge(q, p.mcVersion, "shader", 0, modsSort, new ModsLoadedCb(this, MODS_SHADERS, false));
            } else {
                engine.searchModrinthShadersSorted(q, p.mcVersion, 0, modsSort, new ModsLoadedCb(this, MODS_SHADERS, false));
            }
        } else {
            modsStatusText.setText("Searching " + srcName + " for MC " + p.mcVersion + "...");
            modsListContainer.addView(makeText("Querying " + srcName + " Mods API...", 11f, UiKit.MUTED, false));
            if (cf) {
                engine.searchCurseforge(q, p.mcVersion, "mod", 0, modsSort, new ModsLoadedCb(this, MODS_BROWSE, false));
            } else {
                engine.searchModrinthSorted(q, p.mcVersion, 0, modsSort, new ModsLoadedCb(this, MODS_BROWSE, false));
            }
        }
    }

    void loadMoreMods() {
        if (modsLoadingMore || modsOffset >= modsTotalHits) return;
        modsLoadingMore = true;
        if (modsMoreBtn != null) {
            modsMoreBtn.setText("Loading Next Page...");
            modsMoreBtn.setAlpha(0.6f);
            modsMoreBtn.setClickable(false);
        }
        String q = modsSearchInput.getText().toString().trim();
        boolean cf = "curseforge".equals(modsSource);
        String mcVer = store.getActiveProfile().mcVersion;
        if (modsMode == MODS_PACKS) {
            if (cf) engine.searchCurseforge(q, mcVer, "modpack", modsOffset, modsSort, new ModsLoadedCb(this, MODS_PACKS, true));
            else engine.searchModrinthModpacksSorted(q, modsOffset, modsSort, new ModsLoadedCb(this, MODS_PACKS, true));
        } else if (modsMode == MODS_TEXTURES) {
            if (cf) engine.searchCurseforge(q, mcVer, "resourcepack", modsOffset, modsSort, new ModsLoadedCb(this, MODS_TEXTURES, true));
            else engine.searchModrinthResourcePacksSorted(q, mcVer, modsOffset, modsSort, new ModsLoadedCb(this, MODS_TEXTURES, true));
        } else if (modsMode == MODS_SHADERS) {
            if (cf) engine.searchCurseforge(q, mcVer, "shader", modsOffset, modsSort, new ModsLoadedCb(this, MODS_SHADERS, true));
            else engine.searchModrinthShadersSorted(q, mcVer, modsOffset, modsSort, new ModsLoadedCb(this, MODS_SHADERS, true));
        } else {
            if (cf) engine.searchCurseforge(q, mcVer, "mod", modsOffset, modsSort, new ModsLoadedCb(this, MODS_BROWSE, true));
            else engine.searchModrinthSorted(q, mcVer, modsOffset, modsSort, new ModsLoadedCb(this, MODS_BROWSE, true));
        }
    }

    void onModsScrollChanged() {
        if (modsMode == MODS_INSTALLED || modsLoadingMore || modsOffset >= modsTotalHits || modsScrollView == null) return;
        View child = modsScrollView.getChildAt(0);
        if (child == null) return;
        int bottomDist = child.getBottom() - (modsScrollView.getHeight() + modsScrollView.getScrollY());
        if (bottomDist <= UiKit.dp(this, 120)) {
            loadMoreMods();
        }
    }

    void onModsLoaded(List<MinecraftEngine.ModItem> mods, String error, int targetMode, boolean append) {
        if (targetMode != modsMode) return;
        boolean isPacks = (targetMode == MODS_PACKS);
        boolean isTextures = (targetMode == MODS_TEXTURES);
        boolean isShaders = (targetMode == MODS_SHADERS);
        modsLoadingMore = false;
        if (modsMoreBtn != null) {
            modsListContainer.removeView(modsMoreBtn);
            modsMoreBtn = null;
        }
        if (!append) modsListContainer.removeAllViews();
        if (error != null) {
            modsStatusText.setText(error);
            showErrorDialog("Modrinth Search Error", error, "");
            return;
        }
        modsOffset += mods.size();
        if (append) {
            modsStatusText.setText("Loaded " + modsOffset + " of " + modsTotalHits + " results");
        } else {
            String suffix = isPacks ? " Fabric modpacks"
                : (isTextures ? " Texture Packs for MC " + store.getActiveProfile().mcVersion
                : (isShaders ? " Shaders for MC " + store.getActiveProfile().mcVersion
                : " Fabric mods for MC " + store.getActiveProfile().mcVersion));
            modsStatusText.setText("Found " + modsTotalHits + suffix);
        }
        if (mods.isEmpty() && !append) {
            modsListContainer.addView(makeText("No matching results found.", 11.5f, UiKit.MUTED, false));
            return;
        }
        // 2-column Box Card Grid for Modrinth results (not wide horizontal strips!)
        LinearLayout currentModRow = null;
        for (int i = 0; i < mods.size(); i++) {
            final MinecraftEngine.ModItem m = mods.get(i);
            if (i % 2 == 0) {
                currentModRow = new LinearLayout(this);
                currentModRow.setOrientation(LinearLayout.HORIZONTAL);
                currentModRow.setBaselineAligned(false);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                );
                rowLp.bottomMargin = UiKit.dp(this, 8);
                modsListContainer.addView(currentModRow, rowLp);
            }

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(UiKit.rounded(this, 0xDD141417, UiKit.BORDER, UiKit.RADIUS_CARD_DP));
            card.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 10), UiKit.dp(this, 11), UiKit.dp(this, 10));
            card.setMinimumHeight(UiKit.dp(this, 136));
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % 2 == 0) cardLp.rightMargin = UiKit.dp(this, 8);

            // Top row: Icon + (Name + Author) + Download icon badge
            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            FrameLayout iconFrame = new FrameLayout(this);
            iconFrame.setBackground(UiKit.rounded(this, UiKit.BG_BASE, UiKit.BORDER, UiKit.RADIUS_PANEL_DP));
            iconFrame.setClipToOutline(true);
            LinearLayout.LayoutParams ifLp = new LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36));
            ifLp.rightMargin = UiKit.dp(this, 8);

            ImageView iconImg = new ImageView(this);
            iconImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iconImg.setImageResource(R.drawable.minevex_logo);
            iconFrame.addView(iconImg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            engine.loadRemoteIcon(m.iconUrl, iconImg);
            topRow.addView(iconFrame, ifLp);

            LinearLayout headerCol = new LinearLayout(this);
            headerCol.setOrientation(LinearLayout.VERTICAL);

            LinearLayout titleDlRow = new LinearLayout(this);
            titleDlRow.setOrientation(LinearLayout.HORIZONTAL);
            titleDlRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView titleTv = makeText(m.title, 11.5f, UiKit.TEXT, true);
            titleTv.setMaxLines(1);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            titleDlRow.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            // Download icon + compact count (icon-only, no "DLs" text)
            LinearLayout dlBadge = new LinearLayout(this);
            dlBadge.setOrientation(LinearLayout.HORIZONTAL);
            dlBadge.setGravity(Gravity.CENTER_VERTICAL);
            dlBadge.setBackground(UiKit.rounded(this, UiKit.BG_SURFACE, UiKit.BORDER, 6));
            dlBadge.setPadding(UiKit.dp(this, 5), UiKit.dp(this, 2), UiKit.dp(this, 6), UiKit.dp(this, 2));
            UiKit.VectorIconView dlIc = new UiKit.VectorIconView(this, "download", UiKit.MUTED);
            LinearLayout.LayoutParams dlIcLp = new LinearLayout.LayoutParams(UiKit.dp(this, 9), UiKit.dp(this, 9));
            dlIcLp.rightMargin = UiKit.dp(this, 3);
            dlBadge.addView(dlIc, dlIcLp);
            dlBadge.addView(makeText(MinecraftEngine.formatDownloads(m.downloads), 9f, UiKit.TEXT_SECONDARY, true));
            LinearLayout.LayoutParams dlBLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlBLp.leftMargin = UiKit.dp(this, 5);
            titleDlRow.addView(dlBadge, dlBLp);
            headerCol.addView(titleDlRow);

            // Author underneath Mod Name
            TextView authorTv = makeText("by " + m.author, 9.2f, UiKit.MUTED, false);
            authorTv.setMaxLines(1);
            authorTv.setEllipsize(TextUtils.TruncateAt.END);
            headerCol.addView(authorTv);

            topRow.addView(headerCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(topRow);

            // Description
            TextView desc = makeText(m.description, 9.8f, UiKit.MUTED, false);
            desc.setMinLines(2);
            desc.setMaxLines(2);
            desc.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            descLp.topMargin = UiKit.dp(this, 6);
            card.addView(desc, descLp);

            // Category tags (PC parity): classified chip + real Modrinth categories.
            {
                LinearLayout chipRow = new LinearLayout(this);
                chipRow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                chipLp.topMargin = UiKit.dp(this, 6);
                chipRow.addView(makeTagChip(classifyModCategory(m.slug + " " + m.title)));
                int addedChips = 1;
                if (m.categories != null) {
                    for (String c : m.categories) {
                        if (addedChips >= 3) break;
                        String lc = c.toLowerCase(java.util.Locale.US);
                        if (lc.equals("fabric") || lc.equals("forge") || lc.equals("neoforge") || lc.equals("quilt") || lc.equals("optimization")) continue;
                        String label = c.replace('-', ' ');
                        if (label.length() > 0) label = label.substring(0, 1).toUpperCase(java.util.Locale.US) + label.substring(1);
                        TextView tagChip = makeTagChip(label);
                        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        tcLp.leftMargin = UiKit.dp(this, 5);
                        chipRow.addView(tagChip, tcLp);
                        addedChips++;
                    }
                }
                card.addView(chipRow, chipLp);
            }

            // Bottom-Right Install Button
            LinearLayout footerRow = new LinearLayout(this);
            footerRow.setOrientation(LinearLayout.HORIZONTAL);
            footerRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams ftLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ftLp.topMargin = UiKit.dp(this, 10);

            File activeModsDir = new File(store.getProfileDir(store.getActiveProfile()), "mods");
            boolean alreadyInstalled = !isPacks && !isTextures && !isShaders && ModPreflight.isModInstalled(activeModsDir, m.slug, m.title);
            View instBtn;
            if (alreadyInstalled) {
                instBtn = makeCheckBadge("Installed", 0xFF4ADE80, 0x2622C55E, 0x6622C55E);
                instBtn.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 5), UiKit.dp(this, 9), UiKit.dp(this, 5));
            } else {
                TextView dlBtn = makeCompactButton(isPacks ? "Install Pack" : "Install", true);
                dlBtn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 5), UiKit.dp(this, 12), UiKit.dp(this, 5));
                if (isPacks) {
                    dlBtn.setOnClickListener(new InstallPackClickListener(this, m.slug, m.title));
                } else if (isTextures) {
                    dlBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { installResourcePack(m.slug); }
                    });
                } else if (isShaders) {
                    dlBtn.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { installShader(m.slug); }
                    });
                } else {
                    dlBtn.setOnClickListener(new InstallModClickListener(this, m.slug));
                }
                instBtn = dlBtn;
            }
            footerRow.addView(instBtn);
            card.addView(footerRow, ftLp);
            currentModRow.addView(card, cardLp);
        }
        if (mods.size() % 2 == 1 && currentModRow != null) {
            currentModRow.addView(new View(this), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        if (modsOffset < modsTotalHits) {
            modsMoreBtn = makeCompactButton("Load More (Next Page)", true);
            modsMoreBtn.setGravity(Gravity.CENTER);
            modsMoreBtn.setOnClickListener(new LoadMoreModsListener(this));
            LinearLayout.LayoutParams moreLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            moreLp.topMargin = UiKit.dp(this, 6);
            modsListContainer.addView(modsMoreBtn, moreLp);
        } else {
            modsMoreBtn = null;
            modsListContainer.addView(makeText("All results loaded (" + modsOffset + ")", 10.5f, UiKit.MUTED, false));
        }
    }

    void installMod(String slug) {
        LauncherStore.Profile p = store.getActiveProfile();
        File mDir = new File(store.getProfileDir(p), "mods");
        if (ModPreflight.isModInstalled(mDir, slug, slug)) {
            toast(slug + " is already installed in " + p.name + " (duplicate download blocked)");
            return;
        }
        modsProgressBar.setVisibility(View.VISIBLE);
        modsProgressBar.setProgress(10);
        modsStatusText.setText("Installing " + slug + "...");
        engine.installModrinthMod(p, slug, new ModInstallCb(this));
    }

    void installResourcePack(String slug) {
        LauncherStore.Profile p = store.getActiveProfile();
        modsProgressBar.setVisibility(View.VISIBLE);
        modsProgressBar.setProgress(10);
        modsStatusText.setText("Downloading texture pack " + slug + "...");
        engine.installModrinthResourcePack(p, slug, new ModInstallCb(this));
    }

    void installShader(String slug) {
        LauncherStore.Profile p = store.getActiveProfile();
        modsProgressBar.setVisibility(View.VISIBLE);
        modsProgressBar.setProgress(10);
        modsStatusText.setText("Downloading shader " + slug + "...");
        engine.installModrinthShader(p, slug, new ModInstallCb(this));
    }

    void requestLauncherRuntimePermissions(boolean userTriggered) {
        if (Build.VERSION.SDK_INT < 23) {
            if (userTriggered) toast("Permissions already granted on this Android version.");
            return;
        }
        List<String> needed = new java.util.ArrayList<String>();
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            needed.add(android.Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            needed.add("android.permission.POST_NOTIFICATIONS");
        }
        if (needed.isEmpty()) {
            if (userTriggered) toast("Voice Chat (Microphone) & Notification permissions are already granted!");
            return;
        }
        try {
            requestPermissions(needed.toArray(new String[0]), 9042);
        } catch (Throwable t) {
            if (userTriggered) toast("Could not open permission prompt: " + t.getMessage());
        }
    }

    void installModpack(String slug, String title) {
        modsProgressBar.setVisibility(View.VISIBLE);
        modsProgressBar.setProgress(5);
        modsStatusText.setText("Installing modpack " + title + "...");
        engine.installModrinthModpack(this, slug, title, "obsidian", new ModpackInstallCb(this));
    }

    // ==================== IN-APP APK UPDATER ====================

    void checkUpdatesSilently() {
        lastUpdateCheckMs = System.currentTimeMillis();
        if (updStatusBadge != null) updStatusBadge.setText("Checking minevex.site...");
        engine.checkMobileUpdates(new UpdateCheckCb(this));
    }

    void onUpdateResult(MinecraftEngine.UpdatePayload payload, String error) {
        ensurePageBuilt(TAB_UPDATES);
        if (error != null || payload == null) {
            updStatusBadge.setText("Offline · Could not check updates");
            updMetaText.setText(error != null ? error : "Connection failed");
            return;
        }
        lastUpdatePayload = payload;
        boolean skipped = payload.latestVersion.equals(store.getSkippedVersion());
        if (payload.updateAvailable) {
            updateDot.setVisibility(skipped ? View.GONE : View.VISIBLE);
            updStatusBadge.setText("Update Available: v" + payload.latestVersion + (skipped ? " (Skipped)" : ""));
            updStatusBadge.setBackground(UiKit.rounded(this, 0xFF1E1B4B, UiKit.ACCENT, UiKit.RADIUS_PANEL_DP));
            updDownloadBtn.setVisibility(View.VISIBLE);
            updSkipBtn.setVisibility(View.VISIBLE);
            if (!skipped) {
                UpdateNotificationService.postUpdateNotification(
                    this,
                    payload.latestVersion,
                    payload.title,
                    payload.summary,
                    payload.sizeBytes,
                    true
                );
            }
            if (!skipped && floatingUpdateCard != null) {
                String sz = payload.sizeBytes > 0 ? (" · " + MinecraftEngine.formatFileSize(payload.sizeBytes)) : "";
                floatUpdTitle.setText("Update Ready · v" + payload.latestVersion + sz);
                floatUpdSub.setText(payload.title != null && payload.title.length() > 0 ? payload.title : payload.summary);
                floatUpdProgress.setVisibility(View.GONE);
                floatUpdBtn.setText("Update Now");
                floatingUpdateCard.setAlpha(0f);
                floatingUpdateCard.setTranslationY(UiKit.dp(this, 24));
                floatingUpdateCard.setVisibility(View.VISIBLE);
                floatingUpdateCard.bringToFront();
                if (Build.VERSION.SDK_INT >= 21) floatingUpdateCard.setZ(100f);
                floatingUpdateCard.animate().alpha(1f).translationY(0f).setDuration(240).start();
            }
        } else {
            updateDot.setVisibility(View.GONE);
            if (floatingUpdateCard != null) floatingUpdateCard.setVisibility(View.GONE);
            updStatusBadge.setText("Up to Date (v" + LauncherStore.APP_VERSION + ")");
            updStatusBadge.setBackground(UiKit.rounded(this, 0xFF0F291E, UiKit.GREEN, UiKit.RADIUS_PANEL_DP));
            updDownloadBtn.setVisibility(View.GONE);
            updSkipBtn.setVisibility(View.GONE);
        }

        updTitleText.setText("v" + payload.latestVersion + " · " + payload.title);
        updSummaryText.setText(payload.summary);
        String sizeMb = payload.sizeBytes > 0 ? MinecraftEngine.formatFileSize(payload.sizeBytes) : "";
        updMetaText.setText("Released " + payload.date + (sizeMb.length() > 0 ? " · " + sizeMb : "") +
            (payload.sha256 != null && payload.sha256.length() >= 12 ? "\nSHA-256: " + payload.sha256.substring(0, 16) + "..." : ""));

        updChangesContainer.removeAllViews();
        if (payload.changes != null) {
            for (int i = 0; i < payload.changes.size(); i++) {
                TextView row = makeText("• " + payload.changes.get(i), 11f, UiKit.TEXT, false);
                row.setBackground(UiKit.surfaceBg(this));
                row.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 6), UiKit.dp(this, 9), UiKit.dp(this, 6));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = UiKit.dp(this, 5);
                updChangesContainer.addView(row, lp);
            }
        }
    }

    void startInAppApkUpdate() {
        if (isUpdatingApk || lastUpdatePayload == null || lastUpdatePayload.downloadUrl == null || lastUpdatePayload.downloadUrl.length() == 0) {
            return;
        }
        isUpdatingApk = true;
        updDownloadBtn.setText("Downloading...");
        updProgressText.setVisibility(View.VISIBLE);
        updProgressBar.setVisibility(View.VISIBLE);
        updProgressBar.setProgress(5);
        if (floatUpdBtn != null) floatUpdBtn.setText("Downloading...");
        if (floatUpdProgress != null) {
            floatUpdProgress.setVisibility(View.VISIBLE);
            floatUpdProgress.setProgress(5);
        }
        ApkUpdater.downloadAndVerifyApk(
            this,
            lastUpdatePayload.downloadUrl,
            lastUpdatePayload.latestVersion,
            lastUpdatePayload.sha256,
            new ApkUpdateDlCb(this)
        );
    }

    void startShaApkInstall() {
        if (isUpdatingApk || updShaInput == null) return;
        String rawSha = updShaInput.getText() != null ? updShaInput.getText().toString().trim() : "";
        if (rawSha.length() == 0) {
            Toast.makeText(this, "Paste a 64-character SHA-256 hash first.", Toast.LENGTH_SHORT).show();
            return;
        }
        isUpdatingApk = true;
        if (updShaBtn != null) updShaBtn.setText("...");
        updProgressText.setVisibility(View.VISIBLE);
        updProgressText.setText("Looking up SHA-256...");
        updProgressBar.setVisibility(View.VISIBLE);
        updProgressBar.setProgress(3);
        ApkUpdater.downloadAndVerifyBySha(this, rawSha, new ApkUpdateDlCb(this));
    }

    void dismissFloatingUpdate() {
        if (floatingUpdateCard != null) floatingUpdateCard.setVisibility(View.GONE);
    }

    // ==================== DEBUG CONSOLE & AUTO CRASH INSPECTOR ====================

    /** True while a recent RUNNING/NATIVE_BOOTING marker shows :game still owns the launch. */
    private boolean isGameSessionActive() {
        try {
            return isActiveSessionMarker(CrossProcessFlags.read(this, CrossProcessFlags.SESSION_FILE));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** A marker without a timestamp, or older than 15 minutes, cannot block a fresh launch. */
    private static boolean isActiveSessionMarker(org.json.JSONObject o) {
        if (o == null || o.length() == 0) return false;
        String status = o.optString("status", "");
        if (!"RUNNING".equals(status) && !"NATIVE_BOOTING".equals(status)) return false;
        long ts = o.optLong("timestamp", 0L);
        if (ts <= 0L) return false;
        return System.currentTimeMillis() - ts <= STALE_SESSION_MS;
    }

    /** Claims the session before :game is up, so the startup gap cannot take a second PLAY. */
    private void writeLaunchIntentMarker(MinecraftInstaller.LaunchSpec spec, LauncherStore.Profile profile) {
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("status", "RUNNING");
            o.put("stage", STAGE_LAUNCH_INTENT);
            o.put("exitCode", 0);
            o.put("mcVersion", spec != null ? spec.mcVersion : (profile != null ? profile.mcVersion : ""));
            o.put("loader", spec != null ? spec.loader : (profile != null ? profile.loader : ""));
            o.put("renderer", spec != null ? spec.renderer : store.getRendererMode());
            o.put("timestamp", System.currentTimeMillis());
            CrossProcessFlags.write(this, CrossProcessFlags.SESSION_FILE, o);
        } catch (Throwable ignored) {}
    }

    /** Removes only our own pre-start marker, never one GameActivity has taken over. */
    private void clearLaunchIntentMarker() {
        try {
            org.json.JSONObject o = CrossProcessFlags.read(this, CrossProcessFlags.SESSION_FILE);
            if (o.length() == 0) return;
            if ("RUNNING".equals(o.optString("status", ""))
                    && STAGE_LAUNCH_INTENT.equals(o.optString("stage", ""))) {
                CrossProcessFlags.delete(this, CrossProcessFlags.SESSION_FILE);
            }
        } catch (Throwable ignored) {}
    }

    void checkPreviousGameCrash() {
        try {
            org.json.JSONObject o = CrossProcessFlags.read(this, CrossProcessFlags.SESSION_FILE);
            if (o.length() == 0) return;
            String status = o.optString("status", "");
            if ("CLEAN_EXIT".equals(status) || "INSPECTED".equals(status) || "BOOT_STALL".equals(status)) return;
            LauncherStore.Profile active = store.getActiveProfile();
            // RUNNING and NATIVE_BOOTING are written while the game is starting. A launcher
            // resume during that window must not be mistaken for a crash or open the debug console.
            if (isActiveSessionMarker(o)) return;
            // A RUNNING/NATIVE_BOOTING marker older than 15 minutes belongs to a dead session.
            // Retire it without touching renderer, heap or mods so the next PLAY is accepted.
            if ("RUNNING".equals(status) || "NATIVE_BOOTING".equals(status)) {
                o.put("status", "INSPECTED");
                o.put("stage", "Retired stale session marker");
                CrossProcessFlags.write(this, CrossProcessFlags.SESSION_FILE, o);
                LauncherLog.append(this, "RECOVERY", "Retired stale session: status=" + status
                        + " profile=" + active.id + " mc=" + active.mcVersion
                        + " renderer=" + store.getRendererMode());
                return;
            }
            // Death before an exit code points to native boot, not the renderer. Modern MC
            // needs desktop GL 3.3, which GL4ES (GLES2) cannot provide, so keep LTW/Zink and
            // reduce memory + mods instead. GL4ES remains the fallback for legacy versions.
            if (!"ERROR".equals(status) && !status.startsWith("EXIT_")) {
                boolean legacy = active != null && (active.mcVersion.startsWith("1.8")
                        || active.mcVersion.startsWith("1.12") || active.mcVersion.startsWith("1.16"));
                if (legacy) {
                    store.setRendererMode("opengles2");
                } else if ("opengles2".equals(store.getRendererMode())) {
                    store.setRendererMode("auto");
                }
                if (store.getHeapMb() > 1024) store.setHeapMb(1024);
                LauncherLog.append(this, "RECOVERY", "Native boot failed before JVM; renderer="
                        + store.getRendererMode() + " heap=" + store.getHeapMb() + " legacy=" + legacy);
                toast("Native boot recovered. Check renderer or press PLAY again.");
            }
            o.put("status", "INSPECTED");
            CrossProcessFlags.write(this, CrossProcessFlags.SESSION_FILE, o);
            showDebugConsoleDialog(true, o);
        } catch (Throwable ignored) {}
    }

    /** Rendering-only cleanup for captured sections. Log files on disk are never modified. */
    private static String renderCapturedLog(String raw) {
        if (raw == null || raw.length() == 0) return "";
        String[] lines = raw.split("\n", -1);
        StringBuilder out = new StringBuilder();
        String previousKey = null;
        boolean first = true;
        for (String line : lines) {
            String rendered = unwrapNativeError(line);
            String key = logIdentity(rendered);
            if (!first && key.equals(previousKey)) continue;
            if (!first) out.append('\n');
            out.append(rendered);
            previousKey = key;
            first = false;
        }
        return out.toString();
    }

    /** Reduces nested [NATIVE_ERROR] nativeError= wrappers to the innermost payload and keeps
     *  a single lastNativeStage token. This changes only what is rendered, not stored logs. */
    private static String unwrapNativeError(String line) {
        if (line == null) return "";
        String s = line;
        String marker = "[NATIVE_ERROR] nativeError=";
        while (true) {
            int outer = s.indexOf(marker);
            if (outer < 0) break;
            int inner = s.indexOf(marker, outer + marker.length());
            if (inner < 0) break;
            s = s.substring(inner);
        }
        String stage = "; lastNativeStage=";
        int first = s.indexOf(stage);
        if (first >= 0) {
            String head = s.substring(0, first);
            String rest = s.substring(first);
            int next = rest.indexOf(stage, stage.length());
            if (next >= 0) s = head + rest.substring(next);
        }
        return s;
    }

    /** Identity used only to drop consecutive duplicate lines while rendering. */
    private static String logIdentity(String rendered) {
        String s = rendered.trim();
        boolean changed = true;
        while (changed) {
            changed = false;
            if (s.length() > 23 && Character.isDigit(s.charAt(0)) && s.charAt(4) == '-'
                    && s.charAt(7) == '-' && s.charAt(10) == ' ') {
                s = s.substring(23).trim();
                changed = true;
            }
            if (s.length() > 2 && Character.isDigit(s.charAt(0)) && s.charAt(2) == '-') {
                int colon = s.indexOf(": ");
                if (colon > 0 && colon < 80) {
                    s = s.substring(colon + 2).trim();
                    changed = true;
                }
            }
            while (s.startsWith("[")) {
                int end = s.indexOf(']');
                if (end < 0) break;
                s = s.substring(end + 1).trim();
                changed = true;
            }
        }
        return s;
    }

    /** Only a real [STAGE] event from the game process is a valid native stage. Assembled
     *  diagnostic fragments are never rendered as a stage. */
    private static String structuredNativeStage(org.json.JSONObject sessionObj) {
        if (sessionObj == null) return "Unknown";
        // Prefer the launcher-side structured token even when it is embedded inside a
        // session marker whose stage field also carries exit diagnostics.
        String extracted = extractStructuredStage(sessionObj.toString());
        if (!"Unknown".equals(extracted)) return extracted;
        extracted = extractStructuredStage(sessionObj.optString("lastNativeStage", ""));
        if (!"Unknown".equals(extracted)) return extracted;
        return structuredStageValue(sessionObj.optString("lastNativeStage", ""));
    }

    /** Finds a real structured stage event inside arbitrary diagnostic text. */
    private static String extractStructuredStage(String text) {
        if (text == null) return "Unknown";
        String s = text.replace('\r', ' ').replace('\n', ' ');
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "\\[STAGE\\]\\s*(?:\\[STAGE\\]\\s*)?id=(JVM_LIBRARY_LOAD|JVM_ENVIRONMENT_SETUP|JLI_LAUNCH|JLI_INVOCATION_STARTED|JLI_INVOCATION_RETURNED|JLI_INVOCATION_FAILED|JNI_INITIALIZATION|FABRIC_INITIALIZATION|MINECRAFT_BOOT|RENDERER_INITIALIZATION)\\b[^\\r\\n]*"
        ).matcher(s);
        if (!m.find()) return "Unknown";
        String msg = m.group().trim();
        String low = msg.toLowerCase(java.util.Locale.US);
        String[] fragments = new String[] {
                "nativeerror=", "exitreason=", "exitstatus=", "signal=", "logtail=", "[native_error]"
        };
        for (String fragment : fragments) {
            if (low.contains(fragment)) return "Unknown";
        }
        if (msg.length() > 120) msg = msg.substring(0, 120);
        return msg;
    }

    private static String structuredStageValue(String raw) {
        if (raw == null) return "Unknown";
        String s = raw.trim().replace('\r', ' ').replace('\n', ' ');
        if (s.length() == 0) return "Unknown";
        int idx = s.indexOf("[STAGE]");
        if (idx < 0) return "Unknown";
        String msg = s.substring(idx + "[STAGE]".length()).trim();
        if (msg.length() == 0) return "Unknown";
        String low = msg.toLowerCase(java.util.Locale.US);
        String[] fragments = new String[] {
            "nativeerror=", "lastnativestage=", "exitreason=", "exitstatus=",
            "signal=", "firstframerendered=", "logtail=", "lastbootstage=", "[native_error]"
        };
        for (String fragment : fragments) {
            if (low.contains(fragment)) return "Unknown";
        }
        if (msg.length() > 120) msg = msg.substring(0, 120);
        return msg;
    }

    /** Keeps short session stage labels but hides assembled log fragments. */
    private static String safeSessionStage(String raw) {
        if (raw == null || raw.trim().length() == 0) return "none";
        String s = raw.trim().replace('\r', ' ').replace('\n', ' ');
        String low = s.toLowerCase(java.util.Locale.US);
        String[] fragments = new String[] {
            "nativeerror=", "lastnativestage=", "exitreason=", "exitstatus=",
            "signal=", "firstframerendered=", "logtail=", "lastbootstage=", "[native_error]"
        };
        for (String fragment : fragments) {
            if (low.contains(fragment)) return "Unknown";
        }
        if (s.length() > 160) s = s.substring(0, 160);
        return s;
    }

    /** Supporting evidence shown with the diagnosis: only recorded session facts, no guesses. */
    private static String evidenceLine(String fullReport) {
        String evidence = "Evidence:";
        if (fullReport == null || fullReport.length() == 0) return evidence + " none";
        String[] lines = fullReport.split("\n");
        String[] wanted = new String[] { "Last Session:", "#0 reason=", "Process exit history unavailable" };
        String crashReason = null;
        String reportDescription = null;
        String rootCause = null;
        String exception = null;
        for (String line : lines) {
            String t = line.trim();
            if (t.regionMatches(true, 0, "Description:", 0, "Description:".length())) {
                reportDescription = t;
            } else if (t.regionMatches(true, 0, "Caused by:", 0, "Caused by:".length())) {
                rootCause = t;
            } else if (t.matches("(?i).*(FATAL EXCEPTION|Fatal signal \\d+|SIG(SEGV|ABRT|BUS|ILL)|OutOfMemoryError|Exception in thread|[\\w.$]+(Exception|Error):).*$")) {
                exception = t;
            }
        }
        crashReason = rootCause != null ? rootCause : (exception != null ? exception : reportDescription);
        StringBuilder sb = new StringBuilder(evidence);
        if (crashReason != null) {
            if (crashReason.length() > 220) crashReason = crashReason.substring(0, 220);
            sb.append("\nCrash reason: ").append(crashReason);
        }
        for (String line : lines) {
            String t = line.trim();
            for (String key : wanted) {
                if (t.startsWith(key)) {
                    if (t.length() > 160) t = t.substring(0, 160);
                    sb.append("\n").append(t);
                    break;
                }
            }
        }
        if (sb.length() == evidence.length()) sb.append(" none");
        return sb.toString();
    }

    private static final String[] DIAGNOSED_CATEGORIES = new String[] {
        "Out of memory",
        "JVM startup failure",
        "Native library loading failure",
        "Renderer initialization failure",
        "Missing dependency",
        "Mod compatibility issue",
        "Corrupted archive",
        "Unverified download source",
        "Unknown crash",
        "Cause not determined",
        "Out of Memory (RAM)",
        "Safety Protection Triggered",
        "Insufficient Storage Space",
        "Network / Download Error",
        "Graphics Renderer Error",
        "Incompatible Mod / Loader Error"
    };

    /** SafetyGuard diagnosis from app-owned evidence only. Its generic fallback means no cause
     *  was determined, and its speculative Modrinth hint is never shown. */
    private static SafetyGuard.ErrorReport diagnoseFromEvidence(String context, String message, String evidence) {
        SafetyGuard.ErrorReport rep = SafetyGuard.diagnoseError(context, message, evidence);
        if (rep == null) rep = new SafetyGuard.ErrorReport();
        if (rep.category == null) rep.category = "";
        if (rep.summary == null) rep.summary = "";
        if (rep.suggestedFix == null) rep.suggestedFix = "";
        if (rep.technicalDetail == null) rep.technicalDetail = "";
        boolean determined = false;
        for (String known : DIAGNOSED_CATEGORIES) {
            if (known.equals(rep.category)) {
                determined = true;
                break;
            }
        }
        if (!determined) {
            rep.category = "Cause not determined";
            rep.summary = "Cause not determined";
            rep.suggestedFix = "Cause not determined";
        } else if (rep.suggestedFix.contains("Modrinth")) {
            rep.suggestedFix = "Remove or replace the flagged file from a trusted source and retry.";
        }
        return rep;
    }

    void showDebugConsoleDialog(boolean fromCrash, org.json.JSONObject sessionObj) {
        String trace = readFileTail(new File(getFilesDir(), "last_launch_trace.log"), 6000);
        String gameLog = "";
        LauncherStore.Profile active = store.getActiveProfile();
        File profileDir = store.getProfileDir(active);
        File latestLog = new File(profileDir, "latest_minevex.log");
        if (latestLog.exists()) {
            gameLog = readFileTail(latestLog, 16000);
        } else {
            File mcLog = new File(new File(profileDir, "logs"), "latest.log");
            if (mcLog.exists()) gameLog = readFileTail(mcLog, 16000);
        }
        String crashTxt = readFileTail(new File(getFilesDir(), "last_crash.txt"), 3000);
        String launcherLog = readFileTail(LauncherLog.file(this), 6000);
        String nativeLog = readFileTail(LauncherLog.gameFile(this), 6000);
        String deviceLog = readFileTail(LogcatCapture.file(this), 6000);
        String exitReasons = buildExitReasonsReport();

        StringBuilder report = new StringBuilder();
        report.append("Minevex Launcher v").append(LauncherStore.APP_VERSION).append(" (Android ").append(Build.VERSION.RELEASE)
            .append(" / API ").append(Build.VERSION.SDK_INT).append(")\n");
        report.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
            .append(" | ABI: ").append(Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "unknown").append("\n");
        report.append("Profile: ").append(active.name).append(" (MC ").append(active.mcVersion).append(" · ").append(active.loader).append(")\n");
        report.append("Renderer: ").append(store.getRendererMode()).append(" | Heap: ").append(store.getHeapMb())
            .append(" MB | JRE21 Ready: ").append(MinecraftInstaller.isJre21Installed(this)).append("\n");
        report.append("Memory: ").append(LauncherLog.memoryInfo(this)).append("\n");
        if (sessionObj != null) {
            report.append("Last Session: ").append(sessionObj.optString("status", "UNKNOWN"))
                .append(" | Stage: ").append(safeSessionStage(sessionObj.optString("stage", "none")))
                .append(" | Last Native Stage: ").append(structuredNativeStage(sessionObj))
                .append(" | Exit: ").append(sessionObj.optInt("exitCode", -1)).append("\n");
        }
        // Boot-overlay debugger snapshot: every dismissal decision from the last launch,
        // extracted up front so a stuck-loading report answers itself in seconds.
        {
            StringBuilder bootDbg = new StringBuilder();
            int bootDbgCount = 0;
            for (String ln : launcherLog.split("\n")) {
                if (ln.contains("BOOTDBG")) { bootDbg.append(ln).append("\n"); bootDbgCount++; }
            }
            report.append("\n--- Boot Debugger (BOOTDBG) ---\n");
            if (bootDbgCount == 0) {
                report.append("(No BOOTDBG lines in the launcher log yet. Launch the game once, then reopen.)\n");
            } else {
                String all = bootDbg.toString();
                int keepFrom = Math.max(0, all.length() - 4000);
                int nl = all.indexOf('\n', keepFrom);
                report.append(nl >= 0 && nl < all.length() - 1 ? all.substring(nl + 1) : all);
            }
        }
        // Launcher events: signals + mod sync/install + heap/update/skin lines
        // extracted up front, so future bug reports show what the launcher did
        // (sync results, toggles, imports, update checks, signals) without
        // digging through the raw launcher log.
        {
            StringBuilder events = new StringBuilder();
            int eventCount = 0;
            for (String ln : launcherLog.split("\n")) {
                if (ln.contains("[SIGNAL]") || ln.contains("[MODSYNC]") || ln.contains("[MOD_DEPS]")
                        || ln.contains("[MOD_SAFETY]") || ln.contains("[HEAP]") || ln.contains("[UPDATE]")
                        || ln.contains("[SKINSYNC]") || ln.contains("[INSTALL]") || ln.contains("[SETTINGS]")
                        || ln.contains("[PROFILE]") || ln.contains("[ACCOUNT]") || ln.contains("[IMPORT]")
                        || ln.contains("[DOWNLOAD]")) {
                    events.append(ln).append("\n");
                    eventCount++;
                }
            }
            report.append("\n--- Launcher Events (signals & mods sync) ---\n");
            if (eventCount == 0) {
                report.append("(No launcher events yet. Toggle/install a mod or launch the game once, then reopen.)\n");
            } else {
                String all = events.toString();
                int keepFrom = Math.max(0, all.length() - 5000);
                int nl = all.indexOf('\n', keepFrom);
                report.append(nl >= 0 && nl < all.length() - 1 ? all.substring(nl + 1) : all);
            }
        }
        if (exitReasons.length() > 0) {
            report.append("\n--- Process Exit Reasons (Android) ---\n").append(exitReasons).append("\n");
        }
        report.append("\n--- Launcher Log (latest.log) ---\n");
        report.append(launcherLog.length() > 0 ? renderCapturedLog(launcherLog) : "(No launcher log yet.)\n");
        report.append("\n--- Game/Native Log (launcher_game.log) ---\n");
        report.append(nativeLog.length() > 0 ? renderCapturedLog(nativeLog) : "(No game-process log yet.)\n");
        report.append("\n--- Device Logcat (logcat.txt) ---\n");
        report.append(deviceLog.length() > 0 ? renderCapturedLog(deviceLog) : "(No logcat captured yet.)\n");
        report.append("\n--- Boot Trace (last_launch_trace.log) ---\n");
        report.append(trace.length() > 0 ? trace : "(No launch trace recorded yet. Tap PLAY to generate one.)\n");
        if (gameLog.length() > 0) {
            report.append("\n--- Game Output (latest_minevex.log) ---\n").append(renderCapturedLog(gameLog)).append("\n");
        }
        // Include the latest Minecraft Java crash report (crash-*.txt) with full stack trace from the top.
        File crashReportsDir = new File(profileDir, "crash-reports");
        if (crashReportsDir.isDirectory()) {
            File[] mcCrashes = crashReportsDir.listFiles(new java.io.FilenameFilter() {
                public boolean accept(File dir, String name) {
                    return name != null && name.startsWith("crash-") && name.toLowerCase().endsWith(".txt");
                }
            });
            if (mcCrashes != null && mcCrashes.length > 0) {
                File newestCrash = mcCrashes[0];
                for (int c = 1; c < mcCrashes.length; c++) {
                    if (mcCrashes[c].lastModified() > newestCrash.lastModified()) newestCrash = mcCrashes[c];
                }
                try {
                    int maxHead = (int) Math.min(newestCrash.length(), 9000L);
                    byte[] buf = new byte[maxHead];
                    java.io.FileInputStream fis = new java.io.FileInputStream(newestCrash);
                    int read = 0;
                    while (read < maxHead) {
                        int n = fis.read(buf, read, maxHead - read);
                        if (n <= 0) break;
                        read += n;
                    }
                    fis.close();
                    if (read > 0) {
                        report.append("\n--- Minecraft Crash Report (").append(newestCrash.getName()).append(") ---\n")
                                .append(renderCapturedLog(new String(buf, 0, read, java.nio.charset.StandardCharsets.UTF_8))).append("\n");
                    }
                } catch (Throwable ignored) {}
            }
        }
        // Include only the single newest JVM hs_err report (avoids dumping stale logs from old builds).
        File[] hsDirs = new File[] { profileDir, getFilesDir(), crashReportsDir };
        File newestHs = null;
        for (int d = 0; d < hsDirs.length; d++) {
            File dir = hsDirs[d];
            if (dir == null || !dir.isDirectory()) continue;
            File[] hsFiles = dir.listFiles(new java.io.FilenameFilter() {
                public boolean accept(File dir, String name) {
                    return name != null && name.startsWith("hs_err_pid") && name.toLowerCase().endsWith(".log");
                }
            });
            if (hsFiles == null) continue;
            for (int h = 0; h < hsFiles.length; h++) {
                if (newestHs == null || hsFiles[h].lastModified() > newestHs.lastModified()) {
                    newestHs = hsFiles[h];
                }
            }
        }
        if (newestHs != null) {
            String hs = readFileTail(newestHs, 5000);
            if (hs.length() > 0) {
                report.append("\n--- JVM Crash Report (").append(newestHs.getName()).append(") ---\n")
                        .append(renderCapturedLog(hs)).append("\n");
            }
        }
        if (crashTxt.length() > 0) {
            report.append("\n--- Uncaught Exception (last_crash.txt) ---\n").append(renderCapturedLog(crashTxt)).append("\n");
        }
        String fullReport = report.toString();
        fullReport = fullReport.replaceAll("(?i)(access[_ ]?token|password|secret|cookie|authorization)\\s*[:=]\\s*[^\\s]+", "$1=[REDACTED]");
        String evidence = fullReport
                + "\nlastNativeStage=" + structuredNativeStage(sessionObj)
                + "\nProcessExitHistory: " + (exitReasons.length() > 0
                    ? exitReasons.trim() : "Process exit history unavailable");
        SafetyGuard.ErrorReport diag = diagnoseFromEvidence(
            fromCrash ? "Game Process Stopped" : "Debug Inspector",
            sessionObj != null ? safeSessionStage(sessionObj.optString("stage", "")) : "",
            evidence
        );

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, UiKit.dp(this, 8), 0, 0);

        // Clean matte-obsidian environment summary strip
        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        metaRow.setBackground(UiKit.rounded(this, 0xFF141418, 0xFF27272A, 10));
        metaRow.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        metaRow.addView(makeText("MC " + active.mcVersion + " · " + store.getRendererMode()
                + " · " + store.getHeapMb() + "MB · Android " + Build.VERSION.RELEASE, 10f, 0xFFA1A1AA, true));
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrLp.bottomMargin = UiKit.dp(this, 8);
        body.addView(metaRow, mrLp);

        if (fromCrash) {
            LinearLayout banner = new LinearLayout(this);
            banner.setOrientation(LinearLayout.VERTICAL);
            banner.setBackground(UiKit.rounded(this, 0xFF1F1014, 0xFFEF4444, 10));
            banner.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 8));
            banner.addView(makeText("Diagnosis: " + diag.category + " - " + diag.summary, 11.5f, 0xFFFCA5A5, true));
            banner.addView(makeText(evidenceLine(fullReport) + "\nSuggested Fix: " + diag.suggestedFix, 10f, 0xFFFEE2E2, false));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.bottomMargin = UiKit.dp(this, 8);
            body.addView(banner, bLp);
        }

        ScrollView sv = new ScrollView(this);
        sv.setBackground(UiKit.rounded(this, 0xFF09090B, 0xFF27272A, 10));
        TextView logTv = new TextView(this);
        logTv.setText(fullReport);
        logTv.setTextColor(0xFFD4D4D8);
        logTv.setTextSize(9.5f);
        logTv.setLineSpacing(UiKit.dp(this, 2), 1f);
        logTv.setTypeface(Typeface.MONOSPACE);
        logTv.setTextIsSelectable(true);
        logTv.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
        sv.addView(logTv, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        actions.setPadding(0, UiKit.dp(this, 10), 0, 0);

        TextView safeBtn = makeCompactButton("Retry (LTW/GL4ES)", false);
        safeBtn.setBackground(UiKit.rounded(this, 0xFF16A34A, 0xFF22C55E, 9));
        safeBtn.setTextColor(0xFFFFFFFF);
        TextView uploadBtn = makeCompactButton("Upload Log", false);
        TextView copyBtn = makeCompactButton("Copy Log", false);
        TextView shareBtn = makeCompactButton("Share", false);
        TextView clearBtn = makeCompactButton("Clear", false);

        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.rightMargin = UiKit.dp(this, 6);
        actions.addView(safeBtn, spLp);
        actions.addView(uploadBtn, spLp);
        actions.addView(copyBtn, spLp);
        actions.addView(shareBtn, spLp);
        actions.addView(clearBtn);
        body.addView(actions);

        Dialog dlg = showFullScreenLogsDialog(
            fromCrash ? "Crash & Debug Logs" : "Minevex Full-Screen Logs",
            fromCrash ? "Game stopped before rendering. Full boot trace & crash report below." : "Live runtime diagnostics, device ABI & boot trace logs",
            body
        );
        String stageStr = sessionObj != null ? sessionObj.optString("stage", "") : "manual";
        int exitCode = sessionObj != null ? sessionObj.optInt("exitCode", -1) : 0;
        safeBtn.setOnClickListener(new SafeModeLaunchClickListener(this, dlg));
        uploadBtn.setOnClickListener(new UploadDebugLogClickListener(this, uploadBtn, active.mcVersion, active.loader, store.getRendererMode(), stageStr, exitCode, fullReport));
        copyBtn.setOnClickListener(new CopyDebugLogClickListener(this, fullReport));
        shareBtn.setOnClickListener(new ShareLogClickListener(this, fullReport));
        clearBtn.setOnClickListener(new ClearDebugLogClickListener(this, dlg));
        if (fromCrash) {
            MobileLogUploader.uploadAsync(this, active.mcVersion, active.loader, store.getRendererMode(), stageStr, exitCode, fullReport, new AutoUploadLogCb(this));
        }
    }

    /** Android 11+ records why a process died, including native signals and low-memory kills. */
    private String buildExitReasonsReport() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return "";
        try {
            android.app.ActivityManager am =
                    (android.app.ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            String gameProcess = getPackageName() + ":game";
            java.util.List<android.app.ApplicationExitInfo> infos =
                    am.getHistoricalProcessExitReasons(gameProcess, 0, 5);
            if (infos == null || infos.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < infos.size(); i++) {
                android.app.ApplicationExitInfo info = infos.get(i);
                sb.append("#").append(i).append(" reason=").append(info.getReason())
                    .append(" status=").append(info.getStatus())
                    .append(" importance=").append(info.getImportance())
                    .append(" pid=").append(info.getPid())
                    .append(" time=").append(new java.util.Date(info.getTimestamp()))
                    .append(" description=").append(info.getDescription())
                    .append('\n');
            }
            return sb.toString();
        } catch (SecurityException e) {
            // DUMP is unavailable on this device. Report the exact text once and continue
            // with app-owned evidence; never fabricate exit reasons or retry in a loop.
            return "Process exit history unavailable\n";
        } catch (Throwable t) {
            return "Process exit history unavailable\n";
        }
    }

    void retrySafeModeLaunch() {
        LauncherStore.Profile p = store.getActiveProfile();
        boolean legacy = p != null && (p.mcVersion.startsWith("1.8") || p.mcVersion.startsWith("1.12") || p.mcVersion.startsWith("1.16"));
        // Modern MC must keep a GL3 renderer; GL4ES only supports desktop GL 1.x/2.x.
        store.setRendererMode(legacy ? "opengles2" : "auto");
        if (store.getHeapMb() > 1024) store.setHeapMb(1024);
        // Ensure Sodium Android compatibility config is present instead of blindly disabling optimization mods
        File cfgDir = new File(store.getProfileDir(p), "config");
        if (!cfgDir.exists()) cfgDir.mkdirs();
        File sodiumMixins = new File(cfgDir, "sodium-mixins.properties");
        try {
            java.io.FileOutputStream fos = new java.io.FileOutputStream(sodiumMixins);
            fos.write("mixin.workarounds.context_creation=false\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            fos.close();
        } catch (Throwable ignored) {}
        refreshHomeState();
        toast("Safe Mode active (" + (legacy ? "GL4ES" : "LTW") + " + 1024MB). Launching...");
        selectTab(TAB_HOME, true);
        startStandaloneLaunch(null);
    }

    void clearDebugLogs() {
        try { new File(getFilesDir(), "last_launch_trace.log").delete(); } catch (Throwable ignored) {}
        // Clearing diagnostics must not erase a marker that still guards a live game.
        if (!isGameSessionActive()) {
            CrossProcessFlags.delete(this, CrossProcessFlags.SESSION_FILE);
        } else {
            LauncherStore.Profile p = store.getActiveProfile();
            LauncherLog.append(this, "RECOVERY", "Kept active session marker: profile=" + p.id
                    + " mc=" + p.mcVersion + " renderer=" + store.getRendererMode());
        }
        try { new File(getFilesDir(), "last_crash.txt").delete(); } catch (Throwable ignored) {}
        toast("Debug logs cleared");
    }

    private static String readTextFile(File f) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        in.close();
        return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String readFileTail(File f, int maxChars) {
        if (f == null || !f.isFile() || f.length() == 0) return "";
        try {
            String s = readTextFile(f);
            if (s.length() > maxChars) return s.substring(s.length() - maxChars);
            return s;
        } catch (Throwable t) {
            return "";
        }
    }

    // ==================== DIALOGS & HELPERS ====================

    void showProfilePickerDialog() {
        List<LauncherStore.Profile> all = store.getProfiles();
        List<LauncherStore.Profile> list = new java.util.ArrayList<LauncherStore.Profile>();
        for (int i = 0; i < all.size(); i++) {
            if (LauncherStore.isSupportedMcVersion(all.get(i).mcVersion)) list.add(all.get(i));
        }
        if (list.isEmpty()) list.addAll(all);
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            LauncherStore.Profile p = list.get(i);
            labels[i] = p.name + "  (MC " + p.mcVersion + " · " + p.loader + ")";
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
        b.setTitle("Select Profile (26.3 / 1.21.11)");
        b.setItems(labels, new PickProfileDialogListener(this, list));
        b.setNegativeButton("Close", null);
        b.show();
    }

    void showCreateProfileDialog() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        EditText nameIn = new EditText(this);
        nameIn.setHint("Profile name (e.g. Crystal PvP)");
        nameIn.setHintTextColor(UiKit.DIM);
        nameIn.setTextColor(UiKit.TEXT);
        nameIn.setSingleLine(true);
        nameIn.setBackground(UiKit.surfaceBg(this));
        nameIn.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
        body.addView(makeText("Profile Name", 11f, UiKit.MUTED, true));
        body.addView(nameIn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView versionPill = makeCompactButton("26.3", true);
        body.addView(makeChoiceRow("Minecraft Version", new String[] { "26.3", "1.21.11", "1.21.1" }, versionPill));
        TextView alphaHint = makeText("Supports Minecraft 26.3 (Java 25 + Full Optimizer) and 1.21.11 (Java 21 + Minevex Core).", 9.5f, UiKit.MUTED, false);
        alphaHint.setPadding(0, UiKit.dp(this, 4), 0, 0);
        body.addView(alphaHint);
        TextView loaderPill = makeCompactButton("Fabric", true);
        body.addView(makeChoiceRow("Loader", new String[] { "Fabric", "Vanilla" }, loaderPill));
        TextView presetPill = makeCompactButton("Competitive", true);
        body.addView(makeChoiceRow("Preset", new String[] { "Competitive", "Balanced", "Low-End" }, presetPill));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, UiKit.dp(this, 14), 0, 0);
        TextView cancel = makeCompactButton("Cancel", false);
        TextView create = makeCompactButton("Create", true);
        LinearLayout.LayoutParams createLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        createLp.leftMargin = UiKit.dp(this, 8);
        actions.addView(cancel);
        actions.addView(create, createLp);
        body.addView(actions);

        Dialog dialog = showMinevexDialog("New Profile", "Minevex Client launcher profile", body);
        create.setOnClickListener(new CreateProfileViewListener(this, nameIn, versionPill, loaderPill, presetPill, dialog));
        cancel.setOnClickListener(new DismissDialogListener(dialog));
    }

    private LinearLayout makeChoiceRow(String label, String[] values, TextView target) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, UiKit.dp(this, 10), 0, 0);
        wrap.addView(makeText(label, 11f, UiKit.MUTED, true));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < values.length; i++) {
            TextView pill = makeCompactButton(values[i], false);
            pill.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = UiKit.dp(this, 6);
            pill.setOnClickListener(new ChoicePillListener(row, target, values[i]));
            row.addView(pill, lp);
        }
        target.setVisibility(View.GONE);
        wrap.addView(row);
        wrap.addView(target);
        return wrap;
    }

    /** Minevex dark obsidian glass dialog shell used by account, profile, and debug modals. */
    private Dialog showMinevexDialog(String title, String subtitle, LinearLayout body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.rounded(this, 0xFF111115, 0x26FFFFFF, 14));
        card.setClipToOutline(true);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(this, 12);
        inner.setPadding(pad, UiKit.dp(this, 10), pad, pad);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = makeText(title, 15.5f, UiKit.TEXT, true);
        TextView close = makeText("X", 12f, 0xFFCBD5E1, true);
        close.setGravity(Gravity.CENTER);
        close.setBackground(UiKit.rounded(this, UiKit.BG_ELEVATED, UiKit.BORDER, UiKit.RADIUS_PANEL_DP));
        close.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(heading);
        if (subtitle != null && subtitle.length() > 0) {
            titles.addView(makeText(subtitle, 10.5f, UiKit.MUTED, false));
        }
        head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(close);
        inner.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        inner.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(inner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(card);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            int width = Math.min(UiKit.dp(this, 350), (int) (metrics.widthPixels * 0.82f));
            win.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        close.setOnClickListener(new DismissDialogListener(dialog));
        dialog.show();
        return dialog;
    }

    /** Full-Screen Matte-Obsidian Logs Card (fills 95% x 92% of screen with expanding log console). */
    private Dialog showFullScreenLogsDialog(String title, String subtitle, LinearLayout body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.rounded(this, 0xFF0E0E12, 0x2EFFFFFF, 16));
        card.setClipToOutline(true);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(this, 14);
        inner.setPadding(pad, UiKit.dp(this, 12), pad, UiKit.dp(this, 12));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = makeText(title, 16f, 0xFFFFFFFF, true);
        TextView close = makeText("X", 12f, 0xFFCBD5E1, true);
        close.setGravity(Gravity.CENTER);
        close.setBackground(UiKit.rounded(this, 0xFF18181B, 0xFF27272A, 9));
        close.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6), UiKit.dp(this, 12), UiKit.dp(this, 6));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(heading);
        if (subtitle != null && subtitle.length() > 0) {
            titles.addView(makeText(subtitle, 10.5f, 0xFFA1A1AA, false));
        }
        head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(close);
        inner.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        inner.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        card.addView(inner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(card);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            int w = (int) (metrics.widthPixels * 0.95f);
            int h = (int) (metrics.heightPixels * 0.92f);
            win.setLayout(w, h);
        }
        close.setOnClickListener(new DismissDialogListener(dialog));
        dialog.show();
        return dialog;
    }

    private TextView makeText(String text, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private TextView makeHeroChip(String text) {
        TextView tv = makeText(text, 10f, UiKit.TEXT_SECONDARY, true);
        tv.setBackground(UiKit.rounded(this, 0xCC141417, UiKit.BORDER, 7));
        tv.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 8), UiKit.dp(this, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = UiKit.dp(this, 6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void openSkinSite(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(i);
        } catch (Throwable e) {
            toast("No browser available");
        }
    }

    /** Approved Clean 3D Skin Editor Modal: sunlit 3D stage (NO Window/Walk/Cape/Drag clutter, Use Skin stays open!) + Name-on-top skin preview box cards. */
    private void showSkinStudioDialog(final TextView labelTarget) {
        final String curUser = store.getUsername();
        final String savedInitial = SkinViewer3DView.getSavedSkinName(this, curUser);
        final String[] selectedSkin = new String[] {
            (savedInitial != null && !savedInitial.isEmpty()) ? savedInitial : curUser
        };
        final String[] curated = new String[] {
            "ClownPierce", "Marlowww", "Wemmbu", "FlameFrags", "ItzRealMe", "Technoblade",
            "Dream", "fruitberries", "Minemanner", "Calvin", "TapL", "Purpled",
            "GeorgeNotFound", "TommyInnit", "MumboJumbo", "Grian", "Docm77", "EthosLab",
            "SmallishBeans", "LDShadowLady", "CaptainSparklez", "Rendog", "ImpulseSV",
            "GoodTimesWithScar", "Xisumavoid", "Skizzleman", "iJevin", "ZedaphPlays", "Notch"
        };

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackground(UiKit.rounded(this, 0xF20D0D11, 0x26FFFFFF, 18));
        root.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12));

        // LEFT: Clean Sunlit 3D Stage (NO Window/Walk/Cape/Drag clutter!)
        FrameLayout stage = new FrameLayout(this);
        stage.setBackground(UiKit.rounded(this, 0xFF111114, 0x24FFFFFF, 16));
        stage.setClipToOutline(true);
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 316), 0.92f);
        stageLp.rightMargin = UiKit.dp(this, 12);

        ImageView stageBg = new ImageView(this);
        stageBg.setImageResource(R.drawable.minevex_hero_bg);
        stageBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        stage.addView(stageBg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View stageScrim = new View(this);
        stageScrim.setBackground(new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { 0x6609090B, 0x1009090B, 0x2409090B, 0xE009090B }
        ));
        stage.addView(stageScrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final SkinViewer3DView studio3d = new SkinViewer3DView(this);
        studio3d.setFrontView();
        studio3d.setUsername(curUser);
        stage.addView(studio3d, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top-left active preview name pill
        final TextView stageNamePill = makeText(selectedSkin[0], 10.5f, 0xFFFFFFFF, true);
        stageNamePill.setBackground(UiKit.rounded(this, 0xAA09090B, 0x24FFFFFF, 999));
        stageNamePill.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 4));
        FrameLayout.LayoutParams snLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.TOP);
        snLp.leftMargin = UiKit.dp(this, 10);
        snLp.topMargin = UiKit.dp(this, 10);
        stage.addView(stageNamePill, snLp);

        // Bottom controls: ONLY Use Skin + Upload .png!
        LinearLayout stageCtrl = new LinearLayout(this);
        stageCtrl.setOrientation(LinearLayout.HORIZONTAL);
        stageCtrl.setGravity(Gravity.CENTER_VERTICAL);
        stageCtrl.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), UiKit.dp(this, 10), UiKit.dp(this, 10));

        final LinearLayout useSkinBtn = new LinearLayout(this);
        useSkinBtn.setOrientation(LinearLayout.HORIZONTAL);
        useSkinBtn.setGravity(Gravity.CENTER);
        useSkinBtn.setBackground(UiKit.rounded(this, 0xFF7C3AED, 0x33FFFFFF, 10));
        useSkinBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 8), UiKit.dp(this, 10), UiKit.dp(this, 8));
        UiKit.VectorIconView useSkinChk = new UiKit.VectorIconView(this, "check", 0xFFFFFFFF);
        LinearLayout.LayoutParams uscLp = new LinearLayout.LayoutParams(UiKit.dp(this, 12), UiKit.dp(this, 12));
        uscLp.rightMargin = UiKit.dp(this, 5);
        useSkinBtn.addView(useSkinChk, uscLp);
        final TextView useSkinLabel = makeText("Use Skin", 10.5f, 0xFFFFFFFF, true);
        useSkinBtn.addView(useSkinLabel);
        UiKit.attachSpringTouch(useSkinBtn);
        LinearLayout.LayoutParams usLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f);
        usLp.rightMargin = UiKit.dp(this, 6);
        stageCtrl.addView(useSkinBtn, usLp);

        TextView upPngBtn = makeCompactButton("Upload .png", false);
        upPngBtn.setGravity(Gravity.CENTER);
        upPngBtn.setBackground(UiKit.rounded(this, 0xDD18181B, 0x29FFFFFF, 10));
        upPngBtn.setTextColor(0xFFFAFAFA);
        upPngBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 8), UiKit.dp(this, 8), UiKit.dp(this, 8));
        stageCtrl.addView(upPngBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        stage.addView(stageCtrl, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        root.addView(stage, stageLp);

        // RIGHT: Clean Search + Individual Skin Box Cards (Name on TOP + Full Skin Preview BELOW — NO category pills!)
        LinearLayout browser = new LinearLayout(this);
        browser.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 316), 1.35f);

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.bottomMargin = UiKit.dp(this, 9);

        final EditText searchInput = new EditText(this);
        searchInput.setHint("Search Minecraft username...");
        searchInput.setHintTextColor(0xFF71717A);
        searchInput.setTextColor(UiKit.TEXT);
        searchInput.setTextSize(10.8f);
        searchInput.setSingleLine(true);
        searchInput.setBackground(UiKit.rounded(this, 0xCC09090B, 0x22FFFFFF, 10));
        searchInput.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        searchRow.addView(searchInput, new LinearLayout.LayoutParams(0, UiKit.dp(this, 34), 1f));

        TextView previewBtn = makeCompactButton("Preview", false);
        previewBtn.setBackground(UiKit.rounded(this, 0x16FFFFFF, 0x24FFFFFF, 10));
        previewBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiKit.dp(this, 34));
        pvLp.leftMargin = UiKit.dp(this, 6);
        previewBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String clean = searchInput.getText().toString().trim().replaceAll("[^A-Za-z0-9_]", "");
                if (!clean.isEmpty()) {
                    selectedSkin[0] = clean;
                    stageNamePill.setText(clean);
                    useSkinLabel.setText("Use Skin");
                    studio3d.previewRemoteUsername(clean);
                }
            }
        });
        searchRow.addView(previewBtn, pvLp);

        TextView closeBtn = makeCompactButton("✕", false);
        closeBtn.setBackground(UiKit.rounded(this, 0x14FFFFFF, 0x22FFFFFF, 10));
        closeBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 10), UiKit.dp(this, 7));
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiKit.dp(this, 34));
        clLp.leftMargin = UiKit.dp(this, 6);
        searchRow.addView(closeBtn, clLp);
        browser.addView(searchRow, srLp);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        final LinearLayout gridCol = new LinearLayout(this);
        gridCol.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(gridCol, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        browser.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(browser, brLp);

        final AlertDialog dlg = new AlertDialog.Builder(this).setView(root).create();
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));

        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { try { dlg.dismiss(); } catch (Exception ignored) {} }
        });
        upPngBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { dlg.dismiss(); } catch (Exception ignored) {}
                launchCustomSkinPicker();
            }
        });

        // Build 3-column grid of individual Skin Box Cards (Name on TOP + Full Body Skin Preview BELOW!)
        final LinearLayout[] cardViews = new LinearLayout[curated.length];
        final Runnable refreshCardBorders = new Runnable() {
            @Override public void run() {
                for (int ci = 0; ci < curated.length; ci++) {
                    if (cardViews[ci] == null) continue;
                    boolean sel = curated[ci].equalsIgnoreCase(selectedSkin[0]);
                    cardViews[ci].setBackground(UiKit.rounded(MainActivity.this,
                        sel ? 0x268B5CF6 : 0xCC18181B,
                        sel ? 0xB88B5CF6 : 0x1AFFFFFF, 14));
                }
            }
        };

        // Use Skin applies live WITHOUT closing/going back!
        useSkinBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String clean = selectedSkin[0] != null ? selectedSkin[0].trim().replaceAll("[^A-Za-z0-9_]", "") : "";
                if (clean.isEmpty()) return;
                SkinViewer3DView.setSavedSkinName(MainActivity.this, curUser, clean);
                if (labelTarget != null) labelTarget.setText(clean);
                if (homeSkin3d != null) homeSkin3d.reloadSkin();
                if (homeAccountHead != null) engine.loadSkinHead(curUser, homeAccountHead);
                if (homeHeroAvatar != null) engine.loadSkinHead(curUser, homeHeroAvatar);
                syncCustomSkinMetaToProfile(clean, null);
                useSkinLabel.setText("Applied");
                refreshCardBorders.run();
                toast("Skin applied: " + clean);
            }
        });

        int cols = 3;
        LinearLayout curRow = null;
        for (int i = 0; i < curated.length; i++) {
            if (i % cols == 0) {
                curRow = new LinearLayout(this);
                curRow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.bottomMargin = UiKit.dp(this, 8);
                gridCol.addView(curRow, rLp);
            }
            final String skinUser = curated[i];
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 8), UiKit.dp(this, 8), UiKit.dp(this, 8));
            cardViews[i] = card;

            // Name cleanly on TOP
            TextView nm = makeText(skinUser, 10.5f, 0xFFFAFAFA, true);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            nm.setGravity(Gravity.START);
            card.addView(nm, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // Full-body skin preview BELOW inside soft obsidian well
            FrameLayout previewWell = new FrameLayout(this);
            previewWell.setBackground(UiKit.rounded(this, 0x8809090B, 0x12FFFFFF, 10));
            ImageView bodyImg = new ImageView(this);
            bodyImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
            engine.loadRemoteIcon("https://mc-heads.net/body/" + skinUser + "/120", bodyImg);
            previewWell.addView(bodyImg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 84), Gravity.CENTER));
            LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 94));
            pwLp.topMargin = UiKit.dp(this, 6);
            card.addView(previewWell, pwLp);

            UiKit.attachSpringTouch(card);
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selectedSkin[0] = skinUser;
                    stageNamePill.setText(skinUser);
                    searchInput.setText(skinUser);
                    useSkinLabel.setText("Use Skin");
                    studio3d.previewRemoteUsername(skinUser);
                    // One-tap gallery: clicking a card applies it right away
                    // (the stage preview stays live), no extra Use tap needed.
                    SkinViewer3DView.setSavedSkinName(MainActivity.this, curUser, skinUser);
                    if (labelTarget != null) labelTarget.setText(skinUser);
                    if (homeSkin3d != null) homeSkin3d.reloadSkin();
                    if (homeAccountHead != null) engine.loadSkinHead(curUser, homeAccountHead);
                    if (homeHeroAvatar != null) engine.loadSkinHead(curUser, homeHeroAvatar);
                    syncCustomSkinMetaToProfile(skinUser, null);
                    useSkinLabel.setText("Applied");
                    refreshCardBorders.run();
                }
            });

            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % cols != cols - 1) cardLp.rightMargin = UiKit.dp(this, 8);
            curRow.addView(card, cardLp);
        }
        // More skins online (external sites; previews stay via MC Heads/Minotar)
        {
            TextView sitesTitle = makeText("More skins online", 10f, UiKit.MUTED, true);
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            stLp.topMargin = UiKit.dp(this, 10);
            stLp.bottomMargin = UiKit.dp(this, 6);
            gridCol.addView(sitesTitle, stLp);

            final String[][] sites = new String[][] {
                { "MCHeads", "https://mc-heads.net/" },
                { "Minotar", "https://minotar.net/" },
                { "Crafatar", "https://crafatar.com/" },
                { "NameMC", "" },
                { "Crafty.GG", "https://crafty.gg/" },
                { "NovaSkin", "https://novaskin.me/" },
            };
            LinearLayout sitesRow = null;
            for (int si = 0; si < sites.length; si++) {
                if (si % 3 == 0) {
                    sitesRow = new LinearLayout(this);
                    sitesRow.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams srLp2 = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    srLp2.bottomMargin = UiKit.dp(this, 6);
                    gridCol.addView(sitesRow, srLp2);
                }
                final String siteLabel = sites[si][0];
                final String siteUrl = sites[si][1];
                TextView siteBtn = makeText(siteLabel, 10f, UiKit.TEXT, true);
                siteBtn.setGravity(Gravity.CENTER);
                siteBtn.setSingleLine(true);
                siteBtn.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 7), UiKit.dp(this, 6), UiKit.dp(this, 7));
                siteBtn.setBackground(UiKit.rounded(this, 0x16FFFFFF, 0x24FFFFFF, 9));
                UiKit.attachSpringTouch(siteBtn);
                siteBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String url = siteUrl;
                        if (url.isEmpty()) {
                            try { url = "https://namemc.com/search?q=" + java.net.URLEncoder.encode(selectedSkin[0], "UTF-8"); }
                            catch (Throwable ignored) { url = "https://namemc.com/"; }
                        }
                        openSkinSite(url);
                    }
                });
                LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (si % 3 != 2) sbLp.rightMargin = UiKit.dp(this, 6);
                sitesRow.addView(siteBtn, sbLp);
            }

            TextView attrib = makeText("Skin previews by MC Heads. External sites open in your browser; skins belong to their creators. Not affiliated with Mojang/Microsoft or the linked sites.", 8.5f, UiKit.DIM, false);
            LinearLayout.LayoutParams atLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            atLp.topMargin = UiKit.dp(this, 2);
            gridCol.addView(attrib, atLp);
        }
        refreshCardBorders.run();

        dlg.show();
        if (dlg.getWindow() != null) {
            int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.92f);
            dlg.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    /** Full-Page Import Hub with generated Minecraft artwork cards (ZERO floating popup!). */
    private View buildImportHubPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 4), UiKit.dp(this, 6), UiKit.dp(this, 4));

        // Header Row: Back + Title + Target Profile Pill
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView backBtn = makeText("← Back", 10.5f, 0xFFE4E4E7, true);
        backBtn.setBackground(UiKit.rounded(this, 0x16FFFFFF, 0x22FFFFFF, 9));
        backBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
        UiKit.attachSpringTouch(backBtn);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selectTab(lastNonImportTab, true); }
        });
        head.addView(backBtn);

        LinearLayout titleWrap = new LinearLayout(this);
        titleWrap.setOrientation(LinearLayout.HORIZONTAL);
        titleWrap.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = makeText("Import Hub", 16f, UiKit.TEXT, true);
        titleWrap.addView(title);
        TextView sub = makeText("  Worlds, shaders, textures, schematics, mods & touch controls", 9.8f, UiKit.MUTED, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        titleWrap.addView(sub, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams twLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        twLp.leftMargin = UiKit.dp(this, 10);
        head.addView(titleWrap, twLp);

        LauncherStore.Profile activeP = store != null ? store.getActiveProfile() : null;
        importTargetProfileLabel = makeText("Target Profile: " + (activeP != null ? activeP.name : "Minevex"), 9.8f, 0xFFE4E4E7, true);
        importTargetProfileLabel.setBackground(UiKit.rounded(this, 0x14FFFFFF, 0x1EFFFFFF, 999));
        importTargetProfileLabel.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
        head.addView(importTargetProfileLabel);

        page.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 3x2 Full-Page Minecraft Artwork Card Grid (wrapped in ScrollView so small screens never clip)
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(true);
        LinearLayout gridWrap = new LinearLayout(this);
        gridWrap.setOrientation(LinearLayout.VERTICAL);
        gridWrap.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 4));
        sv.addView(gridWrap, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(buildImportArtCard("worlds", "Minecraft Worlds", ".zip · .mcworld → saves/", "SAVES",
            "globe", 0xFF34D399, R.drawable.import_bg_worlds, true, false), makeImportCardLp(false));
        row1.addView(buildImportArtCard("shaders", "Shaders", "Iris shader packs (.zip)", "VISUALS",
            "eye", 0xFFFBBF24, R.drawable.import_bg_shaders, false, false), makeImportCardLp(false));
        row1.addView(buildImportArtCard("textures", "Texture Packs", "PvP & HD packs (.zip)", "RESOURCES",
            "blocks", 0xFF38BDF8, R.drawable.import_bg_textures, false, false), makeImportCardLp(true));
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        r1Lp.bottomMargin = UiKit.dp(this, 8);
        gridWrap.addView(row1, r1Lp);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(buildImportArtCard("schematics", "Litematica & Schematics", ".litematic · .schem → schematics/", "BUILDS",
            "layers", 0xFF22D3EE, R.drawable.import_bg_schematics, false, false), makeImportCardLp(false));
        row2.addView(buildImportArtCard("mods", "Mods & Modpacks", ".jar · bulk .zip · .mrpack", "MODS",
            "grid", 0xFFC084FC, R.drawable.import_bg_mods, false, true), makeImportCardLp(false));
        row2.addView(buildImportArtCard("controls", "Touch Controls", "Minevex · Minevex · Minevex .json", "CONTROLS",
            "joystick", 0xFFA78BFA, R.drawable.import_bg_controls, false, false), makeImportCardLp(true));
        gridWrap.addView(row2, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        page.addView(sv, svLp);
        return page;
    }

    private LinearLayout.LayoutParams makeImportCardLp(boolean lastInRow) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (!lastInRow) lp.rightMargin = UiKit.dp(this, 8);
        return lp;
    }

    private FrameLayout buildImportArtCard(final String id, String title, String subtitle, String tag,
            String iconName, int iconColor, int bgDrawableRes, boolean featured, boolean splitModActions) {
        FrameLayout card = new FrameLayout(this);
        card.setMinimumHeight(UiKit.dp(this, 108));
        GradientDrawable cardBorder = new GradientDrawable();
        cardBorder.setColor(0xFF141418);
        cardBorder.setCornerRadius(UiKit.dp(this, 14));
        cardBorder.setStroke(Math.max(1, UiKit.dp(this, 1)), featured ? 0x808B5CF6 : 0x20FFFFFF);
        card.setBackground(cardBorder);
        if (Build.VERSION.SDK_INT >= 21) card.setClipToOutline(true);

        ImageView bg = new ImageView(this);
        bg.setImageResource(bgDrawableRes);
        bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(bg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View scrim = new View(this);
        scrim.setBackground(new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { 0x1A09090C, 0x7009090C, 0xEE0B0B0F, 0xFA0B0B0F }
        ));
        card.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top row: category tag only (clean artwork banner without decorative corner icons)
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 8), UiKit.dp(this, 9), 0);

        topRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        TextView catTag = makeText(tag, 8.2f, 0xFFE4E4E7, true);
        catTag.setBackground(UiKit.rounded(this, 0xBB0C0C10, 0x24FFFFFF, 999));
        catTag.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 2), UiKit.dp(this, 7), UiKit.dp(this, 2));
        topRow.addView(catTag);
        card.addView(topRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // Bottom row: title + subtitle + Minevex Purple Import CTA(s)
        LinearLayout botRow = new LinearLayout(this);
        botRow.setOrientation(LinearLayout.HORIZONTAL);
        botRow.setGravity(Gravity.BOTTOM);
        botRow.setPadding(UiKit.dp(this, 10), 0, UiKit.dp(this, 10), UiKit.dp(this, 9));

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        TextView tView = makeText(title, 11.5f, 0xFFFFFFFF, true);
        tView.setSingleLine(true);
        tView.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(tView);
        TextView sView = makeText(subtitle, 8.8f, 0xFFA1A1AA, false);
        sView.setSingleLine(true);
        sView.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(sView);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        metaLp.rightMargin = UiKit.dp(this, 6);
        botRow.addView(meta, metaLp);

        if (splitModActions) {
            TextView jarBtn = makeCompactButton("JAR", true);
            jarBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 5), UiKit.dp(this, 8), UiKit.dp(this, 5));
            jarBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { launchImportModJarPicker(); }
            });
            LinearLayout.LayoutParams jLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            jLp.rightMargin = UiKit.dp(this, 4);
            botRow.addView(jarBtn, jLp);

            TextView packBtn = makeCompactButton("ZIP", false);
            packBtn.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 5), UiKit.dp(this, 8), UiKit.dp(this, 5));
            packBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { launchImportProfileZipPicker(); }
            });
            botRow.addView(packBtn);
        } else {
            TextView impBtn = makeCompactButton("Import", true);
            impBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
            impBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if ("worlds".equals(id)) launchWorldZipPicker();
                    else if ("shaders".equals(id)) launchImportShaderZipPicker();
                    else if ("textures".equals(id)) launchImportTextureZipPicker();
                    else if ("schematics".equals(id)) launchImportSchematicPicker();
                    else if ("controls".equals(id)) launchImportControlsJsonPicker();
                }
            });
            botRow.addView(impBtn);
        }

        card.addView(botRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        return card;
    }

    /** Opens the Full-Page Import Hub (ZERO floating popup dialog!). */
    private void showUnifiedImportHubDialog() {
        selectTab(TAB_IMPORT, true);
    }

    private TextView makeCompactButton(String text, boolean primary) {
        TextView tv = makeText(text, UiKit.TEXT_CAPTION_SP, UiKit.TEXT, true);
        UiKit.applyButtonStyle(tv, primary);
        return tv;
    }

    /** Crisp Lucide-style vector check badge (matches PC Check icon, zero raw Unicode ✓ glyphs). */
    private LinearLayout makeCheckBadge(String label, int fgColor, int bgColor, int borderColor) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(UiKit.rounded(this, bgColor, borderColor, 999));
        pill.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 2), UiKit.dp(this, 8), UiKit.dp(this, 2));
        UiKit.VectorIconView ic = new UiKit.VectorIconView(this, "check", fgColor);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(UiKit.dp(this, 10), UiKit.dp(this, 10));
        icLp.rightMargin = UiKit.dp(this, 4);
        pill.addView(ic, icLp);
        pill.addView(makeText(label, 8.5f, fgColor, true));
        return pill;
    }

    /** Crisp Lucide-style vector icon + text pill button matching PC LauncherLayout/VersionsPage. */
    private LinearLayout makeVectorActionButton(String iconName, String label, int fgColor, int bgColor, int borderColor) {
        LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(UiKit.rounded(this, bgColor, borderColor, 10));
        UiKit.VectorIconView ic = new UiKit.VectorIconView(this, iconName, fgColor);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(UiKit.dp(this, 11), UiKit.dp(this, 11));
        icLp.rightMargin = UiKit.dp(this, 5);
        btn.addView(ic, icLp);
        btn.addView(makeText(label, UiKit.TEXT_CAPTION_SP, fgColor, true));
        UiKit.attachSpringTouch(btn);
        return btn;
    }

    void copyToClipboard(String text, String toastMsg) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Minevex", text));
        toast(toastMsg);
    }

    void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    // ==================== STATIC LISTENERS & CALLBACKS (D8 / JDK21 SAFE) ====================

    private static final class GlideIndicatorRunnable implements Runnable {
        private final View indicator;
        private final View target;
        GlideIndicatorRunnable(View indicator, View target) { this.indicator = indicator; this.target = target; }
        @Override
        public void run() {
            if (indicator == null || target == null) return;
            if (!(indicator.getParent() instanceof View)) return;
            View parent = (View) indicator.getParent();
            int[] parentLoc = new int[2];
            int[] targetLoc = new int[2];
            parent.getLocationOnScreen(parentLoc);
            target.getLocationOnScreen(targetLoc);
            float y = (targetLoc[1] - parentLoc[1]) + (target.getHeight() - indicator.getHeight()) * 0.5f;
            ObjectAnimator anim = ObjectAnimator.ofFloat(indicator, "translationY", y);
            anim.setDuration(200);
            anim.setInterpolator(new DecelerateInterpolator(2.0f));
            anim.start();
        }
    }

    private static final class TabClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final int tab;
        TabClickListener(MainActivity act, int tab) { this.act = act; this.tab = tab; }
        @Override public void onClick(View v) { act.selectTab(tab, true); }
    }

    private static final class OpenOptimizeJvmClickListener implements View.OnClickListener {
        private final MainActivity act;
        OpenOptimizeJvmClickListener(MainActivity act) { this.act = act; }
        @Override
        public void onClick(View v) {
            act.selectTab(TAB_OPTIMIZE, true);
        }
    }

    private static final class OpenHudCustomizerClickListener implements View.OnClickListener {
        private final MainActivity act;
        OpenHudCustomizerClickListener(MainActivity act) { this.act = act; }
        @Override
        public void onClick(View v) {
            act.selectTab(TAB_HUD, true);
        }
    }

    private static final class SwitchOptSubListener implements View.OnClickListener {
        private final MainActivity act;
        private final boolean showHud;
        SwitchOptSubListener(MainActivity act, boolean showHud) { this.act = act; this.showHud = showHud; }
        @Override public void onClick(View v) { act.switchOptSubTab(showHud); }
    }

    private static final class HudSliderListener implements SeekBar.OnSeekBarChangeListener {
        private final MainActivity act;
        private final int min;
        private final int kind;
        private final TextView label;
        HudSliderListener(MainActivity act, int min, int kind, TextView label) {
            this.act = act; this.min = min; this.kind = kind; this.label = label;
        }
        @Override
        public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
            int val = min + progress;
            label.setText(val + "%");
            if (!fromUser) return;
            if (kind == 0) act.store.setHudOpacityPct(val);
            else if (kind == 1) act.store.setHudScalePct(val);
            else if (kind == 2) act.store.setTouchSensitivityPct(val);
            else if (kind == 3) { act.store.setRenderScalePct(val); act.refreshHomeState(); }
        }
        @Override public void onStartTrackingTouch(SeekBar sb) {}
        @Override public void onStopTrackingTouch(SeekBar sb) {}
    }

    private static final class RendererPickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String mode;
        RendererPickListener(MainActivity act, String mode) { this.act = act; this.mode = mode; }
        @Override
        public void onClick(View v) {
            act.store.setRendererMode(mode);
            act.refreshRendererButtons();
            if (act.hudControlLayoutsBox != null) act.refreshHudCustomizerUi();
            act.toast("Renderer set to " + mode + ". Applies on next launch.");
        }
    }

    private static final class ToggleHudOptionListener implements View.OnClickListener {
        private final MainActivity act;
        private final int which;
        ToggleHudOptionListener(MainActivity act, int which) { this.act = act; this.which = which; }
        @Override
        public void onClick(View v) {
            if (which == 0) act.store.setShowHotbar(!act.store.isShowHotbar());
            else if (which == 1) act.store.setShowSprintSneak(!act.store.isShowSprintSneak());
            else act.store.setShowDebugKeys(!act.store.isShowDebugKeys());
            act.refreshHudCustomizerUi();
        }
    }

    private static final class ResetKeysClickListener implements View.OnClickListener {
        private final MainActivity act;
        ResetKeysClickListener(MainActivity act) { this.act = act; }
        @Override
        public void onClick(View v) {
            SharedPreferences kp = act.getSharedPreferences("minevex_keybinds_v1", MODE_PRIVATE);
            ControlEditor.resetActiveProfileToDefaults(act, kp);
            act.renderControlLayoutsList();
            act.toast("Reset active layout (" + ControlEditor.getActiveProfileName(act, kp) + ") to defaults");
        }
    }

    private static final class AccountManagerClickListener implements View.OnClickListener {
        private final MainActivity act;
        AccountManagerClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.selectTab(TAB_ACCOUNTS, true); }
    }

    private static final class DismissDialogListener implements View.OnClickListener {
        private final Dialog dialog;
        DismissDialogListener(Dialog dialog) { this.dialog = dialog; }
        @Override public void onClick(View v) { dialog.dismiss(); }
    }

    private static final class OpenElyLoginClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final Dialog parent;
        OpenElyLoginClickListener(MainActivity act, Dialog parent) { this.act = act; this.parent = parent; }
        @Override public void onClick(View v) {
            if (parent != null) parent.dismiss();
            act.showElyByLoginDialog();
        }
    }

    private static final class OpenMsLoginClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final Dialog parent;
        OpenMsLoginClickListener(MainActivity act, Dialog parent) { this.act = act; this.parent = parent; }
        @Override public void onClick(View v) { parent.dismiss(); act.showMicrosoftLoginDialog(); }
    }

    private static final class OpenAddOfflineClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final Dialog parent;
        OpenAddOfflineClickListener(MainActivity act, Dialog parent) { this.act = act; this.parent = parent; }
        @Override public void onClick(View v) { parent.dismiss(); act.showOfflineNameDialog(null); }
    }

    private static final class OpenRenameAccountClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final LauncherStore.Account target;
        private final Dialog parent;
        OpenRenameAccountClickListener(MainActivity act, LauncherStore.Account target, Dialog parent) {
            this.act = act; this.target = target; this.parent = parent;
        }
        @Override public void onClick(View v) { parent.dismiss(); act.showOfflineNameDialog(target); }
    }

    private static final class SelectAccountRowListener implements View.OnClickListener {
        private final MainActivity act;
        private final String accId;
        private final Dialog parent;
        SelectAccountRowListener(MainActivity act, String accId, Dialog parent) {
            this.act = act; this.accId = accId; this.parent = parent;
        }
        @Override
        public void onClick(View v) {
            act.store.setActiveAccount(accId);
            act.refreshHomeState();
            parent.dismiss();
            act.toast("Active account: " + act.store.getUsername());
        }
    }

    private static final class RemoveAccountClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String accId;
        private final Dialog parent;
        RemoveAccountClickListener(MainActivity act, String accId, Dialog parent) {
            this.act = act; this.accId = accId; this.parent = parent;
        }
        @Override
        public void onClick(View v) {
            act.store.removeAccount(accId);
            act.refreshHomeState();
            parent.dismiss();
            act.showAccountManagerDialog();
        }
    }

    private static final class SaveOfflineAccountListener implements View.OnClickListener {
        private final MainActivity act;
        private final LauncherStore.Account renameTarget;
        private final EditText input;
        private final Dialog parent;
        SaveOfflineAccountListener(MainActivity act, LauncherStore.Account renameTarget, EditText input, Dialog parent) {
            this.act = act; this.renameTarget = renameTarget; this.input = input; this.parent = parent;
        }
        @Override public void onClick(View v) {
            String raw = input.getText().toString().trim();
            if (raw.length() < 3 || raw.length() > 16) {
                act.toast("Username must be 3 to 16 characters");
                return;
            }
            if (renameTarget != null) {
                act.store.renameAccount(renameTarget.id, raw);
                act.toast("Renamed to " + act.store.getUsername());
            } else {
                act.store.addOfflineAccount(raw);
                act.toast("Added Offline account " + act.store.getUsername());
            }
            act.refreshHomeState();
            parent.dismiss();
        }
    }

    private static final class MsOAuthWebClient extends WebViewClient {
        private final MainActivity act;
        private final Dialog dlg;
        private boolean handled = false;
        MsOAuthWebClient(MainActivity act, Dialog dlg) { this.act = act; this.dlg = dlg; }

        private boolean interceptUrl(String url) {
            if (!handled && url != null && url.startsWith(MicrosoftAuthMobile.REDIRECT_URI)) {
                Uri u = Uri.parse(url);
                String code = u.getQueryParameter("code");
                String err = u.getQueryParameter("error_description");
                if (err == null || err.isEmpty()) err = u.getQueryParameter("error");
                // Only finalize when Microsoft actually returns a code or error (ignore intermediate locale redirects!)
                if (code != null && code.length() > 0) {
                    handled = true;
                    dlg.dismiss();
                    act.onMicrosoftAuthCode(code);
                    return true;
                } else if (err != null && err.length() > 0) {
                    handled = true;
                    dlg.dismiss();
                    act.showErrorDialog("Microsoft Sign-In Failed", err, "");
                    return true;
                }
            }
            return false;
        }

        @Override
        public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
            if (interceptUrl(url)) {
                view.stopLoading();
                return;
            }
            super.onPageStarted(view, url, favicon);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return interceptUrl(request.getUrl().toString());
        }

        @SuppressWarnings("deprecation")
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            return interceptUrl(url);
        }
    }

    private static final class MsAuthResultCb implements MicrosoftAuthMobile.AuthCallback {
        private final MainActivity act;
        MsAuthResultCb(MainActivity act) { this.act = act; }
        @Override public void onStage(String stage) { act.homeProgressText.setText(stage); }
        @Override
        public void onSuccess(LauncherStore.Account account) {
            act.store.upsertMicrosoftAccount(account);
            act.refreshHomeState();
            if (act.accountsPageHost != null) {
                MobilePcPages.populateAccountsPage(act, act.accountsPageHost);
            }
            act.homeProgressText.setText("Signed in as " + account.username + " (Microsoft)");
            act.toast("Signed in with Microsoft: " + account.username);
        }
        @Override
        public void onError(String message) {
            act.showErrorDialog("Microsoft Authentication Failed", message, "");
        }
    }

    private static final class CopyReportDialogListener implements DialogInterface.OnClickListener {
        private final MainActivity act;
        private final String report;
        CopyReportDialogListener(MainActivity act, String report) { this.act = act; this.report = report; }
        @Override public void onClick(DialogInterface d, int w) { act.copyToClipboard(report, "Copied error diagnostics report"); }
    }

    private static final class CopyReportClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String report;
        private final Dialog dialog;
        CopyReportClickListener(MainActivity act, String report, Dialog dialog) {
            this.act = act; this.report = report; this.dialog = dialog;
        }
        @Override public void onClick(View v) {
            act.copyToClipboard(report, "Copied error diagnostics report");
            dialog.dismiss();
        }
    }

    private static final class CopyTextClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String text;
        private final String toast;
        CopyTextClickListener(MainActivity act, String text, String toast) { this.act = act; this.text = text; this.toast = toast; }
        @Override public void onClick(View v) { act.copyToClipboard(text, toast); }
    }

    private static final class ProfilePickerClickListener implements View.OnClickListener {
        private final MainActivity act;
        ProfilePickerClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.showProfilePickerDialog(); }
    }

    private static final class PickIconClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final LauncherStore.Profile profile;
        PickIconClickListener(MainActivity act, LauncherStore.Profile profile) { this.act = act; this.profile = profile; }
        @Override public void onClick(View v) { act.showIconPickerForProfile(profile); }
    }

    private static final class ApplyProfileIconListener implements DialogInterface.OnClickListener {
        private final MainActivity act;
        private final LauncherStore.Profile profile;
        ApplyProfileIconListener(MainActivity act, LauncherStore.Profile profile) { this.act = act; this.profile = profile; }
        @Override
        public void onClick(DialogInterface dialog, int which) {
            if (which >= 0 && which < MinecraftIcons.ICON_IDS.length) {
                profile.icon = MinecraftIcons.ICON_IDS[which];
                act.store.upsertProfile(profile);
                act.renderProfilesList();
                act.refreshHomeState();
            }
        }
    }

    private static final class PresetClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String preset;
        PresetClickListener(MainActivity act, String preset) { this.act = act; this.preset = preset; }
        @Override public void onClick(View v) { act.applyPreset(preset); }
    }

    private static final class LaunchPlayClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String serverAddress;
        LaunchPlayClickListener(MainActivity act, String serverAddress) { this.act = act; this.serverAddress = serverAddress; }
        @Override public void onClick(View v) { act.startStandaloneLaunch(serverAddress); }
    }

    private static final class CreateProfileClickListener implements View.OnClickListener {
        private final MainActivity act;
        CreateProfileClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.showCreateProfileDialog(); }
    }

    private static final class RefreshVersionsClickListener implements View.OnClickListener {
        private final MainActivity act;
        RefreshVersionsClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.loadMojangVersions(); }
    }

    private static final class SelectProfileClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String profileId;
        SelectProfileClickListener(MainActivity act, String profileId) { this.act = act; this.profileId = profileId; }
        @Override
        public void onClick(View v) {
            act.store.setActiveProfile(profileId);
            act.renderProfilesList();
            act.refreshHomeState();
            act.toast("Switched active profile");
        }
    }

    private static final class UseVersionClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String mcVersion;
        UseVersionClickListener(MainActivity act, String mcVersion) { this.act = act; this.mcVersion = mcVersion; }
        @Override public void onClick(View v) { act.useVersionForActiveProfile(mcVersion); }
    }

    private static final class SwitchModsModeListener implements View.OnClickListener {
        private final MainActivity act;
        private final int mode;
        SwitchModsModeListener(MainActivity act, int mode) { this.act = act; this.mode = mode; }
        @Override public void onClick(View v) { act.switchModsMode(mode); }
    }

    /** Kind-axis pick: preserves the current Browse/Installed mode. */
    private static final class SwitchModsKindListener implements View.OnClickListener {
        private final MainActivity act;
        private final int kindMode;
        SwitchModsKindListener(MainActivity act, int kindMode) { this.act = act; this.kindMode = kindMode; }
        @Override public void onClick(View v) { act.switchModsKind(kindMode); }
    }

    /** Mode-axis pick: Browse for the currently selected kind. */
    private static final class SwitchModsBrowseListener implements View.OnClickListener {
        private final MainActivity act;
        SwitchModsBrowseListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.switchModsShowBrowse(); }
    }

    /** Mode-axis pick: Installed for the currently selected kind. */
    private static final class SwitchModsInstalledListener implements View.OnClickListener {
        private final MainActivity act;
        SwitchModsInstalledListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.switchModsShowInstalled(); }
    }

    private static final class ToggleModClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final File file;
        ToggleModClickListener(MainActivity act, File file) { this.act = act; this.file = file; }
        @Override public void onClick(View v) { act.toggleModFile(file); }
    }

    private static final class DeleteModClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final File file;
        private final String name;
        DeleteModClickListener(MainActivity act, File file, String name) { this.act = act; this.file = file; this.name = name; }
        @Override public void onClick(View v) { act.deleteModFile(file, name); }
    }

    private static final class SearchModsClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String forcedQuery;
        SearchModsClickListener(MainActivity act, String forcedQuery) { this.act = act; this.forcedQuery = forcedQuery; }
        @Override public void onClick(View v) { act.runModSearch(forcedQuery); }
    }

    private static final class InstallModClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String slug;
        InstallModClickListener(MainActivity act, String slug) { this.act = act; this.slug = slug; }
        @Override public void onClick(View v) { act.installMod(slug); }
    }

    private static final class InstallPackClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String slug;
        private final String title;
        InstallPackClickListener(MainActivity act, String slug, String title) {
            this.act = act; this.slug = slug; this.title = title;
        }
        @Override public void onClick(View v) { act.installModpack(slug, title); }
    }

    private static final class HeapSeekListener implements SeekBar.OnSeekBarChangeListener {
        private final MainActivity act;
        HeapSeekListener(MainActivity act) { this.act = act; }
        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            int mb = 512 + progress * 128;
            act.optHeapValue.setText(mb + " MB");
            if (fromUser) {
                act.store.setHeapMb(mb);
                act.optPreviewCmd.setText(act.store.getFullStartupCommand());
                act.refreshHomeState();
            }
        }
        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
        @Override public void onStopTrackingTouch(SeekBar seekBar) {}
    }

    private static final class JvmPresetClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String flags;
        private final int heapMb;
        JvmPresetClickListener(MainActivity act, String flags, int heapMb) { this.act = act; this.flags = flags; this.heapMb = heapMb; }
        @Override
        public void onClick(View v) {
            act.store.setJvmArgs(flags);
            act.store.setHeapMb(heapMb);
            act.optJvmInput.setText(flags);
            act.optHeapSeek.setProgress(Math.max(0, (heapMb - 512) / 128));
            act.optHeapValue.setText(heapMb + " MB");
            act.optPreviewCmd.setText(act.store.getFullStartupCommand());
            act.refreshHomeState();
            act.toast("Applied startup preset");
        }
    }

    private static final class SaveOptimizeClickListener implements View.OnClickListener {
        private final MainActivity act;
        SaveOptimizeClickListener(MainActivity act) { this.act = act; }
        @Override
        public void onClick(View v) {
            act.store.setJvmArgs(act.optJvmInput.getText().toString());
            LauncherStore.Profile p = act.store.getActiveProfile();
            MinecraftEngine.writeOptimizedOptionsTxt(act.store.getProfileDir(p), p.preset);
            act.optPreviewCmd.setText(act.store.getFullStartupCommand());
            act.refreshHomeState();
            act.toast("Saved startup flags and options.txt");
        }
    }

    private static final class CopyFlagsClickListener implements View.OnClickListener {
        private final MainActivity act;
        CopyFlagsClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.copyToClipboard(act.store.getFullStartupCommand(), "Copied full JVM startup command"); }
    }

    private static final class CheckUpdatesClickListener implements View.OnClickListener {
        private final MainActivity act;
        CheckUpdatesClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.checkUpdatesSilently(); }
    }

    private static final class InstallApkUpdateClickListener implements View.OnClickListener {
        private final MainActivity act;
        InstallApkUpdateClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.startInAppApkUpdate(); }
    }

    private static final class SkipUpdateClickListener implements View.OnClickListener {
        private final MainActivity act;
        SkipUpdateClickListener(MainActivity act) { this.act = act; }
        @Override
        public void onClick(View v) {
            if (act.lastUpdatePayload != null) {
                act.store.setSkippedVersion(act.lastUpdatePayload.latestVersion);
                act.updateDot.setVisibility(View.GONE);
                act.updStatusBadge.setText("Update v" + act.lastUpdatePayload.latestVersion + " skipped");
                act.toast("Skipped v" + act.lastUpdatePayload.latestVersion);
            }
        }
    }

    private static final class PickProfileDialogListener implements DialogInterface.OnClickListener {
        private final MainActivity act;
        private final List<LauncherStore.Profile> list;
        PickProfileDialogListener(MainActivity act, List<LauncherStore.Profile> list) { this.act = act; this.list = list; }
        @Override
        public void onClick(DialogInterface dialog, int which) {
            if (which >= 0 && which < list.size()) {
                act.store.setActiveProfile(list.get(which).id);
                act.refreshHomeState();
            }
        }
    }

    private static final class ChoicePillListener implements View.OnClickListener {
        private final LinearLayout row;
        private final TextView target;
        private final String value;
        ChoicePillListener(LinearLayout row, TextView target, String value) {
            this.row = row; this.target = target; this.value = value;
        }
        @Override public void onClick(View v) {
            target.setText(value);
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                boolean selected = child == v;
                child.setBackground(selected ? UiKit.accentBtnBg(v.getContext()) : UiKit.rounded(v.getContext(), UiKit.BG_ELEVATED, UiKit.BORDER, UiKit.RADIUS_PANEL_DP));
                if (child instanceof TextView) ((TextView) child).setTextColor(selected ? UiKit.ON_ACCENT : UiKit.TEXT_SECONDARY);
            }
        }
    }

    private static final class CreateProfileViewListener implements View.OnClickListener {
        private final MainActivity act;
        private final EditText nameIn;
        private final TextView versionPill;
        private final TextView loaderPill;
        private final TextView presetPill;
        private final Dialog parent;
        CreateProfileViewListener(MainActivity act, EditText nameIn, TextView versionPill,
                                  TextView loaderPill, TextView presetPill, Dialog parent) {
            this.act = act; this.nameIn = nameIn; this.versionPill = versionPill;
            this.loaderPill = loaderPill; this.presetPill = presetPill; this.parent = parent;
        }
        @Override public void onClick(View v) {
            String n = nameIn.getText().toString().trim();
            if (n.length() == 0) n = "Custom Profile";
            String version = versionPill.getText().toString().trim();
            String mcBlock = LauncherControl.mcBlockReason(act, version);
            if (mcBlock != null) {
                act.showErrorDialog("Version Disabled", "Minecraft " + version + " is currently disabled.\n\n" + mcBlock, "");
                return;
            }
            String loader = "Vanilla".equalsIgnoreCase(loaderPill.getText().toString()) ? "vanilla" : "fabric";
            String preset = "Balanced".equalsIgnoreCase(presetPill.getText().toString()) ? "balanced"
                : ("Low-End".equalsIgnoreCase(presetPill.getText().toString()) ? "low-end" : "competitive");
            String id = "p-" + System.currentTimeMillis();
            LauncherStore.Profile p = new LauncherStore.Profile(id, n, version, loader, preset, "grass");
            act.store.upsertProfile(p);
            act.store.setActiveProfile(id);
            if ("fabric".equals(p.loader)) {
                act.engine.syncMinevexStack(p, new StackSyncCb(act));
            }
            act.renderProfilesList();
            act.refreshHomeState();
            act.toast("Created profile " + n);
            parent.dismiss();
        }
    }

    private static final class OpenLogClickListener implements View.OnClickListener {
        private final MainActivity act;
        OpenLogClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.openLatestLog(); }
    }

    private static final class OpenDiscordClickListener implements View.OnClickListener {
        private final MainActivity act;
        OpenDiscordClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) {
            try {
                act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://discord.gg/tAKNvErDND")));
            } catch (Exception ignored) {
                act.toast("Could not open Discord link");
            }
        }
    }

    private static final class ServerIconCb implements MinecraftEngine.ServerCallback {
        private final MainActivity act;
        ServerIconCb(MainActivity act) { this.act = act; }
        @Override public void onResult(boolean online, int players, int maxPlayers, int pingMs, String motd, String icon) {
            act.onServerStatus(online, players, maxPlayers, icon);
        }
    }

    private static final class StandaloneLaunchCb implements MinecraftEngine.LaunchReadyCallback {
        private final MainActivity act;
        private final int gen;
        StandaloneLaunchCb(MainActivity act, int gen) { this.act = act; this.gen = gen; }
        @Override public void onProgress(int pct, String stage) {
            if (gen == act.launchGeneration) act.onLaunchProgress(pct, stage);
        }
        @Override public void onReady(MinecraftInstaller.LaunchSpec spec) {
            if (gen == act.launchGeneration) act.onLaunchReady(spec);
        }
        @Override public void onError(String message) {
            if (gen == act.launchGeneration) act.onLaunchError(message);
        }
    }

    private static final class VersionsLoadedCb implements MinecraftEngine.VersionsCallback {
        private final MainActivity act;
        VersionsLoadedCb(MainActivity act) { this.act = act; }
        @Override public void onResult(List<MinecraftEngine.VersionItem> versions, String error) { act.onVersionsLoaded(versions, error); }
    }

    private static final class InstalledModsCb implements MinecraftEngine.InstalledModsCallback {
        private final MainActivity act;
        InstalledModsCb(MainActivity act) { this.act = act; }
        @Override public void onResult(List<MinecraftEngine.InstalledMod> mods) { act.onInstalledModsLoaded(mods); }
    }

    private static final class ModsLoadedCb implements MinecraftEngine.ModsCallback {
        private final MainActivity act;
        private final int targetMode;
        private final boolean append;
        ModsLoadedCb(MainActivity act, int targetMode, boolean append) {
            this.act = act; this.targetMode = targetMode; this.append = append;
        }
        @Override public void onResult(List<MinecraftEngine.ModItem> mods, String error, int totalHits) {
            act.modsTotalHits = totalHits;
            act.onModsLoaded(mods, error, targetMode, append);
        }
    }

    private static final class SyncStackClickListener implements View.OnClickListener {
        private final MainActivity act;
        SyncStackClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) {
            act.modsStatusText.setText("Syncing Minevex stack...");
            act.engine.syncMinevexStack(act.store.getActiveProfile(), new StackSyncCb(act));
        }
    }

    private static final class StackSyncCb implements MinecraftEngine.ProgressCallback {
        private final MainActivity act;
        StackSyncCb(MainActivity act) { this.act = act; }
        @Override public void onProgress(int pct, String stage) {
            // modsStatusText only exists after the Mods page is built; profile-create sync
            // fires before that and NPE-crashed the launcher (09:08 fatal in reports).
            if (act.modsStatusText != null) act.modsStatusText.setText(stage + " (" + pct + "%)");
        }
        @Override public void onDone(boolean ok, String message) {
            act.toast(message);
            if (ok) {
                act.refreshSchematicControlsVisibility();
                act.loadInstalledModsList();
                act.runAutoCompatibilityCheck(true);
            }
        }
    }

    private static final class LoadMoreModsListener implements View.OnClickListener {
        private final MainActivity act;
        LoadMoreModsListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.loadMoreMods(); }
    }

    private static final class ModInstallCb implements MinecraftEngine.ProgressCallback {
        private final MainActivity act;
        ModInstallCb(MainActivity act) { this.act = act; }
        @Override
        public void onProgress(int pct, String stage) {
            if (act.modsProgressBar != null) act.modsProgressBar.setProgress(pct);
            if (act.modsStatusText != null) act.modsStatusText.setText(stage + " (" + pct + "%)");
        }
        @Override
        public void onDone(boolean ok, String message) {
            if (act.modsProgressBar != null) act.modsProgressBar.setVisibility(View.GONE);
            if (act.modsStatusText != null) act.modsStatusText.setText(message);
            if (!ok) {
                act.showErrorDialog("Mod Install Failed", message, "");
            } else {
                act.toast(message);
                act.refreshSchematicControlsVisibility();
                act.runAutoCompatibilityCheck(true);
            }
        }
    }

    private static final class ModpackInstallCb implements MinecraftEngine.ModpackCallback {
        private final MainActivity act;
        ModpackInstallCb(MainActivity act) { this.act = act; }
        @Override
        public void onProgress(int pct, String stage) {
            if (act.modsProgressBar != null) act.modsProgressBar.setProgress(pct);
            if (act.modsStatusText != null) act.modsStatusText.setText(stage + " (" + pct + "%)");
        }
        @Override
        public void onDone(boolean ok, ModpackInstaller.PackInstallResult res, String message) {
            if (act.modsProgressBar != null) act.modsProgressBar.setVisibility(View.GONE);
            if (act.modsStatusText != null) act.modsStatusText.setText(message);
            if (!ok) {
                act.showErrorDialog("Modpack Install Failed", message, "");
            } else {
                act.refreshHomeState();
                act.toast("Modpack ready! Profile '" + res.profile.name + "' is now active.");
                act.selectTab(TAB_HOME, true);
            }
        }
    }

    private static final class UpdateCheckCb implements MinecraftEngine.UpdateCallback {
        private final MainActivity act;
        UpdateCheckCb(MainActivity act) { this.act = act; }
        @Override public void onResult(MinecraftEngine.UpdatePayload payload, String error) { act.onUpdateResult(payload, error); }
    }

    private static final class ApkUpdateDlCb implements ApkUpdater.DownloadCallback {
        private final MainActivity act;
        ApkUpdateDlCb(MainActivity act) { this.act = act; }
        @Override
        public void onProgress(int pct, String stage) {
            act.updProgressBar.setProgress(pct);
            act.updProgressText.setText(stage);
            if (act.floatUpdProgress != null) act.floatUpdProgress.setProgress(pct);
            if (act.floatUpdSub != null) act.floatUpdSub.setText(stage);
        }
        @Override
        public void onReadyToInstall(File apkFile) {
            act.isUpdatingApk = false;
            act.updDownloadBtn.setText("Install Update");
            if (act.updShaBtn != null) act.updShaBtn.setText("Install");
            if (act.floatUpdBtn != null) act.floatUpdBtn.setText("Install Now");
            if (act.floatUpdProgress != null) act.floatUpdProgress.setVisibility(View.GONE);
            act.pendingInstallApk = apkFile;
            try {
                ApkUpdater.installViaPackageInstaller(act, apkFile);
                act.pendingInstallApk = null;
                act.toast("Installing Minevex Launcher update...");
            } catch (Exception e) {
                act.showErrorDialog("Allow App Update", e.getMessage(), "");
            }
        }
        @Override
        public void onError(String message) {
            act.isUpdatingApk = false;
            act.updDownloadBtn.setText("Install Update In-App");
            if (act.updShaBtn != null) act.updShaBtn.setText("Install");
            act.updProgressBar.setVisibility(View.GONE);
            if (act.floatUpdBtn != null) act.floatUpdBtn.setText("Retry Update");
            if (act.floatUpdProgress != null) act.floatUpdProgress.setVisibility(View.GONE);
            act.showErrorDialog("APK Update Error", message, "");
        }
    }

    private static final class InstallShaApkClickListener implements View.OnClickListener {
        private final MainActivity act;
        InstallShaApkClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.startShaApkInstall(); }
    }

    private static final class DismissFloatingUpdateListener implements View.OnClickListener {
        private final MainActivity act;
        DismissFloatingUpdateListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.dismissFloatingUpdate(); }
    }

    private static final class OpenUpdatesTabListener implements View.OnClickListener {
        private final MainActivity act;
        OpenUpdatesTabListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) {
            act.dismissFloatingUpdate();
            act.selectTab(TAB_UPDATES, true);
        }
    }

    private static final class StartApkUpdateListener implements View.OnClickListener {
        private final MainActivity act;
        StartApkUpdateListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.startInAppApkUpdate(); }
    }

    private static final class OpenSettingsClickListener implements View.OnClickListener {
        private final MainActivity act;
        OpenSettingsClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.showSettingsDialog(); }
    }

    private static final class RetryRuntimeInstallClickListener implements View.OnClickListener {
        private final MainActivity act;
        RetryRuntimeInstallClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) { act.retryRuntimeInstall(); }
    }

    private static final class ToggleSettingsPrefClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String key;
        private final TextView label;
        private final boolean defaultValue;
        ToggleSettingsPrefClickListener(MainActivity act, String key, TextView label, boolean defaultValue) {
            this.act = act;
            this.key = key;
            this.label = label;
            this.defaultValue = defaultValue;
        }
        @Override public void onClick(View v) {
            boolean next = !act.settingsPrefs().getBoolean(key, defaultValue);
            act.settingsPrefs().edit().putBoolean(key, next).apply();
            act.applyToggleStyle(label, next);
            if (PREF_ANON_TELEMETRY.equals(key)) {
                if (next) act.maybeFireClientUseTelemetry();
                act.toast(next ? "Anonymous telemetry enabled" : "Anonymous telemetry disabled");
            } else {
                act.toast(next ? "Startup update check enabled" : "Startup update check disabled");
            }
        }
    }

    private static final class CloseAndOpenOptimizeClickListener implements View.OnClickListener {
        private final MainActivity act;
        CloseAndOpenOptimizeClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) {
            act.dismissSettingsDialog();
            act.selectTab(TAB_OPTIMIZE, true);
        }
    }

    private static final class CloseAndOpenHudClickListener implements View.OnClickListener {
        private final MainActivity act;
        CloseAndOpenHudClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) {
            act.dismissSettingsDialog();
            act.selectTab(TAB_HUD, true);
        }
    }

    private static final class CloseAndOpenUpdatesClickListener implements View.OnClickListener {
        private final MainActivity act;
        CloseAndOpenUpdatesClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) {
            act.dismissSettingsDialog();
            act.selectTab(TAB_UPDATES, true);
        }
    }

    private static final class OpenDebugConsoleClickListener implements View.OnClickListener {
        private final MainActivity act;
        OpenDebugConsoleClickListener(MainActivity act) { this.act = act; }
        @Override public void onClick(View v) {
            act.dismissSettingsDialog();
            act.showDebugConsoleDialog(false, null);
        }
    }

    private static final class ModsScrollListener implements View.OnScrollChangeListener {
        private final MainActivity act;
        ModsScrollListener(MainActivity act) { this.act = act; }
        @Override
        public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
            act.onModsScrollChanged();
        }
    }

    private static final class SafeModeLaunchClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final Dialog dlg;
        SafeModeLaunchClickListener(MainActivity act, Dialog dlg) { this.act = act; this.dlg = dlg; }
        @Override public void onClick(View v) {
            dlg.dismiss();
            act.retrySafeModeLaunch();
        }
    }

    private static final class CopyDebugLogClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String log;
        CopyDebugLogClickListener(MainActivity act, String log) { this.act = act; this.log = log; }
        @Override public void onClick(View v) { act.copyToClipboard(log, "Copied full Minevex debug log"); }
    }

    private static final class ShareLogClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final String log;
        ShareLogClickListener(MainActivity act, String log) { this.act = act; this.log = log; }
        @Override public void onClick(View v) {
            try {
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType("text/plain");
                intent.putExtra(Intent.EXTRA_SUBJECT, "Minevex Android crash log");
                intent.putExtra(Intent.EXTRA_TEXT, log);
                act.startActivity(Intent.createChooser(intent, "Share Minevex log"));
            } catch (Throwable t) {
                act.copyToClipboard(log, "Could not share; copied to clipboard instead");
            }
        }
    }

    private static final class ClearDebugLogClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final Dialog dlg;
        ClearDebugLogClickListener(MainActivity act, Dialog dlg) { this.act = act; this.dlg = dlg; }
        @Override public void onClick(View v) {
            act.clearDebugLogs();
            dlg.dismiss();
        }
    }

    private static final class UploadDebugLogClickListener implements View.OnClickListener {
        private final MainActivity act;
        private final TextView btn;
        private final String mcVersion;
        private final String loader;
        private final String renderer;
        private final String stage;
        private final int exitCode;
        private final String log;

        UploadDebugLogClickListener(MainActivity act, TextView btn, String mcVersion, String loader,
                                    String renderer, String stage, int exitCode, String log) {
            this.act = act;
            this.btn = btn;
            this.mcVersion = mcVersion;
            this.loader = loader;
            this.renderer = renderer;
            this.stage = stage;
            this.exitCode = exitCode;
            this.log = log;
        }

        @Override
        public void onClick(View v) {
            btn.setText("Uploading...");
            MobileLogUploader.uploadAsync(act, mcVersion, loader, renderer, stage, exitCode, log,
                    new ManualUploadLogCb(act, btn));
        }
    }

    private static final class ManualUploadLogCb implements MobileLogUploader.UploadCallback {
        private final MainActivity act;
        private final TextView btn;
        ManualUploadLogCb(MainActivity act, TextView btn) { this.act = act; this.btn = btn; }
        @Override
        public void onUploaded(boolean ok, String id, String viewUrl, String error) {
            if (ok) {
                btn.setText("Uploaded (" + id + ")");
                act.copyToClipboard(viewUrl, "Log uploaded! URL copied: " + viewUrl);
            } else {
                btn.setText("Upload Log");
                act.toast("Upload failed: " + (error != null ? error : "network error"));
            }
        }
    }

    private static final class AutoUploadLogCb implements MobileLogUploader.UploadCallback {
        private final MainActivity act;
        AutoUploadLogCb(MainActivity act) { this.act = act; }
        @Override
        public void onUploaded(boolean ok, String id, String viewUrl, String error) {
            if (ok) {
                act.toast("Crash log uploaded to minevex.site (ID: " + id + ")");
            }
        }
    }
}
