package com.schedule.rachelding.data.courseimport

import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.CourseAdjustment
import com.schedule.rachelding.data.model.CustomCourse
import com.schedule.rachelding.data.model.DayOverride
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.zip.DeflaterOutputStream
import org.junit.Assert.*
import org.junit.Test

class CourseTransferTest {
    private val row = CustomCourse("数学, \"A\"", "东楼\n三层", "教师甲", 1, 1, 2, 1, 4, id = "local-123")
    private val other = row.copy(name = "周三课", id = "other", dayOfWeek = 3)
    private val hidden = row.copy(name = "隐藏课", id = "secret")
    private val term = AppSettings(year = 2026, termNumber = 1).updateTerm { it.copy(weeks = 4) }
    private fun source(c: CustomCourse = row) = term.copy(nickname = "个人昵称").updateTerm {
        it.copy(courses = listOf(c, hidden), hidden = setOf(hidden.id))
    }

    @Test fun codeIsLocalAndOmitsHiddenRowsNamesAndPrivateIds() {
        val src = source()
        assertEquals(listOf(row), CourseTransfer.visible(src))
        val code = CourseTransfer.code(src)
        assertTrue(code.startsWith("SchedR:1:"))
        val incoming = CourseTransfer.preview("  $code\n", term, emptyList())
            .plan(ImportMode.SMART, false).accepted.single()
        assertEquals(row.copy(teacher = "", id = incoming.id), incoming)
        assertNotEquals(row.id, incoming.id)
        val changed = term.updateTerm { it.copy(courses = listOf(row.copy(id = "new", teacher = "匿名"))) }
        assertEquals(code, CourseTransfer.code(changed))
        val empty = src.updateTerm { it.copy(hidden = setOf(row.id, hidden.id)) }
        assertTrue(runCatching { CourseTransfer.code(empty) }.isFailure)
        assertTrue(runCatching { CourseTransfer.csv(empty) }.isFailure)
        assertTrue(runCatching { CourseTransfer.ics(empty, emptyList()) }.isFailure)
    }

    @Test fun fullTermIncludesSeparateWeekRangesWeekendsAndAllSubjects() {
        val first = row.copy(startWeek = 1, endWeek = 1)
        val late = row.copy(id = "late", dayOfWeek = 7, startWeek = 3, endWeek = 4, evenOnly = true)
        val mid = other.copy(startWeek = 2, endWeek = 3, oddOnly = true)
        val rows = listOf(first, late, mid)
        val src = term.copy(showWeekend = false).updateTerm {
            it.copy(courses = rows + hidden, hidden = setOf(hidden.id))
        }
        assertEquals(rows, CourseTransfer.visible(src))
        val code = CourseTransfer.code(src)
        val incoming = CourseTransfer.preview(code, term, emptyList()).plan(ImportMode.SMART, false)
        val csv = CourseImport.parse(CourseTransfer.csv(src).inputStream(), ImportFormat.EXCEL, term)
        for (plan in listOf(incoming, csv)) {
            assertEquals(rows.map { it.copy(id = "", teacher = "") }, plan.accepted.map { it.copy(id = "") })
            assertTrue(plan.conflicts.isEmpty())
            assertTrue(plan.problems.isEmpty())
        }
        val lines = CourseTransfer.ics(src, emptyList()).decodeToString().split("\r\n")
        assertEquals(3, lines.count { it == "BEGIN:VEVENT" })
        assertTrue("SUMMARY:${other.name}" in lines)
        assertFalse(lines.any { hidden.name in it || row.teacher in it })
    }

    @Test fun invalidRowsOutsideTheSemesterAreNotSharedAndLongRangesAreClipped() {
        val src = term.updateTerm {
            it.copy(courses = listOf(row.copy(endWeek = 16), row.copy(id = "invalid", startPeriod = 0),
                row.copy(id = "outside", startWeek = 5, endWeek = 12),
                row.copy(id = "parity", startWeek = 4, oddOnly = true)))
        }
        assertEquals(listOf(row), CourseTransfer.visible(src))
        assertEquals(1, ExcelRows.read(CourseTransfer.csv(src)).drop(1).size)
    }

    @Test fun oversizedSemesterNeverExportsJustTheFirstThreeHundred() {
        val rows = (1..301).map { row.copy(name = "课程$it", id = "id-$it", endWeek = 1) }
        val src = term.updateTerm { it.copy(courses = rows) }
        assertEquals(CourseTransfer.CODE_LIMIT, runCatching { CourseTransfer.code(src) }.exceptionOrNull()?.message)
        assertEquals(301, ExcelRows.read(CourseTransfer.csv(src)).drop(1).size)
        val events = CourseTransfer.ics(src, emptyList()).decodeToString().split("\r\n")
        assertEquals(301, events.count { it == "BEGIN:VEVENT" })
        assertTrue("SUMMARY:课程301" in events)
    }

    @Test fun acceptsLegacySingleRowCodeWithoutChangingItsWeekPattern() {
        val legacy = "SchedR:1:eJx7v3v_i_X7nq_ofjqh9_nyDTrPZsx_Nme-ztM9DU-Xd7_oatJ5vnvys7nzQSyI2NOJK6BiINbT3qlP-3tArGdTZz7d0QGm1i3h5VJ6Nn35884OiNlKOuY6xjomOoZADFWupKSj9HTdvJerep4t3aPEywUAI3BPPw"
        val course = CourseTransfer.preview(legacy, term, emptyList()).plan(ImportMode.SMART, false).accepted.single()
        assertEquals("旧版课程", course.name)
        assertEquals(7, course.dayOfWeek)
        assertEquals("实验楼", course.place)
        assertEquals(listOf(2, 4), course.toCourseBlock().weeks)
    }

    @Test fun previewUsesExistingMergeConflictAndUndoSemantics() {
        val prior = row.copy(teacher = "本机教师", place = "旧教室", id = "on-device")
        val before = term.updateTerm { it.copy(courses = listOf(prior)) }
        val batch = CourseTransfer.preview(CourseTransfer.code(source()), before, emptyList())
        assertEquals(1, batch.plan(ImportMode.APPEND, false).conflicts.size)
        val plan = batch.plan(ImportMode.SMART, false)
        assertEquals(prior.copy(place = row.place), plan.accepted.single())
        val after = plan.applyTo(before, false)
        val history = ImportHistory().push(before, after, plan.mode)
        assertEquals(before, history.undo(after, history.entries.single().id).first)
        val withTeacher = CourseTransfer.code(source(), teachers = true)
        val replaced = CourseTransfer.preview(withTeacher, before, emptyList()).plan(ImportMode.REPLACE, false)
        assertEquals(row.teacher, replaced.accepted.single().teacher)
    }

    @Test fun corruptOrOversizedCodesAreRejectedBeforePreview() {
        val code = CourseTransfer.code(source())
        val out = ByteArrayOutputStream()
        DeflaterOutputStream(out).use { it.write(ByteArray(400 * 1024)) }
        val oversized = CourseTransfer.PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
        for (bad in listOf("", "https://example.invalid", "SchedR:2:abc", code.dropLast(3), code + "AAAA",
            CourseTransfer.PREFIX + "@", "x".repeat(CourseTransfer.MAX_CODE + 1), oversized)) {
            assertTrue(runCatching { CourseTransfer.preview(bad, term, emptyList()) }.isFailure)
        }
    }

    @Test fun csvRoundTripAndSpreadsheetFormulaProtection() {
        val odd = row.copy(oddOnly = true)
        val bytes = CourseTransfer.csv(source(odd))
        val text = bytes.decodeToString()
        assertTrue(text.startsWith("\uFEFF课程名称,星期,"))
        for (word in listOf("个人昵称", row.teacher, row.id, hidden.name, other.name)) assertFalse(word in text)
        val decoded = CourseImport.parse(bytes.inputStream(), ImportFormat.EXCEL, term).accepted.single()
        assertEquals(odd.copy(teacher = "", id = decoded.id), decoded)
        val formulas = row.copy(name = "=42", place = " \t+100", teacher = "@SUM(1)")
        val fields = ExcelRows.read(CourseTransfer.csv(source(formulas), true)).last()
        assertEquals("'=42", fields[0])
        assertEquals("'@SUM(1)", fields[7])
        assertEquals("'+100", fields[8])
        val batch = CourseTransfer.preview(CourseTransfer.code(source(formulas)), term, emptyList())
        assertEquals("=42", batch.plan(ImportMode.SMART, false).accepted.single().name)
    }

    @Test fun eventsFollowRealDatesMovedRoomsAndActualBells() {
        val monday = term.firstDay
        val s = source().copy(campus = term.campus
            .withOverride(monday, DayOverride(dayOff = true))
            .withOverride(monday.plusDays(5), DayOverride(followDay = 1)))
        val move = CourseAdjustment(row.id, row.name, 2, CourseAdjustment.KIND_MOVE, 3, 3, 4,
            targetPlace = "新楼", note = "个人备注")
        val stop = CourseAdjustment(row.id, row.name, 3, CourseAdjustment.KIND_SUSPEND)
        val zone = ZoneOffset.ofHours(8)
        val ics = CourseTransfer.ics(s, listOf(move, stop), zone = zone, now = Instant.EPOCH).decodeToString()
        val lines = ics.split("\r\n")
        assertEquals(3, lines.count { it == "BEGIN:VEVENT" })
        assertEquals(3, lines.filter { it.startsWith("UID:") }.distinct().size)
        assertTrue("DTSTAMP:19700101T000000Z" in lines)
        for ((offset, period) in listOf(5L to 1, 9L to 3, 21L to 1)) {
            val date = monday.plusDays(offset)
            val bells = s.periodTimes(date)
            fun utc(time: java.time.LocalTime) = date.atTime(time).atOffset(zone)
                .withOffsetSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'"))
            assertTrue("DTSTART:" + utc(bells[period - 1].start!!) in lines)
            assertTrue("DTEND:" + utc(bells[period].end!!) in lines)
        }
        assertTrue("LOCATION:新楼" in lines)
        for (word in listOf("晚自习", "个人备注", row.teacher, row.id, other.name, hidden.name)) assertFalse(word in ics)
    }

    @Test fun calendarEscapesTextFoldsByUtf8BytesAndRejectsEmptySchedules() {
        val c = row.copy(name = "中文🧪".repeat(18), place = "a,b;c\\d\r\nEND:VEVENT", oddOnly = true)
        val text = CourseTransfer.ics(source(c), emptyList(), teachers = true).decodeToString()
        val lines = text.split("\r\n")
        assertTrue(lines.all { it.encodeToByteArray().size <= 75 })
        assertEquals(2, lines.count { it == "END:VEVENT" })
        assertEquals(2, lines.count { it == "DESCRIPTION:教师：教师甲" })
        assertTrue("SUMMARY:${c.name}" in text.replace("\r\n ", ""))
        assertTrue("LOCATION:a\\,b\\;c\\\\d\\nEND:VEVENT" in lines)
        assertTrue(text.endsWith("END:VCALENDAR\r\n"))
        val stop = CourseAdjustment(row.id, row.name, 1, CourseAdjustment.KIND_SUSPEND)
        assertTrue(runCatching { CourseTransfer.ics(source(c), listOf(stop, stop.copy(week = 3))) }.isFailure)
    }
}
