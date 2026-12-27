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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val PICKUP_PERIOD_MINUTES = 15L

internal enum class PollState(val summary: String) {
    CHECKING("正在检查"), UPDATED("检查完成"), SKIPPED("已由其他同步任务接手"),
    MUTED("提醒未开启，已跳过"), SIGNED_OUT("没有可用账号"),
    FAILED("部分信息未更新"), TIMEOUT("系统任务超时");
    val retryable: Boolean get() = this == FAILED || this == TIMEOUT
}

internal data class PollReport(val at: Long, val status: PollState)

/** One Android job for arrival checks, also when the UI process is gone.
 *  Use the same engine as the UI. Never launch a login page or a second Hive writer.
 */
@androidx.annotation.Keep
internal class PickupReminderWorker(app: Context, params: WorkerParameters) : CoroutineWorker(app, params) {
    companion object {
        const val CHANNEL = "pickup_channel"
        private const val NAME = "campus.parcly.arrivals.v1"

        private const val LAST = "campus.parcly.checks"
        private val last = MutableStateFlow<PollReport?>(null)
        val report = last.asStateFlow()

        fun previous(context: Context): PollReport? {
            val p = context.getSharedPreferences(LAST, Context.MODE_PRIVATE)
            val at = p.getLong("at", 0).takeIf { it > 0 } ?: return null
            val status = PollState.entries.find { it.name == p.getString("state", null) } ?: return null
            return PollReport(at, status)
        }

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
            val job = PeriodicWorkRequestBuilder<PickupReminderWorker>(PICKUP_PERIOD_MINUTES, TimeUnit.MINUTES)
                .setInitialDelay(PICKUP_PERIOD_MINUTES, TimeUnit.MINUTES)
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 2, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            // Update the existing 60-minute job in place. KEEP would silently
            // retain its old interval; replacing on every cold start starves it.
            jobs.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, job)
        }
    }

    private fun record(status: PollState) {
        val entry = PollReport(System.currentTimeMillis(), status)
        last.value = entry
        applicationContext.getSharedPreferences(LAST, Context.MODE_PRIVATE).edit()
            .putLong("at", entry.at).putString("state", status.name).apply()
    }

    override suspend fun doWork(): Result {
        val app = applicationContext
        if (!canNotify(app)) {
            record(PollState.MUTED)
            return Result.success()
        }
        record(PollState.CHECKING)
        val result = try {
            withTimeoutOrNull(100_000L) {
                withContext(Dispatchers.Main.immediate) {
                    ParclyEngine.prepare(app, fromUi = false)
                    val data = ParclyEngine.state.first { it.ready || it.startupError }
                    when {
                        !data.ready -> PollState.FAILED
                        !canNotify(app) -> PollState.MUTED
                        !eligible(true, data.bindings.values) -> PollState.SIGNED_OUT
                        data.syncing -> PollState.SKIPPED
                        else -> suspendCancellableCoroutine { reply ->
                            ParclyEngine.request("poll", quiet = true) {
                                if (reply.isActive) reply.resume(when (it) {
                                    true -> PollState.UPDATED
                                    "busy" -> PollState.SKIPPED
                                    else -> PollState.FAILED
                                })
                            }
                        }
                    }
                }
            } ?: PollState.TIMEOUT
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            PollState.FAILED
        }
        record(result)
        return if (result.retryable && runAttemptCount == 0) Result.retry() else Result.success()
    }
}
