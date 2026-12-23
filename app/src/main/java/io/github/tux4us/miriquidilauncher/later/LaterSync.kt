// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import io.github.tux4us.miriquidilauncher.feed.MiniXml
import io.github.tux4us.miriquidilauncher.feed.XmlException
import io.github.tux4us.miriquidilauncher.weather.MiniJson
import io.github.tux4us.miriquidilauncher.weather.asArray
import io.github.tux4us.miriquidilauncher.weather.asDouble
import io.github.tux4us.miriquidilauncher.weather.asObject
import io.github.tux4us.miriquidilauncher.weather.asString
import java.io.IOException
import java.net.URLDecoder
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

// Abgleich der Scope „Später“ mit einem Ordner der eigenen Nextcloud (WebDAV).
//
// Aufbau auf dem Server, unterhalb von `MiriquidiLauncher/Later/`:
//   items/<id>.json        ein Eintrag (Format wie `LaterCodec.encodeItem`)
//   files/<id>.<endung>    Bild oder PDF-Datei des Eintrags (unveränderlich)
//   deleted/<id>_<ms>.del  Löschvermerk (leere Datei); <ms> ist der Zeitpunkt des Löschens
//
// Regeln: Ein Eintrag wird nie gelöscht, weil er „fehlt“, sondern nur wegen eines Löschvermerks. Ein unvollständiger oder
// leerer Serverstand löscht daher lokal nichts. Bei Änderungen auf beiden Seiten gewinnt die neuere; liegen beide weniger
// als zwei Minuten auseinander, bleiben beide Fassungen erhalten.

/** Ein Eintrag aus der Antwort auf PROPFIND (Datei, keine Ordner). */
data class DavEntry(val name: String, val etag: String, val size: Long)

/** Inhalt der drei Serverordner. */
data class RemoteListing(
    /** Kennung zum ETag der Eintragsdatei. */
    val items: Map<String, String> = emptyMap(),
    /** Dateiname zur Größe in Byte. */
    val files: Map<String, Long> = emptyMap(),
    /** Kennung zum Zeitpunkt des Löschens (der neueste Vermerk). */
    val tombstones: Map<String, Long> = emptyMap(),
)

/** Stand eines Eintrags beim letzten gemeinsamen Abgleich. */
data class SyncKnown(val etag: String, val updatedAt: Long)

data class LaterSyncState(
    val enabled: Boolean = false,
    val lastSync: Long = 0L,
    val known: Map<String, SyncKnown> = emptyMap(),
)

/** Schritt des Abgleichs; die Ausführung übernimmt [LaterSyncEngine]. */
sealed interface LaterSyncAction {
    /** Lokalen Eintrag zum Server schreiben; [clearTombstoneAt] entfernt einen älteren Löschvermerk. */
    data class Upload(val id: String, val clearTombstoneAt: Long? = null) : LaterSyncAction

    /** Eintrag vom Server holen (neu oder dort geändert). */
    data class Download(val id: String) : LaterSyncAction

    /** Beide Seiten geändert: Serverstand laden und nach [LaterSync.resolve] entscheiden. */
    data class Resolve(val id: String) : LaterSyncAction

    /** Lokal entfernen (auf einem anderen Gerät gelöscht). */
    data class DeleteLocal(val id: String) : LaterSyncAction

    /** Auf dem Server entfernen (hier gelöscht); [putTombstone] schreibt zusätzlich den Löschvermerk. */
    data class DeleteRemote(val id: String, val at: Long, val putTombstone: Boolean) : LaterSyncAction

    /** Abgelaufenen Löschvermerk vom Server entfernen. */
    data class DropRemoteTombstone(val id: String, val at: Long) : LaterSyncAction
}

enum class Resolution { SAME, LOCAL, REMOTE, BOTH }

/** Reine Regeln des Abgleichs, ohne Netzwerk und Dateien. */
object LaterSync {
    /** Liegen die Änderungszeiten beider Seiten weniger weit auseinander, bleiben beide Fassungen erhalten. */
    const val CONFLICT_WINDOW_MS = 2 * 60 * 1000L

    /** Größere Dateien werden nicht abgeglichen. */
    const val MAX_FILE_BYTES = 10L * 1024 * 1024

    private const val DAY_MILLIS = 24L * 60 * 60 * 1000
    private val ID = Regex("[A-Za-z0-9-]{1,64}")
    private val TOMBSTONE = Regex("([A-Za-z0-9-]{1,64})_(\\d{1,15})\\.del")

    // --- Namen ---

    fun itemFileName(id: String): String = "$id.json"

    fun tombstoneFileName(id: String, at: Long): String = "${id}_$at.del"

    // --- Antwort auf PROPFIND ---

    /**
     * Liest die Antwort auf PROPFIND (Tiefe 1). Ordner und der abgefragte Ordner selbst werden ausgelassen.
     * Unlesbare Antworten ergeben eine leere Liste.
     */
    fun parseListing(xml: String): List<DavEntry> {
        val root = try {
            MiniXml.parse(xml)
        } catch (e: XmlException) {
            return emptyList()
        }
        return root.childrenLocal("response").mapNotNull { response ->
            val href = response.childLocal("href")?.text?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            if (href.endsWith("/")) return@mapNotNull null
            val prop = response.childrenLocal("propstat")
                .firstOrNull { it.childLocal("status")?.text?.contains(" 200") == true }
                ?.childLocal("prop") ?: return@mapNotNull null
            if (prop.childLocal("resourcetype")?.childLocal("collection") != null) return@mapNotNull null
            val name = decodeSegment(href.substringAfterLast('/')) ?: return@mapNotNull null
            if (name.isEmpty()) return@mapNotNull null
            val etag = prop.childLocal("getetag")?.text.orEmpty().removePrefix("W/").trim('"')
            val size = prop.childLocal("getcontentlength")?.text?.toLongOrNull() ?: 0L
            DavEntry(name, etag, size)
        }
    }

    private fun decodeSegment(raw: String): String? = try {
        // „+“ ist in Pfaden ein Pluszeichen, kein Leerzeichen.
        URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
    } catch (e: IllegalArgumentException) {
        null
    }

    /** Ordnet die Dateien der drei Ordner; Namen, die nicht zum Schema passen, werden ignoriert. */
    fun listing(items: List<DavEntry>, files: List<DavEntry>, tombstones: List<DavEntry>): RemoteListing {
        val itemMap = HashMap<String, String>()
        items.forEach { e ->
            val id = e.name.removeSuffix(".json").takeIf { e.name.endsWith(".json") && ID.matches(it) } ?: return@forEach
            itemMap[id] = e.etag
        }
        val fileMap = HashMap<String, Long>()
        files.forEach { e -> if (LaterLogic.isSafeFileName(e.name)) fileMap[e.name] = e.size }
        val tombMap = HashMap<String, Long>()
        tombstones.forEach { e ->
            val m = TOMBSTONE.matchEntire(e.name) ?: return@forEach
            val at = m.groupValues[2].toLongOrNull() ?: return@forEach
            val id = m.groupValues[1]
            tombMap[id] = maxOf(at, tombMap[id] ?: 0L)
        }
        return RemoteListing(itemMap, fileMap, tombMap)
    }

    // --- Planung ---

    /**
     * Plant den Abgleich. [known] ist der Stand des letzten Abgleichs, [remote] der aktuelle Serverstand.
     * Die Schritte sind nach Kennung sortiert.
     */
    fun plan(local: LaterData, known: Map<String, SyncKnown>, remote: RemoteListing, now: Long): List<LaterSyncAction> {
        val actions = ArrayList<LaterSyncAction>()
        val expired = remote.tombstones.filter { now - it.value >= LaterLogic.TOMBSTONE_DAYS * DAY_MILLIS }
        expired.forEach { (id, at) -> actions += LaterSyncAction.DropRemoteTombstone(id, at) }
        val remoteTombs = remote.tombstones - expired.keys
        val items = local.items.associateBy { it.id }
        val localTombs = local.deleted.filter { it.id !in items }.associate { it.id to it.at }

        val ids = (items.keys + localTombs.keys + remote.items.keys + remoteTombs.keys).sorted()
        for (id in ids) {
            val li = items[id]
            val lt = localTombs[id]
            val ri = remote.items[id]
            val rt = remoteTombs[id]
            val k = known[id]
            if (li != null) {
                val stamp = LaterLogic.stamp(li)
                when {
                    rt != null ->
                        actions += if (rt >= stamp) LaterSyncAction.DeleteLocal(id) else LaterSyncAction.Upload(id, clearTombstoneAt = rt)
                    ri == null -> actions += LaterSyncAction.Upload(id)
                    else -> {
                        val remoteChanged = k == null || k.etag != ri
                        val localChanged = k == null || k.updatedAt != stamp
                        when {
                            remoteChanged && localChanged -> actions += LaterSyncAction.Resolve(id)
                            remoteChanged -> actions += LaterSyncAction.Download(id)
                            localChanged -> actions += LaterSyncAction.Upload(id)
                        }
                    }
                }
            } else if (lt != null) {
                if (ri != null || rt == null) actions += LaterSyncAction.DeleteRemote(id, lt, putTombstone = rt == null)
            } else if (rt == null && ri != null) {
                actions += LaterSyncAction.Download(id)
            }
        }
        return actions
    }

    /** Entscheidung, wenn beide Seiten einen Eintrag geändert haben. */
    fun resolve(local: LaterItem, remote: LaterItem): Resolution {
        if (local.copy(updatedAt = 0L) == remote.copy(updatedAt = 0L)) return Resolution.SAME
        val l = LaterLogic.stamp(local)
        val r = LaterLogic.stamp(remote)
        return when {
            kotlin.math.abs(l - r) < CONFLICT_WINDOW_MS -> Resolution.BOTH
            l > r -> Resolution.LOCAL
            else -> Resolution.REMOTE
        }
    }

    /** Ob die Datei [fileName] zum Eintrag [id] gehört (Name = Kennung + Endung). */
    fun fileBelongsTo(id: String, fileName: String): Boolean = fileName.substringBeforeLast('.') == id
}

/** Zustand des Abgleichs im Speicher (JSON). Unlesbare Daten ergeben den Anfangszustand (aus, nichts bekannt). */
object LaterSyncCodec {
    private val ID = Regex("[A-Za-z0-9-]{1,64}")

    fun encode(state: LaterSyncState): String {
        val sb = StringBuilder("{\"on\": ${state.enabled}, \"last\": ${state.lastSync}, \"known\": [")
        state.known.entries.sortedBy { it.key }.forEachIndexed { index, (id, k) ->
            if (index > 0) sb.append(", ")
            sb.append("{\"id\": \"").append(id).append("\", \"etag\": ").append(jsonString(k.etag)).append(", \"u\": ").append(k.updatedAt).append('}')
        }
        return sb.append("]}").toString()
    }

    fun decode(text: String?): LaterSyncState {
        val root = try {
            text?.let { MiniJson.parse(it).asObject() }
        } catch (e: MiniJson.JsonException) {
            null
        } ?: return LaterSyncState()
        val known = HashMap<String, SyncKnown>()
        root["known"].asArray().orEmpty().forEach { entry ->
            val o = entry.asObject() ?: return@forEach
            val id = o["id"].asString()?.takeIf { ID.matches(it) } ?: return@forEach
            known[id] = SyncKnown(o["etag"].asString().orEmpty(), o["u"].asDouble()?.toLong() ?: 0L)
        }
        return LaterSyncState(
            enabled = root["on"] as? Boolean ?: false,
            lastSync = root["last"].asDouble()?.toLong()?.takeIf { it >= 0 } ?: 0L,
            known = known,
        )
    }

    private fun jsonString(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c < ' ' -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
        }
        return sb.append('"').toString()
    }
}

// --- Ausführung ---

/** Zugriff auf den Serverordner. Fehler des Servers werden als [IOException] gemeldet. */
interface LaterSyncRemote {
    /** Liest die drei Ordner; fehlende Ordner werden angelegt und gelten als leer. */
    suspend fun list(): RemoteListing

    /** Aktuelle ETags der Eintragsdateien. */
    suspend fun itemEtags(): Map<String, String>

    suspend fun getItem(id: String): String
    suspend fun putItem(id: String, json: String)
    suspend fun deleteItem(id: String)
    suspend fun getFile(name: String): ByteArray
    suspend fun putFile(name: String, bytes: ByteArray)
    suspend fun deleteFile(name: String)
    suspend fun putTombstone(id: String, at: Long)
    suspend fun deleteTombstone(id: String, at: Long)
}

/** Zugriff auf die lokalen Daten. */
interface LaterSyncLocal {
    suspend fun data(): LaterData
    suspend fun update(change: (LaterData) -> LaterData)

    /** Größe der lokalen Datei; `null`, wenn sie fehlt. */
    suspend fun fileSize(name: String): Long?
    suspend fun readFile(name: String): ByteArray?
    suspend fun writeFile(name: String, bytes: ByteArray): Boolean
}

data class LaterSyncResult(
    val uploaded: Int = 0,
    val downloaded: Int = 0,
    val deletedLocal: Int = 0,
    val deletedRemote: Int = 0,
    /** Einträge, bei denen beide Fassungen erhalten blieben. */
    val conflicts: Int = 0,
    /** Einträge mit Dateien über [LaterSync.MAX_FILE_BYTES] oder bei vollem „Später“. */
    val skipped: Int = 0,
    val failed: Int = 0,
) {
    val changed: Boolean get() = uploaded + downloaded + deletedLocal + deletedRemote + conflicts > 0
}

/** Führt die geplanten Schritte aus und führt den Stand des letzten Abgleichs nach. */
class LaterSyncEngine(
    private val local: LaterSyncLocal,
    private val remote: LaterSyncRemote,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    /**
     * Gleicht ab und liefert den neuen Zustand. Einzelne fehlgeschlagene Schritte werden gezählt und beim nächsten Mal
     * wiederholt; nach [MAX_FAILURES] Fehlern wird der Lauf mit dem letzten Fehler beendet.
     */
    suspend fun run(state: LaterSyncState, now: Long): Pair<LaterSyncState, LaterSyncResult> {
        val snapshot = local.data()
        val listing = remote.list()
        val actions = LaterSync.plan(snapshot, state.known, listing, now)
        val known = HashMap(state.known)
        val touched = HashSet<String>()
        var result = LaterSyncResult()
        var failures = 0
        for (action in actions) {
            try {
                result = execute(action, snapshot, listing, known, touched, now, result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                result = result.copy(failed = result.failed + 1)
                if (++failures >= MAX_FAILURES) throw e
            }
        }
        if (touched.isNotEmpty()) {
            val etags = try {
                remote.itemEtags()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                emptyMap()
            }
            val current = local.data().items.associateBy { it.id }
            touched.forEach { id ->
                val item = current[id] ?: return@forEach
                // Ohne ETag gilt der Eintrag beim nächsten Mal als „auf dem Server geändert“ und wird erneut geprüft.
                known[id] = SyncKnown(etags[id].orEmpty(), LaterLogic.stamp(item))
            }
        }
        val alive = local.data().items.mapTo(HashSet()) { it.id }
        known.keys.retainAll(alive)
        return LaterSyncState(state.enabled, now, known) to result
    }

    private suspend fun execute(
        action: LaterSyncAction,
        snapshot: LaterData,
        listing: RemoteListing,
        known: MutableMap<String, SyncKnown>,
        touched: MutableSet<String>,
        now: Long,
        result: LaterSyncResult,
    ): LaterSyncResult {
        val before = snapshot.items.associateBy { it.id }
        return when (action) {
            is LaterSyncAction.Upload -> {
                val item = local.data().items.firstOrNull { it.id == action.id } ?: return result
                if (!upload(item, listing)) return result.copy(skipped = result.skipped + 1)
                action.clearTombstoneAt?.let { remote.deleteTombstone(action.id, it) }
                touched += action.id
                result.copy(uploaded = result.uploaded + 1)
            }
            is LaterSyncAction.Download -> {
                val remoteItem = fetch(action.id) ?: return result.copy(failed = result.failed + 1)
                when (store(remoteItem, listing, before[action.id]?.let(LaterLogic::stamp))) {
                    Stored.DONE -> {
                        known[action.id] = SyncKnown(listing.items[action.id].orEmpty(), LaterLogic.stamp(remoteItem))
                        result.copy(downloaded = result.downloaded + 1)
                    }
                    Stored.SKIPPED -> result.copy(skipped = result.skipped + 1)
                    Stored.CHANGED_MEANWHILE -> result
                }
            }
            is LaterSyncAction.Resolve -> {
                val remoteItem = fetch(action.id) ?: return result.copy(failed = result.failed + 1)
                val localItem = local.data().items.firstOrNull { it.id == action.id } ?: return result
                when (LaterSync.resolve(localItem, remoteItem)) {
                    Resolution.SAME -> {
                        known[action.id] = SyncKnown(listing.items[action.id].orEmpty(), LaterLogic.stamp(localItem))
                        result
                    }
                    Resolution.LOCAL -> {
                        if (!upload(localItem, listing)) return result.copy(skipped = result.skipped + 1)
                        touched += action.id
                        result.copy(uploaded = result.uploaded + 1)
                    }
                    Resolution.REMOTE -> when (store(remoteItem, listing, LaterLogic.stamp(localItem))) {
                        Stored.DONE -> {
                            known[action.id] = SyncKnown(listing.items[action.id].orEmpty(), LaterLogic.stamp(remoteItem))
                            result.copy(downloaded = result.downloaded + 1)
                        }
                        Stored.SKIPPED -> result.copy(skipped = result.skipped + 1)
                        Stored.CHANGED_MEANWHILE -> result
                    }
                    Resolution.BOTH -> keepBoth(localItem, remoteItem, listing, touched, now, result)
                }
            }
            is LaterSyncAction.DeleteLocal -> {
                val expected = before[action.id]?.let(LaterLogic::stamp)
                var removed = false
                local.update { cur ->
                    val item = cur.items.firstOrNull { it.id == action.id }
                    if (item == null || LaterLogic.stamp(item) != expected) {
                        cur
                    } else {
                        removed = true
                        cur.copy(items = cur.items.filter { it.id != action.id })
                    }
                }
                known.remove(action.id)
                if (removed) result.copy(deletedLocal = result.deletedLocal + 1) else result
            }
            is LaterSyncAction.DeleteRemote -> {
                if (action.id in listing.items) remote.deleteItem(action.id)
                listing.files.keys.filter { LaterSync.fileBelongsTo(action.id, it) }.forEach { remote.deleteFile(it) }
                if (action.putTombstone) remote.putTombstone(action.id, action.at)
                known.remove(action.id)
                result.copy(deletedRemote = result.deletedRemote + 1)
            }
            is LaterSyncAction.DropRemoteTombstone -> {
                remote.deleteTombstone(action.id, action.at)
                result
            }
        }
    }

    /** Lädt Datei und Eintrag hoch. `false`, wenn die Datei zu groß ist oder lokal fehlt (der Eintrag bleibt dann nur lokal). */
    private suspend fun upload(item: LaterItem, listing: RemoteListing): Boolean {
        val name = item.fileName
        if (name != null) {
            val size = local.fileSize(name) ?: return false
            if (size > LaterSync.MAX_FILE_BYTES) return false
            if (listing.files[name] != size) {
                val bytes = local.readFile(name) ?: return false
                remote.putFile(name, bytes)
            }
        }
        remote.putItem(item.id, LaterCodec.encodeItem(item))
        return true
    }

    /** Liest den Eintrag vom Server; `null`, wenn er unlesbar ist oder nicht zur Kennung passt. */
    private suspend fun fetch(id: String): LaterItem? {
        val item = LaterCodec.decodeItem(remote.getItem(id)) ?: return null
        if (item.id != id) return null
        if (item.fileName != null && !LaterSync.fileBelongsTo(id, item.fileName)) return null
        return item
    }

    private enum class Stored { DONE, SKIPPED, CHANGED_MEANWHILE }

    /**
     * Übernimmt [item] lokal samt Datei. Wurde der lokale Eintrag seit dem Start des Abgleichs geändert
     * (Stand ungleich [expectedStamp]), bleibt er unverändert und kommt beim nächsten Abgleich an die Reihe.
     */
    private suspend fun store(item: LaterItem, listing: RemoteListing, expectedStamp: Long?): Stored {
        val name = item.fileName
        if (name != null) {
            val remoteSize = listing.files[name] ?: throw IOException("Datei $name fehlt auf dem Server")
            if (remoteSize > LaterSync.MAX_FILE_BYTES) return Stored.SKIPPED
            if (local.fileSize(name) != remoteSize) {
                val bytes = remote.getFile(name)
                if (bytes.size > LaterSync.MAX_FILE_BYTES || !local.writeFile(name, bytes)) throw IOException("Datei $name nicht gespeichert")
            }
        }
        var outcome = Stored.DONE
        local.update { cur ->
            val existing = cur.items.firstOrNull { it.id == item.id }
            when {
                existing != null && LaterLogic.stamp(existing) != expectedStamp -> {
                    outcome = Stored.CHANGED_MEANWHILE
                    cur
                }
                existing == null && !LaterLogic.canAdd(cur.items) -> {
                    outcome = Stored.SKIPPED
                    cur
                }
                else -> cur.copy(
                    items = cur.items.filter { it.id != item.id } + item,
                    deleted = cur.deleted.filter { it.id != item.id },
                )
            }
        }
        return outcome
    }

    /** Beide Fassungen behalten: Die Serverfassung wird ein neuer lokaler Eintrag, die lokale kommt auf den Server. */
    private suspend fun keepBoth(
        localItem: LaterItem,
        remoteItem: LaterItem,
        listing: RemoteListing,
        touched: MutableSet<String>,
        now: Long,
        result: LaterSyncResult,
    ): LaterSyncResult {
        val id = newId()
        val oldName = remoteItem.fileName
        var newName: String? = null
        if (oldName != null) {
            val remoteSize = listing.files[oldName] ?: throw IOException("Datei $oldName fehlt auf dem Server")
            if (remoteSize > LaterSync.MAX_FILE_BYTES) return result.copy(skipped = result.skipped + 1)
            newName = "$id.${oldName.substringAfterLast('.')}"
            val bytes = remote.getFile(oldName)
            if (bytes.size > LaterSync.MAX_FILE_BYTES || !local.writeFile(newName, bytes)) throw IOException("Datei nicht gespeichert")
        }
        val copy = remoteItem.copy(
            id = id,
            title = (remoteItem.title + SUFFIX).take(LaterLogic.MAX_TITLE),
            fileName = newName,
            updatedAt = now,
        )
        var added = false
        local.update { cur ->
            if (LaterLogic.canAdd(cur.items)) {
                added = true
                cur.copy(items = cur.items + copy)
            } else {
                cur
            }
        }
        if (!upload(localItem, listing)) return result.copy(skipped = result.skipped + 1)
        touched += localItem.id
        return result.copy(uploaded = result.uploaded + 1, conflicts = result.conflicts + if (added) 1 else 0)
    }

    companion object {
        const val MAX_FAILURES = 5
        const val SUFFIX = " (Konflikt)"
    }
}

/** Ergebnis eines Abgleichs für die Anzeige. */
sealed interface LaterSyncOutcome {
    data class Done(val result: LaterSyncResult) : LaterSyncOutcome

    /** Weder bei Notizen noch im FeedReader ist ein Nextcloud-Zugang gespeichert. */
    data object NoAccount : LaterSyncOutcome

    /** Anmeldung abgelehnt (401, 403). */
    data object Auth : LaterSyncOutcome

    /** Server nicht erreichbar oder Verbindung abgebrochen. */
    data object Network : LaterSyncOutcome

    /** Der Server hat mit einem Fehler geantwortet. */
    data class Server(val code: Int) : LaterSyncOutcome

    /** Das Gerät kann die WebDAV-Methoden (PROPFIND, MKCOL) nicht senden. */
    data object Unsupported : LaterSyncOutcome
}
