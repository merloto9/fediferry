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
package app.fediferry.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import app.fediferry.module.Modules
import app.fediferry.module.reddit.RedditPages

/** Where a followed feed comes from: the [ContentSource] of the same name. */
enum class SourceKind {
    YOUTUBE, LEMMY, REDDIT;

    val source: ContentSource get() = ContentSource.valueOf(name)

    companion object {
        fun of(source: ContentSource): SourceKind = valueOf(source.name)
    }
}

/**
 * A feed the user follows in the Sources space.
 *
 * Only the subscription is stored. Posts are fetched live and never persisted —
 * they are someone else's content, and only the picture actually chosen becomes
 * an item.
 */
@kotlinx.serialization.Serializable
@Entity(tableName = "sources")
data class Source(
    @PrimaryKey val id: String,
    val kind: SourceKind,
    /** As the platform's feed stores it: a channel handle without the @, `community@server`, a subreddit without the r/. */
    val handle: String,
    val displayName: String,
    val addedAt: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0,
) {
    /** The feed's own page, for a browser. */
    val url: String
        get() = when (kind) {
            SourceKind.YOUTUBE -> "https://www.youtube.com/@$handle/posts"
            SourceKind.LEMMY -> "https://${handle.substringAfter('@')}/c/${handle.substringBefore('@')}"
            SourceKind.REDDIT -> RedditPages.url(handle)
        }

    /** The handle as the platform writes it. */
    val address: String
        get() = when (kind) {
            SourceKind.YOUTUBE -> "@$handle"
            SourceKind.LEMMY -> handle
            SourceKind.REDDIT -> "r/$handle"
        }

    /** Whether its posts are read on its own pages instead of in the Sources feed. */
    val opensInBrowser: Boolean get() = Modules.of(kind.source).pages != null
}
