package com.schedule.rachelding.data.courseimport

import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.slots
import com.schedule.rachelding.data.model.CourseAdjustment
import com.schedule.rachelding.data.model.CustomCourse
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.zip.DataFormatException
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/** The wire schema is a whitelist of timetable fields, never a serialized settings backup. */
internal object CourseTransfer {
    const val PREFIX = "SchedR:1:"
    const val MAX_CODE = 65536
    private const val MAX_BYTES = 384 * 1024
    private const val HEADER = "\uFEFF课程名称,星期,开始节,结束节,开始周,结束周,单双周,教师,教室\r\n"

    const val MAX_CODE_ROWS = 300 // Matches the existing import transaction limit.
    const val MAX_FILE_ROWS = 1000
    const val TOO_LONG = "口令过长，请改用 CSV 文件传递整学期课表。"
    const val CODE_LIMIT = "口令最多支持 300 条排课。可用 CSV 或 ICS 导出整学期课表。"
    const val FILE_LIMIT = "本学期排课超过 1000 条，无法完整导出。请检查重复排课。"

    // Deliberately independent of the displayed week, showWeekend, and temporary changes.
    fun visible(s: AppSettings): List<CustomCourse> {
        val hidden = s.hiddenCourses
        val max = s.maxPeriod
        val weeks = s.termWeeks
        return s.customCourses.mapNotNull { c ->
            if (c.id.isBlank() || c.id in hidden || c.name.isBlank() || c.dayOfWeek !in 1..7 ||
                c.startPeriod !in 1..max || c.endPeriod !in c.startPeriod..max ||
                c.oddOnly && c.evenOnly) return@mapNotNull null
            // A term can be shortened after courses have already been saved.
            val first = c.startWeek.coerceAtLeast(1)
            val last = c.endWeek.coerceAtMost(weeks)
            if (first > last || first == last && (c.oddOnly && first % 2 == 0 || c.evenOnly && first % 2 == 1))
                return@mapNotNull null
            if (first == c.startWeek && last == c.endWeek) c else c.copy(startWeek = first, endWeek = last)
        }
    }

    private fun semester(s: AppSettings): List<CustomCourse> = visible(s).also {
        require(it.isNotEmpty()) { "本学期没有可分享的排课。" }
        require(it.size <= MAX_FILE_ROWS) { FILE_LIMIT }
    }

    private fun table(s: AppSettings, teachers: Boolean, spreadsheet: Boolean): ByteArray {
        val rows = semester(s)
        require(spreadsheet || rows.size <= MAX_CODE_ROWS) { CODE_LIMIT }
        fun quote(raw: String): String {
            val value = raw.trim()
            // Spreadsheet programs can execute formulas even inside quoted CSV fields.
            val guarded = spreadsheet && value.isNotEmpty() &&
                value.dropWhile { it.isWhitespace() || it.isISOControl() || it == '\uFEFF' }
                    .firstOrNull()?.let { it in "=+-@＝＋－＠" } == true
            return (if (guarded) "\"'" else "\"") + value.replace("\"", "\"\"") + "\""
        }
        val text = buildString {
            append(HEADER)
            for (c in rows) {
                val teacher = if (teachers) c.teacher else ""
                require(c.name.isNotBlank() && c.name.length <= 100 && c.place.length <= 120 &&
                    teacher.length <= 100 && '\u0000' !in c.name + c.place + teacher) {
                    "请检查课程的名称、教室或教师是否过长或含特殊字符。"
                }
                val parity = when { c.oddOnly -> "单周"; c.evenOnly -> "双周"; else -> "每周" }
                append(listOf(quote(c.name), c.dayOfWeek, c.startPeriod, c.endPeriod, c.startWeek,
                    c.endWeek, parity, quote(teacher), quote(c.place)).joinToString(","))
                append("\r\n")
            }
        }
        return text.encodeToByteArray()
    }

    fun csv(s: AppSettings, teachers: Boolean = false) =
        table(s, teachers, spreadsheet = true)

    // SchedR:1: + unpadded Base64URL of a zlib stream. No link lookup or clipboard polling.
    fun code(s: AppSettings, teachers: Boolean = false): String {
        val bytes = table(s, teachers, spreadsheet = false)
        val out = ByteArrayOutputStream()
        DeflaterOutputStream(out).use { it.write(bytes) }
        val code = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
        require(bytes.size <= MAX_BYTES && code.length <= MAX_CODE) { TOO_LONG }
        return code
    }

    fun preview(input: String, s: AppSettings, adjustments: List<CourseAdjustment>): ImportBatch {
        require(input.length <= MAX_CODE) { TOO_LONG }
        val text = input.trim()
        require(text.startsWith(PREFIX)) { "请粘贴以 $PREFIX 开头的 SchedR 口令。" }
        val damaged = "口令不完整或已损坏，请重新复制。"
        val payload = text.substring(PREFIX.length)
        val packed = try { Base64.getUrlDecoder().decode(payload) }
            catch (_: IllegalArgumentException) { throw IllegalArgumentException(damaged) }
        require(Base64.getUrlEncoder().withoutPadding().encodeToString(packed) == payload) { damaged }
        // Check both zlib's checksum and the exact stream boundary. Limit inflated bytes before parsing.
        val inflater = Inflater()
        val out = ByteArrayOutputStream()
        try {
            inflater.setInput(packed)
            val chunk = ByteArray(4096)
            while (!inflater.finished()) {
                val n = inflater.inflate(chunk)
                require((n > 0 || inflater.finished()) && out.size() + n <= MAX_BYTES) { damaged }
                out.write(chunk, 0, n)
            }
            require(inflater.remaining == 0) { damaged }
        } catch (_: DataFormatException) {
            throw IllegalArgumentException(damaged)
        } finally {
            inflater.end()
        }
        val data = out.toByteArray()
        val header = HEADER.encodeToByteArray()
        require(data.size > header.size && header.indices.all { data[it] == header[it] }) { damaged }
        return CourseImport.read(data.inputStream(), ImportFormat.EXCEL, s, adjustments)
    }

    private val utc = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)

    private fun escape(text: String): String = text.replace("\\", "\\\\")
        .replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\\n")
        .replace(";", "\\;").replace(",", "\\,").filterNot { it.isISOControl() }

    /** iCalendar continuation lines include their initial space in the 75-octet limit. */
    private fun StringBuilder.line(value: String) {
        var i = 0
        var count = 0
        while (i < value.length) {
            val cp = value.codePointAt(i)
            val bytes = when { cp < 128 -> 1; cp < 2048 -> 2; cp < 65536 -> 3; else -> 4 }
            if (count + bytes > 75) {
                append("\r\n ")
                count = 1
            }
            appendCodePoint(cp)
            i += Character.charCount(cp)
            count += bytes
        }
        append("\r\n")
    }

    fun ics(s: AppSettings, adjustments: List<CourseAdjustment>,
            teachers: Boolean = false, zone: ZoneId = ZoneId.systemDefault(), now: Instant = Instant.now()): ByteArray {
        val rows = semester(s)
        val timetable = s.updateTerm { it.copy(courses = rows) }
        val stamp = utc.format(now)
        var events = 0
        val calendar = buildString {
            line("BEGIN:VCALENDAR")
            line("VERSION:2.0")
            line("PRODID:-//SchedR//Timetable 1//ZH")
            line("CALSCALE:GREGORIAN")
            for (week in 1..s.termWeeks) {
                val monday = TermCalculator.weekStart(s.firstDay, week)
                // Use the same actual dates, moves, cancelled slots and teaching boundaries as the grid.
                for (slot in timetable.slots(week, adjustments)) {
                    val c = slot.course
                    if (slot.isPlaceholder || c.isAutoStudy) continue
                    val date = monday.plusDays(c.dayOfWeek - 1L)
                    val bells = s.periodTimes(date)
                    val start = bells.firstOrNull { it.period == c.startPeriod }?.start
                    val end = bells.firstOrNull { it.period == c.endPeriod }?.end
                    require(start != null && end != null && start < end) { "$date 作息不完整，请先设置上课时间。" }
                    val key = "${s.term.label}|${c.localId}|$date|${c.startPeriod}|${c.endPeriod}"
                    val uid = UUID.nameUUIDFromBytes(key.encodeToByteArray())
                    line("BEGIN:VEVENT")
                    line("UID:$uid@schedr.invalid")
                    line("DTSTAMP:$stamp")
                    line("DTSTART:" + utc.format(date.atTime(start).atZone(zone)))
                    line("DTEND:" + utc.format(date.atTime(end).atZone(zone)))
                    line("SUMMARY:" + escape(c.name))
                    if (c.place.isNotBlank()) line("LOCATION:" + escape(c.place))
                    if (teachers && c.teacher.isNotBlank()) line("DESCRIPTION:教师：" + escape(c.teacher))
                    line("END:VEVENT")
                    events++
                }
            }
            line("END:VCALENDAR")
        }
        require(events > 0) { "本学期没有有效上课时间，请检查校历、节次或停课设置。" }
        return calendar.encodeToByteArray()
    }
}
