package com.aggapp.app.ui

import com.schedule.rachelding.ui.theme.cds.LifeIconAction

import com.schedule.rachelding.ui.common.lifeTouch

import com.schedule.rachelding.ui.theme.LifeHeading
import com.schedule.rachelding.ui.theme.LifeTile
import com.schedule.rachelding.ui.theme.LifeLook
import com.schedule.rachelding.ui.theme.LifeSectionLabel
import com.schedule.rachelding.ui.theme.LifeRoundAction
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aggapp.app.sms.SmsCodeExtractor.SmsPickup
import com.aggapp.core.model.ExpressItem
import com.aggapp.core.model.Platform
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.cds.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import com.aggapp.core.model.ExpressStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun PickupBoard(
    ui: ExpressUiState,
    onRefresh: () -> Unit,
    onSearch: () -> Unit,
    onOpen: (ExpressItem) -> Unit,
    onMessage: (SmsPickup) -> Unit,
    onIdentity: (Platform) -> Unit,
    onConfirm: (PickupEntry) -> Unit,
    onDelete: (SmsPickup) -> Unit,
) {
    val board = remember(ui.stations, ui.inTransit, ui.picked, ui.smsPickups, ui.smsPickedIds) {
        pickupBoard(ui)
    }
    var history by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = history) { history = false }
    val mainList = rememberLazyListState()
    val historyList = rememberLazyListState()
    val groups = if (history) board.completed else board.pending
    val hasSource = ui.loggedInPlatforms.isNotEmpty()
    val collapsed = remember { mutableStateMapOf<String, Boolean>() }
    val unknown = ui.loading || ui.error != null
    fun count(value: Int): String = if (unknown && value == 0) "—" else value.toString()
    val hasActive = board.shipping.isNotEmpty() || board.awaitingDispatch.isNotEmpty()
    LazyColumn(
        Modifier.fillMaxSize().background(CdsSurface.s0).statusBarsPadding().navigationBarsPadding(),
        state = if (history) historyList else mainList,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = AggBottomInset),
    ) {
        item("header") {
            BoardHeader(ui.loading, onRefresh, onSearch)
            Spacer(Modifier.height(12.dp))
            if (!history) {
                PickupSummary(board, ui.loading, hasSource, ui.error != null)
                Spacer(Modifier.height(14.dp))
            }
        }
        if (ui.error != null) {
            item("error") {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(ui.error, Modifier.weight(1f), fontSize = 13.sp, color = CdsText.secondary)
                    if (!ui.loading && !ui.error.contains("需重登")) {
                        TextButton(onClick = onRefresh) { Text("重试") }
                    }
                }
            }
        }
        item("sections") {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                val heading = if (history) "已完成 (${count(board.completedCount)})" else "待取件 (${count(board.pendingCount)})"
                SectionHeading(heading, Modifier.weight(1f))
                Row(
                    Modifier.clip(CircleShape).background(CdsSurface.s2)
                        .lifeTouch().clickable(role = Role.Button) { history = !history }
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (history) "返回取件助手" else "已完成 (${count(board.completedCount)})",
                        fontWeight = FontWeight.Bold, color = CdsBrand.ink, fontSize = 14.sp)
                    if (!history) Icon(CdsIcons.ChevronRight, null, Modifier.size(16.dp), tint = CdsBrand.ink)
                }
            }
        }
        if (history && ui.picked.isNotEmpty()) {
            item("parcel-clear") { ClearCompletedAction() }
        }
        when {
            groups.isEmpty() && !history && hasActive -> Unit // No placeholder above real orders.
            groups.isEmpty() && ui.loading -> item("loading") { ExpressListSkeleton() }
            groups.isEmpty() && history -> item("empty-history") {
                EmptyParcels(true, ui.error != null, onSearch)
            }
            else -> groups.forEach { group ->
                val id = "station:$history:${group.station}"
                val folded = collapsed[id] == true
                item(id, contentType = "station") {
                    StationHeader(group.station, group.entries.size, folded) { collapsed[id] = !folded }
                }
                if (!folded) {
                    items(group.entries, key = { it.key }, contentType = { "parcel" }) { entry ->
                        when (entry) {
                            is PickupEntry.Parcel -> ParcelCard(
                                entry, onOpen = { onOpen(entry.item) },
                                onIdentity = { onIdentity(entry.item.platform) },
                                onConfirm = { onConfirm(entry) },
                            )
                            is PickupEntry.Message -> MessageCard(
                                entry, completed = history,
                                onOpen = { onMessage(entry.sms) },
                                onConfirm = { onConfirm(entry) }, onDelete = { onDelete(entry.sms) },
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
        if (!history) {
            item("shipping") {
                SectionHeading("在途 (${count(board.transitCount)})", Modifier.padding(top = 10.dp, bottom = 12.dp))
            }
            // Parcels travelling to us don't have a pickup station yet.
            items(board.shipping, key = { it.key }, contentType = { "parcel" }) { entry ->
                ParcelCard(entry, { onOpen(entry.item) }, { onIdentity(entry.item.platform) }, {})
                Spacer(Modifier.height(12.dp))
            }
            if (board.awaitingDispatch.isNotEmpty()) {
                item("awaiting") {
                    SectionHeading("待发货 (${board.awaitingDispatch.size})", Modifier.padding(vertical = 12.dp))
                }
                items(board.awaitingDispatch, key = { it.key }, contentType = { "parcel" }) { entry ->
                    ParcelCard(entry, { onOpen(entry.item) }, { onIdentity(entry.item.platform) }, {})
                    Spacer(Modifier.height(12.dp))
                }
            }
            if (!hasActive && !ui.loading) {
                item("empty-main") {
                    if (board.pendingCount == 0) EmptyParcels(false, ui.error != null, onSearch)
                    else if (ui.error == null) Text("暂无在途包裹", color = CdsText.secondary, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun BoardHeader(loading: Boolean, refresh: () -> Unit, search: () -> Unit) {
    LifeHeading(
        title = "取件助手",
        subtitle = SimpleDateFormat("M月d日  EEEE", Locale.CHINA).format(Date()),
    ) {
        if (loading) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = CdsBrand.ink)
            }
        } else {
            LifeRoundAction(Icons.Filled.Refresh, "刷新", refresh)
        }
        LifeRoundAction(CdsIcons.Search, "运单号查询", search)
    }
}

@Composable
private fun PickupSummary(board: PickupBoardData, loading: Boolean, hasSource: Boolean, failed: Boolean) {
    val unknown = board.pendingCount == 0 && (loading || failed)
    CdsCard(Modifier.fillMaxWidth(), padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            LifeTile(CdsIcons.Inventory2, LifeLook.blue, size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                if (unknown) "—" else board.pendingCount.toString(),
                fontSize = 35.sp, lineHeight = 41.sp, color = CdsText.primary, fontWeight = FontWeight.Bold,
            )
            Text(" 件待取", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = CdsText.primary)
            if (board.pendingCount > 0 && board.pending.none { it.station == UNKNOWN_STATION }) {
                Row(
                    Modifier.clip(CircleShape).background(CdsBrand.soft)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(CdsIcons.Storefront, null, Modifier.size(16.dp), tint = CdsBrand.onSoft)
                    Spacer(Modifier.width(4.dp))
                    Text("${board.pending.size} 处取件", fontSize = 12.sp, color = CdsBrand.onSoft, fontWeight = FontWeight.Bold)
                }
            } else if (!unknown && hasSource && board.pendingCount == 0) {
                Icon(CdsIcons.CheckCircle, null, Modifier.size(28.dp), tint = pickupGreen())
            }
        }
        val message = when {
            board.codeCount > 0 -> "已有 ${board.codeCount} 个取件码，点号码即可复制"
            board.pendingCount > 0 -> "平台暂未提供取件码，点包裹查看详情"
            loading -> "正在同步包裹…"
            failed -> "暂时无法确认待取数量"
            !hasSource && board.completedCount == 0 -> "在「我的」登录后即可同步包裹"
            board.transitCount > 0 -> "还有 ${board.transitCount} 件在路上"
            board.awaitingDispatch.isNotEmpty() -> "另有 ${board.awaitingDispatch.size} 笔订单待发货"
            else -> "暂时没有待取的包裹"
        }
        Spacer(Modifier.height(12.dp))
        Text(message, fontSize = 14.sp, lineHeight = 20.sp, color = CdsText.secondary)
    }
}

@Composable
private fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    LifeSectionLabel(text, modifier)
}

@Composable
private fun StationHeader(station: String, size: Int, folded: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .lifeTouch().clickable(role = Role.Button, onClickLabel = if (folded) "展开驿站" else "收起驿站", onClick = onToggle)
            .heightIn(min = 48.dp).padding(horizontal = 3.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (folded) CdsIcons.ChevronRight else CdsIcons.ExpandMore, null, Modifier.size(18.dp), tint = CdsText.secondary)
        Spacer(Modifier.width(4.dp))
        Icon(CdsIcons.Storefront, null, Modifier.size(18.dp), tint = CdsText.primary)
        Spacer(Modifier.width(6.dp))
        Text(station, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold,
            color = CdsText.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(6.dp))
        Text("$size 件", fontSize = 13.sp, color = CdsText.secondary)
    }
}

@Composable
private fun EmptyParcels(history: Boolean, failed: Boolean, onSearch: () -> Unit) {
    Spacer(Modifier.height(14.dp))
    CdsCard(Modifier.fillMaxWidth(), padding = 24.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            LifeTile(if (history) CdsIcons.Inventory2 else CdsIcons.LocalShipping, LifeLook.green, size = 48.dp)
            Spacer(Modifier.height(16.dp))
            Text(when {
                failed -> "同步未完成，暂无可显示的记录"
                history -> "暂无已完成的包裹"
                else -> "暂无待取件或在途包裹"
            }, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = CdsText.primary)
            Spacer(Modifier.height(16.dp))
            CdsButton("按运单号查询", onSearch, Modifier.fillMaxWidth(), size = CdsButtonSize.LG)
        }
    }
}

@Composable
internal fun pickupGreen(): Color = LifeLook.positive

@Composable
internal fun ParcelImage(url: String?, size: Dp = 54.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(13.dp)).background(CdsBrand.soft),
        contentAlignment = Alignment.Center,
    ) {
        Icon(CdsIcons.Inventory2, null, Modifier.size(26.dp), tint = CdsBrand.onSoft)
        url.displayValue()?.let {
            AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
internal fun PlatformChip(platform: Platform, onIdentity: (() -> Unit)? = null) {
    val color = when (platform) {
        Platform.TAOBAO -> if (IsDark) Color(0xFFFFAD75) else Color(0xFFAD430C)
        Platform.PDD -> CdsRole.danger
        Platform.JD -> CdsRole.danger
        else -> CdsText.primary
    }
    val shape = RoundedCornerShape(50)
    val action = if (onIdentity == null) Modifier
        else Modifier.lifeTouch().clickable(role = Role.Button, onClickLabel = "打开${platform.label}身份码", onClick = onIdentity)
    Row(
        Modifier.clip(shape).background(color.copy(alpha = .10f)).border(.5.dp, color.copy(alpha = .25f), shape)
            .then(action).padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.ShoppingBag, null, Modifier.size(13.dp), tint = color)
        Spacer(Modifier.width(3.dp))
        Text(platform.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun StatePill(label: String, completed: Boolean) {
    Text(
        label,
        Modifier.clip(CircleShape).background(if (completed) CdsRole.successSoft else CdsBrand.soft)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        color = if (completed) pickupGreen() else CdsBrand.onSoft, fontWeight = FontWeight.Bold, fontSize = 12.sp,
    )
}

private fun stamp(ms: Long) = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ms))

@Composable
private fun ParcelCard(entry: PickupEntry.Parcel, onOpen: () -> Unit, onIdentity: () -> Unit, onConfirm: () -> Unit) {
    val parcel = entry.item
    val pending = parcel.status == ExpressStatus.WAIT_PICKUP
    val travelling = parcel.status == ExpressStatus.IN_TRANSIT
    val carrier = parcel.carrierLabel()
    val summary = parcel.summary.displayValue()?.takeUnless { it == carrier || it.startsWith("承运：") }
    val number = parcel.trackingNo.displayValue()
    val title = summary ?: if (travelling) "商品详情待更新"
        else number?.let { "运单尾号 ${it.takeLast(4)}" } ?: parcel.station.displayValue() ?: "包裹详情"
    val arrival = parcel.arrivedAt?.takeIf { it > 0 && pending }?.let { "${stamp(it)} 到站" }
    val position = when {
        pending -> parcel.stationShortName
        travelling && parcel.shippingPhase == "pendingShipment" -> "等待商家发货"
        travelling && parcel.shippingPhase == "delivering" -> "快递正在派送"
        travelling -> "运输途中"
        number != null && summary != null -> "运单尾号 ${number.takeLast(4)}"
        else -> null
    }
    val note = listOfNotNull(arrival, position).joinToString(" · ").ifEmpty { "查看包裹详情" }
    CdsCard(Modifier.fillMaxWidth(), onClick = onOpen, radius = 28.dp, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlatformChip(parcel.platform, onIdentity)
            Spacer(Modifier.width(8.dp))
            Text(carrier, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, color = CdsText.primary)
            StatePill(parcel.stateLabel, parcel.status == ExpressStatus.PICKED)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ParcelImage(parcel.imageUrl)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = CdsText.primary,
                    fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (pending) Icons.Filled.LocationOn else CdsIcons.LocalShipping,
                        null, Modifier.size(14.dp), tint = CdsText.secondary)
                    Spacer(Modifier.width(3.dp))
                    Text(note, maxLines = 2, overflow = TextOverflow.Ellipsis, color = CdsText.secondary,
                        fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
            if (!travelling) Icon(CdsIcons.ChevronRight, "查看物流", Modifier.size(18.dp), tint = CdsText.secondary)
        }
        if (pending) {
            Spacer(Modifier.height(12.dp))
            PickupPanel(entry.code, parcel.pickupCode.displayValue(), parcel.pickupCodeSource, onConfirm)
            parcel.fetchDeadline?.takeIf { it > 0 }?.let {
                Text("最迟取件：${stamp(it)}", Modifier.padding(top = 7.dp), fontSize = 12.sp, color = CdsRole.warning)
            }
        } else if (travelling) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(CdsSurface.s0)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(number?.let { "运单号：$it" } ?: "暂无运单号",
                    Modifier.weight(1f), color = CdsText.secondary, fontSize = 13.sp, lineHeight = 18.sp)
                Spacer(Modifier.width(6.dp))
                Text(if (number == null) "查看详情" else "查看轨迹",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = CdsBrand.ink)
                Icon(CdsIcons.ChevronRight, null, Modifier.size(16.dp), tint = CdsBrand.ink)
            }
        }
    }
}

@Composable
private fun MessageCard(
    entry: PickupEntry.Message,
    completed: Boolean,
    onOpen: () -> Unit,
    onConfirm: () -> Unit,
    onDelete: () -> Unit,
) {
    val sms = entry.sms
    CdsCard(Modifier.fillMaxWidth(), onClick = if (completed) null else onOpen, radius = 28.dp, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(sms.carrier.displayValue() ?: "短信取件码", fontWeight = FontWeight.Bold,
                    fontSize = 16.sp, color = CdsText.primary)
                Text("本机短信 · ${stamp(sms.receivedAt)}", fontSize = 12.sp, color = CdsText.secondary)
            }
            StatePill(if (completed) "已完成" else "待取件", completed)
            LifeIconAction(onClick = onDelete) {
                Icon(CdsIcons.DeleteOutline, "删除记录", tint = CdsText.secondary, modifier = Modifier.size(19.dp))
            }
        }
        if (!completed) {
            Spacer(Modifier.height(8.dp))
            Text(sms.content, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
                lineHeight = 18.sp, color = CdsText.secondary)
            Spacer(Modifier.height(10.dp))
            PickupPanel(entry.code, sms.code, null, onConfirm)
        }
    }
}

@Composable
private fun PickupPanel(code: String?, hint: String?, source: Platform?, onConfirm: () -> Unit) {
    val copy = rememberCopy()
    val shape = LifeLook.inset
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(CdsBrand.soft)
            .padding(11.dp),
    ) {
        Text(
            if (code == null) "取件提示" else source?.let { "取件码 · ${it.label}" } ?: "取件码",
            color = CdsBrand.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(7.dp))
        if (code == null) {
            Text(hint ?: "平台尚未提供取件码", fontSize = 14.sp, color = CdsText.primary)
            Spacer(Modifier.height(6.dp))
            ConfirmButton(Modifier.align(Alignment.End), onConfirm)
        } else {
            val scale = LocalDensity.current.fontScale
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // 长码、窄屏或系统大字号时把确认按钮换到下一行，号码不能省略。
                val estimate = code.fold(0) { n, c -> n + if (c.isLetter()) 18 else if (c.isDigit()) 14 else 9 }
                val stacked = maxWidth.value < (estimate + 52f) * scale + 89f
                if (stacked) {
                    Column {
                        CodeButton(code, Modifier.fillMaxWidth(), copy)
                        Spacer(Modifier.height(8.dp))
                        ConfirmButton(Modifier.align(Alignment.End), onConfirm)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CodeButton(code, Modifier.weight(1f), copy)
                        Spacer(Modifier.width(8.dp))
                        ConfirmButton(Modifier, onConfirm)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CodeButton(code: String, modifier: Modifier, copy: (String) -> Unit, large: Boolean = false) {
    LifeButton(
        onClick = { copy(code) },
        modifier = modifier.semantics { onClick(label = "复制取件码", action = null) },
        radius = 18.dp, height = 46.dp,
        padding = PaddingValues(horizontal = if (large) 15.dp else 7.dp, vertical = if (large) 8.dp else 6.dp),
    ) {
        Icon(CdsIcons.ContentCopy, null, Modifier.size(if (large) 23.dp else 18.dp), tint = Color.White)
        Spacer(Modifier.width(6.dp))
        Text(code, fontWeight = FontWeight.ExtraBold, color = Color.White,
            fontSize = if (large && code.length <= 11) 30.sp else 23.sp,
            lineHeight = if (large) 34.sp else 28.sp, letterSpacing = .15.sp)
    }
}

@Composable
private fun ConfirmButton(modifier: Modifier, onClick: () -> Unit) {
    LifeButton(
        onClick, modifier, variant = CdsButtonVariant.Secondary,
        fill = pickupGreen().copy(alpha = .13f), ink = pickupGreen(),
        height = 44.dp, padding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(CdsIcons.Check, null, Modifier.size(16.dp), tint = pickupGreen())
        Spacer(Modifier.width(3.dp))
        Text("确认取件", color = pickupGreen(), fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}
