package com.aimdi.xtanative.ui.profile

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aimdi.xtanative.core.x.model.XUser
import com.aimdi.xtanative.data.AppGraph
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.ui.common.ColumnTopAppBar
import com.aimdi.xtanative.ui.common.EmptyState
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.ProblemRow
import com.aimdi.xtanative.ui.common.ProblemView
import com.aimdi.xtanative.ui.common.RowSkeleton
import com.aimdi.xtanative.ui.common.Scaffold
import com.aimdi.xtanative.ui.common.WithReadingColumn
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.back
import com.aimdi.xtanative.ui.generated.resources.posts_followers
import com.aimdi.xtanative.ui.generated.resources.posts_following
import com.aimdi.xtanative.ui.generated.resources.posts_no_followers
import com.aimdi.xtanative.ui.generated.resources.posts_no_follows
import com.aimdi.xtanative.ui.generated.resources.problem_unable_to_load_the_list_of_follows
import com.aimdi.xtanative.ui.generated.resources.problem_unable_to_load_the_next_page_of_follows
import com.aimdi.xtanative.ui.home.DesktopShortcuts
import com.aimdi.xtanative.ui.post.PageMore
import com.aimdi.xtanative.ui.post.PostActions
import com.aimdi.xtanative.ui.post.PostIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

data class FollowsUi(
    val people: List<XUser> = emptyList(),
    val loading: Boolean = true,
    val problem: Problem? = null,
    val cursor: String? = null,
    val loadingMore: Boolean = false,
    val moreProblem: Problem? = null,
)

/**
 * Whom a profile follows, or who follows it (_follows.dart), two hundred a
 * page. A followed account's first Following page is remembered: it answers
 * "Followed by" on other profiles without asking X.
 */
class FollowsViewModel(private val graph: AppGraph, private val screenName: String, private val followers: Boolean) : ViewModel() {
    private val state = MutableStateFlow(FollowsUi())
    val ui: StateFlow<FollowsUi> = state.asStateFlow()
    private val paging = PeoplePaging()
    private var userId: String? = graph.posts.user(screenName)?.id
    private var loadJob: Job? = null

    init {
        load()
    }

    fun load(cursor: String? = null) {
        if (cursor != null && (state.value.loading || state.value.loadingMore)) return
        if (cursor == null) loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (cursor == null) paging.reset()
            state.update { if (cursor == null) FollowsUi() else it.copy(loadingMore = true, moreProblem = null) }
            try {
                val id = userId ?: graph.client.profile(screenName).first.also(graph.posts::remember).id.also { userId = it }
                val page = if (followers) graph.client.followers(id, cursor, PAGE) else graph.client.following(id, cursor, PAGE)
                if (cursor == null && !followers && graph.sessions.state.value?.followed(id) != null) graph.follows.remember(id, KnownFollows.of(page.users))
                val fresh = paging.page(page.users, page.bottomCursor, cursor)
                fresh.people.forEach(graph.posts::remember)
                state.update { it.copy(people = it.people + fresh.people, loading = false, loadingMore = false, cursor = fresh.next) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                state.update {
                    if (cursor == null) it.copy(loading = false, problem = Problem.of(error)) else it.copy(loadingMore = false, moreProblem = Problem.of(error))
                }
            }
        }
    }

    private companion object {
        const val PAGE = 200
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FollowsScreen(screenName: String, followers: Boolean, actions: PostActions, onBack: () -> Unit) {
    val graph = LocalGraph.current
    val vm: FollowsViewModel = viewModel(key = "follows-$screenName-$followers") { FollowsViewModel(graph, screenName, followers) }
    val state by vm.ui.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    PageMore(list, state.people.size, state.loading, state.cursor, enabled = state.moreProblem == null) { state.cursor?.let(vm::load) }
    // F5 and Ctrl+R read the list again from its first page.
    DesktopShortcuts(refresh = { vm.load() }, turn = {}, isOpen = { false }, close = {})
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ColumnTopAppBar(
                title = { Text(stringResource(if (followers) Res.string.posts_followers else Res.string.posts_following)) },
                navigationIcon = {
                    IconTip(stringResource(Res.string.back)) { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.back)) } }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        PullToRefreshBox(isRefreshing = false, onRefresh = { vm.load() }, modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
        WithReadingColumn(PaddingValues(bottom = padding.calculateBottomPadding() + 48.dp), list) { column -> LazyColumn(state = list, contentPadding = column, modifier = Modifier.fillMaxSize()) {
            val problem = state.problem
            when {
                state.loading -> item(key = "loading") { RowSkeleton() }
                problem != null -> item(key = "problem") { ProblemView(problem, { vm.load() }, context = stringResource(Res.string.problem_unable_to_load_the_list_of_follows)) }
                state.people.isEmpty() -> item(key = "empty") {
                    EmptyState(PostIcons.People, stringResource(if (followers) Res.string.posts_no_followers else Res.string.posts_no_follows))
                }
                else -> items(state.people, key = { it.id }) { user -> UserRow(user, actions) }
            }
            item(key = "more") {
                val more = state.moreProblem
                when {
                    state.loadingMore -> RowSkeleton(count = 1)
                    more != null -> ProblemRow(more, { state.cursor?.let(vm::load) }, context = stringResource(Res.string.problem_unable_to_load_the_next_page_of_follows))
                }
            }
        } }
        }
    }
}
