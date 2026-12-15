# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.82-Setup.exe` | `v1.0.82` | 8.65 MB | `f1f81fef771a7fe850d12006d1c2db4c5288d0cbefd8e04ce3dbc9e2c7ebf563` |
| `Minevex-Client-1.0.82-win64.exe.gz` | `v1.0.82` | 14.92 MB | `cdafddacc2f305a6a3f31778e2fbf3df0ce39d79b86f3749310093546a9b9f4d` |
| `Minevex-Launcher-2.2.150-Android.apk` | `v2.2.150` | 55.96 MB | `cacd094eb3131085e5f7f04139794ceefecd444722e74b315ab46ea956e49c61` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/p8wYptHnX5**).
