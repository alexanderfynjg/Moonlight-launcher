# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.85-Setup.exe` | `v1.0.84` | 8.66 MB | `778287d6ee7c9bd44d870749a549759db5b257ac65cb35c7226f2a6fdfeccb82` |
| `Minevex-Client-1.0.85-win64.exe.gz` | `v1.0.84` | 14.94 MB | `cc496de6fcf0a1fdd20963742f4308f696e92e24324810155c6ac87ce3970d37` |
| `Minevex-Launcher-2.2.154-Android.apk` | `v2.2.154` | 55.98 MB | `54c5ddf938680804086188e6255a1a5fe2f00788f9790ad20cd10abb13c80261` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
