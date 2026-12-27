package com.schedule.rachelding.ui.theme.cds

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import com.schedule.rachelding.ui.common.observeSelection
import com.schedule.rachelding.ui.common.rememberSelectionFeedback
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.LifeLook
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSegmentedDefaults

/** One driver for taps, drag tracking, spring release, selection and haptics. */
@Composable
fun CdsSegmented(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val feedback = rememberSelectionFeedback()
    MochiSegmentedControl(
        selectedIndex = selectedIndex.coerceIn(items.indices),
        onSelect = {
            feedback.commit(selectedIndex, it)
            onSelect(it)
        },
        items = items.toImmutableList(),
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)
            .observeSelection(feedback, items.size, selectedIndex, segment = true),
        colors = MochiSegmentedDefaults.colors(
            track = LifeLook.segmentTrack, thumb = LifeLook.segmentThumb,
            selectedContent = InkDark, content = InkDark,
        ),
        behavior = MochiSegmentedDefaults.behavior(
            segmentPadding = if (items.size > 5) 1.dp else 6.dp,
            hapticProfile = ui.feice.mochi.utils.MochiHapticProfile.Off,
        ),
    )
}
