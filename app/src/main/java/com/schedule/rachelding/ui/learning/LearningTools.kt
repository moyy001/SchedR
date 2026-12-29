package com.schedule.rachelding.ui.learning

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.profile.SettingsHint
import com.schedule.rachelding.ui.profile.SettingsPage
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.theme.cds.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun LearningTools(tool: String, onClose: () -> Unit) {
    key(tool) {
        if (tool == "files" || tool == "share") {
            BackHandler(onBack = onClose)
            SettingsPage(if (tool == "files") "期末资料" else "资料分享", onClose) {
                if (tool == "files") StudyMaterials() else LearningDocuments()
            }
        } else {
            QuestionBank(wrong = tool == "wrong", onClose = onClose)
        }
    }
}

private data class Practice(val items: List<LearningItem>, val index: Int = 0, val correct: Int = 0)

@Composable
private fun QuestionBank(wrong: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember { LearningToolsStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<LearningItem>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<LearningItem?>(null) }
    var deleting by remember { mutableStateOf<LearningItem?>(null) }
    var preview by remember { mutableStateOf<LearningBank.Preview?>(null) }
    var session by remember { mutableStateOf<Practice?>(null) }
    var query by remember { mutableStateOf("") }
    var section by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(0) }

    LaunchedEffect(store) {
        try {
            items = store.load()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "本地题库读取失败，原文件未覆盖。请返回后重试。"
        }
    }
    val all = items.orEmpty()
    val title = if (wrong) "错题本" else "题库刷题"
    val back: () -> Unit = {
        if (!busy) {
            when {
                draft != null -> { draft = null; error = null }
                session != null -> { session = null; error = null }
                else -> onClose()
            }
        }
    }
    BackHandler(onBack = back)

    fun save(next: List<LearningItem>, done: () -> Unit = {}) {
        if (busy || items == null) return
        busy = true
        error = null
        scope.launch {
            try {
                store.commit(all, next)
                items = next
                done()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "题库未能保存，请检查存储空间并重新打开。"
            } finally {
                busy = false
            }
        }
    }
    fun showNew() {
        query = ""
        section = 0
        page = 0
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || items == null || busy) return@rememberLauncherForActivityResult
        busy = true
        error = null
        scope.launch {
            try {
                preview = withContext(Dispatchers.IO) {
                    context.requireStudyDocument(uri)
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalArgumentException("无法打开文件。")
                    stream.use { LearningBank.preview(it, all, wrong) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = if (e is IllegalArgumentException) e.message ?: "题库格式有误。"
                    else "读取失败，请检查文件后重新选择。"
            } finally {
                busy = false
            }
        }
    }

    val editing = draft
    if (editing != null) {
        val new = all.none { it.id == editing.id }
        QuestionEditor(editing, new, busy, error, back) { item ->
            try {
                save(LearningBank.save(all, item)) {
                    draft = null
                    if (new) showNew()
                }
            } catch (e: IllegalArgumentException) {
                error = e.message
            }
        }
        return
    }
    val run = session
    if (run != null) {
        key(run.index) {
            ReviewPage(run, busy, error, back) { graded, correct ->
                save(LearningBank.save(all, graded)) {
                    session = run.copy(index = run.index + 1, correct = run.correct + if (correct) 1 else 0)
                }
            }
        }
        return
    }

    val results = remember(all, wrong, section, query) {
        val term = query.trim()
        all.filter { item ->
            (!wrong || if (section == 0) item.wrong else item.reviewed && !item.wrong) &&
                (term.isEmpty() || item.subject.contains(term, true) || item.question.contains(term, true))
        }
    }
    val last = (results.size - 1).coerceAtLeast(0) / 10
    val current = page.coerceIn(0, last)
    key(current) {
        SettingsPage(title, back) {
            if (items == null) {
                SettingsHint(error ?: "正在打开本地题库…", error = error != null)
                return@SettingsPage
            }
            CdsCard(Modifier.fillMaxWidth()) {
                if (wrong) {
                    CdsSegmented(listOf("待复习 · ${all.count { it.wrong }}",
                        "已掌握 · ${all.count { it.reviewed && !it.wrong }}"), section, {
                        section = it
                        page = 0
                    })
                    Spacer(Modifier.height(12.dp))
                }
                CdsField(query, { query = it; page = 0 }, "搜索科目或题目", Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                CdsButton(if (wrong) "开始复习 · ${results.size} 题" else "随机自测 · ${results.size} 题", {
                    error = null
                    session = Practice(results.shuffled())
                }, Modifier.fillMaxWidth(), enabled = !busy && results.isNotEmpty())
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CdsButton(if (wrong) "添加错题" else "新建题目", {
                        error = null
                        draft = LearningItem("", "", wrong = wrong, reviewed = wrong)
                    }, Modifier.weight(1f), enabled = !busy, variant = CdsButtonVariant.Secondary, icon = CdsIcons.Add)
                    CdsButton("导入题库", {
                        try {
                            pick.launch(arrayOf("*/*"))
                        } catch (_: Exception) {
                            error = "无法打开系统文件选择器。"
                        }
                    }, Modifier.weight(1f), enabled = !busy, variant = CdsButtonVariant.Secondary, icon = CdsIcons.FileOpen)
                }
                Spacer(Modifier.height(12.dp))
                Text("XLSX、UTF-8 CSV 或制表符 TXT，限 2 MB。依次填写题目、答案、科目、解析，后两列可省略。仅追加，不覆盖同科同题。",
                    color = InkMid, fontSize = 13.sp, lineHeight = 20.sp)
            }
            error?.let { SettingsHint(it, error = true) }
            if (busy) SettingsHint("处理中…")
            if (results.isEmpty()) SettingsHint(when {
                query.isNotBlank() -> "没有匹配的题目，试试其他关键词。"
                !wrong -> "新建或导入题目即可自测，答错的题会进入错题本。"
                section == 0 -> "暂无待复习题目。可直接添加，也可从题库刷题中收集错题。"
                else -> "复习答对或标记掌握的错题会放在这里。"
            })
            results.drop(current * 10).take(10).forEach { item ->
                key(item.id) {
                    QuestionCard(item, !busy,
                        edit = { error = null; draft = item },
                        mark = { save(LearningBank.save(all, item.mark(!item.wrong))) },
                        remove = { deleting = item })
                }
            }
            if (last > 0) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LifeTextButton(onClick = { page = current - 1 }, enabled = !busy && current > 0) { Text("上一页") }
                Text("${current + 1} / ${last + 1}", Modifier.padding(top = 12.dp), color = InkMid)
                LifeTextButton(onClick = { page = current + 1 }, enabled = !busy && current < last) { Text("下一页") }
            }
        }
    }
    preview?.let { p ->
        val close: () -> Unit = { if (!busy) preview = null }
        AppAlertDialog(onDismissRequest = close, dismissEnabled = !busy, title = { Text("确认导入 · $title") },
            text = {
                Text(buildString {
                    append("新增 ${p.added.size} 题，跳过重复 ${p.skipped} 题。")
                    if (wrong) append("新增题目也会加入题库。")
                    p.added.take(3).forEach { append("\n\n${it.question.take(45)} → ${it.answer.take(24)}") }
                    error?.let { append("\n$it") }
                })
            },
            confirmButton = {
                CdsDialogButton("导入", { save(p.added + all) { preview = null; showNew() } },
                    enabled = !busy && p.added.isNotEmpty(), variant = CdsButtonVariant.Primary)
            },
            dismissButton = { CdsDialogButton("取消", close, enabled = !busy) })
    }
    deleting?.let { item ->
        val close: () -> Unit = { if (!busy) deleting = null }
        AppAlertDialog(onDismissRequest = close, dismissEnabled = !busy, title = { Text("删除这道题？") },
            text = { Text(error ?: "将从题库和错题本一并删除题目及练习记录。仅移出待复习时，请选择「已掌握」。") },
            confirmButton = {
                CdsDialogButton("删除", { save(all.filterNot { it.id == item.id }) { deleting = null } }, enabled = !busy)
            },
            dismissButton = { CdsDialogButton("取消", close, enabled = !busy) })
    }
}

@Composable
private fun QuestionCard(
    item: LearningItem, enabled: Boolean, edit: () -> Unit, mark: () -> Unit, remove: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    CdsCard(Modifier.fillMaxWidth()) {
        Text("${item.subject.ifBlank { "未分类" }}  ·  练习 ${item.attempts} 次  ·  错 ${item.misses} 次",
            color = InkMid, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Text(item.question, color = InkDark, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium)
        if (expanded) {
            Answer(item)
            if (item.lastMistake.isNotBlank()) Text("上次错答：${item.lastMistake}", color = InkMid)
            Row {
                LifeTextButton(onClick = edit, enabled = enabled) { Text("编辑") }
                LifeTextButton(onClick = remove, enabled = enabled) { Text("删除") }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            LifeTextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起" else "答案与编辑") }
            LifeTextButton(onClick = mark, enabled = enabled) { Text(if (item.wrong) "已掌握" else "加入错题") }
        }
    }
}

@Composable
private fun Answer(item: LearningItem) {
    Spacer(Modifier.height(10.dp))
    Text("参考答案：${item.answer}", color = InkDark, fontSize = 16.sp, lineHeight = 23.sp)
    if (item.explanation.isNotBlank()) Text("解析：${item.explanation}", color = InkMid, lineHeight = 22.sp)
}

@Composable
private fun QuestionEditor(
    item: LearningItem, new: Boolean, busy: Boolean, error: String?, back: () -> Unit, save: (LearningItem) -> Unit,
) {
    var draft by remember(item.id) { mutableStateOf(item) }
    SettingsPage(if (new) "添加题目" else "编辑题目", back) {
        CdsCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CdsField(draft.subject, { draft = draft.copy(subject = it) }, "科目（选填）", Modifier.fillMaxWidth())
                CdsField(draft.question, { draft = draft.copy(question = it) }, "题目", Modifier.fillMaxWidth(),
                    singleLine = false, minLines = 2, maxLines = 8)
                CdsField(draft.answer, { draft = draft.copy(answer = it) }, "参考答案", Modifier.fillMaxWidth(),
                    singleLine = false, maxLines = 6)
                CdsField(draft.explanation, { draft = draft.copy(explanation = it) }, "解析（选填）", Modifier.fillMaxWidth(),
                    singleLine = false, maxLines = 8)
            }
        }
        error?.let { SettingsHint(it, error = true) }
        CdsButton("保存到本机", { save(draft) }, Modifier.fillMaxWidth(), loading = busy,
            enabled = !busy && draft.question.isNotBlank() && draft.answer.isNotBlank())
    }
}

@Composable
private fun ReviewPage(
    run: Practice, busy: Boolean, error: String?, back: () -> Unit, record: (LearningItem, Boolean) -> Unit,
) {
    var response by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf(false) }
    val item = run.items.getOrNull(run.index)
    SettingsPage(if (item == null) "练习结果" else "自测  ${run.index + 1} / ${run.items.size}", back) {
        if (item == null) {
            CdsCard(Modifier.fillMaxWidth()) {
                Text("答对 ${run.correct} 题，答错 ${run.items.size - run.correct} 题", color = InkDark,
                    fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text("练习记录已保存，答错的题可在错题本继续复习。", color = InkMid)
            }
            CdsButton("返回列表", back, Modifier.fillMaxWidth())
            return@SettingsPage
        }
        CdsCard(Modifier.fillMaxWidth()) {
            if (item.subject.isNotBlank()) Text(item.subject, color = InkMid)
            Text(item.question, color = InkDark, fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(14.dp))
            CdsField(response, { response = it.take(1000) }, "你的答案", Modifier.fillMaxWidth(),
                enabled = !revealed, singleLine = false, minLines = 2, maxLines = 8)
            if (revealed) Answer(item)
        }
        error?.let { SettingsHint(it, error = true) }
        if (!revealed) {
            CdsButton(if (response.isBlank()) "不会，查看答案" else "核对答案",
                { revealed = true }, Modifier.fillMaxWidth())
        } else {
            SettingsHint(when {
                response.isBlank() -> "本题未作答。选择结果后保存并继续。"
                item.matches(response) -> "与参考答案一致。确认结果后保存并继续。"
                else -> "与参考答案文字不同，主观题请按实际情况判断。"
            })
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CdsButton("答错了", { record(item.grade(response, false), false) }, Modifier.weight(1f),
                    enabled = !busy, variant = CdsButtonVariant.Secondary)
                CdsButton("答对了", { record(item.grade(response, true), true) }, Modifier.weight(1f), enabled = !busy)
            }
        }
    }
}
