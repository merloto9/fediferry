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
package app.fediferry.find

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediferry.R

/** The search field in place of a title: the bar at the bottom already names the space. */
@Composable
fun FindField(text: String, hint: String, onText: (String) -> Unit, modifier: Modifier = Modifier) {
    // The field owns what is typed, as StableTextField does, and follows changes from outside only without focus.
    var typed by remember { mutableStateOf(text) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LaunchedEffect(text, focused) { if (!focused && text != typed) typed = text }

    fun type(next: String) {
        typed = next
        onText(next)
    }
    TextField(
        value = typed,
        onValueChange = ::type,
        placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = if (typed.isEmpty()) {
            null
        } else {
            { IconButton(onClick = { type("") }) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.find_clear_text)) } }
        },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = MaterialTheme.shapes.extraLarge,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
    )
}

/** What can be narrowed down to, as one row of chips. What there is only one of, or none, is not offered. */
@Composable
fun FilterRow(choices: Map<Facet, List<Choice>>, withoutAltText: Int, query: PostQuery, onQuery: (PostQuery) -> Unit, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    // Picking one is the end of typing: the keyboard would hide what was found.
    fun change(next: PostQuery) {
        focus.clearFocus()
        onQuery(next)
    }
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Facet.entries.forEach { facet ->
            val offered = choices[facet].orEmpty()
            if (offered.isEmpty()) return@forEach
            val picked = query.picks[facet]
            MenuChip(
                label = picked?.let { p -> offered.firstOrNull { it.value == p }?.let { nameOf(facet, it) } } ?: stringResource(facet.title()),
                on = picked != null,
            ) { done ->
                DropdownMenuItem(text = { Text(stringResource(R.string.find_any)) }, trailingIcon = { Ticked(picked == null) }, onClick = { done(); change(query.pick(facet, null)) })
                offered.forEach { choice ->
                    DropdownMenuItem(
                        text = {
                            Text("${nameOf(facet, choice)} · ${choice.count}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        trailingIcon = { Ticked(picked == choice.value) },
                        onClick = { done(); change(query.pick(facet, choice.value)) },
                    )
                }
            }
        }
        if (withoutAltText > 0 || query.withoutAltText) {
            FilterChip(
                selected = query.withoutAltText,
                onClick = { change(query.copy(withoutAltText = !query.withoutAltText)) },
                label = { Text("${stringResource(R.string.find_no_alt)} · $withoutAltText") },
            )
        }
        MenuChip(label = stringResource(if (query.oldestFirst) R.string.find_oldest else R.string.find_newest), on = query.oldestFirst) { done ->
            listOf(false to R.string.find_newest, true to R.string.find_oldest).forEach { (oldest, name) ->
                DropdownMenuItem(
                    text = { Text(stringResource(name)) },
                    trailingIcon = { Ticked(query.oldestFirst == oldest) },
                    onClick = { done(); change(query.copy(oldestFirst = oldest)) },
                )
            }
        }
    }
}

/** How much of it is shown, and the way back to everything. */
@Composable
fun FoundLine(found: Int, of: Int, onClear: () -> Unit, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (found == 0) stringResource(R.string.find_nothing) else pluralStringResource(R.plurals.find_found, of, found, of),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { focus.clearFocus(); onClear() }) { Text(stringResource(R.string.find_reset)) }
    }
}

@Composable
private fun MenuChip(label: String, on: Boolean, items: @Composable (done: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OpeningChip(label, on, onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { items { open = false } }
    }
}

/** A filter that says what it is set to, and opens the choice. */
@Composable
fun OpeningChip(label: String, on: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = on,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp)) },
        trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp)) },
    )
}

@Composable
private fun Ticked(on: Boolean) {
    if (on) Icon(Icons.Default.Check, contentDescription = stringResource(R.string.find_picked))
}

@Composable
private fun nameOf(facet: Facet, choice: Choice): String =
    choice.name ?: stringResource(if (facet == Facet.CHANNEL) R.string.drafts_no_channel else R.string.find_no_source)

@StringRes
private fun Facet.title(): Int = when (this) {
    Facet.CHANNEL -> R.string.find_channel
    Facet.HASHTAG -> R.string.find_hashtag
    Facet.LABEL -> R.string.find_label
    Facet.SOURCE -> R.string.find_source
}
