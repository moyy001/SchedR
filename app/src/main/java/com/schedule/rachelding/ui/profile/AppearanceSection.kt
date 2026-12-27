package com.schedule.rachelding.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.common.lifeTouch
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.theme.cds.CdsSegmented
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiSwitchDefaults

/** Shared with onboarding. The class widget keeps its own RemoteViews preference. */
@Composable
internal fun AppearanceSection(settings: AppSettings, model: MainViewModel) {
    SettingsSection("外观与材质") {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text("主题配色", color = InkGray, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            CdsSegmented(
                items = ThemeMode.entries.map { it.label },
                selectedIndex = ThemeMode.of(settings.themeMode).ordinal,
                onSelect = { model.setThemeMode(ThemeMode.entries[it]) },
            )
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), 0.5.dp, Hairline)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp)
                .lifeTouch()
                .toggleable(settings.glassEnabled, role = Role.Switch, onValueChange = model::setGlassEnabled)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            LifeTile(Icons.Rounded.Contrast, LifeLook.blue)
            Text("液态玻璃材质", Modifier.weight(1f), color = InkDark, fontSize = 17.sp, lineHeight = 22.sp)
            Box(Modifier.clearAndSetSemantics {}) {
                MochiSwitch(settings.glassEnabled, model::setGlassEnabled,
                    colors = MochiSwitchDefaults.colors(checkedTrack = LifeLook.switchOn))
            }
        }
    }
}
