# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.111-Setup.exe` | `v1.0.94` | 8.76 MB | `5480249853fc16e3413a8cd4c122191c4fedf8288385496777f0d7e58671e14a` |
| `Minevex-Client-1.0.111-win64.exe.gz` | `v1.0.94` | 15.34 MB | `8d72df7881a3ea60fd2cd6e1462d410b8629755c6ef3c1af1092d98f1672d906` |
| `Minevex-Launcher-2.2.193-Android.apk` | `v2.2.163` | 56.03 MB | `df5e6c511a1f366cd0f6f8cc476a52827db4796f6c66d763ab7d532246c38531` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
