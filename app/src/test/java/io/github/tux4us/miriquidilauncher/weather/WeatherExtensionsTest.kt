// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Einheiten, Kartenkonfiguration, Benachrichtigungslogik, Mondzeiten, Favoriten-Übersicht, Tag/Nacht (2026-12-10). */
class WeatherExtensionsTest {

    @Before fun locale() {
        Locale.setDefault(Locale.GERMANY)
    }

    private val base = LocalDateTime.of(2026, 12, 10, 0, 0)

    private fun hour(
        t: LocalDateTime,
        temp: Double = 5.0,
        precip: Double = 0.0,
        gusts: Double = 10.0,
        code: Int = 3,
        cape: Double = 0.0,
        soil: Double? = null,
        isDay: Boolean? = null,
    ) = HourPoint(
        time = t, temperature = temp, feelsLike = temp, precipitation = precip, precipitationProbability = 0,
        weatherCode = code, windSpeed = 5.0, windGusts = gusts, windDirection = 200.0, cape = cape, pressure = 1000.0,
        uvIndex = 0.0, soilTemperature = soil, isDay = isDay,
    )

    private fun forecast(hours: List<HourPoint>, minutely: List<MinutePoint> = emptyList()) = ForecastData(
        3600,
        CurrentWeather(5.0, 5.0, 80, 0.0, 3, 1000.0, 5.0, 200.0, 10.0, 0.0, true),
        hours, emptyList(), minutely,
    )

    // --- Einheiten -------------------------------------------------------------------------------

    @Test fun unitsConvert() {
        val u = WeatherUnits(TempUnit.FAHRENHEIT, SpeedUnit.MPH, PrecipUnit.INCH, PressureUnit.INHG)
        assertEquals(32.0, u.temp(0.0), 1e-9)
        assertEquals(212.0, u.temp(100.0), 1e-9)
        assertEquals(18.0, u.tempDelta(10.0), 1e-9)
        assertEquals(62.137, u.speed(100.0), 1e-3)
        assertEquals(1.0, u.precip(25.4), 1e-9)
        assertEquals(29.92, u.pressure(1013.25), 0.01)
        assertEquals("68°", u.tempShort(20.0))
        assertEquals("1,00 in", u.precipText(25.4))
        assertEquals("29,92 inHg", u.pressureText(1013.25))
        assertEquals("+0,03 inHg", u.pressureDeltaText(1.0))
    }

    @Test fun unitsDefaultMetricText() {
        val u = WeatherUnits()
        assertEquals("21°", u.tempShort(20.6))
        assertEquals("35 km/h", u.speedText(35.2))
        assertEquals("2,4 mm", u.precipText(2.44))
        assertEquals("1013 hPa", u.pressureText(1013.25))
        assertEquals("2,8 m/s", WeatherUnits(speed = SpeedUnit.MS).speedText(10.0))
        assertEquals("19 kn", WeatherUnits(speed = SpeedUnit.KNOTS).speedText(35.0))
    }

    @Test fun unitsCodecRoundTripAndFallback() {
        val u = WeatherUnits(TempUnit.FAHRENHEIT, SpeedUnit.KNOTS, PrecipUnit.MM, PressureUnit.INHG)
        assertEquals(u, WeatherUnits.decode(WeatherUnits.encode(u)))
        assertEquals(WeatherUnits(), WeatherUnits.decode(null))
        assertEquals(WeatherUnits(speed = SpeedUnit.MPH), WeatherUnits.decode("x,mph"))
    }

    // --- Kartenkonfiguration ---------------------------------------------------------------------

    @Test fun cardConfigDefaultsAndMove() {
        val c = WeatherCardConfig()
        assertEquals(WeatherCard.values().toList(), c.visible)
        val moved = c.moved(WeatherCard.DAILY, -2)
        assertEquals(c.order.indexOf(WeatherCard.DAILY) - 2, moved.order.indexOf(WeatherCard.DAILY))
        assertEquals(c, c.moved(c.order.first(), -1))
        assertEquals(c.order.last(), c.moved(c.order.last(), 3).order.last())
        val hidden = c.toggled(WeatherCard.BIO)
        assertFalse(WeatherCard.BIO in hidden.visible)
        assertEquals(c, hidden.toggled(WeatherCard.BIO))
    }

    @Test fun cardConfigDecodeDropsUnknownAndInsertsNew() {
        val c = WeatherCardConfig.decode("sunMoon,daily,unknown,daily,summary", "bio,xyz")
        assertEquals(WeatherCard.values().size, c.order.size)
        assertEquals(WeatherCard.values().toSet(), c.order.toSet())
        assertEquals(setOf(WeatherCard.BIO), c.hidden)
        // Gespeicherte Reihenfolge bleibt erhalten.
        assertTrue(c.order.indexOf(WeatherCard.SUN_MOON) < c.order.indexOf(WeatherCard.DAILY))
        assertTrue(c.order.indexOf(WeatherCard.DAILY) < c.order.indexOf(WeatherCard.SUMMARY))
        // Fehlende Karte RAIN_SOON hat keine Vorgänger und steht vorn; HOURLY folgt hinter SUMMARY.
        assertEquals(WeatherCard.RAIN_SOON, c.order.first())
        assertEquals(c.order.indexOf(WeatherCard.SUMMARY) + 1, c.order.indexOf(WeatherCard.HOURLY))
        val round = WeatherCardConfig.decode(WeatherCardConfig.encodeOrder(c), WeatherCardConfig.encodeHidden(c))
        assertEquals(c, round)
        assertEquals(WeatherCardConfig(), WeatherCardConfig.decode(null, null))
    }

    // --- Benachrichtigungen ----------------------------------------------------------------------

    private val all = AlertKind.values().toSet()

    @Test fun noAlertsOnQuietWeather() {
        val now = base.withHour(14).withMinute(10)
        val hours = (0 until 48).map { hour(base.plusHours(it.toLong())) }
        assertTrue(WeatherAlerts.evaluate(forecast(hours), now, all, emptyList()).isEmpty())
    }

    @Test fun frostAndIcyNightCountsOnce() {
        val now = base.withHour(18)
        val hours = (0 until 48).map { i ->
            val t = base.plusHours(i.toLong())
            hour(t, temp = if (t.hour in 0..7 && i >= 24) -2.0 else 3.0, precip = if (i == 27) 0.4 else 0.0)
        }
        val alerts = WeatherAlerts.evaluate(forecast(hours), now, all, emptyList())
        val frost = alerts.single { it.kind == AlertKind.FROST }
        assertTrue(frost.icy)
        assertEquals(-2.0, frost.value, 1e-9)
        assertEquals("frost:2026-12-10:icy", frost.key)
        // Bereits gemeldet: keine erneute Meldung.
        assertTrue(WeatherAlerts.evaluate(forecast(hours), now.plusHours(3), setOf(AlertKind.FROST), listOf(frost.key)).isEmpty())
        // Nicht gewählt: keine Meldung.
        assertTrue(WeatherAlerts.evaluate(forecast(hours), now, setOf(AlertKind.HEAT), emptyList()).isEmpty())
    }

    @Test fun gustHeatThunder() {
        val now = base.withHour(8)
        val hours = (0 until 48).map { i ->
            val t = base.plusHours(i.toLong())
            hour(
                t,
                temp = if (i == 15) 31.5 else 20.0,
                gusts = if (i == 12) 70.0 else 20.0,
                code = if (i == 17) 95 else 1,
                cape = if (i == 17) 1500.0 else 0.0,
            )
        }
        val alerts = WeatherAlerts.evaluate(forecast(hours), now, all, emptyList()).associateBy { it.kind }
        assertEquals(70.0, alerts.getValue(AlertKind.GUST).value, 1e-9)
        assertEquals(31.5, alerts.getValue(AlertKind.HEAT).value, 1e-9)
        assertEquals(base.withHour(17), alerts.getValue(AlertKind.THUNDER).time)
        assertNull(alerts[AlertKind.FROST])
        // Böen knapp unter der Schwelle: keine Meldung.
        val calm = hours.map { it.copy(windGusts = WeatherAlerts.GUST_KMH - 1) }
        assertNull(WeatherAlerts.evaluate(forecast(calm), now, setOf(AlertKind.GUST), emptyList()).firstOrNull())
    }

    @Test fun rainSoonAlert() {
        val now = base.withHour(10).withMinute(0)
        val minutes = (1..8).map { i -> MinutePoint(now.plusMinutes(15L * i), if (i >= 3) 0.5 else 0.0) }
        val hours = (0 until 24).map { hour(base.plusHours(it.toLong())) }
        val alert = WeatherAlerts.evaluate(forecast(hours, minutes), now, setOf(AlertKind.RAIN_SOON), emptyList()).single()
        assertEquals(AlertKind.RAIN_SOON, alert.kind)
        assertTrue(alert.value in 15.0..45.0)
    }

    @Test fun sentKeysAndKindsCodec() {
        val merged = WeatherAlerts.mergeSent((1..45).map { "k$it" }, listOf("k45", "new"))
        assertEquals(WeatherAlerts.MAX_SENT_KEYS, merged.size)
        assertEquals("new", merged.last())
        val kinds = setOf(AlertKind.FROST, AlertKind.RAIN_SOON)
        assertEquals(kinds, WeatherAlerts.decodeKinds(WeatherAlerts.encodeKinds(kinds)))
        assertTrue(WeatherAlerts.decodeKinds("bogus,").isEmpty())
    }

    // --- Mond ------------------------------------------------------------------------------------

    /** Referenzwerte: PyEphem 4.2.1 (oberer Mondrand, Standardrefraktion). Toleranz 6 Minuten. */
    private fun assertNear(expected: String?, actual: LocalDateTime?, date: LocalDate) {
        if (expected == null) {
            assertNull(actual)
            return
        }
        assertNotNull("erwartet $expected", actual)
        val (h, m) = expected.split(':').map { it.toInt() }
        val diff = Duration.between(date.atTime(h, m), actual).toMinutes()
        assertTrue("erwartet $expected, berechnet $actual", kotlin.math.abs(diff) <= 6)
    }

    @Test fun moonTimesMatchReference() {
        data class Case(val lat: Double, val lon: Double, val date: LocalDate, val offset: Int, val rise: String?, val set: String?)
        listOf(
            Case(49.05, 19.83, LocalDate.of(2026, 12, 10), 3600, "09:01", "16:26"),
            Case(52.52, 13.405, LocalDate.of(2026, 12, 10), 3600, "09:51", "16:29"),
            Case(52.52, 13.405, LocalDate.of(2026, 6, 15), 7200, "04:09", "22:44"),
            Case(49.05, 19.83, LocalDate.of(2026, 12, 24), 3600, "15:58", "08:18"),
            Case(-33.87, 151.21, LocalDate.of(2026, 12, 10), 39600, "06:00", "21:14"),
        ).forEach { c ->
            val t = MoonMath.times(c.date, c.lat, c.lon, c.offset)
            assertNear(c.rise, t.rise, c.date)
            assertNear(c.set, t.set, c.date)
        }
    }

    @Test fun moonPositionMatchesReference() {
        // PyEphem, geozentrisch, 2026-12-10 12:00 UT: RA 274,91°, Dek −27,13°.
        val p = MoonMath.position(WeatherMath.julianDate(java.time.Instant.parse("2026-12-10T12:00:00Z")))
        assertEquals(274.91, p.raDeg, 0.3)
        assertEquals(-27.13, p.decDeg, 0.2)
    }

    // --- Tag/Nacht, gestern, Favoriten -----------------------------------------------------------

    @Test fun daylightFromSourceOrSunTimes() {
        val day = DayPoint(
            LocalDate.of(2026, 12, 10), 0.0, 5.0, 3, 0, 5.0, 10.0, 1.0, 60.0,
            sunrise = LocalDateTime.of(2026, 12, 10, 7, 40), sunset = LocalDateTime.of(2026, 12, 10, 15, 50),
        )
        assertFalse(WeatherInsights.isDaylight(hour(base.withHour(17)), listOf(day)))
        assertFalse(WeatherInsights.isDaylight(hour(base.withHour(7)), listOf(day)))
        assertTrue(WeatherInsights.isDaylight(hour(base.withHour(8)), listOf(day)))
        assertTrue(WeatherInsights.isDaylight(hour(base.withHour(17), isDay = true), listOf(day)))
        assertTrue(WeatherInsights.isDaylight(hour(base.withHour(17)), emptyList()))
    }

    @Test fun deltaToYesterday() {
        val hours = listOf(hour(base.withHour(9), temp = 1.0), hour(base.plusDays(1).withHour(9), temp = 4.0))
        assertEquals(3.0, WeatherInsights.deltaToYesterday(hours, base.plusDays(1).withHour(9).withMinute(40), 4.0)!!, 1e-9)
        assertNull(WeatherInsights.deltaToYesterday(hours, base.withHour(9), 4.0))
    }

    @Test fun snapshotsArrayAndSingleObject() {
        val places = listOf(GeoPlace("A", 49.0, 19.0), GeoPlace("B", 50.0, 14.0))
        val one = """{"current":{"temperature_2m":3.5,"weather_code":61,"is_day":0},
            "daily":{"temperature_2m_max":[5.0],"temperature_2m_min":[-1.0],"precipitation_probability_max":[80]}}"""
        val list = OpenMeteoParser.parseSnapshots("[$one, {\"current\":{}}]", places)
        assertEquals(1, list.size)
        assertEquals("A", list[0].place.name)
        assertFalse(list[0].isDay)
        assertEquals(80, list[0].precipitationProbabilityMax)
        assertEquals(-1.0, list[0].temperatureMin!!, 1e-9)
        assertEquals(1, OpenMeteoParser.parseSnapshots(one, places.take(1)).size)
    }

    @Test fun hourlyIsDayParsed() {
        val json = """{"utc_offset_seconds":3600,"current":{"temperature_2m":1.0},
            "hourly":{"time":["2026-12-10T16:00","2026-12-10T17:00"],"temperature_2m":[1.0,0.5],"is_day":[1,0]}}"""
        val f = OpenMeteoParser.parseForecast(json)
        assertEquals(listOf(true, false), f.hours.map { it.isDay })
    }
}
