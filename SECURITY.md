# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.108-Setup.exe` | `v1.0.94` | 8.76 MB | `db856f3b3fa2f14f281ee71fabf108d98df1766f5f0d713920700d1e5174828a` |
| `Minevex-Client-1.0.108-win64.exe.gz` | `v1.0.94` | 15.33 MB | `6228f01ff9d16a2d5aa8a21165e42cd5f21613ce7ae4923ba66567aa56fdfcb6` |
| `Minevex-Launcher-2.2.187-Android.apk` | `v2.2.163` | 56.03 MB | `35ee999bdd31db6957e431a6213347201ada0ac65f48d77145523355c366d643` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
