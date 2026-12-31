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
package app.fediferry.drafts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.OutlinedButton
import app.fediferry.api.Violation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.activity.compose.BackHandler
import androidx.lifecycle.viewmodel.compose.viewModel
import app.fediferry.R
import app.fediferry.ui.ModelPicker
import app.fediferry.api.CleanupArea
import app.fediferry.api.CropRect
import app.fediferry.api.PostDto
import app.fediferry.api.PostMediaDto
import app.fediferry.data.model.ContentSource
import app.fediferry.data.model.Visibility
import app.fediferry.di.ServiceLocator
import app.fediferry.channel.PostValidator
import app.fediferry.ui.ContentWarningField
import app.fediferry.ui.DeletePostsDialog
import app.fediferry.ui.FullscreenImage
import app.fediferry.ui.PlaceholderHelpDialog
import app.fediferry.ui.StableTextField
import app.fediferry.ui.VisibilityPicker
import app.fediferry.ui.crop.CropCanvas
import app.fediferry.ui.crop.NormalisedCrop
import app.fediferry.ui.editor.HashtagOffer
import app.fediferry.ui.editor.HashtagSection
import app.fediferry.ui.editor.HashtagSheet
import app.fediferry.ui.editor.PostsRead
import app.fediferry.ui.typingInsets
import coil3.compose.AsyncImage
import java.text.DateFormat
import java.util.Date

/** Edits one draft on the server, while holding its edit lock. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DraftEditorScreen(
    postId: String,
    onDone: () -> Unit,
    onReady: (String) -> Unit = { onDone() },
    viewModel: DraftEditorViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var deleting by remember { mutableStateOf(false) }
    var placeholderHelp by remember { mutableStateOf(false) }

    LaunchedEffect(postId) { viewModel.load(postId) }
    LaunchedEffect(state.message) {
        state.message?.let { (code, args) ->
            snackbar.showSnackbar(ServerMessages.describe(resources, code, args))
            viewModel.clearMessage()
        }
    }
    BackHandler { viewModel.close(onDone) }

    if (deleting) {
        DeletePostsDialog(count = 1, onConfirm = { deleting = false; viewModel.delete(onDone) }, onDismiss = { deleting = false })
    }
    if (placeholderHelp) PlaceholderHelpDialog(keys = state.placeholderKeys, onDismiss = { placeholderHelp = false })

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.typingInsets,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.draft_title))
                        Text(
                            stringResource(if (state.unsaved) R.string.draft_saving else R.string.draft_saved_generic),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { viewModel.close(onDone) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.editor_save_and_back))
                    }
                },
                actions = {
                    if (state.editable) {
                        IconButton(onClick = { deleting = true }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.drafts_delete))
                        }
                    }
                },
            )
        },
    ) { padding ->
        val post = state.post
        if (post == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (state.loaded) Text(stringResource(R.string.draft_gone)) else CircularProgressIndicator()
            }
            return@Scaffold
        }
        val editable = state.editable

        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LockBanner(state.lock, onTakeOver = viewModel::takeOver, onRetry = viewModel::retry)
            if (state.mediaBusy) LinearProgressIndicator(Modifier.fillMaxWidth())

            post.media.forEach { media ->
                Picture(
                    media = media,
                    state = state,
                    canRemove = post.media.size > 1,
                    onAltText = { viewModel.setAltText(media.position, it) },
                    onSuggestAlt = { viewModel.suggestAlt(media.position) },
                    onCrop = { viewModel.crop(media.position, it) },
                    onCleanUp = { areas, instruction, modelId -> viewModel.cleanUp(media.position, areas, instruction, modelId) },
                    viewModel = viewModel,
                    onUndo = { viewModel.undoEdit(media.position) },
                    onRemove = { viewModel.removePicture(media.position) },
                )
            }

            Hashtags(state, post, viewModel)
            RewriteButton(state, enabled = editable, onConfirm = viewModel::rewriteFromChannel)

            StableTextField(
                key = post.id to editable,
                value = post.body,
                onValueChange = viewModel::setBody,
                label = stringResource(R.string.editor_post_text),
                minLines = 3,
                enabled = editable,
                supportingText = { Counter(post, state.channel?.limits?.maxCharacters) },
                trailingIcon = {
                    IconButton(onClick = { placeholderHelp = true }) {
                        Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.editor_placeholder_help))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            val leftOut = PostValidator.hashtagsLeftOut(post)
            if (leftOut.isNotEmpty()) HashtagsLeftOut(leftOut, enabled = editable, onInsert = viewModel::insertTags)

            val link = post.sourceUrl
            if (post.linkMayIdentify && link != null && link in post.body) {
                LinkWarning(enabled = editable, onRemoveLink = viewModel::removeLink)
            }

            if (state.channel?.limits?.contentWarning != false) {
                ContentWarningField(
                    key = post.id to editable,
                    value = post.contentWarning.orEmpty(),
                    onValueChange = viewModel::setContentWarning,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            VisibilityPicker(
                selected = Visibility.entries.firstOrNull { it.name == post.visibility } ?: Visibility.PUBLIC,
                onSelect = { viewModel.setVisibility(it.name) },
                text = post.body,
            )

            ChannelPicker(state, enabled = editable, onPick = viewModel::setChannel)

            // The hashtags have their own note, with its remedy, right below the text.
            val issues = (state.issues + state.refusals).distinctBy { it.code to it.args }.filterNot { it.code == PostValidator.HASHTAGS_LEFT_OUT }
            if (issues.isNotEmpty()) Issues(issues)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { viewModel.close(onDone) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.draft_done))
                }
                Button(
                    onClick = { viewModel.markReady(onReady) },
                    enabled = editable && !state.readying && issues.none { it.blocking },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.TaskAlt, contentDescription = null)
                    Text(stringResource(R.string.draft_ready), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

/**
 * What stands between the draft and "ready": what the channel would refuse,
 * in the warning colours, and below it what is merely worth a look.
 */
@Composable
private fun Issues(issues: List<Violation>) {
    val resources = LocalResources.current
    val blocking = issues.filter { it.blocking }
    val notes = issues.filterNot { it.blocking }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (blocking.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.draft_cannot_be_ready), style = MaterialTheme.typography.titleSmall)
                    blocking.forEach { Text("• " + ServerMessages.violation(resources, it), style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        if (notes.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.draft_worth_a_look), style = MaterialTheme.typography.titleSmall)
                    notes.forEach { Text("• " + ServerMessages.violation(resources, it), style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}

/** Why this phone cannot edit right now, and what to do about it. */
@Composable
private fun LockBanner(lock: EditLock, onTakeOver: () -> Unit, onRetry: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    if (confirming && lock is EditLock.Elsewhere) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.draft_take_over_title)) },
            text = { Text(stringResource(R.string.draft_take_over_text, lock.device.ifBlank { stringResource(R.string.draft_another_phone) })) },
            confirmButton = { TextButton(onClick = { confirming = false; onTakeOver() }) { Text(stringResource(R.string.draft_take_over)) } },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.delete_back)) } },
        )
    }
    val text = when (lock) {
        EditLock.Held -> return
        EditLock.Asking -> stringResource(R.string.draft_lock_asking)
        EditLock.Offline -> stringResource(R.string.draft_offline)
        is EditLock.Frozen -> stringResource(R.string.server_error_not_draft)
        is EditLock.Elsewhere -> if (lock.until > 0) {
            stringResource(
                R.string.draft_lock_elsewhere,
                lock.device.ifBlank { stringResource(R.string.draft_another_phone) },
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(lock.until)),
            )
        } else {
            stringResource(R.string.draft_lock_lost)
        }
    }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
            }
            if (lock is EditLock.Elsewhere || lock == EditLock.Offline) {
                Row {
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                    if (lock is EditLock.Elsewhere) TextButton(onClick = { confirming = true }) { Text(stringResource(R.string.draft_take_over)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Picture(
    media: PostMediaDto,
    state: DraftEditorState,
    canRemove: Boolean,
    onAltText: (String) -> Unit,
    onSuggestAlt: () -> Unit,
    onCrop: (CropRect) -> Unit,
    onCleanUp: (areas: List<CleanupArea>, instruction: String, modelId: String?) -> Unit,
    onUndo: () -> Unit,
    onRemove: () -> Unit,
    viewModel: DraftEditorViewModel,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val backend = remember { ServiceLocator.backend(context) }
    val url = remember(media.asset.id) { backend?.mediaUrl(media.asset.id) }
    var fullScreen by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    val editable = state.editable
    val still = media.asset.mime.startsWith("image/") && media.asset.mime != "image/gif"

    if (fullScreen) FullscreenImage(url, media.altText, onDismiss = { fullScreen = false })
    if (cropping && url != null) {
        CropDialog(
            model = url,
            aspect = media.asset.width?.let { w -> media.asset.height?.takeIf { it > 0 }?.let { h -> w.toFloat() / h } } ?: 1f,
            // An untouched screenshot starts on the suggested trim; an edited picture on its whole.
            startOnSuggestion = media.asset.parentId == null,
            onApply = { cropping = false; onCrop(it) },
            onDismiss = { cropping = false },
        )
    }
    if (cleaning && url != null) {
        CleanupDialog(
            model = url,
            pictureKey = media.asset.id,
            state = state,
            viewModel = viewModel,
            onApply = { areas, instruction, modelId -> cleaning = false; onCleanUp(areas, instruction, modelId) },
            onDismiss = { cleaning = false },
        )
    }

    AsyncImage(
        model = url,
        contentDescription = media.altText ?: stringResource(R.string.media_shared_image),
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = stringResource(R.string.media_show_full_screen)) { fullScreen = true },
    )
    if (editable) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (still) {
                TextButton(onClick = { cropping = true }, enabled = !state.mediaBusy) { Text(stringResource(R.string.editor_trim)) }
                TextButton(onClick = { cleaning = true }, enabled = !state.mediaBusy) { Text(stringResource(R.string.editor_clean_up)) }
            }
            if (media.asset.parentId != null) {
                TextButton(onClick = onUndo, enabled = !state.mediaBusy) { Text(stringResource(R.string.draft_undo_edit)) }
            }
            if (canRemove) TextButton(onClick = onRemove) { Text(stringResource(R.string.draft_remove_picture)) }
        }
    }
    val busy = media.position in state.altBusy
    StableTextField(
        key = Triple(media.asset.id, busy, editable),
        value = media.altText.orEmpty(),
        onValueChange = onAltText,
        label = stringResource(R.string.editor_alt_text),
        enabled = editable,
        minLines = 2,
        supportingText = {
            when {
                busy -> Text(stringResource(R.string.editor_alt_text_busy))
                media.altFailed -> Text(stringResource(R.string.editor_alt_text_failed), color = MaterialTheme.colorScheme.error)
                else -> Text(stringResource(R.string.editor_alt_text_hint))
            }
        },
        trailingIcon = {
            if (busy) {
                CircularProgressIndicator(Modifier.padding(12.dp))
            } else if (editable) {
                IconButton(onClick = onSuggestAlt) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = stringResource(R.string.editor_regenerate_alt_text))
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    // Which model writes the description, for this post; the default is set in Settings.
    if (editable && state.altModels.size > 1) {
        ModelPicker(models = state.altModels, current = state.altModel, onPick = viewModel::setAltModel)
    }
}

/**
 * Crops on the phone's screen; the backend makes the cropped picture from the
 * rectangle. The trim the screenshot detector finds is offered as
 * "Suggested", and set from the start when [startOnSuggestion].
 */
@Composable
private fun CropDialog(model: Any, aspect: Float, startOnSuggestion: Boolean, onApply: (CropRect) -> Unit, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var crop by remember { mutableStateOf(NormalisedCrop()) }
    var suggestion by remember { mutableStateOf<NormalisedCrop?>(null) }
    LaunchedEffect(model) {
        suggestion = PictureTools.load(context, model)?.let { PictureTools.suggestedCrop(it) }
        if (startOnSuggestion && crop.isWholeImage) suggestion?.let { crop = it }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(vertical = 16.dp)) {
                Text(
                    stringResource(R.string.crop_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                CropCanvas(
                    model = model,
                    crop = crop,
                    onCropChange = { crop = it },
                    aspect = aspect,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.delete_back)) }
                    TextButton(onClick = { crop = NormalisedCrop() }) { Text(stringResource(R.string.crop_whole_image)) }
                    suggestion?.let { s -> TextButton(onClick = { crop = s }) { Text(stringResource(R.string.crop_suggested)) } }
                    Button(
                        onClick = { onApply(CropRect(crop.left, crop.top, crop.right, crop.bottom)) },
                        enabled = !crop.isWholeImage,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.crop_use_this)) }
                }
            }
        }
    }
}

/**
 * The length as the channel counts it, `{tags}` filled in and the content
 * warning included, against what the channel takes.
 */
@Composable
private fun Counter(post: PostDto, max: Int?) {
    val length = PostValidator.length(post)
    if (max == null) {
        Text(stringResource(R.string.draft_length, length))
    } else {
        val over = length > max
        Text(
            stringResource(R.string.draft_length_of, length, max),
            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (over) FontWeight.Bold else null,
        )
    }
}

/** Writes the text again from the channel's settings, after asking: what was typed is replaced. */
@Composable
private fun RewriteButton(state: DraftEditorState, enabled: Boolean, onConfirm: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    // A focused text field keeps what is typed; let go of it so the rewritten text shows.
    val focus = LocalFocusManager.current
    TextButton(onClick = { asking = true }, enabled = enabled && state.channel != null) {
        Text(stringResource(R.string.draft_rewrite))
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.draft_rewrite_title)) },
            text = { Text(stringResource(R.string.draft_rewrite_text, state.channel?.label.orEmpty())) },
            confirmButton = { TextButton(onClick = { asking = false; focus.clearFocus(); onConfirm() }) { Text(stringResource(R.string.draft_rewrite_confirm)) } },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.delete_back)) } },
        )
    }
}

@Composable
private fun ChannelPicker(state: DraftEditorState, enabled: Boolean, onPick: (String) -> Unit) {
    if (state.channels.isEmpty()) {
        Text(stringResource(R.string.draft_no_channels), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        return
    }
    var open by remember { mutableStateOf(false) }
    // The new channel writes the text again; a focused field would keep the old one.
    val focus = LocalFocusManager.current
    Box {
        TextButton(onClick = { open = true }, enabled = enabled) {
            Text(stringResource(R.string.draft_channel, state.channel?.label ?: stringResource(R.string.draft_pick_channel)))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            state.channels.forEach { channel ->
                DropdownMenuItem(
                    text = { Text(channel.title) },
                    onClick = { open = false; focus.clearFocus(); onPick(channel.id) },
                )
            }
        }
    }
}

/** The post's hashtags, and the picker for them. The picker's state is read here, so its picks do not redraw the whole screen. */
@Composable
private fun Hashtags(state: DraftEditorState, post: PostDto, viewModel: DraftEditorViewModel, picker: HashtagPickerViewModel = viewModel()) {
    val focus = LocalFocusManager.current
    val picking by picker.state.collectAsState()
    val offer = remember(state.hashtagList, state.hashtagUses, state.hashtagPosts, state.hashtagPostsLoading, state.altModel, state.channels, post) {
        HashtagOffer(
            list = state.ownHashtags,
            uses = state.hashtagUses,
            channelPosts = state.hashtagPosts[post.channelId].orEmpty(),
            allPosts = state.hashtagPosts.values.flatten(),
            postsRead = when {
                state.channel?.account == null -> PostsRead.NO_ACCOUNT
                post.channelId in state.hashtagPosts -> PostsRead.YES
                state.hashtagPostsLoading -> PostsRead.NOT_YET
                else -> PostsRead.FAILED
            },
            origin = ContentSource.fromName(post.origin),
            fromSource = viewModel.sourceHashtags(),
            fromChannel = state.template?.hashtagList.orEmpty(),
            modelName = state.altModel?.name,
            hasPicture = post.media.isNotEmpty(),
            remembersNew = state.rememberSentHashtags,
        )
    }
    HashtagSection(
        picked = post.hashtags,
        enabled = state.editable,
        onRemove = viewModel::toggleHashtag,
        onAdd = {
            // The sheet settles back to hidden if the keyboard closes underneath it.
            focus.clearFocus()
            picker.open(
                picked = post.hashtags,
                addSource = post.addSourceHashtags,
                channelId = post.channelId,
                pictureId = post.media.firstOrNull()?.asset?.id,
                ask = post.hashtags + offer.mine().map { it.tag },
            )
        },
    )
    // Another phone took the draft over: there is nothing left to pick for.
    LaunchedEffect(state.editable) { if (!state.editable) picker.close() }
    if (picking.open && state.editable) {
        HashtagSheet(
            state = picking,
            offer = offer,
            picker = picker,
            onAskAboutPicture = {
                post.media.firstOrNull()?.let { picker.askAboutPicture(post.id, it.position, state.hashtagList, state.altModelId) }
            },
            onClose = {
                // Read now: the sheet calls this when it is gone, and one more may have been ticked on its way out.
                val last = picker.state.value
                viewModel.setHashtags(last.picked, last.addSource)
                picker.close()
            },
        )
    }
}

/** Hashtags are picked, but the text has no place for them: they would silently stay behind. */
@Composable
private fun HashtagsLeftOut(tags: List<String>, enabled: Boolean, onInsert: () -> Unit) {
    // A focused field would keep its own text over the inserted one.
    val focus = LocalFocusManager.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.ready_hashtags_left_out, tags.joinToString(" ")), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { focus.clearFocus(); onInsert() }, enabled = enabled) { Text(stringResource(R.string.hashtags_insert)) }
        }
    }
}

/** The link may name whoever shared it; a warning, so in the warning colours. */
@Composable
private fun LinkWarning(enabled: Boolean, onRemoveLink: () -> Unit) {
    // A focused field would keep the link and put it back with the next keystroke.
    val focus = LocalFocusManager.current
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(stringResource(R.string.editor_link_warning_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.editor_link_warning_body), style = MaterialTheme.typography.bodySmall)
            TextButton(
                onClick = { focus.clearFocus(); onRemoveLink() },
                enabled = enabled,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
            ) { Text(stringResource(R.string.editor_remove_link), fontWeight = FontWeight.Bold) }
        }
    }
}
