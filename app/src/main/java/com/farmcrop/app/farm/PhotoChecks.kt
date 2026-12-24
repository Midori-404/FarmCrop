package com.farmcrop.app.farm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.farmcrop.app.CheckActivity
import com.farmcrop.app.FarmCropApp
import com.farmcrop.app.R
import com.farmcrop.app.data.CheckStatus
import com.farmcrop.app.data.DeviceMode
import com.farmcrop.app.data.PhotoCheck
import com.farmcrop.app.data.Punch
import com.farmcrop.app.data.Settings
import com.farmcrop.app.data.Store
import com.farmcrop.app.data.Worker
import com.farmcrop.app.data.ZONE
import com.farmcrop.app.data.instant
import com.farmcrop.app.data.today
import com.farmcrop.app.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random

/** Checks that ring on this phone and are not answered yet. Kept on the phone until done or missed. */
const val OPEN_CHECKS = "open_checks"

/**
 * The day's random times. Always the same for a day and phone, so a restart does not change them.
 * Each falls in its own part of the workday, at least 30 minutes apart when the day is long enough.
 */
fun checkTimes(day: LocalDate, secret: Long, settings: Settings): List<Instant> {
    val start = day.atTime(LocalTime.parse(settings.workStart)).atZone(ZONE).toInstant()
    val end = day.atTime(LocalTime.parse(settings.workEnd)).atZone(ZONE).toInstant().minusSeconds(settings.checkLimitMinutes * 60L)
    val part = if (settings.checksPerDay == 0) 0 else Duration.between(start, end).seconds / settings.checksPerDay
    if (part <= 0) return emptyList()
    val random = Random(secret + day.toEpochDay())
    val gap = minOf(1800, part / 2)
    return List(settings.checksPerDay) { start.plusSeconds(it * part + random.nextLong(part - gap)) }
}

fun nextCheck(now: Instant, secret: Long, settings: Settings): Instant? =
    (0L..1L).flatMap { checkTimes(today(now).plusDays(it), secret, settings) }.firstOrNull { it > now }

fun deadline(check: PhotoCheck, settings: Settings): Instant = instant(check.scheduledAt).plusSeconds(settings.checkLimitMinutes * 60L)

/** Opens a check for everyone who is clocked in. */
suspend fun openChecks(store: Store, now: Instant): List<PhotoCheck> {
    val punches = store.list<Punch>("attendance")
    return store.list<Worker>("workers").filter { it.active && isClockedIn(lastPunch(punches, it.id), now) }
        .map { PhotoCheck(workerId = it.id, workDate = today(now).toString(), scheduledAt = now.toString()) }
        .onEach { store.saveDraft(OPEN_CHECKS, it.id, it) }
}

/** Marks unanswered checks as missed once their time is up. Returns the ones still open. */
suspend fun closeChecks(store: Store, now: Instant): List<PhotoCheck> {
    val settings = store.settings()
    // An answered check only waits for its GPS; it gets a minute more and is never turned into a missed one.
    val (due, open) = store.list<PhotoCheck>(OPEN_CHECKS)
        .partition { deadline(it, settings).plusSeconds(if (it.respondedAt == null) 0 else 60) <= now }
    due.forEach { finishCheck(store, if (it.respondedAt == null) it.copy(status = CheckStatus.MISSED) else it) }
    return open.filter { it.respondedAt == null }
}

suspend fun finishCheck(store: Store, check: PhotoCheck) {
    store.save("photo_checks", check.id, check, photo = check.photoPath)
    store.database.rowDao().delete(OPEN_CHECKS, check.id)
}

/** Rings like an alarm, also with the screen off. Farm phone only. */
class CheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as FarmCropApp
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (app.settings.deviceMode != DeviceMode.FARM) return@launch
                val now = Instant.now()
                val open = closeChecks(app.store, now)
                if (intent.action == RING || intent.action == TEST) {
                    val limit = Duration.ofMinutes(app.store.settings().checkLimitMinutes.toLong())
                    val opened = openChecks(app.store, now)
                    if (opened.isNotEmpty() || intent.action == TEST) {
                        notify(app, limit)
                        // One second later, so that the time is surely up.
                        setAlarm(app, DEADLINE, now.plus(limit).plusSeconds(1))
                    }
                } else if (open.isEmpty()) {
                    stopRinging(app)
                }
                schedule(app)
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        private const val RING = "com.farmcrop.app.RING"
        private const val TEST = "com.farmcrop.app.TEST"
        private const val DEADLINE = "com.farmcrop.app.DEADLINE"
        private const val CHANNEL = "photo_check"
        private const val NOTIFICATION = 1

        /** Sets the next random check. Call it when the app opens and when the settings change. */
        suspend fun schedule(app: FarmCropApp) {
            if (app.settings.deviceMode != DeviceMode.FARM) return
            val next = nextCheck(Instant.now(), app.settings.checkSecret, app.store.settings())
            if (next != null) setAlarm(app, RING, next) else alarms(app).cancel(intent(app, RING))
        }

        fun test(context: Context) = setAlarm(context, TEST, Instant.now().plusSeconds(120))

        fun stopRinging(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION)

        private fun alarms(context: Context) = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        private fun intent(context: Context, action: String) = PendingIntent.getBroadcast(
            context, 0, Intent(context, CheckReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // Not setAlarmClock: that would show the secret time in the status bar.
        private fun setAlarm(context: Context, action: String, at: Instant) = try {
            alarms(context).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent(context, action))
        } catch (_: SecurityException) {
            // Exact alarms were switched off for this app: ring a little late rather than never.
            alarms(context).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent(context, action))
        }

        @SuppressLint("MissingPermission") // canNotify checks it
        private fun notify(context: Context, limit: Duration) {
            val channel = NotificationChannel(CHANNEL, t("Photo check"), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
                )
                enableVibration(true)
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, CheckActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(t("Photo check"))
                .setContentText(t("Everyone clocked in: take your photo now."))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setContentIntent(open)
                .setFullScreenIntent(open, true)
                .setOngoing(true)
                .setTimeoutAfter(limit.toMillis())
                .build()
            // Keeps ringing until someone answers.
            notification.flags = notification.flags or Notification.FLAG_INSISTENT
            if (canNotify(context)) NotificationManagerCompat.from(context).notify(NOTIFICATION, notification)
        }
    }
}

fun canNotify(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()
