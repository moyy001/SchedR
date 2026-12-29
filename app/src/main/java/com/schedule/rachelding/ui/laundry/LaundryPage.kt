package com.schedule.rachelding.ui.laundry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import com.schedule.rachelding.notify.ClassLiveUpdates
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.common.lifeTouch
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.theme.cds.*
import kotlinx.coroutines.delay

@Composable
internal fun LaundryPage(
    state: LaundryState,
    watches: List<LaundryWatch>,
    vacancies: List<VacancyWatch>,
    subscribe: (Appliance, String) -> Unit,
    unsubscribe: (VacancyWatch) -> Unit,
    options: LaundryOptions,
    configure: (LaundryOptions) -> Unit,
    showWatches: Boolean,
    show: (Boolean) -> Unit,
    follow: (Appliance, Machine) -> Unit,
    cancel: (LaundryWatch) -> Unit,
    back: () -> Unit,
    refresh: () -> Unit,
    chooseType: (Appliance) -> Unit,
    chooseBuilding: (String) -> Unit,
    pin: () -> Unit,
    filter: (Condition?) -> Unit,
) {
    val list = rememberLazyListState()
    LaunchedEffect(state.type, state.selected) { list.scrollToItem(0) }
    val owner = LocalLifecycleOwner.current
    val now by produceState(System.currentTimeMillis(), state.current.updatedAt, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(1_000L)
            }
        }
    }
    val active = vacancies.filter { it.active(now) }
    val count = watches.size + active.size
    if (showWatches) WatchList(watches, cancel, active, unsubscribe, options, configure) { show(false) }
    Column(
        Modifier.fillMaxSize().background(appBackground())
            .windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LifeRoundAction(CdsIcons.AutoMirroredArrowBack, "返回", back)
                Text("宿舍楼洗烘状态", color = InkDark, fontSize = 21.sp,
                    lineHeight = 29.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() })
                WatchButton(if (count == 0) "提醒" else "提醒 $count", count > 0,
                    "设置洗烘提醒，已关注 $count 项") { show(true) }
            }
            CdsSegmented(
                items = Appliance.entries.map { category ->
                    val snapshot = state.stock[category]
                    val count = snapshot?.takeIf { it.ready }?.at(state.selected)?.size
                    val value = when {
                        snapshot?.error != null -> if (count == null) "—" else "$count*"
                        count != null -> count.toString()
                        else -> "…"
                    }
                    "${category.label}  $value"
                },
                selectedIndex = state.type.ordinal,
                onSelect = { chooseType(Appliance.entries[it]) },
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f), state = list,
                contentPadding = PaddingValues(top = 10.dp, bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "location") { StationCard(state, refresh, chooseBuilding, pin) }
                val current = state.current
                if (current.error != null) item(key = "notice") {
                    Notice(current.error, current.ready)
                }
                if (current.ready && state.all.isNotEmpty()) {
                    item(key = "counts") { SummaryCard(state, filter) }
                    val building = state.selected
                    val waiting = active.firstOrNull { it.type == state.type && it.building == building }
                    if (building != null && (waiting != null || current.full(building, now))) {
                        item(key = "vacancy") {
                            Row(Modifier.fillMaxWidth().clip(LifeLook.panel).background(CardWhite).padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(if (waiting == null) "本楼${state.type.label}暂无空闲" else "正在等${state.type.label}空闲",
                                        fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = InkDark)
                                    Text(if (waiting == null) "2 小时内，首次查到空闲时提醒一次"
                                        else "截至 ${CampusLaundry.eta(waiting.expires, now)} · 仅提醒一次",
                                        fontSize = 12.sp, lineHeight = 18.sp, color = InkGray)
                                }
                                WatchButton(if (waiting == null) "有空提醒" else "取消", waiting != null,
                                    if (waiting == null) "订阅本楼首台空闲${state.type.label}" else "取消空闲提醒") {
                                    if (waiting != null) unsubscribe(waiting) else subscribe(state.type, building)
                                }
                            }
                        }
                    }
                    item(key = "filters") { FilterRow(state, filter) }
                    if (state.visible.isEmpty()) item(key = "filtered") {
                        EmptyRow("本楼暂无符合条件的${state.type.label}", "查看全部") { filter(null) }
                    }
                    items(state.visible, key = { "${state.type.code}:${it.id}" }) { machine ->
                        val watch = watches.firstOrNull { it.sameRun(state.type, machine) }
                        MachineRow(machine, state.type, now, current.error != null, watch) {
                            if (watch != null) cancel(watch) else follow(state.type, machine)
                        }
                    }
                } else if (current.ready) {
                    item(key = "nothing") {
                        val alternate = state.buildings.firstOrNull { current.at(it).isNotEmpty() }
                        EmptyRow(
                            "${state.selected ?: "本站"}暂无${state.type.label}",
                            alternate?.let { "查看$it" },
                        ) { alternate?.let(chooseBuilding) }
                    }
                } else if (state.loading) item(key = "loading") {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    ) {
                        CircularProgressIndicator(Modifier.size(19.dp), color = BrandGreen, strokeWidth = 2.dp)
                        Text("正在查询洗烘设备…", color = InkGray, fontSize = 14.sp)
                    }
                }
                item(key = "foot") {
                    Text("海乐生活 · 仅查询状态，实际使用请到设备旁扫码。\n进度从首次看到本轮运行时起算，不代表机器实际洗程。关注仅限本次，系统省电可能延迟提醒。", color = InkGray,
                        fontSize = 12.sp, lineHeight = 18.sp,
                        modifier = Modifier.padding(start = 9.dp, end = 9.dp, top = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun StationCard(
    state: LaundryState, refresh: () -> Unit, choose: (String) -> Unit, pin: () -> Unit,
) {
    val here = state.selected
    val pinned = here != null && state.pinned == here
    val rail = rememberLazyListState()
    LaunchedEffect(here, state.buildings) {
        val index = state.buildings.indexOf(here)
        if (index >= 0) {
            val view = rail.layoutInfo
            val shown = view.visibleItemsInfo.any {
                it.index == index && it.offset >= 0 && it.offset + it.size <= view.viewportEndOffset
            }
            if (!shown) rail.scrollToItem(index)
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(LifeLook.panel).background(CardWhite)
            .padding(vertical = 13.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LifeActionIcon(CdsIcons.Apartment, size = 32.dp)
            Column(Modifier.weight(1f).padding(start = 3.dp)) {
                Text(here ?: "宿舍楼", color = InkDark, fontWeight = FontWeight.Bold,
                    fontSize = 19.sp, lineHeight = 24.sp, modifier = Modifier.semantics { heading() })
                Text("枣庄科职院", color = InkGray, fontSize = 12.sp, lineHeight = 17.sp)
            }
            val canPin = here in state.buildings
            LifeButton(
                onClick = pin, enabled = canPin,
                modifier = Modifier.size(40.dp).semantics { selected = pinned },
                variant = CdsButtonVariant.Secondary, height = 40.dp,
                padding = PaddingValues(0.dp), fill = SageBg,
            ) {
                Icon(if (pinned) Icons.Rounded.Star else CdsIcons.StarBorder,
                    if (pinned) "取消置顶" else "置顶本楼",
                    modifier = Modifier.size(22.dp), tint = if (pinned) CdsRole.warning else InkGray)
            }
            CdsButton(text = "刷新", onClick = refresh, size = CdsButtonSize.MD,
                loading = state.loading, icon = CdsIcons.Refresh)
        }
        val data = state.current
        val whenUpdated = data.updatedAt?.let { CampusLaundry.clock(it) }
        val note = when {
            whenUpdated != null -> "${if (data.error == null) "更新于" else "上次更新"} $whenUpdated · 本楼 ${state.all.size} 台${state.type.label}"
            data.error != null -> "暂未同步${state.type.label}状态"
            else -> "正在同步设备状态"
        }
        Text(note, color = InkGray, fontSize = 13.sp, lineHeight = 19.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp))
        if (state.buildings.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(.5.dp).background(Hairline))
            Text("选择宿舍楼", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = InkGray,
                modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 5.dp))
            LazyRow(
                modifier = Modifier.fillMaxWidth(), state = rail,
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.buildings, key = { it }) { building ->
                    val active = building == here
                    val machines = data.at(building)
                    val ready = data.ready && data.error == null
                    val free = machines.count { it.status == Condition.IDLE }
                    LifeButton(
                        onClick = { choose(building) },
                        modifier = Modifier.heightIn(min = 39.dp).semantics {
                            selected = active
                            stateDescription = if (!ready) "状态未更新" else "共${machines.size}台，空闲${free}台"
                        },
                        variant = if (active) CdsButtonVariant.Primary else CdsButtonVariant.Secondary,
                        height = 38.dp, padding = PaddingValues(horizontal = 13.dp),
                        fill = if (active) CdsBrand.fill else SageBg,
                        ink = if (active) CdsBrand.onFill else InkDark,
                    ) {
                        if (building == state.pinned) {
                            Icon(Icons.Rounded.Star, "已置顶", modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(building, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        if (ready && active) {
                            Spacer(Modifier.width(6.dp))
                            Text(machines.size.toString(), fontSize = 12.sp,
                                modifier = Modifier.background(Color.White.copy(alpha = .18f), CircleShape)
                                    .padding(horizontal = 6.dp, vertical = 1.dp))
                        } else if (ready && free > 0) {
                            Spacer(Modifier.width(7.dp))
                            Box(Modifier.size(7.dp).background(LifeLook.green, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

private fun tone(status: Condition) = when (status) {
    Condition.IDLE -> LifeLook.positive
    Condition.RUNNING -> LifeLook.actionInk
    Condition.OTHER -> InkGray
}

@Composable
private fun SummaryCard(state: LaundryState, select: (Condition?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(LifeLook.panel).background(CardWhite).padding(11.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Condition.entries.forEach { status ->
            val label = if (status == Condition.IDLE) "当前空闲" else status.label
            val picked = state.filter == status
            Column(
                Modifier.weight(1f).lifeTouch().clip(LifeLook.inset)
                    .background(if (picked) tone(status).copy(alpha = .12f) else SageBg)
                    .clickable(onClickLabel = if (picked) "查看全部" else "筛选$label") {
                        select(if (picked) null else status)
                    }
                    .semantics { selected = picked }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(label, color = InkGray, fontSize = 13.sp, lineHeight = 18.sp)
                Text((state.counts[status] ?: 0).toString(), fontSize = 25.sp, lineHeight = 32.sp,
                    color = tone(status), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FilterRow(state: LaundryState, select: (Condition?) -> Unit) {
    val opts = listOf(null) + Condition.entries
    val rail = rememberLazyListState()
    LaunchedEffect(state.filter) {
        val index = opts.indexOf(state.filter)
        if (index >= 0 && rail.layoutInfo.visibleItemsInfo.none {
                it.index == index && it.offset + it.size <= rail.layoutInfo.viewportEndOffset && it.offset >= 0
            }) rail.scrollToItem(index)
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth(), state = rail,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        items(opts.size) { i ->
            val status = opts[i]
            val label = status?.label ?: "全部"
            val count = if (status == null) state.all.size else state.counts[status] ?: 0
            CdsChip("$label $count", selected = state.filter == status, onClick = { select(status) })
        }
    }
}

@Composable
private fun MachineRow(
    row: Machine, type: Appliance, now: Long, outOfDate: Boolean, watch: LaundryWatch?, toggle: () -> Unit,
) {
    val color = if (outOfDate) InkGray else tone(row.status)
    val running = row.status == Condition.RUNNING
    val minutes = if (outOfDate) null else row.minutesLeft(now)
    val badge = when {
        minutes != null -> "剩 $minutes 分钟"
        !outOfDate && running && row.finishAt != null -> "待确认"
        row.state == 3 -> "故障"
        row.status == Condition.OTHER -> "待确认"
        else -> row.status.label
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(CardWhite)
            .padding(15.dp),
    ) {
        Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = .11f)),
                contentAlignment = Alignment.Center) {
                Icon(if (type == Appliance.WASH) CdsIcons.LocalLaundryService else CdsIcons.Air, null,
                    Modifier.size(25.dp), tint = color)
            }
            Column(Modifier.weight(1f)) {
                Text(row.name, color = InkDark, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    lineHeight = 23.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("海乐生活 · ${type.label}", color = InkGray, fontSize = 13.sp, lineHeight = 18.sp)
            }
            LifeBadge(badge, color = color, background = color.copy(alpha = .10f))
        }
        Spacer(Modifier.height(10.dp))
        if (minutes != null && row.finishAt != null) {
            RunningDetails(row, type, now, row.finishAt, watch, toggle)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val icon = when {
                outOfDate -> CdsIcons.CloudOff
                running -> CdsIcons.AccessTime
                row.status == Condition.IDLE -> CdsIcons.CheckCircle
                else -> CdsIcons.Warning
            }
            Icon(icon, null, Modifier.size(16.dp), tint = color)
            Text(if (outOfDate) "上次查询的状态，请刷新后确认" else row.detail(now),
                fontSize = 13.sp, lineHeight = 19.sp, color = color)
        }
    }
}

@Composable
private fun RunningDetails(
    machine: Machine, type: Appliance, now: Long, finish: Long, watch: LaundryWatch?, toggle: () -> Unit,
) {
    val color = LifeLook.actionInk
    val reserve = when (machine.reserve) {
        1 -> " · 可预约"
        0 -> " · 已被约"
        else -> ""
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${type.action}中$reserve", fontSize = 13.sp, lineHeight = 18.sp, color = InkGray,
            modifier = Modifier.weight(1f))
        Text("预计 ${CampusLaundry.eta(finish, now)} 完成", color = InkGray, fontSize = 13.sp, lineHeight = 18.sp)
    }
    val progress = machine.progress(now, watch?.since ?: machine.observedAt)
    if (progress != null) {
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(InkGray.copy(alpha = .13f))
            .semantics {
                contentDescription = "自首次查看起的预计进度"
                progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
            }) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(LifeLook.blue, CircleShape))
        }
    }
    Spacer(Modifier.height(9.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val following = watch != null
        Text(
            when {
                watch?.previewAt != null -> "${CampusLaundry.clock(watch.previewAt, false)} 预告 · 到点复查"
                following -> "本次结束提醒已开启"
                else -> "关注后${type.done}自动提醒"
            },
            color = if (following) color else InkGray,
            fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f),
        )
        WatchButton(if (following) "已关注" else "关注", following,
            (if (following) "取消关注" else "关注") + machine.name, toggle)
    }
}

@Composable
private fun WatchButton(text: String, active: Boolean, description: String, onClick: () -> Unit) {
    val color = LifeLook.actionInk
    LifeButton(
        onClick = onClick, variant = CdsButtonVariant.Secondary, height = 36.dp,
        padding = PaddingValues(horizontal = 12.dp),
        fill = color.copy(alpha = if (active) .16f else .10f), ink = color,
        modifier = Modifier.semantics { contentDescription = description; selected = active },
    ) {
        Icon(if (active) CdsIcons.NotificationsActive else CdsIcons.NotificationsNone, null,
            modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun WatchList(
    watches: List<LaundryWatch>, cancel: (LaundryWatch) -> Unit, vacancies: List<VacancyWatch>,
    unsubscribe: (VacancyWatch) -> Unit, options: LaundryOptions, configure: (LaundryOptions) -> Unit,
    close: () -> Unit,
) {
    val context = LocalContext.current
    androidx.compose.ui.window.Dialog(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().clip(LifeLook.panel).background(CardWhite).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("洗烘提醒", fontSize = 20.sp, color = InkDark, fontWeight = FontWeight.Bold)
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text("新关注的设备 · 提前预告", color = InkDark, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PREVIEW_CHOICES) { value ->
                            CdsChip(if (value == 0) "关闭" else "$value 分", options.preview == value,
                                { configure(options.copy(preview = value)) })
                        }
                    }
                    Text("剩余时间不足时跳过预告。无论是否预告，到点都会复查设备状态。",
                        color = InkGray, fontSize = 13.sp, lineHeight = 19.sp)
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("灵动岛倒计时", color = InkDark, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f))
                        CdsChip(if (options.live) "已开启" else "开启", options.live,
                            { configure(options.copy(live = !options.live)) })
                    }
                    Text("为已关注设备显示静音倒计时。系统不支持实况时，改用普通通知。关闭不影响到点提醒。",
                        color = InkGray, fontSize = 13.sp, lineHeight = 19.sp)
                    if (options.live && ClassLiveUpdates.channelBlocked(context, LaundryReminders.LIVE_CHANNEL)) {
                        CdsChip("允许倒计时通知", false, {
                            ClassLiveUpdates.openNotificationSettings(context, channelId = LaundryReminders.LIVE_CHANNEL)
                        })
                    } else if (options.live && ClassLiveUpdates.supportsNativeLiveUpdates() &&
                        !ClassLiveUpdates.canPostPromotedLiveUpdates(context)) {
                        CdsChip("系统实况设置", false, { ClassLiveUpdates.openLiveUpdateSettings(context) })
                    }
                }
                item {
                    Text("已关注 · ${watches.size + vacancies.size} 项", color = InkDark,
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("本楼没有空闲时可订阅。后台约每 3 分钟查询一次，首次发现空闲或满 2 小时后停止，省电模式可能延迟。",
                        color = InkGray, fontSize = 13.sp, lineHeight = 19.sp)
                    if (!LaundryReminders.allowed(context)) {
                        CdsChip("系统通知设置", false, {
                            ClassLiveUpdates.openNotificationSettings(context,
                                channelId = LaundryReminders.CHANNEL.takeIf { ClassLiveUpdates.canPostNotifications(context) })
                        })
                    }
                }
                items(vacancies, key = { it.token }) { item ->
                    WatchRow(item.building + " · " + item.type.label,
                        "首次空闲 · 截至 ${CampusLaundry.clock(item.expires, false)}") { unsubscribe(item) }
                }
                items(watches, key = { it.token }) { item ->
                    val pre = if (item.estimateChanged) "状态已变 · 原定 "
                        else item.previewAt?.let { "${CampusLaundry.clock(it, false)} 预告 · " }.orEmpty()
                    WatchRow(item.name, "$pre${CampusLaundry.clock(item.due, false)} 复查") { cancel(item) }
                }
            }
            LifeButton(onClick = close, modifier = Modifier.fillMaxWidth(), height = 42.dp) { Text("关闭") }
        }
    }
}

@Composable
private fun WatchRow(name: String, detail: String, cancel: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 15.sp, color = InkDark, fontWeight = FontWeight.SemiBold)
            Text(detail, fontSize = 13.sp, color = InkGray)
        }
        WatchButton("取消", false, "取消关注$name", cancel)
    }
}

@Composable
private fun Notice(reason: String, cached: Boolean) {
    Text(if (cached) "$reason，* 为上次成功查询的结果。" else "$reason，请检查网络后点「刷新」。",
        color = CdsRole.warning, fontSize = 14.sp, lineHeight = 20.sp,
        modifier = Modifier.fillMaxWidth().background(CdsRole.warningSoft, LifeLook.inset)
            .padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun EmptyRow(label: String, button: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(LifeLook.panel).background(CardWhite).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, color = InkGray, fontSize = 15.sp)
        button?.let { CdsButton(it, onClick, variant = CdsButtonVariant.Secondary) }
    }
}
