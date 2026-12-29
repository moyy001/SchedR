package com.schedule.rachelding.ui.schedule

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.courseimport.CourseTransfer
import com.schedule.rachelding.data.courseimport.ImportBatch
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.CourseAdjustment
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.profile.DangerFg
import com.schedule.rachelding.ui.profile.SettingsSwitchItem
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.theme.cds.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class ExchangePage { PASTE, EXPORT }
private enum class Output(val label: String, val action: String, val hint: String) {
    CODE("口令", "复制口令", "对方可在 SchedR 预览并导入本学期的常规排课和教室，不含临时调停课。"),
    CSV("CSV", "保存 CSV", "保存常规排课和教室为 UTF-8 明细表，不含临时调停课。可从「从 Excel 导入」读回。"),
    ICS("ICS", "保存 ICS", "按本机时区导出实际上课日程，计入校历、调课和停课，不含自动晚自习。"),
}

@Composable
internal fun CourseExchange(
    page: ExchangePage?, settings: AppSettings, rules: () -> List<CourseAdjustment>,
    close: () -> Unit, preview: (ImportBatch) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember(page) { mutableStateOf<String?>(null) }
    // Keep only options across system picker recreation, never the calendar itself.
    var teacher by rememberSaveable { mutableStateOf(false) }
    var source by rememberSaveable { mutableIntStateOf(0) }
    var prepared by remember { mutableStateOf<ByteArray?>(null) }
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    fun work(error: String, task: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                task()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = if (e is IllegalArgumentException) e.message ?: error else error
                if (page == null) toast(reason) else message = reason
            } finally {
                busy = false
            }
        }
    }

    fun save(uri: Uri?, format: Output) {
        val data = prepared
        val teachers = teacher
        prepared = null
        if (uri == null) return
        work("无法写入，请重新选择保存位置。") {
            val changes = rules()
            withContext(Dispatchers.IO) {
                require(uri.scheme == "content") { "请使用系统文件选择器保存。" }
                require(source == listOf(settings.term, settings.semester, settings.campus,
                    settings.periodPreset, changes).hashCode()) { "课表已变化，请重新导出。" }
                val bytes = data ?: if (format == Output.CSV) CourseTransfer.csv(settings, teachers)
                    else CourseTransfer.ics(settings, changes, teachers)
                val stream = context.contentResolver.openOutputStream(uri, "wt") ?: error("open")
                stream.use { it.write(bytes) }
            }
            toast("已保存 ${format.label} 文件")
            close()
        }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { save(it, Output.CSV) }
    val ics = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { save(it, Output.ICS) }
    when (page) {
        null -> Unit
        ExchangePage.PASTE -> {
            var input by remember { mutableStateOf("") }
            fun edit(value: String) {
                if (value.length > CourseTransfer.MAX_CODE) {
                    input = ""
                    message = CourseTransfer.TOO_LONG
                } else {
                    input = value
                    message = null
                }
            }
            AppAlertDialog(
                onDismissRequest = close, dismissEnabled = !busy,
                title = { Text("粘贴分享口令") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("在本机解析 SchedR 口令，先预览，再决定是否导入到 ${settings.term.label}。")
                        CdsField(input, ::edit, "SchedR:1:…", Modifier.fillMaxWidth(), enabled = !busy,
                            singleLine = false, minLines = 2, maxLines = 4)
                        LifeTextButton(onClick = {
                            val value = runCatching {
                                context.getSystemService(ClipboardManager::class.java)?.primaryClip
                                    ?.getItemAt(0)?.text?.toString()
                            }.getOrNull()
                            if (value.isNullOrBlank()) message = "未读取到文字，请长按输入框粘贴。"
                            else edit(value)
                        }, enabled = !busy) { Text("从剪贴板粘贴") }
                        message?.let { Text(it, color = DangerFg, fontSize = 14.sp) }
                    }
                },
                dismissButton = { CdsDialogButton("取消", close, enabled = !busy) },
                confirmButton = {
                    CdsDialogButton("预览", {
                        work("无法解析口令，请重新复制。") {
                            val changes = rules()
                            val batch = withContext(Dispatchers.Default) { CourseTransfer.preview(input, settings, changes) }
                            close()
                            preview(batch)
                        }
                    }, enabled = !busy && input.isNotBlank(), loading = busy, variant = CdsButtonVariant.Primary)
                },
            )
        }
        ExchangePage.EXPORT -> ExportDialog(settings, busy, message, close) { format, teachers ->
            work(if (format == Output.CODE) "复制失败，请重试。" else "无法导出，请检查系统文件选择器。") {
                if (format == Output.CODE) {
                    val text = withContext(Dispatchers.Default) { CourseTransfer.code(settings, teachers) }
                    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: error("clipboard")
                    clipboard.setPrimaryClip(ClipData.newPlainText("SchedR 课表口令", text))
                    toast("已复制本学期课表口令")
                    close()
                } else {
                    val changes = rules()
                    prepared = withContext(Dispatchers.Default) {
                        if (format == Output.CSV) CourseTransfer.csv(settings, teachers)
                        else CourseTransfer.ics(settings, changes, teachers)
                    }
                    teacher = teachers
                    source = listOf(settings.term, settings.semester, settings.campus, settings.periodPreset, changes).hashCode()
                    val name = "SchedR-${settings.term.xnm}-${settings.term.term}"
                    if (format == Output.CSV) csv.launch("$name.csv") else ics.launch("$name.ics")
                }
            }
        }
    }
}

@Composable
private fun ExportDialog(
    settings: AppSettings, busy: Boolean, message: String?, close: () -> Unit,
    send: (Output, Boolean) -> Unit,
) {
    val rows = remember(settings.semester, settings.maxPeriod) { CourseTransfer.visible(settings) }
    val count = remember(rows) { rows.distinctBy { it.name.trim() }.size }
    var format by remember { mutableStateOf(Output.CODE) }
    var teachers by remember { mutableStateOf(false) }
    val limit = when {
        rows.size > CourseTransfer.MAX_FILE_ROWS -> CourseTransfer.FILE_LIMIT
        format == Output.CODE && rows.size > CourseTransfer.MAX_CODE_ROWS -> CourseTransfer.CODE_LIMIT
        else -> null
    }
    AppAlertDialog(
        onDismissRequest = close, dismissEnabled = !busy,
        title = { Text("分享与导出") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(settings.term.label, color = InkDark, fontWeight = FontWeight.SemiBold)
                if (rows.isEmpty()) {
                    Text("本学期没有可分享的排课。隐藏课程和笔记不会导出。")
                } else {
                    Text("整学期 · 共 $count 门课程，${rows.size} 条排课",
                        color = BrandGreen, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("包含各周和周末排课，不受当前显示范围影响。", fontSize = 14.sp, lineHeight = 20.sp)
                    CdsSegmented(Output.entries.map { it.label }, format.ordinal, { if (!busy) format = Output.entries[it] })
                    Text(format.hint, fontSize = 14.sp, lineHeight = 20.sp)
                    HorizontalDivider(color = Hairline, thickness = 0.5.dp)
                    SettingsSwitchItem("包含教师姓名", CdsIcons.Person, "始终排除隐藏课程和笔记",
                        teachers, { teachers = it }, enabled = !busy)
                }
                (limit ?: message)?.let { Text(it, color = DangerFg, fontSize = 14.sp) }
            }
        },
        dismissButton = { CdsDialogButton("取消", close, enabled = !busy) },
        confirmButton = {
            if (rows.isNotEmpty()) CdsDialogButton(format.action, { send(format, teachers) },
                enabled = !busy && limit == null, loading = busy, variant = CdsButtonVariant.Primary)
        },
    )
}
