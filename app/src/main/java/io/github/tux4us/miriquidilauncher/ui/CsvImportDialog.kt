// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.markets.CsvError
import io.github.tux4us.miriquidilauncher.markets.CsvImportMode
import io.github.tux4us.miriquidilauncher.markets.CsvImportRow
import io.github.tux4us.miriquidilauncher.markets.CsvImportState
import io.github.tux4us.miriquidilauncher.markets.CsvPhase
import io.github.tux4us.miriquidilauncher.markets.CsvProblem
import io.github.tux4us.miriquidilauncher.markets.CsvRowStatus
import io.github.tux4us.miriquidilauncher.markets.MarketError
import io.github.tux4us.miriquidilauncher.markets.MarketFormat
import io.github.tux4us.miriquidilauncher.markets.PositionsLogic
import java.util.Locale

private val CsvPanel = Color(0xFF141A22)
private val CsvErrorColor = Color(0xFFFF9E9E)

/** Aktionen des Imports einer CSV-Datei. */
internal class CsvImportActions(
    val onMode: (CsvImportMode) -> Unit,
    val onToggle: (Int) -> Unit,
    val onStart: () -> Unit,
    val onStop: () -> Unit,
    val onClose: () -> Unit,
)

/**
 * Dialog zum Import einer Bestandsliste (CSV): Vorschau mit Auswahl je Zeile und dem Verhalten bei bereits vorhandenen
 * Werten, danach Fortschritt und Ergebnis je Zeile.
 */
@Composable
internal fun CsvImportDialog(csv: CsvImportState, locale: Locale, actions: CsvImportActions) {
    val running = csv.phase == CsvPhase.Running
    AlertDialog(
        onDismissRequest = { if (!running) actions.onClose() },
        containerColor = CsvPanel,
        titleContentColor = WeatherText,
        textContentColor = WeatherText,
        title = { Text(stringResource(R.string.markets_csv_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val error = csv.error
                if (error != null) {
                    Text(stringResource(errorText(error)), color = CsvErrorColor, style = MaterialTheme.typography.bodyMedium)
                } else {
                    when (csv.phase) {
                        CsvPhase.Preview -> PreviewHeader(csv, actions)
                        CsvPhase.Running -> ProgressHeader(csv)
                        CsvPhase.Finished -> ResultHeader(csv)
                    }
                    HorizontalDivider(color = WeatherTextMuted.copy(alpha = 0.4f))
                    val shown = csv.rows.withIndex().filter { csv.phase == CsvPhase.Preview || (it.value.selected && it.value.row.problem == null) }
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(shown, key = { it.index }) { item ->
                            RowEntry(csv, item.value, locale) { actions.onToggle(item.index) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                csv.error != null || csv.phase == CsvPhase.Finished ->
                    CommandButton(onClick = actions.onClose, color = WeatherText) { Text(stringResource(R.string.markets_csv_close)) }
                running ->
                    CommandButton(onClick = actions.onStop, color = WeatherText) { Text(stringResource(R.string.markets_csv_stop)) }
                else -> {
                    val count = csv.chosen.size
                    CommandButton(onClick = actions.onStart, enabled = count > 0, color = WeatherText) {
                        Text(stringResource(R.string.markets_csv_start, count))
                    }
                }
            }
        },
        dismissButton = if (csv.phase == CsvPhase.Preview && csv.error == null) {
            {
                CommandButton(onClick = actions.onClose, color = WeatherText) { Text(stringResource(R.string.markets_csv_cancel)) }
            }
        } else {
            null
        },
    )
}

@Composable
private fun PreviewHeader(csv: CsvImportState, actions: CsvImportActions) {
    val importable = csv.rows.count { it.row.problem == null }
    Text(stringResource(R.string.markets_csv_hint), style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
    Text(
        stringResource(R.string.markets_csv_summary, csv.rows.size, importable, csv.rows.size - importable),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(stringResource(R.string.markets_csv_mode_label), style = MaterialTheme.typography.labelMedium, color = WeatherTextMuted)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SegmentChip(stringResource(R.string.markets_csv_mode_skip), csv.mode == CsvImportMode.Skip) { actions.onMode(CsvImportMode.Skip) }
        SegmentChip(stringResource(R.string.markets_csv_mode_replace), csv.mode == CsvImportMode.Replace) { actions.onMode(CsvImportMode.Replace) }
        SegmentChip(stringResource(R.string.markets_csv_mode_add), csv.mode == CsvImportMode.Add) { actions.onMode(CsvImportMode.Add) }
    }
    val room = PositionsLogic.MAX_POSITIONS
    Text(stringResource(R.string.markets_csv_limit, room), style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
}

@Composable
private fun ProgressHeader(csv: CsvImportState) {
    val total = csv.chosen.size
    LinearProgressIndicator(
        progress = { if (total == 0) 0f else (csv.done.toFloat() / total).coerceIn(0f, 1f) },
        color = WeatherText,
        trackColor = Color(0x44FFFFFF),
        modifier = Modifier.fillMaxWidth(),
    )
    Text(stringResource(R.string.markets_csv_progress, csv.done, total), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ResultHeader(csv: CsvImportState) {
    Text(
        stringResource(R.string.markets_csv_result, csv.imported, csv.skipped, csv.failed, csv.notProcessed),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
    )
    when (csv.stopped) {
        MarketError.RATE_LIMIT -> Text(stringResource(R.string.markets_csv_stopped_rate), style = MaterialTheme.typography.bodySmall, color = CsvErrorColor)
        MarketError.NETWORK -> Text(stringResource(R.string.markets_csv_stopped_network), style = MaterialTheme.typography.bodySmall, color = CsvErrorColor)
        else -> if (csv.notProcessed > 0) {
            Text(stringResource(R.string.markets_csv_stopped_user), style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
        }
    }
}

@Composable
private fun RowEntry(csv: CsvImportState, item: CsvImportRow, locale: Locale, onToggle: () -> Unit) {
    val row = item.row
    val preview = csv.phase == CsvPhase.Preview
    val selectable = preview && row.problem == null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = selectable, onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (preview) {
            Checkbox(
                checked = item.selected && row.problem == null,
                onCheckedChange = null,
                enabled = selectable,
                colors = CheckboxDefaults.colors(
                    checkedColor = WeatherText,
                    checkmarkColor = CsvPanel,
                    uncheckedColor = WeatherText,
                    disabledUncheckedColor = WeatherTextMuted,
                ),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(row.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val quantity = row.quantity?.let { MarketFormat.trimmed(it, locale, 8) }
            Text(
                listOfNotNull(row.id?.value, quantity).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = WeatherTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = detailText(csv, item)
            if (detail != null) {
                Text(detail.first, style = MaterialTheme.typography.bodySmall, color = if (detail.second) CsvErrorColor else WeatherTextMuted)
            }
        }
    }
    HorizontalDivider(color = WeatherTextMuted.copy(alpha = 0.2f))
}

/** Zeile mit Hinweis oder Ergebnis; das Paar enthält den Text und ob er ein Problem meldet. */
@Composable
private fun detailText(csv: CsvImportState, item: CsvImportRow): Pair<String, Boolean>? {
    val row = item.row
    row.problem?.let { return stringResource(problemText(it)) to true }
    if (csv.phase == CsvPhase.Preview) {
        val parts = ArrayList<String>()
        if (item.existing) {
            parts += stringResource(
                when (csv.mode) {
                    CsvImportMode.Skip -> R.string.markets_csv_existing_skip
                    CsvImportMode.Replace -> R.string.markets_csv_existing_replace
                    CsvImportMode.Add -> R.string.markets_csv_existing_add
                },
            )
        }
        if (row.lines > 1) parts += stringResource(R.string.markets_csv_lines, row.lines)
        return if (parts.isEmpty()) null else parts.joinToString(" · ") to false
    }
    val status = stringResource(statusText(item.status), PositionsLogic.MAX_POSITIONS)
    val failed = item.status in setOf(CsvRowStatus.NotFound, CsvRowStatus.NetworkError, CsvRowStatus.DataError, CsvRowStatus.Full)
    return listOfNotNull(status, item.symbol).joinToString(" · ") to failed
}

private fun errorText(error: CsvError): Int = when (error) {
    CsvError.Unreadable -> R.string.markets_csv_error_unreadable
    CsvError.Empty -> R.string.markets_csv_error_empty
    CsvError.TooLarge -> R.string.markets_csv_error_too_large
    CsvError.NoIdentifierColumn -> R.string.markets_csv_error_no_id
    CsvError.NoQuantityColumn -> R.string.markets_csv_error_no_quantity
}

private fun problemText(problem: CsvProblem): Int = when (problem) {
    CsvProblem.NoIdentifier -> R.string.markets_csv_problem_no_id
    CsvProblem.InvalidIdentifier -> R.string.markets_csv_problem_invalid_id
    CsvProblem.InvalidQuantity -> R.string.markets_csv_problem_quantity
    CsvProblem.UnsupportedKind -> R.string.markets_csv_problem_kind
}

private fun statusText(status: CsvRowStatus): Int = when (status) {
    CsvRowStatus.Pending -> R.string.markets_csv_status_pending
    CsvRowStatus.Working -> R.string.markets_csv_status_working
    CsvRowStatus.Added -> R.string.markets_csv_status_added
    CsvRowStatus.Replaced -> R.string.markets_csv_status_replaced
    CsvRowStatus.Summed -> R.string.markets_csv_status_summed
    CsvRowStatus.SkippedExisting -> R.string.markets_csv_status_skipped
    CsvRowStatus.NotFound -> R.string.markets_csv_status_not_found
    CsvRowStatus.NetworkError -> R.string.markets_csv_status_network
    CsvRowStatus.DataError -> R.string.markets_csv_status_data
    CsvRowStatus.Full -> R.string.markets_csv_status_full
    CsvRowStatus.RateLimited -> R.string.markets_csv_status_rate_limited
    CsvRowStatus.NotProcessed -> R.string.markets_csv_status_not_processed
}
