// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Regeln der Scope „Später“, ohne Android-Klassen. */
object LaterLogic {
    const val MAX_ITEMS = 500
    const val MAX_TITLE = 200
    const val MAX_NOTE = 500
    const val MAX_CONTENT = 20_000
    const val MAX_FILE_BYTES = 25L * 1024 * 1024

    /** So viele Einträge zeigt die Card der Startseite. */
    const val CARD_ITEMS = 3

    /** Ab so vielen Verschiebungen fragt das nächste Verschieben nach. */
    const val POSTPONE_LIMIT = 3

    const val DONE_KEEP_DAYS = 30L
    const val SOMEDAY_ASK_DAYS = 30L
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    /**
     * Zeitpunkt in Millisekunden für [slot], ausgehend von [now]; `null` für „Irgendwann“.
     * „Heute Abend“ nach der Abendzeit meint den nächsten Abend. „Wochenende“ ist der nächste Samstagmorgen,
     * der noch bevorsteht. [date] wird nur für [LaterSlot.DATE] gebraucht.
     */
    fun dueAt(slot: LaterSlot, now: LocalDateTime, settings: LaterSettings, zone: ZoneId, date: LocalDate? = null): Long? {
        val morning = timeOf(settings.morningMinutes)
        val target: LocalDateTime = when (slot) {
            LaterSlot.SOMEDAY -> return null
            LaterSlot.EVENING -> {
                val today = now.toLocalDate().atTime(timeOf(settings.eveningMinutes))
                if (today.isAfter(now)) today else today.plusDays(1)
            }
            LaterSlot.TOMORROW -> now.toLocalDate().plusDays(1).atTime(morning)
            LaterSlot.WEEKEND -> weekendDate(now, settings).atTime(morning)
            LaterSlot.DATE -> requireNotNull(date) { "Datum fehlt" }.atTime(morning)
        }
        return target.atZone(zone).toInstant().toEpochMilli()
    }

    fun weekendDate(now: LocalDateTime, settings: LaterSettings): LocalDate {
        val saturday = now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
        return if (saturday.atTime(timeOf(settings.morningMinutes)).isAfter(now)) saturday else saturday.plusWeeks(1)
    }

    fun timeOf(minutes: Int): LocalTime = LocalTime.ofSecondOfDay(minutes.coerceIn(0, 24 * 60 - 1) * 60L)

    fun isOpen(item: LaterItem) = item.doneAt == null

    fun isDue(item: LaterItem, now: Long): Boolean = isOpen(item) && item.dueAt != null && item.dueAt <= now

    /** Fällige Einträge, die am längsten wartenden zuerst. */
    fun due(items: List<LaterItem>, now: Long): List<LaterItem> =
        items.filter { isDue(it, now) }.sortedBy { it.dueAt }

    /** Offene Einträge mit Zeitpunkt, der nächste (bzw. am längsten fällige) zuerst; Grundlage der Startseiten-Card. */
    fun scheduled(items: List<LaterItem>): List<LaterItem> =
        items.filter { isOpen(it) && it.dueAt != null }.sortedBy { it.dueAt }

    fun groups(items: List<LaterItem>, now: Long, zone: ZoneId): LaterGroups {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val waiting = items.filter { isOpen(it) && it.dueAt != null && it.dueAt > now }.sortedBy { it.dueAt }
        val (sameDay, later) = waiting.partition { Instant.ofEpochMilli(it.dueAt!!).atZone(zone).toLocalDate() == today }
        return LaterGroups(due(items, now), sameDay, later)
    }

    fun someday(items: List<LaterItem>): List<LaterItem> =
        items.filter { isOpen(it) && it.dueAt == null }.sortedByDescending { it.createdAt }

    fun done(items: List<LaterItem>): List<LaterItem> =
        items.filter { !isOpen(it) }.sortedByDescending { it.doneAt }

    /** Liegt seit mindestens [SOMEDAY_ASK_DAYS] Tagen unter „Irgendwann“: Rückfrage „Behalten oder löschen?“. */
    fun isStaleSomeday(item: LaterItem, now: Long): Boolean =
        isOpen(item) && item.dueAt == null && now - (item.somedaySince ?: item.createdAt) >= SOMEDAY_ASK_DAYS * DAY_MILLIS

    fun needsDecision(item: LaterItem): Boolean = item.postponed >= POSTPONE_LIMIT

    fun canAdd(items: List<LaterItem>): Boolean = items.count(::isOpen) < MAX_ITEMS

    fun add(data: LaterData, item: LaterItem): LaterData =
        if (!canAdd(data.items) || data.items.any { it.id == item.id }) data else data.copy(items = data.items + item)

    private fun change(data: LaterData, id: String, transform: (LaterItem) -> LaterItem): LaterData =
        data.copy(items = data.items.map { if (it.id == id) transform(it) else it })

    /**
     * Neuer Zeitpunkt ([dueAt] `null` = „Irgendwann“). Der Zähler steigt; wurde die Rückfrage bereits fällig
     * ([needsDecision]), ist dies die Entscheidung des Nutzers und der Zähler beginnt von vorn.
     */
    fun postpone(data: LaterData, id: String, dueAt: Long?, now: Long): LaterData = change(data, id) {
        it.copy(
            dueAt = dueAt,
            doneAt = null,
            postponed = if (needsDecision(it)) 0 else it.postponed + 1,
            somedaySince = if (dueAt == null) now else null,
        )
    }

    fun markDone(data: LaterData, id: String, now: Long): LaterData = change(data, id) { it.copy(doneAt = now) }

    /** Holt einen erledigten Eintrag zurück; er ist dann sofort fällig. */
    fun reopen(data: LaterData, id: String, now: Long): LaterData =
        change(data, id) { it.copy(doneAt = null, dueAt = now, postponed = 0, somedaySince = null) }

    fun keepSomeday(data: LaterData, id: String, now: Long): LaterData = change(data, id) { it.copy(somedaySince = now) }

    fun remove(data: LaterData, id: String): LaterData = data.copy(items = data.items.filter { it.id != id })

    /** Entfernt Erledigtes, das älter als [DONE_KEEP_DAYS] Tage ist. Offene Einträge werden nie automatisch gelöscht. */
    fun purge(data: LaterData, now: Long): LaterData =
        data.copy(items = data.items.filter { it.doneAt == null || now - it.doneAt < DONE_KEEP_DAYS * DAY_MILLIS })

    // --- Eingaben von außen ---

    private val URL = Regex("""(?i)\bhttps?://[^\s<>"']+""")

    /** Entfernt Steuerzeichen, fasst Leerraum zusammen und kürzt. */
    fun cleanLine(text: String?, max: Int = MAX_TITLE): String =
        text.orEmpty().take(max * 4).map { if (it.isISOControl() || it.isWhitespace()) ' ' else it }.joinToString("")
            .replace(Regex(" +"), " ").trim().take(max)

    fun cleanText(text: String?, max: Int = MAX_CONTENT): String =
        text.orEmpty().take(max).filter { it == '\n' || it == '\t' || !it.isISOControl() }.trim()

    fun isWebUrl(url: String): Boolean =
        url.length <= 2_000 && url.none { it.isWhitespace() || it.isISOControl() } && URL.matches(url)

    /** Ergebnis der Auswertung von geteiltem Text. */
    data class SharedText(val kind: LaterKind, val title: String, val content: String)

    /**
     * Wertet geteilten Text aus. Besteht er im Wesentlichen aus einer Adresse (höchstens eine kurze Zeile
     * daneben, wie Browser sie beim Teilen mitsenden), wird ein Link daraus, sonst ein Text. `null`, wenn nichts übrig bleibt.
     */
    fun parseShared(subject: String?, text: String?): SharedText? {
        val body = cleanText(text)
        val head = cleanLine(subject)
        if (body.isEmpty()) return if (head.isEmpty()) null else SharedText(LaterKind.TEXT, head, head)
        val url = URL.find(body)?.value?.trimEnd('.', ',', ';', ':', ')', ']', '!', '?')
        if (url != null && isWebUrl(url)) {
            val rest = cleanLine(body.replaceFirst(url, " "), MAX_CONTENT)
            if (rest.length <= MAX_TITLE) {
                val title = head.ifEmpty { rest.takeIf { it.any(Char::isLetterOrDigit) } ?: hostOf(url) }
                return SharedText(LaterKind.LINK, title, url)
            }
        }
        val firstLine = cleanLine(body.lineSequence().firstOrNull { it.isNotBlank() })
        return SharedText(LaterKind.TEXT, head.ifEmpty { firstLine }, body)
    }

    fun hostOf(url: String): String =
        url.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@')

    /** Art der Datei zum MIME-Typ; `null`, wenn sie nicht angenommen wird. */
    fun kindOfMime(mime: String?): LaterKind? {
        val type = mime?.substringBefore(';')?.trim()?.lowercase() ?: return null
        return when {
            type == "application/pdf" -> LaterKind.PDF
            type.startsWith("image/") -> LaterKind.IMAGE
            else -> null
        }
    }

    /** Dateiendung für die Kopie. Der Dateiname des Absenders wird nie verwendet. */
    fun extensionOf(mime: String): String = when (mime.substringBefore(';').trim().lowercase()) {
        "application/pdf" -> "pdf"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/heic", "image/heif" -> "heic"
        else -> "img"
    }

    fun mimeOfFile(name: String): String = when (name.substringAfterLast('.', "")) {
        "pdf" -> "application/pdf"
        "jpg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "heic" -> "image/heic"
        else -> "image/*"
    }

    private val FILE_NAME = Regex("[A-Za-z0-9-]{1,64}\\.(pdf|jpg|png|webp|gif|heic|img)")

    fun isSafeFileName(name: String): Boolean = FILE_NAME.matches(name)

    /**
     * Darf der Inhalt hinter dieser Adresse kopiert werden? Nur `content:`, und nie ein Anbieter dieser App selbst:
     * Sonst könnte eine fremde App den Launcher dazu bringen, eigene private Dateien zu lesen.
     */
    fun isAcceptableSource(scheme: String?, authority: String?, ownPackage: String): Boolean {
        if (scheme != "content" || authority.isNullOrEmpty()) return false
        val host = authority.substringAfterLast('@')
        return host != ownPackage && !host.startsWith("$ownPackage.")
    }
}
