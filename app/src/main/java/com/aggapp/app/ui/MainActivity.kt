package com.aggapp.app.ui

import com.schedule.rachelding.ui.common.rememberCampusBarBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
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
import com.schedule.rachelding.ui.common.GlassTabBar
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.navigation.RetainedTabs
import androidx.compose.runtime.DisposableEffect
import com.schedule.rachelding.ui.theme.cds.CdsSurface

/** Same private in-task push/pop as the Life module. Accept a tab index only. */
class MainActivity : ComponentActivity() {
    companion object {
        private const val PAGE = "com.schedule.rachelding.extra.PARCEL_PAGE"

        internal fun open(context: android.content.Context, page: Int) {
            context.startActivity(android.content.Intent(context, MainActivity::class.java)
                .putExtra(PAGE, page.coerceIn(0, 2)))
        }
    }

    override fun onResume() { super.onResume(); ParclyEngine.foreground(this, true) }
    override fun onStop() { ParclyEngine.foreground(this, false); super.onStop() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initial = intent.getIntExtra(PAGE, 1).coerceIn(0, 2)
        setContent {
            com.schedule.rachelding.ui.theme.TimetableTheme {
                AggTheme {
                    SyncSystemBarIcons()
                    AggScaffold(onExit = { finish() }, initialTab = initial)
                }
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
    /** 从任一子页返回进入前的主页面。 */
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
    val mainVm: MainViewModel = viewModel(factory = remember { AppGraph.mainFactory() })

    // 三个页面下按返回都退出整个界面，而不是回上一个 tab
    androidx.activity.compose.BackHandler(enabled = true) { onExit() }

    // Keep identity codes out of the glass sample, even during the outgoing
    // part of the transition. Never retain a bitmap or a hidden login form.
    var codeMounted by remember { mutableStateOf(false) }
    val barBackdrop = rememberCampusBarBackdrop(CdsSurface.s0).takeUnless { codeMounted || tab == 0 }
    Box(Modifier.fillMaxSize().background(CdsSurface.s0)) {
        Box(Modifier.fillMaxSize().mochiBackdropSource(barBackdrop)) {
            RetainedTabs(selected = tab) { page ->
                if (page == 0) DisposableEffect(Unit) {
                    codeMounted = true
                    onDispose { codeMounted = false }
                }
                when (page) {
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
        }

        GlassTabBar(
            tabs = AggTabs,
            backdrop = barBackdrop,
            selectedId = tab,
            onTabSelected = { tab = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 8.dp)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        )
    }
}
