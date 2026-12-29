package com.schedule.rachelding.ui.laundry

import androidx.work.ExistingWorkPolicy
import org.junit.Assert.*
import org.junit.Test

class LaundrySubscriptionTest {
    private val start = 1_800_000_000_000L
    private val floor = "1号楼"
    private val washer = Machine(2L, "1号楼2号机", floor, 2, start + 20 * REFRESH_MS)
    private val idle = washer.copy(state = 1, finishAt = null)
    private val full = Stock(listOf(washer), start)
    private val watch = VacancyWatch.start(Appliance.WASH, floor, full, start)!!
    private val fresh = Stock(listOf(idle), start + 3000, requestedAt = start + 1000)
    private val cycle = LaundryWatch.from(Appliance.WASH, washer, start)!!

    @Test fun subscribeOnlyWithFreshFullInventoryAndRunningMachines() {
        assertTrue(full.full(floor, start))
        assertFalse(full.full("2号楼", start))
        assertFalse(full.full(floor, start + 91_000))
        assertFalse(full.copy(error = "断网").full(floor, start))
        assertFalse(Stock(listOf(washer, idle), start).full(floor, start))
        assertFalse(Stock(listOf(washer.copy(state = 3)), start).full(floor, start))
        assertFalse(Stock().full(floor, start))
    }

    @Test fun vacancyRequiresNewCompleteRequestAndMatchingRoomAndKind() {
        fun check(data: Stock) = watch.findIdle(Appliance.WASH, data, start + 4000)
        assertEquals(idle, check(fresh))
        assertNull(check(fresh.copy(requestedAt = start - 1)))
        assertNull(check(fresh.copy(requestedAt = start)))
        assertNull(check(fresh.copy(updatedAt = start + 5000)))
        assertNull(check(fresh.copy(error = "partial")))
        assertNull(check(fresh.copy(machines = listOf(idle.copy(building = "2号楼")))))
        assertNull(check(fresh.copy(machines = listOf(idle.copy(reserve = 0)))))
        assertNull(check(fresh.copy(machines = listOf(washer.copy(state = 4)))))
        assertNull(check(fresh.copy(machines = emptyList())))
        assertNull(watch.findIdle(Appliance.DRY, fresh, start + 4000))
        assertNull(watch.findIdle(Appliance.WASH, fresh, start + 100_000))
    }

    @Test fun firstAvailableOnlyAndStaleCallbacksExpireEvenWithFreshRows() {
        val data = fresh.copy(machines = listOf(washer, idle, idle.copy(id = 3)))
        assertEquals(idle, watch.findIdle(Appliance.WASH, data, start + 4000))
        assertTrue(watch.active(watch.expires - 1))
        assertFalse(watch.active(watch.expires))
        assertFalse(watch.active(start - 1))
        val late = Stock(listOf(idle), watch.expires)
        assertNull(watch.findIdle(Appliance.WASH, late, watch.expires))
    }

    @Test fun subscriptionSurvivesRestartButNotCorruptionOrReplacement() {
        assertEquals(watch, VacancyWatch.decode(watch.token, watch.encode()))
        assertNull(VacancyWatch.decode("x", watch.encode()))
        assertNull(VacancyWatch.decode(watch.token, "bad"))
        assertNull(VacancyWatch.decode(watch.token, watch.copy(since = Long.MAX_VALUE).encode()))
        assertNotEquals(watch.token, VacancyWatch.start(Appliance.WASH, floor, full, start)!!.token)
    }

    @Test fun outOfOrderIdleCannotOverrideNewerRunningSnapshot() {
        val now = start + 6000
        val newer = Stock(listOf(washer), start + 4000, requestedAt = start + 2000)
        val older = fresh.copy(updatedAt = start + 5000)
        assertTrue(newer.newSnapshot(now, -1))
        assertFalse(older.newSnapshot(now, newer.requestedAt!!))
        assertFalse(newer.newSnapshot(now, newer.requestedAt!!))
        assertFalse(newer.copy(error = "offline").newSnapshot(now, -1))
        assertTrue(newer.copy(requestedAt = start + 3000).newSnapshot(now, newer.requestedAt!!))
    }

    @Test fun blockedNotificationDoesNotConsumeAndExpiryStillWins() {
        val now = start + 4000
        assertFalse(watch.deliver(Appliance.WASH, fresh, now) { false })
        val retry = Stock(listOf(idle), now + 1000)
        assertTrue(retry.newSnapshot(now + 1000, fresh.requestedAt!!))
        assertTrue(watch.deliver(Appliance.WASH, retry, now + 1000) { true })
        assertFalse(watch.deliver(Appliance.WASH, Stock(listOf(idle), watch.expires), watch.expires) {
            error("Expired subscriptions must not notify")
        })
    }

    @Test fun firstJobReplacesExitingWorkerOnlyForItsOwnAppliance() {
        assertEquals(ExistingWorkPolicy.REPLACE, subscriptionPolicy(emptyList(), Appliance.WASH))
        assertEquals(ExistingWorkPolicy.REPLACE, subscriptionPolicy(listOf(watch), Appliance.DRY))
        assertEquals(ExistingWorkPolicy.KEEP, subscriptionPolicy(listOf(watch), Appliance.WASH))
    }

    @Test fun sameIdleAlreadyNotifiedBySingleMachineConsumesWithoutSecondAlert() {
        assertTrue(watch.deliver(Appliance.WASH, fresh, start + 4_000, setOf(idle.id)) {
            error("Do not notify the same device twice")
        })
        assertFalse(watch.deliver(Appliance.DRY, fresh, start + 4_000, setOf(idle.id)) {
            error("A matching id from another category cannot consume the subscription")
        })
    }

    @Test fun unrelatedAlertDoesNotHideOrConsumeABlockedVacancyPost() {
        var attempts = 0
        assertFalse(watch.deliver(Appliance.WASH, fresh, start + 4_000, setOf(idle.id + 1)) {
            attempts++
            false
        })
        assertEquals(1, attempts)
        assertTrue(watch.deliver(Appliance.WASH, fresh, start + 5_000, emptySet()) { true })
    }

    @Test fun sharedPollingIntervalHonoursRecentRefreshAndExpiry() {
        assertEquals(180_000L, vacancyDelay(start, start, watch.expires))
        assertEquals(120_000L, vacancyDelay(start + 60_000L, start, watch.expires))
        assertEquals(0L, vacancyDelay(start + 180_000L, start, watch.expires))
        assertEquals(1L, vacancyDelay(watch.expires - 1, watch.expires - 1, watch.expires))
    }

    @Test fun advanceIsIndependentFromDueAndIsNeverReplayedLate() {
        val early = cycle.withPreview(5, start)
        val at = early.due - 5 * REFRESH_MS
        assertEquals(at, early.previewAt)
        assertEquals(early, LaundryWatch.decode(early.token, early.encode()))
        assertFalse(early.previewReady(at - 1))
        assertTrue(early.previewReady(at))
        assertFalse(early.previewReady(early.due - 1))
        assertFalse(early.previewReady(early.due))
        assertEquals(Disposition.WAIT, early.disposition(at, washer))
        val sent = early.copy(previewAt = null)
        assertEquals(cycle, LaundryWatch.decode(sent.token, sent.encode()))
        assertFalse(sent.previewReady(at))
        assertEquals(Disposition.BUSY, sent.disposition(sent.due, washer))
        assertEquals(Disposition.IDLE, sent.disposition(sent.due, idle))
        assertEquals(Disposition.CHECK, sent.disposition(sent.due, null))
    }

    @Test fun insufficientTimeOrDisabledOnlySkipsPreview() {
        assertEquals(cycle, cycle.withPreview(0, start))
        assertEquals(cycle, cycle.withPreview(5, cycle.due - 5 * REFRESH_MS))
        assertEquals(cycle, cycle.withPreview(10, cycle.due - REFRESH_MS))
        assertEquals(cycle, cycle.withPreview(-1, start))
    }
}
