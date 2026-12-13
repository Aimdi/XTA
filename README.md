<div align="center">

<img src="native/packaging/linux/icons/com.aimdi.xtanative-128.png" width="96" height="96" alt="XTA icon">

# XTA

**A private, read-only reader for X, social feeds, articles, and artwork — for Android and Linux.**

[![Latest release](https://img.shields.io/github/v/release/Aimdi/XTA?style=flat-square&logo=github)](https://github.com/Aimdi/XTA/releases/latest)
[![License: MIT](https://img.shields.io/github/license/Aimdi/XTA?style=flat-square)](LICENSE)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)
![Linux x86_64](https://img.shields.io/badge/Linux-x86__64-FCC624?style=flat-square&logo=linux&logoColor=black)

**[Download latest release](https://github.com/Aimdi/XTA/releases/latest)** ·
[Plugins](#plugins) ·
[Report a bug](https://github.com/Aimdi/XTA/issues)

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.aimdi.xtanative%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FAimdi%2FXTA%22%2C%22author%22%3A%22Aimdi%22%2C%22name%22%3A%22XTA%22%7D"><img src="docs/badge_obtainium.png" width="184" alt="Install XTA with Obtainium"></a>

</div>

---

XTA lets you follow accounts, organize groups across networks, and save posts locally — without posting, liking, or following back on any service. Built with Kotlin and Compose Multiplatform for Android and the Linux desktop.

## Highlights

- **Read-only by design** — Follows, likes, groups, saved folders, and notes live on your device. Nothing is published back to X or other networks *(except optional signed-in Pixiv bookmarks/follows)*.
- **Configurable Home & Desktop Deck** — Combine Following, X, Groups, and pinned plugins into swipeable tabs, a Media Wall, or a multi-column Deck on Linux.
- **Groups & Discover** — Mix accounts from multiple networks into one group with unified feeds, media views, trends, search, antennas, and optional AI ranking.
- **Full reading experience** — Threads, quotes, polls, link cards, Community Notes, translation, on-device read-aloud voices, inline video & PiP, and a zoomable media viewer.
- **Saved & Sync** — Folders, personal notes, offline copies, downloads, backup import/export, and optional Nextcloud / WebDAV sync.
- **Customizable** — Themes (including True Black), keyboard shortcuts & Command Palette on desktop, and 29 languages.

## Download & Install

Grab the latest build from **[Releases](https://github.com/Aimdi/XTA/releases/latest)** (expand **Assets**):

| Platform | File | How to install |
|---|---|---|
| **Android 8.0+** | `xta-native-<version>.apk` | Install the APK directly. |
| **Linux (any distro, x86_64)** | `xta-native-desktop-<version>-linux-x64.tar.gz` | Extract and run `bin/xta-native` (bundles its own Java runtime). |
| **Arch Linux** | `xta-native-<version>-1-x86_64.pkg.tar.zst` | `sudo pacman -U xta-native-*-x86_64.pkg.tar.zst` (or build from the attached `PKGBUILD`). |

- **Verification:** Each release includes `SHA256SUMS`; APKs and plugins are signed with the key in [`certificate-fingerprints.txt`](certificate-fingerprints.txt).
- **Updates:** In **Settings → General**, turn startup checks on or off. Builds after v1.0.34 also let you **Check now**. On Android, choose **Download**, allow installs from XTA if prompted, then tap **Install** and confirm in Android. You can also use [Obtainium](https://github.com/ImranR98/Obtainium) with the button above.
- **Linux notes:** App data is stored in `~/.local/share/xta-native`. Inline video/audio uses `libmpv` (installed automatically by the Arch package; for the tarball, install `libmpv2` / `libmpv1` on Debian/Ubuntu or `mpv-libs` on Fedora).

## Plugins

X is built in. Everything else is an optional plugin installed or removed from **Settings → Plugin store**:

| Category | Plugins |
|---|---|
| **Social & Communities** | Bluesky, Mastodon, Threads, Reddit |
| **News & Feeds** | Hacker News, Substack, RSS, [Web sources](docs/web-sources.md) |
| **Art & Markets** | Booru, Stocks |
| **Self-hosted integrations** | Karakeep, Deepmarks, Immich, Ente |
| **Private plugins** *(enable "Show private plugins" in the store menu)* | Instagram, Pixiv, EhViewer, TikTok |

Plugins are fetched from the [`native-plugins`](https://github.com/Aimdi/XTA/releases/tag/native-plugins) release and verified against the app's signing key before loading. See [`native/PLUGINS.md`](native/PLUGINS.md) for plugin architecture details.

## Privacy & Accounts

- **No trackers or analytics** — XTA only contacts the networks you read, GitHub for updates/plugins, and any self-hosted or AI endpoints you configure yourself.
- **Local storage** — Subscriptions, groups, likes, notes, and saved posts stay on your device. Account sessions are excluded from cloud backups; use **Settings → Data → Export / Import** to move them.
- **X access** — Guest reading is heavily limited by X; sign in on Android or add session cookies on Linux for full access. Unofficial APIs can change or rate-limit — check **Settings → Diagnostics** if something stops loading.
- **Offline voices** — Read-aloud voices download on demand from [sherpa-onnx `tts-models`](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models), verified by SHA-256, and run entirely on device.

## Build from source

Requires **Git** and **JDK 17** (plus the Android SDK & NDK for Android builds):

```bash
git clone https://github.com/Aimdi/XTA.git
cd XTA/native

# Run tests
./gradlew :core:test :networks:test :store:test :services:test :plugin-host:test :plugins:test :ui:desktopTest

# Run or package the Linux desktop app
./gradlew :desktop:run
./gradlew :desktop:createDistributable

# Build the Android APK (requires Android SDK)
./gradlew :app:assembleRelease
```

## Contributing & License

Issues and pull requests are welcome — see [`CONTRIBUTING.md`](CONTRIBUTING.md) and [`CLAUDE.md`](CLAUDE.md).

XTA originally grew out of [QuaX](https://github.com/Teskann/QuaX), [Quacker](https://github.com/TheHCJ/Quacker), and [Fritter](https://github.com/jonjomckay/fritter) (MIT notices in [`licenses/`](licenses)).

- XTA's source code is licensed under the **[MIT License](LICENSE)**.
- Optional offline TTS uses [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache-2.0) and ONNX Runtime (MIT), statically linked with [espeak-ng](https://github.com/espeak-ng/espeak-ng) (GPL-3.0-or-later) — downloaded separately on Android and bundled in Linux packages under GPL-3.0 terms.
