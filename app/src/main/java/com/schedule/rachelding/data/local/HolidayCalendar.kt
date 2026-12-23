package com.schedule.rachelding.data.local

import java.time.LocalDate
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Same wire format as the existing holidays_<year>.json files. */
@Serializable
data class HolidayDay(val date: String, val name: String, val off: Boolean)

/**
 * National markings only, never a school day override. Dates include weekends in
 * the announced break; a working weekend must be explicitly listed, not inferred.
 * 国办发明电〔2024〕12号、〔2025〕7号、〔2026〕10号。出处见 CAMPUS.md。
 */
internal fun nationalHolidays(year: Int): List<HolidayDay> = buildList {
    fun holiday(name: String, month: Int, day: Int, length: Int) {
        val start = LocalDate.of(year, month, day)
        repeat(length) { add(HolidayDay(start.plusDays(it.toLong()).toString(), name, true)) }
    }
    fun work(month: Int, day: Int, name: String) {
        add(HolidayDay(LocalDate.of(year, month, day).toString(), "${name}补班", false))
    }
    when (year) {
        2025 -> {
            holiday("元旦", 1, 1, 1)
            holiday("春节", 1, 28, 8)
            work(1, 26, "春节"); work(2, 8, "春节")
            holiday("清明节", 4, 4, 3)
            holiday("劳动节", 5, 1, 5); work(4, 27, "劳动节")
            holiday("端午节", 5, 31, 3)
            holiday("国庆节、中秋节", 10, 1, 8)
            work(9, 28, "国庆节"); work(10, 11, "国庆节")
        }
        2026 -> {
            holiday("元旦", 1, 1, 3); work(1, 4, "元旦")
            holiday("春节", 2, 15, 9)
            work(2, 14, "春节"); work(2, 28, "春节")
            holiday("清明节", 4, 4, 3)
            holiday("劳动节", 5, 1, 5); work(5, 9, "劳动节")
            holiday("端午节", 6, 19, 3)
            holiday("中秋节", 9, 25, 3)
            holiday("国庆节", 10, 1, 7)
            work(9, 20, "国庆节"); work(10, 10, "国庆节")
        }
        2027 -> {
            holiday("元旦", 1, 1, 3)
            holiday("春节", 2, 5, 9)
            work(1, 31, "春节"); work(2, 14, "春节")
            holiday("清明节", 4, 3, 3)
            holiday("劳动节", 5, 1, 5); work(5, 8, "劳动节")
            holiday("端午节", 6, 9, 1)
            holiday("中秋节", 9, 15, 1)
            holiday("国庆节", 10, 1, 7)
            work(9, 26, "国庆节"); work(10, 9, "国庆节")
        }
    }
}.sortedBy { it.date }

@Serializable
private data class HolidayReply(val code: Int, val holiday: Map<String, RemoteHoliday>)

@Serializable
private data class RemoteHoliday(val name: String, val holiday: Boolean, val date: String? = null)

internal val holidayJson = Json { ignoreUnknownKeys = true }

internal fun parseHolidays(year: Int, text: String): List<HolidayDay> {
    val reply = holidayJson.decodeFromString<HolidayReply>(text)
    require(reply.code == 0)
    return reply.holiday.map { (key, day) ->
        val date = "$year-$key"
        require(day.date.isNullOrBlank() || day.date == date)
        HolidayDay(date, day.name.trim(), day.holiday)
    }
}

internal enum class HolidaySource { NONE, BUILTIN, CACHE, NETWORK }

internal data class HolidaySnapshot(
    val days: List<HolidayDay>,
    val source: HolidaySource,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val saveFailed: Boolean = false,
)

/** One observable result per year. Disk and HTTPS are never accessed from composition. */
internal class HolidayCalendar(
    private val year: Int,
    private val readCache: () -> List<HolidayDay>?,
    private val saveCache: (List<HolidayDay>) -> Unit,
    private val fetch: () -> List<HolidayDay>,
) {
    private val official = nationalHolidays(year)
    private val current = MutableStateFlow(HolidaySnapshot(
        official, if (official.isEmpty()) HolidaySource.NONE else HolidaySource.BUILTIN,
    ))
    val state = current.asStateFlow()
    private val lock = Mutex()
    private var initialized = false

    // Reject wrong-year, truncated, duplicate and conflicting calendars, including stale old caches.
    private fun checked(days: List<HolidayDay>): List<HolidayDay> {
        require(days.size in 1..366)
        val flags = HashMap<String, Boolean>()
        for (day in days) {
            require(day.date.length == 10 && LocalDate.parse(day.date).year == year)
            require(day.name.isNotBlank() && day.name.length <= 32 && day.name.none { it.isISOControl() })
            require(flags.put(day.date, day.off) == null)
        }
        if (official.isNotEmpty()) {
            require(days.size == official.size && official.all { flags[it.date] == it.off })
        } else {
            // An empty/partial next-year placeholder is not an annual arrangement.
            require(listOf("01-01", "05-01", "10-01").all { flags["$year-$it"] == true })
        }
        return days.sortedBy { it.date }
    }

    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    suspend fun load(force: Boolean = false) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!initialized) {
                attempt { readCache()?.let(::checked) }?.let {
                    current.value = HolidaySnapshot(it, HolidaySource.CACHE)
                }
            } else if (!force) {
                return@withLock
            }
            if (!force && current.value.days.isNotEmpty()) {
                initialized = true
                return@withLock
            }
            val previous = current.value
            current.value = previous.copy(loading = true, failed = false)
            try {
                val fresh = attempt { checked(fetch()) }
                current.value = if (fresh == null) {
                    previous.copy(failed = true)
                } else {
                    val saved = attempt { saveCache(fresh) } != null
                    HolidaySnapshot(fresh, HolidaySource.NETWORK, saveFailed = !saved)
                }
                initialized = true
            } finally {
                if (current.value.loading) current.value = previous
            }
        }
    }
}
