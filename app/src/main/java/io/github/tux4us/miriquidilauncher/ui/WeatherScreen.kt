// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.weather.AirHour
import io.github.tux4us.miriquidilauncher.weather.BioIndicator
import io.github.tux4us.miriquidilauncher.weather.BioKind
import io.github.tux4us.miriquidilauncher.weather.BioLevel
import io.github.tux4us.miriquidilauncher.weather.Biowetter
import io.github.tux4us.miriquidilauncher.weather.DayPoint
import io.github.tux4us.miriquidilauncher.weather.GeoPlace
import io.github.tux4us.miriquidilauncher.weather.HourPoint
import io.github.tux4us.miriquidilauncher.weather.PlaceSnapshot
import io.github.tux4us.miriquidilauncher.weather.PollenType
import io.github.tux4us.miriquidilauncher.weather.ThunderLevel
import io.github.tux4us.miriquidilauncher.weather.Thunderstorm
import io.github.tux4us.miriquidilauncher.weather.WeatherCard as WeatherCardKind
import io.github.tux4us.miriquidilauncher.weather.WeatherDetailPage
import io.github.tux4us.miriquidilauncher.weather.WeatherError
import io.github.tux4us.miriquidilauncher.weather.WeatherInsights
import io.github.tux4us.miriquidilauncher.weather.WeatherMath
import io.github.tux4us.miriquidilauncher.weather.WeatherReport
import io.github.tux4us.miriquidilauncher.weather.WeatherRepository
import io.github.tux4us.miriquidilauncher.weather.WeatherUiState
import io.github.tux4us.miriquidilauncher.weather.WeatherUnits
import io.github.tux4us.miriquidilauncher.weather.WeatherViewModel
import io.github.tux4us.miriquidilauncher.weather.WebMercator

private val CardShape = RoundedCornerShape(20.dp)

// Feste Farben: Die Seite liegt über beliebigen Hintergrundbildern und muss immer gut lesbar sein.
internal val WeatherText = Color.White
internal val WeatherTextMuted = Color(0xFFD0D5DB)
internal val WeatherCard = Color(0xE6141A22)
private val WeatherPageScrim = Color(0x66000000)
private val WeatherErrorColor = Color(0xFFFF9E9E)
internal val TimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Anzeigeeinheiten der Wetterkarten; gesetzt von [WeatherScreen] und der Startseiten-Card. */
internal val LocalWeatherUnits = staticCompositionLocalOf { WeatherUnits() }

/**
 * Wetterseite rechts neben dem Launcher. [active] ist `true`, solange die Seite sichtbar ist; dann werden
 * veraltete Daten aktualisiert. [dogsShown] = Hunde-Scope ist eingeblendet (steuert die Karte „Hunde-Wetter“).
 */
@Composable
fun WeatherScreen(viewModel: WeatherViewModel, active: Boolean, dogsShown: Boolean, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(active) {
        if (active) viewModel.onScreenShown()
    }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.useCurrentLocation() else viewModel.onLocationPermissionDenied()
    }
    val requestLocation = { locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
    var detail by remember { mutableStateOf<DetailContent?>(null) }
    // Geöffnete Detailseiten (Tag/Stunde) als Stapel, kodiert für rememberSaveable; die oberste wird angezeigt.
    var pageStack by rememberSaveable { mutableStateOf("") }
    val pages = pageStack.split('|').filter { it.isNotEmpty() }.mapNotNull(WeatherDetailPage::decode)
    fun setPages(list: List<WeatherDetailPage>) {
        pageStack = list.joinToString("|") { it.encode() }
    }
    BackHandler(enabled = active && pages.isNotEmpty()) { setPages(pages.dropLast(1)) }
    // Ortswechsel: Detailseiten gehören zum bisherigen Ort und werden geschlossen.
    val placeKey = state.place?.key
    var pagesPlace by rememberSaveable { mutableStateOf(placeKey) }
    LaunchedEffect(placeKey) {
        if (placeKey != pagesPlace) {
            pagesPlace = placeKey
            pageStack = ""
        }
    }
    var editShadow by remember { mutableStateOf(false) }
    var editServer by remember { mutableStateOf(false) }
    var editSettings by remember { mutableStateOf(false) }
    if (editServer) WeatherServerDialog(viewModel, onDismiss = { editServer = false })
    if (editSettings) {
        WeatherSettingsDialog(
            state = state,
            viewModel = viewModel,
            dogsShown = dogsShown,
            onServer = { editSettings = false; editServer = true },
            onDismiss = { editSettings = false },
        )
    }
    CompositionLocalProvider(LocalWeatherUnits provides state.units) {
    detail?.let { content -> DetailDialog(content, onDismiss = { detail = null }) }
    if (editShadow) {
        ShadowHeightDialog(
            current = state.shadowHeights,
            onSave = viewModel::setShadowHeights,
            onDismiss = { editShadow = false },
        )
    }

    val skyReport = state.report
    val sky = state.backgroundAnimated && skyReport != null
    CompositionLocalProvider(LocalContentColor provides WeatherText) {
    Box(modifier.fillMaxSize()) {
    if (sky && skyReport != null) WeatherBackground(skyReport.forecast.current, skyReport.place.latitude, active)
    // Die Liste endet über der Tastatur (`imePadding`), damit das Suchfeld beim Tippen sichtbar bleibt; die übrigen
    // Leisten kommen als Innenabstand hinzu. Die Tastatur ist dort ausgenommen, sonst zählte sie doppelt.
    LazyColumn(
        modifier = Modifier.fillMaxSize().then(if (sky) Modifier else Modifier.background(WeatherPageScrim)).imePadding(),
        contentPadding = WindowInsets.safeDrawing.exclude(WindowInsets.ime).asPaddingValues(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Spacer(Modifier.size(4.dp)) }
        item {
            WeatherHeader(
                state = state,
                onQueryChange = viewModel::setSearchQuery,
                onClearQuery = viewModel::clearSearch,
                onRefresh = viewModel::refresh,
                onUseLocation = requestLocation,
                onSettings = { editSettings = true },
                onToggleFavorite = { state.place?.let(viewModel::toggleFavorite) },
            )
        }
        if (state.searchQuery.isNotBlank()) {
            item {
                SearchResults(state = state, onSelect = viewModel::selectPlace)
            }
        } else {
            if (state.favorites.isNotEmpty()) {
                item { FavoriteChips(state.favorites, onSelect = viewModel::selectPlace) }
            }
            item { StatusMessage(state, onRequestLocation = requestLocation) }
            val report = state.report
            if (report != null) {
                weatherSections(
                    report, state, dogsShown,
                    onSelectPlace = viewModel::selectPlace,
                    onDetail = { detail = it },
                    onOpenPage = { setPages(pages + it) },
                    onEditShadow = { editShadow = true },
                    onRadarLoad = viewModel::loadRadar,
                    onRadarZoom = viewModel::setRadarZoom,
                    onRadarWind = viewModel::loadRadarWind,
                )
            }
        }
        // Platz für die schwebende Home-/Nachbar-Leiste unten rechts, damit die letzte Karte erreichbar bleibt.
        item { Spacer(Modifier.height(scopeBottomClearance)) }
    }
    val pageReport = state.report
    val top = pages.lastOrNull()
    if (top != null && pageReport != null) {
        WeatherDetailScreen(
            page = top,
            report = pageReport,
            onBack = { setPages(pages.dropLast(1)) },
            onNavigate = { setPages(pages.dropLast(1) + it) },
            onOpen = { setPages(pages + it) },
        )
    }
    }
    }
    }
}

// region Kopfbereich ---------------------------------------------------------------------------

@Composable
private fun WeatherHeader(
    state: WeatherUiState,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onRefresh: () -> Unit,
    onUseLocation: () -> Unit,
    onSettings: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = state.place?.name ?: stringResource(R.string.weather_title),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
            if (state.place != null) {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        painter = painterResource(if (state.isFavorite) R.drawable.ic_star else R.drawable.ic_star_border),
                        contentDescription = stringResource(
                            if (state.isFavorite) R.string.weather_favorite_remove else R.string.weather_favorite_add,
                        ),
                    )
                }
                if (state.loading) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = WeatherText)
                } else {
                    IconButton(onClick = onRefresh) {
                        Icon(painterResource(R.drawable.ic_refresh), stringResource(R.string.weather_refresh))
                    }
                }
            }
            IconButton(onClick = onUseLocation) {
                Icon(painterResource(R.drawable.ic_my_location), stringResource(R.string.weather_use_location))
            }
            IconButton(onClick = onSettings) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.weather_settings_title))
            }
        }
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp)),
            singleLine = true,
            placeholder = { Text(stringResource(R.string.weather_search_hint)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
            trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                    CommandButton(onClick = onClearQuery, color = WeatherText) { Text(stringResource(R.string.weather_search_clear)) }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = WeatherText,
                unfocusedTextColor = WeatherText,
                cursorColor = WeatherText,
                focusedPlaceholderColor = WeatherTextMuted,
                unfocusedPlaceholderColor = WeatherTextMuted,
                focusedLeadingIconColor = WeatherText,
                unfocusedLeadingIconColor = WeatherText,
                // Fläche und Randlinie zeichnet der Glas-Stil.
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun SearchResults(state: WeatherUiState, onSelect: (GeoPlace) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        when {
            state.searching -> Text(stringResource(R.string.weather_searching), style = MaterialTheme.typography.bodyMedium)
            state.searchFailed -> Text(stringResource(R.string.weather_search_failed), color = WeatherErrorColor)
            state.searchResults.isEmpty() && state.searchQuery.trim().length >= 2 ->
                Text(stringResource(R.string.weather_search_no_results), style = MaterialTheme.typography.bodyMedium)
            else -> state.searchResults.forEach { place ->
                Text(
                    text = place.name,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(place) }
                        .padding(vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun FavoriteChips(favorites: List<GeoPlace>, onSelect: (GeoPlace) -> Unit) {
    Row(
        Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        favorites.forEach { place ->
            AssistChip(
                onClick = { onSelect(place) },
                label = { Text(place.name.substringBefore(',')) },
                leadingIcon = {
                    Icon(painterResource(R.drawable.ic_star), null, Modifier.size(18.dp))
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = WeatherCard,
                    labelColor = WeatherText,
                    leadingIconContentColor = WeatherText,
                ),
                border = BorderStroke(1.dp, Color(0x99FFFFFF)),
            )
        }
    }
}

@Composable
private fun StatusMessage(state: WeatherUiState, onRequestLocation: () -> Unit) {
    val padding = Modifier.padding(horizontal = 16.dp)
    Column(padding, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when {
            state.place == null && state.error == null && !state.loading ->
                Text(stringResource(R.string.weather_no_place), style = MaterialTheme.typography.bodyLarge)
            state.loading && state.report == null ->
                Text(stringResource(R.string.weather_loading), style = MaterialTheme.typography.bodyLarge)
        }
        val error = state.error
        if (error != null) {
            val text = when (error) {
                WeatherError.NETWORK -> R.string.weather_error_network
                WeatherError.DATA -> R.string.weather_error_data
                WeatherError.LOCATION_UNAVAILABLE -> R.string.weather_error_location
                WeatherError.LOCATION_PERMISSION -> R.string.weather_error_permission
            }
            Text(stringResource(text), color = WeatherErrorColor, style = MaterialTheme.typography.bodyMedium)
            if (error == WeatherError.LOCATION_PERMISSION) {
                CommandButton(onClick = onRequestLocation, color = WeatherText) { Text(stringResource(R.string.weather_permission_location_button)) }
            }
            if (state.showsStaleData) {
                val time = state.report?.let { formatMillis(it.fetchedAtMillis, it.forecast.utcOffsetSeconds) }.orEmpty()
                Text(stringResource(R.string.weather_stale_notice, time), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// endregion

// region Abschnitte ------------------------------------------------------------------------------

private fun LazyListScope.weatherSections(
    report: WeatherReport,
    state: WeatherUiState,
    dogsShown: Boolean,
    onSelectPlace: (GeoPlace) -> Unit,
    onDetail: (DetailContent) -> Unit,
    onOpenPage: (WeatherDetailPage) -> Unit,
    onEditShadow: () -> Unit,
    onRadarLoad: (List<WebMercator.Tile>) -> Unit,
    onRadarZoom: (Int) -> Unit,
    onRadarWind: (List<Pair<Double, Double>>) -> Unit,
) {
    val now = report.forecast.localNow()
    val hourStart = now.withMinute(0).withSecond(0).withNano(0)
    val upcoming = report.forecast.hours.filter { !it.time.isBefore(hourStart) }.take(24)

    item { CurrentCard(report, state.customServer, now) }
    for (card in state.cards.visible) {
        when (card) {
            WeatherCardKind.RAIN_SOON -> WeatherInsights.rainSoon(report.forecast.minutely, now)?.let { soon -> item { RainSoonCard(soon) } }
            // Nur mit Anbieter und eigenem Schlüssel; ohne Einrichtung entfällt die Karte.
            WeatherCardKind.RADAR -> if (state.radar.config.configured) item { RadarCard(report, state.radar, onRadarLoad, onRadarZoom,  onRadarWind) }
            WeatherCardKind.SUMMARY -> if (upcoming.size >= 2) item { SummaryCard(report, hourStart) }
            WeatherCardKind.HOURLY -> if (upcoming.size >= 2) item { MeteogramCard(report, hourStart, onOpenPage) }
            WeatherCardKind.DAILY -> if (report.forecast.days.isNotEmpty()) item { DailyCard(report, now, onOpenPage) }
            WeatherCardKind.FAVORITES -> if (state.favorites.isNotEmpty()) item { FavoritesCard(state.favorites, state.snapshots, state.place, onSelectPlace) }
            WeatherCardKind.WIND -> if (upcoming.size >= 2) item { WindCard(upcoming) }
            WeatherCardKind.THUNDER -> item { ThunderCard(report.forecast.hours, now) }
            // Die Karte „Hunde-Wetter“ erscheint nur bei eingeblendeter Hunde-Scope.
            WeatherCardKind.DOG -> if (dogsShown) item { DogWeatherCard(report, now) }
            WeatherCardKind.SNOW -> WeatherInsights.snowOutlook(report.forecast.hours, hourStart)?.let { snow ->
                item { SnowCard(snow, hourStart.toLocalDate()) }
            }
            WeatherCardKind.AIR -> item { AirCard(report.air, hourStart) }
            WeatherCardKind.PRESSURE -> WeatherInsights.pressureOutlook(report.forecast.hours, hourStart)?.let { p -> item { PressureCard(p) } }
            WeatherCardKind.BIO -> item { BioCard(report, hourStart) }
            WeatherCardKind.UV -> if (hasUv(report, now)) item { UvCard(report, now, onDetail) }
            WeatherCardKind.SUN_MOON -> item { SunMoonCard(report, now, state.shadowHeights, onEditShadow) }
        }
    }
    item { Footer() }
}

/**
 * Inhalt eines Detaildialogs; Titel und Zeilen sind bereits übersetzt. [hours] (optional) zeigt den Stundenverlauf als
 * Meteogramm über den Zeilen, [isDay] bestimmt dort die Nachtspalten.
 */
internal data class DetailContent(
    val title: String,
    val lines: List<String>,
    val hours: List<HourPoint> = emptyList(),
    val isDay: (HourPoint) -> Boolean = { true },
)

/**
 * Glas-Karte mit optionalem Titel. [info] erscheint hinter einem Info-Symbol neben dem Titel (Hinweise, Quellen,
 * Richtwerte), damit die Karte selbst kurz bleibt.
 */
@Composable
internal fun SectionCard(title: String?, modifier: Modifier = Modifier, info: String? = null, content: @Composable () -> Unit) {
    var showInfo by remember { mutableStateOf(false) }
    if (showInfo && info != null) {
        DetailDialog(DetailContent(title ?: stringResource(R.string.weather_info_title), listOf(info)), onDismiss = { showInfo = false })
    }
    Column(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .glass(CardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides WeatherText) {
            if (title != null || info != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (info != null) {
                        IconButton(onClick = { showInfo = true }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                painterResource(R.drawable.ic_info),
                                stringResource(R.string.weather_info),
                                tint = WeatherTextMuted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            content()
        }
    }
}

// region Aktuell -------------------------------------------------------------------------------------

/** Kennzahl im Raster der Karte „Aktuell“: Beschriftung klein, Wert darunter. */
@Composable
internal fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = WeatherTextMuted, maxLines = 1)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CurrentCard(report: WeatherReport, customServer: Boolean, now: LocalDateTime) {
    val units = LocalWeatherUnits.current
    val c = report.forecast.current
    val codes = stringArrayResource(R.array.weather_codes)
    val dirs = stringArrayResource(R.array.weather_wind_dirs)
    val beaufortNames = stringArrayResource(R.array.weather_beaufort)
    val uvLevels = stringArrayResource(R.array.weather_uv_levels)
    val description = WeatherMath.weatherCodeIndex(c.weatherCode)?.let { codes[it] } ?: "–"
    val bft = WeatherMath.beaufort(c.windSpeed)
    var expanded by rememberSaveable { mutableStateOf(false) }
    SectionCard(null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(WeatherMath.weatherEmoji(c.weatherCode, c.isDay), fontSize = 56.sp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(units.tempShort(c.temperature), fontSize = 56.sp, fontWeight = FontWeight.Light)
                Text(description, style = MaterialTheme.typography.titleMedium)
            }
        }
        Text(stringResource(R.string.weather_feels_like, units.tempNumber(c.feelsLike)))
        WeatherInsights.deltaToYesterday(report.forecast.hours, now, c.temperature)?.let { delta ->
            val shown = units.tempDelta(abs(delta)).roundToInt().toString()
            Text(
                when {
                    abs(delta) < WeatherInsights.YESTERDAY_DELTA_K -> stringResource(R.string.weather_yesterday_same)
                    delta > 0 -> stringResource(R.string.weather_yesterday_warmer, shown)
                    else -> stringResource(R.string.weather_yesterday_colder, shown)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = WeatherTextMuted,
            )
        }
        val cell = Modifier
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric(stringResource(R.string.weather_cur_wind), units.speedText(c.windSpeed) + " " + dirs[WeatherMath.compassIndex(c.windDirection)], cell.weight(1f))
            Metric(stringResource(R.string.weather_cur_gusts), units.speedText(c.windGusts), cell.weight(1f))
            Metric(stringResource(R.string.weather_cur_humidity), "${c.humidity} %", cell.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric(stringResource(R.string.weather_cur_precip), units.precipText(c.precipitation), cell.weight(1f))
            Metric(stringResource(R.string.weather_cur_uv), oneDecimal(c.uvIndex) + " · " + uvLevels[WeatherMath.uvLevel(c.uvIndex)], cell.weight(1f))
            Metric(stringResource(R.string.weather_cur_pressure), units.pressureText(c.pressure), cell.weight(1f))
        }
        if (expanded) {
            val hourNow = WeatherInsights.hourAt(report.forecast.hours, now)
            Text(
                stringResource(
                    R.string.weather_wind_value,
                    beaufortNames[bft], dirs[WeatherMath.compassIndex(c.windDirection)], units.speedText(c.windSpeed), bft,
                ),
            )
            Text(stringResource(R.string.weather_dewpoint_value, units.tempNumber(WeatherMath.dewPoint(c.temperature, c.humidity))))
            val cloud = c.cloudCover ?: hourNow?.cloudCover?.roundToInt()
            if (cloud != null) Text(stringResource(R.string.weather_cloud_value, cloud))
            hourNow?.visibility?.let { Text(stringResource(R.string.weather_visibility_value, kilometers(it))) }
            hourNow?.soilTemperature?.let { Text(stringResource(R.string.weather_ground_value, units.tempNumber(it))) }
        }
        CommandButton(onClick = { expanded = !expanded }, color = WeatherText) {
            Text(stringResource(if (expanded) R.string.weather_less else R.string.weather_more))
        }
        val source = if (customServer) stringResource(R.string.weather_source_custom) else "Open-Meteo.com"
        Text(
            stringResource(
                R.string.weather_source_line,
                source,
                formatMillis(report.fetchedAtMillis, report.forecast.utcOffsetSeconds),
                coordinates(report.place),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = WeatherTextMuted,
        )
    }
}

/** Koordinaten mit zwei Nachkommastellen und Himmelsrichtung, z. B. „49,05° N, 19,83° O“. */
@Composable
private fun coordinates(place: GeoPlace): String {
    val ns = stringResource(if (place.latitude >= 0) R.string.weather_coord_n else R.string.weather_coord_s)
    val ew = stringResource(if (place.longitude >= 0) R.string.weather_coord_e else R.string.weather_coord_w)
    val f = { v: Double -> String.format(Locale.getDefault(), "%.2f", abs(v)) }
    return "${f(place.latitude)}° $ns, ${f(place.longitude)}° $ew"
}

// endregion

// region Verlauf und Tage ----------------------------------------------------------------------------

@Composable
private fun MeteogramCard(report: WeatherReport, hourStart: LocalDateTime, onOpenPage: (WeatherDetailPage) -> Unit) {
    val units = LocalWeatherUnits.current
    val days = report.forecast.days
    val hours = remember(report, hourStart) { report.forecast.hours.filter { !it.time.isBefore(hourStart) }.take(48) }
    val isDay = remember(report) { { h: HourPoint -> WeatherInsights.isDaylight(h, days) } }
    SectionCard(stringResource(R.string.weather_section_meteogram), info = stringResource(R.string.weather_meteogram_info)) {
        Meteogram(
            hours = hours,
            isDay = isDay,
            units = units,
            description = stringResource(
                R.string.weather_meteogram_desc,
                units.tempShort(hours.minOf { it.temperature }), units.tempShort(hours.maxOf { it.temperature }),
                units.precipText(hours.sumOf { it.precipitation }),
            ),
            onHourTap = { h -> onOpenPage(WeatherDetailPage.Hour(h.time)) },
        )
        Text(
            stringResource(R.string.weather_meteogram_legend, units.precipText(meteogramPrecipScale(hours))),
            style = MaterialTheme.typography.bodySmall,
            color = WeatherTextMuted,
        )
    }
}

@Composable
private fun DailyCard(report: WeatherReport, now: LocalDateTime, onOpenPage: (WeatherDetailPage) -> Unit) {
    val units = LocalWeatherUnits.current
    val codes = stringArrayResource(R.array.weather_codes)
    val format = remember { DateTimeFormatter.ofPattern("EEE d.M.", Locale.getDefault()) }
    val today = stringResource(R.string.weather_today)
    val allDays = report.forecast.days.filter { !it.date.isBefore(now.toLocalDate()) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    val shown = if (showAll) allDays else allDays.take(WeatherRepository.RELIABLE_DAYS)
    // Spannweite aller gezeigten Tage für die Temperaturbalken.
    val low = shown.minOfOrNull { it.temperatureMin } ?: 0.0
    val high = shown.maxOfOrNull { it.temperatureMax } ?: 0.0
    SectionCard(stringResource(R.string.weather_daily_title), info = stringResource(R.string.weather_daily_info)) {
        shown.forEachIndexed { index, day ->
            if (index == WeatherRepository.RELIABLE_DAYS) {
                Text(
                    stringResource(R.string.weather_daily_uncertain),
                    style = MaterialTheme.typography.labelMedium,
                    color = WeatherTextMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            val label = if (day.date == now.toLocalDate()) today else day.date.format(format)
            val description = WeatherMath.weatherCodeIndex(day.weatherCode)?.let { codes[it] } ?: "–"
            val precip = stringResource(
                R.string.weather_daily_precip,
                day.precipitationProbabilityMax, units.precipText(day.precipitationSum ?: 0.0),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenPage(WeatherDetailPage.Day(day.date)) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = "$label, $description, ${units.tempShort(day.temperatureMin)} – ${units.tempShort(day.temperatureMax)}, $precip"
                    }
                    .padding(vertical = 4.dp),
            ) {
                Text(label, modifier = Modifier.width(70.dp), maxLines = 1)
                Text(WeatherMath.weatherEmoji(day.weatherCode), fontSize = 20.sp, modifier = Modifier.width(30.dp))
                Text(
                    precip,
                    style = MaterialTheme.typography.bodySmall,
                    color = WeatherTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(units.tempShort(day.temperatureMin), color = WeatherTextMuted, modifier = Modifier.width(34.dp), maxLines = 1)
                TemperatureRange(day.temperatureMin, day.temperatureMax, low, high, Modifier.width(56.dp))
                Text(
                    units.tempShort(day.temperatureMax),
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.width(38.dp).padding(start = 6.dp),
                    maxLines = 1,
                )
            }
        }
        if (allDays.size > WeatherRepository.RELIABLE_DAYS) {
            CommandButton(onClick = { showAll = !showAll }, color = WeatherText) {
                Text(if (showAll) stringResource(R.string.weather_daily_less) else stringResource(R.string.weather_daily_more, allDays.size))
            }
        }
    }
}

/** Balken des Tagesbereichs (Tiefst- bis Höchstwert) innerhalb der Spannweite [low]..[high] aller gezeigten Tage. */
@Composable
private fun TemperatureRange(min: Double, max: Double, low: Double, high: Double, modifier: Modifier = Modifier) {
    Canvas(modifier.height(6.dp)) {
        val span = (high - low).coerceAtLeast(1.0)
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(Color(0x33FFFFFF), size = size, cornerRadius = r)
        val start = (size.width * ((min - low) / span)).toFloat()
        val end = (size.width * ((max - low) / span)).toFloat().coerceAtLeast(start + size.height)
        drawRoundRect(
            Brush.horizontalGradient(listOf(ChartBlue, ChartYellow), startX = 0f, endX = size.width),
            topLeft = Offset(start, 0f),
            size = Size(end - start, size.height),
            cornerRadius = r,
        )
    }
}

// endregion

// region Favoriten -----------------------------------------------------------------------------------

@Composable
private fun FavoritesCard(favorites: List<GeoPlace>, snapshots: List<PlaceSnapshot>, current: GeoPlace?, onSelect: (GeoPlace) -> Unit) {
    val units = LocalWeatherUnits.current
    SectionCard(stringResource(R.string.weather_section_favorites), info = stringResource(R.string.weather_fav_info)) {
        if (snapshots.isEmpty()) {
            Text(stringResource(R.string.weather_fav_loading), style = MaterialTheme.typography.bodyMedium)
            return@SectionCard
        }
        val byKey = snapshots.associateBy { it.place.key }
        favorites.forEach { place ->
            val s = byKey[place.key] ?: return@forEach
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(place) }
                    .padding(vertical = 4.dp),
            ) {
                Text(WeatherMath.weatherEmoji(s.weatherCode, s.isDay), fontSize = 20.sp, modifier = Modifier.width(32.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        place.name.substringBefore(','),
                        fontWeight = if (current?.key == place.key) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (s.temperatureMin != null && s.temperatureMax != null) {
                        Text(
                            stringResource(
                                R.string.weather_fav_line,
                                units.tempShort(s.temperatureMin), units.tempShort(s.temperatureMax), s.precipitationProbabilityMax ?: 0,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = WeatherTextMuted,
                        )
                    }
                }
                Text(units.tempShort(s.temperature), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Light)
            }
        }
    }
}

// endregion

@Composable
private fun ThunderCard(hours: List<HourPoint>, now: LocalDateTime) {
    val levels = stringArrayResource(R.array.weather_thunder_levels)
    val forecast = remember(hours, now.hour, now.toLocalDate()) { Thunderstorm.forecast(hours, now, 12) }
    SectionCard(stringResource(R.string.weather_section_thunder), info = stringResource(R.string.weather_thunder_note)) {
        val peak = forecast.peak
        if (peak == null) {
            Text(stringResource(R.string.weather_thunder_none))
        } else {
            LevelDot(thunderColor(forecast.maxLevel), levels[forecast.maxLevel.ordinal]) {
                Text(
                    stringResource(
                        R.string.weather_thunder_summary,
                        levels[forecast.maxLevel.ordinal], peak.hour.time.format(TimeFormat),
                    ),
                )
            }
            forecast.entries.forEach { e ->
                Text(
                    stringResource(
                        R.string.weather_thunder_line,
                        e.hour.time.format(TimeFormat), levels[e.level.ordinal],
                        e.hour.cape.roundToInt().toString(), e.hour.precipitationProbability,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun AirCard(air: List<AirHour>, hourStart: LocalDateTime) {
    val airDays = remember(air, hourStart.toLocalDate()) { WeatherInsights.airDays(air, hourStart.toLocalDate()) }
    val dayFormat = remember { DateTimeFormatter.ofPattern("EEE d.M.", Locale.getDefault()) }
    val todayLabel = stringResource(R.string.weather_today)
    val aqiLevels = stringArrayResource(R.array.weather_aqi_levels)
    val pollenLevels = stringArrayResource(R.array.weather_pollen_levels)
    val pollenNames = stringArrayResource(R.array.weather_pollen_types)
    val hour = air.firstOrNull { !it.time.isBefore(hourStart) } ?: air.lastOrNull()
    SectionCard(stringResource(R.string.weather_section_air)) {
        if (hour == null) {
            Text(stringResource(R.string.weather_air_unavailable))
            return@SectionCard
        }
        val aqi = WeatherMath.aqiLevel(hour.pm25)
        LevelDot(levelColor(aqi, 5), aqiLevels[aqi]) {
            Text(aqiLevels[aqi], fontWeight = FontWeight.Medium)
        }
        Text(stringResource(R.string.weather_air_pm25, oneDecimal(hour.pm25)))
        Text(stringResource(R.string.weather_air_pm10, oneDecimal(hour.pm10)))
        Text(stringResource(R.string.weather_air_no2, oneDecimal(hour.no2)))
        Text(stringResource(R.string.weather_air_ozone, oneDecimal(hour.ozone)))
        hour.europeanAqi?.let { eaqi ->
            Text(stringResource(R.string.weather_air_eaqi, eaqi.roundToInt().toString(), aqiLevels[WeatherMath.eaqiLevel(eaqi)]))
        }
        hour.dust?.let { Text(stringResource(R.string.weather_air_dust, oneDecimal(it))) }
        hour.sulphurDioxide?.let { Text(stringResource(R.string.weather_air_so2, oneDecimal(it))) }
        hour.carbonMonoxide?.let { Text(stringResource(R.string.weather_air_co, it.roundToInt().toString())) }
        Text(stringResource(R.string.weather_pollen_title), style = MaterialTheme.typography.titleSmall)
        val active = PollenType.values().mapNotNull { type ->
            val grains = hour.pollen[type] ?: return@mapNotNull null
            val level = WeatherMath.pollenLevel(grains)
            if (level == 0) null else Triple(type, level, grains)
        }
        if (active.isEmpty()) {
            Text(stringResource(R.string.weather_pollen_none), style = MaterialTheme.typography.bodySmall)
        } else {
            active.forEach { (type, level, grains) ->
                LevelDot(levelColor(level, 4), pollenLevels[level]) {
                    Text("${pollenNames[type.ordinal]}: ${pollenLevels[level]} (${grains.roundToInt()}/m³)")
                }
            }
        }
        if (airDays.size >= 2) {
            Text(stringResource(R.string.weather_air_days_title), style = MaterialTheme.typography.titleSmall)
            airDays.forEach { d ->
                val pollenText = d.topPollen?.let { type ->
                    stringResource(R.string.weather_air_day_pollen, pollenNames[type.ordinal], pollenLevels[d.pollenLevel])
                } ?: stringResource(R.string.weather_air_day_pollen_none)
                val label = if (d.date == hourStart.toLocalDate()) todayLabel else d.date.format(dayFormat)
                Text(
                    stringResource(R.string.weather_air_day_line, label, aqiLevels[d.aqiLevel], oneDecimal(d.pm25Max), pollenText),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun BioCard(report: WeatherReport, hourStart: LocalDateTime) {
    val f = report.forecast
    val result = remember(report) {
        val pressures = f.hours.filter { !it.time.isAfter(hourStart) }.mapNotNull { it.pressure }.takeLast(4)
        val current = f.hours.firstOrNull { it.time == hourStart }
        Biowetter.evaluate(
            pressureHourly = pressures,
            tempC = f.current.temperature,
            relHumidityPct = f.current.humidity,
            windSpeedKmh = f.current.windSpeed,
            cape = current?.cape ?: -1.0,
            weatherCode = f.current.weatherCode,
            precipitationProbability = current?.precipitationProbability ?: 0,
        )
    }
    val levels = stringArrayResource(R.array.weather_bio_levels)
    SectionCard(stringResource(R.string.weather_section_bio), info = stringResource(R.string.weather_bio_disclaimer)) {
        val overallText = if (result.overall <= BioLevel.LOW) {
            stringResource(R.string.weather_bio_summary_none)
        } else {
            stringResource(R.string.weather_bio_summary, levels[result.overall.ordinal])
        }
        LevelDot(levelColor(result.overall.ordinal, 4), levels[result.overall.ordinal]) {
            Text(overallText, fontWeight = FontWeight.Medium)
        }
        result.indicators.forEach { BioRow(it, levels) }
    }
}

@Composable
private fun BioRow(indicator: BioIndicator, levels: Array<String>) {
    val ordinal = indicator.level.ordinal
    val name = stringResource(
        when (indicator.kind) {
            BioKind.PRESSURE -> R.string.weather_bio_pressure
            BioKind.HUMIDITY -> R.string.weather_bio_humidity
            BioKind.HEAT -> R.string.weather_bio_heat
            BioKind.COLD -> R.string.weather_bio_cold
            BioKind.THERMAL_NEUTRAL -> R.string.weather_bio_thermal_neutral
            BioKind.CAPE -> R.string.weather_bio_cape
        },
    )
    val v = indicator.value
    val units = LocalWeatherUnits.current
    val valueText = when (indicator.kind) {
        BioKind.PRESSURE -> if (v == null) stringResource(R.string.weather_bio_pressure_unknown)
        else stringResource(R.string.weather_bio_pressure_value, units.pressureDeltaText(v))
        BioKind.HUMIDITY -> stringResource(R.string.weather_bio_humidity_value, oneDecimal(units.temp(v ?: 0.0)))
        BioKind.HEAT -> stringResource(R.string.weather_bio_heat_value, oneDecimal(units.temp(v ?: 0.0)))
        BioKind.COLD -> stringResource(R.string.weather_bio_cold_value, oneDecimal(units.temp(v ?: 0.0)))
        BioKind.THERMAL_NEUTRAL -> stringResource(R.string.weather_bio_neutral_value)
        BioKind.CAPE -> stringResource(R.string.weather_bio_cape_value, (v ?: 0.0).roundToInt().toString())
    }
    val text = when (indicator.kind) {
        BioKind.PRESSURE -> stringArrayResource(R.array.weather_bio_pressure_text)[ordinal]
        BioKind.HUMIDITY -> stringArrayResource(R.array.weather_bio_humidity_text)[ordinal]
        BioKind.HEAT -> stringArrayResource(R.array.weather_bio_heat_text)[ordinal]
        BioKind.COLD -> stringArrayResource(R.array.weather_bio_cold_text)[ordinal]
        BioKind.THERMAL_NEUTRAL -> stringResource(R.string.weather_bio_neutral_text)
        BioKind.CAPE -> stringArrayResource(R.array.weather_bio_cape_text)[
            when (indicator.thunderLevel) {
                ThunderLevel.HIGH -> 2
                ThunderLevel.MODERATE -> 1
                else -> 0
            },
        ]
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        LevelDot(levelColor(ordinal, 4), levels[ordinal]) {
            Text("$name · $valueText", fontWeight = FontWeight.Medium)
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
    }
}

@Composable
private fun Footer() {
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AttributionLink(R.string.weather_attr_open_meteo, "https://open-meteo.com/") { openWebLink(context, it) }
        AttributionLink(R.string.weather_attr_cams, "https://atmosphere.copernicus.eu/") { openWebLink(context, it) }
        AttributionLink(R.string.weather_attr_osm, "https://www.openstreetmap.org/copyright") { openWebLink(context, it) }
        Text(stringResource(R.string.weather_privacy_note), style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
    }
}

// endregion

// region Hilfen ------------------------------------------------------------------------------------

/** Farbpunkt plus Text: Die Stufe ist nie nur an der Farbe erkennbar. */
@Composable
internal fun LevelDot(color: Color, contentDescription: String, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { stateDescription = contentDescription },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        content()
    }
}

internal fun levelColor(level: Int, max: Int): Color {
    val ratio = if (max == 0) 0f else level.toFloat() / max
    return when {
        ratio <= 0.0f -> Color(0xFF66BB6A)
        ratio <= 0.25f -> Color(0xFFC0CA33)
        ratio <= 0.5f -> Color(0xFFFFB300)
        ratio <= 0.75f -> Color(0xFFFB8C00)
        else -> Color(0xFFE53935)
    }
}

private fun thunderColor(level: ThunderLevel): Color = when (level) {
    ThunderLevel.LOW -> Color(0xFF66BB6A)
    ThunderLevel.MODERATE -> Color(0xFFFFB300)
    ThunderLevel.HIGH -> Color(0xFFE53935)
}

/** Meter als Kilometer mit einer Nachkommastelle. */
internal fun kilometers(meters: Double): String = String.format(Locale.getDefault(), "%.1f", meters / 1000.0)

internal fun oneDecimal(v: Double): String = String.format(Locale.getDefault(), "%.1f", v)

private fun formatMillis(millis: Long, utcOffsetSeconds: Int): String =
    Instant.ofEpochMilli(millis).atZone(java.time.ZoneOffset.ofTotalSeconds(utcOffsetSeconds)).format(TimeFormat)

// endregion
