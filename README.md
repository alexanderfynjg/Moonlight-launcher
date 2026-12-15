<div align="center">
  <img src="docs/logo.png" alt="Minevex Client" width="84" />
  <h1>Minevex Launcher</h1>
  <p>Cross-platform Minecraft Java Edition launcher for Windows and Android, paired with open-source Fabric core mods.</p>

  <p>
    <a href="https://github.com/kervvsacer-eng/minevex-launcher/releases/tag/pc-v1.0.87"><img src="https://img.shields.io/badge/Windows-v1.0.87-8B5CF6?style=flat-square" alt="Windows v1.0.87" /></a>
    <a href="https://github.com/kervvsacer-eng/minevex-launcher/releases/tag/mobile-v2.2.156"><img src="https://img.shields.io/badge/Android-v2.2.156-22C55E?style=flat-square" alt="Android v2.2.152" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-zinc?style=flat-square" alt="MIT License" /></a>
    <a href="https://minevex.site/client/download"><img src="https://img.shields.io/badge/Website-minevex.site-18181B?style=flat-square" alt="Website" /></a>
    <a href="https://discord.gg/tAKNvErDND"><img src="https://img.shields.io/badge/Discord-Join-5865F2?style=flat-square" alt="Discord" /></a>
  </p>

  <img src="docs/screenshots/home.jpg" alt="Minevex Launcher Home Screen" width="860" />
</div>

---

## Overview

Minevex Launcher is a native Minecraft Java launcher targeting **Windows (x64)** and **Android (ARM64-v8a)** with a shared matte-obsidian interface, isolated per-version Fabric profiles (**1.21.1**, **1.21.11**, and **26.3**), and bundled client-side Fabric core mods.

This repository contains the complete client and mod source code so players can inspect authentication handling, mod syncing, native launch paths, and update verification directly.

## Screenshots

<table>
  <tr>
    <td width="50%">
      <img src="docs/screenshots/versions.jpg" alt="Versions Manager" /><br />
      <sub><strong>Versions</strong> â€” Isolated 1.21.11, 26.3, and 1.21.1 Fabric profiles</sub>
    </td>
    <td width="50%">
      <img src="docs/screenshots/mods.jpg" alt="Modrinth Mod Browser" /><br />
      <sub><strong>Mods</strong> â€” Modrinth browser, installed manager, and stack sync</sub>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src="docs/screenshots/skins.jpg" alt="3D Skin Editor" /><br />
      <sub><strong>3D Skin Editor</strong> â€” Interactive 360Â° preview with 64x64 outer layers</sub>
    </td>
    <td width="50%">
      <img src="docs/screenshots/accounts.jpg" alt="Account Switcher" /><br />
      <sub><strong>Accounts</strong> â€” Microsoft, Ely.by, and Offline profile management</sub>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src="docs/screenshots/imports.jpg" alt="Unified Import Hub" /><br />
      <sub><strong>Import Hub</strong> â€” One-click import for mods, worlds, shaders, textures, and schematics</sub>
    </td>
    <td width="50%">
      <img src="docs/screenshots/quick-controls.jpg" alt="Mobile Quick Controls" /><br />
      <sub><strong>Mobile Controls</strong> â€” Customizable touch layouts, HUD studio, and physical keyboard/mouse support</sub>
    </td>
  </tr>
</table>

## Downloads

Official signed builds are published on both [GitHub Releases](https://github.com/kervvsacer-eng/minevex-launcher/releases) and [minevex.site](https://minevex.site/client/download).

| Platform | Version | Artifact | Size | SHA-256 |
| --- | --- | --- | --- | --- |
| Windows 10/11 (x64) | `v1.0.87` | [Minevex-Client-1.0.87-Setup.exe](https://github.com/kervvsacer-eng/minevex-launcher/releases/tag/pc-v1.0.87) | 8.68 MB | `31d10870bef24c90cf65607b7f5b59e881a545e3ce530d38c521e44dbfe1df72` |
| Android 7.0â€“16 (ARM64) | `v2.2.156` | [Minevex-Launcher-2.2.156-Android.apk](https://github.com/kervvsacer-eng/minevex-launcher/releases/tag/mobile-v2.2.156) | 55.98 MB | `57e4e1dd73809d42cbc8aec04b57a934a7be844fd95bb2943a0a7263cd98462a` |

See [CHANGELOG.md](CHANGELOG.md) for detailed release notes and [SECURITY.md](SECURITY.md) for checksum verification instructions.

## Repository Layout

`	ext
.
â”œâ”€â”€ pc-client/                 # Windows desktop launcher (Rust + Tauri + React + TypeScript)
â”œâ”€â”€ android-launcher/          # Android ARM64 launcher (Java + Android SDK)
â”œâ”€â”€ fabric-mods/
â”‚   â”œâ”€â”€ mod-fabric-1.21.1/     # Minevex Client Core for Minecraft 1.21.1
â”‚   â”œâ”€â”€ mod-fabric-1.21.11/    # Minevex Client Core for Minecraft 1.21.11
â”‚   â””â”€â”€ mod-fabric-26.3/       # Minevex Client Core for Minecraft 26.3
â”œâ”€â”€ docs/screenshots/          # Interface previews
â”œâ”€â”€ CHANGELOG.md
â”œâ”€â”€ CONTRIBUTING.md
â””â”€â”€ SECURITY.md
`

## Building from Source

### Windows PC Client (pc-client/)
Requires **Node.js 20+** and **Rust (stable)**.

`ash
cd pc-client
npm install
npm run tauri build
`

### Fabric Core Mods (abric-mods/)
Requires **JDK 21** (for 1.21.1 and 1.21.11) or **JDK 25** (for 26.3).

`ash
cd fabric-mods/mod-fabric-1.21.11
gradle build --no-daemon
`

### Android Launcher (ndroid-launcher/)
Requires **JDK 21**, **Android SDK (API 34 + build-tools 34.0.0)**, and a local signing keystore configured via environment variables (MINEVEX_KEYSTORE_PATH and MINEVEX_KEYSTORE_PASS).

`powershell
$env:MINEVEX_KEYSTORE_PATH = "path\to\release.jks"
$env:MINEVEX_KEYSTORE_PASS = "your-keystore-password"
.\android-launcher\build-apk.ps1
`

## Legal

Minevex is an independent open-source project released under the [MIT License](LICENSE).

**NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.**
