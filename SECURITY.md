# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.89-Setup.exe` | `v1.0.89` | 8.68 MB | `36e66685f6c0a8e4889dcfec13cb6aeb32aa6d633146030d6331ea5202e62967` |
| `Minevex-Client-1.0.89-win64.exe.gz` | `v1.0.89` | 15.23 MB | `84919059f3079607bbd29460cb0356c25cf79ea52843d243b482a72c07bd5c2e` |
| `Minevex-Launcher-2.2.158-Android.apk` | `v2.2.158` | 55.99 MB | `993a6c3492685989f9c899fee015a07890ae745d1971b59a8755339301b23985` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
