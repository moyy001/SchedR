package com.schedule.rachelding.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.schedule.rachelding.ui.laundry.LaundryActivity
import com.schedule.rachelding.ui.profile.SettingsItem
import com.schedule.rachelding.ui.profile.SettingsSection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.profile.SettingsPage
import com.schedule.rachelding.ui.theme.cds.*

/**
 * This retained page is inert. Only the explicit button opens the same scanner as
 * the optional shortcuts. No device choice, camera, permission request or network on entry.
 */
@Composable
internal fun LifeScreen(onScan: () -> Unit, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    SettingsPage("生活", onBack = onBack) {
        CdsCard(modifier = Modifier.fillMaxWidth(), padding = CdsLayout.cardPaddingLg) {
            Text(
                "胖乖生活", Modifier.semantics { heading() },
                fontSize = CdsType.display, fontWeight = FontWeight.Bold, color = CdsText.primary,
            )
            Spacer(Modifier.height(CdsSpace.xs))
            Text("直接扫描机身上的二维码", fontSize = CdsType.body, color = CdsText.secondary)
            Spacer(Modifier.height(CdsSpace.xl))
            // A single legend, not four buttons: the actual machine supplies its own modes.
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                ServiceLabel("洗烘", CdsIcons.LocalLaundryService, CdsPalette.statsBgViolet)
                ServiceLabel("饮水", CdsIcons.WaterDrop, CdsRole.info)
                ServiceLabel("淋浴", CdsIcons.Shower, CdsPalette.sharedBgGreen)
                ServiceLabel("吹风", CdsIcons.Air, CdsRole.warning)
            }
            Spacer(Modifier.height(CdsSpace.xl))
            CdsButton(
                text = "扫一扫",
                onClick = onScan,
                modifier = Modifier.fillMaxWidth().heightIn(min = CdsLayout.touchMin),
                size = CdsButtonSize.LG,
                icon = CdsIcons.QrCodeScanner,
            )
        }
        SettingsSection {
            SettingsItem("宿舍楼洗烘状态", CdsIcons.LocalLaundryService, "查看洗衣机、烘干机的空闲情况") {
                LaundryActivity.open(context)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = CdsSpace.xs),
            horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
        ) {
            Icon(CdsIcons.Info, null, Modifier.padding(top = CdsSpace.hairline).size(CdsSize.iconSm),
                tint = CdsText.secondary)
            Text("扫码只识别设备。启动前，请在胖乖生活核对设备和费用。",
                modifier = Modifier.weight(1f), color = CdsText.secondary,
                fontSize = CdsType.bodySm, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun RowScope.ServiceLabel(label: String, icon: ImageVector, tint: Color) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(44.dp).background(tint.copy(alpha = 0.11f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(CdsSize.iconLg), tint = tint)
        }
        Spacer(Modifier.height(CdsSpace.sm))
        Text(label, fontSize = CdsType.body, color = CdsText.primary, fontWeight = FontWeight.Medium)
    }
}
