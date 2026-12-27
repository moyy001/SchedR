package com.schedule.rachelding.ui.agenda

import com.schedule.rachelding.ui.common.lifeTouch

import com.schedule.rachelding.ui.theme.LifeTile
import com.schedule.rachelding.ui.theme.LifeLook
import com.schedule.rachelding.ui.theme.FillSubtle
import com.schedule.rachelding.ui.theme.InkDark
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.cds.*

@Composable
internal fun SchoolLifeCard(info: LifeCard, onWake: () -> Unit, onPlan: () -> Unit) {
    val sleep = info.phase == LifePhase.SLEEP
    val tone = when (info.phase) {
        LifePhase.SLEEP, LifePhase.EVENING -> LifeLook.violet
        LifePhase.WAKE, LifePhase.NOON -> LifeLook.orange
        LifePhase.READY, LifePhase.DRILL -> LifeLook.teal
        LifePhase.REST -> LifeLook.blue
    }
    val icon = when (info.phase) {
        LifePhase.SLEEP -> CdsIcons.DarkMode
        LifePhase.WAKE -> CdsIcons.WbTwilight
        LifePhase.READY, LifePhase.DRILL -> CdsIcons.DirectionsWalk
        LifePhase.NOON -> CdsIcons.LocalCafe
        LifePhase.EVENING, LifePhase.REST -> CdsIcons.NightsStay
    }
    val wakeShortcut = sleep || info.phase == LifePhase.WAKE || info.phase == LifePhase.REST
    val muted = InkMid
    Column(
        Modifier.fillMaxWidth().clip(LifeLook.panel).background(CardWhite).padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LifeTile(icon, tone, size = 34.dp)
            Spacer(Modifier.width(12.dp))
            Text(info.label, color = InkDark, fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp, modifier = Modifier.weight(1f))
            Row(
                Modifier.clip(CircleShape).background(CdsBrand.soft)
                    .lifeTouch().clickable(onClick = if (wakeShortcut) onWake else onPlan)
                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (wakeShortcut) "起床设置" else "查看作息", color = CdsBrand.onSoft,
                    fontSize = CdsType.bodySm, fontWeight = FontWeight.SemiBold)
                Icon(CdsIcons.ChevronRight, contentDescription = null, tint = CdsBrand.onSoft, modifier = Modifier.size(15.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(info.title, fontSize = 24.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold, color = InkDark)
        info.detail?.let {
            Spacer(Modifier.height(CdsSpace.xs))
            Text(it, fontSize = CdsType.body, lineHeight = 20.sp, color = muted)
        }
        info.note?.let { note ->
            Spacer(Modifier.height(CdsSpace.md))
            Column(
                Modifier.fillMaxWidth().clip(LifeLook.inset)
                    .background(FillSubtle)
                    .lifeTouch().clickable(onClickLabel = "查看学校作息", onClick = onPlan)
                    .padding(horizontal = CdsSpace.md, vertical = 10.dp),
            ) {
                if (info.wakeLine != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(info.wakeLine, color = InkDark, fontSize = CdsType.body,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        info.status?.let { Text(it, color = muted, fontSize = CdsType.caption) }
                    }
                    Spacer(Modifier.height(CdsSpace.xs))
                }
                Text(note, color = InkDark, fontSize = CdsType.body, lineHeight = 21.sp)
            }
        }
    }
}

@Composable
internal fun FinishedDayRow(open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(CdsRadius.xxl)).background(CardWhite)
            .lifeTouch().clickable(onClick = onToggle).heightIn(min = 58.dp).padding(horizontal = CdsSpace.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LifeTile(CdsIcons.CheckCircle, LifeLook.green, size = 26.dp)
        Spacer(Modifier.width(CdsSpace.sm))
        Text("今日课程已结束", fontSize = CdsType.body, color = InkMid, modifier = Modifier.weight(1f))
        Text(if (open) "收起" else "查看课程", fontSize = CdsType.bodySm, color = CdsBrand.onSoft)
        Icon(CdsIcons.ExpandMore, contentDescription = null, tint = CdsBrand.onSoft,
            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = if (open) 180f else 0f })
    }
}
