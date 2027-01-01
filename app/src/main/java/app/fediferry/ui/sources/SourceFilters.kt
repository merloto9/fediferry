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

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediferry.R
import app.fediferry.data.model.Source
import app.fediferry.feed.FeedSort
import app.fediferry.find.OpeningChip
import app.fediferry.insights.Period
import app.fediferry.ui.RangeDialog
import app.fediferry.ui.dayText
import java.time.LocalDate

/** What the filters of the Sources space do. */
internal class SourceFilters(
    val onText: (String) -> Unit,
    /** The feeds to show, by id; none of them for all. */
    val onShow: (Set<String>) -> Unit,
    val onPeriod: (Period?) -> Unit,
    val onHashtag: (String?) -> Unit,
    val onSort: (FeedSort) -> Unit,
    val onClear: () -> Unit,
)

private enum class FilterSheet { SOURCES, PERIOD, HASHTAG, SORT }

/** The time from yesterday on, the last week, the last month. */
private val PERIODS = listOf(Period.Last(2), Period.Last(7), Period.Last(30))

/** What the feed can be narrowed down to, one chip each; what does not apply is not offered. */
@Composable
internal fun SourceFilterRow(state: SourcesState, filters: SourceFilters, onOpenPages: (Source) -> Unit) {
    var open by rememberSaveable { mutableStateOf<FilterSheet?>(null) }
    var choosingDays by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    // Choosing is the end of typing: the keyboard would hide what was found.
    fun open(sheet: FilterSheet) {
        focus.clearFocus()
        open = sheet
    }
    val picked = state.feeds.filter { it.id in state.picked }

    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OpeningChip(
            when (picked.size) {
                0 -> stringResource(R.string.sources_all_sources)
                1 -> picked.single().displayName
                else -> pluralStringResource(R.plurals.sources_count, picked.size, picked.size)
            },
            on = picked.isNotEmpty(), onClick = { open(FilterSheet.SOURCES) },
        )
        OpeningChip(periodName(state.period), on = state.period != null, onClick = { open(FilterSheet.PERIOD) })
        if (state.hashtags.isNotEmpty() || state.hashtag != null) {
            OpeningChip(state.hashtag ?: stringResource(R.string.find_hashtag), on = state.hashtag != null, onClick = { open(FilterSheet.HASHTAG) })
        }
        if (state.sorts.isNotEmpty()) OpeningChip(sortName(state.sort), on = state.pickedSort != null, onClick = { open(FilterSheet.SORT) })
    }

    val close = { open = null }
    when (open) {
        FilterSheet.SOURCES -> SourcesSheet(state, filters.onShow, onOpenPages, close)
        FilterSheet.PERIOD -> ChoiceSheet(stringResource(R.string.sources_period), close) {
            (listOf(null) + PERIODS).forEach { period ->
                ChoiceRow(periodName(period), on = state.period == period) { close(); filters.onPeriod(period) }
            }
            val own = state.period as? Period.Custom
            ChoiceRow(if (own == null) stringResource(R.string.sources_period_own) else periodName(own), on = own != null) { close(); choosingDays = true }
            SheetNote(stringResource(R.string.sources_period_note))
        }
        FilterSheet.HASHTAG -> ChoiceSheet(stringResource(R.string.sources_hashtags), close) {
            ChoiceRow(stringResource(R.string.find_any), on = state.hashtag == null) { close(); filters.onHashtag(null) }
            state.hashtags.forEach { tag ->
                ChoiceRow(tag.value, on = tag.value == state.hashtag, detail = "${tag.count}") { close(); filters.onHashtag(tag.value) }
            }
            SheetNote(stringResource(R.string.sources_hashtags_note))
        }
        FilterSheet.SORT -> ChoiceSheet(stringResource(R.string.sources_sort), close) {
            state.sorts.forEach { sort -> ChoiceRow(sortName(sort), on = sort == state.sort) { close(); filters.onSort(sort) } }
            SheetNote(stringResource(R.string.sources_sort_note))
        }
        null -> Unit
    }
    if (choosingDays) {
        val today = LocalDate.now()
        RangeDialog((state.period ?: Period.Last(7)).range(today), today, onDismiss = { choosingDays = false }) {
            choosingDays = false
            filters.onPeriod(it)
        }
    }
}

@Composable
private fun periodName(period: Period?): String = when (period) {
    null -> stringResource(R.string.sources_period_any)
    is Period.Custom -> if (period.from == period.to) dayText(period.from) else stringResource(R.string.analyze_range, dayText(period.from), dayText(period.to))
    Period.Last(2) -> stringResource(R.string.sources_period_yesterday)
    is Period.Last -> pluralStringResource(R.plurals.sources_period_days, period.days, period.days)
    Period.ThisMonth, Period.LastMonth -> "" // Not offered here.
}

@Composable
private fun sortName(sort: FeedSort): String = stringResource(
    when (sort) {
        FeedSort.HOT -> R.string.sources_sort_hot
        FeedSort.NEW -> R.string.sources_sort_new
        FeedSort.TOP_WEEK -> R.string.sources_sort_top_week
    },
)

/** Which feeds are shown: any number of them, a whole platform, or just one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourcesSheet(state: SourcesState, onShow: (Set<String>) -> Unit, onOpenPages: (Source) -> Unit, onClose: () -> Unit) {
    var ticked by remember { mutableStateOf(state.picked) }
    ChoiceSheet(
        stringResource(R.string.sources_title), onClose,
        action = { TextButton(onClick = { onClose(); onShow(emptySet()) }) { Text(stringResource(R.string.sources_all)) } },
        bottom = {
            Button(onClick = { onClose(); onShow(ticked) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
                Text(if (ticked.isEmpty()) stringResource(R.string.sources_show_all) else pluralStringResource(R.plurals.sources_show, ticked.size, ticked.size))
            }
        },
    ) {
        state.feeds.groupBy { it.kind }.forEach { (kind, feeds) ->
            val ids = feeds.map { it.id }.toSet()
            val all = ticked.containsAll(ids)
            TickRow(
                kind.source.label, if (all) ToggleableState.On else if (ids.any { it in ticked }) ToggleableState.Indeterminate else ToggleableState.Off,
                strong = true, onClick = { ticked = if (all) ticked - ids else ticked + ids },
            )
            feeds.forEach { feed ->
                val on = feed.id in ticked
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TickRow(
                        feed.displayName, ToggleableState(on), onClick = { ticked = if (on) ticked - feed.id else ticked + feed.id },
                        modifier = Modifier.weight(1f).padding(start = 24.dp),
                    )
                    val only = stringResource(R.string.sources_only_this, feed.displayName)
                    TextButton(onClick = { onClose(); onShow(setOf(feed.id)) }, modifier = Modifier.padding(end = 12.dp).semantics { contentDescription = only }) {
                        Text(stringResource(R.string.sources_only))
                    }
                }
            }
        }
        if (state.pages.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            SheetNote(stringResource(R.string.sources_in_browser))
            state.pages.forEach { source ->
                Row(
                    Modifier.fillMaxWidth().clickable { onClose(); onOpenPages(source) }.heightIn(min = 48.dp).padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(source.displayName, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun TickRow(name: String, state: ToggleableState, onClick: () -> Unit, modifier: Modifier = Modifier, strong: Boolean = false) {
    Row(
        modifier.fillMaxWidth().triStateToggleable(state, role = Role.Checkbox, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TriStateCheckbox(state, onClick = null)
        Text(name, style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceSheet(
    title: String,
    onClose: () -> Unit,
    action: @Composable () -> Unit = {},
    bottom: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            action()
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 12.dp), content = content)
        bottom()
    }
}

@Composable
private fun ChoiceRow(name: String, on: Boolean, detail: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .selectable(on, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
        Text(name, style = MaterialTheme.typography.bodyLarge, color = color, modifier = Modifier.weight(1f))
        detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = color) }
    }
}

@Composable
private fun SheetNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
    )
}
