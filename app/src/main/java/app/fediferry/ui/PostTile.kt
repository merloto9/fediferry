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
package app.fediferry.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediferry.R
import app.fediferry.api.PostDto
import app.fediferry.find.PostFinder
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.flow.drop

/** The grid Drafts and Review lay their posts in: three columns on a phone, more where there is room. */
val TileColumns = GridCells.Adaptive(minSize = 112.dp)

/** The hairline between pictures; there is none around them. */
val TileGap = 2.dp

/**
 * A post as its picture alone, edge to edge. What it says is read out to
 * whoever cannot see it, and shown where there is no picture; the rest is in
 * the post, and found by the search. Long-press starts selecting.
 */
@Composable
fun PostTile(
    post: PostDto,
    thumbnailUrl: String?,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The device editing the post right now, unless it is this one. */
    editedOn: String? = null,
) {
    val text = PostFinder.textOf(post).trim().ifEmpty { stringResource(R.string.drafts_no_text) }
    val editing = editedOn?.let { stringResource(R.string.drafts_being_edited, it) }
    Box(
        modifier.fillMaxWidth().aspectRatio(1f)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics {
                contentDescription = listOfNotNull(text, editing).joinToString(". ")
                this.selected = selected
            },
    ) {
        // A picked one steps back a little, so it stands out also without its colour.
        Box(Modifier.fillMaxSize().padding(if (selected) 10.dp else 0.dp)) {
            if (thumbnailUrl != null) {
                // Kept under its address, for the editor to show until the whole picture is there.
                val context = LocalContext.current
                val picture = remember(thumbnailUrl) { ImageRequest.Builder(context).data(thumbnailUrl).memoryCacheKey(thumbnailUrl).build() }
                AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    overflow = TextOverflow.Ellipsis,
                    // The tile reads it out already.
                    modifier = Modifier.fillMaxSize().padding(8.dp).clearAndSetSemantics { },
                )
            }
            Row(Modifier.align(Alignment.TopEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (editing != null) Badge(Icons.Default.Lock)
                if (post.media.size > 1) Badge(Icons.Default.Collections)
                if (post.media.firstOrNull()?.asset?.mime?.startsWith("video/") == true) Badge(Icons.Default.PlayArrow)
            }
        }
        if (selected) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopStart).padding(4.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
            )
        }
    }
}

/** A sign on a picture, on a ground of its own so any picture leaves it readable. */
@Composable
internal fun Badge(icon: ImageVector) {
    Icon(
        icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = Modifier.background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.75f), CircleShape).padding(4.dp).size(14.dp),
    )
}

/** A review folder: up to four of its pictures, its name and how many posts are in it. */
@Composable
fun FolderCover(
    name: String,
    count: Int,
    thumbnailUrls: List<String>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val posts = pluralStringResource(R.plurals.folder_post_count, count, count)
    Column(
        modifier.width(88.dp).clip(MaterialTheme.shapes.medium)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(4.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$name, $posts" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbnailUrls.isEmpty()) {
                Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(32.dp))
            } else {
                Mosaic(thumbnailUrls.take(4))
            }
        }
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { },
        )
        Text(
            "$count",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

/** One picture fills the cover; more stand two by two, with a gap where there are fewer than four. */
@Composable
private fun Mosaic(urls: List<String>) {
    if (urls.size == 1) {
        AsyncImage(model = urls.single(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        return
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(TileGap)) {
        listOf(urls.take(2), urls.drop(2)).forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                (0 until 2).forEach { i ->
                    Box(Modifier.weight(1f).fillMaxSize()) {
                        row.getOrNull(i)?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    }
                }
            }
        }
    }
}

/** Starts at the top again when [what] is shown changes, but not when the screen comes back from a post. */
@Composable
fun ScrollUpOnChange(grid: LazyGridState, what: Any?) {
    val current by rememberUpdatedState(what)
    LaunchedEffect(grid) { snapshotFlow { current }.drop(1).collect { grid.scrollToItem(0) } }
}
