# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.74-Setup.exe` | `v1.0.74` | 8.59 MB | `0f0287f3a04e876d1e2dbfd00dde56646d5177f1e912dbd478deb5af81eb1e10` |
| `Minevex-Client-1.0.74-win64.exe.gz` | `v1.0.74` | 14.91 MB | `da40658812c3e56152157eef16810c6535dbce96c3ecee7e2bb50936ff80605a` |
| `Minevex-Launcher-2.2.124-Android.apk` | `v2.2.124` | 24.03 MB | `f42d93bd84a3113664c13448fc0b494fe3bbda8024c3f776a5deee1f5e162333` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/p8wYptHnX5**).
