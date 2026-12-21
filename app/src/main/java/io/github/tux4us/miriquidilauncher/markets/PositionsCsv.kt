// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.markets

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** Grund, aus dem eine Zeile der CSV-Datei nicht übernommen werden kann. */
enum class CsvProblem {
    /** Weder ISIN noch WKN in der Zeile. */
    NoIdentifier,

    /** ISIN (Prüfziffer falsch) oder WKN nicht lesbar. */
    InvalidIdentifier,

    /** Anzahl fehlt, ist null, negativ oder nicht lesbar. */
    InvalidQuantity,

    /** Art der Zeile ist keine Aktie, kein ETF und kein Fonds (z. B. Anleihe, Zertifikat, Krypto, Rohstoff). */
    UnsupportedKind,
}

/** Fehler der ganzen Datei; es wurde keine Zeile gelesen. */
enum class CsvError { Unreadable, Empty, TooLarge, NoIdentifierColumn, NoQuantityColumn }

/**
 * Eine gelesene Zeile. [id] ist die Kennung für die Suche (bevorzugt die ISIN), [fallback] die WKN, falls beide
 * vorhanden sind. [lines] zählt die zusammengefassten Dateizeilen: Kommt dieselbe Kennung mehrfach vor (mehrere
 * Käufe oder Depots), werden die Anzahlen addiert.
 */
data class CsvRow(
    val line: Int,
    val name: String,
    val id: SecurityId?,
    val fallback: SecurityId?,
    val quantity: Double?,
    val problem: CsvProblem?,
    val lines: Int = 1,
)

data class CsvParse(val rows: List<CsvRow>, val error: CsvError? = null)

/** Verhalten bei einem Wert, der in „Eigene Werte“ bereits vorhanden ist. */
enum class CsvImportMode { Skip, Replace, Add }

/** Ergebnis, das beim Übernehmen eines aufgelösten Werts in den Bestand entsteht. */
enum class CsvApplyResult { Added, Replaced, Summed, SkippedExisting, Full }

/**
 * Liest Bestandslisten im CSV-Format (Export eines Depots) und übernimmt sie in „Eigene Werte“; reine Funktionen,
 * auf der JVM testbar.
 *
 * Erkannt werden Trenner (Semikolon, Komma, Tabulator), Zeichensatz (UTF-8 oder Windows-1252), Zahlen im deutschen
 * und englischen Format und die Spalten über ihre Überschrift: ISIN, WKN, Name, Anzahl (auch Stück, Menge, Bestand)
 * und optional Art. Zeilen mit einer anderen Art als Aktie, ETF oder Fonds werden nicht übernommen.
 */
object PositionsCsv {
    /** Größte gelesene Datei in Bytes. */
    const val MAX_BYTES = 512 * 1024

    /** Größte Zahl gelesener Datenzeilen; darüber wird abgeschnitten. */
    const val MAX_ROWS = 500

    private val ISIN_HEADERS = setOf("isin")
    private val WKN_HEADERS = setOf("wkn")
    private val NAME_HEADERS = listOf("name", "bezeichnung", "wertpapier", "wertpapiername", "titel", "security", "description")

    /** Reihenfolge = Vorrang: „Anzahl“ vor „Verfügbar“ o. Ä. */
    private val QUANTITY_HEADERS = listOf(
        "anzahl", "stueck", "stuecke", "stueckzahl", "menge", "bestand", "anteile", "quantity", "shares", "units",
    )
    private val KIND_HEADERS = listOf("art", "typ", "gattung", "wertpapierart", "assetklasse", "type", "assetclass")
    private val ALLOWED_KINDS = setOf(
        "aktie", "aktien", "stock", "stocks", "equity", "share", "etf", "etfs", "fonds", "fonds/etf", "fund", "funds", "indexfonds",
    )

    /** Dekodiert die Bytes als UTF-8 und, wenn das nicht gültig ist, als Windows-1252; ein Byte-Order-Mark entfällt. */
    fun decode(bytes: ByteArray): String {
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, charset("windows-1252"))
        }
        return text.removePrefix("\uFEFF")
    }

    /** Wahrscheinlichster Trenner nach der Kopfzeile; bei Gleichstand Semikolon. */
    fun detectDelimiter(header: String): Char {
        var inQuotes = false
        val counts = mutableMapOf(';' to 0, ',' to 0, '\t' to 0)
        for (c in header) {
            if (c == '"') inQuotes = !inQuotes
            if (!inQuotes && c in counts) counts[c] = counts.getValue(c) + 1
        }
        val best = counts.maxByOrNull { it.value } ?: return ';'
        if (best.value == 0) return ';'
        return if (counts.getValue(';') == best.value) ';' else best.key
    }

    /** Zerlegt [text] in Datensätze und Felder; Anführungszeichen schützen Trenner und Zeilenumbrüche. */
    fun records(text: String, delimiter: Char): List<List<String>> {
        val result = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endField() {
            row.add(field.toString())
            field.setLength(0)
        }
        fun endRow() {
            endField()
            if (row.size > 1 || row[0].isNotBlank()) result.add(row)
            row = ArrayList()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                    field.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                !inQuotes && c == delimiter -> endField()
                !inQuotes && c == '\r' -> {
                    if (i + 1 < text.length && text[i + 1] == '\n') i++
                    endRow()
                }
                !inQuotes && c == '\n' -> endRow()
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return result
    }

    /** Überschrift vergleichbar machen: Kleinbuchstaben, Umlaute aufgelöst, nur Buchstaben und Ziffern. */
    internal fun normalizeHeader(text: String): String = buildString {
        for (c in text.trim().lowercase()) {
            when (c) {
                'ä' -> append("ae")
                'ö' -> append("oe")
                'ü' -> append("ue")
                'ß' -> append("ss")
                '/' -> append('/')
                else -> if (c in 'a'..'z' || c in '0'..'9') append(c)
            }
        }
    }

    /**
     * Liest eine Anzahl. Bei [germanStyle] ist das Komma der Dezimaltrenner und der Punkt der Tausendertrenner
     * („5.000“ = 5000, „19,888“ = 19,888), sonst umgekehrt. Steht nur ein Trenner mit anderer Gruppierung („0.5“),
     * gilt er als Dezimaltrenner. Sind beide Trenner vorhanden, ist der letzte der Dezimaltrenner. Nicht positive,
     * zu große oder unlesbare Werte ergeben `null`.
     */
    fun parseQuantity(raw: String, germanStyle: Boolean): Double? {
        val s = raw.filterNot { it == ' ' || it == '\u00A0' || it == '\u202F' || it == '\'' }
        if (s.isEmpty() || s.any { !it.isDigit() && it != '.' && it != ',' } || s.none { it.isDigit() }) return null
        val lastDot = s.lastIndexOf('.')
        val lastComma = s.lastIndexOf(',')
        val normalized: String? = when {
            lastDot < 0 && lastComma < 0 -> s
            lastDot >= 0 && lastComma >= 0 -> {
                val decimal = if (lastDot > lastComma) '.' else ','
                val thousands = if (decimal == '.') ',' else '.'
                val head = s.substring(0, s.lastIndexOf(decimal))
                val tail = s.substring(s.lastIndexOf(decimal) + 1)
                if (decimal in head || !grouped(head, thousands) || tail.isEmpty()) null
                else head.replace(thousands.toString(), "") + "." + tail
            }
            else -> {
                val sep = if (lastDot >= 0) '.' else ','
                val count = s.count { it == sep }
                val thousandsStyle = if (germanStyle) '.' else ','
                when {
                    count > 1 -> if (grouped(s, sep)) s.replace(sep.toString(), "") else null
                    sep == thousandsStyle && grouped(s, sep) -> s.replace(sep.toString(), "")
                    else -> s.replace(sep, '.')
                }
            }
        }
        val value = normalized?.toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() && it > 0.0 && it <= HoldingsLogic.MAX_AMOUNT }
    }

    /** `true`, wenn [text] eine Ganzzahl mit Tausendergruppen zu je drei Ziffern oder ohne Gruppen ist. */
    private fun grouped(text: String, separator: Char): Boolean {
        if (text.isEmpty()) return false
        if (separator !in text) return text.all { it.isDigit() }
        val groups = text.split(separator)
        return groups.first().length in 1..3 && groups.first().all { it.isDigit() } &&
            groups.drop(1).all { it.length == 3 && it.all { c -> c.isDigit() } }
    }

    /** Liest den Text einer CSV-Datei; Datenzeilen darüber hinaus ([MAX_ROWS]) entfallen. */
    fun parse(text: String): CsvParse {
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return CsvParse(emptyList(), CsvError.Empty)
        val delimiter = detectDelimiter(firstLine)
        val germanStyle = delimiter != ','
        val records = records(text, delimiter)
        if (records.size < 2) return CsvParse(emptyList(), CsvError.Empty)
        val header = records[0].map { normalizeHeader(it) }
        fun column(names: Collection<String>): Int = header.indexOfFirst { it in names }
        fun firstColumn(names: List<String>): Int = names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } } ?: -1
        val isinCol = column(ISIN_HEADERS)
        val wknCol = column(WKN_HEADERS)
        if (isinCol < 0 && wknCol < 0) return CsvParse(emptyList(), CsvError.NoIdentifierColumn)
        val quantityCol = firstColumn(QUANTITY_HEADERS)
        if (quantityCol < 0) return CsvParse(emptyList(), CsvError.NoQuantityColumn)
        val nameCol = firstColumn(NAME_HEADERS)
        val kindCol = firstColumn(KIND_HEADERS)

        val rows = ArrayList<CsvRow>()
        for ((index, record) in records.withIndex().drop(1).take(MAX_ROWS)) {
            fun cell(col: Int): String = if (col in record.indices) record[col].trim() else ""
            val isinText = cell(isinCol.takeIf { it >= 0 } ?: -1)
            val wknText = cell(wknCol.takeIf { it >= 0 } ?: -1)
            val isin = SecurityIds.parse(isinText)?.takeIf { it.kind == SecurityIdKind.Isin }
            val wkn = SecurityIds.parse(wknText)?.takeIf { it.kind == SecurityIdKind.Wkn }
            val id = isin ?: wkn
            val fallback = if (isin != null) wkn else null
            val kind = cell(kindCol.takeIf { it >= 0 } ?: -1)
            val quantity = parseQuantity(cell(quantityCol), germanStyle)
            val name = cell(nameCol.takeIf { it >= 0 } ?: -1).take(80)
            val problem = when {
                kindCol >= 0 && kind.isNotEmpty() && normalizeHeader(kind) !in ALLOWED_KINDS -> CsvProblem.UnsupportedKind
                id == null && isinText.isEmpty() && wknText.isEmpty() -> CsvProblem.NoIdentifier
                id == null -> CsvProblem.InvalidIdentifier
                quantity == null -> CsvProblem.InvalidQuantity
                else -> null
            }
            rows += CsvRow(index + 1, name.ifEmpty { id?.value.orEmpty() }, id, fallback, quantity, problem)
        }
        return CsvParse(mergeDuplicates(rows))
    }

    /** Fasst Zeilen mit derselben Kennung zusammen (Anzahlen addiert); die erste Zeile bleibt an ihrer Stelle. */
    internal fun mergeDuplicates(rows: List<CsvRow>): List<CsvRow> {
        val result = ArrayList<CsvRow>()
        val seen = HashMap<String, Int>()
        for (row in rows) {
            val id = row.id
            if (row.problem != null || id == null) {
                result += row
                continue
            }
            val at = seen[id.value]
            if (at == null) {
                seen[id.value] = result.size
                result += row
            } else {
                val first = result[at]
                val sum = ((first.quantity ?: 0.0) + (row.quantity ?: 0.0)).coerceAtMost(HoldingsLogic.MAX_AMOUNT)
                result[at] = first.copy(quantity = sum, lines = first.lines + row.lines)
            }
        }
        return result
    }

    /** Kennungen, unter denen ein Eintrag mit [ident] bereits gespeichert sein kann (ISIN, WKN, daraus gebildete ISIN). */
    private fun identKeys(ident: String?, wkn: String? = null): Set<String> {
        val keys = HashSet<String>()
        for (value in listOf(ident, wkn)) {
            val text = value?.trim()?.uppercase()?.replace(" ", "").orEmpty()
            if (text.isEmpty()) continue
            keys += text
            if (text.length == 6) SecurityIds.germanIsinFromWkn(text)?.let { keys += it }
        }
        return keys
    }

    /**
     * Der Eintrag in [positions], der zu [row] gehört, soweit er sich an der gespeicherten Kennung erkennen lässt
     * (nur Aktien). So ist ohne Abruf bekannt, dass ein Wert schon vorhanden ist.
     */
    fun existing(row: CsvRow, positions: List<Position>): Position? {
        val keys = identKeys(row.id?.value, row.fallback?.value)
        if (keys.isEmpty()) return null
        return positions.firstOrNull { p ->
            p.kind == PositionKind.Stock && p.ident.isNotBlank() && identKeys(p.ident).any { it in keys }
        }
    }

    /**
     * Nimmt den aufgelösten Eintrag [position] nach [mode] in den Bestand auf: Ist er schon vorhanden (gleiches Symbol),
     * bleibt er unverändert, wird in der Menge ersetzt oder in der Menge erhöht; sonst wird er angehängt, solange die
     * Obergrenze nicht erreicht ist.
     */
    fun apply(positions: List<Position>, position: Position, mode: CsvImportMode): Pair<List<Position>, CsvApplyResult> {
        val exists = positions.any { it.symbol == position.symbol && it.kind == position.kind }
        if (!exists) {
            val added = PositionsLogic.add(positions, position) ?: return positions to CsvApplyResult.Full
            return added to CsvApplyResult.Added
        }
        return when (mode) {
            CsvImportMode.Skip -> positions to CsvApplyResult.SkippedExisting
            CsvImportMode.Replace ->
                PositionsLogic.setQuantity(positions, position.kind, position.symbol, position.quantity) to CsvApplyResult.Replaced
            CsvImportMode.Add ->
                (PositionsLogic.add(positions, position) ?: positions) to CsvApplyResult.Summed
        }
    }

    /** Der Treffer, der für eine Zeile übernommen wird: der erste der Suche (Reihenfolge von Yahoo Finance). */
    fun pickHit(hits: List<SecurityHit>): SecurityHit? = hits.firstOrNull()
}
