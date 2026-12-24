// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.vosk.Model
import org.vosk.Recognizer

/** Mikrofon nicht verfügbar, z. B. von einer anderen App belegt. */
class VoiceMicrophoneException : IOException("Mikrofon nicht verfügbar")

/**
 * Erkennung einer kurzen Eingabe mit Vosk, vollständig auf dem Gerät. Die Tonspur bleibt im Arbeitsspeicher und wird
 * weder gespeichert noch gesendet. Das Modell belegt mehrere hundert MB Arbeitsspeicher und wird deshalb für jede
 * Eingabe geladen und danach sofort freigegeben.
 */
class OfflineRecognizer(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /**
     * Nimmt auf, bis eine Sprechpause erkannt wird, [stopRequested] `true` liefert oder die Zeitgrenzen aus
     * [VoiceTiming] erreicht sind. Die Berechtigung `RECORD_AUDIO` muss erteilt sein.
     *
     * @param onReady Modell geladen, Aufnahme läuft
     * @return erkannter Text oder leer
     * @throws IOException bei nicht lesbarem Modell oder Mikrofon
     * @throws LinkageError wenn die native Bibliothek auf dem Gerät nicht geladen werden kann
     */
    suspend fun listen(
        modelFolder: File,
        stopRequested: () -> Boolean,
        onReady: () -> Unit,
        onPartial: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val model = Model(modelFolder.path)
        try {
            currentCoroutineContext().ensureActive()
            val recognizer = Recognizer(model, SAMPLE_RATE.toFloat())
            try {
                withAudioFocus { record(recognizer, stopRequested, onReady, onPartial) }
            } finally {
                recognizer.close()
            }
        } finally {
            model.close()
        }
    }

    // Die Berechtigung prüft die Oberfläche vor dem Aufruf; wird sie währenddessen entzogen, beendet Android die App.
    @SuppressLint("MissingPermission")
    private suspend fun record(
        recognizer: Recognizer,
        stopRequested: () -> Boolean,
        onReady: () -> Unit,
        onPartial: (String) -> Unit,
    ): String {
        val minBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBytes <= 0) throw VoiceMicrophoneException()
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBytes, SAMPLE_RATE * BYTES_PER_SAMPLE),
            )
        } catch (e: IllegalArgumentException) {
            throw VoiceMicrophoneException()
        }
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) throw VoiceMicrophoneException()
            try {
                recorder.startRecording()
            } catch (e: IllegalStateException) {
                throw VoiceMicrophoneException()
            }
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw VoiceMicrophoneException()
            onReady()

            val buffer = ShortArray(SAMPLE_RATE / CHUNKS_PER_SECOND)
            var samples = 0L
            var partial = ""
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = recorder.read(buffer, 0, buffer.size)
                if (n <= 0) throw VoiceMicrophoneException()
                samples += n
                if (recognizer.acceptWaveForm(buffer, n)) {
                    // Sprechpause: Das Ergebnis steht fest. Nach reinem Geräusch ist es leer, dann weiter zuhören.
                    val text = VoiceText.fromVosk(recognizer.result, "text")
                    if (text.isNotEmpty()) return text
                } else {
                    val next = VoiceText.fromVosk(recognizer.partialResult, "partial")
                    if (next.isNotEmpty() && next != partial) {
                        partial = next
                        onPartial(next)
                    }
                }
                val elapsedMs = samples * 1000 / SAMPLE_RATE
                if (stopRequested() || VoiceTiming.shouldFinish(elapsedMs, partial.isNotEmpty())) {
                    return VoiceText.fromVosk(recognizer.finalResult, "text")
                }
            }
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
    }

    /** Unterbricht laufende Wiedergabe (auch die eigene) für die Dauer der Aufnahme. */
    private suspend fun <T> withAudioFocus(block: suspend () -> T): T {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .build()
        audioManager.requestAudioFocus(request)
        try {
            return block()
        } finally {
            audioManager.abandonAudioFocusRequest(request)
        }
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val BYTES_PER_SAMPLE = 2
        const val CHUNKS_PER_SECOND = 10
    }
}
