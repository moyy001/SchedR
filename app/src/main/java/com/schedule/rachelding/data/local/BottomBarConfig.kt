package com.schedule.rachelding.data.local

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Keep display order independent from stable route IDs.
 * Only visibility and order are stored, never scan or account data.
 */
@Serializable
data class BottomBarConfig(
    /** 当前显示的 tab，按用户排定的顺序 */
    val visible: List<String> = DEFAULT_VISIBLE,
    /** 被隐藏的 tab，保留原始顺序，供候选区展示 */
    val hidden: List<String> = emptyList(),
    /** 旧存档可能没有 schema；缺省值必须仍然是 0。 */
    val schema: Int = 0,
) {
    companion object {
        const val CURRENT_SCHEMA = 2
        val DEFAULT_VISIBLE = listOf(
            TabId.SCHEDULE, TabId.COURSE, TabId.EXPRESS, TabId.LIFE, TabId.PROFILE,
        )

        /** 最少保留几个：只剩 1 个时底栏失去意义，也撑不满宽度 */
        const val MIN_VISIBLE = 2
    }

    /** v0: 首页前移。v1: 只加一次「生活」，不重置已隐藏的项和默认打开的页。 */
    fun migrated(): BottomBarConfig {
        if (schema >= CURRENT_SCHEMA) return this
        val next = visible.toMutableList()
        if (schema < 1) {
            val home = next.indexOf(TabId.SCHEDULE)
            val course = next.indexOf(TabId.COURSE)
            if (course >= 0 && home > course) {
                next.removeAt(home)
                next.add(course, TabId.SCHEDULE)
            }
        }
        if (TabId.LIFE !in next && TabId.LIFE !in hidden) {
            // 快递是浮层；若它排第一，不能让新页抢走原来的启动页。
            val firstPage = next.indexOfFirst { it in TabId.ALL && it != TabId.EXPRESS }
            val express = next.indexOf(TabId.EXPRESS)
            val profile = next.indexOf(TabId.PROFILE)
            val position = when {
                firstPage == -1 -> return copy(visible = DEFAULT_VISIBLE, schema = CURRENT_SCHEMA)
                express > firstPage -> express + 1
                profile > firstPage -> profile
                else -> next.size
            }
            next.add(position, TabId.LIFE)
        }
        return copy(visible = next, schema = CURRENT_SCHEMA)
    }

    /**
     * 修正非法配置。
     *
     * 处理三种情况：
     *   1. 出现未知 id（版本升级后旧配置里有已删除的 tab）→ 丢弃
     *   2. 有重复 id → 去重，保留第一次出现的位置
     *   3. visible 少于 [MIN_VISIBLE] → 从 hidden 或默认顺序补齐
     */
    fun sanitized(): BottomBarConfig {
        val seen = HashSet<String>()
        val vis = visible.filter { it in TabId.ALL && seen.add(it) }.toMutableList()
        val hid = hidden.filter { it in TabId.ALL && seen.add(it) }

        // 配置入口始终可达，避免同时隐藏首页和「我的」后无法恢复。
        if (TabId.PROFILE !in vis) vis += TabId.PROFILE
        if (vis.size < MIN_VISIBLE) {
            // 先从 hidden 补，再按默认顺序补
            for (id in (hid + DEFAULT_VISIBLE)) {
                if (vis.size >= MIN_VISIBLE) break
                if (id !in vis) vis += id
            }
        }
        val hidFinal = DEFAULT_VISIBLE.filter { it !in vis } + hid.filter { it !in vis }
        return BottomBarConfig(vis, hidFinal.distinct(), schema)
    }

    /** id 当前所在位置：visible 里返回下标，hidden 里返回 -1 */
    fun positionOf(id: String): Int = visible.indexOf(id)

    fun isVisible(id: String): Boolean = id in visible
}

/** 底栏 tab 的稳定标识。增删 tab 时同步改这里与主界面的图标映射。 */
object TabId {
    const val COURSE = "course"      // 课程（课表）
    const val SCHEDULE = "schedule"  // 日程
    const val EXPRESS = "express"        // 快递
    const val PROFILE = "profile"    // 我的

    const val LIFE = "life"          // 生活

    // 稳定路由：0 课程、1 首页、2 快递浮层、3 我的、4 生活。只在末尾扩充。
    val ALL = listOf(COURSE, SCHEDULE, EXPRESS, PROFILE, LIFE)

    /** 展示名，由主界面和底栏编辑器共用 */
    fun label(id: String): String = when (id) {
        COURSE -> "课程"
        // 「日程」原本是今日时间轴，内容已经不止课程：天气、常用应用、今日安排都在这里，
        // 改名首页更贴实际用途，也不再和「课程」两个字撞在一起。
        SCHEDULE -> "首页"
        EXPRESS -> "快递"
        PROFILE -> "我的"
        LIFE -> "生活"
        else -> id
    }
}

/** 底栏配置的本地存储 */
class BottomBarStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "bottom_bar_config.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Synchronized
    fun load(): BottomBarConfig {
        if (!file.exists()) return BottomBarConfig(schema = BottomBarConfig.CURRENT_SCHEMA).sanitized()
        val loaded = runCatching {
            json.decodeFromString<BottomBarConfig>(file.readText())
        }.getOrElse { BottomBarConfig(schema = BottomBarConfig.CURRENT_SCHEMA) }
        // 旧版配置只迁移一次。之后的拖放、隐藏和还原均由用户决定。
        val fixed = loaded.migrated().sanitized()
        if (fixed != loaded) save(fixed)
        return fixed
    }

    @Synchronized
    fun save(config: BottomBarConfig): BottomBarConfig {
        val fixed = config.copy(schema = maxOf(config.schema, BottomBarConfig.CURRENT_SCHEMA)).sanitized()
        runCatching {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(fixed))
            if (!tmp.renameTo(file)) {
                file.writeText(json.encodeToString(fixed))
                tmp.delete()
            }
        }
        return fixed
    }
}
