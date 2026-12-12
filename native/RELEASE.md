### Highlights

- **X & rate-limit resilience:** Fixed intermittent generic "Something went wrong reading X" errors by retrying empty transient GraphQL server errors, rotating past broken sessions, and reading nested error codes; added smarter request pacing, feed caching/coalescing, and cleaner handling of temporary account locks and rate limits.
- **Reddit & plugins:** Fixed spurious loading errors on anonymous Reddit feeds, threads, pagination, and icon lookups; added `filter:media` support for Media Wall and Deck columns; improved multi-source caching, batching, and rate-limit isolation across plugins.
- **App icon & theme:** Restored the classic XTA orbital app icon across Android, Linux desktop, packaging, and system tray; redesigned the top-left network switcher and switcher sheet headers as flat outlined frames matching your corner setting with brand-colored marks.

### Install

| Platform | File | Notes |
|---|---|---|
| **Android 8.0+** | `xta-native-<version>.apk` | Signed with the key in `certificate-fingerprints.txt`. |
| **Linux (x86_64)** | `xta-native-desktop-<version>-linux-x64.tar.gz` | Extract and run `bin/xta-native`. Install `libmpv2` / `libmpv1` (Debian/Ubuntu) or `mpv-libs` (Fedora) for inline video. |
| **Arch Linux** | `xta-native-<version>-1-x86_64.pkg.tar.zst` | `sudo pacman -U xta-native-*-x86_64.pkg.tar.zst` (or build from the attached `PKGBUILD`). |

`SHA256SUMS` lists checksums for every asset. Optional plugins install from **Settings → Plugin store**.
