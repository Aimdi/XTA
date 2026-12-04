package com.aimdi.xtanative.ui.settings

import com.aimdi.xtanative.data.AppGraph
import com.aimdi.xtanative.store.backup.ExportChoice
import com.aimdi.xtanative.store.backup.OkHttpWebDav
import com.aimdi.xtanative.store.backup.WebDavConfig
import com.aimdi.xtanative.store.backup.WebDavOutcome
import com.aimdi.xtanative.store.backup.WebDavProbe
import com.aimdi.xtanative.store.backup.WebDavResult
import com.aimdi.xtanative.store.backup.WebDavSync
import com.aimdi.xtanative.store.backup.WebDavSyncAction
import com.aimdi.xtanative.store.backup.WebDavSyncLogEntry
import com.aimdi.xtanative.store.backup.WebDavVersion
import com.aimdi.xtanative.store.backup.XtaTime
import com.aimdi.xtanative.store.settings.DataPrefs
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Result of a two-way smart sync against a WebDAV / Nextcloud server. */
sealed interface SmartSyncResult {
    data object UpToDate : SmartSyncResult
    data object Uploaded : SmartSyncResult
    data object Downloaded : SmartSyncResult
    data object Merged : SmartSyncResult
    data class Failed(val result: WebDavResult, val backupProblem: BackupRead? = null) : SmartSyncResult
}

/**
 * Coordinates manual and automatic WebDAV / Nextcloud sync for the app:
 * - Serializes operations via a [Mutex] so background auto-sync and manual actions never race.
 * - Performs two-way smart sync (merge unseen remote changes, then push only when local differs).
 * - Skips no-op uploads when neither local content nor the remote ETag changed.
 * - Never pushes while any local store file is unreadable.
 */
class WebDavSyncCoordinator(
    private val graph: AppGraph,
    private val sync: WebDavSync = WebDavSync(OkHttpWebDav(), graph.webDavBaselines),
    private val clock: () -> Instant = Instant::now,
) {
    private val mutex = Mutex()
    private val busy = MutableStateFlow(false)

    val syncing: StateFlow<Boolean> = busy.asStateFlow()

    /**
     * Two-way sync:
     * 1. If the server has no backup yet, uploads local data.
     * 2. If the server matches our last baseline ETag, skips upload when unchanged, otherwise uploads local changes.
     * 3. If the server changed elsewhere (or this is a new device), safely merges remote into local
     *    (taking a local `BEFORE_RESTORE` snapshot first), acknowledges the baseline, and uploads the
     *    merged document only if local added data beyond what the server already had.
     */
    suspend fun syncNow(config: WebDavConfig? = null, includeAccounts: Boolean? = null): SmartSyncResult = mutex.withLock {
        runSyncLocked(config, includeAccounts)
    }

    private suspend fun runSyncLocked(config: WebDavConfig?, includeAccounts: Boolean?): SmartSyncResult {
        busy.value = true
        return try {
            syncingNow(config, includeAccounts)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            val failed = WebDavResult(WebDavOutcome.NETWORK_ERROR)
            recordFailure(failed)
            SmartSyncResult.Failed(failed)
        } finally {
            busy.value = false
        }
    }

    /** Manual upload (optionally [force] overwriting after an explicit user conflict decision while still archiving the server copy). */
    suspend fun uploadOnly(config: WebDavConfig, includeAccounts: Boolean, force: Boolean = false): WebDavResult = mutex.withLock {
        busy.value = true
        try {
            if (!localStoreHealthy()) {
                val failed = WebDavResult(WebDavOutcome.SERVER_ERROR, detail = "Local store unreadable")
                recordFailure(failed)
                return failed
            }
            val body = DeviceBackup(graph, clock).export(ExportChoice.everything(includeAccounts = includeAccounts))
            if (!localStoreHealthy()) {
                val failed = WebDavResult(WebDavOutcome.SERVER_ERROR, detail = "Local store unreadable")
                recordFailure(failed)
                return failed
            }
            val hash = withContext(Dispatchers.Default) { WebDavSync.contentFingerprint(body) }
            val result = withContext(NonCancellable) { sync.upload(config, body, force = force) }
            if (result.isSuccess) {
                recordSuccess(config, WebDavSyncAction.UPLOADED, hash, body)
            } else if (result.outcome != WebDavOutcome.CONFLICT) {
                recordFailure(result)
            }
            result
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            val failed = WebDavResult(WebDavOutcome.NETWORK_ERROR)
            recordFailure(failed)
            failed
        } finally {
            busy.value = false
        }
    }

    suspend fun download(config: WebDavConfig): WebDavResult = sync.download(config)

    suspend fun downloadVersion(config: WebDavConfig, version: WebDavVersion): WebDavResult = sync.downloadVersion(config, version)

    suspend fun testConnection(config: WebDavConfig): WebDavProbe = sync.testConnection(config)

    /** Called after the reader confirms restoring a downloaded server backup or archived version. */
    suspend fun recordRestore(config: WebDavConfig, downloaded: WebDavResult?, includeAccounts: Boolean? = null) = mutex.withLock {
        val currentIncludeAccounts = runCatching { graph.settings.load()[DataPrefs.webDavIncludeAccounts] }.getOrNull()
            ?: includeAccounts
            ?: false
        if (downloaded != null) sync.acknowledge(config, downloaded)
        val body = runCatching {
            DeviceBackup(graph, clock).export(ExportChoice.everything(includeAccounts = currentIncludeAccounts))
        }.getOrNull()
        val hash = withContext(Dispatchers.Default) { WebDavSync.contentFingerprint(body) }
        recordSuccess(config, WebDavSyncAction.DOWNLOADED, hash, body)
    }

    suspend fun setAutoSync(enabled: Boolean) {
        graph.webDavSyncState.update { it.copy(autoSync = enabled) }
    }

    /** Background loop: syncs shortly after launch, on network reconnect, and periodically while auto-sync is on. */
    suspend fun keepAutoSynced() {
        delay(AUTO_SYNC_INITIAL_DELAY)
        coroutineScope {
            launch {
                var wasOnline = false
                graph.online.collect { isOnline ->
                    if (isOnline && !wasOnline) runAutoSyncIfDue()
                    wasOnline = isOnline
                }
            }
            while (true) {
                delay(AUTO_SYNC_INTERVAL)
                runAutoSyncIfDue()
            }
        }
    }

    internal suspend fun runAutoSyncIfDue(): SmartSyncResult? = mutex.withLock {
        val state = graph.webDavSyncState.load()
        if (!state.autoSync) return null
        if (graph.online.replayCache.lastOrNull() == false) return null
        val settings = runCatching { graph.settings.load() }.getOrNull() ?: return null
        val config = WebDavConfig(
            settings[DataPrefs.webDavUrl],
            settings[DataPrefs.webDavUsername],
            settings[DataPrefs.webDavPassword],
        )
        if (!config.isComplete || config.address == null) return null
        if (!localStoreHealthy()) return null
        val lastAttempt = XtaTime.parse(state.lastAttemptAt)
        val now = clock()
        // A last attempt in the future (the clock was set back) holds nothing up.
        if (lastAttempt != null && now.epochSecond - lastAttempt.epochSecond in 0 until MIN_AUTO_SYNC_GAP.inWholeSeconds) return null
        runSyncLocked(config, settings[DataPrefs.webDavIncludeAccounts])
    }

    private suspend fun syncingNow(configOverride: WebDavConfig?, includeAccountsOverride: Boolean?): SmartSyncResult {
        val settings = graph.settings.load()
        val state = graph.webDavSyncState.load()
        val config = configOverride ?: WebDavConfig(
            settings[DataPrefs.webDavUrl],
            settings[DataPrefs.webDavUsername],
            settings[DataPrefs.webDavPassword],
        )
        val includeAccounts = includeAccountsOverride ?: settings[DataPrefs.webDavIncludeAccounts]
        if (!config.isComplete) return SmartSyncResult.Failed(WebDavResult(WebDavOutcome.NOT_CONFIGURED))
        if (config.address == null) return SmartSyncResult.Failed(WebDavResult(WebDavOutcome.INSECURE_URL))
        if (!localStoreHealthy()) {
            val failed = WebDavResult(WebDavOutcome.SERVER_ERROR, detail = "Local store unreadable")
            recordFailure(failed)
            return SmartSyncResult.Failed(failed)
        }

        val configKey = WebDavSync.baselineKey(config)
        val backup = DeviceBackup(graph, clock)
        val localBody = backup.export(ExportChoice.everything(includeAccounts = includeAccounts))
        if (!localStoreHealthy()) {
            val failed = WebDavResult(WebDavOutcome.SERVER_ERROR, detail = "Local store unreadable")
            recordFailure(failed)
            return SmartSyncResult.Failed(failed)
        }
        val localHash = withContext(Dispatchers.Default) { WebDavSync.contentFingerprint(localBody) }

        val remote = sync.download(config)
        return when (remote.outcome) {
            WebDavOutcome.NOT_FOUND -> {
                val uploaded = withContext(NonCancellable) { sync.upload(config, localBody) }
                if (uploaded.isSuccess) {
                    recordSuccess(config, WebDavSyncAction.UPLOADED, localHash, localBody)
                    SmartSyncResult.Uploaded
                } else {
                    recordFailure(uploaded)
                    SmartSyncResult.Failed(uploaded)
                }
            }
            WebDavOutcome.SUCCESS -> {
                val remoteEtag = remote.etag
                if (remoteEtag == null) {
                    val unsafe = WebDavResult(WebDavOutcome.UNSAFE_SERVER)
                    recordFailure(unsafe)
                    return SmartSyncResult.Failed(unsafe)
                }
                val baseline = sync.baseline(config)
                if (baseline == remoteEtag) {
                    if (localHash != null && state.lastSyncConfigKey == configKey && state.lastSyncedHash == localHash) {
                        recordSuccess(config, WebDavSyncAction.UP_TO_DATE, localHash, localBody)
                        SmartSyncResult.UpToDate
                    } else {
                        val uploaded = withContext(NonCancellable) { sync.upload(config, localBody) }
                        if (uploaded.isSuccess) {
                            recordSuccess(config, WebDavSyncAction.UPLOADED, localHash, localBody)
                            SmartSyncResult.Uploaded
                        } else {
                            recordFailure(uploaded)
                            SmartSyncResult.Failed(uploaded)
                        }
                    }
                } else {
                    when (val read = BackupRead.read(remote.body)) {
                        BackupRead.NotABackup, BackupRead.Unsupported -> {
                            val failed = WebDavResult(WebDavOutcome.SERVER_ERROR, detail = "Invalid remote backup")
                            recordFailure(failed)
                            SmartSyncResult.Failed(failed, backupProblem = read)
                        }
                        BackupRead.Empty -> {
                            sync.acknowledge(config, remote)
                            val uploaded = withContext(NonCancellable) { sync.upload(config, localBody) }
                            if (uploaded.isSuccess) {
                                recordSuccess(config, WebDavSyncAction.UPLOADED, localHash, localBody)
                                SmartSyncResult.Uploaded
                            } else {
                                recordFailure(uploaded)
                                SmartSyncResult.Failed(uploaded)
                            }
                        }
                        is BackupRead.Ready -> {
                            val remoteHash = withContext(Dispatchers.Default) { WebDavSync.contentFingerprint(remote.body) }
                            // The device's own sign-ins stay: the server's copy of one may be the older session.
                            val skipped = backup.restore(read.document, includeReadPositions = true, keepsSignIns = true)
                            if (skipped.isNotEmpty() || !localStoreHealthy()) {
                                // A store refused its part: what the device now holds lacks it, and sent up it would
                                // replace the server's whole copy. Nothing is acknowledged, so the next sync merges again.
                                val detail = if (skipped.isNotEmpty()) {
                                    "Partial restore: ${skipped.joinToString { it.name.lowercase() }}"
                                } else {
                                    "Local store unreadable"
                                }
                                val failed = WebDavResult(WebDavOutcome.SERVER_ERROR, detail = detail)
                                recordFailure(failed)
                                SmartSyncResult.Failed(failed)
                            } else {
                                sync.acknowledge(config, remote)
                                val mergedBody = backup.export(ExportChoice.everything(includeAccounts = includeAccounts))
                                val mergedHash = withContext(Dispatchers.Default) { WebDavSync.contentFingerprint(mergedBody) }
                                if (mergedHash != null && mergedHash == remoteHash) {
                                    recordSuccess(config, WebDavSyncAction.DOWNLOADED, mergedHash, mergedBody)
                                    SmartSyncResult.Downloaded
                                } else {
                                    val uploaded = withContext(NonCancellable) { sync.upload(config, mergedBody) }
                                    if (uploaded.isSuccess) {
                                        recordSuccess(config, WebDavSyncAction.MERGED, mergedHash, mergedBody)
                                        SmartSyncResult.Merged
                                    } else {
                                        recordFailure(uploaded)
                                        SmartSyncResult.Failed(uploaded)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                recordFailure(remote)
                SmartSyncResult.Failed(remote)
            }
        }
    }

    private fun localStoreHealthy(): Boolean =
        graph.unreadableFiles.value.isEmpty() && graph.sessions.failure.value == null

    private suspend fun recordSuccess(config: WebDavConfig, action: WebDavSyncAction, hash: String?, body: String? = null) {
        val nowIso = XtaTime.iso(clock())
        val configKey = if (config.address != null) WebDavSync.baselineKey(config) else null
        val bytes = body?.toByteArray(Charsets.UTF_8)?.size?.toLong()
        val session = graph.sessions.state.value
        val subscriptions = session?.following?.size
        val groups = session?.groups?.size
        val savedPosts = runCatching { graph.saved.content().posts.size }.getOrNull()
        val entry = WebDavSyncLogEntry(at = nowIso, action = action, bytes = bytes)
        withContext(NonCancellable) {
            graph.settings.set(DataPrefs.webDavLastSyncAt, nowIso)
            graph.webDavSyncState.update {
                it.copy(
                    lastSyncedHash = hash ?: it.lastSyncedHash,
                    lastSyncConfigKey = configKey ?: it.lastSyncConfigKey,
                    lastAttemptAt = nowIso,
                    lastSuccessAt = nowIso,
                    lastAction = action,
                    lastError = null,
                    lastDetail = null,
                    lastBytes = bytes ?: it.lastBytes,
                    lastSubscriptions = subscriptions ?: it.lastSubscriptions,
                    lastGroups = groups ?: it.lastGroups,
                    lastSavedPosts = savedPosts ?: it.lastSavedPosts,
                ).withHistoryEntry(entry)
            }
        }
    }

    private suspend fun recordFailure(result: WebDavResult) {
        val nowIso = XtaTime.iso(clock())
        val entry = WebDavSyncLogEntry(at = nowIso, action = WebDavSyncAction.FAILED, error = result.outcome, detail = result.detail)
        withContext(NonCancellable) {
            graph.webDavSyncState.update {
                it.copy(
                    lastAttemptAt = nowIso,
                    lastAction = WebDavSyncAction.FAILED,
                    lastError = result.outcome,
                    lastDetail = result.detail,
                ).withHistoryEntry(entry)
            }
        }
    }

    companion object {
        val AUTO_SYNC_INITIAL_DELAY: Duration = 20.seconds
        val AUTO_SYNC_INTERVAL: Duration = 30.minutes
        val MIN_AUTO_SYNC_GAP: Duration = 5.minutes
    }
}
