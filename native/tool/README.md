# native/tool

Scripts for checking XTA Native on machines where Gradle cannot reach Maven
Central (its parallel downloads get HTTP 429) or Google Maven.

## The plain modules and the screens' rules: `jvmcheck.sh`, `uilogic.sh`

```bash
KOTLINC=<kotlinc home> LIBS=<dir of jars> bash native/tool/jvmcheck.sh [core|networks|store|services|plugin-host|plugins/<id>] [package to test]
KOTLINC=<kotlinc home> LIBS=<dir of jars> bash native/tool/uilogic.sh [package to test]
```

`jvmcheck.sh` compiles a plain module (`core` when none is named) with the
plain modules its build file names and runs its tests with JUnit's console
launcher; `LIBS` holds OkHttp, Okio, coroutines, kotlinx-serialization,
jsoup and `junit-platform-console-standalone`. `uilogic.sh` does the same
for the files of `:ui` that use neither Compose, AndroidX, Coil nor the
generated resources, and the tests in `ui/src/desktopTest` that are plain
too (`SCREENS.md`). Run one compile at a time on a shared machine, and
`:store`'s tests as a user other than root: a few of them need a file root
cannot write to.

## Compiling the Compose UI without Gradle: `uicheck.sh`

`uicheck.sh` compiles a Compose Multiplatform module's `commonMain` and
`desktopMain` for the JVM with the standalone `kotlinc` 2.1.21 and its Compose
compiler plugin, against the desktop jars of the libraries the module uses and
the classes of the plain modules it names with `project(":x")` (`:core` for
`:ui`). Errors come out as `file:line:column: error: message`, and the script
exits 1.

**1. Fetch the jars** (once per set of versions; re-runs fetch only what changed):

```bash
KOTLINC=<kotlinc home> COMPOSE_LIBS_HOME=<dir to keep them in> \
  bash native/tool/compose-libs.sh --scan native/gradle/libs.versions.toml
```

`--scan` takes the versions from the catalog (Compose 1.8.2, lifecycle 2.9.1,
navigation 2.9.0-beta03, Coil 3.2.0, icons 1.7.3 today; they are also the
defaults). The script reads Gradle module metadata as Gradle does and downloads
one file at a time from repo1.maven.org, slowing down whenever it answers 429.
It reads `~/.gradle` and `~/.m2` first. A first run is about 140 requests, so
it takes minutes to an hour, depending on how throttled Maven Central is. The
jars land in `$COMPOSE_LIBS_HOME/1.8.2/`, listed in `resolved.txt`.

`classpath.txt` lists every jar, as the module runs. `compile-classpath.txt`
lists only the jars Gradle puts on the module's compile classpath: each
library's API variant, and a POM's compile scope. A library that another one
needs only at run time is left off it. `ui-backhandler` is one, reached only
through navigation; so is `jsoup`, which `:core` declares with
`implementation`. uicheck compiles the module against that list, so an import
that Gradle cannot see fails here too, as it does in CI. Folders filled by an
older compose-libs.sh have no list: uicheck says so and uses every jar.

For the desktop, JetBrains' lifecycle, savedstate, collection and annotation
modules only point at Google's own builds, which are on Google Maven alone.
With `KOTLINC` set, compose-libs.sh builds those 7 jars from the sources
JetBrains publishes on Maven Central for the same androidx code
(`*-from-sources.jar`, about a minute and a half, once). Without `KOTLINC` it
reports them as missing and exits 3.

**2. Compile:**

```bash
KOTLINC=<kotlinc home> COMPOSE_LIBS=$COMPOSE_LIBS_HOME/1.8.2 bash native/tool/uicheck.sh [module dir, default native/ui]
```

`:ui` (some 700 files) takes about four minutes, more on a loaded machine;
the plain modules it is compiled against are kept in
`$COMPOSE_LIBS/.uicheck-cache` until their sources change.

- `commonMain` and `desktopMain` go into one multiplatform compilation with a
  fragment each, as Gradle compiles the desktop target, so `expect`/`actual`
  pairs are checked. K2 reports a missing `actual` only once there are no other
  errors. `SOURCE_SETS="commonMain jvmMain desktopMain"` names another chain.
- `src/*/composeResources` becomes a generated `Res` (strings, plurals, string
  arrays, drawables, fonts), so `stringResource(Res.string.x)` compiles. Its
  package is `RES_PACKAGE` if set, else `packageOfResClass` from the module's
  `build.gradle.kts`.
- The kotlinx.serialization plugin is loaded too, for `@Serializable` routes.
- `KOTLINC_ARGS` adds compiler arguments (`-opt-in=...`), `WARNINGS=1` shows
  warnings, `OUT=<dir>` keeps the classes, `DEPS="core store"` overrides the
  plain modules, `DEPS_OUT=<file>` writes the folders of those plain modules'
  classes there.

What it cannot check:

- `androidMain` and anything Android-only: there is no Android SDK or Google
  Maven here. Build the APK in CI for that.
- `commonMain` code that uses a JVM-only API: both fragments see the JVM
  classpath. For `:ui` that is by design, since its only targets are JVM ones.
- Behaviour. The generated `Res` finds no files and the stand-in androidx jars
  are only close to Google's, so the output is for compiling against, not for
  shipping or running.

## Tests JUnit never runs: `test_returns.py`

JUnit Jupiter passes over a `@Test` method that returns a value, and says
nothing: in Kotlin, `fun x() = runBlocking { ... }` whose last line is a value
such as `assertFailsWith { ... }`. Write it `= runBlocking<Unit> { ... }`.
`jvmcheck.sh` and `uilogic.sh` list such tests with `TestReturns.kt` and fail
("SOME TESTS NEVER RUN"); CI reads the class files Gradle compiled:

```bash
python3 -I native/tool/test_returns.py native/core/build/classes/kotlin/test
```

It exits 1 on such a test, and 2 when a folder holds no test at all, so a
moved build folder is not a quiet pass. It reads the class files alone, with
no classpath, and counts JUnit 4's `@Test` too: `:ui`'s desktop tests take
`kotlin("test")` on a multiplatform JVM target, which is JUnit 4 (it fails
such a test out loud, but the folder must still hold tests). The build job
runs it on every plain module's, `mock-x`'s and the plugins' test classes,
the desktop job on `:ui`'s (`ui/build/classes/kotlin/desktop/test`).

## Latin Belarusian: `belarusian_latin.py`

```bash
python3 -I native/tool/belarusian_latin.py [--dry-run]
```

fills `values-be-rXL` (XTA's `be_Latn`, `SCREENS.md`) in the app's resources
and every plugin's strings with each string of `values/` it lacks: XTA's own
Latin where XTA has the string (the same English in `intl_en.arb` and the
same Cyrillic in `intl_be.arb` as `values-be`; `tool/l10n/` keeps XTA's three
files, which it reads), its misspelt words written
again from the Cyrillic; otherwise `values-be`'s text in Latin letters, as
XTA's file spells each word's family. It only adds, so run it after strings
come into the other folders, then read what it lists: strings kept as they
are (a name, or English in `values-be`), Russian in `values-be`, and XTA's
Latin set aside for words its Cyrillic lacks (`XTA_OWN_WORDS` keeps one that
is good Belarusian). Correct the result by hand where it needs it: a later run
leaves it as it is.

## The downloadable plugins (`PLUGINS.md`)

`plugincheck.sh` compiles a plugin's Compose code as Gradle would, against
`:ui`: it generates the plugin's `Strings` from `plugins/<id>/strings/` with
the build's own generator functions (run with `kotlinc -script`), compiles
`:ui` with `uicheck.sh` (or takes `UI_CLASSES`, the classes an
`OUT=<dir> uicheck.sh` run left), then the plugin's `commonMain` with
`:core`, `:networks`, `:store` and `:services`:

```bash
KOTLINC=<kotlinc home> COMPOSE_LIBS=$COMPOSE_LIBS_HOME/1.8.2 bash native/tool/plugincheck.sh bluesky
```

The plugin sees what Gradle gives it: `:ui`'s `api` libraries, `:core`'s and
jsoup (compose-libs.sh's `plugin-compile-classpath.txt`), not what `:ui`
keeps to itself (lifecycle, navigation, its resources): a plugin that imports
those fails here as in CI. The jars sit in a folder named after the `:ui`
compiled, so worktrees checking at once do not share one, and a `:ui` that
has not changed reuses the compiled `:core` and the others.

`jvmcheck.sh plugins/<id>` compiles its reading layer (`networks.<id>`) with
`:networks` (and `:store`, for a reading layer that imports it, as Stocks'
keeps XTA's rows) and runs its tests, as `jvmcheck.sh networks` does for a network
still in `networks/`. Both compile `networks/src/sharedTest` (the live tests'
`served`, and a network's typed failure for `JsonMutants.assertReads`) and
`core/src/sharedTest` (the reshaped answers and documents of `JsonMutants` and
`MarkupMutants`, and `Survival`'s time bound, which every module's tests
compile too), as Gradle's `srcDir` adds them, with the tests.

`live_summary.py <native dir>` lists, after the live job, the probes that
failed, those skipped as inconclusive with the `LIVE inconclusive:` reasons
they logged, and those that passed with a part unread, on the run's summary
page (`GITHUB_STEP_SUMMARY`, else standard output) and as warnings. It reads
the JUnit reports under `*/build/test-results/` and always exits 0.

`plugin_catalogue.py` writes `plugins.json` from the entries and files the
plugins build made (`--android`, `--desktop`, `--base-url`, `--copy-to`):
CI's releases and prereleases publish it with `publish_plugins.sh` (into the
`native-plugins` release), and the emulator and desktop checks serve one of
their own. `plugin_screens.sh` is the emulator's walk through the store
(install, open, Home's timeline picker, uninstall), after `screens.sh`.

`plugin_abi.py` says whether plugins built before still link against this
tree: every class, method and field a plugin uses from the app's modules has
to be there with the same descriptor, and every abstract method it takes on
from the app's types (an interface member added since, which Kotlin 2.1
compiles abstract) has to have a body. The app may keep loading an older
`PLUGIN_API_VERSION` only while its published plugins pass:

```bash
OUT=/tmp/ui DEPS_OUT=/tmp/deps.txt KOTLINC=… COMPOSE_LIBS=… bash native/tool/uicheck.sh
python3 -I native/tool/plugin_abi.py --app "/tmp/ui:$(cat /tmp/deps.txt)" xta-plugin-*.jar
```

The JARs are the desktop builds of the `native-plugins` release (the APKs
hold the same classes, dexed); it reads them and runs nothing of them.

`plugin_api_reach.py` measures, from the sources alone, how much of `:ui` the
plugin API drags in and which of it still holds the app graph. `--check`
fails when the API reaches a file holding `AppGraph` or `LocalGraph`;
`--graph` lists those files and `--why File.kt` the chain that reaches one:

```bash
python3 -I native/tool/plugin_api_reach.py --edges 0 --check
python3 -I native/tool/plugin_api_reach.py --edges 0 --why FollowMenu.kt
```

## Downloaded voices (`voice_engine.py`, `voice_screens.sh`)

Downloaded voices read with sherpa-onnx's C API through the app's JNI shim
(`services/src/main/c/xta_sherpa.c`), as XTA's `lib/speech/` does. `:app`
builds the shim with the NDK's ndk-build where one is installed; the engine
itself is never in the APK and downloads with the first voice
(`docs/specs/downloadable-voice-engine.md`).

```bash
python3 -I native/tool/voice_engine.py desktop native/desktop/build/app-resources/linux-x64/voice-engine
python3 -I native/tool/voice_engine.py archives <folder to put the Android archives in>
python3 -I native/tool/voice_engine.py check <folder of the Android archives>
```

`desktop` puts the Linux engine there (pub.dev's `sherpa_onnx_linux`, from
the pub cache or pub.dev's archive checked against the script's own
`PUB_ARCHIVES`, each
library against `VoiceEngines.LINUX_X64`'s pins) with the shim built by `cc`
against `$JAVA_HOME`'s headers, needing no newer glibc than the engine; the
desktop build carries that folder in `lib/app/resources/voice-engine`, and
`XTA_NATIVE_VOICE_ENGINE=<folder>` points a Gradle run at one. `archives`
makes the engine Android downloads with the first voice, one `tar.xz` per
processor out of pub.dev's `sherpa_onnx_android_*` packages, byte for byte
what XTA's releases publish; a prerelease publishes them beside its APK.
`check` says whether such archives hold what `VoiceEngines.PACKAGES` pins.

`voice_screens.sh` is the emulator's voice check, after `screens.sh`, for an
APK built with `-PvoiceServer=<url>` naming a server of the engine's archives
and the English voice: the app's `VoiceCheck` downloads and installs both,
reads a sentence into a clip, reads aloud through the app, and shows a
podcast's media session, whose controls the script presses from the keys, the
lock screen and the notification. The desktop job runs the same check with
`XTA_NATIVE_VOICE_SERVER` and `XTA_NATIVE_VOICE_CHECK=1`.

## Videos on the desktop (`video_check.sh`)

The Linux app plays videos, GIFs, the feed's tiles, podcasts, read-aloud clips
and offline videos itself through the system's libmpv, as XTA's media_kit
does: the app's JNI shim (`ui/src/desktopMain/c/xta_mpv.c`, a few kilobytes)
opens `libmpv.so.2`, else `libmpv.so.1`, at run time, and mpv's software
renderer draws each frame into a Skia image the screen shows. mpv turns no
picture (its software renderer aborts the process on a video with rotation
metadata, in mpv 0.37): the app draws the frame turned. `:desktop`
builds the shim with `cc` against the JDK's headers (`videoEngine`) into
`lib/app/resources/video-engine`; `XTA_NATIVE_VIDEO_ENGINE=<folder>` points
a Gradle run at another. The Arch package depends on `mpv`; the tarball
needs the system's library. Without the shim or the library, videos open in
the system's player, as before, and podcasts in the browser; read-aloud
clips play through Java Sound.

```bash
bash native/tool/video_check.sh <bin/xta-native> <out dir> [without]
```

is the desktop job's check, under a virtual display: it serves a video made
with `ffmpeg` and starts the app with `XTA_NATIVE_VIDEO_CHECK` naming it, so
the app's `VideoCheck` plays it in the viewer's player and then as a podcast
plays it, a line each step. With `without` (libmpv missing) the app has to
say that videos go to the system's player and stay up; otherwise the video
has to play to its end, its frames drawn and on the screen, and the podcast
player has to play.

## Faster desktop starts (`cds_classlist.sh`)

```bash
bash native/tool/cds_classlist.sh <app dir> <stand-in url> [--display]
```

runs the app made by `createDistributable` against `mock-x` until Home shows
its posts and writes the classes it loaded to `lib/app/xta-native.classlist`
(the desktop job, before packing). The tarball's and the Arch package's
`bin/xta-native-launch` (`packaging/linux/`) makes each user's class-data
sharing archive from it on the first start, in the background, under
`$XDG_CACHE_HOME/xta-native/cds`, and starts after that map the classes from
it: about half the time and processor to Home's first posts, and some 40 MB
less memory. Java 17 takes such an archive only at the folder it was made
for, which is why it is not made at build time. Without the list, the
archive or with one Java finds out of date, starts are as before.

## What CI alone runs

`screens.sh` walks the app's screens on the emulator against `mock-x`
(`tool/mock-x/README.md`) and keeps a screenshot of each; `apk_report.sh`
and `compare.sh` write the APK's size by kind and the cold starts and
memory `PERF.md` records; `package_desktop.sh` packs what
`:desktop:createDistributable` made into the tarball and the Arch package's
`PKGBUILD`.

## The skills' checks (`skills/`)

```bash
bash native/tool/skills/check_skill_sync.sh
python3 native/tool/skills/check_design_skills.py
```

check that every skill in `.claude/skills` loads, and that the design skills
`impeccable` and `ui-ux-pro-max` are whole, licensed and runnable
(`docs/xta-design-skills.md`). The workflow's `skills` job runs both.
