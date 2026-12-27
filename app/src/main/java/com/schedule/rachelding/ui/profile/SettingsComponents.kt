package com.schedule.rachelding.ui.profile

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

import com.schedule.rachelding.ui.common.lifeTouch

import androidx.compose.foundation.background
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsRole
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.theme.*

internal val DangerBg: Color get() = if (IsDark) CdsRole.danger.copy(alpha = 0.2f) else com.schedule.rachelding.ui.theme.TintDangerSoft
internal val DangerFg: Color get() = if (IsDark) CdsPalette.profileToneRed else CdsRole.danger

@Composable
internal fun SettingsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = BrandGreen, onPrimary = Color.White,
        surface = CardWhite, onSurface = InkDark, onSurfaceVariant = InkMid, background = SageBg, onBackground = InkDark), content = content)
}

@Composable
internal fun SettingsPage(title: String, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    var titleHeight by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val condensed by remember(scroll) { derivedStateOf { scroll.value >= titleHeight } }
    Box(Modifier.fillMaxSize().background(appBackground()).statusBarsPadding().imePadding()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp)
                .padding(top = if (onBack == null) 5.dp else 4.dp, bottom = 124.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp),
        ) {
            if (onBack == null) {
                LifeHeading(title, Modifier.onSizeChanged { titleHeight = it.height })
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LifeRoundAction(CdsIcons.AutoMirroredArrowBack, "返回", onBack)
                    Text(title, color = InkDark, fontSize = 24.sp, lineHeight = 30.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
            }
            content()
        }
        // Reclaim the space of the large title when scrolling on both account pages.
        // In particular, a tap on the compact header must never hit a row underneath.
        if (onBack == null && condensed) {
            Column(
                Modifier.fillMaxWidth()
                    .background(if (ThemePreference.glassEnabled) SageBg.copy(alpha = .965f) else SageBg)
                    .pointerInput(Unit) { detectTapGestures { } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(title, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
                    color = InkDark, modifier = Modifier.padding(vertical = 11.dp).semantics { heading() })
                HorizontalDivider(thickness = .5.dp, color = Hairline)
            }
        }
    }
}

@Composable
internal fun SettingsSection(title: String? = null, danger: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column {
        if (title != null) LifeSectionLabel(title, Modifier.padding(bottom = 10.dp))
        Column(Modifier.fillMaxWidth().clip(LifeLook.panel)
            .background(if (danger) DangerBg else CardWhite), content = content)
    }
}

@Composable
internal fun SettingsItem(title: String, icon: ImageVector, subtitle: String? = null, value: String? = null,
    enabled: Boolean = true, danger: Boolean = false, divider: Boolean = false,
    valueColor: Color = InkGray, onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit) {
    SettingsRow(title, icon, subtitle, enabled, danger, onClick, onLongClick = onLongClick) {
        if (value != null) Text(
            value,
            color = valueColor,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.End,
            maxLines = 2,
            modifier = Modifier.widthIn(max = 118.dp),
        )
        Icon(CdsIcons.AutoMirroredKeyboardArrowRight, null, tint = if (danger) DangerFg else InkGray.copy(alpha = .58f), modifier = Modifier.size(19.dp))
    }
    if (divider) SettingsDivider()
}

@Composable
internal fun SettingsSwitchItem(title: String, icon: ImageVector, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit,
    enabled: Boolean = true, divider: Boolean = false, subtitleColor: Color = InkGray) {
    SettingsRow(title, icon, subtitle, enabled, false, { onChange(!checked) }, subtitleColor) {
        ui.feice.mochi.basic.MochiSwitch(checked, onChange, enabled = enabled, colors = ui.feice.mochi.basic.MochiSwitchDefaults.colors(checkedTrack = LifeLook.switchOn))
    }
    if (divider) SettingsDivider()
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun SettingsRow(title: String, icon: ImageVector, subtitle: String?, enabled: Boolean, danger: Boolean,
    onClick: () -> Unit, subtitleColor: Color = InkGray,
    onLongClick: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().let { base ->
            if (onLongClick != null) base.lifeTouch(enabled).combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick)
            else base.lifeTouch(enabled).clickable(enabled = enabled, onClick = onClick)
        }.heightIn(min = if (subtitle.isNullOrBlank()) 58.dp else 68.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LifeActionIcon(icon, danger = danger, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium,
                color = if (danger) DangerFg else if (enabled) InkDark else InkGray)
            if (!subtitle.isNullOrBlank()) Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp,
                color = subtitleColor, modifier = Modifier.padding(top = 3.dp))
        }
        trailing()
    }
}

@Composable
internal fun SettingsDivider() { HorizontalDivider(Modifier.padding(start = 56.dp), thickness = .5.dp, color = Hairline) }

@Composable
internal fun SettingsValue(label: String, value: String, valueColor: Color = InkGray) {
    Row(Modifier.fillMaxWidth().padding(CdsSpace.lg), horizontalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
        Text(label, color = InkMid, fontSize = CdsType.body, modifier = Modifier.weight(1f))
        Text(value.ifBlank { "暂无信息" }, color = valueColor, fontSize = CdsType.body, modifier = Modifier.weight(1.5f))
    }
}

@Composable
internal fun SettingsHint(text: String, error: Boolean = false) {
    // 说明文字：独立成块，不再贴着卡片边缘。
    // 旧写法只有 4dp 横向内边距，正文几乎顶到边框，读起来局促；
    // 现在给 16dp 外边距 + 12dp 内边距 + 轻底色 + 圆角，
    // 视觉上作为一个「注释块」存在，和上方的开关行明确分层。
    Text(
        text, color = if (error) DangerFg else InkGray,
        fontSize = 13.sp, lineHeight = 19.sp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
internal fun StudentAvatar(name: String, large: Boolean = false) {
    val side = if (large) 74.dp else 44.dp
    if (name.isBlank() || name == "同学") {
        LifeTile(CdsIcons.Person, LifeLook.blue, size = side)
    } else {
        Box(Modifier.size(side).clip(RoundedCornerShape(31)).background(
            androidx.compose.ui.graphics.Brush.linearGradient(listOf(LifeLook.cyan, LifeLook.blue))
        ), contentAlignment = Alignment.Center) {
            Text(name.take(name.offsetByCodePoints(0, 1)), color = Color.White, maxLines = 1,
                fontSize = if (large) 30.sp else 21.sp, fontWeight = FontWeight.Bold)
        }
    }
}
