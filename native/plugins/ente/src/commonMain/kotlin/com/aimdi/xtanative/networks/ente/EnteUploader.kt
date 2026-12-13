package com.aimdi.xtanative.networks.ente

import com.aimdi.xtanative.core.x.model.XMedia
import java.io.InterruptedIOException
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * What has already been sent to Ente from this device, kept locally so
 * re-filing a post skips re-downloading and re-uploading videos and photos
 * already on the server.
 */
interface EnteUploadLog {
    /** The media ids among [ids] not uploaded yet. */
    suspend fun pending(ids: Set<String>): Set<String>

    /** Notes that [mediaId] is on the server, as [assetId] when Ente said. */
    suspend fun record(mediaId: String, assetId: String?)
}

/** How an upload run ended, so callers can report it without knowing the API. */
enum class EnteUploadStatus { NOTHING_TO_DO, NOT_CONFIGURED, DONE, FAILED }

/**
 * Summary of one upload run: [uploaded] new files, [duplicates] recognized by
 * hash (not a failure), and [failures]; [problem] explains why the bridge
 * refused a file, or is null when only the source post's media failed to load.
 */
data class EnteUploadReport(
    val status: EnteUploadStatus,
    val uploaded: Int = 0,
    val duplicates: Int = 0,
    val failures: Int = 0,
    val problem: EnteProblem? = null,
)

private class EnteFileSent(val result: EnteUploadResult?, val problem: EnteProblem? = null, val stops: Boolean = false)

/**
 * Sends the photos and videos of a kept or shared post to the reader's own
 * MCP_Ente bridge for end-to-end encrypted backup into their self-hosted Ente
 * Photos instance.
 */
class EnteUploader(
    private val http: EnteHttp,
    private val log: EnteUploadLog,
    private val clock: () -> Instant = Instant::now,
) {
    private val client = EnteClient(http)

    /**
     * Uploads what of [media] is not on the server yet, to [serverUrl] with
     * [apiKey], filing each file into [albumName] when set. One file failing
     * does not stop the remaining files unless the server refused in a way that
     * holds for every file.
     */
    suspend fun upload(
        media: List<XMedia>,
        serverUrl: String,
        apiKey: String,
        includeVideos: Boolean = true,
        albumName: String? = null,
        skipLog: Boolean = false,
    ): EnteUploadReport {
        val server = EnteServer.of(serverUrl, apiKey) ?: return EnteUploadReport(EnteUploadStatus.NOT_CONFIGURED)
        val candidates = enteUploadableMedia(media, includeVideos).ifEmpty { return EnteUploadReport(EnteUploadStatus.NOTHING_TO_DO) }
        val todo = if (skipLog) {
            candidates
        } else {
            val ids = candidates.map { it.id }.toSet()
            val pending = orNull { log.pending(ids) } ?: ids
            candidates.filter { it.id in pending }.ifEmpty { return EnteUploadReport(EnteUploadStatus.NOTHING_TO_DO) }
        }
        val results = sendAll(server, todo, albumName)
        return reportOf(results)
    }

    private suspend fun sendAll(server: EnteServer, todo: List<EnteUploadableMedia>, albumName: String?): List<EnteFileSent> {
        val sent = mutableListOf<EnteFileSent>()
        for (media in todo) {
            val last = sent.lastOrNull()
            sent += if (last?.stops == true) EnteFileSent(null, last.problem, stops = true) else sendOne(server, media, albumName)
        }
        return sent
    }

    private suspend fun sendOne(server: EnteServer, media: EnteUploadableMedia, albumName: String?): EnteFileSent {
        val file = orNull { http.download(media.url.toHttpUrl()) }
        if (file == null || file.code != 200) return EnteFileSent(null)
        return try {
            val result = client.upload(server, file.bytes, media.fileName, media.id, clock(), albumName)
            orNull { log.record(media.id, result.assetId) }
            EnteFileSent(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            EnteProblem.of(e).let { EnteFileSent(null, it, stops = it in STOPS_THE_RUN && e !is InterruptedIOException) }
        }
    }

    private fun reportOf(results: List<EnteFileSent>): EnteUploadReport {
        val uploaded = results.count { it.result?.outcome == EnteUploadOutcome.CREATED }
        val duplicates = results.count { it.result?.outcome == EnteUploadOutcome.DUPLICATE }
        val failures = results.count { it.result == null }
        val problem = results.firstNotNullOfOrNull { it.problem }
        val status = if (uploaded == 0 && duplicates == 0) EnteUploadStatus.FAILED else EnteUploadStatus.DONE
        return EnteUploadReport(status, uploaded, duplicates, failures, problem)
    }

    private companion object {
        val STOPS_THE_RUN = setOf(EnteProblem.UNAUTHORIZED, EnteProblem.BAD_SERVER, EnteProblem.NETWORK)
    }
}
