// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.ui.LaterShareSheet
import io.github.tux4us.miriquidilauncher.ui.LauncherTheme
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Was geteilt wurde, geprüft und noch nicht gespeichert. */
data class LaterDraft(
    val kind: LaterKind,
    val title: String,
    val content: String = "",
    val source: Uri? = null,
    val mime: String? = null,
)

/**
 * Teilen-Ziel „Später“: nimmt Adressen, Text, ein Bild oder eine PDF-Datei entgegen, fragt nach dem Zeitpunkt
 * und speichert erst nach Bestätigung. Die Activity ist exportiert; jede Eingabe gilt als nicht vertrauenswürdig.
 */
class LaterShareActivity : ComponentActivity() {
    private var saving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Wie die Hauptansicht Edge-to-Edge: Das Blatt erhält Systemleisten und Tastatur auf allen Android-Versionen
        // als Insets und rückt mit `systemBarsPadding`/`imePadding` darüber (ab Android 15 ist das ohnehin erzwungen).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val store = LaterStore(this)
        lifecycleScope.launch {
            val draft = withContext(Dispatchers.IO) { runCatching { read(intent) }.getOrNull() }
            val data = store.current()
            if (draft == null) return@launch close(R.string.later_share_unsupported)
            if (!LaterLogic.canAdd(data.items)) return@launch close(R.string.later_full)
            setContent {
                LauncherTheme {
                    LaterShareSheet(
                        draft = draft,
                        settings = data.settings,
                        onSave = { note, dueAt -> save(store, draft, note, dueAt) },
                        onDismiss = { finish() },
                    )
                }
            }
        }
    }

    private fun close(message: Int) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun save(store: LaterStore, draft: LaterDraft, note: String, dueAt: Long?) {
        if (saving) return
        saving = true
        lifecycleScope.launch {
            // Ein begonnenes Speichern wird auch dann beendet, wenn die Activity geschlossen wird.
            val ok = withContext(NonCancellable) {
                val id = UUID.randomUUID().toString()
                val fileName = draft.source?.let { store.importFile(it, id, draft.mime.orEmpty()) ?: return@withContext false }
                val now = System.currentTimeMillis()
                val item = LaterItem(
                    id = id,
                    kind = draft.kind,
                    title = draft.title,
                    content = draft.content,
                    note = LaterLogic.cleanLine(note, LaterLogic.MAX_NOTE),
                    fileName = fileName,
                    createdAt = now,
                    updatedAt = now,
                    dueAt = dueAt,
                    somedaySince = if (dueAt == null) now else null,
                )
                runCatching { store.update { LaterLogic.add(it, item) } }.isSuccess
            }
            close(if (ok) R.string.later_saved else R.string.later_save_failed)
        }
    }

    private fun read(intent: Intent): LaterDraft? {
        if (intent.action != Intent.ACTION_SEND) return null
        val stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        if (stream != null) {
            if (!LaterLogic.isAcceptableSource(stream.scheme, stream.authority, packageName)) return null
            val mime = contentResolver.getType(stream) ?: intent.type
            val kind = LaterLogic.kindOfMime(mime)
            if (kind != null) {
                val (name, size) = nameAndSize(stream)
                if (size != null && size > LaterLogic.MAX_FILE_BYTES) return null
                val fallback = getString(if (kind == LaterKind.PDF) R.string.later_kind_pdf else R.string.later_kind_image)
                return LaterDraft(kind, LaterLogic.cleanLine(name).ifEmpty { fallback }, source = stream, mime = mime)
            }
        }
        val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT) ?: intent.getCharSequenceExtra(Intent.EXTRA_TITLE)
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: return null
        val parsed = LaterLogic.parseShared(subject?.toString(), text.toString()) ?: return null
        return LaterDraft(parsed.kind, parsed.title, parsed.content)
    }

    private fun nameAndSize(uri: Uri): Pair<String?, Long?> = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (!it.moveToFirst()) return@use null
            val name = it.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { i -> i >= 0 }?.let(it::getString)
            val size = it.getColumnIndex(OpenableColumns.SIZE).takeIf { i -> i >= 0 && !it.isNull(i) }?.let(it::getLong)
            name to size
        }
    }.getOrNull() ?: (null to null)
}
