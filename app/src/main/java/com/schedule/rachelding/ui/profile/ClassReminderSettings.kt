package com.schedule.rachelding.ui.profile

import com.schedule.rachelding.ui.common.lifeTouch

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.schedule.rachelding.notify.BoundaryRecovery
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.notify.ClassLiveAlarms
import com.schedule.rachelding.notify.ClassLiveScheduler
import com.schedule.rachelding.notify.ClassLiveUpdates
import com.schedule.rachelding.notify.ClassNoticeTest
import com.schedule.rachelding.notify.NoticeCheck
import com.schedule.rachelding.ui.common.BackgroundNoticeTest
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsType

/**
 * 上课提醒设置（2026-12 重构，驱动与样式对齐铁大通）。
 *
 *   · 开关：总开关 / 课前提醒 / 上课提醒（「下课提醒」已去掉）；提前 5/10/15/20/25/30 分钟可选；
 *   · 驱动换成 AlarmManager 精确排程 + 实况通知（不再常驻前台服务）；
 *   · 权限与保活：通知权限、精确闹钟、系统实况通知权限（Android 16+）、电池优化豁免；
 *   · 最下面「测试通知」一行，点开二级选择要演示的状态。
 */
@Composable
internal fun ClassReminderSettings(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val s = state.settings
    val context = LocalContext.current

    var notifyGranted by remember { mutableStateOf(ClassLiveUpdates.canPostNotifications(context)) }
    var exactGranted by remember { mutableStateOf(ClassLiveAlarms.canScheduleExact(context)) }
    var batteryExempt by remember { mutableStateOf(ClassLiveAlarms.isBatteryExempt(context)) }
    var promotedGranted by remember { mutableStateOf(ClassLiveUpdates.canPostPromotedLiveUpdates(context)) }
    var plain by remember { mutableStateOf(NoticeCheck.plainMode(context)) }
    var restricted by remember { mutableStateOf(NoticeCheck.backgroundRestricted(context)) }
    var showTestPicker by remember { mutableStateOf(false) }
    var askedHere by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var blockedLive by remember { mutableStateOf(false) }
    var blockedStandby by remember { mutableStateOf(false) }
    var testFailure by remember { mutableStateOf<String?>(null) }

    fun readChannels() {
        blockedLive = ClassLiveUpdates.channelBlocked(context, ClassLiveUpdates.CHANNEL_LIVE)
        blockedStandby = ClassLiveUpdates.channelBlocked(context, ClassLiveUpdates.CHANNEL_STANDBY)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context, s.classReminderEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifyGranted = ClassLiveUpdates.canPostNotifications(context)
                readChannels()
                exactGranted = ClassLiveAlarms.canScheduleExact(context)
                batteryExempt = ClassLiveAlarms.isBatteryExempt(context)
                restricted = NoticeCheck.backgroundRestricted(context)
                promotedGranted = ClassLiveUpdates.canPostPromotedLiveUpdates(context)
                if (s.classReminderEnabled) ClassLiveScheduler.requestSync(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notifyGranted = granted && ClassLiveUpdates.canPostNotifications(context)
        readChannels()
        promotedGranted = ClassLiveUpdates.canPostPromotedLiveUpdates(context)
        if (notifyGranted && s.classReminderEnabled) ClassLiveScheduler.requestSync(context)
    }

    fun requestNotificationAccess() {
        if (!askedHere && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            askedHere = true
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            ClassLiveUpdates.openNotificationSettings(context)
        }
    }

    val nativeLiveSupported = remember(context) { ClassLiveUpdates.hasLiveUpdateFeature(context) } || promotedGranted

    SettingsSection("上课提醒") {
        SettingsSwitchItem(
            "开启上课提醒",
            CdsIcons.NotificationsActive,
            when {
                s.classReminderEnabled && !notifyGranted -> "系统通知未开启，请在下方「权限与保活」允许通知"
                s.classReminderEnabled && blockedLive -> "上课通知分类已关闭，请在下方「权限与保活」开启"
                plain -> "课前与上课时使用普通进度通知"
                nativeLiveSupported -> "课前与上课时在灵动岛/通知里提醒"
                else -> "课前与上课时用常驻通知提醒"
            },
            s.classReminderEnabled,
            { enabled ->
                viewModel.setClassReminderEnabled(enabled)
                // Ask only on an explicit opt-in. Never prompt at app launch or on return.
                if (enabled && !notifyGranted && !askedHere &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ) requestNotificationAccess()
            },
            divider = s.classReminderEnabled,
        )
        if (s.classReminderEnabled) {
            SettingsSwitchItem(
                "课前提醒",
                CdsIcons.AccessTime,
                "提前 ${s.classReminderAdvanceMinutes} 分钟进入倒计时",
                s.classReminderBefore,
                viewModel::setClassReminderBefore,
                divider = true,
            )
            SettingsSwitchItem(
                "上课提醒",
                CdsIcons.NotificationsActive,
                if (nativeLiveSupported && !plain) "上课时提醒，显示实时进度和课间倒计时" else "上课时提醒，通知栏显示进度和课间倒计时",
                s.classReminderOnStart,
                viewModel::setClassReminderOnStart,
                divider = true,
            )
            if (!s.classReminderBefore && !s.classReminderOnStart) {
                SettingsHint("课前和上课提醒都已关闭，实际课程不会发通知。请至少开启一项。", error = true)
            }
            SettingsValue("提前时间", "${s.classReminderAdvanceMinutes} 分钟", InkMid)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = CdsSpace.lg, vertical = CdsSpace.xs),
                horizontalArrangement = Arrangement.spacedBy(CdsSpace.xs),
            ) {
                listOf(5, 10, 15, 20, 25, 30).forEach { m ->
                    AdvanceChip(
                        text = "$m",
                        selected = s.classReminderAdvanceMinutes == m,
                        onClick = { viewModel.setClassReminderAdvance(m) },
                    )
                }
            }
            SettingsHint("课前窗口与上课中按分钟推进度；同一次课只在进入课前窗口、上课时刻各响一次，其余更新静音。点通知上的「知道了」可关掉这一次。")
        }
    }

    if (s.classReminderEnabled) {
        SettingsSection("权限与保活") {
            SettingsItem(
                "系统通知权限",
                if (notifyGranted) CdsIcons.CheckCircle else CdsIcons.Notifications,
                if (notifyGranted) "在系统设置管理课程通知的声音与振动" else "允许通知后才能收到提醒",
                value = if (notifyGranted) "已允许" else "去开启",
                valueColor = if (notifyGranted) BrandGreen else DangerFg,
                divider = true,
            ) { requestNotificationAccess() }
            if (notifyGranted && blockedLive) {
                SettingsItem(
                    "上课通知分类已关闭", CdsIcons.Notifications,
                    "课前和上课通知都不会显示，灵动岛也不会出现",
                    value = "去开启", valueColor = DangerFg, divider = true,
                ) { ClassLiveUpdates.openNotificationSettings(context, channelId = ClassLiveUpdates.CHANNEL_LIVE) }
            }
            if (notifyGranted && blockedStandby) {
                SettingsItem(
                    "课程通知分类已关闭", CdsIcons.Notifications,
                    "下一节和今天没有课的普通通知不会显示",
                    value = "去开启", valueColor = DangerFg, divider = true,
                ) { ClassLiveUpdates.openNotificationSettings(context, channelId = ClassLiveUpdates.CHANNEL_STANDBY) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SettingsItem(
                    "精确闹钟",
                    if (exactGranted) CdsIcons.CheckCircle else CdsIcons.Alarm,
                    if (exactGranted) "由系统按上课时间排程" else "未允许精确闹钟，提醒可能延迟",
                    value = if (exactGranted) "已允许" else "去允许",
                    valueColor = if (exactGranted) BrandGreen else DangerFg,
                    divider = true,
                ) { ClassLiveAlarms.openExactAlarmSettings(context) }
            }
            if (nativeLiveSupported) {
                SettingsItem(
                    "系统实况通知权限",
                    if (promotedGranted) CdsIcons.CheckCircle else CdsIcons.Tune,
                    if (promotedGranted) "胶囊样式与位置由系统决定" else "未授权时显示常驻进度通知",
                    value = if (promotedGranted) "已开启" else "去授权",
                    valueColor = if (promotedGranted) BrandGreen else DangerFg,
                    divider = true,
                ) { ClassLiveUpdates.openLiveUpdateSettings(context) }
            } else if (ClassLiveUpdates.supportsNativeLiveUpdates()) {
                SettingsValue("系统实况通知权限", "系统不支持 · 使用常驻通知", InkMid)
            }
            SettingsItem(
                "电池优化豁免",
                if (batteryExempt) CdsIcons.CheckCircle else CdsIcons.Tune,
                if (batteryExempt) "系统电池优化已豁免" else "若提醒延迟，可在耗电设置中调整",
                value = if (batteryExempt) "已豁免" else "查看设置",
                valueColor = if (batteryExempt) BrandGreen else InkMid,
            ) { ClassLiveAlarms.openBatterySettings(context) }
            SettingsItem(
                "后台运行设置", CdsIcons.Tune,
                if (restricted) "系统正在限制后台运行，可能收不到提醒" else "清理后不提醒？请检查自启动和省电策略",
                value = "应用详情",
            ) { NoticeCheck.openAppSettings(context) }
            if (nativeLiveSupported) SettingsSwitchItem(
                "普通通知模式", CdsIcons.Notifications,
                "课程实况不显示时可试用，开启后不申请灵动岛",
                plain, { plain = it; NoticeCheck.setPlainMode(context, it) }, divider = false,
            )
        }
        SettingsHint(
            if (plain) "已使用普通进度通知，仍按课表提醒。"
            else if (nativeLiveSupported && !promotedGranted) "未开启实况通知时，仍可在通知栏看到课前与上课中的进度通知。"
            else "提醒由系统闹钟排程驱动，不需要常驻后台服务。",
        )

        val lastPlan by BoundaryRecovery.report.collectAsStateWithLifecycle()
        if (notifyGranted && !blockedLive) {
            lastPlan?.let { SettingsHint(it.text()) }
        }
        // ── 测试通知：只占一行，点开是二级列表 ──
        SettingsSection {
            SettingsItem(
                "测试通知",
                CdsIcons.Science,
                "按当前设置发一条演示通知，看看各种状态的样子",
                value = "测试",
            ) { if (!notifyGranted) requestNotificationAccess() else showTestPicker = true }
            BackgroundNoticeTest(NoticeCheck.Target.COURSE) { title, detail, click ->
                SettingsItem(title, CdsIcons.Alarm, detail) { click() }
            }
        }
        SettingsHint(
            if (Build.MANUFACTURER.equals("Xiaomi", true) || Build.BRAND.equals("Redmi", true))
                "澎湃 OS：允许后台自启动，省电策略选「无限制」，在手机管家锁定任务。请分别测试返回桌面和清理任务。"
            else "先返回桌面测试，再清理任务对比。系统若强行停止应用，请重新打开。测试只检查闹钟和通知，不代表允许悬浮显示。",
        )
    }

    testFailure?.let { channel ->
        val blocked = ClassLiveUpdates.channelBlocked(context, channel)
        val name = if (channel == ClassLiveUpdates.CHANNEL_LIVE) "上课提醒 · 实况/灵动岛" else "课程通知"
        AppAlertDialog(
            onDismissRequest = { testFailure = null },
            title = { Text("测试通知未发出") },
            text = {
                Text(if (blocked) "系统已关闭「$name」通知分类，开启后再试。"
                     else "请检查应用通知权限和对应的通知分类，开启后再试。")
            },
            dismissButton = { CdsDialogButton(text = "取消", onClick = { testFailure = null }) },
            confirmButton = {
                CdsDialogButton(text = "去设置", onClick = {
                    testFailure = null
                    ClassLiveUpdates.openNotificationSettings(context, channelId = channel.takeIf { blocked })
                })
            },
        )
    }
    if (showTestPicker) {
        AppAlertDialog(
            onDismissRequest = { showTestPicker = false },
            title = { Text("测试通知") },
            text = {
                Column(Modifier.widthIn(min = 220.dp)) {
                    Text(
                        if (plain) "正在使用普通通知模式，演示 10 分钟后自动消失。"
                        else "前两项可测试实况通知，后两项是普通通知。演示 10 分钟后自动消失，不影响真实提醒。",
                        color = InkGray, fontSize = CdsType.bodySm,
                        modifier = Modifier.padding(bottom = CdsSpace.sm),
                    )
                    ClassNoticeTest.Demo.entries.forEach { demo ->
                        Row(
                            Modifier.fillMaxWidth()
                                .lifeTouch().clickable {
                                    showTestPicker = false
                                    val since = System.currentTimeMillis()
                                    if (ClassNoticeTest.post(context, demo, s)) {
                                        NoticeCheck.checkNow(context, ClassLiveScheduler.NOTIFICATION_ID_TEST, demo.channelId, since)
                                    } else {
                                        readChannels()
                                        testFailure = demo.channelId
                                    }
                                }
                                .padding(vertical = CdsSpace.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(demo.label, color = InkDark, fontSize = CdsType.title)
                        }
                    }
                }
            },
            confirmButton = { CdsDialogButton(text = "关闭", onClick = { showTestPicker = false }) },
        )
    }
}

/** 提前时间胶囊（六档：5/10/15/20/25/30）。 */
@Composable
private fun RowScope.AdvanceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(CdsRadius.xl))
            .background(if (selected) BrandGreen else CardWhite)
            .then(
                if (selected) Modifier
                else Modifier.border(
                    0.5.dp,
                    com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline,
                    RoundedCornerShape(CdsRadius.xl),
                )
            )
            .lifeTouch().clickable(onClick = onClick)
            .padding(vertical = CdsSpace.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "$text 分",
            fontSize = CdsType.bodySm,
            color = if (selected) Color.White else InkMid,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
