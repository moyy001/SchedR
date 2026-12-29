package com.schedule.rachelding.ui.laundry

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/** 海乐生活的分类字段有时缺失，机型以查询的品类为准；不能把未命名的烘干机算成洗衣机。 */
internal enum class Appliance(val code: String, val label: String) {
    WASH("00", "洗衣机"), DRY("02", "烘干机"),
}

internal enum class Condition(val label: String) {
    IDLE("空闲"), RUNNING("运行中"), OTHER("异常");

    companion object {
        fun of(state: Int) = when (state) {
            1 -> IDLE
            2 -> RUNNING
            else -> OTHER
        }
    }
}

internal data class Machine(
    val id: Long,
    val name: String,
    val building: String,
    val state: Int,
    val finishAt: Long? = null,
    val reserve: Int? = null,
    val observedAt: Long? = null,
) {
    val status = Condition.of(state)

    fun detail(now: Long): String = when (status) {
        Condition.IDLE -> "设备空闲，前往现场扫码使用"
        Condition.OTHER -> if (state == 3) "设备故障，请选其他机器" else "状态待确认，请稍后刷新"
        Condition.RUNNING -> {
            val minutes = minutesLeft(now)
            when {
                finishAt == null -> "正在使用，暂未提供结束时间"
                finishAt <= now -> "预计时间已到，刷新确认状态"
                minutes == null -> "结束时间待确认，请稍后刷新"
                else -> {
                    val clock = CampusLaundry.clock(finishAt, false)
                    val label = when (reserve) {
                        1 -> " · 可预约"
                        0 -> " · 已被约"
                        else -> ""
                    }
                    "预计 $clock 结束 · 约 $minutes 分钟$label"
                }
            }
        }
    }
}

/** School point and naming conventions: moyy001/zaozhuang-laundry-station (MIT). */
internal object CampusLaundry {
    const val POSITION = 512L
    const val DEFAULT_BUILDING = "2号楼"
    const val COMMON = "公共洗衣房"
    const val OTHER = "其他设备"

    private val zone = ZoneId.of("Asia/Shanghai")
    private val stamp = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)
    private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(zone)
    private val seconds = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT).withZone(zone)
    fun finish(value: String): Long? = runCatching {
        LocalDateTime.parse(value.trim(), stamp).atZone(zone).toInstant().toEpochMilli()
    }.getOrNull()
    fun clock(ms: Long, full: Boolean = true): String =
        (if (full) seconds else time).format(Instant.ofEpochMilli(ms))

    fun eta(ms: Long, now: Long): String {
        val nextDay = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate() >
            Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (if (nextDay) "明日 " else "") + clock(ms, false)
    }

    private val floor = Regex(
        """^(?:(?:学生)?(?:宿舍|公寓)[楼区]?\s*)?第?\s*([0-9]{1,3}|[一二两三四五六七八九十]{1,3})\s*(?:号\s*(?:宿舍楼|公寓楼|楼|栋|公寓)|栋|幢|#楼?)""",
    )
    private val wing = Regex("""^(?:第\s*)?0*(\d{1,3})(?:号)?([a-zA-Z])(?=[\s_-]|\d)""")
    private val digit = Regex("""\d+""")
    private fun number(input: String): Int? {
        input.toIntOrNull()?.let { return it.takeIf { i -> i in 1..999 } }
        val s = input.replace('两', '二')
        fun unit(t: String) = if (t.length != 1) null else "零一二三四五六七八九".indexOf(t[0]).takeIf { it > 0 }
        if ('十' !in s) return unit(s)
        val a = s.substringBefore('十')
        val b = s.substringAfter('十')
        return 10 * (if (a.isEmpty()) 1 else unit(a) ?: return null) +
            (if (b.isEmpty()) 0 else unit(b) ?: return null)
    }

    fun building(raw: String): String {
        val name = Normalizer.normalize(raw, Normalizer.Form.NFKC).trim()
        wing.find(name)?.let { m ->
            val n = number(m.groupValues[1]) ?: return OTHER
            return "$n${m.groupValues[2].uppercase(Locale.ROOT)}号楼"
        }
        floor.find(name)?.let { m -> number(m.groupValues[1])?.let { return "${it}号楼" } }
        return if (name.startsWith("洗衣房") || name.startsWith("公共洗衣房")) COMMON else OTHER
    }

    // Sort by floor/machine numbers, independent of availability, locale and API page order.
    private fun key(value: String) = digit.replace(
        Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT),
    ) { it.value.padStart(12, '0') }

    fun machines(rows: Collection<Machine>) =
        rows.sortedWith(compareBy<Machine> { key(it.name) }.thenBy { it.id })

    fun buildings(names: Collection<String>, pinned: String?): List<String> =
        names.distinct().sortedWith(
            compareBy<String> { it != pinned }.thenBy { it != DEFAULT_BUILDING }
                .thenBy { it == OTHER }.thenBy { it == COMMON }.thenBy { key(it) },
        )

    fun choose(options: List<String>, saved: String?, pinned: String?): String? =
        listOfNotNull(saved, pinned, DEFAULT_BUILDING).firstOrNull { it in options } ?: options.firstOrNull()
}

/** Each category keeps its last complete snapshot and time; an error never becomes "0 machines". */
internal data class Stock(
    val machines: List<Machine> = emptyList(),
    val updatedAt: Long? = null,
    val error: String? = null,
    // Requests already in flight when the subscription starts cannot satisfy it.
    val requestedAt: Long? = updatedAt,
) {
    val ready get() = updatedAt != null
    val byBuilding = machines.groupBy { it.building }
    fun at(building: String?) = byBuilding[building].orEmpty()

    fun update(snapshot: List<Machine>?, now: Long, message: String): Stock = when {
        snapshot == null -> copy(error = message)
        snapshot.isEmpty() && machines.isNotEmpty() -> copy(error = "本次没有返回设备")
        else -> {
            val previous = machines.associateBy { it.id }
            Stock(CampusLaundry.machines(snapshot.map { it.observed(previous[it.id], now) }), now)
        }
    }
}

internal data class LaundryState(
    val stock: Map<Appliance, Stock> = emptyMap(),
    val type: Appliance = Appliance.WASH,
    val selected: String? = null,
    val pinned: String? = null,
    val filter: Condition? = null,
    val loading: Boolean = false,
) {
    val buildings = CampusLaundry.buildings(stock.values.flatMap { it.byBuilding.keys }, pinned)
    val current = stock[type] ?: Stock()
    val all = current.at(selected)
    val counts = all.groupingBy { it.status }.eachCount()
    val visible = (if (filter == null) all else all.filter { it.status == filter }).byAvailability()

    fun refreshed(result: Map<Appliance, Stock>): LaundryState {
        val options = CampusLaundry.buildings(result.values.flatMap { it.byBuilding.keys }, pinned)
        // A failed type must not silently change a remembered building to another building.
        val keep = selected != null && result.values.any { !it.ready }
        val choice = if (keep) selected else CampusLaundry.choose(options, selected, pinned)
        return copy(stock = result, selected = choice, loading = false,
            filter = if (selected == choice) filter else null)
    }
}
