package com.aggapp.app.ui

import com.schedule.rachelding.ui.profile.SettingsPage


import com.aggapp.app.di.AppGraph
import com.schedule.rachelding.notify.ClassLiveUpdates
import com.schedule.rachelding.notify.NoticeCheck

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aggapp.core.model.Platform
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType

/** Each platform has one web login, shared by parcels and station codes. */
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

    SettingsPage("我的") {
        ParcelLoginCard(data = parcels, platform = expanded, busy = state.busy) {
            expanded = it
            onChoose(it)
        }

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
        ParcelControls(
            data = parcels, notifyOn = notifyOn, requestAccess = ::requestAccess,
            smsOn = smsOn, busy = state.busy, export = { vm.exportDebugLog() },
            notifyChanged = {
                notifyOn = it
                com.aggapp.app.ExpressSettings.setNotifyEnabled(qctx, it)
                PickupReminderWorker.reconcile(qctx, parcels)
                if (it) requestAccess(false)
                if (!it && parcels.ready) ParclyEngine.request("cancelArrivals", quiet = true)
            },
            smsChanged = { want ->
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
        )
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
