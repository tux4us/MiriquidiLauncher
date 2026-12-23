// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaterSyncTest {
    private val day = 24L * 60 * 60 * 1000

    private fun item(id: String, stamp: Long = 1000L, title: String = "Titel $id", done: Long? = null) =
        LaterItem(id, LaterKind.TEXT, title, "Inhalt", createdAt = 1, updatedAt = stamp, doneAt = done)

    private fun file(id: String, stamp: Long = 1000L) =
        LaterItem(id, LaterKind.PDF, "Datei $id", fileName = "$id.pdf", createdAt = 1, updatedAt = stamp)

    // --- Planung ---

    private fun plan(
        local: List<LaterItem> = emptyList(),
        deleted: List<LaterTombstone> = emptyList(),
        known: Map<String, SyncKnown> = emptyMap(),
        remote: RemoteListing = RemoteListing(),
        now: Long = 10_000L,
    ) = LaterSync.plan(LaterData(local, deleted = deleted), known, remote, now)

    @Test fun newLocalItemIsUploaded() =
        assertEquals(listOf(LaterSyncAction.Upload("a")), plan(local = listOf(item("a"))))

    @Test fun newRemoteItemIsDownloaded() =
        assertEquals(listOf(LaterSyncAction.Download("a")), plan(remote = RemoteListing(items = mapOf("a" to "e1"))))

    @Test fun unchangedBothSidesDoesNothing() =
        assertEquals(
            emptyList<LaterSyncAction>(),
            plan(listOf(item("a", 1000)), known = mapOf("a" to SyncKnown("e1", 1000)), remote = RemoteListing(items = mapOf("a" to "e1"))),
        )

    @Test fun onlyRemoteChangedDownloads() =
        assertEquals(
            listOf(LaterSyncAction.Download("a")),
            plan(listOf(item("a", 1000)), known = mapOf("a" to SyncKnown("e1", 1000)), remote = RemoteListing(items = mapOf("a" to "e2"))),
        )

    @Test fun onlyLocalChangedUploads() =
        assertEquals(
            listOf(LaterSyncAction.Upload("a")),
            plan(listOf(item("a", 2000)), known = mapOf("a" to SyncKnown("e1", 1000)), remote = RemoteListing(items = mapOf("a" to "e1"))),
        )

    @Test fun bothChangedResolves() =
        assertEquals(
            listOf(LaterSyncAction.Resolve("a")),
            plan(listOf(item("a", 2000)), known = mapOf("a" to SyncKnown("e1", 1000)), remote = RemoteListing(items = mapOf("a" to "e2"))),
        )

    @Test fun missingOnServerNeverDeletesLocally() {
        // Server leer oder unvollständig (Ordner gewechselt, Fehler): lokal bleibt alles, es wird neu hochgeladen.
        val local = (1..10).map { item("i$it") }
        val known = local.associate { it.id to SyncKnown("e", 1000) }
        val actions = plan(local, known = known, remote = RemoteListing())
        assertTrue(actions.all { it is LaterSyncAction.Upload })
        assertEquals(10, actions.size)
    }

    @Test fun missingLocallyWithoutTombstoneIsRestored() =
        assertEquals(
            listOf(LaterSyncAction.Download("a")),
            plan(known = mapOf("a" to SyncKnown("e1", 1000)), remote = RemoteListing(items = mapOf("a" to "e1"))),
        )

    @Test fun localDeletionIsPassedToServer() {
        val actions = plan(deleted = listOf(LaterTombstone("a", 500)), remote = RemoteListing(items = mapOf("a" to "e1")))
        assertEquals(listOf(LaterSyncAction.DeleteRemote("a", 500, putTombstone = true)), actions)
    }

    @Test fun localDeletionWithTombstoneAlreadyOnServerOnlyRemovesFiles() {
        val actions = plan(
            deleted = listOf(LaterTombstone("a", 500)),
            remote = RemoteListing(items = mapOf("a" to "e1"), tombstones = mapOf("a" to 500L)),
        )
        assertEquals(listOf(LaterSyncAction.DeleteRemote("a", 500, putTombstone = false)), actions)
        assertEquals(emptyList<LaterSyncAction>(), plan(deleted = listOf(LaterTombstone("a", 500)), remote = RemoteListing(tombstones = mapOf("a" to 500L))))
    }

    @Test fun remoteTombstoneDeletesUnchangedLocalItem() =
        assertEquals(
            listOf(LaterSyncAction.DeleteLocal("a")),
            plan(listOf(item("a", 100)), remote = RemoteListing(tombstones = mapOf("a" to 5000L))),
        )

    @Test fun editAfterRemoteDeletionWins() =
        assertEquals(
            listOf(LaterSyncAction.Upload("a", clearTombstoneAt = 5000)),
            plan(listOf(item("a", 6000)), remote = RemoteListing(tombstones = mapOf("a" to 5000L)), now = 7000),
        )

    @Test fun remoteTombstoneWithoutLocalItemDoesNothing() =
        assertEquals(emptyList<LaterSyncAction>(), plan(remote = RemoteListing(items = emptyMap(), tombstones = mapOf("a" to 5000L))))

    @Test fun expiredRemoteTombstoneIsDroppedAndIgnored() {
        val old = 10_000L - LaterLogic.TOMBSTONE_DAYS * day
        assertEquals(
            listOf(LaterSyncAction.DropRemoteTombstone("a", old), LaterSyncAction.Upload("a")),
            plan(listOf(item("a", 0)), remote = RemoteListing(tombstones = mapOf("a" to old)), now = 10_000L),
        )
    }

    @Test fun legacyItemUsesCreationTimeAsStamp() {
        val legacy = item("a", stamp = 0L).copy(createdAt = 700)
        assertEquals(700L, LaterLogic.stamp(legacy))
    }

    // --- Entscheidung ---

    @Test fun identicalContentIsSame() =
        assertEquals(Resolution.SAME, LaterSync.resolve(item("a", 100), item("a", 999_999)))

    @Test fun newerSideWinsOutsideWindow() {
        val gap = LaterSync.CONFLICT_WINDOW_MS + 1
        assertEquals(Resolution.LOCAL, LaterSync.resolve(item("a", 10 * gap, title = "x"), item("a", 5 * gap, title = "y")))
        assertEquals(Resolution.REMOTE, LaterSync.resolve(item("a", 5 * gap, title = "x"), item("a", 10 * gap, title = "y")))
    }

    @Test fun closeChangesKeepBoth() =
        assertEquals(Resolution.BOTH, LaterSync.resolve(item("a", 100_000, title = "x"), item("a", 100_000 + 60_000, title = "y")))

    // --- Namen und Antwort des Servers ---

    @Test fun tombstoneNamesRoundTrip() {
        val l = LaterSync.listing(
            emptyList(), emptyList(),
            listOf(DavEntry(LaterSync.tombstoneFileName("a-1", 123), "", 0), DavEntry(LaterSync.tombstoneFileName("a-1", 456), "", 0), DavEntry("müll.txt", "", 0)),
        )
        assertEquals(mapOf("a-1" to 456L), l.tombstones)
    }

    @Test fun listingIgnoresForeignNames() {
        val l = LaterSync.listing(
            listOf(DavEntry("a.json", "e1", 10), DavEntry("../x.json", "e", 1), DavEntry("b.txt", "e", 1)),
            listOf(DavEntry("a.pdf", "", 99), DavEntry("evil.exe", "", 1)),
            emptyList(),
        )
        assertEquals(mapOf("a" to "e1"), l.items)
        assertEquals(mapOf("a.pdf" to 99L), l.files)
    }

    private val multistatus = """<?xml version="1.0"?>
<d:multistatus xmlns:d="DAV:" xmlns:s="http://sabredav.org/ns" xmlns:oc="http://owncloud.org/ns">
 <d:response><d:href>/remote.php/dav/files/anna/MiriquidiLauncher/Later/items/</d:href>
  <d:propstat><d:prop><d:getetag>&quot;aaa&quot;</d:getetag><d:resourcetype><d:collection/></d:resourcetype></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
 <d:response><d:href>/remote.php/dav/files/anna/MiriquidiLauncher/Later/items/abc-1.json</d:href>
  <d:propstat><d:prop><d:getcontentlength>120</d:getcontentlength><d:getetag>&quot;e1&quot;</d:getetag><d:resourcetype/></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat>
  <d:propstat><d:prop><d:foo/></d:prop><d:status>HTTP/1.1 404 Not Found</d:status></d:propstat></d:response>
 <d:response><d:href>/remote.php/dav/files/anna/MiriquidiLauncher/Later/items/a%2Bb%20c.json</d:href>
  <d:propstat><d:prop><d:getcontentlength>5</d:getcontentlength><d:getetag>W/&quot;e2&quot;</d:getetag><d:resourcetype/></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
</d:multistatus>"""

    @Test fun parsesPropfindAnswer() {
        val entries = LaterSync.parseListing(multistatus)
        assertEquals(listOf(DavEntry("abc-1.json", "e1", 120), DavEntry("a+b c.json", "e2", 5)), entries)
    }

    @Test fun unreadableAnswerGivesEmptyList() {
        assertEquals(emptyList<DavEntry>(), LaterSync.parseListing("<html>nicht gefunden"))
        assertEquals(emptyList<DavEntry>(), LaterSync.parseListing(""))
    }

    @Test fun stateCodecRoundTrip() {
        val state = LaterSyncState(true, 12345, mapOf("a-1" to SyncKnown("e\"1", 7), "b" to SyncKnown("", 0)))
        assertEquals(state, LaterSyncCodec.decode(LaterSyncCodec.encode(state)))
        assertEquals(LaterSyncState(), LaterSyncCodec.decode("kaputt"))
        assertEquals(LaterSyncState(), LaterSyncCodec.decode(null))
    }

    // --- Daten ---

    @Test fun itemCodecKeepsUpdatedAt() {
        val i = item("a", 4242).copy(note = "n", dueAt = 5)
        assertEquals(i, LaterCodec.decodeItem(LaterCodec.encodeItem(i)))
        assertNull(LaterCodec.decodeItem("[]"))
        assertNull(LaterCodec.decodeItem("""{"id":"../x","kind":"TEXT","title":"t","content":"c"}"""))
    }

    @Test fun legacyJsonWithoutUpdatedUsesCreated() {
        val text = """{"evening": 1080, "morning": 420, "items": [{"id": "a", "kind": "TEXT", "title": "t", "content": "c", "created": 77}]}"""
        assertEquals(77L, LaterCodec.decode(text)!!.items[0].updatedAt)
    }

    @Test fun tombstonesSurviveCodecAndIgnoreAliveIds() {
        val data = LaterData(listOf(item("a")), deleted = listOf(LaterTombstone("b", 9), LaterTombstone("a", 8)))
        val decoded = LaterCodec.decode(LaterCodec.encode(data))!!
        assertEquals(listOf(LaterTombstone("b", 9)), decoded.deleted)
    }

    @Test fun removeAndPurgeLeaveTombstones() {
        val data = LaterData(listOf(item("a"), item("b", done = 1)))
        val removed = LaterLogic.remove(data, "a", now = 50)
        assertEquals(listOf(LaterTombstone("a", 50)), removed.deleted)
        assertEquals(removed, LaterLogic.remove(removed, "a", now = 99))
        val purged = LaterLogic.purge(data, 40 * day)
        assertEquals(listOf("a"), purged.items.map { it.id })
        assertEquals(listOf(LaterTombstone("b", 40 * day)), purged.deleted)
        assertTrue(LaterLogic.purge(purged, 40 * day + 100 * day).deleted.isEmpty())
    }

    @Test fun changesSetUpdatedAt() {
        val data = LaterData(listOf(item("a", 1)))
        assertEquals(555L, LaterLogic.markDone(data, "a", 555).items[0].updatedAt)
        assertEquals(556L, LaterLogic.postpone(data, "a", 9, 556).items[0].updatedAt)
        assertEquals(557L, LaterLogic.reopen(data, "a", 557).items[0].updatedAt)
    }

    @Test fun backupDropsTombstonesAndRestoreKeepsLocalOnes() {
        val current = LaterData(listOf(file("f")), deleted = listOf(LaterTombstone("x", 1)))
        assertTrue(LaterCodec.forBackup(current).deleted.isEmpty())
        val restored = LaterCodec.restore(current, LaterData(listOf(item("t"))))
        assertEquals(listOf(LaterTombstone("x", 1)), restored.deleted)
    }

    // --- Ablauf mit Attrappen ---

    private class FakeRemote : LaterSyncRemote {
        val items = HashMap<String, String>()
        val etags = HashMap<String, String>()
        val files = HashMap<String, ByteArray>()
        val tombs = HashSet<Pair<String, Long>>()
        var counter = 0
        var failPut: String? = null
        val log = ArrayList<String>()

        override suspend fun list() = RemoteListing(
            items = items.keys.associateWith { etags[it].orEmpty() },
            files = files.mapValues { it.value.size.toLong() },
            tombstones = tombs.groupBy({ it.first }, { it.second }).mapValues { it.value.max() },
        )
        override suspend fun itemEtags(): Map<String, String> = items.keys.associateWith { etags[it].orEmpty() }
        override suspend fun getItem(id: String): String = items[id] ?: throw IOException("404")
        override suspend fun putItem(id: String, json: String) {
            if (failPut == id) throw IOException("kaputt")
            log += "putItem $id"
            items[id] = json
            etags[id] = "e${++counter}"
        }
        override suspend fun deleteItem(id: String) { log += "deleteItem $id"; items.remove(id); etags.remove(id) }
        override suspend fun getFile(name: String): ByteArray = files[name] ?: throw IOException("404")
        override suspend fun putFile(name: String, bytes: ByteArray) { log += "putFile $name"; files[name] = bytes }
        override suspend fun deleteFile(name: String) { log += "deleteFile $name"; files.remove(name) }
        override suspend fun putTombstone(id: String, at: Long) { log += "putTomb $id"; tombs += id to at }
        override suspend fun deleteTombstone(id: String, at: Long) { log += "delTomb $id"; tombs -= id to at }
    }

    private class FakeLocal(var data: LaterData = LaterData()) : LaterSyncLocal {
        val files = HashMap<String, ByteArray>()
        override suspend fun data() = data
        override suspend fun update(change: (LaterData) -> LaterData) { data = change(data) }
        override suspend fun fileSize(name: String) = files[name]?.size?.toLong()
        override suspend fun readFile(name: String) = files[name]
        override suspend fun writeFile(name: String, bytes: ByteArray): Boolean { files[name] = bytes; return true }
    }

    private fun sync(local: FakeLocal, remote: FakeRemote, state: LaterSyncState = LaterSyncState(true), now: Long = 10_000L) =
        runBlocking { LaterSyncEngine(local, remote, newId = { "neu-${remote.counter}" }).run(state, now) }

    @Test fun twoDevicesConverge() {
        val remote = FakeRemote()
        val a = FakeLocal(LaterData(listOf(item("a1"), item("a2"))))
        val b = FakeLocal(LaterData(listOf(item("b1"))))
        var sa = sync(a, remote).first
        var sb = sync(b, remote).first
        sa = sync(a, remote, sa).first
        assertEquals(setOf("a1", "a2", "b1"), a.data.items.map { it.id }.toSet())
        assertEquals(setOf("a1", "a2", "b1"), b.data.items.map { it.id }.toSet())
        // Nach dem Abgleich ist alles bekannt und ein weiterer Lauf ändert nichts.
        val (_, again) = sync(b, remote, sb)
        assertFalse(again.changed)
        assertEquals(3, sa.known.size)
    }

    @Test fun editPropagatesAndDeletionPropagates() {
        val remote = FakeRemote()
        val a = FakeLocal(LaterData(listOf(item("x", 1000))))
        val b = FakeLocal()
        var sa = sync(a, remote).first
        var sb = sync(b, remote).first
        // A erledigt den Eintrag, B bekommt die Änderung.
        a.data = LaterLogic.markDone(a.data, "x", 500_000)
        sa = sync(a, remote, sa, now = 600_000).first
        sb = sync(b, remote, sb, now = 700_000).first
        assertEquals(500_000L, b.data.items.single().doneAt)
        // B löscht, A bekommt das Löschen.
        b.data = LaterLogic.remove(b.data, "x", now = 800_000)
        sb = sync(b, remote, sb, now = 800_001).first
        assertTrue(remote.items.isEmpty())
        assertEquals(1, remote.tombs.size)
        sa = sync(a, remote, sa, now = 900_000).first
        assertTrue(a.data.items.isEmpty())
        // Nichts kommt zurück.
        sb = sync(b, remote, sb, now = 900_001).first
        sa = sync(a, remote, sa, now = 900_002).first
        assertTrue(a.data.items.isEmpty() && b.data.items.isEmpty() && remote.items.isEmpty())
    }

    @Test fun emptyServerDoesNotWipeLocalData() {
        val remote = FakeRemote()
        val a = FakeLocal(LaterData((1..6).map { item("i$it") }))
        val s = sync(a, remote).first
        remote.items.clear(); remote.etags.clear()
        val (_, r) = sync(a, remote, s)
        assertEquals(6, a.data.items.size)
        assertEquals(6, r.uploaded)
        assertEquals(6, remote.items.size)
    }

    @Test fun filesTravelWithTheirItem() {
        val remote = FakeRemote()
        val a = FakeLocal(LaterData(listOf(file("f1"))))
        a.files["f1.pdf"] = ByteArray(1234) { 7 }
        val b = FakeLocal()
        sync(a, remote)
        val (_, r) = sync(b, remote)
        assertEquals(1, r.downloaded)
        assertEquals(1234, b.files["f1.pdf"]!!.size)
        assertEquals("f1.pdf", b.data.items.single().fileName)
        // Löschen entfernt auch die Datei auf dem Server.
        a.data = LaterLogic.remove(a.data, "f1", now = 20_000)
        sync(a, remote, LaterSyncState(true, 0, mapOf("f1" to SyncKnown(remote.etags["f1"]!!, 1000))), now = 20_001)
        assertTrue(remote.files.isEmpty())
    }

    @Test fun oversizedFileIsSkipped() {
        val remote = FakeRemote()
        val a = FakeLocal(LaterData(listOf(file("big"), item("small"))))
        a.files["big.pdf"] = ByteArray((LaterSync.MAX_FILE_BYTES + 1).toInt())
        val (_, r) = sync(a, remote)
        assertEquals(1, r.skipped)
        assertEquals(setOf("small"), remote.items.keys)
    }

    @Test fun remoteItemWithForeignFileNameIsRejected() {
        val remote = FakeRemote()
        remote.items["x"] = LaterCodec.encodeItem(file("other").copy(id = "x"))
        remote.etags["x"] = "e1"
        remote.files["other.pdf"] = ByteArray(5)
        val local = FakeLocal()
        val (_, r) = sync(local, remote)
        assertTrue(local.data.items.isEmpty())
        assertEquals(1, r.failed)
    }

    @Test fun closeConflictKeepsBothVersions() {
        val remote = FakeRemote()
        val a = FakeLocal(LaterData(listOf(item("x", 100_000, title = "Alt"))))
        val b = FakeLocal()
        var sa = sync(a, remote).first
        var sb = sync(b, remote).first
        a.data = LaterData(listOf(item("x", 200_000, title = "Von A")))
        b.data = LaterData(listOf(item("x", 230_000, title = "Von B")))
        sa = sync(a, remote, sa, now = 300_000).first
        val (_, r) = sync(b, remote, sb, now = 300_100)
        assertEquals(1, r.conflicts)
        val titles = b.data.items.map { it.title }.toSet()
        assertTrue("Von B" in titles && "Von A (Konflikt)" in titles)
        // Die lokale Fassung von B liegt auf dem Server.
        assertEquals("Von B", LaterCodec.decodeItem(remote.items["x"]!!)!!.title)
    }

    @Test fun farApartConflictNewerWins() {
        val remote = FakeRemote()
        val a = FakeLocal(LaterData(listOf(item("x", 100_000, title = "Alt"))))
        val b = FakeLocal()
        val sa = sync(a, remote).first
        val sb = sync(b, remote).first
        a.data = LaterData(listOf(item("x", 1_000_000, title = "Neu von A")))
        b.data = LaterData(listOf(item("x", 500_000, title = "Älter von B")))
        sync(a, remote, sa, now = 1_100_000)
        sync(b, remote, sb, now = 1_100_100)
        assertEquals(listOf("Neu von A"), b.data.items.map { it.title })
    }

    @Test fun failedStepIsCountedAndRetried() {
        val remote = FakeRemote()
        remote.failPut = "bad"
        val a = FakeLocal(LaterData(listOf(item("bad"), item("good"))))
        val (state, r) = sync(a, remote)
        assertEquals(1, r.failed)
        assertEquals(1, r.uploaded)
        assertNotNull(remote.items["good"])
        assertFalse("bad" in state.known)
        remote.failPut = null
        val (_, r2) = sync(a, remote, state)
        assertEquals(1, r2.uploaded)
        assertNotNull(remote.items["bad"])
    }

    @Test fun repeatedFailuresAbort() {
        val remote = FakeRemote()
        remote.failPut = null
        val local = FakeLocal(LaterData((1..8).map { item("i$it") }))
        val broken = object : LaterSyncRemote by remote {
            override suspend fun putItem(id: String, json: String) = throw IOException("Netz weg")
        }
        var thrown = false
        try {
            runBlocking { LaterSyncEngine(local, broken).run(LaterSyncState(true), 1L) }
        } catch (e: IOException) {
            thrown = true
        }
        assertTrue(thrown)
    }

    @Test fun editedWhileSyncingIsNotOverwritten() {
        val remote = FakeRemote()
        remote.items["x"] = LaterCodec.encodeItem(item("x", 900_000, title = "Server"))
        remote.etags["x"] = "e9"
        val local = object : LaterSyncLocal {
            var data = LaterData(listOf(item("x", 100_000, title = "Lokal")))
            var calls = 0
            override suspend fun data(): LaterData {
                // Nach dem ersten Lesen (Momentaufnahme) ändert der Nutzer den Eintrag.
                if (++calls == 2) data = LaterData(listOf(item("x", 950_000, title = "Lokal neu")))
                return data
            }
            override suspend fun update(change: (LaterData) -> LaterData) { data = change(data) }
            override suspend fun fileSize(name: String): Long? = null
            override suspend fun readFile(name: String): ByteArray? = null
            override suspend fun writeFile(name: String, bytes: ByteArray) = true
        }
        val state = LaterSyncState(true, 0, mapOf("x" to SyncKnown("e1", 100_000)))
        // Server geändert (e9), lokal unverändert laut Momentaufnahme: Download wird geplant, aber nicht angewendet.
        runBlocking { LaterSyncEngine(local, remote).run(state, 1_000_000) }
        assertEquals("Lokal neu", local.data.items.single().title)
    }
}
