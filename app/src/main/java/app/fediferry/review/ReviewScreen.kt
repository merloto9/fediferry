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
package app.fediferry.review

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderDelete
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import app.fediferry.R
import app.fediferry.api.ReviewFolderDto
import app.fediferry.find.FilterRow
import app.fediferry.find.FindField
import app.fediferry.find.FoundLine
import app.fediferry.drafts.ServerMessages
import app.fediferry.ui.DeletePostsDialog
import app.fediferry.ui.FolderCover
import app.fediferry.ui.LoadingScreen
import app.fediferry.ui.OfflineBanner
import app.fediferry.ui.PostTile
import app.fediferry.ui.ScrollUpOnChange
import app.fediferry.ui.Space
import app.fediferry.ui.SpaceBar
import app.fediferry.ui.TileColumns
import app.fediferry.ui.TileGap

/** Ready posts: frozen, sorted into folders and labels, waiting to be scheduled. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    onOpenPost: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onSwitchSpace: (Space) -> Unit,
    viewModel: ReviewViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var moving by remember { mutableStateOf(false) }
    var labelling by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<Naming?>(null) }

    LifecycleResumeEffect(Unit) {
        viewModel.start()
        onPauseOrDispose { viewModel.stop() }
    }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(ServerMessages.describe(resources, it)) } }
    // Posts that went back to draft elsewhere, or out of sight, drop out of the selection.
    LaunchedEffect(state.shown) { selection = selection.filter { id -> state.shown.any { it.id == id } }.toSet() }
    val openFolder = state.folder
    // Back undoes one thing at a time: the selection, the search, the open folder.
    BackHandler(enabled = selection.isNotEmpty() || state.query.isActive || openFolder != null) {
        when {
            selection.isNotEmpty() -> selection = emptySet()
            state.query.isActive -> viewModel.setQuery(state.query.cleared())
            else -> viewModel.openFolder(null)
        }
    }
    val grid = rememberLazyGridState()
    ScrollUpOnChange(grid, state.query to state.folderId)
    var folderMenu by remember { mutableStateOf<ReviewFolderDto?>(null) }
    folderMenu?.let { folder ->
        FolderActions(
            folder = folder,
            onRename = { folderMenu = null; naming = Naming.Rename(folder) },
            onDelete = { folderMenu = null; viewModel.deleteFolder(folder) },
            onDismiss = { folderMenu = null },
        )
    }

    if (moving) {
        FolderPicker(
            folders = state.folders.map { it.id to it.name },
            onPick = { viewModel.move(selection, it); selection = emptySet(); moving = false },
            onNewFolder = { moving = false; naming = Naming.Create(selection) },
            onDismiss = { moving = false },
        )
    }
    if (labelling) {
        val chosen = state.posts.filter { it.id in selection }
        LabelSheet(
            known = (state.labels.map { it.name } + chosen.flatMap { it.labels }).distinctBy { it.lowercase() }.sortedBy { it.lowercase() },
            onAll = chosen.map { it.labels }.reduceOrNull { a, b -> a.filter { l -> b.any { it.equals(l, ignoreCase = true) } } }.orEmpty(),
            onToggle = { label, on -> viewModel.setLabel(selection, label, on) },
            onDismiss = { labelling = false },
        )
    }
    if (deleting) {
        DeletePostsDialog(
            count = selection.size,
            onConfirm = { viewModel.delete(selection); selection = emptySet(); deleting = false },
            onDismiss = { deleting = false },
        )
    }
    naming?.let { task ->
        NameDialog(
            title = stringResource(if (task is Naming.Rename) R.string.folder_rename else R.string.folder_new),
            initial = (task as? Naming.Rename)?.folder?.name.orEmpty(),
            onConfirm = { name ->
                when (task) {
                    is Naming.Create -> viewModel.createFolder(name, task.moveIds).also { selection = emptySet() }
                    is Naming.Rename -> viewModel.renameFolder(task.folder, name)
                }
                naming = null
            },
            onDismiss = { naming = null },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { SpaceBar(Space.REVIEW, onSwitchSpace) },
        topBar = {
            Column {
            TopAppBar(
                title = {
                    if (selection.isNotEmpty()) {
                        Text(pluralStringResource(R.plurals.selection_count, selection.size, selection.size), maxLines = 1)
                    } else {
                        FindField(
                            state.query.text,
                            openFolder?.let { stringResource(R.string.find_in_folder, it.name) } ?: stringResource(R.string.find_ready),
                            { viewModel.setQuery(state.query.copy(text = it)) },
                        )
                    }
                },
                navigationIcon = {
                    if (selection.isNotEmpty()) {
                        IconButton(onClick = { selection = emptySet() }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.selection_clear))
                        }
                    } else if (openFolder != null) {
                        IconButton(onClick = { viewModel.openFolder(null) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.folder_back))
                        }
                    }
                },
                actions = {
                    if (selection.isNotEmpty()) {
                        IconButton(onClick = {
                            viewModel.planIntoSlots(selection) { count ->
                                scope.launch { snackbar.showSnackbar(resources.getQuantityString(R.plurals.review_planned, count, count)) }
                            }
                            selection = emptySet()
                        }) {
                            Icon(Icons.Outlined.EventAvailable, contentDescription = stringResource(R.string.review_plan_into_slots))
                        }
                        IconButton(onClick = { moving = true }) {
                            Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = stringResource(R.string.folder_move))
                        }
                        IconButton(onClick = { labelling = true }) {
                            Icon(Icons.AutoMirrored.Outlined.Label, contentDescription = stringResource(R.string.review_labels))
                        }
                        IconButton(onClick = { deleting = true }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.drafts_delete))
                        }
                    } else if (openFolder != null) {
                        IconButton(onClick = { naming = Naming.Rename(openFolder) }) {
                            Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = stringResource(R.string.folder_rename))
                        }
                        IconButton(onClick = { viewModel.deleteFolder(openFolder); viewModel.openFolder(null) }) {
                            Icon(Icons.Outlined.FolderDelete, contentDescription = stringResource(R.string.folder_delete))
                        }
                    } else {
                        IconButton(onClick = { naming = Naming.Create() }) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = stringResource(R.string.folder_new))
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.queue_settings))
                        }
                    }
                },
            )
            if (state.loadedOnce && (state.within.isNotEmpty() || state.query.isActive)) FilterRow(state.choices, state.withoutAltText, state.query, viewModel::setQuery)
            OfflineBanner()
            }
        },
    ) { padding ->
        if (!state.loadedOnce) {
            LoadingScreen(
                title = stringResource(R.string.review_loading),
                detail = stringResource(R.string.server_loading_detail),
                modifier = Modifier.padding(padding),
            )
            return@Scaffold
        }
        val atTop = openFolder == null
        // A search looks into the folders, so they step aside.
        val folders = if (atTop && !state.query.isActive) state.folders else emptyList()
        LazyVerticalGrid(
            columns = TileColumns,
            modifier = Modifier.fillMaxSize().padding(padding),
            state = grid,
            horizontalArrangement = Arrangement.spacedBy(TileGap),
            verticalArrangement = Arrangement.spacedBy(TileGap),
        ) {
            state.error?.takeIf { it != "client.unreachable" }?.let { code ->
                item(span = { GridItemSpan(maxLineSpan) }) { Notice(Icons.Outlined.Warning, ServerMessages.describe(resources, code)) }
            }
            if (state.shown.isEmpty() && folders.isEmpty() && !state.query.isActive && state.error == null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Notice(Icons.Outlined.TaskAlt, stringResource(if (atTop) R.string.review_empty else R.string.review_empty_filtered))
                }
            }
            if (folders.isNotEmpty()) {
                item(key = "folders", span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(folders, key = { it.id }) { folder ->
                            val inside = state.postsIn(folder)
                            FolderCover(
                                name = folder.name,
                                count = inside.size,
                                thumbnailUrls = inside.mapNotNull { p -> p.media.firstOrNull()?.let { viewModel.thumbnailUrl(it.asset.id) } },
                                onClick = { selection = emptySet(); viewModel.openFolder(folder.id) },
                                onLongClick = { folderMenu = folder },
                            )
                        }
                    }
                }
            }
            if (state.query.isActive) {
                item(key = "found", span = { GridItemSpan(maxLineSpan) }) {
                    FoundLine(state.shown.size, state.within.size, onClear = { viewModel.setQuery(state.query.cleared()) })
                }
            }
            items(state.shown, key = { it.id }) { post ->
                PostTile(
                    post = post,
                    thumbnailUrl = post.media.firstOrNull()?.let { viewModel.thumbnailUrl(it.asset.id) },
                    selected = post.id in selection,
                    onClick = { if (selection.isNotEmpty()) selection = selection.toggle(post.id) else onOpenPost(post.id) },
                    onLongClick = { selection = selection.toggle(post.id) },
                )
            }
        }
    }
}

private fun Set<String>.toggle(id: String) = if (id in this) this - id else this + id

private sealed interface Naming {
    data class Create(val moveIds: Set<String> = emptySet()) : Naming
    data class Rename(val folder: ReviewFolderDto) : Naming
}

/** What a long press on a folder tile offers. */
@Composable
private fun FolderActions(folder: ReviewFolderDto, onRename: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(folder.name) },
        text = {
            Column {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.folder_rename)) },
                    leadingContent = { Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onRename),
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.folder_delete)) },
                    leadingContent = { Icon(Icons.Outlined.FolderDelete, contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onDelete),
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.delete_back)) } },
    )
}

@Composable
private fun Notice(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp))
    }
}
