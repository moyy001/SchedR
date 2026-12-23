package com.schedule.rachelding.ui.schedule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.schedule.rachelding.ui.theme.cds.CdsSegmented
import com.schedule.rachelding.data.model.classStarts
import com.schedule.rachelding.data.model.linkedPeriods
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.data.model.CustomCourse
import com.schedule.rachelding.ui.common.GlassDialogButton
import com.schedule.rachelding.ui.common.GlassDialogPanel
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType

/**
 * 课程信息编辑弹窗。
 *
 * 形态：`ModalBottomSheet`（表单可滚、按钮固定底部）。
 *
 * 材质：磨砂（`GlassDialogPanel` 不传 `liquidGlass`）。
 * 上一版试过「和底栏同一套真实背景采样玻璃」，实机评估后决定回退磨砂，
 * 原因与结论记在 `GlassDialog.kt` 的 `liquidGlass` 注释里。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseEditDialog(
    course: CustomCourse,
    termWeeks: Int,
    maxPeriod: Int,
    onDismiss: () -> Unit,
    onSave: (CustomCourse) -> Unit,
) {
    var name by remember { mutableStateOf(course.name) }
    var day by remember { mutableStateOf(course.dayOfWeek.coerceIn(1, 7)) }
    var parity by remember { mutableStateOf(when { course.oddOnly -> 1; course.evenOnly -> 2; else -> 0 }) }
    val linked = linkedPeriods(maxPeriod)
    var first by remember { mutableStateOf(course.startPeriod.coerceIn(1, maxPeriod)) }
    var last by remember { mutableStateOf(course.endPeriod.coerceIn(first, maxPeriod)) }
    var paired by remember { mutableStateOf(course.startPeriod.takeIf { it in classStarts(maxPeriod) && course.endPeriod == it + 1 }) }
    var teacher by remember { mutableStateOf(course.teacher) }
    var place by remember { mutableStateOf(course.place) }
    var startWeek by remember { mutableStateOf(course.startWeek.toString()) }
    var endWeek by remember { mutableStateOf(course.endWeek.toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    fun save() {
        val n = name.trim()
        if (n.isBlank()) {
            error = "课程名不能为空"
            return
        }
        val sw = startWeek.trim().toIntOrNull()
        val ew = endWeek.trim().toIntOrNull()
        if (sw == null || ew == null || sw < 1 || ew > termWeeks || sw > ew) {
            error = "请填写第 1–$termWeeks 周内的连续范围"
            return
        }
        if ((sw..ew).none { parity == 0 || (it % 2 == 1) == (parity == 1) }) {
            error = "该范围没有符合单双周设置的周次"
            return
        }
        if (linked && paired == null && (n != "晚自习" || course.endPeriod > maxPeriod + 1) && course.endPeriod > maxPeriod) {
            error = "请选择一个连堂时段"
            return
        }
        // Keep the original ID so notes, moves and edited defaults do not duplicate this slot.
        onSave(
            course.copy(
                name = n, dayOfWeek = day, oddOnly = parity == 1, evenOnly = parity == 2,
                startPeriod = if (linked) paired ?: course.startPeriod else first,
                endPeriod = if (linked) paired?.plus(1) ?: course.endPeriod else last,
                place = place.trim(),
                teacher = teacher.trim(),
                startWeek = sw,
                endWeek = ew,
            ),
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // 四角统一圆角：面板现在整体浮在导航栏之上（见下面的 safeDrawing 内边距），
    // 只圆上面两个角会显得像被截断。
    val shape = RoundedCornerShape(CdsRadius.composer)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = shape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        dragHandle = null,
        // ★ inset 只在一处消费。
        //   M3 1.4 的 sheet 默认 contentWindowInsets = BottomSheetDefaults.windowInsets
        //   = WindowInsets.safeDrawing.only(Vertical)（含 ime 与导航栏），
        //   它会用 windowInsetsPadding 在 Surface 内侧再垫一层。
        //   上一版又在内容里套了 imePadding()，同一个 inset 于是被算两次：
        //   键盘弹出时底部多出一整条 ime + 导航栏的空白，内容可滚区域比可见区域矮。
        //   这里把 sheet 那层关掉，由面板自己按 safeDrawing 底部垫一次（ime 与导航栏取并集，不叠加）。
        //   （M3 1.4 这个参数是 `() -> WindowInsets` 的 lambda，不是裸 WindowInsets。）
        contentWindowInsets = { WindowInsets(0) },
    ) {
        SyncSystemBarIcons()
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
        ) {
            GlassDialogPanel(
                title = "编辑课程",
                description = "修改这条课表记录。只调整某一次课，请用「调课 / 停课」。",
                modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight * 0.94f),
                shape = shape,
                handle = { BottomSheetDefaults.DragHandle() },
                // 材质走磨砂默认分支：不传 liquidGlass（玻璃版实机评估后已回退）。
                // ★ 「抽搐」的修法：内容区不再吃平台 overscroll。
                //   滚到底继续上滑时，位移依次经过
                //     onPreScroll(sheet) → scrollBy(内容) → onPostScroll(sheet) → overscroll
                //   sheet 早已在 Expanded 锚点（skipPartiallyExpanded = true，min 锚点就是它），
                //   dispatchRawDelta 被 coerce 回 0；内容也在 maxValue 消费不掉；
                //   于是只剩 Android 12+ 的 StretchOverscroll 把整块表单当橡皮筋来回拉 —— 观感即抽搐。
                //   关掉内容侧的 overscroll，剩下的位移由 sheet 的 nested scroll 收下（边界处仍是 0，不抖）；
                //   下滑关闭不受影响 —— 那条路走的是 sheet 自己的 draggable / onPostScroll。
                contentOverscroll = false,
                actions = {
                    GlassDialogButton("取消", onClick = onDismiss, modifier = Modifier.weight(1f))
                    GlassDialogButton("保存", onClick = { save() }, modifier = Modifier.weight(1f), primary = true)
                },
            ) {
                Field("课程名", name) { name = it }
                CdsSegmented((1..7).map { "周" + "一二三四五六日"[it - 1] }, day - 1, { day = it + 1 })

                if (!linked) {
                    PeriodRangePicker(maxPeriod, first, last) { from, to -> first = from; last = to }
                } else if (name.trim() != "晚自习" || course.endPeriod > maxPeriod + 1) {
                    val old = if (paired == null) " · 原第 ${course.startPeriod}–${course.endPeriod} 节" else ""
                    Text("${DAY_NAMES[day - 1]} · 连堂时段$old", fontSize = CdsType.bodySm, color = CdsText.secondary)
                    val starts = classStarts(maxPeriod).toList()
                    CdsSegmented(starts.map { "$it–${it + 1} 节" }, starts.indexOf(paired ?: 0).coerceAtLeast(0),
                        { paired = starts[it] })
                }
                CdsSegmented(listOf("每周", "单周", "双周"), parity, { parity = it })
                Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                    Column(Modifier.weight(1f)) {
                        Field("起始周", startWeek, KeyboardType.Number) { startWeek = it }
                    }
                    Column(Modifier.weight(1f)) {
                        Field("结束周", endWeek, KeyboardType.Number) { endWeek = it }
                    }
                }
                Field("教师", teacher) { teacher = it }
                Field("地点", place) { place = it }
                if (error != null) {
                    Text(error.orEmpty(), fontSize = CdsType.bodySm, color = CdsRole.danger)
                }
            }
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    keyboard: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
        Text(
            label,
            fontSize = CdsType.bodySm,
            color = CdsText.secondary,
        )
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = CdsType.body),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            shape = CdsRadius.shapeXl,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = CdsText.primary,
                unfocusedTextColor = CdsText.primary,
                focusedBorderColor = CdsBrand.ink,
                cursorColor = CdsBrand.ink,
                focusedContainerColor = CdsSurface.s1,
                unfocusedContainerColor = CdsSurface.s1,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        )
    }
}

/** 与课表页保持一致的星期名称 */
private val DAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
