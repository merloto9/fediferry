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

import app.fediferry.api.InteractionsAccess
import app.fediferry.channel.ChannelAccess
import app.fediferry.insights.ReadingCache
import app.fediferry.mastodon.MastodonInsights
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList

/** Reading an account again and again: nothing missing, nothing twice, and little of it fetched. */
class IncrementalInsightsTest {

    private val now = Instant.parse("2026-11-26T12:00:00Z").toEpochMilli()
    private val hour = 3_600_000L
    private val dir: File = Files.createTempDirectory("fediferry-readings").toFile()

    /** Ids grow with time, as Mastodon's do: the id is the hour. */
    private val posts = Collections.synchronizedSet(sortedSetOf<Int>())
    private val notifications = Collections.synchronizedSet(sortedSetOf<Int>())
    private var favourites = 1
    private var notificationsStatus = 200
    private var failAfter = Int.MAX_VALUE
    // Counted while other requests, side by side, still add to it.
    private val asked = CopyOnWriteArrayList<HttpUrl>()

    private fun at(id: Int) = Instant.ofEpochMilli(now + (id - 10_000) * hour).toString()
    private fun since(hours: Int) = now - hours * hour

    private fun page(all: Set<Int>, url: HttpUrl): List<Int> {
        val max = url.queryParameter("max_id")?.toInt() ?: Int.MAX_VALUE
        val min = url.queryParameter("since_id")?.toInt() ?: 0
        return synchronized(all) { all.toList() }.filter { it < max && it > min }.sortedDescending().take(url.queryParameter("limit")!!.toInt())
    }

    private val instance = Interceptor { chain ->
        val url = chain.request().url
        asked += url
        val (code, body) = when (url.encodedPath) {
            "/api/v1/accounts/verify_credentials" -> 200 to """{"id":"77","followers_count":5}"""
            "/api/v1/accounts/77/statuses" -> 200 to page(posts, url).joinToString(",", "[", "]") {
                """{"id":"$it","created_at":"${at(it)}","favourites_count":$favourites}"""
            }
            else -> (if (asked.count { it.encodedPath.endsWith("notifications") } > failAfter) 500 else notificationsStatus) to
                page(notifications, url).joinToString(",", "[", "]") {
                    """{"id":"$it","type":"favourite","created_at":"${at(it)}","account":{"acct":"a$it"},"status":{"id":"1"}}"""
                }
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("x")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }

    private val reader = MastodonInsights(OkHttpClient.Builder().addInterceptor(instance).build())
    private val access = ChannelAccess("m.social", "t", "77")
    private val cache = ReadingCache(clock = { now })

    private fun read(hours: Int, from: ReadingCache = cache) = runBlocking {
        asked.clear()
        from.read("c", reader, access, since(hours)).toDto("c", since(hours), emptyList())
    }

    private fun calls(path: String) = asked.count { it.encodedPath.endsWith(path) }

    @After fun cleanUp() { dir.deleteRecursively() }

    @Test
    fun `only new interactions are fetched, and none is lost or doubled`() {
        notifications += 9_001..9_990
        assertEquals(990, read(1_000).interactions.size)
        assertEquals(13, calls("notifications"))

        notifications += 9_991..10_000
        val again = read(1_000)
        assertEquals((10_000 downTo 9_001).map { "a$it" }, again.interactions.map { it.account })
        assertEquals(1, calls("notifications"))
    }

    @Test
    fun `a longer period fetches only what lies further back, a shorter one is cut to size`() {
        notifications += 9_001..10_000
        assertEquals(101, read(100).interactions.size)
        assertEquals(1_000, read(1_000).interactions.size)
        assertEquals("one for what is new, the rest from the oldest known on", "9900", asked.last { it.encodedPath.endsWith("notifications") && it.queryParameter("since_id") == null && it.queryParameter("max_id")!!.toInt() >= 9_900 }.queryParameter("max_id"))
        assertEquals(101, read(100).interactions.size)
        assertEquals(1, calls("notifications"))
    }

    @Test
    fun `more than one reading takes is said, and the next goes on`() {
        notifications += 6_001..10_000
        val first = read(5_000)
        assertEquals(2_400, first.interactions.size)
        assertEquals(now - 2_399 * hour, first.interactionsSince)
        val second = read(5_000)
        assertEquals(4_000, second.interactions.distinct().size)
        assertEquals(4_000, second.interactions.size)
        assertEquals(null, second.interactionsSince)
    }

    @Test
    fun `an instance that gives up half way keeps what came, and says from when on`() {
        notifications += 9_001..10_000
        failAfter = 3
        val first = read(1_000)
        assertEquals(240, first.interactions.size)
        assertEquals(now - 239 * hour, first.interactionsSince)
        failAfter = Int.MAX_VALUE
        assertEquals(1_000, read(1_000).interactions.size)
    }

    @Test
    fun `interactions that cannot be read stay as they were, and it is said`() {
        notifications += 9_901..10_000
        read(1_000)
        notificationsStatus = 500
        val failed = read(1_000)
        assertEquals(100, failed.interactions.size)
        assertTrue(failed.partial)
        assertEquals(InteractionsAccess.OK, failed.interactionsAccess)
        notificationsStatus = 200
        assertFalse(read(1_000).partial)
    }

    @Test
    fun `posts are all read again with their counts, new ones added, deleted ones gone`() {
        posts += 9_801..9_990
        assertEquals(190, read(1_000).recent.size)
        posts += 9_991..10_000
        posts -= setOf(9_990, 9_950, 9_801)
        favourites = 7
        val again = read(1_000).recent
        assertEquals(((10_000 downTo 9_801) - setOf(9_990, 9_950, 9_801)).map { "$it" }, again.map { it.id })
        assertTrue(again.all { it.favourites == 7 })
    }

    @Test
    fun `a longer period after a shorter one finds the older posts`() {
        posts += 9_001..10_000
        assertEquals(101, read(100).recent.size)
        assertEquals(1_000, read(1_000).recent.size)
        assertEquals(101, read(100).recent.size)
    }

    @Test
    fun `readings last over a restart, another account starts over`() {
        val file = File(dir, "insights/readings.json")
        notifications += 9_001..10_000
        val before = ReadingCache(file) { now }
        read(1_000, before)
        runBlocking { before.settle("", setOf("c")) }

        assertEquals(1_000, read(1_000, ReadingCache(file) { now }).interactions.size)
        assertEquals(1, calls("notifications"))

        asked.clear()
        runBlocking { ReadingCache(file) { now }.read("c", reader, ChannelAccess("other.social", "t", "77"), since(1_000)) }
        assertEquals(13, calls("notifications"))
    }
}
