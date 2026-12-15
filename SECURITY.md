# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.91-Setup.exe` | `v1.0.91` | 8.68 MB | `f469c4540a388bdefda3e1a525349d3ca62225c42bf07309e4b0434b4c1bb502` |
| `Minevex-Client-1.0.91-win64.exe.gz` | `v1.0.91` | 15.24 MB | `d2a2ab8fced1042bb169f57d3cd2882993a58866b356daeebb6a9fa594f16909` |
| `Minevex-Launcher-2.2.160-Android.apk` | `v2.2.160` | 55.99 MB | `16ea9c68fbf5730ad2a533ac726b316886b8b4930bbf0f9f985ab4f554ed3711` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
