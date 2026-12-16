# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.98-Setup.exe` | `v1.0.94` | 8.68 MB | `902e8d05e7cb36beb221ba1969513fd86c1dc5e975789f656adbcdd4f0be6509` |
| `Minevex-Client-1.0.98-win64.exe.gz` | `v1.0.94` | 15.24 MB | `88c3579b9063e167bbd7226648e109bd550d545dee54bfe6c0ade20c489fc14c` |
| `Minevex-Launcher-2.2.167-Android.apk` | `v2.2.163` | 55.99 MB | `cf7b4c87d5378510fbd7d155be1c2a44f4eb8439fe1939908f3f34d7a1a496cb` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
