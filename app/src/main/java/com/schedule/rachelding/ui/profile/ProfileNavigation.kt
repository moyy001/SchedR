package com.schedule.rachelding.ui.profile

internal enum class ProfilePage(val title: String) {
    GRID("课表显示"), LAYOUT("首页布局"), ALERTS("通知与实时活动"),
    HOME("我的"), ACCOUNT("个人信息"),
    SCHEDULE("课程表设置"), TERM("学期设置"), HOLIDAY("节假日设置"), PERIODS("上课时间"), COURSES("管理已添加课程"),
    APP("应用设置"), ADVANCED("高级设置"), ABOUT("关于"), LICENSES("开源许可"),
    BACKUP("备份与恢复"), STORAGE("存储空间管理")
}

internal fun pushProfilePage(stack: List<String>, page: ProfilePage): List<String> =
    if (stack.lastOrNull() == page.name) stack else stack + page.name
internal fun popProfilePage(stack: List<String>): List<String> = if (stack.size > 1) stack.dropLast(1) else listOf(ProfilePage.HOME.name)

// Restoring an obsolete account subpage after an upgrade must not crash navigation.
internal fun restoredPage(key: String): ProfilePage =
    ProfilePage.entries.firstOrNull { it.name == key } ?: ProfilePage.HOME
