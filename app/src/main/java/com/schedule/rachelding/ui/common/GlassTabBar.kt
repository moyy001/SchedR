package com.schedule.rachelding.ui.common

import com.schedule.rachelding.ui.theme.ThemePreference

import android.os.Build
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import com.schedule.rachelding.ui.theme.SageBg
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.schedule.rachelding.ui.theme.GlassSurfaceColor
import com.schedule.rachelding.ui.theme.GlassEdge
import com.schedule.rachelding.ui.theme.GlassSelectedColor
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import kotlin.math.abs
import kotlin.math.roundToInt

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

/**
 * A page is a source, never the foreground tab bar itself. Returning null also removes the
 * recording layer on the static path. There is no screenshot, bitmap readback or disk cache.
 */
@Composable
internal fun rememberCampusBarBackdrop(background: Color): MochiBackdrop? {
    if (!ThemePreference.glassEnabled || Build.VERSION.SDK_INT < 33 || !CdsReduceMotion.enabled ||
        LocalDensity.current.fontScale > 1.32f || !LocalView.current.isHardwareAccelerated
    ) return null
    return rememberMochiBackdrop(background)
}

/** One touch/semantics owner. Never layer a second, invisible tab row above Mochi. */
@Composable
fun GlassTabBar(
    tabs: List<Triple<Int, ImageVector, String>>,
    selectedId: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: MochiBackdrop?,
    transientId: Int? = null,
) {
    if (tabs.isEmpty()) return
    val selected = tabs.indexOfFirst { it.first == selectedId }
    // Reserve the same space and center line for the handle, gestures and both renderers.
    BoxWithConstraints(modifier.fillMaxWidth().height(68.dp), contentAlignment = Alignment.Center) {
        val height = campusBarHeight(maxWidth, tabs.size, LocalDensity.current.fontScale)
        if (selected >= 0) {
            CompactGlassBar(tabs, selected, onTabSelected, backdrop)
        } else {
            FallbackTabBar(tabs, selected, selectedId, onTabSelected, transientId, height)
        }
    }
}

@Composable
private fun FallbackTabBar(
    tabs: List<Triple<Int, ImageVector, String>>,
    selected: Int,
    selectedId: Int,
    onTabSelected: (Int) -> Unit,
    transientId: Int?,
    height: Dp,
) {
    val count = tabs.size
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val tick = rememberSelectionTick()
    val animate = CdsReduceMotion.enabled
    val accent = CdsPalette.sharedGlassBottomBarToneBlue
    fun select(index: Int) {
        val id = tabs.getOrNull(index)?.first ?: return
        if (id != selectedId) {
            onTabSelected(id)
            tick.tick()
        }
    }

    // 无硬件加速、旧系统、减弱动效或大字模式：使用单层静态底板，仍可横拖切换。
    val surface = SageBg
    Box(Modifier.widthIn(max = 104.dp * count + 8.dp).fillMaxWidth().height(height).drawWithCache {
        val overhang = 24.dp.toPx()
        val rise = 16.dp.toPx()
        val guard = Brush.verticalGradient(
            listOf(surface.copy(alpha = 0f), surface),
            startY = -rise, endY = 0f,
        )
        onDrawBehind {
            drawRect(
                brush = guard, topLeft = Offset(-overhang, -rise),
                size = Size(size.width + 2 * overhang, size.height + rise + 72.dp.toPx()),
            )
        }
    }, contentAlignment = Alignment.CenterStart) {
        ChromeBackground(Modifier.matchParentSize())
        BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.CenterStart) {
            val width = (constraints.maxWidth.toFloat() / count).coerceAtLeast(1f)
            val motion = remember(tabs, width, rtl) { TabMotion(selected, count, width, rtl) }
            LaunchedEffect(motion, selected, animate) { motion.settle(selected, animate) }
            val touches = rememberDraggableState { motion.drag(it) }
            if (selected >= 0) ElasticPill(motion, animate)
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
                        if (index == selected) motion.settle(index, animate) else {
                            // An activity shortcut does not replace the underlying page.
                            if (tabs.getOrNull(index)?.first == transientId) motion.settle(selected, false)
                            select(index)
                        }
                    },
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, (id, icon, label) ->
                    key(id) {
                        val inside by remember(motion, index) { derivedStateOf { motion.highlighted == index } }
                        CampusTabInk(icon, label, if (inside && selected >= 0) accent else CdsPalette.rootToneBlue,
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
private fun ElasticPill(motion: TabMotion, animate: Boolean) {
    val pressure by animateFloatAsState(
        if (motion.held) 1f else 0f,
        if (animate) androidx.compose.animation.core.tween(110) else snap(),
        label = "tab pressure",
    )
    val pillShape = remember { RoundedCornerShape(50) }
    Box(Modifier.fillMaxHeight().fillMaxWidth(1f / motion.count)
        .graphicsLayer {
            translationX = motion.offset
            val speed = motion.travel
            scaleX = 1f + .10f * pressure + .18f * speed
            scaleY = 1f + .10f * pressure - .046f * speed
        }
        .background(GlassSelectedColor, pillShape))
}

@Composable
internal fun CampusTabInk(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier,
) {
    val largeType = LocalDensity.current.fontScale > 1.32f
    Column(
        modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(if (largeType) 20.dp else 24.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            label, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            color = tint, fontWeight = FontWeight.SemiBold,
        )
    }
}

// A single frosted plate stays stationary. Only the selected capsule follows the drag.
@Composable
internal fun ChromeBackground(modifier: Modifier) {
    val shape = RoundedCornerShape(50)
    Box(modifier.shadow(3.dp, shape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
        .background(GlassSurfaceColor, shape)
        .border(0.8.dp, if (ThemePreference.glassEnabled) GlassEdge else com.schedule.rachelding.ui.theme.Hairline, shape))
}
