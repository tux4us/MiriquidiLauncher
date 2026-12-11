// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.weather.DayPoint
import io.github.tux4us.miriquidilauncher.weather.DetailNavigation
import io.github.tux4us.miriquidilauncher.weather.HourPoint
import io.github.tux4us.miriquidilauncher.weather.ThunderLevel
import io.github.tux4us.miriquidilauncher.weather.Thunderstorm
import io.github.tux4us.miriquidilauncher.weather.WeatherDetailPage
import io.github.tux4us.miriquidilauncher.weather.WeatherInsights
import io.github.tux4us.miriquidilauncher.weather.WeatherMath
import io.github.tux4us.miriquidilauncher.weather.WeatherReport
import io.github.tux4us.miriquidilauncher.weather.WeatherRepository
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Fast deckender Hintergrund der Detailseite, damit Diagramme unabhängig vom Himmel gut lesbar sind. */
private val DetailBackground = Color(0xF50E141B)

/**
 * Detailseite eines Tages oder einer Stunde über der Wetter-Scope. Kopfzeile mit „Zurück“ und Titel, darunter
 * beschriftete Schaltflächen zum vorherigen und nächsten Tag bzw. zur vorherigen und nächsten Stunde.
 * [onNavigate] ersetzt die aktuelle Seite (Blättern), [onOpen] legt eine neue Seite darauf (Stunde aus einem Tag).
 */
@Composable
internal fun WeatherDetailScreen(
    page: WeatherDetailPage,
    report: WeatherReport,
    onBack: () -> Unit,
    onNavigate: (WeatherDetailPage) -> Unit,
    onOpen: (WeatherDetailPage) -> Unit,
) {
    val forecast = report.forecast
    val today = forecast.localNow().toLocalDate()
    val previous = DetailNavigation.neighbor(page, forecast, today, forward = false)
    val next = DetailNavigation.neighbor(page, forecast, today, forward = true)
    val dayLong = remember { DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.getDefault()) }
    val dayShort = remember { DateTimeFormatter.ofPattern("EEE d.M.", Locale.getDefault()) }
    val title = when (page) {
        is WeatherDetailPage.Day -> page.date.format(dayLong)
        is WeatherDetailPage.Hour -> stringResource(R.string.weather_page_hour_title, page.time.format(dayLong), page.time.format(TimeFormat))
    }
    // Beschriftung der Blättern-Schaltflächen: Datum bzw. Uhrzeit (bei Tageswechsel mit Wochentag).
    fun label(p: WeatherDetailPage?): String? = when (p) {
        null -> null
        is WeatherDetailPage.Day -> p.date.format(dayShort)
        is WeatherDetailPage.Hour ->
            if (page is WeatherDetailPage.Hour && p.time.toLocalDate() == page.time.toLocalDate()) p.time.format(TimeFormat)
            else p.time.format(dayShort) + " " + p.time.format(TimeFormat)
    }
    val isDayPage = page is WeatherDetailPage.Day

    Column(
        Modifier
            .fillMaxSize()
            .background(DetailBackground)
            .padding(WindowInsets.safeDrawing.asPaddingValues()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, end = 16.dp, top = 4.dp)) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_chevron_left), stringResource(R.string.weather_page_back), tint = WeatherText)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(report.place.name, style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val prevLabel = label(previous)
            val nextLabel = label(next)
            val prevDesc = prevLabel?.let {
                stringResource(if (isDayPage) R.string.weather_page_prev_day else R.string.weather_page_prev_hour, it)
            }
            val nextDesc = nextLabel?.let {
                stringResource(if (isDayPage) R.string.weather_page_next_day else R.string.weather_page_next_hour, it)
            }
            CommandButton(
                onClick = { previous?.let(onNavigate) },
                enabled = previous != null,
                color = WeatherText,
                modifier = Modifier.semantics { prevDesc?.let { contentDescription = it } },
            ) {
                Icon(painterResource(R.drawable.ic_chevron_left), null, modifier = Modifier.size(18.dp))
                Text(prevLabel ?: "–")
            }
            Spacer(Modifier.weight(1f))
            CommandButton(
                onClick = { next?.let(onNavigate) },
                enabled = next != null,
                color = WeatherText,
                modifier = Modifier.semantics { nextDesc?.let { contentDescription = it } },
            ) {
                Text(nextLabel ?: "–")
                Icon(painterResource(R.drawable.ic_chevron_right), null, modifier = Modifier.size(18.dp))
            }
        }
        // Neuer Inhalt beginnt oben (eigener Scroll-Zustand je Seite).
        key(page.encode()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (page) {
                    is WeatherDetailPage.Day -> {
                        val day = forecast.days.firstOrNull { it.date == page.date }
                        if (day == null) MissingPage() else DayContent(report, day, today, onOpen)
                    }
                    is WeatherDetailPage.Hour -> {
                        val hour = forecast.hours.firstOrNull { it.time == page.time }
                        if (hour == null) MissingPage() else HourContent(report, hour, onNavigate)
                    }
                }
                Spacer(Modifier.height(scopeBottomClearance))
            }
        }
    }
}

@Composable
private fun MissingPage() {
    SectionCard(null) { Text(stringResource(R.string.weather_page_missing)) }
}

// region Tag ---------------------------------------------------------------------------------------

@Composable
private fun DayContent(report: WeatherReport, day: DayPoint, today: java.time.LocalDate, onOpen: (WeatherDetailPage) -> Unit) {
    val context = LocalContext.current
    val units = LocalWeatherUnits.current
    val codes = stringArrayResource(R.array.weather_codes)
    val dirs = stringArrayResource(R.array.weather_wind_dirs)
    val description = WeatherMath.weatherCodeIndex(day.weatherCode)?.let { codes[it] } ?: "–"
    val hours = remember(report, day.date) { WeatherInsights.hoursOf(report.forecast.hours, day.date) }
    val isDay = remember(report) { { h: HourPoint -> WeatherInsights.isDaylight(h, report.forecast.days) } }
    val index = DetailNavigation.days(report.forecast, today).indexOf(day.date)
    val labels = hours.mapIndexed { i, h -> if (i % 3 == 0) h.time.format(TimeFormat) else "" }

    // Überblick
    SectionCard(null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(WeatherMath.weatherEmoji(day.weatherCode), fontSize = 52.sp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    units.tempShort(day.temperatureMax) + " / " + units.tempShort(day.temperatureMin),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Light,
                )
                Text(description, style = MaterialTheme.typography.titleMedium)
            }
        }
        if (day.apparentMin != null && day.apparentMax != null) {
            Text(stringResource(R.string.weather_detail_apparent, units.tempNumber(day.apparentMin), units.tempNumber(day.apparentMax)))
        }
        Text(stringResource(R.string.weather_daily_precip, day.precipitationProbabilityMax, units.precipText(day.precipitationSum ?: 0.0)))
        if (day.sunrise != null && day.sunset != null) {
            Text(stringResource(R.string.weather_sunrise_short, day.sunrise.format(TimeFormat)) + " · " + stringResource(R.string.weather_sunset_short, day.sunset.format(TimeFormat)))
            val length = Duration.between(day.sunrise, day.sunset)
            Text(stringResource(R.string.weather_daylight_duration, length.toHours().toInt(), (length.toMinutes() % 60).toInt()))
        }
        if (index >= WeatherRepository.RELIABLE_DAYS) {
            Text(stringResource(R.string.weather_page_uncertain, index + 1), style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFCC80))
        }
    }

    if (hours.size >= 2) {
        // Stundenverlauf; Antippen öffnet die Stundenseite.
        SectionCard(stringResource(R.string.weather_detail_hours), info = stringResource(R.string.weather_page_day_hours_info)) {
            Meteogram(
                hours = hours,
                isDay = isDay,
                units = units,
                description = stringResource(
                    R.string.weather_meteogram_desc,
                    units.tempShort(hours.minOf { it.temperature }), units.tempShort(hours.maxOf { it.temperature }),
                    units.precipText(hours.sumOf { it.precipitation }),
                ),
                onHourTap = { onOpen(WeatherDetailPage.Hour(it.time)) },
            )
            Text(stringResource(R.string.weather_meteogram_legend, units.precipText(meteogramPrecipScale(hours))), style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
        }

        // Wind: Geschwindigkeit als Linie, Richtung alle drei Stunden als Pfeil
        SectionCard(stringResource(R.string.weather_page_wind)) {
            val chartTitle = stringResource(R.string.weather_page_wind_chart, units.speed.symbol)
            Text(chartTitle, style = MaterialTheme.typography.labelMedium)
            TemperatureChart(
                values = hours.map { units.speed(it.windSpeed) },
                labels = labels,
                description = chartTitle,
                unit = "",
                lineColor = Color(0xFF80CBC4),
                labelOf = { "${it.roundToInt()} ${units.speed.symbol}" },
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                hours.filterIndexed { i, _ -> i % 3 == 0 }.forEach { h ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(44.dp)) {
                        Text(h.time.format(TimeFormat), style = MaterialTheme.typography.labelSmall, color = WeatherTextMuted)
                        WindArrow(h.windDirection, Modifier.size(22.dp), dirs[WeatherMath.compassIndex(h.windDirection)])
                        Text(units.speed(h.windSpeed).roundToInt().toString(), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            hours.maxByOrNull { it.windGusts }?.let { peak ->
                Text(stringResource(R.string.weather_page_gust_peak, units.speedText(peak.windGusts), peak.time.format(TimeFormat)))
            }
        }

        // Luftfeuchte und Bewölkung
        val humidity = hours.mapNotNull { it.relativeHumidity }
        val clouds = hours.mapNotNull { it.cloudCover }
        if (humidity.size == hours.size || clouds.size == hours.size) {
            SectionCard(stringResource(R.string.weather_page_humidity_title)) {
                if (humidity.size == hours.size) {
                    Text(stringResource(R.string.weather_page_humidity_chart), style = MaterialTheme.typography.labelMedium)
                    TemperatureChart(humidity, labels, stringResource(R.string.weather_page_humidity_chart), unit = " %", lineColor = Color(0xFF90CAF9))
                }
                if (clouds.size == hours.size) {
                    Text(stringResource(R.string.weather_page_cloud_chart), style = MaterialTheme.typography.labelMedium)
                    TemperatureChart(clouds, labels, stringResource(R.string.weather_page_cloud_chart), unit = " %", lineColor = Color(0xFFB0BEC5))
                }
            }
        }

        // UV-Index je Stunde
        if (hours.any { it.uvIndex >= 0.5 }) {
            SectionCard(stringResource(R.string.weather_page_uv_title), info = stringResource(R.string.weather_uv_note)) {
                PrecipitationChart(
                    values = hours.map { it.uvIndex },
                    description = stringResource(R.string.weather_page_uv_title),
                    barColor = ChartYellow,
                    minScale = 3.0,
                    labelOf = { oneDecimal(it) },
                )
                val peak = hours.maxBy { it.uvIndex }
                Text(stringResource(R.string.weather_uv_peak, oneDecimal(peak.uvIndex), peak.time.format(TimeFormat)))
            }
        }

        // Luftdruck
        val pressure = hours.mapNotNull { it.pressure }
        if (pressure.size == hours.size) {
            val chartTitle = stringResource(R.string.weather_pressure_chart, units.pressure.symbol)
            SectionCard(stringResource(R.string.weather_cur_pressure), info = stringResource(R.string.weather_pressure_note)) {
                Text(chartTitle, style = MaterialTheme.typography.labelMedium)
                TemperatureChart(pressure, labels, chartTitle, unit = "", lineColor = Color(0xFFA5D6A7), labelOf = { units.pressureNumber(it) })
            }
        }
    }

    // Alle Tageswerte als Text (auch für Screenreader vollständig)
    val label = day.date.format(DateTimeFormatter.ofPattern("EEE d.M.", Locale.getDefault()))
    SectionCard(stringResource(R.string.weather_page_all_values)) {
        dayDetail(context, day, label, report.forecast.hours, units).lines.forEach { Text(it) }
    }
}

// endregion

// region Stunde ------------------------------------------------------------------------------------

@Composable
private fun HourContent(report: WeatherReport, h: HourPoint, onNavigate: (WeatherDetailPage) -> Unit) {
    val context = LocalContext.current
    val units = LocalWeatherUnits.current
    val codes = stringArrayResource(R.array.weather_codes)
    val dirs = stringArrayResource(R.array.weather_wind_dirs)
    val beaufortNames = stringArrayResource(R.array.weather_beaufort)
    val uvLevels = stringArrayResource(R.array.weather_uv_levels)
    val thunderLevels = stringArrayResource(R.array.weather_thunder_levels)
    val isDayFn = remember(report) { { x: HourPoint -> WeatherInsights.isDaylight(x, report.forecast.days) } }
    val isDay = isDayFn(h)
    val description = WeatherMath.weatherCodeIndex(h.weatherCode)?.let { codes[it] } ?: "–"
    val thunder = Thunderstorm.classify(h.cape, h.precipitationProbability, h.weatherCode)
    val bft = WeatherMath.beaufort(h.windSpeed)
    val dir = dirs[WeatherMath.compassIndex(h.windDirection)]

    // Überblick
    SectionCard(null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(WeatherMath.weatherEmoji(h.weatherCode, isDay), fontSize = 52.sp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(units.tempShort(h.temperature), fontSize = 48.sp, fontWeight = FontWeight.Light)
                Text(description, style = MaterialTheme.typography.titleMedium)
            }
        }
        Text(stringResource(R.string.weather_feels_like, units.tempNumber(h.feelsLike)))
        if (thunder != ThunderLevel.LOW) {
            Text(stringResource(R.string.weather_page_thunder, thunderLevels[thunder.ordinal]), fontWeight = FontWeight.Medium)
        }
        if (h.uvIndex >= WeatherInsights.UV_PROTECTION) Text(stringResource(R.string.weather_detail_sun_protection))
    }

    // Werte als Raster (nur vorhandene)
    val metrics = buildList {
        add(stringResource(R.string.weather_cur_precip) to units.precipText(h.precipitation))
        add(stringResource(R.string.weather_page_probability) to "${h.precipitationProbability} %")
        add(stringResource(R.string.weather_cur_wind) to units.speedText(h.windSpeed) + " " + dir)
        add(stringResource(R.string.weather_cur_gusts) to units.speedText(h.windGusts))
        add(stringResource(R.string.weather_page_beaufort) to "$bft · ${beaufortNames[bft]}")
        add(stringResource(R.string.weather_cur_uv) to oneDecimal(h.uvIndex) + " · " + uvLevels[WeatherMath.uvLevel(h.uvIndex)])
        h.relativeHumidity?.let { add(stringResource(R.string.weather_cur_humidity) to "${it.roundToInt()} %") }
        WeatherInsights.dewPoint(h)?.let { add(stringResource(R.string.weather_page_dewpoint) to units.tempShort(it)) }
        h.cloudCover?.let { add(stringResource(R.string.weather_page_cloud) to "${it.roundToInt()} %") }
        h.visibility?.let { add(stringResource(R.string.weather_page_visibility) to kilometers(it) + " km") }
        h.pressure?.let { add(stringResource(R.string.weather_cur_pressure) to units.pressureText(it)) }
        if (h.cape > 0) add(stringResource(R.string.weather_page_cape) to "${h.cape.roundToInt()} J/kg")
        h.soilTemperature?.let { add(stringResource(R.string.weather_page_soil) to units.tempShort(it)) }
        h.snowfall?.takeIf { it > 0.0 }?.let { add(stringResource(R.string.weather_page_snowfall) to oneDecimal(it) + " cm") }
        h.snowDepth?.takeIf { it >= 0.01 }?.let { add(stringResource(R.string.weather_page_snow_depth) to "${(it * 100).roundToInt()} cm") }
        h.freezingLevel?.let { add(stringResource(R.string.weather_page_freezing) to "${((it / 50.0).roundToInt() * 50)} m") }
    }
    SectionCard(stringResource(R.string.weather_page_hour_values)) {
        metrics.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, value) -> Metric(label, value, Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    // Windrose
    SectionCard(stringResource(R.string.weather_page_wind)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WindRose(h.windDirection, Modifier.size(120.dp), stringResource(R.string.weather_page_compass_desc, dir))
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(units.speedText(h.windSpeed), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.weather_page_wind_from, dir, h.windDirection.roundToInt()))
                Text(stringResource(R.string.weather_cur_gusts) + " " + units.speedText(h.windGusts))
                Text("Bft $bft · ${beaufortNames[bft]}", color = WeatherTextMuted)
            }
        }
    }

    // Verlauf um diese Stunde; Antippen wechselt zur angetippten Stunde.
    val around = remember(report, h.time) { DetailNavigation.contextHours(report.forecast.hours, h.time) }
    if (around.size >= 2) {
        SectionCard(stringResource(R.string.weather_page_context), info = stringResource(R.string.weather_meteogram_info)) {
            Meteogram(
                hours = around,
                isDay = isDayFn,
                units = units,
                description = stringResource(
                    R.string.weather_meteogram_desc,
                    units.tempShort(around.minOf { it.temperature }), units.tempShort(around.maxOf { it.temperature }),
                    units.precipText(around.sumOf { it.precipitation }),
                ),
                onHourTap = { onNavigate(WeatherDetailPage.Hour(it.time)) },
                highlight = h.time,
            )
        }
    }

    SectionCard(stringResource(R.string.weather_page_all_values)) {
        hourDetail(context, h, units, isDay).lines.forEach { Text(it) }
    }
}

// endregion

// region Grafiken ----------------------------------------------------------------------------------

/** Kleiner Pfeil in die Richtung, in die der Wind weht ([fromDeg] = Herkunft). */
@Composable
private fun WindArrow(fromDeg: Double, modifier: Modifier, description: String) {
    Canvas(modifier.rotate((fromDeg + 180).toFloat()).semantics { contentDescription = description }) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w / 2, 0f)
            lineTo(w * 0.85f, h * 0.55f)
            lineTo(w * 0.58f, h * 0.48f)
            lineTo(w * 0.58f, h)
            lineTo(w * 0.42f, h)
            lineTo(w * 0.42f, h * 0.48f)
            lineTo(w * 0.15f, h * 0.55f)
            close()
        }
        drawPath(path, WeatherText)
    }
}

/** Windrose mit Himmelsrichtungen; der Pfeil zeigt, wohin der Wind weht, der Punkt am Rand markiert die Herkunft. */
@Composable
private fun WindRose(fromDeg: Double, modifier: Modifier, description: String) {
    val dirs = stringArrayResource(R.array.weather_wind_dirs)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = androidx.compose.ui.text.TextStyle(color = WeatherTextMuted, fontSize = 11.sp)
    Canvas(modifier.semantics { contentDescription = description }) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2 - 12.dp.toPx()
        drawCircle(Color(0x33FFFFFF), radius = r, center = c, style = Stroke(1.5.dp.toPx()))
        // Himmelsrichtungen als Anfangsbuchstaben (N, O, S, W) aus der Richtungsliste
        val step = dirs.size / 4
        listOf(0, 1, 2, 3).forEach { q ->
            val angle = Math.toRadians(q * 90.0)
            val text = measurer.measure(dirs[q * step].take(1), style)
            val p = Offset(c.x + (sin(angle) * (r + 7.dp.toPx())).toFloat(), c.y - (cos(angle) * (r + 7.dp.toPx())).toFloat())
            drawText(text, topLeft = Offset(p.x - text.size.width / 2f, p.y - text.size.height / 2f))
        }
        val from = Math.toRadians(fromDeg)
        val dx = sin(from).toFloat()
        val dy = -cos(from).toFloat()
        val tail = Offset(c.x + dx * r * 0.8f, c.y + dy * r * 0.8f)
        val head = Offset(c.x - dx * r * 0.8f, c.y - dy * r * 0.8f)
        drawCircle(ChartYellow, radius = 4.dp.toPx(), center = Offset(c.x + dx * r, c.y + dy * r))
        drawLine(WeatherText, tail, head, 3.dp.toPx())
        val back = Math.atan2((tail.y - head.y).toDouble(), (tail.x - head.x).toDouble())
        val len = 12.dp.toPx()
        listOf(0.45, -0.45).forEach { a ->
            drawLine(
                WeatherText,
                head,
                Offset(head.x + (len * cos(back + a)).toFloat(), head.y + (len * sin(back + a)).toFloat()),
                3.dp.toPx(),
            )
        }
    }
}

// endregion
