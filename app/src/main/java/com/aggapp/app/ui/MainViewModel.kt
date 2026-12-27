package com.aggapp.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aggapp.core.model.IdentityCode
import com.aggapp.core.model.Platform
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class IdCodeUiState(
    val codes: Map<Platform, IdentityCode> = emptyMap(),
    val selected: Platform = Platform.TAOBAO,
    val pending: Set<Platform> = emptySet(),
    val issues: Map<Platform, String> = emptyMap(),
    val needCainiaoActivate: Boolean = false,
) {
    val loading: Boolean get() = selected in pending
}

class MainViewModel(context: Context) : ViewModel() {
    private val prefs = context.getSharedPreferences("idcode_prefs", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(IdCodeUiState())
    val state = mutable.asStateFlow()
    private val seconds = MutableStateFlow<Long?>(null)
    val countdown = seconds.asStateFlow()
    private val window = IdentityWindow()
    private var visible = false
    private var chosen = false
    private var showAll = false
    private var watcher: Job? = null
    private var timer: Job? = null
    private val deadlines = mutableMapOf<Platform, Job>()
    private val retries = mutableMapOf<Platform, Job>()

    private fun clear() {
        window.clear()
        deadlines.values.forEach { it.cancel() }
        deadlines.clear()
        retries.values.forEach { it.cancel() }
        retries.clear()
        mutable.value = IdCodeUiState(selected = state.value.selected)
        seconds.value = null
        showAll = false
    }

    fun setVisible(on: Boolean) {
        if (visible == on) return
        visible = on
        watcher?.cancel()
        timer?.cancel()
        clear()
        if (!on) return
        watcher = viewModelScope.launch {
            ParclyEngine.state.map { it.identityBindings() }.distinctUntilChanged().collect { bindings ->
                clear()
                if (!chosen && state.value.selected !in bindings && bindings.isNotEmpty()) {
                    mutable.value = IdCodeUiState(selected = bindings.keys.first())
                }
                refreshAll()
            }
        }
        timer = viewModelScope.launch {
            while (visible) {
                tick()
                delay(1_000)
            }
        }
    }

    fun select(platform: Platform) {
        if (platform !in parcelPlatforms) return
        if (!showAll && state.value.selected != platform) {
            retries.remove(state.value.selected)?.cancel()
        }
        chosen = true
        mutable.value = state.value.copy(selected = platform, needCainiaoActivate = false)
        seconds.value = null
        if (visible) {
            tick()
            refreshAll()
        }
    }

    fun setShowAll(on: Boolean) {
        showAll = on && visible
        if (showAll) refreshAll()
    }

    fun refreshAll(force: Boolean = false) {
        if (!visible) return
        val platforms = if (showAll) parcelPlatforms else listOf(state.value.selected)
        for (p in platforms) {
            if (!force && p in state.value.codes) continue
            if (!force && p in retries) continue
            retries.remove(p)?.cancel()
            issue(p, attempted = false)
        }
    }

    private fun issue(p: Platform, attempted: Boolean) {
        val ticket = window.begin(p, ParclyEngine.state.value.identityBindings()) ?: return
        mutable.value = state.value.copy(
            codes = state.value.codes - p, pending = window.loading(), issues = state.value.issues - p,
        )
        if (p == state.value.selected) seconds.value = null
        deadlines[p] = viewModelScope.launch {
            delay(18_000)
            complete(ticket, null, attempted)
        }
        ParclyEngine.request("identity", p.parclyKey(), mapOf("boundAt" to ticket.binding), quiet = true) {
            complete(ticket, it as? Map<*, *>, attempted)
        }
    }

    private fun complete(ticket: CodeRequest, reply: Map<*, *>?, attempted: Boolean) {
        if (!visible || !window.finish(ticket, ParclyEngine.state.value.identityBindings())) return
        val p = ticket.platform
        deadlines.remove(p)?.cancel()
        val old = state.value
        val code = readIdentityCode(p, reply, System.currentTimeMillis())
        if (code != null) {
            mutable.value = old.copy(codes = old.codes + (p to code), pending = window.loading())
        } else {
            val status = reply?.get("state") as? String
            val retry = mayRetryIdentity(status, attempted, visible && (showAll || p == old.selected),
                ParclyEngine.state.value.identityBindings()[p] == ticket.binding)
            if (retry) {
                retries[p] = viewModelScope.launch {
                    delay(2_000)
                    retries.remove(p)
                    if (visible && (showAll || p == state.value.selected) &&
                        ParclyEngine.state.value.identityBindings()[p] == ticket.binding) {
                        issue(p, attempted = true)
                    }
                }
            }
            val issue = when (status) {
                "verify" -> "暂时无法出码，请先在平台确认账号状态"
                "activate" -> "请先在淘宝开通菜鸟驿站服务"
                "changed" -> "账号状态已变化，请刷新"
                else -> if (retry) "暂时无法取码，2 秒后自动重试一次" else "暂时无法获取身份码，请点刷新重试"
            }
            mutable.value = old.copy(
                codes = old.codes - p, pending = window.loading(), issues = old.issues + (p to issue),
                needCainiaoActivate = old.needCainiaoActivate || (p == Platform.TAOBAO &&
                    p == old.selected && status == "activate" && !prefs.getBoolean("cainiao_never_show", false)),
            )
        }
        tick()
    }

    private fun tick() {
        val now = System.currentTimeMillis()
        val old = state.value
        val live = old.codes.filterValues { (it.expireAt ?: 0L) > now }
        seconds.value = live[old.selected]?.expireAt?.let { (it - now + 999L) / 1_000L }
        if (live.size == old.codes.size) return
        mutable.value = old.copy(codes = live)
        if (showAll || (old.selected in old.codes && old.selected !in live)) refreshAll()
    }

    fun dismissCainiaoActivate() {
        mutable.value = state.value.copy(needCainiaoActivate = false)
    }

    fun neverShowCainiaoActivate() {
        prefs.edit().putBoolean("cainiao_never_show", true).apply()
        dismissCainiaoActivate()
    }

    override fun onCleared() {
        setVisible(false)
        super.onCleared()
    }
}
