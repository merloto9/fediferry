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
package app.fediferry.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.fediferry.R
import app.fediferry.data.model.Hashtags
import app.fediferry.data.model.PlaceholderKey
import app.fediferry.module.Modules

// --- hashtags -------------------------------------------------------------------

/** The hashtags every template picks from and the editor offers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HashtagsSection(state: SettingsState, viewModel: SettingsViewModel) {
    Text(
        stringResource(R.string.placeholders_hashtags_intro),
        style = MaterialTheme.typography.bodySmall,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Hashtags.sortedAlphabetically(state.hashtags).forEach { tag ->
            InputChip(
                selected = false,
                onClick = {},
                label = { Text(tag) },
                // A chip-sized icon, not an IconButton: the button's 48dp touch
                // box stretches the chip and pushes its label off centre.
                trailingIcon = {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.placeholders_remove_hashtag, tag),
                        modifier = Modifier
                            .size(InputChipDefaults.IconSize)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { viewModel.deleteHashtag(tag) },
                    )
                },
            )
        }
    }
    var typed by remember { mutableStateOf("") }
    fun add() {
        if (viewModel.addHashtag(typed)) typed = ""
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            label = { Text(stringResource(R.string.placeholders_new_hashtag)) },
            placeholder = { Text(stringResource(R.string.placeholders_new_hashtag_example)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = ::add, enabled = Hashtags.normalize(typed) != null) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.placeholders_add_hashtag))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.placeholders_remember_sent))
            Text(
                stringResource(R.string.placeholders_remember_sent_explain),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = state.settings.rememberSentHashtags,
            onCheckedChange = viewModel::setRememberSentHashtags,
        )
    }
}

// --- placeholders ---------------------------------------------------------------

/**
 * The placeholders themselves: their names. What fills them is per source, and
 * lives with each source, under Manage sources.
 */
@Composable
internal fun PlaceholdersSection(state: SettingsState, viewModel: SettingsViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.placeholders_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = viewModel::newPlaceholderKey) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.placeholders_new))
        }
    }
    Text(
        stringResource(R.string.placeholders_intro),
        style = MaterialTheme.typography.bodySmall,
    )

    state.placeholderKeys.sortedByDescending { it.isTags }.forEach { key ->
        if (key.isTags) {
            ReservedTagsCard()
        } else {
            PlaceholderNameCard(
                key = key,
                takenNames = state.placeholderKeys.filter { it.id != key.id }.map { it.name }.toSet(),
                viewModel = viewModel,
            )
        }
    }
}

@Composable
private fun ReservedTagsCard() {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("{tags}", style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace)
            Text(
                stringResource(R.string.placeholders_tags_reserved),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun PlaceholderNameCard(key: PlaceholderKey, takenNames: Set<String>, viewModel: SettingsViewModel) {
    var name by remember(key) { mutableStateOf(key.name) }
    val trimmed = name.trim()
    val problem = when {
        trimmed.isEmpty() -> stringResource(R.string.placeholders_problem_empty)
        trimmed in PlaceholderKey.RESERVED -> stringResource(R.string.placeholders_problem_reserved, trimmed)
        !PlaceholderKey.isValidName(trimmed) -> stringResource(R.string.placeholders_problem_chars)
        trimmed in takenNames -> stringResource(R.string.placeholders_problem_taken)
        else -> null
    }
    val filledBy = Modules.all.filter { key.recipeFor(it.source).isNotBlank() }.map { it.name }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.placeholders_name)) },
                isError = problem != null,
                supportingText = { Text(problem ?: stringResource(R.string.placeholders_write_hint, trimmed)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                if (filledBy.isEmpty()) {
                    stringResource(R.string.placeholders_no_source)
                } else {
                    stringResource(R.string.placeholders_filled_from, filledBy.joinToString())
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { viewModel.renamePlaceholderKey(key, name) },
                    enabled = problem == null && trimmed != key.name,
                ) { Text(stringResource(R.string.placeholders_rename)) }
                TextButton(onClick = { viewModel.deletePlaceholderKey(key.id) }) { Text(stringResource(R.string.placeholders_delete)) }
            }
        }
    }
}

/** The way to what fills them, which is kept with the sources. */
@Composable
internal fun FilledFromSection(onManageSources: () -> Unit) {
    Text(stringResource(R.string.placeholders_filled_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.placeholders_filled_intro), style = MaterialTheme.typography.bodySmall)
    Button(onClick = onManageSources) { Text(stringResource(R.string.sources_manage)) }
}
