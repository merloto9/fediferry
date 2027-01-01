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
package app.fediferry.ui

import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import app.fediferry.R
import app.fediferry.insights.Period
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun dayText(day: LocalDate): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(LocalConfiguration.current.locales[0]).format(day)

/** Any first and last day within the last year. The picker counts in UTC midnights. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RangeDialog(range: ClosedRange<LocalDate>, today: LocalDate, onDismiss: () -> Unit, onPick: (Period) -> Unit) {
    fun millis(day: LocalDate) = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun day(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    val earliest = Period.earliest(today)
    val picker = rememberDateRangePickerState(
        initialSelectedStartDateMillis = millis(range.start),
        initialSelectedEndDateMillis = millis(range.endInclusive),
        yearRange = earliest.year..today.year,
        selectableDates = remember(today) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = day(utcTimeMillis) in earliest..today
                override fun isSelectableYear(year: Int) = year in earliest.year..today.year
            }
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = picker.selectedStartDateMillis != null,
                onClick = {
                    val from = picker.selectedStartDateMillis?.let(::day) ?: return@TextButton
                    // Only one day picked: that day.
                    onPick(Period.Custom(from, picker.selectedEndDateMillis?.let(::day) ?: from))
                },
            ) { Text(stringResource(R.string.analyze_range_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.analyze_range_cancel)) } },
    ) {
        DateRangePicker(state = picker, modifier = Modifier.weight(1f))
    }
}
