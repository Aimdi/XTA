package com.aimdi.xtanative.store.backup

import com.aimdi.xtanative.core.backup.XtaBackup
import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.store.Mutated
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.antenna.Antenna
import com.aimdi.xtanative.store.antenna.AntennaScope
import com.aimdi.xtanative.store.antenna.AntennaStore
import com.aimdi.xtanative.store.saved.ArchiveNotesStore
import com.aimdi.xtanative.store.saved.LikesStore
import com.aimdi.xtanative.store.saved.LocalPostsStore
import com.aimdi.xtanative.store.saved.ProfileFiltersStore
import com.aimdi.xtanative.store.saved.ProfileNotesStore
import com.aimdi.xtanative.store.saved.SavedLibrary
import com.aimdi.xtanative.store.saved.SavedStore
import com.aimdi.xtanative.store.saved.XtaRows
import com.aimdi.xtanative.store.saved.readEveryPart
import com.aimdi.xtanative.store.saved.readEveryPost
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.store.settings.SettingsStore
import com.aimdi.xtanative.store.settings.readEverySetting
import com.aimdi.xtanative.store.settings.strictJson
import java.io.File
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A backup the reader imports, or a WebDAV server hands back, is a file
 * anyone may have written or damaged: every mutant of XTA's own exports, of
 * the Flutter app's older files (XTA, QuaX and Fritter wrote the same
 * tables) and of what this app writes reads as a document, or as none, and
 * never crashes the import; what this app writes back of one is JSON again;
 * and restoring one into the stores either lands or leaves them as they were.
 */
class BackupMutantsTest {
    private val full = resource("/backup/xta_full.json")
    private val networkGroups = resource("/backup/xta_network_groups.json")

    /** A file from before the header, as Fritter and QuaX exported and XTA still imports: a tweet's JSON kept as text. */
    private val legacy = """
        {
          "settings": {"theme": "dark", "home.pages": ["feed", "saved"], "media.size": "medium", "download.concurrency": 2, "trends.location": 1.5},
          "subscriptions": [{"id": "1", "screen_name": "reader", "name": "Reader", "profile_image_url_https": "https://pbs.twimg.com/a.jpg", "verified": 1, "created_at": "2022-01-02T03:04:05.000", "in_feed": 1}],
          "subscriptionGroups": [{"id": "g", "name": "G", "icon": "rss", "color": 4280391411, "created_at": "2022-01-02T03:04:05.000"}],
          "subscriptionGroupMembers": [{"group_id": "g", "profile_id": "1"}],
          "tweets": [{"id": "t1", "user_id": "1", "content": "{\"id_str\":\"t1\",\"full_text\":\"hi @a\",\"created_at\":\"Sat Jan 01 10:00:00 +0000 2022\",\"user\":{\"id_str\":\"1\",\"screen_name\":\"reader\",\"name\":\"Reader\"},\"entities\":{\"urls\":[],\"user_mentions\":[{\"screen_name\":\"a\",\"indices\":[3,5]}],\"hashtags\":[]},\"extended_entities\":{\"media\":[{\"id_str\":\"m\",\"type\":\"video\",\"media_url_https\":\"https://pbs.twimg.com/m.jpg\",\"video_info\":{\"variants\":[{\"bitrate\":1,\"content_type\":\"video/mp4\",\"url\":\"https://video.twimg.com/v.mp4\"}]}}]}}"}]
        }
    """.trimIndent()

    /** What this app writes that XTA's fixtures lack: the plugins' sections, a sync's history, a sign-in kept as an object, a note's picture. */
    private val native = BackupDocument(
        exportedAt = "2026-11-01T00:00:00.000Z",
        appVersion = "native",
        accounts = listOf(AccountRow("a", JsonObject(mapOf("cookie" to JsonPrimitive("auth_token=a; ct0=b"), "x-csrf-token" to JsonPrimitive("b"))), "maya", "2026-10-01T00:00:00.000Z", 2)),
        localPosts = listOf(
            LocalPostRow("n", "body", "2026-01-01T00:00:00.000Z", null, listOf(LocalPostMediaRow("m", "a.png", "image/png", "aGk=")), "q", """{"id_str":"q","full_text":"quoted"}""", "p"),
        ),
        archiveAnnotations = mapOf("archive-note:1" to ArchiveAnnotationRow(mapOf("quote" to "note"), listOf("tag"), "text")),
        pluginSections = mapOf("bluesky.follows" to """{"v":1,"follows":[{"did":"did:plc:a"}]}"""),
        webDavHistory = listOf(WebDavVersion("1-" + "a".repeat(64) + ".json", "2026-10-01T00:00:00.000Z")),
    ).encode()

    @Test
    fun everyMutantOfABackupReadsAsADocumentOrAsNone() = Mutated.assertNoCrashes(
        Mutated.run("xta_full", full, read = ::readBackup),
        Mutated.run("xta_network_groups", networkGroups, read = ::readBackup),
        Mutated.run("legacy", legacy, read = ::readBackup),
        Mutated.run("native", native, read = ::readBackup),
    )

    @Test
    fun everyMutantOfAnXtaExportGivesItsSignInsAndFollowsOrNone() = Mutated.assertNoCrashes(
        Mutated.run("xta_full", full, read = ::readXtaBackup),
        Mutated.run("legacy", legacy, read = ::readXtaBackup),
        Mutated.run("native", native, read = ::readXtaBackup),
    )

    @Test
    fun everyMutantRestoresIntoTheStoresOrLeavesThemAsTheyWere() = Mutated.assertNoCrashes(
        Mutated.run("xta_full", full, cap = Mutated.RESTORES, read = ::restore),
        Mutated.run("legacy", legacy, cap = Mutated.RESTORES, read = ::restore),
        Mutated.run("native", native, cap = Mutated.RESTORES, read = ::restore),
    )

    /** Everything the import, its preview, an export and a sync do with a file once read. */
    private fun readBackup(text: String) {
        val document = BackupDocument.parse(text) ?: return
        document.isSupported
        document.isEmpty
        document.counts()
        document.chosen(ExportChoice.everything(includeAccounts = true))
        document.chosen(ExportChoice(subscriptions = true, groups = true, groupMembers = true))
        document.withEveryNetwork()
        document.withNetworksMerged(document)
        document.withoutNetworks(BackupKeys.NETWORKS)
        BackupDocument.ofNetworkRows(document.networkRows())
        NetworkMembers.accounts(document).let { accounts ->
            document.groupMembers.orEmpty().forEach { NetworkMembers.xtaMemberId(it.profileId, accounts) }
            NetworkMembers.adopted(document.groupMembers.orEmpty().map { it.profileId }, accounts, emptySet())
        }
        document.accounts?.forEach { it.headers }
        document.webDavHistory?.forEach { XtaTime.parse(it.at) }
        XtaTime.parse(document.exportedAt)
        WebDavSync.versionsIn(text)
        WebDavSync.contentFingerprint(text)
        document.settings?.let { readEverySetting(Settings().restoring(it)) }
        rowsForTheStores(document)
        // What this app writes of it is JSON that XTA's strict reader takes too, and reads back.
        val written = document.withEveryNetwork().encode()
        checkNotNull(strictJson(written)) { "an export XTA cannot read: $written" }
        BackupDocument.parse(written)
    }

    private fun readXtaBackup(text: String) {
        val backup = XtaBackup.parse(text) ?: return
        backup.isEmpty
        backup.following.forEach { it.member }
        Session().importing(backup)
    }

    /** The rows the import hands the stores, as XTA's rows read them. */
    private fun rowsForTheStores(document: BackupDocument) {
        document.savedPosts?.forEachIndexed { index, row -> XtaRows.savedPost(J(row.toJson()), index.toLong())?.let { readEveryPart(it.content) } }
        document.likedPosts?.forEachIndexed { index, row -> XtaRows.likedPost(J(row.toJson()), index.toLong())?.let { readEveryPart(it.content) } }
        document.savedFolders?.forEach { XtaRows.folder(J(it.toJson())) }
        document.localPosts?.forEach { row -> XtaRows.localPost(J(row.toJson()), 0)?.let { readEveryPart(it.quoted) } }
        document.archiveAnnotations?.let { annotations(it) }
    }

    /**
     * [text] restored into a device that already keeps something: each
     * store's section merged under its lock, as the import screen restores
     * them. A store that refuses its section must leave its files as they were.
     */
    private fun restore(text: String) {
        val document = BackupDocument.parse(text)?.takeIf { it.isSupported } ?: return
        Mutated.inFreshDir { dir ->
            runBlocking {
                keepSomething(dir)
                atomically(dir) { document.settings?.let { readEverySetting(SettingsStore(dir).restore(it)) } }
                atomically(dir) {
                    SavedStore(dir).restore { now ->
                        val incoming = document.savedPosts?.mapIndexedNotNull { index, row -> XtaRows.savedPost(J(row.toJson()), index.toLong()) }
                        val folders = document.savedFolders?.mapNotNull { XtaRows.folder(J(it.toJson())) }
                        if (incoming == null && folders == null) null else SavedLibrary(incoming.orEmpty() + now.posts, folders.orEmpty() + now.folders)
                    }
                    readEveryPost(SavedStore(dir).library())
                }
                atomically(dir) {
                    LikesStore(dir).restore { now -> document.likedPosts?.mapIndexedNotNull { index, row -> XtaRows.likedPost(J(row.toJson()), index.toLong()) }?.plus(now) }
                    LikesStore(dir).likes().forEach { readEveryPart(it.content) }
                }
                atomically(dir) {
                    LocalPostsStore(dir).restore { now -> document.localPosts?.mapNotNull { XtaRows.localPost(J(it.toJson()), 0) }?.plus(now) }
                    LocalPostsStore(dir).notes()
                }
                atomically(dir) { document.archiveAnnotations?.let { ArchiveNotesStore(dir).merge(annotations(it)) } }
                atomically(dir) {
                    document.antennas?.let { rows ->
                        AntennaStore(dir).merge(rows.map { Antenna(it.id, it.name, it.includeTerms, it.excludeTerms, AntennaScope.of(it.scope), XtaTime.parse(it.createdAt)?.toEpochMilli() ?: 0) })
                    }
                    AntennaStore(dir).load()
                }
                atomically(dir) { ProfileNotesStore(dir).restore { now -> document.profileNotes?.plus(now) } }
                atomically(dir) { ProfileFiltersStore(dir).restore { (reposts, replies) -> document.repostFilters?.let { it + reposts to (document.replyFilters.orEmpty() + replies) } } }
            }
        }
    }

    private fun annotations(section: Map<String, ArchiveAnnotationRow>) = XtaRows.annotations(J(JsonObject(section.mapValues { it.value.toJson() })))

    /** What the device keeps before the restore: a saved post, a like, a note on a profile, a hidden repost. */
    private suspend fun keepSomething(dir: StoreDir) {
        SavedStore(dir).file("kept", "u", J.parse("""{"id_str":"kept","full_text":"kept"}""").raw)
        LikesStore(dir).like("liked", "u", null)
        ProfileNotesStore(dir).set("u", "a note")
        ProfileFiltersStore(dir).setRepostsHidden("u", "handle", true)
    }

    /** [step], which must either land or, when it throws, leave every file under [dir] as it was. */
    private suspend fun atomically(dir: StoreDir, step: suspend () -> Unit) {
        val before = files(dir.root)
        try {
            step()
        } catch (error: Throwable) {
            if (files(dir.root) != before) throw IllegalStateException("a failed restore left part of its writes: $error", error)
            throw error
        }
    }

    private fun files(root: File): Map<String, String> =
        root.walkTopDown().filter { it.isFile }.associate { it.relativeTo(root).path to it.readText() }

    private fun resource(path: String): String = checkNotNull(javaClass.getResource(path)) { path }.readText().trim()
}
