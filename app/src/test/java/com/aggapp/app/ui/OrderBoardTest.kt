package com.aggapp.app.ui

import com.aggapp.core.model.Platform
import org.junit.Assert.*
import org.junit.Test

class OrderBoardTest {
    private val ready = ParcelState(ready = true, bindings = mapOf(Platform.TAOBAO to Binding.OK))

    @Test fun opensForceWithoutThrottleEvenWhenEngineStartsLate() {
        val gate = OrdersOnOpen()
        assertNull(gate.take(ready))
        gate.open()
        assertNull(gate.take(ParcelState()))
        assertTrue(gate.pending)
        assertEquals("force", gate.take(ready))
        gate.open()
        assertNull(gate.take(ready))
        assertFalse(gate.finish(false))
        assertNull(gate.take(ready))
        gate.open()
        assertEquals("force", gate.take(ready))
    }

    @Test fun inactiveSessionsDoNotFetchAndFailuresMayRecover() {
        listOf(Binding.NONE, Binding.RELOGIN).forEach {
            val gate = OrdersOnOpen()
            gate.open()
            assertNull(gate.take(ready.copy(bindings = mapOf(Platform.TAOBAO to it))))
            assertFalse(gate.pending)
        }
        val gate = OrdersOnOpen()
        gate.open()
        assertEquals("force", gate.take(ready.copy(bindings = mapOf(Platform.PDD to Binding.FAILED))))
    }

    @Test fun backgroundPollDoesNotConsumeEntryAndBusyIsBounded() {
        val gate = OrdersOnOpen()
        gate.open()
        assertNull(gate.take(ready.copy(syncing = true)))
        repeat(4) {
            assertEquals("force", gate.take(ready))
            assertTrue(gate.finish(true))
        }
        assertEquals("force", gate.take(ready))
        assertFalse(gate.finish(true))
        assertNull(gate.take(ready))
    }

    private fun row(id: String, segment: String, phase: String, tracking: String = "") = mapOf(
        "id" to id, "source" to "taobao", "title" to "测试商品", "segment" to segment,
        "status" to phase, "tracking" to tracking, "code" to "TEST-1", "station" to "测试代收点"
    )

    private fun board(vararg rows: Map<String, String>) = pickupBoard(
        ExpressUiState().withParcly(parseParcelState(mapOf("packages" to rows.toList())))
    )

    @Test fun activeAndHistoryCountsStayIndependent() {
        val board = board(
            row("one", "wait", "arrived"), row("two", "transit", "transit"),
            row("three", "finished", "pickedUp"), row("four", "transit", "delivering"),
            row("five", "transit", "pendingShipment")
        )
        assertEquals(1, board.pendingCount)
        assertEquals(1, board.completedCount)
        assertEquals(2, board.transitCount)
        assertEquals(1, board.codeCount)
        assertEquals(listOf("运输中", "派送中"), board.shipping.map { it.item.stateLabel })
        assertEquals("待发货", board.awaitingDispatch.single().item.stateLabel)
        assertTrue(board.shipping.all { it.item.pickupCode == null && it.item.trackingNo == null })
    }

    @Test fun pendingOrderNeverDisplaysStaleShippingEvents() {
        fun snapshot(status: String) = parseParcelState(mapOf("packages" to listOf(
            row("a", "transit", status) + ("orderNo" to "ORDER-DEMO"),
        ))).packages.values.single()
        val stale = listOf(mapOf("op" to "派送中", "text" to "旧包裹轨迹"))
        val before = snapshot("pendingShipment")
        assertFalse(before.hasShipment)
        assertTrue(before.detail(stale).tracks.isEmpty())
        assertEquals("ORDER-DEMO", before.detail(stale).orderNo)
        val after = snapshot("delivering")
        assertTrue(after.hasShipment)
        assertEquals(1, after.detail(stale).tracks.size)
    }

    @Test fun noPickupDoesNotHideOrdersAndDuplicateWaybillsCountOnce() {
        val transit = row("one", "transit", "transit", "TEST00000123")
        val other = row("two", "transit", "transit", "TEST00000123")
        val active = board(transit, other)
        assertEquals(0, active.pendingCount)
        assertEquals(1, active.transitCount)
        val arrived = board(transit, row("three", "wait", "arrived", "TEST00000123"))
        assertEquals(0, arrived.transitCount)
        assertEquals(1, arrived.pendingCount)
        val finished = board(transit, row("done", "finished", "pickedUp", "TEST00000123"))
        assertEquals(0, finished.transitCount)
        assertEquals(1, finished.completedCount)
    }

    @Test fun reloginMessageIdentifiesOnlyAffectedSourceAndRetainsOrders() {
        val snapshot = parseParcelState(mapOf(
            "packages" to listOf(row("one", "transit", "transit")),
            "platforms" to listOf(mapOf("id" to "taobao", "state" to "needsRelogin"), mapOf("id" to "jd", "state" to "ok"))
        ))
        val ui = ExpressUiState().withParcly(snapshot)
        assertTrue(ui.error!!.contains("淘宝"))
        assertFalse(ui.error.contains("京东"))
        assertEquals(1, pickupBoard(ui).transitCount)
    }

    @Test fun statusIsSanitizedAndBoundToCurrentLogin() {
        val data = parseParcelState(mapOf("platforms" to listOf(
            mapOf("id" to "taobao","state" to "ok","boundAt" to 100L,"lastSuccess" to 150L,"outcome" to "timeout"),
            mapOf("id" to "jd","state" to "ok","boundAt" to 70L,"lastSuccess" to 60L,"outcome" to "sensitive untrusted response"),
            mapOf("id" to "pdd","state" to "notBound","boundAt" to 20L,"lastSuccess" to 150L,"outcome" to "list"),
        ), "hasIssue" to true))
        assertEquals(mapOf(Platform.TAOBAO to 150L), data.syncedAt)
        assertEquals(mapOf(Platform.TAOBAO to FetchResult.TIMEOUT),data.outcomes)
        val notice = ExpressUiState().withParcly(data).error.orEmpty()
        assertTrue(notice.contains("超时"))
        assertFalse(notice.contains("sensitive"))
    }

    @Test fun syncingSnapshotClearsLoadingOnlyAfterACompletedSnapshot() {
        val syncing = ExpressUiState().withParcly(
            parseParcelState(mapOf("syncing" to true)),
        )
        assertTrue(syncing.loading)

        val completed = ExpressUiState().withParcly(
            parseParcelState(mapOf("syncing" to false)),
        )
        assertFalse(completed.loading)
    }

    @Test fun backgroundEligibilityAndTransientRetriesAreBounded() {
        assertEquals(15L, PICKUP_PERIOD_MINUTES)
        assertFalse(PickupReminderWorker.eligible(false,listOf(Binding.OK)))
        assertFalse(PickupReminderWorker.eligible(true,listOf(Binding.RELOGIN,Binding.NONE)))
        assertTrue(PickupReminderWorker.eligible(true,listOf(Binding.FAILED)))
        assertFalse(PollState.SKIPPED.retryable)
        assertTrue(PollState.TIMEOUT.retryable)
        assertFalse(PollState.UPDATED.retryable)
        assertTrue(mayRetryIdentity("failure",false,true,true))
        assertTrue(mayRetryIdentity(null,false,true,true))
        for (code in listOf("verify","activate","changed","ok")) {
            assertFalse(mayRetryIdentity(code,false,true,true))
        }
        assertFalse(mayRetryIdentity("failure",true,true,true))
        assertFalse(mayRetryIdentity("failure",false,false,true))
        assertFalse(mayRetryIdentity("failure",false,true,false))
    }
}
