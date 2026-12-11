// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import java.time.LocalDate
import java.time.LocalDateTime

/** Detailseite der Wetter-Scope: ein Tag oder eine Stunde. [encode]/[decode] für das Speichern des Zustands. */
sealed class WeatherDetailPage {
    data class Day(val date: LocalDate) : WeatherDetailPage()
    data class Hour(val time: LocalDateTime) : WeatherDetailPage()

    fun encode(): String = when (this) {
        is Day -> "d:$date"
        is Hour -> "h:$time"
    }

    companion object {
        fun decode(text: String): WeatherDetailPage? = runCatching {
            when {
                text.startsWith("d:") -> Day(LocalDate.parse(text.substring(2)))
                text.startsWith("h:") -> Hour(LocalDateTime.parse(text.substring(2)))
                else -> null
            }
        }.getOrNull()
    }
}

/** Blättern zwischen Detailseiten: Tage ab heute, Stunden ab heute 0 Uhr, jeweils in Reihenfolge der Vorhersage. */
object DetailNavigation {

    fun days(forecast: ForecastData, today: LocalDate): List<LocalDate> =
        forecast.days.map { it.date }.filter { !it.isBefore(today) }

    fun hours(forecast: ForecastData, today: LocalDate): List<LocalDateTime> =
        forecast.hours.map { it.time }.filter { !it.toLocalDate().isBefore(today) }

    fun <T> previous(list: List<T>, current: T): T? = list.indexOf(current).let { if (it > 0) list[it - 1] else null }

    fun <T> next(list: List<T>, current: T): T? = list.indexOf(current).let { if (it >= 0 && it < list.lastIndex) list[it + 1] else null }

    /** Vorherige bzw. nächste Seite gleicher Art; `null` am Rand oder wenn die Seite nicht (mehr) in der Vorhersage liegt. */
    fun neighbor(page: WeatherDetailPage, forecast: ForecastData, today: LocalDate, forward: Boolean): WeatherDetailPage? = when (page) {
        is WeatherDetailPage.Day -> days(forecast, today).let { if (forward) next(it, page.date) else previous(it, page.date) }
            ?.let { WeatherDetailPage.Day(it) }
        is WeatherDetailPage.Hour -> hours(forecast, today).let { if (forward) next(it, page.time) else previous(it, page.time) }
            ?.let { WeatherDetailPage.Hour(it) }
    }

    /**
     * Stunden um [time] für den Verlauf auf der Stundenseite: [before] Stunden davor, [after] danach, am Anfang oder
     * Ende der Vorhersage zum Rand hin verschoben, damit immer gleich viele Stunden gezeigt werden.
     */
    fun contextHours(hours: List<HourPoint>, time: LocalDateTime, before: Int = 6, after: Int = 17): List<HourPoint> {
        val index = hours.indexOfFirst { it.time == time }
        if (index < 0) return emptyList()
        val size = before + after + 1
        var start = (index - before).coerceAtLeast(0)
        val end = (start + size).coerceAtMost(hours.size)
        start = (end - size).coerceAtLeast(0)
        return hours.subList(start, end)
    }
}
