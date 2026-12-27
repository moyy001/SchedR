package com.schedule.rachelding.ui.profile

import com.schedule.rachelding.ui.theme.cds.LifeIconAction

import com.schedule.rachelding.ui.theme.cds.LifeTextButton


import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.coursesOn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.data.model.BellRule
import com.schedule.rachelding.data.model.bellRange
import com.schedule.rachelding.data.model.DayOverride
import com.schedule.rachelding.data.model.DayPlan
import com.schedule.rachelding.data.model.clockText
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsType
import java.time.LocalDate

internal fun weekLabel(day: Int) = "周" + "一二三四五六日".getOrElse(day - 1) { '?' }

private fun arrivals(times: List<Int>) =
    "${clockText(times.first())} 查滞留 · ${clockText(times.last())} 查迟到"

@Composable
private fun TimeRow(title: String, times: List<Int>, details: String = "", extra: String? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm)) {
        Text(
            if (details.isEmpty()) title else "$title · $details",
            color = InkDark, fontSize = CdsType.body, fontWeight = FontWeight.Medium,
        )
        if (times.isNotEmpty()) {
            Text(arrivals(times), color = InkGray, fontSize = CdsType.bodySm)
        }
        if (extra != null) Text(extra, color = InkGray, fontSize = CdsType.bodySm)
    }
}

@Composable
private fun Morning(d: DayPlan) {
    if (d.run) TimeRow("早操", d.runningArrival, "${clockText(d.bells[BellRule.DRILL].last())} 集合")
    TimeRow("上午", d.morningArrival, "${clockText(d.morning)} 上课",
        "1–2 节 ${bellRange(d.bells[d.am.first])} · 3–4 节 ${bellRange(d.bells[d.am.second])}")
}

@Composable
private fun Afternoon(d: DayPlan) {
    TimeRow("下午", d.afternoonArrival, "第 5–6 节 ${bellRange(d.bells[d.season.classes])}")
}

@Composable
private fun Evening(d: DayPlan) {
    if (d.study) {
        val pair = d.bells[d.season.study]
        TimeRow("晚自习", d.studyArrival, bellRange(pair), "课间 ${bellRange(pair.slice(1..2))}")
    } else TimeRow("无晚自习", emptyList())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CampusCalendarDialog(model: MainViewModel, settings: AppSettings, date: LocalDate) {
    val current by model.state.collectAsStateWithLifecycle()
    val hasExtra = remember(settings, date, current.courseAdjustments) {
        settings.semester.extraPair && settings.coursesOn(date, current.courseAdjustments)
            .any { !it.isStudy && it.endPeriod == 8 }
    }
    val day = settings.plan(date)
    val dow = date.dayOfWeek.value
    val change = settings.campus.exceptions[date.toString()] ?: DayOverride()
    var picking by rememberSaveable(date) { mutableStateOf(false) }
    var choosingDay by remember(date) { mutableStateOf(false) }
    var editBells by rememberSaveable(date) { mutableStateOf(false) }
    if (editBells) {
        val close = { editBells = false }
        Dialog(onDismissRequest = close, properties = DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
        )) {
            SettingsTheme {
                SettingsPage("上课时间", close) { SchoolTimeSettings(settings, model, fromCalendar = date) }
            }
        }
        return
    }

    // Apply against the latest stored revision. Two quick switches must not overwrite each other.
    fun changeDay(edit: (DayOverride) -> DayOverride) {
        model.setCalendar { calendar ->
            val latest = calendar.exceptions[date.toString()] ?: DayOverride()
            calendar.withOverride(date, edit(latest))
        }
    }

    AppAlertDialog(
        onDismissRequest = model::closeCalendar,
        title = {
            Row(
                Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("学校作息", modifier = Modifier.weight(1f))
                LifeTextButton(onClick = { editBells = true }) { Text("修改时间", color = BrandGreen) }
                LifeTextButton(onClick = { model.openCalendar() }) { Text("今天") }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                Row(
                    Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    LifeIconAction(onClick = { model.openCalendar(date.minusDays(1)) }) {
                        Icon(CdsIcons.AutoMirroredArrowBack, "前一天")
                    }
                    LifeTextButton(onClick = { picking = true }) {
                        Text("$date  ${weekLabel(dow)}", color = BrandGreen, fontSize = CdsType.body)
                    }
                    LifeIconAction(onClick = { model.openCalendar(date.plusDays(1)) }) {
                        Icon(CdsIcons.AutoMirroredArrowForward, "后一天")
                    }
                }
                if (!day.inTerm) {
                    SettingsHint("不在当前学期。可到「我的 → 课程表设置 → 学期设置」切换学期或校准本周。")
                } else {
                    val preset = settings.fixedPreset
                    val type = preset?.label ?: ((if (day.runningWeek) "跑操周" else "不跑操周") + " · " + day.season.label)
                    SettingsSection("第 ${day.week} 周 · $type") {
                        if (day.rest) {
                            TimeRow("学校放假", emptyList(), "当天休息")
                        } else if (preset != null) {
                            FixedPeriods(preset)
                        } else {
                            if (day.runningWeek && !day.run) {
                                TimeRow(if (dow > 5) "周末不跑操" else "当天停操", emptyList())
                            }
                            Morning(day)
                            Afternoon(day)
                            if (hasExtra) {
                                val pair = day.bells[day.season.extra]
                                TimeRow("第 7–8 节", emptyList(), if (pair.isEmpty()) "时间待定 · 不提醒" else bellRange(pair))
                            }
                            Evening(day)
                        }
                    }
                    if (!day.rest && preset == null) {
                        Text("${clockText(day.bells[BellRule.WAKE].first())} 起床 · ${clockText(day.bells[day.season.lights].first())} 熄灯。查滞留前离宿，查迟到时到场。实际课程以课表为准。", fontSize = CdsType.bodySm, color = InkGray)
                    }
                    SettingsSection("单日调整 · 即时保存，不改变后续周次") {
                        SettingsSwitchItem(
                            "学校放假", CdsIcons.EventBusy, if (settings.campusMode) "当天不上课、不跑操、无晚自习" else "当天不上课",
                            change.dayOff, { on -> changeDay { it.copy(dayOff = on) } },
                        )
                        if (!day.rest) {
                            Box {
                                SettingsItem(
                                    "手动课表", CdsIcons.DateRange, "只换课程，不换作息",
                                    value = if (change.followDay == 0) "照常" else "按${weekLabel(day.timetableDay)}",
                                ) { choosingDay = true }
                                DropdownMenu(expanded = choosingDay, onDismissRequest = { choosingDay = false }) {
                                    for (target in 0..7) {
                                        if (target == dow) continue
                                        DropdownMenuItem(
                                            text = { Text(if (target == 0) "照常" else "按${weekLabel(target)}课表") },
                                            onClick = {
                                                choosingDay = false
                                                changeDay { it.copy(followDay = target) }
                                            },
                                        )
                                    }
                                }
                            }
                            if (day.runningWeek && dow <= 5) {
                                SettingsSwitchItem(
                                    "当天停操", CdsIcons.DirectionsWalk,
                                    "上午仍按 ${clockText(day.morning)} 上课",
                                    change.cancelRun, { on -> changeDay { it.copy(cancelRun = on) } },
                                )
                            }
                            if (settings.campusMode && settings.campus.firstYear && dow !in 5..6) {
                                SettingsSwitchItem(
                                    "取消晚自习", CdsIcons.NightsStay, "只取消这一天",
                                    change.cancelStudy, { on -> changeDay { it.copy(cancelStudy = on) } },
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (change != DayOverride()) {
                CdsDialogButton(text = "恢复当天默认", onClick = { changeDay { DayOverride() } })
            }
        },
        confirmButton = {
            CdsDialogButton(text = "完成", variant = CdsButtonVariant.Primary, onClick = model::closeCalendar)
        },
    )
    if (picking) {
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = date.toEpochDay() * 86_400_000L,
            yearRange = minOf(1900, date.year)..maxOf(2100, date.year),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                LifeTextButton(onClick = {
                    picker.selectedDateMillis?.let { model.openCalendar(LocalDate.ofEpochDay(it / 86_400_000L)) }
                    picking = false
                }, enabled = picker.selectedDateMillis != null) { Text("确定") }
            },
            dismissButton = { LifeTextButton(onClick = { picking = false }) { Text("取消") } },
        ) { DatePicker(picker) }
    }
}
