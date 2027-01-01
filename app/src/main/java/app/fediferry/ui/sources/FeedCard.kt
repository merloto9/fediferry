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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fediferry.R
import app.fediferry.feed.FeedImage
import app.fediferry.feed.FeedPost
import app.fediferry.ui.Badge
import coil3.compose.AsyncImage

/** The tallest a picture gets in the feed, as width by height; a longer one is shown whole, with room beside it. */
private const val TALLEST = 0.6f

/** One post, its picture uncropped, and the way to make a draft of it. */
@Composable
internal fun FeedCard(post: FeedPost, sourceName: String?, onPick: (FeedImage) -> Unit, modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    val pager = rememberPagerState { post.images.size }
    Card(modifier.fillMaxWidth()) {
        Text(
            listOfNotNull(sourceName, timeOf(post)).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
        val aspect = (post.images.first().aspect ?: 1f).coerceIn(TALLEST, 3f)
        Box(Modifier.fillMaxWidth().aspectRatio(aspect).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            var covered by rememberSaveable(post.permalink) { mutableStateOf(post.sensitive) }
            if (covered) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.sources_sensitive), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { covered = false }) { Text(stringResource(R.string.sources_sensitive_show)) }
                }
            } else {
                HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                    AsyncImage(
                        model = post.images[page].preview,
                        contentDescription = post.fields["alt"] ?: stringResource(R.string.sources_post_image),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        post.text?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (post.images.size > 1) stringResource(R.string.sources_picture_of, pager.currentPage + 1, post.images.size) else "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { runCatching { uri.openUri(post.permalink) } }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = stringResource(R.string.sources_open_browser))
            }
            // Takes the picture in view, when a post has several.
            FilledTonalButton(onClick = { onPick(post.images[pager.currentPage]) }, modifier = Modifier.padding(end = 8.dp)) {
                Text(stringResource(R.string.sources_use))
            }
        }
    }
}

/** One post as its picture alone; a tap shows it whole. */
@Composable
internal fun FeedTile(post: FeedPost, onClick: () -> Unit) {
    val text = post.text ?: stringResource(R.string.sources_post_image)
    val sensitive = stringResource(R.string.sources_sensitive)
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .semantics { contentDescription = if (post.sensitive) "$text. $sensitive" else text },
    ) {
        if (!post.sensitive) {
            AsyncImage(model = post.images.first().preview, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Row(Modifier.align(Alignment.TopEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (post.sensitive) Badge(Icons.Default.VisibilityOff)
            if (post.images.size > 1) Badge(Icons.Default.Collections)
        }
    }
}

private fun timeOf(post: FeedPost): String? = post.publishedText
    ?: post.publishedAt?.let { DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString() }
