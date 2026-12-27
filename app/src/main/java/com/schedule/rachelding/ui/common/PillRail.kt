package com.schedule.rachelding.ui.common

import com.schedule.rachelding.ui.theme.ThemePreference

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.theme.LifeLook
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import kotlin.math.roundToInt

/** The same press, glide, hand-off and haptic model as the navigation. */
@Composable
internal fun PillRail(
    count: Int,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    content: @Composable (Int, Boolean) -> Unit,
) {
    if (count <= 0) return
    val selected = selectedIndex.coerceIn(0, count - 1)
    val dark = com.schedule.rachelding.ui.theme.IsDark
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val animated = CdsReduceMotion.enabled && android.animation.ValueAnimator.areAnimatorsEnabled()
    val scope = rememberCoroutineScope()
    val motion = remember(count, rtl, animated) { LensMotion(selected, animated, scope) }
    val tick = rememberSelectionTick()
    val latest by rememberUpdatedState(selected)
    val choose by rememberUpdatedState<(Int, Boolean) -> Unit> { i, dragged ->
        motion.release(i)
        if (i != latest) {
            if (!dragged) tick.tick()
            onSelect(i)
        }
    }
    LaunchedEffect(motion, selected) { motion.route(selected) }
    val thumb = CdsSurface.s3
    val track = LifeLook.segmentTrack
    Row(
        modifier.fillMaxWidth().height(height)
            .graphicsLayer { scaleX = motion.trayScale; scaleY = motion.trayScale }
            .background(track, CircleShape)
            .padding(3.dp)
            .drawBehind {
                val slot = size.width / count
                val pos = motion.pos.coerceIn(0f, count - 1f)
                val x = if (rtl) count - 1f - pos else pos
                val grow = motion.growth
                val dy = 2.dp.toPx() * grow
                val dx = 4.dp.toPx() * grow
                val corner = CornerRadius((size.height + 2 * dy) * .5f)
                val origin = Offset(x * slot - dx, -dy)
                val bounds = Size(slot + dx * 2, size.height + dy * 2)
                drawRoundRect(Color.Black.copy(alpha = .075f), origin + Offset(0f, 1.dp.toPx()), bounds, corner)
                drawRoundRect(thumb, origin, bounds, corner)
                if (ThemePreference.glassEnabled) lensEdges(androidx.compose.ui.geometry.Rect(origin, bounds), motion.lift, dark)
            }
            .railGestures(motion, count, rtl, tick, { latest }, { i, drag -> choose(i, drag) })
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val active by remember(i, motion) {
                derivedStateOf { motion.pos.roundToInt().coerceIn(0, count - 1) == i }
            }
            Box(
                Modifier.weight(1f).fillMaxHeight().railButton(i == selected) { choose(i, false) }
                    .graphicsLayer {
                        val zoom = 1f + .45f * (motion.inkScale(i) - 1f)
                        scaleX = zoom
                        scaleY = zoom
                    },
                contentAlignment = Alignment.Center,
            ) { content(i, active) }
        }
    }
}
