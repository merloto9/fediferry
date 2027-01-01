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
package app.fediferry.module.lemmy

import app.fediferry.R
import app.fediferry.data.model.ContentSource
import app.fediferry.data.model.SourceField
import app.fediferry.link.LinkResolver
import app.fediferry.module.SourceModule
import okhttp3.OkHttpClient

object LemmyModule : SourceModule {
    override val source = ContentSource.LEMMY
    override val name = "Lemmy"
    override val summary = R.string.extra_module_lemmy_summary
    override val recognises = emptyList<String>()
    override val recognisesNote = R.string.extra_module_lemmy_recognises
    override val fields = listOf(
        SourceField("title", R.string.extra_field_lemmy_title),
        SourceField("text", R.string.extra_field_lemmy_text),
        SourceField("community", R.string.extra_field_lemmy_community),
        SourceField("author", R.string.extra_field_lemmy_author),
        SourceField("alt", R.string.extra_field_lemmy_alt),
    )
    override val defaultRecipes = mapOf("caption" to "{title}")

    /** Reached from the Sources space: any server can be Lemmy, so a link does not tell. */
    override fun resolver(http: OkHttpClient): LinkResolver? = null

    override fun feed(http: OkHttpClient) = LemmyFeed(http)
}
