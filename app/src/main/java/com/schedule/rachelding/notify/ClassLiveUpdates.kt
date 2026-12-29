package com.schedule.rachelding.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.schedule.rachelding.R

/**
 * 上课提醒的通知外观：Android 16+ 原生实况（灵动岛胶囊 + 进度 + 倒计时）
 * 与低版本常驻进度通知的统一封装。做法对齐铁大通（LiveUpdates）。
 *
 *  - API 36+（Android 16 / Baklava）：平台 [Notification.Builder] + [Notification.ProgressStyle]
 *    + `android.requestPromotedOngoing` + `setShortCriticalText` + 倒计时 Chronometer；
 *    没有拿到系统实况权限时自动降级为常驻进度通知。
 *  - API 26–35：标准 NotificationCompat 常驻进度通知，保留倒计时与「知道了」。
 *
 * 两个通道：
 *  - [CHANNEL_LIVE]：高优先级、带声音震动，给「课前窗口」「上课中」的实况与到点提醒；
 *  - [CHANNEL_STANDBY]：低优先级、完全静音，给短课间、放学和休息提示；
 *  - 仅课前窗口第一次响，后续进度每整分钟更新都走 `silentUpdate`（不重复响）。
 */
object ClassLiveUpdates {

    const val CHANNEL_LIVE = "class_live_island"
    const val CHANNEL_STANDBY = "class_notice_standby"

    /** Android 16 Promoted Ongoing 请求扩展键。 */
    const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    const val MAX_CHIP_TEXT_CHARS = 7

    data class Payload(
        val channelId: String,
        val title: String,
        val body: String,
        val subText: String,
        /** 胶囊短文本（≤7 字），仅 API 36 使用。 */
        val shortChipText: String = "",
        /** 0..100；null 表示不画进度条（NEXT / IDLE 的纯文字常驻）。 */
        val progress: Int? = null,
        /** 进度条 / 图标与胶囊的强调色。 */
        val accentColor: Int,
        /** 未来目标时间戳（毫秒）：> now 时启用系统原生倒计时 Chronometer。 */
        val countdownTargetMs: Long = 0L,
        val expiresAtMs: Long,
        val category: String = Notification.CATEGORY_REMINDER,
        /** true = 静音更新（不再次响铃震动）。 */
        val silentUpdate: Boolean = false,
        /** true = 走实况/灵动岛（API 36 可用时）；false = 只走常驻纯文字通知。 */
        val live: Boolean = false,
        val contentIntent: PendingIntent,
        val dismissIntent: PendingIntent? = null,
        val dismissLabel: String = "知道了",
        /** 系统也会在超时后触发删除回调，不能与「知道了」共用同一个动作。 */
        val removalIntent: PendingIntent? = null,
        val lessonName: String = "",
        val nextBellStartsClass: Boolean = false,
        val oneShot: Boolean = false,
    )

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        if (manager.getNotificationChannel(CHANNEL_LIVE) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_LIVE,
                    "上课提醒 · 实况/灵动岛",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "课前窗口与上课中的实况通知（灵动岛/锁屏倒计时），仅课前响铃震动"
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    enableVibration(true)
                    setShowBadge(false)
                },
            )
        }

        if (manager.getNotificationChannel(CHANNEL_STANDBY) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_STANDBY,
                    "课程通知",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "静音显示下节课、放学和晚自习结束提示"
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                },
            )
        }
    }

    fun supportsNativeLiveUpdates(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Some initial Android 16 builds expose the API level but not the promotion permission. */
    @Suppress("DEPRECATION")
    fun hasLiveUpdateFeature(context: Context): Boolean {
        if (!supportsNativeLiveUpdates()) return false
        return runCatching {
            // This constant isn't part of the base Android 36 SDK's Manifest stubs.
            context.packageManager.getPermissionInfo("android.permission.POST_PROMOTED_NOTIFICATIONS", 0)
        }.isSuccess
    }

    /** Android 16+ 系统是否已允许本应用展示实时更新（灵动岛胶囊）。低版本恒 false。 */
    fun canPostPromotedLiveUpdates(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching { manager.canPostPromotedNotifications() }.getOrDefault(false)
    }

    /** 跳系统「实况通知 / 实时更新」权限页；ROM 没这页就退回应用通知设置。 */
    fun openLiveUpdateSettings(context: Context) = openNotificationSettings(context, promotion = true)

    // App-wide permission and an individual notification category are independent.
    // A channel which hasn't been created yet is not a user-blocked channel.
    fun channelBlocked(context: Context, channelId: String): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.getNotificationChannel(channelId)?.importance == NotificationManager.IMPORTANCE_NONE
    }

    fun openNotificationSettings(context: Context, promotion: Boolean = false, channelId: String? = null) {
        val candidates = buildList {
            if (channelId != null) {
                add(
                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, channelId),
                )
            }
            if (promotion && supportsNativeLiveUpdates()) {
                add(
                    Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
            add(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
            add(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", context.packageName, null)),
            )
        }
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
    }

    fun sanitizeChipText(raw: String): String = raw.trim().take(MAX_CHIP_TEXT_CHARS)

    fun post(
        context: Context,
        notifyId: Int,
        payload: Payload,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!canPostNotifications(context) || payload.expiresAtMs <= nowMs) return false
        ensureChannels(context)
        // notify() need not throw for a blocked channel. Don't consume the one-shot alert.
        if (channelBlocked(context, payload.channelId)) return false
        val manager = NotificationManagerCompat.from(context)
        val plainMode = payload.live && NoticeCheck.plainMode(context)
        val caption = lessonCopy(
            payload.title, payload.body, payload.lessonName, payload.nextBellStartsClass,
            payload.countdownTargetMs, nowMs, payload.live, plainMode,
        )
        val display = payload.copy(title = caption.title, body = caption.body)
        if (payload.live && !plainMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
            canPostPromotedLiveUpdates(context)
        ) {
            try {
                manager.notify(notifyId, buildApi36LiveUpdate(context, display, nowMs))
                return true
            } catch (_: RuntimeException) {
                // ROM 声明支持实况但拒绝构建/发布 —— 落到常驻通知
            }
        }
        return runCatching {
            manager.notify(notifyId, buildLegacyOngoing(context, display, nowMs, plainMode))
        }.isSuccess
    }

    fun cancel(context: Context, notifyId: Int) {
        runCatching { NotificationManagerCompat.from(context).cancel(notifyId) }
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.BAKLAVA)
    private fun buildApi36LiveUpdate(context: Context, payload: Payload, nowMs: Long): Notification {
        val builder = Notification.Builder(context, payload.channelId)
            .setSmallIcon(R.drawable.ic_stat_class)
            .setColor(payload.accentColor)
            .setContentTitle(payload.title)
            .setContentText(payload.body)
            .setSubText(payload.subText)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(payload.silentUpdate)
            .setCategory(payload.category)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(payload.contentIntent)
            .setTimeoutAfter((payload.expiresAtMs - nowMs).coerceAtLeast(1L))

        // setOnlyAlertOnce does not silence a first post after a reboot or a late
        // alarm. Use the same group-child rule as NotificationCompat.setSilent:
        // no summary, no secondary channel, no override of the user's channel.
        if (payload.silentUpdate) {
            builder.setGroup("schedr.class.live.quiet")
                .setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
        }

        val progress = payload.progress
        if (progress != null) {
            val clamped = progress.coerceIn(0, 100)
            val style = Notification.ProgressStyle()
                .setStyledByProgress(true)
                .setProgress(clamped)
            style.setProgressSegments(
                listOf(Notification.ProgressStyle.Segment(100).setColor(payload.accentColor)),
            )
            style.setProgressTrackerIcon(Icon.createWithResource(context, R.drawable.ic_live_tracker))
            builder.setStyle(style)
        }

        // Short critical text takes precedence over the system chronometer.
        // Do not pass even an empty string while counting down. The expanded
        // notification still contains the room, section and total progress.
        chipOverride(payload.shortChipText, payload.countdownTargetMs, nowMs)
            ?.let { builder.setShortCriticalText(it) }

        if (payload.countdownTargetMs > nowMs) {
            builder
                .setWhen(payload.countdownTargetMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        } else {
            builder.setShowWhen(false)
        }

        if (payload.live) {
            builder.addExtras(Bundle().apply {
                putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
            })
        }

        payload.removalIntent?.let { builder.setDeleteIntent(it) }
        payload.dismissIntent?.let { intent ->
            builder.addAction(Notification.Action.Builder(null, payload.dismissLabel, intent).build())
        }
        return builder.build()
    }

    private fun buildLegacyOngoing(context: Context, payload: Payload, nowMs: Long, plainMode: Boolean): Notification {
        val builder = NotificationCompat.Builder(context, payload.channelId)
            .setSmallIcon(R.drawable.ic_stat_class)
            .setColor(payload.accentColor)
            .setContentTitle(payload.title)
            .setContentText(payload.body)
            .setSubText(payload.subText.takeIf { it.isNotBlank() })
            .setOngoing(!plainMode && !payload.oneShot)
            .setAutoCancel(payload.oneShot)
            .setOnlyAlertOnce(payload.silentUpdate)
            .setCategory(payload.category)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setTimeoutAfter((payload.expiresAtMs - nowMs).coerceAtLeast(1L))
            .setContentIntent(payload.contentIntent)

        if (payload.oneShot || (payload.live && !plainMode && payload.lessonName.isNotBlank())) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(payload.body))
        }
        if (payload.silentUpdate) builder.setSilent(true)
        val progress = payload.progress
        if (progress != null) {
            builder.setProgress(100, progress.coerceIn(0, 100), false)
        }
        if (payload.countdownTargetMs > nowMs) {
            builder
                .setWhen(payload.countdownTargetMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        } else {
            builder.setShowWhen(false)
        }
        payload.removalIntent?.let { builder.setDeleteIntent(it) }
        payload.dismissIntent?.let { intent ->
            builder.addAction(0, payload.dismissLabel, intent)
        }
        return builder.build()
    }
}
