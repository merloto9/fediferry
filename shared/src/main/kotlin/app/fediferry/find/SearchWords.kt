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

import app.fediferry.data.model.Hashtags
import java.text.Normalizer

/** What was typed into a search field: every word has to be found, in any order, whatever its case and accents. */
class SearchWords(text: String) {

    // A lone # is somebody about to type a hashtag.
    private val words = plain(text).split(' ', '\n').filter { it.isNotBlank() && it != "#" }

    val isEmpty: Boolean get() = words.isEmpty()

    /** With a # only the [hashtags] are meant, from their beginning. */
    fun fit(text: String, hashtags: List<String>): Boolean {
        if (isEmpty) return true
        val body = plain(text)
        val tags = hashtags.map { plain(Hashtags.key(it)) }
        return words.all { word -> if (word.startsWith("#")) tags.any { it.startsWith(word.drop(1)) } else word in body }
    }

    private companion object {
        val MARKS = Regex("""\p{Mn}+""")

        /** Without case and accents: "cafe" finds "Café". */
        fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase()
    }
}
