package com.schedule.rachelding.ui

import com.schedule.rachelding.data.local.BottomBarConfig
import com.schedule.rachelding.data.local.QuickAppId
import com.schedule.rachelding.data.local.QuickAppsConfig
import com.schedule.rachelding.data.local.SheetToolsConfig
import com.schedule.rachelding.data.local.TabId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LifeNavigationTest {
    private val old = listOf("schedule", "course", "express", "profile")
    private val current = listOf("schedule", "course", "express", "life", "profile")

    @Test fun freshInstallUsesFiveSlotsButKeepsProfileAtRouteThree() {
        assertEquals(current, BottomBarConfig.DEFAULT_VISIBLE)
        assertEquals(listOf("首页", "课程", "快递", "生活", "我的"), current.map(TabId::label))
        assertEquals(listOf("course", "schedule", "express", "profile", "life"), TabId.ALL)
        assertEquals(1, CampusNavigation.home(current))
    }

    @Test fun v105UpgradeAddsLifeOnceBetweenExpressAndProfile() {
        val previous = BottomBarConfig(visible = old, schema = 1)
        val now = previous.migrated().sanitized()
        assertEquals(current, now.visible)
        assertEquals(2, now.schema)
        assertEquals(now, now.migrated().sanitized())
        assertEquals(old, previous.visible)
    }

    @Test fun legacyJsonMovesHomeFirstAndUpgradesDirectly() {
        val data = Json.decodeFromString<BottomBarConfig>(
            """{"visible":["course","schedule","express","profile"],"hidden":[]}"""
        )
        assertEquals(current, data.migrated().sanitized().visible)
    }

    @Test fun hiddenLifeStaysHiddenAcrossRelaunchAndBackupDecode() {
        val hidden = BottomBarConfig(visible = old, hidden = listOf("life"), schema = 2)
        val restored = Json.decodeFromString<BottomBarConfig>(Json.encodeToString(hidden))
            .migrated().sanitized()
        assertEquals(hidden, restored)
        assertFalse(restored.isVisible("life"))
        assertEquals(-1, restored.positionOf("life"))
        assertEquals(old, hidden.copy(schema = 1).migrated().sanitized().visible)
    }

    private fun permutations(list: List<String>): List<List<String>> =
        if (list.isEmpty()) listOf(emptyList())
        else list.flatMap { item -> permutations(list - item).map { listOf(item) + it } }

    @Test fun everyValidOldOrderPreservesHiddenItemsAndHome() {
        var tried = 0
        for (order in permutations(old)) for (count in 2..order.size) {
            val shown = order.take(count)
            if ("profile" !in shown) continue
            val hidden = old - shown.toSet()
            val upgraded = BottomBarConfig(shown, hidden, 1).migrated().sanitized()
            assertEquals(1, upgraded.visible.count { it == "life" })
            assertEquals(shown, upgraded.visible - "life")
            assertEquals(hidden.toSet(), upgraded.hidden.toSet())
            assertEquals(CampusNavigation.home(shown), CampusNavigation.home(upgraded.visible))
            assertEquals(upgraded, upgraded.migrated().sanitized())
            tried++
        }
        assertEquals(54, tried)
    }

    @Test fun parcelOverlayAndBackDoNotSwitchToProfile() {
        val life = CampusNavigation().select(4)
        assertEquals(CampusNavigation(4), life)
        assertEquals(3, CampusNavigation.home(listOf("express", "life", "profile")))
        val parcel = life.select(2)
        assertEquals(1, parcel.expressTab)
        assertEquals(life, parcel.copy(expressTab = null))
        assertEquals(life, parcel.select(4))
        assertEquals(CampusNavigation(3), life.select(3))
        assertSame(life, life.select(5))
    }

    @Test fun orderingLifeFirstDoesNotLaunchTheServiceAtStartup() {
        assertEquals(0, CampusNavigation.home(listOf("life", "course", "profile")))
        assertEquals(1, CampusNavigation.home(listOf("express", "life", "schedule")))
        assertEquals(1, CampusNavigation.home(listOf("express", "life")))
        assertEquals(3, CampusNavigation.home(listOf("life", "profile")))
    }

    @Test fun accountEntryIsExplicitAndDoesNotChangeTheNormalDeviceLanding() {
        val life = com.schedule.rachelding.ui.life.LifeEntry
        assertEquals(0, life.firstPage(null))
        assertEquals(2, life.firstPage(life.ACCOUNT_ACTION))
        assertEquals(0, life.firstPage(null))
        assertEquals(0, life.firstPage("android.intent.action.MAIN"))
        assertEquals(0, life.firstPage(life.ACCOUNT_ACTION + ".OTHER"))
    }

    @Test fun parcelAccountOverlayReturnsToTheSameCampusProfile() {
        val profile = CampusNavigation(selectedTab = TabId.ALL.indexOf(TabId.PROFILE))
        val accounts = profile.openExpress(2)
        assertEquals(2, accounts.expressTab)
        assertEquals(profile, accounts.copy(expressTab = null))
    }

    @Test fun privateLifeNeedsBothLinkedBuildAndPerProcessApplicationSupport() {
        val life = com.schedule.rachelding.ui.life.LifeEntry
        assertFalse(life.available(false, 37))
        assertFalse(life.available(true, 26))
        assertFalse(life.available(true, 27))
        assertTrue(life.available(true, 28))
        assertTrue(life.available(true, 37))
    }

    @Test fun staleConfigDoesNotDuplicateLifeOrResurrectRetiredServices() {
        val stale = BottomBarConfig(
            listOf("profile", "life", "life", "ujing", "xuexitong", "express"),
            listOf("profile", "life", "course", "power"), 1
        ).migrated().sanitized()
        assertEquals(listOf("profile", "life", "express"), stale.visible)
        assertEquals(setOf("course", "schedule"), stale.hidden.toSet())
    }

    @Test fun addingThePageDoesNotPinDevicesOrShortcuts() {
        val defaults = listOf("timetable", "campus_calendar", "express", "laundry")
        assertEquals(defaults.dropLast(1) + "learning", QuickAppsConfig.DEFAULT_IDS)
        assertEquals(defaults, SheetToolsConfig.DEFAULT_IDS)
        assertEquals(listOf("scan", "express"), SheetToolsConfig.sanitize(listOf("scan", "express")))
        assertFalse("life" in QuickAppId.ALL)
        assertEquals(1, QuickAppId.ALL.count { it == "scan" })
    }
}
