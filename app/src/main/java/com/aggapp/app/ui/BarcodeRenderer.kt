package com.aggapp.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import com.aggapp.core.model.CodeType
import com.aggapp.core.model.IdentityCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The current composition owns its bitmap. No session, image file or process cache. */
private fun renderIdentity(code: IdentityCode, enlarged: Boolean): Bitmap {
    val qr = code.type == CodeType.QR
    val width = if (qr) {
        if (enlarged) 1280 else 768
    } else {
        if (enlarged) 2560 else 1000
    }
    val height = if (qr) width else if (enlarged) 896 else 300
    val matrix = identityMatrix(code.type, code.content, width, height)
    // A long Code 128 may be wider than width. Use the encoder's real dimensions.
    val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.RGB_565)
    val row = IntArray(matrix.width)
    for (y in 0 until matrix.height) {
        if (qr || y == 0) {
            for (x in row.indices) {
                row[x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
        }
        bitmap.setPixels(row, 0, row.size, 0, y, row.size, 1)
    }
    return bitmap
}

@Composable
internal fun IdentityImage(code: IdentityCode, modifier: Modifier = Modifier, enlarged: Boolean = false) {
    var image by remember(code, enlarged) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(code, enlarged) { mutableStateOf(false) }
    LaunchedEffect(code, enlarged) {
        try {
            image = withContext(Dispatchers.Default) { renderIdentity(code, enlarged) }
        } catch (_: IllegalArgumentException) {
            failed = true
        } catch (_: com.google.zxing.WriterException) {
            failed = true
        }
    }
    val bitmap = image
    if (bitmap != null) {
        val format = if (code.type == CodeType.QR) "二维码" else "条形码"
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "${code.platform.label}身份码 · $format",
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.None,
            modifier = modifier,
        )
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            if (failed) {
                Text(
                    "身份码显示失败，请刷新",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
