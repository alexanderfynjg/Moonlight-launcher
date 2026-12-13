# Minevex Launcher Changelog

## Windows PC — v1.0.74 (2026-12-13)
- **Added:** Built and bundled dedicated **Minevex Client Core Mod for Minecraft 1.21.1** alongside 1.21.11 & 26.3.
- **Improved:** Full dedicated matte-obsidian + Minevex Purple In-Game UI rework across **1.21.1, 1.21.11 & 26.3**: top-left `V Minevex Client` lockup in `MinevexClient.ttf`, clean Main Menu without center title banner clutter, right-aligned ESC Pause Menu with live FPS/RAM & Player Profile cards, square Box-Card Mod Menu with 64x64 smooth custom vector icons, 3-line Sliders settings icon, Purple `ENABLE` / Gray `DISABLE` buttons, and Cosmetics Store Coming Soon (⊘) badges.
- **Added:** Minecraft 1.21.1 (Trial Chambers) with Fabric Loader 0.20.1 and full verified-compatible Fabric optimization stack (Sodium 0.8.15, Sodium Extra 0.9.7, Reese's Sodium Options 2.2.9, Lithium, FerriteCore, ImmediatelyFast, EntityCulling, MoreCulling, Krypton, BadOptimizations, DynamicFPS, ThreadTweak, ModMenu, Cloth Config).
- **Added:** `Others' Cosmetics: ON / OFF` visibility toggle in Cosmetics Wardrobe and Cosmetics Store Coming Soon (⊘) icon on launcher top utility bar.
- **Fixed:** Grounded 3/4 front-facing 3D Home skin with constant-radius spherical spring-back rotation, Inventory dark theme alignment, Mod Menu UTF-8 text, Target HUD enemy skin head, Title Screen Friends icon overlap, and paused 2D head sync.

## Android APK — v2.2.124 (2026-12-13)
- **Added:** Built and bundled dedicated **Minevex Client Core Mod for Minecraft 1.21.1** alongside 1.21.11 & 26.3.
- **Improved:** Dedicated matte-obsidian + Minevex Purple In-Game UI rework across **1.21.1, 1.21.11 & 26.3** (top-left `V Minevex Client` font lockup, clean Main Menu, right-aligned ESC Pause Menu with live FPS/RAM/Profile cards, square Box-Card Mod Menu with 64x64 smooth icons, 3-line Sliders & Purple `ENABLE` / Gray `DISABLE`, Cosmetics Store Coming Soon ⊘ badges).
- **Fixed:** Android soft-keyboard chat preview backspace doubling (`test` -> `testtest`) via `setComposingRegion` & `KEYCODE_DEL` buffer synchronization.
- **Fixed:** Mobile 3D Skin Viewer oversizing and Steve blue-sleeve bleed on 64x64 skins by rendering full outer layers (Jacket, Sleeves, Pants) and balancing character scale.
- **Fixed:** Mods list jumping back to top when toggling Enable/Disable or deleting a mod (now preserves exact scroll position).
- **Improved:** Unified Mobile icons with PC Lucide geometry (fixed Update/Refresh circular arrow, replaced raw Unicode `✓` checkmarks with Lucide vector Check icons, unified top bar icons + Cosmetics ⊘ Coming Soon button).
- **Fixed:** Sodium 0.8.15+mc1.21.1 startup crash on Android via `config/sodium-mixins.properties` (`mixin.workarounds.context_creation=false`) + automatic recovery of Safe Mode disabled optimization mods.
- **Fixed:** Home Profile Switcher dropdown clickability on 1.21.1, Full-Screen Matte-Obsidian Crash & Debug Logs Card, MobileGlues plugin dependency preloader (`libspirv-cross-c-shared.so`), Android 16 support, 120Hz/144Hz FPS unlock, 4GB RAM Boost, Realms support, and Unified Import Hub.
