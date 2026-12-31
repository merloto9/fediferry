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

import app.fediferry.api.InteractionDto
import app.fediferry.api.InteractionKind
import app.fediferry.api.InteractionsAccess
import app.fediferry.api.PostStatsDto
import app.fediferry.channel.AccountCounts
import app.fediferry.channel.ChannelAccess
import app.fediferry.channel.ChannelInsights
import app.fediferry.channel.ChannelReading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Instant

/**
 * Analyze's numbers from a Mastodon account: the counts from
 * `verify_credentials`, the account's own posts with their favourites,
 * boosts, replies and quotes, and its notifications for who did what when.
 *
 * Mastodon reports no reach or views, and no history of the follower count;
 * FediFerry keeps that itself (one count a day). Notifications need the
 * read:notifications scope, which accounts connected before 0.24 lack: they
 * come back as [InteractionsAccess.RECONNECT], never as a failure.
 */
class MastodonInsights(private val http: OkHttpClient) : ChannelInsights {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun counts(access: ChannelAccess): AccountCounts {
        val me = get<AccountWithCounts>(access, "api/v1/accounts/verify_credentials")
        return AccountCounts(me.followersCount, me.followingCount, me.statusesCount)
    }

    override suspend fun read(access: ChannelAccess, since: Long, known: ChannelReading?): ChannelReading = coroutineScope {
        val counts = async { counts(access) }
        // The rest only adds to the counts: a part that fails keeps what was known.
        val posts = async { attempt { posts(access, since, known?.recent.orEmpty()) } }
        val interactions = async { attempt { interactions(access, since, known) } }

        val p = posts.await()
        val i = interactions.await()
        val refused = (i.exceptionOrNull() as? MastodonException)?.code == 403
        val old = known?.takeIf { it.interactionsAccess == InteractionsAccess.OK }
        val read = i.getOrNull() ?: when {
            refused || old == null -> Interactions(emptyList(), since, null, null)
            else -> Interactions(old.interactions, old.interactionsSince, old.newestInteraction, old.oldestInteraction)
        }
        ChannelReading(
            counts = counts.await(),
            recent = p.getOrNull()?.list ?: known?.recent.orEmpty(),
            interactions = read.list,
            interactionsAccess = if (refused) InteractionsAccess.RECONNECT else InteractionsAccess.OK,
            postsSince = p.getOrNull()?.since ?: known?.postsSince ?: since,
            interactionsSince = read.since,
            newestInteraction = read.newest,
            oldestInteraction = read.oldest,
            partial = p.isFailure || (i.isFailure && !refused),
        )
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> =
        try { Result.success(block()) } catch (e: MastodonException) { Result.failure(e) }

    // --- posts ---------------------------------------------------------------------------

    /** Complete from [since] on. */
    private class Posts(val list: List<PostStatsDto>, val since: Long)

    private class PostPage(val posts: List<PostStatsDto>, val lastId: String?, val full: Boolean)

    /**
     * The account's own posts since [since], newest first: no replies, no
     * boosts. All are read again, since their counts change. The [known] ones
     * say where the pages start, so those are fetched side by side; without
     * them each page has to wait for the one before.
     */
    private suspend fun posts(access: ChannelAccess, since: Long, known: List<PostStatsDto>): Posts = coroutineScope {
        val old = known.filter { it.createdAt >= since }.take(MAX_PAGES * POSTS_PER_PAGE)
        if (old.isEmpty()) return@coroutineScope walkPosts(access, null, since)

        // What came after the last reading, down to its newest post.
        val top = async { walkPosts(access, null, old.first().createdAt) }
        val gate = Semaphore(PARALLEL)
        val pages = old.chunked(POSTS_PER_PAGE).map { chunk -> async { gate.withPermit { postPage(access, chunk.first().id) } } }.awaitAll()
        val newer = top.await()
        // So many new ones that they do not meet the known ones.
        if (newer.since > old.first().createdAt) return@coroutineScope newer

        val last = pages.last()
        val older = if (last.full && last.oldest() > since) walkPosts(access, last.lastId, since) else Posts(emptyList(), since)
        val all = (newer.list + pages.flatMap { it.posts } + older.list).distinctBy { it.id }
        Posts(all.filter { it.createdAt >= since }.sortedByDescending { it.createdAt }, older.since)
    }

    /** Page after page from [from] (null for the newest) down to [until]. */
    private suspend fun walkPosts(access: ChannelAccess, from: String?, until: Long): Posts {
        val all = mutableListOf<PostStatsDto>()
        var maxId = from
        repeat(MAX_PAGES) {
            val page = try {
                postPage(access, maxId)
            } catch (e: MastodonException) {
                // What was read so far is good, only not all of it.
                if (all.isEmpty()) throw e
                return Posts(all, all.last().createdAt)
            }
            all += page.posts.filter { it.createdAt >= until }
            if (!page.full || page.oldest() <= until) return Posts(all, until)
            maxId = page.lastId
        }
        return Posts(all, all.lastOrNull()?.createdAt ?: until)
    }

    // Newest first: once the oldest on a page is too old, the rest are too.
    private fun PostPage.oldest(): Long = posts.lastOrNull()?.createdAt ?: 0

    private suspend fun postPage(access: ChannelAccess, maxId: String?): PostPage {
        val page = get<List<StatusWithCounts>>(
            access, "api/v1/accounts/${access.remoteAccountId}/statuses",
            listOf("limit" to "$POSTS_PER_PAGE", "exclude_replies" to "true", "exclude_reblogs" to "true") + listOfNotNull(maxId?.let { "max_id" to it }),
        )
        return PostPage(page.mapNotNull(::stats), page.lastOrNull()?.id, page.size >= POSTS_PER_PAGE)
    }

    private fun stats(status: StatusWithCounts): PostStatsDto? {
        val at = millis(status.createdAt) ?: return null
        val preview = status.media.firstOrNull()
        return PostStatsDto(
            id = status.id,
            url = status.url,
            createdAt = at,
            text = MastodonText.plain(status.content),
            previewUrl = preview?.previewUrl ?: preview?.url,
            hashtags = status.tags.map { "#${it.name}" },
            favourites = status.favouritesCount,
            boosts = status.reblogsCount,
            replies = status.repliesCount,
            quotes = status.quotesCount,
        )
    }

    // --- interactions ----------------------------------------------------------------------

    /** Complete from [since] on; [newest] and [oldest] are the notifications at either end. */
    private class Interactions(val list: List<InteractionDto>, val since: Long, val newest: String?, val oldest: String?)

    /** [complete] when it got as far as it was meant to. */
    private class Walk(val items: List<Notification>, val complete: Boolean)

    /**
     * What others did since [since], whatever post it was about. It does not
     * change afterwards, so with [known] only what came later is fetched, and
     * what lies further back than the last reading reached.
     */
    private suspend fun interactions(access: ChannelAccess, since: Long, known: ChannelReading?): Interactions {
        val newest = known?.newestInteraction
        val oldest = known?.oldestInteraction
        if (known == null || newest == null || oldest == null || known.interactionsAccess != InteractionsAccess.OK) {
            return interactions(access, walk(access, since), since)
        }
        val top = walk(access, 0, sinceId = newest)
        // So many new ones that they do not meet the known ones: start over from them.
        if (!top.complete) return interactions(access, top, since)

        val back = if (known.interactionsSince > since) {
            // Going further back can wait for the next time, what is new cannot.
            attempt { walk(access, since, maxId = oldest) }.getOrNull()
        } else {
            null
        }
        return Interactions(
            list = top.items.mapNotNull { interaction(it, access) } + known.interactions + back?.items.orEmpty().mapNotNull { interaction(it, access) },
            since = when {
                back == null -> known.interactionsSince
                back.complete -> since
                else -> back.items.lastOrNull()?.let { millis(it.createdAt) } ?: known.interactionsSince
            },
            newest = top.items.firstOrNull()?.id ?: newest,
            oldest = back?.items?.lastOrNull()?.id ?: oldest,
        )
    }

    private fun interactions(access: ChannelAccess, walk: Walk, since: Long) = Interactions(
        list = walk.items.mapNotNull { interaction(it, access) },
        since = if (walk.complete) since else walk.items.lastOrNull()?.let { millis(it.createdAt) } ?: since,
        newest = walk.items.firstOrNull()?.id,
        oldest = walk.items.lastOrNull()?.id,
    )

    /**
     * Notifications of the kinds Analyze counts, newest first: older than
     * [maxId], down to [since] or to [sinceId], which is left out.
     */
    private suspend fun walk(access: ChannelAccess, since: Long, sinceId: String? = null, maxId: String? = null): Walk {
        val all = mutableListOf<Notification>()
        var before = maxId
        repeat(MAX_PAGES) {
            val page = try {
                get<List<Notification>>(
                    access, "api/v1/notifications",
                    listOf("limit" to "$NOTIFICATIONS_PER_PAGE") + TYPES.map { "types[]" to it } +
                        listOfNotNull(sinceId?.let { "since_id" to it }, before?.let { "max_id" to it }),
                )
            } catch (e: MastodonException) {
                // Half of what is new would leave a hole before the known ones.
                if (all.isEmpty() || sinceId != null) throw e
                return Walk(all, complete = false)
            }
            val fresh = page.filter { (millis(it.createdAt) ?: 0) >= since }
            all += fresh
            if (page.size < NOTIFICATIONS_PER_PAGE || fresh.size < page.size) return Walk(all, complete = true)
            before = page.last().id
        }
        return Walk(all, complete = false)
    }

    private fun interaction(n: Notification, access: ChannelAccess): InteractionDto? {
        val at = millis(n.createdAt) ?: return null
        val (kind, postId) = when (n.type) {
            "favourite" -> InteractionKind.FAVOURITE to n.status?.id
            "reblog" -> InteractionKind.BOOST to n.status?.id
            "quote" -> InteractionKind.QUOTE to null
            "follow" -> InteractionKind.FOLLOW to null
            // A mention that answers one of the account's posts, however old, is a reply to it.
            "mention" -> n.status?.takeIf { it.inReplyToAccountId == access.remoteAccountId }?.inReplyToId
                ?.let { InteractionKind.REPLY to it } ?: (InteractionKind.MENTION to null)
            else -> return null
        }
        return InteractionDto(kind, at, n.account.acct, postId)
    }

    private fun millis(iso: String): Long? = runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()

    private suspend inline fun <reified T> get(access: ChannelAccess, path: String, query: List<Pair<String, String>> = emptyList()): T =
        withContext(Dispatchers.IO) {
            val url = url(access.instance, path).apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
            val request = Request.Builder().url(url).header("Authorization", "Bearer ${access.token}").get().build()
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw MastodonException("mastodon.unreachable", retryable = true, cause = e)
            }
            response.use {
                if (!it.isSuccessful) {
                    throw MastodonException(
                        when (it.code) {
                            401, 403 -> "mastodon.unauthorized"
                            404 -> "mastodon.not_found"
                            429 -> "mastodon.rate_limited"
                            else -> "mastodon.http_${it.code}"
                        },
                        it.code,
                        retryable = it.code == 429 || it.code >= 500,
                    )
                }
                try {
                    json.decodeFromString<T>(it.body.string())
                } catch (e: Exception) {
                    throw MastodonException("mastodon.unreadable", it.code, cause = e)
                }
            }
        }

    private fun url(instance: String, path: String): HttpUrl.Builder =
        HttpUrl.Builder().scheme("https").host(MastodonAccounts.normaliseInstance(instance)).addPathSegments(path)

    private companion object {
        /**
         * At most this many pages one after the other: a phone waits for a
         * server's answer. Notifications go on from there the next time.
         */
        const val MAX_PAGES = 30
        const val PARALLEL = 6
        const val POSTS_PER_PAGE = 40
        const val NOTIFICATIONS_PER_PAGE = 80
        val TYPES = listOf("favourite", "reblog", "mention", "follow", "quote")
    }
}
