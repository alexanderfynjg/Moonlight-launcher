# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.101-Setup.exe` | `v1.0.94` | 0 MB | `` |
| `Minevex-Client-1.0.101-win64.exe.gz` | `v1.0.94` | 0 MB | `` |
| `Minevex-Launcher-2.2.179-Android.apk` | `v2.2.163` | 55.99 MB | `02d4ea73c9413ff017472d66e3cb3c84e513fe22035fb779f8a50e7e158b361f` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
