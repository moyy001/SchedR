package com.aggapp.app.ui

import com.schedule.rachelding.ui.common.lifeTouch

import com.schedule.rachelding.ui.theme.LifeLook
import com.schedule.rachelding.ui.theme.LifeRoundAction
import com.schedule.rachelding.ui.theme.LifeTile
import com.schedule.rachelding.ui.theme.cds.CdsSegmented
import com.schedule.rachelding.ui.theme.cds.CdsButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonSize
import androidx.compose.material.icons.filled.QrCode2
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.rotate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aggapp.app.ui.theme.Brand
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.common.emilEnter
import com.schedule.rachelding.ui.common.rememberEmilEnter
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.aggapp.core.model.Platform
import com.aggapp.core.model.CodeType
import com.schedule.rachelding.data.pickup.IdentityCode as OfficialIdentity

/** 从 Compose Context 找到宿主 Activity（全屏亮码改横屏/亮度用） */
fun android.content.Context.findActivity(): android.app.Activity? {
    var ctx = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is android.app.Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun IdCodeScreen(vm: MainViewModel, onManage: (Platform) -> Unit) {
    val state by vm.state.collectAsState()
    val parcels by ParclyEngine.state.collectAsState()
    val context = LocalContext.current
    val platforms = parcelPlatforms

    // 双击全屏显示当前平台身份码（单击全屏任意处退出）
    var fullscreen by remember { mutableStateOf(false) }
    // 全屏显示全部平台身份码（「全部平台码」按钮进入）
    var showAllCodes by remember { mutableStateOf(false) }

    // 淘宝账号菜鸟档案未激活（waybill-5026）→ 引导弹窗
    if (state.needCainiaoActivate) {
        CainiaoActivateDialog(
            onDismiss = { vm.dismissCainiaoActivate() },
            onNeverShow = { vm.neverShowCainiaoActivate() },
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> vm.setVisible(true)
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    fullscreen = false
                    showAllCodes = false
                    vm.setVisible(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            vm.setVisible(false)
        }
    }
    // Images are temporary. Avoid exposing a live station code in Recents.
    val window = remember(context) { context.findActivity()?.window }
    DisposableEffect(window) {
        val flag = android.view.WindowManager.LayoutParams.FLAG_SECURE
        val added = window != null && (window.attributes.flags and flag) == 0
        if (added) window?.addFlags(flag)
        onDispose { if (added) window?.clearFlags(flag) }
    }
    androidx.compose.runtime.LaunchedEffect(showAllCodes) { vm.setShowAll(showAllCodes) }
    androidx.compose.runtime.LaunchedEffect(parcels.bindings, parcels.boundAt) {
        showAllCodes = false
        fullscreen = false
    }

    AggPage(
        title = "身份码",
        subtitle = "取件时出示 · 双击身份码可放大",
        action = {
            if (state.loading) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                }
            } else {
                LifeRoundAction(Icons.Filled.Refresh, "刷新", { vm.refreshAll(force = true) })
            }
        },
    ) { pagePad ->
        PullToRefreshBox(
            isRefreshing = state.loading,
            onRefresh = { vm.refreshAll(force = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = pagePad.calculateBottomPadding()),
            ) {
                CdsSegmented(
                    items = platforms.map { it.label },
                    selectedIndex = platforms.indexOf(state.selected).coerceAtLeast(0),
                    onSelect = { vm.select(platforms[it]) },
                )
                Spacer(Modifier.height(14.dp))
                val code = state.codes[state.selected]
                if (code == null) {
                    Card(
                        Modifier.fillMaxWidth(),
                        shape = LifeLook.panel,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 230.dp).padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val selected = state.selected
                            val binding = parcels.status(selected)
                            val manage = binding == Binding.NONE || binding == Binding.RELOGIN
                            Column(
                              Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                              horizontalAlignment = Alignment.CenterHorizontally,
                              verticalArrangement = Arrangement.spacedBy(12.dp),
                           ) {
                             LifeTile(Icons.Filled.QrCode2, LifeLook.blue, size = 48.dp)
                                Text(
                                    when {
                                        parcels.startupError -> "快递服务暂不可用"
                                        !parcels.ready -> "正在读取快递账号…"
                                        binding == Binding.NONE -> "尚未登录${selected.label}"
                                        binding == Binding.RELOGIN -> "${selected.label}登录已失效"
                                        state.loading -> "正在获取${selected.label}身份码…"
                                        else -> state.issues[selected] ?: "暂未获取到身份码"
                                    },
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                if (parcels.ready && manage) {
                                    Text(
                                        "在「我的」登录一次，包裹和身份码共用",
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                  CdsButton("前往我的", { onManage(selected) },
                                      Modifier.fillMaxWidth(), size = CdsButtonSize.LG)
                                } else if (parcels.startupError || (parcels.ready && !state.loading)) {
                                    TextButton(
                                        onClick = {
                                            if (parcels.startupError) ParclyEngine.enter(context)
                                            else vm.refreshAll(force = true)
                                        },
                                    ) { Text("重试") }
                                    // Explicit fallback only. No tokens or identifiers leave this app.
                                    if (selected == Platform.TAOBAO && selected in state.issues &&
                                        OfficialIdentity.installed(context, OfficialIdentity.PKG_TAOBAO)) {
                                        TextButton( onClick = {
                                            if (!OfficialIdentity.openTaobao(context)) {
                                                android.widget.Toast.makeText(
                                                    context, "请到淘宝的菜鸟驿站页面出示身份码",
                                                    android.widget.Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        }) { Text("打开淘宝身份码") }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth()) {
                        // ===== 身份码大卡 =====
                        Card(
                            Modifier
                                .fillMaxWidth()
                                .emilEnter(rememberEmilEnter(1, "codecard"))
                                .pointerInput(code.content) {
                                    detectTapGestures(
                                        onTap = { vm.refreshAll(force = true) },
                                        onDoubleTap = { fullscreen = true },
                                    )
                                },
                        shape = LifeLook.panel,
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp, horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                val accent = Brand.PlatformColor[state.selected] ?: Brand.Indigo
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier
                                            .size(10.dp)
                                            .background(accent, CircleShape),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        state.selected.label,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1A1B23),
                                    )
                                }
                                Spacer(Modifier.height(16.dp))

                                val qr = code.type == CodeType.QR
                                // Taobao/Cainiao returns a QR payload. The original
                                // app also exposed that same payload as CODE128, so
                                // keep the QR and add the compatible barcode below it.
                                val legacyBarcode = legacyBarcodeFor(code)
                                IdentityImage(
                                    code = code,
                                    modifier = if (qr) {
                                        Modifier.widthIn(max = 284.dp).fillMaxWidth().aspectRatio(1f)
                                    } else {
                                        Modifier.fillMaxWidth().aspectRatio(10f / 3f)
                                    },
                                )
                                if (legacyBarcode != null) {
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        "条形码",
                                        fontSize = 12.sp,
                                        color = com.schedule.rachelding.ui.theme.cds.CdsText.secondary,
                                    )
                                    Spacer(Modifier.height(5.dp))
                                    IdentityImage(
                                        code = legacyBarcode,
                                        modifier = Modifier.fillMaxWidth().aspectRatio(10f / 3f),
                                    )
                                }
                                if (!qr || legacyBarcode != null) {
                                    Spacer(Modifier.height(16.dp))
                                    Text(
                                        code.content,
                                        fontSize = 20.sp,
                                        letterSpacing = 3.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1A1B23),
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    // 倒计时徽章：局部 collect，秒跳只重组这一小块
                                    CountdownBadge(vm)
                                    Box(
                                        Modifier
                                            .height(28.dp)
                                            .background(
                                                com.schedule.rachelding.ui.theme.cds.CdsSurface.s1,
                                                RoundedCornerShape(50),
                                            )
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            "单击刷新 · 双击全屏",
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            color = com.schedule.rachelding.ui.theme.cds.CdsText.secondary,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        // ===== 快捷操作行 =====
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.emilEnter(rememberEmilEnter(2, "actions")),
                        ) {
                            com.schedule.rachelding.ui.theme.cds.CdsButton(
                                text = "全屏亮码",
                                onClick = { fullscreen = true },
                                icon = Icons.Outlined.Fullscreen,
                                size = com.schedule.rachelding.ui.theme.cds.CdsButtonSize.LG,
                                variant = com.schedule.rachelding.ui.theme.cds.CdsButtonVariant.Primary,
                                modifier = Modifier.weight(1f),
                            )
                            com.schedule.rachelding.ui.theme.cds.CdsButton(
                                text = "全部平台码",
                                onClick = { showAllCodes = true },
                                icon = Icons.Filled.GridView,
                                size = com.schedule.rachelding.ui.theme.cds.CdsButtonSize.LG,
                                variant = com.schedule.rachelding.ui.theme.cds.CdsButtonVariant.Secondary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }

    // The full grid reuses each account's active parcel login.
    if (showAllCodes && (state.codes.isNotEmpty() || state.pending.isNotEmpty())) {
        Dialog(
            onDismissRequest = { showAllCodes = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(Unit) { detectTapGestures(onTap = { showAllCodes = false }) }
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state.loading) {
                    CircularProgressIndicator(Modifier.padding(12.dp), color = Color.White)
                }
                // Leave as much room as possible for active accounts, especially square QR codes.
                platforms.filter { it in state.codes || it in state.pending || it in state.issues }.forEach { p ->
                    val code = state.codes[p]
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            p.label,
                            fontSize = 15.sp,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                        if (code != null) {
                            val displayCode = legacyBarcodeFor(code) ?: code
                            IdentityImage(
                                code = displayCode,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 4.dp),
                            )
                            if (displayCode.type == CodeType.BARCODE) {
                                Text(
                                    displayCode.content,
                                    fontSize = 13.sp,
                                    letterSpacing = 2.sp,
                                    color = Color.White,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text(
                                    when {
                                        p in state.pending -> "获取中…"
                                        parcels.status(p) == Binding.NONE -> "未绑定"
                                        parcels.status(p) == Binding.RELOGIN -> "登录已失效"
                                        else -> state.issues[p] ?: "暂无身份码"
                                    },
                                    fontSize = 13.sp,
                                    color = Color.Gray,
                                )
                            }
                        }
                    }
                }
                Text("单击屏幕退出", fontSize = 13.sp, color = Color.Gray)
            }
        }
    }

    // ===== 全屏身份码：二维码保持正方形，条形码沿屏幕长边显示 =====
    if (fullscreen && state.codes[state.selected] != null) {
        val code = state.codes[state.selected]
        val displayCode = code?.let { legacyBarcodeFor(it) ?: it }
        // 全屏期间最大亮度，退出时恢复原亮度。
        val context = LocalContext.current
        val activity = remember(context) { context.findActivity() }
        DisposableEffect(Unit) {
            if (activity != null) {
                // 亮度：记录原值 → 拉满（BRIGHTNESS_OVERRIDE_FULL = 1f），改的是 window 属性不写系统设置
                val prevBrightness = activity.window.attributes.screenBrightness
                val lp = activity.window.attributes
                lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
                activity.window.attributes = lp
                onDispose {
                    val lp2 = activity.window.attributes
                    lp2.screenBrightness = prevBrightness
                    activity.window.attributes = lp2
                }
            } else {
                onDispose { }
            }
        }
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn),
        ) {
            // 白底黑码：亮码场景白底对比度更高，扫码枪/弱光识别率更好
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .pointerInput(Unit) { detectTapGestures(onTap = { fullscreen = false }) },
                contentAlignment = Alignment.Center,
            ) {
                if (displayCode != null && displayCode.type == CodeType.QR) {
                    // Keep the square upright and its white quiet zone unobstructed.
                    IdentityImage(
                        code = displayCode,
                        enlarged = true,
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                    )
                } else if (displayCode != null) {
                    androidx.compose.foundation.layout.BoxWithConstraints(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val longEdge = if (maxHeight > maxWidth) {
                            Modifier.requiredSize(width = maxHeight, height = maxWidth).rotate(90f)
                        } else {
                            Modifier.fillMaxSize()
                        }
                        Column(
                            modifier = longEdge.padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            IdentityImage(
                                code = displayCode,
                                enlarged = true,
                                modifier = Modifier.fillMaxWidth().weight(1f),
                            )
                            Text(
                                displayCode.content,
                                color = Color(0xFF1A1B23),
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 倒计时徽章：独立 collect MainViewModel.countdown，每秒跳动只重组这一个徽章，
 * 身份码页其余内容（条码/卡片/分段控件）零重组 —— v1.0.10「每秒掉帧一次」的第二根因修复点。
 */
@Composable
private fun CountdownBadge(vm: MainViewModel) {
    val sec by vm.countdown.collectAsState()
    sec?.let {
        Box(
            Modifier
                .height(28.dp)
                .background(com.schedule.rachelding.ui.theme.cds.CdsSurface.s1, RoundedCornerShape(50))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "有效期 ${it / 60}:${(it % 60).toString().padStart(2, '0')}",
                fontSize = 12.sp,
                maxLines = 1,
                color = com.schedule.rachelding.ui.theme.cds.CdsText.secondary,
            )
        }
    }
}

/**
 * 淘宝身份码取码被拒（waybill-5026 手淘用户不存在）引导弹窗：
 * 账号在菜鸟侧无用户档案，提供两个菜鸟驿站页面链接，点击拉起淘宝/浏览器完成激活。
 */
@Composable
private fun CainiaoActivateDialog(onDismiss: () -> Unit, onNeverShow: () -> Unit) {
    val context = LocalContext.current
    val links = listOf(
        "菜鸟驿站·身份码" to
            "https://pages-fast.m.taobao.com/wow/z/uniapp/1011717/last-mile-fe/end-collect-platform/identity-code",
        "菜鸟驿站·学堂" to
            "https://pages-fast.m.taobao.com/wow/z/uniapp/1011717/last-mile-fe/end-collect-platform/school",
    )
    fun open(url: String) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("需要激活菜鸟驿站") },
        text = {
            Column {
                Text("淘宝账号在菜鸟驿站暂无档案，暂无法获取身份码。点击下方链接跳转淘宝，打开一次菜鸟驿站完成激活后，回到本页刷新即可。")
                Spacer(Modifier.height(12.dp))
                for ((label, url) in links) {
                    Text(
                        label,
                        color = com.schedule.rachelding.ui.theme.cds.CdsBrand.fill,
                        fontSize = CdsType.body,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .lifeTouch().clickable { open(url) }
                            .padding(vertical = CdsSpace.xs),
                    )
                }
            }
        },
        confirmButton = {
            CdsDialogButton("我知道了", onClick = onDismiss, variant = CdsButtonVariant.Primary)
        },
        dismissButton = {
            CdsDialogButton("不再展示", onClick = onNeverShow)
        },
    )
}
