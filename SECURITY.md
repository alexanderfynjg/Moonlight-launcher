# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.86-Setup.exe` | `v1.0.86` | 8.66 MB | `9056363909e5bed2d06222a25bd30cf38e901ddae14c4166ec9e91ac44557021` |
| `Minevex-Client-1.0.86-win64.exe.gz` | `v1.0.86` | 14.94 MB | `097d4ffc997e8cbc89f691393b32994bae2772e25733ac7d0e237fb1c72b9b01` |
| `Minevex-Launcher-2.2.155-Android.apk` | `v2.2.155` | 55.98 MB | `e386c50d15feef594da29c9a2abccd8ca92625088dc52a7a46ac3cadfbf3ecc7` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
