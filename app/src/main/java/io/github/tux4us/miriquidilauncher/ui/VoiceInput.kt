// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.voice.VoiceDialog
import io.github.tux4us.miriquidilauncher.voice.VoiceEngine
import io.github.tux4us.miriquidilauncher.voice.VoiceError
import io.github.tux4us.miriquidilauncher.voice.VoiceLanguage
import io.github.tux4us.miriquidilauncher.voice.VoiceText
import io.github.tux4us.miriquidilauncher.voice.VoiceViewModel

/** Projektseite von Whisper+ (GPL-3.0); von dort führt der Weg zu F-Droid. */
private const val WHISPER_PLUS_URL = "https://github.com/woheller69/whisperIMEplus"

private val VoiceDialogColor = Color(0xFF141A22)
private val VoiceTrackColor = Color(0x44FFFFFF)

internal val VoiceLanguage.labelRes: Int
    get() = when (this) {
        VoiceLanguage.GERMAN -> R.string.voice_language_german
        VoiceLanguage.ENGLISH -> R.string.voice_language_english
    }

/**
 * Bindet die Spracheingabe an die Oberfläche: Aufruf der installierten Spracherkennungs-App, Mikrofonberechtigung für
 * die eingebaute Erkennung und alle Dialoge. [onText] erhält den aufbereiteten Text; ausgeführt wird damit nichts.
 *
 * @return startet die Spracheingabe in der übergebenen Sprache
 */
@Composable
internal fun rememberVoiceInput(viewModel: VoiceViewModel, onText: (String) -> Unit): (VoiceLanguage) -> Unit {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val currentOnText by rememberUpdatedState(onText)
    // Überlebt, dass Android den Launcher während der Berechtigungsabfrage beendet.
    var pendingLanguage by rememberSaveable { mutableStateOf<VoiceLanguage?>(null) }

    val systemLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val raw = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            val text = VoiceText.clean(raw)
            if (text.isNotEmpty()) currentOnText(text)
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val language = pendingLanguage
        pendingLanguage = null
        if (language != null) {
            if (granted) viewModel.startListening(language) else viewModel.showPermissionDenied(language)
        }
    }

    LaunchedEffect(viewModel) { viewModel.results.collect { currentOnText(it) } }
    // Nie im Hintergrund weiter aufnehmen.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.cancelListening() }

    fun startOffline(language: VoiceLanguage) {
        when {
            language !in state.installed -> viewModel.askDownload(language, useOffline = false)
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED -> viewModel.startListening(language)
            else -> {
                pendingLanguage = language
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val prompt = stringResource(R.string.voice_prompt)
    fun startSystem(language: VoiceLanguage) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.tag)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        try {
            systemLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            viewModel.showNoSystemApp(language)
        } catch (e: SecurityException) {
            // Die einzige gefundene App erlaubt den Aufruf von außen nicht.
            viewModel.showNoSystemApp(language)
        }
    }

    state.dialog?.let { dialog ->
        VoiceDialogs(
            dialog = dialog,
            progress = state.downloads[dialog.language] ?: 0,
            viewModel = viewModel,
            onSpeak = ::startOffline,
        )
    }

    return { language ->
        when (state.settings.engine) {
            VoiceEngine.SYSTEM -> startSystem(language)
            VoiceEngine.OFFLINE -> startOffline(language)
        }
    }
}

@Composable
private fun VoiceDialogs(
    dialog: VoiceDialog,
    progress: Int,
    viewModel: VoiceViewModel,
    onSpeak: (VoiceLanguage) -> Unit,
) {
    val context = LocalContext.current
    val language = dialog.language
    val name = stringResource(language.labelRes)
    val close = viewModel::dismissDialog
    when (dialog) {
        is VoiceDialog.NoSystemApp -> VoiceDialogFrame(
            title = stringResource(R.string.voice_no_app_title),
            onDismiss = close,
            confirm = { VoiceAction(stringResource(R.string.voice_close), close) },
        ) {
            Text(stringResource(R.string.voice_no_app_whisper))
            VoiceAction(stringResource(R.string.voice_no_app_whisper_open)) {
                close()
                openWebLink(context, WHISPER_PLUS_URL)
            }
            Text(stringResource(R.string.voice_no_app_offline))
            VoiceAction(stringResource(R.string.voice_no_app_offline_use)) { viewModel.useOffline(language) }
        }

        is VoiceDialog.Consent -> VoiceDialogFrame(
            title = stringResource(R.string.voice_consent_title, name),
            onDismiss = close,
            confirm = {
                VoiceAction(stringResource(R.string.voice_consent_allow)) { viewModel.download(language, dialog.useOffline) }
            },
            dismiss = { VoiceAction(stringResource(R.string.voice_cancel), close) },
        ) {
            Text(stringResource(R.string.voice_consent_download, language.downloadMegabytes))
            Text(stringResource(R.string.voice_consent_microphone))
        }

        is VoiceDialog.Downloading -> VoiceDialogFrame(
            title = stringResource(R.string.voice_download_title, name),
            onDismiss = close,
            confirm = { VoiceAction(stringResource(R.string.voice_download_hide), close) },
            dismiss = { VoiceAction(stringResource(R.string.voice_cancel)) { viewModel.cancelDownload(language) } },
        ) {
            VoiceProgress(progress)
        }

        is VoiceDialog.Ready -> VoiceDialogFrame(
            title = stringResource(R.string.voice_ready_title, name),
            onDismiss = close,
            confirm = { VoiceAction(stringResource(R.string.voice_ready_speak)) { onSpeak(language) } },
            dismiss = { VoiceAction(stringResource(R.string.voice_close), close) },
        ) {
            Text(stringResource(R.string.voice_ready_text))
        }

        is VoiceDialog.Listening -> VoiceDialogFrame(
            title = stringResource(
                when {
                    dialog.finishing -> R.string.voice_listen_finishing
                    dialog.ready -> R.string.voice_listen_ready
                    else -> R.string.voice_listen_loading
                },
                name,
            ),
            onDismiss = close,
            confirm = {
                VoiceAction(stringResource(R.string.voice_listen_done), enabled = dialog.ready && !dialog.finishing) {
                    viewModel.finishListening()
                }
            },
            dismiss = { VoiceAction(stringResource(R.string.voice_cancel), close) },
        ) {
            LinearProgressIndicator(color = WeatherText, trackColor = VoiceTrackColor, modifier = Modifier.fillMaxWidth())
            Text(dialog.partial.ifEmpty { stringResource(R.string.voice_listen_hint) })
        }

        is VoiceDialog.Failed -> VoiceDialogFrame(
            title = stringResource(R.string.voice_failed_title),
            onDismiss = close,
            confirm = {
                when (dialog.error) {
                    VoiceError.PERMISSION -> VoiceAction(stringResource(R.string.voice_failed_settings)) {
                        close()
                        openAppDetails(context)
                    }
                    VoiceError.NOTHING_HEARD, VoiceError.MICROPHONE ->
                        VoiceAction(stringResource(R.string.voice_failed_retry)) { onSpeak(language) }
                    VoiceError.DOWNLOAD, VoiceError.CHECKSUM, VoiceError.STORAGE ->
                        VoiceAction(stringResource(R.string.voice_failed_retry)) { viewModel.download(language, useOffline = false) }
                    VoiceError.ENGINE -> VoiceAction(stringResource(R.string.voice_failed_use_system)) {
                        viewModel.setEngine(VoiceEngine.SYSTEM)
                        close()
                    }
                }
            },
            dismiss = { VoiceAction(stringResource(R.string.voice_close), close) },
        ) {
            Text(stringResource(dialog.error.textRes))
        }
    }
}

private val VoiceError.textRes: Int
    get() = when (this) {
        VoiceError.NOTHING_HEARD -> R.string.voice_error_nothing
        VoiceError.MICROPHONE -> R.string.voice_error_microphone
        VoiceError.PERMISSION -> R.string.voice_error_permission
        VoiceError.ENGINE -> R.string.voice_error_engine
        VoiceError.DOWNLOAD -> R.string.voice_error_download
        VoiceError.CHECKSUM -> R.string.voice_error_checksum
        VoiceError.STORAGE -> R.string.voice_error_storage
    }

@Composable
private fun VoiceDialogFrame(
    title: String,
    onDismiss: () -> Unit,
    confirm: @Composable () -> Unit,
    dismiss: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VoiceDialogColor,
        titleContentColor = WeatherText,
        textContentColor = WeatherText,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { content() }
        },
        confirmButton = confirm,
        dismissButton = dismiss,
    )
}

@Composable
private fun VoiceAction(text: String, onClick: () -> Unit) = OutlineAction(text, enabled = true, onClick = onClick)

@Composable
private fun VoiceAction(text: String, enabled: Boolean, onClick: () -> Unit) =
    OutlineAction(text, enabled = enabled, onClick = onClick)

@Composable
private fun VoiceProgress(percent: Int) {
    LinearProgressIndicator(
        progress = { (percent / 100f).coerceIn(0f, 1f) },
        color = WeatherText,
        trackColor = VoiceTrackColor,
        modifier = Modifier.fillMaxWidth(),
    )
    // Nach dem Laden wird das Archiv geprüft und entpackt.
    Text(
        if (percent >= 100) stringResource(R.string.voice_download_unpacking) else "$percent %",
        style = MaterialTheme.typography.bodySmall,
        color = WeatherTextMuted,
    )
}

/** Inhalt der Karte „Spracheingabe“ in den Einstellungen. */
@Composable
internal fun VoiceSettingsSection(viewModel: VoiceViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HomeCheckRow(
        title = stringResource(R.string.voice_settings_button_title),
        text = stringResource(R.string.voice_settings_button_text),
        checked = state.settings.showButton,
        onChange = viewModel::setShowButton,
    )
    EngineOption(
        title = stringResource(R.string.voice_engine_system_title),
        text = stringResource(R.string.voice_engine_system_text),
        selected = state.settings.engine == VoiceEngine.SYSTEM,
        onClick = { viewModel.setEngine(VoiceEngine.SYSTEM) },
    )
    EngineOption(
        title = stringResource(R.string.voice_engine_offline_title),
        text = stringResource(R.string.voice_engine_offline_text),
        selected = state.settings.engine == VoiceEngine.OFFLINE,
        onClick = { viewModel.setEngine(VoiceEngine.OFFLINE) },
    )
    Text(stringResource(R.string.voice_models_title), style = MaterialTheme.typography.titleSmall)
    VoiceLanguage.entries.forEach { language ->
        val progress = state.downloads[language]
        val installed = language in state.installed
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(language.labelRes))
                Text(
                    when {
                        progress != null -> stringResource(R.string.voice_model_loading, progress)
                        installed -> stringResource(R.string.voice_model_installed)
                        else -> stringResource(R.string.voice_model_missing, language.downloadMegabytes)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = WeatherTextMuted,
                )
            }
            when {
                progress != null -> VoiceAction(stringResource(R.string.voice_cancel)) { viewModel.cancelDownload(language) }
                installed -> VoiceAction(stringResource(R.string.voice_model_delete)) { viewModel.deleteModel(language) }
                else -> VoiceAction(stringResource(R.string.voice_model_download)) {
                    viewModel.askDownload(language, useOffline = false)
                }
            }
        }
    }
}

@Composable
private fun EngineOption(title: String, text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = WeatherText, unselectedColor = WeatherTextMuted),
        )
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(title)
            Text(text, style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
        }
    }
}
