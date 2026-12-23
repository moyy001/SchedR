package com.aggapp.app.ui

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
    Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = CdsText.primary)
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
) {
    val context = LocalContext.current
    val status = data.status(platform)
    val canOpen = data.ready && !data.syncing && !busy
    val id = platform.parclyKey()
    var unbind by remember(platform) { mutableStateOf(false) }
    val title = when (platform) {
        Platform.TAOBAO -> "淘宝 / 天猫 · 菜鸟驿站"
        Platform.JD -> "京东商城"
        else -> "拼多多 · 多多驿站"
    }
    CdsCard(Modifier.fillMaxWidth(), padding = 16.dp) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(title)
            Note(when {
                data.startupError -> "包裹同步未启动，请检查网络后重试。"
                !data.ready -> "正在准备网页登录…"
                status == Binding.RELOGIN -> "登录已失效，请在平台网页重新登录。"
                status == Binding.FAILED -> "上次同步未完成，绑定仍保留。可以先重试同步。"
                status == Binding.OK -> data.boundAt[platform]?.let { "${it.stamp()} 绑定 · 登录信息仅保存在本机" }
                    ?: "已绑定 · 登录信息仅保存在本机"
                platform == Platform.PDD -> "在拼多多网页完成验证，登录信息保存在本机。官方 App 可能需要重新登录。"
                else -> "在平台网页完成验证，登录信息保存在本机，用于同步包裹。"
            })
            if (data.startupError) {
                OutlinedButton(onClick = { ParclyEngine.enter(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text("重新加载")
                }
            } else {
                Button(
                    onClick = { ParclyWebActivity.open(context, id) },
                    enabled = canOpen,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(when (status) {
                    Binding.NONE -> "网页登录"
                    Binding.RELOGIN -> "重新网页登录"
                    else -> "切换账号"
                }) }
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
                    TextButton(onClick = { ParclyEngine.request("sync", id) }, enabled = canOpen) {
                        Text(if (data.syncing) "同步中…" else "同步本平台")
                    }
                    TextButton(onClick = { unbind = true }, enabled = canOpen) { Text("解除绑定") }
                }
            }
            HorizontalDivider(color = CdsBorder.normal, thickness = 0.5.dp)
            Note("每个平台只需登录一次，包裹查询和出库身份码共用本机登录。")
        }
    }
    if (unbind) Ask("解除${platform.label}绑定？", "同时退出该平台的包裹查询和身份码。已同步的包裹不会删除。", { unbind = false }) {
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
    click: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = click)
            .heightIn(min = 48.dp).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title, fontSize = 14.sp,
                color = when {
                    !enabled -> CdsText.muted
                    danger -> CdsRole.danger
                    else -> CdsText.primary
                },
            )
            if (hint != null) Note(hint)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = CdsText.muted, modifier = Modifier.size(20.dp))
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
        Switch(
            checked = checked, enabled = enabled, onCheckedChange = change,
            colors = SwitchDefaults.colors(checkedThumbColor = CdsBrand.onFill, checkedTrackColor = CdsBrand.fill),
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
    CdsCard(Modifier.fillMaxWidth(), padding = 16.dp) {
        Column(Modifier.fillMaxWidth()) {
            SectionTitle("包裹同步与设置")
            Spacer(Modifier.height(4.dp))
            Note(when {
                data.startupError -> "包裹服务未启动，请返回上方重新加载"
                !data.ready -> "正在加载同步设置…"
                else -> "Parcly · 已绑定 ${data.bound.size} 个平台"
            })
            Setting("取件点合并", "同一驿站的不同名称合并显示", enabled = data.ready) { panel = Panel.ALIASES }
            Setting(if (data.syncing) "同步中…" else "从已绑平台同步", enabled = active) { ParclyEngine.request("sync") }
            Setting("强制重拉订单详情", "不跳过 24 小时内已同步的订单", enabled = active) { ParclyEngine.request("force") }
            Setting("恢复已删除的包裹", enabled = active) { panel = Panel.RESTORE }
            Setting("平台保活状态", "账号检查、后台权限和保活记录", enabled = data.ready) { panel = Panel.HEALTH }
            Setting("系统通知", when {
                !notifications -> "未允许系统通知，点此开启"
                muted -> "快递通知分类已关闭，点此开启"
                else -> "已允许，可按通知类别调整"
            }) {
                if (!notifications) requestAccess(false)
                else ClassLiveUpdates.openNotificationSettings(ctx,
                    channelId = PickupReminderWorker.CHANNEL.takeIf { muted })
            }
            Setting("测试快递通知",
                if (notifyOn) "无需绑定账号或等待包裹，发送普通通知"
                else "请先打开下方的取件码提醒",
                enabled = data.ready && notifyOn,
            ) { requestAccess(true) }
            if (notifyOn) {
                BackgroundNoticeTest(NoticeCheck.Target.PARCEL) { title, detail, click ->
                    Setting(title, detail, click = click)
                }
                Note("后台测试只验证快递通知通道，不查询订单。实际到站提醒需绑定平台、联网并等待系统调度。")
            }
            Setting("清空所有包裹数据", danger = true, enabled = active) { panel = Panel.CLEAR }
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
