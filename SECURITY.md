# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.102-Setup.exe` | `v1.0.94` | 8.7 MB | `0bf8ba8966fe053985922c2e1d090b0ef76a7792b8190fabbfad48d3a8560d3d` |
| `Minevex-Client-1.0.102-win64.exe.gz` | `v1.0.94` | 15.27 MB | `d97b602d13276ee86fd4c065f7281d24891f68b757838b7a24a3ab5ea7762bc3` |
| `Minevex-Launcher-2.2.181-Android.apk` | `v2.2.163` | 56 MB | `46d8c7455ad9e6c5ee3f97000cd4424bd23e0b623f8cacc7aa5f03badd2243b2` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
