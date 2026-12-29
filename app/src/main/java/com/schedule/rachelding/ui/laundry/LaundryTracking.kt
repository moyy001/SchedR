package com.schedule.rachelding.ui.laundry

import java.util.UUID
import org.json.JSONObject

private const val MINUTE = 60_000L
internal const val REFRESH_MS = MINUTE
internal const val MAX_RUN = 12 * 60 * MINUTE
internal const val MAX_LATENESS = 60 * MINUTE

/** Never make a manual refresh just before a scheduled tick cost a whole extra minute. */
internal fun waitForRefresh(now: Long, last: Long?, busy: Boolean, failed: Boolean): Long = when {
    busy -> 1_000L
    last == null || last > now || failed -> 0L
    else -> (REFRESH_MS - (now - last)).coerceAtLeast(0L)
}

internal fun Machine.minutesLeft(now: Long): Long? {
    val finish = finishAt ?: return null
    if (status != Condition.RUNNING || finish <= now || now < 0 || finish > Long.MAX_VALUE - MAX_LATENESS || finish - now > MAX_RUN) return null
    return (finish - now - 1) / MINUTE + 1
}

/** The provider exposes finishTime, not cycle length. Track only the interval we can observe. */
internal fun Machine.observed(previous: Machine?, now: Long): Machine {
    if (minutesLeft(now) == null) return if (observedAt == null) this else copy(observedAt = null)
    val first = previous?.takeIf {
        it.id == id && it.name == name && it.status == Condition.RUNNING && it.finishAt == finishAt
    }?.observedAt
    return copy(observedAt = first?.takeIf { it <= now } ?: now)
}

internal fun Machine.progress(now: Long, since: Long? = observedAt): Float? {
    if (status != Condition.RUNNING) return null
    val end = finishAt ?: return null
    val first = since ?: return null
    if (first < 0L || first >= end || end - first > MAX_RUN) return null
    return when {
        now <= first -> 0f
        now >= end -> 1f
        else -> ((now - first).toDouble() / (end - first)).toFloat()
    }
}

/** Keep natural machine order within each group. Put the next available machine first. */
internal fun List<Machine>.byAvailability(): List<Machine> = sortedWith(
    compareBy<Machine> { it.status.ordinal }
        .thenBy { if (it.status == Condition.RUNNING) it.finishAt ?: Long.MAX_VALUE else 0L },
)

internal val Appliance.action get() = if (this == Appliance.WASH) "洗涤" else "烘干"
internal val Appliance.done get() = if (this == Appliance.WASH) "洗完" else "烘干结束"

internal data class LaundryWatch(
    val token: String,
    val type: Appliance,
    val id: Long,
    val name: String,
    val since: Long,
    val due: Long,
    val previewAt: Long? = null,
    val savedAt: Long = since,
    val estimateChanged: Boolean = false,
) {
    val building get() = CampusLaundry.building(name)
    fun sameDevice(kind: Appliance, machine: Machine) = kind == type && machine.id == id && machine.name == name
    fun sameRun(kind: Appliance, machine: Machine) = sameDevice(kind, machine) &&
        !estimateChanged && machine.status == Condition.RUNNING && machine.finishAt == due

    fun encode(): String = JSONObject()
        .put("category", type.code).put("id", id).put("name", name)
        .put("since", since).put("due", due).put("preview", previewAt)
        .put("savedAt", savedAt).put("changed", estimateChanged).toString()

    // The preview is advisory only. Its callback must never consume the due-time token.
    fun withPreview(minutes: Int, now: Long): LaundryWatch {
        val time = due - minutes * MINUTE
        return copy(previewAt = time.takeIf { minutes in PREVIEW_CHOICES && minutes > 0 && it > now })
    }

    fun previewReady(now: Long): Boolean =
        previewAt != null && now >= previewAt && now < due - 30_000L

    fun disposition(now: Long, latest: Machine?): Disposition = when {
        now > due + MAX_LATENESS -> Disposition.EXPIRED
        now < since -> Disposition.WAIT
        latest != null && sameDevice(type, latest) && latest.status == Condition.IDLE -> Disposition.IDLE
        now < due -> Disposition.WAIT
        latest != null && sameDevice(type, latest) && latest.status == Condition.RUNNING -> Disposition.BUSY
        else -> Disposition.CHECK
    }

    companion object {
        fun from(kind: Appliance, machine: Machine, now: Long): LaundryWatch? {
            if (machine.id <= 0L || machine.name.isBlank() || machine.name.length > 64 ||
                machine.minutesLeft(now) == null) return null
            val since = machine.observedAt?.takeIf { it in 0..now && machine.finishAt!! - it <= MAX_RUN } ?: now
            return LaundryWatch(UUID.randomUUID().toString(), kind, machine.id, machine.name, since, machine.finishAt!!, savedAt = now)
        }
        fun decode(token: String, json: String): LaundryWatch? = runCatching {
            require(UUID.fromString(token).toString() == token)
            val v = JSONObject(json)
            val since = v.getLong("since")
            val end = v.getLong("due")
            val name = v.getString("name")
            val id = v.getLong("id")
            require(id > 0L && name.isNotBlank() && name.length <= 64)
            require(since >= 0L && end > since && end - since <= MAX_RUN && end <= Long.MAX_VALUE - MAX_LATENESS)
            val kind = Appliance.entries.first { it.code == v.getString("category") }
            // 2.1.119 stored observation start but not the actual subscription time.
            val saved = v.optLong("savedAt", since)
            require(saved in since until end)
            val changed = v.optBoolean("changed", false)
            val preview = v.optLong("preview", -1L).takeIf { !changed && it in (saved + 1) until end }
            LaundryWatch(token, kind, id, name, since, end, preview, saved, changed)
        }.getOrNull()
    }
}

internal enum class Disposition { WAIT, IDLE, BUSY, CHECK, EXPIRED }

internal fun LaundryWatch.message(result: Disposition): String? = when (result) {
    Disposition.IDLE -> "设备已空闲，请到现场核对并及时取衣。"
    Disposition.BUSY -> "预计结束时间已到，平台仍显示运行中。请刷新确认。"
    Disposition.CHECK -> "预计结束时间已到，暂未确认设备已空闲。请查看最新状态。"
    Disposition.WAIT, Disposition.EXPIRED -> null
}
