// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LaterUiState(val data: LaterData = LaterData(), val loaded: Boolean = false)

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

    init {
        tidy()
    }

    fun tidy() {
        viewModelScope.launch { store.tidy() }
    }

    private fun change(transform: (LaterData) -> LaterData) {
        viewModelScope.launch { store.update(transform) }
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
            dueAt = dueAt,
            somedaySince = if (dueAt == null) now else null,
        )
        change { LaterLogic.add(it, item) }
    }

    fun setTimes(settings: LaterSettings) = change { it.copy(settings = settings) }

    fun file(item: LaterItem): File? = item.fileName?.let(store::file)
}
