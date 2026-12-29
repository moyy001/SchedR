package com.schedule.rachelding.data.courseimport

import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.CourseAdjustment
import com.schedule.rachelding.data.model.CustomCourse
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal enum class ImportFormat { EXCEL, WAKEUP }

internal data class ImportRow(
    val line: Int, val name: String, val place: String, val teacher: String,
    val day: Int, val start: Int, val end: Int, val fromWeek: Int, val toWeek: Int,
    val parity: Int = 0, val error: String? = null,
)

internal enum class ImportMode(val label: String) {
    SMART("智能合并"), APPEND("仅追加"), REPLACE("覆盖")
}

internal data class ImportPreview(
    val source: AppSettings, val adjustments: List<CourseAdjustment>, val mode: ImportMode,
    val accepted: List<CustomCourse>, val conflicts: List<CustomCourse>,
    val duplicates: Int, val problems: List<String>, val hiddenMatches: List<CustomCourse>,
) {
    val term = source.term.label
    val original = source.semester
    val oldById = original.courses.associateBy { it.id }
    fun selected(includeConflicts: Boolean) = if (includeConflicts) accepted + conflicts else accepted
    fun canSave(include: Boolean): Boolean {
        val chosen = selected(include)
        if (chosen.isEmpty() || chosen.size > 300) return false
        if (mode != ImportMode.REPLACE) return true
        return problems.isEmpty() && (include || conflicts.isEmpty()) &&
            (original.hidden.isNotEmpty() || chosen.toSet() != original.courses.toSet() ||
                chosen.size != original.courses.size)
    }

    fun applyTo(current: AppSettings, includeConflicts: Boolean,
                liveAdjustments: List<CourseAdjustment> = emptyList()): AppSettings {
        require(current.term.label == term && current.semester == original &&
            current.maxPeriod == source.maxPeriod && current.campus == source.campus &&
            current.periodPreset == source.periodPreset && liveAdjustments == adjustments) {
            "学期、课表或调课规则已变化，请重新选择文件。"
        }
        require(canSave(includeConflicts)) { "没有可安全保存的变更。" }
        val chosen = selected(includeConflicts)
        val byId = chosen.associateBy { it.id }
        return current.updateTerm { sem ->
            if (mode == ImportMode.REPLACE) sem.copy(courses = chosen, hidden = emptySet())
            else sem.copy(
                courses = sem.courses.map { byId[it.id] ?: it } + chosen.filterNot { it.id in oldById },
                hidden = sem.hidden - byId.keys,
            )
        }
    }
}

// Decode once on the IO dispatcher. Switching modes never reopens a provider URI or mutates data.
internal class ImportBatch(private val variants: Map<Pair<ImportMode, Boolean>, ImportPreview>) {
    fun plan(mode: ImportMode, restore: Boolean) = variants.getValue(mode to (restore && mode != ImportMode.REPLACE))
}

internal object CourseImport {
    private const val MAX_FILE = 8 * 1024 * 1024
    fun parse(input: InputStream, format: ImportFormat, settings: AppSettings) =
        read(input, format, settings, emptyList()).plan(ImportMode.SMART, false)

    fun read(input: InputStream, format: ImportFormat, settings: AppSettings,
             adjustments: List<CourseAdjustment>): ImportBatch {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(16384)
        while (true) {
            val count = input.read(chunk)
            if (count < 0) break
            require(count > 0 && out.size() + count <= MAX_FILE) { "文件无法读取或大于 8 MB，请精简后重试。" }
            out.write(chunk, 0, count)
        }
        require(out.size() > 0) { "文件为空，请重新选择。" }
        val data = out.toByteArray()
        val rows = when (format) {
            ImportFormat.EXCEL -> SheetCourses.map(ExcelRows.read(data), settings.termWeeks)
            ImportFormat.WAKEUP -> WakeUpRows.read(data)
        }
        return variants(rows, settings, format, adjustments)
    }

    private fun CustomCourse.key() = copy(
        id = "", name = name.trim(), teacher = teacher.trim(), place = place.trim(),
    )
    private fun CustomCourse.identity() = key().copy(teacher = "", place = "")

    fun preview(rows: List<ImportRow>, s: AppSettings, format: ImportFormat,
                mode: ImportMode = ImportMode.SMART, restoreHidden: Boolean = false,
                adjustments: List<CourseAdjustment> = emptyList()): ImportPreview =
        variants(rows, s, format, adjustments).plan(mode, restoreHidden)

    private fun variants(rows: List<ImportRow>, s: AppSettings, format: ImportFormat,
                         adjustments: List<CourseAdjustment>): ImportBatch {
        require(rows.isNotEmpty()) { "文件中没有课程，请确认导出的课表有数据。" }
        require(rows.size <= 1000) { "一次最多解析 1000 条排课，请拆分后重试。" }
        val valid = linkedMapOf<CustomCourse, CustomCourse>()
        val errors = mutableListOf<String>()
        var repeated = 0
        for (r in rows) {
            val reason = when {
                r.error != null -> r.error
                r.name.isBlank() -> "缺少课程名"
                r.name.length > 100 || r.place.length > 120 || r.teacher.length > 100 -> "课程名、教室或教师过长"
                r.day !in 1..7 -> "星期需为周一到周日"
                r.start !in 1..s.maxPeriod || r.end !in r.start..s.maxPeriod -> "节次需在 1–${s.maxPeriod} 节内，可先调整上课时间"
                r.fromWeek !in 1..s.termWeeks || r.toWeek !in r.fromWeek..s.termWeeks -> "周次需在 1–${s.termWeeks} 周内，可先调整学期周数"
                r.parity !in 0..2 || (r.fromWeek == r.toWeek && r.parity != 0 && r.fromWeek % 2 != r.parity % 2) -> "单双周与周次不匹配"
                else -> null
            }
            if (reason != null) {
                val label = if (format == ImportFormat.EXCEL) "第 ${r.line} 行" else "第 ${r.line} 条"
                errors += "$label · $reason"
                continue
            }
            val c = CustomCourse(r.name.trim(), r.place.trim(), r.teacher.trim(),
                r.day, r.start, r.end, r.fromWeek, r.toWeek, r.parity == 1, r.parity == 2)
            if (c.key() in valid) repeated++ else valid[c.key()] = c
        }
        val existing = s.customCourses.groupBy { it.identity() }
        val incoming = valid.values.groupingBy { it.identity() }.eachCount()
        val hidden = s.hiddenCourses
        val calendar = ImportCalendar(s, adjustments)
        val cache = mutableMapOf<CustomCourse, Set<Int>>()
        fun times(c: CustomCourse) = cache.getOrPut(c) { calendar.slots(c) }
        val occupied = s.customCourses.filterNot { it.id in hidden }.flatMapTo(mutableSetOf()) { times(it) }

        fun make(mode: ImportMode, restore: Boolean): ImportPreview {
            val replace = mode == ImportMode.REPLACE
            val used = if (replace) mutableSetOf() else occupied.toMutableSet()
            val accepted = mutableListOf<CustomCourse>()
            val conflicts = mutableListOf<CustomCourse>()
            val hiddenMatches = mutableListOf<CustomCourse>()
            val problems = errors.toMutableList()
            var duplicates = repeated
            for ((key, item) in valid) {
                val candidates = existing[item.identity()].orEmpty()
                val exact = candidates.firstOrNull { it.id !in hidden && it.key() == key }
                    ?: candidates.firstOrNull { it.key() == key }
                // A changed room or teacher is only inferred for a one-to-one timetable match.
                // Never erase an existing value when the spreadsheet omits that column.
                val old = exact ?: if (mode == ImportMode.SMART && incoming[item.identity()] == 1)
                    candidates.singleOrNull() else null
                val next = when {
                    old == null -> item
                    exact != null -> old
                    else -> old.copy(place = item.place.ifBlank { old.place },
                        teacher = item.teacher.ifBlank { old.teacher })
                }
                if (!replace && old != null) {
                    if (old.id in hidden) {
                        hiddenMatches += next
                        if (!restore) continue
                    } else {
                        if (old == next) duplicates++ else accepted += next
                        continue
                    }
                }
                val slots = times(next)
                if (slots.isEmpty() && !(replace && old != null)) {
                    problems += next.name + " · 校历、停课或教学周范围内没有可上课的时段"
                } else if (slots.any { it in used }) {
                    conflicts += next
                } else {
                    accepted += next
                    used.addAll(slots)
                }
            }
            return ImportPreview(s, adjustments.toList(), mode, accepted, conflicts, duplicates, problems, hiddenMatches)
        }
        val plans = buildMap {
            for (mode in ImportMode.entries) {
                val plain = make(mode, false)
                put(mode to false, plain)
                if (mode != ImportMode.REPLACE) put(mode to true,
                    if (plain.hiddenMatches.isEmpty()) plain else make(mode, true))
            }
        }
        return ImportBatch(plans)
    }
}
