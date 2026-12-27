package com.schedule.rachelding.ui.common

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * One coordinate system for drawing, touch and tests. All lengths are in the
 * caller's units; the on-device caller passes px. Routes need not be contiguous.
 */
internal class LensTrack(
    val count: Int,
    private val unit: Float,
    private val width: Float,
    private val height: Float,
    val barHeight: Float,
    private val rtl: Boolean,
) {
    val side = 16f * unit
    val gutter = 9f * unit
    val pitch = ((width - 2f * (side + gutter)) / count).coerceAtLeast(1f)
    private val last = count - 1
    private fun physical(p: Float) = if (rtl) last - p else p

    fun center(slot: Int): Float = side + gutter + (physical(slot.toFloat()) + 0.5f) * pitch

    // x is measured inside the tray (the outer shadow margin is not a touch target).
    fun rawSlot(x: Float): Float = physical((x - gutter) / pitch - 0.5f)
    fun index(p: Float): Int = p.roundToInt().coerceIn(0, last)

    // Start at the touched tab, then hand off to the finger. Starting on the
    // side of a cell must not make the lens jump half a tab at touch slop.
    fun drag(startX: Float, x: Float): Float {
        val raw = rawSlot(startX)
        val start = index(raw)
        val delta = rawSlot(x) - raw
        val follow = (abs(delta) / 0.8f).coerceAtMost(1f)
        return (start + delta + (raw - start) * follow).coerceIn(0f, last.toFloat())
    }

    private fun ease(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /**
     * Keep the trailing edge pinned until the leading edge covers the next
     * cell. At the halfway point both labels fit. The same continuous function
     * works in reverse; there is no velocity sign switch or per-frame job.
     */
    fun bounds(position: Float, lift: Float): Rect {
        val pos = physical(position.coerceIn(0f, last.toFloat()))
        val base = floor(pos)
        val progress = pos - base
        val lead = ease(2f * progress)
        val tail = ease(2f * progress - 1f)
        val pressure = lift.coerceIn(0f, 1.08f)
        val reach = if (count <= 3) 6.5f else 9f
        val extend = (5f + reach * pressure * (1f - 0.8f * (lead - tail))) * unit
        val rise = if (count <= 3) 8f else 7f
        val halfH = minOf(height * .5f - unit, (barHeight - 8f * unit) / 2f + rise * unit * pressure)
        val origin = side + gutter + base * pitch
        return Rect(
            origin + tail * pitch - extend,
            height / 2f - halfH,
            origin + (1f + lead) * pitch + extend,
            height / 2f + halfH,
        )
    }
}

/** available is the tray width, not the screen width. Keep clearance on both sides of the ink. */
internal fun campusBarHeight(available: Dp, count: Int, fontScale: Float): Dp {
    if (count <= 3) return 68.dp
    val pitch = (available - 18.dp) / count
    val minimum = 54.dp + 14.dp * (fontScale - 1f).coerceIn(0f, 1f)
    return ((pitch + 10.dp) / 1.56f + 8.dp).coerceIn(minimum, 68.dp)
}
