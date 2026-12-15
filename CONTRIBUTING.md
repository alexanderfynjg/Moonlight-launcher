# Contributing to Minevex Launcher

Contributions, bug reports, and security audits are welcome.

## Project Structure
- `pc-client/`: Windows desktop launcher (React + TypeScript + Rust/Tauri).
- `android-launcher/`: Standalone ARM64 Android launcher (Java + Android SDK).
- `fabric-mods/`: Client-side Fabric mods for Minecraft `1.21.1`, `1.21.11`, and `26.3`.

## Submitting Changes
1. Fork the repository and create a branch from `main`.
2. Keep pull requests focused on one bug fix or feature.
3. Run typechecks/builds for the component you touched before opening a PR.
4. Never commit signing keystores, `.env` files, OAuth tokens, or compiled binaries.
