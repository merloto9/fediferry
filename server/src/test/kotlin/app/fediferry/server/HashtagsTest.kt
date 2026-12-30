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
package app.fediferry.server

import app.fediferry.api.ActiveHashtagDto
import app.fediferry.api.ApiErrorBody
import app.fediferry.api.ChannelDto
import app.fediferry.api.ChannelInput
import app.fediferry.api.HashtagSuggestionRequest
import app.fediferry.api.ImportAccountRequest
import app.fediferry.channel.ChannelAccess
import app.fediferry.channel.ChannelHashtags
import app.fediferry.mastodon.MastodonAccounts
import app.fediferry.mastodon.MastodonException
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files

class HashtagsTest {

    private val dir: File = Files.createTempDirectory("fediferry-hashtags").toFile()
    private val storage = Storage.open(File(dir, "fediferry.db"))
    private val asked = mutableListOf<String>()
    private var failing = false

    private val reader = object : ChannelHashtags {
        override suspend fun active(access: ChannelAccess, tags: List<String>) = answer("active ${access.instance} ${access.token} $tags")
        override suspend fun search(access: ChannelAccess, query: String) = answer("search $query")
        private fun answer(what: String): List<ActiveHashtagDto> {
            asked += what
            if (failing) throw MastodonException("mastodon.unreachable")
            return listOf(ActiveHashtagDto("#Cats", 12, 9))
        }
    }

    private val mastodon = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("ok")
            .body("""{"id":"77","acct":"memes","display_name":"Memes"}""".toResponseBody()).build()
    }.build()

    private val services = Services(
        storage, dir, version = "test", resolvers = emptyList(), fetcher = { Result.failure(IllegalStateException()) },
        mastodon = MastodonAccounts(mastodon), hashtagReader = { reader },
    )

    @After fun cleanUp() {
        storage.close()
        dir.deleteRecursively()
    }

    private fun test(block: suspend (HttpClient, String) -> Unit) = testApplication {
        application { fediferry(services) }
        block(createClient { install(ContentNegotiation) { json() } }, services.projects.create("Memes").token)
    }

    private suspend fun HttpClient.hashtags(token: String, channel: String, vararg query: Pair<String, String>): HttpResponse =
        get("/api/v1/channels/${channel.encodeURLPathPart()}/hashtags") { bearerAuth(token); query.forEach { (k, v) -> parameter(k, v) } }

    private suspend fun HttpClient.connected(token: String): ChannelDto = post("/api/v1/channels/mastodon/import") {
        bearerAuth(token); contentType(ContentType.Application.Json); setBody(ImportAccountRequest("m.social", "secret", null))
    }.body()

    @Test
    fun `the channel's instance is asked, for what is active or for a word`() = test { client, token ->
        val channel = client.connected(token).id
        assertEquals(listOf(ActiveHashtagDto("#Cats", 12, 9)), client.hashtags(token, channel, "tags" to "#Cats,#Büro").body<List<ActiveHashtagDto>>())
        client.hashtags(token, channel, "q" to "ca")
        assertEquals(listOf("active m.social secret [#Cats, #Büro]", "search ca"), asked)
    }

    @Test
    fun `no account, no instance, no such channel are told apart`() = test { client, token ->
        val empty = client.post("/api/v1/channels") {
            bearerAuth(token); contentType(ContentType.Application.Json); setBody(ChannelInput("Empty"))
        }.body<ChannelDto>().id
        assertEquals("channel.no_account", client.hashtags(token, empty).body<ApiErrorBody>().code)

        val channel = client.connected(token).id
        failing = true
        val response = client.hashtags(token, channel)
        assertEquals(HttpStatusCode.BadGateway, response.status)
        assertEquals("hashtags.unreachable", response.body<ApiErrorBody>().code)

        val other = services.projects.create("Other").token
        assertEquals(HttpStatusCode.NotFound, client.hashtags(other, channel).status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/channels/${channel.encodeURLPathPart()}/hashtags").status)
    }

    @Test
    fun `suggestions for a picture that is not there are refused`() = test { client, token ->
        val response = client.post("/api/v1/posts/none/media/0/hashtag-suggestion") {
            bearerAuth(token); contentType(ContentType.Application.Json); setBody(HashtagSuggestionRequest(known = listOf("#Cats")))
        }
        assertEquals(HttpStatusCode.NotFound, response.status)
    }
}
