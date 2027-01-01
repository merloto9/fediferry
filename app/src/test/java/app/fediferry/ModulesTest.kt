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
import app.fediferry.data.model.PlaceholderKey
import app.fediferry.data.model.SourceKind
import app.fediferry.module.Modules
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModulesTest {

    @Test
    fun `every source has exactly one module`() {
        assertEquals(ContentSource.entries.toSet(), Modules.all.map { it.source }.toSet())
        assertEquals(ContentSource.entries.size, Modules.all.size)
    }

    @Test
    fun `a module describes exactly the fields its source sends`() {
        // The names live with the source, shared with the server; the module adds descriptions.
        Modules.all.forEach { module ->
            assertEquals(module.source.fieldNames, module.fields.map { it.name })
            assertEquals(module.source.label, module.name)
        }
    }

    @Test
    fun `a module's resolver reports the module's own source`() {
        val http = OkHttpClient()
        Modules.all.forEach { module ->
            module.resolver(http)?.let { assertEquals(module.name, module.source, it.source) }
        }
    }

    @Test
    fun `default recipes only use fields the module sends`() {
        Modules.all.forEach { module ->
            val names = module.fields.map { it.name }
            module.defaultRecipes.values.forEach { recipe ->
                val used = Regex("""\{(\w+)\}""").findAll(recipe).map { it.groupValues[1] }.toList()
                assertTrue("${module.name}: $recipe", names.containsAll(used))
            }
        }
    }

    @Test
    fun `caption is seeded from the modules, still without Pinterest`() {
        val seed = PlaceholderKey.seed().mappings

        assertEquals(
            mapOf("NINEGAG" to "{title}", "LEMMY" to "{title}", "REDDIT" to "{title}", "YOUTUBE" to "{text}"),
            seed,
        )
    }

    @Test
    fun `tags starts with no source adding hashtags`() {
        assertEquals(emptyMap<String, String>(), PlaceholderKey.tagsSeed().mappings)
    }

    @Test
    fun `everything that can be followed has either a feed or pages, and the other way round`() {
        val feeds = Modules.feeds(OkHttpClient()).map { it.source } + Modules.pages().map { it.source }

        assertEquals(SourceKind.entries.map { it.source }.toSet(), feeds.toSet())
        assertEquals(feeds.size, feeds.toSet().size)
    }

    @Test
    fun `what is typed belongs to one platform at most`() {
        val feeds = Modules.feeds(OkHttpClient())
        mapOf(
            "@heuteshow" to ContentSource.YOUTUBE,
            "heuteshow" to ContentSource.YOUTUBE,
            "https://www.youtube.com/@heuteshow" to ContentSource.YOUTUBE,
            "memes@lemmy.world" to ContentSource.LEMMY,
            "!memes@lemmy.world" to ContentSource.LEMMY,
            "https://feddit.org/c/ich_iel" to ContentSource.LEMMY,
            "https://www.reddit.com/r/memes" to ContentSource.REDDIT,
            "r/memes" to ContentSource.REDDIT,
            "https://example.com/" to null,
        ).forEach { (typed, source) ->
            assertEquals(typed, listOfNotNull(source), feeds.filter { it.handleOf(typed) != null }.map { it.source } + Modules.pages().filter { it.handleOf(typed) != null }.map { it.source })
        }
    }
}
