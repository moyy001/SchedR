package com.schedule.rachelding.ui.schedule

import com.schedule.rachelding.data.local.coursesOn
import com.schedule.rachelding.data.local.manualCourses
import com.schedule.rachelding.data.local.slots
import com.schedule.rachelding.data.model.MANUAL_PERIODS
import com.schedule.rachelding.data.model.classStarts
import com.schedule.rachelding.data.model.linkedPeriods
import com.schedule.rachelding.data.model.SeasonBells
import com.schedule.rachelding.data.model.pairedStart
import com.schedule.rachelding.data.model.slotLabel
import com.schedule.rachelding.ui.agenda.SlotState
import com.schedule.rachelding.ui.agenda.dailyTimeline
import android.widget.Toast
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.schedule.rachelding.ui.navigation.WhileTabVisible
import com.schedule.rachelding.ui.navigation.LocalPageActive
import com.schedule.rachelding.ui.navigation.rememberPageTime
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.data.WeatherRepository
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.CourseNote
import com.schedule.rachelding.data.model.PeriodTime
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.LocalArrangeMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import com.schedule.rachelding.ui.theme.GlassControlColor
import com.schedule.rachelding.ui.common.GlassBarState
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.GlassEdge
import com.schedule.rachelding.ui.theme.SheetColor
import com.schedule.rachelding.ui.theme.GlassSurfaceColor
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.CoursePalette
import com.schedule.rachelding.ui.theme.paletteFor
import com.schedule.rachelding.ui.theme.paletteMapForCourses
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.collectLatest
import com.schedule.rachelding.ui.common.SyncSystemBarIcons

private val DAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

// 学期/周次选框 chip 配色（浅/暗自适应，保证深色下可读）
private val ChipBg get() = com.schedule.rachelding.ui.theme.cds.alpha2
private val ChipSelBg get() = com.schedule.rachelding.ui.theme.cds.CdsBrand.soft
private val ChipText get() = com.schedule.rachelding.ui.theme.cds.CdsText.secondary
private val ChipSelText get() = com.schedule.rachelding.ui.theme.cds.CdsBrand.onSoft

private fun periodRangeText(pts: List<PeriodTime>, s: Int, e: Int): String {
    val start = pts.getOrNull(s - 1)?.start
    val end = pts.getOrNull(e - 1)?.end
    return when {
        start != null && end != null && end > start -> "$start – $end"
        start != null -> "$start 开始"
        else -> "时间待定"
    }
}

/** 卡片仅顶部两角圆角，左右与底边铺满屏幕 */
private val CardTopShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScheduleScreen(
    viewModel: MainViewModel,
) {
    // An unplaced precomposed grid must not request location, consume a widget route,
    // read notes, fetch weather or trigger reminder synchronization.
    var visited by remember { mutableStateOf(false) }
    val started = visited || LocalPageActive.current
    if (started && !visited) androidx.compose.runtime.SideEffect { visited = true }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showWeekSheet by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showPlusSheet by remember { mutableStateOf(false) }
    // 画布排课模式：复用主课表本身做编辑器（不是再弹一个填表抽屉）
    var arrange by remember(state.settings.periodPreset) { mutableStateOf<ArrangeState?>(null) }
    // 排课模式下让底栏让位，否则液态玻璃底栏会压住底部表单
    val setArrangeMode = LocalArrangeMode.current
    if (started) LaunchedEffect(arrange != null) { setArrangeMode(arrange != null) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { setArrangeMode(false) }
    }
    var detailCourse by remember { mutableStateOf<CourseBlock?>(null) }
    // 长按课程弹出的二级菜单目标
    var actionCourse by remember { mutableStateOf<CourseBlock?>(null) }
    // 调课/停课弹窗操作的对象（长按弹窗里点进来）
    var adjustingCourse by remember { mutableStateOf<CourseBlock?>(null) }
    // 拖动调课：网格正在被拖动的那门课（非空时进入拖动模式）
    var dragCourse by remember(state.settings.periodPreset) { mutableStateOf<CourseBlock?>(null) }

    androidx.activity.compose.BackHandler(enabled = arrange != null || dragCourse != null) {
        arrange = null
        dragCourse = null
    }

    val settings = state.settings
    val term = state.term
    val termStart = settings.firstDay
    val displayWeeks = settings.termWeeks
    val courses = remember(settings) { settings.manualCourses() }
    val paletteMap = remember(courses) { paletteMapForCourses(courses) }
    val clock by rememberPageTime(30_000L)
    val today = clock.toLocalDate()
    val plan = settings.plan(today)
    val selectedDate = if (plan.week == state.week && plan.inTerm) today
        else TermCalculator.weekStart(termStart, state.week)
    if (started) LaunchedEffect(today) { viewModel.onForeground() }


    // 自动晚自习只有日期例外，不提供普通课程的拖动/删除入口。
    fun openStudy(course: CourseBlock) {
        val date = TermCalculator.weekStart(termStart, state.week).plusDays(course.dayOfWeek - 1L)
        viewModel.openCalendar(date)
    }

    if (started) LaunchedEffect(state.widgetCourseKey) {
        val key = state.widgetCourseKey ?: return@LaunchedEffect
        viewModel.consumeWidgetCourseKey()
        if (key.startsWith("study:")) {
            runCatching { LocalDate.parse(key.removePrefix("study:")) }.getOrNull()?.let(viewModel::openCalendar)
        } else {
            // 小组件在今天无课时会显示明天。周日点周一的课，要用下一周而不是今天的铃声。
            val day = if (settings.coursesOn(today, state.courseAdjustments).isEmpty()) today.plusDays(1) else today
            if (settings.plan(day).inTerm) viewModel.selectWeek(settings.todayWeek(day))
            detailCourse = settings.coursesOn(day, state.courseAdjustments).firstOrNull { it.stableKey == key }
                ?: courses.firstOrNull { it.stableKey == key }
        }
    }

    // 课程笔记一次载入常驻：几十条的小文件，进详情页再读会有可见的空白闪一下
    if (started) LaunchedEffect(Unit) {
        if (!state.courseNotesLoaded) viewModel.loadCourseNotes()
    }

    // 实时天气（Open-Meteo，无 Key；取不到位置或请求失败时整行隐藏）
    var weather by remember { mutableStateOf<WeatherRepository.WeatherNow?>(null) }
    // 天气跟随设备定位；无权限时回落到设置里的手动城市，两者都没有则不显示
    if (started) LaunchedEffect(state.settings.weatherLat, state.settings.weatherLon) {
        weather = WeatherRepository.fetch(
            context = context,
            settings = state.settings,
            allowLocation = true,
        )
    }

    val displayName = settings.nickname.trim().ifBlank { "同学" }
    val hour = clock.hour
    val (greetEmoji, greetingText) = when (hour) {
        in 5..8 -> "☀️" to "早安，$displayName。"
        in 9..11 -> "🌞" to "上午好，$displayName。"
        in 12..13 -> "🍃" to "午安，$displayName。"
        in 14..17 -> "🌤️" to "下午好，$displayName。"
        in 18..19 -> "🌆" to "傍晚好，$displayName。"
        in 20..21 -> "🌙" to "晚上好，$displayName。"
        in 22..22 -> "🌃" to "晚安，$displayName。"
        else -> "🌌" to "夜深了，$displayName。"
    }

    val courseStatus = remember(clock, settings, state.courseAdjustments) {
        // 智能卡始终看今天的作息，左右翻周只改变网格。
        computeCourseStatus(
            settings.coursesOn(today, state.courseAdjustments),
            settings.periodTimes(today),
            clock.toLocalTime(),
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            .statusBarsPadding()
    ) {
        if (arrange == null) {
        Spacer(Modifier.height(CdsSpace.hairline))

        // ---- 头部：大 emoji（完全由天气决定）+ 问候 / 天气详情 ----
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = CdsSpace.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                greetEmoji,
                fontSize = 32.sp,
                // ColorOS 等把 emoji 渲染成方形单色字形：强制用系统彩色 emoji 字体
                fontFamily = FontFamily(android.graphics.Typeface.create("sans-serif-emoji", android.graphics.Typeface.NORMAL)),
            )
            Spacer(Modifier.width(CdsSpace.sm))
            Column(Modifier.weight(1f)) {
                Text(
                    greetingText,
                    fontSize = CdsType.display,
                    fontWeight = FontWeight.Bold,
                    color = InkDark,
                )
                Spacer(Modifier.height(CdsSpace.hairline))
                Text(
                    weather?.let { w ->
                        if (w.placeName.isNotBlank()) "${w.line} · ${w.placeName}" else w.line
                    } ?: "",
                    fontSize = CdsType.bodySm,
                    color = InkGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlassCircleButton(CdsIcons.Add, "添加") { showPlusSheet = true }
        }

        // The status is local: no login, notification feed or network call.
        courseStatus?.let { status ->
            val shape = RoundedCornerShape(CdsRadius.xl)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = CdsSpace.lg).padding(top = CdsSpace.sm)
                    .background(GlassSurfaceColor, shape).border(1.dp, GlassEdge, shape)
                    .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.md),
                verticalArrangement = Arrangement.spacedBy(CdsSpace.xs),
            ) {
                Text(status.title, color = BrandGreen, fontSize = CdsType.bodySm, fontWeight = FontWeight.SemiBold)
                Text(status.name, color = InkDark, fontSize = CdsType.title, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(status.timeText, status.place, status.teacher).filter { it.isNotBlank() }.joinToString(" · "),
                    fontSize = CdsType.bodySm, color = InkMid, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }

        // ---- 周次上下文（二级信息） ----
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "第 ${state.week} 周",
                fontSize = CdsType.body,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
                modifier = Modifier
                    .clip(RoundedCornerShape(CdsRadius.lg))
                    .clickable { showWeekSheet = true }
                    .padding(horizontal = CdsSpace.xs, vertical = CdsSpace.hairline),
            )
            Spacer(Modifier.width(CdsSpace.sm))
            Text(
                term.label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontSize = CdsType.caption, color = InkGray,
            )
            Text(
                "查看作息", fontSize = CdsType.caption, color = BrandGreen,
                modifier = Modifier.clip(RoundedCornerShape(CdsRadius.lg))
                    .clickable { viewModel.openCalendar(selectedDate) }
                    .padding(horizontal = CdsSpace.xs, vertical = CdsSpace.hairline),
            )
        }
        } else {
            // 排课模式下顶替问候与智能卡的窄条：把可视高度全部让给课表
            ArrangeTopBar(linked = settings.campusMode, onExit = { arrange = null })
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "第 ${state.week} 周",
                    fontSize = CdsType.body,
                    fontWeight = FontWeight.SemiBold,
                    color = InkDark,
                )
                Spacer(Modifier.width(CdsSpace.sm))
                Text(
                    "点空白格排课，滑动左侧节次翻页",
                    fontSize = CdsType.caption,
                    color = InkGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // ---- 课表卡片：铺满左右与底部，仅顶部大圆角；左右拖拽切换周次 ----
        Box(Modifier.weight(1f)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(GlassSurfaceColor, CardTopShape)
                    .border(1.dp, GlassEdge, CardTopShape)
                    .clip(CardTopShape) // 子元素背景（表头/网格）不越过顶部圆角
                    // 排课时不能再左右拖周次：横向手势要让给"拖着色块换天"
                    .then(
                        if (arrange == null && dragCourse == null) Modifier.pointerDragWeekSwitch { delta -> viewModel.changeWeek(delta) }
                        else Modifier
                    )
            ) {
                WeekAnimatedGrid(
                    state = state,
                    paletteMap = paletteMap,
                    termStart = termStart,
                    today = today,
                    draft = arrange?.let { a ->
                        GridDraft(
                            slots = a.slots,
                            activeIndex = a.activeIndex,
                            conflictIndexes = a.conflictIndexes,
                            label = a.name,
                            place = a.place,
                            onGesture = a::onGesture,
                        )
                    },
                    onCourseClick = { c ->
                        if (arrange == null) {
                            val adjusted = state.courseAdjustments.any {
                                it.week == state.week && it.courseKey == c.stableKey
                            }
                            when {
                                c.isAutoStudy -> openStudy(c)
                                // 调走的新卡、旧占位与原课程共用同一个本地 ID。
                                adjusted -> adjustingCourse = courses.firstOrNull { it.stableKey == c.stableKey }
                                else -> detailCourse = c
                            }
                        }
                    },
                    // 长按：弹二级菜单（查看详情 / 删除）。排课模式下不接管，
                    // 那时长按要留给拖拽改时段。
                    onCourseLongClick = {
                        if (arrange == null) {
                            if (it.isAutoStudy) openStudy(it) else actionCourse = it
                        }
                    },
                    dragCourse = dragCourse,
                    onDragDrop = { day, start ->
                        val c = dragCourse
                        if (c != null && !c.isStudy && start in 1..settings.maxPeriod) {
                            val s = if (settings.campusMode) pairedStart(start, settings.maxPeriod) else start
                            val e = s + (if (settings.campusMode) 1 else c.endPeriod - c.startPeriod)
                            if (e <= settings.maxPeriod && !(day == c.dayOfWeek && s == c.startPeriod)) {
                                viewModel.saveCourseAdjustment(
                                    com.schedule.rachelding.data.model.CourseAdjustment(
                                        courseKey = c.stableKey,
                                        courseName = c.name,
                                        week = state.week,
                                        kind = com.schedule.rachelding.data.model.CourseAdjustment.KIND_MOVE,
                                        targetDayOfWeek = day,
                                        targetStartPeriod = s,
                                        targetEndPeriod = e,
                                        targetPlace = "",
                                        note = "",
                                        createdAt = System.currentTimeMillis(),
                                    )
                                )
                                Toast.makeText(context, "已调课（第${state.week}周）", Toast.LENGTH_SHORT).show()
                            }
                            dragCourse = null
                        }
                    },
                    onCancelDrag = { dragCourse = null },
                )
            }
        }

        // 底部精简表单：只填"课程信息"，时间已经在上面拖好了
        arrange?.let { a ->
            ArrangePanel(
                state = a,
                periodTimes = settings.periodTimes(state.week, a.active.day),
                onCancel = { arrange = null },
                onSave = {
                    viewModel.addCourses(a.build())
                    arrange = null
                    val label = a.name.trim()
                    Toast.makeText(context, "已排入课表：$label", Toast.LENGTH_SHORT).show()
                },
            )
        }
    }

    // ---- "+" 面板 ----
    if (showPlusSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPlusSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SheetColor,
        ) {
            SyncSystemBarIcons()
            Column(Modifier.padding(horizontal = CdsSpace.lg).padding(bottom = 28.dp)) {
                Text("更多操作", fontSize = CdsType.title, fontWeight = FontWeight.SemiBold, color = InkDark)
                Spacer(Modifier.height(CdsSpace.sm))
                PlusAction(CdsIcons.Checkroom, "添加课程") {
                    showPlusSheet = false
                    arrange = buildArrangeState(courses, settings.termWeeks, state.week, settings.maxPeriod)
                }
                PlusAction(CdsIcons.Search, "搜索课程") { showPlusSheet = false; showSearch = true }
                PlusAction(CdsIcons.CalendarMonth, "切换学期 / 周次") { showPlusSheet = false; showWeekSheet = true }
                PlusAction(CdsIcons.Schedule, "学校作息") { showPlusSheet = false; viewModel.openCalendar(selectedDate) }
                PlusAction(CdsIcons.Today, "回到本周") { showPlusSheet = false; viewModel.jumpToday() }
            }
        }
    }

    // ---- 学期 / 周次选择 ----
    if (showWeekSheet) {
        ModalBottomSheet(
            onDismissRequest = { showWeekSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SheetColor,
        ) {
            SyncSystemBarIcons()
            Column(
                Modifier.verticalScroll(rememberScrollState())
                    .padding(horizontal = CdsLayout.gutter).padding(bottom = CdsSpace.xl)
            ) {
                Text("学期", fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
                Spacer(Modifier.height(CdsSpace.sm))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                    verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                ) {
                    TermCalculator.selectableTerms(term).forEach { t ->
                        FilterChip(
                            selected = t == term,
                            onClick = {
                                viewModel.selectTerm(t)
                                showWeekSheet = false
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ChipBg,
                                selectedContainerColor = ChipSelBg,
                                labelColor = ChipText,
                                selectedLabelColor = ChipSelText,
                            ),
                            label = { Text("${t.xnm}-${(t.xnm + 1) % 100} 第${t.term}学期") },
                        )
                    }
                }

                Spacer(Modifier.height(CdsSpace.lg))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("周次", fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        viewModel.jumpToday()
                        showWeekSheet = false
                    }) { Text("回到本周", color = BrandGreen) }
                }
                val realWeek = TermCalculator.weekOf(termStart, today)
                if (today.isBefore(termStart) || realWeek > displayWeeks) {
                    Text(
                        if (today.isBefore(termStart)) "本学期尚未开始" else "本学期已结束（共 ${settings.termWeeks} 周）",
                        fontSize = CdsType.bodySm,
                        color = InkGray,
                    )
                    Spacer(Modifier.height(CdsSpace.sm))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                    verticalArrangement = Arrangement.spacedBy(CdsSpace.sm),
                ) {
                    for (w in 1..displayWeeks) {
                        FilterChip(
                            selected = w == state.week,
                            onClick = {
                                viewModel.selectWeek(w)
                                showWeekSheet = false
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ChipBg,
                                selectedContainerColor = ChipSelBg,
                                labelColor = ChipText,
                                selectedLabelColor = ChipSelText,
                            ),
                            label = {
                                Text(if (w == realWeek && !today.isBefore(termStart)) "本周($w)" else "$w")
                            },
                        )
                    }
                }
            }
        }
    }

    // ---- 搜索 ----
    if (showSearch) {
        SearchSheet(
            courses = courses,
            paletteMap = paletteMap,
            periodTimes = { day -> settings.periodTimes(state.week, day) },
            onDismiss = { showSearch = false },
            onPick = {
                showSearch = false
                detailCourse = it
            },
        )
    }

    var editingCourse by remember { mutableStateOf<com.schedule.rachelding.data.model.CustomCourse?>(null) }

    // ---- 长按二级菜单 ----
    actionCourse?.let { course ->
        val custom = settings.customCourses.firstOrNull { it.id == course.localId }
        CourseActionSheet(
            course = course,
            deletable = custom != null,
            onEdit = if (custom == null) null else ({
                actionCourse = null
                editingCourse = custom
            }),
            onDismiss = { actionCourse = null },
            onViewDetail = {
                actionCourse = null
                detailCourse = course
            },
            onDelete = {
                actionCourse = null
                if (custom != null) viewModel.removeCustomCourse(custom)
            },
            onAdjust = {
                actionCourse = null
                adjustingCourse = custom?.toCourseBlock()
            },
            onDragAdjust = {
                actionCourse = null
                if (course.isStudy) openStudy(course) else dragCourse = course
            },
        )
    }

    // ---- 课程详情 ----

    detailCourse?.let { course ->
        var noteEditor by remember(course.stableKey) { mutableStateOf<CourseNote?>(null) }
        var noteEditorOpen by remember(course.stableKey) { mutableStateOf(false) }
        // 查看与编辑分两层：点笔记先看（大图/全文），要改再点笔进编辑器
        var noteView by remember(course.stableKey) { mutableStateOf<CourseNote?>(null) }
        val courseNotes = state.courseNotes.filter { it.course == course.name }
        // 详情页在「查看/编辑」开着时收起：两层 BottomSheet 叠在一起，下层卡片会透上来，
        // 看起来像渲染错位；关掉上层（保存/返回）详情页会原样回来
        if (!noteEditorOpen && noteView == null) {
            CourseDetailSheet(
                course = course,
                periodTimes = settings.periodTimes(state.week, course.dayOfWeek),
                notes = courseNotes,
                onDismiss = { detailCourse = null },
                onAddNote = {
                    noteEditor = null
                    noteEditorOpen = true
                },
                onOpenNote = { noteView = it },
                onToggleNoteDone = { viewModel.setCourseNoteDone(it.id, !it.done) },
                onEdit = { editingCourse = settings.customCourses.firstOrNull { it.id == course.localId } },
            )
        }
        noteView?.let { viewed ->
            // 笔记可能刚被删除或改了勾选状态，永远按 id 取最新一份
            val live = state.courseNotes.firstOrNull { it.id == viewed.id } ?: viewed
            NoteViewSheet(
                courseName = course.name,
                note = live,
                onDismiss = { noteView = null },
                onEdit = {
                    noteEditor = live
                    noteView = null
                    noteEditorOpen = true
                },
                onDelete = {
                    viewModel.deleteCourseNote(live.id)
                    noteView = null
                },
            )
        }
        if (noteEditorOpen) {
            NoteEditorSheet(
                courseName = course.name,
                existing = noteEditor,
                onDismiss = { noteEditorOpen = false },
                onSave = {
                    viewModel.saveCourseNote(it)
                    noteEditorOpen = false
                    Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                },
                onDelete = {
                    viewModel.deleteCourseNote(it)
                    noteEditorOpen = false
                },
                onImportImage = { bytes -> viewModel.importNoteImage(bytes) },
            )
        }
    }

    // 调课 / 停课弹窗
    adjustingCourse?.let { target ->
        // ★ 默认周次取「课表当前显示的那一周」，不是今天所在的周。
        //
        //   课表可以左右翻周。用户翻到第 15 周、长按某门课点停课时，
        //   他要改的是眼前这一周；如果默认填「今天所在周」（比如第 13 周），
        //   不察觉就会停错周，而且改完回到第 15 周看不出任何变化，
        //   只会以为功能没生效。
        //
        //   state.week 就是顶部标题「第 N 周」显示的那个值，即当前视图周次。
        val targetWeek = state.week.coerceIn(1, settings.termWeeks.coerceAtLeast(1))
        CourseAdjustDialog(
            course = target,
            maxPeriod = settings.maxPeriod,
            currentWeek = targetWeek,
            termWeeks = settings.termWeeks,
            existing = state.courseAdjustments.filter { it.courseKey == target.stableKey },
            // 取消 = 整屏丢弃；只撤销没新增时也会走这里，所以顺手把详情 sheet 一起关掉，
            // 免得它继续显示「已停课」的旧格子
            onDismiss = {
                adjustingCourse = null
                detailCourse = null
            },
            onSave = { a ->
                viewModel.saveCourseAdjustment(a)
                Toast.makeText(
                    context,
                    if (a.isSuspend) "已停课（第${a.week}周）" else "已调课（第${a.week}周）",
                    Toast.LENGTH_SHORT,
                ).show()
                adjustingCourse = null
                detailCourse = null
            },
            onRemove = { a -> viewModel.removeCourseAdjustment(a) },
        )
    }

    editingCourse?.let { editing ->
        CourseEditDialog(
            course = editing,
            maxPeriod = settings.maxPeriod,
            termWeeks = displayWeeks,
            onDismiss = { editingCourse = null },
            onSave = { custom ->
                viewModel.saveCustomCourse(custom)
                editingCourse = null
                // 关掉详情页：字段已经变了，留在旧详情上看不到修改结果，
                // 反而会让人以为没保存成功。
                detailCourse = null
                Toast.makeText(context, "已更新课程信息", Toast.LENGTH_SHORT).show()
            },
        )
    }
}

// ---------------------------------------------------------------- 周视图网格

@Composable
private fun WeekAnimatedGrid(
    state: com.schedule.rachelding.ui.MainUiState,
    paletteMap: Map<String, CoursePalette>,
    termStart: LocalDate,
    today: LocalDate,
    draft: GridDraft? = null,
    onCourseClick: (CourseBlock) -> Unit,
    onCourseLongClick: (CourseBlock) -> Unit = {},
    dragCourse: CourseBlock? = null,
    onDragDrop: (day: Int, start: Int) -> Unit = { _, _ -> },
    onCancelDrag: () -> Unit = {},
) {
    val settings = state.settings
    AnimatedContent(
        targetState = state.week,
        transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            val move = tween<IntOffset>(300, easing = FastOutSlowInEasing)
            (slideInHorizontally(move) { it * dir } + fadeIn(tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durBase))) togetherWith
                (slideOutHorizontally(move) { -it * dir } + fadeOut(tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durBase)))
        },
        label = "weekSlide",
    ) { week ->
        val ws = TermCalculator.weekStart(termStart, week)
        // 这一周要画的全部格子：正常课 + 被停课/被调走的占位。
        //
        // ★ 占位必须留在列表里。停课之后如果直接把这门课从 wc 里去掉，
        //   那一格就是空白 —— 用户分不清是自己停的、还是数据丢了，
        //   而且课上没有卡片就点不开弹窗，想撤销也没入口。
        val slots = remember(settings, week, state.courseAdjustments) {
            settings.slots(week, state.courseAdjustments)
        }
        val wc = slots.map { it.course }
        // 按格子而非课程 ID 区分新位置和原位置，不能把新位置也画成占位。
        val placeholderNotes = slots.filter { it.isPlaceholder }.associate { slot ->
            slot.course to if (slot.suspended) "已停课" else "已调至${slot.movedToText}"
        }
        val we = ws.plusDays(6)
        val dow = today.takeIf { !it.isBefore(ws) && !it.isAfter(we) }
        val listScroll = rememberScrollState()
        WhileTabVisible { SyncBarScrim(listScroll) }
        // 排课时把草稿时段滚进视野：点「加时段」会挑一段最近的空闲连堂，
        // 它可能落在屏幕外，不滚过去用户会以为按钮点了没反应
        val draftTop = draft?.slots?.getOrNull(draft.activeIndex)?.start
        val density = androidx.compose.ui.platform.LocalDensity.current
        LaunchedEffect(draft?.activeIndex, draft?.slots?.size) {
            if (draftTop == null) return@LaunchedEffect
            val rowPx = with(density) { scheduleRowHeight(settings.maxPeriod, fontScale).toPx() }
            // 往上留一行做上下文，别把草稿卡顶到表头下面
            val target = ((draftTop - 2) * rowPx).toInt().coerceAtLeast(0)
            listScroll.animateScrollTo(target)
        }
        Column(Modifier.fillMaxSize()) {
            // Only a transition week has two different afternoon timetables.
            val axisDate = draft?.activeIndex?.let { draft.slots.getOrNull(it)?.day }
                ?.let { ws.plusDays(it - 1L) } ?: dow ?: ws
            if (SeasonBells.on(ws) != SeasonBells.on(we)) {
                Text(
                    "本周换季 · 左侧按${DAY_NAMES[axisDate.dayOfWeek.value - 1]}${SeasonBells.on(axisDate).label}作息显示，点课程查看当天时间",
                    color = InkGray, fontSize = CdsType.caption,
                    modifier = Modifier.padding(horizontal = CdsSpace.md, vertical = CdsSpace.xs),
                )
            }
            // 在可滚动容器外量可见区域。顶部状态卡、换季提示和排课面板已占据各自高度。
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                // 玻璃底栏 64dp + 外间距 + 上沿把手 14dp + 留白；排课时没有底栏。
                val footer = if (draft != null) CdsSpace.sm else
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                        64.dp + CdsSpace.sm + 14.dp + CdsSpace.md
                val bodyHeightPx = with(density) {
                    constraints.maxHeight - ScheduleHeaderHeight.roundToPx() - footer.roundToPx()
                }
                Column(Modifier.fillMaxSize().verticalScroll(listScroll)) {
                    ScheduleGrid(
                        weekCourses = wc,
                        placeholderNotes = placeholderNotes,
                        weekStart = ws,
                        today = dow,
                        periodTimes = settings.periodTimes(axisDate),
                        manualRows = settings.maxPeriod,
                        availableBodyPx = bodyHeightPx,
                        showNowLine = axisDate == dow || SeasonBells.on(axisDate) == SeasonBells.on(dow ?: ws),
                        paletteMap = paletteMap,
                        showWeekend = settings.showWeekend || draft != null || dragCourse != null,
                        holidayMark = settings.holidayMark,
                        holidayRestMark = settings.holidayRestMark,
                        hiddenHolidays = settings.holidayHidden.toSet(),
                        draft = draft,
                        onCourseClick = onCourseClick,
                        onCourseLongClick = onCourseLongClick,
                        dragCourse = dragCourse,
                        onDragDrop = onDragDrop,
                        onCancelDrag = onCancelDrag,
                    )
                    Spacer(Modifier.height(footer))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 通用组件

@Composable
private fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(stiffness = 500f),
        label = "glassBtnScale",
    )
    Box(
        Modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            // This fixed control never covers the grid. No second grid capture for a flat backdrop.
            .background(GlassControlColor, CircleShape)
            .border(1.dp, GlassEdge, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, Modifier.size(20.dp), tint = InkDark)
    }
}

@Composable
private fun PlusAction(
    icon: ImageVector,
    title: String,
    tint: Color = InkDark,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .clickable(onClick = onClick)
            .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (tint == InkDark) BrandGreen else tint)
        Spacer(Modifier.width(CdsSpace.md))
        Text(title, fontSize = CdsType.body, color = tint)
    }
}

/** 课表滚动 → 底栏遮罩联动（滚动时加深，静止回透） */
@Composable
private fun SyncBarScrim(scrollState: androidx.compose.foundation.ScrollState) {
    androidx.compose.runtime.DisposableEffect(scrollState) {
        onDispose { GlassBarState.scrimBoost = 0f }
    }
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.isScrollInProgress }
            .collectLatest { scrolling ->
                val target = if (scrolling) 1f else 0f
                if (GlassBarState.scrimBoost == target) return@collectLatest
                animate(
                    initialValue = GlassBarState.scrimBoost,
                    targetValue = target,
                    animationSpec = tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durSlow),
                ) { v, _ -> GlassBarState.scrimBoost = v }
            }
    }
}

/** 左右拖拽切换上一周/下一周 */
private fun Modifier.pointerDragWeekSwitch(onSwitch: (Int) -> Unit): Modifier =
    pointerInput(Unit) {
        var acc = 0f
        detectHorizontalDragGestures(
            onDragStart = { acc = 0f },
            onDragEnd = {
                if (acc < -90f) onSwitch(1) else if (acc > 90f) onSwitch(-1)
            },
        ) { change, dragAmount ->
            acc += dragAmount
            change.consume()
        }
    }

// ---------------------------------------------------------------- 课程详情

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CourseDetailSheet(
    course: CourseBlock,
    periodTimes: List<PeriodTime>,
    notes: List<CourseNote>,
    onDismiss: () -> Unit,
    onAddNote: () -> Unit,
    onOpenNote: (CourseNote) -> Unit,
    onToggleNoteDone: (CourseNote) -> Unit,
    /** 点右上角编辑按钮：打开课程信息编辑弹窗 */
    onEdit: () -> Unit = {},
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SheetColor,
    ) {
        SyncSystemBarIcons()
        Column(
            Modifier
                .padding(horizontal = CdsLayout.gutter)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 用课程自己的配色和首字做图标：与课表网格里的色块对得上，
                // 比所有课共用一个蓝色书本更能让人确认「点对了哪门课」
                CourseMonogram(course.name, size = 58.dp, corner = 17.dp, fontSize = CdsType.display)
                Spacer(Modifier.width(CdsSpace.md))
                Column(Modifier.weight(1f)) {
                    Text(
                        course.name,
                        fontSize = CdsType.titleLg,
                        lineHeight = 25.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkDark,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(CdsSpace.hairline))
                    Text(
                        "${course.teacher.ifBlank { "教师待定" }} · ${course.place.ifBlank { "教室待定" }}",
                        fontSize = CdsType.body,
                        lineHeight = 18.sp,
                        color = InkMid,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // 编辑入口放在标题右侧：改的就是上面这几项信息，
                // 放在「课程笔记」旁边会让人以为只能改笔记。
                TextButton(onClick = onEdit) {
                    Icon(CdsIcons.Edit, null, tint = BrandGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(CdsSpace.xs))
                    Text("编辑课程", fontSize = CdsType.bodySm, color = BrandGreen)
                }
            }
            Spacer(Modifier.height(CdsSpace.lg))
            DetailInfoRow(
                CdsIcons.Schedule, "时间",
                "${DAY_NAMES[course.dayOfWeek - 1]} ${periodRangeText(periodTimes, course.startPeriod, course.endPeriod)}（${course.slotLabel()}）",
            )
            DetailInfoRow(
                CdsIcons.Notes, "周次",
                course.weeksText.ifBlank { course.weeks.joinToString("、") }
                    + if (course.isOneOff) "（单周 · 调课/补课）" else "",
            )
            DetailInfoRow(CdsIcons.LocationOn, "地点", course.place.ifBlank { "—" })
            DetailInfoRow(CdsIcons.Person, "教师", course.teacher.ifBlank { "—" })

            Spacer(Modifier.height(CdsSpace.lg))
            CourseNotesSection(
                notes = notes,
                onAdd = onAddNote,
                onOpen = onOpenNote,
                onToggleDone = onToggleNoteDone,
            )
        }
    }
}

@Composable
private fun DetailInfoRow(icon: ImageVector, label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = CdsSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = InkGray)
        Spacer(Modifier.width(CdsSpace.sm))
        Text(label, fontSize = CdsType.body, color = InkGray, modifier = Modifier.width(44.dp))
        Text(
            value,
            fontSize = CdsType.body,
            color = InkDark,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
    }
}

// ---------------------------------------------------------------- 搜索

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchSheet(
    courses: List<CourseBlock>,
    paletteMap: Map<String, CoursePalette>,
    periodTimes: (Int) -> List<PeriodTime>,
    onDismiss: () -> Unit,
    onPick: (CourseBlock) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SheetColor,
    ) {
        SyncSystemBarIcons()
        Column(Modifier.padding(horizontal = CdsLayout.gutter).padding(bottom = CdsSpace.xl)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索课程 / 教师 / 教室") },
                leadingIcon = { Icon(CdsIcons.Search, null, tint = InkGray) },
                singleLine = true,
                shape = RoundedCornerShape(CdsRadius.xl),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(CdsSpace.sm))
            val trimmed = query.trim()
            val results = if (trimmed.isEmpty()) emptyList() else courses.filter {
                it.name.contains(trimmed, true) ||
                    it.teacher.contains(trimmed, true) ||
                    it.place.contains(trimmed, true)
            }
            if (results.isEmpty()) {
                Text(
                    if (trimmed.isEmpty()) "输入关键词查找本学期课程" else "没有匹配的课程",
                    fontSize = CdsType.body,
                    color = InkGray,
                    modifier = Modifier.padding(vertical = CdsSpace.lg).fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    results.forEach { c ->
                        SearchResultRow(c, periodTimes(c.dayOfWeek), paletteMap, onClick = { onPick(c) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    course: CourseBlock,
    periodTimes: List<PeriodTime>,
    paletteMap: Map<String, CoursePalette>,
    onClick: () -> Unit,
) {
    val pal = paletteMap[course.name] ?: paletteFor(course.name)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CdsRadius.xl))
            .clickable(onClick = onClick)
            .padding(horizontal = CdsSpace.xs, vertical = CdsSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(pal.container))
        Spacer(Modifier.width(CdsSpace.md))
        Column(Modifier.weight(1f)) {
            Text(course.name, fontSize = CdsType.body, fontWeight = FontWeight.SemiBold, color = InkDark)
            Text(
                listOf(periodRangeText(periodTimes, course.startPeriod, course.endPeriod), course.place)
                    .filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = CdsType.bodySm,
                color = InkMid,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(DAY_NAMES[course.dayOfWeek - 1], fontSize = CdsType.bodySm, color = InkGray)
        Spacer(Modifier.width(CdsSpace.sm))
        Text(course.slotLabel(), fontSize = CdsType.bodySm, color = InkGray)
    }
}



// ---------------------------------------------------------------- 动态课程状态

internal data class CourseStatus(
    val title: String,
    val name: String,
    val timeText: String,
    val place: String,
    /** 任课老师：首页卡把它和教室并排做成两个小胶囊。 */
    val teacher: String = "",
    /** 「周一 第2-3节」：直接给课表格子里的坐标，比纯时间更容易对上课程表。 */
    val dayPeriod: String = "",
    /** 正在上课或距上课 ≤ 30 分钟：首页卡片自动切到课程模式。 */
    val autoFocus: Boolean = false,
)

private fun durationText(minutes: Long): String =
    if (minutes < 60) "${minutes}分钟"
    else "${minutes / 60}小时" + (if (minutes % 60 > 0) "${minutes % 60}分钟" else "")

internal fun computeCourseStatus(
    courses: List<CourseBlock>,
    pts: List<PeriodTime>,
    now: LocalTime,
): CourseStatus? {
    // 尚无完整铃声时只在课表展示节次，不能跳过未定课程把晚自习误报为下一节。
    val slots = dailyTimeline(courses, pts, now)
    val slot = slots.firstOrNull { it.state == SlotState.ONGOING }
        ?: slots.firstOrNull { it.state == SlotState.NEXT } ?: return null
    val start = slot.start ?: return null
    val end = slot.end ?: return null
    val current = slot.state == SlotState.ONGOING
    val target = if (current) slot.phase?.until ?: end else start
    val minutes = (java.time.Duration.between(now, target).seconds + 59) / 60
    val c = slot.course
    return CourseStatus(
        when {
            slot.phase?.intermission == true -> "课间休息 · ${durationText(minutes)}后上课"
            current -> "正在上课 · 还有${durationText(minutes)}下课"
            else -> "下一节课 · ${durationText(minutes)}后"
        },
        c.name, "$start–$end", c.place,
        teacher = c.teacher,
        dayPeriod = "${DAY_NAMES[c.dayOfWeek - 1]} ${c.slotLabel()}",
        autoFocus = current || minutes <= 30,
    )
}

/** 手动排课：从当天的第一个空位开始，默认全学期。 */
internal fun buildArrangeState(
    courses: List<CourseBlock>,
    termWeeks: Int,
    /** 进入排课那一刻课表正在显示第几周，供「本周」快捷使用 */
    visibleWeek: Int,
    maxPeriod: Int = MANUAL_PERIODS,
): ArrangeState {
    val slot = firstFreeSlot(courses, TermCalculator.today().dayOfWeek.value, maxPeriod)
    return ArrangeState(
        maxPeriod = maxPeriod,
        courses = courses,
        termWeeks = termWeeks,
        prefillSlots = listOf(slot),
        visibleWeek = visibleWeek.coerceIn(1, termWeeks),
    )
}

/** 从指定那天开始，找第一段没被占用的两节课 */
private fun firstFreeSlot(courses: List<CourseBlock>, preferredDay: Int, maxPeriod: Int): ArrangeSlot {
    val days = listOf(preferredDay, 1, 3, 5, 2, 4, 6, 7).map { ((it - 1) % 7) + 1 }.distinct()
    for (d in days) {
        for (s in if (linkedPeriods(maxPeriod)) classStarts(maxPeriod) else 1 until maxPeriod) {
            val e = s + 1
            val clash = courses.any { c ->
                c.dayOfWeek == d && !(e < c.startPeriod || s > c.endPeriod)
            }
            if (!clash) return ArrangeSlot(d, s, e)
        }
    }
    return ArrangeSlot(preferredDay, 1, 2)
}
