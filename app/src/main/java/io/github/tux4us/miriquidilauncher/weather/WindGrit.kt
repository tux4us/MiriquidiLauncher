// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

/** Wind an einem Rasterpunkt der Niederschlagskarte (Open-Meteo, aktuelle Werte in 10 m Höhe, metrisch). */
data class WindPoint(
    val lat: Double,
    val lon: Double,
    val speedKmh: Double,
    /** Herkunftsrichtung in Grad (meteorologisch: 270 = Wind aus Westen). */
    val directionDeg: Double,
    val gustsKmh: Double?,
)

/**
 * Raster der Windpfeile über der Niederschlagskarte. Die Punkte liegen in der Mitte gleich großer Zellen des
 * Ausschnitts, damit die Pfeile gleichmäßig verteilt sind und nicht am Rand abgeschnitten werden.
 */
object WindGrid {
    /** Spalten des Rasters; die Zeilen ergeben sich aus dem Seitenverhältnis (mindestens 2). */
    const val COLUMNS = 4

    /** Neuer Abruf frühestens nach dieser Zeit (Open-Meteo aktualisiert die aktuellen Werte alle 15 Minuten). */
    const val REFRESH_MS = 30 * 60 * 1000L

    fun rows(width: Double, height: Double): Int =
        if (width <= 0.0) 2 else Math.round(COLUMNS * height / width).toInt().coerceIn(2, 6)

    /**
     * Rasterpunkte (Breite, Länge) für einen Ausschnitt von [width] × [height] Weltpixeln um ([lat], [lon]) bei [zoom].
     * Reihenfolge: zeilenweise von oben links.
     */
    fun points(lat: Double, lon: Double, zoom: Int, width: Double, height: Double): List<Pair<Double, Double>> {
        val rows = rows(width, height)
        val left = WebMercator.x(lon, zoom) - width / 2
        val top = WebMercator.y(lat, zoom) - height / 2
        val out = ArrayList<Pair<Double, Double>>(rows * COLUMNS)
        for (r in 0 until rows) {
            val y = top + height * (r + 0.5) / rows
            for (c in 0 until COLUMNS) {
                val x = left + width * (c + 0.5) / COLUMNS
                var lonDeg = WebMercator.lon(x, zoom)
                if (lonDeg > 180.0) lonDeg -= 360.0
                if (lonDeg < -180.0) lonDeg += 360.0
                out += WebMercator.lat(y, zoom) to lonDeg
            }
        }
        return out
    }

    /** Schlüssel eines Rasters (auf 2 Nachkommastellen gerundet), um unnötige Neuabrufe zu vermeiden. */
    fun key(points: List<Pair<Double, Double>>): String =
        points.joinToString(";") { (a, b) -> String.format(java.util.Locale.ROOT, "%.2f,%.2f", a, b) }

    /**
     * Antwort einer Open-Meteo-Abfrage mit mehreren Koordinaten und `current=wind_speed_10m,wind_direction_10m,
     * wind_gusts_10m`. Ein Ort ergibt ein Objekt, mehrere ein Array in Reihenfolge von [points]. Punkte ohne
     * Geschwindigkeit oder Richtung entfallen.
     */
    fun parse(json: String, points: List<Pair<Double, Double>>): List<WindPoint> {
        val root = try {
            MiniJson.parse(json)
        } catch (e: MiniJson.JsonException) {
            throw OpenMeteoParser.ParseException(e.message ?: "Ungültiges JSON")
        }
        val entries = root.asArray() ?: listOfNotNull(root.asObject())
        return points.indices.mapNotNull { i ->
            val cur = entries.getOrNull(i).asObject()?.get("current").asObject() ?: return@mapNotNull null
            val speed = cur["wind_speed_10m"].asDouble() ?: return@mapNotNull null
            val dir = cur["wind_direction_10m"].asDouble() ?: return@mapNotNull null
            WindPoint(points[i].first, points[i].second, speed, dir, cur["wind_gusts_10m"].asDouble())
        }
    }
}