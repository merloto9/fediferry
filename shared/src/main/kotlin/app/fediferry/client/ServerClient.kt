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
package app.fediferry.client

import app.fediferry.api.ImportAccountRequest
import app.fediferry.api.ActiveHashtagDto
import app.fediferry.api.AltSuggestion
import app.fediferry.api.HashtagSuggestionRequest
import app.fediferry.api.HashtagSuggestions
import app.fediferry.api.AltSuggestionRequest
import app.fediferry.api.LabelDto
import app.fediferry.api.PlanRequest
import app.fediferry.api.InsightsPage
import app.fediferry.api.PublishedPage
import app.fediferry.api.ScheduleDto
import app.fediferry.api.ScheduleInput
import app.fediferry.api.ReviewFolderDto
import app.fediferry.api.ReviewFolderInput
import app.fediferry.api.ReviewPatch
import app.fediferry.api.Violation
import app.fediferry.api.DeriveRequest
import app.fediferry.api.LockDto
import app.fediferry.api.MediaAssetDto
import app.fediferry.api.PostDto
import app.fediferry.api.PostImport
import app.fediferry.api.PostPatch
import app.fediferry.api.CompleteRequest
import app.fediferry.api.ChannelPatch
import app.fediferry.api.ChannelDto
import app.fediferry.api.ChannelInput
import app.fediferry.api.AuthorizeResponse
import app.fediferry.api.AuthorizeRequest
import kotlinx.serialization.json.JsonObject
import app.fediferry.api.SettingsEntryDto
import app.fediferry.api.SecretInput
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import app.fediferry.api.IngestResult
import app.fediferry.api.Api
import app.fediferry.api.ApiErrorBody
import app.fediferry.api.Changes
import app.fediferry.api.DeviceInfo
import app.fediferry.api.DeviceRegistration
import app.fediferry.api.Health
import app.fediferry.api.ProjectInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A failed call: [status] 0 means the server was not reached at all. */
class ServerException(
    val status: Int,
    val code: String,
    val args: Map<String, String> = emptyMap(),
    cause: Throwable? = null,
    /** Why a post cannot become ready, when that is what failed. */
    val violations: List<Violation> = emptyList(),
) : Exception(code, cause) {
    val unreachable: Boolean get() = status == 0
}

/**
 * Talks to a FediFerry server for one project. The token is sent with every
 * call but [health] and never logged.
 */
class ServerClient(
    baseUrl: String,
    private val token: String,
    private val deviceId: String?,
    http: OkHttpClient,
) {
    private val base: HttpUrl = normalise(baseUrl)
        ?: throw ServerException(0, "client.bad_address", mapOf("address" to baseUrl))

    // Long-polls wait on the server; the read timeout must outlast them.
    private val http = http.newBuilder().readTimeout(LONG_POLL_SECONDS + 15L, TimeUnit.SECONDS).build()

    /** For what the server first has to read page by page elsewhere: a year of a busy account takes a while. */
    private val patient = this.http.newBuilder().readTimeout(3, TimeUnit.MINUTES).build()

    suspend fun health(): Health = get("health", auth = false)

    suspend fun project(): ProjectInfo = get("project")

    suspend fun registerDevice(device: DeviceRegistration): DeviceInfo = post("devices", json.encodeToString(device))

    suspend fun changes(since: Long, waitSeconds: Int = LONG_POLL_SECONDS): Changes =
        get("changes", auth = true, query = mapOf("since" to since.toString(), "wait" to waitSeconds.toString()))

    // --- intake ----------------------------------------------------------------

    /**
     * Sends one share; the server makes it a draft, or adds it to the draft it
     * completes. [shareId] is made on the phone when the share arrives, so a
     * retried upload is recognised and returns the same draft.
     */
    suspend fun ingest(
        shareId: String,
        mode: String,
        link: String?,
        text: String?,
        file: ByteArray?,
        mime: String?,
        capturedAt: Long,
        autoCrop: Boolean = false,
        /** For a picture picked from a feed: its ContentSource name and what the post says. Older servers ignore both. */
        origin: String? = null,
        fields: Map<String, String> = emptyMap(),
    ): IngestResult {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).apply {
            addFormDataPart("mode", mode)
            // The phone's "trim screenshots" setting; the server trims the picture on intake.
            if (autoCrop) addFormDataPart("autoCrop", "true")
            addFormDataPart("capturedAt", capturedAt.toString())
            link?.let { addFormDataPart("link", it) }
            text?.let { addFormDataPart("text", it) }
            origin?.let {
                addFormDataPart("origin", it)
                addFormDataPart("fields", json.encodeToString(fields))
            }
            if (file != null) {
                val type = (mime ?: "application/octet-stream").toMediaTypeOrNull()
                addFormDataPart("file", "share", file.toRequestBody(type))
            }
        }.build()
        return call(request("ingest/$shareId", auth = true).put(body).build())
    }

    // --- posts -----------------------------------------------------------------

    suspend fun posts(vararg stages: String): List<PostDto> = get("posts", query = mapOf("stage" to stages.joinToString(",")))

    suspend fun post(id: String): PostDto = get("posts/$id")

    /** Changes a draft this device holds the lock on; [version] is the one the change was made on. */
    suspend fun patchPost(id: String, version: Long, patch: PostPatch): PostDto =
        call(request("posts/$id", auth = true).header("If-Match", version.toString())
            .method("PATCH", json.encodeToString(patch).toRequestBody(JSON_TYPE)).build())

    suspend fun deletePost(id: String) = sendNoContent("posts/$id", "DELETE")

    /** Takes or renews the edit lock; [force] takes it from another device. */
    suspend fun lockPost(id: String, force: Boolean = false): LockDto =
        call(request("posts/$id/lock", auth = true, query = if (force) mapOf("force" to "true") else emptyMap())
            .post("".toRequestBody(JSON_TYPE)).build())

    suspend fun unlockPost(id: String) = sendNoContent("posts/$id/lock", "DELETE")

    /** Freezes a draft for review; refused with the [ServerException.violations] the channel would not take. */
    suspend fun markReady(id: String, version: Long): PostDto =
        call(request("posts/$id/ready", auth = true).header("If-Match", version.toString()).post("{}".toRequestBody(JSON_TYPE)).build())

    /** Takes a ready post back to draft, as long as it is not scheduled yet. */
    suspend fun backToDraft(id: String): PostDto = post("posts/$id/unready", "{}")

    suspend fun sortForReview(id: String, patch: ReviewPatch): PostDto = send("posts/$id/review", "PATCH", json.encodeToString(patch))

    /**
     * Takes a post from this phone's own project into the server's, as it is.
     * Its pictures must be up already ([uploadMedia]). The same [importId]
     * returns the post the first try made.
     */
    suspend fun importPost(importId: String, post: PostImport): PostDto = send("import/posts/$importId", "PUT", json.encodeToString(post))

    // --- media -----------------------------------------------------------------

    /** The asset the server keeps for content with this hash, or null when it has none. */
    suspend fun mediaBySha(sha256: String): MediaAssetDto? = try {
        get("media/by-hash/$sha256")
    } catch (e: ServerException) {
        if (e.status == 404) null else throw e
    }

    suspend fun uploadMedia(file: ByteArray, mime: String): MediaAssetDto {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "media", file.toRequestBody(mime.toMediaTypeOrNull()))
            .build()
        return call(request("media", auth = true).post(body).build())
    }

    suspend fun reviewFolders(): List<ReviewFolderDto> = get("review/folders")

    suspend fun createReviewFolder(input: ReviewFolderInput): ReviewFolderDto = post("review/folders", json.encodeToString(input))

    suspend fun updateReviewFolder(id: String, input: ReviewFolderInput): ReviewFolderDto =
        send("review/folders/$id", "PATCH", json.encodeToString(input))

    suspend fun deleteReviewFolder(id: String) = sendNoContent("review/folders/$id", "DELETE")

    suspend fun labels(): List<LabelDto> = get("labels")

    // --- publishing --------------------------------------------------------------

    /** Puts a ready post in the queue, moves a planned one, or tries a failed one again. */
    suspend fun plan(id: String, request: PlanRequest): PostDto = post("posts/$id/plan", json.encodeToString(request))

    /** Out of the queue, back to review. */
    suspend fun unplan(id: String): PostDto = post("posts/$id/unplan", "{}")

    suspend fun schedules(): List<ScheduleDto> = get("schedules")

    suspend fun createSchedule(input: ScheduleInput): ScheduleDto = post("schedules", json.encodeToString(input))

    suspend fun updateSchedule(id: String, input: ScheduleInput): ScheduleDto = send("schedules/$id", "PATCH", json.encodeToString(input))

    suspend fun deleteSchedule(id: String) = sendNoContent("schedules/$id", "DELETE")

    /** The latest posts that went out, read live from the channels' instances. */
    suspend fun published(limit: Int = 20): PublishedPage = get("published", query = mapOf("limit" to limit.toString()))

    /** Analyze: every channel's numbers over the last [days] days; a server without the `insights` feature answers 404. */
    suspend fun insights(days: Int): InsightsPage = get("insights", query = mapOf("days" to days.toString()), client = patient)

    suspend fun suggestAlt(postId: String, position: Int, modelId: String? = null): AltSuggestion =
        post("posts/$postId/media/$position/alt-suggestion", json.encodeToString(AltSuggestionRequest(modelId)))

    /** What is used on the channel's instance at the moment, and how much each of [tags] is; an older server answers 404. */
    suspend fun activeHashtags(channelId: String, tags: List<String>): List<ActiveHashtagDto> =
        get("channels/${encode(channelId)}/hashtags", query = mapOf("tags" to tags.joinToString(",")))

    suspend fun searchHashtags(channelId: String, query: String): List<ActiveHashtagDto> =
        get("channels/${encode(channelId)}/hashtags", query = mapOf("q" to query))

    suspend fun suggestHashtags(postId: String, position: Int, known: List<String>, modelId: String? = null): HashtagSuggestions =
        post("posts/$postId/media/$position/hashtag-suggestion", json.encodeToString(HashtagSuggestionRequest(modelId, known)))

    /** A new picture made from [assetId]: cropped and/or cleaned. The original stays as it is. */
    suspend fun derive(assetId: String, request: DeriveRequest): MediaAssetDto = post("media/$assetId/derive", json.encodeToString(request))

    // --- channels --------------------------------------------------------------

    suspend fun channels(): List<ChannelDto> = get("channels")

    suspend fun patchChannel(id: String, patch: ChannelPatch): ChannelDto =
        send("channels/${encode(id)}", "PATCH", json.encodeToString(patch))

    suspend fun deleteChannel(id: String) = sendNoContent("channels/${encode(id)}", "DELETE")

    suspend fun refreshLimits(id: String): ChannelDto = send("channels/${encode(id)}/refresh-limits", "POST", "{}")

    /** A channel with no account yet. */
    suspend fun createChannel(input: ChannelInput): ChannelDto = post("channels", json.encodeToString(input))

    /** Starts signing in to [instance]; the account goes to [channelId], or to a new channel. */
    suspend fun authorizeMastodon(instance: String, redirectUri: String, channelId: String? = null): AuthorizeResponse =
        post("channels/mastodon/authorize", json.encodeToString(AuthorizeRequest(instance, redirectUri, channelId)))

    suspend fun completeMastodon(code: String, state: String): ChannelDto =
        post("channels/mastodon/complete", json.encodeToString(CompleteRequest(code, state)))

    suspend fun importMastodon(
        instance: String,
        accessToken: String,
        channelId: String?,
        clientId: String? = null,
        clientSecret: String? = null,
    ): ChannelDto =
        post("channels/mastodon/import", json.encodeToString(ImportAccountRequest(instance, accessToken, channelId, clientId, clientSecret)))

    // --- project settings ------------------------------------------------------

    suspend fun settings(kind: String): List<SettingsEntryDto> = get("settings/$kind")

    suspend fun putSetting(kind: String, id: String, data: JsonObject): SettingsEntryDto =
        send("settings/$kind/${encode(id)}", "PUT", json.encodeToString(data))

    suspend fun deleteSetting(kind: String, id: String) = sendNoContent("settings/$kind/${encode(id)}", "DELETE")

    suspend fun putSecret(id: String, value: String) =
        sendNoContentWithBody("secrets/${encode(id)}", "PUT", json.encodeToString(SecretInput(value)))

    suspend fun deleteSecret(id: String) = sendNoContent("secrets/${encode(id)}", "DELETE")

    /** An id as one path segment: hashtags and account ids may hold characters a path cannot. */
    private fun encode(id: String): String = java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20")

    private suspend fun sendNoContentWithBody(path: String, method: String, body: String) {
        withContext(Dispatchers.IO) {
            val response = try {
                http.newCall(request(path, auth = true).method(method, body.toRequestBody(JSON_TYPE)).build()).execute()
            } catch (e: IOException) {
                throw ServerException(0, "client.unreachable", mapOf("reason" to (e.message ?: e.javaClass.simpleName)), e)
            }
            response.use { if (!it.isSuccessful) decode<Unit>(it) }
        }
    }

    /** The address of a stored file; fetching it needs the project token, as every call does. */
    fun mediaUrl(assetId: String): String = url("media/$assetId").toString()

    fun thumbnailUrl(assetId: String, width: Int = 400): String = url("media/$assetId/thumb", mapOf("w" to width.toString())).toString()

    private suspend inline fun <reified T> send(path: String, method: String, body: String): T =
        call(request(path, auth = true).method(method, body.toRequestBody(JSON_TYPE)).build())

    private suspend fun sendNoContent(path: String, method: String) {
        withContext(Dispatchers.IO) {
            val response = try {
                http.newCall(request(path, auth = true).method(method, null).build()).execute()
            } catch (e: IOException) {
                throw ServerException(0, "client.unreachable", mapOf("reason" to (e.message ?: e.javaClass.simpleName)), e)
            }
            response.use { if (!it.isSuccessful) decode<Unit>(it) }
        }
    }

    private suspend inline fun <reified T> get(path: String, auth: Boolean = true, query: Map<String, String> = emptyMap(), client: OkHttpClient = http): T =
        call(request(path, auth, query).get().build(), client)

    private suspend inline fun <reified T> post(path: String, body: String): T =
        call(request(path, auth = true).post(body.toRequestBody(JSON_TYPE)).build())

    private fun url(path: String, query: Map<String, String> = emptyMap()): HttpUrl =
        base.newBuilder().addPathSegments(Api.PREFIX.trimStart('/')).addEncodedPathSegments(path)
            .apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()

    private fun request(path: String, auth: Boolean, query: Map<String, String> = emptyMap()): Request.Builder {
        val url = url(path, query)
        return Request.Builder().url(url).apply {
            if (auth) header("Authorization", "Bearer $token")
            deviceId?.let { header(Api.DEVICE_HEADER, it) }
        }
    }

    private suspend inline fun <reified T> call(request: Request, client: OkHttpClient = http): T = withContext(Dispatchers.IO) {
        val response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw ServerException(0, "client.unreachable", mapOf("reason" to (e.message ?: e.javaClass.simpleName)), e)
        }
        response.use { decode<T>(it) }
    }

    private inline fun <reified T> decode(response: Response): T {
        val body = response.body.string()
        if (!response.isSuccessful) {
            val error = runCatching { json.decodeFromString<ApiErrorBody>(body) }.getOrNull()
            throw ServerException(response.code, error?.code ?: "http.${response.code}", error?.args.orEmpty(), violations = error?.violations.orEmpty())
        }
        return try {
            json.decodeFromString(body)
        } catch (e: Exception) {
            throw ServerException(response.code, "client.unreadable", cause = e)
        }
    }

    companion object {
        const val LONG_POLL_SECONDS = 25
        private val JSON_TYPE = "application/json".toMediaType()
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /** "fediferry.example.org" or "http://10.0.2.2:8080/" → a base URL; null when it is not one. */
        fun normalise(address: String): HttpUrl? {
            val trimmed = address.trim().trimEnd('/')
            if (trimmed.isEmpty()) return null
            val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
            return withScheme.toHttpUrlOrNull()
        }
    }
}
