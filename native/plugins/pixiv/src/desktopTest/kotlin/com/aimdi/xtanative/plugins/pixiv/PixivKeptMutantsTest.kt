package com.aimdi.xtanative.plugins.pixiv

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.pixiv.PixivAuthUser
import com.aimdi.xtanative.networks.pixiv.PixivBookmarkRange
import com.aimdi.xtanative.networks.pixiv.PixivDatePreset
import com.aimdi.xtanative.networks.pixiv.PixivDateRange
import com.aimdi.xtanative.networks.pixiv.PixivSearchFilter
import com.aimdi.xtanative.networks.pixiv.PixivSearchKind
import com.aimdi.xtanative.networks.pixiv.PixivSearchSort
import com.aimdi.xtanative.networks.pixiv.PixivSearchTarget
import com.aimdi.xtanative.networks.pixiv.PixivTag
import com.aimdi.xtanative.networks.pixiv.PixivUgoiraFilter
import com.aimdi.xtanative.networks.pixiv.PixivUser
import com.aimdi.xtanative.store.StoreFile
import com.aimdi.xtanative.store.reading.ArticleReadPoint
import com.aimdi.xtanative.store.settings.PixivPrefs
import com.aimdi.xtanative.store.settings.Settings
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * What the plugin keeps on the device as JSON (the viewing history, the
 * bookmarks from before they went to Pixiv, the mutes, the follows, the
 * accounts, the kept search filter, the favourite tags, the saved pages and
 * a novel's reading place) reshaped one field at a time ([JsonMutants]): a
 * file damaged, written by another version or restored from a backup reads
 * as what is left or as nothing kept, never a throw. Every fixture is what
 * the plugin's own writer keeps.
 */
class PixivKeptMutantsTest {
    private val never: (Throwable) -> Boolean = { false }
    private val at = Instant.parse("2026-11-01T10:00:00Z")

    private val work = PixivKept(
        id = 101, title = "Cat", userId = 7, userName = "Alice", thumbUrl = "https://i.pximg.net/c/360x360/101.jpg", tags = listOf("cat", "猫"),
        width = 1200, height = 900, bookmarks = 42, bookmarked = true, xRestrict = 1, isAi = true, pageCount = 3, type = "manga",
    )
    private val novel = PixivKept(id = 202, title = "A tale", userId = 8, userName = "Bob", thumbUrl = "", tags = listOf("fantasy"), bookmarks = 5, textLength = 12_000, xRestrict = 2)

    @Test
    fun theViewingHistoryReshapedNeverCrashes() {
        val file = StoreFile(Files.createTempDirectory("pixiv-history-mutants").resolve("history.json").toFile())
        runBlocking {
            PixivHistory(file, PixivKind.WORK).apply {
                record(PixivVisit(work, at))
                record(PixivVisit(work.copy(id = 102, pageCount = 1, type = "illust"), at.plusSeconds(60)))
            }
        }
        JsonMutants.assertReads(runBlocking { file.read()!! }, never) { text ->
            runBlocking {
                file.write(text)
                PixivHistory.filtered(PixivHistory(file, PixivKind.WORK).load(), "cat").map { it.kept.toIllust() }
                PixivHistory(file, PixivKind.NOVEL).load().map { it.kept.toNovel() }
            }
        }
    }

    @Test
    fun theDevicesBookmarksReshapedNeverCrash() {
        val marks = listOf(
            PixivDeviceBookmark(PixivKind.WORK, work, listOf("cats", "to print"), at),
            PixivDeviceBookmark(PixivKind.NOVEL, novel, emptyList(), at.minusSeconds(3600)),
        )
        JsonMutants.assertReads(PixivDeviceBookmarks.encode(marks), never) { text ->
            val read = PixivDeviceBookmarks.decode(text)
            PixivKind.entries.forEach { kind ->
                PixivDeviceBookmarks.tagCounts(read, kind)
                PixivDeviceBookmarks.under(read, kind, PixivDeviceBookmarks.UNTAGGED)
            }
        }
    }

    @Test
    fun theMutesReshapedNeverCrash() {
        val mutes = PixivMutes(illustIds = setOf(101, 102), commentIds = setOf(5), novelIds = setOf(202), tags = setOf("r'^R-18'", "cat"))
            .withAuthor(7, "Alice").withAuthor(8, "")
        val written = mutes.writtenTo(Settings())
        listOf(PixivPrefs.mutedAuthors, PixivPrefs.mutedTags, PixivPrefs.mutedIllusts, PixivPrefs.mutedComments, PixivPrefs.mutedNovels).forEach { pref ->
            JsonMutants.assertReads(written[pref], never) { text ->
                val read = PixivMutes.of(written.with(pref, text))
                read.reasonFor(work.toIllust())
                read.hidesNovel(novel.toNovel())
            }
        }
        JsonMutants.assertReads("[7,8]", never) { PixivMutes.of(written.with(PixivPrefs.mutedAuthors, it)) }
    }

    @Test
    fun theFollowsAndAccountsReshapedNeverCrash() {
        val alice = PixivUser(7, "Alice", "alice", avatarUrl = "https://i.pximg.net/user-profile/7.jpg")
        val follows = PixivFollows.followed(PixivFollows.followed(Settings(), alice, "2026-11-01T10:00:00.000Z"), PixivUser(8, "Bob", "bob"), "2026-11-02T10:00:00.000Z")
        JsonMutants.assertReads(follows[PixivPrefs.groupSubscriptions], never) { text ->
            val kept = follows.with(PixivPrefs.groupSubscriptions, text)
            PixivFollows.of(kept).map { it.toUser() }
            PixivFollows.unfollowed(PixivFollows.followed(kept, alice, "2026-11-03T10:00:00.000Z"), 8)
        }
        val signedIn = Settings().with(PixivPrefs.userId, 7L).with(PixivPrefs.refreshToken, "token-7")
        val accounts = PixivAccounts.remembered(signedIn, PixivAuthUser(7, "Alice", "alice", isPremium = true, avatarUrl = "https://i.pximg.net/user-profile/7.jpg"))
            .let { PixivAccounts.keepingActive(it.with(PixivPrefs.userId, 8L).with(PixivPrefs.refreshToken, "token-8")) }
        JsonMutants.assertReads(accounts[PixivPrefs.accounts], never) { text ->
            val kept = accounts.with(PixivPrefs.accounts, text)
            PixivAccounts.active(kept)
            PixivAccounts.without(PixivAccounts.keepingActive(kept.with(PixivPrefs.refreshToken, "token-9")), 7)
        }
    }

    @Test
    fun theKeptSearchFilterAndFavouriteTagsReshapedNeverCrash() {
        val filter = PixivSearchFilter(
            target = PixivSearchTarget.EXACT_TAGS, sort = PixivSearchSort.POPULAR, usersIri = 1000, bookmarks = PixivBookmarkRange(100, 5000),
            hideAi = true, ugoira = PixivUgoiraFilter.ONLY,
        ).withDates(PixivDatePreset.CUSTOM, PixivDateRange(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-06-30")))
        JsonMutants.assertReads(PixivSearchMemory.json(filter), never) { text ->
            PixivSearchMemory.parse(text)
            PixivSearchKind.entries.forEach { kind -> PixivSearchMemory.starting(Settings().with(PixivSearchMemory.prefOf(kind), text), kind, isPremium = false) }
        }
        val tags = PixivFavoriteTags.added(PixivFavoriteTags.added(Settings(), PixivTag("猫", "cat")), PixivTag("landscape"))
        JsonMutants.assertReads(tags[PixivPrefs.favoriteTags], never) { text ->
            val kept = tags.with(PixivPrefs.favoriteTags, text)
            PixivFavoriteTags.contains(kept, "cat")
            PixivFavoriteTags.moved(PixivFavoriteTags.removed(kept, "landscape"), 0, 1)
        }
    }

    @Test
    fun theSavedPagesAndANovelsPlaceReshapedNeverCrash() {
        val saved = PixivSavedPages.recorded(PixivSavedPages.recorded(Settings(), 101, listOf(0, 1, 2)), 102, listOf(0))
        JsonMutants.assertReads(saved[PixivPrefs.downloadIndex], never) { text ->
            val kept = saved.with(PixivPrefs.downloadIndex, text)
            PixivSavedPages.savedCount(PixivSavedPages.of(kept), work.toIllust())
            PixivSavedPages.recorded(kept, 103, listOf(0))
        }
        val point = ArticleReadPoint(fraction = 0.4, paragraph = 12, leading = 0.25, completed = true, updatedAt = at.toEpochMilli())
        val places = PixivNovelPlaces.kept(PixivNovelPlaces.kept(Settings(), 202, point), 203, ArticleReadPoint(0.1, 2, updatedAt = at.toEpochMilli() + 1))
        JsonMutants.assertReads(places[PixivPrefs.novelReading], never) { text ->
            val kept = places.with(PixivPrefs.novelReading, text)
            PixivNovelPlaces.placesIn(kept)
            PixivNovelPlaces.kept(kept, 204, point)
        }
    }
}
