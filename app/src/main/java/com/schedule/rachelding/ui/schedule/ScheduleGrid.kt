package com.schedule.rachelding.ui.schedule

import com.schedule.rachelding.ui.common.lifeTouch
import com.schedule.rachelding.data.local.GridDisplay

import com.schedule.rachelding.ui.theme.LifeLook
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.Hairline
import androidx.compose.runtime.LaunchedEffect
import com.schedule.rachelding.ui.theme.cds.CdsPalette
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import com.schedule.rachelding.data.local.HolidayRepo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.data.local.HolidayDay
import androidx.compose.runtime.getValue
import com.schedule.rachelding.ui.navigation.rememberPageTime
import kotlin.math.roundToInt

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.model.CourseBlock
import com.schedule.rachelding.data.model.PeriodTime
import com.schedule.rachelding.data.model.MANUAL_PERIODS
import com.schedule.rachelding.data.model.EXTENDED_PERIODS
import com.schedule.rachelding.data.model.pairedStart
import com.schedule.rachelding.data.model.linkedPeriods
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.CoursePalette
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.paletteFor
import java.time.LocalDate

/** Read a shared, immediately available snapshot. No disk or network on the UI thread. */
@Composable
private fun holidayDays(year: Int): List<HolidayDay> {
    val context = LocalContext.current
    val calendar = remember(context, year) { HolidayRepo.year(context, year) }
    val snapshot by calendar.state.collectAsStateWithLifecycle()
    com.schedule.rachelding.ui.navigation.WhileTabVisible { LaunchedEffect(calendar) { calendar.load() } }
    return snapshot.days
}

private val DAY_CHARS = listOf("一", "二", "三", "四", "五", "六", "日")
private val MONTH_EN = listOf(
    "JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"
)

// A nine-row class timetable fits above the floating bar on a 360 × 780 screen.
// Let larger accessibility fonts keep the roomier, scrollable rows.
internal fun scheduleRowHeight(rows: Int, fontScale: Float) =
    when {
        rows == EXTENDED_PERIODS && fontScale <= 1.05f -> 40.dp
        fontScale > 1.3f -> kotlin.math.ceil(38f * fontScale).dp
        else -> 50.dp
    }
// 课表可用高度由可见的 6 / 7 行均分；按整像素向下取整，避免多出的半像素逐行累积。
// 编辑时仍用原来的行高，保证草稿自动定位与手势使用同一尺寸。
internal fun Density.fittedRowHeight(
    manualRows: Int, visibleRows: Int, availablePx: Int,
): Dp {
    val minimum = scheduleRowHeight(manualRows, fontScale)
    if (manualRows != MANUAL_PERIODS || visibleRows <= 0 || availablePx <= 0) return minimum
    // 大字体时宁可滚动，也不要让标题把教师、教室挤出卡片。
    val minPx = if (fontScale > 1.15f) kotlin.math.ceil(60.dp.toPx() * fontScale).toInt()
        else minimum.roundToPx()
    return (availablePx / visibleRows).coerceIn(minPx, maxOf(minPx, 104.dp.roundToPx())).toDp()
}

private val LeftColumnWidth = 58.dp
/** 横轴（表头）行高：配合表头文字的显式 lineHeight 收紧，由原 60dp 降到 46dp */
private val HeaderHeight = 46.dp
internal val ScheduleHeaderHeight = HeaderHeight

/** 今日强调（示例图的暖红） */
private val TodayAccent: Color
    get() = CdsBrand.ink

/** 当前时间线：比今日强调再亮一点，压在课程卡上也看得清 */
private val NowLineColor: Color
    get() = if (IsDark) CdsRole.danger else CdsRole.danger

/**
 * 当前时刻在网格里的纵向像素位置。
 *
 * 行高是按「节次」等分的，不是按真实分钟等分，所以只能节内插值：
 *   · 落在某一节内 → 该行内按 (now - start) / (end - start) 取比例
 *   · 落在课间     → 吸附到下一节行顶（课间没有独立高度可分）
 *   · 第一节课前 / 最后一节后 → null，整条线不画
 */
internal fun nowLineY(
    periodTimes: List<PeriodTime>,
    rowPx: Float,
    nowMinutes: Int,
): Float? {
    if (periodTimes.isEmpty() || rowPx <= 0f) return null
    periodTimes.forEachIndexed { index, pt ->
        if (!pt.valid) return@forEachIndexed
        val start = pt.startHour * 60 + pt.startMinute
        val end = pt.endHour * 60 + pt.endMinute
        if (nowMinutes in start..end) {
            val frac = (nowMinutes - start).toFloat() / (end - start).coerceAtLeast(1)
            return index * rowPx + frac * rowPx
        }
        val next = periodTimes.getOrNull(index + 1) ?: return@forEachIndexed
        if (!next.valid || next.period != pt.period + 1 || next.pause != null) return@forEachIndexed
        val nextStart = next.startHour * 60 + next.startMinute
        if (nowMinutes > end && nowMinutes < nextStart) {
            return (index + 1) * rowPx
        }
    }
    return null
}

internal data class CardPosition(val course: CourseBlock, val top: Float, val bottom: Float,
                             val lane: Int = 0, val lanes: Int = 1)

/** 冲突的手动课程并排展示。晚自习是独立的一行，不对应某个具体节次。 */
internal fun cardPositions(courses: List<CourseBlock>, studyRow: Int): List<CardPosition> {
    val cards = courses.map { c ->
        if (c.isStudy) CardPosition(c, studyRow - 1f, studyRow.toFloat())
        else CardPosition(c, c.startPeriod - 1f, c.endPeriod.toFloat())
    }.sortedBy { it.top }
    val result = mutableListOf<CardPosition>()
    val group = mutableListOf<CardPosition>()
    val ends = mutableListOf<Float>()
    fun flush() {
        group.forEach { result += it.copy(lanes = ends.size) }
        group.clear()
        ends.clear()
    }
    for (card in cards) {
        if (ends.all { it <= card.top }) flush()
        val free = ends.indexOfFirst { it <= card.top }
        val lane = if (free < 0) ends.size else free
        if (free < 0) ends.add(card.bottom) else ends[lane] = card.bottom
        group.add(card.copy(lane = lane))
    }
    flush()
    return result
}

/**
 * 当前时间线：只画在「今天」那一列里的横线 + 左端圆点。
 *
 * 列宽要跟 Row 里的布局对齐：左边 58dp 时间列，然后每天一条 1dp 竖线
 * + 一个 weight(1f) 的日列。所以第 index 天的起点是
 *   left + index * (colW + 1dp) + 1dp
 *
 * 单独抽成一个 composable，是为了让「每 20 秒更新一次现在几点」
 * 只重组这一条线，不带着整张网格一起重算。
 */
@Composable
private fun NowTimeLine(
    periodTimes: List<PeriodTime>,
    rowPx: Float,
    todayDay: Int,
    firstDay: Int,
    dayCount: Int,
    /** 只有「本周」这一页才画 */
    showNowLine: Boolean = true,
) {
    if (!showNowLine) return
    // todayDay 为 0（today == null）或落在隐藏的周末 → 不画
    if (todayDay <= 0) return
    if (todayDay < firstDay || todayDay >= firstDay + dayCount) return

    val clock by rememberPageTime(60_000L)
    val nowMinutes = clock.hour * 60 + clock.minute
    val lineY = nowLineY(periodTimes, rowPx, nowMinutes) ?: return

    val density = LocalDensity.current
    val leftPx = with(density) { LeftColumnWidth.toPx() }
    val divPx = with(density) { 1.dp.toPx() }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(9.dp)
            .offset { IntOffset(0, (lineY - 4.5.dp.toPx()).roundToInt()) },
    ) {
        val days = dayCount.coerceAtLeast(1)
        val colW = ((size.width - leftPx - days * divPx) / days).coerceAtLeast(1f)
        val index = (todayDay - firstDay).coerceIn(0, days - 1)
        val x0 = leftPx + index * (colW + divPx) + divPx
        val x1 = x0 + colW
        val cy = size.height / 2f

        drawLine(
            color = NowLineColor,
            start = Offset(x0, cy),
            end = Offset(x1, cy),
            strokeWidth = 1.4.dp.toPx(),
        )
        drawCircle(
            color = NowLineColor,
            radius = 3.2.dp.toPx(),
            center = Offset(x0, cy),
        )
    }
}

/** 白色网格底 + 浅灰网格线 */
private val GridBg: Color
    get() = CardWhite
private val GridLine: Color
    get() = Hairline.copy(alpha = if (IsDark) .07f else .045f)

// The grid knows how many lanes a card occupies before measuring. The common
// single-lane case needs no subcomposition; only overlaps divide up the width.
private fun Modifier.courseLane(index: Int, count: Int): Modifier {
    if (count == 1) return fillMaxWidth()
    return layout { child, constraints ->
        val width = constraints.maxWidth.toFloat() / count
        val pixels = width.roundToInt()
        val card = child.measure(constraints.copy(minWidth = pixels, maxWidth = pixels))
        layout(constraints.maxWidth, card.height) {
            card.placeRelative((width * index).roundToInt(), 0)
        }
    }
}

/**
 * 二维网格（对照参考图）：
 * - 交叉角：月份（数字 + 英文缩写），强调色
 * - 横轴：单字星期 + 日期 + 圆点；周六/周日使用强调色；今日为“今” + 暖红点
 * - 纵轴：无底色，大节次号 + 紧凑起止时间
 * - 白色网格底 + 浅灰网格线；课程为马卡龙色块，教师/教室沉底浅色遮罩内居中
 */
@Composable
fun ScheduleGrid(
    weekCourses: List<CourseBlock>,
    display: GridDisplay = GridDisplay(),
    inactive: List<CourseBlock> = emptyList(),
    weekStart: LocalDate,
    today: LocalDate?,
    periodTimes: List<PeriodTime>,
    manualRows: Int = MANUAL_PERIODS,
    availableBodyPx: Int = 0,
    paletteMap: Map<String, CoursePalette> = emptyMap(),
    showWeekend: Boolean = true,
    draft: GridDraft? = null,
    onCourseClick: (CourseBlock) -> Unit,
    /** 长按课程：弹出「查看详情 / 删除」二级菜单。默认空实现保持向下兼容。 */
    onCourseLongClick: (CourseBlock) -> Unit = {},
    /**
     * 被停课 / 被调走的课程：按课程格子映射到占位说明。
     *
     * 这些格子**仍然画出来**，只是换成灰色占位样式：
     *   · 停课 → 「已停课」
     *   · 调走 → 「已调至周四 第3-4节」
     * 这样用户能看见、能点进去撤销，而不是课凭空消失、以为数据丢了。
     */
    placeholderNotes: Map<CourseBlock, String> = emptyMap(),
    /** 是否画「现在」这条红线：只有正在看本周时才该出现 */
    showNowLine: Boolean = true,
    /** 是否在表头标注法定节假日 */
    holidayMark: Boolean = true,
    /** 是否标注调休补班日（可单独关掉） */
    holidayRestMark: Boolean = true,
    /** 被单独取消标注的日期（yyyy-MM-dd） */
    hiddenHolidays: Set<String> = emptySet(),
    /** 拖动调课：非空时网格进入「拖到目标格」模式 */
    dragCourse: CourseBlock? = null,
    /** 拖动松手：目标周几 + 起始节 */
    onDragDrop: (day: Int, start: Int) -> Unit = { _, _ -> },
    /** 取消拖动 */
    onCancelDrag: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // 只由设置决定：勾选“显示周六 / 周日”就恒显示 7 列（即使当周末没课），
    // 避免列数随周次忽宽忽窄、也避免开关看起来“失灵”。
    val shownDays = if (showWeekend) 1..7 else 1..5
    // Study always follows the final manual row, even when the extra pair is untimed.
    val linked = linkedPeriods(manualRows)
    fun snap(period: Int) = if (linked) pairedStart(period, manualRows) else period
    val hasStudy = weekCourses.any { it.isStudy && it.dayOfWeek in shownDays }
    val rows = periodTimes.filter { it.period <= manualRows || (it.period == manualRows + 1 && hasStudy) }
    val maxPeriod = rows.size
    val gridDensity = LocalDensity.current
    val rowHeight = gridDensity.fittedRowHeight(manualRows, maxPeriod, if (draft == null) availableBodyPx else 0)
    val roomy = manualRows == MANUAL_PERIODS && rowHeight >= 60.dp * gridDensity.fontScale
    val narrow = shownDays.last > 5
    val headerBg = CardWhite
    val weekendColor = BrandGreen

    // A December week may also need January. Read both years independently so
    // that one slow or unavailable year never blocks marks for the other.
    val holidayMap = if (holidayMark || holidayRestMark) {
        val lastYear = weekStart.plusDays(6).year
        val first = holidayDays(weekStart.year)
        val second = if (lastYear == weekStart.year) emptyList() else holidayDays(lastYear)
        remember(first, second) { (first + second).associateBy { it.date } }
    } else emptyMap()

    Column(modifier.clip(LifeLook.panel).background(CardWhite)) {
        // ---- 横轴：交叉角月份（强调色）+ 单字星期 + 日期 + 圆点 ----
        Row(
            Modifier
                .fillMaxWidth()
                .height(HeaderHeight)
                .background(headerBg)
        ) {
            Box(
                Modifier
                    .width(LeftColumnWidth)
                    .fillMaxHeight(),
                // 月份始终居中于两轴交点
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "${weekStart.monthValue}",
                        fontSize = 20.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = BrandGreen,
                    )
                    Text(
                        MONTH_EN[weekStart.monthValue - 1],
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        letterSpacing = 1.sp,
                        color = BrandGreen.copy(alpha = 0.65f),
                    )
                }
            }
            shownDays.forEach { day ->
                val date = weekStart.plusDays((day - 1).toLong())
                val isToday = today != null && today == date
                val isWeekend = day >= 6
                val dateKey = date.toString()
                // 总开关关掉 / 这一天被单独取消，都不画标记
                val hol = if (dateKey in hiddenHolidays) null else {
                    holidayMap[dateKey]?.takeIf { it.off && holidayMark || !it.off && holidayRestMark }
                }
                val holidayInk = when {
                    hol == null -> null
                    hol.off -> com.schedule.rachelding.ui.theme.cds.CdsRole.danger   // 法定放假：正红
                    else -> com.schedule.rachelding.ui.theme.cds.CdsRole.warning      // 调休上班：琥珀
                }
                val dayColor = when {
                    isToday -> TodayAccent
                    isWeekend -> weekendColor
                    else -> InkMid
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (isToday) "今" else DAY_CHARS[day - 1],
                            // 横轴字号：14.3sp 调小 20% → 11.44sp
                            fontSize = 11.44.sp,
                            lineHeight = 13.sp,
                            fontWeight = if (isToday || isWeekend) FontWeight.SemiBold else FontWeight.Medium,
                            color = dayColor,
                        )
                        Text(
                            "${date.dayOfMonth}",
                            // 横轴字号：10.4sp 调小 20% → 8.32sp
                            fontSize = 8.32.sp,
                            lineHeight = 10.sp,
                            color = when {
                                isToday -> TodayAccent
                                holidayInk != null -> holidayInk
                                isWeekend -> weekendColor.copy(alpha = 0.75f)
                                else -> InkGray
                            },
                            fontWeight = if (holidayInk != null) FontWeight.Bold else FontWeight.Normal,
                        )
                        Spacer(Modifier.height(CdsSpace.hairline))
                        if (hol != null && holidayInk != null) {
                            // 节假日小胶囊：法定写节日名前两个字，调休写「班」
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(CdsRadius.xs))
                                    .background(holidayInk)
                                    .padding(horizontal = CdsSpace.hairline),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (hol.off) hol.name.take(2) else "班",
                                    fontSize = 6.5.sp,
                                    lineHeight = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            Box(
                                Modifier
                                    .size(3.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isToday -> TodayAccent
                                            else -> InkGray.copy(alpha = 0.35f)
                                        }
                                    )
                            )
                        }
                    }
                }
            }
        }

        // ---- 主体：时间轴（无底色）+ 白色网格 ----
        Box(
            Modifier
                .fillMaxWidth()
                .height(rowHeight * maxPeriod)
        ) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .width(LeftColumnWidth)
                        .fillMaxHeight()
                ) {
                    for (p in 1..maxPeriod) {
                        val pt = rows[p - 1]
                        Box(
                            Modifier.fillMaxWidth().height(rowHeight),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                // Material's inherited 24sp line box would cut off the end time
                                // in the compact timetable. Reserve room for both clock lines.
                                val tight = rowHeight == 40.dp || LocalDensity.current.fontScale > 1.1f
                                Text(
                                    if (linked && pt.period == manualRows + 1) "晚" else "${pt.period}",
                                    fontSize = if (tight) 13.sp else 15.sp,
                                    lineHeight = if (tight) 15.sp else 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = InkDark,
                                )
                                if (!tight) Spacer(Modifier.height(CdsSpace.hairline))
                                // 上课 / 下课时间紧凑排列
                                Text(
                                    if (pt.valid) pt.startText() else "待定",
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    color = InkMid,
                                )
                                Text(
                                    if (pt.valid) pt.endText() else "",
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    color = InkGray,
                                )
                            }
                        }
                    }
                }

                val line = GridLine
                shownDays.forEach { day ->
                    // 竖向网格线
                    Box(
                        Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(line)
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(GridBg)
                            .drawBehind {
                                // Draw the same separators directly instead of measuring two
                                // extra layout nodes for every cell on every tab entry.
                                val row = rowHeight.roundToPx()
                                val stroke = 1.dp.toPx()
                                repeat(maxPeriod) { i ->
                                    val y = i * row + stroke / 2f
                                    drawLine(line, Offset(0f, y), Offset(size.width, y), stroke)
                                }
                            }
                    ) {
                        // 课程卡：位置与高度严格由节次决定
                        val dayCards = (weekCourses + inactive).filter { it.dayOfWeek == day }
                        val positions = remember(dayCards, manualRows) { cardPositions(dayCards, manualRows + 1) }
                        positions.forEach { pos ->
                            CourseCard(
                                course = pos.course, display = display, muted = pos.course in inactive,
                                cellHeight = rowHeight * (pos.bottom - pos.top) - 6.dp,
                                compact = manualRows == EXTENDED_PERIODS,
                                roomy = roomy,
                                narrow = narrow || pos.lanes > 1,
                                paletteMap = paletteMap,
                                modifier = Modifier
                                    .offset(y = rowHeight * pos.top + 3.dp)
                                    .courseLane(pos.lane, pos.lanes)
                                    .height(rowHeight * (pos.bottom - pos.top) - 6.dp)
                                    .padding(horizontal = CdsSpace.hairline),
                                onClick = { onCourseClick(pos.course) },
                                onLongClick = { onCourseLongClick(pos.course) },
                                placeholderNote = placeholderNotes[pos.course],
                            )
                        }

                        draft?.slots?.forEachIndexed { index, slot ->
                            if (slot.day != day) return@forEachIndexed
                            val top = ((slot.start - 1) * rowHeight.value).dp + 3.dp
                            val cardHeight =
                                ((slot.end - slot.start + 1) * rowHeight.value).dp - 6.dp
                            GhostCard(
                                title = draft.label.ifBlank { "新建课程" },
                                place = draft.place,
                                day = slot.day,
                                start = slot.start,
                                end = slot.end,
                                conflict = index in draft.conflictIndexes,
                                active = index == draft.activeIndex,
                                narrow = narrow,
                                modifier = Modifier
                                    .offset(y = top)
                                    .height(cardHeight)
                                    .padding(horizontal = CdsSpace.hairline),
                            )
                        }
                    }
                }
            }

            // ── 当前时间线 ──────────────────────────────────────────
            // 只画在「今天」那一列里，不是整行——整行横穿会把别的日子也划一道。
            NowTimeLine(
                periodTimes = if (weekCourses.any { it.isStudy && it.dayOfWeek == today?.dayOfWeek?.value })
                    rows else rows.take(manualRows),
                rowPx = with(LocalDensity.current) { rowHeight.toPx() },
                todayDay = today?.dayOfWeek?.value ?: 0,
                firstDay = shownDays.first,
                dayCount = shownDays.count(),
                showNowLine = showNowLine,
            )

            // 手势层：整个网格一块画布，按坐标换算成「周几 + 第几节」
            if (draft != null) {
                val density = LocalDensity.current
                val leftPx = with(density) { LeftColumnWidth.toPx() }
                val rowPx = with(density) { rowHeight.toPx() }
                // 选格会修改 draft，不能把它当作 key，否则手指还未松开就会重启手势。
                val latestDraft = androidx.compose.runtime.rememberUpdatedState(draft)
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(shownDays, manualRows, rowPx, leftPx) {
                            fun hit(pos: Offset): Pair<Int, Int>? {
                                val x = pos.x - leftPx
                                if (x < 0f) return null
                                val colW = size.width - leftPx
                                if (colW <= 0f) return null
                                val day = (x / (colW / shownDays.count())).toInt() + 1
                                val period = (pos.y / rowPx).toInt() + 1
                                if (period !in 1..manualRows) return null
                                return day.coerceIn(shownDays.first, shownDays.last) to snap(period)
                            }

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val at = hit(down.position) ?: return@awaitEachGesture
                                val current = latestDraft.value
                                val y = down.position.y
                                val draftHit = current.slots.indexOfFirst { s ->
                                    s.day == at.first && y >= (s.start - 1) * rowPx && y < s.end * rowPx
                                }
                                val mode = when {
                                    draftHit < 0 -> ArrangeDragMode.NEW
                                    linked -> ArrangeDragMode.MOVE
                                    y - (current.slots[draftHit].start - 1) * rowPx < rowPx * 0.35f -> ArrangeDragMode.TOP
                                    (current.slots[draftHit].end * rowPx) - y < rowPx * 0.35f -> ArrangeDragMode.BOTTOM
                                    else -> ArrangeDragMode.MOVE
                                }
                                current.onGesture(GridGesture.Down(at.first, at.second,
                                    draftHit.takeIf { it >= 0 }, mode))
                                drag(down.id) { change ->
                                    change.consume()
                                    hit(change.position)?.let {
                                        current.onGesture(GridGesture.Drag(it.first, it.second))
                                    }
                                }
                                current.onGesture(GridGesture.Up)
                            }
                        }
                )
            }
            // 拖动调课：被拖课程按“目标格”吸附预览（尺寸=格子、严格对齐），松手落下
            if (draft == null && dragCourse != null) {
                val density = LocalDensity.current
                val leftPx = with(density) { LeftColumnWidth.toPx() }
                val rowPx = with(density) { rowHeight.toPx() }
                val dayCount = shownDays.count()
                val duration = if (linked) 1 else dragCourse.endPeriod - dragCourse.startPeriod
                fun dropStart(period: Int) = snap(period).coerceAtMost(manualRows - duration)
                val divDp = 1.dp
                var finger by remember(dragCourse) { mutableStateOf<Offset?>(null) }
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(dragCourse, leftPx, rowPx, dayCount, manualRows) {
                            fun hit(pos: Offset): Pair<Int, Int>? {
                                val x = pos.x - leftPx
                                if (x < 0f) return null
                                val daysArea = size.width - leftPx
                                if (daysArea <= 0f) return null
                                // 每列之间有一条 1dp 竖线，列宽要扣掉这些线
                                val divPx = 1.dp.toPx()
                                val colPx = ((daysArea - divPx * dayCount) / dayCount).coerceAtLeast(1f)
                                val idx = ((x - divPx) / (divPx + colPx)).toInt().coerceIn(0, dayCount - 1)
                                val day = shownDays.first + idx
                                val period = (pos.y / rowPx).toInt() + 1
                                if (period !in 1..manualRows) return null
                                return day.coerceIn(shownDays.first, shownDays.last) to dropStart(period)
                            }
                            var last: Pair<Int, Int>? = null
                            var moved = false
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                finger = down.position
                                last = hit(down.position)
                                moved = false
                                drag(down.id) { change ->
                                    change.consume()
                                    moved = true
                                    finger = change.position
                                    last = hit(change.position)
                                }
                                if (moved) last?.let { onDragDrop(it.first, it.second) }
                                last = null
                                finger = null
                            }
                        },
                    contentAlignment = Alignment.TopStart,
                ) {
                    val f = finger
                    val hover = f?.let { pos ->
                        val x = pos.x - leftPx
                        if (x < 0f) null else {
                            val daysArea = with(density) { maxWidth.toPx() } - leftPx
                            if (daysArea <= 0f) null else {
                                val divPx = with(density) { 1.dp.toPx() }
                                val colPx = ((daysArea - divPx * dayCount) / dayCount).coerceAtLeast(1f)
                                val idx = ((x - divPx) / (divPx + colPx)).toInt().coerceIn(0, dayCount - 1)
                                val p = (pos.y / rowPx).toInt() + 1
                                if (p in 1..manualRows) shownDays.first + idx to dropStart(p) else null
                            }
                        }
                    }
                    if (hover != null) {
                        val hd = hover.first
                        val hp = hover.second
                        // 预览用真实课程卡：宽度=一列（扣掉竖线），高度=课程节数，偏移和正常卡片一致 → 与课表对齐
                        val colDp = (maxWidth - LeftColumnWidth - divDp * dayCount) / dayCount
                        val xDp = LeftColumnWidth + divDp + (divDp + colDp) * (hd - shownDays.first) + 1.dp
                        val yDp = rowHeight * (hp - 1) + 3.dp
                        CourseCard(
                            course = dragCourse, display = display,
                            cellHeight = rowHeight * (duration + 1) - 6.dp,
                            compact = manualRows == EXTENDED_PERIODS,
                            roomy = roomy,
                            narrow = narrow,
                            paletteMap = paletteMap,
                            modifier = Modifier
                                .offset(x = xDp, y = yDp)
                                .width(colDp - 2.dp)
                                .height(rowHeight * (duration + 1) - 6.dp)
                                .graphicsLayer { alpha = 0.9f },
                            onClick = {},
                            onLongClick = {},
                            placeholderNote = null,
                        )
                    }
                    Row(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(BrandGreen.copy(alpha = 0.92f))
                            .lifeTouch().clickable { onCancelDrag() }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("拖到目标格松手调课 · 点此取消", fontSize = 12.sp, color = Color.White)
                    }
                }
            }
        }
    }
}

/** 排课草稿卡：半透明底 + 虚线感描边，与真课程明显区分；撞课转红 */
@Composable
private fun GhostCard(
    title: String,
    place: String,
    day: Int,
    start: Int,
    end: Int,
    conflict: Boolean,
    active: Boolean,
    narrow: Boolean,
    modifier: Modifier = Modifier,
) {
    val base = if (conflict) com.schedule.rachelding.ui.theme.TintDanger else BrandGreen
    val ink = if (conflict) com.schedule.rachelding.ui.theme.cds.CdsRole.danger else com.schedule.rachelding.ui.theme.cds.CdsBrand.ink
    Column(
        modifier
            .fillMaxWidth()
            .alpha(if (active) 0.96f else 0.80f)
            // 与课程卡同圆角：10dp（CDS panel）。原来 6dp，比正常课程卡小一圈，
            // 在画布模式下新建的课会显得"不是一个系统的"。
            .clip(RoundedCornerShape(CdsRadius.courseCell))
            .background(base.copy(alpha = if (conflict) 0.92f else 0.14f))
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = ink.copy(alpha = if (active) 0.95f else 0.45f),
                shape = RoundedCornerShape(CdsRadius.courseCell),
            )
            .padding(horizontal = CdsSpace.hairline, vertical = CdsSpace.hairline),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (conflict) "⚠ 撞课" else title,
            fontSize = if (narrow) 9.sp else 10.5.sp,
            lineHeight = if (narrow) 11.sp else 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            "周${DAY_CHARS[(day - 1).coerceIn(0, 6)]} $start-${end}节",
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = ink.copy(alpha = 0.85f),
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        if (place.isNotBlank()) {
            Text(
                place,
                fontSize = 9.sp,
                lineHeight = 10.sp,
                color = ink.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(CdsRadius.sm))
                    .background(Color.White.copy(alpha = 0.55f))
                    .padding(horizontal = CdsSpace.hairline, vertical = CdsSpace.hairline),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 马卡龙课程卡：淡色底 + 同色系深色文字；名称顶部居中，教师/教室沉入底部浅色遮罩并居中 */
@Composable
internal fun CourseCard(
    course: CourseBlock,
    cellHeight: androidx.compose.ui.unit.Dp,
    narrow: Boolean,
    compact: Boolean,
    roomy: Boolean,
    paletteMap: Map<String, CoursePalette>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    /** 非空表示这是「已停课 / 已调走」的占位格：换成灰底、写说明 */
    placeholderNote: String? = null,
    display: GridDisplay = GridDisplay(),
    muted: Boolean = false,
    preview: Boolean = false,
) {
    val pal = paletteMap[course.name] ?: paletteFor(course.name)
    val isPh = placeholderNote != null || muted
    val teacherVisible = display.showTeacher && course.teacher.isNotBlank()
    val roomVisible = display.showRoom && course.place.isNotBlank()
    val available = cellHeight.value / LocalDensity.current.fontScale
    val hasDetails = !isPh && (teacherVisible || roomVisible)
    // A single short lesson cannot use the vertical rhythm of a two-period card.
    val short = hasDetails && available < 60f
    val title = CourseTitleFit.forCell(roomy, narrow, compact, short, LocalDensity.current.fontScale)
    val footer = courseFooter(available, teacherVisible, roomVisible)
    val titleSize = shiftedFit(title.preferred, title.minimum, display.title, false)
    val weight = FontWeight(500 + 100 * display.weight.coerceIn(-1, 1))
    // 卡片形状不依赖阴影；上下两块底色与按压反馈必须一起裁剪。
    val shape = RoundedCornerShape(CdsRadius.courseCell)
    Column(
        modifier.then(when {
            muted -> Modifier.graphicsLayer { alpha = .64f }
            preview -> Modifier
            else -> Modifier.lifeTouch()
        })
            .fillMaxWidth()
            .clip(shape)
            .background(if (isPh) CdsPalette.scheduleCourseCardBgGray else pal.container)
            .then(
                if (isPh) Modifier.border(0.5.dp, com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline, shape)
                else Modifier
            )
            // 占位课卡仍支持点击和长按。
            .then(if (muted || preview) Modifier else
                Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick))
    ) {
        // Measure the footer first. The title gets exactly the remaining height, including
        // the space that previously became a spacer after a hard two-line cutoff.
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                course.name,
                style = LocalTextStyle.current.copy(
                    lineBreak = LineBreak.Heading,
                    fontSize = titleSize.preferred.sp, lineHeight = (title.leading + display.title).sp, letterSpacing = 0.sp,
                    fontWeight = FontWeight(weight.weight + 100),
                    color = if (isPh) InkGray else pal.title,
                    textAlign = TextAlign.Center,
                ),
                autoSize = if (display.title == 0) title else titleSize,
                maxLines = if (short) 2 else if (roomy) 5 else 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (course.isOneOff && !isPh) 6.dp else 2.dp,
                        vertical = when { compact || short -> 0.dp; roomy -> 2.dp; else -> 1.dp }),
            )
            if (course.isOneOff && !isPh) {
                // 一次性调课 / 补课：单周课程，右上角标出来
                Text(
                    "调",
                    fontSize = if (narrow) 7.sp else 8.sp,
                    lineHeight = if (narrow) 8.sp else 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = pal.title,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = CdsSpace.hairline, top = CdsSpace.hairline)
                        .clip(RoundedCornerShape(CdsRadius.xs))
                        .background(pal.title.copy(alpha = 0.18f))
                        .padding(horizontal = CdsSpace.hairline),
                )
            }
        }
        // 占位格：底部写「已停课」/「已调至周四 第3-4节」，替代教师教室
        if (isPh) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(CdsPalette.scheduleCourseCardBgBlue)
                    .padding(horizontal = CdsSpace.hairline, vertical = CdsSpace.hairline),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (muted) "非本周" else placeholderNote.orEmpty(),
                    fontSize = if (narrow) 8.sp else 9.sp,
                    lineHeight = if (narrow) 10.sp else 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = InkMid,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
        // The room is the action detail. Keep the teacher secondary, without fading the room number.
        if (hasDetails) {
            val fit = CourseDetailFit.forCell(roomy, narrow, compact || short)
            val teacherFit = if (fit == CourseDetailFit.Regular) CourseDetailFit.Standard else fit
            val ink = courseDetailInk(pal.body, IsDark)
            val teacherSize = shiftedFit(teacherFit.preferred, teacherFit.minimum, display.teacher, true)
            val roomSize = shiftedFit(fit.preferred, fit.minimum, display.room, true)
            val detail = LocalTextStyle.current.copy(
                color = ink, fontSize = roomSize.preferred.sp, lineHeight = (fit.leading + display.room).sp,
                fontWeight = weight, letterSpacing = 0.sp, textAlign = TextAlign.Center,
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(CardWhite.copy(alpha = if (IsDark) .30f else .38f))
                    .padding(horizontal = if (narrow) 2.dp else 3.dp,
                        vertical = when { short || compact -> 1.dp; roomy -> 4.dp; else -> 3.dp }),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // At extreme heights keep the room visible; the full teacher remains in details.
                if (footer.showTeacher) {
                    BasicText(
                        course.teacher,
                        style = detail.copy(
                            color = teacherInk(pal.body),
                            fontSize = teacherSize.preferred.sp, lineHeight = (teacherFit.leading + display.teacher).sp,
                            fontWeight = weight,
                        ),
                        autoSize = if (display.teacher == 0) teacherFit else teacherSize,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (roomVisible) {
                    if (footer.showTeacher && !short && !compact) Spacer(Modifier.height(1.dp))
                    BasicText(
                        course.place, style = detail, autoSize = if (display.room == 0) fit else roomSize,
                        maxLines = footer.roomLines, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

internal data class CourseFooter(val showTeacher: Boolean, val roomLines: Int)

// Effective height (dp / fontScale). Reserve at least one line for each visible field.
// In a seven-day grid a location such as "机房 6507" can use a second line.
internal fun courseFooter(height: Float, teacher: Boolean, room: Boolean): CourseFooter {
    val showTeacher = teacher && (!room || height >= 43f)
    val roomLines = if (height >= 60f && (!showTeacher || height >= 72f)) 2 else 1
    return CourseFooter(showTeacher, roomLines)
}

internal enum class CourseTitleFit(val preferred: Float, val minimum: Float, val leading: Int) : TextAutoSize {
    Roomy(13f, 11f, 16),
    Standard(12f, 10.5f, 14),
    Compact(11f, 10f, 13),
    Narrow(10.5f, 9.5f, 12);

    companion object {
        fun forCell(roomy: Boolean, narrow: Boolean, compact: Boolean, short: Boolean, fontScale: Float) = when {
            narrow -> Narrow
            short || compact -> Compact
            roomy && fontScale <= 1.15f -> Roomy
            else -> Standard
        }
    }

    override fun TextAutoSizeLayoutScope.getFontSize(
        constraints: Constraints, text: AnnotatedString,
    ): TextUnit {
        // Retain the largest complete layout; never shrink a title just to avoid wrapping.
        var size = preferred
        while (size > minimum) {
            val layout = performLayout(constraints, text, size.sp)
            val last = layout.lineCount - 1
            if (last >= 0 && !layout.hasVisualOverflow && !layout.isLineEllipsized(last)) return size.sp
            size -= .5f
        }
        return minimum.sp
    }
}

internal fun teacherInk(body: Color): Color = body.copy(alpha = .90f)

internal fun courseDetailInk(body: Color, dark: Boolean): Color =
    (if (dark) Color.White.copy(alpha = .12f) else Color.Black.copy(alpha = .08f))
        .compositeOver(body)

/** Prefer one complete line (including room numbers), then wrap rather than shrink to tiny type. */
internal enum class CourseDetailFit(
    val preferred: Float, val minimum: Float, val leading: Int,
) : TextAutoSize {
    Regular(12f, 10f, 15),
    Standard(11f, 10f, 15),
    Narrow(10.5f, 9.5f, 14),
    Compact(10f, 9.5f, 12);

    companion object {
        fun forCell(roomy: Boolean, narrow: Boolean, compact: Boolean) = when {
            compact -> Compact
            narrow -> Narrow
            roomy -> Regular
            else -> Standard
        }
    }

    override fun TextAutoSizeLayoutScope.getFontSize(
        constraints: Constraints, text: AnnotatedString,
    ): TextUnit {
        // Measure the actual font: Chinese room labels and ASCII digits have different advances.
        var size = preferred
        var wrapped: TextUnit? = null
        while (size >= minimum) {
            val layout = performLayout(constraints, text, size.sp)
            val lines = layout.lineCount
            if (lines > 0 && !layout.hasVisualOverflow && !layout.isLineEllipsized(lines - 1)) {
                if (lines == 1) return size.sp
                if (wrapped == null) wrapped = size.sp
            }
            size -= .5f
        }
        return wrapped ?: minimum.sp
    }
}

// Preserve the existing fitting strategy for normal sizes. For a custom size
// try complete layouts before ellipsizing; never assume digits and CJK are equally wide.
internal fun shiftedFit(preferred: Float, minimum: Float, step: Int, oneLine: Boolean): AdjustedFit {
    val goal = (preferred + step.coerceIn(-1, 1)).coerceAtLeast(9.5f)
    return AdjustedFit(goal, minOf(minimum, goal), oneLine)
}

internal data class AdjustedFit(val preferred: Float, val floor: Float, val oneLine: Boolean) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        var size = preferred
        var wrapped: TextUnit? = null
        while (size >= floor) {
            val layout = performLayout(constraints, text, size.sp)
            if (layout.lineCount > 0 && !layout.hasVisualOverflow && !layout.isLineEllipsized(layout.lineCount - 1)) {
                if (!oneLine || layout.lineCount == 1) return size.sp
                if (wrapped == null) wrapped = size.sp
            }
            size -= .5f
        }
        return wrapped ?: floor.sp
    }
}
