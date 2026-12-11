// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.pointer.pointerInput
import io.github.tux4us.miriquidilauncher.weather.HourPoint
import io.github.tux4us.miriquidilauncher.weather.WeatherMath
import io.github.tux4us.miriquidilauncher.weather.WeatherUnits
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** Gelb für Temperatur und Sonnenschein, Blau für Niederschlag; auf dem dunklen Kartenhintergrund gut lesbar. */
internal val ChartYellow = Color(0xFFFFD54F)
internal val ChartBlue = Color(0xFF42A5F5)

/**
 * Liniendiagramm der Temperatur mit farbiger Fläche unter der Linie. [labels] enthält pro Wert eine Beschriftung der x-Achse (leer = keine);
 * [description] ist der Text für Screenreader, [unit] die Einheit der Achsenbeschriftung.
 */
@Composable
fun TemperatureChart(
    values: List<Double>,
    labels: List<String>,
    description: String,
    modifier: Modifier = Modifier,
    unit: String = "°",
    lineColor: Color = ChartYellow,
    labelOf: (Double) -> String = { "${it.roundToInt()}$unit" },
) {
    if (values.size < 2) return
    val measurer = rememberTextMeasurer()
    val line = lineColor
    val grid = Color(0x33FFFFFF)
    val textColor = WeatherTextMuted
    val labelStyle = TextStyle(color = textColor, fontSize = 11.sp)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
            .semantics { contentDescription = description },
    ) {
        val left = 30.dp.toPx()
        val top = 12.dp.toPx()
        val bottom = size.height - 18.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val min = values.min()
        val max = values.max()
        val span = (max - min).coerceAtLeast(1.0)
        fun x(i: Int) = left + (right - left) * i / (values.size - 1)
        fun y(v: Double) = (bottom - (bottom - top) * ((v - min) / span)).toFloat()

        drawLine(grid, Offset(left, top), Offset(right, top), 1.dp.toPx())
        drawLine(grid, Offset(left, bottom), Offset(right, bottom), 1.dp.toPx())
        val maxText = measurer.measure(labelOf(max), labelStyle)
        val minText = measurer.measure(labelOf(min), labelStyle)
        drawText(maxText, topLeft = Offset(0f, top - maxText.size.height / 2f))
        drawText(minText, topLeft = Offset(0f, bottom - minText.size.height / 2f))

        val path = Path()
        values.forEachIndexed { i, v ->
            if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v))
        }
        val area = Path().apply {
            addPath(path)
            lineTo(x(values.lastIndex), bottom)
            lineTo(x(0), bottom)
            close()
        }
        drawPath(
            area,
            Brush.verticalGradient(listOf(line.copy(alpha = 0.45f), line.copy(alpha = 0.05f)), startY = top, endY = bottom),
        )
        drawPath(path, line, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        val maxIndex = values.indexOf(max)
        val minIndex = values.indexOf(min)
        drawCircle(line, radius = 3.5.dp.toPx(), center = Offset(x(maxIndex), y(max)))
        if (minIndex != maxIndex) drawCircle(line, radius = 3.5.dp.toPx(), center = Offset(x(minIndex), y(min)))
        labels.forEachIndexed { i, text ->
            if (text.isNotEmpty() && i < values.size) {
                val m = measurer.measure(text, labelStyle)
                val px = (x(i) - m.size.width / 2f).coerceIn(left - 10.dp.toPx(), size.width - m.size.width)
                drawText(m, topLeft = Offset(px, bottom + 3.dp.toPx()))
            }
        }
    }
}

/** Säulendiagramm für Niederschlag in mm je Stunde; die Skala reicht mindestens bis 1 mm und ist links beschriftet. */
@Composable
fun PrecipitationChart(
    values: List<Double>,
    description: String,
    modifier: Modifier = Modifier,
    barColor: Color = ChartBlue,
    minScale: Double = 1.0,
    labelOf: (Double) -> String = ::oneDecimalText,
) {
    if (values.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = WeatherTextMuted, fontSize = 11.sp)
    val grid = Color(0x33FFFFFF)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .semantics { contentDescription = description },
    ) {
        val left = 30.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val bottom = size.height - 2.dp.toPx()
        val top = 2.dp.toPx()
        val max = values.max().coerceAtLeast(minScale)
        val slot = (right - left) / values.size
        drawLine(grid, Offset(left, bottom), Offset(right, bottom), 1.dp.toPx())
        drawLine(grid, Offset(left, top), Offset(right, top), 1.dp.toPx())
        val maxText = measurer.measure(labelOf(max), labelStyle)
        drawText(maxText, topLeft = Offset(0f, top))
        values.forEachIndexed { i, v ->
            if (v > 0.0) {
                val h = ((bottom - top) * (v / max)).toFloat().coerceAtLeast(2.dp.toPx())
                drawRect(
                    color = barColor,
                    topLeft = Offset(left + slot * i + slot * 0.15f, bottom - h),
                    size = Size(slot * 0.7f, h),
                )
            }
        }
    }
}

/** Skalenbeschriftung in mm, eine Nachkommastelle bei Werten unter 10. */
private fun oneDecimalText(value: Double): String =
    if (value >= 10.0) value.roundToInt().toString() else String.format(java.util.Locale.getDefault(), "%.1f", value)

/** Säulen für die Sonnenscheindauer je Tag in Stunden (Skala bis 16 h), Beschriftung mit Tag und Stundenzahl. */
@Composable
fun SunshineChart(
    hours: List<Double>,
    dayLabels: List<String>,
    description: String,
    modifier: Modifier = Modifier,
) {
    if (hours.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = WeatherTextMuted, fontSize = 11.sp)
    val valueStyle = TextStyle(color = WeatherText, fontSize = 11.sp)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(110.dp)
            .semantics { contentDescription = description },
    ) {
        val labelH = 16.dp.toPx()
        val valueH = 16.dp.toPx()
        val barArea = size.height - labelH - valueH
        val slot = size.width / hours.size
        hours.forEachIndexed { i, h ->
            val frac = (h / 16.0).coerceIn(0.0, 1.0).toFloat()
            val barH = (barArea * frac).coerceAtLeast(2.dp.toPx())
            val barW = (slot * 0.5f).coerceAtMost(28.dp.toPx())
            val cx = slot * i + slot / 2f
            drawRect(
                color = ChartYellow,
                topLeft = Offset(cx - barW / 2f, valueH + barArea - barH),
                size = Size(barW, barH),
            )
            val value = measurer.measure("${h.roundToInt()}h", valueStyle)
            drawText(value, topLeft = Offset(cx - value.size.width / 2f, valueH + barArea - barH - value.size.height - 1.dp.toPx()))
            val label = measurer.measure(dayLabels.getOrElse(i) { "" }, labelStyle)
            drawText(label, topLeft = Offset(cx - label.size.width / 2f, valueH + barArea + 2.dp.toPx()))
        }
    }
}

/** Breite einer Stunde im Meteogramm. */
private val MeteogramColumn = 30.dp

/**
 * Meteogramm: Temperatur (Linie), Niederschlag (Säulen, Skala mindestens 1 mm je Stunde), Regenwahrscheinlichkeit
 * (Zahl ab 10 %), Wettersymbol alle zwei Stunden und Nacht (dunkle Spalten) auf einer gemeinsamen, waagrecht
 * scrollbaren Zeitachse. Tippen auf eine Spalte ruft [onHourTap] auf. Werte werden in [units] beschriftet.
 */
@Composable
fun Meteogram(
    hours: List<HourPoint>,
    isDay: (HourPoint) -> Boolean,
    units: WeatherUnits,
    description: String,
    onHourTap: (HourPoint) -> Unit,
    modifier: Modifier = Modifier,
    highlight: LocalDateTime? = null,
) {
    if (hours.size < 2) return
    val measurer = rememberTextMeasurer()
    val small = TextStyle(color = WeatherTextMuted, fontSize = 10.sp)
    val value = TextStyle(color = WeatherText, fontSize = 10.sp)
    val dayStyle = TextStyle(color = WeatherText, fontSize = 11.sp)
    val emojiStyle = TextStyle(fontSize = 15.sp)
    val dayFormat = DateTimeFormatter.ofPattern("EEE d.M.", Locale.getDefault())
    val days = hours.map(isDay)
    val scroll = rememberScrollState()
    val columnPx = with(LocalDensity.current) { MeteogramColumn.toPx() }
    LaunchedEffect(highlight, hours) {
        // Hervorgehobene Stunde sichtbar machen: drei Stunden Vorlauf links davon.
        val hi = hours.indexOfFirst { it.time == highlight }
        if (hi >= 0) scroll.scrollTo(((hi - 3).coerceAtLeast(0) * columnPx).toInt())
    }
    Box(modifier.fillMaxWidth().horizontalScroll(scroll)) {
        Canvas(
            modifier = Modifier
                .width(MeteogramColumn * hours.size)
                .height(212.dp)
                .semantics { contentDescription = description }
                .pointerInput(hours) {
                    detectTapGestures { offset ->
                        val i = (offset.x / MeteogramColumn.toPx()).toInt()
                        hours.getOrNull(i)?.let(onHourTap)
                    }
                },
        ) {
            val col = MeteogramColumn.toPx()
            val dayTop = 0f
            val emojiTop = 16.dp.toPx()
            val tTop = 58.dp.toPx()
            val tBottom = 128.dp.toPx()
            val pTop = 136.dp.toPx()
            val pBottom = 172.dp.toPx()
            val probTop = 175.dp.toPx()
            val hourTop = 192.dp.toPx()
            val temps = hours.map { units.temp(it.temperature) }
            val tMin = temps.min()
            val tMax = temps.max()
            val tSpan = (tMax - tMin).coerceAtLeast(2.0)
            fun cx(i: Int) = col * i + col / 2f
            fun ty(v: Double) = (tBottom - (tBottom - tTop) * ((v - tMin) / tSpan)).toFloat()
            val pMax = hours.maxOf { it.precipitation }.coerceAtLeast(1.0)

            // Tag/Nacht und Tageswechsel
            hours.forEachIndexed { i, h ->
                drawRect(
                    if (days[i]) Color(0x12FFFFFF) else Color(0x40000000),
                    topLeft = Offset(col * i, emojiTop),
                    size = Size(col, hourTop - emojiTop),
                )
                if (i == 0 || h.time.hour == 0) {
                    if (i > 0) drawLine(Color(0x66FFFFFF), Offset(col * i, dayTop), Offset(col * i, size.height), 1.dp.toPx())
                    drawText(measurer.measure(h.time.format(dayFormat), dayStyle), topLeft = Offset(col * i + 3.dp.toPx(), dayTop))
                }
            }
            // Hervorgehobene Stunde (Stundenseite): heller Rahmen über die ganze Höhe
            val hi = hours.indexOfFirst { it.time == highlight }
            if (hi >= 0) {
                drawRect(Color(0x26FFFFFF), topLeft = Offset(col * hi, emojiTop), size = Size(col, hourTop + 14.dp.toPx() - emojiTop))
                drawRect(
                    Color.White,
                    topLeft = Offset(col * hi, emojiTop),
                    size = Size(col, hourTop + 14.dp.toPx() - emojiTop),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
            // Wettersymbol alle zwei Stunden
            hours.forEachIndexed { i, h ->
                if (i % 2 == 0) {
                    val m = measurer.measure(WeatherMath.weatherEmoji(h.weatherCode, days[i]), emojiStyle)
                    drawText(m, topLeft = Offset(cx(i) - m.size.width / 2f, emojiTop + 2.dp.toPx()))
                }
            }
            // Temperatur
            val line = Path()
            temps.forEachIndexed { i, v -> if (i == 0) line.moveTo(cx(i), ty(v)) else line.lineTo(cx(i), ty(v)) }
            val area = Path().apply {
                addPath(line)
                lineTo(cx(temps.lastIndex), tBottom)
                lineTo(cx(0), tBottom)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(ChartYellow.copy(alpha = 0.40f), ChartYellow.copy(alpha = 0.03f)), startY = tTop, endY = tBottom))
            drawPath(line, ChartYellow, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
            val maxIndex = temps.indexOf(tMax)
            val minIndex = temps.indexOf(tMin)
            temps.forEachIndexed { i, v ->
                // Jede zweite Stunde sowie Höchst- und Tiefstwert beschriften (Spalten sind breit genug, nichts überlappt).
                if (i % 2 == 0 || i == maxIndex || i == minIndex) {
                    val m = measurer.measure("${v.roundToInt()}°", value)
                    drawText(m, topLeft = Offset(cx(i) - m.size.width / 2f, ty(v) - m.size.height - 2.dp.toPx()))
                }
            }
            // Niederschlag
            drawLine(Color(0x33FFFFFF), Offset(0f, pBottom), Offset(size.width, pBottom), 1.dp.toPx())
            hours.forEachIndexed { i, h ->
                if (h.precipitation > 0.0) {
                    val bar = ((pBottom - pTop) * (h.precipitation / pMax)).toFloat().coerceAtLeast(2.dp.toPx())
                    drawRect(ChartBlue, topLeft = Offset(cx(i) - col * 0.3f, pBottom - bar), size = Size(col * 0.6f, bar))
                }
                if (h.precipitationProbability >= 10) {
                    val m = measurer.measure("${h.precipitationProbability}%", small.copy(color = ChartBlue.copy(alpha = 0.95f)))
                    drawText(m, topLeft = Offset(cx(i) - m.size.width / 2f, probTop))
                }
                val m = measurer.measure(h.time.hour.toString().padStart(2, '0'), small)
                drawText(m, topLeft = Offset(cx(i) - m.size.width / 2f, hourTop))
            }
        }
    }
}

/** Obergrenze der Niederschlagsskala des Meteogramms in mm (für die Legende). */
internal fun meteogramPrecipScale(hours: List<HourPoint>): Double = hours.maxOfOrNull { it.precipitation }?.coerceAtLeast(1.0) ?: 1.0
