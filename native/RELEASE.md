### Highlights

- **Ente Photos plugin** — Install **Ente** from **Settings → Plugin store** to send photos and videos from chosen Bookmark folders (with optional per-folder albums) or directly from any post’s menu to your self-hosted Ente Photos instance through [MCP_Ente](https://github.com/Aimdi/MCP_Ente).
- **Multiple folder-upload plugins** — Ente and Immich can now be installed and used together on Saved folders without one hiding the other.
- **Credentials protection** — The Ente plugin keeps its API key out of backups and exports, and restoring a backup from another device cannot move the configured server address while an API key is stored locally.

### Install

| Platform | File | Notes |
|---|---|---|
| **Android 8.0+** | `xta-native-<version>.apk` | Signed with the key in `certificate-fingerprints.txt`. |
| **Linux (x86_64)** | `xta-native-desktop-<version>-linux-x64.tar.gz` | Extract and run `bin/xta-native`. Install `libmpv2` / `libmpv1` (Debian/Ubuntu) or `mpv-libs` (Fedora) for inline video. |
| **Arch Linux** | `xta-native-<version>-1-x86_64.pkg.tar.zst` | `sudo pacman -U xta-native-*-x86_64.pkg.tar.zst` (or build from the attached `PKGBUILD`). |

`SHA256SUMS` lists checksums for every asset. Optional plugins install from **Settings → Plugin store**.
