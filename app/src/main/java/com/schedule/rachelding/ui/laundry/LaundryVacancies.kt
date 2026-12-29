package com.schedule.rachelding.ui.laundry

import android.content.Context
import androidx.annotation.Keep
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// A worker with no more subscriptions can still be RUNNING when a new one is added.
// KEEP would silently discard that new first job. Never reset a populated queue.
internal fun subscriptionPolicy(existing: List<VacancyWatch>, kind: Appliance): ExistingWorkPolicy =
    if (existing.any { it.type == kind }) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE

/** One bounded queue per appliance, not per room. The page and finish checks also supply
 * complete snapshots. No wake-up alarms, perpetual periodic work or background service. */
internal object LaundryVacancies {
    private val mutex = Mutex()
    private val watches = MutableStateFlow<List<VacancyWatch>>(emptyList())
    val active = watches.asStateFlow()
    private fun prefs(app: Context) = app.getSharedPreferences("laundry_vacancy_v1", Context.MODE_PRIVATE)
    private fun queue(kind: Appliance) = "laundry_vacancy_" + kind.code

    private fun read(app: Context, now: Long): List<VacancyWatch> {
        val store = prefs(app)
        val list = store.all.mapNotNull { (key, value) ->
            if (value !is String) return@mapNotNull null
            val watch = VacancyWatch.decode(key, value)
            if (watch != null && watch.active(now)) watch else {
                store.edit().remove(key).apply()
                null
            }
        }.sortedBy { it.expires }
        watches.value = list
        return list
    }

    private fun schedule(
        app: Context, kind: Appliance, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP,
    ): Boolean = runCatching {
        val now = System.currentTimeMillis()
        val first = read(app, now).firstOrNull { it.type == kind } ?: return true
        val key = queue(kind)
        val last = prefs(app).getLong(key, 0L)
        val delay = vacancyDelay(now, last, first.expires)
        val request = OneTimeWorkRequestBuilder<LaundryVacancyWorker>()
            .setInputData(workDataOf("type" to kind.code))
            .setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(app).enqueueUniqueWork(key, policy, request)
    }.isSuccess

    suspend fun restore(app: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            read(app, System.currentTimeMillis()).map { it.type }.distinct().forEach { schedule(app, it) }
        }
    }

    suspend fun subscribe(app: Context, kind: Appliance, building: String, data: Stock) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val now = System.currentTimeMillis()
                if (!LaundryReminders.allowed(app)) return@withLock false
                val item = VacancyWatch.start(kind, building, data, now) ?: return@withLock false
                LaundryReminders.ensureChannels(app)
                val existing = read(app, now)
                if (existing.any { it.type == kind && it.building == building }) return@withLock true
                if (!prefs(app).edit().putString(item.token, item.encode())
                        .putLong(queue(kind), now).commit()) return@withLock false
                if (schedule(app, kind, subscriptionPolicy(existing, kind))) return@withLock true
                prefs(app).edit().remove(item.token).commit()
                read(app, now)
                false
            }
        }

    suspend fun cancel(app: Context, item: VacancyWatch) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!prefs(app).edit().remove(item.token).commit()) return@withLock false
            if (read(app, System.currentTimeMillis()).none { it.type == item.type }) {
                runCatching { WorkManager.getInstance(app).cancelUniqueWork(queue(item.type)) }
            }
            true
        }
    }

    suspend fun reconcile(
        app: Context, kind: Appliance, data: Stock, notified: Set<Long>,
    ) = mutex.withLock {
        val now = System.currentTimeMillis()
        val items = read(app, now).filter { it.type == kind }
        val store = prefs(app)
        val watermark = "accepted_request_" + kind.code
        if (items.isEmpty() || !data.newSnapshot(now, store.getLong(watermark, -1L))) return@withLock
        // Failed polls only update the rate limiter, never the order of accepted results.
        store.edit().putLong(watermark, data.requestedAt!!).putLong(queue(kind), now).apply()
        for (item in items) {
            // Serialize notification and consumption with cancellation. A blocked channel
            // leaves the token available for a later, strictly newer snapshot until expiry.
            val sent = item.deliver(kind, data, now, notified) { row ->
                LaundryReminders.alert(app, item.token, item.building, item.type,
                    "${item.building} · ${kind.label}有空闲", "${row.name} 目前空闲，出发前请刷新确认。")
            }
            if (sent) store.edit().remove(item.token).commit()
        }
        read(app, now)
    }

    suspend fun poll(app: Context, kind: Appliance): Boolean {
        val start = mutex.withLock {
            val now = System.currentTimeMillis()
            val first = read(app, now).firstOrNull { it.type == kind } ?: return true
            if (!LaundryReminders.allowed(app) ||
                vacancyDelay(now, prefs(app).getLong(queue(kind), 0), first.expires) > 0L) null
            else now
        }
        if (start != null) {
            val rows = try {
                withTimeoutOrNull(12_000L) { LaundryApi().load(kind) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (rows != null) {
                val snapshot = Stock(rows, System.currentTimeMillis(), requestedAt = start)
                LaundryReminders.reconcile(app, mapOf(kind to snapshot))
            }
        }
        return mutex.withLock {
            // Limit failed/offline attempts too. An empty queue stops without appending a job.
            val now = System.currentTimeMillis()
            val store = prefs(app)
            if (start != null || !LaundryReminders.allowed(app)) store.edit().putLong(queue(kind), now).apply()
            schedule(app, kind, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
    }
}

@Keep
internal class LaundryVacancyWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val kind = Appliance.entries.find { it.code == inputData.getString("type") }
            ?: return@withContext Result.success()
        if (LaundryVacancies.poll(applicationContext, kind)) Result.success() else Result.retry()
    }
}
