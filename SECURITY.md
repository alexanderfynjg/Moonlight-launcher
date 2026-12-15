# Security & Transparency Policy

Minevex Launcher (Windows PC & Android) and the Minevex Client Fabric Core Mods are published as open source so every player can audit the exact code that runs on their device.

## Verifying Official Binaries

Every release published on [minevex.site](https://minevex.site/client/download) and in [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) ships with published SHA-256 checksums, and both the Windows auto-updater and Android APK updater verify SHA-256 before applying any update.

| Artifact | Version | Size | SHA-256 |
| --- | --- | --- | --- |
| `Minevex-Client-1.0.87-Setup.exe` | `v1.0.87` | 8.68 MB | `31d10870bef24c90cf65607b7f5b59e881a545e3ce530d38c521e44dbfe1df72` |
| `Minevex-Client-1.0.87-win64.exe.gz` | `v1.0.87` | 14.95 MB | `c6ebeb96f8954ef1e8d96e9fc87cd3795ffc10d1ded8496d9485aa1bfc6e73b2` |
| `Minevex-Launcher-2.2.156-Android.apk` | `v2.2.156` | 55.98 MB | `57e4e1dd73809d42cbc8aec04b57a934a7be844fd95bb2943a0a7263cd98462a` |

## Account Safety
- Microsoft OAuth tokens and Ely.by credentials stay strictly local on the user's device and are never transmitted to third-party servers.
- Official Mojang / Minecraft authentication endpoints are used for Microsoft accounts.

## Reporting a Vulnerability
Please report security issues privately to **legal@minevex.site** or via the Minevex Discord server (**https://discord.gg/tAKNvErDND**).
