package com.aimdi.xtanative.ui.settings

import com.aimdi.xtanative.core.backup.FollowGroup
import com.aimdi.xtanative.core.backup.FollowedAccount
import com.aimdi.xtanative.core.feed.FeedKeys
import com.aimdi.xtanative.core.feed.ReadPosition
import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.session.DeckColumn
import com.aimdi.xtanative.core.session.SavedSearch
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XAccountHealth
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.store.antenna.Antenna
import com.aimdi.xtanative.store.antenna.AntennaScope
import com.aimdi.xtanative.store.backup.AccountRow
import com.aimdi.xtanative.store.backup.BackupDocument
import com.aimdi.xtanative.store.backup.FeedFilterRow
import com.aimdi.xtanative.store.backup.GroupRow
import com.aimdi.xtanative.store.backup.NetworkAccount
import com.aimdi.xtanative.store.backup.NetworkMembers
import com.aimdi.xtanative.store.backup.ProfileNoteRow
import com.aimdi.xtanative.store.backup.XtaTime
import com.aimdi.xtanative.store.backup.upsert
import com.aimdi.xtanative.store.reading.ArticleReadPoint
import com.aimdi.xtanative.store.reading.ReadingAppearance
import com.aimdi.xtanative.store.reading.ReadingJournal
import com.aimdi.xtanative.store.saved.ArchiveAnnotation
import com.aimdi.xtanative.store.saved.LikedPost
import com.aimdi.xtanative.store.saved.LocalPost
import com.aimdi.xtanative.store.saved.SavedLibrary
import com.aimdi.xtanative.store.saved.XtaRows
import com.aimdi.xtanative.store.settings.HomePrefs
import com.aimdi.xtanative.store.settings.PluginStorePrefs
import com.aimdi.xtanative.store.settings.ReadingPrefs
import com.aimdi.xtanative.ui.group.ReadMarks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a backup file turned out to be. */
sealed interface BackupRead {
    data object NotABackup : BackupRead

    /** Written by a newer XTA: refused rather than half applied. */
    data object Unsupported : BackupRead

    /** A backup with nothing in it to restore. */
    data object Empty : BackupRead

    data class Ready(val document: BackupDocument) : BackupRead

    companion object {
        /** [text] read as XTA's import reads a file (_data.dart). */
        fun of(text: String?): BackupRead {
            val document = text?.let(BackupDocument::parse) ?: return NotABackup
            return when {
                !document.isSupported -> Unsupported
                document.isEmpty -> Empty
                else -> Ready(document)
            }
        }

        /** [of], away from the caller's thread: a backup with pictures in its notes is megabytes of JSON. */
        suspend fun read(text: String?): BackupRead = withContext(Dispatchers.Default) { of(text) }
    }
}

/**
 * How each section of an XTA backup lands in XTA Native's stores. Like XTA's
 * import (SQLite's INSERT OR REPLACE), a row replaces the one with its key and
 * every other row stays; a section the file does not carry changes nothing.
 */
object BackupRestore {
    /**
     * The session with the backup's accounts, follows, saved searches,
     * groups and their members: a bare member that is the id of one of
     * [accounts] (its networks' rows, and what the running plugins follow)
     * becomes that plugin's, as XTA's groups read it ([NetworkMembers]).
     */
    fun session(
        session: Session,
        document: BackupDocument,
        accounts: List<NetworkAccount> = NetworkMembers.accounts(document),
        keepsSignIns: Boolean = false,
    ): Session {
        val signedIn = withAccounts(session, document, keepsSignIns)
        val restored = listOf(::withFollows, ::withSearches, ::withGroups).fold(signedIn) { current, step -> step(current, document) }
        return withCatchUp(withHomeGroups(withMembers(restored, document, accounts), document), document)
    }

    /**
     * [session] with each group's bare members that are the id of one of
     * [owners] made that plugin's, when a network's rows reach its plugin
     * after the restore that brought them: a member X still claims (an
     * account followed, a saved search) is left to X.
     */
    fun withNetworkMembers(session: Session, owners: List<NetworkAccount>): Session {
        val claimed = claimedBy(session)
        val theirs = owners.filterNot { it.subscriptionId in claimed }
        return session.copy(groups = session.groups.map { group -> group.copy(memberIds = NetworkMembers.adopted(group.memberIds, theirs, claimed)) })
    }

    /** What X keeps by an id a group may hold: the accounts followed, the saved searches. */
    private fun claimedBy(session: Session): Set<String> = session.following.mapTo(HashSet()) { it.id } + session.searches.map { it.query }

    /**
     * The document's X sign-ins beside the device's. One the device has too
     * is replaced by the document's, as an import the reader chose does; a
     * sync keeps the device's own ([keepsSignIns]): its session may be the
     * newer one, and the copy made before a restore holds no sign-ins to go
     * back to.
     */
    private fun withAccounts(session: Session, document: BackupDocument, keepsSignIns: Boolean): Session {
        val rows = document.accounts ?: return session
        val incoming = rows.mapNotNull(::accountOf).associateBy { it.id }
        if (!keepsSignIns) return session.copy(accounts = session.accounts.filterNot { it.id in incoming } + incoming.values)
        val held = session.accounts.mapTo(HashSet()) { it.id }
        return session.copy(accounts = session.accounts + incoming.values.filterNot { it.id in held })
    }

    /**
     * An X session from its row. One without a cookie (a bearer or OAuth
     * sign-in) is kept, as XTA imports it: both send its headers as they are,
     * XTA Native's client signing it as no session. Only a row with no
     * header at all, which could sign nothing in, is left out.
     */
    fun accountOf(row: AccountRow): XAccount? {
        val headers = row.headers.takeIf { it.isNotEmpty() } ?: return null
        return row.id.takeIf { it.isNotEmpty() }?.let { XAccount(it, row.screenName, headers) }
    }

    /** Each account's sign-in health the backup carries, by account id, as XTA's accounts table keeps it; null when it carries no accounts. */
    fun accountHealth(document: BackupDocument): Map<String, XAccountHealth>? = document.accounts?.filter { it.id.isNotEmpty() }?.associate { row ->
        row.id to XAccountHealth(row.consecutiveNotFound.coerceAtLeast(0), XtaTime.parse(row.lastNotFoundAt)?.toEpochMilli())
    }

    /**
     * [restored], a backup's word on an account, over what this device knows
     * of it ([local]). A backup carries only the refusals: a lock or a pause
     * X set here still runs, and a notice the reader dismissed stays
     * dismissed while the account has not recovered.
     */
    fun healthOver(local: XAccountHealth, restored: XAccountHealth): XAccountHealth =
        local.copy(consecutiveNotFound = restored.consecutiveNotFound, notFoundAt = restored.notFoundAt)
            .let { if (it.isClean) XAccountHealth() else it }

    private fun withFollows(session: Session, document: BackupDocument): Session {
        val rows = document.subscriptions ?: return session
        val incoming = rows.associateBy { it.id }
        val follows = incoming.values.map { row ->
            FollowedAccount(row.id, row.screenName, row.name, row.avatarUrl, row.verified, row.inFeed, millis(row.createdAt))
        }
        val caps = rows.fold(session.postCaps) { caps, row ->
            val cap = row.maxPostsPerLoad
            if (cap != null && cap > 0) caps + (row.id to cap) else caps - row.id
        }
        return session.copy(following = session.following.filterNot { it.id in incoming } + follows, postCaps = caps)
    }

    private fun withSearches(session: Session, document: BackupDocument): Session {
        val rows = document.searchSubscriptions ?: return session
        val incoming = rows.filter { it.query.isNotBlank() }.associateBy { it.query.trim() }
        val searches = incoming.map { (query, row) -> SavedSearch(query, millis(row.createdAt)) }
        return session.copy(searches = session.searches.filterNot { it.query in incoming } + searches)
    }

    private fun withGroups(session: Session, document: BackupDocument): Session {
        val rows = document.groups?.filter { it.id != GroupRow.EVERYONE } ?: return session
        val known = session.groups.associateBy { it.id }
        val incoming = rows.associateBy { it.id }
        val groups = incoming.values.map { row ->
            FollowGroup(
                id = row.id,
                name = row.name,
                memberIds = known[row.id]?.memberIds.orEmpty(),
                emoji = row.emoji?.takeIf { it.isNotBlank() },
                pinned = row.pinned,
                nsfw = row.nsfw,
                color = row.color,
                icon = row.icon,
                markStyle = row.markStyle,
                createdAt = millis(row.createdAt),
                position = known[row.id]?.position,
            )
        }
        val grouped = session.copy(groups = session.groups.filterNot { it.id in incoming } + groups)
        return rows.fold(grouped) { current, row -> current.nestedIn(row.id, row.parentId?.takeIf { it != row.id }) ?: current }
    }

    /**
     * [session]'s groups given the look and creation time [rows] carry, the
     * rows an older build kept aside on restoring them: only groups that do
     * not know when they were made, which no build since leaves so.
     */
    fun withKeptLooks(session: Session, rows: List<GroupRow>): Session {
        val byId = rows.associateBy { it.id }
        return session.copy(groups = session.groups.map { group ->
            val row = byId[group.id]?.takeIf { group.createdAt == 0L } ?: return@map group
            group.copy(color = row.color, icon = row.icon, markStyle = row.markStyle, createdAt = millis(row.createdAt))
        })
    }

    /**
     * A thread standing for [position] in a feed's read marks, which keep the
     * last read thread: its id, and a first post carrying the time.
     */
    fun markedThread(position: ReadPosition): XThread = ReadMarks.marked(position)

    /** The backup's members added to their groups, its accounts' as XTA Native's groups name them; its searches as they are. */
    private fun withMembers(session: Session, document: BackupDocument, accounts: List<NetworkAccount>): Session {
        val claimed = claimedBy(session)
        val profiles = byGroup(document.groupMembers.orEmpty().map { it.groupId to it.profileId }).mapValues { (_, ids) -> NetworkMembers.adopted(ids, accounts, claimed) }
        val searches = byGroup(document.searchGroupMembers.orEmpty().map { it.groupId to it.searchId })
        if (profiles.isEmpty() && searches.isEmpty()) return session
        return session.copy(groups = session.groups.map { group ->
            val added = profiles[group.id].orEmpty() + searches[group.id].orEmpty()
            if (added.isEmpty()) group else group.copy(memberIds = (group.memberIds + added).distinct())
        })
    }

    private fun byGroup(members: List<Pair<String, String>>): Map<String, List<String>> =
        members.filter { (group, member) -> group.isNotEmpty() && member.isNotEmpty() }.groupBy({ it.first }, { it.second })

    /**
     * The groups kept out of the home feeds and the deck's columns: XTA keeps
     * them in its preferences, which the session holds for XTA Native's feeds.
     */
    private fun withHomeGroups(session: Session, document: BackupDocument): Session {
        val settings = document.settings ?: return session
        val groupIds = session.groups.mapTo(HashSet()) { it.id }
        val off = settings[HomePrefs.followingHiddenGroupIds.key]?.let(::stringList)
        val deck = (settings[HomePrefs.deckGroupIds.key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)
        return session.copy(
            offFollowing = off?.filterTo(LinkedHashSet()) { it in groupIds } ?: session.offFollowing,
            deck = deck?.filter { it in groupIds || DeckColumn.isTimeline(it) }?.distinct() ?: session.deck,
        )
    }

    /**
     * Each feed's catch-up mode, which XTA keeps in its preferences
     * (`feed.catch_up_mode.<group id>`, `-1` for Following) and XTA Native
     * in the feed's settings. A feed the file names no key for keeps its own.
     */
    private fun withCatchUp(session: Session, document: BackupDocument): Session {
        val settings = document.settings ?: return session
        val groupIds = session.groups.mapTo(HashSet()) { it.id }
        return settings.entries.fold(session) { current, (key, value) ->
            val id = key.removePrefix(CATCH_UP_PREFIX).takeIf { key.startsWith(CATCH_UP_PREFIX) } ?: return@fold current
            val feed = catchUpFeed(id)?.takeIf { it == FeedKeys.FOLLOWING || it in groupIds } ?: return@fold current
            val on = (value as? JsonPrimitive)?.takeUnless { it.isString }?.content == "true"
            current.withSettings(feed, current.settingsOf(feed).copy(catchUp = on))
        }
    }

    /** XTA's preference key prefix for a feed's catch-up mode. */
    val CATCH_UP_PREFIX: String = FeedKeys.catchUpPreference("")

    /** The feed a catch-up preference's id names: XTA's `-1` (or `following`) is Following. */
    private fun catchUpFeed(id: String): String? = when {
        id.isEmpty() -> null
        id == FeedKeys.LEGACY_FOLLOWING || id == FeedKeys.FOLLOWING -> FeedKeys.FOLLOWING
        else -> id
    }

    /** Whether the plugin store offers private plugins, under XTA's `plugin_store.show_private`; null when the file does not say. */
    fun showPrivate(document: BackupDocument): Boolean? =
        (document.settings?.get(PluginStorePrefs.showPrivate.key) as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toBooleanStrictOrNull()

    /**
     * The saved posts and folders with the backup's; posts new to the device
     * are saved in the file's order, newest first. XTA's rows carry no time
     * they were saved (its table's `saved_at` stays out of the backup, which
     * it writes newest first), so the file's order is all there is to keep.
     */
    fun library(library: SavedLibrary, document: BackupDocument, now: Long): SavedLibrary? {
        if (document.savedPosts == null && document.savedFolders == null) return null
        val known = library.posts.associateBy { it.id }
        val posts = document.savedPosts.orEmpty().mapIndexedNotNull { index, row ->
            XtaRows.savedPost(J(row.toJson()), known[row.id]?.savedAt ?: (now - index))
        }.associateBy { it.id }
        val folders = document.savedFolders.orEmpty().mapNotNull { XtaRows.folder(J(it.toJson())) }.associateBy { it.id }
        return SavedLibrary(
            posts = (library.posts.filterNot { it.id in posts } + posts.values).sortedByDescending { it.savedAt },
            folders = library.folders.filterNot { it.id in folders } + folders.values,
        )
    }

    /** The likes with the backup's, as [library] takes saved posts: in the file's order, newest first, XTA's rows carrying no time. */
    fun likes(likes: List<LikedPost>, document: BackupDocument, now: Long): List<LikedPost>? {
        val rows = document.likedPosts ?: return null
        val known = likes.associateBy { it.id }
        val incoming = rows.mapIndexedNotNull { index, row ->
            XtaRows.likedPost(J(row.toJson()), known[row.id]?.likedAt ?: (now - index))
        }.associateBy { it.id }
        return (likes.filterNot { it.id in incoming } + incoming.values).sortedByDescending { it.likedAt }
    }

    /**
     * The notes with the backup's; their files' bytes travel with them and
     * become files again. A note rewritten here since the backup's was keeps
     * the rewrite: a sync's restore must not bring back an older copy.
     */
    fun localPosts(posts: List<LocalPost>, document: BackupDocument, now: Long): List<LocalPost>? {
        val rows = document.localPosts ?: return null
        val local = posts.associateBy { it.id }
        val incoming = rows.mapNotNull { XtaRows.localPost(J(it.toJson()), now) }
            .filterNot { row -> local[row.id]?.let { it.updatedAt > row.updatedAt } == true }
            .associateBy { it.id }
        return (posts.filterNot { it.id in incoming } + incoming.values).sortedByDescending { it.createdAt }
    }

    /** The article notes, by article id: merged into the device's, whose own edits win. */
    fun annotations(document: BackupDocument): Map<String, ArchiveAnnotation>? {
        val section = document.archiveAnnotations ?: return null
        return XtaRows.annotations(J(JsonObject(section.mapValues { it.value.toJson() })))
    }

    /**
     * The private notes on profiles with the backup's: a note replaces the one
     * on its profile, every other stays, unless the one here was written later.
     */
    fun profileNotes(notes: List<ProfileNoteRow>, document: BackupDocument): List<ProfileNoteRow>? {
        val rows = document.profileNotes ?: return null
        val local = notes.associateBy { it.profileId }
        val newer = rows.filterNot { row -> local[row.profileId]?.let { writtenAfter(it.updatedAt, row.updatedAt) } == true }
        return upsert(notes, newer) { it.profileId }.orEmpty()
    }

    /** Whether [mine] is a time later than [theirs]; a time missing or unread says nothing. */
    private fun writtenAfter(mine: String?, theirs: String?): Boolean {
        val a = XtaTime.parse(mine) ?: return false
        val b = XtaTime.parse(theirs) ?: return false
        return a.isAfter(b)
    }

    /** The hidden reposts and replies with the backup's, by account; null when the file carries neither. */
    fun profileFilters(filters: Pair<List<FeedFilterRow>, List<FeedFilterRow>>, document: BackupDocument): Pair<List<FeedFilterRow>, List<FeedFilterRow>>? {
        if (document.repostFilters == null && document.replyFilters == null) return null
        val (reposts, replies) = filters
        return upsert(reposts, document.repostFilters) { it.userId }.orEmpty() to
            upsert(replies, document.replyFilters) { it.userId }.orEmpty()
    }

    fun antennas(document: BackupDocument, now: Long): List<Antenna>? = document.antennas?.map { row ->
        Antenna(row.id, row.name, row.includeTerms, row.excludeTerms, AntennaScope.of(row.scope), XtaTime.parse(row.createdAt)?.toEpochMilli() ?: now)
    }

    /**
     * The last post read in each feed, by XTA's feed key (Following, For you
     * or a group's id): only feeds this device has. XTA's `-1` is Following.
     * The post's time goes with it: it is what tells the posts read from the
     * new ones once the post itself is gone (XTA's isChainSeen).
     */
    fun readPositions(document: BackupDocument, groupIds: Set<String>): Map<String, ReadPosition> =
        document.readPositions.orEmpty().filter { it.chainId.isNotEmpty() }.mapNotNull { row ->
            val key = FeedKeys.readPositionKey(row.groupId)
            if (key == FeedKeys.FOLLOWING || key == FeedKeys.FOR_YOU || key in groupIds) key to ReadPosition(row.chainId, XtaTime.parse(row.chainCreatedAt)) else null
        }.distinctBy { it.first }.toMap()

    /** The article places in the backup's settings; null when it carries none. */
    fun journal(document: BackupDocument): Map<String, ArticleReadPoint>? =
        preferenceText(document, ReadingPrefs.articles.key)?.let { ReadingJournal.fromXta(J.parse(it)) }

    fun appearance(document: BackupDocument): ReadingAppearance? =
        preferenceText(document, ReadingPrefs.appearance.key)?.let { J.parse(it) }?.takeIf { it.raw is JsonObject }?.let(ReadingAppearance::parse)

    private fun preferenceText(document: BackupDocument, key: String): String? =
        (document.settings?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

    /** A list XTA keeps as a JSON array in a string, or as a list. */
    private fun stringList(element: JsonElement): List<String> = when (element) {
        is JsonPrimitive -> if (element.isString) J.parse(element.content).list.mapNotNull { it.string } else emptyList()
        else -> J(element).list.mapNotNull { it.string }
    }

    /** A time XTA wrote, in epoch milliseconds; a missing or unreadable one sorts first. */
    fun millis(text: String?): Long = XtaTime.parse(text)?.toEpochMilli() ?: 0
}
