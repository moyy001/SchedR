package com.schedule.rachelding.ui.laundry

import org.junit.Assert.*
import org.junit.Test

class LaundryCapsuleTest {
    private val t = 1_800_000_000_000L
    private val end = t + 10 * REFRESH_MS
    private val washer = Machine(1, "2号楼1号机", "2号楼", 2, end)
    private val dryer = Machine(2, "1号楼2号机", "1号楼", 1)
    private val watch = LaundryWatch.from(Appliance.WASH, washer, t)!!
    private val source = CapsuleSource(emptyList(), mapOf(
        Appliance.WASH to Stock(listOf(washer), t), Appliance.DRY to Stock(listOf(dryer), t),
    ), "1号楼", Appliance.DRY)

    @Test fun firstLaunchDoesNotAssumeDefaultDormOrFetchAnything() {
        val first = source.copy(selected = null)
        assertNull(first.needsQuery(t + 3 * REFRESH_MS))
        assertEquals(LaundryCapsuleData(), first.project(t))
    }

    @Test fun sameTypeSameBuildingOnlyWithValidData() {
        val rows = listOf(dryer, dryer.copy(id = 3), dryer.copy(id = 4, building = "2号楼"),
            dryer.copy(id = 5, reserve = 0), dryer.copy(id = 6, state = 2))
        val data = source.copy(stock = mapOf(Appliance.DRY to Stock(rows, t)))
        assertEquals("空闲 2 台", data.project(t).text)
        assertEquals("02", data.project(t).typeCode)
        assertEquals("1号楼", data.project(t).building)
        assertEquals("idle", data.project(t).tone)
        assertEquals("暂无空闲", source.copy(selected = "2号楼", preferred = Appliance.WASH).project(t).text)
        assertEquals("洗烘状态", data.copy(selected = "3号楼").project(t).text)
        assertEquals("洗烘状态", data.copy(preferred = Appliance.WASH).project(t).text)
    }

    @Test fun lateFailedOrEmptyResponseNeverBecomesZeroVacancies() {
        val data = listOf(Stock(), Stock(emptyList(), t), Stock(listOf(dryer), t, "offline"),
            Stock(listOf(dryer), t - 90_001), Stock(listOf(dryer), t + 1),
            Stock(listOf(dryer.copy(state = 3)), t))
        for (batch in data) {
            val pill = source.copy(stock = mapOf(Appliance.DRY to batch)).project(t)
            assertEquals("洗烘状态", pill.text)
        }
    }

    @Test fun refreshOnlyOnDemandAndShareCurrentChecks() {
        assertNull(source.needsQuery(t + REFRESH_MS - 1))
        assertEquals(Appliance.DRY, source.needsQuery(t + REFRESH_MS))
        assertEquals(Appliance.DRY, source.needsQuery(t - 1))
        assertNull(source.copy(blocked = setOf(Appliance.DRY)).needsQuery(t + REFRESH_MS))
        val watching = source.copy(watches = listOf(watch))
        assertEquals(Appliance.WASH, watching.needsQuery(t + REFRESH_MS))
        assertEquals(Appliance.DRY, watching.needsQuery(end + MAX_LATENESS + 1))
    }

    @Test fun nearestActiveFollowOverridesPreferredDormAndOnlyRoundsUp() {
        val soon = washer.copy(id = 3, name = "2号楼3号机", finishAt = t + 5 * REFRESH_MS)
        val nearest = LaundryWatch.from(Appliance.WASH, soon, t)!!
        val all = source.copy(watches = listOf(watch, nearest),
            stock = mapOf(Appliance.WASH to Stock(listOf(washer, soon), t)))
        val pill = all.project(t + 1)
        assertEquals("剩 5 分钟", pill.text)
        assertEquals("urgent", pill.tone)
        assertEquals("00", pill.typeCode)
        assertEquals("2号楼", pill.building)
        assertEquals("running", source.copy(watches = listOf(watch)).project(t).tone)
        assertEquals("洗烘状态", all.project(t + 90_001).text)
    }

    @Test fun onlyNewMatchingIdleReplyCanConfirmCompletion() {
        val idle = washer.copy(state = 1, finishAt = null)
        fun pill(row: Machine, now: Long, request: Long = now) =
            source.copy(watches = listOf(watch), stock = mapOf(
                Appliance.WASH to Stock(listOf(row), now, requestedAt = request))).project(now)
        assertEquals("剩 1 分钟", pill(washer, end - 1).text)
        assertEquals("待确认", pill(washer, end).text)
        assertEquals("待确认", pill(washer.copy(finishAt = end + REFRESH_MS), end).text)
        assertEquals("洗烘状态", pill(idle, t + 1, t).text)
        assertEquals("洗烘状态", pill(idle.copy(id = 2), end).text)
        assertEquals("已空闲", pill(idle, end).text)
    }

    @Test fun shortConfirmationExpiresInsteadOfBecomingAPermanentBadge() {
        val data = source.copy(confirmed = watch to end, stock = mapOf(
            Appliance.WASH to Stock(listOf(washer.copy(state = 1)), end),
            Appliance.DRY to Stock(listOf(dryer), end),
        ))
        assertEquals("已空闲", data.project(end).text)
        assertEquals("空闲 1 台", data.project(end + REFRESH_MS).text)
    }
}
