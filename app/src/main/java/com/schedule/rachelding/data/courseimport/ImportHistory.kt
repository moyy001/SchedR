package com.schedule.rachelding.data.courseimport

import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.CustomCourse
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.UUID

/** Local undo stores course rows and visibility only, never account or application settings. */
@Serializable
internal data class CourseSnapshot(
    val courses: List<CustomCourse>, val hidden: List<String>,
) {
    fun digest(): String = MessageDigest.getInstance("SHA-256")
        .digest(Json.encodeToString(this).encodeToByteArray())
        .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

    companion object {
        fun of(s: AppSettings) = CourseSnapshot(s.customCourses, s.hiddenCourses.sorted())
    }
}

@Serializable
internal data class ImportRecord(
    val id: String, val term: String, val at: Long, val mode: String,
    val before: CourseSnapshot, val afterCount: Int, val afterHash: String,
) {
    fun matches(s: AppSettings) = term == s.term.label && afterHash == CourseSnapshot.of(s).digest()
}

@Serializable
internal data class ImportHistory(val entries: List<ImportRecord> = emptyList()) {
    fun push(before: AppSettings, after: AppSettings, mode: ImportMode): ImportHistory {
        require(before.term == after.term)
        val record = ImportRecord(UUID.randomUUID().toString(), before.term.label,
            System.currentTimeMillis(), mode.label, CourseSnapshot.of(before),
            after.customCourses.size, CourseSnapshot.of(after).digest())
        return ImportHistory(listOf(record) + entries.take(2))
    }

    fun undo(current: AppSettings, id: String): Pair<AppSettings, ImportHistory> {
        val record = entries.firstOrNull()
        require(record != null && record.id == id && record.matches(current)) {
            "课表已修改或学期已切换，为保护后续编辑，不能直接撤销。"
        }
        val restored = current.updateTerm {
            it.copy(courses = record.before.courses, hidden = record.before.hidden.toSet())
        }
        return restored to ImportHistory(entries.drop(1))
    }
}
