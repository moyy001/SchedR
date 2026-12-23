package com.aggapp.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aggapp.app.di.AppGraph
import com.aggapp.app.ui.theme.AggTheme
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.schedule.rachelding.ui.common.GlassTabBar
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.navigation.displayedTab
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface

/**
 * 快递模块的宿主。
 *
 * 现在两种进入方式都能用：
 *   · 独立 Activity（历史入口，保留）；
 *   · SchedR 主界面里的覆盖层（走 EmilRoute）。
 * 两边都是 [AggScaffold]，状态栏沉浸与反色也在这里统一。
 */
class MainActivity : ComponentActivity() {
    override fun onResume() { super.onResume(); ParclyEngine.foreground(true) }
    override fun onStop() { ParclyEngine.foreground(false); super.onStop() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AggTheme {
                SyncSystemBarIcons()
                AggScaffold(onExit = { finish() })
            }
        }
    }
}

/** 三个 tab：身份码 / 快递 / 我的。id 用 0..2，和 GlassTabBar 的 selectedId 对应。 */
private val AggTabs = listOf(
    Triple(0, Icons.Filled.QrCode2, "身份码"),
    Triple(1, Icons.Filled.LocalShipping, "快递"),
    Triple(2, Icons.Filled.Person, "我的"),
)

@Composable
fun AggScaffold(
    /** 关闭整个快递界面（覆盖层里由主界面接管；独立 Activity 里就是 finish） */
    onExit: () -> Unit = {},
    /** 默认落在哪个 tab：0 身份码 / 1 快递 / 2 我的 —— 按需求默认快递 */
    initialTab: Int = 1,
) {
    var tab by androidx.compose.runtime.saveable.rememberSaveable(initialTab) { mutableStateOf(initialTab.coerceIn(0, 2)) }
    val context = androidx.compose.ui.platform.LocalContext.current
    // No Flutter engine, browser or parcel request on the home/course cold path.
    androidx.compose.runtime.LaunchedEffect(Unit) { ParclyEngine.enter(context) }
    var accountTab by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(com.aggapp.core.model.Platform.TAOBAO)
    }
    val backdrop = rememberLayerBackdrop()
    val mainVm: MainViewModel = viewModel(factory = remember { AppGraph.mainFactory() })

    // 三个页面下按返回都退出整个界面，而不是回上一个 tab
    androidx.activity.compose.BackHandler(enabled = true) { onExit() }

    Box(Modifier.fillMaxSize().background(CdsSurface.s0)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            when (displayedTab(tab)) {
                0 -> IdCodeScreen(mainVm, onManage = { platform ->
                    accountTab = platform
                    tab = 2
                })
                2 -> MineScreen(initial = accountTab, onChoose = {
                    accountTab = it
                    mainVm.select(it)
                })
                else -> ExpressScreen(
                    onOpenPlatformCode = { platform ->
                        // 点包裹上的平台标识 → 切到身份码并选中该平台
                        mainVm.select(platform)
                        tab = 0
                    },
                )
            }
        }

        GlassTabBar(
            tabs = AggTabs,
            selectedId = tab,
            onTabSelected = { tab = it },
            backdrop = backdrop,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = CdsSpace.sm),
        )
    }
}
