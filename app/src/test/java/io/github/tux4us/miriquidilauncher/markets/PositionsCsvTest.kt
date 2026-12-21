// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.markets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PositionsCsvTest {
    /** Aufbau eines deutschen Depot-Exports (Semikolon, Dezimalkomma, Punkt als Tausendertrenner); Mengen frei erfunden. */
    private val depot = """
        Name;ISIN;WKN;Art;Anzahl;Verfügbar;Kaufkurs;Kaufwert;Kurs;Kurszeit;Kursdatum;Wert;Erfolg [%];Erfolg [EUR];Notiz
        ENBRIDGE INC.;CA29250N1050;885427;AKTIE;25;25;43,218;1.080,45;45,095;21:42:28;21.12.2026;1.127,38;4,34;46,92;
        STANDARD URANIUM LTD.;CA85422Q8487;A40ADZ;AKTIE;5.000;5.000;0,09421;471,05;0,0122;15:31:27;21.12.2026;61,00;-87,05;-410,05;
        UNILEVER PLC LS -,035;GB00BVZK7T90;A41NM1;AKTIE;19,888;19,888;52,80118665;1.050,11;59,93;21:42:33;21.12.2026;1.191,89;13,50;141,78;
        Vanguard FTSE All-World UCITS ETF (USD) Accumulating;IE00BK5BQT80;A2PKXG;ETF;20;20;169,62;3.392,40;170,12;21:42:38;21.12.2026;3.402,40;0,29;10,00;
        BITCOIN;;;KRYPTO;0,5;0,5;;;;;;;;;
    """.trimIndent().replace("\n", "\r\n")

    @Test
    fun readsGermanDepotExport() {
        val result = PositionsCsv.parse(depot)
        assertNull(result.error)
        assertEquals(5, result.rows.size)
        val enbridge = result.rows[0]
        assertEquals("ENBRIDGE INC.", enbridge.name)
        assertEquals(SecurityId(SecurityIdKind.Isin, "CA29250N1050"), enbridge.id)
        assertEquals(SecurityId(SecurityIdKind.Wkn, "885427"), enbridge.fallback)
        assertEquals(25.0, enbridge.quantity!!, 0.0)
        assertNull(enbridge.problem)
        // „5.000“ ist im deutschen Format fünftausend, „19,888“ knapp zwanzig.
        assertEquals(5000.0, result.rows[1].quantity!!, 0.0)
        assertEquals(19.888, result.rows[2].quantity!!, 1e-9)
        assertEquals(20.0, result.rows[3].quantity!!, 0.0)
        assertEquals("Vanguard FTSE All-World UCITS ETF (USD) Accumulating", result.rows[3].name)
    }

    @Test
    fun skipsRowsOfOtherKinds() {
        val bitcoin = PositionsCsv.parse(depot).rows[4]
        assertEquals(CsvProblem.UnsupportedKind, bitcoin.problem)
    }

    @Test
    fun usesWknWhenIsinIsMissingOrInvalid() {
        val text = "Name;ISIN;WKN;Anzahl\nA;;885427;3\nB;CA29250N1051;A40ADZ;2\n"
        val rows = PositionsCsv.parse(text).rows
        assertEquals(SecurityId(SecurityIdKind.Wkn, "885427"), rows[0].id)
        assertNull(rows[0].fallback)
        assertEquals(SecurityId(SecurityIdKind.Wkn, "A40ADZ"), rows[1].id)
        assertNull(rows[1].problem)
    }

    @Test
    fun reportsRowProblems() {
        val text = "ISIN;WKN;Anzahl\n;;5\nXX1234;;5\nCA29250N1050;885427;0\nCA29250N1050;885427;abc\nCA29250N1050;885427;-3\n"
        val problems = PositionsCsv.parse(text).rows.map { it.problem }
        assertEquals(
            listOf(
                CsvProblem.NoIdentifier,
                CsvProblem.InvalidIdentifier,
                CsvProblem.InvalidQuantity,
                CsvProblem.InvalidQuantity,
                CsvProblem.InvalidQuantity,
            ),
            problems,
        )
    }

    @Test
    fun mergesRowsWithTheSameIdentifier() {
        val text = "ISIN;Stück\nCA29250N1050;10\nIE00BK5BQT80;1\nCA29250N1050;15,5\n"
        val rows = PositionsCsv.parse(text).rows
        assertEquals(2, rows.size)
        assertEquals(25.5, rows[0].quantity!!, 1e-9)
        assertEquals(2, rows[0].lines)
        assertEquals(1, rows[1].lines)
    }

    @Test
    fun fileErrors() {
        assertEquals(CsvError.Empty, PositionsCsv.parse("").error)
        assertEquals(CsvError.Empty, PositionsCsv.parse("ISIN;Anzahl\n").error)
        assertEquals(CsvError.NoIdentifierColumn, PositionsCsv.parse("Name;Anzahl\nA;1\n").error)
        assertEquals(CsvError.NoQuantityColumn, PositionsCsv.parse("ISIN;Name\nCA29250N1050;A\n").error)
    }

    @Test
    fun commaSeparatedFileUsesEnglishNumbers() {
        val text = "Name,ISIN,Quantity\n\"Enbridge, Inc.\",CA29250N1050,\"1,500.5\"\nX,IE00BK5BQT80,2.5\nY,GB00BVZK7T90,\"1,500\"\n"
        val result = PositionsCsv.parse(text)
        assertEquals(',', PositionsCsv.detectDelimiter("Name,ISIN,Quantity"))
        assertEquals("Enbridge, Inc.", result.rows[0].name)
        assertEquals(1500.5, result.rows[0].quantity!!, 1e-9)
        assertEquals(2.5, result.rows[1].quantity!!, 1e-9)
        assertEquals(1500.0, result.rows[2].quantity!!, 1e-9)
    }

    @Test
    fun quantitiesInGermanStyle() {
        fun q(s: String) = PositionsCsv.parseQuantity(s, germanStyle = true)
        assertEquals(5000.0, q("5.000")!!, 0.0)
        assertEquals(1234567.0, q("1.234.567")!!, 0.0)
        assertEquals(1080.45, q("1.080,45")!!, 1e-9)
        assertEquals(19.888, q("19,888")!!, 1e-9)
        assertEquals(0.09421, q("0,09421")!!, 1e-12)
        assertEquals(0.5, q("0.5")!!, 1e-12)
        assertEquals(12.25, q("12.25")!!, 1e-12)
        assertEquals(1000.0, q("1 000")!!, 0.0)
        for (bad in listOf("", " ", "abc", "-5", "0", "0,0", "1.2.3", "1,2,3", "5€", "1e5", ",", ".", "99999999999", "1.080,4,5")) {
            assertNull(bad, q(bad))
        }
    }

    @Test
    fun quantitiesInEnglishStyle() {
        fun q(s: String) = PositionsCsv.parseQuantity(s, germanStyle = false)
        assertEquals(1500.0, q("1,500")!!, 0.0)
        assertEquals(1500.5, q("1,500.5")!!, 1e-9)
        assertEquals(1.5, q("1.5")!!, 1e-12)
        assertEquals(1.5, q("1,5")!!, 1e-12)
        assertEquals(1.5, q("1.500")!!, 1e-12)
    }

    @Test
    fun decodesUtf8WithBomAndWindows1252() {
        val utf8 = "\uFEFFName;Verfügbar".toByteArray(Charsets.UTF_8)
        assertEquals("Name;Verfügbar", PositionsCsv.decode(utf8))
        val cp1252 = "Name;Verfügbar".toByteArray(charset("windows-1252"))
        assertEquals("Name;Verfügbar", PositionsCsv.decode(cp1252))
    }

    @Test
    fun recordsHandleQuotesAndLineBreaks() {
        val text = "a;\"b;c\";d\r\n\"x\"\"y\";\"line1\nline2\";z\n\n"
        val records = PositionsCsv.records(text, ';')
        assertEquals(listOf(listOf("a", "b;c", "d"), listOf("x\"y", "line1\nline2", "z")), records)
    }

    @Test
    fun detectsDelimiter() {
        assertEquals(';', PositionsCsv.detectDelimiter("Name;ISIN;WKN"))
        assertEquals(',', PositionsCsv.detectDelimiter("Name,ISIN,WKN"))
        assertEquals('\t', PositionsCsv.detectDelimiter("Name\tISIN\tWKN"))
        assertEquals(';', PositionsCsv.detectDelimiter("Name"))
        assertEquals(',', PositionsCsv.detectDelimiter("\"Name; x\",ISIN"))
    }

    @Test
    fun headerAliases() {
        val text = "Bezeichnung;ISIN;Stückzahl;Gattung\nA;CA29250N1050;3;Aktie\nB;IE00BK5BQT80;4;Anleihe\nC;GB00BVZK7T90;1;Fonds\n"
        val rows = PositionsCsv.parse(text).rows
        assertEquals(3.0, rows[0].quantity!!, 0.0)
        assertEquals("A", rows[0].name)
        assertEquals(CsvProblem.UnsupportedKind, rows[1].problem)
        assertNull(rows[2].problem)
    }

    @Test
    fun limitsTheNumberOfRows() {
        val text = buildString {
            append("ISIN;Anzahl\n")
            repeat(PositionsCsv.MAX_ROWS + 20) { append("CA29250N1050;1\n") }
        }
        // Alle Zeilen haben dieselbe Kennung und werden zu einer zusammengefasst; gezählt werden nur die gelesenen.
        val row = PositionsCsv.parse(text).rows.single()
        assertEquals(PositionsCsv.MAX_ROWS, row.lines)
    }

    private val enbridge = Position("ENB.TO", "Enbridge", "CA29250N1050", 10.0)
    private val unilever = Position("ULVR.L", "Unilever", "A41NM1", 5.0)
    private val bitcoin = Position("bitcoin", "Bitcoin", "", 1.0, PositionKind.Crypto)

    @Test
    fun findsExistingPositionByIdentifier() {
        val rows = PositionsCsv.parse(depot).rows
        val positions = listOf(enbridge, unilever, bitcoin)
        assertEquals(enbridge, PositionsCsv.existing(rows[0], positions))
        // Gespeichert ist die WKN, die Datei enthält ISIN und WKN.
        assertEquals(unilever, PositionsCsv.existing(rows[2], positions))
        assertNull(PositionsCsv.existing(rows[1], positions))
        assertNull(PositionsCsv.existing(rows[0], listOf(bitcoin)))
    }

    @Test
    fun findsExistingPositionStoredAsGermanIsin() {
        val row = PositionsCsv.parse("WKN;Anzahl\n${"519000"};1\n").rows.single()
        val germanIsin = SecurityIds.germanIsinFromWkn("519000")!!
        assertNotNull(PositionsCsv.existing(row, listOf(Position("BAS.DE", "BASF", germanIsin, 3.0))))
    }

    @Test
    fun appliesModesToExistingAndNewPositions() {
        val incoming = Position("ENB.TO", "Enbridge Inc.", "CA29250N1050", 4.0)
        val list = listOf(enbridge)

        val (skip, skipResult) = PositionsCsv.apply(list, incoming, CsvImportMode.Skip)
        assertEquals(CsvApplyResult.SkippedExisting, skipResult)
        assertEquals(10.0, skip.single().quantity, 0.0)

        val (replace, replaceResult) = PositionsCsv.apply(list, incoming, CsvImportMode.Replace)
        assertEquals(CsvApplyResult.Replaced, replaceResult)
        assertEquals(4.0, replace.single().quantity, 0.0)
        assertEquals("Enbridge", replace.single().name)

        val (sum, sumResult) = PositionsCsv.apply(list, incoming, CsvImportMode.Add)
        assertEquals(CsvApplyResult.Summed, sumResult)
        assertEquals(14.0, sum.single().quantity, 0.0)

        val other = Position("SHEL.L", "Shell", "GB00BP6MXD84", 2.0)
        val (added, addedResult) = PositionsCsv.apply(list, other, CsvImportMode.Skip)
        assertEquals(CsvApplyResult.Added, addedResult)
        assertEquals(2, added.size)
    }

    @Test
    fun stopsAtTheLimit() {
        val full = (1..PositionsLogic.MAX_POSITIONS).map { Position("S$it", "S$it", "", 1.0) }
        val (same, result) = PositionsCsv.apply(full, Position("NEW", "New", "", 1.0), CsvImportMode.Add)
        assertEquals(CsvApplyResult.Full, result)
        assertEquals(full, same)
        // Ein vorhandener Wert lässt sich auch bei vollem Bestand ersetzen.
        val (replaced, replacedResult) = PositionsCsv.apply(full, Position("S1", "S1", "", 7.0), CsvImportMode.Replace)
        assertEquals(CsvApplyResult.Replaced, replacedResult)
        assertEquals(7.0, replaced.first { it.symbol == "S1" }.quantity, 0.0)
    }

    @Test
    fun picksTheFirstHit() {
        assertNull(PositionsCsv.pickHit(emptyList()))
        val hits = listOf(SecurityHit("A", "A", null, null), SecurityHit("B", "B", null, null))
        assertEquals("A", PositionsCsv.pickHit(hits)!!.symbol)
        assertTrue(PositionsCsv.pickHit(hits) === hits[0])
    }

    @Test
    fun previewSelectsImportableRowsAndMarksExistingOnes() {
        val parse = PositionsCsv.parse(depot)
        val state = CsvImportState.preview(parse, listOf(enbridge))
        assertEquals(CsvPhase.Preview, state.phase)
        assertEquals(CsvImportMode.Skip, state.mode)
        assertEquals(listOf(true, true, true, true, false), state.rows.map { it.selected })
        assertEquals(listOf(true, false, false, false, false), state.rows.map { it.existing })
        assertEquals(4, state.chosen.size)
    }

    @Test
    fun previewOfAnInvalidFileHasNoRows() {
        val state = CsvImportState.preview(PositionsCsv.parse("Name;Anzahl\nA;1\n"), emptyList())
        assertEquals(CsvError.NoIdentifierColumn, state.error)
        assertTrue(state.rows.isEmpty())
    }

    @Test
    fun countsFollowTheRowStatus() {
        val base = CsvImportState.preview(PositionsCsv.parse(depot), emptyList())
        val statuses = listOf(CsvRowStatus.Added, CsvRowStatus.SkippedExisting, CsvRowStatus.NotFound, CsvRowStatus.RateLimited)
        val state = base.copy(rows = base.rows.mapIndexed { i, r -> if (i < 4) r.copy(status = statuses[i]) else r })
        assertEquals(1, state.imported)
        assertEquals(1, state.skipped)
        assertEquals(1, state.failed)
        assertEquals(1, state.notProcessed)
        assertEquals(4, state.done)
    }

    @Test
    fun statusFollowsTheApplyResult() {
        assertEquals(CsvRowStatus.Added, CsvImportState.statusOf(CsvApplyResult.Added))
        assertEquals(CsvRowStatus.Replaced, CsvImportState.statusOf(CsvApplyResult.Replaced))
        assertEquals(CsvRowStatus.Summed, CsvImportState.statusOf(CsvApplyResult.Summed))
        assertEquals(CsvRowStatus.SkippedExisting, CsvImportState.statusOf(CsvApplyResult.SkippedExisting))
        assertEquals(CsvRowStatus.Full, CsvImportState.statusOf(CsvApplyResult.Full))
    }
}
