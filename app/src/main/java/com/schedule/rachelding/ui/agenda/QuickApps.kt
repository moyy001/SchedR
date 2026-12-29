package com.schedule.rachelding.ui.agenda

import com.schedule.rachelding.ui.theme.cds.LifeTextButton


import com.schedule.rachelding.ui.theme.LifeActionIcon
import androidx.compose.material.icons.filled.QrCode2
import com.schedule.rachelding.ui.theme.LifeLook
import com.schedule.rachelding.ui.theme.LifeSectionLabel
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.background
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.ui.learning.AfterSchool
import com.schedule.rachelding.ui.navigation.rememberPageTime
import com.schedule.rachelding.ui.theme.cds.CdsFill
import com.schedule.rachelding.ui.theme.cds.CdsOn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.local.QuickAppId
import com.schedule.rachelding.data.local.QuickAppsConfig
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.common.emilEnter
import com.schedule.rachelding.ui.common.emilTap
import com.schedule.rachelding.ui.common.rememberEmilEnter
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

/**
 * 首页「常用应用」。
 *
 * 布局：标题行（常用应用 ｜ 编辑）+ 四列宫格。
 * 编辑态不弹窗，就在原位把候选全铺开：点一下增减，按住格子拖动排序。
 *
 * 拖动排序直接用 [sh.calvin.reorderable]（Calvin-LL/Reorderable）的 LazyGrid 版：
 * 长按把手、拖起浮层、让位动画、边界滚动都由库实现，
 * 我们只在 onMove 回调里把「已选区」的两项换个位置。
 * 之前手写过两版都不跟手——这类手势状态机不适合现搓。
 */
@Composable
internal fun QuickAppsSection(
    viewModel: MainViewModel,
    savedIds: List<String>,
    onAction: (String) -> Unit,
) {
    val labelOf: (String) -> String = QuickAppId::label
    // Keep edits local until Done; revisiting Home reads the in-memory order, not disk.
    var ids by remember(savedIds) { mutableStateOf(QuickAppsConfig.sanitize(savedIds)) }
    var editing by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LifeSectionLabel("常用应用")
            Spacer(Modifier.weight(1f))
            LifeTextButton(
                onClick = {
                    if (editing) {
                        // 退出编辑态才落盘：拖动过程中反复写文件没意义
                        ids = QuickAppsConfig.sanitize(ids)
                        viewModel.saveQuickApps(ids)
                    }
                    editing = !editing
                },
            ) {
                Text(
                    if (editing) "完成" else "编辑",
                    fontSize = CdsType.bodySm,
                    fontWeight = FontWeight.SemiBold,
                    color = BrandGreen,
                )
            }
        }

        if (editing) {
            Text(
                "点一下增减 · 按住格子拖动排序",
                fontSize = CdsType.caption,
                color = InkGray,
                modifier = Modifier.padding(start = CdsSpace.hairline, bottom = CdsSpace.sm),
            )
            // 已选排在前面，顺序就是实际显示顺序；未选的跟在后面，只能点不能拖
            QuickAppsEditGrid(
                order = ids + QuickAppsConfig.AVAILABLE_IDS.filterNot { it in ids },
                selected = ids.toSet(),
                selectedCount = ids.size,
                labelOf = labelOf,
                onToggle = { id ->
                    ids = when {
                        id in ids -> ids - id
                        ids.size >= QuickAppsConfig.MAX -> ids
                        else -> ids + id
                    }
                },
                onReorder = { moved ->
                    // 只取「已选」那一段回写；未选区顺序不动
                    ids = QuickAppsConfig.sanitize(moved.take(ids.size))
                },
            )
        } else {
            QuickAppsGrid(ids = ids, labelOf = labelOf, onTap = onAction)
        }
    }
}

/** 非编辑态：纯展示网格，四列固定，一行正好四个 */
@Composable
private fun QuickAppsGrid(
    ids: List<String>,
    labelOf: (String) -> String,
    onTap: (String) -> Unit,
) {
    val rows = ids.chunked(4)
    Column(Modifier.fillMaxWidth().clip(LifeLook.panel).background(CardWhite)
        .padding(horizontal = 8.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
        for ((rowIdx, row) in rows.withIndex()) {
            Row(Modifier.fillMaxWidth()) {
                for ((col, id) in row.withIndex()) {
                    val index = rowIdx * 4 + col
                    key(id) {
                        QuickAppCell(
                            id = id,
                            labelOf = labelOf,
                            index = index,
                            orderLabel = 0,
                            dim = false,
                            editing = false,
                            dragging = false,
                            animationKey = false,
                            onTap = { onTap(id) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (rows.size > 1) repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * 编辑态网格：LazyVerticalGrid + Reorderable。
 *
 * 高度按行数算死、内部不滚动（外面就是首页那一层滚动），
 * 所以这里只需要拖动排序，不需要边界自动滚动。
 */
@Composable
private fun QuickAppsEditGrid(
    order: List<String>,
    selected: Set<String>,
    selectedCount: Int,
    labelOf: (String) -> String,
    onToggle: (String) -> Unit,
    onReorder: (List<String>) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val haptic = LocalHapticFeedback.current
    val limit = (selectedCount - 1).coerceAtLeast(0)

    val reorderState = rememberReorderableLazyGridState(gridState) { from, to ->
        // 只允许在「已选」那一段里挪，拖不进未选区
        if (from.index <= limit && to.index <= limit && from.index != to.index) {
            val moved = order.toMutableList().apply {
                add(to.index, removeAt(from.index))
            }
            onReorder(moved)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    val rows = ((order.size + 3) / 4).coerceAtLeast(1)
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        state = gridState,
        // 每格约 72dp + 行距 14dp；78 留了点余量，别让文字被裁
        modifier = Modifier
            .fillMaxWidth()
            .height((rows * 78 + (rows - 1) * 14).dp),
        userScrollEnabled = false,
        verticalArrangement = Arrangement.spacedBy(CdsSpace.md),
    ) {
        items(order, key = { it }) { id ->
            val isChosen = id in selected
            val label = if (isChosen) order.indexOf(id) + 1 else 0
            ReorderableItem(reorderState, key = id) { isDragging ->
                QuickAppCell(
                    id = id,
                    labelOf = labelOf,
                    index = order.indexOf(id),
                    orderLabel = label,
                    dim = !isChosen,
                    editing = true,
                    dragging = isDragging,
                    animationKey = true,
                    onTap = { onToggle(id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isChosen) {
                                Modifier.longPressDraggableHandle(
                                    onDragStarted = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                )
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
    }
}

@Composable
private fun QuickAppCell(
    id: String,
    labelOf: (String) -> String,
    /** 本格在整组里的序号，用于 30ms 错峰入场 */
    index: Int,
    /** 编辑态里已选项的次序（1 起）；0 表示不显示 */
    orderLabel: Int,
    dim: Boolean,
    editing: Boolean,
    dragging: Boolean,
    animationKey: Any,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 错峰序号只在「进出编辑态」时定一次，拖动重排时不再重放入场
    val staggerOrder = remember(animationKey, id) { index }
    val enter = if (editing) rememberEmilEnter(staggerOrder, animationKey) else 1f

    Column(
        modifier
            .graphicsLayer {
                if (dragging) {
                    scaleX = 1.06f
                    scaleY = 1.06f
                    alpha = 0.96f
                }
            }
            .then(if (editing) Modifier.emilEnter(enter) else Modifier)
            .emilTap(onTap = onTap)
            .padding(vertical = CdsSpace.hairline),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            LifeActionIcon(iconOf(id), size = 38.dp,
                modifier = Modifier.alpha(if (dim) .36f else 1f))
            if (!editing && id == QuickAppId.EXPRESS) {
                // The overlay never participates in measuring the 38 dp action icon.
                Box(Modifier.matchParentSize(), contentAlignment = Alignment.TopEnd) {
                    QuickAppCount(id)
                }
            }
            if (editing && !dim) {
                // 次序角标：行高压到字高，数字才落得正圆中心
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .size(15.dp)
                        .clip(CircleShape)
                        .background(BrandGreen),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$orderLabel",
                        fontSize = CdsType.caption,
                        lineHeight = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = androidx.compose.ui.graphics.Color.White,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            labelOf(id),
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = if (dim) InkGray else InkDark,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun QuickAppCount(id: String) {
    val clock by rememberPageTime(60_000L)
    val count = when (id) {
        QuickAppId.EXPRESS -> {
            val app = LocalContext.current.applicationContext
            val latest by AfterSchool.pickups.collectAsStateWithLifecycle()
            val data = latest ?: remember(app) { AfterSchool.cached(app) }
            // The page clock rounds down to a minute; use the actual instant so a
            // snapshot from a few seconds ago is not mistaken for future data.
            remember(clock, data) { data.valid(System.currentTimeMillis()) }
        }
        else -> 0
    }
    if (count <= 0) return
    Box(
        Modifier.offset(x = 4.dp, y = (-3).dp)
            .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
            .background(CdsFill.danger, CircleShape)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (count > 99) "99+" else count.toString(),
            fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold,
            color = CdsOn.danger, maxLines = 1, textAlign = TextAlign.Center,
        )
    }
}

internal fun iconOf(id: String): ImageVector = when (id) {
    QuickAppId.CALENDAR -> CdsIcons.AccessTime
    QuickAppId.EXPRESS -> CdsIcons.Inventory2
    QuickAppId.LAUNDRY -> CdsIcons.LocalLaundryService
    QuickAppId.SCAN -> CdsIcons.QrCodeScanner
    QuickAppId.IDENTITY -> Icons.Filled.QrCode2
    QuickAppId.PROFILE -> CdsIcons.Person
    else -> CdsIcons.CalendarMonth
}
