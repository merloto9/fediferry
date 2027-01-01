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

import app.fediferry.data.model.ContentSource
import app.fediferry.feed.FeedException
import app.fediferry.feed.FeedSort
import app.fediferry.module.lemmy.LemmyFeed
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LemmyFeedTest {

    private val asked = mutableListOf<Request>()

    private fun feed(code: Int = 200, body: String) = LemmyFeed(
        OkHttpClient.Builder().addInterceptor { chain ->
            asked += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build(),
    )

    private fun post(extra: String, link: String = """"url":"https://l.example/pictrs/image/a.png","url_content_type":"image/png",""") =
        """{"post":{"name":"make it so",$link"ap_id":"https://home.example/post/7","published":"2026-12-31T17:39:46.289957Z"$extra},
           "creator":{"name":"join","actor_id":"https://home.example/u/join"},"community":{"name":"memes","nsfw":false},
           "image_details":{"width":512,"height":256}}"""

    private fun page(vararg posts: String) = """{"posts":[${posts.joinToString(",")}],"next_page":"Pabc"}"""

    @Test
    fun `a community is recognised however it is written`() {
        val feed = feed(body = "{}")
        assertEquals("memes@lemmy.world", feed.handleOf(" memes@lemmy.world "))
        assertEquals("memes@lemmy.world", feed.handleOf("!Memes@Lemmy.World"))
        assertEquals("memes@lemmy.world", feed.handleOf("https://lemmy.world/c/memes"))
        assertEquals("memes@lemmy.world", feed.handleOf("lemmy.world/c/memes/?sort=Hot"))
        // Seen from another server: its home is what counts.
        assertEquals("memes@lemmy.ml", feed.handleOf("https://lemmy.world/c/memes@lemmy.ml"))
    }

    @Test
    fun `what is no community is left to the other platforms`() {
        val feed = feed(body = "{}")
        listOf("", "@heuteshow", "heuteshow", "https://www.youtube.com/@heuteshow", "@name@mastodon.social", "https://www.reddit.com/r/memes", "memes@localhost", "me/mes@lemmy.world")
            .forEach { assertNull(it, feed.handleOf(it)) }
    }

    @Test
    fun `the home server is asked, in the order wanted and from the page wanted`() = runTest {
        val read = feed(body = page(post(""))).page("memes@home.example", FeedSort.TOP_WEEK, "Pxyz").getOrThrow()

        val url = asked.single().url
        assertEquals("https://home.example/api/v3/post/list", url.newBuilder().query(null).build().toString())
        assertEquals("memes", url.queryParameter("community_name"))
        assertEquals("TopWeek", url.queryParameter("sort"))
        assertEquals("Pxyz", url.queryParameter("page_cursor"))
        assertEquals("Pabc", read.next)
    }

    @Test
    fun `words are searched in the community, page by page`() = runTest {
        val read = feed(body = page(post(""))).search("memes@home.example", "cat tree", FeedSort.NEW, "3").getOrThrow()

        val url = asked.single().url
        assertEquals("https://home.example/api/v3/search", url.newBuilder().query(null).build().toString())
        assertEquals(listOf("cat tree", "memes", "Posts", "New", "3"), listOf("q", "community_name", "type_", "sort", "page").map(url::queryParameter))
        assertEquals("make it so", read.posts.single().text)
        assertEquals("4", read.next)
        assertNull(feed(body = page()).search("memes@home.example", "cat", FeedSort.NEW).getOrThrow().next)
    }

    @Test
    fun `a post brings its picture, its own address and its fields`() = runTest {
        val post = feed(body = page(post(""","alt_text":"Picard","body":"Engage","thumbnail_url":"https://l.example/t.png"""")))
            .page("memes@home.example", FeedSort.HOT).getOrThrow().posts.single()

        assertEquals("https://home.example/post/7", post.permalink)
        assertEquals("https://l.example/pictrs/image/a.png", post.images.single().url)
        assertEquals("https://l.example/t.png", post.images.single().preview)
        assertEquals(2f, post.images.single().aspect)
        assertEquals(
            mapOf("title" to "make it so", "text" to "Engage", "community" to "memes", "author" to "join@home.example", "alt" to "Picard"),
            post.fields,
        )
        assertTrue(ContentSource.LEMMY.fieldNames.containsAll(post.fields.keys))
    }

    @Test
    fun `links that are no picture have none`() = runTest {
        val posts = feed(
            body = page(
                post("", link = """"url":"https://news.example/story","url_content_type":"text/html","""),
                post("", link = """"url":"https://l.example/a.mp4","url_content_type":"video/mp4","""),
                post("", link = """"url":"http://l.example/a.png","""),
                post("", link = ""),
                post("", link = """"url":"https://l.example/a.JPG?x=1","""),
            ),
        ).page("memes@home.example", FeedSort.HOT).getOrThrow().posts

        assertEquals(listOf(0, 0, 0, 0, 1), posts.map { it.images.size })
        assertEquals("image/jpeg", posts.last().images.single().mime)
    }

    @Test
    fun `an AVIF is asked for as JPEG where Lemmy keeps it, and left out elsewhere`() = runTest {
        val posts = feed(
            body = page(
                post("", link = """"url":"https://l.example/pictrs/image/a.avif","url_content_type":"image/avif","""),
                post("", link = """"url":"https://other.example/a.avif","url_content_type":"image/avif","""),
            ),
        ).page("memes@home.example", FeedSort.HOT).getOrThrow().posts

        val image = posts.first().images.single()
        assertEquals("https://l.example/pictrs/image/a.avif?format=jpg", image.url)
        assertEquals("https://l.example/pictrs/image/a.avif?format=jpg", image.preview)
        assertEquals("image/jpeg", image.type)
        assertTrue(posts.last().images.isEmpty())
    }

    @Test
    fun `sensitive posts are marked and removed ones left out`() = runTest {
        val posts = feed(body = page(post(""","nsfw":true"""), post(""","removed":true"""), post(""","deleted":true""")))
            .page("memes@home.example", FeedSort.HOT).getOrThrow().posts

        assertTrue(posts.single().sensitive)
    }

    @Test
    fun `a missing community and a server that is no Lemmy are told apart`() = runTest {
        suspend fun reason(code: Int, body: String) =
            (feed(code, body).find("memes@home.example").exceptionOrNull() as FeedException).reason

        assertEquals(FeedException.Reason.NOT_FOUND, reason(404, """{"error":"couldnt_find_community"}"""))
        assertEquals(FeedException.Reason.NOT_FOUND, reason(404, """{"error":"unknown","message":"Record not found"}"""))
        assertEquals(FeedException.Reason.NOT_SUPPORTED, reason(404, "<p>Oops</p>"))
        assertEquals(FeedException.Reason.NOT_SUPPORTED, reason(200, "<html>"))
        assertEquals(FeedException.Reason.REFUSED, reason(429, "{}"))
        assertEquals(FeedException.Reason.UNREADABLE, reason(200, "{}"))
    }

    @Test
    fun `a community is found by its title`() = runTest {
        assertEquals("Memes", feed(body = """{"community_view":{"community":{"name":"memes","title":"Memes"}}}""").find("memes@home.example").getOrThrow())
    }
}
