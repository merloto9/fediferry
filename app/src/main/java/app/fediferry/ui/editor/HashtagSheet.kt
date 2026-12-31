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
package app.fediferry.ui.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.fediferry.R
import app.fediferry.api.ActiveHashtagDto
import app.fediferry.api.PostStatsDto
import app.fediferry.data.model.ContentSource
import app.fediferry.data.model.Hashtags
import app.fediferry.drafts.Answer
import app.fediferry.drafts.HashtagPickerState
import app.fediferry.drafts.HashtagPickerViewModel
import app.fediferry.drafts.ServerMessages
import app.fediferry.insights.HashtagAdvice
import app.fediferry.insights.HashtagIdea
import app.fediferry.insights.HashtagReason
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Whether the draft's channel's own posts are there to suggest from. */
internal enum class PostsRead { YES, NOT_YET, FAILED, NO_ACCOUNT }

/** What the picker chooses from, besides what it asks the instance and the model. */
internal data class HashtagOffer(
    /** The hashtags from Settings, and how often each was sent, by [Hashtags.key]. */
    val list: List<String>,
    val uses: Map<String, Int>,
    /** The draft's channel's own posts, and every channel's. */
    val channelPosts: List<PostStatsDto>,
    val allPosts: List<PostStatsDto>,
    val postsRead: PostsRead,
    val origin: ContentSource?,
    val fromSource: List<String>,
    /** The ones the channel's settings pick. */
    val fromChannel: List<String>,
    /** The alt-text model a picture would go to; null when none is set up. */
    val modelName: String?,
    val hasPicture: Boolean,
    /** New hashtags join the list in Settings once the post is sent. */
    val remembersNew: Boolean,
) {
    fun mine(): List<HashtagIdea> = HashtagAdvice.mine(list, uses, allPosts)
}

private enum class HashtagPage(@StringRes val title: Int) {
    FOR_YOU(R.string.hashtags_page_for_you),
    TOGETHER(R.string.hashtags_page_together),
    WELL(R.string.hashtags_page_well),
    ACTIVE(R.string.hashtags_page_active),
    PICTURE(R.string.hashtags_page_picture),
    MINE(R.string.hashtags_page_mine),
    SOURCE(R.string.hashtags_page_source),
}

/** One hashtag to tick; [why] is null for one that is new. */
private data class Choice(val tag: String, val why: HashtagReason?)

private fun List<HashtagIdea>.choices() = map { Choice(it.tag, it.why) }

/**
 * Picks a post's hashtags: the picked ones on top, a search, and below it
 * pages to swipe through. The sheet's height is fixed, so however many
 * hashtags there are, only the list inside gets longer; that also gives the
 * pager and its lists the bounded height they need.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HashtagSheet(
    state: HashtagPickerState,
    offer: HashtagOffer,
    picker: HashtagPickerViewModel,
    onAskAboutPicture: () -> Unit,
    onClose: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var typed by rememberSaveable { mutableStateOf("") }
    val query = Hashtags.normalize(typed)
    val mine = remember(offer.list, offer.uses, offer.allPosts) { offer.mine() }

    // Here, not beside the pages: a search takes those away, and the page should be the same afterwards.
    val pages = HashtagPage.entries.filter {
        when (it) {
            HashtagPage.PICTURE -> offer.hasPicture
            HashtagPage.SOURCE -> offer.origin != null
            else -> true
        }
    }
    val pager = rememberPagerState { pages.size }

    LaunchedEffect(query) {
        if (query == null || query.length <= MIN_QUERY) return@LaunchedEffect
        delay(TYPING_PAUSE_MS)
        picker.search(query)
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet) {
        // With the keyboard open there may be less room than that; then it takes what there is.
        Column(Modifier.heightIn(max = SHEET_HEIGHT).fillMaxHeight()) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.hashtags_in_post, state.picked.size, state.picked.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { scope.launch { sheet.hide() }.invokeOnCompletion { onClose() } }) {
                    Text(stringResource(R.string.draft_done))
                }
            }
            Picked(state.picked, picker::toggle)
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                placeholder = { Text(stringResource(R.string.hashtags_search)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (typed.isEmpty()) {
                    null
                } else {
                    { IconButton(onClick = { typed = "" }) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.hashtags_clear_search)) } }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (query != null) {
                            // One that is known already keeps its spelling.
                            picker.add(mine.firstOrNull { it.tag.equals(query, ignoreCase = true) }?.tag ?: query)
                            typed = ""
                        }
                    },
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (query != null) {
                Results(query, state, offer, mine, picker::toggle, Modifier.weight(1f))
            } else {
                Pages(pages, pager, state, offer, mine, picker, onAskAboutPicture, Modifier.weight(1f))
            }
        }
    }
}

/** One line however many there are, so picking one never pushes the lists down from under the finger. */
@Composable
private fun Picked(picked: List<String>, onRemove: (String) -> Unit) {
    val row = rememberLazyListState()
    var shown by remember { mutableIntStateOf(picked.size) }
    LaunchedEffect(picked.size) {
        if (picked.size > shown) row.animateScrollToItem(picked.lastIndex)
        shown = picked.size
    }
    LazyRow(
        state = row,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(48.dp),
    ) {
        if (picked.isEmpty()) item {
            Text(stringResource(R.string.hashtags_none_picked), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(picked) { tag -> PickedChip(tag) { onRemove(tag) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Pages(
    pages: List<HashtagPage>,
    pager: PagerState,
    state: HashtagPickerState,
    offer: HashtagOffer,
    mine: List<HashtagIdea>,
    picker: HashtagPickerViewModel,
    onAskAboutPicture: () -> Unit,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.settledPage) { picker.turned() }

    val now = remember { System.currentTimeMillis() }
    val together = remember(offer.channelPosts, offer.list, state.basis) { HashtagAdvice.goingTogether(offer.channelPosts, offer.list, state.basis) }
    val well = remember(offer.channelPosts, offer.list) { HashtagAdvice.doingWell(offer.channelPosts, offer.list, now) }
    val active = remember(state.active, offer.list) {
        (state.active as? Answer.Got)?.let { HashtagAdvice.active(it.value, offer.list) }.orEmpty()
    }
    val forYou = remember(together, well, active, mine, state.basis) { HashtagAdvice.forYou(together, well, active, mine, state.basis) }

    Column(modifier) {
        PrimaryScrollableTabRow(selectedTabIndex = pager.currentPage, containerColor = Color.Transparent, edgePadding = 8.dp) {
            pages.forEachIndexed { i, page ->
                Tab(
                    selected = i == pager.currentPage,
                    onClick = { scope.launch { pager.animateScrollToPage(i) } },
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    text = { Text(stringResource(page.title), maxLines = 1) },
                )
            }
        }
        HorizontalPager(pager, Modifier.weight(1f), verticalAlignment = Alignment.Top, key = { pages[it] }) { i ->
            // Why the posts say nothing, before saying that there are too few.
            val silent = when (offer.postsRead) {
                PostsRead.NOT_YET -> stringResource(R.string.hashtags_reading_posts)
                PostsRead.FAILED -> stringResource(R.string.hashtags_posts_unread)
                PostsRead.NO_ACCOUNT -> stringResource(R.string.hashtags_no_account)
                PostsRead.YES ->
                    if (offer.channelPosts.size < HashtagAdvice.MIN_POSTS) stringResource(R.string.hashtags_too_few_posts, HashtagAdvice.MIN_POSTS) else null
            }
            when (pages[i]) {
                HashtagPage.FOR_YOU -> Choices(
                    forYou.choices(), state.picked, picker::toggle,
                    when {
                        offer.postsRead == PostsRead.NOT_YET -> stringResource(R.string.hashtags_reading_posts)
                        forYou.isEmpty() -> stringResource(R.string.hashtags_for_you_empty)
                        else -> stringResource(R.string.hashtags_for_you_explain)
                    },
                )
                HashtagPage.TOGETHER -> Choices(
                    together.choices(), state.picked, picker::toggle,
                    when {
                        silent != null -> silent
                        state.basis.isEmpty() -> stringResource(R.string.hashtags_together_pick_first)
                        together.isEmpty() -> stringResource(R.string.hashtags_together_none)
                        else -> stringResource(R.string.hashtags_together_explain)
                    },
                )
                HashtagPage.WELL -> Choices(
                    well.choices(), state.picked, picker::toggle,
                    when {
                        silent != null -> silent
                        well.isEmpty() -> stringResource(R.string.hashtags_well_none)
                        else -> stringResource(R.string.hashtags_well_explain)
                    },
                )
                HashtagPage.ACTIVE -> Choices(
                    active.choices(), state.picked, picker::toggle,
                    when (val answer = state.active) {
                        Answer.Waiting -> stringResource(R.string.hashtags_asking_instance)
                        is Answer.Failed -> whyNot(answer)
                        is Answer.Got -> stringResource(if (active.isEmpty()) R.string.hashtags_active_none else R.string.hashtags_active_explain)
                    },
                )
                HashtagPage.PICTURE -> FromPicture(state, offer, mine, picker::toggle, onAskAboutPicture)
                HashtagPage.MINE -> Mine(mine, state.picked, picker::toggle)
                HashtagPage.SOURCE -> FromSource(state, offer, picker)
            }
        }
    }
}

/** Every hashtag of the user's, in the order they like to look for one. */
@Composable
private fun Mine(mine: List<HashtagIdea>, picked: List<String>, onToggle: (String) -> Unit) {
    var byName by rememberSaveable { mutableStateOf(false) }
    val sorted = remember(mine, byName) {
        if (byName) mine.sortedWith { a, b -> Hashtags.alphabetical.compare(a.tag, b.tag) } else mine
    }
    Choices(
        sorted.choices(), picked, onToggle,
        if (mine.isEmpty()) stringResource(R.string.hashtags_mine_none) else pluralStringResource(R.plurals.hashtags_mine_explain, mine.size, mine.size),
    ) {
        if (mine.isNotEmpty()) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !byName, onClick = { byName = false }, label = { Text(stringResource(R.string.hashtags_by_use)) })
                FilterChip(selected = byName, onClick = { byName = true }, label = { Text(stringResource(R.string.hashtags_by_name)) })
            }
        }
    }
}

@Composable
private fun FromPicture(state: HashtagPickerState, offer: HashtagOffer, mine: List<HashtagIdea>, onToggle: (String) -> Unit, onAsk: () -> Unit) {
    val answer = state.fromPicture
    val found = (answer as? Answer.Got)?.value.orEmpty()
        .map { tag -> Choice(tag, mine.firstOrNull { it.tag.equals(tag, ignoreCase = true) }?.why) }
    val model = offer.modelName
    Choices(
        found, state.picked, onToggle,
        when {
            model == null -> stringResource(R.string.hashtags_picture_no_model)
            answer is Answer.Got -> stringResource(R.string.hashtags_picture_check)
            answer is Answer.Failed -> whyNot(answer)
            else -> stringResource(R.string.hashtags_picture_explain, model)
        },
    ) {
        if (model != null && answer !is Answer.Got) {
            Button(onClick = onAsk, enabled = answer != Answer.Waiting, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (answer == Answer.Waiting) {
                    CircularProgressIndicator(Modifier.height(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                }
                Text(
                    stringResource(if (answer == Answer.Waiting) R.string.hashtags_picture_asking else R.string.hashtags_picture_ask),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun FromSource(state: HashtagPickerState, offer: HashtagOffer, picker: HashtagPickerViewModel) {
    val label = offer.origin?.label.orEmpty()
    Choices(
        offer.fromSource.map { Choice(it, null) }, state.picked, picker::toggle,
        if (offer.fromSource.isEmpty()) stringResource(R.string.hashtags_source_none, label) else null,
        reasons = false,
    ) {
        Row(
            Modifier.fillMaxWidth()
                .toggleable(state.addSource, role = Role.Checkbox) { picker.setAddSource(it, offer.fromSource, offer.fromChannel) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(checked = state.addSource, onCheckedChange = null)
            Text(stringResource(R.string.hashtags_add_source, label), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** What matches the text typed: the user's own at once, then what the instance knows. */
@Composable
private fun Results(
    query: String,
    state: HashtagPickerState,
    offer: HashtagOffer,
    mine: List<HashtagIdea>,
    onToggle: (String) -> Unit,
    modifier: Modifier,
) {
    val own = remember(mine, query) { HashtagAdvice.search(mine, query).choices() }
    val answer = state.found?.takeIf { it.first == query }?.second
    val others = remember(answer, own) {
        (answer as? Answer.Got<List<ActiveHashtagDto>>)?.let { HashtagAdvice.active(it.value, offer.list) }.orEmpty()
            .filterNot { found -> own.any { it.tag.equals(found.tag, ignoreCase = true) } }.choices()
    }
    val known = (own + others).any { it.tag.equals(query, ignoreCase = true) }
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (!known) {
            item(key = "new") {
                ChoiceRow(
                    query, Hashtags.contains(state.picked, query),
                    stringResource(if (offer.remembersNew) R.string.hashtags_new_joins else R.string.hashtags_new_once), onToggle,
                )
            }
        }
        choices("mine", own, state.picked, onToggle)
        if (query.length > MIN_QUERY) {
            item(key = "instance") {
                Note(
                    when {
                        answer is Answer.Failed -> whyNot(answer)
                        answer !is Answer.Got -> stringResource(R.string.hashtags_asking_instance)
                        others.isEmpty() -> stringResource(R.string.hashtags_found_none)
                        else -> stringResource(R.string.hashtags_found_there)
                    },
                )
            }
        }
        choices("there", others, state.picked, onToggle)
    }
}

/** A page: what it is about, whatever it needs on top, and its hashtags. */
@Composable
private fun Choices(
    choices: List<Choice>,
    picked: List<String>,
    onToggle: (String) -> Unit,
    note: String?,
    reasons: Boolean = true,
    top: (@Composable () -> Unit)? = null,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (note != null) item(key = "note") { Note(note) }
        if (top != null) item(key = "top") { top() }
        choices("tag", choices, picked, onToggle, reasons)
    }
}

private fun LazyListScope.choices(kind: String, choices: List<Choice>, picked: List<String>, onToggle: (String) -> Unit, reasons: Boolean = true) {
    items(choices, key = { "$kind/${Hashtags.key(it.tag)}" }, contentType = { "tag" }) {
        ChoiceRow(it.tag, Hashtags.contains(picked, it.tag), if (reasons) reason(it.why) else null, onToggle)
    }
}

@Composable
private fun ChoiceRow(tag: String, on: Boolean, why: String?, onToggle: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(on, role = Role.Checkbox) { onToggle(tag) }
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(tag, style = MaterialTheme.typography.bodyLarge)
            if (why != null) Text(why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            if (on) Icons.Default.CheckCircle else Icons.Outlined.AddCircleOutline,
            contentDescription = null,
            tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun reason(why: HashtagReason?): String = when (why) {
    null -> stringResource(R.string.hashtags_new)
    is HashtagReason.GoesWith -> stringResource(R.string.hashtags_goes_with, why.tag, why.posts)
    is HashtagReason.DoesWell -> stringResource(R.string.hashtags_does_well, why.posts)
    is HashtagReason.Active -> pluralStringResource(R.plurals.hashtags_used_there, why.uses, why.uses)
    is HashtagReason.Mine ->
        if (why.times == 0) stringResource(R.string.hashtags_never_used) else pluralStringResource(R.plurals.hashtags_used, why.times, why.times)
}

@Composable
private fun whyNot(failed: Answer.Failed): String = when (failed.code) {
    "hashtags.old_server" -> stringResource(R.string.hashtags_old_server)
    "channel.no_account" -> stringResource(R.string.hashtags_no_account)
    "hashtags.unreachable", "client.unreachable" -> stringResource(R.string.hashtags_unreachable)
    else -> ServerMessages.describe(LocalResources.current, failed.code, failed.args)
}

private val SHEET_HEIGHT = 640.dp

/** The instance is asked from two letters on; the # is one more. */
private const val MIN_QUERY = 2
private const val TYPING_PAUSE_MS = 400L
