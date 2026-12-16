# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.97-Setup.exe` | `v1.0.94` | 8.68 MB | `1a2140b18b483f1002e49c3728ff9c74fe8ea75debb32d7187b5ce0260d2b376` |
| `Minevex-Client-1.0.97-win64.exe.gz` | `v1.0.94` | 15.24 MB | `162eec5fbb3a7416447b9e876f4505ec58ddd0b58d3455cb21cbdb95c0f8a0dc` |
| `Minevex-Launcher-2.2.166-Android.apk` | `v2.2.163` | 55.99 MB | `172b3d9c441279681f667e11961ad5938232586914b67d4bede7771c2bc6f3bf` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
