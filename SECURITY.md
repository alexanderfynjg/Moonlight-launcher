# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.90-Setup.exe` | `v1.0.90` | 8.68 MB | `f9de02ac46717b9cf006e2626fe8f94ddcdbd6aafc68fa5c49c7bb7d42c69755` |
| `Minevex-Client-1.0.90-win64.exe.gz` | `v1.0.90` | 15.24 MB | `29c1452700b6d133858472981c5134c91a22cfac67782b85c217813fe29d98ad` |
| `Minevex-Launcher-2.2.159-Android.apk` | `v2.2.159` | 55.99 MB | `3c7adb0243b792c7acfcf005d475a34555168b26a842c9951a9821713928a13f` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
