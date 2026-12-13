# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.80-Setup.exe` | `v1.0.80` | 8.62 MB | `9657b76556d784188d3833c3f67916f534470b4944a6e2fd3853d409aa8c51bd` |
| `Minevex-Client-1.0.80-win64.exe.gz` | `v1.0.80` | 14.93 MB | `97b946cd023c51abcd4ca457c76628117986387c795368f1ab0f582266ab2302` |
| `Minevex-Launcher-2.2.132-Android.apk` | `v2.2.132` | 24.14 MB | `7f1f8fd243180ebf23dd060622dfe86577e0e5f1a66e0a15fa6bd0940e565e6e` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/p8wYptHnX5**).
