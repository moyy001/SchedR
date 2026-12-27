package com.schedule.rachelding.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color

// ---------------- 动态主题状态（TimetableTheme 按 system dark 更新，全部组合期读取） ----------------
private var themeDark by mutableStateOf(false)

/** 当前是否深色模式 */
val IsDark: Boolean get() = themeDark

fun updateThemeDark(dark: Boolean) {
    themeDark = dark
}

// ══════════════════════════════════════════════════════════════════
// 与生活模块共用中性底色、纯色分组和高亮蓝。保留原语义别名，避免业务层依赖具体主题。
val SageBg: Color get() = if (themeDark) Color(0xFF141824) else Color(0xFFF2F2F7)
val CardWhite: Color get() = if (themeDark) Color(0xFF1D2435) else Color.White
val Hairline: Color get() = if (themeDark) Color(0x20FFFFFF) else Color(0x16000000)
val InkDark: Color get() = if (themeDark) Color(0xFFF6F7FC) else Color.Black
val InkMid: Color get() = if (themeDark) Color(0xFFBCC3D3) else Color(0xFF606069)
val InkGray: Color get() = if (themeDark) Color(0xFFA5ADC0) else Color(0xFF797981)
val BrandGreen: Color get() = if (themeDark) Color(0xFF429EFF) else Color(0xFF0087FE)
val BrandGreenSoft: Color get() = if (themeDark) Color(0xFF1C3858) else Color(0xFFE1F0FF)
val GlassSurfaceColor: Color get() = if (!ThemePreference.glassEnabled) CardWhite else if (themeDark) Color(0xF0323746) else Color(0xF5F8F8FC)
val GlassControlColor: Color get() = if (themeDark) Color(0xFF323746) else Color(0xFFE9E9EB)
val GlassElevatedColor: Color get() = if (ThemePreference.glassEnabled) CardWhite.copy(alpha = 0.96f) else CardWhite
val GlassSelectedColor: Color get() = if (themeDark) Color(0xFF232631) else Color(0xFFDFDFE2)
val GlassEdge: Color get() = Color.White.copy(alpha = if (themeDark) 0.13f else 0.92f)
val SheetColor: Color get() = CardWhite

// 底栏遮罩（亮：白 42%；暗：黑 30%，滚动联动由 GlassBarState 再加深）
val BarScrim: Color get() = if (themeDark) Color.Black.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.42f)
val BarCenterVeil: Color get() = if (themeDark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.14f)

/** 底栏顶缘高光条颜色（1~2dp，白 15%） */
val BarTopGlint: Color get() = if (themeDark) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.15f)

/** 玻璃高光描边（三段：顶亮 / 中弱 / 底亮） */
fun glassRim(): Brush = if (themeDark)
    Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.34f),
            Color.White.copy(alpha = 0.08f),
            Color.White.copy(alpha = 0.22f),
        )
    )
else
    Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.95f),
            Color.White.copy(alpha = 0.25f),
            Color.White.copy(alpha = 0.55f),
        )
    )

/**
 * 应用画布 = CDS Surface 0：明 #f9f9f7 / 暗 #0b0b0b。
 *
 * 原来明色用 #F7F7F9（偏冷灰）、暗色 #08080B（近纯黑），
 * CDS 的 #f9f9f7 带一点暖调（R>B），#0b0b0b 略抬底。
 * 这 1-2 点的暖度差就是「人文质感」与「冷科技」的分界。
 */
fun appBackground(): Brush = SolidColor(SageBg)

/** Shared icon surfaces use the same solid brand color as the SVG. */
fun brandGradient(): Brush = SolidColor(BrandGreen)

// ---------------- 课程色（Apple 系统色降饱和 50%，明暗通用） ----------------
data class CoursePalette(
    val container: Color,
    val title: Color,
    val body: Color,
    val dot: Color,
)

/**
 * 课程卡配色：明暗各一套。
 *
 * ── 深色模式为什么必须另做一套 ────────────────────────────────
 * 原来只有浅色一套：container 亮度 0.90（很淡的马卡龙色）。
 * 放在深色画布（#0b0b0b）上，这个亮度会刺眼 —— 实测反馈是「课程有点亮」。
 *
 * 深色的正解不是把浅色压暗，而是**反过来**：
 *   浅色：淡底（L .90）+ 深字（L .36）
 *   深色：暗底（L .22）+ 亮字（L .75）
 * 用高饱和度补偿低亮度，色相辨识度才保得住。
 *
 * 饱和度也做了区分：深色底用 0.42（比浅色的 0.68 低），
 * 因为深色下高饱和会「发光」。
 */
private fun macaronLight(h: Float) = CoursePalette(
    container = Color.hsl(h, StylePreference.pick(0.64f, 0.30f, 0.64f, 0.78f), StylePreference.pick(0.86f, 0.97f, 0.86f, 0.92f)),
    title = Color.hsl(h, StylePreference.pick(0.54f, 0.66f, 0.54f, 0.70f), StylePreference.pick(0.34f, 0.38f, 0.34f, 0.28f)),
    body = Color.hsl(h, StylePreference.pick(0.48f, 0.30f, 0.48f, 0.62f), StylePreference.pick(0.27f, 0.30f, 0.27f, 0.25f)),
    dot = Color.hsl(h, StylePreference.pick(0.54f, 0.72f, 0.54f, 0.70f), StylePreference.pick(0.34f, 0.45f, 0.34f, 0.28f)),
)

private fun macaronDark(h: Float) = CoursePalette(
    container = Color.hsl(h, StylePreference.pick(0.42f, 0.24f, 0.42f, 0.52f), StylePreference.pick(0.20f, 0.16f, 0.20f, 0.21f)),
    title = Color.hsl(h, StylePreference.pick(0.62f, 0.60f, 0.62f, 0.72f), StylePreference.pick(0.76f, 0.74f, 0.76f, 0.78f)),
    body = Color.hsl(h, StylePreference.pick(0.48f, 0.30f, 0.48f, 0.58f), StylePreference.pick(0.77f, 0.75f, 0.77f, 0.78f)),
    dot = Color.hsl(h, StylePreference.pick(0.62f, 0.66f, 0.62f, 0.72f), StylePreference.pick(0.70f, 0.68f, 0.70f, 0.72f)),
)

private fun macaron(h: Float) = if (themeDark) macaronDark(h) else macaronLight(h)

/**
 * 课程卡配色色相。
 *
 * ── 为什么不是均匀 12 等分 ────────────────────────────────────
 * 原来用 0/25/50/85/... 其中 0-60° 有 3 个暖色（红/橙/黄），
 * 12 门课时会有 1/4 的卡片偏黄，整体画面发暖。
 *
 * 改成冷色为主：暖色只留 30°（橙）一个，其余分布在青蓝紫绿区间。
 * 这样多门课时画面偏冷静，与深蓝 brand 同调。
 */
private val COURSE_HUES = listOf(205f, 265f, 150f, 320f, 180f, 95f, 240f, 340f, 290f, 120f, 30f, 215f)
    .sorted()

/**
 * 课程配色表。
 *
 * ★ 必须是 getter 而不是 val：
 *   原来用 val 会在首次读取时求值并缓存，之后切深浅色不会重算，
 *   深色模式会一直显示浅色的淡底 —— 这是「切深色课程还是很亮」的根因之一。
 */
private val resolvedCourseColors by androidx.compose.runtime.derivedStateOf {
    COURSE_HUES.map { macaron(it) }
}
val CoursePalettes: List<CoursePalette> get() = resolvedCourseColors

/**
 * 按学期课程表分配颜色：同一周内出现的两门不同课程绝不撞色（贪心选第一个不冲突色）。
 * 排序保证分配结果稳定，同名课跨页面/周次同色。
 */
fun paletteMapForCourses(courses: List<com.schedule.rachelding.data.model.CourseBlock>): Map<String, CoursePalette> {
    // 一次分配只计算一份调色板。主题变化后由外层重新读取，不会缓存旧主题的颜色。
    val colors = CoursePalettes
    val weeks = courses.groupBy { it.name }.mapValues { (_, rows) ->
        rows.flatMapTo(mutableSetOf()) { it.weeks }
    }
    val assigned = linkedMapOf<String, Int>()
    weeks.keys.sorted().forEachIndexed { i, name ->
        val busy = mutableSetOf<Int>()
        val current = weeks.getValue(name)
        assigned.forEach { (other, index) ->
            if (weeks.getValue(other).any { it in current }) busy += index
        }
        assigned[name] = colors.indices.firstOrNull { it !in busy } ?: (i % colors.size)
    }
    return assigned.mapValues { (_, index) -> colors[index] }
}

fun paletteAt(index: Int): CoursePalette {
    val colors = CoursePalettes
    return colors[Math.floorMod(index, colors.size)]
}

fun paletteMapFor(names: Collection<String>): Map<String, CoursePalette> {
    val colors = CoursePalettes
    return names.distinct().sorted().mapIndexed { i, n -> n to colors[i % colors.size] }.toMap()
}

fun paletteFor(name: String): CoursePalette = paletteAt(name.hashCode())



// ══════════════════════════════════════════════════════════════════
// 语义辅助色（深色模式适配用）
//
// 为什么需要：全项目有 100 处写死的浅色（#F6F6F9、#FDECEC 等），
// 这些在浅色模式下是「淡底」，在深色模式下会变成刺眼的白块。
//
// 这里给出按语义分组的双模替代，UI 侧替换硬编码即可。
// ══════════════════════════════════════════════════════════════════

/** 次级填充：列表项、输入框底、内嵌小卡片 */
val FillSubtle: Color get() = if (themeDark) Color(0xFF252D3F) else Color(0xFFF6F6F9)  // ux:ignore

/** 三级填充：比 FillSubtle 再浅一档，用于纯装饰的色块 */
val FillFaint: Color get() = if (themeDark) Color(0xFF191F2E) else Color(0xFFF2F2F7)  // ux:ignore

/** 填充凸起：在卡片内需要「更亮一点」的区域 */
val FillRaised: Color get() = if (themeDark) Color(0xFF2B3347) else Color(0xFFF4F4F8)  // ux:ignore

/** 危险淡底：错误提示条、撞课格 */
val TintDanger: Color get() = if (themeDark) Color(0xFF3A1E1E) else Color(0xFFFDECEC)  // ux:ignore

/** 危险淡底（更浅）：删除按钮的 hover 态 */
val TintDangerSoft: Color get() = if (themeDark) Color(0xFF301A1A) else Color(0xFFFFF1F0)  // ux:ignore

/** 成功淡底 */
val TintSuccess: Color get() = if (themeDark) Color(0xFF15301F) else Color(0xFFE4F7EF)  // ux:ignore

/** 警告淡底 */
val TintWarning: Color get() = if (themeDark) Color(0xFF3A2E14) else Color(0xFFFEF3E0)  // ux:ignore

/** 信息淡底 */
val TintInfo: Color get() = if (themeDark) Color(0xFF15263A) else Color(0xFFEBF8FF)  // ux:ignore

/** 品牌淡底 */
val TintBrand: Color get() = if (themeDark) Color(0xFF15263A) else Color(0xFFE1F0FF)  // ux:ignore

/** 中性淡底：卡片内的分隔块、图表背景 */
val TintNeutral: Color get() = if (themeDark) Color(0xFF272D3D) else Color(0xFFEFF0F3)  // ux:ignore
