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
import app.fediferry.api.PostStatsDto
import app.fediferry.backend.PostBackend
import kotlinx.coroutines.CancellationException

/**
 * The channels' own posts of the last months, which the editor's hashtag
 * suggestions come from. Kept on the phone and read again once a day: a
 * suggestion does not need today's numbers. A shelf of its own, apart from
 * Analyze's, which holds whatever period is looked at there.
 */
class HashtagHistory(context: Context) {

    private val shelf = InsightsShelf(context, "hashtags")

    /** Hands [show] the posts per channel: the kept ones at once, newer ones when those are old. */
    suspend fun load(backend: PostBackend, show: (Map<String, List<PostStatsDto>>) -> Unit) {
        val kept = shelf.load(backend.key)
        if (kept != null) show(byChannel(kept))
        val now = System.currentTimeMillis()
        if (kept != null && now - kept.readAt in 0 until FRESH_MS) return
        val page = try {
            backend.insights(DAYS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline, or a server without Analyze: suggestions stay as they are, or away.
            return
        }
        // Who interacted is of no use here, so it is not kept a second time.
        val slim = page.copy(channels = page.channels.map { it.copy(interactions = emptyList()) })
        val fresh = ShelvedInsights(backend.key, now, slim, emptyList())
        show(byChannel(fresh))
        // With a channel missing, or read only in part, the next draft tries again.
        if (page.unreachable.isEmpty() && page.channels.none { it.partial }) shelf.save(fresh)
    }

    private fun byChannel(shelved: ShelvedInsights) = shelved.page.channels.associate { it.channelId to it.recent }

    private companion object {
        const val DAYS = 90
        const val FRESH_MS = 24 * 60 * 60 * 1000L
    }
}
