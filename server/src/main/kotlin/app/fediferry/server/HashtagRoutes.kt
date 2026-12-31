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
package app.fediferry.server

import app.fediferry.api.ActiveHashtagDto
import app.fediferry.api.Platform
import app.fediferry.channel.ChannelAccess
import app.fediferry.channel.ChannelHashtags
import app.fediferry.mastodon.MastodonException
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/** Asks a channel's platform about hashtags, for the editor's suggestions. Nothing is kept here. */
class HashtagLookup(
    private val storage: Storage,
    private val channels: Channels,
    private val readerFor: (Platform?) -> ChannelHashtags?,
) {
    /** With [query], what the platform finds for it; without, what is active, [tags] included. */
    suspend fun read(projectId: String, channelId: String, query: String?, tags: List<String>): List<ActiveHashtagDto> {
        val channel = storage.db.channelQueries.byId(projectId, channelId).executeAsOneOrNull() ?: throw ApiException.notFound("channel")
        val token = channels.token(projectId, channelId)
            ?: throw ApiException(HttpStatusCode.Conflict, "channel.no_account")
        val reader = readerFor(Platform.fromName(channel.platform)) ?: return emptyList()
        val access = ChannelAccess(channel.instance, token, channel.remote_account_id)
        return try {
            if (query.isNullOrBlank()) reader.active(access, tags) else reader.search(access, query)
        } catch (e: MastodonException) {
            throw ApiException(HttpStatusCode.BadGateway, "hashtags.unreachable")
        }
    }
}

fun Route.hashtagRoutes(services: Services) {
    get("/channels/{id}/hashtags") {
        val query = call.request.queryParameters
        val tags = query["tags"].orEmpty().split(',').filter { it.isNotBlank() }
        call.respond(services.hashtags.read(call.projectId(), call.parameters["id"].orEmpty(), query["q"]?.take(100), tags))
    }
}
