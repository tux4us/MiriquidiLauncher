// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

/** Art eines zurückgestellten Eintrags. */
enum class LaterKind { LINK, TEXT, IMAGE, PDF }

/** Wählbarer Zeitpunkt. */
enum class LaterSlot { EVENING, TOMORROW, WEEKEND, DATE, SOMEDAY }

/**
 * Ein Eintrag der Scope „Später“.
 *
 * @property content Webadresse bei [LaterKind.LINK], Text bei [LaterKind.TEXT], sonst leer
 * @property fileName Name der Kopie im App-Speicher bei Bild und PDF
 * @property dueAt Zeitpunkt in Millisekunden; `null` = „Irgendwann“
 * @property doneAt Zeitpunkt der Erledigung; `null` = offen
 * @property postponed Wie oft seit der letzten Rückfrage verschoben wurde
 * @property somedaySince Seit wann der Eintrag unter „Irgendwann“ liegt
 * @property updatedAt Zeitpunkt der letzten Änderung (Millisekunden); Grundlage des Abgleichs mit Nextcloud
 */
data class LaterItem(
    val id: String,
    val kind: LaterKind,
    val title: String,
    val content: String = "",
    val note: String = "",
    val fileName: String? = null,
    val createdAt: Long,
    val dueAt: Long? = null,
    val doneAt: Long? = null,
    val postponed: Int = 0,
    val somedaySince: Long? = null,
    val updatedAt: Long = 0L,
)

/** Löschvermerk: Der Eintrag [id] wurde zum Zeitpunkt [at] gelöscht. Er sorgt dafür, dass der Abgleich das Löschen weitergibt. */
data class LaterTombstone(val id: String, val at: Long)

/** Uhrzeiten (Minuten seit Mitternacht) für „Heute Abend“ und für die Zeitpunkte am Morgen. */
data class LaterSettings(
    val eveningMinutes: Int = DEFAULT_EVENING,
    val morningMinutes: Int = DEFAULT_MORNING,
) {
    companion object {
        const val DEFAULT_EVENING = 18 * 60
        const val DEFAULT_MORNING = 7 * 60
    }
}

data class LaterData(
    val items: List<LaterItem> = emptyList(),
    val settings: LaterSettings = LaterSettings(),
    val deleted: List<LaterTombstone> = emptyList(),
)

/** Offene Einträge mit Zeitpunkt, nach Fälligkeit gegliedert. */
data class LaterGroups(val due: List<LaterItem>, val today: List<LaterItem>, val upcoming: List<LaterItem>)
