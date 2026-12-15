# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.92-Setup.exe` | `v1.0.92` | 8.68 MB | `092bbeb4b6db71efe77c1ccfdde16dc9c31ea4bda9c4ac674d74777ceb0d4b95` |
| `Minevex-Client-1.0.92-win64.exe.gz` | `v1.0.92` | 15.24 MB | `73e4d6378059b5d57d6d53740f1f1c85a38226d76a1efcce481990ec571f751b` |
| `Minevex-Launcher-2.2.161-Android.apk` | `v2.2.161` | 55.99 MB | `d446919cf018803891d3d0ea61ada8fb185b0ac9dbc7463cbcc8df9f924cfd8a` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
