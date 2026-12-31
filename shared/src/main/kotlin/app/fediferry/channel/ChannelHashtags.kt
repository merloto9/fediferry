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
package app.fediferry.channel

import app.fediferry.api.ActiveHashtagDto
import app.fediferry.api.Platform
import app.fediferry.mastodon.MastodonHashtags
import okhttp3.OkHttpClient

/**
 * What a channel's platform knows about hashtags. The phone and the server
 * call it the same way; a platform without it offers no such suggestions.
 */
interface ChannelHashtags {

    /** What is used at the moment: the platform's own trends, and how much each of [tags] is used. Most used first. */
    suspend fun active(access: ChannelAccess, tags: List<String>): List<ActiveHashtagDto>

    /** Hashtags the platform knows for [query], most used first. */
    suspend fun search(access: ChannelAccess, query: String): List<ActiveHashtagDto>

    companion object {
        /** At most this many hashtags are asked about one by one. */
        const val MAX_TAGS = 20

        fun forPlatform(platform: Platform?, http: OkHttpClient): ChannelHashtags? = when (platform) {
            Platform.MASTODON, null -> MastodonHashtags(http)
            else -> null
        }
    }
}
