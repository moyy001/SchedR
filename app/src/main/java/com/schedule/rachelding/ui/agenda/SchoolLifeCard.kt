package com.schedule.rachelding.ui.agenda

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.cds.*

@Composable
internal fun SchoolLifeCard(info: LifeCard, onWake: () -> Unit, onPlan: () -> Unit) {
    val sleep = info.phase == LifePhase.SLEEP
    val (start, end) = when (info.phase) {
        LifePhase.SLEEP -> Color(0xFF252E58) to Color(0xFF52548C)
        LifePhase.WAKE, LifePhase.READY, LifePhase.DRILL -> Color(0xFF145B77) to Color(0xFF247F8B)
        LifePhase.NOON -> Color(0xFF26635D) to Color(0xFF377974)
        LifePhase.EVENING, LifePhase.REST -> Color(0xFF3D497D) to Color(0xFF5F5695)
    }
    val icon = when (info.phase) {
        LifePhase.SLEEP -> CdsIcons.DarkMode
        LifePhase.WAKE -> CdsIcons.WbTwilight
        LifePhase.READY, LifePhase.DRILL -> CdsIcons.DirectionsWalk
        LifePhase.NOON -> CdsIcons.LocalCafe
        LifePhase.EVENING, LifePhase.REST -> CdsIcons.NightsStay
    }
    val wakeShortcut = sleep || info.phase == LifePhase.WAKE || info.phase == LifePhase.REST
    val bg = if (IsDark) listOf(lerp(start, Color.Black, .34f), lerp(end, Color.Black, .32f))
        else listOf(start, end)
    val shape = RoundedCornerShape(CdsRadius.composer)
    val muted = Color.White.copy(alpha = .87f)
    Column(
        Modifier.fillMaxWidth().then(CdsShadow.md(shape)).clip(shape)
            .background(Brush.linearGradient(bg))
            .padding(horizontal = CdsLayout.cardPaddingLg, vertical = CdsLayout.cardPadding),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = if (sleep) Color(0xFFFFE6AA) else Color.White,
                modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(CdsSpace.sm))
            Text(info.label, color = muted, fontSize = CdsType.body, modifier = Modifier.weight(1f))
            Row(
                Modifier.clip(CircleShape).background(Color.White.copy(alpha = .12f))
                    .clickable(onClick = if (wakeShortcut) onWake else onPlan)
                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (wakeShortcut) "起床设置" else "查看作息", color = Color.White, fontSize = CdsType.bodySm)
                Icon(CdsIcons.ChevronRight, contentDescription = null, tint = muted, modifier = Modifier.size(15.dp))
            }
        }
        Spacer(Modifier.height(CdsSpace.xs))
        Text(info.title, fontSize = 25.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold, color = Color.White)
        info.detail?.let {
            Spacer(Modifier.height(CdsSpace.xs))
            Text(it, fontSize = CdsType.body, lineHeight = 20.sp, color = muted)
        }
        info.note?.let { note ->
            Spacer(Modifier.height(CdsSpace.md))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(CdsRadius.lg))
                    .background(Color.White.copy(alpha = .11f))
                    .clickable(onClickLabel = "查看学校作息", onClick = onPlan)
                    .padding(horizontal = CdsSpace.md, vertical = 10.dp),
            ) {
                if (info.wakeLine != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(info.wakeLine, color = Color.White, fontSize = CdsType.body,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        info.status?.let { Text(it, color = muted, fontSize = CdsType.caption) }
                    }
                    Spacer(Modifier.height(CdsSpace.xs))
                }
                Text(note, color = Color.White, fontSize = CdsType.body, lineHeight = 21.sp)
            }
        }
    }
}

@Composable
internal fun FinishedDayRow(open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(CdsRadius.xxl)).background(CardWhite)
            .clickable(onClick = onToggle).heightIn(min = 50.dp).padding(horizontal = CdsSpace.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(CdsIcons.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp), tint = InkMid)
        Spacer(Modifier.width(CdsSpace.sm))
        Text("今日课程已结束", fontSize = CdsType.body, color = InkMid, modifier = Modifier.weight(1f))
        Text(if (open) "收起" else "查看课程", fontSize = CdsType.bodySm, color = CdsBrand.onSoft)
        Icon(CdsIcons.ExpandMore, contentDescription = null, tint = CdsBrand.onSoft,
            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = if (open) 180f else 0f })
    }
}
