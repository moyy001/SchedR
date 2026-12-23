package com.aggapp.app.ui

import com.aggapp.app.di.AppGraph
import com.schedule.rachelding.notify.ClassLiveUpdates
import com.schedule.rachelding.notify.NoticeCheck

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import kotlinx.coroutines.launch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aggapp.core.model.Platform
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsCard
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType

/** Each platform has one web login, shared by parcels and station codes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MineScreen(
    initial: Platform = Platform.TAOBAO,
    onChoose: (Platform) -> Unit = {},
    vm: MineViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = AppGraph.mineFactory()),
) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val parcels by ParclyEngine.state.collectAsState()

    var expanded by remember(initial) { mutableStateOf(initial) }
    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    AggPage(
        title = "我的",
        subtitle = "平台登录与账号管理",
    ) { pagePad ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = pagePad.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
            // 原有三平台切换卡；只展示各自的网页绑定状态。
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                parcelPlatforms.forEach { p ->
                    val binding = parcels.status(p)
                    val selected = expanded == p
                    val accent = com.aggapp.app.ui.theme.Brand.PlatformColor[p]
                        ?: CdsBrand.fill
                    CdsCard(
                        modifier = Modifier.weight(1f),
                        onClick = { expanded = p; onChoose(p) },
                        padding = 0.dp,
                        radius = CdsRadius.panel,
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                // 选中态整块换成品牌淡底，卡片外框和按压手感仍走 CdsCard
                                .background(if (selected) CdsBrand.soft else Color.Transparent)
                                .padding(vertical = CdsSpace.md),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // 平台品牌色圆点
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .background(accent, androidx.compose.foundation.shape.CircleShape),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    p.label,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = com.schedule.rachelding.ui.theme.cds.CdsText.primary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                            if (!parcels.ready && !parcels.startupError) "准备中" else binding.label,
                                fontSize = 11.sp,
                                color = when {
                                binding == Binding.OK -> com.schedule.rachelding.ui.theme.cds.CdsRole.success
                                binding == Binding.RELOGIN || binding == Binding.FAILED -> com.schedule.rachelding.ui.theme.cds.CdsRole.danger
                                    else -> com.schedule.rachelding.ui.theme.cds.CdsText.muted
                                },
                            )
                        }
                    }
                }
            }
            ParcelLoginCard(data = parcels, platform = expanded, busy = state.busy)

            // ===== 快递设置：两个开关（取件码提醒 / 短信取件） =====
            val qctx = LocalContext.current
            var notifyOn by remember { mutableStateOf(com.aggapp.app.ExpressSettings.notifyEnabled(qctx)) }
            var testAfterGrant by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            var askedHere by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            fun granted(test: Boolean) {
                when {
                    ClassLiveUpdates.channelBlocked(qctx, PickupReminderWorker.CHANNEL) ->
                        ClassLiveUpdates.openNotificationSettings(qctx, channelId = PickupReminderWorker.CHANNEL)
                    test -> {
                        val since = System.currentTimeMillis()
                        val app = qctx.applicationContext
                        ParclyEngine.request("testArrival", quiet = true) { reply ->
                            if (reply == null) Toast.makeText(app, "快递服务未就绪，请稍后重试", Toast.LENGTH_LONG).show()
                            else NoticeCheck.checkNow(app, 8403, PickupReminderWorker.CHANNEL, since)
                        }
                    }
                }
            }
            val notifyPermission = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { allowed ->
                if (allowed && ClassLiveUpdates.canPostNotifications(qctx)) granted(testAfterGrant)
                else Toast.makeText(qctx, "通知未授权，可在「系统通知」中开启", Toast.LENGTH_SHORT).show()
                testAfterGrant = false
            }
            fun requestAccess(test: Boolean) {
                when {
                    ClassLiveUpdates.canPostNotifications(qctx) -> granted(test)
                    !askedHere && android.os.Build.VERSION.SDK_INT >= 33 -> {
                        testAfterGrant = test
                        askedHere = true
                        notifyPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                    else -> ClassLiveUpdates.openNotificationSettings(qctx)
                }
            }
            ParcelControls(parcels, notifyOn, ::requestAccess)
            var smsOn by remember { mutableStateOf(com.aggapp.app.ExpressSettings.smsEnabled(qctx)) }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val smsPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { granted ->
                smsOn = granted
                com.aggapp.app.ExpressSettings.setSmsEnabled(qctx, granted)
                if (granted) {
                    scope.launch {
                        com.aggapp.app.sms.SmsCodeExtractor.scanAndMerge(qctx)
                    }
                }
            }
            CdsCard(Modifier.fillMaxWidth(), padding = 0.dp) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("快递", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("取件码提醒", fontSize = 14.sp)
                            Text(
                            "同步到新到站包裹时通知，后台约每小时联网检查，时间由系统调度",
                                fontSize = 12.sp,
                                color = com.schedule.rachelding.ui.theme.cds.CdsText.muted,
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = notifyOn,
                            onCheckedChange = {
                                notifyOn = it
                                com.aggapp.app.ExpressSettings.setNotifyEnabled(qctx, it)
                                PickupReminderWorker.reconcile(qctx, parcels)
                                if (it) requestAccess(false)
                                if (!it && parcels.ready) ParclyEngine.request("cancelArrivals", quiet = true)
                            },
                            colors = androidx.compose.material3.SwitchDefaults.colors(
                                checkedThumbColor = CdsBrand.onFill,
                                checkedTrackColor = CdsBrand.fill,
                            ),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("从短信读取取件码", fontSize = 14.sp)
                            Text(
                                "读取近 3 天短信里的取件码与驿站，仅存本机",
                                fontSize = 12.sp,
                                color = com.schedule.rachelding.ui.theme.cds.CdsText.muted,
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = smsOn,
                            onCheckedChange = { want ->
                                if (want) {
                                    val ok = androidx.core.content.ContextCompat.checkSelfPermission(
                                        qctx, android.Manifest.permission.READ_SMS,
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    if (ok) {
                                        smsOn = true
                                        com.aggapp.app.ExpressSettings.setSmsEnabled(qctx, true)
                                        scope.launch {
                                            com.aggapp.app.sms.SmsCodeExtractor.scanAndMerge(qctx)
                                        }
                                    } else {
                                        smsPermLauncher.launch(android.Manifest.permission.READ_SMS)
                                    }
                                } else {
                                    smsOn = false
                                    com.aggapp.app.ExpressSettings.setSmsEnabled(qctx, false)
                                }
                            },
                            colors = androidx.compose.material3.SwitchDefaults.colors(
                                checkedThumbColor = CdsBrand.onFill,
                                checkedTrackColor = CdsBrand.fill,
                            ),
                        )
                    }
                }
            }

            // ===== 诊断摘要（不包含账号、请求和登录信息） =====
            OutlinedButton(
                onClick = { vm.exportDebugLog() },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("导出状态摘要", fontSize = 13.sp, maxLines = 1)
            }

            }
        }
    }
}

@Composable
internal fun MineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(CdsRadius.lg)
    Box(
        modifier
            .height(46.dp)
            .clip(shape)
            .background(CdsSurface.s1)
            .border(0.5.dp, CdsBorder.normal, shape)
            .padding(horizontal = CdsSpace.md),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = CdsType.body, color = CdsText.disabled)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = CdsText.primary, fontSize = CdsType.body),
            cursorBrush = SolidColor(CdsBrand.fill),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
