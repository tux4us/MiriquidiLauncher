// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import java.util.Locale
import kotlin.math.roundToInt

enum class TempUnit(val key: String, val symbol: String) { CELSIUS("c", "°C"), FAHRENHEIT("f", "°F") }

enum class SpeedUnit(val key: String, val symbol: String) { KMH("kmh", "km/h"), MS("ms", "m/s"), MPH("mph", "mph"), KNOTS("kn", "kn") }

enum class PrecipUnit(val key: String, val symbol: String) { MM("mm", "mm"), INCH("in", "in") }

enum class PressureUnit(val key: String, val symbol: String) { HPA("hpa", "hPa"), INHG("inhg", "inHg") }

/**
 * Anzeigeeinheiten der Wetterseite. Abruf, Zwischenspeicher und alle Auswertungen (Schwellen, Hunde-Wetter, Biowetter)
 * bleiben metrisch; umgerechnet wird nur bei der Anzeige. Entfernungen (Sicht, Schneehöhe, Nullgradgrenze) bleiben metrisch.
 */
data class WeatherUnits(
    val temp: TempUnit = TempUnit.CELSIUS,
    val speed: SpeedUnit = SpeedUnit.KMH,
    val precip: PrecipUnit = PrecipUnit.MM,
    val pressure: PressureUnit = PressureUnit.HPA,
) {
    /** Temperatur in der gewählten Einheit (Eingabe °C). */
    fun temp(celsius: Double): Double = if (temp == TempUnit.FAHRENHEIT) celsius * 9.0 / 5.0 + 32.0 else celsius

    /** Temperaturdifferenz in der gewählten Einheit (Eingabe Kelvin bzw. °C-Differenz). */
    fun tempDelta(celsiusDelta: Double): Double = if (temp == TempUnit.FAHRENHEIT) celsiusDelta * 9.0 / 5.0 else celsiusDelta

    fun speed(kmh: Double): Double = when (speed) {
        SpeedUnit.KMH -> kmh
        SpeedUnit.MS -> kmh / 3.6
        SpeedUnit.MPH -> kmh / 1.609344
        SpeedUnit.KNOTS -> kmh / 1.852
    }

    fun precip(mm: Double): Double = if (precip == PrecipUnit.INCH) mm / 25.4 else mm

    fun pressure(hpa: Double): Double = if (pressure == PressureUnit.INHG) hpa / 33.8639 else hpa

    /** Gerundete Temperatur ohne Gradzeichen, z. B. "21". */
    fun tempNumber(celsius: Double): String = temp(celsius).roundToInt().toString()

    /** Temperatur mit Gradzeichen, z. B. "21°". */
    fun tempShort(celsius: Double): String = tempNumber(celsius) + "°"

    /** Geschwindigkeit mit Einheit, z. B. "35 km/h" oder "9,7 m/s". */
    fun speedText(kmh: Double): String {
        val v = speed(kmh)
        val number = if (speed == SpeedUnit.MS && v < 10.0) format("%.1f", v) else v.roundToInt().toString()
        return "$number ${speed.symbol}"
    }

    /** Niederschlag mit Einheit, eine Nachkommastelle (mm) bzw. zwei (in). */
    fun precipText(mm: Double): String = precipNumber(mm) + " " + precip.symbol

    fun precipNumber(mm: Double): String = format(if (precip == PrecipUnit.INCH) "%.2f" else "%.1f", precip(mm))

    /** Luftdruck mit Einheit: ganze hPa bzw. zwei Nachkommastellen inHg. */
    fun pressureText(hpa: Double): String = pressureNumber(hpa) + " " + pressure.symbol

    fun pressureNumber(hpa: Double): String =
        if (pressure == PressureUnit.INHG) format("%.2f", pressure(hpa)) else pressure(hpa).roundToInt().toString()

    /** Druckänderung mit Vorzeichen und Einheit. */
    fun pressureDeltaText(hpaDelta: Double): String =
        format(if (pressure == PressureUnit.INHG) "%+.2f" else "%+.1f", pressure(hpaDelta)) + " " + pressure.symbol

    private fun format(pattern: String, v: Double) = String.format(Locale.getDefault(), pattern, v)

    companion object {
        /** Kodierung für Speicher und Backup, z. B. "c,kmh,mm,hpa". Unbekannte Werte fallen auf die Standardeinheit zurück. */
        fun encode(u: WeatherUnits): String = listOf(u.temp.key, u.speed.key, u.precip.key, u.pressure.key).joinToString(",")

        fun decode(text: String?): WeatherUnits {
            val parts = text?.split(',').orEmpty()
            return WeatherUnits(
                temp = TempUnit.values().firstOrNull { it.key == parts.getOrNull(0) } ?: TempUnit.CELSIUS,
                speed = SpeedUnit.values().firstOrNull { it.key == parts.getOrNull(1) } ?: SpeedUnit.KMH,
                precip = PrecipUnit.values().firstOrNull { it.key == parts.getOrNull(2) } ?: PrecipUnit.MM,
                pressure = PressureUnit.values().firstOrNull { it.key == parts.getOrNull(3) } ?: PressureUnit.HPA,
            )
        }
    }
}
