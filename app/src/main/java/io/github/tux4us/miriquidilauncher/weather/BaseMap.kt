// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

/**
 * Eingebaute Grundkarte der Niederschlagskarte (`res/raw/basemap.bin`, erzeugt mit `tools/basemap/build_basemap.py`
 * aus Natural Earth, gemeinfrei). Koordinaten in Grad als Float; je Linie ein Begrenzungsrechteck zum Aussortieren.
 */
class BaseMap(val layers: Map<Kind, List<Line>>, val places: List<Place>) {

    enum class Kind { LAND, LAKE, BORDER, RIVER }

    /** [lats]/[lons] gleich lang; Flächen (Land, See) sind geschlossene Ringe. */
    class Line(val lats: FloatArray, val lons: FloatArray) {
        val minLat: Float = lats.min()
        val maxLat: Float = lats.max()
        val minLon: Float = lons.min()
        val maxLon: Float = lons.max()

        fun intersects(south: Double, north: Double, west: Double, east: Double): Boolean =
            maxLat >= south && minLat <= north && maxLon >= west && minLon <= east
    }

    /** [rank] = Natural-Earth-scalerank (0 = Weltstadt, 10 = Kleinstadt); die Liste ist nach Rang sortiert. */
    class Place(val name: String, val lat: Float, val lon: Float, val rank: Int)

    class FormatException(message: String) : Exception(message)

    companion object {
        private const val SCALE = 10_000f

        /** Höchster Ortsrang, der bei [zoom] beschriftet wird. */
        fun maxPlaceRank(zoom: Int): Int = when {
            zoom <= 5 -> 4
            zoom == 6 -> 7
            zoom == 7 -> 8
            else -> 10
        }

        fun decode(bytes: ByteArray): BaseMap {
            val r = Reader(bytes)
            if (r.byte() != 'M'.code || r.byte() != 'L'.code || r.byte() != 'B'.code || r.byte() != 'M'.code) {
                throw FormatException("Kennung fehlt")
            }
            if (r.byte() != 1) throw FormatException("Unbekannte Version")
            val layerCount = r.byte()
            val layers = HashMap<Kind, List<Line>>()
            repeat(layerCount) {
                val kind = Kind.values().getOrNull(r.byte()) ?: throw FormatException("Unbekannte Ebene")
                val lineCount = r.count()
                val lines = ArrayList<Line>(lineCount)
                repeat(lineCount) {
                    val n = r.count()
                    if (n < 1) throw FormatException("Leere Linie")
                    val lats = FloatArray(n)
                    val lons = FloatArray(n)
                    var lat = 0L
                    var lon = 0L
                    for (i in 0 until n) {
                        lat += r.signed()
                        lon += r.signed()
                        lats[i] = lat / SCALE
                        lons[i] = lon / SCALE
                    }
                    lines += Line(lats, lons)
                }
                layers[kind] = lines
            }
            val placeCount = r.count()
            val places = ArrayList<Place>(placeCount)
            repeat(placeCount) {
                val rank = r.byte()
                val lat = r.signed() / SCALE
                val lon = r.signed() / SCALE
                val name = r.text(r.count())
                places += Place(name, lat, lon, rank)
            }
            if (!r.atEnd()) throw FormatException("Daten nach dem Ende")
            return BaseMap(layers, places)
        }
    }

    private class Reader(private val b: ByteArray) {
        private var pos = 0

        fun atEnd() = pos == b.size

        fun byte(): Int {
            if (pos >= b.size) throw FormatException("Unerwartetes Ende")
            return b[pos++].toInt() and 0xFF
        }

        fun unsigned(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                val v = byte()
                result = result or ((v and 0x7F).toLong() shl shift)
                if (v and 0x80 == 0) return result
                shift += 7
                if (shift > 63) throw FormatException("Zahl zu lang")
            }
        }

        fun signed(): Long {
            val n = unsigned()
            return (n ushr 1) xor -(n and 1)
        }

        /** Anzahl mit Obergrenze, damit beschädigte Daten keinen riesigen Speicher anfordern. */
        fun count(): Int {
            val n = unsigned()
            if (n < 0 || n > b.size) throw FormatException("Ungültige Anzahl")
            return n.toInt()
        }

        fun text(length: Int): String {
            if (pos + length > b.size) throw FormatException("Unerwartetes Ende")
            val s = String(b, pos, length, Charsets.UTF_8)
            pos += length
            return s
        }
    }
}
