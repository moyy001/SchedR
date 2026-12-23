package com.schedule.rachelding.ui.welcome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import com.schedule.rachelding.ui.theme.cds.cdsTopHighlight
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSegmented
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.glass.liquidPress
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedule.rachelding.R
import kotlinx.coroutines.delay
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.navigation.LocalPredictiveBack
import com.schedule.rachelding.ui.navigation.PageStack
import com.schedule.rachelding.ui.navigation.PageMotion
import com.schedule.rachelding.ui.profile.*
import com.schedule.rachelding.ui.theme.*

private enum class WelcomeStep(val label: String, val title: String, val subtitle: String) {
    INTRO("欢迎", "欢迎使用 SchedR", "课程、日程与提醒，一站搞定"),
    TERM("学期", "设置学期与作息", "选好作息，校准本周。课程可随时修改，不需要学校账户。"),
    SERVICES("服务", "连接校园服务", "快递账户按需登录，也可以稍后再设置。"),
    PREFERENCES("偏好", "按你的习惯看课表", "调整常用设置，之后也能在“我的”里修改。"),
    READY("完成", "设置好了", "你的校园日常，准备就绪。"),
}

/** 顶栏进度只数真正要配置的 4 步：欢迎页不显示头部，进度条也不含欢迎页。 */
private val SetupSteps = listOf(
    WelcomeStep.TERM,
    WelcomeStep.SERVICES,
    WelcomeStep.PREFERENCES,
    WelcomeStep.READY,
)

@Composable
fun WelcomeScreen(mainModel: MainViewModel) {
    val main by mainModel.state.collectAsStateWithLifecycle()
    val currentIcon by mainModel.iconStyle.collectAsStateWithLifecycle()

    var step by rememberSaveable { mutableIntStateOf(main.settings.welcomeStep.coerceIn(0, WelcomeStep.entries.lastIndex)) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    val holder = rememberSaveableStateHolder()
    val keyboard = LocalSoftwareKeyboardController.current

    fun go(next: Int) {
        keyboard?.hide()
        step = next.coerceIn(0, WelcomeStep.entries.lastIndex)
        mainModel.setWelcomeStep(step)
    }
    fun back() {
        keyboard?.hide()
        go(step - 1)
    }

    val pages = WelcomeStep.entries.take(step + 1).map { it.name }
    WelcomeTheme {
        CompositionLocalProvider(LocalPredictiveBack provides main.settings.predictiveBack) {
            val current = WelcomeStep.entries[step]
            WelcomeLayout(
                step = current,
                onBack = if (current == WelcomeStep.INTRO) null else ::back,
                backEnabled = true,
                onJumpStep = { target ->
                    // 只允许回跳已走过的配置步。
                    if (target < step) go(target)
                },
                nextLabel = when {
                    current == WelcomeStep.INTRO -> "开始设置"
                    current == WelcomeStep.READY -> "开始使用"
                    else -> "下一步"
                },
                nextEnabled = true,
                finishIcon = current == WelcomeStep.READY,
                saving = false,
                onNext = {
                    if (current == WelcomeStep.READY) mainModel.setWelcomeComplete(true)
                    else go(current.ordinal + 1)
                },
                // 跳过：只越过当前这一步、停在下一步，不再一步跳完整段引导。

                skip = if (current != WelcomeStep.READY)
                    ({ go(current.ordinal + 1) }) else null,
                error = null,
            ) {
                PageStack(pages, ::back, motion = PageMotion.WELCOME) { page ->
                    holder.SaveableStateProvider(page) {
                    val current = WelcomeStep.valueOf(page)
                    WelcomeBody(step = current, title = current.title, subtitle = current.subtitle) {
                        when (current) {
                                    WelcomeStep.INTRO -> WelcomeIntro()
                                    WelcomeStep.TERM -> {
                                        val s = main.settings
                                        val week = s.plan(java.time.LocalDate.now())
                                        SettingsSection("学期") {
                                            SettingsItem("当前学期", CdsIcons.CalendarMonth,
                                                value = s.term.label, divider = true) { editor = "term" }
                                            SettingsItem("校准本周", CdsIcons.Edit,
                                                value = if (week.inTerm) "第 ${week.week} 周" else "当前不在学期内",
                                                divider = true) { editor = "calibrate" }
                                            SettingsItem("第一周第一天", CdsIcons.Event,
                                                value = s.firstDay.toString(), divider = true) { editor = "date" }
                                            SettingsItem("学期周数", CdsIcons.CalendarMonth,
                                                value = "${s.termWeeks} 周") { editor = "weeks" }
                                        }
                                        SettingsSection("上课时间") {
                                            SettingsItem("作息方案", CdsIcons.Schedule,
                                                s.fixedPreset?.note ?: if (s.semester.extraPair) "6 节连堂 + 选排 7–8 节" else "6 节连堂 · 单双周、冬夏季",
                                                value = s.presetName) { editor = "periods" }
                                        }
                                        SettingsHint(if (s.campusMode) "本校作息可在「我的 → 课程表设置 → 上课时间」调整。"
                                            else "外校模板使用固定时间，随时可以切回本校作息。")
                                    }
                                    WelcomeStep.SERVICES -> {
                                        SettingsSection {

                                            SettingsItem("快递账户", CdsIcons.LocalShipping,
                                                "结束引导后直接打开快递账户管理", value = "去设置") {
                                                mainModel.openExpress(2)
                                                mainModel.setWelcomeComplete(true)
                                            }
                                        }
                                    }
                                    WelcomeStep.PREFERENCES -> {
                                        SettingsSection("外观") {
                                            Column(Modifier.fillMaxWidth().padding(CdsSpace.lg),
                                                verticalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
                                                Text("深浅模式", color = InkMid, fontSize = CdsType.bodySm)
                                                CdsSegmented(
                                                    items = listOf("跟随系统", "浅色", "深色"),
                                                    selectedIndex = ThemeMode.entries.indexOf(ThemeMode.of(main.settings.themeMode)),
                                                    onSelect = { i -> mainModel.setThemeMode(ThemeMode.entries[i]) },
                                                )
                                                Text("界面风格", color = InkMid, fontSize = CdsType.bodySm)
                                                CdsSegmented(
                                                    items = listOf("经典", "极简", "质感", "活泼"),
                                                    selectedIndex = StyleMode.entries.indexOf(StyleMode.of(main.settings.styleMode)),
                                                    onSelect = { i -> mainModel.setStyleMode(StyleMode.entries[i]) },
                                                )
                                                Text("桌面图标", color = InkMid, fontSize = CdsType.bodySm)
                                                com.schedule.rachelding.ui.profile.IconStylePicker(
                                                    current = currentIcon,
                                                    onPick = { mainModel.setIconStyle(it) },
                                                )
                                                Text("点选即预览，返回桌面后生效", color = InkGray, fontSize = CdsType.caption)
                                            }
                                        }
                                        SettingsSection {
                                            SettingsSwitchItem("显示周末", CdsIcons.DateRange,
                                                "显示周六、周日", main.settings.showWeekend,
                                                mainModel::setShowWeekend, divider = true, subtitleColor = InkMid)
                                        }
                                        SettingsHint("课程提醒默认关闭。如需课前倒计时和课中进度，请在「我的 → 课程表设置」中开启。")
                                    }
                                    WelcomeStep.READY -> {
                                        ReadyMark()
                                        SettingsSection("课表偏好") {
                                            SettingsValue("显示周末", if (main.settings.showWeekend) "开启" else "关闭", InkMid)
                                            SettingsValue("外观", ThemeMode.of(main.settings.themeMode).label + " · " +
                                                StyleMode.of(main.settings.styleMode).label, InkMid)
                                            SettingsValue("作息方案", main.settings.presetName, InkMid)
                                            SettingsValue("学期周数", "${main.settings.termWeeks} 周", InkMid)
                                        }
                                        SettingsHint("点课表里的课程可编辑，点「＋」可加课。快递账户可随时连接。")
                                    }
                                }
                        }
                    }
                }
            }
        }

        if (editor == "periods") {
            PeriodPresetDialog(main.settings, { editor = null }) {
                mainModel.setPeriodPreset(it)
                editor = null
            }
        }
        ProfileEditors(editor, main.settings, main.settings.firstDay, mainModel) { editor = null }
    }
}

@Composable
private fun WelcomeLayout(
    step: WelcomeStep, onBack: (() -> Unit)?, backEnabled: Boolean,
    onJumpStep: (Int) -> Unit,
    nextLabel: String, nextEnabled: Boolean, finishIcon: Boolean = false,
    saving: Boolean, onNext: () -> Unit,
    skip: (() -> Unit)?, error: String?, content: @Composable () -> Unit,
) {
    val showHeader = step != WelcomeStep.INTRO
    Column(Modifier.fillMaxSize().background(appBackground())
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        .navigationBarsPadding().imePadding()) {
        AnimatedVisibility(
            visible = showHeader,
            enter = fadeIn(tween(CdsMotion.durSnap)) + expandVertically(tween(CdsMotion.durSheet, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(CdsMotion.durFast)) + shrinkVertically(tween(CdsMotion.durFast, easing = FastOutSlowInEasing)),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = CdsSpace.lg).height(48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        if (onBack != null) {
                            Box(
                                Modifier.size(38.dp).clip(CircleShape)
                                    .liquidPress(enabled = backEnabled, pressedScale = .90f, onClick = onBack),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(CdsIcons.AutoMirroredArrowBack, "上一步",
                                    tint = InkDark.copy(alpha = if (backEnabled) 1f else .4f))
                            }
                        }
                    }
                    Text(
                    text = "初次设置",
                        color = InkMid, fontSize = CdsType.body, fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    val setupIdx = step.ordinal.coerceIn(1, SetupSteps.size)
                    Text(
                        text = "$setupIdx / ${SetupSteps.size}",
                        color = InkMid, fontSize = CdsType.bodySm, fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(CdsRadius.lg))
                            .background(if (IsDark) Color.White.copy(alpha = .08f) else Color.Black.copy(alpha = .05f))
                            .padding(horizontal = CdsSpace.sm, vertical = 4.dp),
                    )
                }
                WelcomeProgressBar(step = step, interactive = backEnabled, onJumpStep = onJumpStep)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) { content() }

        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = CdsSpace.sm, bottom = CdsSpace.lg)) {
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error, fontSize = CdsType.bodySm,
                modifier = Modifier.padding(bottom = CdsSpace.sm))

            val buttonBg by animateColorAsState(
                targetValue = if (nextEnabled) BrandGreen else BrandGreen.copy(alpha = .36f),
                animationSpec = tween(CdsMotion.durFast), label = "welcome-button-bg",
            )
            val buttonFg = Color.White.copy(alpha = if (nextEnabled) 1f else .72f)
            Box(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(CdsRadius.xxl)).background(buttonBg)
                    .liquidPress(enabled = nextEnabled, pressedScale = .975f, onClick = onNext),
                contentAlignment = Alignment.Center,
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                else {
                    AnimatedContent(
                            targetState = nextLabel to finishIcon,
                        transitionSpec = { fadeIn(tween(CdsMotion.durSnap)) togetherWith fadeOut(tween(CdsMotion.durFast)) },
                        label = "welcome-action-label",
                    ) { (label, isFinish) ->
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                            Text(label, fontSize = CdsType.title, fontWeight = FontWeight.SemiBold, color = buttonFg)
                            Icon(
                                if (isFinish) CdsIcons.Check else CdsIcons.AutoMirroredArrowForward,
                                null, tint = buttonFg, modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            Box(Modifier.fillMaxWidth().height(42.dp), contentAlignment = Alignment.Center) {
                if (skip != null) {
                    Text(
                        text = "暂时跳过，先看后续设置",
                        color = InkMid, fontSize = CdsType.bodySm, fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(CdsRadius.md))
                            .liquidPress(pressedScale = .96f, onClick = skip)
                            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                    )
                } else {
                    val hint = when {
                        step == WelcomeStep.INTRO -> "约 1 分钟完成 · 所有偏好随时可在「我的」修改"
                        step == WelcomeStep.SERVICES -> "全部可选，不登录也能使用手动课表"
                        step == WelcomeStep.PREFERENCES -> "深浅与界面风格即时生效，随时可再调整"
                        step == WelcomeStep.READY -> "之后可在「我的 → 使用引导」重新打开"
                        else -> null
                    }
                    if (hint != null) Text(hint, color = InkGray, fontSize = CdsType.bodySm, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun WelcomeProgressBar(step: WelcomeStep, interactive: Boolean, onJumpStep: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = CdsSpace.xl, vertical = CdsSpace.sm)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CdsSpace.sm),
            verticalAlignment = Alignment.CenterVertically) {
            SetupSteps.forEachIndexed { index, item ->
                val isActive = item == step
                val isCompleted = item.ordinal < step.ordinal
                val barColor by animateColorAsState(
                    targetValue = when {
                        isActive -> BrandGreen
                        isCompleted -> BrandGreen.copy(alpha = .42f)
                        else -> Hairline
                    },
                    animationSpec = tween(CdsMotion.durSheet), label = "stepBarColor",
                )
                Box(
                    Modifier.weight(1f).height(4.dp).clip(CircleShape).background(barColor)
                        .liquidPress(
                            enabled = interactive && index < step.ordinal,
                            pressedScale = .94f,
                            onClick = { onJumpStep(item.ordinal) },
                        ),
                )
            }
        }
    }
}

@Composable
private fun WelcomeBody(step: WelcomeStep, title: String, subtitle: String,
    content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val centered = step == WelcomeStep.INTRO
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
            .padding(horizontal = CdsSpace.xl, vertical = CdsSpace.xl),
            verticalArrangement = Arrangement.spacedBy(20.dp, if (centered) Alignment.CenterVertically else Alignment.Top)) {
            if (step != WelcomeStep.INTRO) Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
                    Text(title, color = InkDark, fontSize = 27.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
                    if (step == WelcomeStep.SERVICES) Text("可选", color = BrandGreen, fontSize = CdsType.bodySm,
                        modifier = Modifier.clip(RoundedCornerShape(CdsRadius.composer)).background(BrandGreenSoft).padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs))
                }
                Text(subtitle, color = InkMid, fontSize = CdsType.body, lineHeight = 22.sp)
            }
            content()
        }
    }
}

@Composable
private fun WelcomeIntro() {
    IntroReveal(0, scale = true) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // 图标背后的柔光晕：品牌蓝径向渐变，深色下更亮一点
            Box(
                Modifier.size(156.dp).clip(CircleShape).background(
                    Brush.radialGradient(
                        listOf(BrandGreen.copy(alpha = if (IsDark) .24f else .14f), Color.Transparent),
                    ),
                ),
            )
            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = "SchedR App 图标",
                modifier = Modifier.size(104.dp)
                    .shadow(16.dp, RoundedCornerShape(24.dp),
                        ambientColor = BrandGreen.copy(alpha = .26f), spotColor = BrandGreen.copy(alpha = .26f))
                    .clip(RoundedCornerShape(24.dp)),
            )
        }
    }
    IntroReveal(70) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
            Text(
                text = "校园课表与生活助手",
                color = BrandGreen, fontSize = CdsType.bodySm, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(CdsRadius.pill))
                    .background(BrandGreenSoft).padding(horizontal = CdsSpace.md, vertical = CdsSpace.xs),
            )
            Text(WelcomeStep.INTRO.title, color = InkDark, fontSize = 29.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Text(WelcomeStep.INTRO.subtitle, color = InkMid, fontSize = CdsType.body, lineHeight = 22.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
    }
    IntroReveal(150) {
        SettingsSection {
            WelcomeFeature("课表与日程", "手动排课、课前倒计时与桌面微件", CdsIcons.CalendarMonth, divider = true)
            WelcomeFeature("校园生活", "快递包裹、取件码与常用服务", CdsIcons.LocalShipping, divider = true)
            WelcomeFeature("个性外观", "深浅外观、四种界面风格与桌面微件随心配", CdsIcons.Palette)
        }
    }
}

@Composable
private fun WelcomeFeature(title: String, detail: String, icon: ImageVector, divider: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(horizontal = CdsSpace.lg, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CdsSpace.md)) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(CdsRadius.md)).background(BrandGreenSoft),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = BrandGreen, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = InkDark, fontSize = CdsType.title, fontWeight = FontWeight.SemiBold)
            Text(detail, color = InkMid, fontSize = CdsType.bodySm, lineHeight = 18.sp)
        }
    }
    if (divider) HorizontalDivider(Modifier.padding(start = 68.dp), thickness = .5.dp, color = Hairline)
}

@Composable
private fun IntroReveal(delayMillis: Long, scale: Boolean = false, content: @Composable () -> Unit) {
    var appeared by rememberSaveable { mutableStateOf(false) }
    val reveal = remember { Animatable(if (appeared) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!appeared) {
            appeared = true
            delay(delayMillis)
            reveal.animateTo(1f, tween(com.schedule.rachelding.ui.theme.cds.CdsMotion.durSheet, easing = FastOutSlowInEasing))
        }
    }
    Box(Modifier.fillMaxWidth().graphicsLayer {
        alpha = reveal.value
        translationY = (1f - reveal.value) * 16.dp.toPx()
        scaleX = if (scale) .96f + .04f * reveal.value else 1f
        scaleY = scaleX
    }) { content() }
}


@Composable
private fun ReadyMark() {
    Box(Modifier.fillMaxWidth().padding(vertical = CdsSpace.sm), contentAlignment = Alignment.Center) {
        Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.ic_app_logo), null, modifier = Modifier.size(64.dp))
            Icon(CdsIcons.CheckCircle, "设置完成", tint = BrandGreen,
                modifier = Modifier.align(Alignment.BottomEnd).size(24.dp).clip(CircleShape).background(CardWhite).cdsTopHighlight())
        }
    }
}
