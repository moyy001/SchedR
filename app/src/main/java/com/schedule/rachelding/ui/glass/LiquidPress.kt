package com.schedule.rachelding.ui.glass

import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.schedule.rachelding.ui.common.lifeTouch

@Composable
fun Modifier.liquidPress(
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = lifeTouch(enabled).combinedClickable(
    enabled = enabled,
    onLongClick = onLongClick,
    onClick = onClick,
)
