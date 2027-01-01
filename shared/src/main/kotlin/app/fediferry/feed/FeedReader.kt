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
 * With a [query] only posts that fit it are kept. A platform with a search of
 * its own is asked for the words; anywhere else the feed is looked through, a
 * limited part at a time, so a rare word does not read a feed to its beginning.
 *
 * Not safe for concurrent calls of [next]; the caller asks one at a time.
 */
class FeedReader(followed: List<Followed>, private val sort: FeedSort, private val query: FeedQuery = FeedQuery()) {

    class Followed(val id: String, val handle: String, val feed: SourceFeed)

    data class Entry(val followedId: String, val post: FeedPost)

    data class Batch(
        val entries: List<Entry>,
        /** Why a feed could not be read, by its [Followed.id]. */
        val failed: Map<String, Throwable>,
        /** Whether there is nothing after this. */
        val done: Boolean,
        /** Nothing fitted so far, and there is more to look through. */
        val paused: Boolean = false,
        /** How far back every feed has been read, where they are read by time. */
        val readBackTo: Long? = null,
    )

    private class Position(val followed: Followed, var searching: Boolean) {
        var cursor: String? = null
        var fruitless = 0
        var readBackTo: Long? = null
    }

    private val open = followed.map { Position(it, searching = query.searchText.isNotEmpty()) }.toMutableList()
    private val seen = mutableSetOf<String>()

    suspend fun next(): Batch {
        val failed = mutableMapOf<String, Throwable>()
        var entries = emptyList<Entry>()
        var rounds = 0
        // A page may hold no picture at all, or nothing that fits; the next one is asked for then.
        while (entries.isEmpty() && open.isNotEmpty() && !(query.isActive && rounds == MAX_ROUNDS)) {
            entries = round(failed)
            rounds++
        }
        return Batch(
            entries, failed, done = open.isEmpty(), paused = entries.isEmpty() && open.isNotEmpty(),
            readBackTo = open.mapNotNull { it.readBackTo }.maxOrNull(),
        )
    }

    private suspend fun round(failed: MutableMap<String, Throwable>): List<Entry> {
        val pages = coroutineScope { open.toList().map { at -> async { at to read(at) } }.awaitAll() }
        val lanes = pages.map { (at, result) ->
            val page = result.getOrElse {
                failed[at.followed.id] = it
                open -= at
                return@map emptyList()
            }
            val pictures = page.posts.filter { it.images.isNotEmpty() && seen.add(it.permalink) }
            at.fruitless = if (pictures.isEmpty()) at.fruitless + 1 else 0
            if (sort == FeedSort.NEW) at.readBackTo = page.posts.lastOrNull()?.publishedAt ?: at.readBackTo
            // The same cursor again would go round in circles.
            if (page.next == null || page.next == at.cursor || at.fruitless >= MAX_FRUITLESS || isBeforeQuery(page)) open -= at
            at.cursor = page.next
            pictures.filter(query::fits).map { Entry(at.followed.id, it) }
        }
        return (0 until (lanes.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lanes.mapNotNull { it.getOrNull(i) } }
    }

    private suspend fun read(at: Position): Result<FeedPage> {
        val (handle, feed) = at.followed.handle to at.followed.feed
        if (at.searching) {
            val found = feed.search(handle, query.searchText, sort, at.cursor)
            // Some servers keep their search to members; what anybody may read can still be looked through.
            val refused = at.cursor == null && (found?.exceptionOrNull() is FeedException)
            if (found != null && !refused) return found
            at.searching = false
        }
        return feed.page(handle, sort, at.cursor)
    }

    /** Newest first, everything after this page is older still. All of it has to be: old posts may be pinned to the top. */
    private fun isBeforeQuery(page: FeedPage): Boolean {
        val from = query.from ?: return false
        return sort == FeedSort.NEW && page.posts.isNotEmpty() && page.posts.all { p -> p.publishedAt.let { it != null && it < from } }
    }

    private companion object {
        /** Pages without a picture in a row before a feed counts as read to its end. */
        const val MAX_FRUITLESS = 3

        /** Pages of each feed looked through at once for posts that fit. */
        const val MAX_ROUNDS = 5
    }
}
