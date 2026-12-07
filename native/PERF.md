# Smaller and faster: the record

What XTA Native weighs and how fast it starts on Android, measured the same
way each time, with what was tried and what it did. Each round reads this
file first, changes one thing, and writes its row.

## How it is measured

CI ("XTA", `.github/workflows/native-prototype.yml`) measures every push:

- **build › Size** runs `tool/apk_report.sh` on the signed release APK: its
  bytes by kind, and the code by package (`apkanalyzer`, names read back
  through R8's mapping). The whole report is the run's `apk-report`
  artifact; the top of it is in the job's log and summary.
- **screens › Start, memory and size** runs `tool/compare.sh` on the
  emulator: first Android's own Settings started cold five times, a
  reference for that runner's speed (a start of the app is read as a ratio
  to it); then the median of five cold starts as installed, the same after
  Android has compiled the app (`speed-profile`), and memory once the first
  screen is up, in total (PSS) and by where it is (Java heap, native heap,
  code, graphics). The app's own marks of each cold start (`StartMarks`,
  milliseconds after its process began) are copied from the log. Last, the
  start with every method compiled (`speed`), the most compiling can give.

The emulator is slower than a phone and its numbers move a few percent from
run to run: a change smaller than about 3% in start time or memory is noise
until a second run agrees. APK bytes are exact.

## Measurements

The rows down to run 253 were measured before this work was ported onto 1.0.29: their commits are the old branch's, on the 1.0.16 app. Run 302 is the baseline on the current app, which is 460 commits larger; compare later rounds with it, not with the rows above it.

| Run | Commit | What changed | APK bytes | Cold start | Compiled start | Memory (PSS) |
|---|---|---|---|---|---|---|
| 230 | `e76d1efc` | Baseline | 12,067,121 | 749 ms | 708 ms | 125,108 kB |
| 235 | `c3257f66` | No Kotlin metadata; libraries' strings in 29 languages | 10,411,798 (−13.7%) | 759 ms | 702 ms | 125,358 kB |
| 236 | `ca644027` | No parameter null checks; no compiler-only files | 10,288,232 (−14.7%) | 798 ms | 779 ms | 119,770 kB |
| 237 | `7ba79455` | The string tables packed | 10,140,776 (−16.0%) | 798 ms | 752 ms | 117,511 kB |
| 238 | `28ab943b` | Kept videos in the app's own player | 9,955,126 (−17.5%) | 974 ms | 858 ms | 118,338 kB |
| 240 | `09bc6fc9` | Measurement only (the same app as 238) | 9,955,126 | 630 ms | 643 ms | 118,434 kB |
| 241 | `a88b50e1` | Measurement only | 9,955,126 | 611 ms (2.14 × Settings' 285) | 529 ms | not comparable (read after a full compile) |
| 249 | `5484bb87` | Measurement only | 9,955,126 | 931 ms (2.00 × Settings' 465) | 854 ms | 116,944 kB |
| 250 | `0dc8e15c` | The account menu made when its drawer first opens | 9,955,126 | 917 ms (2.12 × Settings' 433) | 875 ms | 113,779 kB |
| 251 | `2ce906fa` | Measurement only | 9,955,126 | 568 ms (1.64 × Settings' 346) | 580 ms | 114,985 kB |
| 253 | `c27f11d7` | Measurement only | 9,955,126 | 815 ms (2.24 × Settings' 364) | — | — |
| 302 | `ae3be8d3` | Ported onto 1.0.29: the new baseline | 10,582,390 | 834 ms (2.00 × Settings' 416) | 690 ms | 121,797 kB |

At the baseline the two dex files are 9,383,959 bytes packed (78% of the
APK) and the resource table 659,364.

Run 235 by kind, packed: code 8,187,687 · the screens' strings and pictures
(Compose resources, 630 files) 1,323,054 · resource table 223,848 · other
165,356 · Android resources 81,372 · native code 63,108 · META-INF 20,120 ·
Kotlin builtins 11,134.

Run 235's memory after start, PSS: code 60,332 kB (the app's own dex and
compiled code mapped in: nearly half of the total, so less code is also less
memory) · native heap 32,564 · private other 20,304 · system 6,771 · Java
heap 6,192 · graphics 0 on the emulator.

## The owner's decision: what the kept libraries weigh

Run 253 built the same app a second time, for measuring only, with the
libraries the plugin contract keeps whole (Kotlin, kotlinx, Compose,
lifecycle, navigation, OkHttp, okio, jsoup, Coil) kept only as far as the
app itself uses them:

| | APK | code (dex), packed |
|---|---|---|
| As released (libraries kept whole) | 9,955,126 bytes | 7,884,325 |
| Libraries kept as far as the app uses them | 7,006,002 bytes | 4,972,823 |

So that part of the contract costs 2,949,124 bytes, 30% of the APK. A
build like the second is not shippable as it is: an installed plugin
calling a library method the app does not use would fail. What would make
it shippable is the owner's to choose, not a round's:

- keep, of the libraries, what the app uses **and** what any published
  plugin references (a list a tool can make from the plugins' own classes,
  as `tool/plugin_abi.py` reads them), raising `OLDEST_PLUGIN_API` so that
  only plugins built against that list load; a plugin needing more of a
  library then needs a newer app, as one needing more of the plugin API
  does today; or
- leave the contract as it is, and the APK near ten megabytes.

`-PkeepRules=<file>` on `:app:assembleRelease` builds with other rules than
the app's, to measure such a list before deciding.

## What holds the size up

The plugin contract (CLAUDE.md, `app/proguard-rules.pro`): installed plugins
are compiled against the app's modules and its libraries and call them by
name, so every public class and member of `com.aimdi.xtanative.{core,store,
services,ui,data}`, Kotlin, kotlinx, Compose, lifecycle, navigation, OkHttp,
okio, jsoup and Coil is kept whole. R8 can still shrink what is private or
internal, and everything in libraries outside that list (Media3, Commons
Compress, xz). Narrowing the kept list is the owner's decision, not a
round's.

## Tried

- **No Kotlin metadata** (`!kotlin.Metadata` in the kept list): R8 drops the
  annotation from every class. Run 235: the dex went from 9,383,959 to
  8,187,687 bytes packed (−1,196,272). Plugins still install and load on the
  emulator; start and memory did not move beyond noise.
- **The libraries' strings in the app's 29 languages only**
  (`resourceConfigurations`): the resource table went from 659,364 to
  223,848 bytes (−435,516).

- **No parameter null checks** (`-assumenosideeffects` on Kotlin's
  `Intrinsics.check…Parameter/ExpressionValue/ReturnedValue/Field`): run 236,
  the dex 8,187,687 → 8,078,494 bytes packed (−109,193); code in memory
  60,332 → 56,376 kB.
- **No compiler-only files in the APK** (Kotlin's module and builtin tables,
  the coroutines' debug probe, version stamps): run 236, about 14 kB.
- Run 236's starts read slower (798 and 779 ms against 759 and 702) with one
  launch of 1,011 ms among them; nothing in the round adds work at start, so
  this is taken for the emulator's noise until a later run says otherwise.
- **The string tables packed** (`gradle/pack-resources.gradle.kts`,
  `ui/common/PackedResources.kt`): run 236's report showed
  `ui.generated.resources` alone at 2,188,441 bytes of dex, the tables
  Compose's generator writes as code (40,561 objects built for 1,353
  strings in 30 folders). Each table is now one packed line. Run 237: that
  package is 217,483 bytes of dex (−1,970,958), the dex packed 8,078,494 →
  7,938,410 (the old tables were repetitive and packed well, so the APK
  gains 147 kB while the code the phone maps in loses 1.6 MB: code in
  memory 56,376 → 53,924 kB). 1,491 tables packed, none left; every screen
  of the emulator's pass still found its words.
- Run 237's desktop job failed at "Videos play in the app": the podcast
  player stood at 0 ms on a runner whose sound output would not open
  (PipeWire, ALSA and JACK all refusing). The video itself played to its
  end; nothing of the round touches the desktop's players. Taken for the
  runner's, to be confirmed by the next run.
- **Kept videos in the app's own player**
  (`ui/offline/OfflineVideo.android.kt`), not Media3's `PlayerView`: run
  238, `androidx.recyclerview` and `androidx.media3.ui` are gone from the
  dex (−97 kB of it), the Android resources 81,372 → 19,677 bytes and the
  resource table 223,020 → 165,256: 186 kB of APK. The desktop job passed
  again, so run 237's podcast failure was the runner's.
- **The starts were the runners'.** Run 240 is the same app as run 238 and
  starts in 630 ms where 238 took 974; Android's own Settings, started the
  same way, took 368 ms there (the app is 1.71 times it). Read every later
  start as that ratio.
- **Where a start goes** (run 240, `StartMarks`, four launches after the
  first): the application is made by 12 ms, the graph by 17, the activity
  is in `onCreate` by 22 and has read the settings by 25; the first frame
  is drawn at 506 to 580 ms. So nothing before `setContent` is worth
  moving: the half second is the first composition, layout and draw. A
  start compiled by its profile (`speed-profile`) is no faster than one as
  installed (643 against 630), which asks whether a profile is applied at
  all; the next run compiles everything (`speed`) to see what compiled code
  can give, and marks the end of the first composition.
- **What compiled code gives** (run 241; Settings 285 ms): as installed
  611 ms, compiled by its profile 529, with every method compiled 532. So
  the profile already has all that compiling ahead can give, about 13%,
  and a fuller profile would add nothing. (That run read the memory after
  the full compile, 130 MB with 73 of code: not the app's, the
  measurement's; the comparison now reads memory first.)
- **The first composition is the placeholder** (run 241): `composed` is
  marked at 65 ms, because the root shows only the theme's background until
  the session is read; the screens themselves are composed, laid out and
  drawn inside the first frame, which ends at about 500 ms. The next run
  marks the root past its wait, Home, the first post and the frame's
  beginning (`ui/StartSteps.kt`), to see which of them the 435 ms is.
- **The first frame is Home being laid out** (run 249, a slow runner:
  Settings 465 ms, the app 931, twice it; all compiled 813). The frame
  begins at about 50 ms, the root is past its wait at 71, Home begins at 87
  and the composition is over at 96; the frame ends at about 850 ms, with
  no post composed in it. Home's shell stands in a `BoxWithConstraints`, so
  everything under it is composed while the frame is measured, after the
  composition's own end: the three quarters of a second are Home's shell,
  its bars, its page and the drawer.
- **The account menu made only once the drawer is asked to open**
  (`DrawerMenu`, `HomeScreen.kt`): the closed drawer's whole menu was composed
  and measured in that first frame. Run 250: the start did not move (2.12
  times Settings against 2.00, within the runs' spread), memory 113.8 MB
  from 116.9. The menu was not where the time is.
- **Nor is Home's composition** (run 250): the shell begins at 101 ms, its
  body at 105, the bottom bar at 110, the page at 118, the feed page at
  120, the group feed at 152 and its skeleton at 154; the frame ends at
  about 850. All of Home is composing within 100 ms, and 700 ms pass after
  the skeleton begins with nothing marked: either the skeleton's rows, the
  frame's layout, or its drawing (the emulator draws in software). The
  next run marks the skeleton's end, the end of layout and the start of
  drawing.
- **The start is the emulator drawing its first frame** (run 251; Settings
  346 ms, the app 568, 1.64 times it). Of a cold start the app's own part
  is small and now known step by step: the application at 11 ms, the
  activity at 26, the first frame beginning at 31, Home composing from 56,
  its skeleton composed at 99, everything measured and laid out at 122,
  drawing begun at 124. The frame then ends at about 500 ms: some 375 ms
  in which the emulator, which draws in software, sets up and draws that
  first frame, as it does for Android's own Settings. With every method
  compiled the layout ends at 105 ms instead of 122 and the frame ends
  where it did. So about 100 ms of a start is the app's, and nothing in it
  is worth a round; on a phone, which draws on its GPU, the second part is
  short. The start is left here.
- Run 251's desktop job failed again where the podcast player is checked
  (also run 237; five runs between passed): the file was open, 4,000 ms
  long, and stood at 0 ms not playing. Twice in seven runs is not the
  runner's sound alone any more. The check now writes down how long it
  waited and what mpv says of itself (pause, idle, end of file, the sound
  output), to tell a player that never started from one that was slow.
- **What the kept libraries weigh**: measured in run 253, see "The owner's
  decision" above. The measuring step is out of CI again.
- Run 253's podcast check passed (1,585 ms in), so its new lines said
  nothing yet; they stay for the next time it does not.
- Before that was known: **the starts could not be read.** Installed and compiled, run by run:
  749/708, 759/702, 798/779, 798/752, 974/858 ms. Nothing in rounds 2 to 4
  adds work before the first frame, and run 238's five launches agree with
  each other (925 to 1,048), which is what a slower runner looks like, not a
  slower app; but five runs rising is not proof either way. From the next
  run the comparison starts Android's own Settings cold the same way, as a
  reference for how fast that runner's emulator is, and the app writes down
  where its start went (`StartMarks`: application, graph made, application
  ready, activity, settings read, first frame).

## Next

The rounds a round can decide are done: what is left of the size is the
kept libraries above (the owner's), the app's own screens (3.9 MB of dex,
kept by the same contract's `ui.**`) and the screens' strings (1.3 MB
packed, in the generator's own format). Of the memory after start, about
115 MB, 54 is code mapped in, 31 native heap, 20 private other; less code
is the way to less of the first. The start is the emulator's first draw.

A round worth opening again: when the owner decides on the kept libraries;
when a run's `dex-top.txt` shows a package grown; when the podcast check
fails with its new lines.

## What runs before the first frame (an audit, not yet measured on a device)

A reading of both starts, step by step, for work done on the thread that
draws before its first frame. Nearly all of it was already off that thread
or made on first use; three things moved, none of them measured yet (the
next run's `StartMarks` and the desktop's own starts will say whether any
of it shows).

Android, `XtaNativeApp.onCreate`: the watchdog thread; `AppGraph` (some forty
stores and caches that read nothing until asked, the OkHttp clients, which
derive from `AppProxy.client` and share its TLS set-up, the X client whose
health, rate-limit and signer files are read lazily); `AppPlugins` (nothing
read: what is installed is read and loaded, and verified first, on
`Dispatchers.Default` from `start()`); `graph.start()` (one look for the
last crash, the crash handler installed, everything else launched: session,
settings, published repairs, backups, WebDAV, endpoints); the download
notifications' collector. `MainActivity.onCreate`: the settings read
(`runBlocking`, joined to the read `graph.start()` began) for the app lock,
which also puts the theme and text size in place for the first composition;
the refresh rate asked in `onResume`; the launcher's shortcuts after the
first frame. First composition: `XtaTheme` (settings already in memory, no
bundled fonts), the frames around the screens, the root's wait for the
session, Home.

The desktop, `main`: one instance claimed, the log, the links handed in,
the tray, MPRIS and notification objects (their D-Bus connections are made
on threads of their own, when first needed), the colour scheme asked on a
thread, the window's files and the screens' work areas (the AWT toolkit
starts there); the app made and started on `app-start` (the same graph,
the proxy from the settings before any request, a first start's interface
size, the early read of Home's posts), while the main window is made; its
screens are composed once the app is there.

Moved:

- **The desktop's app starts before the tray, the window's files and the
  toolkit**, not after them (`desktop/Main.kt`): `app-start` now runs while
  this thread sets those up, so the window waits less for it when it is the
  longer of the two. The colour scheme's question goes first, so it keeps
  its lead on the first composition ("System" still opens in the desktop's
  dark or light), and the image loader is named before anything of the app
  runs. Nothing the app's start reads is set up by what now runs beside it.
- **Android's media session is made on first use** (`FrameworkAudioSessions`):
  the reading-aloud bar around the screens made it, a call to the system,
  in the first composition, though nothing plays then. It is now made on
  the main thread the first time something plays or a control reaches it,
  as every use of it already ran there.
- **The watchdog's last record is deleted on its own thread**, not in
  `Application.onCreate`.

Left, and why:

- The settings read before `setContent`: the lock and the theme need it;
  the first frame would otherwise show the default look.
- The root's wait for the session: a few milliseconds, behind the theme's
  background, and the screens need it.
- The crash handler and the last-crash look in `graph.start()`: the handler
  must be in before anything can crash, and the look (one `stat` when there
  was none) before the handler can write a new one.
- The voice shim's `System.loadLibrary` in the first composition
  (`AndroidSpeech.synthesis`, read by `SpeechParts`' constructor): a few
  kilobytes; making it lazy means making the reading-aloud parts lazy.
- The desktop's `runBlocking` settings read on `app-start`
  (`DesktopProxy.follow`): no request may leave before the proxy is known.
- A first desktop start's interface size (`DesktopScale`, possibly
  `xrdb -query`): the window would otherwise open at the wrong size.
- The launcher's shortcuts (`IconShortcuts.publish`, a call to the system)
  run on the main thread just after the first frame: a candidate for a
  background thread if the frames after the first show it.

## The desktop's start, measured

The Linux app's cold start to its first frame, no longer only read. CI does
not measure it; a round that does writes its row here.

**How.** `xta-native --verbose` logs two lines (`desktop/StartMarks.kt`), in
milliseconds after Java began: `XTA Native: start: main …, instance …, log
…, app thread …, window files …, application …, graph …, proxy …, interface
size …, graph started …, app started …, app awaited …, window …`, the
screens' own `StartSteps` (root, home, …, skeleton composed), `drawn …,
first frame …`; then `XTA Native: start posts: first post …, posts drawn
…`. Since `301b7d80f` `window` is the main window's content first
composed and `app awaited` the moment that content has the app (before,
the other way round: the app awaited, then the window made). Each start
had a fresh `XDG_*` home, ran against `:mock-x` under Xvfb (1280×960,
`SKIKO_RENDER_API=SOFTWARE`), and was ended once Home's posts
were drawn. The app was built without Gradle (kotlinc and uicheck's
classes, a stub plugin certificate, the real Compose resources of the
default language), jarred as the distribution's `lib/app`, and started
with its JVM options, two ways: with no class-data archive, as a first
start is, and with the AppCDS archive `bin/xta-native-launch` makes after
it (dumped the same way: the class list of one start up to Home's posts,
then `-Xshare:dump`). Each set was one warm-up of each build, then rounds
of one start of each in turn; the numbers are medians, and the paired
difference is the median of the rounds' own differences. The machine was
shared: 4 vCPUs, OpenJDK 21 (the app ships 17), a load of 4 to 9 from
other sessions. Nice alone did not hold that off (starts moved by ±2 s);
the session's scheduling group at nice −15 (`/proc/self/autogroup`) did,
to about ±150 ms.

| Date | Commit | What changed | First frame, no archive | First frame, archive | Posts drawn, no archive / archive |
|---|---|---|---|---|---|
| 2026-12-06 | `390f1d7b8` + marks | Baseline | 2,610 ms (n=15) | 1,212 ms (n=29) | 3,245 / 1,670 ms |
| 2026-12-06 | `78e365749` | The TLS set-up begun first, on a thread of its own | 2,403 ms (paired −125, 10/15 quicker) | 1,183 ms (paired −18, 16/29: noise) | 3,042 / 1,648 ms |
| 2026-12-06 | `301b7d80f` | The main window made while the app starts (against `1e676b1ec`, measured beside it) | 2,484 ms; `1e676b1ec` 2,500 (paired −84, 24/40 quicker: not clear of the noise) | 1,007 ms; `1e676b1ec` 1,084 (paired −55, 38/60; the median's 95% interval −98 to −8) | 3,177 / 1,543 ms; `1e676b1ec` 3,170 / 1,541 |

**Where the time goes** (the baseline with the archive, medians): `main`
began 140 ms after Java; the instance claimed by 160, the log by 205, the
app-start thread started at 212; the main thread then drew the tray's
pixmaps, read the window's files and the screens' work areas, and called
`application` at 320. The app was ready at 435 (the graph made at 385):
the window's first composition waited about 100 ms of it. The window (the
AWT frame and its Skia layer) was made by 625, the root composed at 700,
Home at 780, the skeleton at 1,040, the frame drawn at 1,170 and shown at
1,210. Without the archive each step takes about twice as long: the app
ready at 780, the window at 1,300, the first frame at 2,610.

- **Processor time, not one thread's wait, bounds the start here.** By a
  first frame of 1.2 s with the archive the process had used 2.4 s of
  processor time, 4.8 s by 2.6 s without it. Read from `/proc` at the
  first frame (archive): the C2 compiler about 950 ms, C1 about 500, the
  toolkit thread 650, main 200–270, the coroutine threads 60–90, GC
  nothing. On this machine work moved from one thread to another is only
  as fast as a free core; only work taken away shortens the start for
  certain.
- **The app-start thread** (120 ms of processor time with the archive, 310
  without): `AppProxy`'s initialization, OkHttp's TLS set-up (the system's
  trust store read, the SSL context made), was 40–60% of its samples, all
  of it inside the window's wait. The rest: `AppGraph`'s constructor (the X
  client, the plugins' holder), the proxy's settings read, the interface
  size.
- **The toolkit thread** has no single hot spot: the window made (`pack`,
  `addNotify`, 60–90 ms), skiko's library loaded (10–20 ms), Skia's
  typeface lookup (about 10 ms), then composition spread over many
  composables (in a wide window, the account menu beside Home is shown
  and composed, as it must be).
- **Classes.** Without the archive, 10,691 classes are loaded by the first
  frame (12,230 by the posts): 677 of `java.lang.invoke`, about 566 hidden
  classes the Kotlin lambdas' `invokedynamic` spins at run time, 60 of
  `sun.security.ssl`, 51 of Java2D's Marlin (the tray's pixmaps only).
- JFR's `jdk.ExecutionSample` saw only 72 samples in a whole start: a
  thread loading or linking classes is in the VM and is not sampled. A
  wall-clock sampler (every thread's stack every 2 ms from a Java agent)
  read the threads instead.

**Tried** (all against the same baseline, the same way, but the last,
measured against the build before it):

- **Kept: the TLS set-up begun first** (`desktop/Main.kt`): `AppProxy.client`
  made on a thread of its own at the top of `main`, before the instance is
  claimed, about 100 ms before the app-start thread needs it. Without the
  archive: the app ready 81 ms sooner (paired, 13 of 15 rounds), the window
  133 ms, the first frame 125 ms (10 of 15). With the archive: the app ready
  36 ms sooner (20 of 29), the first frame −18 ms, within noise. Processor
  time is the same: the work moved, so a busy machine gains less. A second
  start, which only raises the first, does the set-up for nothing on a
  daemon thread before it ends.
- Dropped: the same thread started where the app-start thread starts
  (after the log). The app-start thread reached `AppProxy` 30 ms later and
  waited on the same class initialization: paired +34 ms without the
  archive, +64 with it.
- Dropped: the window's name, the tray's words and the app's icon made
  before the first composition waits for the app, not after: −75 ms
  without the archive, +13 with it; neither clear of the noise.
- Dropped: the tray's twelve pixmaps drawn when a tray first asks for them
  (on the bus's thread; never where there is no tray), on top of the kept
  change: +86 ms without the archive (2 of 8 rounds quicker), −14 with it.
  The main thread is not what the window waits for, and its processor time
  fell by only 10–25 ms.
- **Kept: the main window made while the app starts** (`301b7d80f`,
  `desktop/Main.kt`). The application's first composition no longer waits
  for the app: it makes the main window (the AWT frame, the Skia layer, its
  title, icon, size and place) at once, and the window's content reads the
  app as it is composed, so an app that started while the window was made
  shows its screens in that same composition; one that is later shows
  `StartingBackground` (the background `XtaTheme` gives before the settings
  are read: the default look, in the desktop's dark or light; no words)
  until it is there. What needs the app (the media controls' words, the
  windows kept from the last quit, `--minimized`'s decision, windows of
  their own) still comes with it, and a failed start still fails from the
  application's composition. Measured beside `1e676b1ec` (the same UI
  classes, each build with its own archive): 60 paired rounds with the
  archive and 40 without, half of them each build first, a load of 2.4 to
  8.7. With the archive the window's content was composed 47 ms sooner
  (paired, 45 of 60), the first frame 55 ms (38 of 60; Wilcoxon p = 0.02,
  the median's 95% interval −98 to −8 ms); without it the window 79 ms
  sooner (29 of 40), the first frame 84 ms (24 of 40, p = 0.11: the same
  way, not clear of the noise). Home's posts were drawn no sooner (+11 / −53
  ms, p = 0.34). The gain is far from the 190 / 520 ms the window took to
  make: in these starts the app was ready only about 95 ms (archive) or 245
  ms (none) after `application` was called, which bounds it, and the window
  took about 60 / 220 ms longer to make beside the app's start (the app's
  start 25 ms longer with the archive, no longer without), as processor time
  bounds the start here. The blank never showed in these starts (the app was
  always there before the window's content was composed); with the app's
  start held back 4 s it showed white on a light desktop and black on a dark
  one (`GTK_THEME`), then the screens. Checked under Xvfb as well: a second
  start hands over and ends (exit 0), the window opens where `window.ini`
  put it, a window kept in `windows.ini` opens beside it, `--minimized`
  without a tray opens the window after the tray's wait as before, and the
  window's close (a window manager's `WM_DELETE_WINDOW`) quits with exit 0,
  `window.ini` holding the window's place.

**Next**, for a round that wants the first frame sooner:

- Take processor work away rather than move it. The compilers are the
  largest share; a round could weigh the Kotlin compiler's
  `-Xlambdas=class` for `:ui` (no lambda classes spun at run time), or
  lighter tiered-compilation settings in the launcher, against scrolling.
- The application's first composition before the window (`appName`, the
  tray's words, read from the string tables on the main thread) and the
  window's making itself (`pack`, `addNotify`, skiko's library): now that
  they no longer wait for the app, each millisecond taken from them is
  one the first frame gains whenever the window is the longer of the two.
- Measure on an idle machine with the GPU's rendering, where moved work
  runs on free cores: the kept change should gain more there.

## After the start: redrawing and long sessions (audits, not measured)

Two readings of what the app does once it is up, rather than at its start.
Neither is in CI's numbers, which stop at the first screen; a round that
measures scrolling or an hour's memory writes its row here.

**Redrawing feed cards** (`6e745920c`). Each minute's tick recomposed every
plugin card and wall card whole, a poll's fill recomposed its bars every
frame of 840 ms, polls made a `NumberFormat` per bar, a desktop resize
recomposed every single picture, and any setting's write redrew every tile.
The time is now read in a line of its own, the fill and the window's height
as the part is measured, formatters once per language, each setting on its
own, and `java.time.Instant` is named stable (`ui/compose-stability.conf`).
`SCREENS.md` ("Cards that redraw little") has the rules for new cards.

**Long sessions letting go** (`098a62bac`, `9a3c68559`, `7f633da71`). What a
session only ever added to: every plugin search made in Discover (its
results, readers and coroutines, in Home's view model store), the Deck's
removed search, profile, antenna and saved-folder columns (each a whole
feed), the plugins' HTTP guard's gate and rest per host, the store's
`StoreFile` per name ever asked and the staging sweep's paths, and an
unfollowed account's Following list (in memory and on disk for 30 days).
Now: `KeptModelOwners` keeps Discover's last six searches and each Deck
column's own store until it leaves (`SCREENS.md`, "Screens inside the Deck's
detail"), the guard forgets idle hosts past 256, `StoreDir` holds its files
weakly, and `FollowsUpkeep` forgets an unfollowed account's lists.

## Not done, and why

- Narrowing the plugin contract's kept list: see above.

## Pictures: what is fetched and decoded (an audit, not yet measured on a device)

A reading of how both apps load pictures (Coil 3.2, `appImageLoader` in
`ui/XtaNativeContent.kt`), for memory and for bytes over the network. Not in
CI's numbers, which stop at the first screen; a round that measures a
scrolled grid's bytes or the viewer's opening writes its row here.

Found sound, and left:

- **One loader**, on `AppProxy`'s client with no HTTP cache of its own (so
  no picture is cached twice), twelve at once per host.
- **Memory cache**: Coil's default, a share of the app's heap on Android;
  on the desktop 15% of the 512 MB Coil assumes on any JVM, about 77 MB of
  decoded pictures. **Disk cache**: Coil's limits (2% of the disk, 10 to
  250 MB), in the app's cache on Android and `$XDG_CACHE_HOME/xta-native/images`
  on the desktop, and pictures older than 30 days go at each launch
  (`ImageCacheAge`). Nothing else keeps pictures: the chrome's avatar is one
  file, and saved media are the reader's own.
- **Decoded at their box's size**: every `AsyncImage` is in a bounded box
  (a fixed size, a sized or aspect-ratio parent, or a bounded width with
  `FillWidth`), and Compose's `AsyncImage` asks Coil for that box in pixels,
  inexactly (never enlarged); the desktop's own decoder shrinks to the same
  box, refuses pictures past 64 megapixels and decodes two at once. Hardware
  bitmaps on Android (Coil's default). The viewer decodes at the screen's
  size and reads a larger one (2560 pixels) only once zoomed in.
- **Memory keys**: no request has transformations, so a picture's key is its
  address alone: a larger decode replaces a smaller one, and a tile reuses a
  larger one already held. Nothing is evicted for being asked at two sizes.
- **Animated pictures**: no animated decoder is installed, so a GIF or an
  animated WebP decodes its first frame at the box's size; X's GIFs are
  MP4s; Pixiv's ugoira frames keep their own 48 MB budget.
- **Sizes asked of the networks**: feed photos at the image-quality
  setting's X size (`name=`), capped while data is saved; avatars `_200x200`
  for 32–80 dp and `_normal` for 18–20 dp, `_400x400` in the viewer;
  banners `1080x360`; Mastodon tiles its `preview_url`, the viewer the
  original.

Changed:

- **The media grids' tiles ask for the size they show**
  (`media/PhotoFit.kt`, `GridTile`): every tile of a profile's or a search's
  media grid asked X for `medium` (up to 1200 pixels), whatever its size and
  even while data was saved. A tile now asks for the smallest size that
  still covers it pixel for pixel, from the window's width over the grid's
  columns (never smaller than the tile is) and the photo's shape, no more
  than `medium`, and `small` at most while data is saved. Three columns on a
  1080-pixel phone: tiles of 360 pixels, so `small` (680 × 510 for a 4:3
  photo, 0.35 megapixels) in place of `medium` (1200 × 900, 1.08): about a
  third of the pixels and, by X's usual JPEGs, of the bytes (some 50–80 kB a
  tile for 150–250). One column, a wide window, or a panorama cropped into a
  square still asks for `medium`. What is decoded is the same, the tile's size.
- **The viewer shows what a tile left in memory while its own size loads**
  (`rememberPicture(url, held)` in `common/Pictures.kt`, `ZoomablePhoto`):
  opened from a feed, the photo's own address is in memory at the tile's
  size, which Coil does not use for a larger box, so the viewer showed only
  its spinner while it decoded again; opened from a grid, the tile's smaller
  size was not looked for at all. The first of those memory holds is now its
  placeholder (`placeholderMemoryCacheKey`): no extra decode or byte.
- **A video's poster in the viewer at the feed's size** (`PlayerVideoPage`,
  the media session's art with it): it asked for `large` (2048 pixels, often
  300 kB or more), a download seen only until the first frame, though the
  feed's own size was in the cache. Now that size, from the cache when the
  feed showed it, the grid's smaller one meanwhile. Where the desktop has no
  player the poster stays `large`, as it is all there is to see.
- **Bluesky's media grid tiles its thumbnails** (`BlueskyMedia.tileUrl`): its
  squares (a third of the width) loaded each post's full-size picture (up to
  2000 pixels); they now load the AppView's `thumb`, the full size staying
  for the viewer and for a picture much wider or taller than square, whose
  short side the thumbnail might not cover. The thumbnail is not kept in
  saved snapshots, so a post read from one tiles its full size, as before.

Left, and why:

- Bluesky's feed rows still show the full size: a single picture fills the
  column, which on a wide high-density screen may be wider than the
  thumbnail. Bluesky's avatars come at the AppView's `avatar` size where
  its `avatar_thumbnail` would do for a 40 dp face; the size of each of the
  CDN's presets should be checked against the CDN before either moves.
- Inline article pictures ask X for `large`: an article's column on a wide
  desktop window may need it.
