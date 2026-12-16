# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.101-Setup.exe` | `v1.0.94` | 8.7 MB | `af1fc6b165d1510a5b22f664646a46d08e2413822a7dfc42758eea7682b9f46d` |
| `Minevex-Client-1.0.101-win64.exe.gz` | `v1.0.94` | 15.27 MB | `09a694c798e330715a9557053ac006c5caa8dc603361a4a5bdb56fa62193959e` |
| `Minevex-Launcher-2.2.170-Android.apk` | `v2.2.163` | 0 MB | `` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
