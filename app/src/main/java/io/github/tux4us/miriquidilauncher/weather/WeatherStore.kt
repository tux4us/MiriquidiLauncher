// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.tux4us.miriquidilauncher.feed.SecretBox
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.weatherDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "weather",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** Einstellungen der Niederschlagskarte; [hasKey] = ein Schlüssel ist gespeichert (der Schlüssel selbst bleibt im Speicher). */
data class RadarConfig(val provider: RadarProvider? = null, val hasKey: Boolean = false, val zoom: Int = RadarZoom.DEFAULT) {
    val configured: Boolean get() = provider != null && hasKey
}

/** Wetter-Benachrichtigungen: [enabled] = Schalter, [kinds] = gemeldete Ereignisse. */
data class WeatherNotifySettings(val enabled: Boolean = false, val kinds: Set<AlertKind> = DEFAULT_KINDS) {
    companion object {
        val DEFAULT_KINDS: Set<AlertKind> = setOf(AlertKind.RAIN_SOON, AlertKind.THUNDER, AlertKind.FROST, AlertKind.GUST, AlertKind.HEAT)
    }
}

/** Gespeicherter letzter Abruf zusammen mit dem Ort, zu dem er gehört. */
data class CachedReport(val place: GeoPlace, val raw: RawReport)

/** Favoriten-Orte, gewählter Ort und der zuletzt abgerufene Bericht (für Offline-Anzeige). */
class WeatherStore(context: Context) {
    private val store = context.applicationContext.weatherDataStore

    private val box = SecretBox(KEY_ALIAS)

    private val safeData: Flow<Preferences> = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val favorites: Flow<List<GeoPlace>> = safeData.map { PlaceCodec.decode(it[FAVORITES]) }

    val selectedPlace: Flow<GeoPlace?> = safeData.map { PlaceCodec.decodeOne(it[SELECTED]) }

    /** Höhen für die Schattenberechnung in Metern: Person und frei wählbarer Gegenstand. */
    val shadowHeights: Flow<ShadowHeights> = safeData.map {
        ShadowHeights(
            personM = it[HEIGHT_PERSON] ?: ShadowHeights.DEFAULT_PERSON_M,
            objectM = it[HEIGHT_OBJECT] ?: ShadowHeights.DEFAULT_OBJECT_M,
        )
    }

    /** Animierter Wetter-Hintergrund (Standard: ein). Nur auf dem Gerät, nicht im Backup. */
    val backgroundAnimated: Flow<Boolean> = safeData.map { it[BACKGROUND_ANIMATED] ?: true }

    /** Anzeigeeinheiten (im Backup). */
    val units: Flow<WeatherUnits> = safeData.map { WeatherUnits.decode(it[UNITS]) }

    suspend fun saveUnits(units: WeatherUnits) {
        store.edit { it[UNITS] = WeatherUnits.encode(units) }
    }

    suspend fun currentUnits(): WeatherUnits = units.first()

    /** Reihenfolge und Sichtbarkeit der Karten (im Backup). */
    val cards: Flow<WeatherCardConfig> = safeData.map { WeatherCardConfig.decode(it[CARD_ORDER], it[CARD_HIDDEN]) }

    suspend fun saveCards(config: WeatherCardConfig) {
        store.edit {
            it[CARD_ORDER] = WeatherCardConfig.encodeOrder(config)
            it[CARD_HIDDEN] = WeatherCardConfig.encodeHidden(config)
        }
    }

    suspend fun currentCards(): WeatherCardConfig = cards.first()

    /** Wetter-Benachrichtigungen: Schalter und gewählte Ereignisse. Nur auf dem Gerät, nicht im Backup (Berechtigung). */
    val notify: Flow<WeatherNotifySettings> = safeData.map {
        WeatherNotifySettings(it[NOTIFY_ENABLED] ?: false, it[NOTIFY_KINDS]?.let(WeatherAlerts::decodeKinds) ?: WeatherNotifySettings.DEFAULT_KINDS)
    }

    suspend fun saveNotify(settings: WeatherNotifySettings) {
        store.edit {
            it[NOTIFY_ENABLED] = settings.enabled
            it[NOTIFY_KINDS] = WeatherAlerts.encodeKinds(settings.kinds)
        }
    }

    suspend fun currentNotify(): WeatherNotifySettings = notify.first()

    /** Schlüssel bereits gemeldeter Ereignisse (siehe [WeatherAlerts.mergeSent]). */
    suspend fun loadSentAlerts(): List<String> = safeData.first()[NOTIFY_SENT]?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    suspend fun saveSentAlerts(keys: List<String>) {
        store.edit { it[NOTIFY_SENT] = keys.joinToString("\n") }
    }

    /**
     * Niederschlagskarte: Anbieter und Zoom; der Schlüssel liegt verschlüsselt im Keystore. Alles nur auf dem Gerät,
     * nicht im Backup (der Schlüssel gehört zum Vertrag des Nutzers mit dem Anbieter).
     */
    val radar: Flow<RadarConfig> = safeData.map {
        RadarConfig(
            provider = RadarProvider.fromKey(it[RADAR_PROVIDER]),
            hasKey = it[RADAR_SECRET] != null,
            zoom = RadarZoom.clamp(it[RADAR_ZOOM] ?: RadarZoom.DEFAULT),
        )
    }

    suspend fun loadRadarKey(): String? = withContext(Dispatchers.IO) { safeData.first()[RADAR_SECRET]?.let(box::decrypt) }

    /**
     * Speichert Anbieter und Schlüssel; `null` als Anbieter schaltet die Karte ab und löscht den Schlüssel.
     * Ein leerer [key] bei gleichem Anbieter behält den gespeicherten Schlüssel.
     * @throws java.security.GeneralSecurityException wenn der Keystore nicht verfügbar ist
     */
    suspend fun saveRadar(provider: RadarProvider?, key: String) {
        val secret = if (provider != null && key.isNotEmpty()) withContext(Dispatchers.IO) { box.encrypt(key) } else null
        store.edit { prefs ->
            if (provider == null) {
                prefs.remove(RADAR_PROVIDER); prefs.remove(RADAR_SECRET)
            } else {
                if (prefs[RADAR_PROVIDER] != provider.key && secret == null) prefs.remove(RADAR_SECRET)
                prefs[RADAR_PROVIDER] = provider.key
                if (secret != null) prefs[RADAR_SECRET] = secret
            }
        }
    }

    suspend fun saveRadarZoom(zoom: Int) {
        store.edit { it[RADAR_ZOOM] = RadarZoom.clamp(zoom) }
    }

    suspend fun saveBackgroundAnimated(enabled: Boolean) {
        store.edit { it[BACKGROUND_ANIMATED] = enabled }
    }

    suspend fun saveShadowHeights(heights: ShadowHeights) {
        store.edit {
            it[HEIGHT_PERSON] = heights.personM
            it[HEIGHT_OBJECT] = heights.objectM
        }
    }

    suspend fun loadCache(): CachedReport? {
        val prefs = safeData.first()
        val place = PlaceCodec.decodeOne(prefs[CACHE_PLACE]) ?: return null
        val forecast = prefs[CACHE_FORECAST] ?: return null
        val time = prefs[CACHE_TIME] ?: return null
        return CachedReport(place, RawReport(forecast, prefs[CACHE_AIR], time))
    }

    suspend fun saveCache(place: GeoPlace, raw: RawReport) {
        store.edit { prefs ->
            prefs[CACHE_PLACE] = PlaceCodec.encodeOne(place)
            prefs[CACHE_FORECAST] = raw.forecastJson
            if (raw.airJson != null) prefs[CACHE_AIR] = raw.airJson else prefs.remove(CACHE_AIR)
            prefs[CACHE_TIME] = raw.fetchedAtMillis
        }
    }

    /**
     * Eigener Wetterserver oder `null` (öffentliche Adressen). Der Schlüssel liegt verschlüsselt im Android-Keystore
     * (wie das Nextcloud-Passwort) und ist nicht Teil des Backups.
     */
    suspend fun loadServer(): WeatherServer? = withContext(Dispatchers.IO) {
        val prefs = safeData.first()
        val forecast = prefs[SERVER_FORECAST]?.takeIf { it.isNotBlank() } ?: return@withContext null
        val key = prefs[SERVER_SECRET]?.let(box::decrypt)
        WeatherServer(forecast, prefs[SERVER_AIR]?.takeIf { it.isNotBlank() }, key)
    }

    /**
     * Speichert den eigenen Server (`null` entfernt ihn) und verwirft den zwischengespeicherten Bericht, weil er von
     * einer anderen Quelle stammen kann.
     * @throws java.security.GeneralSecurityException wenn der Keystore nicht verfügbar ist
     */
    suspend fun saveServer(server: WeatherServer?) {
        val secret = server?.apiKey?.takeIf { it.isNotEmpty() }?.let { key -> withContext(Dispatchers.IO) { box.encrypt(key) } }
        store.edit { prefs ->
            if (server == null) {
                prefs.remove(SERVER_FORECAST); prefs.remove(SERVER_AIR); prefs.remove(SERVER_SECRET)
            } else {
                prefs[SERVER_FORECAST] = server.forecastBase
                if (server.airBase != null) prefs[SERVER_AIR] = server.airBase else prefs.remove(SERVER_AIR)
                if (secret != null) prefs[SERVER_SECRET] = secret else prefs.remove(SERVER_SECRET)
            }
            prefs.remove(CACHE_PLACE); prefs.remove(CACHE_FORECAST); prefs.remove(CACHE_AIR); prefs.remove(CACHE_TIME)
        }
    }

    suspend fun currentFavorites(): List<GeoPlace> = favorites.first()

    suspend fun currentSelected(): GeoPlace? = selectedPlace.first()

    suspend fun currentShadowHeights(): ShadowHeights = shadowHeights.first()

    /** Ersetzt Favoriten und (falls angegeben) gewählten Ort; löscht dann den zwischengespeicherten Bericht. */
    suspend fun replaceAll(favorites: List<GeoPlace>, selected: GeoPlace?) {
        store.edit { prefs ->
            prefs[FAVORITES] = PlaceCodec.encode(favorites.fold(emptyList<GeoPlace>()) { acc, p -> PlaceCodec.add(acc, p) })
            if (selected != null) {
                prefs[SELECTED] = PlaceCodec.encodeOne(selected)
                prefs.remove(CACHE_PLACE); prefs.remove(CACHE_FORECAST); prefs.remove(CACHE_AIR); prefs.remove(CACHE_TIME)
            }
        }
    }

    suspend fun select(place: GeoPlace) {
        store.edit { it[SELECTED] = PlaceCodec.encodeOne(place) }
    }

    suspend fun addFavorite(place: GeoPlace) {
        store.edit { it[FAVORITES] = PlaceCodec.encode(PlaceCodec.add(PlaceCodec.decode(it[FAVORITES]), place)) }
    }

    suspend fun removeFavorite(place: GeoPlace) {
        store.edit { it[FAVORITES] = PlaceCodec.encode(PlaceCodec.remove(PlaceCodec.decode(it[FAVORITES]), place)) }
    }

    private companion object {
        val FAVORITES = stringPreferencesKey("favorites")
        val SELECTED = stringPreferencesKey("selected")
        val CACHE_PLACE = stringPreferencesKey("cache_place")
        val CACHE_FORECAST = stringPreferencesKey("cache_forecast")
        val CACHE_AIR = stringPreferencesKey("cache_air")
        val CACHE_TIME = longPreferencesKey("cache_time")
        val BACKGROUND_ANIMATED = booleanPreferencesKey("background_animated")
        val HEIGHT_PERSON = doublePreferencesKey("height_person")
        val HEIGHT_OBJECT = doublePreferencesKey("height_object")
        val SERVER_FORECAST = stringPreferencesKey("server_forecast")
        val SERVER_AIR = stringPreferencesKey("server_air")
        val SERVER_SECRET = stringPreferencesKey("server_secret")
        val RADAR_PROVIDER = stringPreferencesKey("radar_provider")
        val RADAR_SECRET = stringPreferencesKey("radar_secret")
        val RADAR_ZOOM = intPreferencesKey("radar_zoom")
        val UNITS = stringPreferencesKey("units")
        val CARD_ORDER = stringPreferencesKey("card_order")
        val CARD_HIDDEN = stringPreferencesKey("card_hidden")
        val NOTIFY_ENABLED = booleanPreferencesKey("notify_enabled")
        val NOTIFY_KINDS = stringPreferencesKey("notify_kinds")
        val NOTIFY_SENT = stringPreferencesKey("notify_sent")
        const val KEY_ALIAS = "miriquidilauncher_weather"
    }
}
