# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.83-Setup.exe` | `v1.0.83` | 8.66 MB | `9f0eadbf9c0b3fb23f38315a9f6f45d14ad30356d8edd2fe012c0292db771a09` |
| `Minevex-Client-1.0.83-win64.exe.gz` | `v1.0.83` | 14.93 MB | `a6f1698d1a6818dac4838ae241d5bbe6ff4653bf327604963adb84cc95088aec` |
| `Minevex-Launcher-2.2.151-Android.apk` | `v2.2.151` | 55.97 MB | `1e1b8ad74e8ae0a0fcf6dc970f2cdbe7f6bc84cea2f37d0f8056ffe861dd035b` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
