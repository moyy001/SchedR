package com.schedule.rachelding.ui

import com.schedule.rachelding.ui.theme.SageBg
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.schedule.rachelding.ui.common.rememberCampusBarBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.getValue
import com.schedule.rachelding.ui.common.GlassTabBar
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.ui.profile.ProfileScreen
import com.schedule.rachelding.ui.navigation.LocalPredictiveBack
import com.schedule.rachelding.ui.navigation.RetainedTabs
import com.schedule.rachelding.ui.schedule.ScheduleScreen
import com.schedule.rachelding.data.local.BottomBarConfig
import com.schedule.rachelding.data.local.TabId
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.appBackground
import com.kyant.shapes.Capsule

// 主底栏和排序预览共用图标、名称及稳定 id；显示顺序不决定路由。
internal fun campusTabIcon(id: String): ImageVector = when (id) {
    TabId.COURSE -> CdsIcons.CalendarMonth
    TabId.SCHEDULE -> CdsIcons.Schedule
    TabId.EXPRESS -> CdsIcons.Inventory2
    TabId.LIFE -> CdsIcons.Widgets
    else -> CdsIcons.Person
}

private fun resolveTabs(config: BottomBarConfig): List<Triple<Int, ImageVector, String>> =
    config.visible.ifEmpty { BottomBarConfig.DEFAULT_VISIBLE }.mapNotNull { id ->
        val index = TabId.ALL.indexOf(id)
        if (index < 0) null else Triple(index, campusTabIcon(id), TabId.label(id))
    }

/** 画布排课模式开关：开启时底栏让位，把底部空间还给排课表单 */
val LocalArrangeMode = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/** 主框架：悬浮底栏和工具抽屉共用稳定的路由顺序 */
@Composable
fun MainScaffold(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val route by viewModel.navigation.collectAsStateWithLifecycle()
    /** 底栏顺序与显隐：用户改完立刻生效 */
    val bottomBarConfig by viewModel.bottomBar.collectAsStateWithLifecycle()
    // 提前取好 context：面板里的身份码入口要用，而它比原来那处 context 声明更早。
    val context = androidx.compose.ui.platform.LocalContext.current
    val tabs = remember(bottomBarConfig) { resolveTabs(bottomBarConfig) }
    val homeTab = remember(bottomBarConfig) { CampusNavigation.home(bottomBarConfig.visible) }
    val tabStateHolder = rememberSaveableStateHolder()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(route.selectedTab, route.expressTab) { focusManager.clearFocus(force = true) }
    // 画布排课模式：底栏让位，否则会压住底部的排课表单（demo 也是这么处理的）
    var arrangeActive by remember { mutableStateOf(false) }

    // ── 底栏中央上滑面板
    var sheetOpen by remember { mutableStateOf(false) }
    // 上滑累计位移（px）；超过阈值就展开
    var pullUp by remember { mutableStateOf(0f) }
    // ★ 跟手阶段（册16 位移轴·抽屉的前置）
    //
    //   原来只有「累计位移超过 22dp 就置 sheetOpen=true」这一条路，
    //   手感和开关一样：划一下、啪地出来，中间没有任何过渡。
    //
    //   现在把手势拆成两段：
    //     拖动中 → pullFraction 0..1 连续跟随手指，面板同步上浮（跟手）
    //     松手   → 按「位移 + 速度」决定开/关，交给 spring 落位
    //
    //   只有超过 12% 才开始跟手，避免轻触时面板跟着抖。
    var pullFraction by remember { mutableStateOf(0f) }
    // ★ 把手位移直接从 pullUp 算，不用 Animatable。
    //
    //   原来用 Animatable + 每帧 launch 协程 snapTo，多个协程抢同一个
    //   Animatable 会互相打断，手感是高频抽搐。
    //   这里的位移是「拖动的纯函数」，没有任何动画插值需求：
    //   手指划多少，把手就移多少（阻尼 0.5），松手 pullUp 归零就自然回位。
    //   要回弹的顺滑感，用 animateFloatAsState 做一次插值即可，它内部只有一个协程。
    val handleLift by androidx.compose.animation.core.animateFloatAsState(
        targetValue = (pullUp / 2f).coerceIn(0f, 40f),
        animationSpec = androidx.compose.animation.core.spring(
            // ζ=0.6 的过冲 = e^(-πζ/√(1-ζ²)) = 9.48%，超 skill 的 ≤8%。
            // 0.72 → 3.84%，同时保持「弹一下」的手感，不会软成阻尼。
            dampingRatio = 0.72f,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
        ),
        label = "handle-lift",
    )
    // 触点反馈：按住时把手横向绷开一点点（微交互 160–260ms，册3/10）
    var handlePressed by remember { mutableStateOf(false) }
    val handleScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (handlePressed || pullFraction > 0.02f) 1.35f else 1f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 180),
        label = "handle-scale",
    )
    // ★ 宽度是 Dp，必须用 animateDpAsState。
    //   animateFloatAsState 只吃 Float —— 写成 30.dp 会报
    //   "Argument type mismatch: actual type is 'Dp', but 'Float' was expected"。
    val handleWidth by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (handlePressed || pullFraction > 0.02f) 30.dp else 20.dp,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = 200,
            easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f),
        ),
        label = "handle-width",
    )
    val pullThresholdPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        22.dp.toPx()
    }

    // ── 震动反馈（四个节点分档）
    //
    //   项目原有做法是统一 KEYBOARD_TAP（轻震），够用但「不爽」。
    //   这里按交互语义分档，不同事件给不同手感：
    //
    //     按住把手        → VIRTUAL_KEY      极轻，确认「摸到了」
    //     越过展开阈值    → CONFIRM          中重，明确「成了」
    //     面板展开完成    → SEGMENT_TICK     轻，落位结束
    //     甩动关闭 / 上滑开 → GESTURE_START  重，动作起点
    // Respect system haptic feedback.
    val hapticView = androidx.compose.ui.platform.LocalView.current
    val hapticOf: (Int) -> Unit = { kind ->
        runCatching {
            hapticView.performHapticFeedback(kind)
        }
        Unit
    }
    // 阈值穿越只响一次，避免拖动过程中连续震
    var thresholdArmed by remember { mutableStateOf(true) }

    // ── 上滑工具栏
    //
    //   ★ 工具栏使用 QuickAppId.ALL，首页从候选中去掉扫码，
    //     图标、文案、点击动作同一套（sheetItemOf / quickAction）。
    //   ★ 但**不是同步的设置**：留哪几个、什么顺序各存一份
    //     （quick_apps.json / sheet_tools.json），改一边不会动另一边。
    val sheetToolStore = remember { com.schedule.rachelding.data.local.SheetToolsStore(context) }
    var sheetIds by remember { mutableStateOf(sheetToolStore.load().ids) }
    var sheetEditing by remember { mutableStateOf(false) }
    var scanOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    /** 常用应用 id → 动作。首页宫格与上滑工具栏共用，不再各写一份 */
    val quickAction: (String) -> Unit = { id ->
        val Q = com.schedule.rachelding.data.local.QuickAppId
        when (id) {
            Q.TIMETABLE -> { viewModel.jumpToday(); viewModel.setTab(0) }
            Q.CALENDAR -> viewModel.openCalendar()
            Q.EXPRESS -> viewModel.openExpress()
            Q.LAUNDRY -> {
                sheetEditing = false
                sheetOpen = false
                com.schedule.rachelding.ui.laundry.LaundryActivity.open(context)
            }
            Q.IDENTITY -> viewModel.openExpress(0)
            Q.PROFILE -> viewModel.setTab(3)
            Q.SCAN -> {
                sheetEditing = false
                sheetOpen = false
                scanOpen = true
            }
        }
    }
    /** id → 面板格子。图标直接复用首页宫格那套 iconOf，两处长得一模一样 */
    val sheetItemOf: (String) -> SheetItem = { id ->
        val Q = com.schedule.rachelding.data.local.QuickAppId
        val hint = when (id) {
            Q.TIMETABLE -> "回到本周课表"
            Q.CALENDAR -> "查看作息与临时调整"
            Q.EXPRESS -> "身份码 · 包裹动态 · 取件码"
            Q.IDENTITY -> "出示快递身份码"
            Q.LAUNDRY -> "宿舍楼洗衣机与烘干机空闲状态"
            Q.SCAN -> "扫描胖乖生活设备码"
            else -> "个人资料与设置"
        }
        SheetItem(
            id = id,
            label = Q.label(id),
            icon = com.schedule.rachelding.ui.agenda.iconOf(id),
            hint = hint,
            onClick = { quickAction(id) },
        )
    }

    // 候选固定按 QuickAppId.ALL 排，编辑态不会因为「当前顺序」而跳来跳去
    val sheetCandidates = remember(quickAction) {
        com.schedule.rachelding.data.local.QuickAppId.ALL.map(sheetItemOf)
    }
    val sheetItems = remember(quickAction, sheetIds) { sheetIds.map(sheetItemOf) }
    // 返回键：先关功能面板，再回首页，最后才交给系统退出。
    // 这里只兜住「停在某个 tab 里按返回」这一层。
    androidx.activity.compose.BackHandler(
        enabled = sheetOpen || route.selectedTab != homeTab,
    ) {
        if (sheetOpen) {
            sheetOpen = false
            sheetEditing = false
        } else {
            viewModel.setTab(homeTab)
        }
    }

    // Both full-screen destinations are same-task, non-exported Activities. Let the
    // system animate BOTH windows, including gesture cancellation and returning.
    // Keep the original tab and bar in place underneath, without a second fade.
    val barBackdrop = rememberCampusBarBackdrop(SageBg)
    val host = LocalLifecycleOwner.current
    var visiting by remember { mutableStateOf<Int?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { visiting = null }
    LaunchedEffect(host, route.expressTab) {
        val target = route.expressTab ?: return@LaunchedEffect
        host.lifecycle.withResumed {
            if (viewModel.navigation.value.expressTab == target) {
                viewModel.closeExpress()
                visiting = TabId.ALL.indexOf(TabId.EXPRESS)
                com.aggapp.app.ui.MainActivity.open(context, target)
            }
        }
    }
    val covered = visiting != null || route.expressTab != null
    val previewAllowed = !sheetOpen && !scanOpen && !covered && state.calendarRequest == null
    Box(
        Modifier
            .fillMaxSize()
            .then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)
            .background(appBackground())
    ) {
        // 玻璃只看当前可见页面，不捕获自身或工具抽屉。
        Box(Modifier.fillMaxSize().mochiBackdropSource(if (covered || arrangeActive) null else barBackdrop)) {
            RetainedTabs(
                selected = route.selectedTab,
                covered = covered,
            ) { tab ->
                tabStateHolder.SaveableStateProvider(tab) {
                    CompositionLocalProvider(
                        LocalPredictiveBack provides state.settings.predictiveBack,
                        LocalArrangeMode provides { on: Boolean -> arrangeActive = on },
                    ) {
                        when (TabId.ALL.getOrNull(tab)) {
                            TabId.SCHEDULE -> com.schedule.rachelding.ui.agenda.AgendaScreen(
                                viewModel = viewModel,
                                // 常用应用的动作统一在 quickAction 里解释，工具栏共用同一个
                                onQuickAction = quickAction,
                                canShowPreview = previewAllowed,
                            )
                            TabId.PROFILE -> ProfileScreen(viewModel)
                            TabId.LIFE -> com.schedule.rachelding.ui.life.LifeScreen(
                                onScan = { quickAction(com.schedule.rachelding.data.local.QuickAppId.SCAN) },
                            )
                            else -> ScheduleScreen(viewModel)
                        }
                    }
                }
            }
        }

        // 排课模式收起底栏：底部整块让给排课表单，避免两张卡叠在一起
        androidx.compose.animation.AnimatedVisibility(
            visible = !arrangeActive,
            enter = fadeIn(tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durSnap)),
            exit = fadeOut(tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durSnap)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Box {
                GlassTabBar(
                    tabs = tabs,
                    backdrop = barBackdrop,
                    selectedId = visiting ?: route.selectedTab,
                    onTabSelected = { selected ->
                        if (!covered && host.lifecycle.currentState == Lifecycle.State.RESUMED) {
                            if (TabId.ALL.getOrNull(selected) == TabId.LIFE &&
                                com.schedule.rachelding.ui.life.LifeEntry.open(context)
                            ) visiting = selected else viewModel.setTab(selected)
                        }
                    },
                    transientId = TabId.ALL.indexOf(TabId.LIFE),
                    modifier = Modifier
                        .padding(horizontal = if (tabs.size > 3) 0.dp else 8.dp)
                        .padding(top = 28.dp)
                        .navigationBarsPadding()
                        .padding(bottom = 12.dp),
                )

                // 上滑或点按小横线，打开工具抽屉；拖动时不再叠加第二层折射。
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        // ★ offset 用 handleLift 驱动，让把手真的跟着手指上移。
                        //   原来只用 draggable 累加数值、但没把数值画出来，
                        //   所以手感是「划了但把手不动」。
                        .offset(y = 8.dp - (handleLift / 2).dp)
                        .size(width = 56.dp, height = 32.dp)
                        .semantics { contentDescription = "常用工具" }
                        .clip(Capsule())
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                // ★ 不要在这里 launch 协程去 snapTo。
                                //
                                //   拖动回调每帧都会触发，每帧 launch 一个新协程抢着
                                //   snapTo 同一个 Animatable，互相打断 —— 表现就是把手
                                //   高频抖动（抽搐）。
                                //   Animatable 本身有互斥，正确做法是只用一个常驻协程
                                //   去消费目标值，这里只更新状态。
                                if (delta < 0) {
                                    pullUp += -delta
                                    // 跟手进度：从 threshold 到 threshold×4 之间线性映射 0→1
                                    // 低于 12% 不动，避免轻触时面板抖动（册16 跟手 lerp 思路）
                                    val lo = pullThresholdPx
                                    val hi = pullThresholdPx * 4f
                                    val raw = ((pullUp - lo) / (hi - lo)).coerceIn(0f, 1f)
                                    pullFraction = if (raw < 0.12f) 0f else raw
                                    // ② 越过阈值：中重一记，只响一次（thresholdArmed 复位）
                                    if (pullFraction > 0.5f && thresholdArmed) {
                                        thresholdArmed = false
                                        hapticOf(android.view.HapticFeedbackConstants.CONFIRM)
                                    } else if (pullFraction < 0.4f && !thresholdArmed) {
                                        // 退回去再给一次「回弹」感，但换成轻档，避免同一种味道
                                        thresholdArmed = true
                                    }
                                } else {
                                    pullUp = (pullUp - delta).coerceAtLeast(0f)
                                    val lo = pullThresholdPx
                                    val hi = pullThresholdPx * 4f
                                    val raw = ((pullUp - lo) / (hi - lo)).coerceIn(0f, 1f)
                                    pullFraction = if (raw < 0.12f) 0f else raw
                                }
                            },
                            onDragStarted = {
                                handlePressed = true
                                thresholdArmed = true
                                // ① 摸到了：极轻一记
                                hapticOf(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                            },
                            onDragStopped = { velocity ->
                                handlePressed = false
                                // ★ 松手判定：位移过半 或 向上甩得够快，就开。
                                //
                                //   只看位移的话，快速轻扫（位移不到一半但速度很大）
                                //   会被判成「没想开」，手感很闷。
                                //   速度阈值 600px/s 是常见甩动判定的下沿。
                                val flungUp = velocity < -600f
                                val passedHalf = pullFraction > 0.5f
                                if (flungUp || passedHalf) {
                                    // 甩动开：重档，动作起点
                                    if (flungUp) {
                                        hapticOf(
                                            android.view.HapticFeedbackConstants.GESTURE_START
                                        )
                                    }
                                    sheetOpen = true
                                }
                                pullUp = 0f
                                pullFraction = 0f
                            },
                        )
                        .clickable(
                            onClickLabel = "打开常用工具",
                            role = androidx.compose.ui.semantics.Role.Button,
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                        ) { sheetOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .width(handleWidth)
                            .height(3.dp)
                            .clip(Capsule())
                            .graphicsLayer {
                                scaleX = handleScale
                                scaleY = handleScale
                            }
                            // 拖动中加深：当前态用 Ink 系，不用强调色（强调色只给数据）
                            .background(
                                InkGray.copy(
                                    alpha = 0.45f + 0.35f * pullFraction.coerceIn(0f, 1f)
                                )
                            )
                    )
                }
            }
        }
    }

    // ── 上滑功能面板
    BottomSheetPanel(
        visible = sheetOpen,
        // 跟手进度：面板在拖动阶段就跟着手指上浮，不是等松手才动
        pullFraction = pullFraction,
        onDismiss = {
            sheetOpen = false
            sheetEditing = false
        },
        items = sheetItems,
        editing = sheetEditing,
        onEnterEditing = { sheetEditing = true },
        candidates = sheetCandidates,
        selectedIds = sheetIds.toSet(),
        onToggleTool = { id ->
            // 只写工具栏自己的文件；首页「常用应用」不受影响（不是同步）
            val next = com.schedule.rachelding.data.local.SheetToolsConfig.sanitize(
                if (id in sheetIds) sheetIds - id else sheetIds + id,
            )
            sheetToolStore.save(next)
            sheetIds = next
        },
        onDoneEditing = { sheetEditing = false },
    )

    if (scanOpen) {
        com.schedule.rachelding.ui.life.DeviceScanDialog { scanOpen = false }
    }
    state.calendarRequest?.let { date ->
        com.schedule.rachelding.ui.profile.CampusCalendarDialog(viewModel, state.settings, date)
    }
}
