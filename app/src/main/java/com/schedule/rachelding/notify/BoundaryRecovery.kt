package com.schedule.rachelding.notify

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Only a real bell deserves a persistent backup. Progress ticks stay non-waking. */
internal fun ClassNotice.Plan.recoveryTarget(): Long? =
    (wakeAtMs + phaseAtMs + listOfNotNull(briefAtMs)).minOrNull()
        ?: nextAtMs.takeIf { state == null }

/**
 * Prefer the scheduler's minute-level countdown label on OEM compact surfaces.
 * The same payload still carries the real chronometer target for expanded Android
 * notifications, while the chip gives ROMs that omit chronometers a useful value.
 */
internal fun chipOverride(label: String, countdownTarget: Long, now: Long): String? =
    ClassLiveUpdates.sanitizeChipText(label).ifBlank { null }

/** Calendar time only. No course name, teacher, classroom or login data is stored. */
internal data class BoundaryReport(val at: Long, val next: Long?, val state: String, val backup: Boolean) {
    fun text(zone: ZoneId = ZoneId.systemDefault()): String {
        val clock = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(zone)
        fun stamp(ms: Long) = clock.format(Instant.ofEpochMilli(ms))
        val last = if (backup) "后台补查" else "最近核对"
        val future = next?.let { "下个提醒或切换 ${stamp(it)}" } ?: "暂无后续排程"
        return "$last ${stamp(at)} · $state\n$future"
    }
}

internal object BoundaryRecovery {
    private const val PREFS = "class_boundary_recovery_v1"
    private const val AT = "due_at"
    private const val LAG_MS = 8_000L
    private const val WORK = "campus.class.recover."
    private var submitted: Long? = null
    private val last = MutableStateFlow<BoundaryReport?>(null)
    val report = last.asStateFlow()

    fun expected(app: Context) = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getLong(AT, 0L)

    // Caller holds the scheduler mutex. KEEP handles a cold process re-arming
    // the very same boundary. A 1-minute progress refresh must never postpone it.
    fun arm(app: Context, plan: ClassNotice.Plan, now: Long, fromWorker: Long?) {
        val target = plan.recoveryTarget()
        val source = plan.state
        val current = when (source?.kind) {
            ClassNotice.Kind.BEFORE -> "课前"
            ClassNotice.Kind.ONGOING -> source.shortText
            ClassNotice.Kind.NEXT -> "下一节"
            ClassNotice.Kind.IDLE -> "今日已结束"
            null -> "无进行中的课程"
        }
        last.value = BoundaryReport(now, target, current, fromWorker != null)
        val previous = expected(app)
        if (previous == (target ?: 0L) && submitted == target) return
        // Invalidate any old work before replacing it. A stale trigger never
        // posts its own payload: the scheduler rereads settings and wall time.
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(AT, target ?: 0L).commit()
        val jobs = WorkManager.getInstance(app)
        if (target != null) {
            val job = OneTimeWorkRequestBuilder<ClassBoundaryWorker>()
                .setInputData(workDataOf(AT to target))
                .setInitialDelay((target + LAG_MS - now).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .build()
            jobs.enqueueUniqueWork(WORK + target, ExistingWorkPolicy.KEEP, job)
        }
        if (previous > 0L && previous != target && previous != fromWorker) {
            jobs.cancelUniqueWork(WORK + previous)
        }
        submitted = target
    }

    fun due(worker: ClassBoundaryWorker) = worker.inputData.getLong(AT, 0L)
}

@Keep
internal class ClassBoundaryWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        val target = BoundaryRecovery.due(this)
        if (target <= 0 || BoundaryRecovery.expected(app) != target) return Result.success()
        return try {
            // Wall time moved back while WorkManager used elapsed realtime.
            // No early bell and no spin: a time-change broadcast replans it.
            if (System.currentTimeMillis() < target) {
                ClassLiveScheduler.syncCourseAlarm(app)
                Result.retry()
            } else {
                ClassLiveScheduler.recoverIfDue(app, target)
                Result.success()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ClassLive", "Boundary recheck failed", e)
            if (runAttemptCount == 0) Result.retry() else Result.failure()
        }
    }
}
