package com.schedule.rachelding.ui.common

import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import org.junit.Assert.*
import org.junit.Test

class GlassTabGeometryTest {
    private val screens = listOf(320, 360, 375, 393, 412, 480, 600)

    private fun track(screen: Int, count: Int, rtl: Boolean, font: Float = 1f): LensTrack {
        val width = minOf(screen, count * 104 + 50)
        val h = campusBarHeight((width - 32).dp, count, font)
        return LensTrack(count, 1f, width.toFloat(), 68f, h.value, rtl)
    }

    @Test fun idleAndHeldPillsHaveRoomAroundTheWholeIconAndText() {
        for (screen in screens) for (count in 4..5) for (rtl in listOf(true, false)) {
            val t = track(screen, count, rtl)
            assertTrue(t.barHeight in 54f..68f)
            for (slot in 0 until count) for (lift in listOf(0f, .5f, 1f, 1.08f)) {
                val f = t.bounds(slot.toFloat(), lift)
                assertEquals(t.center(slot), f.center.x, .001f)
                assertTrue(f.height >= 46f)
                assertTrue(f.width / f.height >= if (screen < 360) 1.32f else 1.47f)
                if (lift == 0f) {
                    assertEquals(t.pitch + 10f, f.width, .001f)
                    assertEquals(4f, (t.barHeight - f.height) / 2f, .001f)
                }
            }
        }
    }

    @Test fun theHighlightedTabIsAlwaysInsideEvenAcrossTheHalfwayPoint() {
        for (screen in screens) for (count in 4..5) for (rtl in listOf(true, false)) {
            val t = track(screen, count, rtl)
            for (i in 0..(count - 1) * 100) for (lift in listOf(0f, .5f, 1f, 1.08f)) {
                val p = i / 100f
                val f = t.bounds(p, lift)
                val c = t.center(t.index(p))
                assertTrue(f.left > 0 && f.right < screen && f.top > 0 && f.bottom < 68)
                // Check the corners of the ink envelope against the rounded ends, not just a rectangle.
                val dx = max(0f, abs(c - f.center.x) + 13f - (f.width - f.height) * .5f)
                val dy = 19.5f + 1.1f * lift
                assertTrue("$screen/$p/$lift", dx * dx + dy * dy < f.height * f.height * .25f)
                if (i % 100 == 50) {
                    val a = t.center(i / 100)
                    val b = t.center(i / 100 + 1)
                    assertTrue(f.left <= minOf(a, b) - t.pitch / 2)
                    assertTrue(f.right >= maxOf(a, b) + t.pitch / 2)
                }
            }
        }
    }

    @Test fun hitTestUsesTheSameInsetsMirroringAndSpacingAsTheDrawing() {
        for (count in 4..5) for (rtl in listOf(true, false)) for (screen in screens) {
            val t = track(screen, count, rtl)
            for (slot in 0 until count) {
                val x = t.center(slot) - t.side
                assertEquals(slot.toFloat(), t.rawSlot(x), .0001f)
                for (offset in listOf(-.45f, 0f, .45f)) {
                    val down = x + t.pitch * offset
                    assertEquals(slot.toFloat(), t.drag(down, down), .0001f)
                    var previous = slot.toFloat()
                    for (j in 0..140) {
                        val pos = t.drag(down, down + (if (rtl) -1 else 1) * t.pitch * j / 100f)
                        assertTrue(pos >= previous - .001f && pos <= count - 1)
                        previous = pos
                    }
                }
            }
            assertEquals(if (rtl) count - 1 else 0, t.index(t.rawSlot(0f)))
            assertEquals(if (rtl) 0 else count - 1, t.index(t.rawSlot(screen.toFloat())))
        }
    }

    @Test fun threeSlotsStayStockAndLargerLabelsGainSpace() {
        assertEquals(68.dp, campusBarHeight(312.dp, 3, 1f))
        assertTrue(track(360, 4, false).barHeight > track(360, 5, false).barHeight)
        val h = listOf(.85f, 1f, 1.3f, 1.6f, 2f, 2.5f).map { track(320, 5, false, it).barHeight }
        assertEquals(h.sorted(), h)
        assertEquals(54f, h.first(), 0f)
        assertEquals(68f, h.last(), 0f)
    }

    @Test fun travelDoesNotJumpAtACellBoundary() {
        val t = track(360, 5, false)
        for (i in 1..3) for (p in listOf(i.toFloat(), i - .5f)) {
            val l = t.bounds(p - .0001f, 1f)
            val r = t.bounds(p + .0001f, 1f)
            assertEquals(l.left, r.left, .01f)
            assertEquals(l.right, r.right, .01f)
        }
    }

    @Test fun threeTabAndFiveTabHostsLeaveRoomForTheRim() {
        for (count in 3..5) for (screen in screens) for (rtl in listOf(true, false)) {
            val width = minOf(screen, count * 104 + 50)
            val h = campusBarHeight((width - 32).dp, count, 1f)
            val t = LensTrack(count, 1f, width.toFloat(), 84f, h.value, rtl)
            for (i in 0 until count) {
                val rest = t.bounds(i.toFloat(), 0f)
                val held = t.bounds(i.toFloat(), 1f)
                assertTrue(held.height > h.value && held.top > 0 && held.bottom < 84)
                assertTrue(held.left < rest.left && held.right > rest.right)
                assertTrue(held.width > 1.3f * held.height)
                assertEquals(held.center.x, rest.center.x, .01f)
            }
        }
    }
}
