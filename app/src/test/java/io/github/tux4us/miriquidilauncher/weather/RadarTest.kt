// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Niederschlagskarte: Web-Mercator, Kachelauswahl, Anbieter-Adressen, Schlüsselprüfung, Grundkarte (2026-12-10). */
class RadarTest {

    @Test fun mercatorMatchesReference() {
        // Referenz: Standardformel der OSM-Kachelberechnung; Berlin bei Zoom 7 → Kachel 68/41.
        assertEquals(68.766, WebMercator.x(13.405, 7) / WebMercator.TILE, 1e-3)
        assertEquals(41.978, WebMercator.y(52.52, 7) / WebMercator.TILE, 1e-3)
        assertEquals(43.931, WebMercator.y(49.05, 7) / WebMercator.TILE, 1e-3)
        assertEquals(WebMercator.worldSize(3) / 2, WebMercator.x(0.0, 3), 1e-9)
        assertEquals(WebMercator.worldSize(3) / 2, WebMercator.y(0.0, 3), 1e-9)
        // Hin- und Rückrechnung
        assertEquals(49.05, WebMercator.lat(WebMercator.y(49.05, 8), 8), 1e-9)
        assertEquals(19.83, WebMercator.lon(WebMercator.x(19.83, 8), 8), 1e-9)
    }

    @Test fun tilesCoverViewWithoutGaps() {
        val tiles = WebMercator.tilesFor(49.05, 19.83, 7, 300.0, 260.0)
        // Breite 300 und Höhe 260 Weltpixel schneiden höchstens 3 × 3 Kacheln.
        assertTrue(tiles.size in 4..9)
        assertTrue(tiles.all { it.zoom == 7 })
        // Die Kachel des Mittelpunkts ist dabei und liegt so, dass der Mittelpunkt in ihr steht.
        val center = tiles.single { it.x == 71 && it.y == 43 }
        assertTrue(center.left <= 150.0 && center.left + 256 > 150.0)
        assertTrue(center.top <= 130.0 && center.top + 256 > 130.0)
        // Lückenlos: jede Ecke des Ausschnitts liegt in einer Kachel.
        listOf(0.0 to 0.0, 299.0 to 0.0, 0.0 to 259.0, 299.0 to 259.0).forEach { (px, py) ->
            assertTrue(tiles.any { px >= it.left && px < it.left + 256 && py >= it.top && py < it.top + 256 })
        }
    }

    @Test fun tilesWrapAtDatelineAndSkipBeyondPoles() {
        val east = WebMercator.tilesFor(0.0, 179.9, 2, 600.0, 200.0)
        assertTrue(east.any { it.x == 0 })
        assertTrue(east.all { it.x in 0..3 })
        val north = WebMercator.tilesFor(85.0, 0.0, 2, 200.0, 600.0)
        assertTrue(north.all { it.y in 0..3 })
    }

    @Test fun providerUrlsEncodeKey() {
        assertEquals(
            "https://tile.openweathermap.org/map/precipitation_new/7/71/43.png?appid=ab%2Bc%26d",
            RadarProvider.OPENWEATHER.tileUrl(7, 71, 43, "ab+c&d"),
        )
        assertEquals(
            "https://api.tomorrow.io/v4/map/tile/7/71/43/precipitationIntensity/now.png?apikey=KEY",
            RadarProvider.TOMORROW.tileUrl(7, 71, 43, "KEY"),
        )
        RadarProvider.values().forEach { assertEquals(it, RadarProvider.fromKey(it.key)) }
        assertEquals(null, RadarProvider.fromKey("x"))
        assertEquals(RadarZoom.MIN, RadarZoom.clamp(1))
        assertEquals(RadarZoom.MAX, RadarZoom.clamp(20))
    }

    @Test fun keyCheck() {
        assertEquals(RadarCheck.OK, RadarSettingsCheck.check(null, ""))
        assertEquals(RadarCheck.KEY_MISSING, RadarSettingsCheck.check(RadarProvider.OPENWEATHER, ""))
        assertEquals(RadarCheck.KEY_INVALID, RadarSettingsCheck.check(RadarProvider.TOMORROW, "a b"))
        assertEquals(RadarCheck.OK, RadarSettingsCheck.check(RadarProvider.TOMORROW, "abc123"))
    }

    @Test fun bundledBaseMapDecodes() {
        val file = listOf("src/main/res/raw/basemap.bin", "app/src/main/res/raw/basemap.bin").map(::File).firstOrNull { it.exists() }
        assertNotNull("basemap.bin nicht gefunden", file)
        val map = BaseMap.decode(file!!.readBytes())
        assertEquals(BaseMap.Kind.values().toSet(), map.layers.keys)
        assertTrue(map.layers.getValue(BaseMap.Kind.LAND).size > 1000)
        assertTrue(map.layers.getValue(BaseMap.Kind.BORDER).size > 1000)
        assertTrue(map.places.size > 5000)
        val bratislava = map.places.first { it.name == "Bratislava" }
        assertEquals(48.15, bratislava.lat.toDouble(), 0.1)
        assertEquals(17.11, bratislava.lon.toDouble(), 0.1)
        assertTrue(map.places.zipWithNext().all { (a, b) -> a.rank <= b.rank })
        // Eine Landesgrenze bei der Slowakei liegt im Ausschnitt um Liptovská Kokava.
        assertTrue(map.layers.getValue(BaseMap.Kind.BORDER).any { it.intersects(48.5, 49.7, 18.5, 21.0) })
    }

    @Test fun malformedBaseMapIsRejected() {
        listOf(byteArrayOf(), "XXXX".toByteArray(), byteArrayOf(77, 76, 66, 77, 2, 0), byteArrayOf(77, 76, 66, 77, 1, 1, 9)).forEach {
            try {
                BaseMap.decode(it)
                fail("ungültige Daten akzeptiert")
            } catch (e: BaseMap.FormatException) {
                // erwartet
            }
        }
        // Gültig: keine Ebenen, keine Orte.
        val empty = BaseMap.decode(byteArrayOf(77, 76, 66, 77, 1, 0, 0))
        assertTrue(empty.layers.isEmpty() && empty.places.isEmpty())
        assertFalse(BaseMap.maxPlaceRank(5) > BaseMap.maxPlaceRank(8))
    }
}
