package com.schedule.rachelding.ui.common

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Press, lens and tray are separate damped springs. Response/damping are matched to
 * Mochi Compose 0.7.0's glass tabs (Apache-2.0). Keep a single copy of every label
 * in our five-slot layout. No per-pointer animation jobs, bitmaps or timers.
 */
internal class BarKinetics(initial: Int, private val animated: Boolean) {
    private class Spring(var x: Float = 0f) {
        var velocity = 0f
        fun snap(v: Float) { x = v; velocity = 0f }

        // Exact damped solution: stable at both 60/120 Hz and after a missed frame.
        fun tick(goal: Float, dt: Float, period: Float, damping: Float): Boolean {
            val shift = x - goal
            if (shift == 0f && velocity == 0f) return false
            val w = (2 * PI / period).toFloat()
            val a = damping * w
            val b = w * sqrt(1f - damping * damping)
            val envelope = exp(-a * dt)
            val c = cos(b * dt)
            val s = sin(b * dt) / b
            x = goal + envelope * ((c + a * s) * shift + s * velocity)
            velocity = envelope * ((c - a * s) * velocity - w * w * s * shift)
            if (abs(x - goal) < .0005f && abs(velocity) < .0005f * w) {
                snap(goal)
                return false
            }
            return true
        }
    }

    private val slot = Spring(initial.toFloat())
    private val lens = Spring()
    private val ink = Spring()
    private val tray = Spring()
    private var destination = initial.toFloat()
    private var touchAge = Float.POSITIVE_INFINITY
    private var held = false
    private var dragging = false

    val position get() = slot.x
    val pressure get() = ink.x.coerceIn(0f, 1f)
    val growth get() = lens.x.coerceIn(0f, 1.08f)
    val trayScale get() = 1f + .0355f * tray.x
    fun focus(index: Int) = (1f - abs(position - index)).coerceIn(0f, 1f)
    fun inkScale(index: Int) = 1f + .22f * pressure * focus(index)

    fun route(index: Int) {
        if (held) return
        destination = index.toFloat()
        if (!animated) slot.snap(destination)
    }

    fun press(index: Int) {
        held = true
        dragging = false
        touchAge = 0f
        destination = index.toFloat()
        if (!animated) slot.snap(destination)
    }

    fun drag(target: Float) {
        if (!held) return
        dragging = true
        destination = target
        if (!animated) slot.snap(target)
    }

    fun release(index: Int, cancelled: Boolean = false) {
        held = false
        dragging = false
        if (cancelled) touchAge = Float.POSITIVE_INFINITY
        route(index)
    }

    fun frame(seconds: Float): Boolean {
        if (!animated) return false
        val dt = seconds.coerceIn(.0001f, .05f)
        // Even a down/up pair delivered between vsyncs needs one visible response.
        val down = held || touchAge < .052f
        touchAge += dt
        val goal = if (down) 1f else 0f
        val moving = slot.tick(destination, dt, if (dragging) .10f else .40f, if (dragging) .86f else .85f)
        val pressing = ink.tick(goal, dt, if (down) .20f else .26f, if (down) .88f else .92f)
        val growing = lens.tick(goal, dt, .26f, if (down) .74f else .92f)
        val floating = tray.tick(goal, dt, if (down) .30f else .44f, if (down) .64f else .63f)
        return moving || pressing || growing || floating || (!held && down)
    }
}
