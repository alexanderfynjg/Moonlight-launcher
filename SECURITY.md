# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.103-Setup.exe` | `v1.0.94` | 8.73 MB | `2be18d1c41819699e4f98da49c973c2516fafb1b72c71beadc66c41f71c23c6e` |
| `Minevex-Client-1.0.103-win64.exe.gz` | `v1.0.94` | 15.3 MB | `2a159ae0b4288027b909da683f40fdf55f5c973a24052ece4ccdeca8e20a511d` |
| `Minevex-Launcher-2.2.183-Android.apk` | `v2.2.163` | 56.03 MB | `79b05eeb73e665b0ff484e456b5ff17e4dcde170b6614bf4b745f72b315e6ac7` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
