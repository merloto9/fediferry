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

import app.fediferry.api.ChannelInsightsDto
import app.fediferry.api.FollowerCountDto
import app.fediferry.api.InteractionDto
import app.fediferry.api.InteractionsAccess
import app.fediferry.api.Platform
import app.fediferry.api.PostStatsDto
import app.fediferry.mastodon.MastodonInsights
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient

/** How to reach one channel's account. */
class ChannelAccess(val instance: String, val token: String, val remoteAccountId: String)

/** An account's totals, as its instance counts them. */
@Serializable
data class AccountCounts(val followers: Int, val following: Int, val posts: Int)

/** What a platform reports about one account; see [ChannelInsights]. */
@Serializable
data class ChannelReading(
    val counts: AccountCounts,
    /** Newest first. */
    val recent: List<PostStatsDto>,
    /** Newest first; may reach further back than was asked, when an earlier reading did. */
    val interactions: List<InteractionDto>,
    val interactionsAccess: InteractionsAccess,
    /** [recent] is complete from here on (epoch millis); 0 for as far back as was asked. */
    val postsSince: Long = 0,
    /** [interactions] is complete from here on; 0 for as far back as was asked. */
    val interactionsSince: Long = 0,
    /** The platform's ids of the newest and the oldest interaction read, for going on from there. */
    val newestInteraction: String? = null,
    val oldestInteraction: String? = null,
    /** Posts or interactions could not be read this time. */
    val partial: Boolean = false,
) {
    /** What Analyze gets for the time since [since]. */
    fun toDto(channelId: String, since: Long, followerHistory: List<FollowerCountDto>) = ChannelInsightsDto(
        channelId = channelId,
        followers = counts.followers,
        following = counts.following,
        posts = counts.posts,
        recent = recent.filter { it.createdAt >= since },
        interactions = interactions.filter { it.at >= since },
        interactionsAccess = interactionsAccess,
        followerHistory = followerHistory,
        postsSince = postsSince.takeIf { it > since },
        interactionsSince = interactionsSince.takeIf { it > since },
        partial = partial,
    )
}

/**
 * Reads an account's numbers from its platform. Everything platform-specific
 * about Analyze lives behind this: the phone and the server call it the same
 * way, and the screen only sees what it returns.
 *
 * [counts] must succeed or throw; [read] lets the parts beyond the counts
 * degrade to empty rather than fail the whole reading.
 */
interface ChannelInsights {

    /** Followers, following and posts only: what a daily snapshot needs. */
    suspend fun counts(access: ChannelAccess): AccountCounts

    /**
     * Everything since [since] (epoch millis). With [known], the reading
     * before of the same account, only what is new has to be fetched.
     */
    suspend fun read(access: ChannelAccess, since: Long, known: ChannelReading? = null): ChannelReading

    companion object {
        /** The reader for [platform], or null where FediFerry cannot read one yet. */
        fun forPlatform(platform: Platform?, http: OkHttpClient): ChannelInsights? = when (platform) {
            Platform.MASTODON, null -> MastodonInsights(http)
            else -> null
        }
    }
}
