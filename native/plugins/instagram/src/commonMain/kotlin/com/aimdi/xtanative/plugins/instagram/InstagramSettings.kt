package com.aimdi.xtanative.plugins.instagram

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.store.settings.InstagramPrefs
import com.aimdi.xtanative.ui.plugins.NoticeHost
import com.aimdi.xtanative.ui.plugins.PluginActionRow
import com.aimdi.xtanative.ui.plugins.PluginFrame
import com.aimdi.xtanative.ui.plugins.SecretField
import com.aimdi.xtanative.ui.plugins.ShowTabSwitch
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.plugins.pluginString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Instagram's settings (instagram_settings.dart): guest browsing first, and
 * the optional session: cookies pasted or copied from Threads, cleared, and
 * a test that reads the public @instagram profile. The cookies are never
 * backed up or exported.
 */
@Composable
internal fun InstagramSettingsBody(app: InstagramApp, frame: PluginFrame) {
    val language = currentLanguage()
    var cookies by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(app) { cookies = app.settings()[InstagramPrefs.cookies] }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = frame.padding, modifier = Modifier.fillMaxSize()) {
            item(key = "guest") { GuestNote() }
            item(key = "tab") { ShowTabSwitch(app.host.settings, pluginString(Strings.show_tab), pluginString(Strings.show_tab_description)) }
            item(key = "section") { Text(pluginString(Strings.section_session), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).semantics { heading() }) }
            cookies?.let { pasted ->
                item(key = "cookies") {
                    SecretField(
                        value = pasted,
                        onValueChange = { typed ->
                            cookies = typed
                            app.launch { app.setCookies(typed) }
                        },
                        label = pluginString(Strings.cookies),
                        reveal = pluginString(Strings.show),
                        conceal = pluginString(Strings.hide),
                        hint = pluginString(Strings.cookies_hint),
                        supporting = pluginString(Strings.cookies_description),
                        lines = 4,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            // The kit's action rows, so their icon, gap and lines are those of the switch row above them.
            item(key = "import") {
                PluginActionRow(
                    pluginString(Strings.import_threads_cookies),
                    onClick = {
                        scope.launch {
                            val copied = app.importThreadsCookies()
                            if (copied) cookies = app.settings()[InstagramPrefs.cookies]
                            app.notices.tell((if (copied) Strings.import_threads_ok else Strings.import_threads_empty).get(language))
                        }
                    },
                    description = pluginString(Strings.import_threads_cookies_description),
                    icon = InstagramIcons.Copy,
                )
            }
            item(key = "clear") {
                PluginActionRow(
                    pluginString(Strings.clear_session),
                    onClick = {
                        scope.launch {
                            app.clearSession()
                            cookies = ""
                            app.notices.tell(Strings.session_cleared.get(language))
                        }
                    },
                    description = pluginString(Strings.clear_session_description),
                    icon = Icons.Filled.Delete,
                )
            }
            item(key = "test") {
                PluginActionRow(
                    pluginString(Strings.test_connection),
                    onClick = {
                        if (!testing) {
                            testing = true
                            scope.launch {
                                cookies?.let { app.setCookies(it) }
                                app.notices.tell(tested(app, language))
                                testing = false
                            }
                        }
                    },
                    description = pluginString(Strings.test_connection_description),
                    icon = Icons.Filled.Refresh,
                    trailing = if (testing) { { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) } } else null,
                )
            }
        }
        NoticeHost(app.notices)
    }
}

/** What the test says: whom Instagram answered with, or why it did not. */
private suspend fun tested(app: InstagramApp, language: String): String = try {
    Strings.test_ok.get(language, app.client().profile("instagram").displayName)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Strings.test_failed.get(language, InstagramFailures.of(e).get(language))
}

@Composable
private fun GuestNote() {
    Row(Modifier.fillMaxWidth().padding(16.dp)) {
        Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Text(pluginString(Strings.guest_note))
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
