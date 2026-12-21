// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.markets

/** Stand einer Zeile beim Import. */
enum class CsvRowStatus {
    Pending,
    Working,
    Added,
    Replaced,
    Summed,
    SkippedExisting,
    NotFound,
    NetworkError,
    DataError,

    /** Obergrenze der Einträge erreicht. */
    Full,

    /** Nicht abgerufen, weil der Dienst die Anfragen begrenzt. */
    RateLimited,

    /** Nicht abgerufen, weil der Import abgebrochen wurde oder nicht weiterging. */
    NotProcessed,
}

enum class CsvPhase { Preview, Running, Finished }

/**
 * Eine Zeile der Vorschau. [existing] ist `true`, wenn der Wert schon in „Eigene Werte“ steht (an der gespeicherten
 * Kennung erkannt). [symbol] ist das Yahoo-Symbol, sobald die Zeile aufgelöst ist.
 */
data class CsvImportRow(
    val row: CsvRow,
    val selected: Boolean,
    val existing: Boolean,
    val status: CsvRowStatus = CsvRowStatus.Pending,
    val symbol: String? = null,
)

/**
 * Zustand des Imports einer CSV-Datei: Vorschau, laufender Import und Ergebnis. [error] gesetzt = die Datei konnte nicht
 * gelesen werden. [stopped] nennt den Grund, falls der Import vorzeitig endete (Begrenzung der Anfragen, Netzwerk).
 */
data class CsvImportState(
    val phase: CsvPhase = CsvPhase.Preview,
    val rows: List<CsvImportRow> = emptyList(),
    val mode: CsvImportMode = CsvImportMode.Skip,
    val error: CsvError? = null,
    val stopped: MarketError? = null,
) {
    /** Zeilen, die in den Import gehen. */
    val chosen: List<CsvImportRow> get() = rows.filter { it.selected && it.row.problem == null }

    val imported: Int get() = chosen.count { it.status in IMPORTED }
    val skipped: Int get() = chosen.count { it.status == CsvRowStatus.SkippedExisting }
    val failed: Int get() = chosen.count { it.status in FAILED }
    val notProcessed: Int get() = chosen.count { it.status == CsvRowStatus.RateLimited || it.status == CsvRowStatus.NotProcessed }

    /** Zeilen, die schon abgearbeitet sind (für den Fortschritt). */
    val done: Int get() = chosen.count { it.status != CsvRowStatus.Pending && it.status != CsvRowStatus.Working }

    companion object {
        private val IMPORTED = setOf(CsvRowStatus.Added, CsvRowStatus.Replaced, CsvRowStatus.Summed)
        private val FAILED = setOf(CsvRowStatus.NotFound, CsvRowStatus.NetworkError, CsvRowStatus.DataError, CsvRowStatus.Full)

        fun failed(error: CsvError) = CsvImportState(error = error)

        /** Vorschau zu einer gelesenen Datei; Zeilen ohne Problem sind vorgewählt. */
        fun preview(parse: CsvParse, positions: List<Position>): CsvImportState {
            if (parse.error != null) return failed(parse.error)
            val rows = parse.rows.map { row ->
                CsvImportRow(row, selected = row.problem == null, existing = PositionsCsv.existing(row, positions) != null)
            }
            return CsvImportState(rows = rows)
        }

        fun statusOf(result: CsvApplyResult): CsvRowStatus = when (result) {
            CsvApplyResult.Added -> CsvRowStatus.Added
            CsvApplyResult.Replaced -> CsvRowStatus.Replaced
            CsvApplyResult.Summed -> CsvRowStatus.Summed
            CsvApplyResult.SkippedExisting -> CsvRowStatus.SkippedExisting
            CsvApplyResult.Full -> CsvRowStatus.Full
        }
    }
}
