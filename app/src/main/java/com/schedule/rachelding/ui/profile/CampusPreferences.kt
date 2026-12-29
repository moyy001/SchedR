package com.schedule.rachelding.ui.profile

import android.app.NotificationManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.notify.ClassLiveUpdates
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.laundry.LaundryActivity
import com.schedule.rachelding.ui.schedule.CourseCard
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.theme.cds.*
import kotlin.math.roundToInt

@Composable
private fun SizeChoice(label: String, value: Int, onChange: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(label, color = InkMid, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        CdsSegmented(listOf("偏小", "标准", "偏大"), value + 1, { onChange(it - 1) })
    }
}

@Composable
internal fun GridPreferences(s: AppSettings, model: MainViewModel) {
    val opts = s.gridDisplay.normalized()
    val courses = remember(s.semester) {
        s.manualCourses().filterNot { it.isStudy }.distinctBy { it.name }
            .sortedByDescending { it.name.length + it.place.length }.take(3)
    }
    val narrow = s.showWeekend
    val density = LocalDensity.current
    SettingsSection {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (narrow) "七天预览" else "五天预览", Modifier.weight(1f),
                fontWeight = FontWeight.SemiBold, color = InkDark)
            LifeTextButton(onClick = { model.editGrid { GridDisplay() } }) { Text("恢复默认") }
        }
        val sample = if (courses.isEmpty()) listOf(
            CourseBlock("课程示例", "教学楼 101", "教师", "", 1, 1, 2, listOf(1), "")
        ) else courses
        val h = (114 * density.fontScale.coerceAtLeast(1f)).dp
        BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
            val w = ((maxWidth - 32.dp) / (if (narrow) 7 else 5) - 2.dp).coerceAtLeast(32.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (row in sample) {
                    CourseCard(row, h, narrow, false, true, emptyMap(),
                        Modifier.width(w).height(h), {}, display = opts, preview = true)
                }
            }
        }
    }
    SettingsSection {
        Spacer(Modifier.height(6.dp))
        SizeChoice("课程名称", opts.title) { model.editGrid { old -> old.copy(title = it) } }
        if (opts.showTeacher) SizeChoice("教师姓名", opts.teacher) { model.editGrid { old -> old.copy(teacher = it) } }
        if (opts.showRoom) SizeChoice("教室位置", opts.room) { model.editGrid { old -> old.copy(room = it) } }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text("字体粗细", color = InkMid, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            CdsSegmented(listOf("常规", "适中", "加粗"), opts.weight + 1,
                { model.editGrid { old -> old.copy(weight = it - 1) } })
        }
        Spacer(Modifier.height(6.dp))
    }
    SettingsSection {
        SettingsSwitchItem("显示教师", CdsIcons.Person, "仅影响周课表", opts.showTeacher,
            { model.editGrid { old -> old.copy(showTeacher = it) } }, divider = true)
        SettingsSwitchItem("显示教室", CdsIcons.LocationOn, "详情仍保留完整信息", opts.showRoom,
            { model.editGrid { old -> old.copy(showRoom = it) } }, divider = true)
        SettingsSwitchItem("淡显非本周课程", CdsIcons.DateRange, "仅在空格标出单双周轮空课程，不发提醒", opts.offWeek,
            { model.editGrid { old -> old.copy(offWeek = it) } })
    }
    SettingsHint("课卡空间不足时，长文字会自动缩小或换行。点击课程仍可查看完整信息。")
}

@Composable
internal fun HomePreferences(layout: HomeLayout, model: MainViewModel) {
    val names = mapOf("focus" to "当前状态", "day" to "今日课程", "apps" to "常用应用")
    val order = layout.sections
    val rowHeight = 66.dp
    val step = with(LocalDensity.current) { rowHeight.toPx() }
    SettingsSection {
        order.forEachIndexed { index, id ->
            key(id) {
                val enabled = id in layout.visible
                var offset by remember { mutableFloatStateOf(0f) }
                Row(Modifier.fillMaxWidth().height(rowHeight).zIndex(if (offset == 0f) 0f else 1f)
                    .graphicsLayer { translationY = offset }
                    .background(if (offset == 0f) CardWhite else LifeLook.segmentTrack)
                    .pointerInput(index, step) {
                        detectDragGesturesAfterLongPress(
                            onDragCancel = { offset = 0f },
                            onDragEnd = {
                                val move = (offset / step).roundToInt()
                                if (move != 0) model.editHome { it.move(id, move) }
                                offset = 0f
                            },
                            onDrag = { change, delta ->
                                change.consume()
                                offset = (offset + delta.y).coerceIn(-index * step, (order.lastIndex - index) * step)
                            })
                    }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(names.getValue(id), Modifier.weight(1f), fontSize = 16.sp, color = InkDark)
                    for (delta in listOf(-1, 1)) {
                        val canMove = index + delta in order.indices
                        IconButton(onClick = { model.editHome { it.move(id, delta) } }, enabled = canMove) {
                            Icon(CdsIcons.ExpandMore, (if (delta < 0) "上移" else "下移") + names[id],
                                Modifier.rotate(if (delta < 0) 180f else 0f),
                                tint = if (canMove) BrandGreen else InkGray.copy(alpha = .28f))
                        }
                    }
                    ui.feice.mochi.basic.MochiSwitch(enabled,
                        { checked -> model.editHome { it.show(id, checked) } },
                        enabled = !enabled || layout.visible.size > 1,
                        colors = ui.feice.mochi.basic.MochiSwitchDefaults.colors(checkedTrack = LifeLook.switchOn))
                }
            }
        }
    }
    SettingsHint("长按名称上下拖动，或点箭头排序。至少保留一项。隐藏模块不会删除数据，也不会关闭提醒。")
    SettingsSection {
        SettingsItem("恢复默认布局", CdsIcons.Refresh) { model.editHome { HomeLayout() } }
    }
}

@Composable
internal fun NotificationHub(s: AppSettings, model: MainViewModel) {
    val ctx = LocalContext.current
    SettingsSection("系统与服务") {
        SettingsItem("系统通知", CdsIcons.Notifications, "管理权限和各类通知的声音", divider = true) {
            ClassLiveUpdates.openNotificationSettings(ctx)
        }
        SettingsItem("洗烘提醒", CdsIcons.WaterDrop, "快洗完预告、实时进度与空位提醒", divider = true) {
            LaundryActivity.openReminders(ctx)
        }
        SettingsItem("快递提醒", CdsIcons.LocalShipping, "取件通知渠道，首次使用前打开系统通知") {
            val channel = "pickup_channel".takeIf {
                ctx.getSystemService(NotificationManager::class.java)?.getNotificationChannel(it) != null
            }
            ClassLiveUpdates.openNotificationSettings(ctx, channelId = channel)
        }
    }
    if (s.campusMode) SettingsSection { WakeSwitch(s, model) }
    ClassReminderSettings(model)
}
