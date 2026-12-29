package com.schedule.rachelding.notify

import com.aggapp.app.ui.parseParcelState
import com.schedule.rachelding.ui.agenda.StudyEntry
import com.schedule.rachelding.ui.learning.AfterSchool
import org.junit.Assert.*
import org.junit.Test

class AfterSchoolTest {
    private val now = 2_000_000_000L
    private val day = 86_400_000L
    private fun snapshot(
        status: String = "ok", sync: Long = now - 1000, grant: Long = now - 2 * day,
        segment: String = "wait", outcome: String = "ok",
    ) = parseParcelState(mapOf(
        "platforms" to listOf(mapOf(
            "id" to "taobao", "state" to status, "lastSuccess" to sync, "boundAt" to grant,
            "outcome" to outcome,
        )),
        "packages" to listOf(
            mapOf("id" to "a", "segment" to segment, "source" to "taobao", "tracking" to "TEST-1"),
            mapOf("id" to "b", "segment" to segment, "source" to "cainiao", "tracking" to "TEST-1"),
            mapOf("id" to "c", "segment" to "transit", "source" to "taobao"),
            mapOf("id" to "d", "segment" to "finished", "source" to "taobao"),
            mapOf("id" to "e", "segment" to "wait", "source" to "pdd"),
        ),
    ))

    @Test fun countsOnlyCurrentGrantsAndDeduplicatesAsTheBoardDoes() {
        val count = AfterSchool.count(snapshot(), now)
        assertEquals(1, count.valid(now))
        assertEquals(0, count.valid(now - 1001))
        assertEquals(0, count.valid(now - 1000 + day))
        assertEquals(0, AfterSchool.count(snapshot(segment = "finished"), now).count)
    }

    @Test fun staleLoggedOutAndFailedSnapshotsMustClearTheBadge() {
        for (value in listOf(
            snapshot("none"), snapshot("needsRelogin"), snapshot("syncFailed"),
            snapshot(sync = now - day), snapshot(sync = now + 1),
            snapshot(grant = now - 1), snapshot(outcome = "expired"),
            snapshot().copy(ready = false), snapshot().copy(startupError = true),
        )) assertEquals(0, AfterSchool.count(value, now).count)
    }

    @Test fun summaryNeverIncludesOldManualEntriesOrDetailsFromTheAccounts() {
        val active = StudyEntry(title = "不应出现在通知里的标题", deadline = now + 1, platform = "platform")
        val ignored = listOf(
            active.copy(done = true), active.copy(exam = true), active.copy(deadline = now),
            active.copy(deadline = now - 1), active.copy(platform = ""),
        )
        assertNull(AfterSchool.text(0, ignored, now))
        assertEquals("1 件快递待取", AfterSchool.text(1, ignored, now))
        assertEquals("1 项平台作业待完成", AfterSchool.text(0, ignored + active, now))
        assertEquals("2 件快递待取 · 1 项平台作业待完成", AfterSchool.text(2, ignored + active, now))
    }
}
