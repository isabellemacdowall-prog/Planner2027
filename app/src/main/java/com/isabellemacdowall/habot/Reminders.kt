package com.isabellemacdowall.habot

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object Scheduler {
    const val ACTION_REMINDER = "com.isabellemacdowall.habot.REMINDER"
    const val ACTION_TICK = "com.isabellemacdowall.habot.TICK"
    private const val TICK_CODE = 9000

    private fun am(ctx: Context) = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun reminderIntent(ctx: Context, id: Int) = PendingIntent.getBroadcast(
        ctx, id, Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_REMINDER).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun nextTime(r: Reminder, now: LocalDateTime = LocalDateTime.now()): Long {
        var t = now.toLocalDate().atTime(r.hour, r.minute)
        if (!t.isAfter(now)) t = t.plusDays(1)
        return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    fun canExact(ctx: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am(ctx).canScheduleExactAlarms()

    private fun set(ctx: Context, at: Long, pi: PendingIntent) {
        val am = am(ctx)
        try {
            if (canExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun scheduleOne(ctx: Context, r: Reminder) {
        val pi = reminderIntent(ctx, r.id)
        if (r.enabled) set(ctx, nextTime(r), pi) else am(ctx).cancel(pi)
    }

    fun cancel(ctx: Context, id: Int) = am(ctx).cancel(reminderIntent(ctx, id))

    /** Habot's widgets change mood at these hours even when no reminder fires. */
    private val TICK_HOURS = listOf(0, 6, 12, 15, 17, 21)

    fun scheduleTick(ctx: Context) {
        val now = LocalDateTime.now()
        val next = TICK_HOURS.map { h -> now.toLocalDate().atTime(h, 0, 5) }.plus(now.toLocalDate().plusDays(1).atTime(0, 0, 5))
            .first { it.isAfter(now) }
        val pi = PendingIntent.getBroadcast(
            ctx, TICK_CODE, Intent(ctx, ActionReceiver::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        am(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi)
    }

    fun scheduleAll(ctx: Context) {
        Store.reminders(ctx).forEach { scheduleOne(ctx, it) }
        scheduleTick(ctx)
        FeedWorker.schedule(ctx)
    }
}

object Notifier {
    const val CHANNEL = "reminders"
    const val NOTIF_ID = 42

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Check-in reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Habot's reminders to log your habits"
            })
        }
    }

    fun canPost(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun show(ctx: Context, r: Reminder) {
        if (!canPost(ctx)) return
        ensureChannel(ctx)
        val s = Store.settings(ctx)
        val mood = Poses.habitMood(ctx)
        val open = PendingIntent.getActivity(
            ctx, 1, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val water = PendingIntent.getBroadcast(
            ctx, 2, Intent(ctx, ActionReceiver::class.java).setAction(ActionReceiver.ADD_WATER).putExtra("fromNotification", true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_habot)
            .setContentTitle(r.label)
            .setContentText(r.message)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "+${s.waterStep} ml water", water)
            .addAction(0, "Open", open)
        if (s.habotInNotifications) {
            val bmp = BitmapFactory.decodeResource(ctx.resources, Poses.habitPose(ctx, mood))
            if (bmp != null) {
                b.setLargeIcon(bmp)
                b.setStyle(NotificationCompat.BigPictureStyle().bigPicture(bmp).bigLargeIcon(null as android.graphics.Bitmap?).setSummaryText(r.message))
            }
        } else {
            b.setStyle(NotificationCompat.BigTextStyle().bigText(r.message))
        }
        try {
            NotificationManagerCompat.from(ctx).notify(NOTIF_ID, b.build())
        } catch (e: SecurityException) { }
    }

    fun test(ctx: Context) = show(ctx, Reminder(0, "Test from Habot", 0, 0, true, false, "This is how your reminders will look."))
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra("id", -1)
        val r = Store.reminders(ctx).firstOrNull { it.id == id } ?: return
        if (r.enabled && (!r.onlyIfNotLogged || !Store.logged(ctx, LocalDate.now()))) Notifier.show(ctx, r)
        Scheduler.scheduleOne(ctx, r)
        Widgets.updateAll(ctx)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Scheduler.scheduleAll(ctx)
        Widgets.updateAll(ctx)
    }
}

/** Taps on widget and notification buttons. */
class ActionReceiver : BroadcastReceiver() {
    companion object {
        const val ADD_WATER = "com.isabellemacdowall.habot.ADD_WATER"
        const val ADD_WALK = "com.isabellemacdowall.habot.ADD_WALK"
        const val TOGGLE_WORKOUT = "com.isabellemacdowall.habot.TOGGLE_WORKOUT"
        const val REFRESH = "com.isabellemacdowall.habot.REFRESH"
        const val SHEET_PREV = "com.isabellemacdowall.habot.SHEET_PREV"
        const val SHEET_NEXT = "com.isabellemacdowall.habot.SHEET_NEXT"
        const val SHEET_TODAY = "com.isabellemacdowall.habot.SHEET_TODAY"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        val s = Store.settings(ctx)
        when (intent.action) {
            ADD_WATER -> Store.update(ctx) { it.copy(water = (it.water + s.waterStep).coerceAtMost(9999)) }
            ADD_WALK -> Store.update(ctx) { it.copy(walk = (it.walk + s.walkStep).coerceAtMost(999)) }
            TOGGLE_WORKOUT -> Store.update(ctx) { it.copy(workout = !it.workout) }
            Scheduler.ACTION_TICK -> Scheduler.scheduleTick(ctx)
            REFRESH -> FeedWorker.runNow(ctx)
            SHEET_PREV -> Store.setSheetOffset(ctx, Store.sheetOffset(ctx) - 1)
            SHEET_NEXT -> Store.setSheetOffset(ctx, Store.sheetOffset(ctx) + 1)
            SHEET_TODAY -> Store.setSheetOffset(ctx, 0)
        }
        if (intent.getBooleanExtra("fromNotification", false)) NotificationManagerCompat.from(ctx).cancel(Notifier.NOTIF_ID)
        Widgets.updateAll(ctx)
    }
}

/** Downloads the iCal feeds about once an hour, then refreshes the widgets. */
class FeedWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Calendars.refreshFeeds(applicationContext)
        Widgets.updateAll(applicationContext)
        return Result.success()
    }

    companion object {
        private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "feeds", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<FeedWorker>(1, TimeUnit.HOURS).setConstraints(net).build(),
            )
        }

        fun runNow(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                "feeds_now", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<FeedWorker>().setConstraints(net).build(),
            )
        }
    }
}
