// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import java.time.LocalDateTime

/** Ereignisse, zu denen die Wetter-Benachrichtigung melden kann (einzeln wählbar). */
enum class AlertKind(val key: String) {
    RAIN_SOON("rain"),
    THUNDER("thunder"),
    FROST("frost"),
    GUST("gust"),
    HEAT("heat"),
}

/**
 * Ein gemeldetes Ereignis. [key] verhindert doppelte Meldungen desselben Ereignisses; [time] ist der Beginn bzw. der
 * Höhepunkt, [value] der zugehörige Wert in metrischer Einheit (Minuten bis Regenbeginn, °C, km/h).
 */
data class WeatherAlert(val kind: AlertKind, val key: String, val time: LocalDateTime, val value: Double, val icy: Boolean = false)

/**
 * Prüft die Vorhersage auf meldenswerte Ereignisse. Alle Schwellen sind Richtwerte und als solche in der Oberfläche
 * benannt; die Meldungen sind Modellvorhersagen, keine amtlichen Warnungen.
 */
object WeatherAlerts {
    /** Starkböen ab 65 km/h (Bft 8; entspricht der DWD-Stufe „Sturmböen“). */
    const val GUST_KMH = 65.0

    /** „Heißer Tag“ nach meteorologischer Definition: Höchstwert ab 30 °C. */
    const val HEAT_C = 30.0

    /** Frost: Lufttemperatur bis 0 °C. */
    const val FROST_C = 0.0

    /** Glätte möglich: Niederschlag bei Lufttemperatur bis 1 °C oder gefrorenem Boden. */
    const val ICY_AIR_C = 1.0

    /** Vorausschau für Gewitter, Frost und Böen in Stunden; Hitze betrachtet 24 Stunden. */
    const val LOOKAHEAD_HOURS = 12

    /** Höchstzahl gemerkter Schlüssel bereits gemeldeter Ereignisse. */
    const val MAX_SENT_KEYS = 40

    fun evaluate(forecast: ForecastData, now: LocalDateTime, enabled: Set<AlertKind>, sent: Collection<String>): List<WeatherAlert> {
        val hourStart = now.withMinute(0).withSecond(0).withNano(0)
        val next = forecast.hours.filter { !it.time.isBefore(hourStart) }
        val window = next.take(LOOKAHEAD_HOURS)
        val day = next.take(24)
        val out = ArrayList<WeatherAlert>()

        if (AlertKind.RAIN_SOON in enabled) {
            val soon = WeatherInsights.rainSoon(forecast.minutely, now)
            if (soon != null && soon.state == WeatherInsights.SoonState.STARTS_LATER) {
                val start = now.plusMinutes((soon.minutesToStart ?: 0).toLong())
                out += WeatherAlert(AlertKind.RAIN_SOON, "rain:" + start.withMinute(0).withSecond(0).withNano(0), start, (soon.minutesToStart ?: 0).toDouble())
            }
        }
        if (AlertKind.THUNDER in enabled) {
            val f = Thunderstorm.forecast(forecast.hours, now, LOOKAHEAD_HOURS)
            val peak = f.peak
            if (f.maxLevel == ThunderLevel.HIGH && peak != null) {
                out += WeatherAlert(AlertKind.THUNDER, "thunder:" + block(peak.hour.time), peak.hour.time, peak.hour.cape)
            }
        }
        if (AlertKind.FROST in enabled) {
            val first = window.firstOrNull { it.temperature <= FROST_C }
            if (first != null) {
                val coldest = window.minByOrNull { it.temperature }!!
                val icy = window.any { h ->
                    h.precipitation >= WeatherInsights.WET_HOUR_MM &&
                        (h.temperature <= ICY_AIR_C || (h.soilTemperature ?: Double.MAX_VALUE) <= 0.0)
                }
                // Eine Frostnacht zählt einmal: Stunden vor Mittag gehören zur Nacht des Vortags.
                val night = if (first.time.hour < 12) first.time.toLocalDate().minusDays(1) else first.time.toLocalDate()
                out += WeatherAlert(AlertKind.FROST, "frost:$night" + if (icy) ":icy" else "", first.time, coldest.temperature, icy)
            }
        }
        if (AlertKind.GUST in enabled) {
            val peak = window.maxByOrNull { it.windGusts }
            if (peak != null && peak.windGusts >= GUST_KMH) {
                out += WeatherAlert(AlertKind.GUST, "gust:" + block(peak.time), peak.time, peak.windGusts)
            }
        }
        if (AlertKind.HEAT in enabled) {
            val peak = day.maxByOrNull { it.temperature }
            if (peak != null && peak.temperature >= HEAT_C) {
                out += WeatherAlert(AlertKind.HEAT, "heat:" + peak.time.toLocalDate(), peak.time, peak.temperature)
            }
        }
        return out.filter { it.key !in sent }
    }

    /** Hängt neue Schlüssel an und behält die letzten [MAX_SENT_KEYS]. */
    fun mergeSent(old: List<String>, new: List<String>): List<String> = (old + new).distinct().takeLast(MAX_SENT_KEYS)

    /** Sechs-Stunden-Block, damit ein leicht verschobener Höhepunkt nicht erneut gemeldet wird. */
    private fun block(t: LocalDateTime): String = "${t.toLocalDate()}T${t.hour / 6}"

    fun encodeKinds(kinds: Set<AlertKind>): String = kinds.map { it.key }.sorted().joinToString(",")

    fun decodeKinds(text: String?): Set<AlertKind> =
        text?.split(',').orEmpty().mapNotNull { k -> AlertKind.values().firstOrNull { it.key == k.trim() } }.toSet()
}
