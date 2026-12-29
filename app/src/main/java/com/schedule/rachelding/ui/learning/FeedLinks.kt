package com.schedule.rachelding.ui.learning

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import android.util.AtomicFile
import com.schedule.rachelding.ui.agenda.StudyEntry
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.charset.CharacterCodingException
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun decodeLocalFeed(input: InputStream, platform: String): List<StudyEntry> {
    val out = ByteArrayOutputStream()
    val block = ByteArray(8192)
    while (true) {
        val n = input.read(block)
        if (n < 0) break
        if (n == 0) throw IOException("读取日历失败")
        require(out.size() + n <= 1024 * 1024) { "日历文件不能超过 1 MB。" }
        out.write(block, 0, n)
    }
    val text = try {
        out.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF").trim()
    } catch (_: CharacterCodingException) {
        throw IllegalArgumentException("请选择 UTF-8 编码的 .ics 日历文件。")
    }
    val stack = mutableListOf<String>()
    var started = false
    var hasComponent = false
    val invalid = "请选择完整的 .ics 日历文件。"
    require('\u0000' !in text) { invalid }
    for (line in text.lineSequence()) {
        if (line.isBlank()) continue
        if (line.first() == ' ' || line.first() == '\t') {
            require(stack.isNotEmpty()) { invalid }
            continue
        }
        val key = line.substringBefore(':').uppercase()
        val value = line.substringAfter(':', "").trim().uppercase()
        when (key) {
            "BEGIN" -> {
                require(value.isNotEmpty() && stack.size < 16) { invalid }
                if (stack.isEmpty()) {
                    require(!started && value == "VCALENDAR") { invalid }
                    started = true
                } else {
                    require(value != "VCALENDAR") { invalid }
                    if (stack.size == 1 && value != "VTIMEZONE") hasComponent = true
                    if (value == "VEVENT" || value == "VTODO") require(stack.size == 1) { invalid }
                }
                stack.add(value)
            }
            "END" -> {
                require(stack.isNotEmpty() && stack.last() == value) { invalid }
                stack.removeAt(stack.lastIndex)
            }
            else -> require(stack.isNotEmpty() && ':' in line && key.isNotBlank()) { invalid }
        }
    }
    require(started && stack.isEmpty()) { invalid }
    val rows = readFeed(text, platform)
    require(!hasComponent || rows.isNotEmpty()) {
        "日历中没有可导入的单次事件或待办，请检查标题、编号、时间与重复规则。"
    }
    return rows
}

internal fun Context.canKeepDocument(uri: Uri): Boolean =
    uri.scheme == "content" && !uri.authority.isNullOrBlank() && uri.isHierarchical &&
        uri.query == null && uri.fragment == null && uri.userInfo == null &&
        uri.toString().length <= 4096 && DocumentsContract.isDocumentUri(this, uri)

/** Private, non-backed-up index. Only a system-granted document reference is stored for each source. */
internal object FeedLinks {
    private const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION

    @Serializable
    private data class Link(val document: String, val ownsGrant: Boolean)

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "learning-feeds.json"))

    private fun load(context: Context): Map<String, Link> {
        val index = file(context)
        val bytes = try {
            index.readFully()
        } catch (e: FileNotFoundException) {
            if (index.baseFile.exists() || File(index.baseFile.path + ".bak").exists()) throw e
            return emptyMap()
        }
        return Json.decodeFromString<Map<String, Link>>(bytes.decodeToString())
    }

    private fun save(context: Context, entries: Map<String, Link>) {
        val index = file(context)
        val bytes = Json.encodeToString(entries).encodeToByteArray()
        val stream = index.startWrite()
        try {
            stream.write(bytes)
            index.finishWrite(stream)
        } catch (e: Throwable) {
            index.failWrite(stream)
            throw e
        }
        if (!index.readFully().contentEquals(bytes)) throw IOException("日历绑定未写入")
    }

    @Synchronized
    fun sources(context: Context): Set<String> = load(context).keys.toSet()

    /** null = not referenced, false = referenced but the grant predates these tools. */
    @Synchronized
    internal fun grant(context: Context, document: String): Boolean? =
        load(context).values.firstOrNull { it.document == document }?.ownsGrant

    private fun releaseUnused(context: Context, link: Link?, remaining: Map<String, Link>) {
        if (link?.ownsGrant != true || remaining.values.any { it.document == link.document } ||
            shelfGrant(context, link.document) != null) return
        val uri = Uri.parse(link.document)
        val resolver = context.contentResolver
        if (resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }) {
            resolver.releasePersistableUriPermission(uri, READ)
        }
    }

    @Synchronized
    fun remember(context: Context, platform: String, uri: Uri): Boolean {
        val source = platform.trim()
        require(source.isNotEmpty()) { "请选择学习平台。" }
        if (!context.canKeepDocument(uri)) return false
        val before = load(context)
        val resolver = context.contentResolver
        val retained = resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
        val key = uri.toString()
        val own = !retained || before.values.any { it.document == key && it.ownsGrant } ||
            shelfGrant(context, key) == true
        val next = before + (source to Link(key, own))
        if (!retained) {
            try {
                resolver.takePersistableUriPermission(uri, READ)
            } catch (_: SecurityException) {
                return false // one-off picker only; do not replace a previously working binding
            }
        }
        try {
            if (next != before) save(context, next)
        } catch (e: Exception) {
            if (!retained) resolver.releasePersistableUriPermission(uri, READ)
            throw e
        }
        releaseUnused(context, before[source], next)
        return true
    }

    @Synchronized
    fun forget(context: Context, platform: String) {
        val before = load(context)
        val previous = before[platform.trim()] ?: return
        val next = before - platform.trim()
        save(context, next)
        releaseUnused(context, previous, next)
    }

    fun read(context: Context, platform: String, uri: Uri? = null): List<StudyEntry> {
        val source = platform.trim()
        val doc = uri ?: synchronized(this) {
            val link = load(context)[source] ?: throw IllegalArgumentException("请先为该平台选择日历文件。")
            Uri.parse(link.document)
        }
        require(doc.scheme == "content" && !doc.authority.isNullOrBlank()) { "仅支持系统选择的文档。" }
        if (context.checkUriPermission(doc, Process.myPid(), Process.myUid(), READ) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("文档授权已失效")
        }
        val input = context.contentResolver.openInputStream(doc) ?: throw IOException("无法打开日历文件")
        return input.use { decodeLocalFeed(it, source) }
    }
}
