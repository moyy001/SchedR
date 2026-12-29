package com.schedule.rachelding.ui.learning

import android.content.Context
import com.aggapp.app.ui.Binding
import com.aggapp.app.ui.FetchResult
import com.aggapp.app.ui.ParcelState
import com.aggapp.app.ui.PickupReminderWorker
import com.aggapp.app.ui.parcelKey
import com.aggapp.core.model.ExpressStatus
import com.schedule.rachelding.ui.agenda.StudyAgendaStore
import com.schedule.rachelding.ui.agenda.StudyEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The parcel engine may be asleep when the afternoon bell rings. Never start a
 * WebView or copy order details. The only cache is a count and its freshness bound. */
internal object AfterSchool {
    private const val MAX_AGE = 24 * 60 * 60_000L
    private const val FILE = "campus_pickup_count"
    private const val COUNT = "pending"
    private const val SYNC = "synced"
    private val current = MutableStateFlow<PickupCount?>(null)
    val pickups = current.asStateFlow()

    data class PickupCount(val count: Int = 0, val synced: Long = 0) {
        fun valid(now: Long): Int = if (count > 0 && synced > 0 && synced <= now &&
            now - synced < MAX_AGE) count else 0
    }

    fun count(snapshot: ParcelState, now: Long): PickupCount {
        if (!snapshot.ready || snapshot.startupError) return PickupCount()
        val valid = snapshot.syncedAt.filter { (platform, at) ->
            val grant = snapshot.boundAt[platform]
            snapshot.status(platform) == Binding.OK && grant != null && grant > 0 &&
                at >= grant && at <= now && now - at < MAX_AGE &&
                when (snapshot.outcomes[platform]) {
                    null, FetchResult.OK, FetchResult.RECENT -> true
                    else -> false
                }
        }
        if (valid.isEmpty()) return PickupCount()
        val keys = mutableSetOf<String>()
        var oldest = now
        for (parcel in snapshot.packages.values) {
            val item = parcel.item
            if (item.status != ExpressStatus.WAIT_PICKUP) continue
            val synced = valid[item.platform] ?: continue
            keys += item.parcelKey
            oldest = minOf(oldest, synced)
        }
        return if (keys.isEmpty()) PickupCount() else PickupCount(keys.size, oldest)
    }

    // Runs only for an existing engine snapshot. A pickup, logout or expired
    // account must clear the old count even when no new packages were fetched.
    fun accept(context: Context, snapshot: ParcelState) {
        val value = count(snapshot, System.currentTimeMillis())
        if (value == current.value) return
        current.value = value
        val editor = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        if (value.count == 0) editor.clear()
        else editor.putInt(COUNT, value.count).putLong(SYNC, value.synced)
        editor.apply()
    }

    fun cached(context: Context): PickupCount {
        current.value?.let { return it }
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return PickupCount(prefs.getInt(COUNT, 0), prefs.getLong(SYNC, 0))
    }

    fun text(pending: Int, rows: List<StudyEntry>, now: Long): String? {
        val tasks = rows.count { it.platform.isNotEmpty() && !it.done && !it.exam && it.deadline > now }
        return listOfNotNull(
            if (pending > 0) "$pending 件快递待取" else null,
            if (tasks > 0) "$tasks 项平台作业待完成" else null,
        ).joinToString(" · ").ifEmpty { null }
    }

    fun summary(context: Context): String? {
        val now = System.currentTimeMillis()
        val pending = if (PickupReminderWorker.canNotify(context)) cached(context).valid(now) else 0
        val tasks = if (StudyAgendaStore.allowed(context)) StudyAgendaStore.entries.value else emptyList()
        return text(pending, tasks, now)
    }
}
