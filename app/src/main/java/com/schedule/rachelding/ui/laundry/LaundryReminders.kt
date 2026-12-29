package com.schedule.rachelding.ui.laundry

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.schedule.rachelding.notify.ClassLiveUpdates
import androidx.annotation.Keep
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.schedule.rachelding.R
import com.schedule.rachelding.notify.ClassLiveAlarms
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TOKEN = "laundry_watch"
private const val PRE = "preview_"
private const val LIVE = "laundry_live_"
private const val WORK = "laundry_due_"
private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

/**
 * One opt-in reminder per cycle. There is no background poller. Alarm, recovery job and
 * foreground refresh compete for one stored token. A cancelled or replaced token is inert.
 */
internal data class LaundryOptions(val preview: Int = 0, val live: Boolean = false)

internal object LaundryReminders {
    const val CHANNEL = "laundry_finish_v1"
    const val LIVE_CHANNEL = "laundry_live_v1"
    private val preferences = MutableStateFlow(LaundryOptions())
    val options = preferences.asStateFlow()
    private val mutex = Mutex()
    private val active = MutableStateFlow<List<LaundryWatch>>(emptyList())
    val watches = active.asStateFlow()
    private val checking = mutableSetOf<Appliance>()
    private val latest = mutableMapOf<Appliance, Stock>()
    private val failedAt = mutableMapOf<Appliance, Long>()
    private var confirmed: Pair<LaundryWatch, Long>? = null

    suspend fun capsuleSource(app: Context): CapsuleSource = mutex.withLock {
        val selection = app.getSharedPreferences("laundry_512", Context.MODE_PRIVATE)
        // Errors affect the capsule, but must not erase the watermark of a valid response.
        val snapshots = latest.toMutableMap()
        failedAt.forEach { (kind, start) ->
            snapshots[kind] = (snapshots[kind] ?: Stock()).copy(error = "上次查询失败", requestedAt = start)
        }
        CapsuleSource(active.value.ifEmpty { read(app) }, snapshots,
            selection.getString("last", null), selection.appliance(), confirmed, checking.toSet())
    }

    private fun prefs(app: Context) = app.getSharedPreferences("laundry_follow_v1", Context.MODE_PRIVATE)

    private fun read(app: Context): List<LaundryWatch> = prefs(app).all.mapNotNull { (key, value) ->
        (value as? String)?.let { LaundryWatch.decode(key, it) }
    }.sortedBy { it.due }.also { active.value = it }

    fun allowed(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "洗烘提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "单机预告、结束复查及本楼首次空闲"
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(LIVE_CHANNEL, "洗烘倒计时", NotificationManager.IMPORTANCE_LOW).apply {
                description = "关注本次洗烘后静音显示剩余时间"
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            },
        )
    }

    private fun settings(app: Context) = LaundryOptions(
        prefs(app).getInt("preview", 0).takeIf { it in PREVIEW_CHOICES } ?: 0,
        prefs(app).getBoolean("live", false),
    )

    suspend fun configure(app: Context, value: LaundryOptions) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (value.preview !in PREVIEW_CHOICES) return@withLock false
            val liveChanged = settings(app).live != value.live
            if (!prefs(app).edit().putInt("preview", value.preview).putBoolean("live", value.live)
                    .commit()) return@withLock false
            preferences.value = value
            if (liveChanged) {
                ensureChannels(app)
                read(app).forEach { countdown(app, it, value.live) }
            }
            true
        }
    }

    private fun open(app: Context, token: String, building: String, kind: Appliance): PendingIntent {
        val intent = Intent(app, LaundryActivity::class.java)
            .setData(Uri.fromParts("schedr-laundry", token, null))
            .putExtra("building", building).putExtra("type", kind.code)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(app, 0, intent, FLAGS)
    }

    private fun countdown(app: Context, watch: LaundryWatch, enabled: Boolean) {
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        val remaining = watch.due - System.currentTimeMillis()
        val tag = LIVE + watch.token
        if (!enabled || watch.estimateChanged || remaining <= 0L || !allowed(app) ||
            ClassLiveUpdates.channelBlocked(app, LIVE_CHANNEL)) {
            runCatching { manager.cancel(tag, 1) }
            return
        }
        // System chronometer and timeout keep ticking without app processes or minute jobs.
        fun post(promote: Boolean) = runCatching {
            val builder = Notification.Builder(app, LIVE_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_notice)
                .setContentTitle("${watch.name} · ${watch.type.action}中")
                .setContentText("预计 ${CampusLaundry.clock(watch.due, false)} 结束 · 点此查看设备")
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setContentIntent(open(app, watch.token, watch.building, watch.type))
                .setOnlyAlertOnce(true).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setWhen(watch.due).setShowWhen(true).setUsesChronometer(true)
                .setChronometerCountDown(true).setTimeoutAfter(remaining)
            if (promote) builder.addExtras(Bundle().apply {
                putBoolean(ClassLiveUpdates.EXTRA_REQUEST_PROMOTED_ONGOING, true)
            })
            manager.notify(tag, 1, builder.build())
        }.isSuccess
        if (!ClassLiveUpdates.canPostPromotedLiveUpdates(app) || !post(true)) post(false)
    }

    private fun operation(app: Context, token: String) = PendingIntent.getBroadcast(
        app, 0, Intent(app, LaundryReminderReceiver::class.java)
            .setData(Uri.fromParts("schedr-laundry", token, null)).putExtra(TOKEN, token), FLAGS,
    )

    private fun schedule(app: Context, token: String, at: Long): Boolean {
        val alarm = runCatching {
            ClassLiveAlarms.schedule(app, operation(app, token), at)
        }.isSuccess
        val backup = backup(app, token, at + if (alarm) 30_000L else 0L)
        return alarm || backup
    }

    // A delayed worker survives reboot and revoked exact-alarm permission. Failed posts
    // retry with increasing delay, without scheduling repeated exact wake-ups.
    private fun backup(app: Context, token: String, at: Long): Boolean = runCatching {
        val delay = (at - System.currentTimeMillis()).coerceAtLeast(0L)
        val job = OneTimeWorkRequestBuilder<LaundryReminderWorker>()
            .setInputData(workDataOf(TOKEN to token))
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 30L, TimeUnit.SECONDS).build()
        WorkManager.getInstance(app).enqueueUniqueWork(WORK + token, ExistingWorkPolicy.KEEP, job)
    }.isSuccess

    private fun clearPreview(app: Context, watch: LaundryWatch, cancelWork: Boolean) {
        val token = PRE + watch.token
        runCatching { ClassLiveAlarms.schedule(app, operation(app, token), null) }
        if (cancelWork) runCatching { WorkManager.getInstance(app).cancelUniqueWork(WORK + token) }
    }

    private fun remove(app: Context, watch: LaundryWatch, cancelWork: Boolean): Boolean {
        if (!prefs(app).edit().remove(watch.token).commit()) return false
        read(app)
        if (watch.previewAt != null) clearPreview(app, watch, true)
        runCatching { app.getSystemService(NotificationManager::class.java)?.cancel(WORK + PRE + watch.token, 1) }
        countdown(app, watch, false)
        runCatching { ClassLiveAlarms.schedule(app, operation(app, watch.token), null) }
        if (cancelWork) runCatching { WorkManager.getInstance(app).cancelUniqueWork(WORK + watch.token) }
        return true
    }

    /** Recreate both alarm identities after reboot, upgrade or a wall-clock change.
     * No network in the shared boot receiver; overdue work runs through its own receiver. */
    suspend fun recover(app: Context): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            latest.clear()
            failedAt.clear()
            confirmed = null
            val active = read(app)
            val options = settings(app)
            preferences.value = options
            if (active.isNotEmpty()) ensureChannels(app)
            val now = System.currentTimeMillis()
            for (watch in active) {
                val times = watch.restoreTimes(now)
                if (times.isEmpty()) {
                    remove(app, watch, true)
                    continue
                }
                countdown(app, watch, options.live)
                for ((early, at) in times) {
                    schedule(app, if (early) PRE + watch.token else watch.token, at)
                }
            }
        }
        LaundryVacancies.restore(app)
    }

    suspend fun restore(app: Context) = withContext(Dispatchers.IO) {
        val due = mutex.withLock {
            val now = System.currentTimeMillis()
            ensureChannels(app)
            val options = settings(app)
            preferences.value = options
            read(app).mapNotNull {
                countdown(app, it, options.live)
                when {
                    it.due <= now -> it.type to it.token
                    it.previewAt != null && it.previewAt <= now -> it.type to (PRE + it.token)
                    else -> null
                }
            }.distinctBy { it.first }
        }
        due.forEach { checkDue(app, it.second) }
    }

    suspend fun follow(app: Context, requested: LaundryWatch): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val options = settings(app)
            if (requested.due <= now || now < requested.since || !allowed(app)) return@withLock false
            val update = latest[requested.type]
            if (update != null && update.newSnapshot(now, requested.savedAt) &&
                update.machines.none { requested.sameRun(requested.type, it) }) return@withLock false
            var watch = requested.copy(savedAt = now).withPreview(options.preview, now)
            ensureChannels(app)
            val current = read(app)
            if (current.any { !it.estimateChanged && it.type == watch.type && it.id == watch.id && it.name == watch.name &&
                    it.due == watch.due }) return@withLock true
            if (!prefs(app).edit().putString(watch.token, watch.encode()).commit()) return@withLock false
            if (!schedule(app, watch.token, watch.due)) {
                remove(app, watch, true)
                return@withLock false
            }
            val at = watch.previewAt
            if (at != null && !schedule(app, PRE + watch.token, at)) {
                watch = watch.copy(previewAt = null)
                prefs(app).edit().putString(watch.token, watch.encode()).commit()
            }
            countdown(app, watch, options.live)
            // Follow an updated estimate only when explicitly tapped.
            current.filter { it.type == watch.type && it.id == watch.id }.forEach { remove(app, it, true) }
            read(app)
            true
        }
    }

    suspend fun cancel(app: Context, watch: LaundryWatch): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock { remove(app, watch, true) }
    }

    fun alert(app: Context, token: String, building: String, kind: Appliance,
              title: String, body: String, timeout: Long = 0L): Boolean {
        if (!allowed(app)) return false
        val manager = app.getSystemService(NotificationManager::class.java) ?: return false
        val notice = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true)
            .setOnlyAlertOnce(true).setTimeoutAfter(timeout)
            .setContentIntent(open(app, token, building, kind)).build()
        return try {
            manager.notify(WORK + token, 1, notice)
            true
        } catch (_: RuntimeException) {
            // Permission can be revoked while a request is in flight.
            false
        }
    }

    private fun deliver(app: Context, watch: LaundryWatch, step: LaundryStep, latest: Machine?, now: Long): Boolean {
        val title: String
        val body: String
        if (step == LaundryStep.PREVIEW) {
            val copy = watch.previewCopy(latest != null && watch.sameRun(watch.type, latest))
            return alert(app, PRE + watch.token, watch.building, watch.type,
                "${watch.name} · ${copy.first}", copy.second, watch.due - now)
        }
        val result = when (step) {
            LaundryStep.IDLE -> Disposition.IDLE
            LaundryStep.BUSY -> Disposition.BUSY
            LaundryStep.CHECK -> Disposition.CHECK
            else -> return false
        }
        title = if (result == Disposition.IDLE) "已空闲" else "预计时间已到"
        body = watch.message(result) ?: return false
        return alert(app, watch.token, watch.building, watch.type, "${watch.name} · $title", body)
    }

    /** All sources enter under the same mutex, always before acquiring the vacancy lock.
     * A newer result wins even if an older network request completes last. */
    private suspend fun process(
        app: Context, kind: Appliance, data: Stock?, started: Long? = null, worker: String? = null,
    ) {
        val now = System.currentTimeMillis()
        val previous = latest[kind]
        val accepted = data?.takeIf { it.newSnapshot(now, previous?.requestedAt ?: -1L) }
        if (accepted != null) {
            latest[kind] = accepted
            val failure = failedAt[kind]
            if (failure == null || failure > now || accepted.requestedAt!! >= failure) failedAt.remove(kind)
        } else if (data?.error != null) {
            val request = data.requestedAt ?: now
            val last = maxOf(previous?.requestedAt ?: -1L, failedAt[kind] ?: -1L)
            if (request <= now && (last > now || request >= last)) failedAt[kind] = request
        }
        // A simultaneous foreground check can satisfy a timer only if started after that timer.
        val snapshot = accepted ?: previous?.takeIf {
            started != null && it.fresh(now) && it.requestedAt!! >= started
        }
        val notified = mutableSetOf<Long>()
        for (watch in read(app)) {
            if (watch.type != kind) continue
            val row = snapshot?.takeIf { it.requestedAt!! > watch.savedAt }
                ?.machines?.firstOrNull { watch.sameDevice(kind, it) }
            val step = watch.nextStep(now, row, started)
            if (step == LaundryStep.WAIT) continue
            val sent = deliver(app, watch, step, row, now)
            if (step == LaundryStep.IDLE && sent) {
                notified.add(watch.id)
                confirmed = watch to now
            }
            val next = watch.after(step, sent)
            if (next == null) {
                remove(app, watch, worker != watch.token)
            } else if (next != watch) {
                if (!prefs(app).edit().putString(next.token, next.encode()).commit()) continue
                if (watch.previewAt != null && next.previewAt == null) {
                    clearPreview(app, watch, worker != PRE + watch.token)
                }
                if (next.estimateChanged) {
                    countdown(app, watch, false)
                    runCatching {
                        app.getSystemService(NotificationManager::class.java)?.cancel(WORK + PRE + watch.token, 1)
                    }
                }
            }
        }
        read(app)
        if (accepted != null) LaundryVacancies.reconcile(app, kind, accepted, notified)
    }

    suspend fun reconcile(app: Context, stock: Map<Appliance, Stock>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            for ((kind, snapshot) in stock) process(app, kind, snapshot)
        }
    }

    private fun List<LaundryWatch>.target(token: String): Pair<Appliance, Long>? {
        val early = token.startsWith(PRE)
        val watch = firstOrNull { it.token == token.removePrefix(PRE) } ?: return null
        val at = if (early) watch.previewAt ?: return null else watch.due
        return watch.type to at
    }

    /** Coalesce all ready timers of the same category. A failed/blocked post remains
     * pending until delivered, cancelled or too late. The backup handles delayed retries. */
    suspend fun checkDue(app: Context, token: String, fromWorker: Boolean = false): Boolean {
        val (kind, start, fetch) = mutex.withLock {
            val now = System.currentTimeMillis()
            val all = read(app)
            val (type, at) = all.target(token) ?: return true
            if (at > now) {
                if (!fromWorker) schedule(app, token, at)
                return false
            }
            if (!checking.add(type)) return false
            val needsStatus = all.any {
                it.type == type && (it.previewReady(now) || now in it.due..(it.due + MAX_LATENESS))
            }
            Triple(type, now, needsStatus)
        }
        try {
            val rows = if (!fetch || !allowed(app)) null else try {
                withTimeoutOrNull(6_000L) { LaundryApi().load(kind) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val snapshot = rows?.let { Stock(it, System.currentTimeMillis(), requestedAt = start) }
            return mutex.withLock {
                process(app, kind, snapshot, start, token.takeIf { fromWorker })
                val finished = read(app).target(token) == null
                if (!finished && !fromWorker) backup(app, token, System.currentTimeMillis() + 30_000L)
                finished
            }
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) {
                mutex.withLock { checking.remove(kind) }
            }
        }
    }
}

class LaundryReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val token = intent.getStringExtra(TOKEN) ?: return
        val result = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                LaundryReminders.checkDue(app, token)
            } finally {
                result.finish()
            }
        }
    }
}

@Keep
internal class LaundryReminderWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val token = inputData.getString(TOKEN) ?: return@withContext Result.success()
        if (LaundryReminders.checkDue(applicationContext, token, true)) Result.success() else Result.retry()
    }
}
