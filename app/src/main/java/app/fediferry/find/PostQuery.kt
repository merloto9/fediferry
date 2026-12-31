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

import app.fediferry.api.ChannelDto
import app.fediferry.api.PostDto
import app.fediferry.api.ReviewFolderDto
import app.fediferry.data.model.ContentSource
import app.fediferry.data.model.Hashtags
import app.fediferry.template.TemplateEngine
import java.text.Normalizer

/** What Drafts and Review can be narrowed down by, besides the text. */
enum class Facet { CHANNEL, HASHTAG, LABEL, SOURCE }

/** One thing to narrow down to; [name] is null for posts that have none, and [count] how many would be left. */
data class Choice(val value: String, val name: String?, val count: Int)

/** What is being looked for: every part that is set has to fit. */
data class PostQuery(
    val text: String = "",
    /** By [Choice.value]; a facet that is missing takes everything. */
    val picks: Map<Facet, String> = emptyMap(),
    val withoutAltText: Boolean = false,
    /** Only the order, so it narrows nothing down. */
    val oldestFirst: Boolean = false,
) {
    val isActive: Boolean get() = text.isNotBlank() || picks.isNotEmpty() || withoutAltText

    fun pick(facet: Facet, value: String?) = copy(picks = if (value == null) picks - facet else picks + (facet to value))

    /** Everything again, in the same order. */
    fun cleared() = PostQuery(oldestFirst = oldestFirst)
}

/** Searches posts already on the phone, so it works offline and with every letter typed. */
class PostFinder(private val channels: List<ChannelDto>, private val folders: List<ReviewFolderDto> = emptyList()) {

    /** The [posts] that fit [query]; they come newest first. */
    fun find(posts: List<PostDto>, query: PostQuery): List<PostDto> {
        val words = words(query.text)
        val found = posts.filter { p ->
            query.picks.all { (facet, value) -> value in valuesOf(p, facet).keys } &&
                (!query.withoutAltText || lacksAltText(p)) &&
                (words.isEmpty() || hasAll(p, words))
        }
        return if (query.oldestFirst) found.asReversed() else found
    }

    /**
     * What [facet] can be set to with the rest of [query] as it is, most posts
     * first: nothing on offer leads to an empty screen. Empty where there is
     * nothing to choose between.
     */
    fun choices(posts: List<PostDto>, query: PostQuery, facet: Facet): List<Choice> {
        val names = mutableMapOf<String, String?>()
        val counts = mutableMapOf<String, Int>()
        find(posts, query.pick(facet, null)).forEach { p ->
            valuesOf(p, facet).forEach { (value, name) ->
                names.putIfAbsent(value, name)
                counts.merge(value, 1, Int::plus)
            }
        }
        val picked = query.picks[facet]
        // The one picked can always be seen, also when the text leaves nothing of it.
        if (picked != null && picked !in counts) {
            counts[picked] = 0
            names[picked] = posts.firstNotNullOfOrNull { valuesOf(it, facet)[picked] } ?: picked.ifEmpty { null }
        }
        if (picked == null && counts.keys.none { it != NONE }) return emptyList()
        // Every post on the same channel: picking it would change nothing.
        if (picked == null && facet in ONE_EACH && counts.size < 2) return emptyList()
        return counts.map { (value, count) -> Choice(value, names[value], count) }
            .sortedWith(compareBy<Choice> { it.name == null }.thenByDescending { it.count }.thenBy { it.name?.lowercase() })
            .take(MOST)
    }

    /** How many posts lack a picture description, with the rest of [query] as it is. */
    fun withoutAltText(posts: List<PostDto>, query: PostQuery): Int = find(posts, query.copy(withoutAltText = true)).size

    private fun valuesOf(post: PostDto, facet: Facet): Map<String, String?> = when (facet) {
        Facet.CHANNEL -> {
            val channel = channels.firstOrNull { it.id == post.channelId }
            mapOf((channel?.id ?: NONE) to channel?.label)
        }
        Facet.SOURCE -> {
            val source = ContentSource.fromName(post.origin)
            mapOf((source?.name ?: NONE) to source?.label)
        }
        Facet.HASHTAG -> hashtagsOf(post).associateBy(Hashtags::key)
        Facet.LABEL -> post.labels.associateBy { it.lowercase() }
    }

    private fun hasAll(post: PostDto, words: List<String>): Boolean {
        val tags = hashtagsOf(post).map { plain(Hashtags.key(it)) }
        val channel = channels.firstOrNull { it.id == post.channelId }
        val text = plain(
            (
                listOf(textOf(post), post.contentWarning, post.sourceUrl, channel?.name, channel?.label, ContentSource.fromName(post.origin)?.label) +
                    folders.firstOrNull { it.id == post.reviewFolderId }?.name +
                    post.media.map { it.altText } + post.sourceFields.values + post.labels + post.hashtags
                ).filterNotNull().joinToString("\n"),
        )
        // With a # only hashtags are meant, from their beginning.
        return words.all { word -> if (word.startsWith("#")) tags.any { it.startsWith(word.drop(1)) } else word in text }
    }

    companion object {
        /** [Choice.value] of posts without a channel or source. */
        const val NONE = ""
        private const val MOST = 40
        private val ONE_EACH = setOf(Facet.CHANNEL, Facet.SOURCE)
        private val MARKS = Regex("""\p{Mn}+""")

        /** The text as it would be posted. */
        fun textOf(post: PostDto): String = post.finalText ?: TemplateEngine.finish(post.body, post.hashtags)

        fun lacksAltText(post: PostDto): Boolean = post.media.any { it.altText.isNullOrBlank() }

        private fun hashtagsOf(post: PostDto) = Hashtags.union(post.hashtags, Hashtags.inText(textOf(post)))

        /** Without case and accents: "cafe" finds "Café". */
        private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

        // A lone # is somebody about to type a hashtag.
        private fun words(text: String) = plain(text).split(' ').filter { it.isNotBlank() && it != "#" }
    }
}
