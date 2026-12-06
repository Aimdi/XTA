package com.aimdi.xtanative.store

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.store.antenna.AntennaScope
import com.aimdi.xtanative.store.antenna.AntennaStore
import com.aimdi.xtanative.store.backup.StoredWebDavBaselines
import com.aimdi.xtanative.store.backup.WebDavOutcome
import com.aimdi.xtanative.store.backup.WebDavSyncAction
import com.aimdi.xtanative.store.backup.WebDavSyncLogEntry
import com.aimdi.xtanative.store.backup.WebDavSyncStateStore
import com.aimdi.xtanative.store.downloads.DownloadEntry
import com.aimdi.xtanative.store.downloads.DownloadStatus
import com.aimdi.xtanative.store.downloads.FileDownloadHistory
import com.aimdi.xtanative.store.feed.FeedSnapshots
import com.aimdi.xtanative.store.feed.SnapshotPost
import com.aimdi.xtanative.store.follows.DiscoveryFeedbackStore
import com.aimdi.xtanative.store.follows.FollowsCache
import com.aimdi.xtanative.store.follows.Judgement
import com.aimdi.xtanative.store.follows.KnownFollow
import com.aimdi.xtanative.store.history.HistoryEntry
import com.aimdi.xtanative.store.history.HistoryKind
import com.aimdi.xtanative.store.history.ViewHistory
import com.aimdi.xtanative.store.offline.CachedTimeline
import com.aimdi.xtanative.store.offline.KeptProfiles
import com.aimdi.xtanative.store.offline.TimelineCache
import com.aimdi.xtanative.store.published.PublishedDocument
import com.aimdi.xtanative.store.published.RepairsRegistry
import com.aimdi.xtanative.store.reading.ArticleReadPoint
import com.aimdi.xtanative.store.reading.ReadingAppearance
import com.aimdi.xtanative.store.reading.ReadingAppearanceStore
import com.aimdi.xtanative.store.reading.ReadingJournal
import com.aimdi.xtanative.store.saved.ArchiveNotesStore
import com.aimdi.xtanative.store.saved.LocalPosts
import com.aimdi.xtanative.store.saved.LocalPostsStore
import com.aimdi.xtanative.store.saved.NoteDraft
import com.aimdi.xtanative.store.saved.NoteDrafts
import com.aimdi.xtanative.store.saved.NoteMedia
import com.aimdi.xtanative.store.saved.ProfileFiltersStore
import com.aimdi.xtanative.store.saved.ProfileNotesStore
import com.aimdi.xtanative.store.saved.XtaTweetJson
import com.aimdi.xtanative.store.saved.readEveryPart
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * The files the device's stores keep, which a crash, a newer build or a
 * hand may have left in any shape: each is first written by its own store,
 * then every mutant of it is read back as the store reads it (a damaged one
 * as empty, a miss, or the store's own refusal) and changed once more,
 * without a crash.
 */
class DeviceFilesMutantsTest {
    private val post = checkNotNull(
        XtaTweetJson.decode(
            J.parse(
                """{"id_str":"99","created_at":"2022-01-01T10:00:00Z","full_text":"Hello @a","user":{"id_str":"1","screen_name":"someone","name":"Some One",
                "profile_image_url_https":"https://pbs.twimg.com/a.jpg","verified":true},"entities":{"user_mentions":[{"screen_name":"a","indices":[6,8]}]},
                "extended_entities":{"media":[{"id_str":"m1","type":"photo","media_url_https":"https://pbs.twimg.com/media/a.jpg"}]}}""",
            ),
        ),
    )

    @Test
    fun notesFiltersAndDraftsReadAsWhatTheyHoldOrAsNothing() = Mutated.assertNoCrashes(
        *mutants("profile notes", { ProfileNotesStore(it).apply { set("1", "a note"); set("2", "another") } }) { dir ->
            ProfileNotesStore(dir).apply { of("1"); content(); set("3", "new") }
        },
        *mutants("profile filters", { ProfileFiltersStore(it).apply { setRepostsHidden("1", "A", true); setRepliesHidden("2", "B", true) } }) { dir ->
            ProfileFiltersStore(dir).apply { filters().let { it.hiddenRepostHandles; it.hiddenReplyHandles }; content(); setRepostsHidden("3", "C", true) }
        },
        *mutants("notes", {
            LocalPostsStore(it).apply {
                val first = save("a note", listOf(NoteMedia("m", "a.png", "image/png")), quotedId = "99", quoted = XtaTweetJson.encode(post))!!
                save("a reply", replyTo = first.id)
            }
        }) { dir ->
            LocalPostsStore(dir).apply {
                val notes = notes()
                LocalPosts.roots(notes).forEach { root -> LocalPosts.thread(notes, root.id) }
                notes.forEach { readEveryPart(it.quoted); LocalPosts.threadRootId(notes, it.id) }
                content()
                save("new")
            }
        },
        *mutants("archive notes", { ArchiveNotesStore(it).apply { highlight("1", "a quote", "a note"); toggleTag("1", "tag"); setExtracted("2", "text") } }) { dir ->
            ArchiveNotesStore(dir).apply { of("1").searchable; content(); toggleTag("3", "new") }
        },
        *mutants("drafts", { NoteDrafts(it).apply { write("note", NoteDraft("draft", listOf(NoteMedia("m", "a.png", "image/png")), "1")) } }) { dir ->
            NoteDrafts(dir).apply { read("note"); write("other", NoteDraft("new")) }
        },
    )

    @Test
    fun readingPlacesAndTheReadersTypeReadWithinBounds() = Mutated.assertNoCrashes(
        *mutants("reading places", { ReadingJournal(it).apply { put("a", ArticleReadPoint(0.5, 3, 1.5, false, 10)); put("b", ArticleReadPoint(completed = true, updatedAt = 20)) } }) { dir ->
            ReadingJournal(dir).apply { point("a"); content(); put("c", ArticleReadPoint(0.1)) }
        },
        *mutants("reading appearance", { ReadingAppearanceStore(it).set(ReadingAppearance(20.0, 1.8)) }) { dir ->
            ReadingAppearanceStore(dir).apply { get(); set(ReadingAppearance(22.0, 2.0)) }
        },
    )

    @Test
    fun antennasHistoryAndRecentReadsReadAsLists() = Mutated.assertNoCrashes(
        *mutants("antennas", { AntennaStore(it).apply { save("A", listOf("dart", "kotlin"), listOf("java"), AntennaScope.FOLLOWING); save("B", listOf("x")) } }) { dir ->
            AntennaStore(dir).apply { load(); save("C", listOf("new")) }
        },
        *mutants("history", {
            ViewHistory(it).apply {
                record(HistoryEntry(HistoryKind.POST, "99", "Some One", "someone", "Hello", 10))
                record(HistoryEntry(HistoryKind.PROFILE, "someone", "Some One", "someone", at = 20))
            }
        }) { dir ->
            ViewHistory(dir).apply { load().forEach { it.matches("some") }; record(HistoryEntry(HistoryKind.POST, "100", "", "", at = 30)) }
        },
        *mutants("follows", { FollowsCache(it, clock = { NOW }).remember("member-1", listOf(KnownFollow("2", "two", "Two", "https://a/b.jpg", "bio"), KnownFollow("3", "three", "Three"))) }) { dir ->
            FollowsCache(dir, clock = { NOW }).apply { remembered(); prioritize(listOf("member-1", "member-2")) }
        },
        *mutants("discovery", { DiscoveryFeedbackStore(it).set("g", mapOf("a" to Judgement(Judgement.MORE, listOf("dart")), "b" to Judgement(Judgement.LESS, emptyList()))) }) { dir ->
            DiscoveryFeedbackStore(dir).apply { of("g"); set("g", mapOf("c" to Judgement(Judgement.MORE, emptyList()))) }
        },
    )

    @Test
    fun whatIsKeptOfTheNetworksIsAMissOrWhatWasKept() = Mutated.assertNoCrashes(
        *mutants("feed snapshots", { FeedSnapshots(it, clock = { NOW }).write("bluesky:home", listOf(SnapshotPost("p", 5, J.parse("""{"uri":"at://p","text":"t"}""").raw!!))) }) { dir ->
            FeedSnapshots(dir, clock = { NOW }).apply { read("bluesky:home")?.posts?.forEach { it.snapshot.toString() } }
        },
        *mutants("timelines", { TimelineCache(it, clock = { NOW }).write(TimelineCache.threadKey("99"), CachedTimeline(listOf(XThread("99", listOf(post))), "bottom", "top")) }) { dir ->
            TimelineCache(dir, clock = { NOW }).apply { read(TimelineCache.threadKey("99"), Long.MAX_VALUE); readStale(TimelineCache.threadKey("99")) }
        },
        *mutants("profiles", { KeptProfiles(it, clock = { NOW }).remember(post.author, listOf("99")) }) { dir ->
            KeptProfiles(dir, clock = { NOW }).apply { byId(post.author.id); byName(post.author.screenName) }
        },
        *mutants("repairs", { repairs(it).refresh() }) { dir -> repairs(dir).applyKept() },
    )

    @Test
    fun theSyncsOwnFilesReadAsItsStateOrAsNone() = Mutated.assertNoCrashes(
        *mutants("sync state", {
            WebDavSyncStateStore(it).update { state ->
                state.copy(autoSync = true, lastSyncedHash = "h", lastAction = WebDavSyncAction.UPLOADED, lastError = WebDavOutcome.CONFLICT, lastBytes = 10, lastSavedPosts = 2)
                    .withHistoryEntry(WebDavSyncLogEntry("2026-01-01T00:00:00Z", WebDavSyncAction.FAILED, WebDavOutcome.NETWORK_ERROR, "detail", 5))
            }
        }) { dir ->
            WebDavSyncStateStore(dir).apply { load(); update { it.copy(lastDetail = "again") } }
        },
        *mutants("baselines", { StoredWebDavBaselines(it).apply { write("a", "\"1\""); write("b", "\"2\"") } }) { dir ->
            StoredWebDavBaselines(dir).apply { read("a"); write("c", "\"3\"") }
        },
    )

    @Test
    fun theDownloadsListReadsOrIsRefusedAsOneThisBuildCannotRead() = Mutated.assertNoCrashes(
        *mutants("downloads", {
            FileDownloadHistory(it).write(
                listOf(
                    DownloadEntry("a", "https://pbs.twimg.com/a.jpg", "a.jpg", subfolder = "X/art", createdAt = 10, status = DownloadStatus.COMPLETED, received = 5, total = 5, savedUri = "file:///a.jpg"),
                    DownloadEntry("b", "https://video.twimg.com/b.mp4", "b.mp4", treeUri = "content://tree", background = true, createdAt = 20, status = DownloadStatus.DOWNLOADING, httpStatus = 206),
                ),
            )
        }, typed = { it is IOException }) { dir ->
            FileDownloadHistory(dir).apply { read().forEach { it.active }; write(emptyList()) }
        },
    )

    /**
     * The mutants of each file [write] leaves in a fresh store directory,
     * each in place of its file among the others, read by [read]; [typed]
     * is the store's own refusal of a file it cannot read.
     */
    private fun mutants(name: String, write: suspend (StoreDir) -> Unit, typed: (Throwable) -> Boolean = ::refused, read: suspend (StoreDir) -> Unit): Array<Mutated.Run> {
        val files = Mutated.inFreshDir { dir ->
            runBlocking { write(dir) }
            dir.root.walkTopDown().filter { it.isFile }.associate { it.relativeTo(dir.root).path.replace(File.separatorChar, '/') to it.readText() }
        }
        check(files.isNotEmpty()) { "$name wrote nothing" }
        return files.map { (path, text) ->
            Mutated.run("$name $path", text, cap = Mutated.ON_DISK, typed = typed) { mutant ->
                Mutated.inFreshDir { dir ->
                    (files + (path to mutant)).forEach { (at, content) -> Mutated.place(dir, at, content) }
                    runBlocking { read(dir) }
                }
            }
        }.toTypedArray()
    }

    /** A store kept whole refuses a change while its file cannot be read, rather than write over it. */
    private fun refused(error: Throwable) = error is IOException && "not written over" in error.message.orEmpty()

    private fun repairs(dir: StoreDir) = RepairsRegistry(
        PublishedDocument(
            XHttp { _, _, _ -> XResponse(200, """{"format":1,"repairs":{"tiktok.aid":"2000","threads.doc":"1"}}""") },
            PublishedDocument.REPAIRS_URL,
            dir.file("published/repairs.json"),
            clock = { NOW },
        ),
    )

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}
