// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import io.github.tux4us.miriquidilauncher.weather.MiniJson
import io.github.tux4us.miriquidilauncher.weather.asArray
import io.github.tux4us.miriquidilauncher.weather.asDouble
import io.github.tux4us.miriquidilauncher.weather.asObject
import io.github.tux4us.miriquidilauncher.weather.asString

/** JSON-Form der Daten, für den Speicher und das Backup. Beim Lesen wird jeder Eintrag geprüft. */
object LaterCodec {

    fun encode(data: LaterData): String {
        val sb = StringBuilder("{\"evening\": ${data.settings.eveningMinutes}, \"morning\": ${data.settings.morningMinutes}, \"items\": [")
        data.items.forEachIndexed { index, i ->
            if (index > 0) sb.append(", ")
            appendItem(sb, i)
        }
        sb.append("], \"deleted\": [")
        data.deleted.forEachIndexed { index, t ->
            if (index > 0) sb.append(", ")
            sb.append("{\"id\": ").append(str(t.id)).append(", \"at\": ").append(t.at).append('}')
        }
        return sb.append("]}").toString()
    }

    /** Ein einzelner Eintrag als JSON-Objekt, so wie er als Datei auf dem Server liegt. */
    fun encodeItem(item: LaterItem): String = StringBuilder().also { appendItem(it, item) }.toString()

    /** Gegenstück zu [encodeItem]; `null`, wenn der Text kein gültiger Eintrag ist. */
    fun decodeItem(text: String): LaterItem? {
        val root = try {
            MiniJson.parse(text).asObject()
        } catch (e: MiniJson.JsonException) {
            null
        } ?: return null
        return item(root)
    }

    private fun appendItem(sb: StringBuilder, i: LaterItem) {
        run {
            sb.append("{\"id\": ").append(str(i.id))
            sb.append(", \"kind\": ").append(str(i.kind.name))
            sb.append(", \"title\": ").append(str(i.title))
            if (i.content.isNotEmpty()) sb.append(", \"content\": ").append(str(i.content))
            if (i.note.isNotEmpty()) sb.append(", \"note\": ").append(str(i.note))
            i.fileName?.let { sb.append(", \"file\": ").append(str(it)) }
            sb.append(", \"created\": ").append(i.createdAt)
            i.dueAt?.let { sb.append(", \"due\": ").append(it) }
            i.doneAt?.let { sb.append(", \"done\": ").append(it) }
            if (i.postponed > 0) sb.append(", \"postponed\": ").append(i.postponed)
            i.somedaySince?.let { sb.append(", \"someday\": ").append(it) }
            sb.append(", \"updated\": ").append(i.updatedAt)
            sb.append('}')
        }
    }

    /** `null`, wenn der Text kein lesbares Objekt ist. */
    fun decode(text: String): LaterData? {
        val root = try {
            MiniJson.parse(text).asObject()
        } catch (e: MiniJson.JsonException) {
            null
        } ?: return null
        return fromMap(root)
    }

    fun fromMap(root: Map<String, Any?>): LaterData {
        fun minutes(key: String, fallback: Int) =
            root[key].asDouble()?.toInt()?.takeIf { it in 0 until 24 * 60 } ?: fallback
        val ids = HashSet<String>()
        val items = root["items"].asArray().orEmpty().mapNotNull { entry ->
            entry.asObject()?.let(::item)?.takeIf { ids.add(it.id) }
        }.take(LaterLogic.MAX_ITEMS * 10)
        val alive = items.mapTo(HashSet()) { it.id }
        val tombstones = HashMap<String, Long>()
        root["deleted"].asArray().orEmpty().forEach { entry ->
            val o = entry.asObject() ?: return@forEach
            val id = o["id"].asString()?.takeIf { ID.matches(it) && it !in alive } ?: return@forEach
            val at = o["at"].asDouble()?.toLong()?.takeIf { it >= 0 } ?: return@forEach
            tombstones[id] = maxOf(at, tombstones[id] ?: 0L)
        }
        return LaterData(
            items = items,
            deleted = tombstones.map { LaterTombstone(it.key, it.value) }.sortedByDescending { it.at }.take(LaterLogic.MAX_TOMBSTONES),
            settings = LaterSettings(
                eveningMinutes = minutes("evening", LaterSettings.DEFAULT_EVENING),
                morningMinutes = minutes("morning", LaterSettings.DEFAULT_MORNING),
            ),
        )
    }

    private val ID = Regex("[A-Za-z0-9-]{1,64}")

    private fun item(o: Map<String, Any?>): LaterItem? {
        val id = o["id"].asString()?.takeIf { ID.matches(it) } ?: return null
        val kind = LaterKind.entries.firstOrNull { it.name == o["kind"].asString() } ?: return null
        val isFile = kind == LaterKind.IMAGE || kind == LaterKind.PDF
        val content = if (isFile) "" else LaterLogic.cleanText(o["content"].asString())
        if (kind == LaterKind.LINK && !LaterLogic.isWebUrl(content)) return null
        if (kind == LaterKind.TEXT && content.isEmpty()) return null
        val file = o["file"].asString()?.takeIf { isFile && LaterLogic.isSafeFileName(it) }
        if (isFile && file == null) return null
        val title = LaterLogic.cleanLine(o["title"].asString()).ifEmpty { return null }
        fun time(key: String) = o[key].asDouble()?.toLong()?.takeIf { it >= 0 }
        return LaterItem(
            id = id,
            kind = kind,
            title = title,
            content = content,
            note = LaterLogic.cleanLine(o["note"].asString(), LaterLogic.MAX_NOTE),
            fileName = file,
            createdAt = time("created") ?: 0L,
            dueAt = time("due"),
            doneAt = time("done"),
            postponed = (o["postponed"].asDouble()?.toInt() ?: 0).coerceIn(0, LaterLogic.POSTPONE_LIMIT),
            somedaySince = time("someday"),
            updatedAt = time("updated") ?: (time("created") ?: 0L),
        )
    }

    /** Backup: ohne Bilder und PDF-Dateien. */
    fun forBackup(data: LaterData): LaterData = data.copy(items = data.items.filter { it.fileName == null }, deleted = emptyList())

    /** Eingespieltes Backup: Texte und Links werden ersetzt, Einträge mit Datei auf diesem Gerät bleiben erhalten. */
    fun restore(current: LaterData, imported: LaterData): LaterData {
        val local = current.items.filter { it.fileName != null }
        val localIds = local.map { it.id }.toSet()
        return LaterData(
            items = forBackup(imported).items.filter { it.id !in localIds } + local,
            settings = imported.settings,
            deleted = current.deleted,
        )
    }

    private fun str(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
        }
        return sb.append('"').toString()
    }
}
