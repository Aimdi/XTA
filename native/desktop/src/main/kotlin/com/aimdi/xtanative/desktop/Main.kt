package com.aimdi.xtanative.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.SingletonImageLoader
import com.aimdi.xtanative.core.net.AppProxy
import com.aimdi.xtanative.store.settings.DesktopPrefs
import com.aimdi.xtanative.ui.DesktopWindowTitle
import com.aimdi.xtanative.ui.DesktopWindows
import com.aimdi.xtanative.ui.LocalShowMainWindow
import com.aimdi.xtanative.ui.OpenedWindow
import com.aimdi.xtanative.ui.SecondaryWindow
import com.aimdi.xtanative.ui.WindowTitles
import com.aimdi.xtanative.ui.XtaNativeContent
import com.aimdi.xtanative.ui.appImageLoader
import com.aimdi.xtanative.ui.appName
import com.aimdi.xtanative.ui.chrome.AppLog
import com.aimdi.xtanative.ui.chrome.AppQuit
import com.aimdi.xtanative.ui.chrome.ClosingWrites
import com.aimdi.xtanative.ui.chrome.CommandLine
import com.aimdi.xtanative.ui.chrome.Diagnostics
import com.aimdi.xtanative.ui.chrome.InstanceMessage
import com.aimdi.xtanative.ui.chrome.KeptWindowsFile
import com.aimdi.xtanative.ui.chrome.LatestWrites
import com.aimdi.xtanative.ui.chrome.SavedWindow
import com.aimdi.xtanative.ui.chrome.SavedWindowFile
import com.aimdi.xtanative.ui.chrome.ScreenArea
import com.aimdi.xtanative.ui.chrome.SingleInstance
import com.aimdi.xtanative.ui.links.OpenRequests
import com.aimdi.xtanative.ui.chrome.WindowCrash
import com.aimdi.xtanative.ui.chrome.WindowFullscreen
import com.aimdi.xtanative.ui.chrome.tray.StatusNotifier
import com.aimdi.xtanative.ui.chrome.tray.TrayAction
import com.aimdi.xtanative.ui.chrome.tray.TrayService
import com.aimdi.xtanative.ui.chrome.tray.trayWords
import com.aimdi.xtanative.ui.common.layoutKey
import com.aimdi.xtanative.ui.home.ReorderDrags
import com.aimdi.xtanative.ui.links.DesktopIncomingLinks
import com.aimdi.xtanative.ui.media.VideoCheck
import com.aimdi.xtanative.ui.media.mpris.MediaControlsPlainWords
import com.aimdi.xtanative.ui.media.mpris.MprisSessions
import com.aimdi.xtanative.ui.saved.DesktopNotices
import com.aimdi.xtanative.ui.saved.DesktopNotifications
import com.aimdi.xtanative.ui.theme.DesktopColorScheme
import com.aimdi.xtanative.ui.theme.StartingBackground
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.KeyboardFocusManager
import java.awt.Toolkit
import java.io.File
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * XTA Native on the Linux desktop: the Android app's screens in one window.
 * A second start raises the window already open and ends (SingleInstance),
 * handing it the link it was started with (`xta-native <url>`);
 * the window opens as large and where it was left, as XTA's does. The app's icon
 * sits in the desktop's tray (TrayService); with Settings › General › Close
 * to tray on, closing the window hides it there, and `--minimized` starts
 * it hidden there, while a tray shows the icon.
 */
@OptIn(FlowPreview::class, ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    val began = System.nanoTime()
    // `xta-native --help` and `--version`, as command-line programs answer them, and an unknown option refused, before anything starts.
    when (CommandLine.answer(args)) {
        CommandLine.Answer.HELP -> print(CommandLine.usage).also { exitProcess(0) }
        CommandLine.Answer.VERSION -> println(CommandLine.versionLine(System.getProperty("xtanative.version").orEmpty())).also { exitProcess(0) }
        CommandLine.Answer.UNKNOWN -> {
            System.err.println(CommandLine.unknownLine(CommandLine.unknownOption(args).orEmpty()))
            System.err.print(CommandLine.usage)
            exitProcess(CommandLine.USAGE_ERROR)
        }
        CommandLine.Answer.RUN -> Unit
    }
    // `--verbose`: the system's facts and each request's line in the log as well, and where the start's time went.
    val verbose = "--verbose" in args
    if (verbose) StartMarks.begin(began)
    // The TLS set-up every client of the app derives from (AppProxy.client: the system's trust store read, the SSL
    // context made), begun on a thread of its own before this start claims its instance: the app's start, which the
    // window's first composition waits for, would otherwise do it itself (native/PERF.md).
    Thread({ AppProxy.client }, "tls-set-up").apply { isDaemon = true }.start()
    val files = dataFolder()
    val link = InstanceMessage.linkIn(args)
    // A file named that is not there is no file to open: the start only raises the window, as before files were opened.
    val file = CommandLine.filesIn(args).firstOrNull { File(it).isFile }
    val place = CommandLine.placeIn(args)
    val startHidden = "--minimized" in args
    // A start from the session's autostart leaves a copy already running as it is, shown or hidden in the tray.
    val asked = file?.let(InstanceMessage::OpenFile)
        ?: link?.let(InstanceMessage::Open)
        ?: place?.let(InstanceMessage::Show)
        ?: if (startHidden) InstanceMessage.Hello else InstanceMessage.Raise
    val instance = SingleInstance.claim(files, asked) ?: exitProcess(0)
    StartMarks.mark("instance")
    // What the app prints is kept in its log too, once this start is the one that runs: from the menu, nothing reads the terminal.
    AppLog.install()
    if (verbose) Diagnostics.verbose()
    StartMarks.mark("log")
    when (asked) {
        is InstanceMessage.OpenFile -> OpenRequests.file(asked.path)
        is InstanceMessage.Open -> DesktopIncomingLinks.hand(asked.url)
        is InstanceMessage.Show -> OpenRequests.place(asked.place)
        else -> Unit
    }
    // The desktop's dark or light is asked while the window starts, so "System" opens in it: first, so it keeps its
    // lead on the app's start below.
    DesktopColorScheme.desktop.start()
    // The image loader the screens and the plugins share, named before anything of the app runs.
    SingletonImageLoader.setSafe { context -> appImageLoader(context) }
    // The app is made and started on a thread of its own while this one sets up the tray, the window's file and the
    // toolkit, and makes the main window: the window shows the screens once the app is there (native/PERF.md).
    val starting = AppStart { desktopApp(files).also { it.start() } }
    starting.begin()
    StartMarks.mark("app thread")
    val raises = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val trayClicks = MutableSharedFlow<TrayAction>(extraBufferCapacity = 4)
    val tray = TrayService.desktop
    tray.onAction = { action -> if (action == TrayAction.SHOW) raises.tryEmit(Unit) else trayClicks.tryEmit(action) }
    // The main window and its state once it is made, for the icon's click to ask whether it is minimized or in use.
    val mainWindow = AtomicReference<Pair<WindowState, ComposeWindow>?>(null)
    MprisSessions.service.onRaise = { raises.tryEmit(Unit) }
    DesktopNotifications.desktop.onActivate = { raises.tryEmit(Unit) }
    instance.listen { message ->
        when (message) {
            is InstanceMessage.Open -> DesktopIncomingLinks.hand(message.url)
            is InstanceMessage.OpenFile -> OpenRequests.file(message.path)
            is InstanceMessage.Show -> OpenRequests.place(message.place)
            else -> Unit
        }
        raises.tryEmit(Unit)
    }
    val windowFile = SavedWindowFile(File(files, "window.ini"))
    // Back where it was left, while a screen still shows enough of it there; else where the desktop puts a new window.
    val saved = windowFile.read().placedOn(screenAreas())
    val kept = AtomicReference(saved)
    // Written on an IO thread as the window moves, and at the end where it ends; whichever was asked last stays.
    val windowWrites = LatestWrites(Dispatchers.IO.asExecutor(), windowFile::write)
    // The windows left open beside it at the last quit, opened again once the main window shows (not while it starts in the tray).
    val keptWindows = KeptWindowsFile(File(files, "windows.ini"))
    val unopened = AtomicReference(keptWindows.read())
    val keepWindows = { keptWindows.write(DesktopWindows.keptOpen() + unopened.get()) }
    StartMarks.mark("window files")
    // The window's place and the writes under way (the reading place), once the app ends: quit, or SIGTERM at logout while in the tray.
    val closing = ClosingWrites {
        windowWrites.now(kept.get())
        keepWindows()
        if (starting.isDone) runBlocking { withTimeoutOrNull(2_000) { starting.await().graph.awaitWrites() } }
    }.onShutdown()
    // The process waits for the writes the closing window asked for (the reading place) before it ends.
    StartMarks.mark("application")
    application(exitProcessOnExit = false) {
        // Null while the app starts: the main window is made meanwhile, and what needs the app comes with it.
        val app = starting.app
        var beforeFullscreen by remember { mutableStateOf<WindowPlacement?>(null) }
        val graph = app?.graph
        val name = appName()
        LaunchedEffect(name) { MprisSessions.service.identity = name }
        val words = trayWords(name)
        LaunchedEffect(words) {
            tray.words(words)
            tray.start()
        }
        val toTray by remember(graph) { graph?.settings?.observe(DesktopPrefs.closeToTray) ?: emptyFlow() }.collectAsState(initial = false)
        val uiScale by remember(graph) { graph?.settings?.observe(DesktopPrefs.uiScale) ?: emptyFlow() }.collectAsState(initial = 1.0)
        val inTray by tray.shown.collectAsState()
        // `--minimized` starts hidden in the tray, once the tray shows the icon and Close to tray is on; else the window opens.
        var visible by remember { mutableStateOf(!startHidden) }
        var deciding by remember { mutableStateOf(startHidden) }
        // Each raise counted, so the window comes in front once it is on screen.
        var fronts by remember { mutableStateOf(0) }
        val quit = {
            windowWrites.now(kept.get())
            keepWindows()
            exitApplication()
        }
        // A window that breaks is written down as a crash and quits the app ([WindowCrash]), not hidden to the tray behind Swing's dialog.
        // The windows open are not kept then: one that breaks as it opens would break every start.
        val crashes = remember {
            WindowCrash.handlers({ starting.await().graph.crashReports.recordCaught(it, Thread.currentThread().name) }) {
                keptWindows.crashed()
                quit()
            }
        }
        // Here, outside the window, as a hidden window's content may not run.
        LaunchedEffect(Unit) {
            raises.collect {
                visible = true
                fronts++
            }
        }
        LaunchedEffect(visible) { tray.windowShown(visible) }
        LaunchedEffect(Unit) {
            trayClicks.collect { action ->
                when {
                    action == TrayAction.QUIT -> quit()
                    // As the launcher's New search action: X's search, with the field ready to type in.
                    action == TrayAction.NEW_SEARCH -> {
                        DesktopIncomingLinks.hand(NEW_SEARCH_LINK, byReader = true)
                        raises.tryEmit(Unit)
                    }
                    action == TrayAction.PLAY_PAUSE -> MprisSessions.service.playPause()
                    // The icon clicked: hidden when it is the window in use, else brought up.
                    action == TrayAction.ACTIVATE -> {
                        val (shownState, shownWindow) = mainWindow.get() ?: (null to null)
                        val hides = StatusNotifier.hidesOnActivate(visible, shownState?.isMinimized == true, shownWindow?.isActive == true)
                        if (hides) visible = false else raises.tryEmit(Unit)
                    }
                    visible -> visible = false
                    else -> raises.tryEmit(Unit)
                }
            }
        }
        // The tray's Play/Pause, while something plays or is paused in the app.
        LaunchedEffect(Unit) { MprisSessions.service.session.collect { tray.media(StatusNotifier.media(it)) } }
        if (graph != null) {
            MediaControlsPlainWords(graph.settings, name)
            LaunchedEffect(visible) {
                if (!visible) return@LaunchedEffect
                val areas = screenAreas()
                DesktopWindows.restore(unopened.getAndSet(emptyList()).map { it.copy(bounds = it.bounds?.placedOn(areas)) })
            }
            if (startHidden) {
                LaunchedEffect(Unit) {
                    val hides = withTimeoutOrNull(TRAY_WAIT_MS) { tray.shown.first { it } } == true &&
                        graph.settings.observe(DesktopPrefs.closeToTray).first()
                    if (!hides) visible = true
                    deciding = false
                }
            }
        }
        // A tray that goes away while the window is hidden in it gives the window back.
        LaunchedEffect(inTray, deciding) { if (!inTray && !visible && !deciding) visible = true }
        val titlePart by DesktopWindowTitle.part.collectAsState()
        val state = rememberWindowState(
            placement = if (saved.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
            size = DpSize(saved.width.dp, saved.height.dp),
            position = savedPosition(saved),
        )
        CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides crashes) {
            Window(
                // Closed to the tray only while a tray shows the icon, so the window is never lost; a quit asked (Ctrl+Q) quits.
                onCloseRequest = { if (!AppQuit.taken() && toTray && tray.shown.value) visible = false else quit() },
                visible = visible,
                // Names the screen shown, as a desktop app's title does ("flutter – Search – XTA Native").
                title = WindowTitles.title(titlePart, name),
                icon = appIcon(),
                state = state,
                // F11 fills the screen and gives it back, over every screen and viewer.
                onPreviewKeyEvent = { event ->
                    // Esc while a list's item is dragged puts it back, before anything else hears it ([ReorderDrags]).
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && ReorderDrags.escape()) return@Window true
                    if (event.reopensWindow()) return@Window true.also { DesktopWindows.reopen() }
                    val f11 = event.type == KeyEventType.KeyDown && event.key == Key.F11 && !event.isAltPressed && !event.isCtrlPressed
                    if (f11) {
                        val (placement, back) = WindowFullscreen.toggled(state.placement, beforeFullscreen)
                        beforeFullscreen = back
                        state.placement = placement
                    }
                    f11
                },
            ) {
                StartMarks.mark("window")
                // The smallest window grows with the interface size, as the layouts it keeps from overflowing do.
                LaunchedEffect(uiScale) { window.minimumSize = minimumSize(uiScale) }
                // Each change once it has rested half a second, and the last one when the window closes, as XTA's window_state.cc.
                LaunchedEffect(state) {
                    snapshotFlow { Triple(state.placement, state.size, state.position) }
                        .map { (placement, size, position) ->
                            val (x, y) = if (position.isSpecified) position.x.value.roundToInt() to position.y.value.roundToInt() else null to null
                            kept.get().after(placement, size.width.value.roundToInt(), size.height.value.roundToInt(), x, y).also(kept::set)
                        }
                        .distinctUntilChanged()
                        .debounce(500)
                        .collect(windowWrites::later)
                }
                DisposableEffect(window) {
                    Diagnostics.renderer = { window.renderApi.name }
                    if (verbose) println("XTA Native: Renderer: ${window.renderApi.name}")
                    mainWindow.set(state to window)
                    onDispose { mainWindow.set(null) }
                }
                LaunchedEffect(fronts) {
                    if (fronts == 0) return@LaunchedEffect
                    state.isMinimized = false
                    window.toFront()
                    window.requestFocus()
                }
                // What a post window asked of the plugins or the voice settings shows here, so the window comes up for it.
                val showMain = remember(window) {
                    {
                        val appActive = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow != null
                        if (DesktopWindows.showsMain(visible && !state.isMinimized, window.isActive, appActive)) raises.tryEmit(Unit)
                    }
                }
                // Read here, as the window's content is composed: an app that started while the window was made shows at once.
                val shown = starting.ready?.also { StartMarks.mark("app awaited") }
                CompositionLocalProvider(LocalUriHandler provides SystemBrowser, LocalShowMainWindow provides showMain) {
                    // Until the app is there, the colour its screens come in on.
                    if (shown == null) {
                        StartingBackground()
                    } else {
                        Box(Modifier.fillMaxSize().then(remember { StartMarks.watch() })) {
                            XtaNativeContent(shown.graph, shown.plugins)
                            // A download or offline save that ends while another window is in use is told by the desktop too.
                            val notifies by remember(shown.graph) { shown.graph.settings.observe(DesktopPrefs.notifications) }.collectAsState(initial = true)
                            DesktopNotices(name, notifies) { KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow != null }
                            VideoCheck.Shown()
                            WindowCrash.TestCrash("main")
                        }
                    }
                }
            }
            // The posts, profiles, searches and communities opened in windows of their own (Ctrl+click, a middle click, the post menu's Open in new window).
            val others by DesktopWindows.opened.collectAsState()
            if (app != null) {
                for (opened in others) {
                    key(opened.serial) { RouteWindow(opened, app, name, uiScale, quit, onQuitKey = { raises.tryEmit(Unit) }) }
                }
            }
        }
    }
    starting.await()
    closing.run()
    instance.close()
    exitProcess(0)
}

/**
 * A window of the app's own beside the main one, [opened] on a post, a
 * profile, a search or a community (a reading column each), about as wide
 * as the reading column at the interface size [uiScale]: closing it closes it alone, unless the app
 * was asked to quit from it (Ctrl+Q, [onQuitKey] bringing the main window up
 * to ask), and only the main window keeps its size, the tray and the title
 * the bar shows for the app.
 */
@Composable
private fun ApplicationScope.RouteWindow(opened: OpenedWindow, app: DesktopApp, name: String, uiScale: Double, quit: () -> Unit, onQuitKey: () -> Unit) {
    val secondary = remember(opened) { SecondaryWindow(opened.route) { DesktopWindows.close(opened) } }
    val part by secondary.titlePart.collectAsState()
    // Where it was left, when it comes back (Ctrl+Shift+T, or at start); else a reading column's size where the desktop puts it.
    val bounds = opened.bounds
    // Wholly on a screen's work area, as the main window is.
    val placed = remember { bounds?.placedOn(screenAreas()) ?: SavedWindow.newPostWindow(uiScale, screenAreas(), opened.serial) }
    val state = rememberWindowState(
        placement = if (placed.maximized) WindowPlacement.Maximized else WindowPlacement.Floating,
        size = DpSize(placed.width.dp, placed.height.dp),
        position = savedPosition(placed),
    )
    Window(
        onCloseRequest = { if (AppQuit.taken()) quit() else secondary.close() },
        title = WindowTitles.title(part, name),
        icon = appIcon(),
        state = state,
        onPreviewKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown && layoutKey(event) == Key.Q && event.isCtrlPressed && !event.isAltPressed) onQuitKey()
            if (event.reopensWindow()) return@Window true.also { DesktopWindows.reopen() }
            false
        },
    ) {
        LaunchedEffect(uiScale) { window.minimumSize = minimumSize(uiScale) }
        // Its size and place as they change, for Ctrl+Shift+T and the next start to open it there again.
        LaunchedEffect(state) {
            var placed = bounds ?: SavedWindow(state.size.width.value.roundToInt(), state.size.height.value.roundToInt())
            snapshotFlow { Triple(state.placement, state.size, state.position) }.collect { (placement, size, position) ->
                val (x, y) = if (position.isSpecified) position.x.value.roundToInt() to position.y.value.roundToInt() else null to null
                placed = placed.after(placement, size.width.value.roundToInt(), size.height.value.roundToInt(), x, y)
                DesktopWindows.placed(opened, placed)
            }
        }
        CompositionLocalProvider(LocalUriHandler provides SystemBrowser) {
            XtaNativeContent(app.graph, app.plugins, secondary)
            WindowCrash.TestCrash("post")
        }
    }
}

/** Ctrl+Shift+T: the window closed last opens again, as a browser's closed tab does; the key marked T's place on any layout ([layoutKey]). */
private fun KeyEvent.reopensWindow(): Boolean = type == KeyEventType.KeyDown && layoutKey(this) == Key.T && isCtrlPressed && isShiftPressed && !isAltPressed

/** The smallest a window may be at the interface size [scale] ([SavedWindow.minimum]), on the primary screen's work area. */
private fun minimumSize(scale: Double): Dimension {
    val area = screenArea()
    val (width, height) = SavedWindow.minimum(scale, area?.first ?: 0, area?.second ?: 0)
    return Dimension(width, height)
}

/** What the tray's New search opens, as the .desktop file's New search action does. */
private const val NEW_SEARCH_LINK = "https://x.com/search"

/** How long `--minimized` waits for a tray to show the icon before it opens the window after all. */
private const val TRAY_WAIT_MS = 4_000L

/**
 * The app made and started on a thread of its own ([begin]) while the main thread sets up the tray, the window's
 * files and the main window, which shows the screens once [app] is there rather than being made after it.
 */
private class AppStart(make: () -> DesktopApp) {
    private val task = FutureTask(make)
    private val ended = mutableStateOf(false)

    /** Whether the start has ended, either way. */
    val isDone: Boolean get() = task.isDone

    /** The app once its start has ended, else null; a composition reading it is composed again as it ends, and what failed fails there. */
    val app: DesktopApp? get() = if (ended.value) await() else null

    /** [app] for the main window's screens: null too when the start failed, which the application's own composition fails for. */
    val ready: DesktopApp? get() = if (ended.value) runCatching(::await).getOrNull() else null

    /** Makes and starts the app on the "app-start" thread. */
    fun begin() = Thread({
        task.run()
        ended.value = true
    }, "app-start").start()

    /** The app, waiting for its start; what failed doing it fails here, as it did before it moved off the main thread. */
    fun await(): DesktopApp = try {
        task.get()
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    }
}

/** Where [saved] was left, or the desktop's own place for a window when it has none. */
private fun savedPosition(saved: SavedWindow): WindowPosition {
    val x = saved.x ?: return WindowPosition.PlatformDefault
    val y = saved.y ?: return WindowPosition.PlatformDefault
    return WindowPosition(x.dp, y.dp)
}

/** Every screen's work area (without its panels), the primary first, in the window's units; none where there is no screen to ask. */
private fun screenAreas(): List<ScreenArea> = runCatching {
    if (GraphicsEnvironment.isHeadless()) return emptyList()
    val screens = GraphicsEnvironment.getLocalGraphicsEnvironment()
    val primary = screens.defaultScreenDevice
    val toolkit = Toolkit.getDefaultToolkit()
    (listOf(primary) + screens.screenDevices.filter { it != primary }).map { device ->
        val bounds = device.defaultConfiguration.bounds
        val insets = toolkit.getScreenInsets(device.defaultConfiguration)
        ScreenArea(bounds.x + insets.left, bounds.y + insets.top, bounds.width - insets.left - insets.right, bounds.height - insets.top - insets.bottom)
    }
}.getOrDefault(emptyList())

/** The primary screen's work area, in the window's units; null where there is no screen to ask. */
private fun screenArea(): Pair<Int, Int>? = runCatching {
    if (GraphicsEnvironment.isHeadless()) return null
    val area = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    area.width to area.height
}.getOrNull()
