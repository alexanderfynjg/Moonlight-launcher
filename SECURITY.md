# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.74-Setup.exe` | `v1.0.74` | 8.61 MB | `0f8aa73292e3a004772e234d396c46ea29e31faee4a27fa4108d72ea82725d60` |
| `Minevex-Client-1.0.74-win64.exe.gz` | `v1.0.74` | 14.93 MB | `14810c59306945ea34a3decc228a23f2cd24c2a9fe9de5aeae5430acd594071b` |
| `Minevex-Launcher-2.2.124-Android.apk` | `v2.2.124` | 24.05 MB | `65bb42c132492bdae64fd0b190e9ee6c0273e81f912723108dda887ac1341559` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/p8wYptHnX5**).
