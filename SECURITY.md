# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.112-Setup.exe` | `v1.0.94` | 8.76 MB | `325d43ad84cb66d65cdccde51a2d71118008130564ea0854618d4cdceefa16f4` |
| `Minevex-Client-1.0.112-win64.exe.gz` | `v1.0.94` | 15.34 MB | `0a56b6254e7e71e00e263750562290fc79a4d0e4169b6dbbd6fda2f018c78be1` |
| `Minevex-Launcher-2.2.194-Android.apk` | `v2.2.163` | 56.03 MB | `801a7efc09c5db7bb5c7a91a05832aa049472192cedb9ab4d5c04a166f5746ff` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
