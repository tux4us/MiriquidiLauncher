// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.weather.DayPoint
import io.github.tux4us.miriquidilauncher.weather.HourPoint
import io.github.tux4us.miriquidilauncher.weather.ShadowHeights
import io.github.tux4us.miriquidilauncher.weather.SunMath
import io.github.tux4us.miriquidilauncher.weather.WeatherInsights
import io.github.tux4us.miriquidilauncher.weather.WeatherMath
import io.github.tux4us.miriquidilauncher.weather.WeatherReport
import io.github.tux4us.miriquidilauncher.weather.WeatherUnits
import io.github.tux4us.miriquidilauncher.weather.MoonMath

private val DialogColor = Color(0xFF141A22)

// region Dialoge -------------------------------------------------------------------------------------

@Composable
internal fun DetailDialog(content: DetailContent, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogColor,
        titleContentColor = WeatherText,
        textContentColor = WeatherText,
        title = { Text(content.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (content.hours.size >= 2) {
                    Text(stringResource(R.string.weather_detail_hours), style = MaterialTheme.typography.labelMedium)
                    val units = LocalWeatherUnits.current
                    Meteogram(
                        hours = content.hours,
                        isDay = content.isDay,
                        units = units,
                        description = stringResource(
                            R.string.weather_meteogram_desc,
                            units.tempShort(content.hours.minOf { it.temperature }),
                            units.tempShort(content.hours.maxOf { it.temperature }),
                            units.precipText(content.hours.sumOf { it.precipitation }),
                        ),
                        onHourTap = {},
                    )
                }
                content.lines.forEach { Text(it) }
            }
        },
        confirmButton = {
            CommandButton(onClick = onDismiss, color = WeatherText) {
                Text(stringResource(R.string.weather_close))
            }
        },
    )
}

@Composable
internal fun ShadowHeightDialog(
    current: ShadowHeights,
    onSave: (Double, Double) -> Boolean,
    onDismiss: () -> Unit,
) {
    var person by remember { mutableStateOf(formatInput(current.personM)) }
    var obj by remember { mutableStateOf(formatInput(current.objectM)) }
    var invalid by remember { mutableStateOf(false) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = WeatherText,
        unfocusedTextColor = WeatherText,
        cursorColor = WeatherText,
        focusedLabelColor = WeatherText,
        unfocusedLabelColor = WeatherTextMuted,
        focusedBorderColor = WeatherText,
        unfocusedBorderColor = Color(0x99FFFFFF),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogColor,
        titleContentColor = WeatherText,
        textContentColor = WeatherText,
        title = { Text(stringResource(R.string.weather_shadow_dialog_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = person, onValueChange = { person = it; invalid = false }, singleLine = true,
                    label = { Text(stringResource(R.string.weather_shadow_height_person)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors,
                )
                OutlinedTextField(
                    value = obj, onValueChange = { obj = it; invalid = false }, singleLine = true,
                    label = { Text(stringResource(R.string.weather_shadow_height_object)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = fieldColors,
                )
                if (invalid) Text(stringResource(R.string.weather_shadow_invalid), color = Color(0xFFFF9E9E))
            }
        },
        confirmButton = {
            CommandButton(
                onClick = {
                    val p = parseInput(person)
                    val o = parseInput(obj)
                    if (p != null && o != null && onSave(p, o)) onDismiss() else invalid = true
                },
                color = WeatherText,
            ) { Text(stringResource(R.string.weather_save)) }
        },
        dismissButton = {
            CommandButton(onClick = onDismiss, color = WeatherText) {
                Text(stringResource(R.string.weather_cancel))
            }
        },
    )
}

private fun formatInput(v: Double): String = String.format(Locale.getDefault(), "%.2f", v)

private fun parseInput(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

internal fun hourDetail(context: Context, h: HourPoint, units: WeatherUnits, isDay: Boolean): DetailContent {
    val codes = context.resources.getStringArray(R.array.weather_codes)
    val dirs = context.resources.getStringArray(R.array.weather_wind_dirs)
    val uvLevels = context.resources.getStringArray(R.array.weather_uv_levels)
    val bft = WeatherMath.beaufort(h.windSpeed)
    val description = WeatherMath.weatherCodeIndex(h.weatherCode)?.let { codes[it] } ?: "–"
    val lines = mutableListOf(
        context.getString(R.string.weather_detail_temp, units.tempNumber(h.temperature), units.tempNumber(h.feelsLike)),
        context.getString(R.string.weather_detail_precip, units.precipText(h.precipitation), h.precipitationProbability),
        context.getString(
            R.string.weather_detail_wind, units.speedText(h.windSpeed),
            dirs[WeatherMath.compassIndex(h.windDirection)], units.speedText(h.windGusts), bft,
        ),
        context.getString(R.string.weather_detail_uv, oneDecimal(h.uvIndex), uvLevels[WeatherMath.uvLevel(h.uvIndex)]),
    )
    h.pressure?.let { lines += context.getString(R.string.weather_detail_pressure, units.pressureText(it)) }
    if (h.cape > 0) lines += context.getString(R.string.weather_detail_cape, h.cape.roundToInt().toString())
    if (h.uvIndex >= WeatherInsights.UV_PROTECTION) lines += context.getString(R.string.weather_detail_sun_protection)
    h.relativeHumidity?.let { lines += context.getString(R.string.weather_detail_humidity, it.roundToInt().toString()) }
    WeatherInsights.dewPoint(h)?.let { lines += context.getString(R.string.weather_detail_dewpoint, units.tempNumber(it)) }
    h.cloudCover?.let { lines += context.getString(R.string.weather_detail_cloud, it.roundToInt().toString()) }
    h.visibility?.let { lines += context.getString(R.string.weather_detail_visibility, kilometers(it)) }
    h.snowfall?.takeIf { it > 0.0 }?.let { lines += context.getString(R.string.weather_detail_snowfall, oneDecimal(it)) }
    return DetailContent(
        WeatherMath.weatherEmoji(h.weatherCode, isDay) + " " + context.getString(R.string.weather_detail_hour_title, h.time.format(TimeFormat), description),
        lines,
    )
}

internal fun dayDetail(context: Context, d: DayPoint, label: String, hours: List<HourPoint>, units: WeatherUnits): DetailContent {
    val codes = context.resources.getStringArray(R.array.weather_codes)
    val uvLevels = context.resources.getStringArray(R.array.weather_uv_levels)
    val description = WeatherMath.weatherCodeIndex(d.weatherCode)?.let { codes[it] } ?: "–"
    val lines = mutableListOf(
        context.getString(R.string.weather_detail_minmax, units.tempNumber(d.temperatureMin), units.tempNumber(d.temperatureMax)),
        context.getString(R.string.weather_precip_probability, d.precipitationProbabilityMax),
        context.getString(R.string.weather_detail_wind_max, units.speedText(d.windSpeedMax), units.speedText(d.windGustsMax)),
        context.getString(R.string.weather_detail_uv, oneDecimal(d.uvIndexMax), uvLevels[WeatherMath.uvLevel(d.uvIndexMax)]),
        context.getString(R.string.weather_detail_sunshine, oneDecimal(d.sunshineMinutes / 60.0)),
    )
    if (d.sunrise != null && d.sunset != null) {
        lines += context.getString(R.string.weather_detail_sun, d.sunrise.format(TimeFormat), d.sunset.format(TimeFormat))
    }
    if (d.apparentMin != null && d.apparentMax != null) {
        lines += context.getString(R.string.weather_detail_apparent, units.tempNumber(d.apparentMin), units.tempNumber(d.apparentMax))
    }
    d.snowfallSum?.takeIf { it >= 0.1 }?.let { lines += context.getString(R.string.weather_detail_snowfall, oneDecimal(it)) }
    val stats = WeatherInsights.dayStats(hours, d)
    if (stats == null) {
        d.precipitationSum?.let { lines += context.getString(R.string.weather_detail_precip_total, units.precipText(it)) }
        d.precipitationHours?.takeIf { it > 0.0 }?.let { lines += context.getString(R.string.weather_detail_precip_hours, it.roundToInt().toString()) }
    }
    if (stats != null) {
        lines += context.getString(R.string.weather_detail_precip_sum, units.precipText(d.precipitationSum ?: stats.precipSumMm), stats.wetHours.toString())
        val dayAvg = stats.dayAvg
        val nightAvg = stats.nightAvg
        if (dayAvg != null && nightAvg != null) {
            lines += context.getString(R.string.weather_detail_day_night, units.tempNumber(dayAvg), units.tempNumber(nightAvg))
        }
        val dryStart = stats.dryStart
        val dryEnd = stats.dryEnd
        if (dryStart != null && dryEnd != null) {
            lines += context.getString(R.string.weather_detail_dry_window, dryStart.format(TimeFormat), dryEnd.format(TimeFormat))
        }
    }
    return DetailContent(context.getString(R.string.weather_detail_hour_title, label, description), lines)
}

// endregion

// region Wind ----------------------------------------------------------------------------------------

@Composable
internal fun WindCard(hours: List<HourPoint>) {
    val dirs = stringArrayResource(R.array.weather_wind_dirs)
    val beaufort = stringArrayResource(R.array.weather_beaufort)
    val outlook = remember(hours) { WeatherInsights.windOutlook(hours) }
    val units = LocalWeatherUnits.current
    SectionCard(stringResource(R.string.weather_section_wind)) {
        outlook?.let { o ->
            Text(
                stringResource(
                    R.string.weather_wind_peak,
                    units.speedText(o.peakGust.windGusts), o.peakGust.time.format(TimeFormat),
                    units.speedText(o.peakSpeed.windSpeed), o.peakSpeed.time.format(TimeFormat),
                ),
            )
            if (o.directionShift) {
                Text(
                    stringResource(
                        R.string.weather_wind_shift,
                        dirs[WeatherMath.compassIndex(o.fromDegrees)], dirs[WeatherMath.compassIndex(o.toDegrees)],
                    ),
                )
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            hours.forEach { h ->
                val bft = WeatherMath.beaufort(h.windSpeed)
                val direction = dirs[WeatherMath.compassIndex(h.windDirection)]
                Column(
                    modifier = Modifier
                        .width(64.dp)
                        .padding(vertical = 4.dp)
                        .androidSemantics("${h.time.format(TimeFormat)}: ${beaufort[bft]}, $direction, ${units.speedText(h.windSpeed)}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(h.time.format(TimeFormat), style = MaterialTheme.typography.labelSmall, color = WeatherTextMuted)
                    // Der Pfeil zeigt in die Richtung, in die der Wind weht (Windrichtung ist die Herkunftsrichtung).
                    Text("↑", modifier = Modifier.rotate(h.windDirection.toFloat() + 180f), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.weather_wind_hour_speed, units.speedText(h.windSpeed)), fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(
                        stringResource(R.string.weather_wind_hour_gust, units.speed(h.windGusts).roundToInt().toString()),
                        style = MaterialTheme.typography.labelSmall, color = WeatherTextMuted,
                    )
                    Text("Bft $bft", style = MaterialTheme.typography.labelSmall, color = WeatherTextMuted)
                }
            }
        }
    }
}

// endregion

// region Sonne und Mond -------------------------------------------------------------------------------

/**
 * Sonne und Mond in einer Karte: oben Auf-/Untergang, Tageslänge und Mond; unter „Mehr anzeigen“ Sonnenstand,
 * Schatten, Sonnenscheindauer, Dämmerung, goldene Stunde und Mondangaben.
 */
@Composable
internal fun SunMoonCard(
    report: WeatherReport,
    now: LocalDateTime,
    heights: ShadowHeights,
    onEditShadow: () -> Unit,
) {
    val compass = stringArrayResource(R.array.weather_compass16)
    val elevationLevels = stringArrayResource(R.array.weather_sun_elevation_levels)
    val phases = stringArrayResource(R.array.weather_moon_phases)
    val astronomy = stringArrayResource(R.array.weather_moon_astronomy)
    val signs = stringArrayResource(R.array.weather_zodiac_signs)
    val fullLabel = stringResource(R.string.weather_moon_full_label)
    val newLabel = stringResource(R.string.weather_moon_new_label)
    val dayFormat = remember { DateTimeFormatter.ofPattern("EEE", Locale.getDefault()) }
    val place = report.place
    val forecast = report.forecast
    val days = forecast.days
    val today = days.firstOrNull { it.date == now.toLocalDate() }
    val sunrise = today?.sunrise
    val sunset = today?.sunset
    val angles = SunMath.solarAngles(place.latitude, place.longitude, now, forecast.utcOffsetSeconds)
    val moon = remember(now.toLocalDate(), now.hour) { WeatherMath.moon(Instant.now()) }
    val zodiac = remember(now.toLocalDate(), now.hour) { WeatherMath.moonZodiacIndex(Instant.now()) }
    val moonTimes = remember(place, now.toLocalDate(), forecast.utcOffsetSeconds) {
        MoonMath.times(now.toLocalDate(), place.latitude, place.longitude, forecast.utcOffsetSeconds)
    }
    var expanded by rememberSaveable { mutableStateOf(false) }

    SectionCard(stringResource(R.string.weather_section_sun_moon), info = stringResource(R.string.weather_sun_moon_info)) {
        // Sonne
        Text(stringResource(R.string.weather_sub_sun), style = MaterialTheme.typography.titleSmall)
        val yesterday = days.firstOrNull { it.date == now.toLocalDate().minusDays(1) }
        val daylight = if (sunrise != null && sunset != null) {
            val previous = if (yesterday?.sunrise != null && yesterday.sunset != null) yesterday.sunrise to yesterday.sunset else null
            SunMath.daylight(sunrise, sunset, previous)
        } else {
            null
        }
        if (sunrise != null && sunset != null && daylight != null) {
            Text(stringResource(R.string.weather_sunrise_short, sunrise.format(TimeFormat)) + " · " + stringResource(R.string.weather_sunset_short, sunset.format(TimeFormat)))
            Text(stringResource(R.string.weather_daylight_duration, daylight.duration.toHours().toInt(), (daylight.duration.toMinutes() % 60).toInt()))
            daylight.trendMinutes?.let { t ->
                Text(
                    when {
                        t > 0 -> stringResource(R.string.weather_daylight_longer, t.toInt())
                        t < 0 -> stringResource(R.string.weather_daylight_shorter, (-t).toInt())
                        else -> stringResource(R.string.weather_daylight_same)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = WeatherTextMuted,
                )
            }
            val untilSunrise = Duration.between(now, sunrise).toMinutes()
            val untilSunset = Duration.between(now, sunset).toMinutes()
            when {
                untilSunrise > 60 -> Text(stringResource(R.string.weather_light_dark_morning))
                untilSunrise > 0 -> Text(stringResource(R.string.weather_light_sunrise_soon, untilSunrise.toInt()))
            }
            when {
                untilSunset in 1..119 -> Text(stringResource(R.string.weather_light_sunset_soon, untilSunset.toInt()))
                untilSunset <= 0 -> Text(stringResource(R.string.weather_light_dark_evening))
            }
        } else {
            Text("–")
        }

        // Mond
        Text(stringResource(R.string.weather_sub_moon), style = MaterialTheme.typography.titleSmall)
        Text(phases[moon.phaseIndex] + " · " + stringResource(R.string.weather_moon_illumination, moon.illuminationPercent.roundToInt().toString()))
        when {
            moonTimes.alwaysUp -> Text(stringResource(R.string.weather_moon_always_up))
            moonTimes.alwaysDown -> Text(stringResource(R.string.weather_moon_always_down))
            else -> {
                // Ereignisse in zeitlicher Reihenfolge; fehlt eines, findet es an diesem Kalendertag nicht statt.
                val rise = moonTimes.rise?.let { stringResource(R.string.weather_moonrise, it.format(TimeFormat)) }
                    ?: stringResource(R.string.weather_moon_no_rise)
                val set = moonTimes.set?.let { stringResource(R.string.weather_moonset, it.format(TimeFormat)) }
                    ?: stringResource(R.string.weather_moon_no_set)
                val setFirst = moonTimes.set != null && (moonTimes.rise == null || moonTimes.set.isBefore(moonTimes.rise))
                Text(if (setFirst) "$set · $rise" else "$rise · $set")
            }
        }

        if (expanded) {
            Text(stringResource(R.string.weather_section_sun), style = MaterialTheme.typography.titleSmall)
            if (today?.sunrise != null && today.sunset != null) {
                val riseAz = SunMath.sunriseAzimuth(place.latitude, today.date)
                val setAz = 360.0 - riseAz
                Text(stringResource(R.string.weather_sunrise_azimuth, today.sunrise.format(TimeFormat), riseAz.roundToInt().toString(), compass[SunMath.compass16Index(riseAz)]))
                Text(stringResource(R.string.weather_sunset_azimuth, today.sunset.format(TimeFormat), setAz.roundToInt().toString(), compass[SunMath.compass16Index(setAz)]))
            }
            Text(
                stringResource(
                    R.string.weather_sun_position,
                    oneDecimal(angles.elevationDeg), elevationLevels[SunMath.elevationLevel(angles.elevationDeg)],
                    angles.azimuthDeg.roundToInt().toString(), compass[SunMath.compass16Index(angles.azimuthDeg)],
                ),
            )
            Text(stringResource(R.string.weather_shadow_title), style = MaterialTheme.typography.titleSmall)
            val person = SunMath.shadowLength(heights.personM, angles.elevationDeg)
            val obj = SunMath.shadowLength(heights.objectM, angles.elevationDeg)
            if (person == null || obj == null) {
                Text(stringResource(R.string.weather_shadow_none))
            } else {
                Text(stringResource(R.string.weather_shadow_person, oneDecimal2(heights.personM), oneDecimal2(person)))
                Text(stringResource(R.string.weather_shadow_object, oneDecimal2(heights.objectM), oneDecimal2(obj)))
            }
            CommandButton(onClick = onEditShadow, color = WeatherText) {
                Text(stringResource(R.string.weather_shadow_edit))
            }
            if (today != null) {
                Text(stringResource(R.string.weather_sunshine, oneDecimal(today.sunshineMinutes / 60.0)))
            }
            val week = days.filter { !it.date.isBefore(now.toLocalDate()) }.take(7)
            if (week.size >= 2) {
                Text(stringResource(R.string.weather_sunshine_week), style = MaterialTheme.typography.labelMedium)
                SunshineChart(
                    hours = week.map { it.sunshineMinutes / 60.0 },
                    dayLabels = week.map { it.date.format(dayFormat) },
                    description = stringResource(R.string.weather_sunshine_week),
                )
            }
            if (daylight != null) {
                Text(stringResource(R.string.weather_section_daylight), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.weather_dawn, daylight.dawn.format(TimeFormat)))
                Text(stringResource(R.string.weather_dusk, daylight.dusk.format(TimeFormat)))
                Text(
                    stringResource(
                        R.string.weather_golden_hour,
                        daylight.goldenMorningStart.format(TimeFormat), daylight.goldenMorningEnd.format(TimeFormat),
                        daylight.goldenEveningStart.format(TimeFormat), daylight.goldenEveningEnd.format(TimeFormat),
                    ),
                )
            }
            Text(stringResource(R.string.weather_section_moon), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.weather_moon_age, oneDecimal(moon.ageDays)))
            Text(moonEvent(fullLabel, moon.daysToFullMoon))
            Text(moonEvent(newLabel, moon.daysToNewMoon))
            Text(stringResource(R.string.weather_moon_zodiac, signs[zodiac]))
            Text(astronomy[moon.phaseIndex], style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
        }
        CommandButton(onClick = { expanded = !expanded }, color = WeatherText) {
            Text(stringResource(if (expanded) R.string.weather_less else R.string.weather_more))
        }
    }
}

@Composable
private fun moonEvent(label: String, days: Double): String = when {
    days < 0.5 -> stringResource(R.string.weather_moon_event_today, label)
    days < 1.5 -> stringResource(R.string.weather_moon_event_tomorrow, label)
    else -> stringResource(R.string.weather_moon_event_in_days, label, days.roundToInt())
}

// endregion

private fun oneDecimal2(v: Double): String = String.format(Locale.getDefault(), "%.2f", v)

private fun Modifier.androidSemantics(description: String): Modifier =
    this.then(Modifier.semantics(mergeDescendants = true) { contentDescription = description })
