package com.schedule.rachelding.ui.life

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream

/** Read just the selected content URI, with no media library permission or persistent grant. */
internal fun readDeviceImage(resolver: ContentResolver, uri: Uri): DeviceResult? {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
    val bytes = resolver.openInputStream(uri)?.use { input ->
        val output = ByteArrayOutputStream()
        val block = ByteArray(32 * 1024)
        while (true) {
            val n = input.read(block)
            if (n <= 0) break
            if (output.size() + n > 12 * 1024 * 1024) return null
            output.write(block, 0, n)
        }
        output.toByteArray()
    } ?: return null
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    if (opts.outWidth !in 1..24000 || opts.outHeight !in 1..24000) return null
    opts.inJustDecodeBounds = false
    while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > 1600) {
        opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
    }
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
    try {
        val w = bitmap.width
        val h = bitmap.height
        val rgb = IntArray(w * h)
        bitmap.getPixels(rgb, 0, w, 0, 0, w, h)
        return ScanPixels.fromPhoto(w, h, rgb)
    } finally {
        bitmap.recycle()
    }
}
