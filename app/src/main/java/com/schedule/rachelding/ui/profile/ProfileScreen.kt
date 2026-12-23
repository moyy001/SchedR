package com.schedule.rachelding.ui.profile

import androidx.compose.foundation.background
import com.schedule.rachelding.ui.theme.cds.cdsTopHighlight
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel as composeViewModel
import com.schedule.rachelding.data.TermCalculator
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.navigation.PageStack

@Composable
fun ProfileScreen(
    viewModel: MainViewModel,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val infoModel: ProfileInfoViewModel = composeViewModel()
    val pageStateHolder = rememberSaveableStateHolder()
    var stack by rememberSaveable { mutableStateOf(listOf(ProfilePage.HOME.name)) }
    fun go(next: ProfilePage) { stack = pushProfilePage(stack, next) }
    fun back() { stack = popProfilePage(stack) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    /** 桌面图标当前样式（ViewModel 的独立 StateFlow，不在 state 里） */
    val currentIconStyle by viewModel.iconStyle.collectAsStateWithLifecycle()
    /** 减少动效开关的本地重组触发器 */
    var reduceMotionTick by remember { mutableIntStateOf(0) }
    val s = state.settings
    val name = s.nickname.ifBlank { "同学" }
    val term = state.term
    val start = viewModel.termStartOf(s, term)
    val today = TermCalculator.today()
    val week = TermCalculator.weekOf(start, today)
    val weekText = when {
        today.isBefore(start) -> "尚未开学 · 共 ${s.termWeeks} 周"
        week > s.termWeeks -> "学期已结束 · 共 ${s.termWeeks} 周"
        else -> "当前第 $week 周 · 共 ${s.termWeeks} 周"
    }

    SettingsTheme {
        PageStack(stack, ::back) { key ->
            val page = restoredPage(key)
            pageStateHolder.SaveableStateProvider(page.name) {
                SettingsPage(page.title, if (page == ProfilePage.HOME) null else ::back) {
                    when (page) {
                        ProfilePage.HOME -> {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(com.schedule.rachelding.ui.theme.cds.CdsRadius.xxl))
                                    .background(CardWhite).cdsTopHighlight()
                                    .border(
                                        0.5.dp,
                                        com.schedule.rachelding.ui.theme.cds.CdsBorder.hairline,
                                        RoundedCornerShape(com.schedule.rachelding.ui.theme.cds.CdsRadius.xxl),
                                    )
                                    .clickable { go(ProfilePage.ACCOUNT) }.padding(CdsSpace.lg),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(CdsSpace.md),
                            ) {
                                StudentAvatar(name)
                                Column(Modifier.weight(1f)) {
                                    Text(name, color = InkDark, fontSize = CdsType.titleLg, fontWeight = FontWeight.Bold)
                                    Text(weekText, color = InkGray, fontSize = CdsType.bodySm, modifier = Modifier.padding(top = CdsSpace.xs))
                                }
                                Icon(CdsIcons.AutoMirroredKeyboardArrowRight, null, tint = InkGray)
                            }
                            SettingsSection("课程与作息") {
                                SettingsItem("课程表设置", CdsIcons.CalendarMonth, "学期、上课时间、课程提醒", divider = true) { go(ProfilePage.SCHEDULE) }
                                SettingsItem("学校作息", CdsIcons.Schedule, if (s.campusMode) "查看应到时间、设置单日调整" else "${s.presetName} · 单日调整") {
                                    viewModel.openCalendar()
                                }
                            }
                            SettingsSection("校园服务") {
                                SettingsItem("快递账户", CdsIcons.LocalShipping, "管理快递登录") { viewModel.openExpress(2) }
                            }
                            SettingsSection("其他") {
                                SettingsItem("应用设置", CdsIcons.Settings, divider = true) { go(ProfilePage.APP) }
                                SettingsItem("使用引导", CdsIcons.AutoMirroredList, "学期、校园服务和外观", divider = true) {
                                    viewModel.setWelcomeComplete(false)
                                }
                                SettingsItem(
                                    "关于",
                                    CdsIcons.Info,
                                ) { go(ProfilePage.ABOUT) }
                            }
                        }
                        ProfilePage.ACCOUNT -> {
                            Column(Modifier.fillMaxWidth().padding(vertical = CdsSpace.sm), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                                StudentAvatar(name, large = true)
                                Text(name, fontSize = CdsType.display, fontWeight = FontWeight.Bold, color = InkDark)
                            }
                            SettingsSection("显示") {
                                SettingsItem(
                                    "昵称",
                                    CdsIcons.Badge,
                                    s.nickname.ifBlank { "未设置 · 默认显示同学" }, divider = true,
                                ) { editor = "nickname" }
                                SettingsItem(
                                    "天气位置",
                                    CdsIcons.LocationOn,
                                    if (s.weatherCity.isNotBlank()) s.weatherCity else "跟随设备定位",
                                ) { editor = "weather" }
                            }
                        }
                        ProfilePage.SCHEDULE -> {
                            SettingsSection {
                                SettingsItem("学期设置", CdsIcons.CalendarMonth, weekText, divider = true) { go(ProfilePage.TERM) }
                                SettingsItem(
                                    "节假日设置",
                                    CdsIcons.Event,
                                    subtitle = "法定节假日与调休标注",
                                    divider = true,
                                ) { go(ProfilePage.HOLIDAY) }
                                SettingsItem("上课时间", CdsIcons.Schedule, s.fixedPreset?.let { "${it.label} · ${it.note}" } ?: "作息方案、单双周、冬夏季和晚自习", divider = true) { go(ProfilePage.PERIODS) }
                                SettingsSwitchItem("显示周末", CdsIcons.DateRange, "在课程表中显示周六 / 周日", s.showWeekend, viewModel::setShowWeekend)
                            }
                            SettingsSection {
                                SettingsItem("管理已添加课程", CdsIcons.AutoMirroredList,
                                    "点课程名可编辑") { go(ProfilePage.COURSES) }
                            }
                            ClassReminderSettings(viewModel)
                        }
                        ProfilePage.TERM -> {
                            SettingsSection {
                                SettingsItem("当前学期", CdsIcons.CalendarMonth, term.label, divider = true) { editor = "term" }
                                SettingsItem("校准本周", CdsIcons.Edit, weekText, divider = true) { editor = "calibrate" }
                                SettingsItem("第一周周一", CdsIcons.Event, value = start.toString(), divider = true) { editor = "date" }
                                SettingsItem("学期周数", CdsIcons.DateRange, value = "${s.termWeeks} 周") { editor = "weeks" }
                            }
                            SettingsHint("校准本周会自动推算第一周周一。手动选择日期时，以所选日期所在周的周一为准。课程按学期分别保存。")
                        }
                        ProfilePage.HOLIDAY -> HolidaySettingsPage(s, viewModel)
                        ProfilePage.PERIODS -> SchoolTimeSettings(s, viewModel)
                        ProfilePage.COURSES -> CourseManagement(state, viewModel)
                        ProfilePage.BACKUP -> BackupPage()
                        ProfilePage.STORAGE -> StoragePage()
                        ProfilePage.APP -> {
                            SettingsSection {
                                SettingsItem("外观", CdsIcons.DarkMode, value = ThemeMode.of(s.themeMode).label + " · " +
                                    StyleMode.of(s.styleMode).label,
                                    divider = true) { editor = "theme" }
                                // 小组件外观：独立一行。它不受上面「外观」影响，
                                // 因为桌面卡片走 RemoteViews，只认自己的设置。
                                SettingsItem(
                                    "小组件外观",
                                    CdsIcons.Widgets,
                                    value = com.schedule.rachelding.widget.WidgetDarkMode
                                        .of(s.widgetDarkMode).label,
                                    divider = true,
                                ) { editor = "widget" }
                                SettingsItem("底栏排序与显示", CdsIcons.Tune,
                                    "调整顺序、隐藏不用的入口", divider = true) { editor = "bottombar" }
                                SettingsValue("桌面图标", currentIconStyle.label)
                                SettingsHint("点选即预览，返回桌面后生效")
                                IconStylePicker(
                                    current = currentIconStyle,
                                    onPick = { picked -> viewModel.setIconStyle(picked) },
                                    modifier = Modifier.padding(horizontal = CdsSpace.lg, vertical = CdsSpace.xs),
                                )
                                SettingsItem(
                                    "备份与恢复",
                                    CdsIcons.Archive,
                                    "导出或还原本地课表、设置和笔记",
                                    divider = true,
                                ) { go(ProfilePage.BACKUP) }
                                SettingsItem("存储空间管理", CdsIcons.Archive, "查看占用、清理缓存和旧版残留", divider = true) {
                                    go(ProfilePage.STORAGE)
                                }
                                SettingsItem("高级设置", CdsIcons.Settings) { go(ProfilePage.ADVANCED) }
                            }
                        }
                        ProfilePage.ADVANCED -> {
                            SettingsSection {
                                SettingsSwitchItem("预测性返回手势", CdsIcons.Swipe, "返回时随手势预览上一页，可取消返回", s.predictiveBack, viewModel::setPredictiveBack)
                                // reduce-motion 第 2 轨：应用内开关。
                                // 系统级由 Theme 读 ANIMATOR_DURATION_SCALE，两轨任一命中即降级。
                                SettingsSwitchItem(
                                    "减少动效",
                                    CdsIcons.Animation,
                                    "关闭过渡动画；系统已关闭动画时自动生效",
                                    // 读一次 tick，让开关变化能触发整页重组
                                    com.schedule.rachelding.ui.theme.cds.CdsReduceMotion.appLevelDisabled
                                        .also { reduceMotionTick },
                                    { on ->
                                        com.schedule.rachelding.ui.theme.cds.CdsReduceMotion.appLevelDisabled = on
                                        reduceMotionTick++
                                    },
                                )
                            }
                        }
                        ProfilePage.ABOUT -> AboutPage { go(ProfilePage.LICENSES) }
                        ProfilePage.LICENSES -> LicensesPage(infoModel)
                    }
                }
            }
        }
        ProfileEditors(editor, s, start, viewModel) { editor = null }
    }
}
