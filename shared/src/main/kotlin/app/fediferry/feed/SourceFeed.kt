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
package app.fediferry.feed

import app.fediferry.data.model.ContentSource

/** A picture of a [FeedPost]. */
data class FeedImage(
    /** The picture itself, what a draft gets. */
    val url: String,
    /** A smaller copy to scroll past, where the platform has one. */
    val preview: String = url,
    val mime: String? = null,
    /** Width by height, where the platform says: the feed keeps its place while it loads. */
    val aspect: Float? = null,
) {
    /** What it is stored as: what the platform says, or what the address suggests. */
    val type: String
        get() = mime ?: when {
            url.contains(".png", ignoreCase = true) -> "image/png"
            url.contains(".gif", ignoreCase = true) -> "image/gif"
            url.contains("webp", ignoreCase = true) -> "image/webp"
            else -> "image/jpeg"
        }
}

/**
 * One post of a followed feed, the same whatever platform it is from.
 *
 * Nothing here is persisted: a browse is a live view of somebody else's feed.
 * Only the picture the user actually chooses becomes a draft.
 */
data class FeedPost(
    /** The post's public address; also what tells two posts apart. */
    val permalink: String,
    val text: String?,
    val author: String?,
    val images: List<FeedImage>,
    /** What the post says about itself, by the names its [ContentSource] declares. */
    val fields: Map<String, String>,
    /** When it was posted, as epoch milliseconds; roughly, where [publishedText] has the platform's own words for it. */
    val publishedAt: Long? = null,
    val publishedText: String? = null,
    /** Marked by its author as not for everybody: covered until asked for. */
    val sensitive: Boolean = false,
)

/** A part of a feed. [next] asks for what follows; null at the end. */
data class FeedPage(val posts: List<FeedPost>, val next: String?)

enum class FeedSort { HOT, NEW, TOP_WEEK }

/** The feed asked for is not there, or cannot be read by anybody. */
class FeedException(val reason: Reason, message: String) : Exception(message) {
    enum class Reason { NOT_FOUND, NOT_SUPPORTED, NO_POSTS, REFUSED, UNREADABLE }
}

/**
 * A platform whose posts can be browsed in the Sources space. This is all the
 * space knows of one: adding a platform means implementing this in its module.
 */
interface SourceFeed {
    /** Which source the fields of its posts belong to. */
    val source: ContentSource

    /** The orders it can be read in; empty when it has only its own. */
    val sorts: List<FeedSort> get() = emptyList()

    /**
     * What to store for a feed the user typed or pasted, or null when it is
     * none of this platform's. Must not do any I/O.
     */
    fun handleOf(input: String): String?

    /** Checks that the feed is there and readable, and returns its name. */
    suspend fun find(handle: String): Result<String>

    /** One page of [handle]'s posts, from the start or from an earlier page's [cursor]. */
    suspend fun page(handle: String, sort: FeedSort, cursor: String? = null): Result<FeedPage>

    /**
     * Like [page], but only posts in which the platform found [text]. Null
     * where it has no search; then the posts of [page] are looked through.
     */
    suspend fun search(handle: String, text: String, sort: FeedSort, cursor: String? = null): Result<FeedPage>? = null
}
