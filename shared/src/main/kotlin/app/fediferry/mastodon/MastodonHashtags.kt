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
package app.fediferry.mastodon

import app.fediferry.api.ActiveHashtagDto
import app.fediferry.channel.ChannelAccess
import app.fediferry.channel.ChannelHashtags
import app.fediferry.data.model.Hashtags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Hashtags as a Mastodon instance sees them, over about the past week. All
 * three calls are public since Mastodon 4.0, so they go out without the
 * account's token: it lacks the read:search scope, and the instance need not
 * learn who looks for what. Only one that keeps its public data to its members
 * is asked again with it.
 */
class MastodonHashtags(private val http: OkHttpClient) : ChannelHashtags {

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class TagDay(val uses: String = "0", val accounts: String = "0")

    @Serializable
    private data class Tag(val name: String, val history: List<TagDay> = emptyList())

    @Serializable
    private data class Found(val hashtags: List<Tag> = emptyList())

    override suspend fun active(access: ChannelAccess, tags: List<String>): List<ActiveHashtagDto> = coroutineScope {
        val gate = Semaphore(PARALLEL)
        val trends = async { attempt { get<List<Tag>>(access, listOf("api", "v1", "trends", "tags"), "limit" to "$MAX_TRENDS") } }
        val asked = tags.distinctBy(Hashtags::key).take(ChannelHashtags.MAX_TAGS).map { tag ->
            async { gate.withPermit { attempt { get<Tag>(access, listOf("api", "v1", "tags", tag.removePrefix("#"))) }.map(::listOf) } }
        }
        val results = listOf(trends.await()) + asked.awaitAll()
        // One hashtag nobody ever used is a 404; only when nothing came back is something wrong.
        if (results.all { it.isFailure }) throw results.first().exceptionOrNull()!!
        ranked(results.flatMap { it.getOrDefault(emptyList()) }).filter { it.uses > 0 }
    }

    override suspend fun search(access: ChannelAccess, query: String): List<ActiveHashtagDto> =
        ranked(get<Found>(access, listOf("api", "v2", "search"), "q" to query, "type" to "hashtags", "limit" to "$MAX_FOUND").hashtags)

    private fun ranked(tags: List<Tag>): List<ActiveHashtagDto> = tags
        .mapNotNull { tag ->
            val name = Hashtags.normalize(tag.name) ?: return@mapNotNull null
            ActiveHashtagDto(name, tag.history.sumOf { it.uses.toIntOrNull() ?: 0 }, tag.history.sumOf { it.accounts.toIntOrNull() ?: 0 })
        }
        .distinctBy { Hashtags.key(it.tag) }
        // By people, not by posts: one busy bot does not make a hashtag alive.
        .sortedWith(compareByDescending<ActiveHashtagDto> { it.accounts }.thenByDescending { it.uses })

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> =
        try { Result.success(block()) } catch (e: MastodonException) { Result.failure(e) }

    private suspend inline fun <reified T> get(access: ChannelAccess, path: List<String>, vararg query: Pair<String, String>): T {
        val url = HttpUrl.Builder().scheme("https").host(MastodonAccounts.normaliseInstance(access.instance))
            .apply { path.forEach { addPathSegment(it) }; query.forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()
        val body = try {
            fetch(url, null)
        } catch (e: MastodonException) {
            if (e.code != 401 && e.code != 403) throw e
            fetch(url, access.token)
        }
        return try {
            json.decodeFromString<T>(body)
        } catch (e: Exception) {
            throw MastodonException("mastodon.unreadable", cause = e)
        }
    }

    private suspend fun fetch(url: HttpUrl, token: String?): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).apply { if (token != null) header("Authorization", "Bearer $token") }.build()
        try {
            http.newCall(request).execute().use {
                if (!it.isSuccessful) throw MastodonException("mastodon.http_${it.code}", it.code, retryable = it.code == 429 || it.code >= 500)
                it.body.string()
            }
        } catch (e: IOException) {
            throw MastodonException("mastodon.unreachable", retryable = true, cause = e)
        }
    }

    private companion object {
        const val PARALLEL = 4
        /** The most Mastodon gives. */
        const val MAX_TRENDS = 20
        const val MAX_FOUND = 20
    }
}
