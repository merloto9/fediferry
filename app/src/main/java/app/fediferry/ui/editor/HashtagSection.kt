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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.fediferry.R

/** The post's hashtags in the editor: tap one to take it out, or add more in the [HashtagSheet]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HashtagSection(picked: List<String>, enabled: Boolean, onRemove: (String) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(stringResource(R.string.hashtags_title), style = MaterialTheme.typography.titleSmall)
        if (picked.isNotEmpty()) {
            Text(stringResource(R.string.hashtags_explain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            picked.forEach { tag -> PickedChip(tag, enabled) { onRemove(tag) } }
            AssistChip(
                onClick = onAdd,
                enabled = enabled,
                label = { Text(stringResource(R.string.hashtags_add)) },
                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(InputChipDefaults.IconSize)) },
            )
        }
    }
}

/** A picked hashtag; tapping it takes it out. */
@Composable
internal fun PickedChip(tag: String, enabled: Boolean = true, onRemove: () -> Unit) {
    val remove = stringResource(R.string.placeholders_remove_hashtag, tag)
    InputChip(
        selected = true,
        onClick = onRemove,
        enabled = enabled,
        label = { Text(tag) },
        trailingIcon = { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(InputChipDefaults.IconSize)) },
        modifier = Modifier.semantics { contentDescription = remove },
    )
}
