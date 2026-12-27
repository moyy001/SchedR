package com.aggapp.core.model

/**
 * The existing private Flutter channel only forwards state, value and until.
 * Its request is already bound to a platform. Enforce the same native contract
 * on both ends rather than guessing a format from a live credential's prefix.
 */
internal fun Platform.identityFormat(): CodeType? = when (this) {
    Platform.TAOBAO -> CodeType.QR
    Platform.JD, Platform.PDD -> CodeType.BARCODE
    else -> null
}

internal fun CodeType.acceptsIdentity(value: String): Boolean {
    if (value.isBlank() || value.length > 128) return false
    return when (this) {
        CodeType.QR -> value.none { it.isISOControl() } &&
            value.encodeToByteArray().decodeToString() == value
        CodeType.BARCODE -> value.all { it in ' '..'~' }
        else -> false
    }
}
