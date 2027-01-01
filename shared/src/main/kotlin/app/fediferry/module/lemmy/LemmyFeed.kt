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

import app.fediferry.data.model.ContentSource
import app.fediferry.feed.FeedException
import app.fediferry.feed.FeedException.Reason
import app.fediferry.feed.FeedImage
import app.fediferry.feed.FeedPage
import app.fediferry.feed.FeedPost
import app.fediferry.feed.FeedSort
import app.fediferry.feed.SourceFeed
import app.fediferry.link.fieldsOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant

/**
 * A Lemmy community, read from its own server's public API without an account.
 *
 * A community is stored as `name@server`. Its home server is asked rather than
 * one the user is on: it has every post, and nobody else learns who reads what.
 * Lemmy's posts carry one link, which is the picture for a picture post; videos
 * and plain links are left out.
 */
class LemmyFeed(private val http: OkHttpClient) : SourceFeed {

    override val source = ContentSource.LEMMY

    override val sorts = FeedSort.entries

    override fun handleOf(input: String): String? {
        val text = input.trim()
        URL.matchEntire(text)?.let { m ->
            val (server, name, home) = m.destructured
            return "$name@${home.ifEmpty { server }}".lowercase()
        }
        return NAME.matchEntire(text)?.let { "${it.groupValues[1]}@${it.groupValues[2]}".lowercase() }
    }

    override suspend fun find(handle: String): Result<String> = read(handle, "community") {
        addQueryParameter("name", handle.substringBefore('@'))
    }.mapCatching { root ->
        val community = root.obj("community_view")?.obj("community") ?: unreadable()
        community.text("title") ?: community.text("name") ?: unreadable()
    }

    override suspend fun page(handle: String, sort: FeedSort, cursor: String?): Result<FeedPage> = read(handle, "post", "list") {
        listing(handle, sort)
        cursor?.let { addQueryParameter("page_cursor", it) }
    }.mapCatching { root -> FeedPage(postsOf(root), root.text("next_page")) }

    /** Lemmy looks through titles, texts and picture descriptions, and counts its pages. */
    override suspend fun search(handle: String, text: String, sort: FeedSort, cursor: String?): Result<FeedPage> {
        val page = cursor?.toIntOrNull() ?: 1
        return read(handle, "search") {
            listing(handle, sort)
            addQueryParameter("q", text)
            addQueryParameter("type_", "Posts")
            addQueryParameter("listing_type", "All")
            addQueryParameter("page", "$page")
        }.mapCatching { root ->
            FeedPage(postsOf(root), next = if (root["posts"]?.jsonArray.isNullOrEmpty()) null else "${page + 1}")
        }
    }

    private fun HttpUrl.Builder.listing(handle: String, sort: FeedSort) {
        addQueryParameter("community_name", handle.substringBefore('@'))
        addQueryParameter("sort", when (sort) {
            FeedSort.HOT -> "Hot"
            FeedSort.NEW -> "New"
            FeedSort.TOP_WEEK -> "TopWeek"
        })
        addQueryParameter("limit", "$PAGE_SIZE")
    }

    private fun postsOf(root: JsonObject): List<FeedPost> {
        val posts = root["posts"] as? JsonArray ?: unreadable()
        return posts.mapNotNull { runCatching { postOf(it.jsonObject) }.getOrNull() }
    }

    private fun postOf(view: JsonObject): FeedPost? {
        val post = view.obj("post") ?: return null
        val community = view.obj("community")
        if (post.flag("deleted") || post.flag("removed")) return null
        val permalink = post.text("ap_id")?.takeIf(::isWeb) ?: return null
        val title = post.text("name")
        return FeedPost(
            permalink = permalink,
            text = title,
            author = view.obj("creator")?.let(::authorOf),
            images = listOfNotNull(imageOf(post, view.obj("image_details"))),
            fields = fieldsOf(
                "title" to title,
                "text" to post.text("body"),
                "community" to community?.text("name"),
                "author" to view.obj("creator")?.let(::authorOf),
                "alt" to post.text("alt_text"),
            ),
            publishedAt = post.text("published")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
            sensitive = post.flag("nsfw") || community?.flag("nsfw") == true,
        )
    }

    private fun imageOf(post: JsonObject, details: JsonObject?): FeedImage? {
        val url = post.text("url")?.takeIf(::isWeb) ?: return null
        // Older servers do not say what the link is; its ending does.
        val mime = post.text("url_content_type")?.substringBefore(';')?.trim()?.lowercase() ?: mimeByEnding(url) ?: return null
        if (!mime.startsWith("image/") || mime == "image/svg+xml") return null
        // Android shows AVIF only from 12 on, and the FediFerry server makes no thumbnail of it.
        // Lemmy's own picture store hands out a JPEG instead; anywhere else the post is left out.
        val avif = mime == "image/avif"
        if (avif && PICTRS !in url) return null
        val width = details?.number("width")
        val height = details?.number("height")
        return FeedImage(
            url = if (avif) asJpeg(url) else url,
            preview = (post.text("thumbnail_url")?.takeIf(::isWeb) ?: url).let { if (it.substringBefore('?').endsWith(".avif")) asJpeg(it) else it },
            mime = if (avif) "image/jpeg" else mime,
            aspect = if (width != null && height != null && width > 0 && height > 0) width / height else null,
        )
    }

    /** `name@server`, without the leading @ that would mention them in a post. */
    private fun authorOf(creator: JsonObject): String? {
        val name = creator.text("name") ?: return null
        val server = creator.text("actor_id")?.let { Regex("""https?://([^/]+)/""").find(it)?.groupValues?.get(1) }
        return if (server == null) name else "$name@$server"
    }

    private suspend fun read(handle: String, vararg path: String, query: HttpUrl.Builder.() -> Unit): Result<JsonObject> = withContext(Dispatchers.IO) {
        runCatching {
            val server = handle.substringAfter('@', "")
            val url = HttpUrl.Builder().scheme("https").host(server).addPathSegments("api/v3")
                .apply { path.forEach { addPathSegment(it) } }.apply(query).build()
            val request = Request.Builder().url(url)
                .header("User-Agent", "FediFerry (+https://github.com/merloto9/fediferry)")
                .header("Accept", "application/json")
                .get().build()
            http.newCall(request).execute().use { response ->
                // Lemmy answers with an error of its own for a missing community; a server that is not Lemmy answers with a page of its own.
                val body = runCatching { json.parseToJsonElement(response.peekBody(MAX_BYTES).string()) as? JsonObject }.getOrNull()
                when {
                    response.isSuccessful && body != null -> body
                    response.code == 404 && body?.text("error") != null -> throw FeedException(Reason.NOT_FOUND, "No community called $handle")
                    response.code == 404 || response.isSuccessful -> throw FeedException(Reason.NOT_SUPPORTED, "$server is not a Lemmy server")
                    else -> throw FeedException(Reason.REFUSED, "$server returned ${response.code}")
                }
            }
        }
    }

    companion object {
        private const val PAGE_SIZE = 50
        private const val MAX_BYTES = 8L * 1024 * 1024

        private val json = Json { ignoreUnknownKeys = true }

        private const val SERVER = """(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+[a-z][a-z0-9-]*[a-z0-9]"""

        /** `memes@lemmy.world`, also the way Lemmy writes it: `!memes@lemmy.world`. */
        private val NAME = Regex("""!?([a-z0-9_]+)@($SERVER)""", RegexOption.IGNORE_CASE)

        /** `https://lemmy.world/c/memes`, or `…/c/memes@lemmy.ml` for one seen from another server. */
        private val URL = Regex("""(?:https?://)?($SERVER)/c/([a-z0-9_]+)(?:@($SERVER))?/?(?:[?#].*)?""", RegexOption.IGNORE_CASE)

        /** Where a Lemmy server keeps pictures; it converts them on the way out. */
        private const val PICTRS = "/pictrs/image/"

        private fun asJpeg(url: String) = url.substringBefore('?') + "?format=jpg"

        private fun isWeb(url: String) = url.startsWith("https://")

        private fun mimeByEnding(url: String): String? = when (url.substringBefore('?').substringBefore('#').substringAfterLast('.').lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "avif" -> "image/avif"
            else -> null
        }

        private fun unreadable(): Nothing = throw FeedException(Reason.UNREADABLE, "The server's answer could not be read")

        private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
        private fun JsonElement?.value(): JsonPrimitive? = this as? JsonPrimitive
        private fun JsonObject.text(key: String): String? = this[key].value()?.contentOrNull?.trim()?.ifEmpty { null }
        private fun JsonObject.flag(key: String): Boolean = this[key].value()?.booleanOrNull == true
        private fun JsonObject.number(key: String): Float? = this[key].value()?.floatOrNull
    }
}
