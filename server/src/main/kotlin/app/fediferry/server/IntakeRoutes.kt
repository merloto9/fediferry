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

import app.fediferry.data.model.ContentSource
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json

/** Media and the share intake, under the authenticated API. */
fun Route.intakeRoutes(services: Services) {
    val media = services.media
    val intake = services.intake

    // --- media ---------------------------------------------------------------

    post("/media") {
        val upload = receiveUpload(call) { _, _ -> }.upload ?: throw ApiException.badRequest("file")
        val asset = media.store(call.projectId(), upload.bytes, upload.mime)
        call.respond(MediaStore.assetDto(asset))
    }

    /** Whether the server has this content already, so a client can skip the upload. */
    get("/media/by-hash/{sha}") {
        val asset = media.bySha(call.projectId(), call.parameters["sha"].orEmpty()) ?: throw ApiException.notFound("media")
        call.respond(MediaStore.assetDto(asset))
    }

    get("/media/{id}") {
        val projectId = call.projectId()
        val asset = media.byId(projectId, call.parameters["id"].orEmpty()) ?: throw ApiException.notFound("media")
        call.immutable(asset.sha256)
        call.response.header(HttpHeaders.ContentType, asset.mime)
        call.respondFile(media.file(projectId, asset.sha256))
    }

    get("/media/{id}/thumb") {
        val projectId = call.projectId()
        val asset = media.byId(projectId, call.parameters["id"].orEmpty()) ?: throw ApiException.notFound("media")
        val width = call.request.queryParameters["w"]?.toIntOrNull() ?: 400
        val thumb = media.thumbnail(projectId, asset, width) ?: throw ApiException.notFound("thumbnail")
        call.immutable(asset.sha256 + "-" + width)
        call.response.header(HttpHeaders.ContentType, ContentType.Image.JPEG.toString())
        call.respondFile(thumb)
    }

    // --- intake --------------------------------------------------------------

    /**
     * One share from a phone — a picture, a link, a text, or a link and a
     * picture — made a draft. Multipart fields: `file` (optional), `link`,
     * `text`, `mode`, `capturedAt`, and for a picture picked from a feed
     * `origin` and `fields` (a JSON object). Repeating the same share id returns the
     * first result.
     */
    put("/ingest/{shareId}") {
        val shareId = call.parameters["shareId"].orEmpty()
        if (shareId.isBlank() || shareId.length > 64) throw ApiException.badRequest("share_id")
        val form = mutableMapOf<String, String>()
        val received = receiveUpload(call) { name, value -> form[name] = value }
        val result = intake.ingest(
            projectId = call.projectId(),
            deviceId = call.deviceId(),
            clientShareId = shareId,
            link = form["link"],
            text = form["text"],
            upload = received.upload,
            capturedAt = form["capturedAt"]?.toLongOrNull(),
            autoCrop = form["autoCrop"] == "true",
            picked = ContentSource.fromName(form["origin"])?.let { Intake.Picked(it, pickedFields(it, form["fields"])) },
        )
        call.respond(if (result.replayed) HttpStatusCode.OK else HttpStatusCode.Created, result)
    }
}

/** The fields [source] declares, out of what the phone sent; anything else is dropped. */
private fun pickedFields(source: ContentSource, sent: String?): Map<String, String> =
    runCatching { Json.decodeFromString<Map<String, String>>(sent.orEmpty()) }.getOrDefault(emptyMap())
        .filterKeys { it in source.fieldNames }

private class Received(val upload: Upload?)

/** Reads a multipart body: the `file` part as an [Upload], every other field through [field]. */
private suspend fun receiveUpload(
    call: io.ktor.server.application.ApplicationCall,
    field: (String, String) -> Unit,
): Received {
    var upload: Upload? = null
    call.receiveMultipart(formFieldLimit = MediaStore.MAX_BYTES.toLong()).forEachPart { part ->
        when (part) {
            is PartData.FileItem -> if (part.name == "file") {
                val bytes = part.provider().readRemaining().readByteArray()
                val mime = part.contentType?.withoutParameters()?.toString() ?: "application/octet-stream"
                upload = Upload(bytes, mime)
            }
            is PartData.FormItem -> field(part.name.orEmpty(), part.value)
            else -> Unit
        }
        part.dispose()
    }
    return Received(upload)
}

/** Content named by its hash never changes, so clients may keep it forever. */
private fun io.ktor.server.application.ApplicationCall.immutable(etag: String) {
    response.header(HttpHeaders.ETag, "\"$etag\"")
    response.header(HttpHeaders.CacheControl, "private, max-age=31536000, immutable")
}
