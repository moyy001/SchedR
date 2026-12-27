package com.schedule.rachelding.ui.common

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.ui.theme.GlassSelectedColor
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.ThemeMode
import com.schedule.rachelding.ui.theme.ThemePreference
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ui.feice.mochi.anim.LocalMochiReduceMotion
import ui.feice.mochi.basic.MochiTabBar
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.theme.*

/** All channels run from the same vsync, and stop completely while idle. */
@Stable
internal class LensMotion(initial: Int, private val animated: Boolean, private val scope: CoroutineScope) {
    private val model = BarKinetics(initial, animated)
    private var frame by mutableIntStateOf(0)
    private var clock: Job? = null
    val pos get() = observe { model.position }
    val lift get() = observe { model.pressure }
    val growth get() = observe { model.growth }
    val trayScale get() = observe { model.trayScale }
    fun inkScale(index: Int) = observe { model.inkScale(index) }
    private inline fun observe(value: () -> Float): Float {
        @Suppress("UNUSED_VARIABLE") val tick = frame
        return value()
    }

    private fun wake() {
        if (!animated) { frame++; return }
        if (clock?.isActive == true) return
        clock = scope.launch {
            var last = 0L
            do {
                val now = withFrameNanos { it }
                val dt = if (last == 0L) 1f / 120f else (now - last) * 1e-9f
                last = now
                val running = model.frame(dt)
                frame++
            } while (running)
        }
    }

    fun route(index: Int) { model.route(index); wake() }
    fun press(index: Int) { model.press(index); wake() }
    fun drag(position: Float) { model.drag(position); wake() }
    fun release(index: Int, cancelled: Boolean = false) { model.release(index, cancelled); wake() }
}

// An explicit color choice must win over a stale sample from the outgoing light/dark
// screen. Change the tone source only; the same live backdrop, lens and drag physics stay.
internal fun campusTabMaterial(enabled: Boolean, mode: ThemeMode): MochiGlass? = when {
    !enabled -> null
    mode == ThemeMode.System -> MochiGlassDefaults.Regular
    else -> MochiGlassDefaults.Regular.copy(adaptive = false)
}

/**
 * One real Mochi bar owns hit testing, short taps, drag handoff, refraction,
 * haptic ticks and the release spring. Only slot sizes differ for five tabs.
 * Window insets and the tool handle are supplied by the parent.
 */
@Composable
internal fun CompactGlassBar(
    tabs: List<Triple<Int, ImageVector, String>>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    backdrop: MochiBackdrop?,
) {
    val dark = IsDark
    val scheme = remember(dark) { if (dark) darkColorScheme() else lightColorScheme() }
    val useGlass = ThemePreference.glassEnabled && android.os.Build.VERSION.SDK_INT >= 33 &&
        androidx.compose.ui.platform.LocalView.current.isHardwareAccelerated
    val mode = ThemePreference.mode
    val glass = remember(useGlass, mode) { campusTabMaterial(useGlass, mode) }
    val materials = remember(glass) { MochiMaterials(bar = glass, scrollEdge = null) }
    val large = LocalDensity.current.fontScale > 1.32f
    val items = remember(tabs, large) {
        tabs.map { (_, vector, name) ->
            MochiTabItem(label = name, icon = vector, size = if (large) 20.dp else 24.dp)
        }.toImmutableList()
    }
    val feedback = rememberSelectionFeedback()
    val activeIndex by rememberUpdatedState(selectedIndex)
    val action by rememberUpdatedState(onTabSelected)
    val select = remember(tabs, feedback) {
        { index: Int ->
            tabs.getOrNull(index)?.let {
                feedback.commit(activeIndex, index)
                action(it.first)
            }
            Unit
        }
    }
    val reduce = !CdsReduceMotion.enabled || !android.animation.ValueAnimator.areAnimatorsEnabled()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val height = campusBarHeight(maxWidth, tabs.size, LocalDensity.current.fontScale)
        MochiHostTheme(colors = scheme, textStyles = defaultTextStyles(), shapes = defaultShapes(),
            materials = materials) {
            CompositionLocalProvider(LocalMochiReduceMotion provides if (reduce) true else null) {
                MochiTabBar(
                    selectedIndex = selectedIndex,
                    onSelect = select,
                    items = items,
                    modifier = Modifier.fillMaxWidth()
                        .observeSelection(feedback, tabs.size, selectedIndex, segment = false),
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    behavior = MochiTabBarDefaults.behavior(
                        height = height, itemWidth = 104.dp,
                        hapticProfile = ui.feice.mochi.utils.MochiHapticProfile.Off,
                    ),
                    material = glass,
                    backdrop = if (useGlass) backdrop else null,
                    colors = MochiTabBarDefaults.colors(
                        indicator = if (glass != null) androidx.compose.ui.graphics.Color.Black.copy(
                            alpha = if (dark) .30f else .10f,
                        ) else GlassSelectedColor,
                        selectedContent = CdsPalette.sharedGlassBottomBarToneBlue,
                        content = CdsPalette.rootToneBlue,
                    ),
                )
            }
        }
    }
}
