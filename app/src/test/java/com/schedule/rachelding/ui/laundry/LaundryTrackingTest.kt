package com.schedule.rachelding.ui.laundry

import org.junit.Assert.*
import org.junit.Test

class LaundryTrackingTest {
    private val start = CampusLaundry.finish("2026-01-02 22:47:00")!!
    private val end = start + 1_200_000L
    private val washer = Machine(2, "1号楼5号机", "1号楼", 2, end, observedAt = start)
    private val watch = LaundryWatch.from(Appliance.WASH, washer, start)!!

    @Test fun remainingMinutesAlwaysRoundUpBeforeDue() {
        assertEquals(20L, washer.minutesLeft(start))
        assertEquals(20L, washer.minutesLeft(start + 59_999))
        assertEquals(19L, washer.minutesLeft(start + 60_000))
        assertEquals(1L, washer.minutesLeft(end - 1))
        assertNull(washer.minutesLeft(end))
        assertEquals(Condition.RUNNING, washer.status)
    }

    @Test fun sameEstimatePreservesObservedProgressAcrossManualAndAutomaticRefreshes() {
        val snap = Stock().update(listOf(washer.copy(observedAt = null)), start, "")
        val again = snap.update(listOf(washer.copy(observedAt = null)), start + 600_000, "")
        val row = again.machines.single()
        assertEquals(start, row.observedAt)
        assertEquals(.5f, row.progress(start + 600_000))
        assertEquals(0f, row.progress(start - 1))
        assertEquals(1f, row.progress(end + 1))
        assertNull(row.copy(state = 1).progress(end))
    }

    @Test fun staleStockDoesNotCreateAFictitiousNewRun() {
        val prev = Stock(listOf(washer), start)
        val failed = prev.update(null, 0L, "offline")
        assertEquals("offline", failed.error)
        assertEquals(prev.machines, failed.machines)
        assertEquals(start, failed.update(listOf(washer), start + 1, "").machines.single().observedAt)
    }

    @Test fun cycleChangeClearsPreviousProgressAndDoesNotInheritReminder() {
        val next = start + 1000
        listOf(washer.copy(finishAt = end + 5000), washer.copy(id = 4), washer.copy(name = "1号楼6号机"))
            .forEach {
                assertEquals(next, it.observed(washer, next).observedAt)
                assertFalse(watch.sameRun(Appliance.WASH, it))
            }
        assertNull(washer.copy(state = 1).observed(washer, next).observedAt)
        assertNull(washer.copy(finishAt = null).observed(washer, next).observedAt)
    }

    @Test fun lastKnownJobAndUnknownTimesAreNotFollowable() {
        for (invalid in listOf(
            washer.copy(state = 1), washer.copy(state = 3), washer.copy(finishAt = null),
            washer.copy(finishAt = start), washer.copy(finishAt = start - 1),
            washer.copy(finishAt = start + MAX_RUN + 1), washer.copy(finishAt = Long.MAX_VALUE),
        )) {
            assertNull(invalid.minutesLeft(start))
            assertNull(LaundryWatch.from(Appliance.WASH, invalid, start))
        }
        assertNull(LaundryWatch.from(Appliance.WASH, washer.copy(id = 0), start))
        assertNull(LaundryWatch.from(Appliance.WASH, washer.copy(name = ""), start))
        assertNull(washer.copy(observedAt = end).progress(start))
        assertNull(washer.copy(observedAt = null).progress(start))
    }

    @Test fun useShanghaiTimeAndMarkMidnightRollover() {
        assertEquals("23:07", CampusLaundry.eta(end, start))
        assertEquals("明日 00:07", CampusLaundry.eta(end + 3_600_000, start))
    }

    @Test fun availabilityPutsIdleThenSoonestFinishThenUnknownAndFault() {
        val rows = listOf(
            washer.copy(id = 1, state = 3), washer, washer.copy(id = 3, finishAt = end - 15_000),
            washer.copy(id = 4, finishAt = null), washer.copy(id = 5, state = 1),
            washer.copy(id = 6, state = 1),
        )
        val state = LaundryState(mapOf(Appliance.WASH to Stock(rows, start)), selected = "1号楼")
        assertEquals(listOf(5L, 6L, 3L, 2L, 4L, 1L), state.visible.map { it.id })
        assertEquals(listOf(3L, 2L, 4L), state.copy(filter = Condition.RUNNING).visible.map { it.id })
        assertEquals(6, state.counts.values.sum())
    }

    @Test fun watchSurvivesRestartWithAnOpaqueDistinctToken() {
        assertTrue(watch.sameRun(Appliance.WASH, washer))
        assertFalse(watch.sameRun(Appliance.DRY, washer))
        assertNotEquals(watch.token, LaundryWatch.from(Appliance.WASH, washer, start)!!.token)
        assertEquals(watch, LaundryWatch.decode(watch.token, watch.encode()))
        assertEquals("1号楼", watch.building)
        assertFalse(watch.encode().contains("imei", true))
    }

    @Test fun corruptedReminderIsNotRestored() {
        assertNull(LaundryWatch.decode("invalid", watch.encode()))
        assertNull(LaundryWatch.decode(watch.token, "not-json"))
        assertNull(LaundryWatch.decode(watch.token, watch.copy(due = start).encode()))
        assertNull(LaundryWatch.decode(watch.token, watch.copy(since = -42L).encode()))
        assertNull(LaundryWatch.decode(watch.token, watch.copy(id = 0L).encode()))
        assertNull(LaundryWatch.decode(watch.token, watch.copy(name = " ").encode()))
    }

    @Test fun earlyCompletionRequiresAnExactIdentityAndExplicitIdle() {
        val free = washer.copy(state = 1, finishAt = null)
        assertEquals(Disposition.WAIT, watch.disposition(end - 10, null))
        assertEquals(Disposition.WAIT, watch.disposition(end - 10, washer))
        assertEquals(Disposition.WAIT, watch.disposition(start - 1, free))
        assertEquals(Disposition.WAIT, watch.disposition(end - 10, free.copy(name = "其他设备")))
        assertEquals(Disposition.WAIT, watch.disposition(end - 10, free.copy(id = 1)))
        assertEquals(Disposition.IDLE, watch.disposition(end - 10, free))
        assertNotNull(watch.message(Disposition.IDLE))
    }

    @Test fun aTimerAloneMustNotAssertIdleOrNotifyAgainHoursLater() {
        assertEquals(Disposition.CHECK, watch.disposition(end, null))
        assertEquals(Disposition.CHECK, watch.disposition(end, washer.copy(state = 3)))
        assertEquals(Disposition.CHECK, watch.disposition(end, washer.copy(state = 1, id = 99)))
        assertEquals(Disposition.BUSY, watch.disposition(end + 30, washer))
        assertEquals(Disposition.EXPIRED, watch.disposition(end + MAX_LATENESS + 1, washer.copy(state = 1)))
        assertTrue(watch.message(Disposition.BUSY)!!.contains("仍显示运行"))
        assertTrue(watch.message(Disposition.CHECK)!!.contains("暂未确认"))
        assertNull(watch.message(Disposition.EXPIRED))
        assertNull(watch.message(Disposition.WAIT))
    }

    @Test fun dryCycleIsIndependentAndNotPresentedAsWashing() {
        val dry = LaundryWatch.from(Appliance.DRY, washer, start + 2000)!!
        assertFalse(dry.sameDevice(Appliance.WASH, washer))
        assertEquals("烘干", dry.type.action)
        assertEquals("烘干结束", dry.type.done)
        assertEquals(start, dry.since)
        assertEquals(dry, LaundryWatch.decode(dry.token, dry.encode()))
    }

    @Test fun manualRefreshJustBeforeAutoTickWaitsOnlyTheRemainingInterval() {
        assertEquals(0L, waitForRefresh(0L, null, false, false))
        assertEquals(59_000L, waitForRefresh(60_000, 59_000, false, false))
        assertEquals(0L, waitForRefresh(119_000, 59_000, false, false))
        assertEquals(1_000L, waitForRefresh(60_000, 59_000, true, false))
        assertEquals(0L, waitForRefresh(60_000, 59_000, false, true))
        assertEquals(0L, waitForRefresh(0, 59_000, false, false))
    }
}
