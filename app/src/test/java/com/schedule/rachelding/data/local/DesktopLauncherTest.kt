package com.schedule.rachelding.data.local

import com.schedule.rachelding.data.backup.BackupPolicy
import org.junit.Assert.*
import org.junit.Test

/** Keep the OS name, not the old artwork. A healthy launcher must never be toggled. */
class DesktopLauncherTest {
    private val primary = LauncherAccess.PRIMARY
    private val legacy = LauncherAccess.LEGACY
    private val pkg = "campus.app"

    private val oldHost = "com.schedule.rachelding.MainActivityHost"

    @Test fun upgradedHostReportsMainActivityAsEndpointOnAndroid17() {
        assertTrue(LauncherAccess.hostScreen(pkg, pkg, oldHost))
        assertTrue(LauncherAccess.hostScreen(pkg, pkg, "com.schedule.rachelding.MainActivity"))
    }

    @Test fun preserveEveryUnrelatedScreen() {
        for (screen in listOf(primary, legacy, "com.qiekj.lite.MainActivity", "other.Screen")) {
            assertFalse(LauncherAccess.hostScreen(pkg, pkg, screen))
        }
    }

    @Test fun preserveAnotherAppsHost() {
        assertFalse(LauncherAccess.hostScreen(pkg, "other", oldHost))
        assertFalse(LauncherAccess.hostScreen(pkg, "other", "com.schedule.rachelding.MainActivity"))
    }

    @Test fun excludesOnlyThePreviousHostSnapshot() {
        for (count in 0..1) assertTrue(LauncherAccess.replacedCard(pkg, pkg, oldHost, 10, 12, count, false))
    }

    @Test fun alwaysKeepsCurrentOrUnknownTask() {
        assertFalse(LauncherAccess.replacedCard(pkg, pkg, oldHost, 12, 12, 1, false))
        assertFalse(LauncherAccess.replacedCard(pkg, pkg, oldHost, -1, 12, 1, false))
        assertFalse(LauncherAccess.replacedCard(pkg, pkg, oldHost, 12, -1, 1, false))
    }

    @Test fun keepsOtherActivitiesAliasesAndPackages() {
        for (name in listOf(primary, legacy, null, "com.schedule.rachelding.MainActivity")) {
            assertFalse(LauncherAccess.replacedCard(pkg, pkg, name, 10, 12, 1, false))
        }
        assertFalse(LauncherAccess.replacedCard(pkg, "not.ours", oldHost, 10, 12, 1, false))
    }

    @Test fun keepsOtherScreensAndNontrivialStacks() {
        assertFalse(LauncherAccess.replacedCard(pkg, pkg, oldHost, 10, 12, 2, false))
        assertFalse(LauncherAccess.replacedCard(pkg, pkg, oldHost, 10, 12, 1, true))
    }

    @Test fun launcherNamesMatchBothPublishedHomes() {
        assertEquals("com.schedule.rachelding.LauncherStar", primary)
        assertEquals("com.schedule.rachelding.LauncherDefault", legacy)
    }

    @Test fun neverToggleAFreshInstallation() {
        assertNull(LauncherAccess.overrideToReset(setOf(primary)))
    }

    @Test fun neverToggleAWorkingLegacyEntryOnUpgrade() {
        assertNull(LauncherAccess.overrideToReset(setOf(legacy)))
    }

    @Test fun lostEntryResetsOnlyThePrimaryOverride() {
        assertEquals(primary, LauncherAccess.overrideToReset(emptySet()))
    }

    @Test fun duplicateEntriesOnlyResetTheLegacyOverride() {
        assertEquals(legacy, LauncherAccess.overrideToReset(setOf(legacy, primary)))
    }

    @Test fun failedQueryIsNotTheSameAsAnEmptyQuery() {
        assertNull(LauncherAccess.overrideToReset(null))
    }

    @Test fun unknownNamesNeverTriggerAReset() {
        assertNull(LauncherAccess.overrideToReset(setOf("another.app.Start")))
        assertNull(LauncherAccess.overrideToReset(setOf(primary, "unknown")))
    }

    @Test fun doNotImportOrExportTheRetiredPreference() {
        assertTrue(BackupPolicy.skip("icon_style.json"))
        assertFalse(BackupPolicy.skip("quick_apps.json"))
        assertFalse(BackupPolicy.skip("bottom_bar_config.json"))
        assertFalse(BackupPolicy.skip("course_adjustments.json"))
    }

    @Test fun migrateOldUnversionedPins() {
        assertTrue(DesktopShortcut.needsUpdate(null, true))
        assertTrue(DesktopShortcut.needsUpdate(null, false))
    }

    @Test fun migrateEitherLegacyDrawingToTheSameBitmap() {
        for (record in listOf("resource-v0", "bitmap-v1:DEFAULT", "bitmap-v1:STAR", "schedr.star.bitmap.v2", "schedr.star.adaptive.v3")) {
            assertTrue(DesktopShortcut.needsUpdate(record, true))
        }
    }

    @Test fun repairedEntriesRebindPinnedIntents() {
        assertTrue(DesktopShortcut.needsUpdate(DesktopShortcut.REVISION, false))
    }

    @Test fun reentryDoesNotOverwriteAnUpToDatePin() {
        assertFalse(DesktopShortcut.needsUpdate(DesktopShortcut.REVISION, true))
    }

    @Test fun onlyTheTwoEmptyHistoricalRootsCanBeRetired() {
        for (name in listOf(primary, legacy)) {
            assertTrue(LauncherAccess.retiredRoot(pkg, pkg, name, 0, false))
        }
        for (name in listOf(null, "", "com.schedule.rachelding.MainActivityHost", "unknown")) {
            assertFalse(LauncherAccess.retiredRoot(pkg, pkg, name, 0, false))
        }
    }

    @Test fun foreignPackagesAreNotOurs() {
        assertFalse(LauncherAccess.retiredRoot(pkg, "other.app", primary, 0, false))
        assertFalse(LauncherAccess.retiredRoot(pkg, null, legacy, 0, false))
    }

    @Test fun liveAndIncompleteTasksAreUntouched() {
        for (name in listOf(primary, legacy)) {
            assertFalse(LauncherAccess.retiredRoot(pkg, pkg, name, 1, false))
            assertFalse(LauncherAccess.retiredRoot(pkg, pkg, name, 0, true))
            assertFalse(LauncherAccess.retiredRoot(pkg, pkg, name, -1, false))
        }
    }

    @Test fun upgradesOnlyExistingEnabledLegacyPin() {
        assertFalse(DesktopShortcut.isLegacyPin("other", true))
        assertFalse(DesktopShortcut.isLegacyPin("schedr.home", false))
        assertTrue(DesktopShortcut.isLegacyPin("schedr.home", true))
    }
}
