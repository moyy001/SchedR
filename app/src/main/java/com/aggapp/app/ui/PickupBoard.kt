package com.aggapp.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
    onTab: (ExpressTab) -> Unit,
    onOpen: (ExpressItem) -> Unit,
    onMessage: (SmsPickup) -> Unit,
    onIdentity: (Platform) -> Unit,
    onConfirm: (PickupEntry) -> Unit,
    onDelete: (SmsPickup) -> Unit,
) {
    val board = remember(ui.stations, ui.inTransit, ui.picked, ui.smsPickups, ui.smsPickedIds) {
        pickupBoard(ui)
    }
    val groups = board.groups(ui.tab)
    val hasSource = ui.loggedInPlatforms.isNotEmpty()
    val collapsed = remember(ui.tab) { mutableStateMapOf<String, Boolean>() }
    val backdrop = remember(IsDark) {
        if (IsDark) Brush.verticalGradient(listOf(Color(0xFF22253C), Color(0xFF182331), Color(0xFF142928)))
        else Brush.linearGradient(listOf(Color(0xFFE1DAFE), Color(0xFFD5E6FF), Color(0xFFD9F4EB)))
    }
    LazyColumn(
        Modifier.fillMaxSize().background(backdrop).statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = AggBottomInset),
    ) {
        item("header") {
            BoardHeader(ui.loading, onRefresh, onSearch)
            Spacer(Modifier.height(12.dp))
            PickupSummary(board, ui.loading, hasSource, ui.error != null)
            Spacer(Modifier.height(14.dp))
        }
        item("switcher") {
            ParcelTabs(ui.tab, board, onTab)
        }
        if (ui.tab == ExpressTab.PICKED && ui.picked.isNotEmpty()) {
            item("parcel-clear") { ClearCompletedAction() }
        }
        if (ui.error != null) {
            item("error") {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(ui.error, Modifier.weight(1f), fontSize = 13.sp, color = CdsText.secondary)
                    TextButton(onClick = onRefresh) { Text("重试") }
                }
            }
        }
        when {
            groups.isEmpty() && ui.loading -> item("loading") { ExpressListSkeleton() }
            groups.isEmpty() -> item("empty") {
                EmptyParcels(ui.tab, ui.error != null, onSearch = onSearch)
            }
            else -> groups.forEach { group ->
                val folded = collapsed[group.station] == true
                item("station:${ui.tab}:${group.station}", contentType = "station") {
                    StationHeader(group.station, group.entries.size, folded) { collapsed[group.station] = !folded }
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
                                entry, completed = ui.tab == ExpressTab.PICKED,
                                onOpen = { onMessage(entry.sms) },
                                onConfirm = { onConfirm(entry) }, onDelete = { onDelete(entry.sms) },
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardHeader(loading: Boolean, refresh: () -> Unit, search: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(SimpleDateFormat("M月d日  EEEE", Locale.CHINA).format(Date()), fontSize = 13.sp, color = CdsText.secondary)
            Text("取件助手", Modifier.semantics { heading() }, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, color = CdsText.primary)
        }
        val glass = Modifier.size(46.dp).clip(CircleShape).background(CdsSurface.s2.copy(alpha = 0.70f))
            .border(1.dp, CdsSurface.s2, CircleShape)
        IconButton(onClick = refresh, modifier = glass, enabled = !loading) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = CdsBrand.ink)
            else Icon(Icons.Filled.Refresh, "刷新", tint = CdsText.primary)
        }
        Spacer(Modifier.width(8.dp))
        IconButton(onClick = search, modifier = glass) {
            Icon(CdsIcons.Search, "运单号查询", tint = CdsText.primary)
        }
    }
}

@Composable
private fun PickupSummary(board: PickupBoardData, loading: Boolean, hasSource: Boolean, failed: Boolean) {
    val unknown = board.pendingCount == 0 && (loading || failed)
    CdsCard(Modifier.fillMaxWidth(), padding = 16.dp, radius = 24.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                if (unknown) "—" else board.pendingCount.toString(),
                fontSize = 46.sp, lineHeight = 50.sp, color = CdsText.primary, fontWeight = FontWeight.Black,
            )
            Text(" 件待取", Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = CdsText.primary)
            if (board.pendingCount > 0 && board.pending.none { it.station == UNKNOWN_STATION }) {
                Row(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(CdsBrand.soft)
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
            else -> "暂时没有待取的包裹"
        }
        Spacer(Modifier.height(4.dp))
        Text(message, fontSize = 13.sp, color = CdsText.secondary)
    }
}

@Composable
private fun ParcelTabs(active: ExpressTab, board: PickupBoardData, select: (ExpressTab) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        ExpressTab.entries.forEach { tab ->
            val count = when (tab) {
                ExpressTab.WAIT -> board.pendingCount
                ExpressTab.TRANSIT -> board.transitCount
                ExpressTab.PICKED -> board.completedCount
            }
            val current = active == tab
            val shape = RoundedCornerShape(18.dp)
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(shape)
                    .then(if (current) Modifier.background(CdsSurface.s2.copy(alpha = .88f)) else Modifier)
                    .selectable(selected = current, role = Role.Tab, onClick = { select(tab) })
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("${tab.label} ($count)", fontSize = 14.sp, fontWeight = if (current) FontWeight.ExtraBold else FontWeight.Medium,
                    color = if (current) CdsBrand.ink else CdsText.primary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
private fun StationHeader(station: String, size: Int, folded: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = if (folded) "展开驿站" else "收起驿站", onClick = onToggle)
            .heightIn(min = 48.dp).padding(horizontal = 3.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (folded) CdsIcons.ChevronRight else CdsIcons.ExpandMore, null, Modifier.size(18.dp), tint = CdsText.secondary)
        Spacer(Modifier.width(4.dp))
        Icon(CdsIcons.Storefront, null, Modifier.size(18.dp), tint = CdsText.primary)
        Spacer(Modifier.width(6.dp))
        Text(station, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = CdsText.primary)
        Spacer(Modifier.width(6.dp))
        Text("$size 件", fontSize = 13.sp, color = CdsText.secondary)
    }
}

@Composable
private fun EmptyParcels(tab: ExpressTab, failed: Boolean, onSearch: () -> Unit) {
    Spacer(Modifier.height(14.dp))
    CdsCard(Modifier.fillMaxWidth(), radius = 22.dp, padding = 20.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (tab == ExpressTab.TRANSIT) CdsIcons.LocalShipping else CdsIcons.Inventory2,
                null, Modifier.size(42.dp), tint = CdsBrand.ink)
            Spacer(Modifier.height(10.dp))
            Text(when {
                failed -> "没有可显示的包裹"
                tab == ExpressTab.WAIT -> "暂无待取件包裹"
                tab == ExpressTab.TRANSIT -> "暂无运输中的包裹"
                else -> "暂无已完成的包裹"
            }, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = CdsText.primary)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onSearch) { Text("按运单号查询") }
        }
    }
}

@Composable
internal fun pickupGreen(): Color = if (IsDark) Color(0xFF78E4B9) else Color(0xFF166749)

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
    val shape = RoundedCornerShape(9.dp)
    val action = if (onIdentity == null) Modifier
        else Modifier.clickable(role = Role.Button, onClickLabel = "打开${platform.label}身份码", onClick = onIdentity)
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
        Modifier.clip(RoundedCornerShape(10.dp)).background(if (completed) CdsRole.successSoft else CdsBrand.soft)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        color = if (completed) pickupGreen() else CdsBrand.onSoft, fontWeight = FontWeight.Bold, fontSize = 12.sp,
    )
}

private fun stamp(ms: Long) = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ms))

@Composable
private fun ParcelCard(entry: PickupEntry.Parcel, onOpen: () -> Unit, onIdentity: () -> Unit, onConfirm: () -> Unit) {
    val parcel = entry.item
    val pending = parcel.status == ExpressStatus.WAIT_PICKUP
    val carrier = parcel.carrierLabel()
    val summary = parcel.summary.displayValue()?.takeUnless { it == carrier || it.startsWith("承运：") }
    val number = parcel.trackingNo.displayValue()
    val title = summary ?: number?.let { "运单尾号 ${it.takeLast(4)}" } ?: parcel.station.displayValue() ?: "包裹详情"
    val arrival = parcel.arrivedAt?.takeIf { it > 0 && pending }?.let { "${stamp(it)} 到站" }
    val position = when {
        pending -> parcel.stationShortName
        number != null && summary != null -> "运单尾号 ${number.takeLast(4)}"
        else -> null
    }
    val note = listOfNotNull(arrival, position).joinToString(" · ").ifEmpty { "查看包裹详情" }
    CdsCard(Modifier.fillMaxWidth(), onClick = onOpen, radius = 21.dp, padding = 14.dp) {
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
            Icon(CdsIcons.ChevronRight, "查看物流", Modifier.size(18.dp), tint = CdsText.secondary)
        }
        if (pending) {
            Spacer(Modifier.height(12.dp))
            PickupPanel(entry.code, parcel.pickupCode.displayValue(), parcel.pickupCodeSource, onConfirm)
            parcel.fetchDeadline?.takeIf { it > 0 }?.let {
                Text("最迟取件：${stamp(it)}", Modifier.padding(top = 7.dp), fontSize = 12.sp, color = CdsRole.warning)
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
    CdsCard(Modifier.fillMaxWidth(), onClick = if (completed) null else onOpen, radius = 21.dp, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(sms.carrier.displayValue() ?: "短信取件码", fontWeight = FontWeight.Bold,
                    fontSize = 16.sp, color = CdsText.primary)
                Text("本机短信 · ${stamp(sms.receivedAt)}", fontSize = 12.sp, color = CdsText.secondary)
            }
            StatePill(if (completed) "已完成" else "待取件", completed)
            IconButton(onClick = onDelete) {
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
    val shape = RoundedCornerShape(15.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (IsDark) Color(0xFF152B46) else Color(0xFFEEF4FF))
            .border(0.8.dp, CdsBrand.ink.copy(alpha = .21f), shape)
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
    Row(
        modifier.clip(RoundedCornerShape(11.dp))
            .background(if (IsDark) Color(0xFF2459AF) else Color(0xFF275FC5))
            .clickable(role = Role.Button, onClickLabel = "复制取件码") { copy(code) }
            .heightIn(min = 46.dp).padding(horizontal = if (large) 15.dp else 7.dp, vertical = if (large) 8.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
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
    Row(
        modifier.clip(RoundedCornerShape(11.dp)).background(pickupGreen().copy(alpha = .13f))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(CdsIcons.Check, null, Modifier.size(16.dp), tint = pickupGreen())
        Spacer(Modifier.width(3.dp))
        Text("确认取件", color = pickupGreen(), fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}
