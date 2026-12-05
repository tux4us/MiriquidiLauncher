// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaterTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val settings = LaterSettings()
    private val day = 24L * 60 * 60 * 1000

    private fun millis(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

    private fun at(slot: LaterSlot, now: LocalDateTime, date: LocalDate? = null) =
        LaterLogic.dueAt(slot, now, settings, zone, date)

    private fun item(id: String, due: Long? = null, done: Long? = null, created: Long = 0L) =
        LaterItem(id, LaterKind.TEXT, "Titel $id", "Inhalt", createdAt = created, dueAt = due, doneAt = done)

    // 2026-12-05 ist ein Samstag.
    private val saturdayNoon = LocalDateTime.of(2026, 12, 5, 12, 0)

    @Test fun eveningIsTodayOrTomorrow() {
        assertEquals(millis(LocalDateTime.of(2026, 12, 5, 18, 0)), at(LaterSlot.EVENING, saturdayNoon))
        assertEquals(millis(LocalDateTime.of(2026, 12, 6, 18, 0)), at(LaterSlot.EVENING, saturdayNoon.withHour(18)))
    }

    @Test fun tomorrowWeekendDateAndSomeday() {
        assertEquals(millis(LocalDateTime.of(2026, 12, 6, 7, 0)), at(LaterSlot.TOMORROW, saturdayNoon))
        assertEquals(millis(LocalDateTime.of(2026, 12, 12, 7, 0)), at(LaterSlot.WEEKEND, saturdayNoon))
        assertEquals(millis(LocalDateTime.of(2026, 12, 5, 7, 0)), at(LaterSlot.WEEKEND, saturdayNoon.withHour(6)))
        assertEquals(millis(LocalDateTime.of(2026, 12, 12, 7, 0)), at(LaterSlot.WEEKEND, saturdayNoon.plusDays(1)))
        assertEquals(millis(LocalDateTime.of(2027, 1, 3, 7, 0)), at(LaterSlot.DATE, saturdayNoon, LocalDate.of(2027, 1, 3)))
        assertNull(at(LaterSlot.SOMEDAY, saturdayNoon))
    }

    @Test fun customTimesAreUsed() {
        val custom = LaterSettings(eveningMinutes = 20 * 60 + 30, morningMinutes = 5 * 60 + 15)
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 5, 20, 30)),
            LaterLogic.dueAt(LaterSlot.EVENING, saturdayNoon, custom, zone),
        )
        assertEquals(
            millis(LocalDateTime.of(2026, 12, 6, 5, 15)),
            LaterLogic.dueAt(LaterSlot.TOMORROW, saturdayNoon, custom, zone),
        )
    }

    @Test fun groupsSeparateDueTodayAndUpcoming() {
        val now = millis(saturdayNoon)
        val items = listOf(
            item("late", due = now - 10), item("older", due = now - 20), item("tonight", due = millis(saturdayNoon.withHour(18))),
            item("next", due = now + 2 * day), item("some"), item("done", due = now - 5, done = now),
        )
        val groups = LaterLogic.groups(items, now, zone)
        assertEquals(listOf("older", "late"), groups.due.map { it.id })
        assertEquals(listOf("tonight"), groups.today.map { it.id })
        assertEquals(listOf("next"), groups.upcoming.map { it.id })
        assertEquals(listOf("some"), LaterLogic.someday(items).map { it.id })
        assertEquals(listOf("done"), LaterLogic.done(items).map { it.id })
    }

    @Test fun scheduledListsDueAndUpcomingWithoutSomedayAndDone() {
        val items = listOf(item("next", due = 300), item("some"), item("done", due = 1, done = 2), item("due", due = 100), item("soon", due = 200))
        assertEquals(listOf("due", "soon", "next"), LaterLogic.scheduled(items).map { it.id })
    }

    @Test fun thirdPostponeLeadsToQuestionAndDecisionResets() {
        var data = LaterData(listOf(item("a", due = 1L)))
        repeat(3) {
            assertFalse(LaterLogic.needsDecision(data.items[0]))
            data = LaterLogic.postpone(data, "a", 100L + it, now = 50L)
        }
        assertTrue(LaterLogic.needsDecision(data.items[0]))
        data = LaterLogic.postpone(data, "a", null, now = 60L)
        assertEquals(0, data.items[0].postponed)
        assertEquals(60L, data.items[0].somedaySince)
        assertNull(data.items[0].dueAt)
    }

    @Test fun somedayIsAskedAfterThirtyDaysButNeverRemoved() {
        val old = item("a", created = 0L)
        assertFalse(LaterLogic.isStaleSomeday(old, 30 * day - 1))
        assertTrue(LaterLogic.isStaleSomeday(old, 30 * day))
        assertEquals(1, LaterLogic.purge(LaterData(listOf(old)), 400 * day).items.size)
        val kept = LaterLogic.keepSomeday(LaterData(listOf(old)), "a", 30 * day)
        assertFalse(LaterLogic.isStaleSomeday(kept.items[0], 31 * day))
    }

    @Test fun doneIsPurgedAfterThirtyDaysAndCanBeReopened() {
        val data = LaterData(listOf(item("a", due = 1L, done = 0L), item("b", due = 1L, done = 10 * day)))
        assertEquals(listOf("b"), LaterLogic.purge(data, 30 * day).items.map { it.id })
        val reopened = LaterLogic.reopen(data, "a", 5L)
        assertTrue(LaterLogic.isDue(reopened.items[0], 5L))
    }

    @Test fun limitCountsOnlyOpenItems() {
        val open = List(LaterLogic.MAX_ITEMS) { item("o$it") }
        assertFalse(LaterLogic.canAdd(open))
        assertEquals(LaterLogic.MAX_ITEMS, LaterLogic.add(LaterData(open), item("x")).items.size)
        assertTrue(LaterLogic.canAdd(open.drop(1) + item("d", done = 1L)))
    }

    @Test fun sharedPageBecomesLink() {
        val a = LaterLogic.parseShared("Spuren lesen", "https://beispiel.de/spuren")!!
        assertEquals(LaterKind.LINK, a.kind)
        assertEquals("Spuren lesen", a.title)
        assertEquals("https://beispiel.de/spuren", a.content)
        val b = LaterLogic.parseShared(null, "Schau mal: https://beispiel.de/a.")!!
        assertEquals(LaterKind.LINK, b.kind)
        assertEquals("https://beispiel.de/a", b.content)
        val c = LaterLogic.parseShared(null, "https://www.beispiel.de/x?y=1")!!
        assertEquals("www.beispiel.de", c.title)
    }

    @Test fun longTextWithAddressStaysText() {
        val text = "Anfrage Stellplatz\n" + "Wir kommen mit zwei Hunden. ".repeat(10) + "https://beispiel.de"
        val result = LaterLogic.parseShared(null, text)!!
        assertEquals(LaterKind.TEXT, result.kind)
        assertEquals("Anfrage Stellplatz", result.title)
        assertTrue(result.content.contains("https://beispiel.de"))
    }

    @Test fun emptyAndForeignSchemes() {
        assertNull(LaterLogic.parseShared(null, "  "))
        assertNull(LaterLogic.parseShared(null, null))
        assertEquals(LaterKind.TEXT, LaterLogic.parseShared(null, "javascript:alert(1)")!!.kind)
        assertEquals(LaterKind.TEXT, LaterLogic.parseShared(null, "file:///data/x")!!.kind)
    }

    @Test fun onlyForeignContentSourcesAreAccepted() {
        val own = "io.github.tux4us.miriquidilauncher"
        assertTrue(LaterLogic.isAcceptableSource("content", "com.android.providers.media", own))
        assertFalse(LaterLogic.isAcceptableSource("file", null, own))
        assertFalse(LaterLogic.isAcceptableSource("content", "$own.later", own))
        assertFalse(LaterLogic.isAcceptableSource("content", "0@$own.later", own))
        assertFalse(LaterLogic.isAcceptableSource("content", own, own))
    }

    @Test fun mimeTypesAndFileNames() {
        assertEquals(LaterKind.PDF, LaterLogic.kindOfMime("application/pdf"))
        assertEquals(LaterKind.IMAGE, LaterLogic.kindOfMime("IMAGE/JPEG"))
        assertNull(LaterLogic.kindOfMime("text/html"))
        assertNull(LaterLogic.kindOfMime(null))
        assertEquals("img", LaterLogic.extensionOf("image/x-unknown"))
        assertTrue(LaterLogic.isSafeFileName("abc-1.jpg"))
        assertFalse(LaterLogic.isSafeFileName("../x.jpg"))
        assertFalse(LaterLogic.isSafeFileName("x.sh"))
    }

    private val full = LaterData(
        items = listOf(
            LaterItem("l", LaterKind.LINK, "Link \"x\"", "https://beispiel.de", "Notiz", createdAt = 1, dueAt = 2, postponed = 2),
            LaterItem("t", LaterKind.TEXT, "Text", "Zeile 1\nZeile 2\\", createdAt = 3, somedaySince = 4),
            LaterItem("p", LaterKind.PDF, "Datei", fileName = "p.pdf", createdAt = 5, doneAt = 6),
        ),
        settings = LaterSettings(1200, 360),
    )

    @Test fun codecRoundTrip() = assertEquals(full, LaterCodec.decode(LaterCodec.encode(full)))

    @Test fun codecDropsInvalidEntries() {
        val text = """{"evening": 5000, "items": [
            {"id": "../a", "kind": "TEXT", "title": "t", "content": "c"},
            {"id": "b", "kind": "LINK", "title": "t", "content": "javascript:1"},
            {"id": "c", "kind": "PDF", "title": "t", "file": "../../x.pdf"},
            {"id": "d", "kind": "NOPE", "title": "t"},
            {"id": "e", "kind": "TEXT", "title": "t", "content": "c"},
            {"id": "e", "kind": "TEXT", "title": "doppelt", "content": "c"}
        ]}"""
        val data = LaterCodec.decode(text)!!
        assertEquals(listOf("e"), data.items.map { it.id })
        assertEquals(LaterSettings.DEFAULT_EVENING, data.settings.eveningMinutes)
        assertNull(LaterCodec.decode("kein json"))
    }

    @Test fun backupOmitsFilesAndRestoreKeepsThem() {
        assertEquals(listOf("l", "t"), LaterCodec.forBackup(full).items.map { it.id })
        val restored = LaterCodec.restore(full, LaterData(listOf(item("neu"))))
        assertEquals(listOf("neu", "p"), restored.items.map { it.id })
    }
}
