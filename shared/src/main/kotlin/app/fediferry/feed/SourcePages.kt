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
package app.fediferry.feed

import app.fediferry.data.model.ContentSource

/**
 * A platform that lets its posts be read on its own pages only. Its entries in
 * the Sources space open in the browser, and the post chosen there comes back
 * as a link, which then goes the way of any shared link.
 */
interface SourcePages {
    val source: ContentSource

    /** What to store for something the user typed or pasted, or null when it is none of this platform's. */
    fun handleOf(input: String): String?

    /** The page to open for [handle]. */
    fun url(handle: String): String

    /** The plain address of the post a page shows, or null while it shows none. */
    fun postLink(pageUrl: String): String?
}
