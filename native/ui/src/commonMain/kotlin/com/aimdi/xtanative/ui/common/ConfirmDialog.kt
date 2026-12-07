package com.aimdi.xtanative.ui.common

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.cancel
import org.jetbrains.compose.resources.stringResource

/**
 * The app's one yes-or-no question: [title], [text] under it when there is
 * one, and two text buttons, [confirm] and [dismiss] (Cancel unless named).
 * A [destructive] answer (delete, remove, discard, clear) is in the error
 * colour and never the default: the focus goes to [dismiss], as it does for
 * any question with [confirmIsDefault] false ([dialogDefault]).
 */
@Composable
internal fun ConfirmDialog(
    title: String,
    text: String?,
    confirm: String,
    dismiss: String = stringResource(Res.string.cancel),
    destructive: Boolean = false,
    confirmIsDefault: Boolean = !destructive,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text?.let { { Text(it) } },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = if (confirmIsDefault) Modifier.dialogDefault() else Modifier,
                colors = if (destructive) destructiveTextColors() else ButtonDefaults.textButtonColors(),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = if (confirmIsDefault) Modifier else Modifier.dialogDefault()) { Text(dismiss) } },
    )
}
