package com.aggapp.app.ui

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aggapp.app.ExpressSettings
import com.schedule.rachelding.notify.ClassLiveUpdates
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A best-effort fallback if Android has reclaimed the in-memory Parcly timer.
 *  Use the same engine as the UI. Never launch a login page or a second Hive writer.
 */
internal class PickupReminderWorker(app: Context, params: WorkerParameters) : CoroutineWorker(app, params) {
    companion object {
        const val CHANNEL = "pickup_channel"
        private const val NAME = "campus.parcly.arrivals.v1"

        fun eligible(enabled: Boolean, bindings: Collection<Binding>) =
            enabled && bindings.any { it == Binding.OK || it == Binding.FAILED }

        fun canNotify(context: Context) = ExpressSettings.notifyEnabled(context) &&
            ClassLiveUpdates.canPostNotifications(context) &&
            !ClassLiveUpdates.channelBlocked(context, CHANNEL)

        fun reconcile(context: Context, snapshot: ParcelState) {
            if (!snapshot.ready) return
            val jobs = WorkManager.getInstance(context.applicationContext)
            if (!eligible(ExpressSettings.notifyEnabled(context), snapshot.bindings.values)) {
                jobs.cancelUniqueWork(NAME)
                return
            }
            // Permission is checked again at execution; don't fetch with a muted channel.
            val job = PeriodicWorkRequestBuilder<PickupReminderWorker>(1, TimeUnit.HOURS)
                .setInitialDelay(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            jobs.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, job)
        }
    }

    override suspend fun doWork(): Result {
        val app = applicationContext
        if (!canNotify(app)) return Result.success()
        val ok = withTimeoutOrNull(100_000L) {
            withContext(Dispatchers.Main.immediate) {
                ParclyEngine.prepare(app, fromUi = false)
                val data = ParclyEngine.state.first { it.ready || it.startupError }
                if (!data.ready) return@withContext false
                if (data.syncing || !eligible(canNotify(app), data.bindings.values)) return@withContext true
                suspendCancellableCoroutine<Boolean> { reply ->
                    ParclyEngine.request("poll", quiet = true) {
                        if (reply.isActive) reply.resume(it == true)
                    }
                }
            }
        } == true
        return if (!ok && runAttemptCount == 0) Result.retry() else Result.success()
    }
}
