package com.schedule.rachelding.ui.common

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp

// A single continuous optical profile for both caps and the straight part of the lens.
// Brush coordinates are in radii. Stretching the middle never distorts the rounded ends.
// These brushes are reusable: no off-screen bitmap or additional blur while dragging.
private const val OUTER = 1.64f
private val falloff = arrayOf(
    0f to Color.Transparent,
    .66f / OUTER to Color.Transparent,
    .79f / OUTER to Color.Black.copy(.008f),
    .89f / OUTER to Color.Black.copy(.033f),
    .97f / OUTER to Color.Black.copy(.078f),
    1f / OUTER to Color.Black.copy(.085f),
    1.09f / OUTER to Color.Black.copy(.060f),
    1.25f / OUTER to Color.Black.copy(.025f),
    1.43f / OUTER to Color.Black.copy(.006f),
    1f to Color.Transparent,
)
private val cap = Brush.radialGradient(*falloff, center = Offset.Zero, radius = OUTER)
private val edge = Brush.verticalGradient(*falloff, startY = 0f, endY = OUTER, tileMode = TileMode.Mirror)

internal fun DrawScope.lensEdges(frame: Rect, pressure: Float, dark: Boolean) {
    val lift = pressure.coerceIn(0f, 1f)
    val radius = frame.height / 2f
    if (lift <= .002f || radius <= 0f) return
    val alpha = if (dark) lift else lift * .93f
    val gap = (frame.width - frame.height).coerceAtLeast(0f) / radius
    withTransform({
        translate(frame.left + radius, frame.center.y)
        scale(radius, radius, Offset.Zero)
    }) {
        val half = Size(OUTER, 2 * OUTER)
        drawRect(cap, Offset(-OUTER, -OUTER), half, alpha)
        if (gap > 0f) drawRect(edge, Offset(0f, -OUTER), Size(gap, 2 * OUTER), alpha)
        withTransform({ translate(gap, 0f) }) {
            drawRect(cap, Offset(0f, -OUTER), half, alpha)
        }
    }
    drawRoundRect(Color.White.copy(alpha = lift * if (dark) .27f else .89f),
        frame.topLeft, frame.size, CornerRadius(radius), style = Stroke(1.dp.toPx()))
}
