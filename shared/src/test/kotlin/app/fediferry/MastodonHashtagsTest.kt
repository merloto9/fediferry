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

import app.fediferry.api.ActiveHashtagDto
import app.fediferry.channel.ChannelAccess
import app.fediferry.mastodon.MastodonException
import app.fediferry.mastodon.MastodonHashtags
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class MastodonHashtagsTest {

    private val asked = CopyOnWriteArrayList<Request>()
    private var status: (Request) -> Int = { 200 }

    private fun tag(name: String, vararg days: Pair<Int, Int>) =
        days.joinToString(",", """{"name":"$name","history":[""", "]}") { """{"day":"1","uses":"${it.first}","accounts":"${it.second}"}""" }

    private val reader = MastodonHashtags(
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            asked += request
            val path = request.url.encodedPath
            val body = when {
                path == "/api/v1/trends/tags" -> "[${tag("news", 50 to 40, 30 to 20)},${tag("bot", 900 to 1)}]"
                path == "/api/v2/search" -> """{"accounts":[],"hashtags":[${tag("kaffee", 3 to 2)},${tag("Katzen", 9 to 8)}]}"""
                path.endsWith("/unused") -> tag("unused", 0 to 0)
                else -> tag(request.url.pathSegments.last(), 10 to 9)
            }
            val code = status(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("x").body((if (code == 200) body else "{}").toResponseBody()).build()
        }.build(),
    )
    private val access = ChannelAccess("https://m.social/", "secret", "77")

    @Test
    fun `trends and the user's own, by people, without ones nobody uses`() = runBlocking {
        val found = reader.active(access, listOf("#Büro", "#unused", "#büro"))
        assertEquals(listOf(ActiveHashtagDto("#news", 80, 60), ActiveHashtagDto("#Büro", 10, 9), ActiveHashtagDto("#bot", 900, 1)), found)
        assertEquals(3, asked.size)
        asked.forEach { assertNull("asked without the account", it.header("Authorization")) }
    }

    @Test
    fun `a hashtag the instance does not know is left out, nothing at all is a failure`() = runBlocking {
        status = { if (it.url.encodedPath.endsWith("/gone")) 404 else 200 }
        assertEquals(listOf("#news", "#here", "#bot"), reader.active(access, listOf("#gone", "#here")).map { it.tag })
        status = { 500 }
        try {
            reader.active(access, listOf("#here"))
            fail()
        } catch (e: MastodonException) {
            assertEquals(500, e.code)
        }
    }

    @Test
    fun `an instance that only talks to its members is asked again with the token`() = runBlocking {
        status = { if (it.header("Authorization") == "Bearer secret") 200 else 401 }
        assertEquals(listOf("#Katzen", "#kaffee"), reader.search(access, "ka & co").map { it.tag })
        assertEquals("ka & co", asked.last().url.queryParameter("q"))
        assertEquals("hashtags", asked.last().url.queryParameter("type"))
        assertEquals(2, asked.size)
    }

    @Test
    fun `at most twenty hashtags are asked about`() = runBlocking {
        reader.active(access, List(90) { "#t$it" })
        assertTrue(asked.size == 21)
    }
}
