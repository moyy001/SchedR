package com.schedule.rachelding.ui.learning

import android.util.AtomicFile
import androidx.compose.runtime.saveable.rememberSaveable
import java.io.File
import java.io.FileNotFoundException
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.ui.profile.SettingsHint
import com.schedule.rachelding.ui.theme.*
import com.schedule.rachelding.ui.theme.cds.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Require explicit read grants returned by the system picker. */
internal fun Context.requireStudyDocument(uri: Uri) {
    require(uri.scheme == "content" && !uri.authority.isNullOrBlank() &&
        checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
        PackageManager.PERMISSION_GRANTED) { "文件读取授权已失效，请重新选择。" }
}

private data class StudyDocument(val uri: Uri, val name: String, val type: String, val size: Long?)

private fun Context.describeDocument(uri: Uri): StudyDocument {
    requireStudyDocument(uri)
    val type = contentResolver.getType(uri) ?: "*/*"
    val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    return contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val title = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val bytes = cursor.getColumnIndex(OpenableColumns.SIZE)
        val name = if (title < 0) null else cursor.getString(title)
        val size = if (bytes < 0 || cursor.isNull(bytes)) null else cursor.getLong(bytes).takeIf { it >= 0 }
        StudyDocument(uri, name?.take(180)?.takeIf { it.isNotBlank() } ?: "未命名文件", type, size)
    } ?: throw IllegalArgumentException("文件已移除或不可用，请重新选择。")
}

private fun Context.shareDocuments(files: List<StudyDocument>) {
    require(files.isNotEmpty())
    files.forEach { requireStudyDocument(it.uri) }
    val multiple = files.size > 1
    val grant = Intent.FLAG_GRANT_READ_URI_PERMISSION
    val send = Intent(if (multiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).apply {
        type = LearningBank.shareType(files.map { it.type })
        if (multiple) putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files.map { it.uri }))
        else putExtra(Intent.EXTRA_STREAM, files.first().uri)
        clipData = ClipData.newRawUri("期末资料", files.first().uri).apply {
            files.drop(1).forEach { addItem(ClipData.Item(it.uri)) }
        }
        addFlags(grant)
    }
    startActivity(Intent.createChooser(send, "分享期末资料").addFlags(grant))
}

@Composable
internal fun LearningDocuments() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf(emptyList<StudyDocument>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = true
        error = null
        scope.launch {
            try {
                val added = uris.distinct().filterNot { uri -> files.any { it.uri == uri } }
                require(files.size + added.size <= 30) { "一次最多分享 30 份文件，原列表已保留。" }
                val documents = withContext(Dispatchers.IO) { added.map { context.describeDocument(it) } }
                files = files + documents
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = if (e is IllegalArgumentException) e.message else "无法读取资料，请确认文件可用。"
            } finally {
                busy = false
            }
        }
    }
    fun open() {
        try {
            pick.launch(arrayOf("*/*"))
        } catch (_: Exception) {
            error = "无法打开系统文件选择器。"
        }
    }
    var launched by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!launched) {
            launched = true
            open()
        }
    }
    CdsCard(Modifier.fillMaxWidth()) {
        Text("已选 ${files.size} 份资料", color = InkDark, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("可多选文档、图片或压缩包。仅向你选择的应用授予临时读取权限，不把文件存入 SchedR。",
            color = InkMid, fontSize = 14.sp, lineHeight = 21.sp)
        Spacer(Modifier.height(14.dp))
        CdsButton(if (files.isEmpty()) "选择文件" else "继续添加", {
            open()
        }, Modifier.fillMaxWidth(), loading = busy, icon = CdsIcons.FileOpen,
            variant = if (files.isEmpty()) CdsButtonVariant.Primary else CdsButtonVariant.Secondary)
        if (files.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            CdsButton("分享所选资料", {
                try {
                    error = null
                    context.shareDocuments(files)
                } catch (_: Exception) {
                    error = "无法分享，请重新选择文件并确认设备上有可接收资料的应用。"
                }
            }, Modifier.fillMaxWidth(), enabled = !busy, icon = CdsIcons.Share)
        }
    }
    error?.let { SettingsHint(it, error = true) }
    if (files.isNotEmpty()) {
        CdsCard(Modifier.fillMaxWidth()) {
            files.forEach { item ->
                Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, color = InkDark, fontSize = 15.sp)
                        Text(item.size?.let { Formatter.formatFileSize(context, it) } ?: "大小未知",
                            color = InkGray, fontSize = 13.sp)
                    }
                    LifeTextButton(onClick = { files = files - item; error = null }, enabled = !busy) { Text("移除") }
                }
            }
        }
    }
}

private const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION

/** The private index stores SAF references, not file contents. Never revoke a pre-existing grant. */
@Serializable
private data class ShelfRef(val document: String, val ownsGrant: Boolean)

private data class ShelfItem(val ref: ShelfRef, val file: StudyDocument?)

internal fun shelfGrant(context: Context, document: String): Boolean? = StudyShelf(context).grant(document)

private class StudyShelf(context: Context) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val index = AtomicFile(File(app.noBackupFilesDir, "finals-documents.json"))

    private fun read(): List<ShelfRef> {
        val bytes = try {
            index.readFully()
        } catch (e: FileNotFoundException) {
            if (index.baseFile.exists() || File(index.baseFile.path + ".bak").exists()) throw e
            return emptyList()
        }
        return Json.decodeFromString<List<ShelfRef>>(bytes.decodeToString())
    }

    fun grant(document: String): Boolean? = read().firstOrNull { it.document == document }?.ownsGrant

    private fun write(refs: List<ShelfRef>) {
        val data = Json.encodeToString(refs).encodeToByteArray()
        val stream = index.startWrite()
        try {
            stream.write(data)
            index.finishWrite(stream)
        } catch (e: Throwable) {
            index.failWrite(stream)
            throw e
        }
        check(index.readFully().contentEquals(data))
    }

    private fun release(uri: Uri) {
        try {
            resolver.releasePersistableUriPermission(uri, READ)
        } catch (_: SecurityException) {
            // The provider or the user may already have revoked this permission.
        }
    }

    suspend fun update(add: List<Uri> = emptyList(), remove: ShelfRef? = null): List<ShelfItem> =
        withContext(Dispatchers.IO) {
            synchronized(FeedLinks) {
                val old = read()
                val refs = old.filterNot { it == remove }.associateByTo(linkedMapOf()) { it.document }
                val additions = add.distinct()
                require((refs.keys + additions.map { it.toString() }).size <= 30) { "最多收藏 30 份资料。" }
                val retained = resolver.persistedUriPermissions.filter { it.isReadPermission }.mapTo(hashSetOf()) { it.uri }
                val acquired = mutableListOf<Uri>()
                val loaded = mutableMapOf<Uri, StudyDocument>()
                try {
                    for (uri in additions) {
                        app.requireStudyDocument(uri)
                        require(app.canKeepDocument(uri)) {
                            "此文件来源不支持收藏，请改用「资料分享」。"
                        }
                        loaded[uri] = app.describeDocument(uri)
                        if (uri !in retained) {
                            resolver.takePersistableUriPermission(uri, READ)
                            acquired += uri
                        }
                        val key = uri.toString()
                        refs[key] = ShelfRef(key, uri !in retained || refs[key]?.ownsGrant == true ||
                            FeedLinks.grant(app, key) == true)
                    }
                    if (refs.values.toList() != old) write(refs.values.toList())
                } catch (e: Exception) {
                    acquired.forEach(::release)
                    throw e
                }
                if (remove != null && remove.ownsGrant && remove in old && FeedLinks.grant(app, remove.document) == null) {
                    release(Uri.parse(remove.document))
                }
                refs.values.map { ref ->
                    val uri = Uri.parse(ref.document)
                    val file = loaded[uri] ?: if (uri in retained) {
                        try { app.describeDocument(uri) } catch (_: Exception) { null }
                    } else null
                    ShelfItem(ref, file)
                }
            }
        }
}

@Composable
internal fun StudyMaterials() {
    val context = LocalContext.current
    val shelf = remember { StudyShelf(context) }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<ShelfItem>?>(null) }
    var selected by remember { mutableStateOf(emptySet<ShelfRef>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun update(add: List<Uri> = emptyList(), remove: ShelfRef? = null) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val rows = shelf.update(add, remove)
                items = rows
                selected = selected.intersect(rows.filter { it.file != null }.map { it.ref }.toSet())
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                error = "该来源未提供长期读取权限，请重新选择或改用「资料分享」。"
            } catch (e: IllegalArgumentException) {
                error = e.message ?: "文件不可用，请重新选择。"
            } catch (_: Exception) {
                error = "无法读取或保存资料索引，请检查文件和存储空间。"
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(shelf) { update() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) update(add = uris)
    }
    CdsCard(Modifier.fillMaxWidth()) {
        Text("已收藏 ${items.orEmpty().size} 份资料", color = InkDark, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("收藏会保留所选文档的读取权限，方便下次打开。不复制原文件，移除收藏也不会删除原文件。",
            color = InkMid, fontSize = 14.sp, lineHeight = 21.sp)
        Spacer(Modifier.height(12.dp))
        CdsButton("收藏资料", {
            try {
                picker.launch(arrayOf("*/*"))
            } catch (_: Exception) {
                error = "无法打开系统文件选择器。"
            }
        }, Modifier.fillMaxWidth(), enabled = items != null && !busy, loading = busy, icon = CdsIcons.FileOpen)
        if (selected.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            CdsButton("分享已选 · ${selected.size} 份", {
                try {
                    error = null
                    context.shareDocuments(items.orEmpty().filter { it.ref in selected }.mapNotNull { it.file })
                } catch (_: Exception) {
                    error = "分享失败，请刷新资料或检查接收应用。"
                }
            }, Modifier.fillMaxWidth(), enabled = !busy, icon = CdsIcons.Share, variant = CdsButtonVariant.Secondary)
        }
        LifeTextButton(onClick = { update() }, enabled = !busy) { Text("刷新文件状态") }
    }
    error?.let { SettingsHint(it, error = true) }
    items.orEmpty().forEachIndexed { n, item ->
        val file = item.file
        val ref = item.ref
        CdsCard(Modifier.fillMaxWidth()) {
            Text(file?.name ?: "第 ${n + 1} 份资料不可用", color = InkDark, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(if (file == null) "原文件移动或授权失效，可重新收藏。"
                else file.size?.let { Formatter.formatFileSize(context, it) } ?: file.type, color = InkMid, fontSize = 13.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (file != null) {
                    LifeTextButton(onClick = {
                        try {
                            error = null
                            context.requireStudyDocument(file.uri)
                            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(file.uri, file.type).addFlags(READ))
                        } catch (_: Exception) {
                            error = "无法打开文件，请检查文件权限和查看应用。"
                        }
                    }, enabled = !busy) { Text("打开") }
                    LifeTextButton(onClick = {
                        selected = if (ref in selected) selected - ref else selected + ref
                    }, enabled = !busy) { Text(if (ref in selected) "✓ 已选" else "选择") }
                }
                LifeTextButton(onClick = { update(remove = ref) }, enabled = !busy) { Text("移除") }
            }
        }
    }
}
