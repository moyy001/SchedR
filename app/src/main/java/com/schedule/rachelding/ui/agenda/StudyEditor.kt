package com.schedule.rachelding.ui.agenda

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.schedule.rachelding.ui.profile.*
import com.schedule.rachelding.ui.theme.cds.*
import kotlinx.coroutines.launch

/** A platform task can be checked off or muted, not created or retimed in SchedR. */
@Composable
internal fun FeedDetail(row: StudyEntry, back: () -> Unit) {
    BackHandler(onBack = back)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var permitted by remember { mutableStateOf(StudyAgendaStore.allowed(ctx)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permitted = StudyAgendaStore.allowed(ctx)
        scope.launch { StudyAgendaStore.restore(ctx) }
    }
    fun save(updated: StudyEntry) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                when (StudyAgendaStore.change(ctx, updated)) {
                    StudyAgendaStore.Change.FAILED -> Toast.makeText(ctx, "保存失败", Toast.LENGTH_SHORT).show()
                    StudyAgendaStore.Change.UNSCHEDULED -> Toast.makeText(ctx, "已保存，但未能安排提醒", Toast.LENGTH_SHORT).show()
                    else -> if (updated.leads.isNotEmpty() && !updated.done && !permitted &&
                        Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            } finally { saving = false }
        }
    }
    SettingsPage("待办详情", back) {
        SettingsSection(row.platform) {
            SettingsItem(row.title, CdsIcons.School, row.deadlineText(), "原 App 学习平台未内置",
                enabled = false, divider = true) { }
            SettingsSwitchItem("已完成", CdsIcons.CheckCircle, "仅在此设备标记，不会提交到平台", row.done,
                { save(row.copy(done = it)) }, enabled = !saving)
        }
        if (!row.done && row.deadline > System.currentTimeMillis()) {
            SettingsSection("提前提醒") {
                studyLeads.entries.forEachIndexed { i, (minutes, title) ->
                    val future = row.alarmAt(minutes) > System.currentTimeMillis()
                    SettingsSwitchItem(title, CdsIcons.Notifications,
                        if (future) "提前 $title 提醒" else "已过提醒时间", minutes in row.leads,
                        { on -> save(row.copy(leads = if (on) row.leads + minutes else row.leads - minutes)) },
                        enabled = future && !saving, divider = i + 1 < studyLeads.size)
                }
            }
            if (!permitted) SettingsSection {
                SettingsItem("检查系统通知", CdsIcons.NotificationsNone, "未开启时无法收到提醒") {
                    com.schedule.rachelding.notify.ClassLiveUpdates.openNotificationSettings(ctx)
                }
            }
        }
    }
}
