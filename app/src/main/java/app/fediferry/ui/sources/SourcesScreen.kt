/*
 * FediFerry — share a meme screenshot straight to Mastodon.
 * Copyright (C) 2026 Jasper Ramthun
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package app.fediferry.ui.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.fediferry.R
import app.fediferry.data.model.Source
import app.fediferry.feed.FeedImage
import app.fediferry.feed.FeedReader
import app.fediferry.find.FindField
import app.fediferry.share.BrowserPickActivity
import app.fediferry.ui.LoadingOverlay
import app.fediferry.ui.LoadingScreen
import app.fediferry.ui.ScrollUpOnChange
import app.fediferry.ui.Space
import app.fediferry.ui.SpaceBar
import app.fediferry.ui.TileColumns
import app.fediferry.ui.TileGap
import app.fediferry.ui.dayText
import java.time.Instant
import java.time.ZoneId

/** Posts one below the other; side by side where there is room for two. */
private val ListColumns = GridCells.Adaptive(minSize = 340.dp)

/** How close to the end of the feed the next part is asked for. */
private const val READ_AHEAD = 8

/** What is being followed, to look through and turn into drafts. */
@Composable
fun SourcesScreen(
    onPicked: (String) -> Unit,
    /** Opens what is followed, and with true the way to add to it. */
    onManage: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onSwitchSpace: (Space) -> Unit = {},
    viewModel: SourcesViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    SourcesContent(
        state = state,
        filters = SourceFilters(
            onText = viewModel::search,
            onShow = viewModel::show,
            onPeriod = viewModel::during,
            onHashtag = viewModel::tagged,
            onSort = viewModel::sort,
            onClear = viewModel::clear,
        ),
        onPick = { entry, image -> viewModel.pick(entry, image, onPicked) },
        onShowAsGrid = { viewModel.showAsGrid(it) },
        onReload = viewModel::reload,
        onMore = viewModel::more,
        onManage = onManage,
        onOpenPages = { if (!BrowserPickActivity.open(context, it.url)) viewModel.noBrowser() },
        onMessageShown = viewModel::clearMessage,
        onOpenSettings = onOpenSettings,
        onSwitchSpace = onSwitchSpace,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourcesContent(
    state: SourcesState,
    filters: SourceFilters,
    onPick: (FeedReader.Entry, FeedImage) -> Unit,
    onShowAsGrid: (Boolean) -> Unit,
    onReload: () -> Unit,
    onMore: () -> Unit,
    onManage: (Boolean) -> Unit,
    /** Opens a source read on its own pages. */
    onOpenPages: (Source) -> Unit,
    onMessageShown: () -> Unit,
    onOpenSettings: () -> Unit,
    onSwitchSpace: (Space) -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    val grid = rememberLazyGridState()
    var opened by remember { mutableStateOf<FeedReader.Entry?>(null) }
    val sources = state.sources.orEmpty()

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            onMessageShown()
        }
    }
    ScrollUpOnChange(grid, listOf(state.picked, state.text, state.hashtag, state.period, state.sort))
    ReadOn(grid, state, onMore)

    if (state.picking) {
        LoadingOverlay(stringResource(R.string.sources_downloading_title), stringResource(R.string.sources_downloading_detail), Icons.Outlined.Image)
    }
    opened?.let { entry ->
        ModalBottomSheet(onDismissRequest = { opened = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            FeedCard(
                entry.post, sources.firstOrNull { it.id == entry.followedId }?.displayName,
                onPick = { image -> opened = null; onPick(entry, image) },
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 24.dp),
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { SpaceBar(Space.SOURCES, onSwitchSpace) },
        topBar = {
            TopAppBar(
                title = {
                    if (state.feeds.isEmpty()) Text(stringResource(R.string.sources_title))
                    else FindField(state.text, stringResource(R.string.sources_find), filters.onText)
                },
                actions = {
                    if (state.feeds.isNotEmpty()) IconButton(onClick = { onShowAsGrid(!state.asGrid) }) {
                        Icon(
                            if (state.asGrid) Icons.Default.ViewAgenda else Icons.Default.GridView,
                            contentDescription = stringResource(if (state.asGrid) R.string.sources_as_list else R.string.sources_as_grid),
                        )
                    }
                    IconButton(onClick = { onManage(false) }) { Icon(Icons.Outlined.Subscriptions, contentDescription = stringResource(R.string.sources_manage)) }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.sources_settings)) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.sources == null -> Unit
                sources.isEmpty() -> Notice(
                    stringResource(R.string.sources_empty_title), stringResource(R.string.sources_empty_body),
                    button = stringResource(R.string.sources_add_feed), onButton = { onManage(true) },
                )
                state.feeds.isEmpty() && state.pages.isNotEmpty() -> PagesPanel(state.pages, onOpenPages)
                state.feeds.isEmpty() -> Notice(
                    stringResource(R.string.sources_all_hidden), stringResource(R.string.sources_all_hidden_body),
                    button = stringResource(R.string.sources_manage), onButton = { onManage(false) },
                )
                else -> {
                    SourceFilterRow(state, filters, onOpenPages)
                    if (state.isNarrowed) FoundLine(state, filters.onClear)
                    Feed(state, sources, grid, onReload, onMore, onOpen = { opened = it }, onPick = onPick)
                }
            }
        }
    }
}

/** How many were found, and the way back to everything. */
@Composable
private fun FoundLine(state: SourcesState, onClear: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                state.loading -> stringResource(R.string.sources_searching)
                state.done -> pluralStringResource(R.plurals.sources_found, state.posts.size, state.posts.size)
                else -> pluralStringResource(R.plurals.sources_found_so_far, state.posts.size, state.posts.size)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onClear) { Text(stringResource(R.string.find_reset)) }
    }
}

/** Asks for more whenever the last posts come near, also when what came did not fill the screen. */
@Composable
private fun ReadOn(grid: LazyGridState, state: SourcesState, onMore: () -> Unit) {
    val current by rememberUpdatedState(state)
    val more by rememberUpdatedState(onMore)
    LaunchedEffect(grid) {
        snapshotFlow {
            val last = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val s = current
            val near = last >= 0 && last >= s.posts.size - READ_AHEAD && !s.loading && !s.loadingMore && !s.done && !s.paused
            // The size too, so an answer that leaves the end in sight asks again.
            near to s.posts.size
        }.collect { (near, _) -> if (near) more() }
    }
}

/** In place of a feed, for sources that open in the browser: how it goes, and the way there. */
@Composable
private fun PagesPanel(sources: List<Source>, onOpen: (Source) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.sources_pages_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Icon(painterResource(R.drawable.ic_to_draft), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            stringResource(R.string.sources_pages_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        sources.forEach { source -> Button(onClick = { onOpen(source) }) { Text(stringResource(R.string.sources_pages_open, source.displayName)) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Feed(
    state: SourcesState,
    sources: List<Source>,
    grid: LazyGridState,
    onReload: () -> Unit,
    onMore: () -> Unit,
    onOpen: (FeedReader.Entry) -> Unit,
    onPick: (FeedReader.Entry, FeedImage) -> Unit,
) {
    val names = remember(sources) { sources.associate { it.id to it.displayName } }
    val problems = state.failed.map { (id, reason) -> stringResource(R.string.sources_failed_line, names[id].orEmpty(), stringResource(reason)) }
    when {
        (state.loading || state.loadingMore) && state.posts.isEmpty() ->
            LoadingScreen(stringResource(R.string.sources_fetching_title), stringResource(R.string.sources_fetching_detail), icon = Icons.Outlined.Subscriptions)

        state.posts.isEmpty() && state.paused -> Notice(
            stringResource(R.string.sources_nothing_yet), (listOfNotNull(readBackTo(state)) + problems).joinToString("\n"),
            button = stringResource(R.string.sources_read_on), onButton = onMore,
        )

        state.posts.isEmpty() && state.isNarrowed && problems.isEmpty() -> Notice(
            stringResource(R.string.find_nothing), stringResource(R.string.sources_nothing_body),
            button = stringResource(R.string.sources_try_again), onButton = onReload,
        )

        state.posts.isEmpty() -> Notice(
            stringResource(R.string.sources_no_picture_posts), problems.joinToString("\n"), isError = problems.isNotEmpty(),
            button = stringResource(R.string.sources_try_again), onButton = onReload,
        )

        else -> PullToRefreshBox(isRefreshing = state.loading, onRefresh = onReload, modifier = Modifier.fillMaxSize()) {
            val gap = if (state.asGrid) TileGap else 12.dp
            LazyVerticalGrid(
                columns = if (state.asGrid) TileColumns else ListColumns,
                state = grid,
                modifier = Modifier.fillMaxSize(),
                contentPadding = if (state.asGrid) PaddingValues(top = 4.dp) else PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                if (problems.isNotEmpty()) item(key = "problems", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        problems.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
                items(state.posts, key = { it.post.permalink }) { entry ->
                    if (state.asGrid) FeedTile(entry.post, onClick = { onOpen(entry) })
                    else FeedCard(entry.post, names[entry.followedId], onPick = { onPick(entry, it) })
                }
                item(key = "end", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        val note = if (state.done) stringResource(R.string.sources_end) else if (state.paused) readBackTo(state) else null
                        if (state.loadingMore) CircularProgressIndicator()
                        else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            if (state.paused) OutlinedButton(onClick = onMore) { Text(stringResource(R.string.sources_read_on)) }
                        }
                    }
                }
            }
        }
    }
}

/** "Read back to 12 Dec", where the posts came by time. */
@Composable
private fun readBackTo(state: SourcesState): String? = state.readBackTo?.let {
    stringResource(R.string.sources_read_back_to, dayText(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()))
}

@Composable
private fun Notice(title: String, body: String, button: String, onButton: () -> Unit, isError: Boolean = false) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (body.isNotEmpty()) Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onButton) { Text(button) }
        }
    }
}
