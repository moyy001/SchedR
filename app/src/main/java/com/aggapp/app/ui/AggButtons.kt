package com.aggapp.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.theme.cds.*

/** Parcel actions use campus control geometry and a single native Mochi press. */
@Composable
fun Button(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    content: @Composable RowScope.() -> Unit,
) {
    LifeButton(onClick, modifier, enabled, padding = contentPadding) {
        CompositionLocalProvider(
            LocalTextStyle provides LocalTextStyle.current.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        ) { content() }
    }
}

@Composable
fun OutlinedButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    LifeButton(onClick, modifier, enabled, CdsButtonVariant.Secondary, content = content)
}

@Composable
fun TextButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    LifeButton(onClick, modifier, enabled, CdsButtonVariant.Ghost,
        height = 40.dp, padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontSize = 13.sp)) {
            content()
        }
    }
}

/** 按钮里的文字统一用这个取色，避免各页面自己写颜色。 */
val buttonTextOnBrand: androidx.compose.ui.graphics.Color get() = CdsFill.onBrand

val buttonTextSecondary: androidx.compose.ui.graphics.Color get() = CdsText.secondary
