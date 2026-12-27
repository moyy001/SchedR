package com.schedule.rachelding.ui.laundry

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TimetableTheme {
                val state by model.state.collectAsStateWithLifecycle()
                LaundryPage(
                    state = state, back = { finish() }, refresh = { model.refresh() },
                    chooseType = model::chooseType, chooseBuilding = model::chooseBuilding,
                    pin = model::togglePin, filter = model::filter,
                )
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (isActive) {
                    model.refresh(automatic = true)
                    delay(60_000)
                }
            }
        }
    }

    companion object {
        fun open(context: Context) {
            context.startActivity(Intent(context, LaundryActivity::class.java))
        }
    }
}

/** Only building choices are saved. No account, tracking IDs or machine inventory on disk. */
internal class LaundryViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("laundry_512", Context.MODE_PRIVATE)
    private val api = LaundryApi()
    private val mutable = MutableStateFlow(
        LaundryState(
            selected = preferences.getString("last", null) ?: CampusLaundry.DEFAULT_BUILDING,
            pinned = preferences.getString("pin", null),
            loading = true,
        ),
    )
    val state = mutable.asStateFlow()
    private var inFlight = false
    private var lastStart: Long? = null

    fun refresh(automatic: Boolean = false) {
        if (inFlight) return
        val now = SystemClock.elapsedRealtime()
        // Rotate/resume without refetching fresh data; explicit refresh remains available.
        if (automatic && lastStart?.let { now - it < 45_000 } == true &&
            state.value.stock.values.none { it.error != null }) return
        inFlight = true
        lastStart = now
        mutable.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                val stock = api.refresh(state.value.stock)
                // Re-read selection after I/O so taps during a manual refresh always win.
                mutable.update { it.refreshed(stock) }
            } finally {
                inFlight = false
                mutable.update { it.copy(loading = false) }
            }
        }
    }

    fun chooseType(value: Appliance) {
        mutable.update { if (it.type == value) it else it.copy(type = value, filter = null) }
    }

    fun chooseBuilding(value: String) {
        if (value !in state.value.buildings) return
        preferences.edit().putString("last", value).apply()
        mutable.update { it.copy(selected = value, filter = null) }
    }

    fun togglePin() {
        val current = state.value
        val selected = current.selected ?: return
        if (selected !in current.buildings) return
        val next = selected.takeUnless { it == current.pinned }
        preferences.edit().putString("pin", next).putString("last", selected).apply()
        mutable.update { it.copy(pinned = next) }
    }

    fun filter(value: Condition?) {
        mutable.update { it.copy(filter = value) }
    }
}
