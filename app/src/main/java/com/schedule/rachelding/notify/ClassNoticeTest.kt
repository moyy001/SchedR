package com.schedule.rachelding.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.schedule.rachelding.data.local.AppSettings

/**
 * 「上课提醒 → 测试通知」：按当前设置造几种状态各发一条演示通知。
 *
 * 用独立通知 ID（[ClassLiveScheduler.NOTIFICATION_ID_TEST]），10 分钟后自动消失，
 * 不碰真实提醒的「已响过 / 知道了」记忆，也不改闹钟。
 */
object ClassNoticeTest {

    enum class Demo(val label: String) {
        BEFORE("课前提醒"),
        ONGOING("正在上课"),
        NEXT("下一节"),
        IDLE("今天没有课了");

        val channelId: String get() = when (this) {
            BEFORE, ONGOING -> ClassLiveUpdates.CHANNEL_LIVE
            NEXT, IDLE -> ClassLiveUpdates.CHANNEL_STANDBY
        }
    }

    fun post(context: Context, demo: Demo, settings: AppSettings): Boolean {
        val app = context.applicationContext
        val nowMs = System.currentTimeMillis()
        val advance = settings.classReminderAdvanceMinutes.takeIf { it in 5..30 && it % 5 == 0 } ?: 20
        val today = java.time.LocalDate.now()
        fun firstBell(date: java.time.LocalDate) = settings.periodTimes(date).first().startText()
        val accentNormal = 0xFF174B8E.toInt()
        val accentWarn = 0xFFE67E22.toInt()

        var title: String
        var body: String
        var sub: String
        var chip = ""
        var progress: Int? = null
        var countdownTarget = 0L
        var live = false
        var accent = accentNormal

        when (demo) {
            Demo.BEFORE -> {
                val start = nowMs + advance * 60_000L
                title = "即将上课 · $advance 分钟后"
                body = "高等数学（演示） · 教一楼 A101 · 还有 $advance 分钟"
                sub = "课前提醒"
                chip = "${advance}分后"
                progress = 35
                countdownTarget = start
                live = true
                accent = if (advance <= 5) accentWarn else accentNormal
            }
            Demo.ONGOING -> {
                val end = nowMs + 25 * 60_000L
                title = "正在上课 · 高等数学（演示）"
                body = "教一楼 A101 · 第 1/2 节 · 还有 25 分钟本节下课"
                sub = "正在上课"
                chip = "上课中"
                progress = 45
                countdownTarget = end
                live = true
            }
            Demo.NEXT -> {
                title = "下一节 · 高等数学（演示）"
                body = "${firstBell(today)} · 教一楼 A101 · 测试"
                sub = "下一节"
            }
            Demo.IDLE -> {
                title = "今天没有课了"
                body = "明天 ${firstBell(today.plusDays(1))} · 高等数学（演示） · 教一楼 A101"
                sub = "课程通知"
            }
        }

        val payload = ClassLiveUpdates.Payload(
            channelId = demo.channelId,
            title = title,
            body = body,
            subText = sub,
            shortChipText = chip,
            lessonName = if (live) "高等数学（演示）" else "",
            nextBellStartsClass = demo == Demo.BEFORE,
            progress = progress,
            accentColor = accent,
            countdownTargetMs = countdownTarget,
            expiresAtMs = minOf(nowMs + 10 * 60_000L, countdownTarget.takeIf { it > nowMs } ?: Long.MAX_VALUE),
            silentUpdate = demo == Demo.ONGOING,
            live = live,
            contentIntent = contentIntent(app),
            dismissIntent = ClassLiveScheduler.dismissIntent(app, "", ClassLiveScheduler.NOTIFICATION_ID_TEST),
            dismissLabel = "知道了",
        )
        return ClassLiveUpdates.post(app, ClassLiveScheduler.NOTIFICATION_ID_TEST, payload, nowMs)
    }

    private fun contentIntent(context: Context): PendingIntent {
        val open = Intent(context, com.schedule.rachelding.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context, 1, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
