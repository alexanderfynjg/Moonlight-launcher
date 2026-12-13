# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.81-Setup.exe` | `v1.0.81` | 8.63 MB | `5bee5894edaf246d4d6b3ab28ca5c8f575fc56eb4696a06a77be00d0e21aef5a` |
| `Minevex-Client-1.0.81-win64.exe.gz` | `v1.0.81` | 14.95 MB | `62cb88c300a086c3db39d976c2ddc89f3292df392dec4396e6e503edefdad925` |
| `Minevex-Launcher-2.2.133-Android.apk` | `v2.2.133` | 24.14 MB | `048c288b79aa5acc0e50ea09a53405e13396d4a509d206f498e429f97bf3f767` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/p8wYptHnX5**).
