// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

/**
 * Karten der Wetterseite unterhalb der Karte „Aktuell“ (diese steht immer oben). [key] ist der dauerhafte Name in
 * Speicher und Backup; die Reihenfolge der Konstanten ist die Standardreihenfolge.
 */
enum class WeatherCard(val key: String) {
    RAIN_SOON("rainSoon"),
    RADAR("radar"),
    SUMMARY("summary"),
    HOURLY("hourly"),
    DAILY("daily"),
    FAVORITES("favorites"),
    WIND("wind"),
    THUNDER("thunder"),
    DOG("dog"),
    SNOW("snow"),
    AIR("air"),
    PRESSURE("pressure"),
    BIO("bio"),
    UV("uv"),
    SUN_MOON("sunMoon"),
}

/** Reihenfolge aller Karten und die ausgeblendeten. */
data class WeatherCardConfig(
    val order: List<WeatherCard> = WeatherCard.values().toList(),
    val hidden: Set<WeatherCard> = emptySet(),
) {
    /** Sichtbare Karten in der gewählten Reihenfolge. */
    val visible: List<WeatherCard> get() = order.filter { it !in hidden }

    fun toggled(card: WeatherCard): WeatherCardConfig =
        copy(hidden = if (card in hidden) hidden - card else hidden + card)

    /** Verschiebt [card] um [delta] Plätze; am Rand bleibt sie stehen. */
    fun moved(card: WeatherCard, delta: Int): WeatherCardConfig {
        val from = order.indexOf(card)
        if (from < 0) return this
        val to = (from + delta).coerceIn(0, order.lastIndex)
        if (to == from) return this
        val list = order.toMutableList()
        list.removeAt(from)
        list.add(to, card)
        return copy(order = list)
    }

    companion object {
        fun encodeOrder(c: WeatherCardConfig): String = c.order.joinToString(",") { it.key }

        fun encodeHidden(c: WeatherCardConfig): String = c.hidden.map { it.key }.sorted().joinToString(",")

        /**
         * Liest gespeicherte Namen. Unbekannte und doppelte Namen werden verworfen; Karten, die im gespeicherten Stand
         * fehlen (neue Karten einer späteren Version), werden an ihrer Standardposition eingefügt.
         */
        fun decode(order: String?, hidden: String?): WeatherCardConfig = fromKeys(
            order?.split(',').orEmpty(),
            hidden?.split(',').orEmpty(),
        )

        fun fromKeys(orderKeys: List<String>, hiddenKeys: Collection<String>): WeatherCardConfig {
            val stored = orderKeys.mapNotNull { k -> WeatherCard.values().firstOrNull { it.key == k.trim() } }.distinct()
            val result = stored.toMutableList()
            for (card in WeatherCard.values()) {
                if (card in result) continue
                // Nach der nächsten vorangehenden Standardkarte einfügen, die bereits in der Liste steht.
                val before = WeatherCard.values().take(card.ordinal).lastOrNull { it in result }
                result.add(if (before == null) 0 else result.indexOf(before) + 1, card)
            }
            val hiddenSet = hiddenKeys.mapNotNull { k -> WeatherCard.values().firstOrNull { it.key == k.trim() } }.toSet()
            return WeatherCardConfig(result, hiddenSet)
        }
    }
}
