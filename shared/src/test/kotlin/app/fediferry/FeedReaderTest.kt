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

import app.fediferry.api.PostSettings
import app.fediferry.data.model.ContentSource
import app.fediferry.feed.FeedImage
import app.fediferry.feed.FeedPage
import app.fediferry.feed.FeedException
import app.fediferry.feed.FeedPost
import app.fediferry.feed.FeedQuery
import app.fediferry.feed.FeedReader
import app.fediferry.feed.FeedReader.Followed
import app.fediferry.feed.FeedSort
import app.fediferry.feed.SourceFeed
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedReaderTest {

    private fun post(id: String, picture: Boolean = true) =
        FeedPost("https://x.example/$id", id, null, if (picture) listOf(FeedImage("https://x.example/$id.png")) else emptyList(), emptyMap())

    /** A feed of fixed pages; the cursor is the next page's number. */
    private inner class Fake(private vararg val pages: List<FeedPost>?) : SourceFeed {
        var asked = 0
        override val source = ContentSource.LEMMY
        override fun handleOf(input: String) = input
        override suspend fun find(handle: String) = Result.success(handle)
        override suspend fun page(handle: String, sort: FeedSort, cursor: String?): Result<FeedPage> {
            asked++
            val at = cursor?.toInt() ?: 0
            val posts = pages[at] ?: return Result.failure(IllegalStateException("down"))
            return Result.success(FeedPage(posts, "${at + 1}".takeIf { at + 1 < pages.size }))
        }
    }

    private fun reader(vararg feeds: Fake) = FeedReader(feeds.mapIndexed { i, f -> Followed("$i", "h$i", f) }, FeedSort.HOT)
    private fun FeedReader.Batch.texts() = entries.map { it.post.text }

    @Test
    fun `feeds take turns and the longer one goes on`() = runTest {
        val reader = reader(Fake(listOf(post("a1"), post("a2"), post("a3")), listOf(post("a4"))), Fake(listOf(post("b1"))))

        val first = reader.next()
        assertEquals(listOf("a1", "b1", "a2", "a3"), first.texts())
        assertEquals(listOf("0", "1", "0", "0"), first.entries.map { it.followedId })
        assertFalse(first.done)
        val second = reader.next()
        assertEquals(listOf("a4"), second.texts())
        assertTrue(second.done)
    }

    @Test
    fun `a post is shown once, with a picture only`() = runTest {
        val reader = reader(Fake(listOf(post("pinned"), post("text", picture = false), post("a")), listOf(post("pinned"), post("b"))), Fake(listOf(post("a"))))

        assertEquals(listOf("pinned", "a"), reader.next().texts())
        assertEquals(listOf("b"), reader.next().texts())
    }

    @Test
    fun `a feed that fails does not take the others with it`() = runTest {
        val broken = Fake(null)
        val reader = reader(broken, Fake(listOf(post("b1")), listOf(post("b2"))))

        val first = reader.next()
        assertEquals(listOf("b1"), first.texts())
        assertEquals(setOf("0"), first.failed.keys)
        assertEquals(emptySet<String>(), reader.next().failed.keys)
        assertEquals(1, broken.asked)
    }

    @Test
    fun `pages without pictures are passed over, but not forever`() = runTest {
        val text = listOf(post("t", picture = false))
        assertEquals(listOf("a"), reader(Fake(text, text, listOf(post("a")))).next().texts())

        val endless = Fake(*Array(50) { text })
        val batch = reader(endless).next()
        assertTrue(batch.entries.isEmpty() && batch.done)
        assertEquals(3, endless.asked)
    }

    private fun dated(id: String, at: Long) = post(id).copy(publishedAt = at)
    private fun reader(query: FeedQuery, vararg feeds: SourceFeed) = FeedReader(feeds.mapIndexed { i, f -> Followed("$i", "h$i", f) }, FeedSort.NEW, query)

    @Test
    fun `only what fits is kept, and the search goes on behind it`() = runTest {
        val feed = Fake(listOf(post("dog")), listOf(post("bird")), listOf(post("Käfer"), post("cat")))
        assertEquals(listOf("Käfer"), reader(FeedQuery(text = "kaf"), feed).next().texts())
        assertEquals(3, feed.asked)
    }

    @Test
    fun `a rare word is looked for a part at a time`() = runTest {
        val pages = Array(8) { listOf(dated("p$it", 1000L - it)) }
        val feed = Fake(*pages)
        val reader = reader(FeedQuery(text = "p7"), feed)

        val first = reader.next()
        assertTrue(first.paused && !first.done && first.entries.isEmpty())
        assertEquals(996L, first.readBackTo)
        assertEquals(5, feed.asked)
        val second = reader.next()
        assertEquals(listOf("p7"), second.texts())
        assertTrue(second.done && !second.paused)
    }

    @Test
    fun `a time ends where older posts begin, not at a pinned one`() = runTest {
        val feed = Fake(listOf(dated("pinned", 1), dated("new", 90)), listOf(dated("in", 50), dated("edge", 40)), listOf(dated("old", 39)), listOf(dated("older", 30)))
        val reader = reader(FeedQuery(from = 40, before = 90), feed)

        assertEquals(listOf("in", "edge"), reader.next().texts())
        assertTrue(reader.next().done)
        assertEquals(3, feed.asked)
        // Nobody knows when it is from.
        assertFalse(FeedQuery(from = 40).fits(post("undated")))
    }

    @Test
    fun `hashtags come from the platform and from the text`() {
        val post = post("Look #Cats page#no").copy(fields = mapOf("hashtags" to "#Meme #Friday"))
        assertTrue(FeedQuery(hashtag = "#cats").fits(post))
        assertTrue(FeedQuery(text = "look #fri").fits(post))
        assertFalse(FeedQuery(text = "#look").fits(post))
        assertFalse(FeedQuery(hashtag = "#no").fits(post))
        assertFalse(FeedQuery(text = " # ").isActive)
        assertEquals("büro cats Meme", FeedQuery(text = "büro  #cats", hashtag = "#Meme").searchText)
    }

    @Test
    fun `a platform's search is used, unless it is kept to members`() = runTest {
        var refuse = false
        val asked = mutableListOf<String>()
        val feed = object : SourceFeed by Fake(listOf(post("cat on page"), post("dog"))) {
            override suspend fun search(handle: String, text: String, sort: FeedSort, cursor: String?): Result<FeedPage> {
                asked += text
                return if (refuse) Result.failure(FeedException(FeedException.Reason.REFUSED, "members")) else Result.success(FeedPage(listOf(post("cat found")), null))
            }
        }
        assertEquals(listOf("cat found"), reader(FeedQuery(text = "cat"), feed).next().texts())
        refuse = true
        val batch = reader(FeedQuery(text = "cat"), feed).next()
        assertEquals(listOf("cat on page"), batch.texts())
        assertTrue(batch.failed.isEmpty())
        assertEquals(listOf("cat", "cat"), asked)
        // Without words there is nothing to search for.
        assertEquals(listOf("cat on page", "dog"), reader(FeedQuery(), feed).next().texts())
        assertEquals(2, asked.size)
    }

    @Test
    fun `a source from a newer version does not make a channel's settings unreadable`() {
        val json = Json { ignoreUnknownKeys = true }
        val read = json.decodeFromString<PostSettings>("""{"excludedSources":["REDDIT","FROM_THE_FUTURE"]}""")
        assertEquals(setOf(ContentSource.REDDIT), read.excludedSources)
        assertTrue("\"excludedSources\":[\"REDDIT\"]" in json.encodeToString(PostSettings.serializer(), read))
    }
}
