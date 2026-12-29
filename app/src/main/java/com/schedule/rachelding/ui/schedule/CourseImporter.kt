package com.schedule.rachelding.ui.schedule

import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.courseimport.*
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.CustomCourse
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.profile.DangerFg
import com.schedule.rachelding.ui.profile.SettingsItem
import com.schedule.rachelding.ui.profile.SettingsSection
import com.schedule.rachelding.ui.profile.SettingsSwitchItem
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.theme.cds.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class CourseImporterActions(
    val pick: (ImportFormat) -> Unit, val history: () -> Unit,
    val exchange: (ExchangePage) -> Unit,
)

@Composable
internal fun ImportOptions(actions: CourseImporterActions, close: () -> Unit = {}) {
    SettingsSection {
        SettingsItem("从 Excel 导入", CdsIcons.FileOpen, "支持 .xlsx 和 UTF-8 CSV", divider = true) {
            close(); actions.pick(ImportFormat.EXCEL)
        }
        SettingsItem("从 WakeUp 导入", CdsIcons.Refresh, "选择分行 JSON 课表备份", divider = true) {
            close(); actions.pick(ImportFormat.WAKEUP)
        }
        SettingsItem("粘贴分享口令", CdsIcons.ContentCopy, "预览并导入 SchedR 口令", divider = true) {
            close(); actions.exchange(ExchangePage.PASTE)
        }
        SettingsItem("分享与导出", CdsIcons.Share, "整学期课表 · 口令、CSV 明细或 ICS 日历", divider = true) {
            close(); actions.exchange(ExchangePage.EXPORT)
        }
        SettingsItem("导入记录与撤销", CdsIcons.History, "每学期保留最近 3 次导入前的课表") {
            close(); actions.history()
        }
    }
}

private const val columns = "课程名称、星期、开始节、结束节、开始周、结束周、单双周、教师、教室"

/** Register independently of the sheet: the file picker outlives the menu that launched it. */
@Composable
internal fun rememberCourseImporter(settings: AppSettings, model: MainViewModel): CourseImporterActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<ImportBatch?>(null) }
    var history by remember { mutableStateOf<ImportHistory?>(null) }
    var working by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }

    fun read(uri: Uri?, format: ImportFormat) {
        if (uri == null || working) return
        if (uri.scheme != "content") {
            failure = "请使用系统文件选择器选择课表。"
            return
        }
        working = true
        scope.launch {
            try {
                preview = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { CourseImport.read(it, format, settings, model.state.value.courseAdjustments) }
                        ?: throw IllegalArgumentException("文件无法打开，请先下载到手机。")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = when (e) {
                    is IllegalArgumentException -> e.message?.take(150) ?: "课表格式不正确。"
                    else -> "无法读取文件，请确认文件已下载且有读取权限。"
                }
                failure = message + if (format == ImportFormat.EXCEL)
                    "\n\n请使用明细表，首行为表头：$columns。每行一条排课。"
                else "\n\n请在 WakeUp 导出课表文件，选择分行 JSON 备份，不是分享口令或截图。"
            } finally {
                working = false
            }
        }
    }

    val excel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { read(it, ImportFormat.EXCEL) }
    val wake = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { read(it, ImportFormat.WAKEUP) }
    var exchange by remember { mutableStateOf<ExchangePage?>(null) }
    CourseExchange(exchange, settings, { model.state.value.courseAdjustments },
        close = { exchange = null }, preview = { preview = it })
    val plan = preview
    val error = failure
    when {
        error != null -> AppAlertDialog(
            onDismissRequest = { failure = null },
            title = { Text("未导入课程") },
            text = { Text(error) },
            confirmButton = { CdsDialogButton("知道了", { failure = null }) },
        )
        history != null -> HistoryDialog(history!!, settings, working, { history = null }) { record ->
            if (!working) {
                working = true
                scope.launch {
                    try {
                        model.undoImport(record.id)
                        Toast.makeText(context, "已恢复导入前的课表", Toast.LENGTH_SHORT).show()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failure = if (e is IllegalArgumentException) e.message else "恢复失败，请稍后重试。"
                    } finally {
                        history = null
                        working = false
                    }
                }
            }
        }
        plan != null -> PreviewCourses(plan, settings.showWeekend, working, { preview = null }) { selected, include ->
            if (!working) {
                working = true
                scope.launch {
                    try {
                        model.importCourses(selected, include)
                        val count = selected.selected(include).size
                        Toast.makeText(context, "已保存 $count 条，可在导入记录中撤销", Toast.LENGTH_SHORT).show()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failure = if (e is IllegalArgumentException) e.message ?: "请重新选择课表。" else "保存失败，请稍后重试。"
                    } finally {
                        working = false
                        preview = null
                    }
                }
            }
        }
        working -> AppAlertDialog(
            onDismissRequest = {}, dismissEnabled = false,
            title = { Text("正在读取课表…") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = {},
        )
    }
    return CourseImporterActions(pick = { format ->
        if (!working && preview == null) {
            try {
                // Providers often advertise .wakeup_schedule and even CSV as generic binary.
                val launcher = if (format == ImportFormat.EXCEL) excel else wake
                launcher.launch(arrayOf("*/*"))
            } catch (_: ActivityNotFoundException) {
                failure = "系统文件选择器不可用，请启用「文件」后重试。"
            }
        }
    }, exchange = { page ->
        if (!working && preview == null) exchange = page
    }, history = {
        if (!working) {
            working = true
            scope.launch {
                try {
                    history = model.importHistory()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failure = "无法读取导入记录，请稍后重试。"
                } finally {
                    working = false
                }
            }
        }
    })
}

@Composable
private fun HistoryDialog(history: ImportHistory, settings: AppSettings, saving: Boolean,
                          cancel: () -> Unit, undo: (ImportRecord) -> Unit) {
    val latest = history.entries.firstOrNull()
    val enabled = remember(latest, settings) { latest?.matches(settings) == true }
    AppAlertDialog(
        onDismissRequest = cancel, dismissEnabled = !saving,
        title = { Text("导入记录与撤销") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(settings.term.label, fontWeight = FontWeight.SemiBold, color = InkDark)
                when {
                    latest == null -> Text("本学期暂无导入记录。导入前会自动备份课程和隐藏状态。")
                    !enabled -> Text("导入后课表已修改。为避免丢失后续编辑，暂不能撤销。", color = DangerFg)
                    else -> Text("撤销后将从 ${latest.afterCount} 条恢复到 ${latest.before.courses.size} 条，并还原隐藏状态。不改变学期设置和其他学期。")
                }
                history.entries.forEachIndexed { index, record ->
                    HorizontalDivider(color = Hairline, thickness = 0.5.dp)
                    val stamp = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                        .format(java.util.Date(record.at))
                    Text(stamp + " · " + record.mode + if (index == 0) " · 最近" else "",
                        color = InkDark, fontSize = 15.sp)
                    Text("${record.before.courses.size} 条 → ${record.afterCount} 条", color = InkGray, fontSize = 14.sp)
                }
                if (enabled) Text("每次撤销最近一次导入，最多可连续撤销 3 次。", fontSize = 13.sp)
            }
        },
        dismissButton = { CdsDialogButton("返回", cancel, enabled = !saving) },
        confirmButton = {
            if (latest != null && enabled) CdsDialogButton("确认撤销", { undo(latest) },
                variant = CdsButtonVariant.Primary, enabled = !saving, loading = saving)
        },
    )
}

private fun CustomCourse.describe(): String {
    val day = "一二三四五六日"[dayOfWeek - 1]
    val parity = when { oddOnly -> "（单）"; evenOnly -> "（双）"; else -> "" }
    return listOf("周$day 第$startPeriod–${endPeriod}节", "$startWeek–${endWeek}周$parity",
        teacher, place).filter { it.isNotBlank() }.joinToString(" · ")
}

private fun CustomCourse.metadata() = listOf(teacher, place).filter { it.isNotBlank() }
    .joinToString(" · ").ifBlank { "未填写" }

@Composable
private fun PreviewCourses(
    batch: ImportBatch,
    weekends: Boolean,
    saving: Boolean,
    cancel: () -> Unit,
    confirm: (ImportPreview, Boolean) -> Unit,
) {
    var mode by remember(batch) { mutableStateOf(ImportMode.SMART) }
    var restore by remember(batch, mode) { mutableStateOf(false) }
    val plan = batch.plan(mode, restore)
    var include by remember(plan) { mutableStateOf(false) }
    var page by remember(plan) { mutableIntStateOf(0) }
    var confirming by remember(plan) { mutableStateOf(false) }
    val chosen = plan.selected(include)
    val total = chosen.size
    val replace = mode == ImportMode.REPLACE
    val changed = chosen.count { c -> plan.oldById[c.id]?.let { it != c } == true }
    val restored = chosen.count { it.id in plan.original.hidden }
    val count = plan.original.courses.size
    val summary = if (replace) "覆盖当前学期 · $count → $total 条"
        else "新增 ${chosen.count { it.id !in plan.oldById }} · 更新 $changed · 恢复 $restored"
    val canSave = plan.canSave(include)
    if (confirming) {
        AppAlertDialog(
            onDismissRequest = { confirming = false }, dismissEnabled = !saving,
            title = { Text(if (replace) "确认覆盖当前学期？" else "确认修改已有课程？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(plan.term, color = InkDark)
                    Text(summary, color = if (replace) DangerFg else InkDark, fontWeight = FontWeight.SemiBold)
                    if (replace) Text("未选入的课程会移除，导入的课程将全部显示。仅替换本学期课程和隐藏状态，作息及其他学期不变。")
                    if (include) Text("包含 ${plan.conflicts.size} 条时间冲突的排课。")
                    Text("保存前自动备份。可在「导入记录与撤销」恢复。")
                }
            },
            dismissButton = { CdsDialogButton("返回", { confirming = false }, enabled = !saving) },
            confirmButton = { CdsDialogButton(if (replace) "确认覆盖" else "确认保存", { confirm(plan, include) },
                variant = CdsButtonVariant.Primary, enabled = !saving && canSave, loading = saving) },
        )
        return
    }

    val display = remember(plan) {
        fun describe(c: CustomCourse, conflict: Boolean): Pair<String, String> {
            val old = plan.oldById[c.id]
            val title = when {
                conflict -> "冲突 · "
                replace -> ""
                c.id in plan.original.hidden -> "恢复 · "
                old != null -> "更新 · "
                else -> ""
            }
            val before = if (old != null && old != c) "\n原：${old.metadata()} → 新：${c.metadata()}" else ""
            return title + c.name to c.describe() + before
        }
        plan.conflicts.map { describe(it, true) } + plan.accepted.map { describe(it, false) } +
            plan.problems.map { "不可导入" to it }
    }
    val limit = 8
    val pages = (display.size + limit - 1) / limit
    AppAlertDialog(
        onDismissRequest = { if (!saving) cancel() }, dismissEnabled = !saving,
        title = { Text("导入预览") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(plan.term, color = InkDark, fontWeight = FontWeight.SemiBold)
                CdsSegmented(ImportMode.entries.map { it.label }, mode.ordinal, { if (!saving) mode = ImportMode.entries[it] })
                Text(summary, color = if (replace) DangerFg else BrandGreen, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("冲突 ${plan.conflicts.size} · 重复 ${plan.duplicates} · 无效 ${plan.problems.size}", fontSize = 14.sp)
                Text(when (mode) {
                    ImportMode.SMART -> "仅在课名、星期、节次、周次及单双周唯一匹配时更新老师和教室。空值不覆盖。"
                    ImportMode.APPEND -> "只追加新课，不修改原课程。重复项自动跳过。"
                    ImportMode.REPLACE -> "用导入内容替换本学期排课，其他学期不变。保存前自动备份。"
                }, fontSize = 13.sp, lineHeight = 18.sp)
                if (plan.hiddenMatches.isNotEmpty()) {
                    SettingsSwitchItem("恢复隐藏课程", CdsIcons.Visibility,
                        "匹配 ${plan.hiddenMatches.size} 条：" + plan.hiddenMatches.take(3).joinToString("、") { it.name },
                        restore, { restore = it }, enabled = !saving)
                }
                if (plan.conflicts.isNotEmpty()) {
                    SettingsSwitchItem("同时导入冲突课程", CdsIcons.CalendarMonth, "按校历和临时调课检查，默认跳过", include,
                        { include = it }, enabled = !saving)
                }
                if (!weekends && chosen.any { it.dayOfWeek >= 6 }) {
                    Text("含周末课程，可在「课程表设置」开启「显示周末」。", fontSize = 14.sp)
                }
                when {
                    total > 300 -> Text("单次导入最多保存 300 条排课，本次未写入。", color = DangerFg)
                    replace && plan.problems.isNotEmpty() -> Text("含无效排课，已禁止覆盖。请修正后重试。", color = DangerFg)
                    replace && plan.conflicts.isNotEmpty() && !include -> Text("请先处理排课冲突，或明确选择保留，才能覆盖。", color = DangerFg)
                    replace && !canSave -> Text("没有可替换的课程或与当前课表一致。")
                    total == 0 && plan.conflicts.isEmpty() && plan.hiddenMatches.isEmpty() -> Text("没有可新增的课程。", color = InkDark)
                }
                if (pages > 1) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        LifeTextButton(onClick = { if (page > 0) page-- }, enabled = page > 0) { Text("上一页") }
                        Text("${page + 1} / $pages", fontSize = 13.sp)
                        LifeTextButton(onClick = { if (page + 1 < pages) page++ }, enabled = page + 1 < pages) { Text("下一页") }
                    }
                }
                display.drop(page * limit).take(limit).forEachIndexed { i, (title, desc) ->
                    val index = page * limit + i
                    val notice = index < plan.conflicts.size || index >= plan.conflicts.size + plan.accepted.size
                    HorizontalDivider(color = Hairline, thickness = 0.5.dp)
                    Column {
                        Text(title, color = if (notice) DangerFg else InkDark, fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold)
                        Text(desc, color = InkGray, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                }
            }
        },
        dismissButton = { CdsDialogButton(if (!canSave) "返回" else "取消", cancel, enabled = !saving) },
        confirmButton = {
            if (canSave) {
                val verify = replace || changed > 0 || restored > 0
                CdsDialogButton(if (verify) "下一步" else "导入 $total 条",
                    { if (verify) confirming = true else confirm(plan, include) },
                    variant = CdsButtonVariant.Primary, enabled = !saving, loading = saving)
            }
        },
    )
}
