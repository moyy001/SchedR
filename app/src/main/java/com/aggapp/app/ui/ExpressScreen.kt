package com.aggapp.app.ui

import com.schedule.rachelding.ui.theme.cds.LifeIconAction


import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aggapp.app.ExpressSettings
import com.aggapp.app.di.AppGraph
import com.aggapp.app.sms.SmsCodeExtractor
import com.aggapp.core.model.Platform
import com.schedule.rachelding.ui.common.CdsSheetHandle
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.theme.cds.*

/** 快递首页只展示取件信息；指定运单查询和物流详情按需打开，互不挤占首屏。 */
@Composable
fun ExpressScreen(
    onOpenPlatformCode: (Platform) -> Unit = {},
    viewModel: ExpressViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = AppGraph.expressFactory()),
) {
    val ui by viewModel.ui.collectAsState()
    var showLookup by remember { mutableStateOf(false) }
    var messageId by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<PickupEntry?>(null) }
    var deleting by remember { mutableStateOf<SmsCodeExtractor.SmsPickup?>(null) }
    val context = LocalContext.current
    val smsOn = ExpressSettings.smsEnabled(context)
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) viewModel.scanInbox() }

    // LifecycleRegistry also sends ON_START when an already-started tab becomes visible.
    // Dialogs, SMS results, list recomposition and detail sheets must not sync again.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(viewModel, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) viewModel.refresh()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel, smsOn) {
        viewModel.loadSmsPickups()
        if (smsOn && !SmsCodeExtractor.hasReadSmsPermission(context)) {
            permission.launch(android.Manifest.permission.READ_SMS)
        }
    }
    PickupBoard(
        ui = ui,
        onRefresh = viewModel::refresh,
        onSearch = { showLookup = true },
        onOpen = { viewModel.loadDetail(it) },
        onMessage = { messageId = it.id },
        onIdentity = onOpenPlatformCode,
        onConfirm = { confirm = it },
        onDelete = { deleting = it },
    )

    LaunchedEffect(ui.detailFor?.id) { if (ui.detailFor != null) showLookup = false }
    if (showLookup && ui.detailFor == null) {
        LookupSheet(ui, viewModel) {
            showLookup = false
            viewModel.clearSearch()
        }
    }
    ui.detailFor?.let { item ->
        // The list can arrive before the timeline. Re-read only the local tracks
        // when that in-progress sync ends, without starting another order pull.
        var wasSyncing by remember(item.id) { mutableStateOf(false) }
        LaunchedEffect(item, ui.loading) {
            if ((wasSyncing && !ui.loading) ||
                (!ui.loading && !ui.detailLoading && ui.detail == null && ui.detailError == null)
            ) viewModel.loadDetail(item)
            wasSyncing = ui.loading
        }
        PickupDetailSheet(
            item = item,
            ui = ui,
            onRetry = { viewModel.loadDetail(item, force = true) },
            onDismiss = viewModel::dismissDetail,
        )
    }
    messageId?.let { id ->
        ui.smsPickups.firstOrNull { it.id == id && id !in ui.smsPickedIds }?.let { sms ->
            MessageProofSheet(sms, onDismiss = { messageId = null })
        }
    }
    confirm?.let { entry ->
        val name = when (entry) {
            is PickupEntry.Parcel -> entry.item.summary.displayValue() ?: entry.item.carrierLabel()
            is PickupEntry.Message -> entry.sms.carrier.displayValue() ?: "短信取件码"
        }
        ConfirmParcelAction("确认取件", "「$name」将移入已完成。仅在本机标记，不代替驿站出库，也不会在购物平台确认收货。", "确认取件",
            onDismiss = { confirm = null },
            onConfirm = {
                when (entry) {
                    is PickupEntry.Parcel -> viewModel.markPicked(entry.item)
                    is PickupEntry.Message -> viewModel.markSmsPicked(entry.sms.id)
                }
                confirm = null
            },
        )
    }
    deleting?.let { sms ->
        ConfirmParcelAction("删除取件记录？", "仅删除本机提取的这条记录，不删除原短信。", "删除",
            onDismiss = { deleting = null },
            onConfirm = { viewModel.deleteSmsPickup(sms.id); deleting = null },
        )
    }
}

@Composable
private fun ConfirmParcelAction(
    title: String,
    message: String,
    action: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CdsSurface.s2,
        title = { Text(title, color = CdsText.primary, fontWeight = FontWeight.Bold) },
        text = { Text(message, color = CdsText.secondary) },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        confirmButton = { Button(onClick = onConfirm) { Text(action) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LookupSheet(ui: ExpressUiState, viewModel: ExpressViewModel, onDismiss: () -> Unit) {
    var waybillInput by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CdsSurface.s2,
        dragHandle = { CdsSheetHandle() },
    ) {
        SyncSystemBarIcons()
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("运单号查询", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = CdsText.primary)
                LifeIconAction(onClick = onDismiss) { Icon(Icons.Filled.Close, "关闭查询", tint = CdsText.secondary) }
            }
            Text("在已同步的订单中查找，未找到时会刷新已绑定的平台。", color = CdsText.secondary,
                fontSize = CdsType.bodySm, modifier = Modifier.padding(bottom = CdsSpace.sm))
            CdsCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ExpressField(
                        value = waybillInput,
                    onValueChange = { waybillInput = it.take(80) },
                        placeholder = "运单号",
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(CdsSpace.sm))
                    Button(
                        onClick = {
                            viewModel.lookupByTrackingNo(waybillInput)
                        },
                        enabled = waybillInput.isNotBlank() && !ui.searching,
                    ) {
                        if (ui.searching) {
                            CircularProgressIndicator(
                                Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Filled.Search, null, Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("查询")
                    }
                }

                ui.searchNotice?.let { notice ->
                    Spacer(Modifier.height(CdsSpace.md))
                    Text(notice, fontSize = CdsType.bodySm, color = CdsText.secondary)
                }
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

/** 紧凑的单号输入框。 */
@Composable
private fun ExpressField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(CdsRadius.lg)
    Box(
        modifier
            .height(44.dp)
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

@Composable
internal fun ExpressListSkeleton() {
    Column(
        Modifier.fillMaxWidth().padding(top = CdsSpace.md),
        verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
    ) {
        repeat(3) {
            CdsCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CdsSkeleton(48.dp, Modifier.size(48.dp), radius = CdsRadius.lg)
                    Spacer(Modifier.width(CdsSpace.sm))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
                        CdsSkeleton(14.dp, Modifier.fillMaxWidth(0.55f))
                        CdsSkeleton(12.dp, Modifier.fillMaxWidth(0.8f))
                    }
                }
                Spacer(Modifier.height(CdsSpace.sm))
                CdsSkeleton(12.dp, Modifier.fillMaxWidth(0.35f))
            }
        }
    }
}

/** 取件码、运单号和订单编号都按敏感内容复制；不再把号码显示在 Toast 里。 */
@Composable
internal fun rememberCopy(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { text: String ->
            val clip = ClipData.newPlainText("快递信息", text)
            if (Build.VERSION.SDK_INT >= 24) {
                clip.description.extras = PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
            }
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
            if (Build.VERSION.SDK_INT < 33) {
                android.widget.Toast.makeText(context, "已复制", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
}
