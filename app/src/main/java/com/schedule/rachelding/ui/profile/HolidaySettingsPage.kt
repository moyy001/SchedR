package com.schedule.rachelding.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.local.HolidayRepo
import com.schedule.rachelding.data.local.HolidaySource
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.cds.*
import java.time.LocalDate
import kotlinx.coroutines.launch

/** The selected year controls this list only, never the user's academic term. */
@Composable
internal fun HolidaySettingsPage(s: AppSettings, viewModel: MainViewModel) {
    val currentYear = LocalDate.now().year
    var year by rememberSaveable(currentYear) { mutableIntStateOf(currentYear) }
    val ctx = LocalContext.current
    val calendar = remember(ctx, year) { HolidayRepo.year(ctx, year) }
    // Give every year its own collector. Never show last year's days under a new heading.
    key(year) {
        val result by calendar.state.collectAsStateWithLifecycle()
        val holidays = result.days
        val scope = rememberCoroutineScope()
        LaunchedEffect(calendar) { calendar.load() }

        SettingsSection {
            Row(Modifier.fillMaxWidth().padding(CdsSpace.sm).selectableGroup()
                .clip(RoundedCornerShape(CdsRadius.lg)).background(BrandGreen.copy(alpha = .08f))) {
                for (option in currentYear - 1..currentYear + 1) {
                    val selected = year == option
                    Box(Modifier.weight(1f).heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(CdsRadius.lg))
                        .background(if (selected) BrandGreen else Color.Transparent)
                        .selectable(selected, role = Role.Tab) { year = option },
                        contentAlignment = Alignment.Center) {
                        Text("$option 年", color = if (selected) Color.White else InkDark, fontSize = CdsType.bodySm)
                    }
                }
            }
            SettingsSwitchItem(
                title = "法定节假日标注", icon = CdsIcons.Event,
                subtitle = "元旦 / 春节 / 清明等放假日在课表标红",
                checked = s.holidayMark, onChange = viewModel::setHolidayMark, divider = true,
            )
            SettingsSwitchItem(
                title = "调休标注", icon = CdsIcons.Work,
                subtitle = "法定补班日标「班」",
                checked = s.holidayRestMark, onChange = viewModel::setHolidayRestMark, divider = true,
            )
            SettingsItem(
                "重新获取 $year 年安排", CdsIcons.Refresh,
                subtitle = when {
                    holidays.isNotEmpty() -> "${holidays.count { it.off }} 天假 · ${holidays.count { !it.off }} 天调休"
                    result.loading -> "获取中…"
                    else -> "暂无可用安排"
                },
                enabled = !result.loading,
            ) { scope.launch { calendar.load(force = true) } }
        }
        val source = when (result.source) {
            HolidaySource.BUILTIN -> "内置安排"
            HolidaySource.CACHE -> "本地缓存"
            HolidaySource.NETWORK -> "联网更新的安排"
            HolidaySource.NONE -> ""
        }
        SettingsHint(when {
            result.loading -> "正在获取 $year 年安排…"
            result.failed && holidays.isEmpty() -> "暂未获取到 $year 年安排，请确认当年安排已公布并联网重试。"
            result.failed -> "刷新失败，仍显示$source。可稍后重试。"
            result.saveFailed -> "已联网更新，但未能保存到本地。"
            result.source == HolidaySource.NETWORK -> "已联网更新，离线也能查看。"
            holidays.isEmpty() -> "正在读取 $year 年安排…"
            else -> "正在使用$source，离线也能查看。"
        })
        SettingsHint("标注不会自动改课。学校临时放假、调课或停操，请在「学校作息」中按日期设置。")
        if (holidays.isNotEmpty()) {
            SettingsSection("$year 年") {
                holidays.forEachIndexed { i, h ->
                    SettingsItem(
                        if (h.off) h.name else "调休 · ${h.name}",
                        if (h.off) CdsIcons.Event else CdsIcons.Work,
                        subtitle = h.date,
                        value = if (h.date !in s.holidayHidden) "标注中" else "已取消",
                        divider = i != holidays.lastIndex,
                    ) { viewModel.toggleHolidayHidden(h.date) }
                }
            }
            SettingsHint("点任意一行可单独取消 / 恢复它在课表上的标记；上面两个开关是整类开关。")
        }
    }
}
