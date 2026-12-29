package com.schedule.rachelding.ui.profile

import com.schedule.rachelding.ui.common.lifeTouch

import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.LifeLook
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import com.schedule.rachelding.ui.life.LifeEntry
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
                            .clip(LifeLook.panel)
                            .background(CardWhite)
                            .lifeTouch().clickable { go(ProfilePage.ACCOUNT) }
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(CdsSpace.md),
                            ) {
                                StudentAvatar(name)
                                Column(Modifier.weight(1f)) {
                            Text(name, color = InkDark, fontSize = 18.sp, lineHeight = 24.sp,
                                fontWeight = FontWeight.SemiBold)
                            Text(weekText, color = InkGray, fontSize = 14.sp,
                                modifier = Modifier.padding(top = 4.dp))
                                }
                                Icon(CdsIcons.AutoMirroredKeyboardArrowRight, null, tint = InkGray)
                            }
                            SettingsSection("课程与作息") {
                                SettingsItem("课程表设置", CdsIcons.CalendarMonth, "学期、上课时间、课程提醒", divider = true) { go(ProfilePage.SCHEDULE) }
                                SettingsItem("学校作息", CdsIcons.Schedule, if (s.campusMode) "查看应到时间、设置单日调整" else "${s.presetName} · 单日调整") {
                                    viewModel.openCalendar()
                                }
                            }
                            val context = LocalContext.current
                            val hasLife = LifeEntry.installedInBuild()
                            SettingsSection("账号管理") {
                                SettingsItem("快递账号", CdsIcons.LocalShipping, "淘宝、京东、拼多多", divider = hasLife) {
                                    viewModel.openExpress(2)
                                }
                                if (hasLife) {
                                    SettingsItem("胖乖生活", CdsIcons.WaterDrop, "管理生活账号和订单") {
                                        if (!LifeEntry.open(context, account = true)) {
                                            android.widget.Toast.makeText(
                                                context, "暂时无法打开生活账号，请稍后重试", android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                }
                            }
                            AppearanceSection(s, viewModel)
                            SettingsSection {
                                SettingsItem("首页布局", CdsIcons.Tune, "调整模块顺序和显示", divider = true) { go(ProfilePage.LAYOUT) }
                                SettingsItem("通知与实时活动", CdsIcons.Notifications, "课程、快递与洗烘") { go(ProfilePage.ALERTS) }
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
                        ProfilePage.GRID -> GridPreferences(s, viewModel)
                        ProfilePage.LAYOUT -> HomePreferences(s.homeLayout, viewModel)
                        ProfilePage.ALERTS -> NotificationHub(s, viewModel)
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
                                SettingsItem("课表显示", CdsIcons.Tune, "字号、字重与非本周课程", divider = true) { go(ProfilePage.GRID) }
                                SettingsSwitchItem("显示周末", CdsIcons.DateRange, "在课程表中显示周六 / 周日", s.showWeekend, viewModel::setShowWeekend)
                            }
                            SettingsSection {
                                SettingsItem("管理已添加课程", CdsIcons.AutoMirroredList,
                                    if (s.campusMode && s.customCourses.isEmpty())
                                        "自行添加，或导入示例课程" else "点课程名可编辑") { go(ProfilePage.COURSES) }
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
                                // RemoteViews 有单独的桌面小组件偏好。
                                SettingsItem(
                                    "小组件外观",
                                    CdsIcons.Widgets,
                                    value = com.schedule.rachelding.widget.WidgetDarkMode
                                        .of(s.widgetDarkMode).label,
                                    divider = true,
                                ) { editor = "widget" }
                                SettingsItem("底栏排序与显示", CdsIcons.Tune,
                                    "调整顺序、隐藏不用的入口", divider = true) { editor = "bottombar" }
                                SettingsItem(
                                    "备份与恢复",
                                    CdsIcons.Archive,
                                    "导出或还原本地课表、设置和笔记",
                                    divider = true,
                                ) { go(ProfilePage.BACKUP) }
                                SettingsItem("存储空间管理", CdsIcons.Storage, "查看占用、清理缓存和旧版残留", divider = true) {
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
