package com.schedule.rachelding.ui.agenda

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyAgendaTest {
    private val deadline = Instant.parse("2027-01-03T01:30:00Z").toEpochMilli()
    private val minute = 60_000L
    private val row = StudyEntry(
        title = "期末考试", course = "线性代数", exam = true, room = "B203", seat = "09",
        deadline = deadline, leads = setOf(15, 60, 1440),
    )

    @Test fun nearestFutureBeatsOldOverdueAndCompletedRows() {
        val old = row.copy(id = "old", deadline = deadline - 100 * minute)
        val done = row.copy(id = "done", deadline = deadline - 50 * minute, done = true)
        val late = row.copy(id = "late", deadline = deadline - 80 * minute)
        val later = row.copy(id = "later", deadline = deadline + 30 * minute)
        val all = listOf(later, late, done, old, row)
        assertEquals(listOf(old, late, row, later, done), all.orderedStudy())
        assertEquals(row, all.nearestStudy(deadline - 60 * minute))
        assertEquals(late, listOf(late, old).nearestStudy(deadline))
        assertNull(listOf(done).nearestStudy(deadline))
        assertNull(emptyList<StudyEntry>().nearestStudy(deadline))
    }

    @Test fun countdownAndExamSpecificLabels() {
        assertEquals("还剩 1 天 3 小时", row.remaining(deadline - 27 * 60 * minute))
        assertEquals("还剩 1 小时 3 分", row.remaining(deadline - 63 * minute))
        assertEquals("还剩 1 分钟", row.remaining(deadline - 1))
        assertEquals("已开考", row.remaining(deadline))
        assertEquals("已逾期", row.copy(exam = false).remaining(deadline))
        assertEquals("已完成", row.copy(done = true).remaining(deadline))
        assertEquals("1月3日 09:30 开考", row.deadlineText(ZoneId.of("Asia/Shanghai")))
        assertEquals("线性代数 · 期末考试", row.caption)
        assertEquals("B203 · 座位 09", row.location)
    }

    @Test fun changingExamToHomeworkDropsExamFieldsAndUnsupportedLeads() {
        val edited = row.copy(exam = false, title = "  习题  ", leads = setOf(0, -1, 15, 120))
            .prepare(row, deadline - 25 * minute)
        assertEquals("习题", edited.title)
        assertEquals(setOf(15), edited.leads)
        assertTrue(edited.location.isEmpty() && edited.room.isEmpty() && edited.seat.isEmpty())
    }

    @Test fun delayedDeliveryCoalescesMissedLeadsAndPersistsReceipt() {
        val first = deadline - 1440 * minute
        assertEquals(first, row.nextAlarm(first - 1))
        assertEquals(row, row.consumeDue(first - 1))
        val late = deadline - 30 * minute
        val alerted = row.consumeDue(late)
        assertEquals(setOf(60, 1440), alerted.sent)
        val restored = Json.decodeFromString<StudyEntry>(Json.encodeToString(alerted))
        assertEquals(alerted, restored.consumeDue(late))
        assertEquals(deadline - 15 * minute, restored.nextAlarm(late))
        assertNull(restored.consumeDue(deadline - 15 * minute).nextAlarm(deadline - minute))
    }

    @Test fun expiredCompletedDeletedOrMutedNeverAlert() {
        val whenDue = deadline - 15 * minute
        assertNull(row.nextAlarm(deadline))
        assertEquals(row, row.consumeDue(deadline))
        val done = row.copy(done = true)
        assertNull(done.nextAlarm(whenDue))
        assertEquals(done, done.consumeDue(whenDue))
        assertNull(row.copy(leads = emptySet()).nextAlarm(whenDue))
        val afterDeletion = listOf(row).filterNot { it.id == row.id }
        assertNull(afterDeletion.mapNotNull { it.nextAlarm(whenDue) }.minOrNull())
    }

    @Test fun dateChangeResetsReceiptsButEditsAndResumptionDoNotReplay() {
        val now = deadline - 30 * minute
        val notified = row.consumeDue(now)
        val staleEdit = row.copy(title = "新名称").prepare(notified, now)
        assertEquals(notified.sent, staleEdit.sent)
        val delayed = staleEdit.copy(deadline = deadline + 2 * 1440 * minute).prepare(staleEdit, now)
        assertTrue(delayed.sent.isEmpty())
        val reopened = row.prepare(row.copy(done = true), now)
        assertFalse(reopened.done)
        assertEquals(deadline - 15 * minute, reopened.nextAlarm(now))
        val created = row.prepare(null, now)
        assertEquals(reopened.sent, created.sent)
        assertEquals(created, created.consumeDue(now))
    }

    @Test fun deniedOrFailedPostsRetainLeadsWithoutRearmingThePast() {
        val at = deadline - 30 * minute
        val muted = row.deliverDue(at) { false }
        assertEquals(row, muted)
        assertEquals(row, muted.deliverDue(at) { throw SecurityException() })
        assertEquals(deadline - 15 * minute, muted.nextFutureAlarm(at))
        assertNull(muted.nextFutureAlarm(deadline - minute))
        var posts = 0
        val delivered = muted.deliverDue(at) { posts++; true }
        assertEquals(setOf(1440, 60), delivered.sent)
        assertEquals(delivered, delivered.deliverDue(at) { posts++; true })
        assertEquals(1, posts)
        assertEquals(row, row.deliverDue(deadline) { posts++; true })
        assertEquals(1, posts)
    }

    @Test fun restoringAgendaRequiresDecodableRowsWithStableUniqueIds() {
        fun encoded(vararg entries: StudyEntry) =
            Json.encodeToString(entries.toList()).encodeToByteArray()
        assertEquals(listOf(row), decodeStudyAgenda(encoded(row)))
        assertTrue(decodeStudyAgenda(encoded()).isEmpty())
        assertTrue(runCatching { decodeStudyAgenda(encoded(row, row.copy(title = "其他"))) }.isFailure)
        assertTrue(runCatching { decodeStudyAgenda(encoded(row.copy(id = ""))) }.isFailure)
        assertTrue(runCatching { decodeStudyAgenda(encoded(row.copy(title = "  "))) }.isFailure)
        assertTrue(runCatching { decodeStudyAgenda("[{\"title\":\"A\",\"deadline\":1}]".encodeToByteArray()) }.isFailure)
    }
}
