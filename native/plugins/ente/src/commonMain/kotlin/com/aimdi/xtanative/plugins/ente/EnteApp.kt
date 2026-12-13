package com.aimdi.xtanative.plugins.ente

import com.aimdi.xtanative.networks.ente.EnteClient
import com.aimdi.xtanative.networks.ente.EnteHttp
import com.aimdi.xtanative.networks.ente.EnteUploader
import com.aimdi.xtanative.networks.ente.OkHttpEnteHttp
import com.aimdi.xtanative.ui.plugins.ConnectionState
import com.aimdi.xtanative.ui.plugins.PluginFiledPost
import com.aimdi.xtanative.ui.plugins.PluginHost
import com.aimdi.xtanative.ui.plugins.PluginSharedPost

/**
 * Runtime state for the Ente plugin: the reader's MCP_Ente bridge settings
 * (stored under `plugin.ente.*`) and the local upload log in its own store
 * folder. Sending post media to the reader's own Ente Photos bridge is the
 * only write it makes.
 */
internal class EnteApp(val host: PluginHost, http: EnteHttp = OkHttpEnteHttp()) {
    private val client = EnteClient(http)
    val log = EnteDeviceLog(host.store.file("uploads.json"))
    private val uploader = EnteUploader(http, log)

    /** A post filed in a folder set to auto-upload: sends its media and reports the outcome. */
    suspend fun filed(post: PluginFiledPost) {
        val language = host.language
        val report = host.working(Strings.uploading.get(language)) { EnteSaves.upload(uploader, host.settings.current(), post) }
        EnteSaves.notice(report)?.let { host.tell(it.get(language)) }
    }

    /** A post chosen from a post's menu ("Upload to Ente"): sends its media immediately. */
    suspend fun uploadPost(post: PluginSharedPost) {
        val language = host.language
        val report = host.working(Strings.uploading.get(language)) { EnteSaves.uploadShared(uploader, host.settings.current(), post) }
        host.tell(EnteSaves.manualNotice(report).get(language))
    }

    /** Tests the MCP_Ente connection for the typed fields, in [language]. */
    suspend fun test(address: String, apiKey: String, language: String): ConnectionState {
        val (status, words) = EnteSaves.test(client, address.trim(), apiKey.trim())
        return ConnectionState(status, words.get(language))
    }

    /** Persists the trimmed bridge URL and API key. */
    suspend fun keep(address: String, apiKey: String) {
        host.settings.tryUpdate { EntePrefs.withConnection(it, address.trim(), apiKey.trim()) }
    }

    /** Persists the album-per-folder toggle. */
    suspend fun setAlbumPerFolder(on: Boolean) {
        host.settings.tryUpdate { EntePrefs.withAlbumPerFolder(it, on) }
    }

    /** Persists the include-videos toggle. */
    suspend fun setIncludeVideos(on: Boolean) {
        host.settings.tryUpdate { EntePrefs.withIncludeVideos(it, on) }
    }
}
