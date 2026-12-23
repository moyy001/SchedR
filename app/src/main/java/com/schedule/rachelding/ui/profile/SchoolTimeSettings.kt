package com.schedule.rachelding.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.*
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.cds.*
import java.time.LocalDate

@Composable
internal fun SchoolTimeSettings(s: AppSettings, model: MainViewModel, fromCalendar: LocalDate? = null) {
    var picker by rememberSaveable { mutableStateOf(false) }
    val preset = s.fixedPreset
    SettingsSection {
        SettingsItem("作息方案", CdsIcons.Schedule,
            preset?.note ?: if (s.semester.extraPair) "6 节连堂 + 选排 7–8 节 · 时间可编辑" else "6 节连堂 · 单双周与冬夏季 · 时间可编辑",
            value = s.presetName) { picker = true }
    }
    if (picker) PeriodPresetDialog(s, { picker = false }) {
        model.setPeriodPreset(it)
        picker = false
    }
    if (preset != null) {
        SettingsSection(preset.label + " · 固定作息") {
            FixedPeriods(preset)
        }
        SettingsHint("内置方案不能逐节修改。切回本校后恢复原来的作息设置，超出范围的课程仍保留在课程管理中。")
        return
    }
    val config = s.campus
    val today = fromCalendar ?: LocalDate.now()
    var running by rememberSaveable { mutableStateOf(config.runningWeek(s.todayWeek(today))) }
    var summer by rememberSaveable { mutableStateOf(SeasonBells.on(today) == SeasonBells.SUMMER) }
    var edit by rememberSaveable { mutableStateOf<BellRule?>(null) }
    var reset by rememberSaveable { mutableStateOf(false) }
    val normalLabel = if (config.oddWeeksRun) "双周 · 不跑操" else "单周 · 不跑操"
    val runLabel = if (config.oddWeeksRun) "单周 · 跑操" else "双周 · 跑操"
    val am = if (running) MorningBells.RUNNING else MorningBells.REGULAR
    val pm = if (summer) SeasonBells.SUMMER else SeasonBells.WINTER

    SettingsSection("上午 · 选择要修改的周次") {
        TimeTabs(normalLabel, runLabel, running) { running = it }
        if (running) TimeSetting(BellRule.DRILL, config) { edit = it }
        for (rule in am.rows) TimeSetting(rule, config) { edit = it }
    }
    SettingsSection("下午和晚间 · 单双周通用") {
        TimeTabs("冬季 · 10–4 月", "夏季 · 5–9 月", summer) { summer = it }
        for (rule in pm.rows) if (!rule.optional || s.semester.extraPair) TimeSetting(rule, config) { edit = it }
    }
    SettingsSection("通用") {
        TimeSetting(BellRule.WAKE, config) { edit = it }
        WakeSwitch(s, model)
        SettingsSwitchItem("大一晚自习", CdsIcons.NightsStay,
            "周日至周四各一场，周五、周六没有。升大二后关闭。",
            config.firstYear, { enabled -> model.setCalendar { it.copy(firstYear = enabled) } }, divider = true)
        if (fromCalendar == null) SettingsItem("学校作息", CdsIcons.CalendarMonth, "查看某一天，或设置放假、调课、停操", divider = true) {
            model.openCalendar()
        }
        SettingsItem("恢复默认时间", CdsIcons.Restore, "只重置作息，不改变课程和单日调整") { reset = true }
    }
    SettingsHint("点一行即可修改。两小节连上一门课，录入一次就行。查滞留前离宿，查迟到时到场。夏季检查时间为推算值，可按通知修改。")
    edit?.let { rule ->
        val label = when {
            rule == BellRule.WAKE -> "每天"
            rule == BellRule.DRILL -> "周一至周五"
            rule in am.rows -> if (running) runLabel else normalLabel
            else -> pm.label
        }
        key(rule) {
            EditTimesDialog(label, rule, config.bells,
                onDismiss = { edit = null },
                onSave = { values ->
                    model.setCalendar { it.withTimes(rule, values) }
                    edit = null
                },
            )
        }
    }
    if (reset) AppAlertDialog(
        onDismissRequest = { reset = false },
        title = { Text("恢复默认时间？") },
        text = { Text("单双周、冬夏季、检查和作息时间都会恢复为默认值。已录课程、年级和单日调整不会改变。") },
        dismissButton = { CdsDialogButton(text = "取消", onClick = { reset = false }) },
        confirmButton = {
            CdsDialogButton(text = "恢复默认", variant = CdsButtonVariant.Primary, onClick = {
                model.setCalendar { it.resetTimes() }
                reset = false
            })
        },
    )
}

@Composable
private fun TimeTabs(first: String, second: String, selected: Boolean, select: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(CdsSpace.sm).selectableGroup()
        .clip(RoundedCornerShape(CdsRadius.lg)).background(BrandGreen.copy(alpha = .08f))) {
        listOf(first, second).forEachIndexed { index, label ->
            val active = selected == (index == 1)
            Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(CdsRadius.lg))
                .background(if (active) BrandGreen else Color.Transparent)
                .selectable(active, role = Role.Tab, onClick = { select(index == 1) })
                .padding(vertical = CdsSpace.sm), contentAlignment = Alignment.Center) {
                Text(label, color = if (active) Color.White else InkDark,
                    fontSize = CdsType.bodySm, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun TimeSetting(rule: BellRule, config: CampusConfig, onEdit: (BellRule) -> Unit) {
    val v = config.bells[rule]
    val summary = when {
        v.isEmpty() -> "时间待定 · 填好时间后才会提醒"
        rule.pair -> "${bellRange(v.take(2))}　${bellRange(v.takeLast(2))}"
        v.size == 1 -> clockText(v.first())
        else -> "${clockText(v[0])} 查滞留 · ${clockText(v[1])} 查迟到"
    }
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "修改时间") { onEdit(rule) }
        .heightIn(min = 60.dp).padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                Text(rule.title, color = InkDark, fontSize = CdsType.title, fontWeight = FontWeight.Medium)
                if (v.size == 3) {
                    Text("${clockText(v.last())} ${rule.fields.last()}", color = InkMid, fontSize = CdsType.caption)
                }
            }
            Text(summary, color = InkMid, fontSize = CdsType.bodySm)
        }
        if (v != rule.defaults) Text("已修改", color = BrandGreen, fontSize = CdsType.caption)
        else if (rule == BellRule.WAKE) Text("学校默认", color = InkMid, fontSize = CdsType.caption)
        Icon(CdsIcons.Edit, contentDescription = null, tint = BrandGreen, modifier = Modifier.size(19.dp))
    }
    if (rule !in listOf(BellRule.NORMAL_34, BellRule.RUN_34, BellRule.WINTER_OUT, BellRule.SUMMER_OUT)) {
        SettingsDivider()
    }
}

@Composable
internal fun EditTimesDialog(
    label: String,
    rule: BellRule,
    bells: SchoolBells,
    onDismiss: () -> Unit,
    onSave: (List<Int>) -> Unit,
) {
    fun fields(v: List<Int>) = ArrayList(rule.fields.indices.map { i -> v.getOrNull(i)?.let(::clockText).orEmpty() })
    var inputs by rememberSaveable { mutableStateOf(fields(bells[rule])) }
    val values = inputs.mapNotNull(::parseBell)
    val pending = rule.optional && inputs.all { it.isBlank() }
    val error = if (!pending && values.size != inputs.size) "请填全时间，格式为 08:00 或 0800"
        else bells.error(rule, values)
    fun shift(minutes: Int) {
        inputs = ArrayList(values.map { clockText(it + minutes) })
    }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(rule.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                Text("$label · 24 小时制，可直接输入 4 位数字", color = InkGray)
                if (rule.pair) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(enabled = values.size == inputs.size && values.all { it >= 5 },
                            onClick = { shift(-5) }) { Text("整组提前 5 分") }
                        TextButton(enabled = values.size == inputs.size && values.all { it < 1435 },
                            onClick = { shift(5) }) { Text("整组推迟 5 分") }
                    }
                }
                rule.fields.forEachIndexed { i, field ->
                    TimeField(field, inputs[i], i == inputs.lastIndex) { text ->
                        inputs = ArrayList(inputs).apply { set(i, text) }
                    }
                }
                when {
                    pending -> Text("时间待定，不参与倒计时和课程提醒。", color = InkGray)
                    error != null -> Text(error, color = CdsRole.danger)
                    rule.pair -> Text("两节课之间休息 ${values[2] - values[1]} 分钟", color = InkGray)
                    rule.fields.size == 3 -> Text("查滞留前离宿，查迟到时到场。检查时间不会随上课时间移动。", color = InkGray)
                }
                TextButton(onClick = { inputs = fields(rule.defaults) }) {
                    Text(if (rule.optional) "清空时间，改为待定" else "填回这组默认时间")
                }
            }
        },
        dismissButton = { CdsDialogButton(text = "取消", onClick = onDismiss) },
        confirmButton = {
            CdsDialogButton(text = "保存", variant = CdsButtonVariant.Primary, enabled = error == null,
                onClick = { onSave(values) })
        },
    )
}

@Composable
private fun TimeField(label: String, value: String, last: Boolean, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val minutes = parseBell(value)
    var input by remember { mutableStateOf(TextFieldValue(value)) }
    LaunchedEffect(value) {
        if (input.text != value) input = TextFieldValue(value, TextRange(value.length))
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), fontSize = CdsType.body, color = InkDark)
        IconButton(enabled = minutes != null && minutes > 0, onClick = {
            if (minutes != null) change(clockText(minutes - 1))
        }, modifier = Modifier.semantics { contentDescription = "${label}提前一分钟" }) { Text("−", fontSize = CdsType.titleLg) }
        OutlinedTextField(
            value = input,
            onValueChange = { next ->
                if (next.text.length <= 5 && next.text.all { it in '0'..'9' || it == ':' || it == '：' }) {
                    input = next
                    if (next.text != value) change(next.text)
                }
            },
            modifier = Modifier.width(94.dp).semantics { contentDescription = label }.onFocusChanged {
                if (it.isFocused) input = input.copy(selection = TextRange(0, input.text.length))
            },
            textStyle = LocalTextStyle.current.copy(fontSize = CdsType.body, textAlign = TextAlign.Center),
            isError = minutes == null && value.isNotBlank(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = if (last) ImeAction.Done else ImeAction.Next),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() },
                onNext = { focus.moveFocus(FocusDirection.Down) }),
        )
        IconButton(enabled = minutes != null && minutes < 1439, onClick = {
            if (minutes != null) change(clockText(minutes + 1))
        }, modifier = Modifier.semantics { contentDescription = "${label}推迟一分钟" }) { Text("＋", fontSize = CdsType.titleLg) }
    }
}

@Composable
internal fun PeriodPresetDialog(
    settings: AppSettings,
    onDismiss: () -> Unit,
    onPick: (PeriodPreset?) -> Unit,
) {
    val current = settings.fixedPreset
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("作息方案") },
        text = {
            // CdsDialog owns the bounded vertical scroll area.
            Column {
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(null) }.padding(vertical = CdsSpace.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = current == null, onClick = { onPick(null) })
                    Column(Modifier.weight(1f)) {
                        Text("校园通用作息", fontSize = CdsType.title, color = InkDark)
                        Text(if (settings.semester.extraPair) "默认 · 6 节连堂 + 选排 7–8 节 · 可编辑" else "默认 · 6 节连堂 · 单双周、冬夏季可编辑", fontSize = CdsType.bodySm, color = InkMid)
                    }
                }
                PeriodPreset.entries.forEach { preset ->
                    val times = preset.times()
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(preset) }.padding(vertical = CdsSpace.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = preset == current, onClick = { onPick(preset) })
                        Column(Modifier.weight(1f)) {
                            Text(preset.label, fontSize = CdsType.title, color = InkDark)
                            Text(
                                "${preset.note} · 第 1 节 ${times.first().startText()} – 第 ${times.last().period} 节 ${times.last().endText()}",
                                fontSize = CdsType.bodySm, color = InkMid,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(CdsSpace.sm))
                Text("外校作息为固定时间。切换方案不会清空已有课程或本校设置。", fontSize = CdsType.bodySm, color = InkGray)
            }
        },
        confirmButton = { CdsDialogButton(text = "关闭", variant = CdsButtonVariant.Primary, onClick = onDismiss) },
    )
}

@Composable
internal fun FixedPeriods(preset: PeriodPreset) {
    preset.times().forEach { pt ->
        Row(Modifier.fillMaxWidth().padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("第 ${pt.period} 节", color = InkDark, fontSize = CdsType.body)
            Text("${pt.startText()} – ${pt.endText()}", color = InkMid, fontSize = CdsType.body)
        }
    }
}
