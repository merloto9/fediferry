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
package app.fediferry.insights

import app.fediferry.channel.ChannelAccess
import app.fediferry.channel.ChannelInsights
import app.fediferry.channel.ChannelReading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Each channel's last reading, so the next one fetches only what is new.
 * The numbers are never answered from here alone: every [read] asks the
 * platform.
 *
 * Kept in memory, and in [file] where one is given. The server gives none:
 * it keeps no post once it is out, and so not its text either.
 */
class ReadingCache(private val file: File? = null, private val clock: () -> Long = System::currentTimeMillis) {

    @Serializable
    private data class Held(val instance: String, val accountId: String, val reading: ChannelReading)

    private val json = Json { ignoreUnknownKeys = true }
    private val held = ConcurrentHashMap<String, Held>()
    private val reading = ConcurrentHashMap<String, Mutex>()
    private val fileLock = Mutex()
    private var loaded = file == null

    /** Reads the channel [key]. Two phones asking at once read it one after the other, the second only what is new. */
    suspend fun read(key: String, reader: ChannelInsights, access: ChannelAccess, since: Long): ChannelReading {
        load()
        return reading.getOrPut(key) { Mutex() }.withLock {
            // A channel signed in to another account starts over.
            val known = held[key]?.takeIf { it.instance == access.instance && it.accountId == access.remoteAccountId }?.reading
            reader.read(access, since, known).also { held[key] = Held(access.instance, access.remoteAccountId, trimmed(it)) }
        }
    }

    /** After a round of reads: forgets every channel under [prefix] that is not in [keys], and writes the file. */
    suspend fun settle(prefix: String, keys: Set<String>) {
        held.keys.filter { it.startsWith(prefix) && it !in keys }.forEach { held.remove(it); reading.remove(it) }
        val target = file ?: return
        fileLock.withLock {
            withContext(Dispatchers.IO) {
                // Only a cache: when it cannot be written, the next start reads in full.
                runCatching {
                    target.parentFile?.mkdirs()
                    val next = File(target.parentFile, target.name + ".new")
                    next.writeText(json.encodeToString(held.toMap()))
                    next.renameTo(target)
                }
            }
        }
    }

    private suspend fun load() = fileLock.withLock {
        if (loaded) return@withLock
        withContext(Dispatchers.IO) {
            runCatching { json.decodeFromString<Map<String, Held>>(file!!.readText()) }.onSuccess { held.putAll(it) }
        }
        loaded = true
    }

    private fun trimmed(reading: ChannelReading): ChannelReading {
        val oldest = clock() - KEEP_MS
        return reading.copy(
            interactions = reading.interactions.filter { it.at >= oldest },
            interactionsSince = reading.interactionsSince.coerceAtLeast(oldest),
        )
    }

    companion object {
        /** The longest period Analyze can be asked for. */
        const val MAX_DAYS = 365
        private const val KEEP_MS = (MAX_DAYS + 1) * 24 * 60 * 60 * 1000L
    }
}
