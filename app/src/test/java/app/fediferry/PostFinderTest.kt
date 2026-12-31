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
package app.fediferry

import app.fediferry.api.ChannelDto
import app.fediferry.api.MediaAssetDto
import app.fediferry.api.PostDto
import app.fediferry.api.PostMediaDto
import app.fediferry.api.ReviewFolderDto
import app.fediferry.find.Choice
import app.fediferry.find.Facet
import app.fediferry.find.PostFinder
import app.fediferry.find.PostQuery
import app.fediferry.review.ReviewState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PostFinderTest {

    private fun post(id: String, body: String = "{tags}", tags: List<String> = emptyList(), channel: String? = "c1", alt: String? = "alt", folder: String? = null, labels: List<String> = emptyList(), origin: String? = null) =
        PostDto(
            id = id, stage = "DRAFT", version = 1, channelId = channel, body = body, hashtags = tags, origin = origin, reviewFolderId = folder, labels = labels,
            media = listOf(PostMediaDto(0, MediaAssetDto(id, "s", "image/png", bytes = 1), altText = alt)), createdAt = 0, updatedAt = 0,
        )

    private val channels = listOf(ChannelDto("c1", "Memes"), ChannelDto("c2", "Bilder"))
    private val folders = listOf(ReviewFolderDto("f", "Weihnachten"))
    private val finder = PostFinder(channels, folders)
    private val posts = listOf(
        post("a", "Ein Café in Köln\n{tags}", listOf("#Kaffee", "#Meme")),
        post("b", tags = listOf("#meme"), channel = "c2", alt = "Eine Katze schläft", origin = "REDDIT"),
        post("c", "kaffeefahrt #Unterwegs", channel = null, alt = null, folder = "f", labels = listOf("Bald")),
    )

    private fun find(query: PostQuery) = finder.find(posts, query).map { it.id }
    private fun find(text: String) = find(PostQuery(text))

    @Test
    fun `text is found wherever it is, without case or accents`() {
        assertEquals(listOf("a"), find("cafe KOLN"))
        assertEquals("picture description", listOf("b"), find("katze"))
        assertEquals("channel", listOf("b"), find("bilder"))
        assertEquals("folder", listOf("c"), find("weihn"))
        assertEquals("label", listOf("c"), find("bald"))
        assertEquals("source", listOf("b"), find("reddit"))
        assertTrue("every word has to fit", find("cafe katze").isEmpty())
        assertEquals(listOf("a", "b", "c"), find("  "))
    }

    @Test
    fun `a hash finds only hashtags, also those written in the text`() {
        assertEquals(listOf("a", "c"), find("kaffee"))
        assertEquals(listOf("a"), find("#kaffee"))
        assertEquals(listOf("c"), find("#unter"))
        assertEquals("not typed on yet", 3, find("#").size)
    }

    @Test
    fun `filters add up, and the order can be turned round`() {
        assertEquals(listOf("a", "b"), find(PostQuery().pick(Facet.HASHTAG, "meme")))
        assertEquals(listOf("b"), find(PostQuery().pick(Facet.HASHTAG, "meme").pick(Facet.CHANNEL, "c2")))
        assertEquals(listOf("c"), find(PostQuery().pick(Facet.CHANNEL, PostFinder.NONE)))
        assertEquals(listOf("c"), find(PostQuery(withoutAltText = true)))
        assertEquals(listOf("c", "b", "a"), find(PostQuery(oldestFirst = true)))
    }

    @Test
    fun `only what leads somewhere is offered, with how far`() {
        assertEquals(Choice("meme", "#Meme", 2), finder.choices(posts, PostQuery(), Facet.HASHTAG).first())
        assertEquals(listOf(Choice("c2", "Bilder", 1), Choice("c1", "Memes", 1), Choice("", null, 1)), finder.choices(posts, PostQuery(), Facet.CHANNEL))
        val onBilder = PostQuery().pick(Facet.CHANNEL, "c2")
        assertEquals(listOf("meme"), finder.choices(posts, onBilder, Facet.HASHTAG).map { it.value })
        assertEquals("the other channels stay on offer", 3, finder.choices(posts, onBilder, Facet.CHANNEL).size)
        assertTrue("one channel is no choice", finder.choices(posts.take(1), PostQuery(), Facet.CHANNEL).isEmpty())
        assertTrue("no labels at all", finder.choices(posts.take(2), PostQuery(), Facet.LABEL).isEmpty())
        assertEquals("a picked one can be taken back", listOf(Choice("c2", "Bilder", 0)), finder.choices(posts, onBilder.copy(text = "cafe"), Facet.CHANNEL).filter { it.value == "c2" })
    }

    @Test
    fun `review looks into the folders only while searching, and inside one only there`() {
        val top = ReviewState(posts, folders, channels = channels)
        assertEquals(listOf("a", "b"), top.shown.map { it.id })
        assertEquals(listOf("c"), top.copy(query = PostQuery("kaffeefahrt")).shown.map { it.id })
        assertEquals("order alone is no search", listOf("b", "a"), top.copy(query = PostQuery(oldestFirst = true)).shown.map { it.id })
        val inside = top.copy(folderId = "f")
        assertEquals(listOf("c"), inside.shown.map { it.id })
        assertTrue(inside.copy(query = PostQuery("cafe")).shown.isEmpty())
    }
}
