package com.aggapp.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aggapp.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.coroutines.resume

/** 快递页分段（v1.0.10 三分区） */
enum class ExpressTab(val label: String) {
    WAIT("待取件"),
    TRANSIT("运输中"),
    PICKED("已完成"),
}

/** 快递页 UI 状态 */
data class ExpressUiState(
    val loading: Boolean = false,
    val loggedInPlatforms: Set<Platform> = emptySet(),
    val stations: List<StationGroup> = emptyList(),   // 待取件（按驿站分组）
    val inTransit: List<StationGroup> = emptyList(),  // 运输中（IN_TRANSIT/UNKNOWN）
    val picked: List<StationGroup> = emptyList(),     // 已签收（PICKED/TIMEOUT + 手动标记「已取出」）
    val tab: ExpressTab = ExpressTab.WAIT,
    val error: String? = null,
    // 详情弹窗（点击卡片懒加载）
    val detailFor: ExpressItem? = null,
    val detail: ExpressDetail? = null,
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    // 运单号查询
    val searching: Boolean = false,
    val searchNotice: String? = null,                 // 查不到/未接入提示
    // 短信取件码（本地提取，非平台数据）
    val smsPickups: List<com.aggapp.app.sms.SmsCodeExtractor.SmsPickup> = emptyList(),
    val smsPickedIds: Set<String> = emptySet(),
)

/** 驿站分组 */
data class StationGroup(
    val stationName: String,
    val items: List<ExpressItem>,
)

/**
 * The Parcly provider owns all three shopping feeds. Native identity accounts
 * never initiate parcel requests. Only local UI and optional SMS rows live here.
 */
class ExpressViewModel(context: Context) : ViewModel() {
    private val _context = context.applicationContext
    private val _ui = MutableStateFlow(ExpressUiState())
    val ui = combine(_ui, ParclyEngine.state) { local, parcels ->
        val board = local.withParcly(parcels)
        // Do not keep a stale code on screen after removal or confirmation.
        val shown = local.detailFor
        val current = shown?.let { parcels.packages[it.id]?.item }
        if (shown == null || !parcels.ready) board
        else if (current == null) board.copy(detailFor = null, detail = null)
        else if (current == shown) board
        else board.copy(detailFor = current)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExpressUiState(loading = true))

    private var detailJob: Job? = null
    private var lookupJob: Job? = null
    private var scan: Job? = null

    fun refresh(force: Boolean = false) {
        if (ParclyEngine.state.value.startupError) ParclyEngine.enter(_context)
        else ParclyEngine.sync(force)
        if (scan?.isActive != true) scan = viewModelScope.launch { scanSmsQuiet() }
    }

    /** 切换分段（待取件/运输中/已签收） */
    fun setTab(tab: ExpressTab) {
        _ui.value = _ui.value.copy(tab = tab)
    }

    // ============ 短信取件码（本地提取，数据仅存本机） ============

    /** 进入页面加载本地已提取的短信取件码 */
    fun loadSmsPickups() {
        val enabled = com.aggapp.app.ExpressSettings.smsEnabled(_context)
        val source = com.aggapp.app.sms.SmsCodeExtractor
        _ui.value = _ui.value.copy(
            smsPickups = if (enabled) source.loadAll(_context) else emptyList(),
            smsPickedIds = if (enabled) source.pickedIds(_context) else emptySet(),
        )
    }

    /** 刷新时随平台拉取并行执行：静默扫描短信（开关关闭或无权限则跳过，不打扰） */
    private suspend fun scanSmsQuiet() {
        val ctx = _context
        // 「我的 → 快递 → 从短信读取取件码」关掉后，刷新时不再静默扫描
        if (!com.aggapp.app.ExpressSettings.smsEnabled(ctx)) return
        if (!com.aggapp.app.sms.SmsCodeExtractor.hasReadSmsPermission(ctx)) return
        com.aggapp.app.sms.SmsCodeExtractor.scanAndMerge(ctx).onSuccess { loadSmsPickups() }
    }

    fun markSmsPicked(id: String) {
        com.aggapp.app.sms.SmsCodeExtractor.markPicked(_context, id)
        _ui.value = _ui.value.copy(smsPickedIds = _ui.value.smsPickedIds + id)
    }

    fun deleteSmsPickup(id: String) {
        com.aggapp.app.sms.SmsCodeExtractor.delete(_context, id)
        _ui.value = _ui.value.copy(
            smsPickups = _ui.value.smsPickups.filterNot { it.id == id },
        )
    }

    fun markPicked(item: ExpressItem) {
        val p = ParclyEngine.state.value.packages[item.id] ?: return
        if (p.item.status == ExpressStatus.WAIT_PICKUP) ParclyEngine.request("picked", p.id)
    }

    private suspend fun ask(verb: String, id: String = ""): Any? =
        suspendCancellableCoroutine { continuation ->
            ParclyEngine.request(verb, id, quiet = true) { result ->
                if (continuation.isActive) continuation.resume(result)
            }
        }

    private suspend fun latest(): ParcelState {
        val old = ParclyEngine.state.first { it.ready || it.startupError }
        if (old.syncing) return ParclyEngine.state.first { !it.syncing }
        if (old.bound.isEmpty()) return old
        val answer = ask("force")
        val payload = ask("current") as? Map<*, *> ?: return old.copy(issue = true)
        val data = parseParcelState(payload)
        if (data.syncing) return ParclyEngine.state.first { !it.syncing }
        return if (answer is String && answer.startsWith("已同步")) data else data.copy(issue = true)
    }

    fun lookupByTrackingNo(waybill: String) {
        clearSearch()
        val no = waybill.normalizedWaybill()
        if (no == null) {
            _ui.update { it.copy(searchNotice = "请输入完整运单号") }
            return
        }
        _ui.update { it.copy(searching = true) }
        lookupJob = viewModelScope.launch {
            val initial = ParclyEngine.state.value
            val result = withTimeoutOrNull(70_000L) {
                // A cached result is available offline. For a miss we ask all
                // bound platforms for fresh details once, never a random carrier.
                val data = if (initial.lookup(no) != null) initial else latest()
                data.lookup(no) to data.lookupHint()
            }
            _ui.update { it.copy(searching = false,
                searchNotice = if (result?.first != null) null else result?.second ?: "同步超时，请稍后重试") }
            result?.first?.let { loadDetail(it.item, source = it) }
        }
    }

    fun clearSearch() {
        lookupJob?.cancel()
        _ui.update { it.copy(searching = false, searchNotice = null) }
    }

    fun loadDetail(item: ExpressItem, force: Boolean = false) =
        loadDetail(item, force, ParclyEngine.state.value.packages[item.id])

    private fun loadDetail(item: ExpressItem, force: Boolean = false, source: SyncedParcel?) {
        if (source == null) return
        detailJob?.cancel()
        _ui.update { it.copy(detailFor = item, detail = null, detailLoading = true, detailError = null) }
        detailJob = viewModelScope.launch {
            val detail = withTimeoutOrNull(if (force) 70_000L else 10_000L) {
                val row = if (force) latest().packages[item.id] ?: source else source
                val raw = ask("tracks", row.id) as? List<*> ?: return@withTimeoutOrNull null
                row.detail(raw)
            }
            _ui.update { it.copy(detail = detail, detailLoading = false,
                detailError = if (detail == null) "物流暂时不可用，请重试" else null) }
        }
    }

    fun dismissDetail() {
        detailJob?.cancel()
        _ui.update { it.copy(detailFor = null, detail = null, detailLoading = false, detailError = null) }
    }
}
