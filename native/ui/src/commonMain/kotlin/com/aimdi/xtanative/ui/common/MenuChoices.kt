package com.aimdi.xtanative.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A menu row that is one of several choices (a sort order, a width, a
 * source), for a screen reader: [chosen] says it is the one in force, as
 * the check beside it shows the eye, so the check itself is drawn without a
 * description. [role] is a radio button's, one of a set, unless the row
 * moves to something else (a section) rather than sets a choice.
 */
internal fun Modifier.menuChoice(chosen: Boolean, role: Role? = Role.RadioButton): Modifier = semantics {
    selected = chosen
    role?.let { this.role = it }
}

/**
 * A menu row that switches something on or off on its own (media only, an
 * unread count), for a screen reader: [on] is told as a check box's state,
 * as the check beside it shows the eye.
 */
internal fun Modifier.menuToggle(on: Boolean): Modifier = semantics {
    toggleableState = ToggleableState(on)
    role = Role.Checkbox
}

/** How much room a menu row's label keeps above and below once it wraps. */
internal object MenuLines {
    /** Material's menu row, which a label of one line is centred in. */
    val Row = 48.dp

    /** The least room a wrapped label keeps, however large the text. */
    val Least = 8.dp

    /** The room a label of one [line] has above and below it in [Row]: what a wrapped one is given, and never less than [Least]. */
    fun padding(line: Dp): Dp = ((Row - line) / 2).coerceAtLeast(Least)
}

/**
 * A menu row's label. Material centres a label of one line in its row and
 * gives one that wraps (large text, a narrow menu) no room at all, so two
 * such rows read as one block: a wrapped label keeps above and below it
 * what a label of one line has ([MenuLines.padding]). A row of one line is
 * as tall as it was.
 */
@Composable
internal fun MenuLabel(text: String) {
    var wrapped by remember { mutableStateOf(false) }
    val height = LocalTextStyle.current.lineHeight
    val line = with(LocalDensity.current) { if (height.isSp) height.toDp() else MenuLines.Row }
    Text(
        text,
        onTextLayout = { wrapped = it.lineCount > 1 },
        modifier = if (wrapped) Modifier.padding(vertical = MenuLines.padding(line)) else Modifier,
    )
}
