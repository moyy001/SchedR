package com.schedule.rachelding.ui.profile

import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.saveable.rememberSaveable
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.data.model.CampusConfig
import com.schedule.rachelding.ui.MainViewModel
import java.time.LocalDate
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileEditors(editor: String?, settings: AppSettings, start: LocalDate, model: MainViewModel, dismiss: () -> Unit) {
    // ── 底栏排序与显示：全屏式弹窗，拖动手感与真实底栏同源 ──
    if (editor == "bottombar") {
        val cfg by model.bottomBar.collectAsStateWithLifecycle()
        AppAlertDialog(
            onDismissRequest = dismiss,
            title = { Text("底栏排序与显示", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "长按拖动调整顺序，「我的」以外的入口可拖出底栏隐藏",
                        fontSize = CdsType.bodySm, color = InkGray,
                    )
                    Spacer(Modifier.height(CdsSpace.lg))
                    BottomBarEditor(
                        config = cfg,
                        onChange = { model.updateBottomBar(it) },
                    )
                }
            },
            confirmButton = {
                CdsDialogButton(text = "完成", variant = CdsButtonVariant.Primary, onClick = dismiss)
            },
        )
        return
    }
    if (editor == "date") {
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = start.toEpochDay() * 86_400_000L,
            yearRange = minOf(1900, start.year)..maxOf(2100, start.year),
        )
        DatePickerDialog(
            onDismissRequest = dismiss,
            confirmButton = {
                TextButton(
                    onClick = {
                        picker.selectedDateMillis?.let { model.setTermStartEpochDay(it / 86_400_000L) }
                        dismiss()
                    },
                    enabled = picker.selectedDateMillis != null,
                ) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
        ) {
            DatePicker(picker, title = { Text("选择第一周内任一天", modifier = Modifier.padding(CdsSpace.lg), color = InkDark) })
        }
    }
    if (editor == "nickname") {
        var value by rememberSaveable { mutableStateOf(settings.nickname) }
        AppAlertDialog(onDismissRequest = dismiss, title = { Text("昵称") }, text = {
            Column {
                OutlinedTextField(
                    value, { if (it.length <= 20) value = it }, singleLine = true,
                    label = { Text("首页问候语显示的名字") },
                    placeholder = { Text("留空则显示「同学」") },
                    supportingText = { Text("${value.length}/20") },
                )
                Spacer(Modifier.height(CdsSpace.sm))
                Text("只在这台设备上显示，不改动登录账号。", fontSize = CdsType.bodySm, color = InkMid)
            }
        }, confirmButton = {
            CdsDialogButton(text = "保存", variant = CdsButtonVariant.Primary, onClick = { model.setNickname(value); dismiss() })
        }, dismissButton = { CdsDialogButton(text = "取消", onClick = dismiss) })
    }
    if (editor == "weather") {
        var city by rememberSaveable { mutableStateOf(settings.weatherCity) }
        var lat by rememberSaveable { mutableStateOf(
            if (settings.weatherLat != 0.0) settings.weatherLat.toString() else ""
        ) }
        var lon by rememberSaveable { mutableStateOf(
            if (settings.weatherLon != 0.0) settings.weatherLon.toString() else ""
        ) }
        AppAlertDialog(onDismissRequest = dismiss, title = { Text("天气位置") }, text = {
            Column {
                Text(
                    "默认跟随设备定位。也可以手动填写城市和坐标，定位不可用时用这里的值。",
                    fontSize = CdsType.bodySm, color = InkMid,
                )
                Spacer(Modifier.height(CdsSpace.sm))
                OutlinedTextField(city, { city = it }, singleLine = true,
                    label = { Text("城市名（仅用于显示）") })
                Spacer(Modifier.height(CdsSpace.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                    OutlinedTextField(lat, { lat = it }, singleLine = true,
                        label = { Text("纬度") }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(lon, { lon = it }, singleLine = true,
                        label = { Text("经度") }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
            }
        }, confirmButton = {
            CdsDialogButton(
                text = "保存",
                variant = CdsButtonVariant.Primary,
                onClick = {
                    val la = lat.toDoubleOrNull()
                    val lo = lon.toDoubleOrNull()
                    if (la != null && lo != null && la in -90.0..90.0 && lo in -180.0..180.0) {
                        model.setWeatherPlace(la, lo, city)
                        dismiss()
                    } else if (lat.isBlank() && lon.isBlank()) {
                        model.clearWeatherPlace()
                        dismiss()
                    }
                },
            )
        }, dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
                CdsDialogButton(text = "跟随定位", onClick = { model.clearWeatherPlace(); dismiss() })
                CdsDialogButton(text = "取消", onClick = dismiss)
            }
        })
    }
    if (editor == "term") {
        AppAlertDialog(
            onDismissRequest = dismiss,
            title = { Text("选择学期") },
            text = {
                Column {
                    TermCalculator.selectableTerms(settings.term).forEach { term ->
                        val choose = { model.selectTerm(term); dismiss() }
                        Row(
                            Modifier.fillMaxWidth().clickable(onClick = choose).padding(vertical = CdsSpace.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = settings.term == term, onClick = choose)
                            Text(term.label, color = InkDark)
                        }
                    }
                }
            },
            confirmButton = { CdsDialogButton(text = "取消", onClick = dismiss) },
        )
    }
    if (editor == "calibrate") {
        val today = LocalDate.now()
        var value by rememberSaveable {
            mutableStateOf(settings.plan(today).takeIf { it.inTerm }?.week?.toString().orEmpty())
        }
        val week = value.toIntOrNull()?.takeIf { it in 1..30 }
        val monday = CampusConfig.monday(today)
        AppAlertDialog(
            onDismissRequest = dismiss,
            title = { Text("校准本周") },
            text = {
                OutlinedTextField(
                    value, { if (it.length <= 2 && it.all(Char::isDigit)) value = it },
                    singleLine = true, label = { Text("本周是第几周？") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = {
                        if (week == null) Text("请输入 1–30 的整数")
                        else {
                            val type = settings.fixedPreset?.label ?: if (settings.campus.runningWeek(week)) "跑操周" else "不跑操周"
                            val extend = if (week > settings.termWeeks) "，学期延长至 $week 周" else ""
                            Text("$type · 第一周周一 ${monday.minusWeeks(week - 1L)}$extend")
                        }
                    },
                )
            },
            confirmButton = {
                CdsDialogButton(
                    text = "保存", variant = CdsButtonVariant.Primary, enabled = week != null,
                    onClick = { week?.let(model::calibrate); dismiss() },
                )
            },
            dismissButton = { CdsDialogButton(text = "取消", onClick = dismiss) },
        )
    }
    if (editor == "weeks") {
        var value by rememberSaveable { mutableStateOf(settings.termWeeks.toString()) }
        var error by remember { mutableStateOf(false) }
        AppAlertDialog(onDismissRequest = dismiss, title = { Text("学期周数") }, text = {
            OutlinedTextField(value, { value = it; error = false }, singleLine = true, label = { Text("4–30 周") }, isError = error,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), supportingText = { if (error) Text("请输入 4–30 的整数") })
        }, confirmButton = { CdsDialogButton(text = "保存", variant = CdsButtonVariant.Primary, onClick = { val weeks = value.toIntOrNull(); if (weeks != null && weeks in 4..30) { model.setTermWeeks(weeks); dismiss() } else error = true }) },
            dismissButton = { CdsDialogButton(text = "取消", onClick = dismiss) })
    }
    if (editor == "theme") {
        val currentIcon by model.iconStyle.collectAsStateWithLifecycle()
        AppAlertDialog(onDismissRequest = dismiss, title = { Text("外观") }, text = {
            // CdsDialog owns the bounded vertical scroll area.
            Column {
                ThemeMode.entries.forEach { mode ->
                    Row(Modifier.fillMaxWidth().clickable { model.setThemeMode(mode); dismiss() }
                        .padding(vertical = CdsSpace.sm), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = ThemeMode.of(settings.themeMode) == mode,
                            onClick = { model.setThemeMode(mode); dismiss() })
                        Text(mode.label, fontSize = CdsType.title, color = InkDark)
                    }
                }
                Spacer(Modifier.height(CdsSpace.md))
                Text("风格", fontSize = CdsType.bodySm, color = InkDark)
                com.schedule.rachelding.ui.theme.StyleMode.entries.forEach { style ->
                    Row(Modifier.fillMaxWidth().clickable { model.setStyleMode(style); dismiss() }
                        .padding(vertical = CdsSpace.sm), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = com.schedule.rachelding.ui.theme.StyleMode.of(settings.styleMode) == style,
                            onClick = { model.setStyleMode(style); dismiss() },
                        )
                        Text(style.label, fontSize = CdsType.title, color = InkDark)
                    }
                }
                Spacer(Modifier.height(CdsSpace.md))
                Text("图标", fontSize = CdsType.bodySm, color = InkDark)
                IconStylePicker(current = currentIcon, onPick = { model.setIconStyle(it) })
                Text("点选即预览，返回桌面后生效", fontSize = CdsType.caption, color = InkGray)
            }
        }, confirmButton = { CdsDialogButton(text = "关闭", variant = CdsButtonVariant.Primary, onClick = dismiss) })
    }
    if (editor == "widget") {
        // 小组件外观：只有深浅三档（透明度功能已按需求移除）。
        // 单独一个对话框，而不是并进「外观」——两者作用对象不同
        // （一个改 App，一个改桌面卡片），混在一起容易让人以为改一处全变。
        AppAlertDialog(
            onDismissRequest = dismiss,
            title = { Text("小组件外观") },
            text = {
                Column {
                    com.schedule.rachelding.widget.WidgetDarkMode.entries.forEach { mode ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { model.setWidgetDarkMode(mode) }
                                .padding(vertical = CdsSpace.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = com.schedule.rachelding.widget
                                    .WidgetDarkMode.of(settings.widgetDarkMode) == mode,
                                onClick = { model.setWidgetDarkMode(mode) },
                            )
                            Column {
                                Text(mode.label, fontSize = CdsType.title, color = InkDark)
                                when (mode) {
                                    com.schedule.rachelding.widget.WidgetDarkMode.System ->
                                        Text("随系统夜间模式自动切换（默认）",
                                            fontSize = CdsType.caption, color = InkGray)
                                    com.schedule.rachelding.widget.WidgetDarkMode.Light ->
                                        Text("无论系统如何，始终用浅色卡片",
                                            fontSize = CdsType.caption, color = InkGray)
                                    com.schedule.rachelding.widget.WidgetDarkMode.Dark ->
                                        Text("无论系统如何，始终用深色卡片",
                                            fontSize = CdsType.caption, color = InkGray)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { CdsDialogButton(text = "完成", variant = CdsButtonVariant.Primary, onClick = dismiss) },
        )
    }
}
