package com.aimdi.xtanative.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState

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
