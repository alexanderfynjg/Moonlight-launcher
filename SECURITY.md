# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.106-Setup.exe` | `v1.0.94` | 8.73 MB | `1de106b66d6dd1e12a477d17120107bce39005c97b359d19b81978914f9ece65` |
| `Minevex-Client-1.0.106-win64.exe.gz` | `v1.0.94` | 15.3 MB | `355822a59f3e7789083c6ecfc934c3fdbdcd3a481a4646022bf5bcba607de00b` |
| `Minevex-Launcher-2.2.185-Android.apk` | `v2.2.163` | 56.03 MB | `5071db05c7395f6af29917a51992a062bfe14a5a60180e641aab0998562feca2` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
