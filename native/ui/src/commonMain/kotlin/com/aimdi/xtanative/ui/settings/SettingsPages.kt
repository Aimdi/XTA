package com.aimdi.xtanative.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.core.feed.MuteList
import com.aimdi.xtanative.store.crash.CrashReportResult
import com.aimdi.xtanative.store.crash.CrashReporter
import com.aimdi.xtanative.store.downloads.DownloadDestination
import com.aimdi.xtanative.store.settings.AccessibilityPrefs
import com.aimdi.xtanative.store.settings.CrashReportPrefs
import com.aimdi.xtanative.store.settings.DesignAvatarShape
import com.aimdi.xtanative.store.settings.DesignColumnWidth
import com.aimdi.xtanative.store.settings.DesignCorners
import com.aimdi.xtanative.store.settings.DesignDensity
import com.aimdi.xtanative.store.settings.DesignFont
import com.aimdi.xtanative.store.settings.DesignPalette
import com.aimdi.xtanative.store.settings.DesignPrefs
import com.aimdi.xtanative.store.settings.DesktopPrefs
import com.aimdi.xtanative.store.settings.DownloadType
import com.aimdi.xtanative.store.settings.GeneralPrefs
import com.aimdi.xtanative.store.settings.LanguageFilterAction
import com.aimdi.xtanative.store.settings.MediaGridLayout
import com.aimdi.xtanative.store.settings.MediaPrefs
import com.aimdi.xtanative.store.settings.MediaQuality
import com.aimdi.xtanative.store.settings.PostsPrefs
import com.aimdi.xtanative.store.settings.Pref
import com.aimdi.xtanative.store.settings.ProfileTab
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.store.settings.StocksPrefs
import com.aimdi.xtanative.store.settings.ThemeAccent
import com.aimdi.xtanative.store.settings.ThemeBackground
import com.aimdi.xtanative.store.settings.ThemePrefs
import com.aimdi.xtanative.ui.common.ConfirmDialog
import com.aimdi.xtanative.ui.common.currentLocale
import com.aimdi.xtanative.ui.chrome.ManualUpdateRow
import com.aimdi.xtanative.ui.generated.resources.*
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.posts_muted_reason
import com.aimdi.xtanative.ui.generated.resources.settings_mute_list
import com.aimdi.xtanative.ui.generated.resources.settings_mute_list_description
import com.aimdi.xtanative.ui.generated.resources.settings_start_at_login
import com.aimdi.xtanative.ui.generated.resources.settings_start_at_login_description
import com.aimdi.xtanative.ui.links.BrowserPickerRow
import com.aimdi.xtanative.ui.media.ReaderIcons
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.saved.LocalKeeper
import com.aimdi.xtanative.ui.speech.VoiceSettingsSheet
import com.aimdi.xtanative.ui.theme.Contrast
import com.aimdi.xtanative.ui.theme.LocalDesignStyle
import com.aimdi.xtanative.ui.theme.LocalXLook
import com.aimdi.xtanative.ui.theme.XLook
import com.aimdi.xtanative.ui.theme.XLookTokens
import com.aimdi.xtanative.ui.theme.edgeColor
import com.aimdi.xtanative.ui.theme.readableOn
import com.aimdi.xtanative.ui.theme.systemAccent
import com.aimdi.xtanative.ui.theme.systemLocale
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** A switch bound to [pref]; [focus] is the control the search opened the page for. */
@Composable
private fun PrefSwitch(settings: Settings, pref: Pref<Boolean>, title: String, description: String?, vm: SettingsViewModel, focus: String?, enabled: Boolean = true) {
    if (!shownHere(pref.key)) return
    SwitchRow(title, description, settings[pref], enabled, focus == pref.key) { vm.set(pref, it) }
}

/** A language's name in the language list; "System" says which language that is, "System (Deutsch)". */
@Composable
private fun languageLabel(code: String): String =
    if (code == SettingsChoices.SYSTEM_LANGUAGE) {
        val shown = SettingsChoices.shownLanguage(systemLocale())
        stringResource(Res.string.settings_system_language, SettingsChoices.languageName(shown) ?: shown)
    } else {
        SettingsChoices.languageName(code) ?: code
    }

/** What finds [code] in the language list's filter; "System" is found by its own name and by the language it is. */
@Composable
private fun languageSearchTerms(code: String): List<String> {
    val reader = currentLocale()
    return if (code == SettingsChoices.SYSTEM_LANGUAGE) {
        listOf(stringResource(Res.string.settings_system)) + SettingsChoices.languageTerms(SettingsChoices.shownLanguage(systemLocale()), reader)
    } else {
        SettingsChoices.languageTerms(code, reader)
    }
}

// ---- General (_general.dart, _browser_picker.dart, _crash_reports.dart) ----

@Composable
internal fun GeneralSettings(title: String, vm: SettingsViewModel, focus: String?, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    SettingsPage(title, onBack, snackbar) { padding ->
        SettingsList(padding) {
            val languages = listOf(SettingsChoices.SYSTEM_LANGUAGE) + SettingsChoices.languages.map { it.code }
            val language = settings[GeneralPrefs.locale].takeIf { it in languages } ?: SettingsChoices.SYSTEM_LANGUAGE
            ChoiceRow(
                stringResource(Res.string.settings_language),
                stringResource(Res.string.settings_language_subtitle),
                languages,
                language,
                label = { code -> languageLabel(code) },
                focused = focus == GeneralPrefs.locale.key,
                terms = { code -> languageSearchTerms(code) },
            ) { vm.set(GeneralPrefs.locale, it) }
            PrefSwitch(settings, GeneralPrefs.checkForUpdates, stringResource(Res.string.settings_update_check), stringResource(Res.string.settings_update_check_description), vm, focus)
            ManualUpdateRow()
            PrefSwitch(settings, GeneralPrefs.confirmClose, stringResource(Res.string.settings_confirm_close), stringResource(Res.string.settings_confirm_close_description), vm, focus)
            if (isDesktop) {
                PrefSwitch(settings, DesktopPrefs.notifications, stringResource(Res.string.settings_desktop_notifications), stringResource(Res.string.settings_desktop_notifications_description), vm, focus)
                PrefSwitch(settings, DesktopPrefs.unreadOutside, stringResource(Res.string.settings_unread_outside), stringResource(Res.string.settings_unread_outside_description), vm, focus)
                PrefSwitch(settings, DesktopPrefs.mediaDetails, stringResource(Res.string.settings_media_details), stringResource(Res.string.settings_media_details_description), vm, focus)
                PrefSwitch(settings, DesktopPrefs.closeToTray, stringResource(Res.string.settings_close_to_tray), stringResource(Res.string.settings_close_to_tray_description), vm, focus)
                rememberLoginStart()?.let { login ->
                    // Read from the desktop each time the page opens: the entry may have been changed outside the app.
                    var startsAtLogin by remember(login) { mutableStateOf(login.isOn()) }
                    SwitchRow(
                        stringResource(Res.string.settings_start_at_login),
                        stringResource(Res.string.settings_start_at_login_description),
                        startsAtLogin,
                        focused = focus == START_AT_LOGIN_KEY,
                    ) { on -> if (login.set(on)) startsAtLogin = on }
                }
                ProxyRows(settings, vm, focus)
            }
            BrowserPickerRow()
            PrefSwitch(settings, GeneralPrefs.cleanLinks, stringResource(Res.string.settings_clean_links), stringResource(Res.string.settings_clean_links_description), vm, focus)
            if (!isDesktop) {
                PrefSwitch(settings, GeneralPrefs.disableScreenshots, stringResource(Res.string.settings_disable_screenshots), stringResource(Res.string.settings_disable_screenshots_hint), vm, focus)
                PrefSwitch(settings, GeneralPrefs.appLock, stringResource(Res.string.settings_app_lock), stringResource(Res.string.settings_app_lock_hint), vm, focus)
            }

            SettingsDivider()
            ChoiceRow(
                stringResource(Res.string.settings_default_tab),
                stringResource(Res.string.settings_default_tab_description),
                SettingsChoices.initialTabs,
                settings[GeneralPrefs.initialTab],
                label = { homePageLabel(it) { null } },
                focused = focus == GeneralPrefs.initialTab.key,
            ) { vm.set(GeneralPrefs.initialTab, it) }
            ChoiceRow(
                stringResource(Res.string.settings_default_feed_tab),
                stringResource(Res.string.settings_default_feed_tab_description),
                SettingsChoices.feedTabs(settings),
                settings[GeneralPrefs.defaultFeedTab].let { if (it == "foryou") "x" else it },
                label = { feedTabLabel(it) },
                focused = focus == GeneralPrefs.defaultFeedTab.key,
            ) { vm.set(GeneralPrefs.defaultFeedTab, it) }
            ChoiceRow(
                stringResource(Res.string.settings_default_profile_tab),
                stringResource(Res.string.settings_default_profile_tab_description),
                ProfileTab.entries,
                settings[GeneralPrefs.defaultProfileTab],
                label = { profileTabLabel(it) },
                focused = focus == GeneralPrefs.defaultProfileTab.key,
            ) { vm.set(GeneralPrefs.defaultProfileTab, it) }
            TextRow(
                stringResource(Res.string.settings_share_base_url),
                stringResource(Res.string.settings_share_base_url_description),
                settings[GeneralPrefs.shareBaseUrl],
                hint = "https://x.com",
                url = true,
            ) { vm.set(GeneralPrefs.shareBaseUrl, it.trim()) }

            SettingsHeader(stringResource(Res.string.settings_crash_title))
            CrashReportRows(settings, vm, snackbar)
        }
    }
}

/**
 * XTA's crash reports (_crash_reports.dart): the switch, the GitHub
 * repository and token, which only count while it is on, the test report,
 * and the reports kept on the device.
 */
@Composable
private fun CrashReportRows(settings: Settings, vm: SettingsViewModel, snackbar: SnackbarHostState) {
    val scope = rememberCoroutineScope()
    var cleared by remember { mutableIntStateOf(0) }
    val kept by produceState(0, cleared, settings[CrashReportPrefs.enabled]) { value = vm.graph.crashReports.list().size }
    val on = settings[CrashReportPrefs.enabled]
    SwitchRow(
        stringResource(Res.string.crash_reports_enabled),
        stringResource(Res.string.crash_reports_enabled_description),
        on,
    ) { vm.set(CrashReportPrefs.enabled, it) }
    TextRow(
        stringResource(Res.string.crash_reports_repo),
        stringResource(Res.string.crash_reports_repo_description),
        CrashReporter.repository(settings),
        hint = CrashReportPrefs.githubRepo.default,
        enabled = on,
    ) { vm.set(CrashReportPrefs.githubRepo, it.trim()) }
    TextRow(
        stringResource(Res.string.crash_reports_token),
        stringResource(Res.string.crash_reports_token_description),
        settings[CrashReportPrefs.githubToken],
        hint = stringResource(Res.string.crash_reports_token_hint),
        secret = true,
        enabled = on,
    ) { vm.set(CrashReportPrefs.githubToken, it.trim()) }
    NavigationRow(
        stringResource(Res.string.crash_reports_send_test),
        stringResource(Res.string.crash_reports_send_test_description),
        enabled = on,
        chevron = false,
    ) {
        scope.launch {
            val result = vm.graph.crashReporter.sendTestReport()
            snackbar.showSnackbar(getString(crashResultText(result)))
        }
    }
    NavigationRow(
        stringResource(Res.string.settings_image_cache_clear),
        if (kept == 0) stringResource(Res.string.settings_crash_none) else pluralStringResource(Res.plurals.settings_crash_count, kept, kept),
        enabled = kept > 0,
        chevron = false,
    ) {
        vm.graph.crashReports.clear()
        cleared++
    }
}

/** What the test report's [result] says, in XTA's words. */
private fun crashResultText(result: CrashReportResult): StringResource = when (result) {
    CrashReportResult.SENT -> Res.string.crash_reports_test_sent
    CrashReportResult.MISSING_TOKEN -> Res.string.crash_reports_missing_token
    CrashReportResult.AUTH_FAILED -> Res.string.crash_reports_auth_failed
    CrashReportResult.INVALID_REPO -> Res.string.crash_reports_invalid_repo
    CrashReportResult.RATE_LIMITED -> Res.string.crash_reports_rate_limited
    CrashReportResult.DUPLICATE -> Res.string.crash_reports_duplicate
    CrashReportResult.DISABLED -> Res.string.crash_reports_disabled_toast
    CrashReportResult.IGNORED, CrashReportResult.FAILED -> Res.string.crash_reports_test_failed
}

// ---- Posts (_posts.dart) ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostsSettings(title: String, vm: SettingsViewModel, focus: String?, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    var confirmAll by remember { mutableStateOf(false) }
    var editingMutes by rememberSaveable { mutableStateOf(false) }
    SettingsPage(title, onBack) { padding ->
        SettingsList(padding) {
            // The page's title names the first group already: no header repeats it.
            PrefSwitch(settings, PostsPrefs.absoluteTimestamps, stringResource(Res.string.settings_absolute_timestamp), stringResource(Res.string.settings_absolute_timestamp_description), vm, focus)
            PrefSwitch(settings, PostsPrefs.hideSensitive, stringResource(Res.string.settings_hide_sensitive), stringResource(Res.string.settings_hide_sensitive_description), vm, focus)
            PrefSwitch(settings, PostsPrefs.alwaysShowSensitiveMedia, stringResource(Res.string.settings_always_show_sensitive), null, vm, focus)
            PrefSwitch(settings, PostsPrefs.fullPostContents, stringResource(Res.string.settings_full_contents), stringResource(Res.string.settings_full_contents_description), vm, focus)
            PrefSwitch(settings, PostsPrefs.nonConfirmationBias, stringResource(Res.string.settings_non_confirmation), stringResource(Res.string.settings_non_confirmation_description), vm, focus)
            PrefSwitch(settings, PostsPrefs.hideUnrelatedPostWarnings, stringResource(Res.string.settings_unrelated_warnings), stringResource(Res.string.settings_unrelated_warnings_description), vm, focus)
            PrefSwitch(settings, PostsPrefs.subscribeBadge, stringResource(Res.string.settings_subscribe_badge), stringResource(Res.string.settings_subscribe_badge_description), vm, focus)
            PrefSwitch(settings, PostsPrefs.threadedReplies, stringResource(Res.string.settings_threaded_replies), stringResource(Res.string.settings_threaded_replies_description), vm, focus)
            // A cashtag's ticker opens from a post: its chart is the posts' setting, not an accessibility one.
            PrefSwitch(settings, StocksPrefs.tickerChart, stringResource(Res.string.settings_ticker_chart), stringResource(Res.string.settings_ticker_chart_description), vm, focus)

            SettingsHeader(stringResource(Res.string.settings_layout_feed))
            PrefSwitch(settings, PostsPrefs.collapseReposts, stringResource(Res.string.settings_collapse_boosts), stringResource(Res.string.settings_collapse_boosts_description), vm, focus)
            PrefSwitch(settings, PostsPrefs.rememberReadingPosition, stringResource(Res.string.settings_reading_position), stringResource(Res.string.settings_reading_position_description), vm, focus)
            PrefSwitch(settings, PostsPrefs.includeReplies, stringResource(Res.string.settings_include_replies), stringResource(Res.string.settings_feed_default_description), vm, focus)
            PrefSwitch(settings, PostsPrefs.includeReposts, stringResource(Res.string.settings_include_reposts), stringResource(Res.string.settings_feed_default_description), vm, focus)
            val own = session.ownChoices.replies + session.ownChoices.reposts
            NavigationRow(
                stringResource(Res.string.settings_apply_all),
                stringResource(Res.string.settings_apply_all_description) + "\n" + stringResource(Res.string.settings_own_choice_count, own),
                enabled = own > 0,
                chevron = false,
                destructive = true,
            ) { confirmAll = true }

            SettingsHeader(stringResource(Res.string.settings_zen_mode))
            PrefSwitch(settings, PostsPrefs.zenMode, stringResource(Res.string.settings_zen_mode), stringResource(GestureWording.zenModeDescription), vm, focus)
            PrefSwitch(settings, PostsPrefs.calmMode, stringResource(Res.string.settings_calm_mode), stringResource(Res.string.settings_calm_mode_description), vm, focus)
            ChoiceRow(
                stringResource(Res.string.settings_zen_page_cap),
                stringResource(Res.string.settings_zen_page_cap_description),
                SettingsChoices.zenPageCaps,
                settings[PostsPrefs.zenPageCap],
                label = { it.toString() },
                focused = focus == PostsPrefs.zenPageCap.key,
            ) { vm.set(PostsPrefs.zenPageCap, it) }

            SettingsHeader(stringResource(Res.string.settings_language_filter), stringResource(Res.string.settings_language_filter_description))
            LanguageFilterRows(settings, vm)

            SettingsHeader(stringResource(Res.string.settings_mute_list), stringResource(Res.string.settings_mute_list_description))
            val mutes = remember(settings[PostsPrefs.muteList]) { MuteList.parse(settings[PostsPrefs.muteList]) }
            NavigationRow(
                stringResource(Res.string.settings_mute_list),
                stringResource(Res.string.posts_muted_reason, mutes.activeAt(Instant.now()).size.toString()),
                focused = focus == PostsPrefs.muteList.key,
            ) { editingMutes = true }
        }
    }
    if (editingMutes) {
        MuteListDialog(remember(settings[PostsPrefs.muteList]) { MuteList.parse(settings[PostsPrefs.muteList]) }, LocalKeeper.current) { editingMutes = false }
    }
    if (confirmAll) {
        ConfirmDialog(
            stringResource(Res.string.settings_are_you_sure),
            stringResource(Res.string.settings_apply_all_description),
            stringResource(Res.string.settings_yes),
            stringResource(Res.string.settings_no),
            // It drops every per-account choice: Enter answers No.
            confirmIsDefault = false,
            onDismiss = { confirmAll = false },
        ) {
            confirmAll = false
            vm.updateSession { it.withoutOwnChoices(replies = true).withoutOwnChoices(replies = false) }
        }
    }
}

/**
 * The language filter's rows: the languages kept, picked by name from a list
 * ([LanguagesDialog]), then what happens to posts in any other, which only
 * counts once a language is picked.
 */
@Composable
private fun LanguageFilterRows(settings: Settings, vm: SettingsViewModel) {
    var picking by remember { mutableStateOf(false) }
    val chosen = LanguagePicks.chosen(settings[PostsPrefs.languages])
    val reader = currentLocale()
    PickerRow(
        stringResource(Res.string.settings_language_filter_languages),
        value = if (chosen.isEmpty()) stringResource(Res.string.settings_language_filter_none) else chosen.joinToString(", ") { LanguagePicks.name(it, reader) },
    ) { picking = true }
    ChoiceRow(
        stringResource(Res.string.settings_language_filter_action),
        options = LanguageFilterAction.entries,
        selected = settings[PostsPrefs.languageAction],
        label = { languageActionLabel(it) },
        enabled = chosen.isNotEmpty(),
    ) { choice -> vm.update { LanguageFilterInput.withAction(it, choice) ?: it } }
    if (picking) {
        LanguagesDialog(chosen, reader, onDismiss = { picking = false }) { picked ->
            picking = false
            vm.update { LanguageFilterInput.committed(it, LanguagePicks.saved(picked)) }
        }
    }
}

/** The languages to keep, every language by name with its code under it, those already kept at the top. */
@Composable
private fun LanguagesDialog(chosen: List<String>, reader: Locale, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    val options = remember(reader) { LanguagePicks.options(chosen, reader) }
    MultiChoiceDialog(
        stringResource(Res.string.settings_language_filter_languages),
        options,
        chosen,
        label = { LanguagePicks.name(it, reader) },
        terms = { LanguagePicks.terms(it, reader) },
        description = { it },
        confirm = stringResource(Res.string.settings_save),
        onDismiss = onDismiss,
        onConfirm = onSave,
    )
}

// ---- Media (_media.dart) ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MediaSettings(title: String, vm: SettingsViewModel, focus: String?, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    SettingsPage(title, onBack) { padding ->
        SettingsList(padding) {
            SettingsHeader(stringResource(Res.string.settings_image_quality))
            PrefSwitch(settings, MediaPrefs.loadManually, stringResource(Res.string.settings_load_manually), stringResource(GestureWording.loadManuallyDescription), vm, focus)
            ChoiceRow(
                stringResource(Res.string.settings_image_quality),
                stringResource(Res.string.settings_save_bandwidth),
                MediaQuality.entries,
                settings[MediaPrefs.imageQuality],
                label = { qualityLabel(it) },
                focused = focus == MediaPrefs.imageQuality.key,
            ) { vm.set(MediaPrefs.imageQuality, it) }
            if (!isDesktop) {
                PrefSwitch(settings, MediaPrefs.saveDataOnMobile, stringResource(Res.string.settings_save_data_mobile), stringResource(Res.string.settings_save_data_mobile_description), vm, focus)
            }
            ChoiceRow(
                stringResource(Res.string.settings_grid_columns),
                stringResource(Res.string.settings_grid_columns_description),
                SettingsChoices.gridColumns,
                settings[MediaPrefs.gridColumns],
                label = { it.toString() },
                focused = focus == MediaPrefs.gridColumns.key,
            ) { vm.set(MediaPrefs.gridColumns, it) }

            SettingsHeader(stringResource(Res.string.settings_media_layout))
            val layout = settings[MediaPrefs.gridLayout]
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().focusedSetting(focus == MediaPrefs.gridLayout.key).padding(horizontal = 16.dp, vertical = 8.dp)) {
                MediaGridLayout.entries.forEachIndexed { index, choice ->
                    SegmentedButton(
                        selected = layout == choice,
                        onClick = { vm.set(MediaPrefs.gridLayout, choice) },
                        shape = SegmentedButtonDefaults.itemShape(index, MediaGridLayout.entries.size),
                    ) { Text(layoutLabel(choice), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }

            SettingsHeader(stringResource(Res.string.settings_video_quality))
            ChoiceRow(
                stringResource(Res.string.settings_video_quality),
                stringResource(Res.string.settings_video_quality_description),
                MediaQuality.entries,
                settings[MediaPrefs.videoQuality],
                label = { qualityLabel(it) },
                focused = focus == MediaPrefs.videoQuality.key,
            ) { vm.set(MediaPrefs.videoQuality, it) }
            PrefSwitch(settings, MediaPrefs.mute, stringResource(Res.string.settings_mute_videos), stringResource(Res.string.settings_mute_videos_description), vm, focus)
            PrefSwitch(settings, MediaPrefs.loop, stringResource(Res.string.settings_loop_videos), stringResource(Res.string.settings_loop_videos_description), vm, focus)
            PrefSwitch(settings, MediaPrefs.autoplay, stringResource(Res.string.settings_autoplay_videos), stringResource(Res.string.settings_autoplay_videos_description), vm, focus)
            ChoiceRow(
                stringResource(Res.string.settings_video_prefetch),
                stringResource(Res.string.settings_video_prefetch_description),
                SettingsChoices.prefetchSeconds,
                settings[MediaPrefs.prefetchSeconds],
                label = { if (it == 0) stringResource(Res.string.settings_video_prefetch_unlimited) else stringResource(Res.string.settings_video_prefetch_seconds, it) },
                focused = focus == MediaPrefs.prefetchSeconds.key,
            ) { vm.set(MediaPrefs.prefetchSeconds, it) }
            PrefSwitch(settings, MediaPrefs.directHardwareDecoding, stringResource(Res.string.settings_hardware_decoding), stringResource(Res.string.settings_hardware_decoding_description), vm, focus)
            PrefSwitch(settings, MediaPrefs.backgroundPlayback, stringResource(Res.string.settings_background_play), stringResource(Res.string.settings_background_play_description), vm, focus)
            PrefSwitch(settings, MediaPrefs.backgroundPlaybackWithOtherApps, stringResource(Res.string.settings_background_play_other_apps), stringResource(Res.string.settings_background_play_other_apps_description), vm, focus)

            SettingsHeader(stringResource(Res.string.settings_download_handling))
            DownloadRows(settings, vm, focus)
        }
    }
}

@Composable
private fun DownloadRows(settings: Settings, vm: SettingsViewModel, focus: String?) {
    val type = settings[MediaPrefs.downloadType]
    val treeUri = settings[MediaPrefs.downloadTreeUri]
    val path = settings[MediaPrefs.downloadPath]
    val background = DownloadDestination.of(type.stored, treeUri).background
    ChoiceRow(
        stringResource(Res.string.settings_download_handling),
        stringResource(if (background) Res.string.settings_download_auto_description else Res.string.settings_download_handling_description),
        listOf(DownloadType.AUTO, DownloadType.ASK, DownloadType.DIRECTORY),
        type,
        label = { downloadTypeLabel(it) },
        focused = focus == MediaPrefs.downloadType.key,
    ) { vm.set(MediaPrefs.downloadType, it) }
    if (type == DownloadType.DIRECTORY) {
        val pick = rememberFolderPicker { stored, name ->
            vm.update { it.with(MediaPrefs.downloadTreeUri, stored).with(MediaPrefs.downloadPath, name) }
        }
        NavigationRow(
            stringResource(Res.string.settings_download_path),
            when {
                treeUri.isEmpty() && path.isEmpty() -> stringResource(Res.string.settings_not_set)
                treeUri.isEmpty() -> path + " — " + stringResource(Res.string.settings_download_path_reselect)
                else -> path.ifEmpty { treeUri }
            },
            chevron = false,
            focused = focus == MediaPrefs.downloadPath.key,
            action = stringResource(Res.string.settings_choose),
            onClick = pick,
        )
    }
    ChoiceRow(
        stringResource(Res.string.settings_download_concurrency),
        stringResource(Res.string.settings_download_concurrency_description),
        SettingsChoices.downloadConcurrency,
        settings[MediaPrefs.downloadConcurrency],
        label = { it.toString() },
        focused = focus == MediaPrefs.downloadConcurrency.key,
    ) { vm.set(MediaPrefs.downloadConcurrency, it) }
}

// ---- Theme (_theme.dart) ----

@Composable
internal fun ThemeSettings(title: String, vm: SettingsViewModel, focus: String?, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val customAccent = settings[DesignPrefs.customAccent]
    val locale = Locale.forLanguageTag(currentLanguage())
    val customized = DesignPrefs.hasCustomizations(settings) ||
        settings[ThemePrefs.background] != ThemeBackground.SYSTEM ||
        settings[ThemePrefs.accent] != ThemeAccent.BLUE
    SettingsPage(title, onBack) { padding ->
        SettingsList(padding) {
            DesignPreviewCard()

            SettingsHeader(stringResource(Res.string.settings_background), stringResource(Res.string.settings_background_description))
            BackgroundPicker(settings[ThemePrefs.background], Modifier.focusedSetting(focus == ThemePrefs.background.key)) { vm.set(ThemePrefs.background, it) }

            SettingsHeader(stringResource(Res.string.settings_design_palette), stringResource(Res.string.settings_design_palette_description))
            PalettePicker(settings[DesignPrefs.palette], Modifier.focusedSetting(focus == DesignPrefs.palette.key)) { vm.set(DesignPrefs.palette, it) }

            SettingsHeader(stringResource(Res.string.settings_accent), stringResource(Res.string.settings_accent_description))
            AccentPicker(
                selected = settings[ThemePrefs.accent],
                modifier = Modifier.focusedSetting(focus == ThemePrefs.accent.key || focus == DesignPrefs.customAccent.key),
                customAccentHex = customAccent,
                onSelectCustom = { hex -> vm.set(DesignPrefs.customAccent, hex) },
            ) { accent ->
                vm.update { it.with(ThemePrefs.accent, accent).without(DesignPrefs.customAccent) }
            }
            CustomAccentHexRow(customAccent) { hex -> vm.set(DesignPrefs.customAccent, hex) }

            PrefSwitch(
                settings,
                DesignPrefs.highContrast,
                stringResource(Res.string.settings_design_high_contrast),
                stringResource(Res.string.settings_design_high_contrast_description),
                vm,
                focus,
            )

            SettingsDivider()
            SettingsHeader(stringResource(Res.string.settings_design_typography))
            ChoiceRow(
                stringResource(Res.string.settings_design_font),
                stringResource(Res.string.settings_design_font_description),
                DesignFont.entries,
                settings[DesignPrefs.font],
                label = { fontLabel(it) },
                focused = focus == DesignPrefs.font.key,
            ) { vm.set(DesignPrefs.font, it) }
            SliderRow(
                stringResource(Res.string.settings_text_scale),
                stringResource(Res.string.settings_text_scale_description),
                settings[AccessibilityPrefs.textScale].toFloat(),
                SettingsChoices.TEXT_SCALE_MIN..SettingsChoices.TEXT_SCALE_MAX,
                SettingsChoices.TEXT_SCALE_STEPS,
                label = { SettingsChoices.percent(it.toDouble(), locale) },
                focused = focus == AccessibilityPrefs.textScale.key,
            ) { vm.set(AccessibilityPrefs.textScale, (it * 100).roundToInt() / 100.0) }
            if (isDesktop) {
                ChoiceRow(
                    stringResource(Res.string.settings_interface_scale),
                    stringResource(Res.string.settings_interface_scale_description),
                    DesktopPrefs.UI_SCALES,
                    settings[DesktopPrefs.uiScale],
                    label = { SettingsChoices.percent(it, locale) },
                    focused = focus == DesktopPrefs.uiScale.key,
                ) {
                    SettingsPanes.changing = DesktopPrefs.uiScale.key
                    vm.set(DesktopPrefs.uiScale, it)
                }
            }

            SettingsDivider()
            SettingsHeader(stringResource(Res.string.settings_design_layout))
            ChoiceRow(
                stringResource(Res.string.settings_design_corners),
                stringResource(Res.string.settings_design_corners_description),
                DesignCorners.entries,
                settings[DesignPrefs.corners],
                label = { cornersLabel(it) },
                focused = focus == DesignPrefs.corners.key,
            ) { vm.set(DesignPrefs.corners, it) }
            ChoiceRow(
                stringResource(Res.string.settings_design_avatar_shape),
                stringResource(Res.string.settings_design_avatar_shape_description),
                DesignAvatarShape.entries,
                settings[DesignPrefs.avatarShape],
                label = { avatarShapeLabel(it) },
                focused = focus == DesignPrefs.avatarShape.key,
            ) { vm.set(DesignPrefs.avatarShape, it) }
            ChoiceRow(
                stringResource(Res.string.settings_design_density),
                stringResource(Res.string.settings_design_density_description),
                DesignDensity.entries,
                settings[DesignPrefs.density],
                label = { densityLabel(it) },
                focused = focus == DesignPrefs.density.key,
            ) { vm.set(DesignPrefs.density, it) }
            ChoiceRow(
                stringResource(Res.string.settings_design_column_width),
                stringResource(Res.string.settings_design_column_width_description),
                DesignColumnWidth.entries,
                settings[DesignPrefs.columnWidth],
                label = { columnWidthLabel(it) },
                focused = focus == DesignPrefs.columnWidth.key,
            ) { vm.set(DesignPrefs.columnWidth, it) }

            SettingsDivider()
            PrefSwitch(settings, ThemePrefs.showNavigationLabels, stringResource(Res.string.settings_navigation_labels), null, vm, focus)
            PrefSwitch(settings, ThemePrefs.hideNavigationOnScroll, stringResource(Res.string.settings_hide_navigation), null, vm, focus)
            PrefSwitch(settings, ThemePrefs.hideStatusBar, stringResource(Res.string.settings_hide_status_bar), stringResource(Res.string.settings_hide_status_bar_description), vm, focus)

            if (customized) {
                SettingsDivider()
                TextButton(
                    onClick = { vm.update(DesignPrefs::resetAll) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                ) { Text(stringResource(Res.string.settings_design_reset)) }
            }
        }
    }
}

/** The preview post's handle: a name, the same in every language. */
private const val PREVIEW_HANDLE = "@xta"

/** Live mini-post preview reflecting active background, palette, accent, font, corners, avatar shape, and density. */
@Composable
private fun DesignPreviewCard() {
    val design = LocalDesignStyle.current
    val shape = RoundedCornerShape(design.cardCorner)
    // The accent on its own tint (the avatar's letter, the font's chip): moved until it reads there, as on the page.
    val accentOnContainer = MaterialTheme.colorScheme.run { primary.readableOn(primaryContainer) }
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .border(1.dp, edgeColor(), shape),
    ) {
        Row(
            modifier = Modifier.padding(
                start = 14.dp,
                end = 14.dp,
                top = design.postTopPadding,
                bottom = design.postBottomPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(design.avatarClipShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(Res.string.settings_design_preview_author).take(1), style = MaterialTheme.typography.titleMedium, color = accentOnContainer)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.settings_design_preview_author), style = MaterialTheme.typography.titleMedium)
                    Text(PREVIEW_HANDLE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(stringResource(Res.string.settings_design_preview_body), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.settings_design_preview_tag), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Surface(
                        shape = RoundedCornerShape(design.cardCorner),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            fontLabel(design.font),
                            style = MaterialTheme.typography.labelMedium,
                            color = accentOnContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Curated surface palettes, each shown as a split Light/Dark swatch tile. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PalettePicker(selected: DesignPalette, modifier: Modifier = Modifier, onSelect: (DesignPalette) -> Unit) {
    FlowRow(
        modifier.fillMaxWidth().padding(horizontal = PICKER_EDGE, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(PICKER_GAP),
        verticalArrangement = Arrangement.spacedBy(PICKER_GAP),
    ) {
        DesignPalette.entries.forEach { palette ->
            val chosen = palette == selected
            val (lightBg, darkBg) = XLook.palettePreview(palette)
            Column(
                Modifier.widthIn(min = ACCENT_TILE + 8.dp).clip(RoundedCornerShape(12.dp)).selectable(selected = chosen, role = Role.RadioButton) { onSelect(palette) }.padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(width = 52.dp, height = 38.dp).clip(RoundedCornerShape(10.dp))
                        .border(if (chosen) 2.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)),
                ) {
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxSize().background(Color(lightBg)))
                        Box(Modifier.weight(1f).fillMaxSize().background(Color(darkBg)))
                    }
                    if (chosen) {
                        Icon(
                            Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).size(16.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
                Text(paletteLabel(palette), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** System, Light, Dim and Lights out, each as the page it paints; System is half Light, half Lights out. */
@Composable
internal fun BackgroundPicker(selected: ThemeBackground, modifier: Modifier = Modifier, onSelect: (ThemeBackground) -> Unit) {
    // As the accents below: from the start edge at the same spacing, not spread across a wide column.
    Row(
        modifier.fillMaxWidth().padding(horizontal = PICKER_EDGE, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(PICKER_GAP),
    ) {
        ThemeBackground.entries.forEach { background ->
            val chosen = background == selected
            Column(
                Modifier.weight(1f, fill = false).widthIn(min = BACKGROUND_TILE).clip(RoundedCornerShape(12.dp)).selectable(selected = chosen, role = Role.RadioButton) { onSelect(background) }.padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(width = 56.dp, height = 72.dp).clip(RoundedCornerShape(10.dp))
                        .border(if (chosen) 2.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)),
                ) {
                    val swatch = com.aimdi.xtanative.ui.theme.XLook.swatch(background)
                    if (swatch == null) {
                        Row(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f).fillMaxSize().background(Color(XLookTokens.LIGHT.background)))
                            Box(Modifier.weight(1f).fillMaxSize().background(Color(XLookTokens.LIGHTS_OUT.background)))
                        }
                    } else {
                        Box(Modifier.fillMaxSize().background(Color(swatch)))
                    }
                    if (chosen) {
                        Icon(
                            Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
                Text(backgroundLabel(background), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

/**
 * X's six accents (plus System on desktop) and optional curated extra accents when [onSelectCustom] is given.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccentPicker(
    selected: ThemeAccent,
    modifier: Modifier = Modifier,
    customAccentHex: String = "",
    onSelectCustom: ((String) -> Unit)? = null,
    onSelect: (ThemeAccent) -> Unit,
) {
    val desktopAccent = systemAccent()
    val normalizedCustom = DesignPrefs.normalizeHexColor(customAccentHex)
    // Each disc in the colour the app gives that accent on this page, as its links and switches show it.
    val tokens = LocalXLook.current.tokens
    FlowRow(modifier.fillMaxWidth().padding(horizontal = PICKER_EDGE, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(PICKER_GAP)) {
        XLook.offeredAccents(isDesktop || desktopAccent != null, selected).forEach { accent ->
            val chosen = normalizedCustom == null && accent == selected
            val argb = XLook.readable(XLook.accentArgb(accent, desktopAccent), tokens)
            val swatch = XLook.accentSwatch(accent, desktopAccent, tokens).map(::Color)
            Column(
                Modifier.widthIn(min = ACCENT_TILE).clip(RoundedCornerShape(12.dp)).selectable(selected = chosen, role = Role.RadioButton) { onSelect(accent) }.padding(vertical = 6.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(32.dp).clip(CircleShape)
                        .background(if (swatch.size > 1) Brush.sweepGradient(swatch + swatch.first()) else SolidColor(swatch.single()))
                        .border(if (chosen) 2.dp else 0.dp, if (chosen) MaterialTheme.colorScheme.onBackground else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (chosen) Icon(Icons.Outlined.Check, null, tint = Color(Contrast.foreground(argb)), modifier = Modifier.size(18.dp))
                }
                Text(accentLabel(accent), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onSelectCustom != null) {
            DesignPrefs.extraAccents.forEachIndexed { index, preset ->
                val chosen = normalizedCustom == preset.hex
                val argb = XLook.readable(preset.argb, tokens)
                Column(
                    Modifier.widthIn(min = ACCENT_TILE).clip(RoundedCornerShape(12.dp)).selectable(selected = chosen, role = Role.RadioButton) { onSelectCustom(preset.hex) }.padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape)
                            .background(Color(argb))
                            .border(if (chosen) 2.dp else 0.dp, if (chosen) MaterialTheme.colorScheme.onBackground else Color.Transparent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (chosen) Icon(Icons.Outlined.Check, null, tint = Color(Contrast.foreground(argb)), modifier = Modifier.size(18.dp))
                    }
                    Text(extraAccentLabel(index), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun CustomAccentHexRow(savedHex: String, onApply: (String) -> Unit) {
    var input by rememberSaveable(savedHex) { mutableStateOf(savedHex) }
    val parsed = DesignPrefs.parseHexColor(input)
    val normalized = DesignPrefs.normalizeHexColor(input)
    val tokens = LocalXLook.current.tokens
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (parsed != null) Color(XLook.readable(parsed, tokens)) else MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
        )
        OutlinedTextField(
            value = input,
            onValueChange = { if (it.length <= 7 || it.length < input.length) input = it },
            label = { Text(stringResource(Res.string.settings_design_custom_accent)) },
            placeholder = { Text(stringResource(Res.string.settings_design_custom_accent_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { normalized?.let(onApply) }),
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = { normalized?.let(onApply) },
            enabled = normalized != null && normalized != DesignPrefs.normalizeHexColor(savedHex),
        ) { Text(stringResource(Res.string.settings_design_apply)) }
    }
}

@Composable
private fun paletteLabel(palette: DesignPalette): String = stringResource(
    when (palette) {
        DesignPalette.DEFAULT -> Res.string.settings_design_palette_default
        DesignPalette.SEPIA -> Res.string.settings_design_palette_sepia
        DesignPalette.SLATE -> Res.string.settings_design_palette_slate
        DesignPalette.FOREST -> Res.string.settings_design_palette_forest
        DesignPalette.ROSE -> Res.string.settings_design_palette_rose
        DesignPalette.NORD -> Res.string.settings_design_palette_nord
    },
)

@Composable
private fun extraAccentLabel(index: Int): String = stringResource(
    when (index) {
        0 -> Res.string.settings_design_accent_coral
        1 -> Res.string.settings_design_accent_teal
        2 -> Res.string.settings_design_accent_indigo
        3 -> Res.string.settings_design_accent_crimson
        4 -> Res.string.settings_design_accent_cyan
        else -> Res.string.settings_design_accent_amber
    },
)

@Composable
private fun fontLabel(font: DesignFont): String = stringResource(
    when (font) {
        DesignFont.SYSTEM -> Res.string.settings_design_font_system
        DesignFont.SERIF -> Res.string.settings_design_font_serif
        DesignFont.MONOSPACE -> Res.string.settings_design_font_monospace
    },
)

@Composable
private fun cornersLabel(corners: DesignCorners): String = stringResource(
    when (corners) {
        DesignCorners.ROUNDED -> Res.string.settings_design_corners_rounded
        DesignCorners.PILL -> Res.string.settings_design_corners_pill
        DesignCorners.SHARP -> Res.string.settings_design_corners_sharp
    },
)

@Composable
private fun avatarShapeLabel(shape: DesignAvatarShape): String = stringResource(
    when (shape) {
        DesignAvatarShape.CIRCLE -> Res.string.settings_design_avatar_circle
        DesignAvatarShape.SQUIRCLE -> Res.string.settings_design_avatar_squircle
        DesignAvatarShape.SQUARE -> Res.string.settings_design_avatar_square
    },
)

@Composable
private fun densityLabel(density: DesignDensity): String = stringResource(
    when (density) {
        DesignDensity.COMPACT -> Res.string.settings_design_density_compact
        DesignDensity.COMFORTABLE -> Res.string.settings_design_density_comfortable
        DesignDensity.SPACIOUS -> Res.string.settings_design_density_spacious
    },
)

@Composable
private fun columnWidthLabel(width: DesignColumnWidth): String = stringResource(
    when (width) {
        DesignColumnWidth.NARROW -> Res.string.settings_design_column_narrow
        DesignColumnWidth.STANDARD -> Res.string.settings_design_column_standard
        DesignColumnWidth.WIDE -> Res.string.settings_design_column_wide
        DesignColumnWidth.FULL -> Res.string.settings_design_column_full
    },
)

/** How far the Design page's pickers stand in from the page's edge. */
private val PICKER_EDGE = 12.dp

/** The space between two of a picker's choices. */
private val PICKER_GAP = 4.dp

/** How wide a background's choice is at least, its page and its name: wider for a name that needs it (Polish "Przyciemniony") rather than broken mid-word, never past its share of the row, so four still fill a phone's width. */
private val BACKGROUND_TILE = 88.dp

/** How wide an accent's or a palette's choice is at least, its swatch and its name: a longer name (Polish, Estonian, Arabic) widens it rather than being cut short. */
private val ACCENT_TILE = 64.dp

// ---- Accessibility (_accessibility.dart) ----

@Composable
internal fun AccessibilitySettings(title: String, vm: SettingsViewModel, focus: String?, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var voices by rememberSaveable { mutableStateOf(false) }
    SettingsPage(title, onBack) { padding ->
        SettingsList(padding) {
            // Both sizes as the reader's language writes a percentage, the text's from the interface's smallest.
            val locale = Locale.forLanguageTag(currentLanguage())
            SliderRow(
                stringResource(Res.string.settings_text_scale),
                stringResource(Res.string.settings_text_scale_description),
                settings[AccessibilityPrefs.textScale].toFloat(),
                SettingsChoices.TEXT_SCALE_MIN..SettingsChoices.TEXT_SCALE_MAX,
                SettingsChoices.TEXT_SCALE_STEPS,
                label = { SettingsChoices.percent(it.toDouble(), locale) },
                focused = focus == AccessibilityPrefs.textScale.key,
            ) { vm.set(AccessibilityPrefs.textScale, (it * 100).roundToInt() / 100.0) }
            if (isDesktop) {
                // As a browser's zoom: everything in the windows, text included, a preset larger or smaller (Ctrl+Alt with + − 0).
                ChoiceRow(
                    stringResource(Res.string.settings_interface_scale),
                    stringResource(Res.string.settings_interface_scale_description),
                    DesktopPrefs.UI_SCALES,
                    settings[DesktopPrefs.uiScale],
                    label = { SettingsChoices.percent(it, locale) },
                    focused = focus == DesktopPrefs.uiScale.key,
                ) {
                    SettingsPanes.changing = DesktopPrefs.uiScale.key
                    vm.set(DesktopPrefs.uiScale, it)
                }
            }
            PrefSwitch(settings, AccessibilityPrefs.disableAnimations, stringResource(Res.string.settings_disable_animations), stringResource(Res.string.settings_disable_animations_description), vm, focus)
            if (!isDesktop) {
                PrefSwitch(settings, AccessibilityPrefs.haptics, stringResource(Res.string.settings_haptics), stringResource(Res.string.settings_haptics_description), vm, focus)
            }
            PrefSwitch(settings, AccessibilityPrefs.doubleTapLike, stringResource(GestureWording.doubleTapLike), stringResource(GestureWording.doubleTapLikeDescription), vm, focus)
            PrefSwitch(settings, AccessibilityPrefs.swipeBackAnywhere, stringResource(GestureWording.swipeBackAnywhere), stringResource(GestureWording.swipeBackAnywhereDescription), vm, focus)
            PrefSwitch(settings, AccessibilityPrefs.swipeBackTilt, stringResource(GestureWording.swipeBackTilt), stringResource(GestureWording.swipeBackTiltDescription), vm, focus)
            // XTA opens Read aloud's settings over this page (openTtsSettings).
            NavigationRow(
                stringResource(Res.string.settings_speech),
                stringResource(Res.string.settings_speech_description),
                ReaderIcons.RecordVoiceOverOutlined,
            ) { voices = true }
        }
    }
    if (voices) VoiceSettingsSheet(onDismiss = { voices = false })
}
