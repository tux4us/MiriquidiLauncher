// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.later.LaterDraft
import io.github.tux4us.miriquidilauncher.later.LaterItem
import io.github.tux4us.miriquidilauncher.later.LaterKind
import io.github.tux4us.miriquidilauncher.later.LaterLogic
import io.github.tux4us.miriquidilauncher.later.LaterSettings
import io.github.tux4us.miriquidilauncher.later.LaterSlot
import io.github.tux4us.miriquidilauncher.later.LaterSyncOutcome
import io.github.tux4us.miriquidilauncher.later.LaterSyncUi
import io.github.tux4us.miriquidilauncher.later.LaterViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val LaterDialogColor = Color(0xFF141A22)
private val LaterChoiceColor = Color(0x22FFFFFF)
private val LaterChosenColor = Color(0x66FFFFFF)

/** Aktuelle Zeit; beim Zurückkehren sofort und danach alle 30 Sekunden erneuert. */
@Composable
fun rememberLaterNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(30_000)
            }
        }
    }
    return now
}

// region Zeitpunkt wählen ------------------------------------------------------------------------

/** Gewählter Zeitpunkt; die Millisekunden werden erst beim Speichern aus der dann aktuellen Zeit berechnet. */
internal data class LaterChoice(val slot: LaterSlot, val date: LocalDate? = null) {
    fun dueAt(settings: LaterSettings): Long? =
        LaterLogic.dueAt(slot, LocalDateTime.now(), settings, ZoneId.systemDefault(), date)
}

private fun clockText(minutes: Int): String = TimeFormat.format(LaterLogic.timeOf(minutes))

private fun shortDate(date: LocalDate): String =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEE d MMM")).format(date)

@Composable
private fun ChoiceRow(label: String, detail: String?, chosen: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (chosen) LaterChosenColor else LaterChoiceColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = WeatherText, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
        if (detail != null) Text(detail, color = WeatherTextMuted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SlotList(
    settings: LaterSettings,
    chosen: LaterChoice?,
    withSomeday: Boolean,
    onChoose: (LaterChoice) -> Unit,
) {
    val context = LocalContext.current
    val now = LocalDateTime.now()
    val eveningToday = now.toLocalDate().atTime(LaterLogic.timeOf(settings.eveningMinutes)).isAfter(now)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ChoiceRow(
            stringResource(if (eveningToday) R.string.later_slot_evening else R.string.later_slot_next_evening),
            clockText(settings.eveningMinutes),
            chosen?.slot == LaterSlot.EVENING,
        ) { onChoose(LaterChoice(LaterSlot.EVENING)) }
        ChoiceRow(
            stringResource(R.string.later_slot_tomorrow),
            clockText(settings.morningMinutes),
            chosen?.slot == LaterSlot.TOMORROW,
        ) { onChoose(LaterChoice(LaterSlot.TOMORROW)) }
        ChoiceRow(
            stringResource(R.string.later_slot_weekend),
            "${shortDate(LaterLogic.weekendDate(now, settings))}, ${clockText(settings.morningMinutes)}",
            chosen?.slot == LaterSlot.WEEKEND,
        ) { onChoose(LaterChoice(LaterSlot.WEEKEND)) }
        ChoiceRow(
            stringResource(R.string.later_slot_date),
            chosen?.date?.let(::shortDate),
            chosen?.slot == LaterSlot.DATE,
        ) {
            val start = chosen?.date ?: LocalDate.now().plusDays(1)
            DatePickerDialog(
                context,
                { _, y, m, d -> onChoose(LaterChoice(LaterSlot.DATE, LocalDate.of(y, m + 1, d))) },
                start.year, start.monthValue - 1, start.dayOfMonth,
            ).apply {
                datePicker.minDate = System.currentTimeMillis() - 1_000
            }.show()
        }
        if (withSomeday) {
            ChoiceRow(stringResource(R.string.later_someday), null, chosen?.slot == LaterSlot.SOMEDAY) {
                onChoose(LaterChoice(LaterSlot.SOMEDAY))
            }
        }
    }
}

// endregion

// region Teilen-Dialog ---------------------------------------------------------------------------

@Composable
private fun kindName(kind: LaterKind): String = stringResource(
    when (kind) {
        LaterKind.LINK -> R.string.later_kind_link
        LaterKind.TEXT -> R.string.later_kind_text
        LaterKind.IMAGE -> R.string.later_kind_image
        LaterKind.PDF -> R.string.later_kind_pdf
    },
)

/** Blatt am unteren Rand, das über der teilenden App erscheint. */
@Composable
fun LaterShareSheet(
    draft: LaterDraft,
    settings: LaterSettings,
    onSave: (note: String, dueAt: Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    var note by rememberSaveable { mutableStateOf("") }
    var choice by remember { mutableStateOf<LaterChoice?>(null) }
    var saving by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .systemBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(LaterDialogColor)
                // Berührungen auf dem Blatt schließen es nicht.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.later_share_title), color = WeatherText, style = MaterialTheme.typography.titleLarge)
            Text(kindName(draft.kind), color = WeatherTextMuted, style = MaterialTheme.typography.labelMedium)
            Text(draft.title, color = WeatherText, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (draft.content.isNotEmpty() && draft.content != draft.title) {
                Text(draft.content, color = WeatherTextMuted, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(LaterLogic.MAX_NOTE) },
                label = { Text(stringResource(R.string.later_note)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.later_when), color = WeatherText, fontWeight = FontWeight.SemiBold)
            SlotList(settings, choice, withSomeday = true) { choice = it }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                PodcastTextButton(stringResource(R.string.later_cancel), onDismiss)
                PodcastButton(
                    stringResource(R.string.later_save),
                    onClick = {
                        choice?.let {
                            saving = true
                            onSave(note, it.dueAt(settings))
                        }
                    },
                    enabled = choice != null && !saving,
                )
            }
        }
    }
}

// endregion

// region Öffnen und Dialoge ----------------------------------------------------------------------

/** Öffnet einen Eintrag: Adresse im Browser, Datei in einer passenden App, Text in einem Dialog. */
fun openLaterItem(context: Context, viewModel: LaterViewModel, item: LaterItem) {
    if (item.kind == LaterKind.TEXT) {
        viewModel.showText(item.id)
        return
    }
    val intent = if (item.kind == LaterKind.LINK) {
        Intent(Intent.ACTION_VIEW, Uri.parse(item.content))
    } else {
        val file = viewModel.file(item)?.takeIf { it.isFile }
        if (file == null) {
            Toast.makeText(context, R.string.later_file_missing, Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.later", file)
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, LaterLogic.mimeOfFile(file.name))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.later_no_app, Toast.LENGTH_SHORT).show()
    }
}

/** Textanzeige und Wahl eines neuen Zeitpunkts; einmal für Startseite, Scope und Suche eingebunden. */
@Composable
fun LaterDialogs(viewModel: LaterViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val shownId by viewModel.shownText.collectAsStateWithLifecycle()
    val postponingId by viewModel.postponing.collectAsStateWithLifecycle()
    state.data.items.firstOrNull { it.id == shownId }?.let { item ->
        TextDialog(item, onDone = { viewModel.markDone(item.id); viewModel.showText(null) }, onDismiss = { viewModel.showText(null) })
    }
    state.data.items.firstOrNull { it.id == postponingId }?.let { item ->
        PostponeDialog(item, state.data.settings, viewModel)
    }
}

@Composable
private fun TextDialog(item: LaterItem, onDone: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LaterDialogColor, titleContentColor = WeatherText, textContentColor = WeatherText,
        title = { Text(item.title, maxLines = 3, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.content)
                if (item.note.isNotEmpty()) Text(item.note, color = WeatherTextMuted, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    PodcastTextButton(stringResource(R.string.later_copy)) {
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText(item.title, item.content))
                    }
                    PodcastTextButton(stringResource(R.string.later_share)) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, item.content)
                        runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
            }
        },
        confirmButton = {
            if (LaterLogic.isOpen(item)) PodcastTextButton(stringResource(R.string.later_done), onDone)
        },
        dismissButton = { PodcastTextButton(stringResource(R.string.later_close), onDismiss) },
    )
}

@Composable
private fun PostponeDialog(item: LaterItem, settings: LaterSettings, viewModel: LaterViewModel) {
    val ask = LaterLogic.needsDecision(item)
    var pickDate by remember(item.id) { mutableStateOf(false) }
    val dismiss = { viewModel.startPostpone(null) }
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = LaterDialogColor, titleContentColor = WeatherText, textContentColor = WeatherTextMuted,
        title = {
            Text(
                stringResource(
                    when {
                        ask -> R.string.later_ask_title
                        item.dueAt == null -> R.string.later_schedule
                        else -> R.string.later_postpone
                    },
                ),
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (ask && !pickDate) {
                    Text(stringResource(R.string.later_ask_text, item.title))
                    ChoiceRow(stringResource(R.string.later_ask_new_date), null, false) { pickDate = true }
                    ChoiceRow(stringResource(R.string.later_ask_someday), null, false) { viewModel.postpone(item.id, null) }
                    ChoiceRow(stringResource(R.string.later_delete), null, false) { viewModel.delete(item.id) }
                } else {
                    SlotList(settings, null, withSomeday = !ask && item.dueAt != null) {
                        viewModel.postpone(item.id, it.dueAt(settings))
                    }
                }
            }
        },
        confirmButton = { PodcastTextButton(stringResource(R.string.later_cancel), dismiss) },
    )
}

// endregion

// region Scope -----------------------------------------------------------------------------------

private enum class LaterTab { OPEN, SOMEDAY, DONE }

@Composable
private fun metaText(item: LaterItem, now: Long): String {
    val zone = ZoneId.systemDefault()
    fun dateOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val today = dateOf(now)
    val done = item.doneAt
    val due = item.dueAt
    val time = when {
        done != null -> stringResource(R.string.later_meta_done, shortDate(dateOf(done)))
        due == null -> stringResource(R.string.later_meta_created, shortDate(dateOf(item.createdAt)))
        else -> {
            val date = dateOf(due)
            val clock = TimeFormat.format(Instant.ofEpochMilli(due).atZone(zone).toLocalTime())
            when {
                due <= now && date == today -> stringResource(R.string.later_meta_since_today, clock)
                due <= now && date == today.minusDays(1) -> stringResource(R.string.later_meta_since_yesterday)
                due <= now -> stringResource(R.string.later_meta_since, shortDate(date))
                date == today -> stringResource(R.string.later_meta_today, clock)
                date == today.plusDays(1) -> stringResource(R.string.later_meta_tomorrow, clock)
                else -> "${shortDate(date)}, $clock"
            }
        }
    }
    return "${kindName(item.kind)} · $time"
}

@Composable
private fun SmallAction(text: String, onClick: () -> Unit) {
    CommandButton(
        onClick = onClick,
        color = WeatherText,
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) { Text(text, maxLines = 1) }
}

/** Ein Eintrag mit Titel, Angaben und Aktionen; Antippen des Textes öffnet ihn. */
@Composable
private fun LaterEntry(item: LaterItem, now: Long, onOpen: () -> Unit, actions: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(top = 4.dp)) {
            Text(item.title, color = WeatherText, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(metaText(item, now), color = WeatherTextMuted, style = MaterialTheme.typography.bodySmall)
            if (item.note.isNotEmpty()) {
                Text(item.note, color = WeatherTextMuted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) { actions() }
    }
}

/** Scope „Später“: Offen (nach Fälligkeit), Irgendwann und Erledigt. */
@Composable
fun LaterScreen(viewModel: LaterViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val now = rememberLaterNow()
    var tab by rememberSaveable { mutableStateOf(LaterTab.OPEN) }
    var adding by remember { mutableStateOf(false) }
    val sync by viewModel.sync.collectAsStateWithLifecycle()
    var confirmSync by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        viewModel.tidy()
        viewModel.syncIfStale()
    }

    val all = state.data.items
    val settings = state.data.settings
    val groups = LaterLogic.groups(all, now, ZoneId.systemDefault())
    val someday = LaterLogic.someday(all)
    val done = LaterLogic.done(all)
    val openCount = groups.due.size + groups.today.size + groups.upcoming.size

    val open: (LaterItem) -> Unit = { openLaterItem(context, viewModel, it) }

    ScopePage(title = stringResource(R.string.scope_later), modifier = modifier) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = ScopeBottomClearance),
        ) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TabChip(stringResource(R.string.later_tab_open, openCount), tab == LaterTab.OPEN) { tab = LaterTab.OPEN }
                    TabChip(stringResource(R.string.later_someday), tab == LaterTab.SOMEDAY) { tab = LaterTab.SOMEDAY }
                    TabChip(stringResource(R.string.later_tab_done), tab == LaterTab.DONE) { tab = LaterTab.DONE }
                }
            }
            when (tab) {
                LaterTab.OPEN -> {
                    if (openCount == 0 && state.loaded) item { ScopeEmptyHint(stringResource(R.string.later_empty)) }
                    val sections = listOf(
                        R.string.later_group_due to groups.due,
                        R.string.later_group_today to groups.today,
                        R.string.later_group_upcoming to groups.upcoming,
                    )
                    sections.forEach { (title, entries) ->
                        if (entries.isNotEmpty()) {
                            item(key = "group$title") { Text(stringResource(title), color = WeatherText, style = MaterialTheme.typography.titleMedium) }
                            items(entries, key = { it.id }) { entry ->
                                LaterCard {
                                    LaterEntry(entry, now, { open(entry) }) {
                                        SmallAction(stringResource(R.string.later_done)) { viewModel.markDone(entry.id) }
                                        SmallAction(stringResource(R.string.later_postpone)) { viewModel.startPostpone(entry.id) }
                                        SmallAction(stringResource(R.string.later_delete)) { viewModel.delete(entry.id) }
                                    }
                                }
                            }
                        }
                    }
                }
                LaterTab.SOMEDAY -> {
                    if (someday.isEmpty()) item { ScopeEmptyHint(stringResource(R.string.later_empty_someday)) }
                    items(someday, key = { it.id }) { entry ->
                        val stale = LaterLogic.isStaleSomeday(entry, now)
                        LaterCard {
                            LaterEntry(entry, now, { open(entry) }) {
                                if (stale) SmallAction(stringResource(R.string.later_keep)) { viewModel.keep(entry.id) }
                                SmallAction(stringResource(R.string.later_schedule)) { viewModel.startPostpone(entry.id) }
                                SmallAction(stringResource(R.string.later_done)) { viewModel.markDone(entry.id) }
                                SmallAction(stringResource(R.string.later_delete)) { viewModel.delete(entry.id) }
                            }
                            if (stale) {
                                Text(stringResource(R.string.later_stale), color = Color(0xFFFFB300), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                LaterTab.DONE -> {
                    if (done.isEmpty()) item { ScopeEmptyHint(stringResource(R.string.later_empty_done)) }
                    else item { Text(stringResource(R.string.later_done_hint), color = WeatherTextMuted, style = MaterialTheme.typography.bodySmall) }
                    items(done, key = { it.id }) { entry ->
                        LaterCard {
                            LaterEntry(entry, now, { open(entry) }) {
                                SmallAction(stringResource(R.string.later_reopen)) { viewModel.reopen(entry.id) }
                                SmallAction(stringResource(R.string.later_delete)) { viewModel.delete(entry.id) }
                            }
                        }
                    }
                }
            }
            item {
                LaterCard {
                    PodcastButton(stringResource(R.string.later_new), { adding = true }, enabled = LaterLogic.canAdd(all))
                    Text(stringResource(R.string.later_hint), color = WeatherTextMuted, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.later_times), color = WeatherText, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlineAction(stringResource(R.string.later_time_morning, clockText(settings.morningMinutes)), true) {
                            pickTime(context, settings.morningMinutes) { viewModel.setTimes(settings.copy(morningMinutes = it)) }
                        }
                        OutlineAction(stringResource(R.string.later_time_evening, clockText(settings.eveningMinutes)), true) {
                            pickTime(context, settings.eveningMinutes) { viewModel.setTimes(settings.copy(eveningMinutes = it)) }
                        }
                    }
                }
            }
            item {
                LaterCard {
                    SyncSection(sync, onEnable = { confirmSync = true }, onDisable = { viewModel.setSyncEnabled(false) }, onNow = viewModel::syncNow)
                }
            }
        }
    }

    if (confirmSync) {
        SyncConfirmDialog(onConfirm = { confirmSync = false; viewModel.setSyncEnabled(true) }) { confirmSync = false }
    }
    if (adding) {
        NewEntryDialog(settings, onSave = { text, note, dueAt -> viewModel.add(text, note, dueAt); adding = false }) { adding = false }
    }
}

@Composable
private fun SyncSection(sync: LaterSyncUi, onEnable: () -> Unit, onDisable: () -> Unit, onNow: () -> Unit) {
    Text(stringResource(R.string.later_sync_title), color = WeatherText, fontWeight = FontWeight.SemiBold)
    if (!sync.enabled) Text(stringResource(R.string.later_sync_hint), color = WeatherTextMuted, style = MaterialTheme.typography.bodySmall)
    val status = syncStatus(sync)
    if (status.isNotEmpty()) Text(status, color = WeatherTextMuted, style = MaterialTheme.typography.bodySmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (sync.enabled) {
            CommandButton(onClick = onNow, enabled = !sync.busy, color = WeatherText) { Text(stringResource(R.string.later_sync_now)) }
            CommandButton(onClick = onDisable, color = WeatherText) { Text(stringResource(R.string.later_sync_disable)) }
        } else {
            CommandButton(onClick = onEnable, color = WeatherText) { Text(stringResource(R.string.later_sync_enable)) }
        }
    }
}

@Composable
private fun syncStatus(sync: LaterSyncUi): String {
    val lines = ArrayList<String>()
    if (sync.busy) lines += stringResource(R.string.later_sync_busy)
    when (val outcome = sync.outcome) {
        null -> Unit
        LaterSyncOutcome.NoAccount -> lines += stringResource(R.string.later_sync_no_account)
        LaterSyncOutcome.Auth -> lines += stringResource(R.string.later_sync_auth)
        LaterSyncOutcome.Network -> lines += stringResource(R.string.later_sync_network)
        LaterSyncOutcome.Unsupported -> lines += stringResource(R.string.later_sync_unsupported)
        is LaterSyncOutcome.Server -> lines += stringResource(R.string.later_sync_server, outcome.code)
        is LaterSyncOutcome.Done -> {
            val r = outcome.result
            if (r.changed) {
                lines += stringResource(R.string.later_sync_done, r.uploaded, r.downloaded, r.deletedLocal + r.deletedRemote)
            }
            if (r.conflicts > 0) lines += stringResource(R.string.later_sync_conflicts, r.conflicts)
            if (r.skipped > 0) lines += stringResource(R.string.later_sync_skipped, r.skipped)
            if (r.failed > 0) lines += stringResource(R.string.later_sync_failed, r.failed)
        }
    }
    if (sync.enabled && sync.lastSync > 0L && !sync.busy) {
        val ago = android.text.format.DateUtils.getRelativeTimeSpanString(
            sync.lastSync, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS,
        )
        lines += stringResource(R.string.later_sync_last, ago.toString())
    }
    return lines.joinToString("\n")
}

@Composable
private fun SyncConfirmDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LaterDialogColor, titleContentColor = WeatherText, textContentColor = WeatherTextMuted,
        title = { Text(stringResource(R.string.later_sync_confirm_title)) },
        text = { Text(stringResource(R.string.later_sync_confirm_text)) },
        confirmButton = { CommandButton(onClick = onConfirm, color = WeatherText) { Text(stringResource(R.string.later_sync_enable)) } },
        dismissButton = { CommandButton(onClick = onDismiss, color = WeatherText) { Text(stringResource(R.string.later_cancel)) } },
    )
}

private fun pickTime(context: Context, minutes: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(context, { _, h, m -> onPicked(h * 60 + m) }, minutes / 60, minutes % 60, DateFormat.is24HourFormat(context)).show()
}

@Composable
private fun TabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) LaterChosenColor else LaterChoiceColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(label, color = WeatherText, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun LaterCard(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
private fun NewEntryDialog(settings: LaterSettings, onSave: (String, String, Long?) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var choice by remember { mutableStateOf<LaterChoice?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LaterDialogColor, titleContentColor = WeatherText, textContentColor = WeatherTextMuted,
        title = { Text(stringResource(R.string.later_new)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(LaterLogic.MAX_CONTENT) },
                    label = { Text(stringResource(R.string.later_new_text)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(LaterLogic.MAX_NOTE) },
                    label = { Text(stringResource(R.string.later_note)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.later_when), color = WeatherText)
                SlotList(settings, choice, withSomeday = true) { choice = it }
            }
        },
        confirmButton = {
            CommandButton(
                enabled = text.isNotBlank() && choice != null,
                onClick = { choice?.let { onSave(text, note, it.dueAt(settings)) } },
            ) { Text(stringResource(R.string.later_save)) }
        },
        dismissButton = { PodcastTextButton(stringResource(R.string.later_cancel), onDismiss) },
    )
}

// endregion

// region Startseite ------------------------------------------------------------------------------

/** Card der Startseite mit den nächsten Einträgen, fällige zuerst; ohne Eintrag mit Termin erscheint sie nicht. */
/**
 * Gleicht „Später“ ab, solange die Startseite sichtbar ist und die App im Vordergrund steht: sofort beim Zurückkehren und
 * danach alle 30 Sekunden (wie die Nachrichten-Card). Ohne eingeschalteten Abgleich geschieht nichts.
 */
@Composable
fun LaterSyncTicker(viewModel: LaterViewModel, visible: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(visible, lifecycle) {
        if (!visible) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                viewModel.syncIfStale(LATER_TICK_MS - 5_000L)
                delay(LATER_TICK_MS)
            }
        }
    }
}

private const val LATER_TICK_MS = 30_000L

@Composable
fun LaterHomeCard(viewModel: LaterViewModel, onOpenScope: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val now = rememberLaterNow()
    val scheduled = LaterLogic.scheduled(state.data.items)
    if (scheduled.isEmpty()) return
    val shown = scheduled.take(LaterLogic.CARD_ITEMS)
    val dueCount = scheduled.count { LaterLogic.isDue(it, now) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            if (dueCount > 0) stringResource(R.string.later_home_title, dueCount) else stringResource(R.string.later_home_title_next),
            color = WeatherText,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenScope),
        )
        shown.forEach { item ->
            LaterEntry(item, now, { openLaterItem(context, viewModel, item) }) {
                SmallAction(stringResource(R.string.later_open)) { openLaterItem(context, viewModel, item) }
                SmallAction(stringResource(R.string.later_done)) { viewModel.markDone(item.id) }
                SmallAction(stringResource(R.string.later_postpone)) { viewModel.startPostpone(item.id) }
            }
        }
        if (scheduled.size > shown.size) {
            SmallAction(stringResource(R.string.later_home_more, scheduled.size - shown.size), onOpenScope)
        }
    }
}

// endregion
