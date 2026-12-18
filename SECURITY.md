# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.113-Setup.exe` | `v1.0.94` | 8.76 MB | `d5394c595480a4108923d5daba12fbfd089862e7a1a7ea06d7fe125a0fa37977` |
| `Minevex-Client-1.0.113-win64.exe.gz` | `v1.0.94` | 15.33 MB | `349653a73558a38b40023a9eab144ac2bfcd2c3a031611fb405bf888301f241a` |
| `Minevex-Launcher-2.2.197-Android.apk` | `v2.2.163` | 0 MB | `` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
