package com.schedule.rachelding.ui.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.graphics.drawable.toBitmap
import com.schedule.rachelding.R

/** Static brand artwork for onboarding and About, not an interactive setting. */
@Composable
internal fun AppLogo(modifier: Modifier, description: String? = null) {
    val context = LocalContext.current
    val bitmap = remember(context) {
        runCatching {
            context.getDrawable(R.drawable.icon_preview_star)?.toBitmap(192, 192)?.asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(bitmap = bitmap, contentDescription = description, contentScale = ContentScale.Fit, modifier = modifier)
    } else {
        Box(modifier.background(Color(0xFFFBC202), RoundedCornerShape(32)), contentAlignment = Alignment.Center) {
            Text("★", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}
