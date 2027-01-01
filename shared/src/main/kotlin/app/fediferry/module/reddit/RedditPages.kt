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
package app.fediferry.module.reddit

import app.fediferry.data.model.ContentSource
import app.fediferry.feed.SourcePages

/**
 * Subreddits, opened on Reddit itself: it offers no feed an app may read. A
 * sign-in, where one is wanted, is between the user and Reddit in the browser.
 */
object RedditPages : SourcePages {

    override val source = ContentSource.REDDIT

    private const val NAME = "[A-Za-z0-9][A-Za-z0-9_]{1,20}"

    /** `r/memes`, or the subreddit's address; a post's address is no subreddit. */
    private val SUBREDDIT = Regex(
        """(?:(?:https?://)?(?:[a-z0-9-]+\.)?reddit\.com)?/?r/($NAME)/?(?:(?:hot|new|top|best|rising)/?)?(?:[?#].*)?""",
        RegexOption.IGNORE_CASE,
    )

    override fun handleOf(input: String): String? = SUBREDDIT.matchEntire(input.trim())?.groupValues?.get(1)?.lowercase()

    override fun url(handle: String) = "https://www.reddit.com/r/$handle/"

    override fun postLink(pageUrl: String): String? = RedditResolver.postOf(pageUrl)?.permalink
}
