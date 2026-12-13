package com.aimdi.xtanative.plugins.ente

import com.aimdi.xtanative.store.settings.PrefValue
import com.aimdi.xtanative.store.settings.Settings

/**
 * The Ente plugin's preferences under its `plugin.ente.` prefix, kept and
 * erased on uninstall by the app without bumping the plugin API. The API key
 * ends in `api_key`, so `SecretPrefs.isSecret` excludes it from every export,
 * backup, and crash report.
 */
internal object EntePrefs {
    const val SERVER_URL = "plugin.ente.server_url"
    const val API_KEY = "plugin.ente.api_key"
    const val ALBUM_PER_FOLDER = "plugin.ente.album_per_folder"
    const val INCLUDE_VIDEOS = "plugin.ente.include_videos"

    fun serverUrl(settings: Settings): String = (settings.values[SERVER_URL] as? PrefValue.Text)?.value.orEmpty()

    fun apiKey(settings: Settings): String = (settings.values[API_KEY] as? PrefValue.Text)?.value.orEmpty()

    fun albumPerFolder(settings: Settings): Boolean = (settings.values[ALBUM_PER_FOLDER] as? PrefValue.Bool)?.value ?: true

    fun includeVideos(settings: Settings): Boolean = (settings.values[INCLUDE_VIDEOS] as? PrefValue.Bool)?.value ?: true

    fun withConnection(settings: Settings, serverUrl: String, apiKey: String): Settings =
        settings.with(SERVER_URL, PrefValue.Text(serverUrl)).with(API_KEY, PrefValue.Text(apiKey))

    fun withAlbumPerFolder(settings: Settings, on: Boolean): Settings =
        settings.with(ALBUM_PER_FOLDER, PrefValue.Bool(on))

    fun withIncludeVideos(settings: Settings, on: Boolean): Settings =
        settings.with(INCLUDE_VIDEOS, PrefValue.Bool(on))
}
