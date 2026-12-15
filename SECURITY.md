# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.93-Setup.exe` | `v1.0.93` | 8.67 MB | `1033f6ef873aafdd6933c8667b0330cc42bec745ebbfafb7fa84827f39b22418` |
| `Minevex-Client-1.0.93-win64.exe.gz` | `v1.0.93` | 15.24 MB | `4d46c506962d0f3474e74ea713d43d44ca454a15acc6191fcb199bb4556d5a53` |
| `Minevex-Launcher-2.2.162-Android.apk` | `v2.2.162` | 55.99 MB | `1802b1f7a940604fad0f39285b132914b80fd9cf9809a567ed33206eb0c94dca` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
