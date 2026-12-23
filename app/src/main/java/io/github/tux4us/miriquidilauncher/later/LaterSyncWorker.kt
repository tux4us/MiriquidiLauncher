// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Plant den Abgleich von „Später“ im Hintergrund: alle 15 Minuten (Untergrenze von WorkManager), nur mit Netz. Das
 * System darf den Lauf bei Energiesparmodi verschieben. Es gibt weder einen Dauerdienst noch eine Benachrichtigung.
 */
object LaterSyncScheduler {
    private const val UNIQUE = "later_sync"

    fun apply(context: Context, enabled: Boolean) {
        val manager = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            manager.cancelUniqueWork(UNIQUE)
            return
        }
        val request = PeriodicWorkRequestBuilder<LaterSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        manager.enqueueUniquePeriodicWork(UNIQUE, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

/** Führt einen Abgleich aus, wenn er eingeschaltet ist. Fehler werden nicht wiederholt; der nächste Lauf versucht es erneut. */
class LaterSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = LaterStore(applicationContext)
        if (!store.syncState().enabled) return Result.success()
        LaterSyncRepository(applicationContext, store).run()
        return Result.success()
    }
}
