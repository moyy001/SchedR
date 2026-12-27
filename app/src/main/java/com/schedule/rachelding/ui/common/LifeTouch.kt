package com.schedule.rachelding.ui.common

import android.annotation.SuppressLint
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.GlassControlColor
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.LifeLook
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import ui.feice.mochi.anim.LocalMochiReduceMotion
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.effect.glow.mochiPressIndication
import ui.feice.mochi.theme.*

/** One touch language in the host, including the nested parcel MaterialTheme. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LifeFeedback(content: @Composable () -> Unit) {
    val dark = IsDark
    val scheme = remember(dark) {
        (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = BrandGreen, onSurface = InkDark,
        )
    }
    MochiHostTheme(colors = scheme, textStyles = defaultTextStyles(), shapes = defaultShapes(), shadows = MochiShadows()) {
        CompositionLocalProvider(
            LocalMochiReduceMotion provides if (!CdsReduceMotion.enabled) true else null,
            LocalIndication provides mochiPressIndication(),
            LocalMochiControlPalette provides remember(dark) {
                MochiControlPalette(thumb = Color.White, inactiveTrack = GlassControlColor,
                    switchTrack = LifeLook.switchOn, fill = LifeLook.segmentTrack)
            },
            LocalRippleConfiguration provides null,
            content = content,
        )
    }
}

/** This only handles rendering. The existing clickable owns action, focus and semantics. */
internal fun Modifier.lifeTouch(enabled: Boolean = true): Modifier =
    if (enabled && CdsReduceMotion.enabled) mochiPressDeform() else this

/** Tick when crossing a slot, not for each pointer sample and never twice on release. */
internal class SelectionTick(private val view: View) {
    private var last = Long.MIN_VALUE
    private val motor by lazy { view.context.getSystemService(Vibrator::class.java) }
    private val effect by lazy {
        if (Build.VERSION.SDK_INT >= 33 && motor?.areAllPrimitivesSupported(
                VibrationEffect.Composition.PRIMITIVE_TICK
            ) == true
        ) VibrationEffect.startComposition()
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, .70f)
            .compose()
        else null
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun tick() {
        if (!view.isAttachedToWindow || !view.isHapticFeedbackEnabled) return
        val now = SystemClock.uptimeMillis()
        if (last != Long.MIN_VALUE && now - last < 24L) return
        last = now
        // A touch effect must honour the system's preference, not request an alarm vibration.
        val delivered = runCatching {
            if (Build.VERSION.SDK_INT < 33) return@runCatching false
            if (Settings.System.getInt(view.context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0)
                return
            val pulse = effect ?: return@runCatching false
            val vibration = motor ?: return@runCatching false
            vibration.vibrate(pulse, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            true
        }.getOrDefault(false)
        if (!delivered) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
}

@Composable
internal fun rememberSelectionTick(): SelectionTick {
    val view = LocalView.current
    return remember(view) { SelectionTick(view) }
}

/**
 * Observe the finger on the Initial pass, without handling the gesture.
 * The reference uses a soft primitive per boundary, not a second tick at lift.
 * On an ordinary tap only the accepted onSelect callback can issue a tick.
 */
internal class SelectionFeedback(private val pulse: SelectionTick) {
    var preview: Int? = null
    fun commit(from: Int, next: Int) {
        if (next != from && preview != next) pulse.tick()
        preview = null
    }
    fun cross(item: Int) {
        if (preview != item) pulse.tick()
        preview = item
    }
}

@Composable
internal fun rememberSelectionFeedback(): SelectionFeedback {
    val pulse = rememberSelectionTick()
    return remember(pulse) { SelectionFeedback(pulse) }
}

@Composable
internal fun Modifier.observeSelection(
    feedback: SelectionFeedback,
    count: Int,
    index: Int,
    segment: Boolean,
): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val selected by rememberUpdatedState(index)
    if (count < 2) return this
    return pointerInput(count, rtl, segment, feedback) {
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val width = size.width.toFloat().coerceAtLeast(1f)
            val sign = if (rtl) -1f else 1f
            val x = if (rtl) width - first.position.x else first.position.x
            val start = selected
            val initial = (x * count / width).toInt().coerceIn(0, count - 1)
            feedback.preview = null
            if (segment && initial != start) return@awaitEachGesture
            var drag = false
            while (true) {
                val pointer = awaitPointerEvent(PointerEventPass.Initial)
                    .changes.firstOrNull { it.id == first.id } ?: break
                if (!pointer.pressed) break
                val dx = (pointer.position.x - first.position.x) * sign
                if (!drag && abs(dx) <= viewConfiguration.touchSlop) continue
                if (!drag) feedback.preview = if (segment) start else initial
                drag = true
                val target = if (segment) start + (dx * count / width).roundToInt()
                    else ((x + dx) * count / width).toInt()
                feedback.cross(target.coerceIn(0, count - 1))
            }
        }
    }
}
