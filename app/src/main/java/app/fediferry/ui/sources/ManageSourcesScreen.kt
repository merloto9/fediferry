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

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.fediferry.R
import app.fediferry.data.model.ContentSource
import app.fediferry.data.model.PlaceholderKey
import app.fediferry.data.model.Source
import app.fediferry.data.model.SourceKind
import app.fediferry.module.Modules
import app.fediferry.module.SourceModule
import app.fediferry.share.BrowserPickActivity
import app.fediferry.template.TemplateEngine
import app.fediferry.ui.LoadingOverlay
import app.fediferry.ui.typingInsets

/** Everything about sources in one place: per platform what is followed, and what its posts bring into a draft. */
@Composable
fun ManageSourcesScreen(onBack: () -> Unit, startAdding: Boolean = false, viewModel: ManageSourcesViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    ManageSourcesContent(
        state = state,
        startAdding = startAdding,
        onBack = onBack,
        onAdd = { viewModel.add(it) },
        onShown = { id, shown -> viewModel.setShown(id, shown) },
        onRemove = { viewModel.remove(it) },
        onOpen = { source ->
            val opened = if (source.opensInBrowser) BrowserPickActivity.open(context, source.url) else runCatching { uri.openUri(source.url) }.isSuccess
            if (!opened) viewModel.noBrowser()
        },
        onSaveRecipes = { source, recipes -> viewModel.saveRecipes(source, recipes) },
        onMessageShown = viewModel::clearMessage,
    )
}

/** Platforms to scroll here first, then those read in the browser, then those only shared links come from. */
private val PLATFORMS = Modules.all.sortedBy { if (it.isFeed) 0 else if (it.pages != null) 1 else 2 }

private val SourceModule.isFeed: Boolean get() = pages == null && SourceKind.entries.any { it.source == source }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ManageSourcesContent(
    state: ManageSourcesState,
    startAdding: Boolean,
    onBack: () -> Unit,
    onAdd: (String) -> Unit,
    onShown: (String, Boolean) -> Unit,
    onRemove: (String) -> Unit,
    onOpen: (Source) -> Unit,
    onSaveRecipes: (ContentSource, Map<String, String>) -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    var adding by rememberSaveable { mutableStateOf(startAdding) }
    var removing by remember { mutableStateOf<Source?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            onMessageShown()
        }
    }
    state.checking?.let {
        LoadingOverlay(stringResource(R.string.sources_checking_title, it), stringResource(R.string.sources_checking_detail), Icons.Outlined.Subscriptions)
    }
    if (adding) AddSourceDialog(onDismiss = { adding = false }, onConfirm = { adding = false; onAdd(it) })
    removing?.let { source ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.sources_remove_title, source.displayName)) },
            text = { Text(stringResource(R.string.sources_remove_body)) },
            confirmButton = { TextButton(onClick = { removing = null; onRemove(source.id) }) { Text(stringResource(R.string.sources_remove_confirm)) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.sources_cancel)) } },
        )
    }

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.typingInsets,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sources_manage)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back)) } },
                actions = { IconButton(onClick = { adding = true }) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.sources_add_feed)) } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PLATFORMS.forEach { module ->
                PlatformCard(
                    module, state, state.sources.orEmpty().filter { it.kind.source == module.source },
                    onShown = onShown, onRemove = { removing = it }, onOpen = onOpen, onSave = { onSaveRecipes(module.source, it) },
                )
            }
        }
    }
}

@Composable
private fun PlatformCard(
    module: SourceModule,
    state: ManageSourcesState,
    followed: List<Source>,
    onShown: (String, Boolean) -> Unit,
    onRemove: (Source) -> Unit,
    onOpen: (Source) -> Unit,
    onSave: (Map<String, String>) -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            Text(module.name, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(if (module.isFeed) R.string.sources_how_feed else if (module.pages != null) R.string.sources_how_browser else R.string.sources_how_share),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        followed.forEach { source ->
            FollowedRow(source, state.status[source.id], shown = source.id !in state.hidden, onShown = { onShown(source.id, it) }, onRemove = { onRemove(source) }, onOpen = { onOpen(source) })
        }
        if (module.pages != null && followed.isNotEmpty()) Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_to_draft), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.sources_pages_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider()
        IntoDraft(module, state.placeholderKeys, onSave)
    }
}

/** One feed: where it is, how it is doing, and whether it is shown. A tap opens its own page. */
@Composable
private fun FollowedRow(source: Source, status: FeedStatus?, shown: Boolean, onShown: (Boolean) -> Unit, onRemove: () -> Unit, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).clickable(onClickLabel = stringResource(R.string.sources_open_browser), onClick = onOpen)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Text(source.displayName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (source.address != source.displayName) Detail(source.address)
            val problem = status?.problem
            when {
                source.opensInBrowser -> Unit
                !shown -> Detail(stringResource(R.string.sources_hidden))
                problem != null -> Detail(stringResource(R.string.sources_status_problem, stringResource(problem)), MaterialTheme.colorScheme.error)
                status?.newestAt != null -> Detail(
                    stringResource(
                        R.string.sources_status_newest,
                        DateUtils.getRelativeTimeSpanString(status.newestAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
                    ),
                )
                status == null -> Detail(stringResource(R.string.sources_status_looking))
            }
        }
        if (source.opensInBrowser) {
            IconButton(onClick = onOpen) { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = stringResource(R.string.sources_pages_open, source.displayName)) }
        } else {
            val label = stringResource(R.string.sources_show_in_feed, source.displayName)
            Switch(checked = shown, onCheckedChange = onShown, modifier = Modifier.semantics { contentDescription = label })
        }
        IconButton(onClick = onRemove) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.sources_remove, source.displayName)) }
    }
}

@Composable
private fun Detail(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

/** What a post from here fills the placeholders with: said in a line, and set when opened. */
@Composable
private fun IntoDraft(module: SourceModule, keys: List<PlaceholderKey>, onSave: (Map<String, String>) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = stringResource(if (open) R.string.placeholders_module_close else R.string.placeholders_module_open, module.name)) { open = !open }
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.sources_into_draft), style = MaterialTheme.typography.titleSmall)
            val filled = keys.sortedByDescending { it.isTags }.filter { it.recipeFor(module.source).isNotBlank() }
            Detail(
                if (filled.isEmpty()) stringResource(R.string.sources_into_draft_nothing)
                else filled.joinToString(" · ") { "{${it.name}}: ${it.recipeFor(module.source)}" },
            )
        }
        Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
    }
    if (open) Recipes(module, keys, onSave)
}

/** What the platform recognises and sends, and what each placeholder takes from it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Recipes(module: SourceModule, keys: List<PlaceholderKey>, onSave: (Map<String, String>) -> Unit) {
    val saved = keys.associate { it.id to it.recipeFor(module.source) }
    var draft by remember(saved) { mutableStateOf(saved) }
    val ordered = keys.sortedByDescending { it.isTags }

    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(module.summary), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.placeholders_recognises), style = MaterialTheme.typography.labelMedium)
        if (module.recognises.isNotEmpty()) {
            Text(module.recognises.joinToString("\n"), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
        module.recognisesNote?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }

        Text(stringResource(R.string.placeholders_sends), style = MaterialTheme.typography.labelMedium)
        module.fields.forEach { field ->
            Row {
                Text(
                    "{${field.name}}  ",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    stringResource(field.description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        HorizontalDivider()
        Text(stringResource(R.string.placeholders_takes_from, module.name), style = MaterialTheme.typography.labelMedium)
        Text(
            stringResource(R.string.placeholders_recipe_explain, module.name),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ordered.forEach { key ->
            val recipe = draft[key.id].orEmpty()
            val unknown = TemplateEngine.unknownIn(recipe, module.fields.map { it.name })
            OutlinedTextField(
                value = recipe,
                onValueChange = { draft = draft + (key.id to it) },
                label = { Text("{${key.name}}", fontFamily = FontFamily.Monospace) },
                placeholder = {
                    Text(
                        if (key.isTags) {
                            stringResource(R.string.placeholders_no_tags_from, module.name)
                        } else {
                            stringResource(R.string.placeholders_empty)
                        },
                    )
                },
                isError = unknown.isNotEmpty(),
                supportingText = if (unknown.isNotEmpty()) {
                    {
                        Text(
                            stringResource(
                                R.string.placeholders_unknown_fields,
                                unknown.joinToString { "{$it}" },
                                module.name,
                            ),
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                module.fields.forEach { field ->
                    AssistChip(
                        onClick = { draft = draft + (key.id to recipe.append("{${field.name}}")) },
                        label = { Text("{${field.name}}", fontFamily = FontFamily.Monospace) },
                    )
                }
            }
        }
        if (keys.isEmpty()) {
            Text(stringResource(R.string.placeholders_none_defined), style = MaterialTheme.typography.bodySmall)
        }
        Button(
            onClick = { onSave(draft) },
            enabled = draft != saved,
        ) { Text(stringResource(R.string.placeholders_save_module, module.name)) }
    }
}

/** Adds a field at the end, with a space when the recipe already has text. */
private fun String.append(token: String): String =
    if (isEmpty() || last().isWhitespace()) this + token else "$this $token"

@Composable
private fun AddSourceDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sources_add_feed)) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.sources_handle_label)) },
                supportingText = { Text(stringResource(R.string.sources_handle_help)) },
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(input) }, enabled = input.isNotBlank()) { Text(stringResource(R.string.sources_add)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.sources_cancel)) } },
    )
}
