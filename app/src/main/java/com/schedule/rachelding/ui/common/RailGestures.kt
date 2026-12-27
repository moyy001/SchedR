package com.schedule.rachelding.ui.common

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/** Resolve from the finger, never from the delayed visual position. */
internal fun Modifier.railGestures(
    motion: LensMotion,
    count: Int,
    rtl: Boolean,
    tick: SelectionTick,
    selected: () -> Int,
    choose: (Int, Boolean) -> Unit,
    track: LensTrack? = null,
): Modifier = pointerInput(motion, count, rtl, tick, track) {
    val slop = 4.dp.toPx()
    val cancelY = 30.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown()
        val start = down.position
        fun raw(x: Float): Float {
            val slot = x / size.width.coerceAtLeast(1) * count - .5f
            return track?.rawSlot(x) ?: if (rtl) count - 1f - slot else slot
        }
        fun index(p: Float) = p.roundToInt().coerceIn(0, count - 1)
        val initial = index(raw(start.x))
        down.consume()
        motion.press(initial)
        var dragged = false
        var accepted = false
        var finger = initial
        try {
            while (true) {
                val p = awaitPointerEvent().changes.singleOrNull() ?: break
                if (p.id != down.id || p.isConsumed || p.position.y !in -cancelY..(size.height + cancelY)) break
                val dx = abs(p.position.x - start.x)
                val dy = abs(p.position.y - start.y)
                // A vertical scroll through an in-page selector must not change its selection.
                if (track == null && !dragged && dy > slop && dy > dx) break
                if (dx > slop) dragged = true
                if (dragged) {
                    val physical = track?.drag(start.x, p.position.x) ?: raw(p.position.x).coerceIn(0f, count - 1f)
                    val slot = index(physical)
                    if (slot != finger) tick.tick()
                    finger = slot
                    motion.drag(physical)
                }
                p.consume()
                if (!p.pressed) {
                    accepted = true
                    choose(finger, dragged)
                    break
                }
            }
        } finally {
            if (!accepted) motion.release(selected(), cancelled = true)
        }
    }
}

internal fun Modifier.railButton(active: Boolean, action: () -> Unit) =
    semantics(mergeDescendants = true) {
        role = Role.Tab
        selected = active
        onClick { action(); true }
    }.onKeyEvent { event ->
        when (event.key) {
            Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar -> {
                if (event.type == KeyEventType.KeyUp) action()
                true
            }
            else -> false
        }
    }.focusable()
