// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/** Rohdaten eines Abrufs; wird als Text zwischengespeichert, damit offline der letzte Stand sichtbar bleibt. */
data class RawReport(val forecastJson: String, val airJson: String?, val fetchedAtMillis: Long)

/**
 * Netzwerkzugriff auf Open-Meteo (Vorhersage, Luftqualität, Ortssuche) und Nominatim (Ortsname zu
 * Koordinaten). Es werden nur Koordinaten bzw. der eingegebene Suchbegriff übertragen, keine Kennungen.
 */
class WeatherRepository {

    companion object {
        /** Vorhersagetage; ab Tag [RELIABLE_DAYS] + 1 kennzeichnet die Oberfläche die Werte als unsicher. */
        const val FORECAST_DAYS = 16
        const val RELIABLE_DAYS = 7
    }

    /** [server] ist ein vom Nutzer eingetragener eigener Wetterserver; `null` = öffentliche Open-Meteo-Adressen. */
    suspend fun fetch(place: GeoPlace, server: WeatherServer? = null, includeAir: Boolean = true): RawReport = coroutineScope {
        val forecast = async(Dispatchers.IO) { get(forecastUrl(place, server)) }
        // Luftqualität ist optional (z. B. außerhalb Europas ohne Pollendaten); ein Fehler bricht nichts ab.
        val air = async(Dispatchers.IO) { if (includeAir) runCatching { get(airUrl(place, server)) }.getOrNull() else null }
        RawReport(forecast.await(), air.await(), System.currentTimeMillis())
    }

    /** Kurzwerte mehrerer Orte in einem Aufruf (Favoriten-Übersicht); höchstens 20 Orte. */
    suspend fun fetchSnapshots(places: List<GeoPlace>, server: WeatherServer? = null): List<PlaceSnapshot> {
        val list = places.take(Limits.MAX_SNAPSHOT_PLACES)
        if (list.isEmpty()) return emptyList()
        val url = WeatherEndpoints.forecastBase(server) + "/v1/forecast?latitude=" + list.joinToString(",") { coord(it.latitude) } +
            "&longitude=" + list.joinToString(",") { coord(it.longitude) } +
            "&current=temperature_2m,weather_code,is_day" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&timezone=auto&forecast_days=1" + WeatherEndpoints.keyParam(server)
        return OpenMeteoParser.parseSnapshots(get(url), list)
    }

    /** Aktueller Wind (10 m) an den Rasterpunkten der Niederschlagskarte, ein Aufruf mit mehreren Koordinaten. */
    suspend fun fetchWind(points: List<Pair<Double, Double>>, server: WeatherServer? = null): List<WindPoint> {
        if (points.isEmpty()) return emptyList()
        val url = WeatherEndpoints.forecastBase(server) + "/v1/forecast?latitude=" + points.joinToString(",") { coord(it.first) } +
                "&longitude=" + points.joinToString(",") { coord(it.second) } +
                "&current=wind_speed_10m,wind_direction_10m,wind_gusts_10m" +
                "&timezone=auto&forecast_days=1" + WeatherEndpoints.keyParam(server)
        return WindGrid.parse(get(url), points)
    }

    fun parse(raw: RawReport, place: GeoPlace): WeatherReport = WeatherReport(
        place = place,
        forecast = OpenMeteoParser.parseForecast(raw.forecastJson),
        air = raw.airJson?.let { runCatching { OpenMeteoParser.parseAirQuality(it) }.getOrNull() }.orEmpty(),
        fetchedAtMillis = raw.fetchedAtMillis,
    )

    suspend fun search(query: String, languageTag: String): List<GeoPlace> {
        val lang = languageTag.substringBefore('-').ifBlank { "en" }
        val url = WeatherEndpoints.PUBLIC_GEOCODING + "/v1/search?name=${enc(query.trim())}&count=8&language=$lang&format=json"
        return OpenMeteoParser.parseGeocoding(get(url))
    }

    /** Ortsname für Koordinaten oder `null`, wenn der Dienst nicht erreichbar ist. */
    suspend fun reverseGeocode(latitude: Double, longitude: Double, languageTag: String): String? =
        runCatching {
            val url = "https://nominatim.openstreetmap.org/reverse?lat=${coord(latitude)}&lon=${coord(longitude)}" +
                "&format=jsonv2&zoom=10&accept-language=${enc(languageTag)}"
            OpenMeteoParser.parseReverseGeocoding(get(url))
        }.getOrNull()

    private fun forecastUrl(p: GeoPlace, server: WeatherServer?) = WeatherEndpoints.forecastBase(server) + "/v1/forecast?latitude=${coord(p.latitude)}&longitude=${coord(p.longitude)}" +
        "&current=temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,weather_code,surface_pressure," +
        "wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,is_day,cloud_cover" +
        "&hourly=temperature_2m,apparent_temperature,precipitation,precipitation_probability,weather_code,wind_speed_10m," +
        "wind_gusts_10m,wind_direction_10m,cape,surface_pressure,uv_index,shortwave_radiation," +
        "relative_humidity_2m,cloud_cover,visibility,snowfall,snow_depth,freezing_level_height,soil_temperature_0cm,is_day" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max," +
        "wind_gusts_10m_max,uv_index_max,sunshine_duration,sunrise,sunset,precipitation_sum," +
        "apparent_temperature_max,apparent_temperature_min,precipitation_hours,snowfall_sum" +
        "&minutely_15=precipitation&forecast_minutely_15=8&past_minutely_15=0" +
        "&timezone=auto&forecast_days=$FORECAST_DAYS&past_days=1&wind_speed_unit=kmh" + WeatherEndpoints.keyParam(server)

    private fun airUrl(p: GeoPlace, server: WeatherServer?) = WeatherEndpoints.airBase(server) + "/v1/air-quality?latitude=${coord(p.latitude)}&longitude=${coord(p.longitude)}" +
        "&hourly=pm10,pm2_5,nitrogen_dioxide,ozone,birch_pollen,grass_pollen,alder_pollen,mugwort_pollen,olive_pollen,ragweed_pollen," +
        "european_aqi,dust,sulphur_dioxide,carbon_monoxide" +
        "&timezone=auto&forecast_days=3" + WeatherEndpoints.keyParam(server)

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = Limits.TIMEOUT_MS
            connection.readTimeout = Limits.TIMEOUT_MS
            connection.setRequestProperty("User-Agent", Limits.USER_AGENT)
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > Limits.MAX_BYTES) throw IOException("Antwort zu groß")
                }
                out.toString(Charsets.UTF_8.name())
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun coord(v: Double) = String.format(Locale.ROOT, "%.4f", v)

    private object Limits {
        const val TIMEOUT_MS = 12_000
        const val MAX_SNAPSHOT_PLACES = 20
        const val MAX_BYTES = 4 * 1024 * 1024
        const val USER_AGENT = "MiriquidiLauncher/1.0 (FOSS Android launcher; https://github.com/tux4us)"
    }
}
