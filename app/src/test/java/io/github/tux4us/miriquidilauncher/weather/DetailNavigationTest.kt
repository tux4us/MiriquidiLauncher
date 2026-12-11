// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Blättern zwischen den Detailseiten der Wetter-Scope (2026-12-11). */
class DetailNavigationTest {

    private val today = LocalDate.of(2026, 12, 11)
    private val start = today.minusDays(1).atStartOfDay()

    private fun hour(t: LocalDateTime) = HourPoint(t, 1.0, 1.0, 0.0, 0, 3, 5.0, 10.0, 200.0, 0.0, 1000.0, 0.0)

    private fun day(d: LocalDate) = DayPoint(d, 0.0, 5.0, 3, 0, 5.0, 10.0, 1.0, 60.0, null, null)

    private val forecast = ForecastData(
        3600,
        CurrentWeather(1.0, 1.0, 80, 0.0, 3, 1000.0, 5.0, 200.0, 10.0, 0.0, true),
        (0 until 72).map { hour(start.plusHours(it.toLong())) },
        (0 until 3).map { day(today.minusDays(1).plusDays(it.toLong())) },
    )

    @Test fun dayNeighborsSkipYesterday() {
        val first = WeatherDetailPage.Day(today)
        assertNull(DetailNavigation.neighbor(first, forecast, today, forward = false))
        assertEquals(WeatherDetailPage.Day(today.plusDays(1)), DetailNavigation.neighbor(first, forecast, today, forward = true))
        assertNull(DetailNavigation.neighbor(WeatherDetailPage.Day(today.plusDays(1)), forecast, today, forward = true))
    }

    @Test fun hourNeighborsCrossMidnight() {
        val late = WeatherDetailPage.Hour(today.atTime(23, 0))
        assertEquals(WeatherDetailPage.Hour(today.plusDays(1).atStartOfDay()), DetailNavigation.neighbor(late, forecast, today, forward = true))
        assertNull(DetailNavigation.neighbor(WeatherDetailPage.Hour(today.atStartOfDay()), forecast, today, forward = false))
        // Unbekannte Stunde (nicht in der Vorhersage): kein Nachbar.
        assertNull(DetailNavigation.neighbor(WeatherDetailPage.Hour(today.atTime(10, 30)), forecast, today, forward = true))
    }

    @Test fun contextHoursAreShiftedAtEdges() {
        val hours = forecast.hours
        val mid = DetailNavigation.contextHours(hours, today.atTime(12, 0))
        assertEquals(24, mid.size)
        assertEquals(today.atTime(6, 0), mid.first().time)
        val begin = DetailNavigation.contextHours(hours, start.plusHours(2))
        assertEquals(start, begin.first().time)
        assertEquals(24, begin.size)
        val end = DetailNavigation.contextHours(hours, hours.last().time)
        assertEquals(hours.last().time, end.last().time)
        assertEquals(24, end.size)
        assertEquals(emptyList<HourPoint>(), DetailNavigation.contextHours(hours, today.atTime(12, 30)))
    }

    @Test fun pageCodec() {
        listOf(WeatherDetailPage.Day(today), WeatherDetailPage.Hour(today.atTime(14, 0))).forEach {
            assertEquals(it, WeatherDetailPage.decode(it.encode()))
        }
        assertNull(WeatherDetailPage.decode("x:1"))
        assertNull(WeatherDetailPage.decode("d:kein-datum"))
    }
}
