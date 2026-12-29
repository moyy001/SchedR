package com.schedule.rachelding.ui.laundry

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LaundryDeliveryTest {
    private val start = 1_800_000_000_000L
    private val end = start + 20 * REFRESH_MS
    private val at = end - 3 * REFRESH_MS
    private val washer = Machine(2L, "1号楼2号机", "1号楼", 2, end, observedAt = start)
    private val idle = washer.copy(state = 1, finishAt = null)
    private val watch = LaundryWatch.from(Appliance.WASH, washer, start + 1_000)!!
        .withPreview(3, start + 1_000)

    @Test fun exactlyOnePreviewThenSeparateDueCheck() {
        assertEquals(LaundryStep.WAIT, watch.nextStep(at - 1, washer, at - 1))
        assertEquals(LaundryStep.WAIT, watch.nextStep(at, washer, null))
        assertEquals(LaundryStep.PREVIEW, watch.nextStep(at, washer, at))
        val saved = watch.after(LaundryStep.PREVIEW, true)!!
        assertEquals(watch.token, saved.token)
        assertNull(saved.previewAt)
        assertEquals(LaundryStep.WAIT, saved.nextStep(at + 30_000, washer, at + 30_000))
        assertEquals(LaundryStep.BUSY, saved.nextStep(end, washer, end))
        assertNull(saved.after(LaundryStep.BUSY, true))
    }

    @Test fun blockedPreviewAndFinalRemainRetryableUntilTooLate() {
        val blocked = watch.after(LaundryStep.PREVIEW, false)!!
        assertEquals(watch, blocked)
        assertEquals(LaundryStep.PREVIEW, blocked.nextStep(at + 30_000, null, at + 30_000))
        assertEquals(LaundryStep.SKIP_PREVIEW, blocked.nextStep(end - 30_000, null, at))
        for (result in listOf(LaundryStep.BUSY, LaundryStep.CHECK, LaundryStep.IDLE)) {
            val pending = blocked.after(result, false)!!
            assertNull(pending.previewAt)
            assertEquals(watch.token, pending.token)
            assertEquals(LaundryStep.IDLE, pending.nextStep(end + 2_000, idle, end))
            assertNull(pending.after(LaundryStep.IDLE, true))
            assertEquals(LaundryStep.EXPIRE, pending.nextStep(end + MAX_LATENESS + 1, idle, end))
            assertNull(pending.after(LaundryStep.EXPIRE, false))
        }
    }

    @Test fun receiverReschedulesBothTimersOrOnlyUsefulStages() {
        assertEquals(listOf(false to end, true to at), watch.restoreTimes(start))
        assertEquals(listOf(false to end, true to (at + 1)), watch.restoreTimes(at + 1))
        assertEquals(listOf(false to end), watch.restoreTimes(end - 30_000))
        assertEquals(listOf(false to end), watch.after(LaundryStep.PREVIEW, true)!!.restoreTimes(start))
        assertEquals(listOf(false to (end + MAX_LATENESS)), watch.restoreTimes(end + MAX_LATENESS))
        assertTrue(watch.restoreTimes(end + MAX_LATENESS + 1).isEmpty())
        assertEquals(LaundryStep.WAIT, watch.nextStep(start + 999, idle, at))
    }

    @Test fun latePreviewReplyCannotStandInForTheFinalCheck() {
        assertEquals(LaundryStep.SKIP_PREVIEW, watch.nextStep(end + 1, washer, at))
        assertEquals(LaundryStep.SKIP_PREVIEW, watch.nextStep(end, null, null))
        val pending = watch.after(LaundryStep.SKIP_PREVIEW, false)!!
        assertEquals(LaundryStep.WAIT, pending.nextStep(end, washer, end - 1))
        assertEquals(LaundryStep.CHECK, pending.nextStep(end, null, end))
        assertEquals(LaundryStep.CHECK, pending.nextStep(end, idle.copy(id = 3L), end))
        assertEquals(LaundryStep.IDLE, pending.nextStep(end, idle, end))
    }

    @Test fun revisedEstimateDisablesOldPreviewButKeepsOriginalDeadline() {
        val later = washer.copy(finishAt = end + REFRESH_MS)
        val step = watch.nextStep(at, later, at)
        assertEquals(LaundryStep.CHANGED, step)
        val saved = watch.after(step, false)!!
        assertTrue(saved.estimateChanged)
        assertFalse(saved.sameRun(Appliance.WASH, washer))
        assertEquals(listOf(false to end), saved.restoreTimes(start))
        assertEquals(LaundryStep.WAIT, saved.nextStep(at + 1, later, at + 1))
        assertEquals(LaundryStep.BUSY, saved.nextStep(end, later, end))
        assertEquals(saved, LaundryWatch.decode(saved.token, saved.encode()))
    }

    @Test fun earlyIdleBeatsPreviewAndPermissionFailureDoesNotLoseFollow() {
        assertEquals(LaundryStep.IDLE, watch.nextStep(at, idle, at))
        assertNull(watch.after(LaundryStep.IDLE, true))
        val keep = watch.after(LaundryStep.IDLE, false)!!
        assertTrue(keep.estimateChanged)
        assertEquals(listOf(false to end), keep.restoreTimes(at))
        assertEquals(LaundryStep.IDLE, keep.nextStep(at + 1, idle, null))
    }

    @Test fun oldWatchFallsBackToObservedTimeAndInvalidSavedTimeIsRejected() {
        assertEquals(watch, LaundryWatch.decode(watch.token, watch.encode()))
        val row = JSONObject(watch.encode())
        row.remove("savedAt")
        row.remove("changed")
        assertEquals(watch.copy(savedAt = start), LaundryWatch.decode(watch.token, row.toString()))
        assertNull(LaundryWatch.decode(watch.token, row.put("savedAt", end).toString()))
        assertNull(LaundryWatch.decode(watch.token, row.put("savedAt", start - 1).toString()))
    }

    @Test fun unverifiedPreviewMustNotClaimStatusAndDryingUsesDifferentCopy() {
        assertTrue(watch.previewCopy(false).second.contains("暂未确认"))
        assertEquals("快洗完了", watch.previewCopy(true).first)
        assertEquals("快烘干了", watch.copy(type = Appliance.DRY).previewCopy(true).first)
    }
}
