# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.94-Setup.exe` | `v1.0.94` | 8.68 MB | `41eadda52dc507d51000f7785251e6a6f9bd0f599cd9b1ab0c67b9891f63ec81` |
| `Minevex-Client-1.0.94-win64.exe.gz` | `v1.0.94` | 15.24 MB | `f3c3d95e3669656b9b4fc3157878c8097da46425fc73909118e9579b7330266d` |
| `Minevex-Launcher-2.2.163-Android.apk` | `v2.2.163` | 55.99 MB | `11d1856a5c7207791d8247eaf2ae07bd3d9dfa7f1a7432f76f932bec6a0ae494` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
