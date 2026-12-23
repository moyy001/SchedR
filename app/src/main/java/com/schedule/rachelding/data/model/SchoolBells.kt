package com.schedule.rachelding.data.model

import java.time.LocalDate
import java.time.LocalTime

private val arrivalFields = listOf("查滞留", "查迟到", "预备")
private fun lessonFields(a: Int, b: Int) = listOf("第 $a 节上课", "第 $a 节下课", "第 $b 节上课", "第 $b 节下课")

/**
 * Stored by stable name in CampusConfig.bellEdits (wall-clock minutes, not timestamps).
 * A linked class is one timetable item but has four independently editable bells.
 * Checks are explicit, not derived by subtracting a fixed time from the class start.
 */
enum class BellRule(val title: String, val fields: List<String>, vararg clocks: String) {
    WAKE("起床", listOf("起床"), "06:10"),
    DRILL("早操", listOf("查滞留", "查迟到", "集合"), "06:40", "06:50", "06:50"),
    NORMAL_IN("上午检查与预备", arrivalFields, "07:30", "07:40", "07:40"),
    NORMAL_12("第 1–2 节", lessonFields(1, 2), "07:50", "08:35", "08:45", "09:30"),
    NORMAL_34("第 3–4 节", lessonFields(3, 4), "09:50", "10:35", "10:45", "11:30"),
    RUN_IN("上午检查与预备", arrivalFields, "07:50", "08:00", "08:00"),
    RUN_12("第 1–2 节", lessonFields(1, 2), "08:10", "08:55", "09:05", "09:50"),
    RUN_34("第 3–4 节", lessonFields(3, 4), "10:10", "10:55", "11:05", "11:50"),
    WINTER_IN("下午检查与预备", arrivalFields, "13:50", "14:00", "14:00"),
    WINTER_56("第 5–6 节", lessonFields(5, 6), "14:10", "14:55", "15:05", "15:50"),
    WINTER_78("第 7–8 节", lessonFields(7, 8)),
    WINTER_EVE_IN("晚间检查与预备", arrivalFields, "18:40", "18:50", "18:50"),
    WINTER_EVE("晚自习", lessonFields(1, 2), "19:00", "19:45", "19:55", "20:40"),
    WINTER_OUT("宿舍熄灯", listOf("熄灯"), "21:40"),
    SUMMER_IN("下午检查与预备", arrivalFields, "14:20", "14:30", "14:30"),
    SUMMER_56("第 5–6 节", lessonFields(5, 6), "14:40", "15:25", "15:35", "16:20"),
    SUMMER_78("第 7–8 节", lessonFields(7, 8)),
    SUMMER_EVE_IN("晚间检查与预备", arrivalFields, "18:50", "19:00", "19:00"),
    SUMMER_EVE("晚自习", lessonFields(1, 2), "19:10", "19:55", "20:05", "20:50"),
    SUMMER_OUT("宿舍熄灯", listOf("熄灯"), "21:50");

    val defaults = clocks.map { LocalTime.parse(it).minuteOfDay() }
    val pair get() = fields.size == 4
    val optional get() = defaults.isEmpty()

    fun error(values: List<Int>): String? {
        if (optional && values.isEmpty()) return null
        if (values.size != fields.size || values.any { it !in 0..1439 }) return "请填写 00:00 到 23:59 的时间"
        for (i in 1..values.lastIndex) {
            if (pair && values[i] <= values[i - 1]) return "${fields[i]}须晚于${fields[i - 1]}"
            if (values[i] < values[i - 1]) return "${fields[i]}不能早于${fields[i - 1]}"
        }
        return null
    }
}

enum class MorningBells(val arrival: BellRule, val first: BellRule, val second: BellRule) {
    REGULAR(BellRule.NORMAL_IN, BellRule.NORMAL_12, BellRule.NORMAL_34),
    RUNNING(BellRule.RUN_IN, BellRule.RUN_12, BellRule.RUN_34);
    val rows get() = listOf(arrival, first, second)
}

enum class SeasonBells(
    val label: String, val arrival: BellRule, val classes: BellRule,
    val eveningArrival: BellRule, val study: BellRule, val lights: BellRule,
) {
    WINTER("冬季", BellRule.WINTER_IN, BellRule.WINTER_56, BellRule.WINTER_EVE_IN, BellRule.WINTER_EVE, BellRule.WINTER_OUT),
    SUMMER("夏季", BellRule.SUMMER_IN, BellRule.SUMMER_56, BellRule.SUMMER_EVE_IN, BellRule.SUMMER_EVE, BellRule.SUMMER_OUT);

    val extra get() = if (this == SUMMER) BellRule.SUMMER_78 else BellRule.WINTER_78
    val rows get() = listOf(arrival, classes, extra, eveningArrival, study, lights)
    companion object {
        fun on(date: LocalDate) = if (date.monthValue in 5..9) SUMMER else WINTER
    }
}

fun bellRange(values: List<Int>): String = "${clockText(values.first())}–${clockText(values.last())}"

internal fun parseBell(text: String): Int? {
    val digits = text.trim().replace('：', ':')
    if (!Regex("([0-9]{1,2}):?([0-9]{2})").matches(digits)) return null
    val h = digits.dropLast(2).removeSuffix(":").toIntOrNull() ?: return null
    val m = digits.takeLast(2).toInt()
    return if (h in 0..23 && m in 0..59) h * 60 + m else null
}

/** Six standard rows, an optional pair and a separate evening block share one clock source. */
class SchoolBells internal constructor(config: CampusConfig) {
    private val data: Map<BellRule, List<Int>> = buildMap {
        for (row in BellRule.entries) {
            val edited = config.bellEdits[row.name]
            val value = edited?.takeIf { row.error(it) == null } ?: config.legacy(row) ?: row.defaults
            put(row, value)
        }
    }

    operator fun get(row: BellRule): List<Int> = data.getValue(row)

    /** Validate the actual adjacent rows, including both possible seasons and both week types. */
    fun error(row: BellRule, values: List<Int>): String? {
        row.error(values)?.let { return it }
        if (row.optional && values.isEmpty()) return null
        for (am in MorningBells.entries) for (pm in SeasonBells.entries) {
            val order = buildList {
                add(BellRule.WAKE)
                if (am == MorningBells.RUNNING) add(BellRule.DRILL)
                addAll(am.rows)
                addAll(pm.rows.filter { it == row || this@SchoolBells[it].isNotEmpty() })
            }
            val index = order.indexOf(row)
            if (index < 0) continue
            val before = order.getOrNull(index - 1)
            val after = order.getOrNull(index + 1)
            if (before != null && values.first() < get(before).last()) {
                return "不能早于${before.title}的 ${clockText(get(before).last())}"
            }
            if (after != null && values.last() > get(after).first()) {
                return "不能晚于${after.title}的 ${clockText(get(after).first())}"
            }
        }
        return null
    }

    fun periods(running: Boolean, season: SeasonBells, extraPair: Boolean = false): List<PeriodTime> {
        val am = if (running) MorningBells.RUNNING else MorningBells.REGULAR
        return buildList {
            for (row in listOf(am.first, am.second, season.classes)) {
                val v = this@SchoolBells[row]
                add(period(size + 1, v[0], v[1]))
                add(period(size + 1, v[2], v[3]))
            }
            if (extraPair) {
                val extra = this@SchoolBells[season.extra]
                if (extra.isEmpty()) {
                    // Invalid hour is the model's existing "no bell" representation. No midnight alarm.
                    for (p in 7..8) add(PeriodTime(p, -1, 0, -1, 0))
                } else {
                    add(period(7, extra[0], extra[1]))
                    add(period(8, extra[2], extra[3]))
                }
            }
            val eve = this@SchoolBells[season.study]
            add(period(size + 1, eve[0], eve[3]).copy(pause = eve[1], resume = eve[2]))
        }
    }

    private fun period(n: Int, a: Int, b: Int) = PeriodTime(n, a / 60, a % 60, b / 60, b % 60)
}

/** Read the original campus schema without changing a user's courses, dates or calendar overrides. */
private fun CampusConfig.legacy(rule: BellRule): List<Int>? {
    if (rule == BellRule.WINTER_EVE || rule == BellRule.SUMMER_EVE) {
        if (eveningEnd == 1240 || eveningEnd !in 1141..1439) return null
        val base = rule.defaults
        if (eveningEnd > base[2]) return base.dropLast(1) + eveningEnd
        // An unusually short v1 evening still takes precedence over a new default end.
        val duration = eveningEnd - base.first()
        if (duration < 3) return null
        val gap = minOf(10, duration - 2)
        val firstEnd = base.first() + (duration - gap) / 2
        return listOf(base.first(), firstEnd, firstEnd + gap, eveningEnd)
    }
    val (source, first) = when (rule) {
        BellRule.NORMAL_12 -> regular to 1
        BellRule.NORMAL_34 -> regular to 3
        BellRule.RUN_12 -> running to 1
        BellRule.RUN_34 -> running to 3
        BellRule.WINTER_56, BellRule.SUMMER_56 -> afternoon to 5
        else -> return null
    }
    if (source.isEmpty()) return null
    val result = rule.defaults.toMutableList()
    for (pt in source) if (pt.period in first..first+1 && pt.valid) {
        val i = (pt.period - first) * 2
        result[i] = requireNotNull(pt.start).minuteOfDay()
        result[i + 1] = requireNotNull(pt.end).minuteOfDay()
    }
    return result.takeIf { rule.error(it) == null }
}
