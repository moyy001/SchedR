package com.aggapp.app.ui

import com.aggapp.core.model.ExpressDetail
import com.aggapp.core.model.ExpressItem
import com.aggapp.core.model.ExpressStatus
import com.aggapp.core.model.Platform
import com.aggapp.core.model.TrackPoint

/** Presentation data only. The host does not import or persist the WebView session. */
internal enum class Binding(val label: String) {
    NONE("未登录"), OK("已登录"), RELOGIN("需重登"), FAILED("同步失败");

    companion object {
        fun from(value: Any?) = when (value) {
            "ok" -> OK
            "needsRelogin" -> RELOGIN
            "syncFailed" -> FAILED
            else -> NONE
        }
    }
}

internal val parcelPlatforms = listOf(Platform.TAOBAO, Platform.JD, Platform.PDD)
internal fun Platform.parclyKey() = name.lowercase()
internal fun parcelPlatform(key: Any?) = when (key) {
    "taobao", "cainiao", "tmall" -> Platform.TAOBAO
    "jd" -> Platform.JD
    "pdd" -> Platform.PDD
    else -> null
}

internal enum class FetchResult(val summary: String) {
    OK("已更新"),
    RECENT("已更新近期订单，较早的订单可能未显示"),
    EXPIRED("登录已失效，请重新登录"),
    TIMEOUT("连接超时，保留上次记录"),
    TRACKS("部分物流轨迹未返回"),
    STATION("驿站信息未完全更新"),
    LIST("订单列表未拉完整"),
    INCOMPLETE("更新未完成，保留上次记录");

    companion object {
        fun parse(code: String?) = entries.find { it.name.equals(code, ignoreCase = true) }
    }
}

internal data class AccountHealth(
    val enabled: Boolean,
    val summary: String,
    val last: Long?,
    val next: Long?,
    val errors: Int,
    val hours: Int?,
)

internal data class HealthRecord(val platform: Platform, val time: Long, val outcome: String)

internal data class SyncedParcel(
    val id: String,
    val item: ExpressItem,
    val label: String,
    val courier: String,
    val canRestore: Boolean,
) {
    // A pending platform order isn't a shipment. Ignore old or mismatched timeline rows.
    val hasShipment: Boolean get() = item.shippingPhase != "pendingShipment"

    fun detail(raw: Any?): ExpressDetail {
        val tracks = if (!hasShipment) emptyList() else (raw as? List<*>)?.filterIsInstance<Map<*, *>>().orEmpty().map {
            TrackPoint(it.text("op"), it.text("time"), it.text("text"))
        }
        return ExpressDetail(
            trackingNo = item.trackingNo.orEmpty(),
            statusDesc = label,
            courier = courier,
            goodsName = item.summary,
            goodsImage = item.imageUrl,
            tracks = tracks,
            orderNo = item.orderNo,
            stationPhone = item.stationPhone,
        )
    }
}

internal data class ParcelState(
    val ready: Boolean = false,
    val startupError: Boolean = false,
    val syncing: Boolean = false,
    val issue: Boolean = false,
    val bindings: Map<Platform, Binding> = emptyMap(),
    val boundAt: Map<Platform, Long> = emptyMap(),
    val syncedAt: Map<Platform, Long> = emptyMap(),
    val outcomes: Map<Platform, FetchResult> = emptyMap(),
    val packages: Map<String, SyncedParcel> = emptyMap(),
    val aliases: Map<String, String> = emptyMap(),
    val points: List<String> = emptyList(),
    val removed: Int = 0,
    val keepEnabled: Boolean = false,
    val health: Map<Platform, AccountHealth> = emptyMap(),
    val records: List<HealthRecord> = emptyList(),
    val successRate: Double? = null,
) {
    val bound: Set<Platform> get() = bindings.filterValues { it != Binding.NONE }.keys
    fun status(platform: Platform) = bindings[platform] ?: Binding.NONE
}

private fun Map<*, *>.text(key: String) = (this[key] as? String)?.trim()?.takeIf { it.isNotEmpty() }
private fun Map<*, *>.rows(key: String) = (this[key] as? List<*>)?.filterIsInstance<Map<*, *>>().orEmpty()
private fun Map<*, *>.long(key: String) = (this[key] as? Number)?.toLong()
private fun Map<*, *>.platform() = parcelPlatform(this["id"])

internal fun parseParcelState(payload: Map<*, *>): ParcelState {
    val keep = (payload["keep"] as? Map<*, *>).orEmpty()
    val accounts = payload.rows("platforms")
    val parcels = payload.rows("packages").mapNotNull { row ->
        val id = row.text("id") ?: return@mapNotNull null
        val platform = parcelPlatform(row["source"]) ?: return@mapNotNull null
        val label = row.text("label").orEmpty()
        val status = when (row["segment"]) {
            "wait" -> ExpressStatus.WAIT_PICKUP
            "transit" -> ExpressStatus.IN_TRANSIT
            "finished" -> ExpressStatus.PICKED
            else -> return@mapNotNull null
        }
        val item = ExpressItem(
            id = "parcly:$id",
            platform = platform,
            station = row.text("station") ?: UNKNOWN_STATION,
            stationAddress = row.text("place"),
            trackingNo = row.text("tracking")?.takeIf { it.normalizedWaybill() != null },
            courier = row.text("courier"),
            orderNo = row.text("orderNo")?.takeUnless { it == row.text("tracking") },
            stationPhone = row.text("stationPhone"),
            pickupCode = row.text("code")?.takeIf { status == ExpressStatus.WAIT_PICKUP },
            summary = row.text("title") ?: row.text("place") ?: label,
            imageUrl = row.text("image")?.takeIf { it.startsWith("https://") },
            status = status,
            shippingPhase = row.text("status")?.takeIf {
                status == ExpressStatus.IN_TRANSIT && it in setOf("pendingShipment", "transit", "delivering")
            },
            arrivedAt = row.long("arrived"),
        )
        item.id to SyncedParcel(id, item, label, row.text("courier").orEmpty(), row["status"] == "pickedUp")
    }.toMap()
    return ParcelState(
        ready = true,
        syncing = payload["syncing"] == true,
        issue = payload["hasIssue"] == true,
        syncedAt = accounts.mapNotNull { row ->
            val id = row.platform() ?: return@mapNotNull null
            val grant = row.long("boundAt") ?: return@mapNotNull null
            if (Binding.from(row["state"]) == Binding.NONE) return@mapNotNull null
            row.long("lastSuccess")?.takeIf { it >= grant }?.let { id to it }
        }.toMap(),
        outcomes = accounts.mapNotNull { row ->
            val id = row.platform() ?: return@mapNotNull null
            if (Binding.from(row["state"]) == Binding.NONE) return@mapNotNull null
            FetchResult.parse(row.text("outcome"))?.let { id to it }
        }.toMap(),
        bindings = accounts.mapNotNull { row -> row.platform()?.let { it to Binding.from(row["state"]) } }.toMap(),
        boundAt = accounts.mapNotNull { row ->
            val time = row.long("boundAt") ?: return@mapNotNull null
            row.platform()?.let { it to time }
        }.toMap(),
        packages = parcels,
        points = (payload["points"] as? List<*>)?.filterIsInstance<String>().orEmpty(),
        aliases = (payload["aliases"] as? Map<*, *>)?.entries?.mapNotNull {
            val from = it.key as? String ?: return@mapNotNull null
            val target = it.value as? String ?: return@mapNotNull null
            from to target
        }?.toMap().orEmpty(),
        removed = payload.long("removed")?.toInt() ?: 0,
        keepEnabled = keep["enabled"] == true,
        successRate = (keep["successRate"] as? Number)?.toDouble(),
        health = keep.rows("platforms").mapNotNull { row ->
            val p = row.platform() ?: return@mapNotNull null
            p to AccountHealth(
                row["enabled"] == true, row.text("health").orEmpty(), row.long("last"), row.long("next"),
                row.long("failures")?.toInt() ?: 0, row.long("hours")?.toInt(),
            )
        }.toMap(),
        records = keep.rows("recent").mapNotNull { row ->
            val p = row.platform() ?: return@mapNotNull null
            val time = row.long("at") ?: return@mapNotNull null
            HealthRecord(p, time, row.text("outcome").orEmpty())
        },
    )
}

/** Exact, case-insensitive match on a real waybill, never a package id, phone or pickup code. */
internal fun String?.normalizedWaybill(): String? = this?.filterNot { it.isWhitespace() }?.uppercase()
    ?.takeIf { it.length in 1..80 && it != "NULL" && it.any { c -> c.isLetterOrDigit() } &&
        it.all { c -> c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_' } }

internal fun ParcelState.lookup(input: String): SyncedParcel? {
    val no = input.normalizedWaybill() ?: return null
    return packages.values.firstOrNull { it.item.trackingNo.normalizedWaybill() == no }
}

internal fun ParcelState.lookupHint(): String = when {
    startupError -> "服务暂时不可用，请返回快递页重试"
    !ready || syncing -> "正在同步，请稍后查询"
    bound.isEmpty() -> "请先在「快递 → 我的」登录购物平台"
    bindings.containsValue(Binding.RELOGIN) -> "登录已失效，请在「快递 → 我的」重新登录"
    issue || bindings.containsValue(Binding.FAILED) -> "部分平台同步失败，请重试"
    else -> "已绑定的订单中没有这个运单号，请核对单号或平台账户"
}

/** Rebuild every section from the same snapshot. Preserve only local SMS and transient UI. */
internal fun ExpressUiState.withParcly(data: ParcelState): ExpressUiState {
    val rows = mergeParcels(data.packages.values.map { it.item })
    fun groups(vararg states: ExpressStatus) = rows.filter { it.status in states }
        .groupBy { it.station }.map { StationGroup(it.key, it.value) }
    return copy(
        loading = data.syncing || (!data.ready && !data.startupError),
        loggedInPlatforms = data.bound,
        stations = groups(ExpressStatus.WAIT_PICKUP),
        inTransit = groups(ExpressStatus.IN_TRANSIT, ExpressStatus.UNKNOWN),
        picked = groups(ExpressStatus.PICKED, ExpressStatus.TIMEOUT),
        error = when {
            data.startupError -> "快递服务未启动，请重试"
            data.bindings.containsValue(Binding.RELOGIN) -> {
                val names = data.bindings.filterValues { it == Binding.RELOGIN }.keys.joinToString("、") { it.label }
                "${names}需重登，已保留原有包裹。请到「快递 → 我的」重新登录"
            }
            data.issue || data.bindings.containsValue(Binding.FAILED) -> data.outcomes.entries
                .firstOrNull { it.value != FetchResult.OK && it.value != FetchResult.RECENT }
                ?.let { "${it.key.label}：${it.value.summary}" }
                ?: "部分订单或物流未能更新，已保留可用记录"
            else -> null
        },
    )
}
