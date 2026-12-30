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
package app.fediferry.analyze

import android.content.Context
import app.fediferry.api.ChannelDto
import app.fediferry.api.InsightsPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** The numbers Analyze showed last, and when they were read. */
@Serializable
data class ShelvedInsights(
    /** Whose they are: [app.fediferry.backend.PostBackend.key]. */
    val project: String,
    val readAt: Long,
    val page: InsightsPage,
    val channels: List<ChannelDto>,
)

/**
 * Keeps [ShelvedInsights] over a restart of the app, so Analyze opens with
 * numbers instead of a loading screen. One file for the project in use:
 * another project's numbers are replaced, never shown. In the cache folder,
 * since all of it can be read again.
 */
class InsightsShelf(context: Context, name: String = "shown") {

    private val file = File(context.cacheDir, "insights/$name.json")
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(project: String): ShelvedInsights? = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<ShelvedInsights>(file.readText()) }.getOrNull()?.takeIf { it.project == project }
    }

    suspend fun save(shown: ShelvedInsights) = withContext(Dispatchers.IO) {
        // Without it, the next start shows the loading screen; nothing worse.
        runCatching {
            file.parentFile?.mkdirs()
            val next = File(file.parentFile, file.name + ".new")
            next.writeText(json.encodeToString(shown))
            next.renameTo(file)
        }
        Unit
    }
}
