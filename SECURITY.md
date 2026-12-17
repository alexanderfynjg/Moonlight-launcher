# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.107-Setup.exe` | `v1.0.94` | 8.75 MB | `fc84d6f91df9accdafcd262ba538030073eb29c5ac99048446f947c02469d204` |
| `Minevex-Client-1.0.107-win64.exe.gz` | `v1.0.94` | 15.32 MB | `e921d42e228a410f24398ce2c8490a20cbc837384fbdf97be846025874e62845` |
| `Minevex-Launcher-2.2.186-Android.apk` | `v2.2.163` | 56.03 MB | `ab34ca158406a099705f57289e1bd7c36c2874b41e176c8888aa10429e8b6ab9` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
