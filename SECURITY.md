# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.110-Setup.exe` | `v1.0.94` | 8.76 MB | `41e1698e2f7f2dd5236621d6ea4bf4bd867a4e4bbfcaebeceb00110cd4316c0d` |
| `Minevex-Client-1.0.110-win64.exe.gz` | `v1.0.94` | 15.34 MB | `26864b223b30cf5e6b13812b82495999b342670b50b9d4e3cf8515d7cc63bf9e` |
| `Minevex-Launcher-2.2.192-Android.apk` | `v2.2.163` | 56.03 MB | `c2a91643ab212594bd268fb09797576a93b7dd02e5a35bc0838085f6b80b4f8d` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
