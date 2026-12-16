# Minevex Launcher Changelog

## Windows PC Beta - v1.0.101-beta (2026-12-15)
- **Fixed (Mods Tabs Hook):** Browse/Installed (mode) and Mods/Packs/Textures/Shaders (kind) are now independent axes - switching kind keeps your mode, so Installed then Shaders shows installed shaders instead of jumping to Modrinth browse; searching in Installed live-filters locally.
- **Improved (Installed Icons):** installed cards show the real mod icon extracted from inside the jar (fabric.mod.json icon path, falling back to a matched Modrinth icon) instead of letter tiles, like Browse.
- **Added (Multi-Select Import):** pick any number of mods/texture packs/shaders/schematics at once; each imports in turn with one summary.
- Includes the v1.0.94 fixes: Dynamic FPS config-writing removal with cleanup, Vexo AI via Rust backend, per-kind tab hooking, Discord top bar, More FPS badge.

## Android Beta - v2.2.180-beta (2026-12-15)
- **Fixed (Mods Tabs Hook):** Browse/Installed (mode) and kind are now independent - switching to Textures/Shaders from Installed shows that kind's installed section (scroll resets to its top) instead of jumping to Modrinth search or staying on the mods list.
- **Improved (Empty Kind States):** when a kind folder has nothing installed (e.g. no shader packs), Installed shows a centered folder icon with "This folder doesn't have any ... yet" instead of a blank list.
- **Added (Multi-Select Import):** pick any number of mods, texture packs, shader packs, schematics or mod zips at once; all selected files import in one pass.
- Includes the v2.2.163 fixes: Dynamic FPS config-writing removal with cleanup, installed Browse-style cards, glass pet panel, resume black-screen rebind, Vulkan Mali probe.

## Windows PC - v1.0.88 (2026-12-15)
- **Fixed (Skin):** HD skins (128px) are now accepted at save time instead of being rejected, and the mod downscales them to 64px (then legacy-converts 64x32) instead of silently discarding them - previously an uploaded HD skin never appeared in-game, so the preview and the player disagreed.

## Windows PC - v1.0.87 (2026-12-15)
- **Fixed (Pet Speech):** Vexo only speaks when tapped or chatting - spontaneous idle lines that buried her replies were removed.
- **Fixed (Throwing):** Drag/fling bounds now use the 40px fox itself instead of her 184x196px box, so she can be thrown right up to any screen edge.
- **Fixed (Skin Match):** In-game skin fetch now uses mc-heads first (the same source as the launcher preview) and converts legacy 64x32 skins, so the worn skin matches the preview. The launcher also writes config/minevex-saved-accounts.json every launch so the in-game switcher always lists the launcher accounts.

## Windows PC - v1.0.86 (2026-12-15)
- **Improved (Pet Controls):** Double-tap Vexo for Feed (food icon) and Talk (message icon) quick actions. Voice talk was removed from the hold/right-click menu (voice remains inside the chat panel).
- **Fixed (Pet Links):** Links in pet replies are repaired to full https://minevex.site URLs and rendered as clickable links in the bubble.
- **Improved (Account Check Icon):** The Active pill now uses a bold check inside a white circle.

## Windows PC - v1.0.85 (2026-12-15)
- **Fixed (Per-Account Skin Sync):** Each account now keeps its own skin slot (uploaded PNG + skin name, stored per account). Launching syncs the launching account's own skin - previously the launch step merely re-tagged whichever skin was saved last, so one account wore another account's black skin in single-player and multiplayer. The legacy profile skin is migrated into its owner's slot first, so nothing is lost.
- **Fixed (Pet Bubble):** The speech bubble now sits right above the fox (it was anchored to the top of the pet's 196px box, floating far above the 40px fox).
- **Added (Pet Stay Mode):** Say "stay where you are" (text or voice) or use the right-click "Stay here" menu item - Vexo stays in place across client restarts until called back.
- **Improved (Mods):** Bundled Minevex client mods rebuilt from current sources (toggle pill + skin fixes are actually in the shipped jars now).

## Windows PC - v1.0.84 (2026-12-15)
- **Fixed (Updater Host Block):** The in-app updater now accepts the official GitHub Releases host for this project (with a single validated redirect to GitHub's signed asset CDN) - updates no longer fail with "refused to download update from an untrusted host" now that downloads are served from GitHub Releases.

## Windows PC - v1.0.83 (2026-12-15)
- **Added (AI Pet Fox):** Opt-in pet companion (Settings, off by default) that walks/jumps around the launcher, can be dragged and thrown, gets hungry/sleepy, shows emotions, and chats by text or voice via the Minevex AI assistant. Rename her anytime in Settings.
- **Fixed (Skin Sync Per Account):** Skin metadata written at save and re-tagged at launch with the active account username - the in-game skin (single-player & multiplayer) and the switcher head now always belong to the account actually in use.

## Windows PC - v1.0.82 (2026-12-15)
- **Fixed (Import Misroute Protection):** Uploads now verify archive contents by type - a shader pack picked as a texture pack is detected (shaders/ folder, no pack.mcmeta) and routed into `shaderpacks/`; a non-shader zip picked as a shader is rejected with a clear message instead of being saved where it would break the game.

## Android APK - v2.2.157 (2026-12-15)
- **Fixed (Skin):** HD skins (128px) are now accepted everywhere: the launcher no longer rejects them at save time, and the mod downscales them to 64px (then legacy-converts 64x32) instead of silently discarding them - previously an uploaded HD skin never appeared in-game.
- **Fixed (Black Screen on Return):** The exit diagnostics screen now only appears for crashes from THIS session (fresh crash-report window tightened to the session start), and the launcher toggles the fullscreen window flag on resume to force a fresh window layout.

## Android APK - v2.2.156 (2026-12-15)
- **Fixed (Black Screen on Return):** The game no longer votes for a physical panel display mode (window preferredDisplayModeId / preferred refresh rate removed). That vote switched the panel to the game's high-refresh mode and back on exit, leaving the launcher window on a stale black surface on XOS devices. High-refresh rendering still uses the per-surface frame-rate vote only.
- **Fixed (Pet Speech):** Vexo now only speaks when tapped or chatting - spontaneous idle lines that buried her replies were removed (both platforms).
- **Fixed (Throwing):** Drag/fling bounds now use the 40dp fox itself instead of her 184x196dp box, so she can be thrown right up to any screen edge instead of stopping ~150dp early.
- **Improved (Quick Actions):** Double-tap shows an in-place mini box above the fox (Feed food-icon + Talk chat-icon, same look as PC) instead of a system dialog.
- **Fixed (Skin Match + Accounts):** In-game skin fetch now uses mc-heads first (the same source as the launcher preview) and converts legacy 64x32 skins; the launcher also writes config/minevex-saved-accounts.json every launch so the in-game switcher always lists the launcher accounts.

## Android APK - v2.2.155 (2026-12-15)
- **Improved (Pet Controls):** Double-tap Vexo for big Feed (food icon) and Talk (message icon) quick actions. Voice talk was removed from the long-press menu (voice remains inside the chat dialog).
- **Fixed (Pet Links):** Links in pet replies are repaired to full https://minevex.site URLs (no more broken "(download/mobile)" fragments) and are directly tappable in the bubble to open the site.
- **Fixed (Black Screen on Return):** Clean exits now skip the exit diagnostics screen based on exit code + fresh crash-report check (the previous marker check rarely fired on the native-exit path), so returning from the game lands straight on the launcher.
- **Fixed (Account Sync):** Launcher accounts now appear in the in-game account switcher (the state file writes a real accounts array the mod can read).

## Android APK - v2.2.154 (2026-12-15)
- **Fixed (Black Screen on Return):** Exiting the game no longer lands on a black screen. The exit diagnostics screen loads its log on a background thread (it previously scanned the whole files directory, including the extracted JRE tree, on the UI thread before its first frame, leaving the window on its near-black theme background) and skips itself entirely on clean exits; the launcher also re-asserts the current page visibility and clears the game's display-mode vote on resume.
- **Added (Pet Stay Mode):** Say "stay where you are" (text or voice) or use the long-press menu: Vexo stops and stays in place, persisted across launcher restarts, until you say "come here" / "follow me" or choose "Wander again".
- **Fixed (Vulkan on Mali):** Automatic detection: with a Mali GPU and Vulkan requested, the launcher switches the launch to the supported MobileGlues renderer and auto-disables Vulkan renderer mods instead of crashing with "Failed to find a suitable GPU" every launch. Non-Vulkan launches keep their default renderer.

## Android APK - v2.2.153 (2026-12-15)
- **Fixed (Pet Chat):** Greetings are answered instantly by name (no more lingering "..." thinking template), the pet stops walking/bobbing while you type in its chat, and voice chat asks for the microphone right away (replies stay as text bubbles).
- **Improved (Pet):** Tiny 40dp transparent pixel fox with visible feet, alternating walk-cycle paw frames, stepping bob, sit pauses, blink frames, and hop-on-PLAY jumps; opt-in from Settings (BETA badge), renameable default name Vexo.

## Android APK - v2.2.152 (2026-12-15)
- **Fixed (Updater Host Block):** The in-app APK updater now accepts the official GitHub Releases URL for this project (oversized APKs live there), so updates actually download instead of being blocked as untrusted.
- **Improved (Pet):** Vexo is now tiny (40dp) and opt-in from Settings with a BETA badge, renameable, and asks for the microphone right away when you choose voice chat (replies stay text bubbles).

## Android APK - v2.2.151 (2026-12-15)
- **Fixed (HUD Storage Bug):** HUD module toggles and presets in the launcher now auto-save - removed modules (FPS, Server IP, etc.) no longer come back on launch. The client mod's tool-flag sync is now bidirectional and its legacy Coordinates fallback no longer force-enables.
- **Fixed (Settings Lost on Exit):** The launcher now waits for the game JVM to finish saving (options/accessibility sliders and HUD config) before terminating the game process, instead of killing it after a fixed 250ms.
- **Fixed (Storage Corruption):** Corrupt/torn launcher-state JSON is now detected and healed from disk mirrors at startup instead of silently resetting profiles/accounts; flag-file reads retry once on atomic replace.
## Android APK - v2.2.150 (2026-12-15)
- **Added (Vexy AI Pet):** A draggable pixel fox companion floats over the launcher - she walks and jumps around on her own, can be thrown anywhere with fling physics, gets hungry/sleepy over time, and shows emotions (happy/excited/sleepy/hungry) with hearts and bounce effects. Long-press her to Feed, Pet, or Talk.
- **Added (AI Pet Chat by Text & Voice):** Talk to Vexy by typing or by voice (system speech recognition); replies appear as text bubbles powered by the Minevex AI assistant endpoint (keys stay server-side) with local replies as offline fallback.
- **Added (Installed Search):** The Mods search box now live-filters installed mods, texture packs, and schematics locally as you type.
- **Fixed (VulkanMod Error Removed):** The "VulkanMod is not supported on Android" preflight error is gone - VulkanMod-family modpacks are supported with bundled real LWJGL Vulkan classes.

## Android APK - v2.2.149 (2026-12-15)
- **Fixed (VulkanMod Startup Crash):** Bundled the real LWJGL Vulkan classes (3.3.3) and order them first on the classpath when a Vulkan rendering mod (VulkanMod family) is installed - previously only a stub `VK` class shipped, so VulkanMod-family modpacks died with `NoClassDefFoundError: org/lwjgl/vulkan/VkApplicationInfo` during initialization on MC 1.21.11. Non-Vulkan profiles keep the stub-first OpenGL selection for MC 26.3.
- **Improved (VulkanMod Preflight):** Accurate guidance - VulkanMod needs the Zink renderer on a Vulkan 1.2-capable device (Adreno + Turnip or modern system Vulkan); on Mali the stable path is Sodium + MobileGlues.

## Android APK - v2.2.148 (2026-12-15)
- **Fixed (Shader Import):** Shader packs imported via the Import Hub now land in `shaderpacks/`; a shader zip mistakenly picked as a texture pack is auto-detected and redirected.
- **Fixed (Back From Game):** Returning from a game no longer leaves the launcher dark/black or randomly shrunken (density/window relayout + display-mode reset).
- **Fixed (Attribute Swap Keybinds):** Touch buttons mixing hotbar-slot and attack keys now fire in assigned key order within the same tick, so slots 3/4 work for attribute swaps.
- **Fixed (Mod Toggle Pills):** Enabled is now violet with white text; Disabled is dark with readable text.
- **Fixed (Controls Import):** Hardened for all devices - OEM file-manager URI fallbacks, picker fallback, UTF-16 exports, and complete external v1/v2 touch-layout support (joystickButtons, buttonSize, buttonStyle, GLFW key names).
- **Fixed (Shader Crashes):** A shader-capable renderer is forced when a pack is present, and a pack that crashed the game is auto-deselected before the next launch.
- **Fixed (Android 16 / Vulkan):** Native libraries packaged for 16KB-page backcompat loading; Turnip Vulkan driver support on Adreno GPUs with automatic MobileGlues fallback on Mali.
- **Added (Minevex Heap Tiers v2):** Smarter RAM allocation for 5 GB-12 GB+ devices.
- **Added (Mods-Scan Cache):** Launch-time mod safety scans are skipped when the mods folder is unchanged.
- **Added (Sustained Performance Mode):** Steadier clocks during long play sessions.
- **Improved (Faster Cold Start):** Only the Home tab builds before the first frame; other tabs load lazily.

## Android APK - v2.2.133 (2026-12-14)
- **Fixed (MC 26.3 Black Terrain World):** Upgraded bundled MobileGlues v2.0.1.1 (`libmobileglues.so`) to the PR #65-patched build fixing `minecraft:core/terrain` GLSL uniform mangling (`L0002: Undeclared variable '_uniform'`) and OIT dynamic fragment output indexing on Mali & Adreno GPUs (upstream MobileGlues Issue #66 / PR #65; fully compatible with MC 1.21.1, 1.21.11 & 26.3) and auto-wiped stale `MG/glsl_cache*` files (`.mg_cfg_v10`).
- **Fixed (Mobile Mods Browse 1-Result Blank Grid):** Fixed Modrinth search rows collapsing to 1px height when returning 1 result (or any odd count) by switching grid cards to `WRAP_CONTENT` height + `minLines=2`.
- **Improved (Mods Search Bar):** Replaced the `Go` text button with a clean icon-only purple Search vector icon matching PC.

## Windows PC - v1.0.80 (2026-12-14)
- **Fixed:** Hooked top-bar, account switcher dropdown, and Accounts page skin heads directly to custom uploaded PNG skins & Skin Studio selections (live-updating immediately).
- **Added:** Persistent **Add & Save** and **Add & Use** offline account storage (plus paging) inside the in-game Account Switcher across MC 1.21.1, 1.21.11, and 26.3.
- **Fixed:** Rewrote the Main Menu player & cape showcase with true 3D orthographic projection and an unbroken cape quad across 1.21.1, 1.21.11, and 26.3 (fixes side-angle arm misalignment & cape emblem stair-stepping), plus smooth Gaussian radial-glow emissive auras matching `MinevexAuraRenderer`.
- **Fixed:** MC 26.3 Main Menu HUD Editor `NullPointerException: Components not bound yet` crash when previewing Inventory, Equipment, and Totem HUDs before joining a world.
- **Improved:** Translucent frosted-glass left & right vertical navigation docks, cleared bottom-left profile hero padding, and hid the floating PLAY button on non-Home tabs so Settings/Mods/Versions/Accounts use full height.

## Android APK - v2.2.132 (2026-12-14)
- **Fixed (MC 26.3 Black Terrain World):** Upgraded bundled MobileGlues v2.0.1.1 (`libmobileglues.so`) to the PR #65-patched build fixing `minecraft:core/terrain` GLSL uniform mangling (`L0002: Undeclared variable '_uniform'`) and OIT dynamic fragment output indexing on Mali & Adreno GPUs (upstream MobileGlues Issue #66 / PR #65; fully compatible with MC 1.21.1, 1.21.11 & 26.3).
- **Fixed (Stale Shader Cache):** Bumped MobileGlues config migration to `.mg_cfg_v10` to automatically wipe corrupted `MG/glsl_cache*` files on first launch.

## Android APK - v2.2.131 (2026-12-14)
- **Fixed (90/120Hz FPS Unlock):** Fixed Android devices stuck at 60 FPS even with 120Hz + Game Space + VSync OFF + Unlimited FPS - switched default viewport from HWUI `TextureView` to Direct-Scanout `SurfaceView` (v131), added `res/xml/game_mode_config.xml` (`allowGameFpsOverride=false`, `supportsPerformanceGameMode=true`) to opt out of Android 15/16's 60Hz game default throttle, voted full refresh rate on both Surface & DecorView ARR, and enforced `eglSwapInterval(0)` after SDL3 `makeCurrent` (v5).
- **Fixed (MC 26.3 Black Terrain):** Prioritized built-in **MobileGlues v2.0.1.1** over older external FCL plugins and auto-wiped stale `glsl_cache` files (v9) to resolve `minecraft:core/terrain` `Undeclared variable '_uniform'` shader compilation failures.
- **Fixed (Crystal PvP Controls & Pojav Import):** Fixed Pojav/Zalith JSON control imports shrinking and pulling right-edge buttons inward on 720p phones or `scaledAt != 100` layouts, stopped dropping `opacity: 0.0` muscle-memory buttons (invisible in-game, clearly visible in Edit Mode), added zero-delay non-swipeable -> swipeable handoff + keyboard-before-mouse ordering + overlapping RMB `rightClickDelay` reset, and upgraded the Controls Editor sidebar to frosted glass.
- **Fixed:** Hooked top-bar & Accounts skin heads to custom uploaded PNG skins & Skin Studio picks, removed the 58dp bottom cut-off on Settings/Mods/Versions/Accounts tabs, added persistent in-game offline account Add & Save / Add & Use, and bundled updated 1.21.1/1.21.11/26.3 core mods with true 3D Main Menu skin/cape preview & MC 26.3 HUD Editor crash fix.

## Windows PC - v1.0.74 (2026-12-13)
- **Added:** Built and bundled dedicated **Minevex Client Core Mod for Minecraft 1.21.1** alongside 1.21.11 & 26.3.
- **Improved:** Full dedicated matte-obsidian + Minevex Purple In-Game UI rework across **1.21.1, 1.21.11 & 26.3**: top-left `V Minevex Client` lockup in `MinevexClient.ttf`, clean Main Menu without center title banner clutter, right-aligned ESC Pause Menu with live FPS/RAM & Player Profile cards, square Box-Card Mod Menu with 64x64 smooth custom vector icons, 3-line Sliders settings icon, Purple `ENABLE` / Gray `DISABLE` buttons, and Cosmetics Store Coming Soon (⊘) badges.
- **Added:** Minecraft 1.21.1 (Trial Chambers) with Fabric Loader 0.20.1 and full verified-compatible Fabric optimization stack (Sodium 0.8.15, Sodium Extra 0.9.7, Reese's Sodium Options 2.2.9, Lithium, FerriteCore, ImmediatelyFast, EntityCulling, MoreCulling, Krypton, BadOptimizations, DynamicFPS, ThreadTweak, ModMenu, Cloth Config).
- **Added:** `Others' Cosmetics: ON / OFF` visibility toggle in Cosmetics Wardrobe and Cosmetics Store Coming Soon (⊘) icon on launcher top utility bar.
- **Fixed:** Grounded 3/4 front-facing 3D Home skin with constant-radius spherical spring-back rotation, Inventory dark theme alignment, Mod Menu UTF-8 text, Target HUD enemy skin head, Title Screen Friends icon overlap, and paused 2D head sync.

## Android APK - v2.2.124 (2026-12-13)
- **Added:** Built and bundled dedicated **Minevex Client Core Mod for Minecraft 1.21.1** alongside 1.21.11 & 26.3.
- **Improved:** Dedicated matte-obsidian + Minevex Purple In-Game UI rework across **1.21.1, 1.21.11 & 26.3** (top-left `V Minevex Client` font lockup, clean Main Menu, right-aligned ESC Pause Menu with live FPS/RAM/Profile cards, square Box-Card Mod Menu with 64x64 smooth icons, 3-line Sliders & Purple `ENABLE` / Gray `DISABLE`, Cosmetics Store Coming Soon ⊘ badges).
- **Fixed:** Android soft-keyboard chat preview backspace doubling (`test` -> `testtest`) via `setComposingRegion` & `KEYCODE_DEL` buffer synchronization.
- **Fixed:** Mobile 3D Skin Viewer oversizing and Steve blue-sleeve bleed on 64x64 skins by rendering full outer layers (Jacket, Sleeves, Pants) and balancing character scale.
- **Fixed:** Mods list jumping back to top when toggling Enable/Disable or deleting a mod (now preserves exact scroll position).
- **Improved:** Unified Mobile icons with PC Lucide geometry (fixed Update/Refresh circular arrow, replaced raw Unicode `✓` checkmarks with Lucide vector Check icons, unified top bar icons + Cosmetics ⊘ Coming Soon button).
- **Fixed:** Sodium 0.8.15+mc1.21.1 startup crash on Android via `config/sodium-mixins.properties` (`mixin.workarounds.context_creation=false`) + automatic recovery of Safe Mode disabled optimization mods.
- **Fixed:** Home Profile Switcher dropdown clickability on 1.21.1, Full-Screen Matte-Obsidian Crash & Debug Logs Card, MobileGlues plugin dependency preloader (`libspirv-cross-c-shared.so`), Android 16 support, 120Hz/144Hz FPS unlock, 4GB RAM Boost, Realms support, and Unified Import Hub.
