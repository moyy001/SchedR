package com.schedule.rachelding.notify

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.aggapp.app.ExpressSettings
import com.aggapp.app.ui.PickupReminderWorker
import com.schedule.rachelding.MainActivity
import com.schedule.rachelding.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Called only for this app's own process, in the same boot and after a newer process start.
internal fun matchesProbeLaunch(
    bookedNs: Long, nowNs: Long, launchNs: Long?, pid: Int, ownPid: Int,
): Boolean = if (bookedNs > 0 && launchNs != null && launchNs > 0) {
    launchNs > bookedNs && launchNs <= nowNs
} else {
    pid > 0 && pid == ownPid
}

/** Explicit, one-shot checks. Never read other apps' notifications or save any course/order text. */
internal object NoticeCheck {
    enum class Target(val id: Int, val channel: String, val label: String) {
        COURSE(8404, ClassLiveUpdates.CHANNEL_LIVE, "课程"),
        PARCEL(8405, PickupReminderWorker.CHANNEL, "快递"),
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val WAIT = 60_000L
    private const val ACTION = "com.schedule.rachelding.NOTICE_CHECK"
    private fun prefs(app: Context) = app.getSharedPreferences("notice_checks", Context.MODE_PRIVATE)
    private fun clock(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("MM-dd HH:mm:ss"))

    fun plainMode(app: Context) = prefs(app).getBoolean("plain", false)
    fun setPlainMode(app: Context, value: Boolean) {
        prefs(app).edit().putBoolean("plain", value).apply()
        ClassLiveScheduler.requestSync(app)
    }

    fun openAppSettings(app: Context) {
        val uri = Uri.fromParts("package", app.packageName, null)
        runCatching { app.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { ClassLiveAlarms.openBatterySettings(app) }
    }

    fun backgroundRestricted(app: Context): Boolean = Build.VERSION.SDK_INT >= 28 &&
        runCatching { app.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true }.getOrDefault(false)

    // A swipe is not proof of force-stop. Only report a stopped state if Android confirms it
    // for a process that actually started after the test was booked.
    private fun stoppedSince(app: Context, bookedAt: Long, bookedNs: Long): Boolean {
        if (Build.VERSION.SDK_INT < 35 || Process.getStartElapsedRealtime() <= bookedAt) return false
        return runCatching {
            // Android 17 can return pid=0 for an otherwise complete cold-start record.
            // Compare the OS monotonic launch timestamp to this specific check, not the PID alone.
            val process = android.app.Application.getProcessName()
            val nowNs = System.nanoTime()
            app.getSystemService(ActivityManager::class.java)?.getHistoricalProcessStartReasons(8)
                ?.any { start ->
                    start.processName == process && start.wasForceStopped() && matchesProbeLaunch(
                        bookedNs, nowNs,
                        start.startupTimestamps[android.app.ApplicationStartInfo.START_TIMESTAMP_LAUNCH],
                        start.pid, Process.myPid(),
                    )
                } == true
        }.getOrDefault(false)
    }

    private fun problem(app: Context, channel: String): String? = when {
        channel == Target.PARCEL.channel && !ExpressSettings.notifyEnabled(app) -> "取件码提醒未开启"
        !ClassLiveUpdates.canPostNotifications(app) -> "系统通知未授权"
        ClassLiveUpdates.channelBlocked(app, channel) -> "该通知分类已关闭"
        Build.VERSION.SDK_INT >= 29 && runCatching {
            app.getSystemService(NotificationManager::class.java)?.areNotificationsPaused() == true
        }.getOrDefault(false) -> "系统已暂停应用通知"
        else -> null
    }

    /** notify() returning does not prove the system kept the notification or displayed a banner. */
    private suspend fun receipt(app: Context, id: Int, channel: String, since: Long): String {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return "无法读取系统状态"
        for (wait in listOf(350L, 1100L)) {
            delay(wait)
            val matched = runCatching {
                nm.activeNotifications.any {
                    it.id == id && it.notification.channelId == channel && it.postTime >= since
                }
            }.getOrNull() ?: return "系统不允许核对通知"
            if (matched) return "系统已收录，请下拉通知栏查看"
        }
        return problem(app, channel) ?: "未查到新通知，可能已清除，请检查通知分类"
    }

    fun checkNow(context: Context, id: Int, channel: String, since: Long) {
        val app = context.applicationContext
        scope.launch {
            val message = receipt(app, id, channel, since)
            withContext(Dispatchers.Main) { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
        }
    }

    private fun operation(app: Context, target: Target, token: Long) = PendingIntent.getBroadcast(
        app, target.id, Intent(app, NoticeCheckReceiver::class.java).setAction(ACTION)
            .putExtra("id", target.id).putExtra("token", token),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    data class Report(val message: String, val pending: Boolean = false)

    fun read(app: Context, target: Target): Report {
        val p = prefs(app)
        val key = target.name
        val due = p.getLong(key, 0)
        if (due == 0L) return Report("1 分钟后发普通通知，可在清理后回来查看")
        val result = p.getString("$key.result", null)
        if (result != null) return Report(result)
        val token = p.getLong("$key.token", 0)
        val elapsed = SystemClock.elapsedRealtime() - token
        if (elapsed < 0L || boot(app) != p.getInt("$key.boot", -1)) return Report("设备已重启，请重新测试")
        if (stoppedSince(app, token, p.getLong("$key.nano", 0))) {
            return Report("系统报告应用曾被停止，请检查后台自启动并重新测试")
        }
        if (elapsed < WAIT + 5_000L) return Report("预计 ${clock(due)} 提醒，请退出后等待", true)
        return Report("${clock(due)} 后没有收到回执，系统可能延迟或限制了后台运行")
    }

    private fun boot(app: Context) = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)

    /** Called from IO. Scheduling a test never opts in to real reminders. */
    @Synchronized fun toggle(app: Context, target: Target): String {
        val manager = app.getSystemService(AlarmManager::class.java) ?: return "系统闹钟不可用"
        val key = target.name
        val p = prefs(app)
        if (read(app, target).pending) {
            manager.cancel(operation(app, target, 0))
            p.edit().remove(key).remove("$key.token").remove("$key.nano").remove("$key.result").remove("$key.boot").commit()
            return "已取消后台测试"
        }
        problem(app, target.channel)?.let { return it }
        if (!ClassLiveAlarms.canScheduleExact(app)) return "请先允许精确闹钟，再开始测试"
        val token = SystemClock.elapsedRealtime()
        val due = System.currentTimeMillis() + WAIT
        if (!p.edit().putLong(key, due).putLong("$key.token", token).putInt("$key.boot", boot(app))
                .putLong("$key.nano", System.nanoTime())
                .remove("$key.result").commit()) return "测试未保存，请重试"
        return try {
            manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, token + WAIT,
                operation(app, target, token))
            "测试已排好，1 分钟后查看通知栏"
        } catch (_: RuntimeException) {
            p.edit().remove(key).remove("$key.token").remove("$key.nano").commit()
            "未能排入闹钟，请检查精确闹钟权限"
        }
    }

    private fun post(app: Context, target: Target) {
        val nm = requireNotNull(app.getSystemService(NotificationManager::class.java))
        if (target == Target.COURSE) ClassLiveUpdates.ensureChannels(app)
        else if (nm.getNotificationChannel(target.channel) == null) {
            nm.createNotificationChannel(NotificationChannel(target.channel, "快递通知",
                NotificationManager.IMPORTANCE_HIGH).apply { description = "包裹到达提醒" })
        }
        val open = PendingIntent.getActivity(app, target.id, Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        val notice = NotificationCompat.Builder(app, target.channel)
            .setSmallIcon(R.drawable.ic_stat_class)
            .setContentTitle("${target.label}后台提醒测试")
            .setContentText("系统已触发 1 分钟测试，不代表实际课程或包裹。")
            .setContentIntent(open).setAutoCancel(true).setTimeoutAfter(600_000L)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        nm.notify(target.id, notice)
    }

    suspend fun receive(app: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val target = Target.entries.firstOrNull { it.id == intent.getIntExtra("id", -1) } ?: return
        val key = target.name
        val token = intent.getLongExtra("token", -1)
        val p = prefs(app)
        fun valid() = token >= 0 && token == p.getLong("$key.token", -1) && !p.contains("$key.result")
        if (!valid()) return
        val time = System.currentTimeMillis()
        val outcome = if (SystemClock.elapsedRealtime() - token > WAIT + 10 * 60_000L) {
            "系统延迟超过 10 分钟，未再发出测试通知"
        } else problem(app, target.channel) ?: runCatching {
            post(app, target)
            receipt(app, target.id, target.channel, time)
        }.getOrElse { "系统拒绝发送测试通知" }
        synchronized(this) {
            if (valid()) p.edit().putString("$key.result", "${clock(time)} 闹钟已触发 · $outcome").commit()
        }
    }
}

class NoticeCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                NoticeCheck.receive(app, intent)
            } finally {
                result.finish()
            }
        }
    }
}
