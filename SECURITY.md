# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.88-Setup.exe` | `v1.0.88` | 8.68 MB | `cbf3e0ba996c00534656523e26ea9c4bffacae8d5f4ab348e433cbb33136c524` |
| `Minevex-Client-1.0.88-win64.exe.gz` | `v1.0.88` | 14.95 MB | `fecb7b75504c83aead3c8ace726f2dab9325c17b31be1460665c573af1c07f5a` |
| `Minevex-Launcher-2.2.157-Android.apk` | `v2.2.157` | 55.98 MB | `f2c829319df0a55e76ec695b12e421a2350cbd575500538281fed96e46df0c73` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
