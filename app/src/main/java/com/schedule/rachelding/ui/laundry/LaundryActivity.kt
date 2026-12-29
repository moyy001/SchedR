package com.schedule.rachelding.ui.laundry

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.schedule.rachelding.ui.theme.TimetableTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A private in-task destination, independent of the optional payment/device module. */
class LaundryActivity : ComponentActivity() {
    private val model by viewModels<LaundryViewModel>()

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val pending = model.pending
        model.pending = null
        val vacancy = model.pendingVacancy
        model.pendingVacancy = null
        when {
            !ok -> explainPermission()
            pending != null -> save(pending)
            vacancy != null -> subscribe(vacancy.first, vacancy.second)
        }
    }

    private fun feedback(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun explainPermission() {
        model.requestSettings = true
        feedback("未设置提醒，请先允许「洗烘提醒」通知")
    }

    private fun save(watch: LaundryWatch) {
        if (!LaundryReminders.allowed(this)) return explainPermission()
        model.requestSettings = false
        lifecycleScope.launch {
            if (LaundryReminders.follow(application, watch)) {
                feedback("已关注，本次预计 " + CampusLaundry.clock(watch.due, false) + " 提醒")
            } else feedback("未能设置提醒，请刷新后重试")
        }
    }

    private fun follow(kind: Appliance, machine: Machine) {
        val watch = LaundryWatch.from(kind, machine, System.currentTimeMillis())
            ?: return feedback("预计时间已到，请刷新确认")
        if (LaundryReminders.allowed(this)) return save(watch)
        request(watch, null)
    }

    private fun subscribe(kind: Appliance, building: String) {
        if (!LaundryReminders.allowed(this)) return request(null, kind to building)
        val data = model.state.value.stock[kind] ?: return feedback("请刷新后重试")
        model.requestSettings = false
        lifecycleScope.launch {
            if (LaundryVacancies.subscribe(application, kind, building, data)) {
                feedback("已订阅$building${kind.label} · 首次空闲或 2 小时后结束")
            } else feedback("请刷新并确认本楼仍无空闲设备")
        }
    }

    private fun unsubscribe(item: VacancyWatch) {
        lifecycleScope.launch {
            if (LaundryVacancies.cancel(application, item)) feedback("已取消空闲提醒")
            else feedback("取消失败，请重试")
        }
    }

    private fun configure(options: LaundryOptions) {
        lifecycleScope.launch {
            if (!LaundryReminders.configure(application, options)) feedback("保存失败，请重试")
        }
    }

    private fun request(watch: LaundryWatch?, vacancy: Pair<Appliance, String>?) {
        if (model.requestSettings) {
            val app = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            val channel = getSystemService(NotificationManager::class.java)
            val target = if (channel?.areNotificationsEnabled() == true) {
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, LaundryReminders.CHANNEL)
            } else app
            runCatching { startActivity(target) }.onFailure { explainPermission() }
        } else if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            model.pending = watch
            model.pendingVacancy = vacancy
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else explainPermission()
    }

    private fun cancel(watch: LaundryWatch) {
        lifecycleScope.launch {
            if (LaundryReminders.cancel(application, watch)) feedback("已取消关注")
            else feedback("取消失败，请重试")
        }
    }

    private fun handleReminder(intent: Intent) {
        model.showReminders = intent.getBooleanExtra("reminders", false)
        val building = intent.getStringExtra("building") ?: return
        val type = Appliance.entries.find { it.code == intent.getStringExtra("type") } ?: return
        model.openReminder(type, building)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleReminder(intent)
        model.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleReminder(intent)
        setContent {
            TimetableTheme {
                val state by model.state.collectAsStateWithLifecycle()
                val watches by LaundryReminders.watches.collectAsStateWithLifecycle()
                val vacancies by LaundryVacancies.active.collectAsStateWithLifecycle()
                val options by LaundryReminders.options.collectAsStateWithLifecycle()
                LaundryPage(
                    vacancies = vacancies, subscribe = ::subscribe, unsubscribe = ::unsubscribe,
                    options = options, configure = ::configure,
                    showWatches = model.showReminders, show = { model.showReminders = it },
                    watches = watches, follow = ::follow, cancel = ::cancel,
                    state = state, back = { finish() }, refresh = { model.refresh() },
                    chooseType = model::chooseType, chooseBuilding = model::chooseBuilding,
                    pin = model::togglePin, filter = model::filter,
                )
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch { LaundryReminders.restore(application) }
                launch { LaundryVacancies.restore(application) }
                while (isActive) delay(model.refresh(automatic = true))
            }
        }
    }

    companion object {
        fun openReminders(context: Context) {
            context.startActivity(Intent(context, LaundryActivity::class.java)
                .putExtra("reminders", true))
        }

        fun open(context: Context) {
            context.startActivity(Intent(context, LaundryActivity::class.java))
        }
    }
}

/** The inventory stays in memory. Separate storage is used only for opted-in reminders. */
internal class LaundryViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("laundry_512", Context.MODE_PRIVATE)
    private val api = LaundryApi()
    private val mutable = MutableStateFlow(
        LaundryState(
            type = preferences.appliance(),
            selected = preferences.getString("last", null) ?: CampusLaundry.DEFAULT_BUILDING,
            pinned = preferences.getString("pin", null),
            loading = true,
        ),
    )
    val state = mutable.asStateFlow()
    private var inFlight = false
    private var lastStart: Long? = null

    var showReminders by mutableStateOf(false)
    var pendingVacancy: Pair<Appliance, String>? = null
    var pending: LaundryWatch? = null
    var requestSettings = false

    fun openReminder(type: Appliance, building: String) {
        mutable.update { it.copy(type = type, selected = building, filter = null) }
    }

    fun refresh(automatic: Boolean = false): Long {
        val now = SystemClock.elapsedRealtime()
        val wait = waitForRefresh(now, lastStart, inFlight, state.value.stock.values.any { it.error != null })
        if (inFlight || (automatic && wait > 0L)) return wait
        inFlight = true
        lastStart = now
        mutable.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                val stock = api.refresh(state.value.stock)
                // Re-read selection after I/O so taps during a manual refresh always win.
                mutable.update { it.refreshed(stock) }
                LaundryReminders.reconcile(getApplication(), stock)
            } finally {
                inFlight = false
                mutable.update { it.copy(loading = false) }
            }
        }
        return REFRESH_MS
    }

    fun chooseType(value: Appliance) {
        val building = state.value.selected
        preferences.edit().apply {
            putString("type", value.code)
            if (building != null && building in state.value.buildings) putString("last", building)
        }.apply()
        mutable.update { if (it.type == value) it else it.copy(type = value, filter = null) }
    }

    fun chooseBuilding(value: String) {
        if (value !in state.value.buildings) return
        preferences.edit().putString("last", value).putString("type", state.value.type.code).apply()
        mutable.update { it.copy(selected = value, filter = null) }
    }

    fun togglePin() {
        val current = state.value
        val selected = current.selected ?: return
        if (selected !in current.buildings) return
        val next = selected.takeUnless { it == current.pinned }
        preferences.edit().putString("pin", next).putString("last", selected)
            .putString("type", current.type.code).apply()
        mutable.update { it.copy(pinned = next) }
    }

    fun filter(value: Condition?) {
        mutable.update { it.copy(filter = value) }
    }
}
