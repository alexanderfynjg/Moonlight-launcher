# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.84-Setup.exe` | `v1.0.84` | 8.66 MB | `355d4b15ba7558a4de695f5ee2f5a934be826bd88272d31c9ee9e2fc4b1a18e5` |
| `Minevex-Client-1.0.84-win64.exe.gz` | `v1.0.84` | 14.93 MB | `0b6acdf85f6b18399a860769b8c854c15e0a0cb2996bf41769060a89d3fad236` |
| `Minevex-Launcher-2.2.153-Android.apk` | `v2.2.153` | 55.98 MB | `a972dc28cfdaba73bf23a58ab548fd06b3b5a98a76ae0eb1435c3c9fe6217e94` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
