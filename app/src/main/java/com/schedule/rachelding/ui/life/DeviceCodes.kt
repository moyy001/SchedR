package com.schedule.rachelding.ui.life

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/** One scan, no history. A QR is data, never an Android intent or a payment instruction. */
internal sealed interface DeviceResult {
    class Link internal constructor(val https: String, val tail: String) : DeviceResult {
        val host: String get() = URI(https).host
        override fun toString() = "DeviceResult.Link(redacted)"
    }
    data object IdentifierOnly : DeviceResult
    data object Multiple : DeviceResult
    data object Unsupported : DeviceResult
}

/** Only pass through a device landing page. The provider, not the shape of its code,
 * determines the actual machine, available modes, availability, and price. */
internal object DeviceCodes {
    private val serial = Regex("[0-9]{15}")
    private val uuid = Regex("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
    private val ticket = Regex("[A-Za-z0-9_-]{8,64}")
    private val item = Regex("[A-Za-z0-9_-]{6,80}")
    private val number = Regex("[0-9]{6,32}")
    private val path = Regex("(?:/[a-zA-Z0-9_-]{1,80}){0,8}(?:[.]html)?/?")
    private val inert = Regex("[a-zA-Z0-9_-]{1,64}")
    private val hints = setOf(
        "channel", "orgid", "shopid", "type", "devicetype", "source",
        "categorycode", "from", "v", "scene", "t", "timestamp", "version",
    )
    private val deviceRoutes = setOf(
        "skip", "q", "qr", "qrcode", "scan", "device", "goods", "nqt", "sn", "sku",
        "equipment", "machine", "index", "pages", "code", "app", "devices", "water", "shower",
        "h5", "wash", "dryer", "hairdryer", "v1", "v2",
    )

    fun identify(input: String?): DeviceResult {
        if (input == null || input.length !in 1..1536) return DeviceResult.Unsupported
        val value = input.trim()
        if (uuid.matches(value) || number.matches(value)) return DeviceResult.IdentifierOnly
        if (value.any { it.code !in 33..126 || it == '\\' }) return DeviceResult.Unsupported
        return runCatching { parse(value) }.getOrNull() ?: DeviceResult.Unsupported
    }

    private fun parse(value: String): DeviceResult.Link? {
        val uri = URI(if ("://" in value) value else "https://$value")
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (uri.scheme.lowercase(Locale.ROOT) !in setOf("http", "https")) return null
        if (uri.rawUserInfo != null || uri.port != -1 || !host.equals(uri.rawAuthority, true)) return null
        if (host != "qiekj.com" && !host.endsWith(".qiekj.com")) return null
        // Reject hidden second destinations and mixed route/query identities.
        val fragment = uri.rawFragment
        if (fragment != null && (!fragment.startsWith("/") || uri.rawQuery != null)) return null
        val route = uri.rawPath.orEmpty()
        val inner = fragment?.substringBefore('?').orEmpty()
        if (!path.matches(route) || !path.matches(inner)) return null
        val pieces = (route.split('/') + inner.split('/')).filter { it.isNotEmpty() }
            .map { it.removeSuffix(".html") }
        val last = pieces.lastOrNull()
        val pathId = last?.takeIf {
            uuid.matches(it) || (pieces.size >= 2 && item.matches(it) &&
                it.lowercase(Locale.ROOT) !in deviceRoutes && it.any(Char::isDigit))
        }
        val routes = if (pathId == null) pieces else pieces.dropLast(1)
        if (routes.any { it.lowercase(Locale.ROOT) !in deviceRoutes }) return null
        var id: String? = pathId
        var primary = if (pathId == null) "" else "path"
        val query = uri.rawQuery ?: fragment?.substringAfter('?', "")
        val names = mutableSetOf<String>()
        val built = mutableListOf<String>()
        if (!query.isNullOrEmpty()) {
            for (part in query.split('&')) {
                val key = part.substringBefore('=')
                val k = key.lowercase(Locale.ROOT)
                if (!names.add(k) || names.size > 12) return null
                val v = URLDecoder.decode(part.substringAfter('=', ""), "UTF-8")
                when (k) {
                    "sn" -> if (!serial.matches(v)) return null
                    "nqt" -> if (!ticket.matches(v)) return null
                    "q", "code" -> if (!uuid.matches(v)) return null
                    "goodsid", "goods_id", "skuid", "sku_id", "id", "deviceid" ->
                        if (!item.matches(v)) return null
                    in hints -> {
                        if (!inert.matches(v)) return null
                        built += "$key=$v"
                        continue
                    }
                    else -> return null
                }
                // Some device labels describe a machine and one of its outlets.
                // Allow only the complementary goods+SKU pair, not two target machines.
                val role = k.replace("_", "")
                if (primary.isEmpty()) {
                    primary = role
                    id = v
                } else if ((primary == "goodsid" && role == "skuid") ||
                    (primary == "skuid" && role == "goodsid")) {
                    if (role == "goodsid") id = v
                    primary = "pair"
                } else return null
                built += "$key=$v"
            }
        }
        val tail = id?.takeLast(4) ?: return null
        val clean = buildString {
            append("https://").append(host).append(route.ifEmpty { "/" })
            if (fragment != null) append('#').append(inner)
            if (built.isNotEmpty()) append('?').append(built.joinToString("&"))
        }
        return DeviceResult.Link(clean, tail)
    }
}
