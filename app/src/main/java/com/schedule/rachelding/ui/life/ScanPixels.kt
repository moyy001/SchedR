package com.schedule.rachelding.ui.life

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.qrcode.QRCodeMultiReader
import java.nio.ByteBuffer

/** The image is consumed locally. Only the selected QR's parsed result leaves this layer. */
internal object ScanPixels {
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true)

    fun fromPhoto(width: Int, height: Int, rgb: IntArray): DeviceResult? {
        if (width <= 0 || height <= 0 || width.toLong() * height != rgb.size.toLong()) return null
        return decode(RGBLuminanceSource(width, height, rgb))
    }

    /** Copy the centered square, not the row padding or the off-screen margins. */
    fun fromCamera(width: Int, height: Int, stride: Int, y: ByteBuffer): DeviceResult? {
        val size = minOf(width, height)
        if (size !in 96..2048 || stride < width) return null
        val copy = y.duplicate()
        val start = copy.position() + (height - size) / 2 * stride + (width - size) / 2
        if (start < 0 || start + (size - 1L) * stride + size > copy.limit()) return null
        val plane = ByteArray(size * size)
        for (row in 0 until size) {
            copy.position(start + row * stride)
            copy.get(plane, row * size, size)
        }
        return decode(PlanarYUVLuminanceSource(plane, size, size, 0, 0, size, size, false))
    }

    private fun decode(light: LuminanceSource): DeviceResult? {
        // Check both polarities even after the first success. A light-on-dark code
        // next to a printed label must not be silently ignored when choosing a device.
        var candidate: String? = null
        for (image in arrayOf(light, light.invert())) {
            val hits = try {
                QRCodeMultiReader().decodeMultiple(BinaryBitmap(HybridBinarizer(image)), hints)
            } catch (_: ReaderException) {
                continue
            }
            if (hits.isEmpty()) continue
            if (hits.size > 1 || candidate != null) return DeviceResult.Multiple
            candidate = hits.single().text ?: return DeviceResult.Unsupported
        }
        return candidate?.let(DeviceCodes::identify)
    }
}

/** TextureView already accounts for sensor orientation. Rotate only for display rotation.
 * Preserve aspect, crop around the center and keep the finder aligned with the Y plane. */
internal data class PreviewMapping(val scaleX: Float, val scaleY: Float, val turn: Float) {
    companion object {
        fun fit(w: Int, h: Int, viewW: Int, viewH: Int, sensor: Int, display: Int): PreviewMapping? {
            if (minOf(w, h, viewW, viewH) <= 0) return null
            val naturalWidth = if (sensor % 180 == 0) w else h
            val naturalHeight = if (sensor % 180 == 0) h else w
            val destW = if (display % 180 == 0) viewW else viewH
            val destH = if (display % 180 == 0) viewH else viewW
            val factor = maxOf(destW.toFloat() / naturalWidth, destH.toFloat() / naturalHeight)
            return PreviewMapping(naturalWidth * factor / viewW, naturalHeight * factor / viewH, -display.toFloat())
        }
    }
}
