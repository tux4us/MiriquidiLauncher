// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.tux4us.miriquidilauncher.MainActivity
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.scopes.ScopeVisibilityStore
import io.github.tux4us.miriquidilauncher.ui.DefaultHiddenScopeNames
import io.github.tux4us.miriquidilauncher.ui.NetworkScopeNames
import io.github.tux4us.miriquidilauncher.ui.Scope
import io.github.tux4us.miriquidilauncher.ui.ScopeNames
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/** Plant die stündliche Prüfung (das System darf sie bei Energiesparmodi verschieben). */
object WeatherNotifyScheduler {
    private const val UNIQUE = "weather_notify"

    fun apply(context: Context, enabled: Boolean) {
        val manager = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            manager.cancelUniqueWork(UNIQUE)
            return
        }
        val request = PeriodicWorkRequestBuilder<WeatherNotifyWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        manager.enqueueUniquePeriodicWork(UNIQUE, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

/**
 * Ruft für den gewählten Ort die Vorhersage ab (ohne Luftqualität, ohne Standortabfrage) und meldet neue Ereignisse.
 * Läuft nur, solange die Wetter-Scope eingeblendet ist; damit gilt auch die Netzwerk-Zustimmung dieser Scope.
 */
class WeatherNotifyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = WeatherStore(applicationContext)
        val settings = store.currentNotify()
        if (!settings.enabled || settings.kinds.isEmpty()) return Result.success()
        val hidden = ScopeVisibilityStore(applicationContext).loadHidden(ScopeNames.toSet(), DefaultHiddenScopeNames, NetworkScopeNames)
        if (Scope.Weather.name in hidden) return Result.success()
        val place = store.currentSelected() ?: return Result.success()
        if (!WeatherNotifier.canNotify(applicationContext)) return Result.success()
        return try {
            val server = runCatching { store.loadServer() }.getOrNull()
            val raw = WeatherRepository().fetch(place, server, includeAir = false)
            val forecast = OpenMeteoParser.parseForecast(raw.forecastJson)
            val sent = store.loadSentAlerts()
            val alerts = WeatherAlerts.evaluate(forecast, forecast.localNow(), settings.kinds, sent)
            if (alerts.isNotEmpty()) {
                val notifier = WeatherNotifier(applicationContext, store.currentUnits())
                alerts.forEach { notifier.show(place, it, forecast.localNow()) }
                store.saveSentAlerts(WeatherAlerts.mergeSent(sent, alerts.map { it.key }))
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.success()
        } catch (e: OpenMeteoParser.ParseException) {
            Result.success()
        }
    }
}

/** Zeigt eine Meldung je Ereignisart; eine neue Meldung derselben Art ersetzt die vorige. */
class WeatherNotifier(context: Context, private val units: WeatherUnits) {
    private val context = context.applicationContext

    fun show(place: GeoPlace, alert: WeatherAlert, now: LocalDateTime) {
        ensureChannel(context)
        val res = context.resources
        val time = timeText(alert.time, now)
        val title = when (alert.kind) {
            AlertKind.RAIN_SOON -> res.getString(R.string.weather_alert_rain, alert.value.toInt().coerceAtLeast(1))
            AlertKind.THUNDER -> res.getString(R.string.weather_alert_thunder, time)
            AlertKind.FROST -> res.getString(
                if (alert.icy) R.string.weather_alert_frost_icy else R.string.weather_alert_frost, time, units.tempShort(alert.value),
            )
            AlertKind.GUST -> res.getString(R.string.weather_alert_gust, units.speedText(alert.value), time)
            AlertKind.HEAT -> res.getString(R.string.weather_alert_heat, units.tempShort(alert.value), time)
        }
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_BASE,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_weather)
            .setContentTitle(title)
            .setContentText(res.getString(R.string.weather_alert_text, place.name.substringBefore(',')))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_BASE + alert.kind.ordinal, notification)
        } catch (e: SecurityException) {
            // Berechtigung wurde zwischenzeitlich entzogen.
        }
    }

    private fun timeText(time: LocalDateTime, now: LocalDateTime): String =
        if (time.toLocalDate() == now.toLocalDate()) time.format(DateTimeFormatter.ofPattern("HH:mm"))
        else time.format(DateTimeFormatter.ofPattern("EEE HH:mm", Locale.getDefault()))

    companion object {
        const val CHANNEL = "weather_alerts"
        private const val NOTIFICATION_BASE = 7100

        fun canNotify(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL) != null) return
            val channel = NotificationChannel(CHANNEL, context.getString(R.string.weather_notify_channel), NotificationManager.IMPORTANCE_DEFAULT)
            channel.description = context.getString(R.string.weather_notify_channel_desc)
            manager.createNotificationChannel(channel)
        }
    }
}
