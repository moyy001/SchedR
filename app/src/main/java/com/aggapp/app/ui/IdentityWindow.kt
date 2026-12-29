package com.aggapp.app.ui

import com.aggapp.core.model.identityFormat
import com.aggapp.core.model.acceptsIdentity
import com.aggapp.core.model.IdentityCode
import com.aggapp.core.model.Platform
import com.aggapp.core.model.CodeType

/** Only a binding timestamp and an opaque request number leave the UI.
 * Failed parcel synchronization by itself does not mean the account expired. */
internal fun ParcelState.identityBindings(): Map<Platform, Long> {
    if (!ready || startupError) return emptyMap()
    return parcelPlatforms.mapNotNull { p ->
        val time = boundAt[p]?.takeIf { it > 0 } ?: return@mapNotNull null
        if (status(p) == Binding.OK || status(p) == Binding.FAILED) p to time else null
    }.toMap()
}

internal data class CodeRequest(val platform: Platform, val binding: Long, val serial: Long)

/** Only an unavailable transport merits one automatic retry. A new account,
 * a challenge, activation or a rejected/invalid code requires a new decision. */
internal fun mayRetryIdentity(
    status: String?, attempted: Boolean, visible: Boolean, sameBinding: Boolean,
): Boolean = !attempted && visible && sameBinding && (status == null || status == "failure")


/** Main-thread gate: at most one request per platform, invalidated on leaving
 * the screen, signing out, or changing the parcel account. */
internal class IdentityWindow {
    private var serial = 0L
    private val pending = mutableMapOf<Platform, CodeRequest>()

    fun clear() = pending.clear()
    fun loading() = pending.keys.toSet()

    fun begin(p: Platform, bindings: Map<Platform, Long>): CodeRequest? {
        val since = bindings[p] ?: return null
        if (p in pending || p !in parcelPlatforms || since <= 0) return null
        return CodeRequest(p, since, ++serial).also { pending[p] = it }
    }

    fun finish(ticket: CodeRequest, bindings: Map<Platform, Long>): Boolean {
        if (pending[ticket.platform] != ticket) return false
        pending.remove(ticket.platform)
        return bindings[ticket.platform] == ticket.binding
    }
}

internal fun readIdentityCode(platform: Platform, reply: Map<*, *>?, now: Long): IdentityCode? {
    if (reply?.get("state") != "ok" || platform !in parcelPlatforms) return null
    val type = platform.identityFormat() ?: return null
    val content = (reply["value"] as? String)?.takeIf { type.acceptsIdentity(it) } ?: return null
    val until = (reply["until"] as? Number)?.toLong()?.takeIf { it > now } ?: return null
    return IdentityCode(platform, type, content, until)
}

/**
 * The original MaShangQu identity page rendered a printable platform payload
 * as CODE128 even when the transport described it as a QR payload. Keep the
 * network model truthful (Taobao remains QR), and only provide this legacy
 * display form for the UI. Non-printable values return null because the
 * barcode-only page must not silently fall back to a QR symbol.
 */
internal fun legacyBarcodeFor(code: IdentityCode): IdentityCode? {
    if (code.type != CodeType.QR || !code.content.all { it in ' '..'~' }) return null
    return code.copy(type = CodeType.BARCODE)
}
