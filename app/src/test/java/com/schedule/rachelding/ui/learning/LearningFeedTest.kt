package com.schedule.rachelding.ui.learning

import com.schedule.rachelding.ui.agenda.StudyEntry
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class LearningFeedTest {
    private fun event(
        whenLine: String = "DTSTART:20270303T100000Z",
        id: String = "shared",
        title: String = "课程任务",
        extra: String = "",
        kind: String = "VEVENT",
    ) = "BEGIN:$kind\r\nUID:$id\r\nSUMMARY:$title\r\n$whenLine\r\n$extra\r\nEND:$kind\r\n"

    @Test fun foldsEscapesZoneAndNestedAlarm() {
        val body = "\uFEFFBEGIN:VCALENDAR\r\n" + event(
            whenLine = "DTSTART;TZID=\"Asia/Shanghai\":20270303T180000",
            title = "一\\,二\\;三\\n第\r\n 四讲",
            extra = "BEGIN:VALARM\r\nSUMMARY:不应读取\r\nEND:VALARM",
        ) + "END:VCALENDAR"
        val row = readFeed(body, "平台甲").single()
        assertEquals("一,二;三 第四讲", row.title)
        assertEquals(Instant.parse("2027-03-03T10:00:00Z").toEpochMilli(), row.deadline)
        assertEquals("平台甲", row.platform)
        assertFalse(row.id.contains("shared"))
    }

    @Test fun todoUsesDueAndDateOnlyUsesLocalEndOfDay() {
        val item = readFeed(event("DTSTART:20270101T130000Z\r\nDUE;VALUE=DATE:20270303",
            kind = "VTODO", extra = "STATUS:COMPLETED"), "平台甲").single()
        val end = LocalDateTime.of(2027, 3, 3, 23, 59).atZone(ZoneId.systemDefault()).toInstant()
        assertEquals(end.toEpochMilli(), item.deadline)
        assertTrue(item.done)
        assertEquals(Instant.parse("2027-03-03T10:00:00Z").toEpochMilli(),
            readFeed(event("DUE:20270303T1000Z", kind = "VTODO"), "甲").single().deadline)
    }

    @Test fun invalidOrRecurringEntriesCannotSpillAcrossEvents() {
        val invalid = event("DTSTART:20270230T100000Z") + event("DTSTART;TZID=Unknown/Zone:20270303T090000") +
            event(extra = "RRULE:FREQ=DAILY") + event(extra = "RECURRENCE-ID:20270303T100000Z") +
            event(extra = "STATUS:CANCELLED") + event(id = "") + event(title = "") + event(whenLine = "") +
            event(title = "https://invalid.example/") + event("DTSTART:20271231T240000Z")
        assertTrue(readFeed(invalid, "甲").isEmpty())
        assertEquals("独立任务", readFeed(invalid + event(title = "独立任务"), "甲").single().title)
    }

    @Test fun repeatedUidUsesLatestSequenceAndDoesNotClobberOtherPlatformsOrLocalRows() {
        val feed = event(extra = "SEQUENCE:2", title = "新版") + event(extra = "SEQUENCE:1", title = "旧版")
        val a = readFeed(feed, "甲").single()
        val b = readFeed(feed, "乙").single()
        assertEquals("新版", a.title)
        assertNotEquals(a.id, b.id)
        val local = StudyEntry(title = "自建", deadline = a.deadline)
        val previous = a.copy(done = true, title = "前一版", leads = setOf(15, 60), sent = setOf(60))
        val incoming = a.copy(leads = setOf(1440))
        val rows = mergeFeed(listOf(local, previous, b), listOf(incoming), 0)
        assertTrue(local in rows && b in rows)
        assertEquals(previous.copy(title = "新版"), rows.single { it.platform == "甲" })
        assertEquals(rows, mergeFeed(rows, listOf(incoming), 0))
        assertEquals(rows, mergeFeed(rows, listOf(incoming.copy(id = local.id)), 0))
    }

    @Test fun localCalendarEnvelopeLimitsAndUnsupportedComponents() {
        fun decode(source: String) = decodeLocalFeed(source.byteInputStream(), "甲")
        fun rejected(source: String) = runCatching { decode(source) }.exceptionOrNull() is IllegalArgumentException
        val start = "\uFEFFBEGIN:VCALENDAR\r\nVERSION:2.0\r\n"
        val end = "END:VCALENDAR\r\n"
        assertTrue(decode(start + end).isEmpty())
        assertEquals(1, decode(start + event() + event(id = "bad", extra = "RRULE:FREQ=WEEKLY") + end).size)
        assertTrue(rejected(start + event() + end + "unexpected"))
        assertTrue(rejected(start + event()))
        assertTrue(rejected(start + event(extra = "RRULE:FREQ=WEEKLY") + end))
        assertTrue(rejected(start + "BEGIN:VJOURNAL\r\nEND:VJOURNAL\r\n" + end))
        assertTrue(rejected("<html>网络登录</html>"))
        assertTrue(rejected("x".repeat(1024 * 1024 + 1)))
        assertTrue(runCatching { decodeLocalFeed(byteArrayOf(0xc0.toByte()).inputStream(), "甲") }
            .exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun fileAndPermissionErrorsAreNotSwallowed() {
        val io = java.io.IOException("unavailable")
        val denied = SecurityException("revoked")
        for (cause in listOf(io, denied)) {
            val stream = object : java.io.InputStream() { override fun read(): Int = throw cause }
            assertSame(cause, runCatching { decodeLocalFeed(stream, "甲") }.exceptionOrNull())
        }
    }

    @Test fun examTitlesAndCompletedStateUpdateInPlace() {
        for (name in listOf("数学考试", "期中考", "期末考", "在线测验", "English ExAm", "Exam 2")) {
            assertTrue(readFeed(event(title = name), "甲").single().exam)
        }
        val old = readFeed(event(title = "example 作业"), "甲").single()
        assertFalse(old.exam)
        val updated = readFeed(event(title = "考试", extra = "STATUS:COMPLETED"), "甲")
        val merged = mergeFeed(listOf(old), updated, 0).single()
        assertTrue(merged.done && merged.exam)
        val reopened = mergeFeed(listOf(merged), listOf(old), 0).single()
        assertTrue(reopened.done)
        assertFalse(reopened.exam)
    }

    @Test fun deadlineChangeGetsFreshCycleButPastLeadsAreNotReplayed() {
        val a = readFeed(event(), "甲").single().copy(leads = setOf(15, 60))
        val now = a.deadline - 30 * 60_000L
        val first = mergeFeed(emptyList(), listOf(a), now).single()
        assertEquals(setOf(60), first.sent)
        val later = readFeed(event("DTSTART:20270304T100000Z"), "甲").single()
        val next = mergeFeed(listOf(first), listOf(later), now).single()
        assertEquals(first.id, next.id)
        assertEquals(first.leads, next.leads)
        assertTrue(next.sent.isEmpty())
    }
}
