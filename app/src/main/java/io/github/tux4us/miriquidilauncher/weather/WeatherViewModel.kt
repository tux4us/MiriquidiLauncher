// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.tux4us.miriquidilauncher.feed.ServerUrl
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class WeatherError { NETWORK, LOCATION_UNAVAILABLE, LOCATION_PERMISSION, DATA }

/** Ergebnis der Eingabe des eigenen Wetterservers. */
enum class ServerCheck { OK, FORECAST_NOT_HTTPS, FORECAST_INVALID, AIR_NOT_HTTPS, AIR_INVALID, KEY_INVALID, STORE_FAILED }

/** Eine geladene Kachel der Niederschlagskarte. */
class RadarTileImage(val provider: RadarProvider, val zoom: Int, val x: Int, val y: Int, val bitmap: Bitmap, val fetchedAt: Long)

/** Zustand der Niederschlagskarte; [tiles] nach „Zoom/x/y“. */
data class RadarUiState(
    val config: RadarConfig = RadarConfig(),
    val tiles: Map<String, RadarTileImage> = emptyMap(),
    val loading: Boolean = false,
    val error: RadarError? = null,
    /** Abrufzeit der ältesten angezeigten Kachel (für die Zeitangabe in der Karte). */
    val fetchedAt: Long = 0L,
    /** Windpfeile (Open-Meteo) für das Raster [windKey]. */
    val wind: List<WindPoint> = emptyList(),
    val windKey: String = "",
    val windFetchedAt: Long = 0L,
) {
    companion object {
        fun tileKey(zoom: Int, x: Int, y: Int) = "$zoom/$x/$y"
    }
}

data class WeatherUiState(
    val place: GeoPlace? = null,
    val report: WeatherReport? = null,
    val loading: Boolean = false,
    val error: WeatherError? = null,
    val favorites: List<GeoPlace> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<GeoPlace> = emptyList(),
    val searching: Boolean = false,
    val searchFailed: Boolean = false,
    val shadowHeights: ShadowHeights = ShadowHeights(ShadowHeights.DEFAULT_PERSON_M, ShadowHeights.DEFAULT_OBJECT_M),
    /** `true`, wenn ein eigener Wetterserver eingetragen ist. */
    val customServer: Boolean = false,
    /** Animierter Wetter-Hintergrund eingeschaltet. */
    val backgroundAnimated: Boolean = true,
    val units: WeatherUnits = WeatherUnits(),
    val cards: WeatherCardConfig = WeatherCardConfig(),
    val notify: WeatherNotifySettings = WeatherNotifySettings(),
    /** Benachrichtigungen wurden eingeschaltet, die Berechtigung aber verweigert. */
    val notifyPermissionDenied: Boolean = false,
    /** Kurzwerte der Favoriten (Übersicht); leer, solange nicht abgerufen. */
    val snapshots: List<PlaceSnapshot> = emptyList(),
    val radar: RadarUiState = RadarUiState(),
) {
    /** `true`, wenn der angezeigte Bericht nicht aus dem aktuellen Abruf stammt (Fehler beim Aktualisieren). */
    val showsStaleData: Boolean get() = report != null && error != null
    val isFavorite: Boolean get() = place != null && favorites.any { it.key == place.key }
}

class WeatherViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = WeatherRepository()
    private val store = WeatherStore(application)
    private val locationHelper = LocationHelper(application)

    private val _state = MutableStateFlow(WeatherUiState())
    val state: StateFlow<WeatherUiState> = _state.asStateFlow()

    private var fetchJob: Job? = null
    private var searchJob: Job? = null
    private var initialized = false
    private var snapshotJob: Job? = null
    private var snapshotsFetchedAt = 0L
    private var snapshotKeys: List<String> = emptyList()

    private val languageTag: String get() = Locale.getDefault().toLanguageTag()

    init {
        viewModelScope.launch {
            store.favorites.collect { favorites ->
                _state.update { it.copy(favorites = favorites) }
                if (initialized) refreshSnapshotsIfStale()
            }
        }
        viewModelScope.launch {
            _state.update { it.copy(customServer = runCatching { store.loadServer() }.getOrNull() != null) }
        }
        viewModelScope.launch {
            store.shadowHeights.collect { heights -> _state.update { it.copy(shadowHeights = heights) } }
        }
        viewModelScope.launch {
            store.backgroundAnimated.collect { on -> _state.update { it.copy(backgroundAnimated = on) } }
        }
        viewModelScope.launch { store.units.collect { u -> _state.update { it.copy(units = u) } } }
        viewModelScope.launch { store.cards.collect { c -> _state.update { it.copy(cards = c) } } }
        viewModelScope.launch {
            store.notify.collect { n -> _state.update { it.copy(notify = n) } }
        }
        viewModelScope.launch {
            store.radar.collect { c ->
                _state.update { s ->
                    // Anderer Anbieter: Kacheln des bisherigen verwerfen.
                    val tiles = s.radar.tiles.filterValues { it.provider == c.provider }
                    s.copy(radar = s.radar.copy(config = c, tiles = tiles, error = if (c.configured) s.radar.error else null))
                }
            }
        }
    }

    private val radarRepository = RadarRepository()
    private var radarJob: Job? = null

    /**
     * Lädt die Kacheln für den sichtbaren Ausschnitt. Kacheln, die jünger als die Wartezeit des Anbieters sind, werden
     * nicht erneut abgerufen; so bleiben Zoomwechsel und erneutes Öffnen innerhalb der Abrufgrenzen der Tarife.
     */
    fun loadRadar(needed: List<WebMercator.Tile>) {
        val config = _state.value.radar.config
        val provider = config.provider ?: return
        if (!config.configured || needed.isEmpty()) return
        val now = System.currentTimeMillis()
        val maxAge = provider.refreshMinutes * 60_000L
        val current = _state.value.radar.tiles
        val missing = needed.filter { t ->
            val have = current[RadarUiState.tileKey(t.zoom, t.x, t.y)]
            have == null || now - have.fetchedAt > maxAge
        }
        if (missing.isEmpty() || radarJob?.isActive == true) return
        radarJob = viewModelScope.launch {
            _state.update { it.copy(radar = it.radar.copy(loading = true)) }
            val key = runCatching { store.loadRadarKey() }.getOrNull()
            if (key.isNullOrEmpty()) {
                _state.update { it.copy(radar = it.radar.copy(loading = false, error = RadarError.KEY_REJECTED)) }
                return@launch
            }
            // Erster Fehler der parallelen Abrufe (Schlüssel abgelehnt, Limit, Netz).
            val failure = AtomicReference<RadarError?>(null)
            val loaded = withContext(Dispatchers.IO) {
                missing.map { t ->
                    async {
                        try {
                            val bytes = radarRepository.fetchTile(provider.tileUrl(t.zoom, t.x, t.y, key))
                            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw RadarException(RadarError.SERVER)
                            RadarTileImage(provider, t.zoom, t.x, t.y, bitmap, System.currentTimeMillis())
                        } catch (e: RadarException) {
                            failure.compareAndSet(null, e.kind)
                            null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            _state.update { s ->
                val merged = LinkedHashMap(s.radar.tiles)
                loaded.forEach { merged[RadarUiState.tileKey(it.zoom, it.x, it.y)] = it }
                // Zwischenspeicher begrenzen: älteste Kacheln zuerst entfernen.
                val trimmed = merged.values.sortedByDescending { it.fetchedAt }.take(MAX_RADAR_TILES)
                    .associateBy { RadarUiState.tileKey(it.zoom, it.x, it.y) }
                val shown = needed.mapNotNull { trimmed[RadarUiState.tileKey(it.zoom, it.x, it.y)]?.fetchedAt }
                s.copy(
                    radar = s.radar.copy(
                        tiles = trimmed,
                        loading = false,
                        error = failure.get(),
                        fetchedAt = shown.minOrNull() ?: s.radar.fetchedAt,
                    ),
                )
            }
        }
    }

    private var windJob: Job? = null

    /** Lädt den Wind für die Rasterpunkte, wenn sich das Raster geändert hat oder die Werte älter als 30 Minuten sind. */
    fun loadRadarWind(points: List<Pair<Double, Double>>) {
        if (points.isEmpty() || windJob?.isActive == true) return
        val key = WindGrid.key(points)
        val r = _state.value.radar
        if (key == r.windKey && System.currentTimeMillis() - r.windFetchedAt < WindGrid.REFRESH_MS) return
        windJob = viewModelScope.launch {
            try {
                val wind = repository.fetchWind(points, loadServerOrNull())
                _state.update { it.copy(radar = it.radar.copy(wind = wind, windKey = key, windFetchedAt = System.currentTimeMillis())) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Pfeile bleiben beim letzten Stand; die Karte selbst ist davon unabhängig.
            }
        }
    }

    fun setRadarZoom(zoom: Int) {
        val z = RadarZoom.clamp(zoom)
        _state.update { it.copy(radar = it.radar.copy(config = it.radar.config.copy(zoom = z))) }
        viewModelScope.launch { store.saveRadarZoom(z) }
    }

    /** Prüft und speichert Anbieter und Schlüssel. Leerer Schlüssel bei gleichem Anbieter = gespeicherten behalten. */
    fun saveRadar(provider: RadarProvider?, keyInput: String, onResult: (RadarCheck) -> Unit) {
        val key = keyInput.trim()
        val keepStored = provider != null && key.isEmpty() && provider == _state.value.radar.config.provider && _state.value.radar.config.hasKey
        val check = if (keepStored) RadarCheck.OK else RadarSettingsCheck.check(provider, key)
        if (check != RadarCheck.OK) {
            onResult(check)
            return
        }
        viewModelScope.launch {
            val saved = runCatching { store.saveRadar(provider, key) }.isSuccess
            if (saved) {
                radarJob?.cancel()
                // Neuer Schlüssel: Kacheln neu laden, Fehler zurücksetzen.
                _state.update { it.copy(radar = it.radar.copy(tiles = if (keepStored) it.radar.tiles else emptyMap(), error = null, loading = false)) }
            }
            onResult(if (saved) RadarCheck.OK else RadarCheck.STORE_FAILED)
        }
    }

    /** Holt die Kurzwerte aller Favoriten, wenn sie fehlen, veraltet sind oder sich die Favoriten geändert haben. */
    fun refreshSnapshotsIfStale(force: Boolean = false) {
        val s = _state.value
        val favorites = s.favorites
        if (favorites.isEmpty() || WeatherCard.FAVORITES in s.cards.hidden) return
        val keys = favorites.map { it.key }
        val stale = force || keys != snapshotKeys || System.currentTimeMillis() - snapshotsFetchedAt > SNAPSHOT_STALE_MS
        if (!stale || snapshotJob?.isActive == true) return
        snapshotJob = viewModelScope.launch {
            try {
                val list = repository.fetchSnapshots(favorites, loadServerOrNull())
                snapshotKeys = keys
                snapshotsFetchedAt = System.currentTimeMillis()
                _state.update { it.copy(snapshots = list) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Übersicht bleibt beim letzten Stand; die nächste Anzeige versucht es erneut.
            }
        }
    }

    fun setUnits(units: WeatherUnits) {
        _state.update { it.copy(units = units) }
        viewModelScope.launch { store.saveUnits(units) }
    }

    fun setCards(config: WeatherCardConfig) {
        _state.update { it.copy(cards = config) }
        viewModelScope.launch { store.saveCards(config) }
        refreshSnapshotsIfStale()
    }

    /** Speichert die Benachrichtigungs-Einstellungen und plant den Hintergrundabruf oder beendet ihn. */
    fun setNotify(settings: WeatherNotifySettings) {
        _state.update { it.copy(notify = settings, notifyPermissionDenied = false) }
        viewModelScope.launch { store.saveNotify(settings) }
        WeatherNotifyScheduler.apply(getApplication(), settings.enabled && settings.kinds.isNotEmpty())
    }

    fun onNotifyPermissionDenied() {
        _state.update { it.copy(notifyPermissionDenied = true) }
    }

    /** Nach dem Einspielen eines Backups: gewählten Ort und Cache neu aus dem Speicher laden. */
    fun reloadFromStore() {
        initialized = false
        fetchJob?.cancel()
        _state.update { it.copy(place = null, report = null, error = null, loading = false) }
        viewModelScope.launch {
            store.selectedPlace.first()?.let { place -> _state.update { it.copy(place = place) } }
        }
    }

    /** Beim Öffnen des Wetterscreens: erstmalig Cache laden, danach nur bei veralteten Daten neu abrufen. */
    fun onScreenShown() {
        if (!initialized) {
            initialized = true
            viewModelScope.launch {
                val selected = store.selectedPlace.first()
                val cache = store.loadCache()
                if (selected != null) {
                    _state.update { it.copy(place = selected) }
                    if (cache != null && cache.place.key == selected.key) {
                        runCatching { repository.parse(cache.raw, selected) }.getOrNull()
                            ?.let { report -> _state.update { it.copy(report = report) } }
                    }
                    refreshIfStale()
                }
            }
        } else {
            refreshIfStale()
        }
    }

    fun refreshIfStale() {
        refreshSnapshotsIfStale()
        val s = _state.value
        val report = s.report
        val stale = report == null || System.currentTimeMillis() - report.fetchedAtMillis > STALE_AFTER_MS
        if (s.place != null && stale && !s.loading) refresh()
    }

    fun refresh() {
        val place = _state.value.place ?: return
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            try {
                val raw = repository.fetch(place, loadServerOrNull())
                val report = repository.parse(raw, place)
                store.saveCache(place, raw)
                _state.update { it.copy(report = report, loading = false, error = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: OpenMeteoParser.ParseException) {
                _state.update { it.copy(loading = false, error = WeatherError.DATA) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = WeatherError.NETWORK) }
            }
        }
    }

    private suspend fun loadServerOrNull(): WeatherServer? = runCatching { store.loadServer() }.getOrNull()

    /** Liefert den eingetragenen eigenen Server (oder `null`) an [onLoaded], z. B. zum Füllen des Dialogs. */
    fun loadServer(onLoaded: (WeatherServer?) -> Unit) {
        viewModelScope.launch { onLoaded(loadServerOrNull()) }
    }

    /**
     * Prüft und speichert den eigenen Wetterserver. Alle Felder leer = zurück zu den öffentlichen Open-Meteo-Adressen.
     * [onResult] wird nach dem Speichern aufgerufen.
     */
    fun saveServer(forecastInput: String, airInput: String, keyInput: String, onResult: (ServerCheck) -> Unit) {
        val key = keyInput.trim()
        val forecast = WeatherEndpoints.parseBase(forecastInput)
        val air = WeatherEndpoints.parseBase(airInput)
        val failure = when {
            forecast == ServerUrl.NotHttps -> ServerCheck.FORECAST_NOT_HTTPS
            forecast == ServerUrl.Invalid -> ServerCheck.FORECAST_INVALID
            air == ServerUrl.NotHttps -> ServerCheck.AIR_NOT_HTTPS
            air == ServerUrl.Invalid -> ServerCheck.AIR_INVALID
            !WeatherEndpoints.isValidKey(key) -> ServerCheck.KEY_INVALID
            // Ohne Adresse gibt es keinen Server, an den ein Schlüssel oder eine Luftqualitäts-Adresse gehen könnte.
            forecast == ServerUrl.Empty && (air != ServerUrl.Empty || key.isNotEmpty()) -> ServerCheck.FORECAST_INVALID
            else -> null
        }
        if (failure != null) {
            onResult(failure)
            return
        }
        val server = (forecast as? ServerUrl.Ok)?.let {
            WeatherServer(it.baseUrl, (air as? ServerUrl.Ok)?.baseUrl, key.ifEmpty { null })
        }
        viewModelScope.launch {
            val saved = runCatching { store.saveServer(server) }.isSuccess
            if (saved) {
                fetchJob?.cancel()
                _state.update { it.copy(customServer = server != null, report = null, error = null, loading = false) }
                if (_state.value.place != null) refresh()
            }
            onResult(if (saved) ServerCheck.OK else ServerCheck.STORE_FAILED)
        }
    }

    fun selectPlace(place: GeoPlace) {
        clearSearch()
        _state.update { it.copy(place = place, report = null, error = null) }
        viewModelScope.launch { store.select(place) }
        refresh()
    }

    /** Muss aufgerufen werden, nachdem die Standortberechtigung erteilt wurde (oder bereits vorlag). */
    fun useCurrentLocation() {
        if (!locationHelper.hasPermission()) {
            _state.update { it.copy(error = WeatherError.LOCATION_PERMISSION) }
            return
        }
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val location = locationHelper.currentLocation()
            if (location == null) {
                _state.update { it.copy(loading = false, error = WeatherError.LOCATION_UNAVAILABLE) }
                return@launch
            }
            val name = repository.reverseGeocode(location.latitude, location.longitude, languageTag)
                ?: String.format(Locale.ROOT, "%.2f, %.2f", location.latitude, location.longitude)
            val place = GeoPlace(name, location.latitude, location.longitude)
            clearSearch()
            _state.update { it.copy(place = place, report = null) }
            store.select(place)
            // Der Abruf läuft in diesem Job weiter, damit ein erneutes Tippen den vorigen abbricht.
            try {
                val raw = repository.fetch(place, loadServerOrNull())
                val report = repository.parse(raw, place)
                store.saveCache(place, raw)
                _state.update { it.copy(report = report, loading = false, error = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: OpenMeteoParser.ParseException) {
                _state.update { it.copy(loading = false, error = WeatherError.DATA) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = WeatherError.NETWORK) }
            }
        }
    }

    fun onLocationPermissionDenied() {
        _state.update { it.copy(error = WeatherError.LOCATION_PERMISSION) }
    }

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query, searchFailed = false) }
        searchJob?.cancel()
        if (query.trim().length < MIN_QUERY_LENGTH) {
            _state.update { it.copy(searchResults = emptyList(), searching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            _state.update { it.copy(searching = true) }
            try {
                val results = repository.search(query, languageTag)
                _state.update { it.copy(searchResults = results, searching = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(searchResults = emptyList(), searching = false, searchFailed = true) }
            }
        }
    }

    /** Speichert die Höhen, sofern sie in den erlaubten Bereichen liegen; gibt `false` bei ungültigen Werten zurück. */
    fun setShadowHeights(personM: Double, objectM: Double): Boolean {
        if (personM !in ShadowHeights.PERSON_RANGE || objectM !in ShadowHeights.OBJECT_RANGE) return false
        viewModelScope.launch { store.saveShadowHeights(ShadowHeights(personM, objectM)) }
        return true
    }

    fun setBackgroundAnimated(enabled: Boolean) {
        _state.update { it.copy(backgroundAnimated = enabled) }
        viewModelScope.launch { store.saveBackgroundAnimated(enabled) }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _state.update { it.copy(searchQuery = "", searchResults = emptyList(), searching = false, searchFailed = false) }
    }

    fun toggleFavorite(place: GeoPlace) {
        viewModelScope.launch {
            if (_state.value.favorites.any { it.key == place.key }) store.removeFavorite(place) else store.addFavorite(place)
        }
    }

    private companion object {
        const val MAX_RADAR_TILES = 36
        const val STALE_AFTER_MS = 15 * 60 * 1000L
        const val SNAPSHOT_STALE_MS = 30 * 60 * 1000L
        const val SEARCH_DEBOUNCE_MS = 400L
        const val MIN_QUERY_LENGTH = 2
    }
}
