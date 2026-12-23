package com.schedule.rachelding.ui.common

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.schedule.rachelding.ui.glass.GlassElevation
import com.schedule.rachelding.ui.glass.liquidGlassSurface
import com.schedule.rachelding.ui.theme.BarCenterVeil
import com.schedule.rachelding.ui.theme.BarScrim
import com.schedule.rachelding.ui.theme.BarTopGlint
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import kotlin.math.abs
import kotlin.math.roundToInt

object GlassBarState {
    var scrimBoost by mutableFloatStateOf(0f)
}

/**
 * Positions are slots, not route IDs. A drag can interrupt an in-flight spring, including
 * after a reorder. No async work is enqueued for a pointer move. Read position and stretch
 * only from draw / graphicsLayer so the layout and text don't subscribe to animation frames.
 */
@Stable
private class TabMotion(initial: Int, val count: Int, val width: Float, val rtl: Boolean) {
    private val marker = Animatable(initial.coerceAtLeast(0).toFloat(), 0.002f)
    var held by mutableStateOf(false)
        private set
    private var finger by mutableFloatStateOf(0f)
    val position get() = if (held) finger else marker.value
    val offset get() = position * width * if (rtl) -1f else 1f
    // The ink changes only at a slot boundary; moving inside one slot is layer-only.
    var highlighted by mutableIntStateOf(initial.coerceAtLeast(0))
        private set

    private fun mark(value: Float) {
        val slot = value.roundToInt().coerceIn(0, count - 1)
        if (slot != highlighted) highlighted = slot
    }

    val travel get() = if (held) 0f else (abs(marker.velocity) / 13f).coerceIn(0f, 1f)

    suspend fun start() {
        marker.stop()
        finger = marker.value
        mark(finger)
        held = true
    }

    fun drag(delta: Float) {
        if (!held) return
        finger = (finger + delta / width).coerceIn(0f, count - 1f)
        mark(finger)
    }

    suspend fun release(): Int {
        val end = position.coerceIn(0f, count - 1f)
        marker.snapTo(end)
        held = false
        return end.roundToInt()
    }

    suspend fun settle(index: Int, animate: Boolean) {
        held = false
        if (index !in 0 until count) return
        val target = index.toFloat()
        if (!animate) marker.snapTo(target)
        else if (marker.value != target) {
            // Use the existing spring; do not schedule work or invalidate every label per frame.
            marker.animateTo(target, spring(dampingRatio = 1f, stiffness = 1000f)) { mark(value) }
        }
        mark(target)
    }
}

/** A single refracting plate, a single semantic ink row and a moving elastic lens. */
@Composable
fun GlassTabBar(
    tabs: List<Triple<Int, ImageVector, String>>,
    selectedId: Int,
    onTabSelected: (Int) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val count = tabs.size
    val selected = tabs.indexOfFirst { it.first == selectedId }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val view = LocalView.current
    val animate = CdsReduceMotion.enabled
    val accent = CdsPalette.sharedGlassBottomBarToneBlue
    val scale = when (count) {
        1 -> 1.35f
        2 -> 1.25f
        3 -> 1.12f
        4 -> 1.04f
        else -> 1f
    }
    fun select(index: Int) {
        val id = tabs.getOrNull(index)?.first ?: return
        if (id != selectedId) {
            onTabSelected(id)
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    Box(modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.CenterStart) {
        ChromeBackground(backdrop, Modifier.matchParentSize())
        BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.CenterStart) {
            val width = (constraints.maxWidth.toFloat() / count).coerceAtLeast(1f)
            val motion = remember(tabs, width, rtl) { TabMotion(selected, count, width, rtl) }
            LaunchedEffect(motion, selected, animate) { motion.settle(selected, animate) }
            val touches = rememberDraggableState { motion.drag(it) }
            if (selected >= 0) ElasticPill(motion, animate, accent)
            // Only this row owns semantics and input. A stationary tab and a configurable
            // order both use the underlying id; express is a route, not a fifth page.
            Row(
                Modifier.fillMaxSize().selectableGroup().draggable(
                    enabled = count > 1 && selected >= 0,
                    orientation = Orientation.Horizontal,
                    reverseDirection = rtl,
                    state = touches,
                    onDragStarted = { motion.start() },
                    onDragStopped = {
                        val index = motion.release()
                        if (index == selected) motion.settle(index, animate) else select(index)
                    },
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, (id, icon, label) ->
                    key(id) {
                        val inside by remember(motion, index) { derivedStateOf { motion.highlighted == index } }
                        TabInk(icon, label, scale, if (inside && selected >= 0) accent else CdsPalette.rootToneBlue,
                            Modifier.weight(1f).fillMaxHeight().selectable(
                                selected = id == selectedId,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = { select(index) },
                            ),
                        )
                    }
                }
            }
        }
    }
}

// Isolate press/release from the draggable, the backdrop, and the entire text row.
@Composable
private fun ElasticPill(motion: TabMotion, animate: Boolean, accent: Color) {
    val pressure by animateFloatAsState(
        if (motion.held) 1f else 0f,
        if (animate) androidx.compose.animation.core.tween(110) else snap(),
        label = "tab pressure",
    )
    val pillShape = remember { RoundedCornerShape(50) }
    val reflection = remember(accent) {
        Brush.verticalGradient(listOf(Color.White.copy(.45f), accent.copy(.04f), Color.White.copy(.24f)))
    }
    Box(Modifier.fillMaxHeight().fillMaxWidth(1f / motion.count)
        .graphicsLayer {
            translationX = motion.offset
            val speed = motion.travel
            scaleX = 1f + .10f * pressure + .18f * speed
            scaleY = 1f + .10f * pressure - .046f * speed
        }
        .background(accent.copy(.055f), pillShape)
        .border(1.dp, reflection, pillShape))
}

@Composable
private fun TabInk(
    icon: ImageVector, label: String, scale: Float, tint: Color,
    modifier: Modifier,
) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp * scale))
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = (12 * scale).sp, color = tint, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun ChromeBackground(backdrop: Backdrop, modifier: Modifier) {
    val scrim = BarScrim
    val center = BarCenterVeil
    val top = BarTopGlint
    val edge = with(LocalDensity.current) { 2.dp.toPx() }
    val veil = remember(center) {
        val clear = center.copy(alpha = 0f)
        Brush.horizontalGradient(listOf(clear, center, center, clear))
    }
    val glint = remember(edge, top) { Brush.verticalGradient(listOf(top, Color.Transparent), endY = edge) }
    Box(modifier.liquidGlassSurface(
        backdrop = backdrop,
        elevation = GlassElevation.Chrome,
        lensDp = 26.dp,
        chromatic = true,
        onSurface = {
            drawRect(scrim.copy(alpha = scrim.alpha + .18f * GlassBarState.scrimBoost))
            drawRect(veil)
            drawRect(glint)
        },
    ))
}
