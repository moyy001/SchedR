package com.schedule.rachelding.ui.profile

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.data.model.BellRule
import com.schedule.rachelding.data.model.clockText
import com.schedule.rachelding.notify.ClassLiveAlarms
import com.schedule.rachelding.notify.ClassLiveScheduler
import com.schedule.rachelding.notify.ClassLiveUpdates
import com.schedule.rachelding.notify.WakeReminder
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.CdsIcons

internal enum class WakeAccess(val label: String) {
    DISABLED("起床提醒未开"), DENIED("通知未授权"), BLOCKED("通知分类已关闭"),
    INEXACT("提醒可能延迟"), ENABLED("起床提醒已开"),
}

@Composable
internal fun wakeAccess(enabled: Boolean): WakeAccess {
    if (!enabled) return WakeAccess.DISABLED
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun check() = when {
        !ClassLiveUpdates.canPostNotifications(context) -> WakeAccess.DENIED
        ClassLiveUpdates.channelBlocked(context, WakeReminder.CHANNEL) -> WakeAccess.BLOCKED
        !ClassLiveAlarms.canScheduleExact(context) -> WakeAccess.INEXACT
        else -> WakeAccess.ENABLED
    }
    var result by remember(context) { mutableStateOf(check()) }
    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) result = check()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return result
}

/** 与「修改时间 → 通用」用同一份设置。只有手动打开开关才可能请求通知权限。 */
@Composable
internal fun WakeSwitch(s: AppSettings, model: MainViewModel) {
    val context = LocalContext.current
    val time = clockText(s.campus.bells[BellRule.WAKE].first())
    val enabled = s.wakeReminderEnabled
    var version by remember { mutableIntStateOf(0) }
    val access = key(version) { wakeAccess(enabled) }
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        version++
        ClassLiveScheduler.requestSync(context)
    }
    SettingsSwitchItem(
        "起床提醒", CdsIcons.Alarm,
        "有上午课或跑操时，$time 提醒一次。放假、仅晚自习不提醒。", enabled, { on ->
            model.setWakeReminderEnabled(on)
            if (on && Build.VERSION.SDK_INT >= 33 && !ClassLiveUpdates.canPostNotifications(context))
                grant.launch(Manifest.permission.POST_NOTIFICATIONS)
        }, divider = true,
    )
    when (access) {
        WakeAccess.DENIED, WakeAccess.BLOCKED ->
            SettingsItem(access.label, CdsIcons.Notifications, "点这里允许系统发送起床提醒", divider = true) {
                ClassLiveUpdates.openNotificationSettings(context,
                    channelId = WakeReminder.CHANNEL.takeIf { access == WakeAccess.BLOCKED })
            }
        WakeAccess.INEXACT ->
            SettingsItem("允许精确闹钟", CdsIcons.Schedule, "未授权时，起床提醒可能延迟或错过", divider = true) {
                ClassLiveAlarms.openExactAlarmSettings(context)
            }
        else -> Unit
    }
}

@Composable
internal fun WakeSettingsDialog(s: AppSettings, model: MainViewModel, close: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    if (editing) {
        EditTimesDialog("每天", BellRule.WAKE, s.campus.bells,
            onDismiss = { editing = false },
            onSave = { values ->
                model.setCalendar { it.withTimes(BellRule.WAKE, values) }
                editing = false
            },
        )
    } else AppAlertDialog(
        onDismissRequest = close,
        title = { Text("起床设置") },
        text = {
            Column {
                TimeSetting(BellRule.WAKE, s.campus) { editing = true }
                WakeSwitch(s, model)
            }
        },
        confirmButton = { CdsDialogButton(text = "完成", onClick = close) },
    )
}
