// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.weather.BaseMap
import io.github.tux4us.miriquidilauncher.weather.RadarCheck
import io.github.tux4us.miriquidilauncher.weather.RadarConfig
import io.github.tux4us.miriquidilauncher.weather.RadarError
import io.github.tux4us.miriquidilauncher.weather.RadarProvider
import io.github.tux4us.miriquidilauncher.weather.RadarUiState
import io.github.tux4us.miriquidilauncher.weather.RadarZoom
import io.github.tux4us.miriquidilauncher.weather.WeatherReport
import io.github.tux4us.miriquidilauncher.weather.WeatherViewModel
import io.github.tux4us.miriquidilauncher.weather.WeatherMath
import io.github.tux4us.miriquidilauncher.weather.WebMercator
import io.github.tux4us.miriquidilauncher.weather.WindGrid
import io.github.tux4us.miriquidilauncher.weather.WindPoint
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Bildschirmgröße einer Kachel; 256 Weltpixel werden auf diese Größe gestreckt. */
private val TileSize = 256.dp

private val MapWater = Color(0xFF16283A)
private val MapLand = Color(0xFF2A3830)
private val MapCoast = Color(0x80B0C4D0)
private val MapRiver = Color(0x8064B5F6)
private val MapBorder = Color(0xB0FFFFFF)

/**
 * Kräftigere Darstellung der Niederschlagskacheln: Sättigung × 1,6, Deckkraft × 1,8 (begrenzt auf voll deckend).
 * Flächen ohne Niederschlag sind in den Kacheln transparent und bleiben es.
 */
private val RadarBoost: ColorFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply {
        setToSaturation(1.6f)
        this[3, 3] = 1.8f
    },
)

/** Lädt die eingebaute Grundkarte einmal je Prozess. */
private object BaseMapLoader {
    @Volatile private var cached: BaseMap? = null

    suspend fun load(context: Context): BaseMap? = cached ?: withContext(Dispatchers.IO) {
        cached ?: runCatching {
            context.resources.openRawResource(R.raw.basemap).use { BaseMap.decode(it.readBytes()) }
        }.getOrNull()?.also { cached = it }
    }
}

/** Vorbereitete Grundkarte für einen Ausschnitt: Pfade in Bildschirmpixeln und Beschriftungen. */
private class ProjectedMap(
    val land: Path,
    val lakes: Path,
    val borders: Path,
    val rivers: Path,
    val places: List<Pair<String, Offset>>,
)

/**
 * Projiziert die Grundkarte auf einen Ausschnitt von [widthPx] × [heightPx] Bildschirmpixeln um ([lat], [lon]).
 * [scale] = Bildschirmpixel je Weltpixel. Linien außerhalb des Ausschnitts entfallen über ihr Begrenzungsrechteck.
 */
private fun project(map: BaseMap, lat: Double, lon: Double, zoom: Int, widthPx: Float, heightPx: Float, scale: Float): ProjectedMap {
    val cx = WebMercator.x(lon, zoom)
    val cy = WebMercator.y(lat, zoom)
    val halfW = widthPx / scale / 2.0
    val halfH = heightPx / scale / 2.0
    val west = WebMercator.lon(cx - halfW, zoom)
    val east = WebMercator.lon(cx + halfW, zoom)
    val north = WebMercator.lat(cy - halfH, zoom)
    val south = WebMercator.lat(cy + halfH, zoom)
    fun sx(lonDeg: Float) = ((WebMercator.x(lonDeg.toDouble(), zoom) - cx) * scale + widthPx / 2).toFloat()
    fun sy(latDeg: Float) = ((WebMercator.y(latDeg.toDouble(), zoom) - cy) * scale + heightPx / 2).toFloat()
    fun build(kind: BaseMap.Kind, closed: Boolean): Path {
        val path = Path().apply { fillType = PathFillType.EvenOdd }
        map.layers[kind].orEmpty().forEach { line ->
            if (!line.intersects(south, north, west, east)) return@forEach
            path.moveTo(sx(line.lons[0]), sy(line.lats[0]))
            for (i in 1 until line.lats.size) path.lineTo(sx(line.lons[i]), sy(line.lats[i]))
            if (closed) path.close()
        }
        return path
    }
    val maxRank = BaseMap.maxPlaceRank(zoom)
    val places = map.places.asSequence()
        .filter { it.rank <= maxRank && it.lat.toDouble() in south..north && it.lon.toDouble() in west..east }
        .map { it.name to Offset(sx(it.lon), sy(it.lat)) }
        .take(80)
        .toList()
    return ProjectedMap(build(BaseMap.Kind.LAND, true), build(BaseMap.Kind.LAKE, true), build(BaseMap.Kind.BORDER, false), build(BaseMap.Kind.RIVER, false), places)
}

/**
 * Niederschlagskarte des gewählten Anbieters über der eingebauten Grundkarte (Natural Earth). Lädt nur, solange die
 * Karte sichtbar ist, höchstens alle [RadarProvider.refreshMinutes] Minuten je Kachel.
 */
@Composable
internal fun RadarCard(
    report: WeatherReport,
    radar: RadarUiState,
    onLoad: (List<WebMercator.Tile>) -> Unit,
    onZoom: (Int) -> Unit,
    onWind: (List<Pair<Double, Double>>) -> Unit,
) {
    val provider = radar.config.provider ?: return
    val context = LocalContext.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val baseMap by produceState<BaseMap?>(null) { value = BaseMapLoader.load(context) }
    val lat = report.place.latitude
    val lon = report.place.longitude
    val zoom = radar.config.zoom
    val labelStyle = TextStyle(color = WeatherText, fontSize = 11.sp, shadow = Shadow(Color.Black, Offset(0f, 1f), 4f))
    val images = remember(radar.tiles) { radar.tiles.mapValues { it.value.bitmap.asImageBitmap() } }
    val placeName = report.place.name.substringBefore(',')
    val units = LocalWeatherUnits.current
    val dirs = stringArrayResource(R.array.weather_wind_dirs)
    val arrowLabelStyle = TextStyle(color = WeatherText, fontSize = 10.sp, shadow = Shadow(Color.Black, Offset(0f, 1f), 4f))

    SectionCard(stringResource(R.string.weather_radar_title), info = stringResource(R.string.weather_radar_info)) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1.15f)
                .clip(RoundedCornerShape(14.dp))
                .background(MapWater),
        ) {
            val widthPx = constraints.maxWidth.toFloat()
            val heightPx = constraints.maxHeight.toFloat()
            val scale = with(density) { TileSize.toPx() } / WebMercator.TILE
            val tiles = remember(lat, lon, zoom, widthPx, heightPx) {
                WebMercator.tilesFor(lat, lon, zoom, widthPx / scale.toDouble(), heightPx / scale.toDouble())
            }
            LaunchedEffect(tiles, provider, radar.config.hasKey) {
                // Solange die Karte sichtbar ist: laden und nach der Wartezeit des Anbieters erneut prüfen.
                while (true) {
                    onLoad(tiles)
                    delay(provider.refreshMinutes * 60_000L)
                }
            }
            val windPoints = remember(lat, lon, zoom, widthPx, heightPx) {
                WindGrid.points(lat, lon, zoom, widthPx / scale.toDouble(), heightPx / scale.toDouble())
            }
            LaunchedEffect(windPoints) {
                // Wind von Open-Meteo: solange sichtbar, höchstens alle 30 Minuten neu.
                while (true) {
                    onWind(windPoints)
                    delay(WindGrid.REFRESH_MS)
                }
            }
            val projected = remember(baseMap, lat, lon, zoom, widthPx, heightPx) {
                baseMap?.let { project(it, lat, lon, zoom, widthPx, heightPx, scale) }
            }
            Canvas(
                Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = context.getString(R.string.weather_radar_desc, placeName, zoom) },
            ) {
                projected?.let { drawBaseMap(it) }
                val tilePx = ceil(WebMercator.TILE * scale).toInt()
                tiles.forEach { t ->
                    images[RadarUiState.tileKey(t.zoom, t.x, t.y)]?.let { img ->
                        drawImage(
                            img,
                            dstOffset = IntOffset((t.left * scale).roundToInt(), (t.top * scale).roundToInt()),
                            dstSize = IntSize(tilePx, tilePx),
                            alpha = 1f,
                            colorFilter = RadarBoost,
                        )
                    }
                }
                projected?.let { drawPlaceLabels(it, measurer, labelStyle) }
                // Windpfeile (nur für das aktuelle Raster, damit nach Zoom oder Ortswechsel keine alten Pfeile stehen)
                if (radar.windKey == WindGrid.key(windPoints)) {
                    radar.wind.forEach { p ->
                        val at = Offset(
                            ((WebMercator.x(p.lon, zoom) - WebMercator.x(lon, zoom)) * scale + size.width / 2).toFloat(),
                            ((WebMercator.y(p.lat, zoom) - WebMercator.y(lat, zoom)) * scale + size.height / 2).toFloat(),
                        )
                        drawWindArrow(at, p, measurer, arrowLabelStyle, units.speed(p.speedKmh).roundToInt().toString())
                    }
                }
                // Gewählter Ort in der Mitte
                val center = Offset(size.width / 2, size.height / 2)
                drawCircle(Color.Black, radius = 7.dp.toPx(), center = center)
                drawCircle(Color.White, radius = 5.dp.toPx(), center = center)
            }
            Column(
                Modifier.align(Alignment.TopEnd).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MapButton("+", stringResource(R.string.weather_radar_zoom_in), enabled = zoom < RadarZoom.MAX) { onZoom(zoom + 1) }
                MapButton("−", stringResource(R.string.weather_radar_zoom_out), enabled = zoom > RadarZoom.MIN) { onZoom(zoom - 1) }
            }
            if (radar.loading && images.isEmpty()) {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(32.dp), color = WeatherText)
            }
        }
        val providerName = stringResource(providerNameRes(provider))
        if (radar.fetchedAt > 0) {
            val time = Instant.ofEpochMilli(radar.fetchedAt).atZone(ZoneOffset.ofTotalSeconds(report.forecast.utcOffsetSeconds)).format(TimeFormat)
            Text(stringResource(R.string.weather_radar_status, providerName, time), style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
        }
        radar.error?.let { e ->
            Text(
                stringResource(
                    when (e) {
                        RadarError.KEY_REJECTED -> R.string.weather_radar_error_key
                        RadarError.LIMIT_REACHED -> R.string.weather_radar_error_limit
                        RadarError.NETWORK -> R.string.weather_radar_error_network
                        RadarError.SERVER -> R.string.weather_radar_error_server
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFFF9E9E),
            )
        }

        val current = report.forecast.current
        Text(
            stringResource(
                R.string.weather_radar_wind_line,
                units.speedText(current.windSpeed),
                dirs[WeatherMath.compassIndex(current.windDirection)],
                units.speedText(current.windGusts),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(R.string.weather_radar_wind_legend, units.speed.symbol),
            style = MaterialTheme.typography.bodySmall,
            color = WeatherTextMuted,
        )
        // Pflichthinweis des Anbieters mit Link, dazu die Quelle der Grundkarte.

        // Pflichthinweis des Anbieters mit Link, dazu die Quelle der Grundkarte.
        Text(
            provider.attribution,
            style = MaterialTheme.typography.bodySmall,
            color = WeatherText,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable(role = Role.Button) { openWebLink(context, provider.homepage) },
        )
        // Windpfeile und Windzeile stammen von Open-Meteo; Open-Meteo verlangt einen Link neben den Daten.
        Text(
            stringResource(R.string.weather_attr_short),
            style = MaterialTheme.typography.bodySmall,
            color = WeatherText,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable(role = Role.Button) { openWebLink(context, "https://open-meteo.com/") },
        )
        Text(stringResource(R.string.weather_radar_basemap_credit), style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
    }
}

/**
 * Windpfeil am Punkt [at]: zeigt in die Richtung, in die der Wind weht (Herkunft + 180°). Länge 14–30 dp nach
 * Geschwindigkeit (voll ab 60 km/h), heller Pfeil mit dunkler Kontur; [label] = Geschwindigkeit in der Anzeigeeinheit.
 */
private fun DrawScope.drawWindArrow(at: Offset, p: WindPoint, measurer: TextMeasurer, style: TextStyle, label: String) {
    val length = (14 + 16 * (p.speedKmh / 60.0).coerceIn(0.0, 1.0)).toFloat().dp.toPx()
    val rad = Math.toRadians(p.directionDeg + 180.0)
    // Bildschirm: x nach rechts = Osten, y nach unten = Süden.
    val dx = (kotlin.math.sin(rad) * length).toFloat()
    val dy = (-kotlin.math.cos(rad) * length).toFloat()
    val tail = Offset(at.x - dx / 2, at.y - dy / 2)
    val head = Offset(at.x + dx / 2, at.y + dy / 2)
    val headLen = 6.dp.toPx()
    val back = Math.atan2((tail.y - head.y).toDouble(), (tail.x - head.x).toDouble())
    val wing1 = Offset(head.x + (headLen * kotlin.math.cos(back + 0.5)).toFloat(), head.y + (headLen * kotlin.math.sin(back + 0.5)).toFloat())
    val wing2 = Offset(head.x + (headLen * kotlin.math.cos(back - 0.5)).toFloat(), head.y + (headLen * kotlin.math.sin(back - 0.5)).toFloat())
    listOf(Color(0xCC000000) to 4.dp.toPx(), Color.White to 2.dp.toPx()).forEach { (color, width) ->
        drawLine(color, tail, head, width, StrokeCap.Round)
        drawLine(color, head, wing1, width, StrokeCap.Round)
        drawLine(color, head, wing2, width, StrokeCap.Round)
    }
    val text = measurer.measure(label, style)
    drawText(text, topLeft = Offset(tail.x - text.size.width / 2f, tail.y + 2.dp.toPx()))
}

private fun DrawScope.drawBaseMap(map: ProjectedMap) {
    drawPath(map.land, MapLand)
    drawPath(map.land, MapCoast, style = Stroke(width = 0.8.dp.toPx()))
    drawPath(map.lakes, MapWater)
    drawPath(map.rivers, MapRiver, style = Stroke(width = 0.8.dp.toPx()))
    drawPath(
        map.borders,
        MapBorder,
        style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 3.dp.toPx()))),
    )
}

/** Ortsnamen nach Rang; ein Name, der einen bereits gesetzten überdecken würde, entfällt. */
private fun DrawScope.drawPlaceLabels(map: ProjectedMap, measurer: androidx.compose.ui.text.TextMeasurer, style: TextStyle) {
    val taken = ArrayList<Rect>()
    val gap = 2.dp.toPx()
    // Bereich um die Ortsmarke in der Mitte freihalten.
    taken += Rect(size.width / 2 - 10.dp.toPx(), size.height / 2 - 10.dp.toPx(), size.width / 2 + 10.dp.toPx(), size.height / 2 + 10.dp.toPx())
    map.places.forEach { (name, p) ->
        val text = measurer.measure(name, style)
        val rect = Rect(p.x + 4.dp.toPx(), p.y - text.size.height / 2f, p.x + 4.dp.toPx() + text.size.width, p.y + text.size.height / 2f)
        if (rect.right > size.width || rect.left < 0 || rect.top < 0 || rect.bottom > size.height) return@forEach
        if (taken.any { it.inflate(gap).overlaps(rect) }) return@forEach
        taken += rect
        drawCircle(WeatherText, radius = 2.dp.toPx(), center = p)
        drawText(text, topLeft = Offset(rect.left, rect.top))
    }
}

@Composable
private fun MapButton(label: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color(0x99000000))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (enabled) WeatherText else WeatherTextMuted.copy(alpha = 0.4f), fontSize = 20.sp)
    }
}

internal fun providerNameRes(provider: RadarProvider): Int = when (provider) {
    RadarProvider.OPENWEATHER -> R.string.weather_radar_provider_owm
    RadarProvider.TOMORROW -> R.string.weather_radar_provider_tomorrow
}

/** Kurzer Stand der Niederschlagskarte für den Einstellungsdialog. */
@Composable
internal fun radarSummary(config: RadarConfig): String = when {
    config.provider == null -> stringResource(R.string.weather_radar_off)
    !config.hasKey -> stringResource(R.string.weather_radar_no_key, stringResource(providerNameRes(config.provider)))
    else -> stringResource(R.string.weather_radar_on, stringResource(providerNameRes(config.provider)))
}

/** Dialog „Niederschlagskarte“: Anbieter wählen, eigenen Schlüssel eintragen (verschlüsselt gespeichert, nicht im Backup). */
@Composable
internal fun RadarDialog(viewModel: WeatherViewModel, config: RadarConfig, onDismiss: () -> Unit) {
    // Auswahl: 0 = aus, danach die Anbieter in Enum-Reihenfolge.
    var selected by remember { mutableStateOf(config.provider?.let { it.ordinal + 1 } ?: 0) }
    var key by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<RadarCheck?>(null) }
    var busy by remember { mutableStateOf(false) }
    val provider = if (selected == 0) null else RadarProvider.values()[selected - 1]
    val keepsStored = provider != null && provider == config.provider && config.hasKey
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = WeatherText,
        unfocusedTextColor = WeatherText,
        cursorColor = WeatherText,
        focusedLabelColor = WeatherText,
        unfocusedLabelColor = WeatherTextMuted,
        focusedBorderColor = WeatherText,
        unfocusedBorderColor = Color(0x99FFFFFF),
    )
    val options = listOf(stringResource(R.string.weather_radar_off_short)) + RadarProvider.values().map { stringResource(providerNameRes(it)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141A22),
        titleContentColor = WeatherText,
        textContentColor = WeatherText,
        title = { Text(stringResource(R.string.weather_radar_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.weather_radar_dialog_hint), style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
                ChoiceRow(stringResource(R.string.weather_radar_provider), options, selected) { selected = it; error = null }
                if (provider != null) {
                    Text(
                        stringResource(
                            when (provider) {
                                RadarProvider.OPENWEATHER -> R.string.weather_radar_hint_owm
                                RadarProvider.TOMORROW -> R.string.weather_radar_hint_tomorrow
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = WeatherTextMuted,
                    )
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it; error = null },
                        singleLine = true,
                        label = { Text(stringResource(R.string.weather_radar_key)) },
                        placeholder = if (keepsStored) ({ Text(stringResource(R.string.weather_radar_key_stored)) }) else null,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.weather_radar_privacy), style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
                }
                error?.let {
                    Text(
                        stringResource(
                            when (it) {
                                RadarCheck.KEY_MISSING -> R.string.weather_radar_error_key_missing
                                RadarCheck.KEY_INVALID -> R.string.weather_server_error_key
                                else -> R.string.weather_server_error_store
                            },
                        ),
                        color = Color(0xFFFF9E9E),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            CommandButton(
                onClick = {
                    busy = true
                    viewModel.saveRadar(provider, key) { result ->
                        busy = false
                        if (result == RadarCheck.OK) onDismiss() else error = result
                    }
                },
                enabled = !busy,
                color = WeatherText,
            ) { Text(stringResource(R.string.weather_save)) }
        },
        dismissButton = {
            CommandButton(onClick = onDismiss, color = WeatherText) { Text(stringResource(R.string.weather_cancel)) }
        },
    )
}
