# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.96-Setup.exe` | `v1.0.94` | 8.68 MB | `c8400a3d1483ad7e6e379f16d68742306819c257a1df513fcb1157e89fbe51c7` |
| `Minevex-Client-1.0.96-win64.exe.gz` | `v1.0.94` | 15.24 MB | `366dbc6293ef34b8786e42ad66715265f682e176382369a3679d83d590535f5d` |
| `Minevex-Launcher-2.2.165-Android.apk` | `v2.2.163` | 55.99 MB | `b343a6fdbc486100ca6268cd530c3580e12cf0437c5ef135b11c405c157e0fb9` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
