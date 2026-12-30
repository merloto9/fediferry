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

import app.fediferry.alt.VisionHashtagProvider
import app.fediferry.alt.VisionModel
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HashtagProviderTest {

    private fun parse(reply: String, vararg known: String) = VisionHashtagProvider.parse(reply, known.toList())

    @Test
    fun `hashtags are read out of whatever surrounds them, in the user's spelling`() {
        assertEquals(listOf("#Meme", "#Katze"), parse("Here you go:\n- #meme\n- **#Katze**, #MEME", "#Meme"))
    }

    @Test
    fun `a plain list counts, a sentence does not`() {
        assertEquals(listOf("#cat", "#coffee"), parse("cat, coffee"))
        assertEquals(listOf("#cat", "#coffee"), parse("- cat\n- coffee"))
        assertTrue(parse("I cannot help with this picture.").isEmpty())
    }

    @Test
    fun `no more than eight, and no monsters`() {
        assertEquals(8, parse((1..20).joinToString(" ") { "#tag$it" }).size)
        assertTrue(parse("#" + "x".repeat(80)).isEmpty())
    }

    @Test
    fun `the model gets the user's hashtags, and an answer without any is a failure`() = runTest {
        var sent = ""
        var answer = "#Cats #new"
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            sent = Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("ok")
                .body("""{"choices":[{"message":{"content":"$answer"},"finish_reason":"stop"}]}""".toResponseBody()).build()
        }.build()
        val provider = VisionHashtagProvider(VisionModel(http, "https://llm.example/v1/chat/completions", "m", "k"))
        assertEquals(listOf("#Cats", "#new"), provider.suggest(ByteArray(4), "image/png", listOf("#Cats")).getOrThrow())
        assertTrue("#Cats" in sent)
        answer = "Sorry, I cannot do that."
        assertTrue(provider.suggest(ByteArray(4), "image/png", emptyList()).isFailure)
    }
}
