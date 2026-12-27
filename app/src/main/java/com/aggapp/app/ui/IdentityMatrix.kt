package com.aggapp.app.ui

import com.aggapp.core.model.CodeType
import com.aggapp.core.model.acceptsIdentity
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.oned.Code128Writer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** No Android dependency. Keep the quiet zone and don't crop a wide Code 128. */
internal fun identityMatrix(
    type: CodeType, content: String, width: Int, height: Int,
): BitMatrix {
    require(width > 0 && height > 0 && type.acceptsIdentity(content))
    return when (type) {
        CodeType.QR -> {
            val side = minOf(width, height)
            QRCodeWriter().encode(
                content, BarcodeFormat.QR_CODE, side, side,
                mapOf(
                    EncodeHintType.MARGIN to 4,
                    EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                    EncodeHintType.CHARACTER_SET to "UTF-8",
                ),
            )
        }
        CodeType.BARCODE -> Code128Writer().encode(
            content, BarcodeFormat.CODE_128, width, height, mapOf(EncodeHintType.MARGIN to 20),
        )
        else -> error("Unsupported identity symbol")
    }
}
