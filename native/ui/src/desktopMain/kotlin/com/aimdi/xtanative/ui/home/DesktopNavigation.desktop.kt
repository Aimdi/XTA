package com.aimdi.xtanative.ui.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.aimdi.xtanative.store.settings.AccessibilityPrefs
import com.aimdi.xtanative.store.settings.DesktopPrefs
import com.aimdi.xtanative.ui.common.ContextMenuKey
import com.aimdi.xtanative.ui.LocalSecondaryWindow
import com.aimdi.xtanative.ui.chrome.AppClosing
import com.aimdi.xtanative.ui.common.LayoutKeys
import com.aimdi.xtanative.ui.common.LocalSettingsStore
import com.aimdi.xtanative.ui.common.TextBlocks
import com.aimdi.xtanative.ui.common.TextSelectionKeys
import com.aimdi.xtanative.ui.common.shortcutKey
import com.aimdi.xtanative.ui.links.PastedLinks
import com.aimdi.xtanative.ui.links.takesDroppedLinks
import com.aimdi.xtanative.ui.post.LinkHover
import com.aimdi.xtanative.ui.post.LinkHoverPill
import com.aimdi.xtanative.ui.post.LocalLinkHover
import com.aimdi.xtanative.ui.saved.KeepNotices
import com.aimdi.xtanative.ui.saved.LocalKeeper
import com.aimdi.xtanative.ui.settings.SettingsChoices
import java.awt.event.MouseEvent
import javax.swing.SwingUtilities
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The window's keys and mouse on the way to the screens: the content's frame
 * keeps the focus whenever nothing inside it has it, so the keys always
 * arrive here first.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun DesktopNavigation(nav: NavHostController, openSearch: () -> Unit, openSettings: () -> Unit, openHome: () -> Unit, goForward: () -> Boolean, openHistory: () -> Unit, content: @Composable () -> Unit) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val inputModes = LocalInputModeManager.current
    val settingsStore = LocalSettingsStore.current
    val keeper = LocalKeeper.current
    val scope = rememberCoroutineScope()
    var hasFocus by remember { mutableStateOf(false) }
    var focusInside by remember { mutableStateOf(false) }
    // The fields in the page being typed in now: a focused field opens its text input while it has the focus.
    val typing = remember { intArrayOf(0) }
    // Whether the mouse pressed since the keyboard last moved the focus (Tab): what it left the focus on is no field to keep the keys.
    var clicked by remember { mutableStateOf(false) }
    // Whether the window took the last key pressed, so the character it types goes nowhere.
    var keyTaken by remember { mutableStateOf(false) }
    // The page's scroll for the key pressed, once the clicked control under it has left the key unused ([DesktopKeys.controlFirst]).
    val afterControl = remember { arrayOfNulls<DeskAction>(1) }
    // The key sent once more after the keys went into a place answering its own ([sendAgain]), so it is never sent a third time.
    val sentAgain = remember { arrayOfNulls<Any>(1) }
    var showKeys by remember { mutableStateOf(false) }
    // The Tab step being taken, until the next key: should it wrap to the frame, the frame hands it on ([DesktopKeys.tabStep]).
    val tabbing = remember { arrayOfNulls<TabStep>(1) }
    // Whether the frame is handing such a step on: it may go on after Tab is let go.
    val tabbingOn = remember { booleanArrayOf(false) }
    // Tab held as the window loses the focus: its release goes to the other window, so the step ends here.
    val window = LocalWindowInfo.current
    LaunchedEffect(window) { snapshotFlow { window.isWindowFocused }.collect { tabbing[0] = DesktopKeys.tabStepKept(tabbing[0], it) } }
    // A frame later: what gives the keys back is still leaving when it asks. The frame takes them only if
    // nothing in the page has since (a screen that focuses its field as it opens keeps it).
    // A sheet swapped for another in the same frame closes before the next opens: by the time the frame
    // would take the keys, the new sheet holds them, so it does not.
    val created = remember { arrayOfNulls<DesktopActions>(1) }
    val actions = remember {
        DesktopActions(refocus = { under ->
            scope.launch {
                delay(REFOCUS_AFTER_MS)
                val sheetOpen = created[0]?.sheetOpen() == true
                if (under != null || (!focusInside && !sheetOpen)) runCatching { (under ?: focus).requestFocus() }
            }
        }, takeKeys = {
            // From the page only: a sheet or an overlay keeps what it holds.
            scope.launch {
                delay(REFOCUS_AFTER_MS)
                val held = created[0]?.let { it.sheetOpen() || it.overlayHoldsKeys() } == true
                if (!held) runCatching { focus.requestFocus() }
            }
        }, screen = { nav.currentBackStackEntry }, tabbing = { tabbing[0] != null || tabbingOn[0] }).also { created[0] = it }
    }
    // What is drawn above this frame (a video full screen) reaches the actions through the root's host.
    val host = LocalDesktopActionsHost.current
    DisposableEffect(host, actions) {
        host.actions = actions
        onDispose { if (host.actions === actions) host.actions = null }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // A window of its own beside the main one closes with Ctrl+W, Esc and the back button on its first screen; the main window asks to quit.
    val closeWindow = LocalSecondaryWindow.current?.close
    val line = with(LocalDensity.current) { LINE.toPx() }
    // Drawn by the screens' frame ([QuickSwitchHost]), which knows the places it leads to.
    val switcher = remember(nav, actions) {
        QuickSwitchRequest(
            nav = nav,
            keysBack = { actions.keysToFrame() },
            onShowShortcuts = { showKeys = true },
            onRefresh = { actions.refresh() },
        )
    }

    fun act(action: DeskAction): Boolean = when (action) {
        DeskAction.LEAVE_FIELD -> {
            focus.requestFocus()
            true
        }
        DeskAction.CLOSE -> {
            actions.close()
            true
        }
        DeskAction.BACK -> nav.popBackStack()
        DeskAction.FORWARD -> goForward()
        DeskAction.REFRESH -> actions.refresh()
        DeskAction.PREVIOUS_PAGE -> actions.turn(-1)
        DeskAction.NEXT_PAGE -> actions.turn(1)
        // The frame holds the focus as a whole; Tab's own traversal does not go into it. Tab goes to the page beside
        // the window's navigation, which stands first in the window; Shift+Tab, the way back, to the page's last control.
        // Tab after j or k goes on from the post they marked, as a browser's Tab goes on from where the page was clicked.
        DeskAction.ENTER_PAGE -> when {
            tabbing[0] == TabStep.BACKWARD -> actions.enterPageEnd() == true || focusManager.moveFocus(FocusDirection.Enter)
            else -> actions.tabToMarked() || actions.enterPage() == true || focusManager.moveFocus(FocusDirection.Enter)
        }
        DeskAction.LEAVE_APP -> {
            AppClosing.ask()
            true
        }
        DeskAction.FIND -> {
            if (!actions.find()) openSearch()
            true
        }
        // Over the opened post's card, only its own find bar: the search stays for the page under it.
        DeskAction.FIND_IN_PAGE -> when {
            actions.findInPage() -> true
            actions.somethingOpen() -> false
            else -> act(DeskAction.FIND)
        }
        DeskAction.FIND_NEXT -> actions.findStep(1)
        DeskAction.FIND_PREVIOUS -> actions.findStep(-1)
        DeskAction.TEXT_BIGGER, DeskAction.TEXT_SMALLER, DeskAction.TEXT_RESET, DeskAction.UI_BIGGER, DeskAction.UI_SMALLER, DeskAction.UI_RESET -> {
            scope.launch {
                settingsStore.update { settings ->
                    when (action) {
                        in UI_SIZES -> settings.with(DesktopPrefs.uiScale, DesktopKeys.uiScaled(settings[DesktopPrefs.uiScale], action, DesktopPrefs.UI_SCALES))
                        else -> settings.with(AccessibilityPrefs.textScale, DesktopKeys.textScaled(settings[AccessibilityPrefs.textScale], action, TEXT_SCALES))
                    }
                }
                // A field the new size lays out afresh (Search's, moving under its bar) loses the focus: the keys come back here.
                delay(REFOCUS_AFTER_MS)
                actions.keysToFrame()
            }
            true
        }
        DeskAction.LINE_UP, DeskAction.LINE_DOWN, DeskAction.SCREEN_UP, DeskAction.SCREEN_DOWN, DeskAction.TO_TOP, DeskAction.TO_END,
        DeskAction.NEXT_ITEM, DeskAction.PREVIOUS_ITEM ->
            when (val list = actions.readList()) {
                is LazyListState -> {
                    if (action == DeskAction.NEXT_ITEM || action == DeskAction.PREVIOUS_ITEM) {
                        // From the post marked: where nothing is left to go to, the mark stays.
                        actions.keyStep(list, action == DeskAction.NEXT_ITEM)?.let { keyed ->
                            actions.unmarkPost()
                            scope.launch {
                                when (val step = keyed.step) {
                                    is DesktopKeys.KeyStep.ToPost -> {
                                        list.animateScrollBy(step.by.toFloat())
                                        keyed.post?.let(actions::markPost)
                                    }
                                    // Where j and k land, the post the keys then act on is marked.
                                    is DesktopKeys.KeyStep.ToItem -> actions.markPostIn(list, list.stepTo(step))
                                }
                            }
                        }
                    } else {
                        actions.unmarkPost()
                        scope.launch { list.moveFor(action, line) }
                    }
                    true
                }
                is ScrollState -> DesktopKeys.scrolledTo(action, list.value, list.maxValue, list.viewportSize, line)?.let { target ->
                    actions.unmarkPost()
                    scope.launch { list.moveTo(action, target) }
                    true
                } ?: false
                else -> false
            }
        // Not past a sheet open over the page, which holds no keys of its own.
        DeskAction.OPEN_POST, DeskAction.LIKE_POST, DeskAction.SAVE_POST, DeskAction.COPY_POST_LINK, DeskAction.POST_MENU,
        DeskAction.POST_AUTHOR, DeskAction.POST_IN_WINDOW, DeskAction.POST_MEDIA, DeskAction.TRANSLATE_POST ->
            !actions.sheetOpen() && actions.onPost { keys ->
                when (action) {
                    DeskAction.OPEN_POST -> keys.open()
                    DeskAction.LIKE_POST -> keys.like()
                    DeskAction.SAVE_POST -> keys.save()
                    DeskAction.COPY_POST_LINK -> keys.copyLink()
                    DeskAction.POST_AUTHOR -> keys.author()
                    DeskAction.POST_IN_WINDOW -> keys.inWindow()
                    DeskAction.POST_MEDIA -> keys.media()
                    DeskAction.TRANSLATE_POST -> keys.translate()
                    else -> keys.menu()
                }
            }
        // Read off the window's thread; Ctrl+V outside a field has nothing else to do, so the key is taken either way.
        DeskAction.OPEN_PASTED_LINK -> {
            scope.launch { PastedLinks.open() }
            true
        }
        DeskAction.GO_HOME -> {
            openHome()
            true
        }
        DeskAction.NEXT_COLUMN -> actions.stepColumn(1)
        DeskAction.PREVIOUS_COLUMN -> actions.stepColumn(-1)
        DeskAction.OPEN_SETTINGS -> {
            openSettings()
            true
        }
        DeskAction.OPEN_HISTORY -> {
            openHistory()
            true
        }
        DeskAction.SHOW_KEYS -> {
            showKeys = true
            true
        }
        DeskAction.MARK_READ -> actions.markRead()
        DeskAction.QUICK_SWITCH -> {
            switcher.show()
            true
        }
        DeskAction.COMMAND_PALETTE -> {
            switcher.show("> ")
            true
        }
        // From the navigation beside the screens back to the page: the frame takes the keys, its reading keys at work at once.
        DeskAction.OTHER_REGION -> actions.otherRegion { focus.requestFocus() }
        DeskAction.CREATE -> actions.create()
        DeskAction.UNDO -> KeepNotices.undo(KeepNotices.shown.value, keeper::keep)
        DeskAction.SELECT_ALL -> actions.selectAll()
        DeskAction.REMOVE_SELECTED -> actions.removeSelected()
        DeskAction.LEAVE_SELECTION -> actions.leaveSelection()
        DeskAction.MOVE_ROW_UP -> actions.moveRow(up = true)
        DeskAction.MOVE_ROW_DOWN -> actions.moveRow(up = false)
        DeskAction.NONE -> false
    }

    fun onKey(event: KeyEvent): Boolean {
        // The character a key the window took types (Ctrl+= types =) is not typed into a field as well.
        // Its step is taken while Tab is down: what takes the focus later never takes it on.
        if (event.type == KeyEventType.KeyUp) tabbing[0] = null
        if (event.type == KeyEventType.Unknown && LayoutKeys.ctrlTypesNothing(event.utf16CodePoint, event.isCtrlPressed, event.isAltPressed)) return true
        if (event.type != KeyEventType.KeyDown) return event.type != KeyEventType.KeyUp && keyTaken
        afterControl[0] = null
        // Tab and F6 move the focus with the keyboard: where it lands keeps the keys, as before any click. The window
        // moves it itself (into the page, to the other region), so it tells Compose the keyboard is in use, as Compose's
        // own Tab does: after a click Compose holds the pointer's mode, and drops the focus it is told of from the
        // lighting of the first control reached (Home's picker after Retry), which then showed no ring.
        if (event.key == Key.Tab || event.key == Key.F6) {
            clicked = false
            inputModes.requestInputMode(InputMode.Keyboard)
        }
        // Letters and digits by where they sit when the layout names them otherwise ([shortcutKey]): Ctrl+1 on a French keyboard, j on a Russian one.
        val pressed = shortcutKey(event)
        tabbing[0] = DesktopKeys.tabStep(deskKey(pressed), event.isShiftPressed, event.isCtrlPressed, event.isAltPressed)
        // Ctrl and a digit go to that tab, as a browser's do, from a field too; not under something open over the page.
        TAB_DIGITS[pressed]?.let { digit ->
            if (event.isCtrlPressed && !event.isAltPressed && !event.isShiftPressed && !actions.overlayHoldsKeys() && !actions.somethingOpen()) {
                keyTaken = actions.jump(digit)
                return keyTaken
            }
        }
        // Ctrl+A in the text block clicked into (an opened post, a bio, an article) selects all of its text, as in a field.
        if (TextSelectionKeys.selectsAll(pressed, event.type, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed, event.isMetaPressed) &&
            TextBlocks.selectAllInFocused()
        ) {
            keyTaken = true
            return true
        }
        val canGoBack = nav.previousBackStackEntry != null
        val key = deskKey(pressed)
        val action = DesktopKeys.action(
            key, event.isAltPressed, event.isCtrlPressed, DesktopKeys.keysInside(focusInside, typing[0] > 0, clicked), canGoBack, rtl, actions.somethingOpen(), event.isShiftPressed,
            selecting = actions.selecting(), openIsRead = actions.openIsRead(), focusHeld = focusInside, backOpen = actions.backOpen(),
            // A button reached with Tab (the opened post's Back) lets Esc go back at once; a field or the navigation is left first.
            leavesFirst = typing[0] > 0 || actions.inRegion(),
        )
        // A search field's first Esc drops the recent search it highlighted; the next leaves the field.
        if (action == DeskAction.LEAVE_FIELD && actions.escapeInField()) {
            keyTaken = true
            return true
        }
        if (closeWindow != null && !actions.overlayHoldsKeys() &&
            DesktopKeys.closesWindow(key, event.isAltPressed, event.isCtrlPressed, event.isShiftPressed, action)
        ) {
            keyTaken = true
            closeWindow()
            return true
        }
        // A slider or switch clicked on a page that scrolls as a whole has the key first; the page scrolls only if it went unused.
        if (!actions.overlayHoldsKeys() && DesktopKeys.controlFirst(action, focusHeld = focusInside, wholePage = actions.readList() is ScrollState)) {
            afterControl[0] = action
            keyTaken = false
            return false
        }
        // A plugin's page the keys go to answers them first (its grid's j and k); what it leaves unused comes back ([onTyped]).
        // Not inside it yet: the keys go into it, and the key is sent again, for it to answer.
        val own = actions.ownKeysPlace()?.takeIf { !actions.overlayHoldsKeys() && DesktopKeys.ownKeysFirst(action) }
        if (own != null) {
            if (own.holds()) {
                afterControl[0] = action
                keyTaken = false
                return false
            }
            if (event.nativeKeyEvent !== sentAgain[0] && own.enter()) {
                sentAgain[0] = sendAgain(event)
                keyTaken = true
                return true
            }
        }
        // The media viewer's Esc closes it at once, rather than first taking the focus from it as from a field; Ctrl+Q still quits.
        keyTaken = DesktopKeys.windowActs(action, actions.overlayHoldsKeys()) && act(action)
        return keyTaken
    }

    // A / or ? is the character typed, on any layout (Shift+7 on a German one), and only one no field has typed reaches here.
    // A scrolling key the clicked control left unused comes back here too, and moves the page ([afterControl]).
    fun onTyped(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyDown) {
            val action = afterControl[0] ?: return false
            afterControl[0] = null
            keyTaken = act(action)
            return keyTaken
        }
        if (event.type == KeyEventType.KeyUp) return false
        val key = when (event.utf16CodePoint) {
            '/'.code -> DeskKey.SLASH
            '?'.code -> DeskKey.QUESTION
            else -> return false
        }
        val action = DesktopKeys.action(key, event.isAltPressed, event.isCtrlPressed, focusInside = false, nav.previousBackStackEntry != null, rtl, actions.somethingOpen(), event.isShiftPressed)
        if (actions.overlayHoldsKeys()) return false
        return act(action)
    }

    val frameOrigin = remember { arrayOf(Offset.Zero) }
    // This window's link under the pointer, its address shown in a pill at the frame's foot.
    val linkHover = remember { LinkHover() }
    CompositionLocalProvider(LocalDesktopActions provides actions, LocalLinkHover provides linkHover, LocalQuickSwitch provides switcher) {
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { frameOrigin[0] = it.positionInWindow() }
                .pointerInput(actions) {
                    // After the lists had the event ([DesktopActions.point]): the pointer's place in the window, from every move.
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            if (event.type == PointerEventType.Scroll) actions.scrolled()
                            if (event.type == PointerEventType.Move || event.type == PointerEventType.Enter) {
                                event.changes.firstOrNull()?.let {
                                    actions.pointerAt(frameOrigin[0] + it.position)
                                    linkHover.moved(it.position)
                                }
                            }
                        }
                    }
                }
                .pointerInput(nav) {
                    var wheeled = 0f
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Press) {
                                clicked = true
                                tabbing[0] = null
                                // On X11 the side buttons come as AWT's 6 and 7, which Compose does not name; its back and forward
                                // (AWT's 4 and 5) are a sideways scroll there, and are not taken for them ([DesktopKeys.pressedSide]).
                                val awtButton = (event.nativeEvent as? MouseEvent)?.button
                                when (DesktopKeys.pressedSide(awtButton, event.buttons.isBackPressed, event.buttons.isForwardPressed)) {
                                    SideButton.BACK -> {
                                        val back = DesktopKeys.mouseBack(nav.previousBackStackEntry != null, actions.somethingOpen() || actions.backOpen(), closeWindow != null)
                                        if (back == DeskAction.LEAVE_APP && closeWindow != null) closeWindow() else act(back)
                                    }
                                    SideButton.FORWARD -> act(DeskAction.FORWARD)
                                    null -> Unit
                                }
                            }
                            // Ctrl and the wheel size the text, as Ctrl and +/- do; the page under it does not scroll meanwhile.
                            // Over the media viewer the wheel is its own (zoom).
                            if (event.type == PointerEventType.Scroll && event.keyboardModifiers.isCtrlPressed && !actions.overlayHoldsKeys()) {
                                val delta = event.changes.fold(0f) { sum, change -> sum + change.scrollDelta.y }
                                val (left, action) = DesktopKeys.wheelText(wheeled, delta)
                                wheeled = left
                                if (action != DeskAction.NONE) act(action)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
                .takesDroppedLinks()
                .onPreviewKeyEvent(::onKey)
                .onKeyEvent(::onTyped)
                .onFocusChanged { state ->
                    // What had the keys inside the page went away with them (a button that closed what it was on):
                    // the frame takes them back, so they never wait for a click. Not as Tab wraps round, which lets go
                    // of the focus for a moment: the keys would go back to an overlay's own focus, a stop showing nothing.
                    if (hasFocus && !state.hasFocus && !actions.tabStepping()) actions.keysToFrame()
                    hasFocus = state.hasFocus
                    focusInside = state.hasFocus && !state.isFocused
                    // Tab ran off the end of the page's order and wrapped to the frame, which shows nothing:
                    // the same step goes on, once, after the move that brought it here is done.
                    val step = tabbing[0]
                    if (state.isFocused && step != null) {
                        tabbing[0] = null
                        tabbingOn[0] = true
                        scope.launch {
                            try {
                                // Back round beside the navigation: to the page's last control, as Previous from the frame finds nothing.
                                val back = step != TabStep.FORWARD && actions.enterPageEnd() == true
                                if (!back) focusManager.moveFocus(if (step == TabStep.FORWARD) FocusDirection.Next else FocusDirection.Previous)
                            } finally {
                                tabbingOn[0] = false
                            }
                        }
                    }
                }
                .focusRequester(focus)
                .focusable(),
        ) {
            InterceptPlatformTextInput(interceptor = { request, next ->
                typing[0]++
                try {
                    next.startInputMethod(request)
                } finally {
                    typing[0]--
                }
            }) {
                content()
            }
            LinkHoverPill(linkHover)
        }
    }
    if (showKeys) {
        ShortcutsDialog(onDismiss = {
            showKeys = false
            actions.keysToFrame()
        })
    }

    // The frame takes the focus when nothing has it: at the start, and once the screen that had it is gone.
    // Only after the screens change, so a sheet's own field is never robbed of it.
    LaunchedEffect(nav) {
        nav.currentBackStackEntryFlow.collect {
            delay(FOCUS_SETTLE_MS)
            if (!hasFocus) runCatching { focus.requestFocus() }
        }
    }
}

/**
 * [event] sent to the window once more, after this one is done: the focus
 * moved meanwhile, and what has it now answers it. The copy sent; null when
 * [event] came from no window.
 */
private fun sendAgain(event: KeyEvent): Any? {
    val awt = event.nativeKeyEvent as? java.awt.event.KeyEvent ?: return null
    val source = awt.component ?: return null
    val copy = java.awt.event.KeyEvent(source, awt.id, awt.`when`, awt.modifiersEx, awt.keyCode, awt.keyChar, awt.keyLocation)
    SwingUtilities.invokeLater { source.dispatchEvent(copy) }
    return copy
}

/** The keys' changes of the interface size rather than the text's. */
private val UI_SIZES = setOf(DeskAction.UI_BIGGER, DeskAction.UI_SMALLER, DeskAction.UI_RESET)

/** The text sizes the keys move between: the Accessibility slider's. */
private val TEXT_SCALES = SettingsChoices.TEXT_SCALE_MIN.toDouble()..SettingsChoices.TEXT_SCALE_MAX.toDouble()

/** Long enough for an overlay that gave the keys back to be gone. */
private const val REFOCUS_AFTER_MS = 50L

/** How far ↑ and ↓ move a list: about a line of a post and a half. */
internal val LINE = 64.dp

/** [action] done to the list, eased as the wheel's own moves are (j and k: [stepTo]). */
internal suspend fun LazyListState.moveFor(action: DeskAction, line: Float) {
    val screen = layoutInfo.viewportSize.height * (1 - DesktopKeys.SCREEN_KEPT)
    when (action) {
        DeskAction.LINE_UP -> animateScrollBy(-line)
        DeskAction.LINE_DOWN -> animateScrollBy(line)
        DeskAction.SCREEN_UP -> animateScrollBy(-screen)
        DeskAction.SCREEN_DOWN -> animateScrollBy(screen)
        DeskAction.TO_TOP -> scrollToItem(0)
        DeskAction.TO_END -> layoutInfo.totalItemsCount.takeIf { it > 0 }?.let { scrollToItem(it - 1) }
        else -> Unit
    }
}

/** j or k's [step] to an item's start ([DesktopKeys.itemStep]), eased as the wheel's own moves are; the item it went to. */
private suspend fun LazyListState.stepTo(step: DesktopKeys.KeyStep.ToItem): Int {
    animateScrollToItem(step.index, step.offset)
    // Tabs in their own place before the step stick on the way, over the post's start: it comes out from under them.
    val covered = DesktopKeys.coveredAfterStep(layoutInfo.visibleItemsInfo.map { DesktopKeys.ShownItem(it.index, it.offset, it.size) }, step.index)
    if (covered > 0) animateScrollBy(-covered.toFloat())
    return step.index
}

/** A page that scrolls as a whole to [target] ([DesktopKeys.scrolledTo]): at once to its start or end, as a list's Home and End go; eased otherwise. */
internal suspend fun ScrollState.moveTo(action: DeskAction, target: Int) {
    if (action == DeskAction.TO_TOP || action == DeskAction.TO_END) scrollTo(target) else animateScrollTo(target)
}

/** Longer than a screen's slide, by which time a screen that focuses a field has done so. */
private const val FOCUS_SETTLE_MS = 400L

/** The digit keys Ctrl takes to a tab ([DesktopKeys.pageAt]), on the main keys and the number pad. */
private val TAB_DIGITS: Map<Key, Int> = mapOf(
    Key.One to 1, Key.Two to 2, Key.Three to 3, Key.Four to 4, Key.Five to 5, Key.Six to 6, Key.Seven to 7, Key.Eight to 8, Key.Nine to 9,
    Key.NumPad1 to 1, Key.NumPad2 to 2, Key.NumPad3 to 3, Key.NumPad4 to 4, Key.NumPad5 to 5, Key.NumPad6 to 6, Key.NumPad7 to 7, Key.NumPad8 to 8, Key.NumPad9 to 9,
)

internal fun deskKey(key: Key): DeskKey = when (key) {
    Key.Escape -> DeskKey.ESCAPE
    Key.DirectionLeft -> DeskKey.LEFT
    Key.DirectionRight -> DeskKey.RIGHT
    Key.F5 -> DeskKey.F5
    Key.R -> DeskKey.R
    Key.Back -> DeskKey.BACK
    Key.DirectionUp -> DeskKey.UP
    Key.DirectionDown -> DeskKey.DOWN
    Key.PageUp -> DeskKey.PAGE_UP
    Key.PageDown -> DeskKey.PAGE_DOWN
    Key.Spacebar -> DeskKey.SPACE
    Key.MoveHome -> DeskKey.HOME
    Key.MoveEnd -> DeskKey.END
    Key.Tab -> DeskKey.TAB
    Key.Q -> DeskKey.Q
    Key.F -> DeskKey.F
    Key.F1 -> DeskKey.F1
    Key.F3 -> DeskKey.F3
    Key.F6 -> DeskKey.F6
    Key.Comma -> DeskKey.COMMA
    Key.H -> DeskKey.H
    Key.W -> DeskKey.W
    Key.J -> DeskKey.J
    Key.V -> DeskKey.V
    Key.K -> DeskKey.K
    Key.A -> DeskKey.A
    Key.Delete -> DeskKey.DELETE
    Key.Enter, Key.NumPadEnter -> DeskKey.ENTER
    Key.O -> DeskKey.O
    Key.L -> DeskKey.L
    Key.B -> DeskKey.B
    Key.C -> DeskKey.C
    Key.F10 -> DeskKey.F10
    Key.N -> DeskKey.N
    Key.Z -> DeskKey.Z
    Key.U -> DeskKey.U
    Key.T -> DeskKey.T
    Key.M -> DeskKey.M
    Key.P -> DeskKey.P
    ContextMenuKey -> DeskKey.MENU
    Key.Plus, Key.Equals, Key.NumPadAdd -> DeskKey.PLUS
    Key.Minus, Key.NumPadSubtract -> DeskKey.MINUS
    Key.Zero, Key.NumPad0 -> DeskKey.ZERO
    else -> DeskKey.OTHER
}
