// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.scopes

import io.github.tux4us.miriquidilauncher.data.ListOrder

/**
 * Seitenfolge des seitlichen Pagers: optional die Scope [left] links neben der Startseite, dann die Startseite und
 * danach die übrigen sichtbaren Scopes in ihrer Reihenfolge. [left] erscheint nicht zusätzlich rechts; ist sie nicht
 * sichtbar, beginnt der Pager mit der Startseite. Scopes werden hier über ihre Kennung (Name) geführt, damit die Logik
 * ohne Android-Klassen testbar bleibt.
 */
data class ScopePages(val visible: List<String>, val left: String? = null) {
    private val leftShown: String? = left?.takeIf { it in visible }
    private val right: List<String> = visible.filter { it != leftShown }

    /** Alle Seiten von links nach rechts; `null` steht für die Startseite. */
    private val ids: List<String?> = listOfNotNull(leftShown) + listOf<String?>(null) + right

    /** Seite der Startseite. */
    val home: Int get() = if (leftShown == null) 0 else 1

    /** Anzahl der Seiten einschließlich der Startseite. */
    val count: Int get() = ids.size

    /** Kennung der Scope unmittelbar rechts der Startseite; `null`, wenn es dort keine gibt. */
    val firstRight: String? get() = right.firstOrNull()

    /** Seite der Scope [id]; `null`, wenn sie ausgeblendet ist. */
    fun pageOf(id: String): Int? = ids.indexOf(id).takeIf { it >= 0 }

    /** Kennung der Scope auf [page]; `null` für die Startseite und für Seiten außerhalb. */
    fun idAt(page: Int): String? = ids.getOrNull(page)
}

/**
 * Welche Scopes angezeigt werden und in welcher Reihenfolge. Ausgeblendet wird über eine Menge von Kennungen;
 * unverzichtbare Scopes bleiben immer sichtbar. Die Reihenfolge ist eine Liste aller Kennungen.
 */
object ScopeVisibility {

    /** [order] ohne die ausgeblendeten Scopes; Einträge aus [pinned] sind nie ausgeblendet. */
    fun visible(order: List<String>, hidden: Set<String>, pinned: Set<String>): List<String> =
        order.filter { it in pinned || it !in hidden }

    /** Menge der ausgeblendeten Scopes nach dem Ein- oder Ausschalten von [id]; angeheftete Scopes ändern nichts. */
    fun withVisible(hidden: Set<String>, id: String, visible: Boolean, pinned: Set<String>): Set<String> =
        when {
            id in pinned -> hidden
            visible -> hidden - id
            else -> hidden + id
        }

    fun encode(hidden: Set<String>): String = hidden.sorted().joinToString(",")

    /** Liest die gespeicherte Menge; unbekannte Kennungen (z. B. aus einer anderen Version) werden verworfen. */
    fun decode(text: String?, known: Set<String>): Set<String> =
        text.orEmpty().split(',').map { it.trim() }.filter { it in known }.toSet()

    /**
     * Gespeicherte Reihenfolge [saved] bezogen auf die bekannten Kennungen [known] (Standardreihenfolge): Unbekannte und
     * doppelte Kennungen entfallen; Kennungen, die in [saved] fehlen (z. B. neue Scopes einer neueren Version), werden
     * hinter ihrem Vorgänger aus [known] eingefügt. Das Ergebnis enthält jede Kennung aus [known] genau einmal.
     */
    fun orderOf(saved: List<String>, known: List<String>): List<String> {
        val knownSet = known.toSet()
        val result = saved.filter { it in knownSet }.distinct().toMutableList()
        known.forEachIndexed { index, id ->
            if (id !in result) {
                val anchor = if (index == 0) -1 else result.indexOf(known[index - 1])
                result.add(anchor + 1, id)
            }
        }
        return result
    }

    /** Verschiebt [id] in [order] um [delta] Positionen (negativ = nach vorn); an den Rändern bleibt die Liste unverändert. */
    fun move(order: List<String>, id: String, delta: Int): List<String> =
        ListOrder.moveBy(order, delta) { it == id }

    /**
     * Ausgeblendete Scopes: Ohne gespeicherten Wert (Neuinstallation, Zurücksetzen) gelten die [defaults];
     * sonst der gespeicherte Wert ohne unbekannte Kennungen.
     */
    fun initialHidden(saved: String?, defaults: Set<String>, known: Set<String>): Set<String> =
        if (saved == null) defaults.filter { it in known }.toSet() else decode(saved, known)

    /**
     * Scopes mit Netzwerkzugriff ([network]), denen der Nutzer zugestimmt hat. Ist noch nichts gespeichert, gelten Installationen,
     * die schon eine Auswahl der ausgeblendeten Scopes gespeichert hatten, die sichtbaren Netzwerk-Scopes als zugestimmt;
     * sonst ist es keine.
     */
    fun consentOf(savedConsent: String?, savedHidden: String?, network: Set<String>, known: Set<String>): Set<String> = when {
        savedConsent != null -> decode(savedConsent, network)
        savedHidden != null -> network - decode(savedHidden, known)
        else -> emptySet()
    }

    /** Ausgeblendet ist, was gespeichert so ist, und jede Netzwerk-Scope ohne Zustimmung. */
    fun effectiveHidden(hidden: Set<String>, network: Set<String>, consented: Set<String>): Set<String> =
        hidden + (network - consented)

    fun encodeOrder(order: List<String>): String = order.joinToString(",")

    /** Liest die gespeicherte Reihenfolge; `null` oder Text ohne gültige Kennungen ergibt die Standardreihenfolge [known]. */
    fun decodeOrder(text: String?, known: List<String>): List<String> =
        orderOf(text.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }, known)
}
