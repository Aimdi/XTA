### Highlights

- **Substack** now lets you open a publication’s unread posts from Library, search newsletters in the Inbox picker, and mark just the selected publication as read. Refreshes keep cached stories in place.
- **Highlights** in the Substack Library are searchable. Open a saved passage in the reader or share highlights as Markdown. Update Substack in **Settings → Plugin store** to get these changes.
- **Check now** in **Settings → General** looks for a new XTA release even if startup checks are off or you skipped that version.
- **Android updates** can now download inside XTA. XTA checks the APK’s size, SHA-256, package, version and signing certificates before offering **Install**. Android asks for confirmation. Install 1.0.35 the usual way to use this for future updates.
- **Obtainium** users can add XTA with the button in the [README](https://github.com/Aimdi/XTA#xta).

### Install

| Platform | File | Notes |
|---|---|---|
| **Android 8.0+** | `xta-native-<version>.apk` | Signed with the key in `certificate-fingerprints.txt`. |
| **Linux (x86_64)** | `xta-native-desktop-<version>-linux-x64.tar.gz` | Extract and run `bin/xta-native`. Install `libmpv2` / `libmpv1` (Debian/Ubuntu) or `mpv-libs` (Fedora) for inline video. |
| **Arch Linux** | `xta-native-<version>-1-x86_64.pkg.tar.zst` | `sudo pacman -U xta-native-*-x86_64.pkg.tar.zst` (or build from the attached `PKGBUILD`). |

`SHA256SUMS` lists checksums for every asset. Optional plugins install from **Settings → Plugin store**.
