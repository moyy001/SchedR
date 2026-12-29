package com.schedule.rachelding.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.core.content.ContextCompat
import com.schedule.rachelding.MainActivity
import com.schedule.rachelding.data.local.CourseAdjustmentStore
import com.schedule.rachelding.data.local.SettingsStore
import com.schedule.rachelding.ui.learning.AfterSchool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

// The silent standby and the promoted card replace the same notification ID. A
// timeout firing at exactly the next alarm can remove the freshly enqueued card.
// This is a cleanup watchdog, not the alarm or the countdown deadline.
internal fun classNotificationExpiry(boundaryMs: Long): Long = boundaryMs + 15_000L

// Android can also send deleteIntent at timeout. A late deletion belongs to
// the expired phase, not to a "知道了" tap for the rest of the course.
internal fun isLiveCardDismissal(action: String?, boundaryMs: Long, nowMs: Long): Boolean =
    action == ClassLiveScheduler.ACTION_DISMISS ||
        (action == ClassLiveScheduler.ACTION_REMOVED && boundaryMs > nowMs)

/**
 * 上课提醒的排程核心（对齐铁大通 CourseLiveIsland 的驱动方式）。
 *
 * 不再常驻前台服务、不再 30 秒轮询：
 *   · 课前与上课两个边界独立排程，最多预排两门课，不依赖上一分钟的进度更新；
 *   · 分钟进度使用不唤醒设备的单独闹钟，待机时把唤醒额度留给真正的提醒；
 *   · 内容仍由 [ClassNotice.compute] 算（数据口径不变），样式走 [ClassLiveUpdates]
 *     （Android 16+ 灵动岛/实况；否则常驻进度通知）。
 *
 * 响铃震动：只在课前窗口开始时响一次；上课、课间、放学与休息提示均静音。
 * 同一阶段的后续每分钟更新静音（silentUpdate）。点「知道了」按 occurrenceKey 记忆（留 24 条），
 * 这一次课不再提醒。
 */
object ClassLiveScheduler {

    const val NOTIFICATION_ID = 8401
    const val NOTIFICATION_ID_TEST = 8402
    const val ACTION_SYNC = "com.schedule.rachelding.CLASS_LIVE_SYNC"
    const val ACTION_DISMISS = "com.schedule.rachelding.CLASS_LIVE_DISMISS"
    internal const val ACTION_REMOVED = "com.schedule.rachelding.CLASS_LIVE_REMOVED"
    internal const val EXTRA_BOUNDARY_MS = "phase_boundary_ms"
    const val EXTRA_OCCURRENCE_KEY = "occurrence_key"
    const val EXTRA_NOTIFY_ID = "notify_id"

    private const val RC_ALARM = 8411
    private const val RC_REFRESH = 8418
    private const val RC_PHASE = 8450
    private const val RC_BRIEF = 8455
    private const val ID_BRIEF = 8471
    internal const val ACTION_REFRESH = "com.schedule.rachelding.CLASS_LIVE_REFRESH"
    private const val RC_DISMISS_BASE = 8420
    private const val COLOR_NORMAL = 0xFF174B8E.toInt()
    private const val COLOR_WARN = 0xFFE67E22.toInt()

    /** Compact island fallback for ROMs that do not render Notification chronometers. */
    private fun islandChip(state: ClassNotice.State, targetMs: Long, nowMs: Long): String {
        if (targetMs <= nowMs) return state.shortText
        val minutes = ((targetMs - nowMs + 59_999L) / 60_000L).coerceAtLeast(1L)
        return when {
            state.kind == ClassNotice.Kind.BEFORE -> "还有${minutes}分"
            state.nextBellStartsClass -> "${minutes}分后上课"
            else -> "剩${minutes}分"
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    // The process can survive a delayed alarm. While a real live card exists,
    // catch up at screen-on / clock tick, but never replay a missed lesson.
    // No persistent service, countdown polling or new permission is involved.
    private val catchUpReceiver = ClassNoticeReceiver()
    private var watchingPhase = false
    private var watchingMinutes = false
    private var phaseDeadlineMs = Long.MAX_VALUE

    private fun watchPhase(app: Context, plan: ClassNotice.Plan) {
        val live = plan.state?.live == true
        // Screen-on can recover a late start even when no live card existed
        // yet. A minute tick is needed only for a live card; check its next
        // progress tick as well as the bell (not just the section end).
        val nextCheck = if (live) {
            listOfNotNull(plan.nextAtMs, plan.state.untilMs, plan.recoveryTarget()).minOrNull()
        } else plan.recoveryTarget()
        phaseDeadlineMs = nextCheck?.takeIf { it > 0 } ?: Long.MAX_VALUE
        val needed = phaseDeadlineMs != Long.MAX_VALUE
        if (needed == watchingPhase && (!needed || watchingMinutes == live)) return
        runCatching {
            if (watchingPhase) {
                app.unregisterReceiver(catchUpReceiver)
                watchingPhase = false
            }
            if (needed) {
                val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply {
                    if (live) addAction(Intent.ACTION_TIME_TICK)
                }
                ContextCompat.registerReceiver(app, catchUpReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                watchingPhase = true
                watchingMinutes = live
            }
        }.onFailure { android.util.Log.w("ClassLive", "Phase recovery receiver unavailable", it) }
    }

    internal suspend fun recoverIfDue(context: Context, target: Long) = mutex.withLock {
        if (target == BoundaryRecovery.expected(context) && System.currentTimeMillis() >= target) {
            syncLocked(context.applicationContext, updateMorning = false, fromWorker = target)
        }
    }

    internal suspend fun catchUpIfLate(context: Context) = mutex.withLock {
        if (System.currentTimeMillis() >= phaseDeadlineMs) {
            syncLocked(context.applicationContext, updateMorning = false)
        }
    }

    fun requestSync(context: Context) {
        val app = context.applicationContext
        scope.launch { runCatching { syncNow(app) } }
    }

    suspend fun syncNow(context: Context) = mutex.withLock { syncLocked(context.applicationContext) }

    internal suspend fun syncCourseAlarm(context: Context) = mutex.withLock {
        syncLocked(context.applicationContext, updateMorning = false)
    }

    private suspend fun syncLocked(app: Context, updateMorning: Boolean = true, fromWorker: Long? = null) {
        // A transient storage failure must not cancel the other registered wake-ups.
        val settings = SettingsStore(app).first()
        // 改作息、前台恢复、开机和起床触发时重算；每分钟的课程进度不反复更换明早的闹钟。
        if (updateMorning) runCatching { WakeReminder.sync(app, settings) }.onFailure {
            android.util.Log.w("SchoolWake", "Could not update morning reminder", it)
        }
        if (!settings.classReminderEnabled) {
            cancelAll(app)
            return
        }
        if (!ClassLiveUpdates.canPostNotifications(app)) {
            cancelAll(app)
            return
        }

        val store = ClassLiveStateStore(app)
        val dismissed = store.dismissedKeys()
        val nowMs = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val plan = smartClassPlan(
            LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zone), settings,
            CourseAdjustmentStore(app).load(), dismissed, zone,
        )
        val state = plan.state
        val next = plan.nextAtMs?.coerceAtLeast(nowMs + 500L)
        // Book the next real alarms before building a notification: rendering failures
        // must not prevent tomorrow's reminder. Same operation replaces its old alarm.
        arm(app, plan, nowMs, fromWorker)
        val quietAfterDismiss = store.consumeJustDismissed()
        // The one-shot summary must neither replace the lesson nor stop its cleanup
        // if a local account store is unavailable.
        val brief = plan.brief
        if (brief != null) {
            runCatching { showBrief(app, brief) }
                .onFailure { android.util.Log.w("ClassLive", "Daily summary unavailable") }
        } else {
            ClassLiveUpdates.cancel(app, ID_BRIEF)
        }

        if (state == null) {
            ClassLiveUpdates.cancel(app, NOTIFICATION_ID)
            return
        }

        val live = state.live &&
            (state.kind == ClassNotice.Kind.BEFORE || state.kind == ClassNotice.Kind.ONGOING)

        if (live) {
            val alertKey = "${state.occurrenceKey}|${state.kind.name}"
            val silent = !state.shouldRing || store.wasAlerted(alertKey)
            val warn = state.remainingMinutes in 0..5
            // 倒计时目标跟着小节走：课前=上课时刻；某节中=本节结束；课间=下一节开始
            val countdownTarget = if (state.kind == ClassNotice.Kind.BEFORE) state.startAtMs
            else state.untilMs.takeIf { it > 0L } ?: state.endAtMs
            val sub = when {
                state.kind == ClassNotice.Kind.BEFORE -> "课前提醒"
                state.shortText == "课间" -> "课间休息"
                else -> "正在上课"
            }
            val payload = ClassLiveUpdates.Payload(
                channelId = ClassLiveUpdates.CHANNEL_LIVE,
                title = state.title,
                body = state.body,
                subText = sub,
                shortChipText = islandChip(state, countdownTarget, nowMs),
                lessonName = state.lessonName,
                nextBellStartsClass = state.nextBellStartsClass,
                progress = state.progress?.let { (it * 100f).toInt().coerceIn(0, 100) },
                accentColor = if (warn) COLOR_WARN else COLOR_NORMAL,
                countdownTargetMs = countdownTarget,
                // Never leave a first-period card up until the end of the entire block.
                expiresAtMs = classNotificationExpiry(countdownTarget),
                silentUpdate = silent,
                live = true,
                contentIntent = contentIntent(app),
                dismissIntent = dismissIntent(app, state.occurrenceKey, NOTIFICATION_ID),
                removalIntent = removalIntent(app, state.occurrenceKey, countdownTarget),
            )
            if (ClassLiveUpdates.post(app, NOTIFICATION_ID, payload, nowMs) && !silent) {
                store.markAlerted(alertKey)
            }
        } else if (!quietAfterDismiss) {
            // 仅在短课间保留下一节提示；午休及夜间不挂常驻卡片。
            val payload = ClassLiveUpdates.Payload(
                channelId = ClassLiveUpdates.CHANNEL_STANDBY,
                title = state.title,
                body = state.body,
                subText = if (state.kind == ClassNotice.Kind.NEXT) "下一节" else "课程通知",
                progress = null,
                accentColor = COLOR_NORMAL,
                expiresAtMs = classNotificationExpiry(next ?: state.startAtMs),
                silentUpdate = true,
                live = false,
                contentIntent = contentIntent(app),
            )
            ClassLiveUpdates.post(app, NOTIFICATION_ID, payload, nowMs)
        } else {
            // 刚点过「知道了」：安静到下一次边界，不再补一条 NEXT/IDLE。
            ClassLiveUpdates.cancel(app, NOTIFICATION_ID)
        }

    }

    // Called under the same mutex for alarms, workers, screen-on and foreground refreshes.
    private suspend fun showBrief(app: Context, brief: CampusBrief) {
        val prefs = app.getSharedPreferences("class_live_state", Context.MODE_PRIVATE)
        val key = "brief_" + brief.type.name
        val last = prefs.getLong(key, Long.MIN_VALUE)
        if (!brief.eligible(System.currentTimeMillis(), last)) return
        if (brief.type == CampusBrief.Type.AFTER_SCHOOL) {
            // A cold receiver can arrive before the first Activity populates entries.
            com.schedule.rachelding.ui.agenda.StudyAgendaStore.restore(app)
        }
        val body = brief.body { AfterSchool.summary(app) } ?: return
        val payload = ClassLiveUpdates.Payload(
            channelId = ClassLiveUpdates.CHANNEL_STANDBY,
            title = brief.title, body = body, subText = "校园提醒",
            accentColor = COLOR_NORMAL, expiresAtMs = brief.expires,
            silentUpdate = true, live = false, contentIntent = contentIntent(app),
            oneShot = true,
        )
        if (ClassLiveUpdates.post(app, ID_BRIEF, payload)) {
            prefs.edit().putLong(key, brief.day.toEpochDay()).commit()
        }
    }

    private fun arm(app: Context, plan: ClassNotice.Plan, nowMs: Long, fromWorker: Long? = null) {
        runCatching { BoundaryRecovery.arm(app, plan, nowMs, fromWorker) }
            .onFailure { android.util.Log.w("ClassLive", "Backup scheduling unavailable", it) }
        val times = plan.wakeAtMs
        val refresh = plan.refreshAtMs
        // A remote term start or last visible lesson may have no following course.
        // Preserve the old wake-up for remote starts, but never wake for every minute.
        val startup = times.isEmpty() && plan.state == null
        repeat(ClassNotice.MAX_WAKE_ALARMS) { slot ->
            val at = if (startup && slot == 0) refresh else times.getOrNull(slot)
            ClassLiveAlarms.schedule(app, alarmIntent(app, RC_ALARM + slot), at?.coerceAtLeast(nowMs + 500L))
        }
        // Each pending intent is independent. Losing a minute tick cannot strand
        // the first period, and a missed recess alarm does not lose the resume alarm.
        repeat(ClassNotice.MAX_PHASE_ALARMS) { slot ->
            ClassLiveAlarms.schedule(
                app, alarmIntent(app, RC_PHASE + slot),
                plan.phaseAtMs.getOrNull(slot)?.coerceAtLeast(nowMs + 500L), wake = true,
            )
        }
        ClassLiveAlarms.schedule(
            app, refreshIntent(app), refresh?.takeUnless { startup }?.coerceAtLeast(nowMs + 500L), wake = false,
        )
        ClassLiveAlarms.schedule(
            app, alarmIntent(app, RC_BRIEF),
            plan.briefAtMs?.coerceAtLeast(nowMs + 500L), wake = true,
        )
        watchPhase(app, plan)
    }

    /** 取消排程与通知（关闭开关 / 清空课表 / 无通知权限时）。 */
    fun cancelAll(context: Context) {
        val app = context.applicationContext
        arm(app, ClassNotice.Plan(null, null), System.currentTimeMillis())
        ClassLiveUpdates.cancel(app, NOTIFICATION_ID)
        ClassLiveUpdates.cancel(app, NOTIFICATION_ID_TEST)
        ClassLiveUpdates.cancel(app, ID_BRIEF)
    }

    /** 通知上的「知道了」/自定义测试通知的关闭。 */
    suspend fun dismissAndResync(context: Context, occurrenceKey: String, notifyId: Int) {
        val app = context.applicationContext
        if (notifyId == NOTIFICATION_ID_TEST) {
            ClassLiveUpdates.cancel(app, NOTIFICATION_ID_TEST)
            return
        }
        mutex.withLock {
            if (occurrenceKey.isNotBlank()) ClassLiveStateStore(app).markDismissed(occurrenceKey)
            ClassLiveUpdates.cancel(app, NOTIFICATION_ID)
            syncLocked(app)
        }
    }

    // ------------------------------------------------------------------ 下一次唤醒

    private fun refreshIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, RC_REFRESH,
            Intent(context, ClassNoticeReceiver::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun alarmIntent(context: Context, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, ClassNoticeReceiver::class.java).setAction(ACTION_SYNC),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun dismissIntent(context: Context, occurrenceKey: String, notifyId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RC_DISMISS_BASE + notifyId,
            Intent(context, ClassNoticeReceiver::class.java)
                .setAction(ACTION_DISMISS)
                .setData(Uri.fromParts("classnotice", "$occurrenceKey#$notifyId", null))
                .putExtra(EXTRA_OCCURRENCE_KEY, occurrenceKey)
                .putExtra(EXTRA_NOTIFY_ID, notifyId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    // Use a distinct identity per boundary. A queued deletion of the previous
    // card must not inherit the latest deadline via FLAG_UPDATE_CURRENT.
    private fun removalIntent(context: Context, key: String, boundaryMs: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RC_DISMISS_BASE + NOTIFICATION_ID,
            Intent(context, ClassNoticeReceiver::class.java)
                .setAction(ACTION_REMOVED)
                .setData(Uri.fromParts("classnotice", "$key#$boundaryMs", null))
                .putExtra(EXTRA_OCCURRENCE_KEY, key)
                .putExtra(EXTRA_BOUNDARY_MS, boundaryMs),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun contentIntent(context: Context): PendingIntent {
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** 这次课的「已响过 / 已点知道了」记忆（对齐铁大通 CourseLiveStateStore）。 */
internal class ClassLiveStateStore(context: Context) {
    private val prefs = context.getSharedPreferences("class_live_state", Context.MODE_PRIVATE)

    fun dismissedKeys(): Set<String> =
        prefs.getStringSet(KEY_DISMISSED, emptySet()).orEmpty().toSet()

    fun markDismissed(key: String) {
        if (key.isBlank()) return
        val merged = (dismissedKeys() + key).toList().takeLast(24).toSet()
        prefs.edit()
            .putStringSet(KEY_DISMISSED, merged)
            .putBoolean(KEY_JUST_DISMISSED, true)
            .commit()
    }

    fun consumeJustDismissed(): Boolean {
        if (!prefs.getBoolean(KEY_JUST_DISMISSED, false)) return false
        prefs.edit().putBoolean(KEY_JUST_DISMISSED, false).commit()
        return true
    }

    fun wasAlerted(key: String) = key in prefs.getStringSet(KEY_LAST_ALERTED, emptySet()).orEmpty()

    fun markAlerted(key: String) {
        val recent = prefs.getStringSet(KEY_LAST_ALERTED, emptySet()).orEmpty()
            .filter { it.substringBefore('|') == key.substringBefore('|') }.toSet()
        prefs.edit().putStringSet(KEY_LAST_ALERTED, recent + key).commit()
    }

    private companion object {
        const val KEY_LAST_ALERTED = "campus_alerts_v1"
        const val KEY_DISMISSED = "dismissed_keys"
        const val KEY_JUST_DISMISSED = "just_dismissed"
    }
}

/** 上课提醒闹钟 / 通知动作的统一广播接收器。 */
class ClassNoticeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val receivedMs = System.currentTimeMillis()
        val boundaryMs = intent.getLongExtra(ClassLiveScheduler.EXTRA_BOUNDARY_MS, 0L)
        val pending = goAsync()
        val app = context.applicationContext
        val action = intent.action
        val key = intent.getStringExtra(ClassLiveScheduler.EXTRA_OCCURRENCE_KEY).orEmpty()
        val notifyId = intent.getIntExtra(ClassLiveScheduler.EXTRA_NOTIFY_ID, ClassLiveScheduler.NOTIFICATION_ID)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching { when (action) {
                    ClassLiveScheduler.ACTION_DISMISS, ClassLiveScheduler.ACTION_REMOVED -> {
                        if (isLiveCardDismissal(action, boundaryMs, receivedMs)) {
                            ClassLiveScheduler.dismissAndResync(app, key, notifyId)
                        } else {
                            // Timeout with delayed/missing alarm: recompute the current
                            // phase rather than muting this occurrence.
                            ClassLiveScheduler.syncCourseAlarm(app)
                        }
                    }
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_TIME_TICK -> ClassLiveScheduler.catchUpIfLate(app)
                    WakeReminder.ACTION -> ClassLiveScheduler.syncNow(app)
                    ClassLiveScheduler.ACTION_SYNC, ClassLiveScheduler.ACTION_REFRESH -> ClassLiveScheduler.syncCourseAlarm(app)
                    else -> Unit
                } }.onFailure { android.util.Log.w("ClassLive", "Unable to refresh class phase", it) }
            } finally {
                pending.finish()
            }
        }
    }
}
