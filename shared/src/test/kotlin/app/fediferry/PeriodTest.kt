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

import app.fediferry.insights.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class PeriodTest {

    private val berlin = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 3, 30)

    @Test
    fun `periods are whole days, today included`() {
        assertEquals(LocalDate.of(2026, 3, 24)..today, Period.Last(7).range(today))
        assertEquals(LocalDate.of(2026, 3, 1)..today, Period.ThisMonth.range(today))
        assertEquals(LocalDate.of(2026, 2, 1)..LocalDate.of(2026, 2, 28), Period.LastMonth.range(today))
    }

    @Test
    fun `a reading covers the period, also over a change of the clocks and a full year`() {
        listOf(today, LocalDate.of(2026, 10, 26), LocalDate.of(2026, 7, 1)).forEach { day ->
            listOf(Period.Last(7), Period.Last(90), Period.Last(365), Period.LastMonth, Period.Custom(Period.earliest(day), day)).forEach { period ->
                listOf(0, 12, 23).forEach { hour ->
                    val now = LocalDateTime.of(day, java.time.LocalTime.of(hour, 59)).atZone(berlin).toInstant().toEpochMilli()
                    val since = now - period.daysBack(now, day, berlin) * 86_400_000L
                    assertTrue("$period on $day at $hour", since <= period.start(day, berlin))
                }
            }
        }
    }
}
