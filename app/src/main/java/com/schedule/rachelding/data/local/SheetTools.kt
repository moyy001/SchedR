package com.schedule.rachelding.data.local

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 底栏上滑工具栏的条目。
 *
 * ★ 和「常用应用」是什么关系
 *
 *   工具栏可选 [QuickAppId.ALL]（含扫码），首页不提供扫码。其余共用图标、文案和动作，
 *   但「留哪几个、什么顺序」各存一份：
 *   在工具栏里加一个，首页宫格不会跟着变；在首页「编辑」里改，工具栏也不动。
 *
 *   所以这里是独立的文件（files/sheet_tools.json），不复用 QuickAppsStore。
 *
 * ★ 允许为空
 *
 *   用户明确不想要任何工具就该能清干净，所以不强制保留最小值。
 *   编辑入口在面板底部常驻（见 BottomSheetPanel），清空之后照样能加回来。
 */
@Serializable
data class SheetToolsConfig(
    val ids: List<String> = DEFAULT_IDS,
) {
    companion object {
        // The home default can change without modifying the user's pull-up tools.
        val DEFAULT_IDS = listOf(QuickAppId.TIMETABLE, QuickAppId.CALENDAR, QuickAppId.EXPRESS, QuickAppId.LAUNDRY)

        /** 上限和常用应用一样 8 个，超了截断 */
        const val MAX = 8

        /** 清洗：丢掉未知 id、去重、截断；空列表照样保留（不回落默认） */
        fun sanitize(ids: List<String>): List<String> {
            val seen = LinkedHashSet<String>()
            for (id in ids) {
                if (id in QuickAppId.ALL) seen += id
                if (seen.size >= MAX) break
            }
            return seen.toList()
        }
    }
}

/** 工具栏配置的本地存储（files/sheet_tools.json），与常用应用互相独立 */
class SheetToolsStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "sheet_tools.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Synchronized
    fun load(): SheetToolsConfig {
        if (!file.exists()) return SheetToolsConfig()
        return runCatching {
            SheetToolsConfig(
                SheetToolsConfig.sanitize(
                    json.decodeFromString<SheetToolsConfig>(file.readText()).ids,
                ),
            )
        }.getOrElse { SheetToolsConfig() }
    }

    @Synchronized
    fun save(ids: List<String>) {
        runCatching {
            val fixed = SheetToolsConfig(SheetToolsConfig.sanitize(ids))
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(fixed))
            if (!tmp.renameTo(file)) {
                file.writeText(json.encodeToString(fixed))
                tmp.delete()
            }
        }
    }
}
