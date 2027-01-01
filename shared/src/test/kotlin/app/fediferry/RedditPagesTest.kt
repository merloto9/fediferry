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

import app.fediferry.module.reddit.RedditPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RedditPagesTest {

    @Test
    fun `a subreddit is recognised however it is written`() {
        listOf("r/memes", "/r/Memes", " r/memes/ ", "https://www.reddit.com/r/memes/", "reddit.com/r/memes", "https://old.reddit.com/r/memes/top/?t=week")
            .forEach { assertEquals(it, "memes", RedditPages.handleOf(it)) }
        assertEquals("https://www.reddit.com/r/memes/", RedditPages.url("memes"))
    }

    @Test
    fun `anything else is no subreddit`() {
        listOf("", "memes", "@memes", "memes@lemmy.world", "https://www.reddit.com/", "https://www.reddit.com/r/memes/comments/1abc/title/", "https://notreddit.com/r/memes", "r/")
            .forEach { assertNull(it, RedditPages.handleOf(it)) }
    }

    @Test
    fun `an open post gives its plain address, a list gives none`() {
        assertEquals(
            "https://www.reddit.com/r/memes/comments/1abc/",
            RedditPages.postLink("https://www.reddit.com/r/memes/comments/1abc/some_title/?share_id=xyz&utm_source=share"),
        )
        listOf("https://www.reddit.com/r/memes/", "https://www.reddit.com/", "https://www.reddit.com/login/", "https://example.com/comments/1abc")
            .forEach { assertNull(it, RedditPages.postLink(it)) }
    }
}
