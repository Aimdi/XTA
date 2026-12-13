### Highlights

- **Gallery** keeps loading the next page while you swipe through full-screen media. Photos retain their original format, thumbnails can fall back to a smaller image, and failed photos and GIFs have a Retry button.
- **Feeds and conversations** keep previously loaded posts and replies visible when a refresh fails. Retry now picks up where “Show additional replies” stopped. Zen mode waits until you reveal replies before loading more.
- **Fewer duplicate requests** when you refresh a feed, profile, or post that’s already refreshing. XTA also avoids automatic retries after X refuses a request and respects rate-limit pauses.
- **Quieter Home** keeps temporary account lock details in Accounts and Diagnostics. Home still warns you if you need to sign in or all X reads are paused.

### Install

| Platform | File | Notes |
|---|---|---|
| **Android 8.0+** | `xta-native-<version>.apk` | Signed with the key in `certificate-fingerprints.txt`. |
| **Linux (x86_64)** | `xta-native-desktop-<version>-linux-x64.tar.gz` | Extract and run `bin/xta-native`. Install `libmpv2` / `libmpv1` (Debian/Ubuntu) or `mpv-libs` (Fedora) for inline video. |
| **Arch Linux** | `xta-native-<version>-1-x86_64.pkg.tar.zst` | `sudo pacman -U xta-native-*-x86_64.pkg.tar.zst` (or build from the attached `PKGBUILD`). |

`SHA256SUMS` lists checksums for every asset. Optional plugins install from **Settings → Plugin store**.
