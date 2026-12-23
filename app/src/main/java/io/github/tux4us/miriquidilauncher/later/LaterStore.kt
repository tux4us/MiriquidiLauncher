// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.laterDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "later",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** Speichert die Einträge der Scope „Später“ und die Kopien geteilter Bilder und PDF-Dateien. */
class LaterStore(context: Context) {
    private val app = context.applicationContext
    private val store = app.laterDataStore
    private val directory = File(app.filesDir, DIRECTORY)

    val data: Flow<LaterData> = store.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs -> prefs[KEY]?.let(LaterCodec::decode) ?: LaterData() }

    suspend fun current(): LaterData = data.first()

    /** Wendet [change] atomar an. Dateien entfernter Einträge werden danach gelöscht. */
    suspend fun update(change: (LaterData) -> LaterData) {
        var removed = emptyList<String>()
        store.edit { prefs ->
            val before = prefs[KEY]?.let(LaterCodec::decode) ?: LaterData()
            val after = change(before)
            val kept = after.items.mapNotNull { it.fileName }.toSet()
            removed = before.items.mapNotNull { it.fileName }.filter { it !in kept }
            prefs[KEY] = LaterCodec.encode(after)
        }
        withContext(Dispatchers.IO) { removed.forEach { file(it)?.delete() } }
    }

    /** Stand des Abgleichs mit Nextcloud; ohne gespeicherten Stand ist der Abgleich aus. */
    suspend fun syncState(): LaterSyncState =
        LaterSyncCodec.decode(store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }.first()[SYNC_KEY])

    /** Wendet [change] atomar auf den Stand des Abgleichs an. */
    suspend fun updateSyncState(change: (LaterSyncState) -> LaterSyncState) {
        store.edit { prefs -> prefs[SYNC_KEY] = LaterSyncCodec.encode(change(LaterSyncCodec.decode(prefs[SYNC_KEY]))) }
    }

    /** Größe der Kopie [name]; `null`, wenn sie fehlt. */
    suspend fun fileSize(name: String): Long? = withContext(Dispatchers.IO) { file(name)?.takeIf { it.isFile }?.length() }

    suspend fun readFile(name: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            file(name)?.takeIf { it.isFile && it.length() <= LaterSync.MAX_FILE_BYTES }?.readBytes()
        } catch (e: IOException) {
            null
        }
    }

    /** Schreibt die Kopie [name] über eine Zwischendatei, damit nie eine halbe Datei unter dem Namen liegt. */
    suspend fun writeFile(name: String, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val target = file(name) ?: return@withContext false
        val temp = File(directory, "$name.tmp")
        try {
            directory.mkdirs()
            temp.writeBytes(bytes)
            temp.renameTo(target)
        } catch (e: IOException) {
            false
        } finally {
            temp.delete()
        }
    }

    /** Die Kopie zu [name]; `null` bei ungültigem Namen. */
    fun file(name: String): File? = if (LaterLogic.isSafeFileName(name)) File(directory, name) else null

    /**
     * Kopiert den Inhalt hinter [source] in den App-Speicher und gibt den Dateinamen zurück.
     * `null`, wenn er nicht lesbar, leer oder größer als [LaterLogic.MAX_FILE_BYTES] ist.
     */
    suspend fun importFile(source: Uri, id: String, mime: String): String? = withContext(Dispatchers.IO) {
        val name = "$id.${LaterLogic.extensionOf(mime)}"
        val target = file(name) ?: return@withContext null
        var complete = false
        try {
            directory.mkdirs()
            app.contentResolver.openInputStream(source)?.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > LaterLogic.MAX_FILE_BYTES) return@withContext null
                        output.write(buffer, 0, count)
                    }
                    complete = total > 0
                }
            }
        } catch (e: IOException) {
            complete = false
        } catch (e: RuntimeException) {
            // Fremde Anbieter können beliebige Laufzeitfehler auslösen.
            complete = false
        } finally {
            if (!complete) target.delete()
        }
        if (complete) name else null
    }

    /** Entfernt altes Erledigtes und Dateien ohne Eintrag (z. B. nach einem abgebrochenen Speichern). */
    suspend fun tidy(now: Long = System.currentTimeMillis()) {
        // Bei nicht lesbaren Daten nichts ändern und keine Dateien löschen.
        val stored = store.data.first()[KEY]
        if (stored != null && LaterCodec.decode(stored) == null) return
        update { LaterLogic.purge(it, now) }
        val used = (store.data.first()[KEY]?.let(LaterCodec::decode) ?: LaterData()).items.mapNotNull { it.fileName }.toSet()
        withContext(Dispatchers.IO) {
            directory.listFiles()?.forEach {
                // Junge Dateien können zu einem Eintrag gehören, der gerade gespeichert wird.
                if (it.name !in used && now - it.lastModified() > ORPHAN_AGE) it.delete()
            }
        }
    }

    private companion object {
        const val DIRECTORY = "later"
        const val ORPHAN_AGE = 60 * 60 * 1000L
        val KEY = stringPreferencesKey("data")
        val SYNC_KEY = stringPreferencesKey("sync")
    }
}
