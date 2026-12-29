package com.schedule.rachelding.ui.agenda

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.AtomicFile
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
import com.schedule.rachelding.notify.ClassLiveUpdates
import com.schedule.rachelding.ui.learning.mergeFeed
import com.schedule.rachelding.notify.CampusQuiet
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val AT = "study_due_at"
private const val WORK = "study_due_v1_"

/** All reads, user edits and alarm receipts are serialized, including cold-start delivery. */
internal object StudyAgendaStore {
    const val CHANNEL = "study_due_v1"
    private val mutex = Mutex()
    private val rows = MutableStateFlow<List<StudyEntry>>(emptyList())
    val entries = rows.asStateFlow()
    private var armed: Long? = null

    const val FILE_NAME = "study_agenda.json"
    const val MAX_BYTES = 16L * 1024 * 1024
    private fun storage(app: Context) = AtomicFile(File(app.filesDir, FILE_NAME))

    // Lock order: BackupManager.archiveLock -> agenda mutex. The nested safety ZIP already
    // runs inside this section. Never call restore() recursively while holding the mutex.
    suspend fun <T> archiveAccess(
        context: Context, restored: (T) -> Boolean = { false }, action: () -> T,
    ): T = mutex.withLock {
        val app = context.applicationContext
        // Older AtomicFile versions can leave a .bak after a crash. Recover it *before*
        // collecting the safety ZIP, never on top of a freshly restored agenda.
        if (File(app.filesDir, "$FILE_NAME.bak").exists()) storage(app).openRead().close()
        val result = action()
        if (restored(result)) refreshLocked(app, afterImport = true)
        result
    }

    private fun read(app: Context): List<StudyEntry> {
        val file = storage(app)
        if (!file.baseFile.exists() && !File(app.filesDir, "$FILE_NAME.bak").exists()) return emptyList()
        return decodeStudyAgenda(file.readFully())
    }

    private fun write(app: Context, entries: List<StudyEntry>) {
        val bytes = Json.encodeToString(entries).encodeToByteArray()
        check(bytes.size <= MAX_BYTES) { "作业与考试文件过大" }
        val file = storage(app)
        val output = file.startWrite()
        try {
            output.write(bytes)
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
        check(file.readFully().contentEquals(bytes)) { "作业与考试写入校验失败" }
    }

    fun allowed(app: Context): Boolean = ClassLiveUpdates.canPostNotifications(app) &&
        !ClassLiveUpdates.channelBlocked(app, CHANNEL)

    // One shared alarm plus a one-shot backup job, never a background poll per task.
    private fun schedule(app: Context, next: Long?): Boolean {
        val previous = armed
        if (previous != null && previous != next && previous > System.currentTimeMillis()) {
            runCatching { WorkManager.getInstance(app).cancelUniqueWork(WORK + previous) }
        }
        armed = next
        val alarm = runCatching {
            val operation = PendingIntent.getBroadcast(
                app, 0, Intent(app, StudyReminderReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            ClassLiveAlarms.schedule(app, operation, next)
        }.isSuccess
        if (next == null) return true
        val work = runCatching {
            val delay = (next - System.currentTimeMillis()).coerceAtLeast(0L)
            val job = OneTimeWorkRequestBuilder<StudyReminderWorker>()
                .setInputData(workDataOf(AT to next))
                .setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(app).enqueueUniqueWork(WORK + next, ExistingWorkPolicy.KEEP, job)
        }.isSuccess
        return alarm || work
    }

    private fun notify(app: Context, row: StudyEntry, now: Long, quiet: Boolean): Boolean {
        if (!allowed(app)) return false
        val manager = app.getSystemService(NotificationManager::class.java) ?: return false
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "学习提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            },
        )
        val body = listOf(row.deadlineText(), row.location).filter { it.isNotEmpty() }.joinToString(" · ")
        val notice = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle("${row.kind} · ${row.caption}")
            .setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true).setTimeoutAfter((row.deadline - now).coerceAtLeast(1L))
            .setSilent(quiet)
            .setContentIntent(PendingIntent.getActivity(app, 0,
                Intent(app, com.schedule.rachelding.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
        manager.notify(WORK + row.id, 1, notice)
        return true
    }

    // The mutex covers posting AND receipt persistence. Permission denial or a failed
    // post does not consume the lead. Other tasks and later leads still get scheduled.
    private suspend fun refreshLocked(app: Context, afterImport: Boolean = false): Boolean = runCatching {
        val all = read(app)
        if (afterImport) {
            val imported = all.associateBy { it.id }
            rows.value.filter { imported[it.id] != it }.forEach { previous ->
                runCatching {
                    app.getSystemService(NotificationManager::class.java)?.cancel(WORK + previous.id, 1)
                }
            }
        }
        val now = System.currentTimeMillis()
        val quiet = all.any { it.platform.isNotBlank() && (it.nextAlarm(now) ?: Long.MAX_VALUE) <= now } &&
            CampusQuiet.active(app)
        val updated = all.map { row ->
            if (row.platform.isBlank()) row else row.deliverDue(now) { notify(app, row, now, quiet) }
        }
        rows.value = updated
        val saved = updated == all || runCatching { write(app, updated) }.isSuccess
        val next = updated.filter { it.platform.isNotBlank() }.mapNotNull { it.nextFutureAlarm(now) }.minOrNull()
        val scheduled = (!afterImport && next == null && armed == null && updated.none { it.platform.isBlank() }) || schedule(app, next)
        saved && scheduled
    }.getOrDefault(false)

    suspend fun restore(context: Context): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock { refreshLocked(context.applicationContext) }
    }

    enum class Change { SAVED, UNSCHEDULED, FAILED }

    suspend fun importFeed(context: Context, incoming: List<StudyEntry>): Change =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            mutex.withLock {
                runCatching {
                    val all = read(app)
                    val updated = mergeFeed(all, incoming, System.currentTimeMillis())
                    if (updated != all) write(app, updated)
                    if (refreshLocked(app, afterImport = true)) Change.SAVED else Change.UNSCHEDULED
                }.getOrDefault(Change.FAILED)
            }
        }

    suspend fun change(context: Context, row: StudyEntry, delete: Boolean = false): Change =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            mutex.withLock {
                runCatching {
                    val all = read(app)
                    val now = System.currentTimeMillis()
                    val before = all.find { it.id == row.id }
                    val remaining = all.filterNot { it.id == row.id }
                    val updated = if (delete) remaining else
                        (remaining + row.prepare(before, now)).orderedStudy()
                    write(app, updated)
                    rows.value = updated
                    if (before != null) runCatching {
                        app.getSystemService(NotificationManager::class.java)?.cancel(WORK + row.id, 1)
                    }
                    val next = updated.filter { it.platform.isNotBlank() }.mapNotNull { it.nextFutureAlarm(now) }.minOrNull()
                    val scheduled = if (updated.any { it.platform.isNotBlank() && (it.nextAlarm(now) ?: Long.MAX_VALUE) <= now })
                        refreshLocked(app) else schedule(app, next)
                    if (scheduled) Change.SAVED else Change.UNSCHEDULED
                }.getOrDefault(Change.FAILED)
            }
        }
}

class StudyReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                StudyAgendaStore.restore(app)
            } finally {
                pending.finish()
            }
        }
    }
}

@Keep
internal class StudyReminderWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // WorkManager delays are relative; never send early after a device clock change.
        if (inputData.getLong(AT, 0L) > System.currentTimeMillis()) return Result.retry()
        return if (StudyAgendaStore.restore(applicationContext)) Result.success() else Result.retry()
    }
}
