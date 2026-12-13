package com.aimdi.xtanative.ui.chrome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.core.x.http.OkHttpXHttp
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.store.settings.GeneralPrefs
import com.aimdi.xtanative.store.settings.UpdatePrefs
import com.aimdi.xtanative.ui.common.pointerOnlyFocus
import com.aimdi.xtanative.ui.common.rememberCopyText
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.chrome_update_available
import com.aimdi.xtanative.ui.generated.resources.chrome_update_copy
import com.aimdi.xtanative.ui.generated.resources.chrome_update_download
import com.aimdi.xtanative.ui.generated.resources.chrome_update_install_package
import com.aimdi.xtanative.ui.generated.resources.chrome_update_install_tarball
import com.aimdi.xtanative.ui.generated.resources.chrome_update_now
import com.aimdi.xtanative.ui.generated.resources.chrome_update_skip
import com.aimdi.xtanative.ui.generated.resources.chrome_update_view
import com.aimdi.xtanative.ui.generated.resources.chrome_update_view_version
import com.aimdi.xtanative.ui.generated.resources.dismiss
import com.aimdi.xtanative.ui.generated.resources.loading
import com.aimdi.xtanative.ui.generated.resources.posts_copied
import com.aimdi.xtanative.ui.generated.resources.settings_sync_network_error
import com.aimdi.xtanative.ui.generated.resources.settings_sync_up_to_date
import com.aimdi.xtanative.ui.links.LocalLinks
import com.aimdi.xtanative.ui.settings.NavigationRow
import com.aimdi.xtanative.ui.speech.VoiceSources
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The check runs once a launch, as XTA's _updateDialogShown keeps it: not again for a screen made anew. */
private val checked = AtomicBoolean(false)

/** The file that updates this install: Android's APK, or the desktop's tarball or package, by where it runs from. */
@Composable
internal expect fun updateFile(): UpdateFile

/** Once per launch, after onboarding. Only the automatic check respects skipped versions. */
@Composable
fun UpdateCheck() {
    val graph = LocalGraph.current
    val settings by graph.settings.state.collectAsStateWithLifecycle()
    val due = settings?.let { it[GeneralPrefs.checkForUpdates] && it[GeneralPrefs.introSeen] } == true
    val file = updateFile()
    var offered by remember { mutableStateOf<NativeRelease?>(null) }
    LaunchedEffect(due) {
        if (!due || !checked.compareAndSet(false, true)) return@LaunchedEffect
        val installedTag = System.getProperty(VoiceSources.RELEASE_TAG_PROPERTY).orEmpty()
        val skipped = settings?.get(UpdatePrefs.skippedTag).orEmpty()
        offered = NativeUpdates.check(OkHttpXHttp(), file, installedTag, graph.version)?.takeIf { NativeUpdates.offered(it, skipped) }
    }
    offered?.let { ReleaseOffer(it, file) { offered = null } }
}

/** Explicit checks work with startup checks disabled and can revisit a skipped release. */
@Composable
internal fun ManualUpdateRow() {
    val graph = LocalGraph.current
    val file = updateFile()
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<StringResource?>(null) }
    var offered by remember { mutableStateOf<NativeRelease?>(null) }
    NavigationRow(
        title = stringResource(Res.string.chrome_update_now),
        description = status?.let { stringResource(it) } ?: graph.version,
        enabled = status != Res.string.loading,
        chevron = false,
    ) {
        status = Res.string.loading
        scope.launch {
            val installed = System.getProperty(VoiceSources.RELEASE_TAG_PROPERTY).orEmpty()
            val latest = NativeUpdates.latest(OkHttpXHttp(), file, installed)
            status = when {
                latest == null -> Res.string.settings_sync_network_error
                NativeUpdates.isNewer(latest, installed, graph.version) -> {
                    offered = latest
                    null
                }
                else -> Res.string.settings_sync_up_to_date
            }
        }
    }
    offered?.let { ReleaseOffer(it, file) { offered = null } }
}

@Composable
private fun ReleaseOffer(release: NativeRelease, file: UpdateFile, onDismiss: () -> Unit) {
    val graph = LocalGraph.current
    val skip = {
        graph.keep { graph.settings.set(UpdatePrefs.skippedTag, release.tag) }
        onDismiss()
    }
    val asset = release.apk
    if (file == UpdateFile.APK && asset != null) {
        ApkOffer(release, asset, skip, onDismiss)
        return
    }
    val command = release.fileNameFor(file)?.let { NativeUpdates.installCommand(file, it) }
    UpdateOffer(release, release.fileFor(file), command?.let { file to it }, skip, onDismiss)
}

@Composable
private fun UpdateOffer(release: NativeRelease, file: String?, install: Pair<UpdateFile, String>?, onSkip: () -> Unit, onDismiss: () -> Unit) {
    val links = LocalLinks.current
    val copyText = rememberCopyText()
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.chrome_update_available)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.chrome_update_view_version, release.version.joinToString(".")))
                install?.let { (kind, command) ->
                    Text(stringResource(if (kind == UpdateFile.PACKAGE) Res.string.chrome_update_install_package else Res.string.chrome_update_install_tarball))
                    SelectionContainer(Modifier.pointerOnlyFocus()) { Text(command, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                    TextButton(onClick = {
                        copyText(command)
                        copied = true
                    }) { Text(stringResource(if (copied) Res.string.posts_copied else Res.string.chrome_update_copy)) }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onSkip) { Text(stringResource(Res.string.chrome_update_skip)) }
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.dismiss)) }
        },
        confirmButton = {
            TextButton(onClick = {
                links?.openOutside(release.page)
                onDismiss()
            }) { Text(stringResource(Res.string.chrome_update_view)) }
            if (file != null) {
                TextButton(onClick = {
                    links?.openOutside(file)
                    onDismiss()
                }) { Text(stringResource(Res.string.chrome_update_download)) }
            }
        },
    )
}
