package com.aimdi.xtanative.data

import com.aimdi.xtanative.core.feed.CachedFeedReads
import com.aimdi.xtanative.core.feed.EarlyReads
import com.aimdi.xtanative.core.feed.feedReads
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.core.x.FileAccountHealthStore
import com.aimdi.xtanative.core.x.FileRateLimitStore
import com.aimdi.xtanative.core.x.XAccountHealthStore
import com.aimdi.xtanative.core.x.XClient
import com.aimdi.xtanative.core.x.XGuest
import com.aimdi.xtanative.core.x.XObservedHealthStore
import com.aimdi.xtanative.core.x.XPacer
import com.aimdi.xtanative.core.x.XSigners
import com.aimdi.xtanative.core.x.http.OkHttpXHttp
import com.aimdi.xtanative.core.x.signing.FileSignerStore
import com.aimdi.xtanative.core.x.signing.SigningBootstrap
import com.aimdi.xtanative.data.plugins.PluginPrefs
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.antenna.AntennaStore
import com.aimdi.xtanative.store.backup.BackupRotation
import com.aimdi.xtanative.store.history.ViewHistory
import com.aimdi.xtanative.store.backup.StoredWebDavBaselines
import com.aimdi.xtanative.store.backup.WebDavSyncStateStore
import com.aimdi.xtanative.store.crash.CrashReport
import com.aimdi.xtanative.store.crash.CrashReporter
import com.aimdi.xtanative.store.crash.CrashReports
import com.aimdi.xtanative.store.crash.OkHttpCrashReports
import com.aimdi.xtanative.store.downloads.DownloadQueue
import com.aimdi.xtanative.store.downloads.DownloadTransfer
import com.aimdi.xtanative.store.downloads.FileDownloadHistory
import com.aimdi.xtanative.store.downloads.OkHttpMediaHttp
import com.aimdi.xtanative.store.feed.FeedSnapshots
import com.aimdi.xtanative.store.follows.DiscoveryFeedbackStore
import com.aimdi.xtanative.store.follows.FollowsCache
import com.aimdi.xtanative.store.offline.KeptProfiles
import com.aimdi.xtanative.store.offline.OfflineStore
import com.aimdi.xtanative.store.offline.TimelineCache
import com.aimdi.xtanative.store.published.PublishedDocument
import com.aimdi.xtanative.store.published.RepairsRegistry
import com.aimdi.xtanative.store.reading.ReadingAppearanceStore
import com.aimdi.xtanative.store.reading.ReadingJournal
import com.aimdi.xtanative.store.saved.ArchiveNotesStore
import com.aimdi.xtanative.store.saved.LikesStore
import com.aimdi.xtanative.store.saved.LocalPostsStore
import com.aimdi.xtanative.store.saved.NoteDrafts
import com.aimdi.xtanative.store.saved.ProfileFiltersStore
import com.aimdi.xtanative.store.saved.ProfileNotesStore
import com.aimdi.xtanative.store.saved.SavedStore
import com.aimdi.xtanative.store.search.RecentSearches
import com.aimdi.xtanative.store.settings.AccountPrefs
import com.aimdi.xtanative.store.settings.CrashReportPrefs
import com.aimdi.xtanative.store.settings.SettingsStore
import com.aimdi.xtanative.ui.downloads.Downloading
import com.aimdi.xtanative.ui.downloads.MadeFiles
import com.aimdi.xtanative.ui.downloads.PlatformFiles
import com.aimdi.xtanative.ui.home.ForYouSessionCache
import com.aimdi.xtanative.ui.home.UnreadTally
import com.aimdi.xtanative.ui.media.VideoPlaces
import com.aimdi.xtanative.ui.saved.Keeper
import com.aimdi.xtanative.ui.settings.ChromeAvatar
import com.aimdi.xtanative.ui.settings.DeviceBackup
import com.aimdi.xtanative.ui.settings.KeptSections
import com.aimdi.xtanative.ui.settings.LocalBackups
import com.aimdi.xtanative.ui.settings.MainThreadStalls
import com.aimdi.xtanative.ui.settings.PluginBackups
import com.aimdi.xtanative.ui.settings.SettingsStart
import com.aimdi.xtanative.ui.settings.WebDavSyncCoordinator
import com.aimdi.xtanative.ui.signin.forgetLeftWebSessionsOnce
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Everything the screens share, made once per process by the app's shell
 * (Android's Application, the desktop's main): [files] is the app's private
 * folder, [connection] whether there is one as it changes, [version] this
 * build's, [mockX] the address of XTA's stand-in for X to read instead of
 * x.com (see [MockX]), or null, and [platformFiles] what only the platform
 * does with files: where downloads are saved, and how a file is opened.
 */
class AppGraph(
    private val files: File,
    connection: Flow<Boolean>,
    val version: String,
    private val mockX: String? = null,
    val platformFiles: PlatformFiles = PlatformFiles.Unavailable,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO + keptWriteFailures())

    val sessions = SessionStore(File(files, "session.json"), initial = if (mockX == null) Session() else MockX.session)
    private val feedCaches = HashMap<String, FeedCache>()
    val posts = PostCache()

    /** What the device keeps beside the session (XTA's database and preferences), each store in its own files. */
    private val store = StoreDir(File(files, "store"))
    val settings = SettingsStore(store)

    /** The store's files found unreadable, which nothing writes over meanwhile (Settings › Data names them). */
    val unreadableFiles: StateFlow<Set<String>> get() = store.unreadable
    val recentSearches = RecentSearches(settings)
    val saved = SavedStore(store, scope = scope)
    val likes = LikesStore(store, scope = scope)
    val localPosts = LocalPostsStore(store)
    val archiveNotes = ArchiveNotesStore(store)
    /** The reader's private notes on profiles, and the profiles whose reposts or replies the feeds hide. */
    val profileNotes = ProfileNotesStore(store)
    val profileFilters = ProfileFiltersStore(store)
    val antennas = AntennaStore(store)

    /** The posts and profiles opened, on this device only: no backup or sync reads it. */
    val history = ViewHistory(store)
    val readingJournal = ReadingJournal(store)
    val readingAppearance = ReadingAppearanceStore(store)
    val timelineCache = TimelineCache(store)

    /** The reader's translation service for every network's posts (Settings › Translation), off until chosen. */
    val translation = ReaderTranslation(settings, OkHttpXHttp(), store)

    /** Profiles as X last gave them, shown for a week while X is read again. */
    val keptProfiles = KeptProfiles(store)

    /** What each plugin last gave the mixed timelines, shown at once the next time while it is asked again. */
    val feedSnapshots = FeedSnapshots(store)
    val noteDrafts = NoteDrafts(store)

    /** Whom followed accounts follow, as last read: "Followed by" on a profile, and a group's Discover. */
    val follows = FollowsCache(store)
    val discoveryFeedback = DiscoveryFeedbackStore(store)

    /** Pictures and videos, streamed for downloads and the offline library. */
    private val mediaHttp = OkHttpMediaHttp()
    val offline = OfflineStore(store, mediaHttp)

    /** What keeping on the device needs of the app, for the parts that keep without the whole graph ([LocalKeeper]). */
    val keeper: Keeper by lazy {
        Keeper(saved, likes, settings, localPosts, noteDrafts, offline, ::keep, { requests -> Downloading.batch(this, requests) }, { post, index -> Downloading.media(this, post, index) }, { bytes, name, mime -> Downloading.shareMade(this, bytes, name, mime) })
    }

    /** The picture the reader chose for the upper left (Settings › Accounts' Your avatar). */
    val avatar = ChromeAvatar(File(files, "chrome_avatar"), settings, mediaHttp)

    /** Files the app made wait here while they are saved ([MadeFiles]). */
    internal val madeStaging = File(files, "made-parts")

    /** Partial downloads wait here until they are whole. */
    private val downloadStaging = File(files, "download-parts")
    val downloads = DownloadQueue(
        history = FileDownloadHistory(store),
        runner = DownloadTransfer(mediaHttp, downloadStaging, platformFiles) { platformFiles.sharedStorageAvailable() },
        discard = { entry -> DownloadTransfer.discardEntry(downloadStaging, entry) },
        cleanup = { DownloadTransfer.clearInterruptedFiles(downloadStaging) },
    )

    /** What a restored XTA backup carried that no store here holds yet, kept for the next export. */
    val kept = KeptSections(store)

    /** What the app keeps of the plugin store itself, which a backup carries under XTA's preference. */
    val pluginPrefs = PluginPrefs(store.file("plugins/prefs.json"))

    /** The running plugins' sections of the full backup, which the screens attach as the plugins run. */
    val pluginBackups = PluginBackups(kept, sessions)
    val webDavBaselines = StoredWebDavBaselines(store)
    val webDavSyncState = WebDavSyncStateStore(store)
    val webDavSync: WebDavSyncCoordinator by lazy { WebDavSyncCoordinator(this) }

    /** Crash reports, written down on the device only while the reader has them on, and filed on GitHub with their token. */
    val crashReports = CrashReports(File(files, "crash-reports"))

    /** The app's own copies of the data: one a day, and one before each import or restore (Settings › Data lists them). */
    val localBackups = BackupRotation(File(files, "backups"))
    /** Where the Android app's main-thread watchdog writes down stalls; Diagnostics reads it. */
    val mainThreadStallFile = File(files, MainThreadStalls.FILE)
    val crashReporter = CrashReporter(OkHttpCrashReports(), { settings.load() }, crashReports, version)

    private val lastCrashShown = MutableStateFlow<CrashReport?>(null)

    /** The crash that broke a screen when the app last ran, until the reader dismisses it ([dismissLastCrash]). */
    val lastCrash: StateFlow<CrashReport?> = lastCrashShown.asStateFlow()

    fun dismissLastCrash() {
        lastCrashShown.value = null
    }

    private val startFailed = MutableStateFlow<Throwable?>(null)

    /** Why the device's data could not be opened at start (XTA's failed database migrations); null while it opened. */
    val startFailure: StateFlow<Throwable?> = startFailed.asStateFlow()

    /** Which home feeds have unread posts, and how many: Home's dots, and the title, tray and launcher on the desktop. */
    val unread: UnreadTally by lazy { UnreadTally(this, scope) }

    /** Whether there is a connection, as it changes: the present state first. */
    val online: SharedFlow<Boolean> = connection.shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val http =
        if (mockX == null) OkHttpXHttp() else OkHttpXHttp(OkHttpXHttp.defaultClient.newBuilder().addInterceptor(MockX.interceptor(mockX)).build())
    val signers =
        if (mockX == null) XSigners(SigningBootstrap(http), FileSignerStore(File(files, "signers.json"))) else XSigners({ MockX.signer })

    /** The X accounts turned off for the feeds, as the settings hold them from [start] on: X is read with the others while one is on. */
    @Volatile
    var accountsOff: Set<String> = emptySet()
        private set
    /** Each account's sign-in health, kept across launches as XTA's accounts table keeps it: Diagnostics shows it. */
    val accountHealth: XAccountHealthStore = XObservedHealthStore(FileAccountHealthStore(File(files, "account-health.json")))

    private val dismissedPause = MutableStateFlow<Long?>(null)

    /** Global X read pause already dismissed by the reader, kept across Home navigations. */
    val dismissedReadPauseUntil: StateFlow<Long?> = dismissedPause.asStateFlow()

    fun dismissReadPause(until: Long) {
        dismissedPause.update { current -> maxOf(current ?: 0L, until) }
    }

    val client = XClient(
        http,
        accounts = { sessions.state.value?.accounts.orEmpty() },
        signers = signers,
        guest = XGuest(http),
        health = accountHealth,
        // Accounts hidden from feeds (accountsOff) still contribute all of their requests equally.
        disabledAccounts = { emptySet() },
        requestGapMillis = XPacer.PEOPLE_PACE,
        globalRequestGapMillis = XPacer.GLOBAL_PACE,
        rateLimitStore = FileRateLimitStore(File(files, "rate-limits.json")),
    )

    /** X's reads for the feeds, deduplicated in-flight and cached briefly across Home, Groups, Deck and Wall ([CachedFeedReads]), with startup prefetch ([EarlyReads]). */
    val cachedFeedReads: CachedFeedReads = CachedFeedReads(client.feedReads(), scope)
    val feedReads: EarlyReads = EarlyReads(cachedFeedReads, scope)

    /** In-memory session cache for For you, shared across Home and Deck in this run. */
    val forYouSession: ForYouSessionCache = ForYouSessionCache()

    private val readsReady = CompletableDeferred<Unit>()

    /** Waits until X is read as the reader set it up: the accounts they turned off and the kept query ids in force. */
    suspend fun awaitReadsReady() = readsReady.await()

    /** The Following feed's cache for null, else the group's. */
    @Synchronized
    fun feedCache(groupId: String?): FeedCache {
        val name = if (groupId == null) "feed.json" else "feed-" + groupId.filter { it.isLetterOrDigit() || it == '-' }.take(64) + ".json"
        return feedCaches.getOrPut(name) { FeedCache(File(files, name)) }
    }

    /** Every feed's cache: after an import the follows they showed may be gone. */
    suspend fun clearFeedCaches() {
        cachedFeedReads.clear()
        forYouSession.clear()
        feedSnapshots.clear()
        withContext(Dispatchers.IO) {
            files.listFiles { file -> file.name.startsWith("feed") && file.name.endsWith(".json") }?.forEach { it.delete() }
        }
    }

    /**
     * Runs [write] to its end even when the screen that asked for it goes
     * away: the reading place, kept as the app stops or a window closes. One
     * that fails tells the reader so ([keptWriteFailures]).
     */
    fun keep(write: suspend () -> Unit) {
        writes.launch { write() }
    }

    /** Waits for the [keep] writes under way: a closing desktop app lets them finish first. */
    suspend fun awaitWrites() {
        writes.coroutineContext[Job]?.children?.toList()?.joinAll()
    }

    /**
     * XTA's published repairs (`repairs.json`): the copy last read is in force
     * from the start; the networks take their values from [RepairsRegistry.published].
     */
    val repairs = RepairsRegistry(PublishedDocument(http, PublishedDocument.REPAIRS_URL, store.file("published/repairs.json")))

    fun start() {
        lastCrashShown.value = crashReports.takeLastCrash()
        // A crash the app outlives (the desktop's) is filed at once; one that ends it, at the next start.
        crashReports.install({ settings.state.value?.get(CrashReportPrefs.enabled) == true }, version) {
            if (mockX == null) scope.launch { crashReporter.sendKept() }
        }
        scope.launch { sessions.load() }
        scope.launch { FollowsUpkeep.forgetUnfollowed(sessions.state, follows) }
        // Where long videos were left, taken up from the last run.
        VideoPlaces.keepIn(File(files, "video_places.json"), scope)
        // Files a deleted note's undo set aside, left by the last run: no undo is offered any more.
        scope.launch { runCatching { localPosts.discardSetAside() } }
        // Made files the last run was ended over.
        scope.launch(Dispatchers.IO) { MadeFiles.sweep(madeStaging) }
        scope.launch {
            val loaded = try {
                settings.load()
            } catch (e: Exception) {
                startFailed.value = e
                return@launch
            }
            // In force before any feed reads, which keepAccountsOffInStep and refreshEndpoints, launched below, keep up to date.
            accountsOff = loaded[AccountPrefs.disabledAccountIds].toSet()
            if (mockX == null) SettingsStart.applyKeptEndpoints(loaded, client)
            readsReady.complete(Unit)
            // XTA's launch steps on the settings, once; then the feeds' switches follow the settings.
            scope.launch { SettingsStart.keepSessionInStep(settings, sessions) }
            if (mockX == null) forgetLeftWebSessionsOnce(files)
            scope.launch { SettingsStart.keepAccountsOffInStep(settings) { accountsOff = it } }
            scope.launch {
                DeviceBackup(this@AppGraph).adoptKeptProfiles()
                DeviceBackup(this@AppGraph).adoptKeptGroups()
            }
            scope.launch { LocalBackups.keepDaily(DeviceBackup(this@AppGraph)) }
            scope.launch { webDavSyncState.load() }
            if (mockX == null) {
                scope.launch { SettingsStart.refreshEndpoints(settings, client) }
                scope.launch { crashReporter.sendKept() }
                scope.launch { webDavSync.keepAutoSynced() }
            }
        }
        scope.launch {
            repairs.applyKept()
            if (mockX == null) repairs.refresh()
        }
    }
}
