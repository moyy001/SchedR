package com.schedule.rachelding.ui.profile

import com.schedule.rachelding.ui.theme.cds.LifeTextButton

import com.schedule.rachelding.ui.common.lifeTouch

import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.data.local.ExampleCourses
import com.schedule.rachelding.data.model.slotLabel
import com.schedule.rachelding.data.model.schedulable
import com.schedule.rachelding.ui.schedule.CourseEditDialog
import com.schedule.rachelding.BuildConfig
import com.schedule.rachelding.R
import com.schedule.rachelding.ui.MainUiState
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant

@Composable
internal fun LoadingHint(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = BrandGreen)
        Text(text, color = InkGray, fontSize = CdsType.bodySm)
    }
}

@Composable
internal fun AboutPage(
    openLicenses: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = CdsSpace.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
    ) {
        AppLogo(Modifier.size(72.dp), "SchedR 图标")
        Text(androidx.compose.ui.res.stringResource(R.string.app_name), fontSize = CdsType.display, fontWeight = FontWeight.Bold, color = InkDark)
        Text("版本 ${BuildConfig.VERSION_NAME}", color = InkGray, fontSize = CdsType.body)
        // 作者署名：放在版本号下面，弱化颜色，
        // 不与 App 名争主次。
        Text(
            "原作者 RachelDing",
            color = InkGray,
            fontSize = CdsType.body,
        )
    }
    SettingsSection {
        SettingsItem(
            "开源许可",
            CdsIcons.Description,
            onClick = openLicenses,
            // 右侧感谢小字：两行，不占正文位置，
            // 小字 + 弱化颜色，不会和标题抢视线。
            value = "GitHub @f3ngka0-youwu\n提供开源帮助",
        )
    }
    SettingsHint("本地手动课表 · 非官方修改版。快递账户单独登录，不影响本地课表。")
}

@Composable
internal fun LicensesPage(model: ProfileInfoViewModel) {
    val state by model.licenses.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.loadLicenses() }
    if (state.loading) LoadingHint("正在读取开源许可…")
    state.error?.let {
        SettingsHint(it, error = true)
        LifeTextButton(onClick = model::loadLicenses) { Text("重试") }
    }
    if (state.text.isNotBlank()) Text(state.text, fontSize = CdsType.bodySm, lineHeight = 19.sp, color = InkMid)
    if (!state.loading && state.error == null && state.text.isBlank()) SettingsHint("暂无许可信息")
}

@Composable
internal fun CourseManagement(state: MainUiState, model: MainViewModel) {
    val pick = com.schedule.rachelding.ui.schedule.rememberCourseImporter(state.settings, model)
    com.schedule.rachelding.ui.schedule.ImportOptions(pick)
    val custom = state.settings.customCourses.sortedWith(compareBy({ it.dayOfWeek }, { it.startPeriod }))
    val hidden = state.settings.hiddenCourses
    var pendingEdit by remember { mutableStateOf<com.schedule.rachelding.data.model.CustomCourse?>(null) }
    var pendingDelete by remember { mutableStateOf<com.schedule.rachelding.data.model.CustomCourse?>(null) }
    val settings = state.settings
    val removeExamples = ExampleCourses.pristine(settings)
    if (ExampleCourses.canAdd(settings) || removeExamples) {
        var confirm by remember(removeExamples) { mutableStateOf(false) }
        val action = if (removeExamples) "移除示例课程" else "导入示例课程"
        SettingsSection("本学期课表") {
            SettingsItem(action, CdsIcons.CalendarMonth,
                if (removeExamples) "仅移除未修改的整套示例" else "用虚构课程体验连堂与作息，时间保持不变",
            ) { confirm = true }
        }
        if (confirm) AppAlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("$action？") },
            text = { Text(if (removeExamples) "作息与学期设置不变。"
                else "新增 12 门次可编辑的示例课。不改学期和时间，不自动开启提醒。编辑后可逐门移除。") },
            dismissButton = { CdsDialogButton(text = "取消", onClick = { confirm = false }) },
            confirmButton = {
                CdsDialogButton(text = if (removeExamples) "确定移除" else "确定导入",
                    variant = CdsButtonVariant.Primary, onClick = {
                        model.useExampleCourses(removeExamples)
                        confirm = false
                    })
            },
        )
    }
    if (custom.isEmpty()) SettingsHint("暂无手动课程，请到「课程」页添加。")
    if (hidden.isNotEmpty()) LifeTextButton(onClick = model::restoreAllCourses) { Text("恢复全部隐藏课程") }
    if (custom.isNotEmpty()) SettingsSection("可编辑课程 · ${custom.size} 项") {
        custom.forEach { course ->
            val isHidden = course.id in hidden
            Row(Modifier.fillMaxWidth().padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).lifeTouch().clickable(onClickLabel = "编辑课程") { pendingEdit = course }) {
                    Text(course.name, color = if (isHidden) InkGray else InkDark, fontSize = CdsType.body,
                        textDecoration = if (isHidden) TextDecoration.LineThrough else null)
                    val parity = when {
                        course.oddOnly -> " · 单周"
                        course.evenOnly -> " · 双周"
                        else -> ""
                    }
                    val block = if (state.settings.campusMode && course.name.trim() == "晚自习" && course.dayOfWeek !in 5..6) "晚自习" else course.toCourseBlock().slotLabel()
                    Text("${weekLabel(course.dayOfWeek)} · $block · 第${course.startWeek}–${course.endWeek}周$parity",
                        color = InkGray, fontSize = CdsType.caption)
                }
                if (!course.toCourseBlock().schedulable(state.settings.maxPeriod)) {
                    LifeTextButton(onClick = { pendingEdit = course }) { Text("重排") }
                } else LifeTextButton(onClick = { model.toggleCourseHidden(course.id) }) { Text(if (isHidden) "显示" else "隐藏") }
                LifeTextButton(onClick = { pendingDelete = course }) { Text("删除", color = DangerFg) }
            }
        }
    }
    pendingEdit?.let { course ->
        CourseEditDialog(course, state.settings.termWeeks, state.settings.maxPeriod, { pendingEdit = null }) {
            model.saveCustomCourse(it)
            pendingEdit = null
        }
    }
    pendingDelete?.let { course ->
        AppAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除手动课程？") },
            text = { Text(course.name) },
            confirmButton = {
                CdsDialogButton(
                    text = "删除",
                    variant = CdsButtonVariant.Danger,
                    onClick = { model.removeCustomCourse(course); pendingDelete = null },
                )
            },
            dismissButton = { CdsDialogButton(text = "取消", onClick = { pendingDelete = null }) },
        )
    }
}
