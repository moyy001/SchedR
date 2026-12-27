package com.aggapp.app.ui

import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import com.schedule.rachelding.ui.common.PillRail
import com.schedule.rachelding.ui.profile.SettingsSection
import com.schedule.rachelding.ui.profile.SettingsDivider
import com.schedule.rachelding.ui.theme.Hairline
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiSwitchDefaults

import com.schedule.rachelding.ui.common.lifeTouch

import com.schedule.rachelding.ui.theme.LifeLook
import com.schedule.rachelding.ui.theme.LifeTile
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import android.content.Context
import com.schedule.rachelding.notify.NoticeCheck
import com.schedule.rachelding.ui.common.BackgroundNoticeTest
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.notify.ClassLiveUpdates
import com.aggapp.core.model.Platform
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.common.CdsSheetHandle
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.theme.cds.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun Long?.stamp() = this?.let {
    SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(it))
} ?: "暂无"

@Composable
private fun SectionTitle(label: String) {
    Text(label, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, color = CdsText.primary)
}

@Composable
private fun Note(label: String) {
    Text(label, fontSize = CdsType.bodySm, color = CdsText.secondary)
}

@Composable
private fun Ask(title: String, prompt: String, hide: () -> Unit, confirm: () -> Unit) {
    AppAlertDialog(
        onDismissRequest = hide,
        title = { Text(title) },
        text = { Text(prompt) },
        dismissButton = { CdsDialogButton("取消", onClick = hide) },
        confirmButton = {
            CdsDialogButton("确认", onClick = { hide(); confirm() }, variant = CdsButtonVariant.Primary)
        },
    )
}

@Composable
internal fun ParcelLoginCard(
    data: ParcelState,
    platform: Platform,
    busy: Boolean,
    onChoose: (Platform) -> Unit,
) {
    val context = LocalContext.current
    val status = data.status(platform)
    val canOpen = data.ready && !data.syncing && !busy
    val id = platform.parclyKey()
    var unbind by remember(platform) { mutableStateOf(false) }
    val title = when (platform) {
        Platform.TAOBAO -> "淘宝 / 天猫"
        Platform.JD -> "京东商城"
        else -> "拼多多"
    }
    SettingsSection {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                LifeTile(CdsIcons.Person, LifeLook.blue, size = 40.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    SectionTitle(title)
                    Note(when {
                        data.startupError -> "服务未启动"
                        !data.ready -> "正在准备…"
                        status == Binding.RELOGIN -> "请重新登录"
                        status == Binding.FAILED -> "同步未完成，绑定仍保留"
                        status == Binding.OK -> data.boundAt[platform]?.let { "${it.stamp()} 绑定" } ?: "已绑定"
                        else -> "包裹与身份码共用登录"
                    })
                }
                Button(
                    onClick = {
                        if (data.startupError) ParclyEngine.enter(context)
                        else ParclyWebActivity.open(context, id)
                    },
                    enabled = data.startupError || canOpen,
                    contentPadding = PaddingValues(horizontal = 14.dp),
                ) {
                    Text(when {
                        data.startupError -> "重新加载"
                        status == Binding.NONE -> "网页登录"
                        status == Binding.RELOGIN -> "重新登录"
                        else -> "切换账号"
                    }, fontSize = 14.sp)
                }
            }
            HorizontalDivider(color = Hairline, thickness = 0.5.dp)
            PillRail(
                count = parcelPlatforms.size,
                selectedIndex = parcelPlatforms.indexOf(platform),
                onSelect = { onChoose(parcelPlatforms[it]) },
                height = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f) 78.dp else 62.dp,
            ) { index, active ->
                val p = parcelPlatforms[index]
                val binding = data.status(p)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(p.label, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, color = CdsText.primary)
                    Text(
                        when {
                            data.startupError -> "暂不可用"
                            !data.ready -> "准备中"
                            else -> binding.label
                        },
                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = when (binding) {
                            Binding.OK -> LifeLook.positive
                            Binding.RELOGIN, Binding.FAILED -> CdsRole.danger
                            else -> CdsText.secondary
                        },
                    )
                }
            }
            if (platform == Platform.PDD && status == Binding.NONE && data.ready) {
                Note("在拼多多网页完成验证，官方 App 可能需要重新登录。")
            }
            if (status != Binding.NONE) {
                val outcome = data.outcomes[platform]
                val last = data.syncedAt[platform]?.stamp()
                val detail = when {
                    status == Binding.RELOGIN -> "重新登录后自动更新"
                    data.syncing -> "正在同步…"
                    outcome != null && outcome != FetchResult.OK -> outcome.summary
                    else -> null
                }
                Note(listOfNotNull(last?.let { "上次成功同步 $it" } ?: "暂无成功同步记录", detail)
                    .joinToString(" · "))
            }
            if (platform == Platform.PDD) {
                OutlinedButton(
                    onClick = { ParclyWebActivity.open(context, "shop") },
                    enabled = canOpen,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("打开拼多多商城") }
            }
            if (status != Binding.NONE) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { ParclyEngine.request("sync", id) }, enabled = canOpen && status != Binding.RELOGIN) {
                        Text(if (data.syncing) "同步中…" else "同步本平台")
                    }
                    TextButton(onClick = { unbind = true }, enabled = canOpen) { Text("解除绑定") }
                }
            }
        }
    }
    if (unbind) Ask("解除${platform.label}绑定？", "同时退出该平台的包裹查询和身份码。旧包裹将隐藏，重新登录后从平台同步。其他平台不受影响。", { unbind = false }) {
        ParclyEngine.request("unbind", id)
    }
}

private enum class Panel { ALIASES, HEALTH, RESTORE, CLEAR, FREQUENCY, WORKER }

@Composable
private fun Setting(
    title: String,
    hint: String? = null,
    danger: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector = CdsIcons.Tune,
    tone: Color = LifeLook.blue,
    expanded: Boolean? = null,
    onToggle: ((Boolean) -> Unit)? = null,
    checked: Boolean = false,
    click: () -> Unit = {},
) {
    val action = Modifier.fillMaxWidth().lifeTouch(enabled)
    val interactive = if (onToggle != null) {
        action.toggleable(checked, enabled, Role.Switch, onValueChange = onToggle)
    } else {
        action.clickable(enabled = enabled, role = Role.Button, onClick = click)
            .semantics {
                if (expanded != null) stateDescription = if (expanded) "已展开" else "已收起"
            }
    }
    Row(
        interactive.heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        LifeTile(icon, if (!enabled) LifeLook.slate else if (danger) LifeLook.rose else tone)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium,
                color = when {
                    !enabled -> CdsText.muted
                    danger -> CdsRole.danger
                    else -> CdsText.primary
                })
            if (!hint.isNullOrBlank()) {
                Text(hint, color = CdsText.secondary, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
        if (onToggle != null) {
            Box(Modifier.clearAndSetSemantics {}) {
                MochiSwitch(checked, onToggle, enabled = enabled,
                    colors = MochiSwitchDefaults.colors(checkedTrack = LifeLook.switchOn))
            }
        } else {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = CdsText.muted,
                modifier = Modifier.size(20.dp).rotate(if (expanded == true) 90f else 0f))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PanelSheet(label: String, hide: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = hide,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CdsSurface.s2,
        dragHandle = { CdsSheetHandle() },
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = CdsRadius.xxl, topEnd = CdsRadius.xxl),
    ) {
        SyncSystemBarIcons()
        Column(
            Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp).padding(bottom = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = CdsText.primary, fontSize = CdsType.titleLg, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = hide) { Text("完成") }
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun AliasSheet(data: ParcelState, hide: () -> Unit) {
    var from by remember { mutableStateOf("") }
    var to by remember { mutableStateOf("") }
    var remove by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf(false) }
    PanelSheet("取件点合并", hide) {
        Note("把同一驿站的不同叫法归到一个名称下。只改包裹分组，不改收货地址。")
        MineField(from, { from = it.take(96) }, "原取件点名称", Modifier.fillMaxWidth())
        MineField(to, { to = it.take(96) }, "合并后显示的名称", Modifier.fillMaxWidth())
        if (data.points.isNotEmpty()) {
            Note("也可以先后点选两个已有取件点")
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                data.points.forEach { name ->
                    OutlinedButton(onClick = { if (from.isBlank()) from = name else to = name }) { Text(name) }
                }
            }
        }
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = data.ready && !pending && from.isNotBlank() && to.isNotBlank() && from.trim() != to.trim(),
            onClick = {
                pending = true
                ParclyEngine.request("alias", fields = mapOf("from" to from, "to" to to)) { message ->
                    pending = false
                    if (message == "已合并取件点") { from = ""; to = "" }
                }
            },
        ) { Text("合并取件点") }
        SectionTitle("已合并 · ${data.aliases.size}")
        if (data.aliases.isEmpty()) Note("还没有合并记录")
        data.aliases.forEach { (alias, name) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("$alias → $name", fontSize = 14.sp, color = CdsText.primary, modifier = Modifier.weight(1f))
                TextButton(onClick = { remove = alias }) { Text("取消合并") }
            }
        }
    }
    remove?.let { alias ->
        Ask("取消合并？", "「$alias」将重新单独显示。", { remove = null }) {
            ParclyEngine.request("unmerge", fields = mapOf("from" to alias))
        }
    }
}

@Composable
private fun KeepSwitch(label: String, hint: String, checked: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            SectionTitle(label)
            Note(hint)
        }
        ui.feice.mochi.basic.MochiSwitch(
            checked = checked, enabled = enabled, onCheckedChange = change,
            colors = ui.feice.mochi.basic.MochiSwitchDefaults.colors(checkedTrack = LifeLook.switchOn),
        )
    }
}

private fun Context.openSystemPage(intent: Intent) {
    runCatching { startActivity(intent) }.recoverCatching {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }.onFailure { Toast.makeText(this, "请到系统设置中查看本应用", Toast.LENGTH_SHORT).show() }
}

@Composable
private fun HealthSheet(data: ParcelState, hide: () -> Unit) {
    val ctx = LocalContext.current
    var option by remember { mutableStateOf<Panel?>(null) }
    var exempt by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        exempt = ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        ParclyEngine.request("health", quiet = true)
    }
    PanelSheet("平台保活状态", hide) {
        KeepSwitch("启用自动保活", "按登录时长自动调整检查频率", data.keepEnabled) {
            ParclyEngine.request("keep", fields = mapOf("enabled" to it))
        }
        parcelPlatforms.forEach { p ->
            val info = data.health[p]
            val bound = p in data.bound
            CdsCard(Modifier.fillMaxWidth(), padding = 14.dp) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    KeepSwitch(
                        p.label,
                        if (bound) info?.summary ?: data.status(p).label else "未绑定",
                        info?.enabled == true, enabled = bound && data.keepEnabled,
                    ) { ParclyEngine.request("keep", p.parclyKey(), mapOf("enabled" to it)) }
                    if (bound && info != null) {
                        Note("最近：${info.last.stamp()}　下次：${info.next.stamp()}")
                        Note("检查间隔：${info.hours?.let { "$it 小时" } ?: "待安排"}　连续失败：${info.errors}")
                    }
                    if (p == Platform.PDD) Note("拼多多仅支持在应用内检查")
                }
            }
        }
        OutlinedButton(onClick = { ParclyEngine.request("heartbeat") }, modifier = Modifier.fillMaxWidth()) {
            Text("立即检查登录状态")
        }
        SectionTitle("最近保活记录")
        data.successRate?.let { Note("成功率 ${(it * 100).toInt()}%（不计跳过）") }
        if (data.records.isEmpty()) Note("暂无保活记录")
        data.records.forEach { Note("${it.time.stamp()}　${it.platform.label}　${it.outcome}") }
        Setting("保活频率", "查看不同登录时长的检查间隔") { option = Panel.FREQUENCY }
        Setting("后台运行权限", if (exempt) "已允许后台运行" else "查看系统电池优化设置") {
            ctx.openSystemPage(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        Setting("测试后台续期任务", "仅提交一次测试，实际运行时间由系统决定") { option = Panel.WORKER }
    }
    when (option) {
        Panel.FREQUENCY -> AppAlertDialog(
            onDismissRequest = { option = null },
            title = { Text("保活频率") },
            text = { Text("登录 0–3 天：每 24 小时\n4–7 天：每 12 小时\n8–10 天：每 6 小时\n超过 10 天：每 4 小时\n\n刚同步过或刚检查过时会跳过重复请求。") },
            confirmButton = { CdsDialogButton("知道了", onClick = { option = null }) },
        )
        Panel.WORKER -> Ask("测试后台续期？", "向系统提交一次联网检查任务，结果可在保活记录中查看。", { option = null }) {
            ParclyEngine.request("testWorker")
        }
        else -> Unit
    }
}

@Composable
internal fun ParcelControls(
    data: ParcelState, notifyOn: Boolean, requestAccess: (test: Boolean) -> Unit,
    smsOn: Boolean, busy: Boolean, export: () -> Unit,
    notifyChanged: (Boolean) -> Unit, smsChanged: (Boolean) -> Unit,
) {
    var panel by remember { mutableStateOf<Panel?>(null) }
    val ctx = LocalContext.current
    val active = data.ready && !data.syncing
    var notifications by remember { mutableStateOf(ClassLiveUpdates.canPostNotifications(ctx)) }
    var muted by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        notifications = ClassLiveUpdates.canPostNotifications(ctx)
        muted = ClassLiveUpdates.channelBlocked(ctx, PickupReminderWorker.CHANNEL)
    }
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    var manage by rememberSaveable { mutableStateOf(false) }
    SettingsSection("取件与提醒") {
        Setting("取件码提醒", "同步到新到站包裹时通知", icon = CdsIcons.Notifications,
            tone = LifeLook.orange, onToggle = notifyChanged, checked = notifyOn)
        SettingsDivider()
        Setting("从短信读取取件码", "近 3 天，仅在本机识别", icon = Icons.Rounded.Sms,
            tone = LifeLook.green, onToggle = smsChanged, checked = smsOn)
        SettingsDivider()
        Setting("取件点合并", "合并同一驿站的不同名称", enabled = data.ready,
            icon = CdsIcons.Storefront, tone = LifeLook.cyan) { panel = Panel.ALIASES }
        if (data.removed > 0) {
            SettingsDivider()
            Setting("恢复已删除的包裹", "本机有 ${data.removed} 条删除记录",
                icon = CdsIcons.Restore, tone = LifeLook.teal, enabled = active) { panel = Panel.RESTORE }
        }
    }
    SettingsSection("更多设置") {
        val warning = when {
            !notifyOn -> null
            !notifications -> "系统通知未允许"
            muted -> "快递通知类别已关闭"
            else -> null
        }
        Setting("提醒诊断", if (diagnostics) null else warning, icon = CdsIcons.Security,
            tone = LifeLook.violet, expanded = diagnostics) { diagnostics = !diagnostics }
        if (diagnostics) {
            SettingsDivider()
            Setting("系统通知", when {
                !notifications -> "点此允许快递通知"
                muted -> "快递通知分类已关闭，点此开启"
                else -> "已允许，可按通知类别调整"
            }, icon = CdsIcons.NotificationsNone, tone = LifeLook.blue) {
                if (!notifications) requestAccess(false)
                else ClassLiveUpdates.openNotificationSettings(ctx,
                    channelId = PickupReminderWorker.CHANNEL.takeIf { muted })
            }
            SettingsDivider()
            Setting("测试快递通知", if (notifyOn) "立即发送一条测试通知，不查询订单" else "请先开启取件码提醒",
                enabled = data.ready && notifyOn, icon = CdsIcons.NotificationsActive,
                tone = LifeLook.orange) { requestAccess(true) }
            if (notifyOn) {
                BackgroundNoticeTest(NoticeCheck.Target.PARCEL) { title, detail, click ->
                    SettingsDivider()
                    Setting(title, detail, icon = CdsIcons.Schedule, tone = LifeLook.teal, click = click)
                }
                if (notifications && !muted) Column(Modifier.padding(start = 57.dp, end = 16.dp, bottom = 12.dp)) {
                    val latest by PickupReminderWorker.report.collectAsState()
                    val report = latest ?: remember(ctx) { PickupReminderWorker.previous(ctx) }
                    Note(when {
                        !PickupReminderWorker.eligible(true, data.bindings.values) -> "登录快递平台后开启后台检查。"
                        else -> {
                            val status = report?.let {
                                if (it.status == PollState.CHECKING && System.currentTimeMillis() - it.at > 120_000L)
                                    "上次任务未完成" else it.status.summary
                            }
                            val result = if (report == null) "等待系统首次调度"
                                else "上次检查 ${report.at.stamp()} · $status"
                            "$result\n联网时按 $PICKUP_PERIOD_MINUTES 分钟周期申请检查，省电策略可能延后。测试只验证通知，不查询订单。"
                        }
                    })
                }
            }
            SettingsDivider()
            Setting("平台保活状态", "账号检查、后台权限和保活记录", enabled = data.ready,
                icon = CdsIcons.Security, tone = LifeLook.green) { panel = Panel.HEALTH }
            SettingsDivider()
            Setting("导出状态摘要", "不包含账号、请求及登录信息", enabled = !busy,
                icon = CdsIcons.Description, tone = LifeLook.cyan, click = export)
        }
        SettingsDivider()
        Setting("数据管理", icon = CdsIcons.Storage,
            tone = LifeLook.slate, expanded = manage) { manage = !manage }
        if (manage) {
            SettingsDivider()
            Setting("清空所有包裹数据", "保留平台登录、短信记录和课表",
                danger = true, icon = CdsIcons.DeleteOutline, enabled = active) { panel = Panel.CLEAR }
        }
    }
    when (panel) {
        Panel.ALIASES -> AliasSheet(data) { panel = null }
        Panel.HEALTH -> HealthSheet(data) { panel = null }
        Panel.RESTORE -> Ask(
            "恢复已删除的包裹？", "清除本机 ${data.removed} 条删除标记并重新同步，平台仍保留的包裹会再次显示。",
            { panel = null },
        ) { ParclyEngine.request("restoreDeleted") }
        Panel.CLEAR -> Ask(
            "清空同步包裹？", "删除待取和历史包裹。保留平台登录、短信记录和课表，不会退出身份码。",
            { panel = null },
        ) { ParclyEngine.request("clear") }
        else -> Unit
    }
}

@Composable
internal fun SyncedParcelActions(parcel: SyncedParcel, dismiss: () -> Unit) {
    var ask by remember(parcel.id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        if (parcel.canRestore) TextButton(onClick = { ParclyEngine.request("undo", parcel.id); dismiss() }) {
            Text("撤销已取件")
        }
        TextButton(onClick = { ask = true }) { Text("删除包裹", color = CdsRole.danger) }
    }
    if (ask) Ask("删除包裹？", "删除后不再自动同步这件包裹，可在「快递 → 我的」恢复。", { ask = false }) {
        ParclyEngine.request("delete", parcel.id)
        dismiss()
    }
}

@Composable
internal fun ClearCompletedAction() {
    var ask by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { ask = true }) { Text("清空已完成包裹") }
    }
    if (ask) Ask("清空已完成包裹？", "仅清空已同步的完成记录，保留待取和运输中的包裹。", { ask = false }) {
        ParclyEngine.request("clearCompleted")
    }
}
