# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.109-Setup.exe` | `v1.0.94` | 8.76 MB | `2e59d3b8e9ab663863a7fd34256536fb4599fd1d607d21da9144caf24c52e999` |
| `Minevex-Client-1.0.109-win64.exe.gz` | `v1.0.94` | 15.34 MB | `cb9b6441b64b6582f6fbf119fb0dd8dc3c41c15ec121be9c55be1af89eb7bbf4` |
| `Minevex-Launcher-2.2.191-Android.apk` | `v2.2.163` | 56.03 MB | `e22558c7ab6f18058307e7b67e346e4ec3c90faed0d6713208531bfe7f9d31fa` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
