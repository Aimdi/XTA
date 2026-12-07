package com.aimdi.xtanative.plugins.stocks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.networks.stocks.CryptoMarket
import com.aimdi.xtanative.networks.stocks.StocksSearch
import com.aimdi.xtanative.networks.stocks.StocksSearchResult
import com.aimdi.xtanative.networks.stocks.TickerSearchHit
import com.aimdi.xtanative.networks.stocks.Watchlist
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.rememberCopyContract
import com.aimdi.xtanative.ui.plugins.PluginFilterChip
import com.aimdi.xtanative.ui.plugins.PluginPlatform
import com.aimdi.xtanative.ui.plugins.PluginSheet
import com.aimdi.xtanative.ui.plugins.onContextClick
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.plugins.rememberPluginSheetState
import com.aimdi.xtanative.ui.plugins.rememberSheetClose
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the add sheet's search stands: what was asked, on which chip, and what came back. */
internal data class AddSearch(
    val query: String = "",
    val crypto: Boolean = false,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val result: StocksSearchResult? = null,
)

/**
 * The add sheet's search as XTA's StocksSearchStore runs it: typing waits
 * [StocksSearch.DEBOUNCE] before a search goes out, a pasted address goes at
 * once and switches to tokens, and only the newest search's answer lands.
 */
@Stable
internal class AddSearchModel(private val search: StocksSearch, private val scope: CoroutineScope) {
    var state by mutableStateOf(AddSearch())
        private set
    private var job: Job? = null

    fun change(query: String, crypto: Boolean = state.crypto, immediate: Boolean = false) {
        job?.cancel()
        val planned = search.plan(query, crypto)
        state = AddSearch(planned.query, planned.crypto, loading = planned.query.isNotEmpty())
        if (planned.query.isEmpty()) return
        job = scope.launch {
            if (!immediate && planned.address == null) delay(StocksSearch.DEBOUNCE.toMillis())
            state = try {
                state.copy(loading = false, result = search.run(planned.query, planned.crypto))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.copy(loading = false, failed = true)
            }
        }
    }
}

/**
 * Search by name or symbol, or paste a contract address (stocks_add_sheet.dart):
 * an address is recognised as typed and resolved to the token on every
 * network it exists on. [onPick] is handed a ticker (`AAPL`) or an encoded
 * token (`crypto:v1:…`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StocksAddSheet(app: StocksApp, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val model = remember(app) { AddSearchModel(app.search, scope) }
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val state = model.state
    LaunchedEffect(focus) { focus.requestFocus() }
    PluginSheet(onDismissRequest = onDismiss, sheetState = rememberPluginSheetState(alwaysFull = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.68f).imePadding()) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PluginFilterChip(pluginString(Strings.plugin_name), selected = !state.crypto, onClick = { model.change(text, crypto = false) })
                PluginFilterChip(pluginString(Strings.crypto), selected = state.crypto, onClick = { model.change(text, crypto = true) })
            }
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    model.change(it)
                },
                modifier = Modifier.fillMaxWidth().padding(16.dp).focusRequester(focus),
                placeholder = { Text(pluginString(if (state.crypto) Strings.crypto_search else Strings.search)) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { model.change(text, immediate = true) }),
            )
            if (state.crypto) {
                Text(pluginString(Strings.crypto_identity_hint), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.bodySmall)
            }
            Box(Modifier.fillMaxWidth().height(2.dp)) { if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth()) }
            AddResults(state, retry = { model.change(state.query, immediate = true) }, onPick)
        }
    }
}

@Composable
private fun AddResults(state: AddSearch, retry: () -> Unit, onPick: (String) -> Unit) {
    val result = state.result
    val typed = if (state.crypto) null else Watchlist.normaliseTicker(state.query)?.takeIf { symbol -> result?.stocks.orEmpty().none { it.symbol == symbol } }
    LazyColumn(Modifier.fillMaxWidth()) {
        if (state.failed) {
            item { ListItem(headlineContent = { Text(pluginString(Strings.data_unavailable)) }, trailingContent = { TextButton(onClick = retry) { Text(pluginString(Strings.retry)) } }, colors = ListItemDefaults.colors(containerColor = Color.Transparent)) }
        }
        if (result != null && state.crypto && result.tokens.isEmpty()) {
            item { ListItem(headlineContent = { Text(pluginString(if (result.address == null) Strings.no_results else Strings.crypto_no_token)) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent)) }
        }
        if (result != null && !state.crypto && Watchlist.normaliseTicker(state.query) == null && result.stocks.isEmpty()) {
            item { ListItem(headlineContent = { Text(pluginString(Strings.error)) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent)) }
        }
        if (typed != null) {
            item { ListItem(headlineContent = { Text("$$typed") }, leadingContent = { Icon(Icons.Default.Add, null) }, modifier = Modifier.clickable { onPick(typed) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent)) }
        }
        items(result?.stocks.orEmpty(), key = { "stock-" + it.symbol }) { hit -> StockHit(hit) { onPick(hit.symbol) } }
        items(result?.tokens.orEmpty(), key = { "token-" + it.asset.id }) { market -> TokenHit(market) { onPick(market.asset.encode()) } }
    }
}

@Composable
private fun StockHit(hit: TickerSearchHit, onTap: () -> Unit) {
    val about = listOfNotNull(hit.name, hit.exchange).joinToString(" · ")
    ListItem(
        headlineContent = { Text("$" + hit.symbol) },
        supportingContent = if (about.isEmpty()) null else ({ Text(about) }),
        modifier = Modifier.clickable(onClick = onTap),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/** `$PEPE · Pepe` over `Ethereum · 0x6982…1933`, priced on the right: two tokens sharing a symbol told apart by network and contract. */
@Composable
private fun TokenHit(market: CryptoMarket, onTap: () -> Unit) {
    StocksQuoteRow(title = market.asset.fullLabel, subtitle = market.asset.subtitle, quote = market.quote, onTap = onTap)
}

/**
 * The watchlist to tidy (the manage sheet of stocks_screen.dart): each entry
 * by its label, a token over its network and cut contract, a long press
 * copying that contract whole; the bin takes it off the watchlist through
 * [onRemove], whose Undo [undo] shows over the sheet's foot, a tap opens its
 * page. [say] tells the reader what a long press did.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun StocksManageSheet(app: StocksApp, undo: SnackbarHostState, onDismiss: () -> Unit, onRemove: (String) -> Unit, say: (String) -> Unit) {
    val entries by app.watchlist.state.collectAsState()
    val copy = rememberCopyContract(say)
    val shown = entries ?: return
    PluginSheet(sheetState = rememberPluginSheetState(), onDismissRequest = onDismiss) {
        val closeSheet = rememberSheetClose()
        Box {
            LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
                item {
                    ListItem(headlineContent = { Text(pluginString(Strings.manage_watchlist)) }, supportingContent = { Text(pluginString(if (PluginPlatform.isDesktop) Strings.feed_hint_desktop else Strings.feed_hint)) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent))
                }
                items(shown.ids, key = { it }) { symbol ->
                    val asset = shown.assets[symbol]
                    val copyAddress = asset?.let { { copy(it.address) } }
                    ListItem(
                        headlineContent = { Text(shown.label(symbol)) },
                        supportingContent = if (asset == null) null else ({ Text(asset.subtitle) }),
                        trailingContent = {
                            IconTip(pluginString(Strings.unsubscribe)) { IconButton(onClick = { onRemove(symbol) }) { Icon(Icons.Outlined.Delete, pluginString(Strings.unsubscribe)) } }
                        },
                        modifier = Modifier.then(copyAddress?.let { Modifier.onContextClick(it) } ?: Modifier).combinedClickable(
                            onClick = {
                                closeSheet { app.open(symbol) }
                            },
                            onLongClick = copyAddress,
                        ),
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
            UndoHost(undo)
        }
    }
}
