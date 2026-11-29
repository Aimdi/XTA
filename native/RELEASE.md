**XTA Native is XTA now.** XTA is written again in Kotlin and Compose Multiplatform, for Android and the Linux desktop from the same screens, and it replaces the Flutter XTA, whose last release stays downloadable under its `aimdi` tag. It reads X and the other networks as XTA did. Nothing is posted, liked or followed on any network: follows, likes, saves and notes stay on your device.

**New in 1.0.26: calmer X account toggles, separate locked notices, one-tap health retry and clean re-sign-in.** **X accounts**: toggling accounts off or back on in Settings → Accounts now debounces For you reloads (600 ms) so rapid changes send one batch instead of a burst of HomeTimeline requests; temporary X locks (`326`) now show their own Home notice instead of claiming the account is signed out; Settings → Accounts updates account health live, surfaces accounts waiting to recheck, and adds a one-tap Retry button to clear a stale or false lock/sign-in flag without removing the account; re-signing in replaces an existing handle in place even when `ct0` rotates, clears its health state, and preserves its hidden-from-feeds setting. **In 1.0.25:** Threads parser fixes for music/poll/text-only posts, mobile host & topic URL parsing, outbound link unwrapping & tracking-param stripping, full cache clearing, For you content filters, and selectable bios. **In 1.0.24:** Threads song preview progress bar & duration badge, searchable/collapsible Settings → Accounts with Add account, Copy handles & Clear cached data, Quotes mutes + content chips, Not-followed people filter, and richer Quote cards with clickable authors, topics and music. **In 1.0.23:** Home feed sorting (Recent / Most liked / Most discussed), one-tap active filter chips, searchable Liked tab, Following sheet search + Topics management, Retry all failed accounts, Most liked reply sort + live reply search, Article stats + Markdown copy, profile mute/handle copy, carousel `1 / N` counters, backup for Topics & profile notes, and keyboard shortcuts across Profiles and Conversations. **In 1.0.22:** Threads per-account post caps, expiring muted words (`24h`/`7d`/`30d`), follow import from Threads, Copy-as-cURL session paste, Article translation, song lyrics & YouTube Music fallback, persisted guest cooldowns and rolling budget counters. **In 1.0.21:** calmer X account rotation across healthy accounts, separate 226/326/344 handling, per-account feed hiding (hide X accounts from Following & For you while keeping full request quota), and shared polite-HTTP rate-limit guards across every plugin. **In 1.0.20:** faster starts, smoother scrolling, and Pixiv on the desktop. **In 1.0.19:** steadier X and Reddit loading, safer account rotation, and Add to Deck. **In 1.0.18:** unread counts outside the window, windows that come back, Ctrl+P, mute everywhere, Markdown export and post drags, more Deck columns, history, automatic backups and safer files. **In 1.0.17:** a sidebar beside every screen, Settings in two panes, faster starts, calmer copy and motion, the tray, high contrast and diagnostics. **In 1.0.16:** keys for the post under j/k, posts in their own windows, forward, Tab focus, find in page, links dragged out, right-click and tooltips in every plugin, a proxy, the interface size and a log file. **In 1.0.15:** wide windows with a sidebar and timelines side by side, reading keys, mouse and media keys, and Linux integration (links to the running app, MPRIS, tray, notifications).

### Installing

- **Android 8.0 or newer:** install `xta-native-….apk`. It installs as its own app, `com.aimdi.xtanative`, **next to the Flutter XTA** (`com.aimdi.xta`), and shares nothing with it: the old app and its data are untouched until you remove them.
- **Any Linux on x86_64:** unpack `xta-native-desktop-…-linux-x64.tar.gz` and run `bin/xta-native`. It brings its own Java runtime.
- **Arch Linux:** `sudo pacman -U xta-native-…-x86_64.pkg.tar.zst` puts it in your application menu; the `PKGBUILD` beside it builds the same package.

`SHA256SUMS` lists every file's checksum. The APK and the plugins are signed with XTA's release key (`certificate-fingerprints.txt` in the repository).

### Moving over from the Flutter XTA

1. In the old XTA, open **Settings → Data → Export**, switch on **"Export accounts?"**, and export.
2. In XTA Native, choose that file on the first screen (later, **Settings → Data → Import**).

Your X accounts, the accounts you follow, your groups, saved posts, notes, read positions and settings come with it. A network's follows wait for its plugin and arrive when you add it from **Settings → Plugin store**. An export from XTA Native can be read back by the old XTA too. Once everything is there, you can uninstall the old app.

Without a backup, sign in to X from the first screen or **Settings → Accounts → +**: X's own sign-in page on Android, the cookie form on Linux.

### What is in it

- Home: the bottom bar with the pages you pick; Following, X, your groups and the networks you pin, turned by a sideways drag or picked in Home’s sheet; Posts or Media, the order and filters; posts linking one article stacked, reposts in runs, opening where you left off; a group's Media and its Discover across every network with Rank with AI; a deck of columns on the desktop
- Posts: threads, quotes, polls, link cards, Community Notes, translation and reading aloud; likes and bookmarks kept on the device; the share sheet (the post as a picture too); pictures with their descriptions; videos in place, full screen and, on Android, picture in picture; the media viewer with zoom
- Profiles with their tabs and filters, notes on accounts, Subscribe and one group sheet everywhere, Unsubscribe with undo
- Search with its tabs and advanced search; Discover with trends; communities, lists and antennas
- Saved posts with folders, likes on this device, notes, the archive, the offline collection and downloads
- Reading aloud with the system's voices or voices downloaded to the device (Settings › Read aloud); on Android the voice engine downloads with the first voice, from this release, and the notification and lock screen carry the controls
- Signing in to X in the app; clear screens when a read fails, with Add account and the wait for X's rate limit; Diagnostics with the recent reads and each account's health
- Every section of XTA's settings, backup export and import, WebDAV sync, themes with True Black, and 29 languages; a check for a newer release once a launch
- Links open in the app's own browser on Android, or the browser you pick; x.com and the networks' links open in the app, and so do t.co, fxtwitter, vxtwitter and fixupx links

### The other networks

Every network but X is a plugin you add from **Settings → Plugin store**, and remove there just as easily: **Bluesky, Mastodon, Threads, Instagram, Reddit, Hacker News, Pixiv, Substack, Booru, RSS, the web sources and Stocks**, and **EhViewer and TikTok** once **Show private plugins** is on, in the store's menu. **Karakeep and Deepmarks** add "Save to …" to a post's sheets and **Immich** uploads a Saved folder, to your own servers. Reddit, Bluesky, Mastodon, Threads, Booru, RSS and the web sources join Home's timelines and the groups; Instagram, TikTok, Hacker News, Pixiv and Substack the groups; their posts are saved, noted and downloaded through the app. Once you sign in with Pixiv, its bookmarks, follows and watchlist changes go to your Pixiv account, as in XTA.

**Threads** has its own For you feed and sharp pictures; conversations with their replies nested and more loading as you scroll; profiles that keep loading, with the exact follower count, the verified badge, bio links and a Reposts tab; People and Topics search; spoilers, polls, labels and Threads' own media warnings; muted words; Home that reopens where you stopped, reads many followed accounts without one slow account holding up the rest, and names any account it could not read and why. On Android you can sign in on threads.com itself; a Retry waits out Threads' rate limit instead of inviting a ban.

### On Linux

The app keeps its data in `~/.local/share/xta-native`, a folder only you can open. Videos, GIFs, podcasts and offline videos play in the app through mpv's library: the Arch package installs `mpv`; with the tarball, install your system's (`libmpv2` on Debian and Ubuntu, `libmpv1` on Ubuntu 22.04, `mpv-libs` on Fedora). Without it, videos open in your system player. Downloaded voices read aloud here too: the tarball and the package carry the voice engine. Only one copy runs at a time, and the window remembers its size.

### Privacy

Your sessions stay on the phone, in storage Android neither backs up nor moves to a new phone. There are no trackers or analytics; the app contacts only the networks you read, GitHub for plugins and updates, and the services you set up yourself (AI, Karakeep, Deepmarks, Immich, WebDAV).
