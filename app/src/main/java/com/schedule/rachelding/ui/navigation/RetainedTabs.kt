package com.schedule.rachelding.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.layout.Layout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion

/** A hidden tab keeps its composition, but its collectors and back callbacks are stopped. */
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
        Box(Modifier.fillMaxSize()) { content() }
    }
}

/**
 * Lazily visit the four native destinations. The independent express overlay is not a
 * fifth cached Activity. Only one page is placed, drawn and hit-tested at a time.
 * Do not animate a second, full-screen texture behind the moving lens.
 */
@Composable
internal fun RetainedTabs(
    selected: Int,
    covered: Boolean,
    mayPrepareCourses: Boolean,
    touching: StateFlow<Boolean>,
    content: @Composable (Int) -> Unit,
) {
    val visible = displayedTab(selected, covered)
    var visited by remember { mutableStateOf(listOf(visible)) }
    val pages = if (visible in visited) visited else visited + visible
    if (pages !== visited) SideEffect { visited = pages }
    // Only after an uninterrupted rest on Home. Composition and measurement occur on
    // separate frames; no invisible page is ever placed or submitted to RenderThread.
    var prepared by remember { mutableIntStateOf(0) }
    val idleHome = mayPrepareCourses && selected == 1 && visible == 1 && 0 !in pages
    if (idleHome && prepared < 2) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle, touching) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                touching.collectLatest { down ->
                    if (!down) {
                        delay(1600)
                        if (prepared == 0) prepared = 1
                        delay(200)
                        prepared = 2
                    }
                }
            }
        }
    }
    val preloading = prepared > 0 && 0 !in pages
    val composed = if (preloading) pages + 0 else pages
    val selectedIndex = pages.indexOf(visible)
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            composed.forEach { id ->
                key(id) { TabPage(id == visible && !covered) { content(id) } }
            }
        },
    ) { children, constraints ->
        val page = children[selectedIndex].measure(constraints)
        if (idleHome && preloading && prepared == 2) children.last().measure(constraints)
        layout(page.width, page.height) {
            page.placeWithLayer(0, 0)
        }
    }
}

/**
 * Give the lens its first frame before the page switch. A new choice cancels the previous
 * placement; neither a fixed timeout nor an obsolete intermediate screen is queued.
 * Express shares this timing, not the page cache: leaving a form still disposes its fields.
 */
@Composable
internal fun displayedTab(selected: Int, covered: Boolean = false): Int {
    val animate = CdsReduceMotion.enabled
    val visible by produceState(selected, selected, covered, animate) {
        if (value != selected && !covered && animate &&
            coroutineContext[MotionDurationScale]?.scaleFactor != 0f
        ) {
            withFrameNanos { }
            withFrameNanos { }
        }
        value = selected
    }
    return visible
}
