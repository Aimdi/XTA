package com.aimdi.xtanative.plugins.ente

import com.aimdi.xtanative.core.x.model.XMedia
import com.aimdi.xtanative.networks.ente.EnteClient
import com.aimdi.xtanative.networks.ente.EnteProblem
import com.aimdi.xtanative.networks.ente.EnteServer
import com.aimdi.xtanative.networks.ente.EnteUploadReport
import com.aimdi.xtanative.networks.ente.EnteUploadStatus
import com.aimdi.xtanative.networks.ente.EnteUploader
import com.aimdi.xtanative.store.saved.SavedMedia
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.ui.plugins.ConnectionStatus
import com.aimdi.xtanative.ui.plugins.PluginFiledPost
import com.aimdi.xtanative.ui.plugins.PluginSharedPost
import com.aimdi.xtanative.ui.plugins.PluginText
import com.aimdi.xtanative.ui.plugins.answeredOr

/**
 * Sends a filed or shared post's media to the reader's own MCP_Ente bridge and
 * runs the settings' connection test, translating every outcome into plugin text.
 */
internal object EnteSaves {
    /** Uploads [post]'s media when filed into a folder set to auto-upload. */
    suspend fun upload(uploader: EnteUploader, settings: Settings, post: PluginFiledPost): EnteUploadReport = uploader.upload(
        media = post.media.map(::xMedia),
        serverUrl = EntePrefs.serverUrl(settings),
        apiKey = EntePrefs.apiKey(settings),
        includeVideos = EntePrefs.includeVideos(settings),
        albumName = post.folder.takeIf { EntePrefs.albumPerFolder(settings) },
    )

    /** Uploads [post]'s media on demand from a post's action sheet. */
    suspend fun uploadShared(uploader: EnteUploader, settings: Settings, post: PluginSharedPost): EnteUploadReport = uploader.upload(
        media = post.media.map(::xMedia),
        serverUrl = EntePrefs.serverUrl(settings),
        apiKey = EntePrefs.apiKey(settings),
        includeVideos = EntePrefs.includeVideos(settings),
        albumName = null,
        skipLog = true,
    )

    /** Notice shown after a folder auto-upload; null when there was nothing new to send. */
    fun notice(report: EnteUploadReport): PluginText? = when (report.status) {
        EnteUploadStatus.NOTHING_TO_DO -> null
        EnteUploadStatus.NOT_CONFIGURED -> Strings.not_configured
        EnteUploadStatus.DONE -> Strings.upload_done
        EnteUploadStatus.FAILED -> report.problem?.let(::problem) ?: Strings.upload_failed
    }

    /** Notice shown after an explicit "Upload to Ente" tap from a post sheet. */
    fun manualNotice(report: EnteUploadReport): PluginText = when (report.status) {
        EnteUploadStatus.NOTHING_TO_DO -> Strings.nothing_to_upload
        EnteUploadStatus.NOT_CONFIGURED -> Strings.not_configured
        EnteUploadStatus.DONE -> Strings.upload_done
        EnteUploadStatus.FAILED -> report.problem?.let(::problem) ?: Strings.upload_failed
    }

    /** Whether the MCP_Ente server at [address] accepts [apiKey] and has a live Ente session. */
    suspend fun test(client: EnteClient, address: String, apiKey: String): Pair<ConnectionStatus, PluginText> {
        val server = EnteServer.of(address, apiKey) ?: return ConnectionStatus.FAILED to Strings.not_configured
        return answeredOr({ ConnectionStatus.FAILED to problem(EnteProblem.of(it)) }) {
            client.verify(server)
            ConnectionStatus.OK to Strings.test_ok
        }
    }

    fun problem(problem: EnteProblem): PluginText = when (problem) {
        EnteProblem.NOT_CONFIGURED -> Strings.not_configured
        EnteProblem.UNAUTHORIZED -> Strings.error_unauthorized
        EnteProblem.BAD_SERVER -> Strings.error_server_url
        EnteProblem.NETWORK -> Strings.error_network
        EnteProblem.SERVER -> Strings.error_generic
    }

    private fun xMedia(media: SavedMedia): XMedia = XMedia(media.kind, media.url, width = null, height = null, variants = media.variants)
}
