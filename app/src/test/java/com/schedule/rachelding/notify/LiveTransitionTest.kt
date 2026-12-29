package com.schedule.rachelding.notify

import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class LiveTransitionTest {
    private val day = LocalDate.of(2026, 12, 21)
    private val zone = ZoneId.of("Asia/Shanghai")
    private val first = CustomCourse("课程甲", "A101", "", 1, 1, 2, 1, 20, id = "a")
    private val next = CustomCourse("课程乙", "B202", "", 1, 3, 4, 1, 20, id = "b")
    private val book = AppSettings(year = 2026, termNumber = 1)
        .updateTerm { it.copy(courses = listOf(first, next)) }
        .copy(classReminderEnabled = true)

    private fun at(
        time: String, date: LocalDate = day, settings: AppSettings = book, dismissed: Set<String> = emptySet(),
    ) = ClassNotice.plan(date.atTime(LocalTime.parse(time)), settings, emptyList(), dismissed, zone)

    private fun ms(time: String, date: LocalDate = day) =
        date.atTime(LocalTime.parse(time)).atZone(zone).toInstant().toEpochMilli()

    @Test fun lessonChangesAreNotBestEffortRefreshTicks() {
        for ((justBefore, change) in listOf("08:34" to "08:35", "08:44" to "08:45", "19:44" to "19:45", "19:54" to "19:55")) {
            val plan = at(justBefore)
            assertEquals(ms(change), plan.nextAtMs)
            assertNull("Boundary $change was left on a non-waking RTC tick", plan.refreshAtMs)
        }
    }

    private fun ClassNotice.Plan.wakes(time: String, date: LocalDate = day) =
        ms(time, date) in (wakeAtMs + phaseAtMs)

    @Test fun prebookBreakResumeAndEndEvenIfEveryMinuteTickIsLost() {
        for (now in listOf("07:30", "07:50", "08:27", "08:34:59")) {
            val plan = at(now)
            assertTrue(plan.wakes("08:35"))
            assertTrue(plan.wakes("08:45"))
            assertTrue(plan.wakes("09:30"))
            assertTrue(plan.wakes("09:50"))
            // Final bell coincides with next course's 20 minute window.
            assertEquals(1, (plan.phaseAtMs + plan.wakeAtMs).count { it == ms("09:30") })
            assertTrue(plan.wakeAtMs.intersect(plan.phaseAtMs.toSet()).isEmpty())
        }
        assertEquals(ms("08:34"), at("08:33:04").refreshAtMs)
        assertFalse(at("08:33:04").wakes("08:34"))
        assertEquals(listOf(ms("08:45")), at("08:35").phaseAtMs)
        assertTrue(at("08:45").phaseAtMs.isEmpty())
        assertTrue(at("08:45").wakes("09:30"))
    }

    @Test fun delayedCallbackRecomputesTheActualLessonWithoutRingingThroughBreak() {
        val firstCard = at("07:50").state!!
        val recess = at("08:37:24").state!!
        val second = at("08:46:19").state!!
        val another = at("09:30").state!!
        assertEquals("第 1/2 节", firstCard.shortText)
        assertTrue(firstCard.alertDue)
        assertEquals("课间", recess.shortText)
        assertEquals(ms("08:45"), recess.untilMs)
        assertFalse(recess.alertDue)
        assertEquals("第 2/2 节", second.shortText)
        assertEquals(ms("09:30"), second.untilMs)
        assertEquals(44, second.remainingMinutes)
        assertFalse(second.alertDue)
        assertEquals(setOf(firstCard.occurrenceKey), setOf(second.occurrenceKey, recess.occurrenceKey))
        assertTrue(firstCard.progress!! < recess.progress!! && recess.progress < second.progress!!)
        assertNotEquals(firstCard.occurrenceKey, another.occurrenceKey)
        assertTrue(another.title.contains("课程乙"))
        assertEquals(ClassNotice.Kind.BEFORE, another.kind)
        assertEquals(ClassNotice.Kind.ONGOING, at("09:50").state?.kind)
        assertTrue(at("09:50").state!!.title.contains("课程乙"))
        assertFalse(at("10:00").state!!.alertDue)
        assertEquals(ms("08:35:15"), classNotificationExpiry(firstCard.untilMs))
    }

    @Test fun lastCourseDoesNotNeedAnotherCourseToWakeAtTheEnd() {
        val solo = book.updateTerm { it.copy(courses = listOf(first)) }
            .copy(campus = book.campus.copy(firstYear = false))
        assertEquals(listOf("08:35","08:45","09:30").map { ms(it) }, at("07:52", settings = solo).phaseAtMs)
        assertTrue(at("09:29:59", settings = solo).wakes("09:30"))
        assertNull(at("09:30", settings = solo).state)
        assertTrue(at("09:30", settings = solo).phaseAtMs.isEmpty())
    }

    @Test fun oddWeeksEveningAndUserEditedTimesUseTheRealBells() {
        val odd = day.plusWeeks(1)
        val active = at("08:13", odd)
        assertEquals(listOf(ms("08:55", odd), ms("09:05", odd)), active.phaseAtMs)
        assertTrue(active.wakes("09:50", odd))
        assertFalse(active.wakes("08:35", odd))
        val sunday = day.plusDays(6)
        val evening = at("19:00", sunday)
        assertEquals(listOf("19:45", "19:55", "20:40").map { ms(it, sunday) }, evening.phaseAtMs)
        assertEquals("课间", at("19:45", sunday).state!!.shortText)
        assertEquals("第 2/2 节", at("19:55", sunday).state!!.shortText)
        assertFalse(at("20:40", sunday).state?.live == true)
        val custom = book.copy(campus = book.campus.withTimes(BellRule.NORMAL_12, listOf(470, 510, 531, 570)))
        val plan = at("08:02", settings = custom)
        assertTrue(plan.wakes("08:30"))
        assertTrue(plan.wakes("08:51"))
        assertFalse(plan.wakes("08:35"))
        assertEquals("第 2/2 节", at("08:51", settings = custom).state!!.shortText)
    }

    @Test fun cancelAndBeforeOnlyCannotKeepOrResurrectAnOldLesson() {
        val key = at("08:00").state!!.occurrenceKey
        for (t in listOf("08:01","08:35","08:45","09:24")) {
            val plan = at(t, dismissed = setOf(key))
            assertTrue(plan.phaseAtMs.isEmpty())
            assertNull(plan.state)
            assertTrue(plan.wakes("09:30"))
        }
        val beforeOnly = book.copy(classReminderOnStart = false)
        val final = at("07:49", settings = beforeOnly)
        assertNull(final.refreshAtMs)
        assertEquals(listOf(ms("07:50")), final.phaseAtMs)
        assertNull(at("07:50", settings = beforeOnly).state)
        assertTrue(at("08:01", settings = beforeOnly).phaseAtMs.isEmpty())
        val disabled = book.copy(classReminderEnabled = false)
        assertTrue(at("08:01", settings = disabled).phaseAtMs.isEmpty())
        val onStart = book.copy(classReminderBefore = false)
        assertTrue(at("07:50", settings = onStart).wakes("08:35"))
        val off = book.copy(campus = book.campus.withOverride(day, DayOverride(dayOff = true)))
        assertTrue(at("08:10", settings = off).phaseAtMs.isEmpty())
    }

    @Test fun timeoutCannotDismissTheNextPhaseOrNextCourse() {
        // Old builds had the same PendingIntent for timeout and explicit dismissal.
        for ((boundary, expected) in listOf(
            "07:50" to "第 1/2 节", "08:35" to "课间", "08:45" to "第 2/2 节", "09:30" to "20分后",
        )) {
            val deadline = ms(boundary)
            val expiry = classNotificationExpiry(deadline)
            assertFalse(isLiveCardDismissal(ClassLiveScheduler.ACTION_REMOVED, deadline, deadline))
            assertFalse(isLiveCardDismissal(ClassLiveScheduler.ACTION_REMOVED, deadline, expiry))
            assertFalse(isLiveCardDismissal(ClassLiveScheduler.ACTION_REMOVED, deadline, expiry + 60_000))
            assertEquals(expected, at("$boundary:15").state?.shortText)
        }
        assertFalse(isLiveCardDismissal(ClassLiveScheduler.ACTION_REMOVED, 0L, ms("07:50")))
        assertFalse(isLiveCardDismissal(null, ms("07:50"), ms("07:40")))
    }

    @Test fun userSwipeBeforeBoundaryAndExplicitAcknowledgementStillSilenceTheOccurrence() {
        val deadline = ms("08:35")
        assertTrue(isLiveCardDismissal(ClassLiveScheduler.ACTION_REMOVED, deadline, deadline - 1))
        assertTrue(isLiveCardDismissal(ClassLiveScheduler.ACTION_DISMISS, 0L, deadline + 15_000))
        val dismissed = setOf(at("08:31").state!!.occurrenceKey)
        assertNull(at("08:45", dismissed = dismissed).state)
        assertTrue(at("09:30", dismissed = dismissed).state!!.title.contains("课程乙"))
    }

    @Test fun compactCountdownIsNeverShadowedByFixedText() {
        for (time in listOf("07:42", "07:57", "08:40", "09:02")) {
            val state = at(time).state!!
            assertTrue(state.live)
            assertTrue(state.untilMs > ms(time))
            assertEquals(state.shortText, chipOverride(state.shortText, state.untilMs, ms(time)))
            assertTrue(state.body.contains("A101"))
        }
        assertEquals("第 1/2 节",chipOverride("第 1/2 节", 0L, 1L))
        assertNull(chipOverride(" ", 0L, 1L))
    }

    @Test fun fallbackIgnoresMinuteRefreshAndCoversBothBellsAndDismissal() {
        val cases = mapOf("07:02" to "07:30","07:33" to "07:50", "07:50" to "08:35",
            "08:32" to "08:35", "08:35" to "08:45", "08:45" to "09:30",
            "09:26" to "09:30", "09:30" to "09:50")
        for ((time, expected) in cases) {
            val plan = at(time)
            assertEquals(time, ms(expected), plan.recoveryTarget())
            assertNotEquals(plan.refreshAtMs, plan.recoveryTarget())
        }
        val key = at("08:00").state!!.occurrenceKey
        assertEquals(ms("09:30"),at("08:12", dismissed=setOf(key)).recoveryTarget())
        assertNull(at("08:01",settings=book.copy(classReminderEnabled=false)).recoveryTarget())
    }

    @Test fun staleRecoveryRereadsEditedBellsAndDoesNotReplayAlerts() {
        val custom = book.copy(campus = book.campus.withTimes(BellRule.NORMAL_12, listOf(470, 510, 531, 570)))
        val late = at("08:35:08", settings=custom)
        assertEquals("课间",late.state?.shortText)
        assertEquals(ms("08:51"),late.recoveryTarget())
        val missed = at("08:53:32",settings=custom)
        assertFalse(missed.state!!.alertDue)
        assertEquals("第 2/2 节",missed.state.shortText)
        val evening = day.plusDays(6)
        assertEquals(ms("19:55",evening),at("19:48",evening).recoveryTarget())
    }

    @Test fun noMinuteWorkBeforeOrAfterTerm() {
        val prior = day.minusYears(1)
        val after = day.plusYears(1)
        val plan = at("02:00",prior)
        assertTrue((plan.recoveryTarget() ?: 0L)>ms("02:00",prior)+86_400_000L)
        assertNull(at("08:00",after).recoveryTarget())
    }
}
