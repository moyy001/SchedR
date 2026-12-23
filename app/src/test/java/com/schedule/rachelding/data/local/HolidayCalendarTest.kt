package com.schedule.rachelding.data.local

import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class HolidayCalendarTest {
    private val published = nationalHolidays(2026)
    private val refreshed = published.map { it.copy(name = "新" + it.name) }

    @Test fun publishedDatesAndWorkWeekendsHaveTheExactFlags() {
        fun check(year: Int, off: List<IntRange>, work: List<Int>) {
            val rows = nationalHolidays(year)
            assertEquals(rows.size, rows.distinctBy { it.date }.size)
            assertEquals(rows, rows.sortedBy { it.date })
            assertTrue(rows.all { LocalDate.parse(it.date).year == year && it.name.isNotBlank() })
            fun keys(offDay: Boolean) = rows.filter { it.off == offDay }.map {
                val date = LocalDate.parse(it.date)
                date.monthValue * 100 + date.dayOfMonth
            }
            assertEquals(off.flatMap { it.toList() }, keys(true))
            assertEquals(work, keys(false))
        }
        check(2025, listOf(101..101,128..131,201..204,404..406,501..505,531..531,601..602,1001..1008),
            listOf(126,208,427,928,1011))
        check(2026, listOf(101..103,215..223,404..406,501..505,619..621,925..927,1001..1007),
            listOf(104,214,228,509,920,1010))
        check(2027, listOf(101..103,205..213,403..405,501..505,609..609,915..915,1001..1007),
            listOf(131,214,508,926,1009))
        assertTrue(nationalHolidays(2028).isEmpty())
    }

    @Test fun builtInAppearsBeforeCacheAndNeverNeedsANetworkOnColdStart() = runBlocking {
        val reads = AtomicInteger()
        val requests = AtomicInteger()
        val calendar = HolidayCalendar(2026, { reads.incrementAndGet(); null }, {}, {
            requests.incrementAndGet(); error("offline")
        })
        assertEquals(HolidaySource.BUILTIN, calendar.state.value.source)
        assertEquals(published, calendar.state.value.days)
        assertEquals(0, reads.get())
        coroutineScope { repeat(24) { launch { calendar.load() } } }
        assertEquals(1, reads.get())
        assertEquals(0, requests.get())
        calendar.load(force = true)
        assertTrue(calendar.state.value.failed)
        assertFalse(calendar.state.value.loading)
        assertEquals(published, calendar.state.value.days)
        assertEquals(1, requests.get())
    }

    @Test fun cachedRowsSurviveServerFailuresAndCorrectlyReplaceBuiltIn() = runBlocking {
        var disk: List<HolidayDay>? = null
        var online = true
        val load = { HolidayCalendar(2026, { disk }, { disk = it }, {
            if (online) refreshed.reversed() else throw IOException("No network")
        }) }
        val first = load()
        first.load(force = true)
        assertEquals(HolidaySource.NETWORK, first.state.value.source)
        assertEquals(refreshed, disk)
        online = false
        val reboot = load()
        reboot.load()
        assertEquals(HolidaySource.CACHE, reboot.state.value.source)
        reboot.load(force = true)
        assertEquals(HolidaySource.CACHE, reboot.state.value.source)
        assertEquals(refreshed, reboot.state.value.days)
        assertTrue(reboot.state.value.failed)
        assertEquals(refreshed, disk)
    }

    @Test fun emptyMalformedTruncatedWrongYearOrConflictingResponsesNeverReplaceGoodData() = runBlocking {
        val first = refreshed.first()
        val cases = listOf(
            emptyList(), refreshed.drop(1), refreshed + first,
            nationalHolidays(2027), refreshed.drop(1) + first.copy(date = "2026-02-30"),
            refreshed.drop(1) + first.copy(off = !first.off),
            refreshed.drop(1) + first.copy(name = " "),
            refreshed.drop(1) + first.copy(name = "a\nb"),
        )
        for (invalid in cases) {
            var wrote = false
            val year = HolidayCalendar(2026, { invalid }, { wrote = true }, { invalid })
            year.load()
            assertEquals(HolidaySource.BUILTIN, year.state.value.source)
            year.load(force = true)
            assertTrue(year.state.value.failed)
            assertFalse(wrote)
            assertEquals(published, year.state.value.days)
        }
    }

    @Test fun readingOrSavingErrorsDoNotLoseTheInMemorySchedule() = runBlocking {
        val calendar = HolidayCalendar(2026,
            { throw IOException("corrupt") }, { throw IOException("no space") }, { refreshed })
        calendar.load()
        assertEquals(published, calendar.state.value.days)
        calendar.load(force = true)
        assertTrue(calendar.state.value.saveFailed)
        assertFalse(calendar.state.value.failed)
        assertEquals(refreshed, calendar.state.value.days)
    }

    @Test fun crossYearCalendarUsesBothPublishedYearsWithoutInferringSchoolClosures() {
        val start = LocalDate.of(2026, 12, 28)
        val map = (published + nationalHolidays(2027)).associateBy { it.date }
        val marks = (0L..6L).mapNotNull { map[start.plusDays(it).toString()] }
        assertEquals(listOf("2027-01-01", "2027-01-02", "2027-01-03"), marks.map { it.date })
        assertTrue(marks.all { it.name == "元旦" && it.off })
        val app = AppSettings(year = 2026, termNumber = 1)
        assertEquals(17, app.todayWeek(start))
        assertTrue(app.plan(start.plusDays(4)).run)
        assertFalse(app.plan(start.plusDays(4)).rest)
    }

    @Test fun unavailableYearsRemainEmptyAndAnExplicitRetryWorks() = runBlocking {
        var attempts = 0
        val example = published.map { it.copy(date = "2028" + it.date.drop(4)) }
        val year = HolidayCalendar(2028, { null }, {}, {
            attempts++
            if (attempts == 1) emptyList() else example
        })
        coroutineScope { repeat(10) { launch { year.load() } } }
        assertEquals(1, attempts)
        assertTrue(year.state.value.failed)
        assertEquals(HolidaySource.NONE, year.state.value.source)
        assertTrue(year.state.value.days.isEmpty())
        year.load(force = true)
        assertEquals(example, year.state.value.days)
        assertFalse(year.state.value.failed)
    }

    @Test fun cancellationDoesNotLeaveRefreshStuck() = runBlocking {
        val year = HolidayCalendar(2026, { null }, {}, { throw CancellationException("left page") })
        try {
            year.load(force = true)
            fail("Expected cancellation to propagate")
        } catch (_: CancellationException) {
            assertFalse(year.state.value.loading)
            assertEquals(HolidaySource.BUILTIN, year.state.value.source)
        }
        Unit
    }

    @Test fun timorReplyAndOldDiskFormatSupportWorkDaysAndOmittedDates() {
        val body = """{"code":0,"holiday":{"01-01":{"name":"元旦","holiday":true,"wage":3},
            "01-04":{"name":"元旦补班","holiday":false,"date":"2026-01-04"}}}"""
        val rows = parseHolidays(2026, body)
        assertEquals(listOf(HolidayDay("2026-01-01","元旦",true),HolidayDay("2026-01-04","元旦补班",false)), rows)
        val disk = holidayJson.encodeToString(rows)
        assertEquals(rows, holidayJson.decodeFromString<List<HolidayDay>>(disk))
        for (bad in listOf(body.replace("2026-01-04","2027-01-04"),
            body.replace("\"code\":0","\"code\":500"), "<html>校园网登录</html>",
            body.replace("\"holiday\":true,", ""), "{}", """{"code":0,"holiday":null}""")) {
            assertTrue(runCatching { parseHolidays(2026,bad) }.isFailure)
        }
    }

    @Test fun httpErrorsEmptyPayloadsAndRejectedDatesDoNotEraseRealRows() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val url = server.url("/api/holiday/year/2026").toString()
            val year = HolidayCalendar(2026, { null }, {}, { HolidayRepo.fetch(2026, url) })
            for (reply in listOf(MockResponse().setResponseCode(503),
                MockResponse().setBody(""),
                MockResponse().setBody(" ".repeat(256 * 1024 + 1)),
                MockResponse().setBody("""{"code":0,"holiday":{}}"""))) {
                server.enqueue(reply)
                year.load(force = true)
                assertTrue(year.state.value.failed)
                assertEquals(published, year.state.value.days)
            }
            val fields = published.joinToString(",") {
                """"${it.date.takeLast(5)}":{"name":"${it.name}","date":"${it.date}","holiday":${it.off}}"""
            }
            server.enqueue(MockResponse().setBody("""{"code":0,"holiday":{$fields}}"""))
            year.load(force = true)
            assertFalse(year.state.value.failed)
            assertEquals(HolidaySource.NETWORK, year.state.value.source)
            assertEquals(published, year.state.value.days)
            assertEquals(5, server.requestCount)
        }
    }
}
