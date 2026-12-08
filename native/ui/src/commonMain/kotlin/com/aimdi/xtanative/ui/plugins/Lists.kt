package com.aimdi.xtanative.ui.plugins

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.data.inFirstKinds
import com.aimdi.xtanative.networks.NetworkFailure
import com.aimdi.xtanative.networks.Page
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LoadingRow
import com.aimdi.xtanative.ui.common.ReadFailureSheet
import com.aimdi.xtanative.ui.common.ReadSource
import com.aimdi.xtanative.ui.common.STATE_MARK
import com.aimdi.xtanative.ui.common.StateActions
import com.aimdi.xtanative.ui.common.StateBody
import com.aimdi.xtanative.ui.common.StateFrame
import com.aimdi.xtanative.ui.common.StateTitle
import com.aimdi.xtanative.ui.common.WithReadingColumn
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.plugin_problem_no_account
import com.aimdi.xtanative.ui.generated.resources.plugin_problem_offline
import com.aimdi.xtanative.ui.generated.resources.plugin_problem_other
import com.aimdi.xtanative.ui.generated.resources.plugin_problem_rate_limited
import com.aimdi.xtanative.ui.generated.resources.plugin_problem_refused
import com.aimdi.xtanative.ui.generated.resources.problem_more_info
import com.aimdi.xtanative.ui.generated.resources.retry
import com.aimdi.xtanative.ui.subscriptions.GroupIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Why a network's read brought nothing, as the shared problem rows explain it:
 * a refusal by its status (429 a rate limit, 200 an answer that could not be
 * used), no connection, or anything else; always one of the plugin API's
 * first six kinds, which the plugins' own words switch over.
 */
fun problemOf(error: Throwable): Problem = when (error) {
    is NetworkFailure -> when (val code = error.code) {
        null, 200 -> Problem.Other
        429 -> Problem.RateLimited
        else -> Problem.Refused(code)
    }
    else -> Problem.of(error).inFirstKinds
}

/** [problem] in plain words, naming [network] ("Bluesky"); a rate limit with a known end says when to try again. */
@Composable
fun networkProblemText(problem: Problem, network: String): String = networkProblemLines(problem, network).text

/** [problem] as [networkProblemText] says it, the rate limit's wait apart from what heads it. */
@Composable
private fun networkProblemLines(problem: Problem, network: String): ProblemLines = when (problem) {
    is Problem.RateLimitedUntil -> networkRateLimitLines(network, problem.resetsAt)
    else -> ProblemLines(firstKindsText(problem.inFirstKinds, network))
}

/** [problem] as [networkProblemText] says it, where a rate limit ends at [resetsAt] when the read that failed said so. */
@Composable
internal fun networkProblemText(problem: Problem, network: String, resetsAt: Long?): String = when {
    problem == Problem.RateLimited && resetsAt != null -> networkRateLimitText(network, resetsAt)
    else -> networkProblemText(problem, network)
}

@Composable
private fun firstKindsText(first: Problem, network: String): String = when (first) {
    Problem.NoAccount -> stringResource(Res.string.plugin_problem_no_account, network)
    Problem.RateLimited -> stringResource(Res.string.plugin_problem_rate_limited, network)
    Problem.Offline -> stringResource(Res.string.plugin_problem_offline, network)
    is Problem.Refused -> stringResource(Res.string.plugin_problem_refused, network, first.code)
    else -> stringResource(Res.string.plugin_problem_other, network)
}

/** A read of [network] that brought nothing: why, and a way to try again; its ⓘ opens why in a sheet ([RetryNotice]). */
@Composable
fun NetworkProblemView(problem: Problem, network: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    // The app's own failed pages' frame and words ([ProblemView]).
    StateFrame(modifier) {
        val lines = networkProblemLines(problem, network)
        Icon(Icons.Outlined.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp).size(STATE_MARK.dp))
        // The title is read out each time it changes: the wait, which moves on each minute, goes under it.
        StateTitle(lines.title)
        lines.hint?.let { StateBody(it) }
        StateActions { RetryNotice(lines.text, onRetry, problem) }
    }
}

/** One row in a list: a failed page of [network] under what is already shown. */
@Composable
fun NetworkProblemRow(problem: Problem, network: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val message = networkProblemText(problem, network)
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        RetryNotice(message, onRetry, problem)
    }
}

/** In place of a list, [message] about a read that brought nothing, in a network's own words, and a way to try again. */
@Composable
fun RetryMessage(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        RetryNotice(message, onRetry)
    }
}

/** One row in a list: [message] about a page that failed under what is already shown, and a way to try again. */
@Composable
fun RetryRow(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        RetryNotice(message, onRetry)
    }
}

/**
 * Retry, and beside it XTA's ⓘ More info (ReaderFailureNotice): a sheet
 * headed by the plugin's name and why the read failed ([problem], where the
 * plugin says it), with [message], the hint for that kind of failure, Retry
 * and the plugin's settings. Drawn for the plugin the app says the screen is
 * ([LocalPluginSurface]); Retry alone where it says none.
 */
@Composable
fun RetryNotice(message: String?, onRetry: () -> Unit, problem: Problem? = null, modifier: Modifier = Modifier) {
    val surface = LocalPluginSurface.current
    var explaining by rememberSaveable { mutableStateOf(false) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
        if (surface != null) {
            IconTip(stringResource(Res.string.problem_more_info)) { IconButton(onClick = { explaining = true }) {
                Icon(GroupIcons.InfoOutline, stringResource(Res.string.problem_more_info), modifier = Modifier.size(18.dp))
            } }
        }
    }
    if (explaining && surface != null) {
        ReadFailureSheet(ReadSource(surface.name, isX = false, openSettings = surface.openSettings), problem, onRetry, message) { explaining = false }
    }
}

/** A message in place of a list: nothing there yet, nothing found. */
@Composable
fun MessageText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
    )
}

/** Where a list read page by page stands. */
data class PagedState<T>(
    val items: List<T> = emptyList(),
    /** Where the next page starts; null when there is none. */
    val next: String? = null,
    /** The first page is being read, or read again. */
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    /** A first page has arrived. */
    val loaded: Boolean = false,
    /** Why the first page did not arrive. */
    val problem: Problem? = null,
    /** Why the next page did not arrive. */
    val moreProblem: Problem? = null,
)

/**
 * A list a network hands out page by page: [read] gives the page that starts
 * at a cursor (null for the first), and each item is shown once by [key]. The
 * first page is read at once; [refresh] reads it again and [more] the next
 * one. A cursor that comes round again, or a few pages in a row with nothing
 * new, ends the list: one page of repeats (a ranking that shifted under the
 * cursor) does not. Reads run in [scope]: [rememberKept]'s, or a view model's.
 */
class PagedItems<T : Any>(
    private val scope: CoroutineScope,
    private val key: (T) -> String,
    private val read: suspend (cursor: String?) -> Page<T>,
) {
    private val mutable = MutableStateFlow(PagedState<T>())
    val state: StateFlow<PagedState<T>> = mutable.asStateFlow()

    private var job: Job? = null
    private val used = HashSet<String>()

    /** Pages in a row that brought nothing new. */
    @Volatile private var barren = 0

    /** When the rate limit that failed the first page ends, where the network said ([rateLimitResetOf]); set before [state] shows the failure. */
    @Volatile internal var problemResetsAt: Long? = null
        private set

    /** The same for the next page's failure ([PagedState.moreProblem]). */
    @Volatile internal var moreResetsAt: Long? = null
        private set

    init {
        refresh()
    }

    fun refresh() {
        job?.cancel()
        job = scope.launch {
            // The read of more this one cancelled no longer spins at the foot.
            mutable.update { it.copy(loading = true, loadingMore = false, problem = null, moreProblem = null) }
            try {
                val page = read(null)
                used.clear()
                barren = 0
                mutable.value = PagedState(items = page.items.distinctBy(key), next = page.next?.ifEmpty { null }, loaded = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problemResetsAt = rateLimitResetOf(e)
                mutable.update { it.copy(loading = false, problem = problemOf(e)) }
            }
        }
    }

    fun more() {
        val now = mutable.value
        val cursor = now.next ?: return
        if (now.loading || now.loadingMore || now.moreProblem != null || job?.isActive == true) return
        job = scope.launch {
            mutable.update { it.copy(loadingMore = true, moreProblem = null) }
            try {
                val page = read(cursor)
                used += cursor
                val before = barren
                var after = before
                mutable.update { shown ->
                    val known = shown.items.mapTo(HashSet(), key)
                    val fresh = page.items.filter { key(it) !in known }.distinctBy(key)
                    after = if (fresh.isEmpty()) before + 1 else 0
                    val next = page.next?.takeIf { it.isNotEmpty() && it !in used && after <= BARREN_PAGES }
                    shown.copy(items = shown.items + fresh, next = next, loadingMore = false)
                }
                barren = after
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                moreResetsAt = rateLimitResetOf(e)
                mutable.update { it.copy(loadingMore = false, moreProblem = problemOf(e)) }
            }
        }
    }

    /** Reads the page that failed again. */
    fun retryMore() {
        mutable.update { it.copy(moreProblem = null) }
        more()
    }
}

/** How many pages in a row may bring nothing new before a list is taken to have ended. */
private const val BARREN_PAGES = 2

/**
 * [pages] as a list that reads more as its end comes into view and is pulled
 * to read again: [row] draws each item between [header] and [footer], [empty]
 * says there is nothing, and a failure names [network]. [toTop] grows each
 * time the reader asks for the top again ([PluginFrame.toTop]).
 */
@Composable
fun <T : Any> PagedList(
    pages: PagedItems<T>,
    key: (T) -> String,
    network: String,
    empty: String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    toTop: Int = 0,
    state: LazyListState = rememberLazyListState(),
    header: LazyListScope.() -> Unit = {},
    footer: LazyListScope.() -> Unit = {},
    row: @Composable (T) -> Unit,
) = TimedPagedList(pages, key, empty, { problem, resetsAt -> networkProblemText(problem, network, resetsAt) }, modifier, contentPadding, toTop, state, header, footer, row)

/** [PagedList] saying what went wrong in the network's own words ([problemText]), and when to try again where a rate limit said. */
@Composable
fun <T : Any> PagedList(
    pages: PagedItems<T>,
    key: (T) -> String,
    empty: String,
    problemText: @Composable (Problem) -> String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    toTop: Int = 0,
    state: LazyListState = rememberLazyListState(),
    header: LazyListScope.() -> Unit = {},
    footer: LazyListScope.() -> Unit = {},
    row: @Composable (T) -> Unit,
) = TimedPagedList(pages, key, empty, { problem, resetsAt -> withRateLimitHint(problemText(problem), resetsAt) }, modifier, contentPadding, toTop, state, header, footer, row)

/** [PagedList] with [problemText] told when a failure's rate limit ends ([PagedItems.problemResetsAt]). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T : Any> TimedPagedList(
    pages: PagedItems<T>,
    key: (T) -> String,
    empty: String,
    problemText: @Composable (Problem, Long?) -> String,
    modifier: Modifier,
    contentPadding: PaddingValues,
    toTop: Int,
    state: LazyListState,
    header: LazyListScope.() -> Unit,
    footer: LazyListScope.() -> Unit,
    row: @Composable (T) -> Unit,
) {
    val paged by pages.state.collectAsStateWithLifecycle()
    ScrollsToTop(state, toTop)
    ReadsMoreNearEnd(state, paged) { pages.more() }
    PullToRefreshBox(isRefreshing = paged.loading && paged.loaded, onRefresh = pages::refresh, modifier = modifier.fillMaxSize()) {
        WithReadingColumn(contentPadding, state) { column -> LazyColumn(state = state, contentPadding = column, modifier = Modifier.fillMaxSize()) {
            header()
            timedPagedRows(paged, pages, key, empty, problemText, row)
            footer()
        } }
    }
}

/** What [paged] shows in a list: why it is empty or failed, its items, and how its next page is coming. */
fun <T : Any> LazyListScope.pagedRows(
    paged: PagedState<T>,
    pages: PagedItems<T>,
    key: (T) -> String,
    network: String,
    empty: String,
    row: @Composable (T) -> Unit,
) = timedPagedRows(paged, pages, key, empty, { problem, resetsAt -> networkProblemText(problem, network, resetsAt) }, row)

/** [pagedRows] saying what went wrong in the network's own words ([problemText]), and when to try again where a rate limit said. */
fun <T : Any> LazyListScope.pagedRows(
    paged: PagedState<T>,
    pages: PagedItems<T>,
    key: (T) -> String,
    empty: String,
    problemText: @Composable (Problem) -> String,
    row: @Composable (T) -> Unit,
) = timedPagedRows(paged, pages, key, empty, { problem, resetsAt -> withRateLimitHint(problemText(problem), resetsAt) }, row)

/** [pagedRows] with [problemText] told when a failure's rate limit ends, where the read said ([PagedItems.problemResetsAt]). */
private fun <T : Any> LazyListScope.timedPagedRows(
    paged: PagedState<T>,
    pages: PagedItems<T>,
    key: (T) -> String,
    empty: String,
    problemText: @Composable (Problem, Long?) -> String,
    row: @Composable (T) -> Unit,
) {
    val problem = paged.problem
    when {
        paged.items.isEmpty() && problem != null -> item(key = "paged-problem") { RetryMessage(problemText(problem, pages.problemResetsAt), pages::refresh) }
        paged.items.isEmpty() && paged.loaded && !paged.loading -> item(key = "paged-empty") { MessageText(empty) }
        paged.items.isEmpty() -> item(key = "paged-loading") { PluginFeedSkeleton() }
        problem != null -> item(key = "paged-problem") { RetryRow(problemText(problem, pages.problemResetsAt), pages::refresh) }
    }
    items(paged.items, key = key, contentType = { "row" }) { row(it) }
    item(key = "paged-footer") {
        val more = paged.moreProblem
        when {
            paged.loadingMore -> LoadingRow()
            more != null -> RetryRow(problemText(more, pages.moreResetsAt), pages::retryMore)
        }
    }
}

/** Asks for [more] as the end of [state]'s list comes into view, once per page of [paged]. */
@Composable
fun ReadsMoreNearEnd(state: LazyListState, paged: PagedState<*>, more: () -> Unit) {
    val nearEnd by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, paged.loaded, paged.loading, paged.loadingMore, paged.items.size, paged.next) {
        if (nearEnd && paged.moreProblem == null) more()
    }
}

/** Scrolls [state] to the top each time [toTop] grows past what it last answered, and not when a list comes back into view. */
@Composable
fun ScrollsToTop(state: LazyListState, toTop: Int) {
    ReportsReadingScroll(state)
    ScrollsToTop(toTop) { state.animateScrollToItem(0) }
}

/** Runs [scroll] (to the top of a grid, a pager's first page) each time [toTop] grows past what it last answered, and not when a list comes back into view. */
@Composable
fun ScrollsToTop(toTop: Int, scroll: suspend () -> Unit) {
    var answered by rememberSaveable { mutableIntStateOf(toTop) }
    LaunchedEffect(toTop) {
        if (toTop > answered) {
            answered = toTop
            scroll()
        }
    }
}

/** Calls [read] each time [refresh] ([PluginFrame.refresh]) grows past what it last answered, and not when a page comes back into view. */
@Composable
fun RefreshesOn(refresh: Int, read: () -> Unit) {
    var answered by rememberSaveable { mutableIntStateOf(refresh) }
    LaunchedEffect(refresh) {
        if (refresh > answered) {
            answered = refresh
            read()
        }
    }
}
