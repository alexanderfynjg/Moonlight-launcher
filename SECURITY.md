# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.74-Setup.exe` | `v1.0.74` | 8.61 MB | `b16226edc5952c1af9522260ba037fd7ee6ca6299190b328395e31bc1d82fbac` |
| `Minevex-Client-1.0.74-win64.exe.gz` | `v1.0.74` | 14.92 MB | `2a694ff01a1b8d5957b77cb2431191d846f97aba062503da590e47bf57c9d76d` |
| `Minevex-Launcher-2.2.124-Android.apk` | `v2.2.124` | 24.04 MB | `3839f9c8586245922a657e6db6394bd25ef50b691215d43e13e633aa1403006e` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/p8wYptHnX5**).
