package com.schedule.rachelding.ui.life

import com.schedule.rachelding.ui.theme.cds.LifeIconAction


import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.TextureView
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.schedule.rachelding.ui.common.CdsDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val permission = Manifest.permission.CAMERA

@Composable
internal fun DeviceScanDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun allowed() = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    var active by remember { mutableStateOf(lifecycle.currentState == Lifecycle.State.RESUMED) }
    var granted by remember { mutableStateOf(allowed()) }
    val activity = LocalActivity.current
    fun canExplain() = activity?.shouldShowRequestPermissionRationale(permission) == true
    // On a later visit after denial, leave the photo picker usable without a new prompt.
    var asked by rememberSaveable { mutableStateOf(canExplain()) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // No QR, photos or device numbers in a Bundle, the clipboard or the quick-app store.
    var result by remember { mutableStateOf<DeviceResult?>(null) }
    var cameraFailed by remember { mutableStateOf(false) }
    var cameraPaused by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }

    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        choosing = false
        if (uri != null) {
            reading = true
            error = null
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    runCatching { readDeviceImage(context.contentResolver, uri) }.getOrNull()
                }
                reading = false
                result = decoded
                if (decoded == null) error = "没有读到二维码，请选择清晰的设备码照片。"
            }
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = allowed()
                active = true
            } else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                active = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(active, asked) {
        if (active && !granted && !asked) {
            asked = true
            runCatching { request.launch(permission) }
                .onFailure { error = "无法申请相机权限，可以从相册选择设备码。" }
        }
    }

    val current = result
    val primary = CdsButtonVariant.Primary
    val reset: () -> Unit = {
        result = null
        error = null
        cameraFailed = false
        cameraPaused = false
    }
    CdsDialog(
        onDismissRequest = onClose,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("扫一扫", modifier = Modifier.weight(1f))
                LifeIconAction(onClick = onClose) { Icon(CdsIcons.Close, "关闭扫一扫", tint = CdsText.secondary) }
            }
        },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
                when {
                    current != null -> ScanSummary(current)
                    reading -> Box(Modifier.fillMaxWidth().height(120.dp), Alignment.Center) {
                        CircularProgressIndicator(color = CdsBrand.ink)
                    }
                    else -> {
                        if (!granted || cameraFailed || cameraPaused) {
                            Column(
                                Modifier.fillMaxWidth().clip(CdsRadius.shapeXxl)
                                    .background(CdsBrand.soft).padding(CdsSpace.xl),
                                verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(CdsIcons.QrCodeScanner, null, Modifier.size(44.dp), CdsBrand.ink)
                                Text(if (!granted) "需要相机权限才能扫码" else if (cameraPaused) "扫码已暂停" else "相机暂不可用",
                                    color = CdsText.primary, fontSize = CdsType.title, fontWeight = FontWeight.SemiBold)
                                Text("也可以从相册选择一张设备码照片。", color = CdsText.secondary)
                            }
                        } else if (active && !choosing) {
                            Finder(
                                onRead = { if (!choosing && !reading && active && result == null) {
                                    result = it
                                    error = null
                                } },
                                onError = { cameraFailed = true },
                                onIdle = { cameraPaused = true },
                            )
                        }
                        Text("对准胖乖生活设备码", fontSize = CdsType.title, color = CdsText.primary,
                            fontWeight = FontWeight.SemiBold)
                        Text("洗烘、饮水、淋浴、吹风均可扫码，无需先选设备。", color = CdsText.secondary,
                            fontSize = CdsType.body)
                    }
                }
                error?.let { Text(it, color = CdsText.primary, fontSize = CdsType.body) }
            }
        },
        dismissButton = {
            if (current != null) {
                CdsDialogButton("重新扫描", reset, enabled = !opening)
            } else {
                CdsButton("相册", {
                    choosing = true
                    runCatching {
                        photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }.onFailure {
                        choosing = false
                        error = "无法打开系统相册，请使用相机扫码。"
                    }
                }, Modifier.heightIn(min = 48.dp), variant = CdsButtonVariant.Secondary,
                    enabled = !choosing && !reading, icon = CdsIcons.PhotoLibrary)
            }
        },
        confirmButton = {
            when {
                current is DeviceResult.Link -> CdsDialogButton("打开设备页", {
                    if (!opening) {
                        opening = true
                        if (openDevice(context, current)) onClose() else {
                            opening = false
                            error = "没有可打开设备页的应用，请检查浏览器或使用胖乖生活扫码。"
                        }
                    }
                }, variant = primary, enabled = !opening)
                current === DeviceResult.IdentifierOnly -> CdsDialogButton("打开胖乖生活", {
                    if (openOfficialScannerFallback(context)) onClose()
                    else error = "未安装胖乖生活，请改扫含完整链接的设备码。"
                }, variant = primary)
                current != null || reading -> CdsDialogButton("关闭", onClose)
                !granted && canExplain() -> CdsDialogButton("允许相机", {
                    runCatching { request.launch(permission) }
                        .onFailure { error = "无法申请相机权限，可以从相册选择设备码。" }
                }, variant = primary)
                !granted -> CdsDialogButton("去设置", {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)))
                    }.onFailure { error = "请在系统设置中允许 SchedR-Pro 使用相机。" }
                }, variant = primary)
                cameraPaused -> CdsDialogButton("继续扫码", reset, variant = primary)
                cameraFailed -> CdsDialogButton("重试", reset, variant = primary)
                else -> CdsDialogButton("取消", onClose, variant = CdsButtonVariant.Ghost)
            }
        },
    )
}

@Composable
private fun ScanSummary(current: DeviceResult) {
    val (title, body) = when (current) {
        is DeviceResult.Link -> "胖乖生活 · 设备码" to
            "请在胖乖生活页面核对设备、模式和费用。扫码本身不会下单。"
        DeviceResult.IdentifierOnly -> "只读到设备编号" to
            "编号不是设备链接。请对准机身完整二维码，或打开胖乖生活后再扫。"
        DeviceResult.Multiple -> "画面里有多个二维码" to "请靠近要用的设备，一次只扫一个码。"
        DeviceResult.Unsupported -> "不是可打开的设备码" to "请扫描胖乖生活机身上的设备码，不要扫登录码或付款码。"
    }
    Column(Modifier.fillMaxWidth().clip(CdsRadius.shapeXxl).background(CdsBrand.soft).padding(CdsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
        Icon(if (current is DeviceResult.Link) CdsIcons.CheckCircle else CdsIcons.Info,
            null, Modifier.size(28.dp), CdsBrand.ink)
        Text(title, color = CdsText.primary, fontSize = CdsType.titleLg, fontWeight = FontWeight.SemiBold)
        if (current is DeviceResult.Link) Text("尾号 ${current.tail}  ·  ${current.host}",
            color = CdsBrand.ink, fontSize = CdsType.body)
    }
    Text(body, fontSize = CdsType.body, color = CdsText.secondary)
}

@Composable
private fun Finder(onRead: (DeviceResult) -> Unit, onError: () -> Unit, onIdle: () -> Unit) {
    val latestRead by rememberUpdatedState(onRead)
    val latestError by rememberUpdatedState(onError)
    var ready by remember { mutableStateOf(false) }
    var hasLight by remember { mutableStateOf(false) }
    var lit by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<DeviceCamera?>(null) }
    DisposableEffect(Unit) {
        onDispose { camera?.close() }
    }
    LaunchedEffect(ready) {
        if (!ready) {
            kotlinx.coroutines.delay(8_000)
            if (!ready) latestError()
        } else {
            // A forgotten dialog must not keep the camera and torch alive indefinitely.
            kotlinx.coroutines.delay(90_000)
            onIdle()
        }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(CdsRadius.shapeXxl).background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { target ->
                    val source = DeviceCamera(ctx, { latestRead(it) },
                        { flash -> hasLight = flash; ready = true }, { latestError() })
                    camera = source
                    source.attach(target)
                }
            },
            modifier = Modifier.matchParentSize(),
        )
        if (!ready) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        Canvas(Modifier.matchParentSize()) {
            val stroke = 3.dp.toPx()
            val arm = 24.dp.toPx()
            val edge = size.minDimension * .09f
            for (right in listOf(false, true)) for (bottom in listOf(false, true)) {
                val x = if (right) size.width - edge else edge
                val y = if (bottom) size.height - edge else edge
                val dx = if (right) -arm else arm
                val dy = if (bottom) -arm else arm
                drawLine(Color.White, Offset(x, y), Offset(x + dx, y), stroke, StrokeCap.Round)
                drawLine(Color.White, Offset(x, y), Offset(x, y + dy), stroke, StrokeCap.Round)
            }
        }
        if (hasLight) LifeIconAction(
            onClick = {
                lit = !lit
                camera?.toggleTorch(lit)
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = CdsSpace.sm)
                .background(Color.Black.copy(alpha = .56f), CircleShape),
        ) {
            Icon(if (lit) CdsIcons.FlashOff else CdsIcons.FlashOn,
                if (lit) "关手电筒" else "开手电筒", tint = Color.White)
        }
    }
}
