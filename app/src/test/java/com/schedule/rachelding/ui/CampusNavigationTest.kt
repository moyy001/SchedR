package com.schedule.rachelding.ui

import com.schedule.rachelding.data.local.TabId
import org.junit.Assert.*
import org.junit.Test

class CampusNavigationTest {
    @Test fun reorderedBarUsesFirstVisiblePageAndNeverSelectsAnOverlayAsHome() {
        assertEquals(0, CampusNavigation.home(listOf(TabId.EXPRESS, TabId.COURSE, TabId.SCHEDULE)))
        assertEquals(3, CampusNavigation.home(listOf("obsolete", TabId.PROFILE, TabId.COURSE)))
        assertEquals(1, CampusNavigation.home(emptyList()))
    }

    @Test fun independentParcelBarDoesNotChangeUnderlyingPage() {
        listOf(0, 1, 3, 4).forEach { id ->
            val original = CampusNavigation(id)
            val opened = original.select(2)
            assertEquals(id, opened.selectedTab)
            assertEquals(1, opened.expressTab)
            assertEquals(original, opened.openExpress(0).openExpress(2).copy(expressTab = null))
        }
    }

    @Test fun fastRetargetUsesLastRealPageAndDismissesOverlay() {
        val nav = listOf(3, 1, 3, 0, 3, 2, 0).fold(CampusNavigation()) { nav, id -> nav.select(id) }
        assertEquals(CampusNavigation(0), nav)
        assertSame(nav, nav.select(-1))
        assertEquals(nav, nav.select(0))
    }
}
