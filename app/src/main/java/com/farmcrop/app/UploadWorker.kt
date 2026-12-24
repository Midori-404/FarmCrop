package com.farmcrop.app

import android.annotation.SuppressLint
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
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.farmcrop.app.data.Alert
import com.farmcrop.app.data.CloudException
import com.farmcrop.app.data.DeviceMode
import com.farmcrop.app.data.json
import com.farmcrop.app.farm.CheckReceiver
import com.farmcrop.app.farm.canNotify
import kotlinx.serialization.decodeFromString
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Sends waiting records and reads what is new when the phone is online, even if the app is closed. */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FarmCropApp
        val done = app.store.sync()
        // The owner may have changed the work hours.
        CheckReceiver.schedule(app)
        if (app.settings.deviceMode == DeviceMode.OWNER && app.store.cloud.role.value == "owner") showAlerts(app)
        return if (done) Result.success() else Result.retry()
    }

    @SuppressLint("MissingPermission") // canNotify checks it
    private suspend fun showAlerts(app: FarmCropApp) {
        if (!canNotify(app)) return
        val alerts = try {
            json.decodeFromString<List<Alert>>(app.store.cloud.rpc("alerts"))
        } catch (_: IOException) {
            return
        } catch (_: CloudException) {
            return
        }
        val new = alerts.filter { it.alertKey !in app.settings.shownAlerts }
        if (new.isNotEmpty()) {
            app.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel("alerts", t("Alerts"), NotificationManager.IMPORTANCE_DEFAULT))
            // It replaces the previous notification, so the older alerts are listed again below the new ones.
            val lines = (new + alerts).distinct().joinToString("\n") { alertText(it) }
            val open = PendingIntent.getActivity(app, 1, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            NotificationManagerCompat.from(app).notify(
                2,
                NotificationCompat.Builder(app, "alerts").setSmallIcon(R.drawable.ic_notification).setContentTitle("FarmCrop")
                    .setContentText(lines).setStyle(NotificationCompat.BigTextStyle().bigText(lines))
                    .setContentIntent(open).setAutoCancel(true).build(),
            )
        }
        app.settings.shownAlerts = alerts.map { it.alertKey }.toSet()
    }

    companion object {
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<UploadWorker>().setConstraints(online).build()
            // REPLACE: a new record is tried right away instead of waiting out an earlier retry delay.
            WorkManager.getInstance(context).enqueueUniqueWork("upload", ExistingWorkPolicy.REPLACE, request)
        }

        /** Every 15 minutes, the shortest that Android allows. */
        fun scheduleRegular(context: Context) {
            val request = PeriodicWorkRequestBuilder<UploadWorker>(15, TimeUnit.MINUTES).setConstraints(online).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("regular", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

fun alertText(alert: Alert): String {
    val what = when (alert.kind) {
        "absent" -> t("Absent")
        "review" -> t("Waiting for your approval")
        "missed_check" -> t("Missed photo check")
        else -> t("Target not reached")
    }
    return "$what: ${alert.who} ${alert.detail.orEmpty()}".trim()
}
