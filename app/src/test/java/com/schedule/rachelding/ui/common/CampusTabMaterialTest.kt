package com.schedule.rachelding.ui.common

import com.schedule.rachelding.ui.theme.ThemeMode
import org.junit.Assert.*
import org.junit.Test
import ui.feice.mochi.theme.MochiGlassDefaults

class CampusTabMaterialTest {
    @Test fun explicitPaletteKeepsTheLensButCannotFlipWhenAnOldFrameIsLight() {
        for (mode in listOf(ThemeMode.Dark, ThemeMode.Light)) {
            val resolved = requireNotNull(campusTabMaterial(true, mode))
            assertFalse(resolved.adaptive)
            assertEquals(MochiGlassDefaults.Regular, resolved.copy(adaptive = true))
        }
    }

    @Test fun followingSystemRetainsTheLibraryRecipe() {
        assertSame(MochiGlassDefaults.Regular, campusTabMaterial(true, ThemeMode.System))
        assertTrue(MochiGlassDefaults.Regular.adaptive)
    }

    @Test fun glassOffAlwaysWins() {
        for (mode in ThemeMode.entries) assertNull(campusTabMaterial(false, mode))
    }
}
