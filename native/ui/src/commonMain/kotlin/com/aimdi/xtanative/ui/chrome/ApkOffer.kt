package com.aimdi.xtanative.ui.chrome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.ui.common.currentLocale
import com.aimdi.xtanative.ui.generated.resources.*
import com.aimdi.xtanative.ui.links.LocalLinks
import java.io.File
import java.text.NumberFormat
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal interface ApkInstaller {
    suspend fun prepare(asset: ApkAsset, progress: (Float) -> Unit): File
    fun allowed(): Boolean
    fun requestPermission()
    fun install(file: File)
}

@Composable
internal expect fun rememberApkInstaller(onPermission: (Boolean) -> Unit): ApkInstaller?

@Composable
internal fun ApkOffer(release: NativeRelease, asset: ApkAsset, onSkip: () -> Unit, onDismiss: () -> Unit) {
    val links = LocalLinks.current
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var ready by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf<StringResource?>(null) }
    var permissionNeeded by remember { mutableStateOf(false) }
    val installer = rememberApkInstaller { granted -> permissionNeeded = !granted } ?: return
    DisposableEffect(asset) {
        onDispose { ready?.delete() }
    }
    LaunchedEffect(downloading) {
        if (!downloading) return@LaunchedEffect
        try {
            ready = installer.prepare(asset) { progress = it }
            permissionNeeded = !installer.allowed()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = if (e is InvalidUpdate) Res.string.chrome_update_invalid else Res.string.downloads_failed
        } finally {
            downloading = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.chrome_update_available)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(asset.version, style = MaterialTheme.typography.titleMedium)
                if (downloading) {
                    val percent = NumberFormat.getPercentInstance(currentLocale()).format(progress.toDouble())
                    Text(stringResource(Res.string.plugin_downloading, percent))
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                } else {
                    if (permissionNeeded) Text(stringResource(Res.string.chrome_update_permission))
                    error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { links?.openOutside(release.page) }) {
                        Text(stringResource(Res.string.chrome_update_view))
                    }
                }
            }
        },
        dismissButton = {
            if (!downloading && ready == null) {
                TextButton(onClick = onSkip) { Text(stringResource(Res.string.chrome_update_skip)) }
            }
            TextButton(onClick = onDismiss) { Text(stringResource(if (downloading) Res.string.cancel else Res.string.dismiss)) }
        },
        confirmButton = {
            val file = ready
            if (file != null) {
                TextButton(onClick = {
                    error = null
                    try {
                        if (!file.isFile) {
                            ready = null
                            permissionNeeded = false
                            error = Res.string.downloads_failed
                        } else if (!installer.allowed()) {
                            permissionNeeded = true
                            installer.requestPermission()
                        } else {
                            installer.install(file)
                            // Android needs the file after the dialog is dismissed.
                            ready = null
                            onDismiss()
                        }
                    } catch (e: RuntimeException) {
                        error = Res.string.chrome_update_installer_failed
                    }
                }) { Text(stringResource(if (permissionNeeded) Res.string.settings else Res.string.plugin_install)) }
            } else if (!downloading) {
                TextButton(onClick = {
                    error = null
                    progress = 0f
                    downloading = true
                }) { Text(stringResource(if (error == null) Res.string.chrome_update_download else Res.string.retry)) }
            }
        },
    )
}
