// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.voice

import io.github.tux4us.miriquidilauncher.weather.MiniJson
import io.github.tux4us.miriquidilauncher.weather.asObject
import io.github.tux4us.miriquidilauncher.weather.asString

/**
 * Sprachen der Spracheingabe mit dem zugehörigen Vosk-Modell (Apache-2.0, Alpha Cephei).
 *
 * @property tag BCP-47-Kennung für die System-Spracherkennung
 * @property modelName Name des Modells; zugleich oberster Ordner im Archiv
 * @property downloadBytes Größe des Archivs laut Modellliste des Anbieters
 * @property sha256 Prüfsumme des Archivs; weicht sie ab, wird nichts installiert
 */
enum class VoiceLanguage(val tag: String, val modelName: String, val downloadBytes: Long, val sha256: String) {
    GERMAN(
        tag = "de-DE",
        modelName = "vosk-model-small-de-0.15",
        downloadBytes = 46_499_967L,
        sha256 = "b7e53c90b1f0a38456f4cd62b366ecd58803cd97cd42b06438e2c131713d5e43",
    ),
    ENGLISH(
        tag = "en-US",
        modelName = "vosk-model-small-en-us-0.15",
        downloadBytes = 41_205_931L,
        sha256 = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498",
    ),
    ;

    val downloadUrl: String get() = "https://alphacephei.com/vosk/models/$modelName.zip"

    /** Größe des Archivs in MB (dezimal, gerundet) für die Anzeige. */
    val downloadMegabytes: Int get() = ((downloadBytes + 500_000) / 1_000_000).toInt()

    /** Die jeweils andere Sprache (langes Drücken auf das Mikrofon). */
    val other: VoiceLanguage get() = if (this == GERMAN) ENGLISH else GERMAN

    companion object {
        /** Sprache der Oberfläche; der Launcher ist nur auf Deutsch und Englisch übersetzt, alles andere zeigt Englisch. */
        fun forUi(languageCode: String): VoiceLanguage = if (languageCode.equals("de", ignoreCase = true)) GERMAN else ENGLISH
    }
}

/** Womit gesprochener Text erkannt wird. */
enum class VoiceEngine {
    /** Installierte Spracherkennungs-App über `ACTION_RECOGNIZE_SPEECH`; der Launcher nimmt selbst nichts auf. */
    SYSTEM,

    /** Eingebaute Erkennung mit Vosk, vollständig auf dem Gerät. */
    OFFLINE,
}

/** Einstellungen der Spracheingabe; gerätegebunden und nicht Teil des Backups. */
data class VoiceSettings(val showButton: Boolean = true, val engine: VoiceEngine = VoiceEngine.SYSTEM)

/** Aufbereitung erkannter Texte für das Suchfeld. Ohne Android-Klassen. */
object VoiceText {
    const val MAX_LENGTH = 200

    private val whitespace = Regex("\\s+")
    private val annotation = Regex("\\[[^\\]]*]|\\([^)]*\\)")
    private const val QUOTES = "\"'„“”‚‘’«»"
    private const val SENTENCE_END = ".!?…。"

    /**
     * Macht aus dem Ergebnis einer Spracherkennung einen Suchbegriff: Whisper liefert ganze Sätze („Kamera.“) und
     * bei Stille Anmerkungen wie `[BLANK_AUDIO]` oder `(Musik)`; beides stört die Suche.
     */
    fun clean(raw: String?): String {
        if (raw == null) return ""
        val text = raw.replace(annotation, " ").replace(whitespace, " ")
        return text
            .trim { it.isWhitespace() || it in QUOTES }
            .trimEnd { it.isWhitespace() || it in SENTENCE_END || it in QUOTES }
            .take(MAX_LENGTH)
            .trim()
    }

    /** Liest `text` bzw. `partial` aus der JSON-Antwort von Vosk; bei unerwartetem Inhalt leer. */
    fun fromVosk(json: String?, key: String): String {
        if (json.isNullOrBlank()) return ""
        val value = runCatching { MiniJson.parse(json).asObject()?.get(key).asString() }.getOrNull()
        return clean(value)
    }
}

/** Entscheidet, wann eine Offline-Aufnahme endet. Zeiten in Millisekunden der aufgenommenen Tonspur. */
object VoiceTiming {
    const val NO_SPEECH_MS = 8_000L
    const val MAX_MS = 30_000L

    /** @param heardSpeech ob bereits ein Teilergebnis vorliegt */
    fun shouldFinish(elapsedMs: Long, heardSpeech: Boolean): Boolean =
        elapsedMs >= MAX_MS || (!heardSpeech && elapsedMs >= NO_SPEECH_MS)
}
