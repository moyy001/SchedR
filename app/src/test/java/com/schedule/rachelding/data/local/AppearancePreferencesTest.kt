package com.schedule.rachelding.data.local

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class AppearancePreferencesTest {
    private val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun existingSettingsKeepThemeWidgetAndReminders() {
        val old = """{"themeMode":"dark","styleMode":"minimal","widgetDarkMode":"light","classReminderEnabled":true}"""
        val restored = codec.decodeFromString<AppSettings>(old)
        assertEquals("dark", restored.themeMode)
        assertEquals("light", restored.widgetDarkMode)
        assertTrue(restored.classReminderEnabled)
        assertTrue(restored.glassEnabled)
        assertFalse(codec.encodeToString(restored).contains("styleMode"))
    }

    @Test fun materialAndThemeRoundTripIndependently() {
        for (mode in listOf("system", "light", "dark")) for (enabled in listOf(true, false)) {
            val s = AppSettings(themeMode = mode, glassEnabled = enabled)
            val restored = codec.decodeFromString<AppSettings>(codec.encodeToString(s))
            assertEquals(enabled, restored.glassEnabled)
            assertEquals(mode, restored.themeMode)
        }
    }
}
