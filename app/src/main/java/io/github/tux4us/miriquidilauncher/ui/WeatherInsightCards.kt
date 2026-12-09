// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.weather.HourPoint
import io.github.tux4us.miriquidilauncher.weather.WeatherInsights
import io.github.tux4us.miriquidilauncher.weather.WeatherMath
import io.github.tux4us.miriquidilauncher.weather.WeatherReport
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

// Karten und Hilfen für die Auswertungen aus WeatherInsights (Zusammenfassung, Luftdruck, UV).

/** Uhrzeit; liegt sie nicht am Tag [today], steht der Wochentag davor. */
internal fun timeLabel(time: LocalDateTime, today: LocalDate): String =
    if (time.toLocalDate() == today) {
        time.format(TimeFormat)
    } else {
        time.format(DateTimeFormatter.ofPattern("EEE HH:mm", Locale.getDefault()))
    }

/** Regen in der nächsten Stunde nach der 15-Minuten-Vorhersage: Aussage in einem Satz und Niederschlag je 15 Minuten. */
@Composable
internal fun RainSoonCard(soon: WeatherInsights.RainSoon) {
    val units = LocalWeatherUnits.current
    val total = units.precipText(soon.totalMm)
    val headline = when (soon.state) {
        WeatherInsights.SoonState.DRY -> stringResource(R.string.weather_soon_dry)
        WeatherInsights.SoonState.RAINING_NOW ->
            soon.minutesToEnd?.let { stringResource(R.string.weather_soon_now_until, it, total) }
                ?: stringResource(R.string.weather_soon_now_ongoing, total)
        WeatherInsights.SoonState.STARTS_LATER ->
            soon.minutesToEnd?.let { end -> stringResource(R.string.weather_soon_starts, soon.minutesToStart ?: 0, (end - (soon.minutesToStart ?: 0)).coerceAtLeast(1), total) }
                ?: stringResource(R.string.weather_soon_starts_ongoing, soon.minutesToStart ?: 0, total)
    }
    SectionCard(stringResource(R.string.weather_section_rain_soon), info = stringResource(R.string.weather_soon_note)) {
        Text(headline)
        if (soon.state != WeatherInsights.SoonState.DRY) {
            val chartTitle = stringResource(R.string.weather_soon_chart, units.precip.symbol)
            Text(chartTitle, style = MaterialTheme.typography.labelMedium)
            PrecipitationChart(
                values = soon.steps,
                description = "$chartTitle: $total",
                minScale = 0.5,
                labelOf = { units.precipNumber(it) },
            )
        }
    }
}

/** Zusammenfassung der nächsten 24 Stunden in wenigen Sätzen: Niederschlag, Temperatur, Böen, Wind, UV. */
@Composable
internal fun SummaryCard(report: WeatherReport, hourStart: LocalDateTime) {
    val hours = report.forecast.hours
    val today = hourStart.toLocalDate()
    val dirs = stringArrayResource(R.array.weather_wind_dirs)
    val upcoming = remember(report, hourStart) { hours.filter { !it.time.isBefore(hourStart) }.take(24) }
    val rain = remember(report, hourStart) { WeatherInsights.rainOutlook(hours, hourStart) }
    val extremes = remember(upcoming) { WeatherInsights.extremes(upcoming) }
    val wind = remember(upcoming) { WeatherInsights.windOutlook(upcoming) }
    val fog = remember(report, hourStart) { WeatherInsights.lowVisibilityWindow(hours, hourStart) }
    val units = LocalWeatherUnits.current
    SectionCard(stringResource(R.string.weather_section_summary), info = stringResource(R.string.weather_sum_note)) {
        val first = rain.first
        if (first == null) {
            Text(stringResource(R.string.weather_sum_dry))
        } else if (rain.state == WeatherInsights.RainState.RAINING_NOW) {
            if (rain.endsWithinHorizon) {
                Text(stringResource(R.string.weather_sum_rain_now_until, timeLabel(first.end, today), units.precipText(first.totalMm)))
            } else {
                Text(stringResource(R.string.weather_sum_rain_now_ongoing, units.precipText(first.totalMm)))
            }
        } else {
            if (rain.endsWithinHorizon) {
                Text(
                    stringResource(
                        R.string.weather_sum_rain_later,
                        timeLabel(first.start, today), timeLabel(first.end, today), units.precipText(first.totalMm),
                    ),
                )
            } else {
                Text(stringResource(R.string.weather_sum_rain_later_ongoing, timeLabel(first.start, today), units.precipText(first.totalMm)))
            }
        }
        rain.next?.let { Text(stringResource(R.string.weather_sum_rain_next, timeLabel(it.start, today))) }
        extremes?.let { e ->
            Text(
                stringResource(
                    R.string.weather_sum_temp,
                    units.tempNumber(e.max.temperature), timeLabel(e.max.time, today),
                    units.tempNumber(e.min.temperature), timeLabel(e.min.time, today),
                ),
            )
        }
        wind?.let { w ->
            if (w.strongGust) {
                Text(
                    stringResource(
                        R.string.weather_sum_gust,
                        units.speedText(w.peakGust.windGusts), timeLabel(w.peakGust.time, today),
                        WeatherMath.beaufort(w.peakGust.windGusts).toString(),
                    ),
                )
            }
            if (w.directionShift) {
                Text(
                    stringResource(
                        R.string.weather_sum_wind_shift,
                        dirs[WeatherMath.compassIndex(w.fromDegrees)], dirs[WeatherMath.compassIndex(w.toDegrees)],
                    ),
                )
            }
        }
        fog?.let { f ->
            Text(
                stringResource(
                    R.string.weather_sum_visibility,
                    timeLabel(f.start, today), timeLabel(f.end, today),
                    f.minVisibilityM.roundToInt().toString(), timeLabel(f.minTime, today),
                ),
            )
        }
    }
}

/** Luftdruckverlauf der nächsten 24 Stunden mit Tendenz. */
@Composable
internal fun PressureCard(outlook: WeatherInsights.PressureOutlook) {
    val labels = outlook.times.mapIndexed { i, t -> if (i % 6 == 0) t.format(TimeFormat) else "" }
    val units = LocalWeatherUnits.current
    val title = stringResource(R.string.weather_pressure_chart, units.pressure.symbol)
    SectionCard(stringResource(R.string.weather_section_pressure), info = stringResource(R.string.weather_pressure_note)) {
        Text(title, style = MaterialTheme.typography.labelMedium)
        TemperatureChart(
            values = outlook.values,
            labels = labels,
            description = title + ": " + units.pressureNumber(outlook.values.min()) + " – " + units.pressureNumber(outlook.values.max()),
            unit = "",
            lineColor = Color(0xFFA5D6A7),
            labelOf = { units.pressureNumber(it) },
        )
        val change = units.pressureDeltaText(outlook.changeAhead)
        Text(
            stringResource(
                when (outlook.trend) {
                    WeatherInsights.PressureTrend.RISING -> R.string.weather_pressure_trend_rising
                    WeatherInsights.PressureTrend.STEADY -> R.string.weather_pressure_trend_steady
                    WeatherInsights.PressureTrend.FALLING -> R.string.weather_pressure_trend_falling
                },
                change,
            ),
            fontWeight = FontWeight.Medium,
        )
        outlook.change3hPast?.let { Text(stringResource(R.string.weather_pressure_past, units.pressureDeltaText(it))) }
    }
}

/** `true`, wenn die UV-Karte etwas zu zeigen hat: UV ab 3 in 24 Stunden oder heute ein UV-Index ab 0,5. */
internal fun hasUv(report: WeatherReport, now: LocalDateTime): Boolean {
    val hourStart = now.withMinute(0).withSecond(0).withNano(0)
    return WeatherInsights.uvWindow(report.forecast.hours, hourStart) != null ||
        report.forecast.hours.any { it.time.toLocalDate() == now.toLocalDate() && it.uvIndex >= 0.5 }
}

/** UV-Index: Fenster ab UV 3 (Sonnenschutz), Spitzenwert heute und Verlauf nach Stunden (antippen für Hinweise). */
@Composable
internal fun UvCard(report: WeatherReport, now: LocalDateTime, onDetail: (DetailContent) -> Unit) {
    val context = LocalContext.current
    val uvLevels = stringArrayResource(R.array.weather_uv_levels)
    val uvAdvice = stringArrayResource(R.array.weather_uv_advice)
    val today = now.toLocalDate()
    val hourStart = now.withMinute(0).withSecond(0).withNano(0)
    val window = remember(report, hourStart) { WeatherInsights.uvWindow(report.forecast.hours, hourStart) }
    SectionCard(stringResource(R.string.weather_section_uv), info = stringResource(R.string.weather_uv_note)) {
        if (window != null) {
            Text(
                stringResource(
                    R.string.weather_uv_window,
                    timeLabel(window.start, today), timeLabel(window.end, today),
                    oneDecimal(window.peakUv), timeLabel(window.peakTime, today),
                ),
                fontWeight = FontWeight.Medium,
            )
        } else {
            Text(stringResource(R.string.weather_uv_none))
        }
        val uvHours = report.forecast.hours.filter { it.time.toLocalDate() == today && it.uvIndex >= 0.5 }
        if (uvHours.isEmpty()) {
            Text(stringResource(R.string.weather_uv_none_today))
            return@SectionCard
        }
        val peak = uvHours.maxBy { it.uvIndex }
        Text(stringResource(R.string.weather_uv_peak, oneDecimal(peak.uvIndex), peak.time.format(TimeFormat)))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            uvHours.forEach { h ->
                val level = WeatherMath.uvLevel(h.uvIndex)
                Column(
                    modifier = Modifier
                        .width(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onDetail(
                                DetailContent(
                                    context.getString(R.string.weather_uv_dialog_title, h.time.format(TimeFormat), oneDecimal(h.uvIndex), uvLevels[level]),
                                    listOf(uvAdvice[level], context.getString(R.string.weather_bio_disclaimer)),
                                ),
                            )
                        }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(h.time.format(TimeFormat), style = MaterialTheme.typography.labelSmall, color = WeatherTextMuted)
                    Text(oneDecimal(h.uvIndex), fontWeight = FontWeight.Medium)
                    Box(Modifier.size(10.dp).clip(CircleShape).background(levelColor(level, 5)))
                }
            }
        }
        if (WeatherMath.uvLevel(peak.uvIndex) >= 2) {
            Text(uvAdvice[WeatherMath.uvLevel(peak.uvIndex)], style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
        }
    }
}

/** Schnee, Schneehöhe und Nullgradgrenze der nächsten 24 Stunden (nur bei Schnee, Schneedecke oder Frostnähe). */
@Composable
internal fun SnowCard(outlook: WeatherInsights.SnowOutlook, today: LocalDate) {
    val units = LocalWeatherUnits.current
    SectionCard(stringResource(R.string.weather_section_snow), info = stringResource(R.string.weather_snow_note)) {
        if (outlook.snowfallCm > 0.0) Text(stringResource(R.string.weather_snow_fall, oneDecimal(outlook.snowfallCm)))
        if (outlook.maxSnowDepthM >= 0.01) {
            Text(stringResource(R.string.weather_snow_depth, (outlook.maxSnowDepthM * 100.0).roundToInt().toString()))
        }
        val low = outlook.freezingMinM
        val high = outlook.freezingMaxM
        if (low != null && high != null) {
            val a = roundTo50(low)
            val b = roundTo50(high)
            Text(
                if (a == b) {
                    stringResource(R.string.weather_snow_freezing_single, a.toString())
                } else {
                    stringResource(R.string.weather_snow_freezing, a.toString(), b.toString())
                },
            )
        }
        Text(
            stringResource(
                R.string.weather_snow_coldest,
                units.tempNumber(outlook.coldest.temperature), timeLabel(outlook.coldest.time, today),
            ),
        )
        if (outlook.coldest.temperature < 0.0) Text(stringResource(R.string.weather_snow_frost), fontWeight = FontWeight.Medium)
    }
}

/** Rundet auf 50 m (die Nullgradgrenze ist ohnehin nur auf diese Genauigkeit sinnvoll). */
private fun roundTo50(meters: Double): Int = ((meters / 50.0).roundToInt()) * 50

