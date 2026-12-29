package com.schedule.rachelding.data.local

import android.content.Context
import com.schedule.rachelding.data.courseimport.*
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.data.TermSpec
import com.schedule.rachelding.data.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

@Serializable
data class Semester(
    val firstMonday: Long? = null,
    val weeks: Int = 20,
    val courses: List<CustomCourse> = emptyList(),
    val hidden: Set<String> = emptySet(),
    // Older and other semesters still use exactly six lessons and a separate study slot.
    val extraPair: Boolean = false,
    val firstTeachingWeek: Int = 1,
    val lastTeachingDay: Int = 7,
) {
    fun teaching(week: Int, day: Int): Boolean =
        week >= firstTeachingWeek && (week < weeks || week == weeks && day <= lastTeachingDay)
}

@Serializable
data class AppSettings(
    // Old campus settings already completed setup. Only a genuinely empty store starts the guide.
    val campusGuideComplete: Boolean = true,
    val welcomeStep: Int = 0,
    val classReminderEnabled: Boolean = false,
    val wakeReminderEnabled: Boolean = false,
    val classReminderBefore: Boolean = true,
    val classReminderOnStart: Boolean = true,
    val classReminderAdvanceMinutes: Int = 20,
    val predictiveBack: Boolean = false,
    val themeMode: String = "system",
    val glassEnabled: Boolean = true,
    val widgetDarkMode: String = "system",
    val nickname: String = "",
    val weatherLat: Double = 0.0,
    val weatherLon: Double = 0.0,
    val weatherCity: String = "",
    val showWeekend: Boolean = true,
    val gridDisplay: GridDisplay = GridDisplay(),
    val homeLayout: HomeLayout = HomeLayout(),
    val holidayMark: Boolean = true,
    val holidayRestMark: Boolean = true,
    val holidayHidden: List<String> = emptyList(),
    val nameOverrides: Map<String, String> = emptyMap(),
    // Empty or unrecognised IDs use the editable six-period campus calendar.
    val periodPreset: String = "",
    val campus: CampusConfig = CampusConfig(),
    val seenMonday: Long = Long.MIN_VALUE,
    val year: Int = 0,
    val termNumber: Int = 0,
    val semesters: Map<String, Semester> = emptyMap(),
) {
    val fixedPreset: PeriodPreset? get() = PeriodPreset.ofName(periodPreset)
    val campusMode: Boolean get() = fixedPreset == null
    val maxPeriod: Int get() = fixedPreset?.times()?.size ?: if (semester.extraPair) EXTENDED_PERIODS else MANUAL_PERIODS
    val presetName: String get() = fixedPreset?.label ?: "校园六节作息"
    val term: TermSpec get() = if (year > 0 && termNumber in 1..3) TermSpec(year, termNumber)
        else TermCalculator.autoTerm()
    private fun key(t: TermSpec) = "${t.xnm}/${t.term}"
    val semester: Semester get() = semesters[key(term)] ?: Semester()
    val termWeeks get() = semester.weeks.coerceIn(4, 30)
    val customCourses get() = semester.courses
    val hiddenCourses get() = semester.hidden
    val firstDay get() = termStartFor(term)

    fun updateTerm(transform: (Semester) -> Semester): AppSettings {
        val t = term
        return copy(year = t.xnm, termNumber = t.term,
            semesters = semesters + (key(t) to transform(semester)))
    }

    fun termStartFor(t: TermSpec): LocalDate =
        semesters[key(t)]?.firstMonday?.let { LocalDate.ofEpochDay(it) } ?: CampusConfig.defaultStart(t)
    fun todayWeek(today: LocalDate = LocalDate.now()) = TermCalculator.weekOf(firstDay, today)
    // Use the date of the class: 1 May / 1 October may fall in the middle of a teaching week.
    fun periodTimes(date: LocalDate): List<PeriodTime> =
        fixedPreset?.times() ?: campus.periods(todayWeek(date), SeasonBells.on(date), semester.extraPair)
    fun periodTimes(week: Int, dayOfWeek: Int = 1): List<PeriodTime> =
        periodTimes(TermCalculator.weekStart(firstDay, week).plusDays(dayOfWeek - 1L))
    fun plan(date: LocalDate): DayPlan {
        val day = campus.plan(firstDay, termWeeks, date)
        if (!semester.teaching(day.week, date.dayOfWeek.value)) {
            return day.copy(inTerm = false, runningWeek = false, run = false, study = false)
        }
        return if (campusMode) day else day.copy(runningWeek = false, run = false, study = false)
    }
}

private val Context.campusStore by preferencesDataStore(name = "campus")
private val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }
private val key = stringPreferencesKey("school_v1")

/** All edits are serialized in DataStore. Accounts never enter the timetable store. */
class SettingsStore(context: Context) {
    private val store = context.applicationContext.campusStore
    private fun decode(raw: String?): AppSettings = if (raw == null) ExampleCourses.fresh() else try {
        codec.decodeFromString<AppSettings>(raw)
    } catch (_: SerializationException) {
        // 损坏的备份不应导致首页在冷启动时崩溃。
        AppSettings()
    }
    val flow = store.data.map { decode(it[key]) }
    suspend fun first() = flow.first()
    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { values ->
            val old = decode(values[key])
            val updated = transform(old)
            if (updated != old) values[key] = codec.encodeToString(updated)
        }
    }

    // Kept outside school_v1: exported settings never contain undo copies of deleted rows.
    private fun undoKey(s: AppSettings) = stringPreferencesKey("course_undo_v1_${s.term.xnm}_${s.term.term}")
    private fun history(values: Preferences, current: AppSettings): ImportHistory =
        values[undoKey(current)]?.let { codec.decodeFromString<ImportHistory>(it) } ?: ImportHistory()

    internal suspend fun importHistory(): ImportHistory {
        val values = store.data.first()
        return history(values, decode(values[key]))
    }

    // One edit: either the new timetable and the snapshot both land, or neither does.
    internal suspend fun importCourses(plan: ImportPreview, include: Boolean,
                                       rules: () -> List<CourseAdjustment>) {
        store.edit { values ->
            val current = decode(values[key])
            val next = plan.applyTo(current, include, rules())
            val saved = history(values, current).push(current, next, plan.mode)
            values[undoKey(current)] = codec.encodeToString(saved)
            values[key] = codec.encodeToString(next)
        }
    }

    internal suspend fun undoImport(id: String) {
        store.edit { values ->
            val current = decode(values[key])
            val (next, remaining) = history(values, current).undo(current, id)
            if (remaining.entries.isEmpty()) values.remove(undoKey(current))
            else values[undoKey(current)] = codec.encodeToString(remaining)
            values[key] = codec.encodeToString(next)
        }
    }

    suspend fun setThemeMode(value: String) = update { it.copy(themeMode = value) }
    suspend fun setGlassEnabled(value: Boolean) = update { it.copy(glassEnabled = value) }
    suspend fun setWidgetDarkMode(value: String) = update { it.copy(widgetDarkMode = value) }
    suspend fun setPredictiveBack(value: Boolean) = update { it.copy(predictiveBack = value) }
}
