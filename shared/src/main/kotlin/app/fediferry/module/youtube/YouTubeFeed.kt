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
package app.fediferry.module.youtube

import app.fediferry.data.model.ContentSource
import app.fediferry.feed.FeedImage
import app.fediferry.feed.FeedPage
import app.fediferry.feed.FeedPost
import app.fediferry.feed.FeedSort
import app.fediferry.feed.SourceFeed
import app.fediferry.link.fieldsOf
import okhttp3.OkHttpClient

/** A channel's community posts as a feed: the newest ones only, which is all the page holds. */
class YouTubeFeed(http: OkHttpClient) : SourceFeed {

    private val client = YouTubeSourceClient(http)

    override val source = ContentSource.YOUTUBE

    override fun handleOf(input: String): String? = client.normaliseHandle(input)

    override suspend fun find(handle: String): Result<String> =
        client.posts(handle).map { posts -> posts.firstNotNullOfOrNull { it.author } ?: "@$handle" }

    override suspend fun page(handle: String, sort: FeedSort, cursor: String?): Result<FeedPage> =
        client.posts(handle).map { posts -> FeedPage(posts.map(::postOf), next = null) }

    private fun postOf(post: SourcePost) = FeedPost(
        permalink = post.permalink,
        text = post.text,
        author = post.author,
        images = post.imageUrls.map { FeedImage(it) },
        fields = fieldsOf("text" to post.text, "channel" to post.author),
        publishedAt = post.publishedText?.let { timeOf(it, System.currentTimeMillis()) },
        publishedText = post.publishedText,
    )

    companion object {
        private val AGO = Regex("""(\d+) (second|minute|hour|day|week|month|year)s? ago""")

        /** About when "3 days ago" was, seen from [now]: the page, asked for in English, says no more. */
        internal fun timeOf(text: String, now: Long): Long? {
            val (count, unit) = AGO.find(text)?.destructured ?: return null
            val minutes = when (unit) {
                "second" -> 0L
                "minute" -> 1L
                "hour" -> 60L
                "day" -> 24 * 60L
                "week" -> 7 * 24 * 60L
                "month" -> 30 * 24 * 60L
                else -> 365 * 24 * 60L
            }
            return now - count.toLong() * minutes * 60_000
        }
    }
}
