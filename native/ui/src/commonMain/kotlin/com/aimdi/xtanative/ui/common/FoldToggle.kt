package com.aimdi.xtanative.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics

/**
 * A row that opens what is folded under it, and folds it again, on a press
 * ([onToggle]): a button to a screen reader, which hears whether it is
 * [open] from the expand or collapse it offers, as a fold should say.
 */
internal fun Modifier.foldToggle(open: Boolean, onToggle: () -> Unit): Modifier =
    clickable(role = Role.Button, onClick = onToggle).semantics {
        if (open) {
            collapse {
                onToggle()
                true
            }
        } else {
            expand {
                onToggle()
                true
            }
        }
    }
