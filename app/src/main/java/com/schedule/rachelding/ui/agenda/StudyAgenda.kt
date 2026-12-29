package com.schedule.rachelding.ui.agenda

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.serialization.Required
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val studyLeads = linkedMapOf(15 to "15 分钟", 60 to "1 小时", 1440 to "1 天", 4320 to "3 天")
private const val MINUTE = 60_000L

/** Persist instants, not a local clock string. The editor and notifications use the same zone. */
@Serializable
internal data class StudyEntry(
    @Required val id: String = UUID.randomUUID().toString(),
    val title: String,
    val deadline: Long,
    val course: String = "",
    val exam: Boolean = false,
    val room: String = "",
    val seat: String = "",
    val note: String = "",
    val done: Boolean = false,
    val leads: Set<Int> = emptySet(),
    val sent: Set<Int> = emptySet(),
    val platform: String = "",
) {
    val kind get() = if (exam) "考试" else "作业"
    val caption get() = listOf(course, title).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    val location get() = if (!exam) "" else listOfNotNull(
        room.ifBlank { null }, seat.takeIf { it.isNotBlank() }?.let { "座位 $it" },
    ).joinToString(" · ")

    fun deadlineText(zone: ZoneId = ZoneId.systemDefault()): String {
        val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(deadline), zone)
        return local.format(DateTimeFormatter.ofPattern("M月d日 HH:mm")) +
            if (exam) " 开考" else " 截止"
    }

    fun remaining(now: Long): String {
        if (done) return "已完成"
        if (deadline <= now) return if (exam) "已开考" else "已逾期"
        val minutes = (deadline - now + MINUTE - 1) / MINUTE
        val days = minutes / 1440
        val hours = minutes / 60 % 24
        val left = minutes % 60
        return "还剩 " + when {
            days > 0 -> "$days 天" + if (hours > 0) " $hours 小时" else ""
            hours > 0 -> "$hours 小时" + if (left > 0) " $left 分" else ""
            else -> "$left 分钟"
        }
    }

    fun alarmAt(minutes: Int) = deadline - minutes * MINUTE

    // Changing the date starts a new cycle. Reopening a completed task must not re-send
    // reminders that passed while it was done. Edits keep any receipts written meanwhile.
    fun prepare(previous: StudyEntry?, now: Long): StudyEntry {
        val old = previous?.takeIf { it.deadline == deadline }
        val valid = leads.intersect(studyLeads.keys)
        val consumed = valid.filterTo(mutableSetOf()) { lead ->
            old?.sent?.contains(lead) == true || alarmAt(lead) <= now &&
                (old == null || old.done || lead !in old.leads)
        }
        return copy(
            title = title.trim(), course = course.trim(), note = note.trim(),
            room = if (exam) room.trim() else "", seat = if (exam) seat.trim() else "",
            leads = valid, sent = consumed,
        )
    }

    fun nextAlarm(now: Long): Long? = if (done || deadline <= now) null
        else (leads - sent).filter { it in studyLeads }.minOfOrNull { alarmAt(it) }

    // A muted or failed lead remains eligible on resume. Never re-arm its past timestamp.
    fun nextFutureAlarm(now: Long): Long? = if (done || deadline <= now) null
        else (leads - sent).filter { it in studyLeads }.map { alarmAt(it) }.filter { it > now }.minOrNull()

    fun deliverDue(now: Long, post: () -> Boolean): StudyEntry {
        val delivered = consumeDue(now)
        return if (delivered != this && runCatching(post).getOrDefault(false)) delivered else this
    }

    /** Several missed lead times coalesce into one notice while the deadline is still ahead. */
    fun consumeDue(now: Long): StudyEntry {
        if (nextAlarm(now)?.let { it <= now } != true) return this
        return copy(sent = sent + leads.filter { alarmAt(it) <= now })
    }
}

internal fun List<StudyEntry>.orderedStudy() = sortedWith(
    compareBy<StudyEntry> { it.done }.thenBy { it.deadline }.thenBy { it.id },
)

internal fun List<StudyEntry>.nearestStudy(now: Long): StudyEntry? {
    val active = filterNot { it.done }
    return active.filter { it.deadline > now }.minByOrNull { it.deadline }
        ?: active.maxByOrNull { it.deadline }
}

private val studyJson = Json { ignoreUnknownKeys = true }

// Backup import uses the same decoder as the live store, before any existing file is replaced.
internal fun decodeStudyAgenda(bytes: ByteArray): List<StudyEntry> {
    val rows = studyJson.decodeFromString<List<StudyEntry>>(bytes.decodeToString(throwOnInvalidSequence = true))
    val ids = hashSetOf<String>()
    check(rows.all { it.id.isNotBlank() && ids.add(it.id) && it.title.isNotBlank() }) {
        "作业或考试缺少标题、编号为空或重复"
    }
    return rows.orderedStudy()
}
