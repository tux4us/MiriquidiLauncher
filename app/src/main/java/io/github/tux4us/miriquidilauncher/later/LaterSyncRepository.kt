// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import android.content.Context
import io.github.tux4us.miriquidilauncher.feed.FeedStore
import io.github.tux4us.miriquidilauncher.notes.NotesStore
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Verbindet den Abgleich ([LaterSyncEngine]) mit dem Speicher und dem Nextcloud-Zugang. Genutzt wird der Zugang der
 * Notizen, sonst der des FeedReaders; eigene Zugangsdaten speichert „Später“ nicht.
 */
class LaterSyncRepository(context: Context, private val store: LaterStore) {
    private val app = context.applicationContext

    private class Account(val baseUrl: String, val user: String, val password: String)

    private suspend fun account(): Account? =
        NotesStore(app).loadCredentials()?.let { Account(it.baseUrl, it.user, it.password) }
            ?: FeedStore(app).loadCredentials()?.let { Account(it.baseUrl, it.user, it.password) }

    suspend fun hasAccount(): Boolean = account() != null

    private inner class StoreLocal : LaterSyncLocal {
        override suspend fun data(): LaterData = store.current()
        override suspend fun update(change: (LaterData) -> LaterData) = store.update(change)
        override suspend fun fileSize(name: String): Long? = store.fileSize(name)
        override suspend fun readFile(name: String): ByteArray? = store.readFile(name)
        override suspend fun writeFile(name: String, bytes: ByteArray): Boolean = store.writeFile(name, bytes)
    }

    /** Führt einen Abgleich aus und merkt sich den neuen Stand. Fehler werden als [LaterSyncOutcome] gemeldet. */
    suspend fun run(now: Long = System.currentTimeMillis()): LaterSyncOutcome = gate.withLock { runLocked(now) }

    private suspend fun runLocked(now: Long): LaterSyncOutcome {
        val state = store.syncState()
        val account = account() ?: return LaterSyncOutcome.NoAccount
        return try {
            val client = LaterDavClient(account.baseUrl, account.user, account.password)
            client.check()
            val (next, result) = LaterSyncEngine(StoreLocal(), client).run(state, now)
            store.updateSyncState { it.copy(lastSync = next.lastSync, known = next.known) }
            LaterSyncOutcome.Done(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: LaterDavException) {
            if (e.code == 401 || e.code == 403) LaterSyncOutcome.Auth else LaterSyncOutcome.Server(e.code)
        } catch (e: IOException) {
            if (e.message?.startsWith("Methode") == true) LaterSyncOutcome.Unsupported else LaterSyncOutcome.Network
        }
    }

    private companion object {
        /** Gilt für die ganze App: Hintergrundlauf und Abgleich in der Oberfläche laufen nie gleichzeitig. */
        val gate = Mutex()
    }
}
