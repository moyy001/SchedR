package com.schedule.rachelding.notify

import android.app.NotificationManager
import android.app.NotificationChannel
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.schedule.rachelding.MainActivity
import com.schedule.rachelding.R
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.CourseAdjustmentStore
import com.schedule.rachelding.data.local.canNotify
import com.schedule.rachelding.data.local.checkText
import com.schedule.rachelding.data.local.nextWake
import com.schedule.rachelding.data.local.schoolMorning
import com.schedule.rachelding.data.model.clockText
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** 复用系统闹钟和已有的开机恢复入口，不与上课开关、通道、通知 ID 或静音记忆共用。 */
internal object WakeReminder {
    const val ACTION = "com.schedule.rachelding.SCHOOL_WAKE"
    const val CHANNEL = "school_wake_v1"
    private const val ID = 8460
    private const val ARMED = "armed_millis"
    private const val DELIVERED = "sent_epoch_day"

    private fun operation(app: Context) = PendingIntent.getBroadcast(
        app, ID, Intent(app, ClassNoticeReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** 调用方持有 ClassLiveScheduler 的锁，避免恰好在 06:10 回前台和广播重复发送。 */
    fun sync(app: Context, settings: AppSettings) {
        val prefs = app.getSharedPreferences("school_wake", Context.MODE_PRIVATE)
        val armedMs = prefs.getLong(ARMED, -1L)
        if (!settings.wakeReminderEnabled || !settings.campusMode || !ClassLiveUpdates.canPostNotifications(app)) {
            if (armedMs != -1L) {
                ClassLiveAlarms.schedule(app, operation(app), null)
                prefs.edit().remove(ARMED).commit()
            }
            if (prefs.contains(DELIVERED)) ClassLiveUpdates.cancel(app, ID)
            return
        }
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "起床提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "有上午课或早操的日子，按学校作息提醒一次"
                    enableVibration(true)
                    setShowBadge(false)
                },
            )
        }
        if (ClassLiveUpdates.channelBlocked(app, CHANNEL)) {
            ClassLiveAlarms.schedule(app, operation(app), null)
            prefs.edit().remove(ARMED).commit()
            return
        }
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        val date = now.toLocalDate()
        val changes = CourseAdjustmentStore(app).load()
        val last = prefs.getLong(DELIVERED, Long.MIN_VALUE)
        val armed = armedMs.takeIf { it > 0 }?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone) }
        val due = if (armed != null && armed.toLocalDate() == date && now >= armed)
            settings.schoolMorning(date, changes)?.takeIf { it.canNotify(now, armed, last) } else null
        // 先预排下一次。即使通知被系统拦截，也不会造成后续早晨全部丢失。
        val next = settings.nextWake(now, changes, last)?.atZone(zone)?.toInstant()?.toEpochMilli()
        ClassLiveAlarms.schedule(app, operation(app), next)
        prefs.edit().putLong(ARMED, next ?: -1L).commit()
        if (due == null) return

        val open = PendingIntent.getActivity(
            app, ID, Intent(app, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = settings.wakeCopy(
            date, changes, due.firstCheck.checkText(if (due.plan.run) "跑操集合" else "到班"),
        )
        val notification = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_class)
            .setContentTitle("该起床了 · ${clockText(due.wake)}")
            .setContentText(text.substringBefore('\n'))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setTimeoutAfter(20 * 60_000L)
            .build()
        try {
            NotificationManagerCompat.from(app).notify(ID, notification)
            prefs.edit().putLong(DELIVERED, date.toEpochDay()).commit()
        } catch (_: SecurityException) {
            // 系统可在授权检查之后撤销通知权限，不影响下一次课程排程。
        }
    }
}
