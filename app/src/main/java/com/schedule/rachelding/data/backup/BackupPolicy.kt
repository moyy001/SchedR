package com.schedule.rachelding.data.backup

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object BackupPolicy {
    // v2.1.101: same portable schema, different public package. The restore allowlist still applies.
    fun accepts(source: String, target: String, schema: Int): Boolean = source == target ||
        (target == "com.schedule.rachelding.campus.pro" &&
            source == "com.schedule.rachelding.campus.share" && schema == 1)

    const val KEEP = 3
    private val archiveName = Regex("""(?:auto|backup)-\d{8}-\d{6}(?:-\d+)?\.zip""")
    // Only campus data is portable. Never copy tokens, WebView state or account stores.
    private val portable = setOf(
        "datastore/campus.preferences_pb", "course_adjustments.json", "course_notes.json",
        "bottom_bar_config.json", "quick_apps.json", "sheet_tools.json", "study_agenda.json",
    )
    private val noteImage = Regex("""notes/note_[0-9a-fA-F-]{36}\.jpg""")

    fun skip(path: String): Boolean =
        path !in portable && path !in setOf("notes/", "datastore/") && !noteImage.matches(path)

    // 只清理由应用创建、已能读出清单的本地备份，排序与列表一致。
    fun prune(newestFirst: List<File>, justWritten: File? = null) {
        val valid = newestFirst.filter { archiveName.matches(it.name) }
        val ordered = if (justWritten != null && justWritten in valid)
            listOf(justWritten) + (valid - justWritten) else valid
        ordered.drop(KEEP).forEach { it.delete() }
    }

    // 写完并关闭 ZIP 后才在同一目录改名。写入异常不会覆盖旧包。
    fun publish(dir: File, auto: Boolean, now: Long, write: (File) -> Unit): File {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))
        val prefix = (if (auto) "auto-" else "backup-") + stamp
        val tmp = File.createTempFile("snapshot-", ".part", dir)
        try {
            write(tmp)
            var out = File(dir, "$prefix.zip")
            var suffix = 0
            while (out.exists()) {
                suffix++
                out = File(dir, "$prefix-$suffix.zip")
            }
            check(tmp.renameTo(out)) { "无法保存备份文件" }
            return out
        } finally {
            tmp.delete()
        }
    }
}
