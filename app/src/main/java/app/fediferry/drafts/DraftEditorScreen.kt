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

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import app.fediferry.R
import app.fediferry.api.ChannelDto
import app.fediferry.api.PostDto
import app.fediferry.api.Violation
import app.fediferry.channel.PostValidator
import app.fediferry.data.model.ContentSource
import app.fediferry.data.model.Visibility
import app.fediferry.di.ServiceLocator
import app.fediferry.ui.ContentWarningField
import app.fediferry.ui.DeletePostsDialog
import app.fediferry.ui.PlaceholderHelpDialog
import app.fediferry.ui.StableTextField
import app.fediferry.ui.VisibilityPicker
import app.fediferry.ui.editor.HashtagOffer
import app.fediferry.ui.editor.HashtagSection
import app.fediferry.ui.editor.HashtagSheet
import app.fediferry.ui.editor.PostsRead
import app.fediferry.ui.label
import app.fediferry.ui.typingInsets
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** The parts of the editor, each of which shows what is wrong with it. */
internal enum class Part {
    PICTURE, TEXT, DESCRIPTION, OPTIONS;

    companion object {
        fun of(violation: Violation): Part = when (violation.code) {
            PostValidator.TOO_MANY_MEDIA, PostValidator.MEDIA_TYPE, PostValidator.MEDIA_TOO_BIG -> PICTURE
            PostValidator.NO_ALT, PostValidator.ALT_TOO_LONG -> DESCRIPTION
            PostValidator.NO_CHANNEL, PostValidator.NO_ACCOUNT, PostValidator.NO_CONTENT_WARNING -> OPTIONS
            else -> TEXT
        }
    }
}

/** Said in place by something of its own, with its remedy, so not listed again. */
private val SAID_IN_PLACE = setOf(PostValidator.HASHTAGS_LEFT_OUT, PostValidator.LINK_MAY_IDENTIFY, PostValidator.NO_ALT)

/**
 * Edits one draft, while holding its edit lock: its picture first, as large as
 * the screen takes it, and everything to fill in below it. Scrolled down, the
 * picture stays in the top bar. "Ready" is always in reach, next to what is
 * still missing.
 *
 * The parts take only what they show, so typing into one leaves the others
 * alone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DraftEditorScreen(
    postId: String,
    onDone: () -> Unit,
    onReady: (String) -> Unit = { onDone() },
    // Loading from the start: the first frame already shows what the list of drafts had.
    viewModel: DraftEditorViewModel = viewModel { DraftEditorViewModel(checkNotNull(get(APPLICATION_KEY))).apply { load(postId) } },
) {
    LaunchedEffect(postId) { viewModel.load(postId) }
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf(false) }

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

    val post = state.post
    val media = post?.media.orEmpty()
    val scroll = rememberScrollState()
    val pages = rememberPagerState { media.size }
    val window = LocalWindowInfo.current.containerSize
    val pictureHeight = remember(media, window) { pictureHeight(media, window) }
    val pictureGone by remember(pictureHeight) { derivedStateOf { pictureHeight > 0 && scroll.value > pictureHeight * 0.85f } }
    val issues = remember(state.issues, state.refusals) { (state.issues + state.refusals).distinctBy { it.code to it.args } }
    val byPart = remember(issues) { issues.filterNot { it.code in SAID_IN_PLACE }.groupBy(Part::of) }
    val places = remember { Part.entries.associateWith { BringIntoViewRequester() } }

    fun show(issue: Violation) {
        scope.launch {
            issue.args["picture"]?.toIntOrNull()?.let { number ->
                media.indexOfFirst { it.position == number - 1 }.takeIf { it >= 0 }?.let { pages.scrollToPage(it) }
            }
            val part = Part.of(issue)
            if (part == Part.PICTURE) scroll.animateScrollTo(0) else places.getValue(part).bringIntoView()
        }
    }

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.typingInsets,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Title(
                        status = when {
                            post != null && state.lock == EditLock.Asking -> R.string.draft_opening
                            state.unsaved && !state.editable -> R.string.draft_unsaved
                            state.unsaved -> R.string.draft_saving
                            else -> R.string.draft_saved_generic
                        },
                        pictureId = media.getOrNull(pages.currentPage)?.asset?.id.takeIf { pictureGone },
                        onPicture = { scope.launch { scroll.animateScrollTo(0) } },
                    )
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
        bottomBar = {
            if (post != null) {
                ReadyBar(issues, enabled = state.editable, busy = state.readying, checked = state.settingsRead && state.channelsRead, onShow = ::show) {
                    viewModel.markReady(onReady)
                }
            }
        },
    ) { padding ->
        if (post == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (state.loaded) Text(stringResource(R.string.draft_gone), Modifier.padding(16.dp)) else CircularProgressIndicator()
            }
            return@Scaffold
        }
        val editable = state.editable

        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(scroll)) {
            LockBanner(state.lock, onTakeOver = viewModel::takeOver, onRetry = viewModel::retry)
            if (media.isNotEmpty()) {
                Pictures(media, pages, with(LocalDensity.current) { pictureHeight.toDp() }, busy = state.mediaBusy)
            }
            Column(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                val current = media.getOrNull(pages.currentPage)
                if (current != null) {
                    PictureActions(current, place = pages.currentPage + 1, of = media.size, state = state, viewModel = viewModel)
                }
                Notes(byPart[Part.PICTURE])

                Column(Modifier.bringIntoViewRequester(places.getValue(Part.TEXT))) {
                    BodyField(post, state, viewModel)
                    Notes(byPart[Part.TEXT])
                }

                Hashtags(state, post, viewModel)

                if (current != null) {
                    Column(Modifier.bringIntoViewRequester(places.getValue(Part.DESCRIPTION))) {
                        Description(
                            media = current,
                            title = if (media.size > 1) stringResource(R.string.draft_description_of, pages.currentPage + 1) else stringResource(R.string.editor_alt_text),
                            editable = editable,
                            busy = current.position in state.altBusy,
                            models = state.altModels,
                            model = state.altModel,
                            viewModel = viewModel,
                        )
                        Notes(byPart[Part.DESCRIPTION]?.filter { it.args["picture"] == "${current.position + 1}" })
                    }
                }

                Column(Modifier.bringIntoViewRequester(places.getValue(Part.OPTIONS))) {
                    Options(post, state, viewModel)
                    Notes(byPart[Part.OPTIONS])
                }
            }
        }
    }
}

/** What is on screen and whether it is saved; with the picture scrolled away, the way back to it. */
@Composable
private fun Title(status: Int, pictureId: String?, onPicture: () -> Unit) {
    val back = stringResource(R.string.draft_to_picture)
    Row(
        Modifier.fillMaxWidth().clickable(enabled = pictureId != null, onClickLabel = back, onClick = onPicture),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Keeps the picture while it fades out.
        var last by remember { mutableStateOf(pictureId) }
        if (pictureId != null) last = pictureId
        AnimatedVisibility(pictureId != null) {
            val context = LocalContext.current
            val url = remember(last) { last?.let { ServiceLocator.backend(context).thumbnailUrl(it) } }
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.padding(end = 12.dp).size(44.dp).clip(RoundedCornerShape(10.dp)),
            )
        }
        Column {
            Text(stringResource(R.string.draft_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(status), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Ready", and what still stands in its way or is worth a look; tapping that goes there. */
@Composable
private fun ReadyBar(issues: List<Violation>, enabled: Boolean, busy: Boolean, checked: Boolean, onShow: (Violation) -> Unit, onReady: () -> Unit) {
    val blocking = issues.firstOrNull { it.blocking }
    val undescribed = issues.filter { it.code == PostValidator.NO_ALT }
    val (text, target) = when {
        !enabled || !checked -> null to null
        blocking != null -> stringResource(R.string.draft_cannot_be_ready) to blocking
        undescribed.isNotEmpty() -> pluralStringResource(R.plurals.draft_undescribed, undescribed.size, undescribed.size) to undescribed.first()
        issues.isNotEmpty() -> stringResource(R.string.draft_worth_a_look) to issues.first()
        else -> stringResource(R.string.draft_complete) to null
    }
    val color = if (blocking != null) MaterialTheme.colorScheme.error else if (target != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Surface {
        Column(Modifier.windowInsetsPadding(ScaffoldDefaults.typingInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp).clickable(enabled = target != null, role = Role.Button) { target?.let(onShow) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (text != null) {
                        Icon(if (target == null) Icons.Default.Check else Icons.Outlined.Info, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                        Text(
                            text,
                            style = MaterialTheme.typography.labelLarge,
                            color = color,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }
                }
                Button(onClick = onReady, enabled = enabled && !busy && blocking == null) {
                    Icon(Icons.Outlined.TaskAlt, contentDescription = null)
                    Text(stringResource(R.string.draft_ready), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

/** What is wrong with the part above: what the channel would refuse in the warning colours, the rest plainly. */
@Composable
private fun Notes(issues: List<Violation>?) {
    if (issues.isNullOrEmpty()) return
    val resources = LocalResources.current
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        issues.forEach { issue ->
            Surface(
                color = if (issue.blocking) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (issue.blocking) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(ServerMessages.violation(resources, issue), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
            }
        }
    }
}

/** A part's name, with what can be done to all of it. */
@Composable
internal fun PartTitle(text: String, action: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        action()
    }
}

/** The text, and the warnings that come with a remedy. */
@Composable
private fun BodyField(post: PostDto, state: DraftEditorState, viewModel: DraftEditorViewModel) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val editable = state.editable
    var placeholderHelp by remember { mutableStateOf(false) }
    if (placeholderHelp) PlaceholderHelpDialog(keys = state.placeholderKeys, onDismiss = { placeholderHelp = false })

    PartTitle(stringResource(R.string.draft_text)) {
        RewriteButton(state.channel, enabled = editable, onConfirm = viewModel::rewriteFromChannel)
    }
    StableTextField(
        key = post.id to editable,
        value = post.body,
        onValueChange = viewModel::setBody,
        label = stringResource(R.string.editor_post_text),
        showLabel = false,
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
}

private enum class Option { CHANNEL, VISIBILITY, CONTENT_WARNING }

/** Where the post goes and who sees it: a line each, which opens to change it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Options(post: PostDto, state: DraftEditorState, viewModel: DraftEditorViewModel) {
    val editable = state.editable
    // The new channel writes the text again; a focused field would keep the old one.
    val focus = LocalFocusManager.current
    var open by remember { mutableStateOf<Option?>(null) }
    val toggle = { option: Option -> open = if (open == option) null else option }
    val visibility = Visibility.entries.firstOrNull { it.name == post.visibility } ?: Visibility.PUBLIC

    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column {
            OptionRow(
                stringResource(R.string.draft_channel_name),
                state.channel?.label ?: stringResource(R.string.draft_pick_channel),
                open = open == Option.CHANNEL, enabled = editable, onClick = { toggle(Option.CHANNEL) },
            ) {
                if (state.channels.isEmpty() && state.channelsRead) {
                    Text(stringResource(R.string.draft_no_channels), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.channels.forEach { channel ->
                        FilterChip(
                            selected = channel.id == post.channelId,
                            onClick = { focus.clearFocus(); viewModel.setChannel(channel.id); open = null },
                            label = { Text(channel.title) },
                        )
                    }
                }
            }
            OptionRow(
                stringResource(R.string.options_visibility), visibility.label,
                open = open == Option.VISIBILITY, enabled = editable, onClick = { toggle(Option.VISIBILITY) },
            ) {
                VisibilityPicker(selected = visibility, onSelect = { viewModel.setVisibility(it.name) }, text = post.body, title = null)
            }
            // A warning the channel does not take stays in reach, to be cleared.
            if (state.channel?.limits?.contentWarning != false || !post.contentWarning.isNullOrBlank()) {
                OptionRow(
                    stringResource(R.string.cw_label),
                    post.contentWarning?.ifBlank { null } ?: stringResource(R.string.draft_no_warning),
                    open = open == Option.CONTENT_WARNING, enabled = editable, onClick = { toggle(Option.CONTENT_WARNING) },
                ) {
                    ContentWarningField(
                        key = post.id to editable,
                        value = post.contentWarning.orEmpty(),
                        onValueChange = viewModel::setContentWarning,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionRow(name: String, value: String, open: Boolean, enabled: Boolean, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        if (enabled) Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null)
    }
    if (open && enabled) {
        // Near the bottom it would open out of sight.
        val place = remember { BringIntoViewRequester() }
        LaunchedEffect(Unit) { place.bringIntoView() }
        Column(Modifier.bringIntoViewRequester(place).padding(start = 16.dp, end = 16.dp, bottom = 12.dp), content = content)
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
        // Asking takes a moment and is said in the top bar: a banner would push the picture down and let it jump back.
        EditLock.Held, EditLock.Asking -> return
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
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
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
private fun RewriteButton(channel: ChannelDto?, enabled: Boolean, onConfirm: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    // A focused text field keeps what is typed; let go of it so the rewritten text shows.
    val focus = LocalFocusManager.current
    TextButton(onClick = { asking = true }, enabled = enabled && channel != null) {
        Text(stringResource(R.string.draft_rewrite))
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.draft_rewrite_title)) },
            text = { Text(stringResource(R.string.draft_rewrite_text, channel?.label.orEmpty())) },
            confirmButton = { TextButton(onClick = { asking = false; focus.clearFocus(); onConfirm() }) { Text(stringResource(R.string.draft_rewrite_confirm)) } },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.delete_back)) } },
        )
    }
}

/** The post's hashtags, and the picker for them. The picker's state is read here, so its picks do not redraw the whole screen. */
@Composable
private fun Hashtags(state: DraftEditorState, post: PostDto, viewModel: DraftEditorViewModel, picker: HashtagPickerViewModel = viewModel()) {
    val focus = LocalFocusManager.current
    val picking by picker.state.collectAsState()
    val offer = remember(
        state.hashtagList, state.hashtagUses, state.hashtagPosts, state.hashtagPostsLoading, state.altModel, state.channels, state.placeholderKeys,
        post.channelId, post.origin, post.sourceUrl, post.sourceFields, post.media,
    ) {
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
