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

/** Alt text from a [VisionModel]. The posting path only ever sees [AltTextProvider]. */
class VisionAltTextProvider(private val model: VisionModel, private val prompt: String) : AltTextProvider {

    override suspend fun describe(image: ByteArray, mimeType: String): Result<String> =
        model.ask(prompt, image, mimeType).map { fitForMastodon(it) }

    companion object {
        /** Mastodon refuses a media description longer than this, failing the upload. */
        const val MASTODON_DESCRIPTION_LIMIT = 1500

        /**
         * Keeps a description within what Mastodon accepts, ending at the last
         * whole sentence that fits rather than mid-word.
         */
        fun fitForMastodon(text: String, limit: Int = MASTODON_DESCRIPTION_LIMIT): String {
            if (text.length <= limit) return text
            val head = text.take(limit)
            val sentenceEnd = Regex("""[.!?…](?=\s|$)""").findAll(head).lastOrNull()?.range?.last
            if (sentenceEnd != null && sentenceEnd > limit / 2) return head.take(sentenceEnd + 1).trim()
            val wordEnd = head.lastIndexOf(' ').takeIf { it > limit / 2 } ?: (limit - 1)
            return head.take(wordEnd).trimEnd() + "…"
        }
    }
}
