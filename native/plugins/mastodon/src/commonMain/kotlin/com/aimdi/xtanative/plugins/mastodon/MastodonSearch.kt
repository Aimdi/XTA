package com.aimdi.xtanative.plugins.mastodon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.networks.mastodon.MastodonFollow
import com.aimdi.xtanative.networks.mastodon.MastodonSearchReader
import com.aimdi.xtanative.networks.mastodon.MastodonSearchTab
import com.aimdi.xtanative.networks.mastodon.MastodonTag
import com.aimdi.xtanative.ui.common.LoadingRow
import com.aimdi.xtanative.ui.common.swipeTabs
import com.aimdi.xtanative.ui.plugins.MessageText
import com.aimdi.xtanative.ui.plugins.NetworkPersonRow
import com.aimdi.xtanative.ui.plugins.PluginChipTabs
import com.aimdi.xtanative.ui.plugins.PluginFrame
import com.aimdi.xtanative.ui.plugins.PluginReadingColumn
import com.aimdi.xtanative.ui.plugins.PluginSearch
import com.aimdi.xtanative.ui.plugins.PluginText
import com.aimdi.xtanative.ui.plugins.RetryMessage
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.plugins.rememberKept
import com.aimdi.xtanative.ui.subscriptions.GroupIcons

/**
 * XTA's Mastodon search (mastodon_search_sheet.dart): names, #tags,
 * `user@instance` and post addresses, over the reader's instances and the
 * built-in ones; it opens on the first of Accounts, Posts and Hashtags that
 * found something. Before a search, in its own screen and in Discover, the
 * accounts followed here and the tags trending, under the recent searches,
 * which are the app's as XTA keeps them.
 */
internal class MastodonSearch(private val app: MastodonApp) : PluginSearch() {
    override fun hint(language: String): String = Strings.search_hint.get(language)

    @Composable
    override fun Results(query: String, frame: PluginFrame) = SearchResults(app, query, frame)

    @Composable
    override fun Landing(frame: PluginFrame, send: (String) -> Unit) = SearchLanding(app, frame)

    override val landsInDiscover: Boolean get() = true

    override val sharesRecentSearches: Boolean get() = true
}

/** The followed accounts XTA's search lists before a search. */
private const val FOLLOWED_SHOWN = 4

/** Before a search (mastodon_search_results.dart): the first accounts followed here under Following, then the trending tags. */
@Composable
private fun SearchLanding(app: MastodonApp, frame: PluginFrame) {
    val trends = rememberKept("mastodon-search:") { scope -> MastodonSearchReader(app.client, app::discovery, "", scope) }
    val state by trends.state.collectAsState()
    val follows by app.follows.state.collectAsState()
    val error = state.error
    val scroll = rememberLazyListState()
    PluginReadingColumn(frame.padding, scroll) { column -> LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = column) {
        followed(app, follows.orEmpty().take(FOLLOWED_SHOWN))
        when {
            state.loading -> item(key = "loading") { LoadingRow() }
            error != null -> item(key = "problem") { RetryMessage(pluginString(problemText(error)), trends::search) }
            else -> item(key = "trending") { Trending(app, state.results.tags) }
        }
    } }
}

private fun LazyListScope.followed(app: MastodonApp, follows: List<MastodonFollow>) {
    if (follows.isEmpty()) return
    item(key = "following") { LandingTitle(pluginString(Strings.following)) }
    items(follows, key = { "follow:" + it.acct }) { follow -> NetworkPersonRow(follow.name, follow.acct, follow.avatarUrl, { app.openProfile(follow.acct) }) }
}

/** The tags trending on the reader's instances, each opening its timeline; what can be searched while none is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Trending(app: MastodonApp, tags: List<MastodonTag>) {
    if (tags.isEmpty()) return Text(pluginString(Strings.search_hint), modifier = Modifier.padding(16.dp))
    LandingTitle(pluginString(Strings.trending), bold = true)
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tags.forEach { tag -> AssistChip(onClick = { app.openTag(tag.name) }, label = { Text("#" + tag.name) }) }
    }
}

@Composable
private fun LandingTitle(text: String, bold: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = if (bold) FontWeight.Bold else null,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun SearchResults(app: MastodonApp, query: String, frame: PluginFrame) {
    val reader = rememberKept("mastodon-search:$query") { scope -> MastodonSearchReader(app.client, app::discovery, query, scope) }
    val state by reader.state.collectAsState()
    val error = state.error
    when {
        state.loading -> LoadingRow()
        error != null -> RetryMessage(pluginString(problemText(error)), reader::search)
        else -> Column(Modifier.fillMaxSize()) {
            PluginChipTabs(MastodonSearchTab.entries, state.tab, reader::select, icon = { it.icon() }, label = { pluginString(it.label()) })
            Box(Modifier.weight(1f).swipeTabs(MastodonSearchTab.entries, state.tab) { reader.select(it) }) { SearchPane(app, state, frame) }
        }
    }
}

/** A search tab's glyph and name, as XTA's search tabs carry them (mastodon_search_results.dart's _SearchTabs). */
private fun MastodonSearchTab.icon(): ImageVector = when (this) {
    MastodonSearchTab.ACCOUNTS -> GroupIcons.PeopleOutlined
    MastodonSearchTab.POSTS -> MastodonIcons.Stream
    MastodonSearchTab.HASHTAGS -> MastodonIcons.Tag
}

private fun MastodonSearchTab.label(): PluginText = when (this) {
    MastodonSearchTab.ACCOUNTS -> Strings.accounts
    MastodonSearchTab.POSTS -> Strings.posts
    MastodonSearchTab.HASHTAGS -> Strings.hashtags
}

@Composable
private fun SearchPane(app: MastodonApp, state: MastodonSearchReader.State, frame: PluginFrame) {
    val results = state.results
    when (state.tab) {
        MastodonSearchTab.ACCOUNTS -> if (results.accounts.isEmpty()) MessageText(pluginString(Strings.no_results)) else ResultList(frame) {
            items(results.accounts, key = { it.acct }) { profile ->
                NetworkPersonRow(profile.displayName.ifEmpty { profile.acct }, profile.acct, profile.avatarUrl, { app.openProfile(profile.acct) })
            }
        }
        MastodonSearchTab.POSTS -> if (results.posts.isEmpty()) MessageText(pluginString(Strings.no_posts)) else ResultList(frame) {
            items(results.posts, key = { it.url }) { post -> MastodonPostRow(app, post) }
        }
        MastodonSearchTab.HASHTAGS -> if (results.tags.isEmpty()) MessageText(pluginString(Strings.no_hashtags)) else TagChips(app, results.tags)
    }
}

/** A tab's results in the reading column, with the desktop's scrollbar and reading keys. */
@Composable
private fun ResultList(frame: PluginFrame, content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    PluginReadingColumn(frame.padding, list) { column -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = column, content = content) }
}

/** Hashtags as chips, each opening its timeline. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagChips(app: MastodonApp, tags: List<MastodonTag>) {
    FlowRow(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tags.forEach { tag -> AssistChip(onClick = { app.openTag(tag.name) }, label = { Text("#" + tag.name) }) }
    }
}
