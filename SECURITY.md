# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.99-Setup.exe` | `v1.0.94` | 8.68 MB | `f939e3bb6bf5962d1d8aa19c4cae524323cd9e0eacbd28a960bf9df768c13fcf` |
| `Minevex-Client-1.0.99-win64.exe.gz` | `v1.0.94` | 15.24 MB | `5efef9d438dc4453437af409acb2ae668f9c3cbe41e17870850211276c55add7` |
| `Minevex-Launcher-2.2.168-Android.apk` | `v2.2.163` | 55.99 MB | `4b601efe01f1b070f4a67d314633bfd58a46280a495c9c5c451f6e1f18779f17` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
