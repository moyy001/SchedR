package com.schedule.rachelding.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsLayout
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType

/** 独立窗口使用磨砂底色，不从 Activity 采样背景。 */
@Composable
internal fun GlassDialog(
    onDismissRequest: () -> Unit,
    title: String,
    description: String,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        SyncSystemBarIcons()
        BoxWithConstraints(
            Modifier.fillMaxWidth().safeDrawingPadding().imePadding().padding(CdsSpace.lg),
            contentAlignment = Alignment.Center,
        ) {
            GlassDialogPanel(
                title = title,
                description = description,
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                    .heightIn(max = maxHeight.coerceAtMost(640.dp)),
                actions = actions,
                content = content,
            )
        }
    }
}

/** 分组弹窗和课程编辑面板用同一张不透明纯色卡片。 */
@Composable
internal fun GlassDialogPanel(
    title: String,
    description: String,
    actions: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(CdsRadius.composer),
    handle: (@Composable () -> Unit)? = null,
    /**
     * 内容区是否保留平台 overscroll（Android 12+ 滚到底的橡皮筋拉伸）。
     *
     * 贴 `ModalBottomSheet` 的弹层必须关掉：见 CourseEditDialog 里的诊断注释 ——
     * 滚到底后继续上滑，位移既不被内容消费也不被 sheet 消费（sheet 已在 Expanded 锚点），
     * 只剩橡皮筋在拉，观感就是「抽搐」。
     */
    contentOverscroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val progress = rememberEmilEnter(0)
    val enter = if (CdsReduceMotion.enabled) Modifier.emilEnter(progress, riseDp = 6f) else Modifier

    Surface(
        modifier = modifier.then(enter),
        shape = shape, color = CdsSurface.s2, contentColor = CdsText.primary,
    ) {
        GlassDialogPanelBody(
            title = title, description = description, handle = handle, actions = actions,
            contentOverscroll = contentOverscroll, content = content,
        )
    }
}

/** [GlassDialogPanel] 的内容骨架：把手 + 可滚表单 + 分割线 + 固定操作区。 */
@Composable
private fun GlassDialogPanelBody(
    title: String,
    description: String,
    handle: (@Composable () -> Unit)?,
    actions: @Composable RowScope.() -> Unit,
    contentOverscroll: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        handle?.invoke()
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false)
                .then(
                    if (contentOverscroll) {
                        Modifier.verticalScroll(scrollState)
                    } else {
                        // overscrollEffect 显式传 null：不走 LocalOverscrollFactory，
                        // 滚到底就干脆「消费不掉」，把位移整个留给 sheet 的 nested scroll。
                        Modifier.verticalScroll(scrollState, overscrollEffect = null)
                    }
                )
                .padding(CdsSpace.xl),
            verticalArrangement = Arrangement.spacedBy(CdsSpace.lg),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
                Text(title, fontSize = CdsType.titleLg, fontWeight = FontWeight.SemiBold, color = CdsText.primary)
                Text(description, fontSize = CdsType.bodySm, color = CdsText.secondary)
            }
            content()
        }
        HorizontalDivider(color = CdsBorder.normal, thickness = 0.5.dp)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = CdsSpace.xl, vertical = CdsSpace.md),
            horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) { actions() }
    }
}

@Composable
internal fun GlassDialogButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    CdsButton(
        text = text,
        onClick = onClick,
        modifier = modifier.heightIn(min = CdsLayout.touchMin),
        variant = if (primary) CdsButtonVariant.Primary else CdsButtonVariant.Secondary,
        enabled = enabled || loading,
        loading = loading,
    )
}
