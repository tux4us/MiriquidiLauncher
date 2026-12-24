// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.voice

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class VoiceError { NOTHING_HEARD, MICROPHONE, PERMISSION, ENGINE, DOWNLOAD, CHECKSUM, STORAGE }

/** Der gerade gezeigte Dialog der Spracheingabe; es ist immer höchstens einer offen. */
sealed interface VoiceDialog {
    val language: VoiceLanguage

    /** Keine Spracherkennungs-App installiert: Hinweis auf Whisper+ und die eingebaute Erkennung. */
    data class NoSystemApp(override val language: VoiceLanguage) : VoiceDialog

    /** Zustimmung zum Download; [useOffline] stellt danach auf die eingebaute Erkennung um. */
    data class Consent(override val language: VoiceLanguage, val useOffline: Boolean) : VoiceDialog

    data class Downloading(override val language: VoiceLanguage) : VoiceDialog

    /** Download fertig. Das Mikrofon startet nie von selbst, sondern erst nach dem nächsten Tippen. */
    data class Ready(override val language: VoiceLanguage) : VoiceDialog

    /** @property ready Modell geladen, Aufnahme läuft */
    data class Listening(
        override val language: VoiceLanguage,
        val ready: Boolean = false,
        val partial: String = "",
        val finishing: Boolean = false,
    ) : VoiceDialog

    data class Failed(override val language: VoiceLanguage, val error: VoiceError) : VoiceDialog
}

/**
 * @property installed Sprachen mit geladenem Offline-Modell
 * @property downloads laufende Downloads mit Fortschritt in Prozent
 */
data class VoiceUiState(
    val settings: VoiceSettings = VoiceSettings(),
    val installed: Set<VoiceLanguage> = emptySet(),
    val downloads: Map<VoiceLanguage, Int> = emptyMap(),
    val dialog: VoiceDialog? = null,
)

/** Zustand der Spracheingabe: Einstellungen, Sprachmodelle und die laufende Offline-Aufnahme. */
class VoiceViewModel(application: Application) : AndroidViewModel(application) {
    private val settingsStore = VoiceSettingsStore(application)
    private val models = VoiceModelStore(File(application.noBackupFilesDir, "voice-models"))
    private val recognizer = OfflineRecognizer(application)

    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private val _results = Channel<String>(Channel.CONFLATED)

    /** Erkannte Texte der eingebauten Erkennung, bereits für das Suchfeld aufbereitet. */
    val results: Flow<String> = _results.receiveAsFlow()

    private val downloadJobs = mutableMapOf<VoiceLanguage, Job>()
    private var listenJob: Job? = null
    @Volatile
    private var stopRequested = AtomicBoolean(false)

    init {
        viewModelScope.launch { settingsStore.settings.collect { value -> _state.update { it.copy(settings = value) } } }
        refreshInstalled()
    }

    private fun refreshInstalled() {
        viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) { models.installed() }
            _state.update { it.copy(installed = installed) }
        }
    }

    // region Einstellungen -----------------------------------------------------------------------

    fun setShowButton(value: Boolean) = updateSettings { it.copy(showButton = value) }

    fun setEngine(value: VoiceEngine) = updateSettings { it.copy(engine = value) }

    private fun updateSettings(change: (VoiceSettings) -> VoiceSettings) {
        val next = change(_state.value.settings)
        _state.update { it.copy(settings = next) }
        viewModelScope.launch { settingsStore.save(next) }
    }

    // endregion

    // region Dialoge -----------------------------------------------------------------------------

    fun showNoSystemApp(language: VoiceLanguage) = show(VoiceDialog.NoSystemApp(language))

    fun showPermissionDenied(language: VoiceLanguage) = show(VoiceDialog.Failed(language, VoiceError.PERMISSION))

    /** Fragt nach der Zustimmung zum Download; läuft er schon, erscheint der Fortschritt. */
    fun askDownload(language: VoiceLanguage, useOffline: Boolean) {
        show(
            if (language in _state.value.downloads) VoiceDialog.Downloading(language)
            else VoiceDialog.Consent(language, useOffline),
        )
    }

    /** Stellt auf die eingebaute Erkennung um; fehlt das Sprachmodell, folgt zuerst die Zustimmung zum Download. */
    fun useOffline(language: VoiceLanguage) {
        if (language in _state.value.installed) {
            setEngine(VoiceEngine.OFFLINE)
            show(VoiceDialog.Ready(language))
        } else {
            askDownload(language, useOffline = true)
        }
    }

    /** Schließt den Dialog. Eine Aufnahme wird verworfen, ein Download läuft weiter. */
    fun dismissDialog() {
        cancelListening()
        show(null)
    }

    private fun show(dialog: VoiceDialog?) = _state.update { it.copy(dialog = dialog) }

    // endregion

    // region Sprachmodelle -----------------------------------------------------------------------

    /** Aufruf nur nach Zustimmung im Dialog [VoiceDialog.Consent]. */
    fun download(language: VoiceLanguage, useOffline: Boolean) {
        if (useOffline) setEngine(VoiceEngine.OFFLINE)
        show(VoiceDialog.Downloading(language))
        val previous = downloadJobs[language]
        if (previous?.isActive == true) return
        downloadJobs[language] = viewModelScope.launch {
            // Ein gerade abgebrochener Download räumt erst seine Dateien weg.
            previous?.join()
            _state.update { it.copy(downloads = it.downloads + (language to 0)) }
            val error = try {
                withContext(Dispatchers.IO) {
                    models.download(language, cancelled = { !isActive }) { percent ->
                        _state.update { it.copy(downloads = it.downloads + (language to percent)) }
                    }
                }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: VoiceStorageException) {
                VoiceError.STORAGE
            } catch (e: VoiceChecksumException) {
                VoiceError.CHECKSUM
            } catch (e: IOException) {
                VoiceError.DOWNLOAD
            } finally {
                _state.update { it.copy(downloads = it.downloads - language) }
            }
            // Ein Abbruch durch den Nutzer kann als IOException ankommen und ist kein Fehler.
            ensureActive()
            _state.update { current ->
                val waiting = current.dialog == VoiceDialog.Downloading(language)
                current.copy(
                    installed = if (error == null) current.installed + language else current.installed,
                    dialog = when {
                        error != null && (waiting || current.dialog == null) -> VoiceDialog.Failed(language, error)
                        error == null && waiting -> VoiceDialog.Ready(language)
                        else -> current.dialog
                    },
                )
            }
        }
    }

    fun cancelDownload(language: VoiceLanguage) {
        downloadJobs[language]?.cancel()
        _state.update { it.copy(downloads = it.downloads - language) }
        if (_state.value.dialog == VoiceDialog.Downloading(language)) show(null)
    }

    fun deleteModel(language: VoiceLanguage) {
        if (language in _state.value.downloads) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { models.delete(language) }
            refreshInstalled()
        }
    }

    // endregion

    // region Aufnahme ----------------------------------------------------------------------------

    /** Startet die eingebaute Erkennung; Modell und Mikrofonberechtigung müssen vorhanden sein. */
    fun startListening(language: VoiceLanguage) {
        val previous = listenJob
        previous?.cancel()
        // Je Aufnahme ein eigenes Zeichen, damit „Fertig“ nie die nächste Aufnahme beendet.
        val stop = AtomicBoolean(false)
        stopRequested = stop
        show(VoiceDialog.Listening(language))
        listenJob = viewModelScope.launch {
            // Erst wenn die vorige Aufnahme Mikrofon und Modell freigegeben hat.
            previous?.join()
            val error = try {
                val text = recognizer.listen(
                    modelFolder = models.folder(language),
                    stopRequested = stop::get,
                    onReady = { if (stopRequested === stop) updateListening { it.copy(ready = true) } },
                    onPartial = { partial -> if (stopRequested === stop) updateListening { it.copy(partial = partial) } },
                )
                if (text.isEmpty()) {
                    VoiceError.NOTHING_HEARD
                } else {
                    _results.trySend(text)
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: VoiceMicrophoneException) {
                VoiceError.MICROPHONE
            } catch (e: SecurityException) {
                VoiceError.PERMISSION
            } catch (e: IOException) {
                VoiceError.ENGINE
            } catch (e: LinkageError) {
                VoiceError.ENGINE
            }
            ensureActive()
            _state.update { current ->
                if (current.dialog !is VoiceDialog.Listening) current
                else current.copy(dialog = error?.let { VoiceDialog.Failed(language, it) })
            }
        }
    }

    /** „Fertig“: Aufnahme beenden und das bisher Gesprochene auswerten. */
    fun finishListening() {
        stopRequested.set(true)
        updateListening { it.copy(finishing = true) }
    }

    /** Verwirft eine laufende Aufnahme, z. B. wenn der Launcher in den Hintergrund geht. */
    fun cancelListening() {
        listenJob?.cancel()
        if (_state.value.dialog is VoiceDialog.Listening) show(null)
    }

    private fun updateListening(change: (VoiceDialog.Listening) -> VoiceDialog.Listening) = _state.update { current ->
        val dialog = current.dialog
        if (dialog is VoiceDialog.Listening) current.copy(dialog = change(dialog)) else current
    }

    // endregion
}
