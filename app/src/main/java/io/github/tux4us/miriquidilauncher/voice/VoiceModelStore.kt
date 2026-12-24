// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.voice

import io.github.tux4us.miriquidilauncher.files.FileOps
import io.github.tux4us.miriquidilauncher.files.FileZip
import io.github.tux4us.miriquidilauncher.files.UnzipLimits
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/** Zu wenig freier Speicher für Archiv und entpacktes Modell. */
class VoiceStorageException : IOException("Zu wenig Speicherplatz")

/** Das Archiv entspricht nicht der hinterlegten Größe oder Prüfsumme bzw. nicht dem erwarteten Aufbau. */
class VoiceChecksumException : IOException("Archiv unerwartet")

/**
 * Sprachmodelle im privaten App-Speicher ([root]). Ein Modell gilt als installiert, wenn sein Ordner existiert:
 * Er entsteht erst durch Umbenennen des vollständig geprüften und entpackten Archivs.
 *
 * Alle Funktionen blockieren und gehören in einen Hintergrund-Thread. Ohne Android-Klassen, auf der JVM testbar.
 */
class VoiceModelStore(private val root: File) {

    fun folder(language: VoiceLanguage): File = File(root, language.modelName)

    fun isInstalled(language: VoiceLanguage): Boolean = folder(language).isDirectory

    fun installed(): Set<VoiceLanguage> = VoiceLanguage.entries.filterTo(mutableSetOf(), ::isInstalled)

    fun delete(language: VoiceLanguage) {
        val folder = folder(language)
        if (!folder.exists()) return
        // Erst umbenennen: Ein halb gelöschter Ordner darf nie als installiert gelten.
        val trash = File(root, "$WORK_PREFIX${language.name}-deleted")
        FileOps.deleteTree(trash)
        FileOps.deleteTree(if (folder.renameTo(trash)) trash else folder)
    }

    /**
     * Lädt das Modell über HTTPS, prüft Größe und SHA-256 und entpackt es. [onProgress] erhält 0–100.
     * @param cancelled wird laufend abgefragt; bei `true` endet der Vorgang mit [IOException] ohne Reste
     */
    fun download(language: VoiceLanguage, cancelled: () -> Boolean, onProgress: (Int) -> Unit) {
        if (!root.isDirectory && !root.mkdirs()) throw IOException("Ordner nicht anlegbar")
        if (root.usableSpace < REQUIRED_BYTES) throw VoiceStorageException()
        open(language.downloadUrl) { input -> install(language, input, cancelled, onProgress) }
    }

    /** Installiert das Modell aus dem Archiv [input]; getrennt vom Netzwerk, damit es testbar ist. */
    internal fun install(
        language: VoiceLanguage,
        input: InputStream,
        cancelled: () -> Boolean = { false },
        onProgress: (Int) -> Unit = {},
        expectedBytes: Long = language.downloadBytes,
        expectedSha256: String = language.sha256,
    ) {
        val work = File(root, "$WORK_PREFIX${language.name}")
        // Reste eines Downloads, bei dem der Prozess beendet wurde.
        FileOps.deleteTree(work)
        if (!work.mkdirs()) throw IOException("Ordner nicht anlegbar")
        try {
            val archive = File(work, "${language.modelName}.zip")
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            var lastPercent = -1
            archive.outputStream().use { output ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    if (cancelled()) throw IOException("Abgebrochen")
                    val n = input.read(buffer)
                    if (n < 0) break
                    done += n
                    if (done > expectedBytes) throw VoiceChecksumException()
                    output.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                    val percent = (done * 100 / expectedBytes).toInt()
                    if (percent != lastPercent) {
                        lastPercent = percent
                        onProgress(percent)
                    }
                }
            }
            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            if (done != expectedBytes || sha256 != expectedSha256) throw VoiceChecksumException()

            val result = FileZip.extract(archive, work, UnzipLimits(maxEntries = 1_000, maxTotalBytes = MAX_UNPACKED_BYTES))
            val model = File(result.folder, language.modelName)
            if (result.skipped > 0 || !model.isDirectory) throw VoiceChecksumException()
            if (cancelled()) throw IOException("Abgebrochen")
            delete(language)
            if (!model.renameTo(folder(language))) throw IOException("Modell nicht speicherbar")
        } finally {
            FileOps.deleteTree(work)
        }
    }

    /** GET ohne Cookies und Kennungen; Weiterleitungen nur zu HTTPS. */
    private fun open(address: String, read: (InputStream) -> Unit) {
        var url = URL(address)
        for (hop in 0..MAX_REDIRECTS) {
            if (url.protocol != "https") throw IOException("Nur HTTPS erlaubt")
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.setRequestProperty("User-Agent", USER_AGENT)
                val code = connection.responseCode
                if (code in REDIRECTS) {
                    val location = connection.getHeaderField("Location") ?: throw IOException("HTTP $code")
                    url = try {
                        URI(url.toString()).resolve(location).toURL()
                    } catch (e: Exception) {
                        throw IOException("Ungültige Weiterleitung", e)
                    }
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
                connection.inputStream.use(read)
                return
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Zu viele Weiterleitungen")
    }

    private companion object {
        const val WORK_PREFIX = "work-"
        const val BUFFER = 32 * 1024
        const val TIMEOUT_MS = 20_000
        const val MAX_REDIRECTS = 5
        const val MAX_UNPACKED_BYTES = 300L * 1024 * 1024

        /** Archiv und entpacktes Modell liegen kurzzeitig nebeneinander. */
        const val REQUIRED_BYTES = 250L * 1024 * 1024
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
        const val USER_AGENT = "MiriquidiLauncher/1.0 (FOSS Android launcher; https://github.com/tux4us)"
    }
}
