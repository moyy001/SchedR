package com.schedule.rachelding.ui.theme.cds

import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.theme.GlassControlColor
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle

/** 按钮四级尺寸 */
enum class CdsButtonSize(val minHeight: Dp, val hPad: Dp, val fontSize: Int) {
    XS(26.dp, 8.dp, 11),
    SM(30.dp, 10.dp, 12),
    MD(40.dp, 14.dp, 14),
    LG(48.dp, 18.dp, 16),
}

/** 按钮五种变体 */
enum class CdsButtonVariant { Primary, Secondary, Ghost, Outline, Danger }

/**
 * Keep one owner for press, glow, hit testing, scroll hand-off and release.
 * Row feedback (lifeTouch) must NOT be wrapped around an action: it shrinks
 * instead of growing and would introduce a second gesture and a second spring.
 */
@Composable
internal fun LifeButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: CdsButtonVariant = CdsButtonVariant.Primary,
    height: Dp = 48.dp,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp),
    fill: Color = Color.Unspecified,
    ink: Color = Color.Unspecified,
    radius: Dp? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val style = when (variant) {
        CdsButtonVariant.Outline -> MochiButtonStyle.Outlined
        CdsButtonVariant.Ghost -> MochiButtonStyle.Text
        CdsButtonVariant.Secondary -> MochiButtonStyle.Tonal
        else -> MochiButtonStyle.Filled
    }
    val bg = when (variant) {
        CdsButtonVariant.Primary -> CdsFill.brand
        CdsButtonVariant.Secondary -> GlassControlColor
        CdsButtonVariant.Danger -> CdsFill.danger
        else -> Color.Transparent
    }
    val fg = when (variant) {
        CdsButtonVariant.Primary -> CdsOn.brand
        CdsButtonVariant.Danger -> CdsOn.danger
        CdsButtonVariant.Ghost -> CdsText.secondary
        else -> CdsText.primary
    }
    val colors = MochiButtonDefaults.colors(style).copy(
        container = if (fill == Color.Unspecified) bg else fill,
        content = if (ink == Color.Unspecified) fg else ink,
        disabledContainer = if (bg == Color.Transparent) bg else CdsBorder.normal,
        disabledContent = CdsText.disabled,
        outline = if (style == MochiButtonStyle.Outlined) CdsBorder.strong else Color.Transparent,
    )
    MochiButton(
        onClick = onClick, modifier = modifier, enabled = enabled,
        style = style, colors = colors, cornerRadius = radius,
        contentPadding = padding, minHeight = height,
        behavior = MochiButtonDefaults.behavior(maxGrow = 7.5.dp),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) colors.content else colors.disabledContent,
        ) { content() }
    }
}

@Composable
internal fun LifeTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    LifeButton(onClick, modifier.defaultMinSize(minWidth = 58.dp), enabled,
        CdsButtonVariant.Ghost, height = 42.dp, padding = PaddingValues(10.dp, 6.dp),
        ink = CdsBrand.fill,
    ) {
        CompositionLocalProvider(
            LocalTextStyle provides LocalTextStyle.current.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium)
        ) { content() }
    }
}

@Composable
internal fun LifeIconAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    LifeButton(onClick, modifier.size(48.dp), enabled, CdsButtonVariant.Ghost,
        padding = PaddingValues(0.dp), ink = CdsText.primary,
    ) { content() }
}

@Composable
fun CdsButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: CdsButtonSize = CdsButtonSize.MD,
    variant: CdsButtonVariant = CdsButtonVariant.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) {
    LifeButton(
        onClick = onClick, modifier = modifier, enabled = enabled && !loading,
        variant = variant, height = size.minHeight,
        padding = PaddingValues(horizontal = size.hPad, vertical = 6.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = CdsText.secondary, strokeWidth = 1.6.dp,
                modifier = Modifier.size(size.minHeight * .45f),
            )
        } else {
            if (icon != null) {
                Icon(icon, null, modifier = Modifier.size(CdsSize.iconSm))
                Spacer(Modifier.width(6.dp))
            }
            Text(text, fontSize = size.fontSize.sp, fontWeight = FontWeight.Medium)
        }
    }
}
