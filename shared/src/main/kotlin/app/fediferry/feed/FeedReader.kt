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

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Reads several followed feeds as one, a batch at a time.
 *
 * Posts are dealt out in turn, one from each feed: platforms order theirs by
 * measures that do not compare, and some give no time at all. Only posts with a
 * picture are kept, and a post seen before is not shown twice. A feed that
 * fails is named and left out until the next reload; the others go on.
 *
 * Not safe for concurrent calls of [next]; the caller asks one at a time.
 */
class FeedReader(followed: List<Followed>, private val sort: FeedSort) {

    class Followed(val id: String, val handle: String, val feed: SourceFeed)

    data class Entry(val followedId: String, val post: FeedPost)

    data class Batch(
        val entries: List<Entry>,
        /** Why a feed could not be read, by its [Followed.id]. */
        val failed: Map<String, Throwable>,
        /** Whether there is nothing after this. */
        val done: Boolean,
    )

    private class Position(val followed: Followed, var cursor: String? = null, var fruitless: Int = 0)

    private val open = followed.map { Position(it) }.toMutableList()
    private val seen = mutableSetOf<String>()

    suspend fun next(): Batch {
        val failed = mutableMapOf<String, Throwable>()
        var entries = emptyList<Entry>()
        // A page may hold no picture at all; the next one is asked for then.
        while (entries.isEmpty() && open.isNotEmpty()) entries = round(failed)
        return Batch(entries, failed, done = open.isEmpty())
    }

    private suspend fun round(failed: MutableMap<String, Throwable>): List<Entry> {
        val pages = coroutineScope {
            open.toList().map { at -> async { at to at.followed.feed.page(at.followed.handle, sort, at.cursor) } }.awaitAll()
        }
        val lanes = pages.map { (at, result) ->
            val page = result.getOrElse {
                failed[at.followed.id] = it
                open -= at
                return@map emptyList()
            }
            val fresh = page.posts.filter { it.images.isNotEmpty() && seen.add(it.permalink) }
            at.fruitless = if (fresh.isEmpty()) at.fruitless + 1 else 0
            // The same cursor again would go round in circles.
            if (page.next == null || page.next == at.cursor || at.fruitless >= MAX_FRUITLESS) open -= at
            at.cursor = page.next
            fresh.map { Entry(at.followed.id, it) }
        }
        return (0 until (lanes.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lanes.mapNotNull { it.getOrNull(i) } }
    }

    private companion object {
        /** Pages without a picture in a row before a feed counts as read to its end. */
        const val MAX_FRUITLESS = 3
    }
}
