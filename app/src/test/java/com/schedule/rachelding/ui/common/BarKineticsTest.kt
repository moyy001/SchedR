package com.schedule.rachelding.ui.common

import org.junit.Assert.*
import org.junit.Test

class BarKineticsTest {
    @Test fun holdLiftsPlateAndIconWithoutEnlargingNeighbours() {
        for (fps in listOf(30, 60, 90, 120, 144)) {
            val bar = BarKinetics(2, true)
            bar.press(2)
            repeat(fps) { bar.frame(1f / fps) }
            assertEquals(1.0355f, bar.trayScale, .001f)
            assertEquals(1.22f, bar.inkScale(2), .001f)
            assertEquals(1f, bar.inkScale(1), 0f)
            assertEquals(1f, bar.growth, .001f)
            assertFalse(bar.frame(1f / fps))
            bar.release(2)
            repeat(fps) { bar.frame(1f / fps) }
            assertEquals(1f, bar.trayScale, .0001f)
            assertEquals(1f, bar.inkScale(2), 0f)
            assertFalse(bar.frame(1f / fps))
        }
    }

    @Test fun betweenFrameTapsAreVisibleAndNeverNeedAnotherPointerEvent() {
        val bar = BarKinetics(0, true)
        bar.press(1); bar.release(1)
        var peak = 1f
        repeat(120) {
            bar.frame(1f / 120)
            peak = maxOf(peak, bar.inkScale(0), bar.inkScale(1))
        }
        assertTrue(peak > 1.07f)
        assertEquals(1f, bar.position, 0f)
        assertEquals(0f, bar.pressure, 0f)
        assertFalse(bar.frame(.016f))
    }

    @Test fun routeCannotPullAnActiveDragBackAndCancelRestoresSelection() {
        val bar = BarKinetics(1, true)
        bar.press(1); bar.drag(3.5f); bar.route(0)
        repeat(40) { bar.frame(.01f) }
        assertEquals(3.5f, bar.position, .001f)
        assertEquals(bar.inkScale(3), bar.inkScale(4), .001f)
        bar.release(1, cancelled = true)
        repeat(100) { bar.frame(.01f) }
        assertEquals(1f, bar.position, 0f)
        assertFalse(bar.frame(.01f))
    }

    @Test fun rapidReversalAndSlowFrameConvergeWithoutTeleporting() {
        val bar = BarKinetics(0, true)
        bar.press(4); bar.release(4); bar.frame(.09f)
        val at = bar.position
        assertTrue(at in .01f..3.99f)
        bar.press(1); bar.release(1)
        assertEquals(at, bar.position, 0f)
        repeat(100) { bar.frame(.016f) }
        assertEquals(1f, bar.position, 0f)
        assertFalse(bar.frame(.016f))
    }

    @Test fun noMotionNeverPulsesAndRespondsImmediately() {
        val bar = BarKinetics(0, false)
        bar.press(1); bar.drag(1.7f); bar.release(2)
        assertEquals(2f, bar.position, 0f)
        assertEquals(1f, bar.trayScale, 0f)
        assertEquals(1f, bar.inkScale(2), 0f)
        assertFalse(bar.frame(.016f))
    }
}
