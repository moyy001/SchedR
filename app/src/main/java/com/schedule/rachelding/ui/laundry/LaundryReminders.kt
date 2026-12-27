package com.schedule.rachelding.ui.laundry

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.Keep
import androidx.core.app.NotificationCompat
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
private const val WORK = "laundry_due_"
private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

/**
 * One opt-in reminder per cycle. There is no background poller. Alarm, recovery job and
 * foreground refresh compete for one stored token. A cancelled or replaced token is inert.
 */
internal object LaundryReminders {
    const val CHANNEL = "laundry_finish_v1"
    private val mutex = Mutex()
    private val active = MutableStateFlow<List<LaundryWatch>>(emptyList())
    val watches = active.asStateFlow()
    private val checking = mutableSetOf<String>()
    private fun prefs(app: Context) = app.getSharedPreferences("laundry_follow_v1", Context.MODE_PRIVATE)

    private fun read(app: Context): List<LaundryWatch> = prefs(app).all.mapNotNull { (key, value) ->
        (value as? String)?.let { LaundryWatch.decode(key, it) }
    }.sortedBy { it.due }.also { active.value = it }

    fun allowed(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun operation(app: Context, token: String) = PendingIntent.getBroadcast(
        app, 0, Intent(app, LaundryReminderReceiver::class.java)
            .setData(Uri.fromParts("schedr-laundry", token, null)).putExtra(TOKEN, token), FLAGS,
    )

    private fun schedule(app: Context, watch: LaundryWatch): Boolean {
        val alarm = runCatching {
            ClassLiveAlarms.schedule(app, operation(app, watch.token), watch.due)
        }.isSuccess
        // WorkManager also survives reboots and exact-alarm revocation. The two paths never
        // issue duplicate notices; the job is discarded if the alarm delivered first.
        val backup = runCatching {
            val delay = (watch.due - System.currentTimeMillis()).coerceAtLeast(0L)
            val job = OneTimeWorkRequestBuilder<LaundryReminderWorker>()
                .setInputData(workDataOf(TOKEN to watch.token))
                .setInitialDelay(delay + if (alarm) 30_000L else 0L, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(app).enqueueUniqueWork(WORK + watch.token, ExistingWorkPolicy.KEEP, job)
        }.isSuccess
        return alarm || backup
    }

    private fun remove(app: Context, watch: LaundryWatch, cancelWork: Boolean): Boolean {
        if (!prefs(app).edit().remove(watch.token).commit()) return false
        read(app)
        runCatching { ClassLiveAlarms.schedule(app, operation(app, watch.token), null) }
        if (cancelWork) runCatching { WorkManager.getInstance(app).cancelUniqueWork(WORK + watch.token) }
        return true
    }

    suspend fun restore(app: Context) = withContext(Dispatchers.IO) {
        val due = mutex.withLock {
            val now = System.currentTimeMillis()
            read(app).filter { it.due <= now }.map { it.token }
        }
        due.forEach { checkDue(app, it) }
    }

    suspend fun follow(app: Context, watch: LaundryWatch): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (watch.due <= System.currentTimeMillis() || !allowed(app)) return@withLock false
            val manager = app.getSystemService(NotificationManager::class.java) ?: return@withLock false
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "洗烘结束提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "只提醒你主动关注的这一次洗衣或烘干"
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                },
            )
            val current = read(app)
            if (current.any { it.type == watch.type && it.id == watch.id && it.name == watch.name &&
                    it.due == watch.due }) return@withLock true
            if (!prefs(app).edit().putString(watch.token, watch.encode()).commit()) return@withLock false
            if (!schedule(app, watch)) {
                remove(app, watch, true)
                return@withLock false
            }
            // Follow an updated estimate only when explicitly tapped.
            current.filter { it.type == watch.type && it.id == watch.id }.forEach { remove(app, it, true) }
            read(app)
            true
        }
    }

    suspend fun cancel(app: Context, watch: LaundryWatch): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock { remove(app, watch, true) }
    }

    private fun notifyOnce(app: Context, watch: LaundryWatch, result: Disposition, fromWorker: Boolean) {
        if (result == Disposition.WAIT || !prefs(app).contains(watch.token)) return
        if (!remove(app, watch, !fromWorker)) return
        val body = watch.message(result) ?: return
        if (!allowed(app)) return
        val intent = Intent(app, LaundryActivity::class.java)
            .setData(Uri.fromParts("schedr-laundry", watch.token, null))
            .putExtra("building", watch.building).putExtra("type", watch.type.code)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val title = if (result == Disposition.IDLE) "已空闲" else "预计时间已到"
        val notice = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle("${watch.name} · $title").setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(app, 0, intent, FLAGS)).build()
        try {
            app.getSystemService(NotificationManager::class.java)?.notify(WORK + watch.token, 1, notice)
        } catch (_: SecurityException) {
            // Notification permission can be revoked while the request is in flight.
        }
    }

    /** Foreground data can confirm an early finish; never infer one from a stale snapshot. */
    suspend fun reconcile(app: Context, stock: Map<Appliance, Stock>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            for (watch in read(app)) {
                val data = stock[watch.type] ?: continue
                if (!data.ready || data.error != null) continue
                val row = data.machines.firstOrNull { watch.sameDevice(watch.type, it) }
                val result = watch.disposition(data.updatedAt!!, row)
                if (result == Disposition.IDLE || result == Disposition.EXPIRED) {
                    notifyOnce(app, watch, result, false)
                }
            }
        }
    }

    /** Coalesce simultaneous timers of the same kind. An unavailable network yields a
     * time-based reminder, never a false statement that the machine is empty. */
    suspend fun checkDue(app: Context, token: String, fromWorker: Boolean = false): Boolean {
        val batch = mutex.withLock {
            val now = System.currentTimeMillis()
            val all = read(app)
            val trigger = all.find { it.token == token } ?: return true
            if (trigger.due > now) {
                if (!fromWorker) schedule(app, trigger)
                return false
            }
            if (token in checking) return false
            all.filter { it.type == trigger.type && it.due <= now && checking.add(it.token) }
        }
        try {
            val now = System.currentTimeMillis()
            val rows = if (batch.none { now - it.due <= MAX_LATENESS } || !allowed(app)) null else try {
                withTimeoutOrNull(6_000L) { LaundryApi().load(batch.first().type) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            mutex.withLock {
                val at = System.currentTimeMillis()
                for (watch in batch) {
                    val row = rows?.find { watch.sameDevice(watch.type, it) }
                    notifyOnce(app, watch, watch.disposition(at, row), fromWorker && watch.token == token)
                }
            }
        } finally {
            withContext(kotlinx.coroutines.NonCancellable) {
                mutex.withLock { batch.forEach { checking.remove(it.token) } }
            }
        }
        return true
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
