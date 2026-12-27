package com.aggapp.app.ui

import com.schedule.rachelding.ui.common.lifeTouch

import com.schedule.rachelding.ui.theme.LifeLook
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aggapp.app.sms.SmsCodeExtractor.SmsPickup
import com.aggapp.core.model.ExpressItem
import com.aggapp.core.model.ExpressStatus
import com.aggapp.core.model.TrackPoint
import com.schedule.rachelding.ui.common.CdsSheetHandle
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.cds.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickupDetailSheet(
    item: ExpressItem,
    ui: ExpressUiState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val parcels by ParclyEngine.state.collectAsState()
    val synced = parcels.packages[item.id]
    val detail = ui.detail
    val courier = item.carrierLabel(detail?.courier)
    val waybill = detail?.trackingNo.displayValue() ?: item.trackingNo.displayValue()
    val order = (detail?.orderNo.displayValue() ?: item.orderNo.displayValue())?.takeIf { it != waybill }
    val title = detail?.goodsName.displayValue() ?: item.summary.displayValue() ?: courier
    val pending = item.status == ExpressStatus.WAIT_PICKUP
    val status = when {
        pending -> item.stationShortName ?: item.stateLabel
        item.status == ExpressStatus.PICKED -> item.stateLabel
        else -> detail?.statusDesc.displayValue() ?: item.stateLabel
    }
    val contact = remember(item, detail) { pickupContact(item, detail) }
    val tracks = remember(detail) { detail?.tracks.orEmpty().visibleTracks() }
    val copy = rememberCopy()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CdsSurface.s2,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { CdsSheetHandle() },
    ) {
        SyncSystemBarIcons()
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * .845f).dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
        ) {
            if (waybill != null) {
                item("waybill") {
                    ReferenceRow(courier.takeUnless { it == "快递包裹" } ?: "运单号", waybill, true, copy)
                }
            }
            if (order != null) {
                item("order") { ReferenceRow("订单编号", order, false, copy) }
            }
            item("product") {
                Column(
                    Modifier.fillMaxWidth().clip(LifeLook.inset).background(CdsSurface.s1).padding(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ParcelImage(detail?.goodsImage.displayValue() ?: item.imageUrl, 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PlatformChip(item.platform)
                                Spacer(Modifier.width(7.dp))
                                Text(title, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, color = CdsText.primary)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(status, fontSize = 13.sp, lineHeight = 17.sp, color = CdsText.secondary)
                        }
                    }
                    val footer = listOfNotNull(
                        item.stationAddress.displayValue()?.takeIf { !pending && it != status },
                        detail?.fromTo.displayValue(),
                        detail?.sender.displayValue()?.let { "寄 $it" },
                        detail?.receiver.displayValue()?.let { "收 $it" },
                    ).distinct().joinToString(" · ")
                    if (footer.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(footer, fontSize = 13.sp, lineHeight = 19.sp, color = CdsText.secondary)
                    }
                }
            }
            if (pending) {
                item("proof") {
                    PickupProof(item.station, item.stationAddress, item.pickupCode, contact, copy)
                }
            }
            if (synced != null) item("parcel-actions") { SyncedParcelActions(synced, onDismiss) }
            item("history") {
                Spacer(Modifier.height(16.dp))
                Spacer(Modifier.fillMaxWidth().height(.5.dp).background(CdsBorder.normal))
                Text("物流跟踪轨迹", Modifier.semantics { heading() }.padding(vertical = 16.dp),
                    fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = CdsText.primary)
            }
            when {
                ui.detailLoading -> item("loading") { DetailSkeleton() }
                tracks.isEmpty() -> item("empty") {
                    val notice = when {
                        item.shippingPhase == "pendingShipment" -> "等待商家发货，暂时没有物流轨迹"
                        ui.loading -> "正在同步物流轨迹…"
                        else -> ui.detailError ?: "平台暂未提供物流轨迹"
                    }
                    Text(notice, color = CdsText.secondary,
                        fontSize = 14.sp, lineHeight = 21.sp)
                    if (waybill != null && !ui.loading) {
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = onRetry) { Text("重试") }
                    }
                }
                else -> itemsIndexed(tracks) { index, point ->
                    TrackingRow(point, first = index == 0, last = index == tracks.lastIndex)
                }
            }
        }
    }
}

@Composable
private fun ReferenceRow(label: String, value: String, waybill: Boolean, copy: (String) -> Unit) {
    val green = if (IsDark) pickupGreen() else Color(0xFF248161)
    val role = if (waybill) "运单号" else "订单编号"
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CdsSurface.s1)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (waybill) {
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(green.copy(alpha = .12f)),
                contentAlignment = Alignment.Center) {
                Icon(CdsIcons.LocalShipping, null, Modifier.size(16.dp), tint = green)
            }
        } else {
            Icon(CdsIcons.Receipt, null, Modifier.size(16.dp), tint = CdsText.secondary)
        }
        Spacer(Modifier.width(8.dp))
        val labelStyle = SpanStyle(color = if (waybill) green else CdsText.primary, fontWeight = FontWeight.Bold)
        val numberStyle = SpanStyle(color = CdsText.primary, fontWeight = if (waybill) FontWeight.SemiBold else FontWeight.Normal)
        // 通常同一行；长编号或大字体时把完整编号放到下一行，不截断，也不缩小系统字体。
        BoxWithConstraints(Modifier.weight(1f)) {
            val fontScale = LocalDensity.current.fontScale
            val width = (label.length + 1) * 13 + value.length * 7.8
            val inline = width * fontScale <= maxWidth.value
            val text = buildAnnotatedString {
                withStyle(labelStyle) { append("$label：") }
                if (!inline) append('\n')
                withStyle(numberStyle) { append(value) }
            }
            Text(text, fontSize = 13.sp, lineHeight = 19.sp)
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.heightIn(min = 40.dp).widthIn(min = 44.dp)
                .semantics { contentDescription = "复制$role" }
                .lifeTouch().clickable(role = Role.Button, onClickLabel = "复制$role") { copy(value) },
            contentAlignment = Alignment.Center,
        ) {
            Text("复制", Modifier.clip(RoundedCornerShape(7.dp)).background(CdsSurface.s2)
                .border(.8.dp, CdsBorder.normal, RoundedCornerShape(7.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CdsText.primary)
        }
    }
    Spacer(Modifier.height(10.dp))
}

/** 未关联平台运单的本地短信只展示已有凭证，不向任何平台发起查询。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageProofSheet(sms: SmsPickup, onDismiss: () -> Unit) {
    val copy = rememberCopy()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CdsSurface.s2,
        dragHandle = { CdsSheetHandle() },
    ) {
        SyncSystemBarIcons()
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(sms.carrier.displayValue() ?: "本机短信", fontWeight = FontWeight.Bold,
                fontSize = 18.sp, color = CdsText.primary)
            PickupProof(sms.station, null, sms.code, null, copy)
            Text("本机短信未关联平台运单，无法显示物流轨迹。", Modifier.padding(vertical = 14.dp),
                fontSize = 13.sp, color = CdsText.secondary)
        }
    }
}

/** 取件凭证直接来自所点包裹。轨迹尚在加载或请求失败时，取件码依旧可以使用。 */
@Composable
private fun PickupProof(
    stationName: String,
    address: String?,
    pickupCode: String?,
    contact: PhoneSpan?,
    copy: (String) -> Unit,
) {
    val context = LocalContext.current
    val blue = CdsBrand.ink
    val panel = LifeLook.inset
    val code = pickupCode.pickupNumber()
    val station = stationName.displayValue()
    Spacer(Modifier.height(11.dp))
    Column(
        Modifier.fillMaxWidth().clip(panel)
            .background(CdsBrand.soft)
            .border(.9.dp, blue.copy(alpha = .25f), panel).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Text("取件凭证", Modifier.semantics { heading() }, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = blue)
        if (station != null) {
            Text(station, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = CdsText.primary)
        }
        address.displayValue()?.takeIf { it != station }?.let {
            Text(it, fontSize = 12.sp, lineHeight = 16.sp, color = CdsText.secondary)
        }
        if (contact != null) {
            val pill = RoundedCornerShape(50)
            Row(
                Modifier.fillMaxWidth().clip(pill).background(CdsSurface.s2)
                    .border(.8.dp, blue.copy(alpha = .30f), pill)
                    .lifeTouch().clickable(role = Role.Button, onClickLabel = "打开拨号盘") { openDialer(context, contact) }
                    .heightIn(min = 39.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Phone, null, Modifier.size(16.dp), tint = blue)
                Spacer(Modifier.width(5.dp))
                Text("联系电话 ${contact.display}", fontSize = 14.sp, lineHeight = 19.sp,
                    color = blue, fontWeight = FontWeight.Bold)
            }
        }
        if (code != null) {
            CodeButton(code, Modifier.widthIn(min = 210.dp), copy, large = true)
        } else {
            Text(pickupCode.displayValue() ?: "平台尚未提供取件码", color = CdsText.secondary, fontSize = 14.sp)
        }
    }
}

// 仅打开系统拨号器，不申请通话权限，不自动拨出。
private fun openDialer(context: Context, phone: PhoneSpan) {
    val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone.dial, null))
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "未找到可用的拨号应用", Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, "系统不允许打开拨号应用", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun TraceMessage(message: String, foreground: Color) {
    val context = LocalContext.current
    val link = if (IsDark) CdsBrand.ink else Color(0xFF216AC7)
    val content = remember(message, context, link) {
        buildAnnotatedString {
            append(message)
            phoneSpans(message).forEach { phone ->
                addLink(
                    LinkAnnotation.Clickable(
                        tag = "telephone-${phone.range.first}",
                        styles = TextLinkStyles(style = SpanStyle(
                            color = link, textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Bold,
                        )),
                        linkInteractionListener = { openDialer(context, phone) },
                    ),
                    start = phone.range.first,
                    end = phone.range.last + 1,
                )
            }
        }
    }
    Text(content, fontSize = 14.sp, lineHeight = 22.sp, color = foreground)
}

/** 保留平台返回的轨迹顺序和时间，只绘制视口附近的记录。 */
@Composable
private fun TrackingRow(point: TrackPoint, first: Boolean, last: Boolean) {
    val green = if (IsDark) pickupGreen() else Color(0xFF248161)
    val line = CdsBorder.normal
    val name = point.opName.displayValue()
    val time = point.opTime.displayValue()
    val message = point.description.displayValue()?.takeUnless { it == name }
    Row(
        Modifier.fillMaxWidth().drawBehind {
            val x = 10.dp.toPx()
            val y = 11.dp.toPx()
            if (!first) drawLine(line, Offset(x, 0f), Offset(x, y), 1.5.dp.toPx())
            if (!last) drawLine(line, Offset(x, y), Offset(x, size.height), 1.5.dp.toPx())
        },
    ) {
        Box(Modifier.size(20.dp).padding(top = 2.dp), contentAlignment = Alignment.Center) {
            if (first) Box(Modifier.size(18.dp).clip(CircleShape).background(green.copy(alpha = .18f)))
            Box(Modifier.size(if (first) 10.dp else 8.dp).clip(CircleShape).background(if (first) green else CdsText.muted))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(bottom = 22.dp)) {
            if (name != null || time != null) {
                val heading = buildAnnotatedString {
                    if (name != null) withStyle(SpanStyle(fontWeight = FontWeight.Bold,
                        color = if (first) green else CdsText.primary)) { append(name) }
                    if (time != null) {
                        if (name != null) append("   ")
                        withStyle(SpanStyle(fontWeight = if (first) FontWeight.Bold else FontWeight.Normal,
                            color = if (first) green else CdsText.secondary)) { append(time) }
                    }
                }
                Text(heading, fontSize = 14.sp, lineHeight = 21.sp)
                if (message != null) Spacer(Modifier.height(5.dp))
            }
            if (message != null) TraceMessage(message, if (first) green else CdsText.primary)
        }
    }
}

/** 加载中骨架屏（轨迹区占位）：高度与落地后的轨迹行一致，加载完不跳。 */
@Composable
private fun DetailSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
        repeat(4) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CdsSkeleton(9.dp, Modifier.size(9.dp), radius = CdsRadius.pill)
                Spacer(Modifier.width(CdsSpace.sm))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CdsSpace.xs)) {
                    CdsSkeleton(13.dp, Modifier.fillMaxWidth(0.4f))
                    CdsSkeleton(12.dp, Modifier.fillMaxWidth(0.75f))
                }
            }
        }
    }
}
