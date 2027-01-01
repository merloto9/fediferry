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

import app.fediferry.data.model.Hashtags
import app.fediferry.find.SearchWords

/** What followed feeds are narrowed down to: every part that is set has to fit. */
data class FeedQuery(
    val text: String = "",
    val hashtag: String? = null,
    /** The first moment that counts, and the first one after it, in epoch milliseconds. */
    val from: Long? = null,
    val before: Long? = null,
) {
    private val words = SearchWords(text)

    val isActive: Boolean get() = !words.isEmpty || hashtag != null || from != null || before != null

    /** What to ask a platform's own search for; empty when there is nothing to search. */
    val searchText: String
        get() = (text.split(Regex("""\s+""")) + hashtag.orEmpty()).map { it.removePrefix("#") }.filter { it.isNotEmpty() }.joinToString(" ")

    fun fits(post: FeedPost): Boolean {
        val at = post.publishedAt
        // A post that does not say when it is from fits no time.
        if (from != null && (at == null || at < from)) return false
        if (before != null && (at == null || at >= before)) return false
        val tags = post.hashtags()
        if (hashtag != null && tags.none { Hashtags.key(it) == Hashtags.key(hashtag) }) return false
        return words.fit((listOfNotNull(post.text, post.author) + post.fields.values).joinToString("\n"), tags)
    }
}

/** The hashtags its platform gives a post, and those written into its text. */
fun FeedPost.hashtags(): List<String> =
    Hashtags.union(Hashtags.parse(fields["hashtags"]), Hashtags.inText(listOfNotNull(text, fields["text"]).joinToString("\n")))
