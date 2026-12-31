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
package app.fediferry.api

import kotlinx.serialization.Serializable

/**
 * How much a hashtag is used at the moment, as the channel's instance sees it.
 * [accounts] adds up each day's people, so somebody posting daily counts more
 * than once: good for comparing hashtags, not for telling a number of people.
 */
@Serializable
data class ActiveHashtagDto(val tag: String, val uses: Int, val accounts: Int)

/** `POST /posts/{id}/media/{position}/hashtag-suggestion`: which alt-text model to ask, and the hashtags to prefer. */
@Serializable
data class HashtagSuggestionRequest(val modelId: String? = null, val known: List<String> = emptyList())

@Serializable
data class HashtagSuggestions(val hashtags: List<String>)
