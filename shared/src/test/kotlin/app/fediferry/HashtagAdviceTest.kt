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
import app.fediferry.api.PostStatsDto
import app.fediferry.insights.HashtagAdvice
import app.fediferry.insights.HashtagIdea
import app.fediferry.insights.HashtagReason.Active
import app.fediferry.insights.HashtagReason.DoesWell
import app.fediferry.insights.HashtagReason.GoesWith
import app.fediferry.insights.HashtagReason.Mine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HashtagAdviceTest {

    private val day = 86_400_000L
    private val now = 1_000 * day

    private fun posts(count: Int, got: Int, vararg tags: String, age: Long = 5) =
        List(count) { PostStatsDto(id = "$tags$it", createdAt = now - age * day, text = "", hashtags = tags.toList(), favourites = got) }

    private fun well(posts: List<PostStatsDto>, list: List<String> = emptyList()) = HashtagAdvice.doingWell(posts, list, now)
    private fun together(posts: List<PostStatsDto>, vararg picked: String) = HashtagAdvice.goingTogether(posts, emptyList(), picked.toList())

    @Test
    fun `a hashtag whose posts get more does well, spelled as on the list`() {
        val all = posts(10, 5, "#meme") + posts(6, 20, "#cats")
        assertEquals(listOf(HashtagIdea("#Cats", DoesWell(6))), well(all, list = listOf("#Meme", "#Cats")))
    }

    @Test
    fun `one post that took off does not carry its hashtag`() {
        assertTrue(well(posts(12, 5, "#meme") + posts(2, 5, "#cats") + posts(1, 5_000, "#cats")).isEmpty())
    }

    @Test
    fun `too few posts say nothing`() {
        val few = posts(4, 5, "#meme", "#lol") + posts(4, 50, "#cats")
        assertTrue(well(few).isEmpty())
        assertTrue(together(few, "#meme").isEmpty())
        assertTrue("two posts with a tag are not enough", well(posts(12, 5, "#meme") + posts(2, 50, "#cats")).isEmpty())
    }

    @Test
    fun `today's posts do not count yet`() {
        assertTrue(well(posts(12, 5, "#meme") + posts(5, 50, "#cats", age = 0)).isEmpty())
    }

    @Test
    fun `hashtags that go with a picked one are found, ones on every post and picked ones are not`() {
        val all = posts(6, 5, "#all", "#linux", "#tux") + posts(10, 5, "#all", "#cats")
        assertEquals(listOf(HashtagIdea("#tux", GoesWith("#Linux", 6))), together(all, "#Linux"))
        assertTrue(together(all, "#Linux", "#TUX").isEmpty())
    }

    @Test
    fun `everything ever used is mine, on the list or not, most used first`() {
        val all = posts(3, 5, "#Cats") + posts(1, 5, "#cats") + posts(2, 5, "#meme")
        val mine = HashtagAdvice.mine(listOf("#Meme", "#Zebra", "#Ape"), mapOf("meme" to 9, "oldone" to 1, "gone" to 0), all)
        assertEquals(
            listOf("#Meme" to 9, "#Cats" to 4, "#oldone" to 1, "#Ape" to 0, "#Zebra" to 0),
            mine.map { it.tag to (it.why as Mine).times },
        )
    }

    @Test
    fun `for you starts with what has two reasons, then takes turns, and leaves out strangers' trends`() {
        val with = listOf(HashtagIdea("#a", GoesWith("#x", 5)), HashtagIdea("#b", GoesWith("#x", 4)), HashtagIdea("#x", GoesWith("#y", 4)))
        val well = listOf(HashtagIdea("#c", DoesWell(5)), HashtagIdea("#B", DoesWell(5)))
        val active = HashtagAdvice.active(listOf(ActiveHashtagDto("#trend", 900, 500), ActiveHashtagDto("#d", 90, 50)), listOf("#D"))
        val mine = listOf("#a", "#b", "#c", "#D").map { HashtagIdea(it, Mine(1)) }
        val mixed = HashtagAdvice.forYou(with, well, active, mine, picked = listOf("#X"))
        assertEquals(listOf("#b", "#a", "#c", "#D"), mixed.map { it.tag })
        assertEquals(Active(90), mixed.last().why)
        assertEquals(2, HashtagAdvice.forYou(with, well, active, mine, listOf("#X"), n = 2).size)
    }

    @Test
    fun `for you fills up with the most used, so it has something before any post was read`() {
        val mine = HashtagAdvice.mine(listOf("#Meme", "#Cats", "#Never"), mapOf("cats" to 9, "meme" to 4, "old" to 2), emptyList())
        fun forYou(well: List<HashtagIdea>, vararg picked: String) = HashtagAdvice.forYou(emptyList(), well, emptyList(), mine, picked.toList()).map { it.tag }
        assertEquals(listOf("#Cats", "#Meme", "#old"), forYou(emptyList()))
        assertEquals(listOf("#Meme", "#old"), forYou(listOf(HashtagIdea("#Meme", DoesWell(5))), "#cats"))
    }

    @Test
    fun `search finds inside a word, beginnings first`() {
        val mine = listOf("#Dreikampf", "#Meme", "#Kaffee", "#Katze").map { HashtagIdea(it, Mine(1)) }
        assertEquals(listOf("#Kaffee", "#Katze", "#Dreikampf"), HashtagAdvice.search(mine, " #KA").map { it.tag })
        assertTrue(HashtagAdvice.search(mine, " # ").isEmpty())
    }
}
