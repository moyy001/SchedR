package com.aggapp.app.ui

import com.schedule.rachelding.ui.CampusNavigation
import org.junit.Assert.*
import org.junit.Test

class ModuleEntryTest {
    @Test fun overlappingActivityStopsDoNotPauseTheActiveEngine() {
        val hosts = VisibleHosts<Any>()
        val root = Any()
        val parcel = Any()
        assertFalse(hosts.any)
        hosts.update(root, true)
        hosts.update(parcel, true)
        hosts.update(root, false)
        assertTrue(hosts.any)
        hosts.update(root, true)
        hosts.update(parcel, false)
        assertTrue(hosts.any)
        hosts.update(root, true)
        hosts.update(root, false)
        assertFalse(hosts.any)
    }

    @Test fun eachShortcutIsConsumedOnceWithoutChangingTheReturnTab() {
        for (source in listOf(0, 1, 3)) for (page in 0..2) {
            val start = CampusNavigation(source)
            val request = start.openExpress(page)
            assertEquals(page, request.expressTab)
            assertEquals(start, request.copy(expressTab = null))
        }
        assertEquals(1, CampusNavigation().select(2).expressTab)
    }
}
