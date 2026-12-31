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
package app.fediferry.drafts

import android.content.Context
import app.fediferry.analyze.InsightsShelf
import app.fediferry.analyze.ShelvedInsights
import app.fediferry.api.InsightsPage
import app.fediferry.api.PostStatsDto
import app.fediferry.backend.PostBackend
import app.fediferry.di.ServiceLocator
import app.fediferry.insights.HashtagAdvice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The channels' own posts of the last months, which the editor's hashtag
 * suggestions come from. Kept on the phone and read again once a day: a
 * suggestion does not need today's numbers. A shelf of its own, apart from
 * Analyze's, which holds whatever period is looked at there.
 */
class HashtagHistory(context: Context) {

    private val shelf = InsightsShelf(context, "hashtags")

    /**
     * Hands [show] the posts per channel: the kept ones at once, newer ones
     * when those are old. [connected] are the channels with an account.
     */
    suspend fun load(backend: PostBackend, connected: Set<String>, show: (Map<String, List<PostStatsDto>>) -> Unit) {
        val kept = shelf.load(backend.key)
        if (kept != null) show(byChannel(kept))
        if (kept != null && isCurrent(kept, connected, System.currentTimeMillis())) return
        // Not in the caller's scope: a draft closed early would throw away what was read so far.
        ServiceLocator.appScope.async { refresh(backend, connected) }.await()?.let { show(byChannel(it)) }
    }

    /** One at a time; whoever waited takes what the one before it read. Null when nothing could be read. */
    private suspend fun refresh(backend: PostBackend, connected: Set<String>): ShelvedInsights? = reading.withLock {
        val kept = shelf.load(backend.key)
        val now = System.currentTimeMillis()
        if (kept != null && isCurrent(kept, connected, now)) return@withLock kept
        val page = try {
            read(kept?.page) { days -> backend.insights(days) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline, or a server without Analyze: suggestions stay as they are, or away.
            return@withLock null
        }
        ShelvedInsights(backend.key, now, page, emptyList()).also { shelf.save(it) }
    }

    private fun byChannel(shelved: ShelvedInsights) = shelved.page.channels.associate { it.channelId to it.recent }

    companion object {
        private const val DAYS = 90
        private const val MORE_DAYS = 365
        private const val MINUTE_MS = 60_000L
        private const val DAY_MS = 24 * 60 * MINUTE_MS

        private val reading = Mutex()

        /** Reads ahead when the app opens, so the first draft after an install or update has suggestions already. */
        fun readAhead(context: Context) {
            val app = context.applicationContext
            ServiceLocator.appScope.launch {
                val api = ServiceLocator.backend(app)
                val connected = runCatching { api.channels() }.getOrNull()?.filter { it.account != null }?.map { it.id }.orEmpty()
                if (connected.isNotEmpty()) HashtagHistory(app).load(api, connected.toSet()) { }
            }
        }

        /** A day is fine; less when a channel could not be read, and hardly any when one was connected since. */
        internal fun isCurrent(kept: ShelvedInsights, connected: Set<String>, now: Long): Boolean {
            val page = kept.page
            val lasts = when {
                (connected - page.channels.map { it.channelId }.toSet() - page.unreachable.toSet()).isNotEmpty() -> 5 * MINUTE_MS
                page.unreachable.isNotEmpty() || page.channels.any { it.partial } -> 60 * MINUTE_MS
                else -> DAY_MS
            }
            return now - kept.readAt in 0 until lasts
        }

        /**
         * The last months from [ask], or the last year where a channel posted
         * too little in them to say anything. What cannot be read now stays as
         * it was in [kept].
         */
        internal suspend fun read(kept: InsightsPage?, ask: suspend (days: Int) -> InsightsPage): InsightsPage {
            val months = ask(DAYS)
            val quiet = months.channels.any { it.recent.size < HashtagAdvice.MIN_POSTS }
            val year = if (!quiet) null else try {
                ask(MORE_DAYS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The months are there; that is better than nothing.
                null
            }
            val read = if (year == null) months else merged(year, months)
            return if (kept == null) slim(read) else slim(merged(read, kept))
        }

        /** [page], with the channels it could not read as [before] had them. */
        private fun merged(page: InsightsPage, before: InsightsPage): InsightsPage {
            val old = before.channels.associateBy { it.channelId }
            val read = page.channels.map { c -> if (c.partial && c.recent.isEmpty()) old[c.channelId]?.copy(partial = true) ?: c else c }
            val missing = page.unreachable.filter { id -> read.none { it.channelId == id } }.mapNotNull { old[it] }
            return page.copy(channels = read + missing)
        }

        /** Who interacted is of no use here, so it is not kept a second time. */
        private fun slim(page: InsightsPage) = page.copy(channels = page.channels.map { it.copy(interactions = emptyList()) })
    }
}
