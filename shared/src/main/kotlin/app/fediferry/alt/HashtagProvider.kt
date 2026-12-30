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
package app.fediferry.alt

import app.fediferry.data.model.Hashtags

/**
 * Suggests hashtags for a picture. Like [AltTextProvider], implementations
 * never throw, and nothing outside them may name a concrete vendor.
 */
interface HashtagProvider {
    /** Hashtags for [image]; of [known], the user's own, the fitting ones are preferred. */
    suspend fun suggest(image: ByteArray, mimeType: String, known: List<String>): Result<List<String>>
}

/** Hashtags from a [VisionModel]. Only asked when the user presses the button: the picture leaves the phone. */
class VisionHashtagProvider(private val model: VisionModel) : HashtagProvider {

    override suspend fun suggest(image: ByteArray, mimeType: String, known: List<String>): Result<List<String>> =
        model.ask(prompt(known), image, mimeType).mapCatching { reply ->
            parse(reply, known).ifEmpty { error("the model's answer held no hashtags") }
        }

    companion object {
        const val MAX = 8

        /** The list is for the model's orientation; hundreds would only cost tokens. */
        private const val MAX_KNOWN = 200
        private const val MAX_LENGTH = 50

        fun prompt(known: List<String>): String = buildString {
            append("Suggest up to $MAX hashtags for a Mastodon post with this picture: what it shows, what it is about, its mood. ")
            append("Choose ones people really follow, not whole sentences. Capitalise each word inside a hashtag. ")
            append("Do not name or guess who a person in the picture is. ")
            if (known.isNotEmpty()) {
                append("Prefer those of the author's own hashtags that fit, spelled exactly alike, and write new ones in the same language: ")
                append(known.take(MAX_KNOWN).joinToString(" "))
                append(". ")
            }
            append("Reply with the hashtags only, each starting with #, separated by spaces.")
        }

        /** The hashtags in a model's [reply], spelled as in [known] where they are the same. */
        fun parse(reply: String, known: List<String> = emptyList()): List<String> {
            val tags = Hashtags.inText(reply).ifEmpty {
                // Some leave the # out. A list of single words is still one; a sentence is not.
                val items = reply.split(',', '\n').map { it.trim().trimStart('-', '*', '•').trim() }.filter { it.isNotEmpty() }
                if (items.any { ' ' in it }) emptyList() else items.mapNotNull(Hashtags::normalize)
            }
            return tags.filter { it.length <= MAX_LENGTH }
                .map { tag -> known.firstOrNull { it.equals(tag, ignoreCase = true) } ?: tag }
                .distinctBy(Hashtags::key)
                .take(MAX)
        }
    }
}
