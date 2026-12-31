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

import app.fediferry.analyze.ShelvedInsights
import app.fediferry.api.ChannelInsightsDto
import app.fediferry.api.InsightsPage
import app.fediferry.api.PostStatsDto
import app.fediferry.drafts.HashtagHistory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class HashtagHistoryTest {

    private val minute = 60_000L

    private fun channel(id: String, posts: Int, partial: Boolean = false) = ChannelInsightsDto(
        channelId = id, followers = 0, following = 0, posts = posts, partial = partial,
        recent = List(posts) { PostStatsDto(id = "$id$it", createdAt = 1, text = "") },
    )

    private fun page(vararg channels: ChannelInsightsDto, unreachable: List<String> = emptyList()) = InsightsPage(0, channels.toList(), unreachable)

    private fun counts(page: InsightsPage) = page.channels.associate { it.channelId to it.recent.size }

    @Test
    fun `a channel that posts enough is read for some months only`() = runBlocking {
        val asked = mutableListOf<Int>()
        HashtagHistory.read(null) { asked += it; page(channel("a", 10)) }
        assertEquals(listOf(90), asked)
    }

    @Test
    fun `a quiet channel is read for the whole year`() = runBlocking {
        val read = HashtagHistory.read(null) { days -> if (days > 90) page(channel("a", 40), channel("b", 50)) else page(channel("a", 3), channel("b", 20)) }
        assertEquals(mapOf("a" to 40, "b" to 50), counts(read))
    }

    @Test
    fun `when the year cannot be read, the months still count`() = runBlocking {
        val failed = HashtagHistory.read(null) { days -> if (days > 90) throw IOException() else page(channel("a", 3)) }
        assertEquals(mapOf("a" to 3), counts(failed))
        val partly = HashtagHistory.read(null) { days -> if (days > 90) page(unreachable = listOf("a")) else page(channel("a", 3)) }
        assertEquals(mapOf("a" to 3), counts(partly))
    }

    @Test
    fun `what cannot be read stays as it was, and a removed channel goes`() = runBlocking {
        val kept = page(channel("out", 12), channel("half", 11), channel("gone", 15))
        val read = HashtagHistory.read(kept) { page(channel("a", 20), channel("half", 0, partial = true), unreachable = listOf("out")) }
        assertEquals(mapOf("a" to 20, "half" to 11, "out" to 12), counts(read))
        assertEquals(listOf("out"), read.unreachable)
    }

    @Test
    fun `kept posts last a day, an hour when incomplete, minutes when a channel is new`() {
        fun current(page: InsightsPage, minutes: Int, vararg connected: String) =
            HashtagHistory.isCurrent(ShelvedInsights("p", 0, page, emptyList()), connected.toSet(), minutes * minute)
        val whole = page(channel("a", 20))
        assertTrue(current(whole, 23 * 60, "a"))
        assertFalse(current(whole, 25 * 60, "a"))
        assertFalse(current(whole, 6, "a", "new"))
        val incomplete = page(channel("a", 20), unreachable = listOf("b"))
        assertTrue(current(incomplete, 59, "a", "b"))
        assertFalse(current(incomplete, 61, "a", "b"))
        assertFalse("a clock set back", current(whole, -5, "a"))
    }
}
