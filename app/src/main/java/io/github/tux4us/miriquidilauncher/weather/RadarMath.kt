// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import java.net.URLEncoder
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sin

/**
 * Web-Mercator-Rechnung (EPSG:3857) in „Weltpixeln“: Bei Zoom z ist die Welt `256 × 2^z` Einheiten breit und hoch,
 * eine Kachel 256 Einheiten. Die Oberfläche skaliert diese Einheiten auf Bildschirmpixel.
 */
object WebMercator {
    const val TILE = 256
    private const val MAX_LAT = 85.05112878

    fun worldSize(zoom: Int): Double = TILE * Math.pow(2.0, zoom.toDouble())

    fun x(lon: Double, zoom: Int): Double = (lon + 180.0) / 360.0 * worldSize(zoom)

    fun y(lat: Double, zoom: Int): Double {
        val s = sin(Math.toRadians(lat.coerceIn(-MAX_LAT, MAX_LAT)))
        return (0.5 - ln((1 + s) / (1 - s)) / (4 * PI)) * worldSize(zoom)
    }

    fun lon(x: Double, zoom: Int): Double = x / worldSize(zoom) * 360.0 - 180.0

    fun lat(y: Double, zoom: Int): Double {
        val n = PI - 2.0 * PI * y / worldSize(zoom)
        return Math.toDegrees(atan(0.5 * (exp(n) - exp(-n))))
    }

    /** Eine Kachel und ihre linke obere Ecke im Ausschnitt (Weltpixel, relativ zur linken oberen Ecke des Ausschnitts). */
    data class Tile(val zoom: Int, val x: Int, val y: Int, val left: Double, val top: Double)

    /**
     * Kacheln, die einen Ausschnitt von [width] × [height] Weltpixeln mit Mittelpunkt ([lat], [lon]) bedecken.
     * x läuft über die Datumsgrenze weiter (modulo), Kacheln jenseits der Pole entfallen.
     */
    fun tilesFor(lat: Double, lon: Double, zoom: Int, width: Double, height: Double): List<Tile> {
        val left = x(lon, zoom) - width / 2
        val top = y(lat, zoom) - height / 2
        val count = 1 shl zoom
        val result = ArrayList<Tile>()
        val firstX = floor(left / TILE).toInt()
        val lastX = floor((left + width - 1e-9) / TILE).toInt()
        val firstY = floor(top / TILE).toInt()
        val lastY = floor((top + height - 1e-9) / TILE).toInt()
        for (ty in firstY..lastY) {
            if (ty < 0 || ty >= count) continue
            for (tx in firstX..lastX) {
                val wrapped = ((tx % count) + count) % count
                result += Tile(zoom, wrapped, ty, tx * TILE.toDouble() - left, ty * TILE.toDouble() - top)
            }
        }
        return result
    }
}

/**
 * Anbieter der Niederschlagskarte. Abruf nur mit einem eigenen, vom Nutzer eingetragenen Schlüssel; der Nutzer schließt
 * den Vertrag mit dem Anbieter selbst ab (Tarif, Nutzungsbedingungen, Abruflimits).
 * [refreshMinutes] = Mindestabstand zwischen zwei Abrufen derselben Kachel (schont die Abrufgrenzen der Tarife).
 */
enum class RadarProvider(val key: String, val refreshMinutes: Int, val homepage: String, val attribution: String) {
    /** OpenWeather Weather Maps 1.0, Ebene `precipitation_new`; Free/Startup/Developer: CC BY-SA 4.0, Namensnennung Pflicht. */
    OPENWEATHER("owm", 10, "https://openweathermap.org/", "Weather data provided by OpenWeather"),

    /** Tomorrow.io Map Tiles, Feld `precipitationIntensity`; „Powered by Tomorrow.io“ mit Link ist Pflicht. */
    TOMORROW("tomorrow", 30, "https://www.tomorrow.io/", "Powered by Tomorrow.io"),
    ;

    fun tileUrl(zoom: Int, x: Int, y: Int, apiKey: String): String {
        val k = URLEncoder.encode(apiKey, "UTF-8")
        return when (this) {
            OPENWEATHER -> "https://tile.openweathermap.org/map/precipitation_new/$zoom/$x/$y.png?appid=$k"
            TOMORROW -> "https://api.tomorrow.io/v4/map/tile/$zoom/$x/$y/precipitationIntensity/now.png?apikey=$k"
        }
    }

    companion object {
        fun fromKey(key: String?): RadarProvider? = values().firstOrNull { it.key == key }
    }
}

/** Zoomstufen der Karte: 5 (Mitteleuropa) bis 9 (Umland). */
object RadarZoom {
    const val MIN = 5
    const val MAX = 9
    const val DEFAULT = 7

    fun clamp(zoom: Int): Int = zoom.coerceIn(MIN, MAX)
}

/** Ergebnis der Prüfung von Anbieter und Schlüssel im Dialog. */
enum class RadarCheck { OK, KEY_MISSING, KEY_INVALID, STORE_FAILED }

object RadarSettingsCheck {
    /** Ohne Anbieter ist alles gültig (Karte aus); mit Anbieter braucht es einen Schlüssel ohne Leer- und Steuerzeichen. */
    fun check(provider: RadarProvider?, key: String): RadarCheck = when {
        provider == null -> RadarCheck.OK
        key.isEmpty() -> RadarCheck.KEY_MISSING
        !WeatherEndpoints.isValidKey(key) -> RadarCheck.KEY_INVALID
        else -> RadarCheck.OK
    }
}
