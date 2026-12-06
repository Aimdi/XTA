package com.aimdi.xtanative.ui.home

import com.aimdi.xtanative.ui.media.VideoKey
import com.aimdi.xtanative.ui.media.VideoKeys
import com.aimdi.xtanative.ui.media.ViewerKey
import com.aimdi.xtanative.ui.media.ViewerKeys
import com.aimdi.xtanative.ui.saved.NoteKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The F1 list ([DesktopShortcuts]) against the keys the window answers
 * ([DesktopKeys.action]): every key a row names does what the row says, and
 * every key the window takes is in the list.
 */
class ShortcutsListTest {
    /** A key pressed with the modifiers held. */
    private data class Press(val key: DeskKey, val alt: Boolean, val ctrl: Boolean, val shift: Boolean) {
        /** Whether [other] is this key with no modifier this one lacks. */
        fun within(other: Press): Boolean =
            key == other.key && (!alt || other.alt) && (!ctrl || other.ctrl) && (!shift || other.shift)

        override fun toString(): String = listOfNotNull("Ctrl".takeIf { ctrl }, "Alt".takeIf { alt }, "Shift".takeIf { shift }, key.name).joinToString("+")
    }

    /** What the page is doing as the key comes: each state [DesktopKeys.action] tells apart. */
    private data class Moment(
        val focusInside: Boolean = false,
        val canGoBack: Boolean = true,
        val open: Boolean = false,
        val selecting: Boolean = false,
        val openIsRead: Boolean = false,
        val backOpen: Boolean = false,
    )

    private val moments = listOf(
        Moment(),
        Moment(canGoBack = false),
        Moment(open = true),
        Moment(open = true, openIsRead = true),
        Moment(selecting = true),
        Moment(focusInside = true),
        Moment(backOpen = true),
    )

    private fun Press.action(at: Moment): DeskAction = DesktopKeys.action(
        key, alt = alt, ctrl = ctrl, focusInside = at.focusInside, canGoBack = at.canGoBack, somethingOpen = at.open, shift = shift,
        selecting = at.selecting, openIsRead = at.openIsRead, backOpen = at.backOpen,
    )

    /** The keys the list draws as signs, and as words (by their text's name). */
    private val signs: Map<String, DeskKey> = mapOf(
        "F1" to DeskKey.F1, "F3" to DeskKey.F3, "F5" to DeskKey.F5, "F6" to DeskKey.F6, "F10" to DeskKey.F10,
        "?" to DeskKey.QUESTION, "/" to DeskKey.SLASH, "," to DeskKey.COMMA, "+" to DeskKey.PLUS, "−" to DeskKey.MINUS, "0" to DeskKey.ZERO,
        "←" to DeskKey.LEFT, "→" to DeskKey.RIGHT, "↑" to DeskKey.UP, "↓" to DeskKey.DOWN, "↵" to DeskKey.ENTER,
        "keys_esc" to DeskKey.ESCAPE, "keys_tab" to DeskKey.TAB, "keys_space" to DeskKey.SPACE, "keys_home" to DeskKey.HOME, "keys_end" to DeskKey.END,
        "keys_page_up" to DeskKey.PAGE_UP, "keys_page_down" to DeskKey.PAGE_DOWN, "keys_delete" to DeskKey.DELETE, "keys_menu" to DeskKey.MENU,
    ) + DeskKey.entries.filter { it.name.length == 1 }.associateBy { it.name }

    private val modifiers = setOf("keys_ctrl", "keys_alt", "keys_shift")

    private fun said(cap: KeyCap): String = when (cap) {
        is KeyCap.Named -> cap.name.key
        is KeyCap.Sign -> cap.sign
    }

    /** [combination] as a press of the window's keys; null where its key is none of them (the wheel). */
    private fun press(combination: List<KeyCap>): Press? {
        val names = combination.map(::said)
        val key = names.filter { it !in modifiers }.singleOrNull()?.let(signs::get) ?: return null
        return Press(key, alt = "keys_alt" in names, ctrl = "keys_ctrl" in names, shift = "keys_shift" in names)
    }

    /** What each row the window answers does, by the name of its text. */
    private val rowDoes: Map<String, Set<DeskAction>> = mapOf(
        "keys_help" to setOf(DeskAction.SHOW_KEYS),
        "keys_back" to setOf(DeskAction.BACK, DeskAction.CLOSE),
        "keys_forward" to setOf(DeskAction.FORWARD),
        "keys_go_home" to setOf(DeskAction.GO_HOME),
        "keys_refresh" to setOf(DeskAction.REFRESH),
        "keys_open_copied_link" to setOf(DeskAction.OPEN_PASTED_LINK),
        "keys_new" to setOf(DeskAction.CREATE),
        "keys_tabs" to setOf(DeskAction.NEXT_PAGE, DeskAction.PREVIOUS_PAGE),
        "keys_pages" to setOf(DeskAction.NEXT_PAGE, DeskAction.PREVIOUS_PAGE),
        "keys_columns" to setOf(DeskAction.NEXT_COLUMN, DeskAction.PREVIOUS_COLUMN),
        "keys_move" to setOf(DeskAction.ENTER_PAGE),
        "keys_regions" to setOf(DeskAction.OTHER_REGION),
        "keys_move_row" to setOf(DeskAction.MOVE_ROW_UP, DeskAction.MOVE_ROW_DOWN),
        "keys_undo" to setOf(DeskAction.UNDO),
        "settings_title" to setOf(DeskAction.OPEN_SETTINGS),
        "history_title" to setOf(DeskAction.OPEN_HISTORY),
        "keys_quit" to setOf(DeskAction.LEAVE_APP),
        "keys_search" to setOf(DeskAction.FIND, DeskAction.FIND_IN_PAGE),
        "keys_quick_switch" to setOf(DeskAction.QUICK_SWITCH),
        "keys_command_palette" to setOf(DeskAction.COMMAND_PALETTE),
        "keys_find_in_page" to setOf(DeskAction.FIND_IN_PAGE),
        "keys_find_match" to setOf(DeskAction.FIND_NEXT, DeskAction.FIND_PREVIOUS),
        "keys_next_post" to setOf(DeskAction.NEXT_ITEM, DeskAction.PREVIOUS_ITEM),
        "keys_feed_steps" to setOf(DeskAction.NEXT_PAGE, DeskAction.PREVIOUS_PAGE),
        "home_mark_all_read" to setOf(DeskAction.MARK_READ),
        "keys_post_open" to setOf(DeskAction.OPEN_POST),
        "keys_post_window" to setOf(DeskAction.POST_IN_WINDOW),
        "keys_post_author" to setOf(DeskAction.POST_AUTHOR),
        "keys_post_media" to setOf(DeskAction.POST_MEDIA),
        "keys_post_translate" to setOf(DeskAction.TRANSLATE_POST),
        "keys_post_like" to setOf(DeskAction.LIKE_POST),
        "keys_post_save" to setOf(DeskAction.SAVE_POST),
        "keys_post_link" to setOf(DeskAction.COPY_POST_LINK),
        "keys_post_menu" to setOf(DeskAction.POST_MENU),
        "keys_scroll_line" to setOf(DeskAction.LINE_UP, DeskAction.LINE_DOWN),
        "keys_scroll_screen" to setOf(DeskAction.SCREEN_UP, DeskAction.SCREEN_DOWN),
        "keys_scroll_ends" to setOf(DeskAction.TO_TOP, DeskAction.TO_END),
        "keys_text_size" to setOf(DeskAction.TEXT_BIGGER, DeskAction.TEXT_SMALLER, DeskAction.TEXT_RESET),
        "keys_interface_size" to setOf(DeskAction.UI_BIGGER, DeskAction.UI_SMALLER, DeskAction.UI_RESET),
        "keys_select_all" to setOf(DeskAction.SELECT_ALL),
        "keys_remove_selected" to setOf(DeskAction.REMOVE_SELECTED),
        "keys_leave_selection" to setOf(DeskAction.LEAVE_SELECTION),
    )

    /**
     * Rows whose keys something else answers: the window's digits and the
     * app's F11 and Ctrl+Shift+T, the search field's recent searches, the
     * note editor, and the media viewer's and video's own.
     */
    private val answeredElsewhere = setOf(
        "keys_tab_number", "keys_full_screen", "keys_reopen_window", "keys_recent_searches", "keys_note_save",
        "keys_viewer_pages", "media_copy_image", "media_save_as", "keys_viewer_menu",
        "keys_video", "keys_video_more", "keys_video_speed", "keys_video_jump", "keys_video_full_screen", "keys_photo_zoom", "keys_photo_move",
    )

    /** Keys of a row the window answers that its field answers instead: Enter in the find bar. */
    private val fieldKeys = mapOf(
        "keys_find_match" to setOf(Press(DeskKey.ENTER, alt = false, ctrl = false, shift = false), Press(DeskKey.ENTER, alt = false, ctrl = false, shift = true)),
    )

    /** Every combination the window's rows list, with what its row does. */
    private val listed: List<Pair<Press, Set<DeskAction>>> = DesktopShortcuts.all.flatMap { row ->
        val does = rowDoes[row.does.key] ?: return@flatMap emptyList()
        row.keys.mapNotNull(::press).filter { it !in fieldKeys[row.does.key].orEmpty() }.map { it to does }
    }

    @Test
    fun everyRowIsAnsweredByTheWindowOrNamedAsAnsweredElsewhere() {
        val rows = DesktopShortcuts.all.map { it.does.key }
        val unknown = rows.filter { it !in rowDoes && it !in answeredElsewhere }
        assertTrue(unknown.isEmpty(), "rows nothing answers: $unknown")
        assertEquals(emptySet(), (rowDoes.keys + answeredElsewhere) - rows.toSet(), "no answer kept for a row the list dropped")
    }

    @Test
    fun everyKeyTheWindowsRowsNameDoesWhatItsRowSays() {
        DesktopShortcuts.all.filter { it.does.key in rowDoes }.forEach { row ->
            val does = rowDoes.getValue(row.does.key)
            row.keys.forEach { combination ->
                val press = press(combination)
                if (press == null) {
                    assertTrue(combination.any { said(it) == "keys_wheel" }, "${row.does.key}: ${combination.map(::said)} is no key the window knows")
                    return@forEach
                }
                if (press in fieldKeys[row.does.key].orEmpty()) return@forEach
                val done = moments.map { press.action(it) }.toSet()
                assertTrue(done.any { it in does }, "${row.does.key}: $press does $done")
            }
        }
    }

    @Test
    fun everyKeyTheWindowTakesIsListed() {
        val keys = DeskKey.entries - DeskKey.OTHER - DeskKey.BACK
        val flags = listOf(false, true)
        val missing = keys.flatMap { key ->
            flags.flatMap { alt ->
                flags.flatMap { ctrl ->
                    flags.flatMap { shift ->
                        val press = Press(key, alt, ctrl, shift)
                        moments.mapNotNull { at ->
                            val action = press.action(at)
                            // Leaving a field is Esc's first step back; the list names it as going back.
                            val shown = action == DeskAction.NONE || action == DeskAction.LEAVE_FIELD ||
                                listed.any { (row, _) -> row.within(press) && row.action(at) == action }
                            if (shown) null else "$press does $action at $at"
                        }
                    }
                }
            }
        }.distinct()
        if (missing.isNotEmpty()) fail("keys the list leaves out:\n" + missing.joinToString("\n"))
    }

    @Test
    fun ctrlPageUpAndDownTurnTheTabsAsTheListSays() {
        val tabs = DesktopShortcuts.all.single { it.does.key == "keys_tabs" }.keys.mapNotNull(::press)
        assertTrue(Press(DeskKey.PAGE_DOWN, alt = false, ctrl = true, shift = false) in tabs)
        assertTrue(Press(DeskKey.PAGE_UP, alt = false, ctrl = true, shift = false) in tabs)
        assertEquals(DeskAction.NEXT_PAGE, Press(DeskKey.PAGE_DOWN, alt = false, ctrl = true, shift = false).action(Moment(focusInside = true)), "from a field too")
    }

    @Test
    fun theNoteEditorsRowNamesTheKeysThatSaveIt() {
        val keys = DesktopShortcuts.all.single { it.does.key == "keys_note_save" }.keys.map { combination -> combination.map(::said) }
        assertEquals(listOf(listOf("keys_ctrl", "S"), listOf("keys_ctrl", "↵")), keys)
        assertTrue(NoteKeys.saves(s = true, enter = false, ctrl = true, other = false))
        assertTrue(NoteKeys.saves(s = false, enter = true, ctrl = true, other = false))
    }

    /** The keys of the row whose text is [name], each pressed alone. */
    private fun rowKeys(name: String): List<String> =
        DesktopShortcuts.all.single { it.does.key == name }.keys.map { combination -> said(combination.single()) }

    /** What [key] does to a video full screen ([VideoKeys.of]); 0…9 is each digit. */
    private fun inFullScreen(key: String): List<VideoKey> = when (key) {
        "0…9" -> ('0'..'9').map { VideoKeys.of(escape = false, space = false, left = false, right = false, modified = false, typed = it) }
        else -> listOf(
            VideoKeys.of(
                escape = false, space = key == "keys_space", left = key == "←", right = key == "→", modified = false,
                letter = key.singleOrNull()?.takeIf { it.isLetter() }?.lowercaseChar(), home = key == "keys_home", end = key == "keys_end",
                typed = key.singleOrNull()?.takeIf { it == '<' || it == '>' },
            ),
        )
    }

    /** What [key] does to a video on the media viewer's page ([VideoKeys.onViewerPage]), where the arrows, Home and End are not the video's. */
    private fun onViewerPage(key: String): List<VideoKey> = when (key) {
        "0…9" -> ('0'..'9').map { VideoKeys.onViewerPage(space = false, letter = null, modified = false, typed = it) }
        else -> listOf(
            VideoKeys.onViewerPage(
                space = key == "keys_space", letter = key.singleOrNull()?.takeIf { it.isLetter() }?.lowercaseChar(), modified = false,
                typed = key.singleOrNull()?.takeIf { it == '<' || it == '>' },
            ),
        )
    }

    @Test
    fun theVideoRowsSayWhereTheirKeysWork() {
        listOf("keys_video", "keys_video_more", "keys_video_speed", "keys_video_jump").flatMap(::rowKeys).forEach { key ->
            assertTrue(VideoKey.NONE !in inFullScreen(key), "$key: full screen")
            assertTrue(VideoKey.NONE !in onViewerPage(key), "$key: in the viewer")
        }
        rowKeys("keys_video_full_screen").forEach { key ->
            assertTrue(VideoKey.NONE !in inFullScreen(key), "$key: full screen")
            assertEquals(listOf(VideoKey.NONE), onViewerPage(key), "$key: not the video's in the viewer")
            val page = ViewerKeys.of(
                escape = false, left = key == "←", right = key == "→", back = false, modified = false, home = key == "keys_home", end = key == "keys_end",
            )
            assertTrue(page in setOf(ViewerKey.PREVIOUS, ViewerKey.NEXT, ViewerKey.FIRST, ViewerKey.LAST), "$key turns the viewer's pages, not $page")
        }
    }

    @Test
    fun theViewersMenuRowNamesTheKeysThatOpenIt() {
        val keys = DesktopShortcuts.all.single { it.does.key == "keys_viewer_menu" }.keys.map { combination -> combination.map(::said) }
        assertEquals(listOf(listOf("keys_menu"), listOf("keys_shift", "F10")), keys)
        assertEquals(ViewerKey.MENU, ViewerKeys.of(escape = false, left = false, right = false, back = false, modified = false, menu = true))
    }
}
