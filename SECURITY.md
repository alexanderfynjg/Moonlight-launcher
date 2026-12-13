# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.74-Setup.exe` | `v1.0.74` | 8.39 MB | `d7a26601a8ae1bdf5b7756e0ae65965a87a44ee89d55bf9a1c7ed6e2f85f598f` |
| `Minevex-Client-1.0.74-win64.exe.gz` | `v1.0.74` | 15.5 MB | `816764327a7ec5eba2df081d2396a237394ce528dc8f56fa73d17795104e4c6b` |
| `Minevex-Launcher-2.2.124-Android.apk` | `v2.2.124` | 26.57 MB | `86d926d6eebf51b02e2e70bc3c14c7309650135b4d51d579cdc41cb4c72637dc` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/p8wYptHnX5**).
