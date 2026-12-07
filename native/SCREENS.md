# Building XTA's screens in XTA Native

The screens are Compose Multiplatform in `native/ui`, one code base for the
Android app (`:app`) and the Linux desktop (`:desktop`). This guide is for
porting a part of XTA's UI (`lib/<feature>/` in the Flutter app, kept in
history at commit `fab7619b`) onto the
reading layers that are already ported: `:core` (X, feeds, session),
`:networks`, `:store` (saved, offline, downloads, reading, settings, backup,
antennas, recent searches) and `:services` (articles, links, translation,
speech text). Their KDoc says what each call does.

## Rules

- **Read-only.** Nothing is posted, liked, voted on, followed or messaged on
  any network. Following, likes, saves and notes are the device's own (the
  session and `:store`). The saves to the reader's own Immich, Karakeep and
  Deepmarks accounts are the only exception, as in XTA.
- **Your packages only**, under `ui/src/{commonMain,androidMain,desktopMain,desktopTest}/kotlin/com/aimdi/xtanative/ui/<area>/`,
  plus, where you need them: your route lines in `ui/.../ui/Navigation.kt`,
  the stores you need as properties of `data/AppGraph.kt`, and your strings
  files. Leave other screens, the build files, the workflows and the
  plain-Kotlin modules alone; if one of them needs a change, make the
  smallest one with a test and say so in your report.
- **Faithful to XTA**: the same features, choices, order and wording as the
  Flutter screens, adapted to Compose and Material 3, compact as XTA is.
  Every option XTA offers there is offered here.
- **Both platforms.** What Android alone can do (share sheets, the system
  text-to-speech, MediaStore, custom tabs) goes behind a small interface or
  `expect`/`actual`, with a desktop side that works (system browser,
  `~/Downloads`, keyboard and mouse). Nothing may crash on the desktop.
- **JDK 17.** CI and the desktop app run on Java 17, while a machine that
  checks locally may have a newer one. Use nothing that changed after 17:
  `java.text.BreakIterator` joins emoji sequences only from Java 20 on, so a
  "character" goes through `ui.common.Graphemes`.

## How a screen is built

Like `ui/feed`, `ui/profile` and `ui/post`: a `ViewModel` holding a
`StateFlow` of one immutable UI state, made with the graph
(`LocalGraph.current`), and a `@Composable` screen that collects it with
`collectAsStateWithLifecycle`. The theme is `ui/theme/Theme.kt` (true black
included); shared pieces are in `ui/common` and `ui/post` (post cards, media
grid, author line).

Decisions go in **plain Kotlin**: functions and small classes that import
neither Compose, AndroidX, Coil nor the generated resources (what to show,
filters, orders, labels' inputs, what a tap does). They are tested in
`ui/src/desktopTest/kotlin/<package>/` with `kotlin.test`, and checked here,
where Gradle cannot fetch Compose, with:

```bash
KOTLINC=<kotlinc home> LIBS=<dir of jars> bash native/tool/uilogic.sh com.aimdi.xtanative.ui.<area>
```

It compiles the plain files of `:ui` against `:core`, `:store`, `:services`
and `:networks` and runs the plain tests. The first run compiles those four
modules (minutes); later runs reuse them until their sources change. A plain file that needs a type
declared in a Compose file fails there: keep such types in plain files. The
Compose code is compiled by CI (`:ui:desktopTest`, the desktop app and the
APK), and here by `native/tool/uicheck.sh`, which compiles all of `:ui`
(`commonMain` and `desktopMain`; `tool/README.md`). `androidMain` is compiled
by CI alone: keep what goes there small.

A test returns `Unit`: write `fun x() = runBlocking<Unit> { … }`, never
`= runBlocking { … }` ending in a value (`assertFailsWith`, `assertNotNull`).
`:ui`'s desktop tests run on JUnit 4, which fails such a test; the plain
modules' and the plugins' run on JUnit 5, which skips it without a word.
`tool/test_returns.py` catches both in CI (`tool/README.md`). A test that
waits for work on another thread waits for what it checks (the state
reached, the engine handed its text), not for a state that may hold
already (`AppSpeechTest`); a fake that a background read writes to while
the test reads it keeps a copy-on-write list, not a synchronized one.

A rule that reads what the reader types (a pattern, a number, a link, a
date, a file's name) is given `HostileText`'s cases in `ReaderTextTest`
(`ui/src/desktopTest/.../ui/hostile/`), each under `Survival`'s time bound:
it answers or refuses within its time, never throws or runs on.

## What every screen shares

Conventions the screens follow so that one behaves as the others do. Use
these pieces rather than writing your own. They are `:ui`'s own, none of
them plugin API: a plugin keeps its own copy (`PLUGINS.md`).

### Opening a screen

Push routes with `NavHostController.push(route)` (`ui/chrome/NavRepeats.kt`),
not `navigate`: the second tap of a double-tap lands on the screen below
while the new one slides in, and `push` lets it go rather than stacking the
same screen twice. A route that differs each time the same screen opens (one
naming a gallery by a new key) uses `push(opening) { route }`, so the guard
knows it by `opening`.

### Back to the top when a place is tapped again

A place picked again while it is shown (Home's bar, a tab, a chip, a
screen's row in the desktop's wide frame) takes its list back to the top;
already there, the screen may do something else (Discover's search takes the
focus). The ask comes down as `LocalBarRetap` (`ui/home/BarRetaps.kt`), a
count that only grows. Home gives each page of its bar its own count, the
wide frame gives each screen of its own (`FrameRetapped` in
`Navigation.kt`), and the Deck gives each column its own.

- One list: `val list = rememberRetappedList()`. A list state you make
  yourself: `RetapsToTop(list, atTop = { … })`. A grid or a pager:
  `ScrollsToTop(LocalBarRetap.current) { … }` (`ui.plugins`), jumping
  rather than animating while `LocalReducedMotion` is on.
- Tabs of your own: count the shown tab picked again, and wrap each tab's
  page in `TabRetaps(count) { … }`. It adds that count to the bar's, so the
  lists in the page follow both without knowing which.
- **One count per tab or page, in `rememberSaveable`** (a `List<Int>` by
  tab, as Subscriptions keeps, or a `Map` by id with `RetapCounts.tapped`
  and `RetapCounts.saver`, as Home and the frame keep). `ScrollsToTop` saves
  the last count it answered and acts only once the count grows past it. A
  count shared by two pages makes the one kept off screen jump to its top
  when it comes back; a count not saved starts again at 0 when Android
  recreates the screen, and re-taps then do nothing until it passes the old
  one.
- Count only a pick of the place already shown; picking another just
  shows it.

### A feed's previous and next post

A post opened from a home feed (Following, For you, a group's feed, and
those columns in the Deck) walks on to the feed's previous and next post:
two small buttons at its bottom end, ← and → on the desktop. The pieces are
in `ui/feed/FeedTrails.kt` and `FeedSteps.kt`; a new feed screen wires two
lines, the rest is done.

- The feed makes its trail from its view model:
  `remember(vm) { FeedTrail.of(vm.ui, { it.threads }, vm::loadMoreUnseen, vm::showOnReturn) }`.
  `loadMore` must read the next page at once (the feed's own list is out of
  sight, so a load that waits until the list is seen never comes);
  `reached`, told where each step landed, sets the feed's one-time jump so
  that, back on the feed, it shows that post's thread (`FeedTrail.threadOf`).
- The feed hands `rememberTrailedActions(actions, trail)` to its rows in
  place of `actions`. Only its own posts (`trail.holds`) open on the trail;
  a quote, what a post answers and the rest open as before. `PostActions` is
  plugin contract, so the trail goes through `LocalFeedTrailOpener` rather
  than a new member.
- `LocalFeedTrailOpener` is provided by the root (the post's route gets
  `from = FeedTrails.put(trail)`: a key tagged with the app's run, the last
  eight kept, so a route restored after a restart opens without the
  buttons) and by the Deck around its columns (the post opens in its
  detail). Where it is null, nothing changes: a window opened on a post, a
  column of media.
- On the post, `rememberFeedPlace(trail, id)` gives its `FeedPlace` (null
  once the feed no longer shows it) and asks for the next page within
  `FeedTrail.FETCH_AHEAD` of the end; `FeedStepButtons` draws the buttons.
  While they show, the route provides `LocalPostEndRoom` (`FEED_STEPS_HEIGHT`)
  and `PostScreen` keeps that room under its last reply. Something new that
  floats over a post's end adds its height there.
- A step replaces the card rather than going over it, so back still leads
  to the feed: `backs.handOver(entry.id) { nav.swap(entry, route, opening) }`.
  `swap` replaces only while the entry is on top; `CardBacks.handOver` gives
  the new card the picture of the page behind the old one. The two buttons
  pass one shared `opening` name, so the second tap of a double-tap, landing
  on the card just come where the same button stands, takes no second step;
  the keys pass none and step on each press. Tell `trail.reached(to)` only
  when `swap` answered true.

### Menus a screen reader can follow

A menu shows its choice by a check or bold text, which a screen reader does
not hear (`ui/common/MenuChoices.kt`). A row of a single-choice menu (a
sort, a width, a source) takes `Modifier.menuChoice(chosen)`: selected, with
a radio button's role, or `role = null` for a row that moves somewhere
rather than sets a choice. A row that switches something on or off takes
`Modifier.menuToggle(on)`, a check box's state. Draw the check itself with
no description, since the row says it.

### What a screen reader hears

Give each part the role it has, so TalkBack says what a tap does:

- A switch or check-box row is `toggleable(value, role = Role.Switch)` (or
  `Role.Checkbox`), never `selectable`, which reads as "selected". A row that
  opens something is `clickable(role = Role.Button)`; one that opens a
  choice, `Role.DropdownList` (`settings/SettingsWidgets.kt`).
- A fold (a muted post, a folded thread, an Advanced part) takes
  `Modifier.foldToggle(open) { … }` (`ui/common/FoldToggle.kt`): a button that
  offers expand or collapse, so the reader hears whether it is open.
- Titles of a screen, a section or an empty or failed page are headings
  (`semantics { heading() }`). A failure that appears under a list is a
  polite live region (`liveRegion = LiveRegionMode.Polite`); its emoji or
  mark is left out (`clearAndSetSemantics {}`), the title saying what went
  wrong. What changes in it by itself (a rate limit's minutes counting
  down) goes in a line under the title, outside the live region, or it is
  read out again at every change.
- A mark that alone tells a state (verified, pinned, censored, unread, a
  failed sync, a failed source's chip) is said: its own `contentDescription`
  from the string the app already has for it, or the row's merged label
  naming it. A mark beside text that says the same stays `null`, and so does
  a picture whose name is the next line.
- Two things drawn apart that do the same (a link card's title and its
  site) are one button to a screen reader: its label says both
  (`pattern_label_comma_value`), the second is `clearAndSetSemantics {}`.
- A list reordered by dragging is reordered without one too. Each row takes
  `Modifier.rowMovedByKeys(moves, key)` (Alt+↑ and Alt+↓) and, on the row's
  own spoken node, `Modifier.rowMovedBySpokenActions(moves, key, ways)`: Move
  up and Move down among its actions, with the existing `settings_move_up`
  and `settings_move_down` (`ui/home/RowKeyMoves.kt`). `ways` comes from
  `RowSteps.ways(keys, key)` (only the way a row can go at an end, none when
  the list cannot be reordered then); a list with parts of its own works its
  ways out itself, as `GroupBoardModel.keyWays` does. Test them.

### Large text sizes

The reader's text can be three times the normal size (the system's font
size times Settings › Accessibility's), so a fixed height clips it. Use
`heightIn(min = …)` where a place may grow. Where a set height is
load-bearing (a bar whose parts fill it, a row a list counts on), take
`56.dp.holdingText(text, around)` (`ui/common/TextRoom.kt`): the same height
at the normal size, growing only once its lines (`text`, at the normal size)
and what is beside them (`around`) no longer fit; `TextRoom.height` is the
rule, tested. A letter or emoji on a mark that does not grow (a group's
mark, an avatar's initial) keeps its size with `size.unscaledSp()` or
`style.unscaled()`. Single-line names ellipsize; numbers widen rather than
wrap.

Tabs that share a column's width are a `FittedTabRow`
(`ui/common/FittedTabs.kt`), not a `TabRow` of your own: it shares the width
only where the widest name fits its share at the reader's text size
(`TabFit.fills`, tested) and is otherwise a strip that scrolls sideways, so
no name is cut ("Repl…"). Tabs that cannot take the whole width (the switch
in Subscriptions' bar) scroll the same way and bring the open one into view.
Check a screen at 420 dp wide and the largest text, in German and Arabic.

### Colours

Text and icons keep WCAG's contrast in every look (each background, palette
and accent, with and without higher contrast): `ContrastTest` builds each as
`XtaTheme` does and checks the pairs the screens draw, body text at 4.5:1,
icons, edges and large letters at 3:1. A new pair of colours (text on a new
fill, a new mark) is added there.

### Questions, choices and pickers

One of each, so they look and take the keys alike:

- A yes-or-no question is `ConfirmDialog` (`ui/common/ConfirmDialog.kt`):
  `destructive` puts the answer in the error colour and the focus on
  Cancel.
- A choice from a list is `ChoiceDialog`, several are `MultiChoiceDialog`
  (`ui/settings/ChoiceDialog.kt`): a long list gets its filter, Enter picks
  the one match.
- A sheet's "search or create" field is `PillSearchField`, its "Create …"
  row `CreateRow` (`ui/common/PickSheetParts.kt`).
- A grid of media that reads on as its end comes into sight uses
  `rememberMediaReads` and `MediaFootRow` (`ui/feed/FeedRows.kt`), as the
  media grid and the wall do.

### Right to left

Arabic runs right to left, and Compose mirrors most of a layout itself.
What it does not:

- An icon that points along the line (a row's chevron, Undo, Open in
  browser, Sort, Continue thread, Trending) is taken from `MirroredIcons`
  (`ui/common/MirroredIcons.kt`); an icon of the app's own mirrors with
  `ImageVector.autoMirrored()` (`ReaderIcons`' share arrow), and Material's with
  `Icons.AutoMirrored`. Do not change `PostIcons` or `GroupIcons`
  themselves: plugins draw them as they are.
- A drag along a row follows the items' order, drawn the other way:
  `rememberSlotDrag` makes the `SlotDrag` `reversed` in a right-to-left row
  (`ui/home/MouseReorder.kt`); drops pass `rtl` (`DeckAdds.before`,
  `lineAt`), and Move left and Move right go the way they say
  (`ColumnMoves.step`).
- ← and → turn pages as the pages run: `ViewerKeys.turnBy(key, rtl)`
  (`ui/media/MediaRules.kt`), in the app's viewer and `MediaPager`.
- Something placed at a pointer or along a bar, both measured from the
  left, uses `AbsoluteAlignment` and `absoluteOffset`.
- A video's time readout reads left to right, as its seek bar runs
  (`TextDirection.Ltr`, `VideoControls.kt`).
- A text lines up by its own words, so a label that may read the other way
  (a network's, a plugin's, a group's or a place's name in Latin letters in
  the Arabic app) and is given a row's weight or a whole width sits at the
  far end of its room, away from its icon. Wrap it to its words with
  `Modifier.labelAtStart()` (`ui/common/LayoutStart.kt`), last after the
  weight and any click or drag, so it starts where the row starts and what
  follows keeps the row's end; a block that wraps and fills its width (a
  folder's path under a setting) takes `textAlign = layoutStartAlign()`; a
  line in the app's words that begins with a name takes
  `textDirection = layoutTextDirection()`. A post's, an article's or a
  note's text keeps its own direction's alignment.

Put the choice in a plain function that takes `rtl` and test both ways
(`DragSlotsTest`, `DeckAddsTest`, `MediaRulesTest`).

### Keys on the desktop

Every key the window takes is in the F1 list (`ShortcutsDialog`, in
`desktopMain`'s `ui/home`), in all 29 languages: `ShortcutsListTest` holds
the list to `DesktopKeys` both ways, so a new key fails it until its row is
there. A field that is being typed in keeps its own arrows, Home, End and
Enter.

### Cards that redraw little

A feed draws many cards and some of what they show changes often. Keep
each change to the smallest part:

- What ticks (a post's "5m") is read in a small composable of its own
  (`TimedAuthorLine` in `ui/plugins/Posts.kt`, `WallAge`), not in the card's
  scope.
- What moves every frame (a poll's fill) or with the window (its height) is
  read as the part is measured, in a `layout` modifier
  (`fillWidthBy` in `ui/post/CardView.kt`, `videoHeight` in `MediaGrid.kt`).
- A setting is observed alone (`settings.observe(pref)`), not by reading the
  whole settings, which every write changes.
- Formatters are made once per language (`PollWords`), and text made from a
  post is kept by the post (`remember(post) { … }`).
- A class from a plain module that is immutable, with all it holds, is
  named in `ui/compose-stability.conf`, so a card handed an equal one skips.

### A top bar that hides on scroll

A reading screen's bar leaves as the page is read down and comes back as it
is scrolled up, following Theme's "hide navigation on scroll"
(`ui/common/HidingTopBar.kt`): `val bar = rememberReadingTopBar()` (Home
passes its own setting to `rememberHidingTopBar`), then
`Scaffold(Modifier.nestedScroll(bar.nestedScrollConnection))` and
`scrollBehavior = bar` on the `TopAppBar`. It stays put while a screen reader
is on and settles at once while motion is reduced, so do not make a scroll
behaviour of your own. A header of more than one row (the article's bar with
the readers' line under it) goes in `CollapsingBar(bar) { … }`, so its rows
hide together; let the page under it follow the bar's height at measure time
(`rememberLiveEdges`), not by composing again every frame.

### Fields that filter as typed

A field that filters a list as it is typed, with nothing to send (History's
search, the mute list's, a sheet's), takes
`keyboardOptions = FilterKeys.options` and
`keyboardActions = FilterKeys.actions()` (`ui/common/FilterKeys.kt`): names
and handles are not autocorrected, and the keyboard's Search key puts the
keyboard away. A field that sends (Search's) keeps its own action.

### The Media wall

`ui/home/WallScreen.kt` (`Routes.WALL`), Folo's pictures view: the reader's
sources down the side (`WallSources.of`: Following, the groups, plugins with
a feed, the searches followed, the antennas, Saved's folders), or a row of
chips over a pager of them under 600 dp (`WallLayout.narrow`), and the one
chosen as cards (`ui/feed/WallGrid.kt`: `WallGrid` for X's threads,
`KeptWall` for Saved's, `PluginWall` for a plugin's feed).

- A feed becomes a wall by being drawn under `LocalMediaWall provides true`:
  its media rows draw a `WallGrid` there. Following's and a group's wall is
  `GroupFeedBody(…, mediaOnly = true, keepsPlace = false)`: its list is never
  on view, so it must leave Home's kept place in the feed alone. A new
  source is a `DeckColumn` case in `WallSources.of` and in `WallBody`, with
  a `viewModel(key = …)` of its own.
- Each source keeps its own place (a `SaveableStateProvider` by its id) and
  its own refresh and back-to-top counts (`WallCounts`, saved), handed down
  as `RefreshesOn(reads)` and `LocalWallToTop`, for the reason the re-tap
  counts above are kept apart. The source shown picked again goes back to
  its top; ← and → and the digits pick sources.
- It waits for the settings (a skeleton while they are null) before choosing
  a source, or it would open on Following for a frame and start reading it;
  a pick shows at once, before the settings file has it back.
- `WallPrefs` (`:store`'s `AppPrefs.kt`, XTA Native's own, outside
  `XtaPrefs`): `source`, the one last chosen, and `atStart`, the pin in the
  wall's bar, which opens it over Home as the app starts (`wallOpened` in
  `Navigation.kt`): once a launch, in the main window, not over the intro,
  and only once the screens are up (the wide frame sets the navigation's
  graph as it measures), so a link handed in at the start lands over it.

### Screens inside the Deck's detail

The Deck's detail column (`DeckDetail` and `DetailView` in
`ui/home/DeckScreen.kt`) shows posts and profiles inside the Deck's own
back-stack entry, where a `viewModel()` would live until the Deck closes.
So each page gets its own `ViewModelStoreOwner` (provided as
`LocalViewModelStoreOwner`) and its own saveable-state key; a page replaced
where it stood (a step along a feed, `DeckDetail.step`) or gone back from
has its state removed and its view models cleared (`DetailPages.gone`), and
all of them go when the detail does. A screen shown there needs nothing
special. Another pane that shows whole screens in place, rather than through
the navigation, needs owners the same way.

The pieces are in `ui/common/ModelOwners.kt`. `ModelOwner` is one page's
store. For the parts of a screen that lives long (Home, the Deck), take
`viewModel { KeptModelOwners(max) }.owners` and provide `owners.of(key)` as
`LocalViewModelStoreOwner` around each part: a part left out of
`retain(keys)` (the Deck's search, profile, antenna and saved-folder
columns, once taken off) or asked for longer ago than the last `max` (the
last six plugin searches Discover keeps, `PluginPanes`) has its view models
cleared, and their work stops, while the screen stays. Without it, every
search made in a long session would stay in Home's store until the app
quits.

### Something kept on the device

A screen's store is in `:store`, given to the screens by `data/AppGraph.kt`.
Its files come from the `StoreDir`: ask `dir.file(name)` each time rather
than keeping a map of your own by key. It holds its files weakly, so one
that something still holds is the same file (its reads and writes take
turns) and one nobody holds is let go; a per-key store does not grow for the
whole run. A list kept per key forgets a key that is gone for good
(`FollowsCache.forget`, from `FollowsUpkeep` when an account is unfollowed).

A file that cannot be read (damaged, from a newer build, not ours to open)
is never written over:

- A value kept whole goes through `StoredJson`: it shows as empty, refuses
  every change until the file reads again, and `StoreDir.unreadable` names
  it (Settings › Data).
- A store that reads its own way copies the file aside with
  `keepUnreadable()` before anything may replace it: `<name>.unreadable-<millis>`,
  a name of its own each time, never one fixed name that the next damaged
  file would replace. A file that could not be opened at all is not
  written.
- A write the disk refused is said: the screen stays as it was and tells
  the reader (the antenna editor stays open), rather than closing as if it
  were saved.

Test truncated, empty, garbage, wrong-type and unopenable files, as the
store's own tests do: `JsonMutants` with `:store`'s `Mutated` runs a reader
over every one-step reshaping of a file it keeps (`PORTING.md`, Tests).

A write that was asked for lands though its screen closes: `StoreFile.write`
and `delete` run to their end (`NonCancellable`), and `StoredJson` writes
and shows a change as one step. A store of your own that shows a value
after writing it does the same, and its test cancels a change while its
write is under way (`cancelWhileWriting`).

### Work that is cancelled

A `catch` that takes `Exception` or `Throwable`, and a `runCatching`, also
catch the cancellation of a screen that closed or a load that was replaced,
and the work then goes on and writes over the newer one. Let it through
first:

```kotlin
try { read() } catch (e: CancellationException) { throw e } catch (e: Exception) { failed(e) }
```

- A cancelled read is not an answer: not a miss, an empty file or a failure
  to show, and nothing is marked loaded or kept because of it.
- A time-out inside the work is the work's failure, not the caller's
  cancellation: `withTimeout` throws a `CancellationException` too, so use
  `withTimeoutOrNull` and throw an `IOException`, or, where the exception
  is already caught, ask `currentCoroutineContext().ensureActive()`: it
  throws only when the caller itself was cancelled (`DownloadQueue`).
- Work launched on a scope that outlives the screen (the app's, a
  plugin's) catches what it throws: uncaught, it ends the app on Android.

### A newer request replaces an older one

Where a counter says which reading, scan or request is the current one
(`generation`), take the new one's number in the same step that ends the
old one: `speak()` in `:services`' `SpeechReader` increments the
generation, then silences what was being said. Stopping first and reading
the counter after loses a stop that lands between the two, and the new
reading goes on. A screen that reads again for a new choice (another
handle, a new search, a pull over the first load) cancels the older read or
counts its reads the same way, so one that answers late changes nothing.

### Links and file names

A link from a post, a page or another app may be of any scheme. Only what
`LinkOpening.readInApp` (`:services`) takes is shown to a screen or a
plugin, and only a web link (`LinkSteps.isWebLink`) leaves for a browser;
go through `LinkOpener` rather than handing an address to the platform. A
name a file is saved under goes through `safeDownloadName` (`:store`): whole
characters, no marks that turn its end, within the bytes Linux allows.

## Text

No text the reader sees is written in Kotlin. Each area keeps its own
resource files, so several areas can be built at once:
`ui/src/commonMain/composeResources/values/strings_<area>.xml` (English) and
`values-<qualifier>/strings_<area>.xml` for each of XTA's other languages,
names prefixed with the area (`saved_empty`, not `empty`). Use
`stringResource(Res.string.<name>)` as the existing screens do.

Translate every string into all of them. Where XTA already has the text
(`lib/l10n/intl_en.arb` at `fab7619b`, matched by meaning, not only words), take each
language's wording from its `intl_<lang>.arb`; otherwise translate so it
sounds natural in that language, as `.claude/skills/translate/SKILL.md`
asks. A phrase with a count in it ("3 accounts") is a `<plurals>`, with each
language's categories, read with `pluralStringResource(…, count, count)`,
never a plain string beside a number.

Never join translated pieces in Kotlin (`label + ": " + value`,
`text + " " + handle`): each language orders and punctuates them its own
way. A sentence with something in it is one string with a placeholder
(`posts_replying_to_handle`, "Replying to %1$s", which Korean and Turkish
start with the handle); to colour that part, find it in the formatted text
and style it (`buildAnnotatedString` with `addStyle`, as `PostCard.kt`
does). A label and its value use the shared shapes in `strings.xml`:
`pattern_label_value` ("%1$s: %2$s"), `pattern_label_count` ("%1$s (%2$s)")
and `pattern_label_comma_value` ("%1$s, %2$s"), which French, Chinese,
Japanese and Arabic punctuate their own way. Two sentences shown as one
paragraph use `pattern_sentences` ("%1$s %2$s"), which Chinese and Japanese
write without the space. A name the languages decline is written into the
string rather than passed in ("Reddit settings", Czech "Nastavení Redditu").
A plugin cannot read these patterns and keeps strings of its own
(`PLUGINS.md`).

| XTA | Folder |
|---|---|
| ar be ca cs de eo es et eu fr hi id it ja ko nl pl pt ro ru tr uk vi | `values-<same>` |
| nb_NO | `values-nb-rNO` |
| pt_BR | `values-pt-rBR` |
| zh_Hans | `values-zh-rCN` |
| zh_Hant | `values-zh-rTW` |
| be_Latn | `values-be-rXL` |

Compose's resources name a folder by language and region only: a script
(`values-b+be+Latn`) is refused at build time. So Latin Belarusian is filed
under a region of its own, XL, one of ISO 3166's private codes: the language
setting hands both platforms `be_XL` (`SettingsChoices.localeOf`), and the
plugins keep it in `strings/values-be-rXL` too (the tag `be-XL`). Write the
other languages and leave this folder to `native/tool/belarusian_latin.py`,
which fills in what is missing from XTA's `intl_be_Latn.arb` and `values-be`
(`tool/README.md`); `LatinBelarusianTest` fails while a string is missing.

Compose's resources match a folder by the language exactly as the platform's
`Locale` names it, and Android's still names Indonesian `in` where Java 17
(the desktop's) says `id`. So `values-in` is a link to `values-id`: edit
`values-id` alone, and a script that walks the `values-*` folders skips links.
(Hebrew and Yiddish, `iw`/`he` and `ji`/`yi`, would need the same; XTA has
neither.)

## Handing back

Commit in your worktree (never push) with a message saying what XTA screens
the commit ports, and report: the commit, what is ported against which XTA
files, what is left out and why, the plain tests and their count, and
anything you changed or need outside your area.
