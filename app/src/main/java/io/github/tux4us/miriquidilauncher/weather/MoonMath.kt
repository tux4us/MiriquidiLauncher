// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Mondaufgang und -untergang aus einer Mondposition geringer Genauigkeit (Reihe „MiniMoon“ nach Montenbruck/Pfleger,
 * „Astronomie mit dem Personal Computer“; Fehler einige Bogenminuten). Die Zeiten weichen dadurch um wenige Minuten
 * ab; Gelände und Gebäude bleiben unberücksichtigt.
 */
object MoonMath {

    /** Höhe des Mondmittelpunkts bei Auf-/Untergang: 0,7275 × Horizontalparallaxe − Refraktion (Mittelwert). */
    private const val H0_DEG = 0.125
    private const val ARCS = 3600.0 * 180.0 / PI
    private const val STEP_MINUTES = 10L

    data class Equatorial(val raDeg: Double, val decDeg: Double)

    /** Auf- und Untergang am Kalendertag [date] (Ortszeit mit festem [utcOffsetSeconds]); `null` = kein Ereignis an diesem Tag. */
    data class MoonTimes(val rise: LocalDateTime?, val set: LocalDateTime?, val alwaysUp: Boolean, val alwaysDown: Boolean)

    /** Geozentrische Rektaszension und Deklination des Mondes; [jd] = Julianisches Datum (UT). */
    fun position(jd: Double): Equatorial {
        val t = (jd - 2451545.0) / 36525.0
        val l0 = frac(0.606433 + 1336.855225 * t)
        val l = 2 * PI * frac(0.374897 + 1325.552410 * t)
        val ls = 2 * PI * frac(0.993133 + 99.997361 * t)
        val d = 2 * PI * frac(0.827361 + 1236.853086 * t)
        val f = 2 * PI * frac(0.259086 + 1342.227825 * t)
        val dl = 22640 * sin(l) - 4586 * sin(l - 2 * d) + 2370 * sin(2 * d) + 769 * sin(2 * l) -
            668 * sin(ls) - 412 * sin(2 * f) - 212 * sin(2 * l - 2 * d) - 206 * sin(l + ls - 2 * d) +
            192 * sin(l + 2 * d) - 165 * sin(ls - 2 * d) - 125 * sin(d) - 110 * sin(l + ls) +
            148 * sin(l - ls) - 55 * sin(2 * f - 2 * d)
        val s = f + (dl + 412 * sin(2 * f) + 541 * sin(ls)) / ARCS
        val h = f - 2 * d
        val n = -526 * sin(h) + 44 * sin(l + h) - 31 * sin(-l + h) - 23 * sin(ls + h) +
            11 * sin(-ls + h) - 25 * sin(-2 * l + f) + 21 * sin(-l + f)
        val lon = 2 * PI * frac(l0 + dl / 1296.0e3)
        val lat = (18520.0 * sin(s) + n) / ARCS
        val eps = Math.toRadians(23.43929111 - 0.0130042 * t)
        val x = cos(lat) * cos(lon)
        val y = cos(eps) * cos(lat) * sin(lon) - sin(eps) * sin(lat)
        val z = sin(eps) * cos(lat) * sin(lon) + cos(eps) * sin(lat)
        val ra = Math.toDegrees(atan2(y, x)).let { if (it < 0) it + 360.0 else it }
        val dec = Math.toDegrees(asin(z.coerceIn(-1.0, 1.0)))
        return Equatorial(ra, dec)
    }

    /** Höhe des Mondmittelpunkts über dem Horizont in Grad (geozentrisch, ohne Refraktion). */
    fun altitude(jd: Double, latitude: Double, longitude: Double): Double {
        val p = position(jd)
        val gmst = 280.46061837 + 360.98564736629 * (jd - 2451545.0)
        val hourAngle = Math.toRadians(gmst + longitude - p.raDeg)
        val phi = Math.toRadians(latitude)
        val dec = Math.toRadians(p.decDeg)
        return Math.toDegrees(asin((sin(phi) * sin(dec) + cos(phi) * cos(dec) * cos(hourAngle)).coerceIn(-1.0, 1.0)))
    }

    fun times(date: LocalDate, latitude: Double, longitude: Double, utcOffsetSeconds: Int): MoonTimes {
        val start = date.atStartOfDay()
        val startJd = WeatherMath.julianDate(start.toInstant(ZoneOffset.ofTotalSeconds(utcOffsetSeconds)))
        val steps = (24 * 60 / STEP_MINUTES).toInt()
        fun value(i: Int) = altitude(startJd + i * STEP_MINUTES / 1440.0, latitude, longitude) - H0_DEG
        var rise: LocalDateTime? = null
        var set: LocalDateTime? = null
        var prev = value(0)
        var anyAbove = prev > 0
        for (i in 1..steps) {
            val cur = value(i)
            if (cur > 0) anyAbove = true
            if ((prev <= 0) != (cur <= 0)) {
                val fraction = prev / (prev - cur)
                val minutes = ((i - 1 + fraction) * STEP_MINUTES).let { Math.round(it) }
                val time = start.plusMinutes(minutes)
                if (time.toLocalDate() == date) {
                    if (prev <= 0 && rise == null) rise = time
                    if (prev > 0 && set == null) set = time
                }
            }
            prev = cur
        }
        return MoonTimes(rise, set, alwaysUp = rise == null && set == null && anyAbove, alwaysDown = rise == null && set == null && !anyAbove)
    }

    private fun frac(x: Double) = x - floor(x)
}
