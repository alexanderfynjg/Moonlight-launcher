# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.94-Setup.exe` | `v1.0.94` | 8.68 MB | `ce67aff5a0ea5b182aa876f0c93c7b977abfb017910947233b6441c8e1227cee` |
| `Minevex-Client-1.0.94-win64.exe.gz` | `v1.0.94` | 15.24 MB | `fad0175fe53bfd181fbf6136d4817529a046e76e70d3ce61885a6277b3abed0d` |
| `Minevex-Launcher-2.2.163-Android.apk` | `v2.2.163` | 55.99 MB | `1cb3b5be36674d659e7bc3e671485529f447bb259dba243133398ea52a594a7d` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
