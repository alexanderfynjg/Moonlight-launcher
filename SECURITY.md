# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.104-Setup.exe` | `v1.0.94` | 8.73 MB | `740a598d2d3c8e042809f7848bc456fb98fde95b0ee740cefc57af580601c526` |
| `Minevex-Client-1.0.104-win64.exe.gz` | `v1.0.94` | 15.3 MB | `e8499ba58c97c43b7cac9aa0c54a50998af93d3a56a9ee3b43c7b610c397f9ad` |
| `Minevex-Launcher-2.2.184-Android.apk` | `v2.2.163` | 56.03 MB | `b9ea2662ea7fe17915f204d180273edb50b6a9bf58fc124bcc8ba29b9ba888b2` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
