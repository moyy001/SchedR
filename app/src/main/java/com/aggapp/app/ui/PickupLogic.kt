package com.aggapp.app.ui

import com.aggapp.app.sms.SmsCodeExtractor.SmsPickup
import com.aggapp.core.model.ExpressItem
import com.aggapp.core.model.ExpressStatus
import com.aggapp.core.model.Platform
import com.aggapp.core.model.TrackPoint

internal fun String?.displayValue(): String? = this?.trim()
    ?.takeUnless { it.isEmpty() || it == "-" || it.equals("null", ignoreCase = true) }

/** 提示语（如“凭手机尾号取件”）不是取件码，不能做成可复制的数字按钮。 */
internal fun String?.pickupNumber(): String? = displayValue()?.takeIf { code ->
    code.any { it.isLetterOrDigit() } && code.all {
        it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' || it in "-－–— ·_"
    }
}

// 兼容旧版无运单号的包裹；承运商是订单属性，不等同于账号平台。
internal val ExpressItem.parcelKey: String
    get() = trackingNo.displayValue() ?: "local:${platform.name}:$id"

internal fun ExpressItem.carrierLabel(overrideName: String? = null): String {
    val name = overrideName.displayValue() ?: courier.displayValue()
    return when (name?.uppercase()) {
        "YUNDA", "YUNDAEX", "YD" -> "韵达快递"
        "ZHONGTONG", "ZTO" -> "中通快递"
        "SHENTONG", "STO" -> "申通快递"
        "YUANTONG", "YTO" -> "圆通速递"
        "JITU", "JT", "J&T" -> "极兔速递"
        "EMS" -> "邮政 EMS"
        "SF", "SHUNFENG" -> "顺丰速运"
        "JD", "JINGDONG" -> "京东物流"
        else -> name ?: "快递包裹"
    }
}

internal const val UNKNOWN_STATION = "未提供驿站"

internal val ExpressItem.stationShortName: String?
    get() = when {
        station.endsWith("菜鸟驿站") -> "菜鸟驿站"
        station.endsWith("妈妈驿站") -> "妈妈驿站"
        station.endsWith("多多驿站") -> "多多驿站"
        else -> station.displayValue()
    }

internal val ExpressItem.stateLabel: String
    get() = when (status) {
        ExpressStatus.WAIT_PICKUP -> "待取件"
        ExpressStatus.IN_TRANSIT -> when (shippingPhase) {
            "pendingShipment" -> "待发货"
            "delivering" -> "派送中"
            else -> "运输中"
        }
        ExpressStatus.PICKED -> "已完成"
        ExpressStatus.TIMEOUT -> "已超时"
        ExpressStatus.UNKNOWN -> "待更新"
    }

internal fun mergeParcels(items: List<ExpressItem>): List<ExpressItem> {
    val result = linkedMapOf<String, ExpressItem>()
    for (item in items) {
        val key = item.parcelKey
        val old = result[key]
        if (old == null) {
            result[key] = item
            continue
        }
        // 相同运单的取件码优先于提示语。沿用主记录的平台、原始数据和订单号，避免串单。
        fun rank(p: ExpressItem): Int = when {
            p.status == ExpressStatus.WAIT_PICKUP && p.pickupCode.pickupNumber() != null -> 4
            p.status == ExpressStatus.WAIT_PICKUP -> 3
            p.status == ExpressStatus.PICKED || p.status == ExpressStatus.TIMEOUT -> 2
            p.status == ExpressStatus.IN_TRANSIT -> 1
            else -> 0
        }
        val main = if (rank(item) > rank(old)) item else old
        val other = if (main === item) old else item
        val samePlatform = main.platform == other.platform
        val sameStation = main.station.isBlank() || main.station.trim() == other.station.trim()
        result[key] = main.copy(
            station = main.station.displayValue() ?: other.station,
            stationAddress = main.stationAddress.displayValue() ?: other.stationAddress.takeIf { sameStation },
            stationPhone = main.stationPhone.displayValue() ?: other.stationPhone.takeIf { sameStation },
            pickupCode = main.pickupCode.displayValue() ?: other.pickupCode.takeIf { main.status == other.status },
            courier = main.courier.displayValue() ?: other.courier,
            orderNo = main.orderNo.displayValue() ?: other.orderNo.takeIf { samePlatform },
            summary = main.summary.displayValue() ?: other.summary,
            imageUrl = main.imageUrl.displayValue() ?: other.imageUrl,
            arrivedAt = listOfNotNull(main.arrivedAt, other.arrivedAt).minOrNull(),
            fetchDeadline = main.fetchDeadline ?: other.fetchDeadline,
        )
    }
    return result.values.toList()
}

internal sealed interface PickupEntry {
    val key: String
    val code: String?

    data class Parcel(val item: ExpressItem) : PickupEntry {
        override val key get() = "parcel:${item.parcelKey}"
        override val code get() = item.pickupCode.pickupNumber()
    }

    data class Message(val sms: SmsPickup) : PickupEntry {
        override val key get() = "sms:${sms.id}"
        override val code get() = sms.code.pickupNumber()
    }
}

internal data class PickupGroup(val station: String, val entries: List<PickupEntry>)

internal class PickupBoardData(
    val pending: List<PickupGroup>,
    val transit: List<PickupGroup>,
    val completed: List<PickupGroup>,
) {
    val pendingCount = pending.sumOf { it.entries.size }
    val codeCount = pending.sumOf { group -> group.entries.count { it.code != null } }
    private val open = transit.flatMap { it.entries }.filterIsInstance<PickupEntry.Parcel>()
    val shipping = open.filterNot { it.item.shippingPhase == "pendingShipment" }
    val awaitingDispatch = open.filter { it.item.shippingPhase == "pendingShipment" }
    val transitCount = shipping.size
    val completedCount = completed.sumOf { it.entries.size }
}

/** 同一份数据生成卡片、驿站小计和页首数量。平台结果陆续到达时也能即时去重。 */
internal fun pickupBoard(ui: ExpressUiState): PickupBoardData {
    val platformCodes = (ui.stations + ui.picked).flatMap { it.items }
        .mapNotNull { item -> item.pickupCode.pickupNumber()?.let { it to item.station.trim() } }
        .groupBy({ it.first }, { it.second })
    val messages = ui.smsPickups.distinctBy { it.id }.filterNot { sms ->
        val station = sms.station.trim()
        platformCodes[sms.code.trim()].orEmpty().any {
            it.isBlank() || station.isBlank() || it == station ||
                (it.endsWith(station) || station.endsWith(it)) &&
                (it == "菜鸟驿站" || station == "菜鸟驿站")
        }
    }
    val (done, waiting) = messages.partition { it.id in ui.smsPickedIds }
    fun group(parcels: List<StationGroup>, texts: List<SmsPickup> = emptyList()): List<PickupGroup> {
        val groups = linkedMapOf<String, MutableList<PickupEntry>>()
        fun add(station: String, entry: PickupEntry) {
            groups.getOrPut(station.trim().ifBlank { UNKNOWN_STATION }) { mutableListOf() }.add(entry)
        }
        parcels.forEach { g -> g.items.forEach { add(g.stationName, PickupEntry.Parcel(it)) } }
        texts.forEach { add(it.station, PickupEntry.Message(it)) }
        return groups.map { PickupGroup(it.key, it.value) }
    }
    return PickupBoardData(group(ui.stations, waiting), group(ui.inTransit), group(ui.picked, done))
}

internal fun List<TrackPoint>.visibleTracks() = filterNot {
    it.description.isNullOrBlank() && it.opName.isNullOrBlank() && it.opTime.isNullOrBlank()
}.distinct()

/** 高亮完整座机、手机和常见客服电话。保持原展示格式；传给拨号器的只包含数字和可选的 +86。 */
internal data class PhoneSpan(val range: IntRange, val display: String, val dial: String)

private val phonePattern = Regex(
    """(?<![0-9A-Za-z+*#－-])(?:(?:\+86[ -]?)?1[3-9][0-9][ -]?[0-9]{4}[ -]?[0-9]{4}|0[1-9][0-9]{1,2}[-－ ]?[0-9]{7,8}|(?:400|800)[ -]?[0-9]{3}[ -]?[0-9]{4}|95[0-9]{3,4}|11183)(?![0-9A-Za-z*#－-])""",
)
private val nonTelephone = Regex("""(?:单号|编号|订单|取件码|提货码|验证码|尾号)[：:\s【（(\[]*$""")
private val stationContact = Regex("""(?:驿站|站点|取件点|代收点|自提点)的?(?:联系|客服|服务)?(?:电话|热线|手机|号码)[：:\s【（(\[]*$""")

internal fun phoneSpans(text: String): List<PhoneSpan> = phonePattern.findAll(text).mapNotNull { match ->
    val before = text.substring((match.range.first - 20).coerceAtLeast(0), match.range.first)
    if (nonTelephone.containsMatchIn(before)) return@mapNotNull null
    PhoneSpan(match.range, match.value, match.value.filter { it in '0'..'9' || it == '+' })
}.toList()

/** 站点字段须为完整号码；轨迹只采纳「驿站电话：…」等明确标注，不能把派件员或总部电话当成驿站电话。 */
internal fun pickupContact(item: ExpressItem, detail: com.aggapp.core.model.ExpressDetail?): PhoneSpan? {
    if (item.status != ExpressStatus.WAIT_PICKUP) return null
    for (number in listOfNotNull(detail?.stationPhone, item.stationPhone)) {
        val raw = number.trim()
        phoneSpans(raw).singleOrNull()?.takeIf { it.display == raw }?.let { return it }
    }
    for (point in detail?.tracks.orEmpty()) {
        val text = point.description ?: continue
        phoneSpans(text).firstOrNull {
            stationContact.containsMatchIn(text.substring((it.range.first - 20).coerceAtLeast(0), it.range.first))
        }?.let { return it }
    }
    return null
}
