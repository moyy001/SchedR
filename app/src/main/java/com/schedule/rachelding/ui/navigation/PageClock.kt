package com.schedule.rachelding.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Isolate active-only effects from the expensive schedule / learning page composition. */
@Composable
internal fun WhileTabVisible(content: @Composable () -> Unit) {
    if (LocalPageActive.current) content()
}

/**
 * Stop the ticker for a background activity or an unplaced page. Re-entry during the
 * same display tick is a no-op, rather than an immediate second timetable recomposition.
 */
@Composable
internal fun rememberPageTime(cadenceMs: Long): State<LocalDateTime> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun tick(ms: Long): LocalDateTime = LocalDateTime.ofInstant(
        Instant.ofEpochMilli(ms - ms % cadenceMs), ZoneId.systemDefault(),
    )
    return produceState(tick(System.currentTimeMillis()), lifecycle, cadenceMs) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                val ms = System.currentTimeMillis()
                value = tick(ms)
                delay(cadenceMs - ms % cadenceMs)
            }
        }
    }
}
