package com.schedule.rachelding.ui.laundry

import java.util.UUID
import org.json.JSONObject

internal val PREVIEW_CHOICES = listOf(0, 3, 5, 10)
internal const val WATCH_WINDOW = 120 * REFRESH_MS
internal const val VACANCY_INTERVAL = 3 * REFRESH_MS

internal fun Stock.fresh(now: Long): Boolean =
    error == null && updatedAt != null && requestedAt != null &&
        requestedAt in (now - 90_000L)..now && updatedAt in requestedAt..now

// A slow foreground batch must not supersede a newer poll (or vice versa).
internal fun Stock.newSnapshot(now: Long, lastRequest: Long): Boolean =
    fresh(now) && (lastRequest > now || requestedAt!! > lastRequest)

internal fun Stock.full(building: String, now: Long): Boolean {
    if (building == CampusLaundry.OTHER || building.isBlank() || !fresh(now)) return false
    val rows = at(building)
    return rows.any { it.status == Condition.RUNNING } && rows.none { it.status == Condition.IDLE }
}

internal data class VacancyWatch(
    val token: String, val type: Appliance, val building: String, val since: Long,
) {
    val expires get() = since + WATCH_WINDOW
    fun active(now: Long) = now in since until expires

    fun findIdle(kind: Appliance, data: Stock, now: Long): Machine? {
        if (!active(now) || type != kind || !data.fresh(now) || data.requestedAt!! <= since) return null
        return data.at(building).firstOrNull { it.status == Condition.IDLE && it.id > 0L && it.reserve != 0 }
    }

    fun deliver(
        kind: Appliance, data: Stock, now: Long,
        notified: Set<Long> = emptySet(), post: (Machine) -> Boolean,
    ): Boolean {
        val row = findIdle(kind, data, now) ?: return false
        // A successful single-machine alert fulfils the same vacancy request once.
        return row.id in notified || post(row)
    }

    fun encode(): String = JSONObject().put("building", building).put("type", type.code)
        .put("since", since).toString()

    companion object {
        fun start(kind: Appliance, building: String, data: Stock, now: Long): VacancyWatch? =
            if (!data.full(building, now)) null
            else VacancyWatch(UUID.randomUUID().toString(), kind, building, now)

        fun decode(key: String, value: String): VacancyWatch? = runCatching {
            require(UUID.fromString(key).toString() == key)
            val json = JSONObject(value)
            val building = json.getString("building")
            require(building.isNotBlank() && building.length <= 32 && building != CampusLaundry.OTHER)
            val type = Appliance.entries.first { it.code == json.getString("type") }
            val since = json.getLong("since")
            require(since in 0..(Long.MAX_VALUE - WATCH_WINDOW))
            VacancyWatch(key, type, building, since)
        }.getOrNull()
    }
}

internal fun vacancyDelay(now: Long, last: Long?, expires: Long): Long {
    val delay = if (last == null || last > now) 0L else (VACANCY_INTERVAL - (now - last)).coerceAtLeast(0L)
    return minOf(delay, (expires - now).coerceAtLeast(0L))
}
