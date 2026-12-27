package com.schedule.rachelding.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import ui.feice.mochi.anim.LocalMochiReduceMotion
import ui.feice.mochi.navigation.MochiHistoryNavHost
import ui.feice.mochi.navigation.rememberMochiNavigationHistory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion

/** An outgoing page remains visible only for the depth transition; stop its collectors and Back callbacks. */
private class TabOwner : LifecycleOwner {
    override val lifecycle = LifecycleRegistry(this)
    fun sync(parent: Lifecycle.State, active: Boolean) {
        if (lifecycle.currentState == Lifecycle.State.DESTROYED) return
        val cap = if (active) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
        val next = minOf(parent, cap)
        if (next == Lifecycle.State.DESTROYED && lifecycle.currentState == Lifecycle.State.INITIALIZED) return
        lifecycle.currentState = next
    }
}

@Composable
private fun TabPage(active: Boolean, content: @Composable () -> Unit) {
    val parent = LocalLifecycleOwner.current.lifecycle
    val owner = remember(parent) { TabOwner() }
    val current by rememberUpdatedState(active)
    DisposableEffect(owner, parent) {
        val observer = LifecycleEventObserver { _, _ -> owner.sync(parent.currentState, current) }
        parent.addObserver(observer)
        onDispose {
            parent.removeObserver(observer)
            owner.sync(Lifecycle.State.DESTROYED, false)
        }
    }
    SideEffect { owner.sync(parent.currentState, current) }
    CompositionLocalProvider(LocalPageActive provides active, LocalLifecycleOwner provides owner) {
        Box(Modifier.fillMaxSize().then(
            if (active) Modifier else Modifier.clearAndSetSemantics {}
        )) { content() }
    }
}

/**
 * MochiHistoryNavHost drives the very same MochiTabPageTransition as MochiTabScaffold.
 * Use its public host separately: two of the five destinations are full-screen
 * Activities, and the timetable already owns horizontal week gestures.
 * A single history slot makes selection a tab switch, not another Back entry.
 * The caller owns saved tab state. Don't queue a delay or run a second animation.
 */
@Composable
internal fun RetainedTabs(
    selected: Int,
    covered: Boolean = false,
    content: @Composable (Int) -> Unit,
) {
    val first = remember { selected.toString() }
    val history = rememberMochiNavigationHistory(first, capacity = 1)
    LaunchedEffect(history, selected) {
        history.navigate(selected.toString())
    }
    val reduce = !CdsReduceMotion.enabled || !android.animation.ValueAnimator.areAnimatorsEnabled()
    CompositionLocalProvider(LocalMochiReduceMotion provides if (reduce) true else null) {
        MochiHistoryNavHost(history, Modifier.fillMaxSize(), handleBack = false) { route ->
            val id = route.toInt()
            TabPage(id == selected && !covered) { content(id) }
        }
    }
}
