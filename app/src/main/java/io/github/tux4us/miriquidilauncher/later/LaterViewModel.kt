// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

data class LaterUiState(val data: LaterData = LaterData(), val loaded: Boolean = false)

/** Anzeige des Abgleichs mit Nextcloud; [outcome] ist das Ergebnis des letzten Laufs in dieser Sitzung. */
data class LaterSyncUi(
    val enabled: Boolean = false,
    val busy: Boolean = false,
    val lastSync: Long = 0L,
    val outcome: LaterSyncOutcome? = null,
)

/**
 * Zustand der Scope „Später“ und der Card der Startseite. Der Stand kommt direkt aus dem Speicher; Einträge aus dem
 * Teilen-Dialog und aus einem Backup erscheinen dadurch ohne Nachladen.
 */
class LaterViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LaterStore(application)

    val state: StateFlow<LaterUiState> = store.data
        .map { LaterUiState(it, loaded = true) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LaterUiState())

    private val _shownText = MutableStateFlow<String?>(null)

    /** Kennung des Texteintrags, dessen Inhalt gerade angezeigt wird. */
    val shownText: StateFlow<String?> = _shownText.asStateFlow()

    private val _postponing = MutableStateFlow<String?>(null)

    /** Kennung des Eintrags, für den gerade ein neuer Zeitpunkt gewählt wird. */
    val postponing: StateFlow<String?> = _postponing.asStateFlow()

    private val repository = LaterSyncRepository(application, store)
    private val syncLock = Mutex()
    private var pendingSync: Job? = null

    private val _sync = MutableStateFlow(LaterSyncUi())

    /** Stand des Abgleichs mit Nextcloud. */
    val sync: StateFlow<LaterSyncUi> = _sync.asStateFlow()

    init {
        tidy()
        viewModelScope.launch {
            val saved = store.syncState()
            _sync.update { it.copy(enabled = saved.enabled, lastSync = saved.lastSync) }
            if (saved.enabled) LaterSyncScheduler.apply(getApplication(), true)
            syncIfStale()
        }
    }

    fun tidy() {
        viewModelScope.launch { store.tidy() }
    }

    private fun change(transform: (LaterData) -> LaterData) {
        viewModelScope.launch {
            store.update(transform)
            scheduleSync()
        }
    }

    /** Gleicht kurz nach der letzten Änderung ab, damit mehrere Änderungen hintereinander einen Lauf ergeben. */
    private fun scheduleSync() {
        if (!_sync.value.enabled) return
        pendingSync?.cancel()
        pendingSync = viewModelScope.launch {
            delay(SYNC_DELAY_MS)
            runSync()
        }
    }

    /**
     * Gleicht ab, wenn der letzte Abgleich länger als [maxAgeMs] zurückliegt (Standard zwei Minuten: Start, Öffnen der
     * Scope; die Startseite fragt alle 30 Sekunden nach).
     */
    fun syncIfStale(maxAgeMs: Long = STALE_MS) {
        val state = _sync.value
        if (state.enabled && System.currentTimeMillis() - state.lastSync > maxAgeMs) syncNow()
    }

    fun syncNow() {
        viewModelScope.launch { runSync() }
    }

    private suspend fun runSync() {
        if (!_sync.value.enabled || !syncLock.tryLock()) return
        try {
            _sync.update { it.copy(busy = true) }
            val outcome = repository.run()
            val saved = store.syncState()
            _sync.update { it.copy(busy = false, lastSync = saved.lastSync, outcome = outcome) }
        } finally {
            _sync.update { it.copy(busy = false) }
            syncLock.unlock()
        }
    }

    /**
     * Schaltet den Abgleich ein oder aus. Eingeschaltet wird nur mit vorhandenem Nextcloud-Zugang (Notizen oder
     * FeedReader). Beim Ausschalten bleiben die Daten auf dem Server und auf dem Gerät unverändert.
     */
    fun setSyncEnabled(on: Boolean) {
        viewModelScope.launch {
            if (on && !repository.hasAccount()) {
                _sync.update { it.copy(outcome = LaterSyncOutcome.NoAccount) }
                return@launch
            }
            pendingSync?.cancel()
            store.updateSyncState { LaterSyncState(enabled = on) }
            _sync.update { LaterSyncUi(enabled = on) }
            LaterSyncScheduler.apply(getApplication(), on)
            if (on) runSync()
        }
    }

    fun showText(id: String?) {
        _shownText.value = id
    }

    fun startPostpone(id: String?) {
        _postponing.value = id
    }

    fun postpone(id: String, dueAt: Long?) {
        _postponing.value = null
        change { LaterLogic.postpone(it, id, dueAt, System.currentTimeMillis()) }
    }

    fun markDone(id: String) = change { LaterLogic.markDone(it, id, System.currentTimeMillis()) }

    fun reopen(id: String) = change { LaterLogic.reopen(it, id, System.currentTimeMillis()) }

    fun keep(id: String) = change { LaterLogic.keepSomeday(it, id, System.currentTimeMillis()) }

    fun delete(id: String) {
        _postponing.value = null
        change { LaterLogic.remove(it, id) }
    }

    /** Legt einen in der Scope eingegebenen Eintrag an. Eine Webadresse wird zum Link. */
    fun add(text: String, note: String, dueAt: Long?) {
        val parsed = LaterLogic.parseShared(null, text) ?: return
        val now = System.currentTimeMillis()
        val item = LaterItem(
            id = UUID.randomUUID().toString(),
            kind = parsed.kind,
            title = parsed.title,
            content = parsed.content,
            note = LaterLogic.cleanLine(note, LaterLogic.MAX_NOTE),
            createdAt = now,
            updatedAt = now,
            dueAt = dueAt,
            somedaySince = if (dueAt == null) now else null,
        )
        change { LaterLogic.add(it, item) }
    }

    /** Die Uhrzeiten gelten je Gerät und werden nicht abgeglichen. */
    fun setTimes(settings: LaterSettings) {
        viewModelScope.launch { store.update { it.copy(settings = settings) } }
    }

    fun file(item: LaterItem): File? = item.fileName?.let(store::file)

    private companion object {
        const val SYNC_DELAY_MS = 4_000L
        const val STALE_MS = 2 * 60 * 1000L
    }
}
