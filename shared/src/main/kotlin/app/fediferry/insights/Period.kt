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

import java.time.LocalDate
import java.time.ZoneId

/** The time Analyze looks at: whole days in the viewer's zone, today included. */
sealed interface Period {

    /** The first and the last day, both included. */
    fun range(today: LocalDate): ClosedRange<LocalDate>

    /** Today and the days before it, [days] in all. */
    data class Last(val days: Int) : Period {
        override fun range(today: LocalDate) = today.minusDays(days - 1L)..today
    }

    data object ThisMonth : Period {
        override fun range(today: LocalDate) = today.withDayOfMonth(1)..today
    }

    data object LastMonth : Period {
        override fun range(today: LocalDate) = today.withDayOfMonth(1).let { it.minusMonths(1)..it.minusDays(1) }
    }

    data class Custom(val from: LocalDate, val to: LocalDate) : Period {
        override fun range(today: LocalDate) = from..to
    }

    /** When it starts, in epoch millis. */
    fun start(today: LocalDate, zone: ZoneId): Long = range(today).start.atStartOfDay(zone).toInstant().toEpochMilli()

    /** How many times 24 hours back from [now] a reading has to go to cover it. */
    fun daysBack(now: Long, today: LocalDate, zone: ZoneId): Int {
        val back = now - start(today, zone)
        return ((back + DAY_MS - 1) / DAY_MS).toInt().coerceIn(1, ReadingCache.MAX_DAYS)
    }

    companion object {
        private const val DAY_MS = 24 * 60 * 60 * 1000L

        /** The first day a period may start on: a reading reaches [ReadingCache.MAX_DAYS] times 24 hours back. */
        fun earliest(today: LocalDate): LocalDate = today.minusDays(ReadingCache.MAX_DAYS - 1L)
    }
}
