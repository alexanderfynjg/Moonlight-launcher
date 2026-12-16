# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.95-Setup.exe` | `v1.0.94` | 8.68 MB | `3854d8e04eb62fb54fd2fc93f8ae0a936025d803471637e904675f2e4d8128e5` |
| `Minevex-Client-1.0.95-win64.exe.gz` | `v1.0.94` | 15.24 MB | `6e3cb8714d01d932da4388547574d4f9935ad110d29a90fec717463695c10a0c` |
| `Minevex-Launcher-2.2.164-Android.apk` | `v2.2.163` | 55.99 MB | `011555781058baf493b5d2364a5f902c51b7ba9116ff089f4c6f37ac88b6ae7d` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
