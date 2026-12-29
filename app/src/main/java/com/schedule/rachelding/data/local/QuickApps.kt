package com.schedule.rachelding.data.local

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** Home, including its editor and legacy preferences, has its own list of choices. */
@Serializable
data class QuickAppsConfig(val ids: List<String> = DEFAULT_IDS) {
    companion object {
        const val MAX = 8
        // The WFUHUB learning platform cannot be embedded without its proprietary
        // native login/sync plugins. Do not expose a shortcut that only opens an
        // external app; keep old persisted ids migratable by retaining the symbol
        // below while excluding it from the available/default set.
        val DEFAULT_IDS = listOf(QuickAppId.TIMETABLE, QuickAppId.CALENDAR, QuickAppId.EXPRESS)
        val AVAILABLE_IDS = QuickAppId.ALL.filterNot { it == QuickAppId.SCAN }
        fun sanitize(ids: List<String>): List<String> =
            ids.distinct().filter { it in AVAILABLE_IDS }.take(MAX).ifEmpty { DEFAULT_IDS }
    }
}

object QuickAppId {
    const val TIMETABLE = "timetable"
    const val CALENDAR = "campus_calendar"
    const val EXPRESS = "express"
    const val LEARNING = "learning"
    const val LAUNDRY = "laundry"
    const val IDENTITY = "identity"
    const val PROFILE = "profile"
    // 供生活页及上滑工具使用，不作为首页常用应用。
    const val SCAN = "scan"
    private val labels = linkedMapOf(
        TIMETABLE to "课程表", CALENDAR to "学校作息", EXPRESS to "快递", LAUNDRY to "洗烘状态",
        IDENTITY to "身份码", PROFILE to "我的", SCAN to "扫一扫",
    )
    val ALL = labels.keys.toList()
    fun label(id: String) = labels[id].orEmpty()
}

class QuickAppsStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "quick_apps.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Synchronized
    fun load(): QuickAppsConfig {
        if (!file.exists()) return QuickAppsConfig()
        return runCatching {
            QuickAppsConfig(QuickAppsConfig.sanitize(json.decodeFromString<QuickAppsConfig>(file.readText()).ids))
        }.getOrElse { QuickAppsConfig() }
    }

    @Synchronized
    fun save(ids: List<String>) {
        runCatching {
            val fixed = QuickAppsConfig(QuickAppsConfig.sanitize(ids))
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(fixed))
            if (!tmp.renameTo(file)) {
                file.writeText(json.encodeToString(fixed))
                tmp.delete()
            }
        }
    }
}
