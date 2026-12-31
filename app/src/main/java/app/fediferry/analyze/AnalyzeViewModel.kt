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

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.fediferry.api.ChannelDto
import app.fediferry.api.InsightsPage
import app.fediferry.backend.ScreenCache
import app.fediferry.client.ServerException
import app.fediferry.di.ServiceLocator
import app.fediferry.insights.Period
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Why there are no numbers to show. */
enum class AnalyzeProblem { UNREADABLE, SERVER_TOO_OLD }

data class AnalyzeState(
    val period: Period = Period.Last(30),
    /** One channel, or null for all of them together. */
    val channelId: String? = null,
    /** What was read last; it may reach further back than [period], or not as far while that is being read. */
    val page: InsightsPage? = null,
    /** When [page] was read. */
    val readAt: Long? = null,
    val channels: List<ChannelDto> = emptyList(),
    val loading: Boolean = false,
    val problem: AnalyzeProblem? = null,
) {
    fun nameOf(channelId: String): String = channels.firstOrNull { it.id == channelId }?.name ?: channelId
}

/**
 * Analyze: reads the numbers through the backend, which reads them from the
 * channels' platforms. Platform-neutral: it only sees `api` types, and leaves
 * the arithmetic to [app.fediferry.insights.Analysis].
 */
class AnalyzeViewModel(app: Application) : AndroidViewModel(app) {

    private val backend get() = ServiceLocator.backend(getApplication())
    private val shelf = InsightsShelf(app)

    // The last reading shows at once; a new one is fetched behind it.
    private val _state = MutableStateFlow(ScreenCache.get<AnalyzeState>(backend, SCREEN)?.copy(loading = false, problem = null) ?: AnalyzeState())
    val state: StateFlow<AnalyzeState> = _state

    private var opening: Job? = null
    private var reading: Job? = null

    /** How far back the running [reading] goes. */
    private var readingDays = 0

    /** Reads again when the space opens, unless it was read a moment ago. */
    fun start() {
        if (opening?.isActive == true) return
        opening = viewModelScope.launch {
            if (_state.value.page == null) {
                shelf.load(backend.key)?.let { kept ->
                    _state.update { if (it.page == null) it.copy(page = kept.page, channels = kept.channels, readAt = kept.readAt) else it }
                }
            }
            readIfNeeded()
        }
    }

    fun setPeriod(period: Period) {
        if (period == _state.value.period) return
        _state.update { it.copy(period = period) }
        readIfNeeded()
    }

    fun setChannel(channelId: String?) = _state.update { it.copy(channelId = channelId) }

    fun refresh() {
        reading?.cancel()
        val days = daysNeeded().coerceAtLeast(LEAST_DAYS)
        readingDays = days
        _state.update { it.copy(loading = true, problem = null) }
        reading = viewModelScope.launch {
            val api = backend
            try {
                val (page, channels) = coroutineScope {
                    val channels = async { runCatching { api.channels() }.getOrNull() }
                    api.insights(days) to channels.await()
                }
                val readAt = System.currentTimeMillis()
                _state.update { s ->
                    // A channel that is gone is no longer a choice.
                    val chosen = s.channelId?.takeIf { id -> page.channels.any { it.channelId == id } }
                    s.copy(page = page, readAt = readAt, channels = channels ?: s.channels, channelId = chosen, loading = false)
                }
                ScreenCache.put(api, SCREEN, _state.value)
                shelf.save(ShelvedInsights(api.key, readAt, page, _state.value.channels))
            } catch (e: CancellationException) {
                // Another reading took over; what the screen says is up to that one.
                throw e
            } catch (e: Exception) {
                // A server from before Analyze has no such address.
                val tooOld = e is ServerException && e.status == 404
                _state.update { it.copy(loading = false, problem = if (tooOld) AnalyzeProblem.SERVER_TOO_OLD else AnalyzeProblem.UNREADABLE) }
            }
        }
    }

    /** Reads unless the numbers there are, or the ones on their way, cover the period and are fresh. */
    private fun readIfNeeded() {
        val s = _state.value
        val covered = if (s.loading) {
            readingDays >= daysNeeded()
        } else {
            val zone = ZoneId.systemDefault()
            val age = System.currentTimeMillis() - (s.readAt ?: 0)
            s.page != null && s.problem == null && age in 0 until FRESH_MS && s.page.since <= s.period.start(LocalDate.now(zone), zone)
        }
        if (!covered) refresh()
    }

    private fun daysNeeded(): Int {
        val zone = ZoneId.systemDefault()
        return _state.value.period.daysBack(System.currentTimeMillis(), LocalDate.now(zone), zone)
    }

    private companion object {
        const val SCREEN = "analyze"

        /** Read at least this far back, so the shorter periods switch without waiting. */
        const val LEAST_DAYS = 31
        const val FRESH_MS = 60_000L
    }
}
