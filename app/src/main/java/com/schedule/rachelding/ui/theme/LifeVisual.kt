package com.schedule.rachelding.ui.theme


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import com.schedule.rachelding.ui.theme.cds.LifeButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 宿主与生活模块的视觉约定；没有任何账户、路由或网络依赖。 */
object LifeLook {
    // 普通操作用同一组底色与前景色，不再从图标名称推测颜色。
    val actionBg get() = if (IsDark) Color(0xFF243D5D) else Color(0xFFEAF2FF)
    val actionInk get() = if (IsDark) Color(0xFF9ACAFF) else Color(0xFF2567C9)
    val panel = RoundedCornerShape(28.dp)
    val inset = RoundedCornerShape(18.dp)
    val segmentTrack get() = if (IsDark) Color(0xFF323847) else Color(0xFFE3E3E9)
    val segmentThumb get() = if (IsDark) Color(0xFF283044) else Color.White
    val switchOn get() = if (IsDark) Color(0xFF30D158) else Color(0xFF34C759)
    val badge get() = if (IsDark) Color(0xFF303748) else Color(0xFFDEDEE4)
    val blue = Color(0xFF287CEB)
    val cyan = Color(0xFF3098D9)
    val teal = Color(0xFF28A6A0)
    val green = Color(0xFF39AC65)
    val orange = Color(0xFFEA8640)
    val violet = Color(0xFF7563DB)
    val rose = Color(0xFFDC526E)
    val slate = Color(0xFF747F96)
    val positive get() = if (IsDark) Color(0xFF5CE598) else Color(0xFF16814C)
}

@Composable
fun LifeHeading(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    compact: Boolean = false,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val tight = compact || LocalConfiguration.current.screenHeightDp < 655 ||
        LocalDensity.current.fontScale > 1.24f
    Column(modifier.fillMaxWidth()) {
        if (actions != null) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        } else {
            Spacer(Modifier.height(if (tight) 10.dp else 48.dp))
        }
        Text(
            title, color = InkDark, fontWeight = FontWeight.Bold,
            fontSize = if (tight) 29.sp else 34.sp,
            lineHeight = if (tight) 36.sp else 43.sp, letterSpacing = (-0.5).sp,
            modifier = Modifier.semantics { heading() },
        )
        if (!subtitle.isNullOrEmpty()) {
            Spacer(Modifier.height(5.dp))
            Text(subtitle, color = InkGray, fontSize = 15.sp, lineHeight = 21.sp)
        }
    }
}

@Composable
fun LifeRoundAction(
    icon: ImageVector, label: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true,
) {
    Box(modifier.size(48.dp), contentAlignment = Alignment.Center) {
        LifeButton(
            onClick, Modifier.size(42.dp), enabled,
            variant = com.schedule.rachelding.ui.theme.cds.CdsButtonVariant.Secondary,
            height = 42.dp, padding = PaddingValues(0.dp),
            fill = GlassElevatedColor, ink = InkDark,
        ) {
            Icon(icon, label, tint = if (enabled) InkDark else InkGray, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
fun LifeTile(
    icon: ImageVector,
    tone: Color = LifeLook.blue,
    size: Dp = 28.dp,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val shape = RoundedCornerShape(31)
    val fill = remember(tone) {
        Brush.linearGradient(listOf(lerp(tone, Color.White, 0.23f), tone, lerp(tone, Color.Black, 0.14f)))
    }
    Box(
        modifier.size(size).background(fill, shape)
            .border(0.7.dp, Color.White.copy(alpha = 0.20f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = Color.White, modifier = Modifier.size(size * 0.60f))
    }
}

@Composable
fun LifeBadge(
    text: String, modifier: Modifier = Modifier,
    background: Color = LifeLook.badge, color: Color = InkDark,
) {
    Text(
        text, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.background(background, CircleShape).padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
fun LifeSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = InkGray, fontSize = 15.sp, lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(start = 16.dp).semantics { heading() },
    )
}

/** 功能入口的低饱和底板。状态、警告、头像及真实平台图案不参与普通入口着色。 */
@Composable
fun LifeActionIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    danger: Boolean = false,
    enabled: Boolean = true,
) {
    val background = when {
        !enabled -> LifeLook.segmentTrack
        danger -> TintDangerSoft
        else -> LifeLook.actionBg
    }
    val foreground = when {
        !enabled -> InkGray
        danger -> if (IsDark) Color(0xFFFFA8AE) else Color(0xFFB52E3B)
        else -> LifeLook.actionInk
    }
    Box(
        modifier.size(size).background(background, RoundedCornerShape(30)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(size * .64f))
    }
}
