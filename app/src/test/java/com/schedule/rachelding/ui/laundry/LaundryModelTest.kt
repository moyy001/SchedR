package com.schedule.rachelding.ui.laundry

import com.schedule.rachelding.data.local.QuickAppId
import com.schedule.rachelding.data.local.QuickAppsConfig
import com.schedule.rachelding.data.local.SheetToolsConfig
import org.junit.Assert.*
import org.junit.Test

class LaundryModelTest {
    private fun row(name: String, state: Int = 1, id: Long = 10L) =
        Machine(id, name, CampusLaundry.building(name), state)

    @Test fun onlyOneSchoolEntryWithoutScannerAndSavedOrderIsKept() {
        assertEquals("洗烘状态", QuickAppId.label(QuickAppId.LAUNDRY))
        assertEquals(0, QuickAppsConfig.DEFAULT_IDS.count { it == QuickAppId.LAUNDRY })
        assertEquals(QuickAppId.EXPRESS, QuickAppsConfig.DEFAULT_IDS.last())
        val custom = listOf(QuickAppId.LAUNDRY, QuickAppId.EXPRESS)
        assertEquals(custom, QuickAppsConfig.sanitize(custom))
        assertFalse(QuickAppId.SCAN in QuickAppsConfig.DEFAULT_IDS)
        val saved = listOf("profile", "identity")
        assertEquals(saved, QuickAppsConfig.sanitize(saved))
        assertEquals(listOf("laundry", "scan"), SheetToolsConfig.sanitize(listOf("laundry", "laundry", "scan")))
    }

    @Test fun buildingIsAnchoredAndSupportsCampusNames() {
        for (input in listOf("2号楼01", "２号楼05", "二号楼02", "第2栋03", "学生公寓 02 栋 05"))
            assertEquals(input, "2号楼", CampusLaundry.building(input))
        assertEquals("12号楼", CampusLaundry.building("12号楼02"))
        assertEquals("22号楼", CampusLaundry.building("二十二号楼"))
        assertEquals(CampusLaundry.OTHER, CampusLaundry.building("未知设备2号楼"))
        assertEquals(CampusLaundry.OTHER, CampusLaundry.building("2402"))
    }

    @Test fun northWingsAndLaundryRoomAreNotDiscardedOrConflated() {
        assertEquals("10B号楼", CampusLaundry.building("10b-1F1"))
        assertEquals("10C号楼", CampusLaundry.building("10c_3F左"))
        assertEquals("10C号楼", CampusLaundry.building(" 10C-2F2 "))
        assertEquals(CampusLaundry.COMMON, CampusLaundry.building("洗衣房6"))
    }

    @Test fun naturalOrderNeverDependsOnRunningTimeOrStatus() {
        val values = listOf(row("2号楼10"), row("2号楼02", 2), row("2号楼01", 3))
        val names = listOf("2号楼01", "2号楼02", "2号楼10")
        assertEquals(names, CampusLaundry.machines(values).map { it.name })
        assertEquals(names, CampusLaundry.machines(values.map { it.copy(state = 1) }).map { it.name })
    }

    @Test fun choicePrefersLastThenPinThenBuildingTwo() {
        val options = CampusLaundry.buildings(listOf("10B号楼", "1号楼", "2号楼", "3号楼", "2号楼"), "3号楼")
        assertEquals(listOf("3号楼", "2号楼", "1号楼", "10B号楼"), options)
        assertEquals("1号楼", CampusLaundry.choose(options, "1号楼", "3号楼"))
        assertEquals("3号楼", CampusLaundry.choose(options, "已拆除", "3号楼"))
        assertEquals("2号楼", CampusLaundry.choose(options, null, null))
        assertNull(CampusLaundry.choose(emptyList(), null, null))
    }

    @Test fun summaryCountsOnlyThisBuildingAndType() {
        val data = Stock(listOf(row("2号楼01"), row("2号楼02", 2), row("2号楼03", 3),
            row("2号楼04", 0), row("3号楼01")), 12)
        val dry = Stock(listOf(row("3号楼2左烘")), 13)
        val state = LaundryState().refreshed(mapOf(Appliance.WASH to data, Appliance.DRY to dry))
        assertEquals("2号楼", state.selected)
        assertEquals(4, state.all.size)
        assertEquals(mapOf(Condition.IDLE to 1, Condition.RUNNING to 1, Condition.OTHER to 2), state.counts)
        assertEquals("2号楼02", state.copy(filter = Condition.RUNNING).visible.single().name)
        assertTrue(state.copy(type = Appliance.DRY).all.isEmpty())
        assertEquals(1, state.copy(selected = "3号楼", type = Appliance.DRY).all.size)
    }

    @Test fun finishTimeUsesChinaClockAndNeverAssumesMachineIsFree() {
        val finish = CampusLaundry.finish("2026-01-02 00:02:03")!!
        assertEquals("00:02:03", CampusLaundry.clock(finish))
        assertEquals("2026-01-01T16:02:03Z", java.time.Instant.ofEpochMilli(finish).toString())
        assertNull(CampusLaundry.finish("2026-02-30 00:02:03"))
        val running = row("2号楼03", 2).copy(finishAt = finish, reserve = 1)
        assertTrue(running.detail(finish - 61_000L).contains("约 2 分钟"))
        assertTrue(running.detail(finish - 500L).contains("可预约"))
        assertTrue(running.detail(finish + 1000L).contains("刷新"))
        assertEquals(Condition.RUNNING, running.status)
    }

    @Test fun aFaultOrUnknownStateNeverLooksIdle() {
        assertTrue(row("2号楼05", 3).detail(0).contains("故障"))
        assertTrue(row("2号楼05", -1).detail(0).contains("待确认"))
        assertEquals(Condition.OTHER, row("2号楼05", 8).status)
        assertTrue(row("2号楼05", 2).detail(0).contains("暂未提供"))
    }

    @Test fun failedRefreshOrEmptyPageDoesNotReplaceUsableDataOrTimestamp() {
        val old = Stock().update(listOf(row("2号楼01")), 123, "")
        for (updated in listOf(old.update(null, 234, "未连接"), old.update(emptyList(), 456, ""))) {
            assertEquals(123L, updated.updatedAt)
            assertEquals(old.machines, updated.machines)
            assertNotNull(updated.error)
        }
        assertTrue(Stock().update(emptyList(), 1, "").ready)
    }

    @Test fun tappingDuringRefreshOrMissingOneCategoryDoesNotJumpBuildings() {
        val rows = Stock(listOf(row("3号楼01")), 10)
        val before = LaundryState(selected = "2号楼", filter = Condition.IDLE, loading = true)
        val partial = before.refreshed(mapOf(Appliance.WASH to Stock(error = "超时"), Appliance.DRY to rows))
        assertEquals("2号楼", partial.selected)
        val complete = partial.refreshed(mapOf(Appliance.WASH to rows, Appliance.DRY to rows))
        assertEquals("3号楼", complete.selected)
        assertNull(complete.filter)
        assertFalse(complete.loading)
    }
}
