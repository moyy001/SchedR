package com.schedule.rachelding.data.courseimport

import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/** Read only cached cell values in the first worksheet, or comma-delimited UTF-8. */
internal object ExcelRows {
    private const val MB = 1024 * 1024
    private const val MAX_ROWS = 5_000
    private const val MAX_COLS = 128
    private const val MAX_CELLS = 100_000
    private const val MAX_TEXT = 8_192
    private const val WORKBOOK = "xl/workbook.xml"
    private const val RELS = "xl/_rels/workbook.xml.rels"
    private const val STRINGS = "xl/sharedStrings.xml"

    private class Invalid(message: String) : IllegalArgumentException(message)
    private fun invalid(message: String): Nothing = throw Invalid(message)

    fun read(bytes: ByteArray): List<List<String>> {
        if (bytes.size > 8 * MB) invalid("课表文件不能超过 8 MB")
        if (bytes.isEmpty()) invalid("课表文件为空")
        if (bytes.size >= 2 && bytes[0] == 0xd0.toByte() && bytes[1] == 0xcf.toByte()) {
            invalid("不支持旧版或加密表格，请另存为未加密的 .xlsx 或 UTF-8 CSV")
        }
        return try {
            val zip = bytes.size >= 4 && bytes[0] == 80.toByte() && bytes[1] == 75.toByte() &&
                bytes[2] == 3.toByte() && bytes[3] == 4.toByte()
            val grid = Grid()
            if (zip) xlsx(bytes, grid) else csv(utf8(bytes), grid)
            if (grid.rows.all { row -> row.all { it.isBlank() } }) invalid("课表中没有数据")
            grid.rows
        } catch (e: Invalid) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("无法读取表格，请另存为未加密的 .xlsx 或 UTF-8 CSV 后重试", e)
        }
    }

    private fun utf8(bytes: ByteArray): String {
        val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
        if ('\u0000' in text) invalid("文件格式或编码不正确，请使用 .xlsx 或 UTF-8 CSV")
        return text
    }

    // Count padded cells and repeated references, not just physical XML nodes.
    private class Grid {
        val rows = mutableListOf<MutableList<String>>()
        private var cells = 0
        private var chars = 0

        fun row(index: Int = rows.size + 1) {
            if (index <= rows.size || index > MAX_ROWS) invalid("行号无效或超出 $MAX_ROWS 行限制")
            while (rows.size < index) rows.add(mutableListOf())
        }

        fun put(value: String, column: Int? = null) {
            val row = rows.last()
            val index = column ?: row.size
            if (index < row.size || index >= MAX_COLS) invalid("列号无效或超出 $MAX_COLS 列限制")
            cells += index - row.size + 1
            chars += value.length
            if (cells > MAX_CELLS || chars > 2 * MB) invalid("课表数据过多，请精简后重试")
            while (row.size < index) row.add("")
            row.add(value)
        }
    }

    private fun csv(text: String, grid: Grid) {
        var i = 0
        while (i < text.length) {
            grid.row()
            while (true) {
                val field = StringBuilder()
                if (text.getOrNull(i) == '"') {
                    i++
                    while (true) {
                        val c = text.getOrNull(i++) ?: invalid("CSV 引号未闭合")
                        if (c == '"') {
                            if (text.getOrNull(i) != '"') break
                            i++
                        }
                        field.append(c)
                        if (field.length > MAX_TEXT) invalid("CSV 单元格内容过长")
                    }
                } else {
                    while (i < text.length && text[i] !in ",\r\n") {
                        if (text[i] == '"') invalid("CSV 引号位置不正确")
                        field.append(text[i++])
                        if (field.length > MAX_TEXT) invalid("CSV 单元格内容过长")
                    }
                }
                grid.put(field.toString())
                if (i == text.length) return
                when (text[i++]) {
                    ',' -> continue
                    '\r' -> if (text.getOrNull(i) == '\n') i++
                    '\n' -> Unit
                    else -> invalid("CSV 引号后缺少逗号或换行")
                }
                break
            }
        }
    }

    private fun unpack(bytes: ByteArray): Map<String, ByteArray> {
        val parts = mutableMapOf<String, ByteArray>()
        val buffer = ByteArray(8192)
        var count = 0
        var total = 0
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val path = zip.nextEntry?.name ?: break
                if (++count > 512 || path.length > 512) invalid("表格压缩包过于复杂")
                val wanted = path == WORKBOOK || path == RELS || path == STRINGS ||
                    (path.startsWith("xl/worksheets/") && path.endsWith(".xml"))
                val part = if (wanted) ByteArrayOutputStream() else null
                // Even skipped media must be drained under the same expansion budget.
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > 16 * MB) invalid("表格解压后超过 16 MB")
                    if (part != null) {
                        if (part.size() + n > 6 * MB) invalid("表格 XML 文件超过 6 MB")
                        part.write(buffer, 0, n)
                    }
                }
                if (part != null && parts.put(path, part.toByteArray()) != null) {
                    invalid("表格包含重复文件")
                }
            }
        }
        return parts
    }

    private abstract class Xml : DefaultHandler() {
        private var depth = 0
        private var elements = 0

        fun parse(bytes: ByteArray) {
            // Feed exactly the checked characters to SAX; an encoding declaration
            // cannot reinterpret the input. Android SAX providers differ in flags.
            val text = utf8(bytes)
            if ("<!DOCTYPE" in text || "<!ENTITY" in text) invalid("表格不允许使用 DTD 或外部实体")
            val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
            factory.newSAXParser().parse(InputSource(StringReader(text)), this)
        }

        final override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
            invalid("表格不允许使用外部实体")

        final override fun startElement(uri: String?, name: String, qName: String?, attrs: Attributes) {
            if (++depth > 64 || ++elements > 350_000 || attrs.length > 128) invalid("表格 XML 过于复杂")
            start(name, attrs)
        }

        final override fun endElement(uri: String?, name: String, qName: String?) {
            end(name)
            depth--
        }

        abstract fun start(name: String, attrs: Attributes)
        open fun end(name: String) {}
    }

    private fun firstSheet(parts: Map<String, ByteArray>): String {
        val book = parts[WORKBOOK] ?: return "xl/worksheets/sheet1.xml"
        val relations = parts[RELS] ?: invalid("工作簿缺少工作表索引")
        val targets = mutableMapOf<String, String>()
        object : Xml() {
            override fun start(name: String, attrs: Attributes) {
                if (name != "Relationship" || attrs.getValue("Type")?.endsWith("/worksheet") != true ||
                    attrs.getValue("TargetMode") == "External") return
                val target = attrs.getValue("Target") ?: return
                val path = if (target.startsWith('/')) target.drop(1) else "xl/" + target.removePrefix("./")
                if (path.startsWith("xl/worksheets/")) targets[attrs.getValue("Id") ?: return] = path
            }
        }.parse(relations)
        var sheet: String? = null
        object : Xml() {
            override fun start(name: String, attrs: Attributes) {
                if (name != "sheet" || sheet != null) return
                for (i in 0 until attrs.length) {
                    if (attrs.getLocalName(i) == "id") sheet = targets[attrs.getValue(i)]
                }
            }
        }.parse(book)
        return sheet ?: invalid("工作簿中没有可读取的工作表")
    }

    private fun column(ref: String): Int {
        var col = 0
        var i = 0
        while (i < ref.length && ref[i] in 'A'..'Z') {
            col = col * 26 + (ref[i++] - 'A' + 1)
            if (col > MAX_COLS) invalid("表格超出 $MAX_COLS 列限制")
        }
        if (col == 0 || (ref.substring(i).toIntOrNull() ?: 0) !in 1..MAX_ROWS) invalid("单元格坐标无效")
        return col - 1
    }

    private fun xlsx(bytes: ByteArray, grid: Grid) {
        val parts = unpack(bytes)
        val sheet = parts[firstSheet(parts)] ?: invalid("无法找到首个工作表，请确认文件是 .xlsx 格式")
        val shared = mutableListOf<String>()
        parts[STRINGS]?.let { Cells(null, shared).parse(it) }
        Cells(grid, shared).parse(sheet)
    }

    /** Shared strings and inline strings both allow multiple rich-text runs. */
    private class Cells(val grid: Grid?, val shared: MutableList<String>) : Xml() {
        private var inRow = false
        private var inCell = false
        private var phonetic = false
        private var capture = false
        private var col: Int? = null
        private var type: String? = null
        private val value = StringBuilder()

        override fun start(name: String, attrs: Attributes) {
            when (name) {
                "row" -> if (grid != null) {
                    if (inRow) invalid("工作表行格式无效")
                    val index = attrs.getValue("r")
                    if (index == null) grid.row() else grid.row(index.toIntOrNull() ?: invalid("行号无效"))
                    inRow = true
                }
                "si", "c" -> {
                    if (inCell || (name == "si") != (grid == null) || (grid != null && !inRow)) {
                        invalid("工作表单元格格式无效")
                    }
                    inCell = true
                    value.setLength(0)
                    col = attrs.getValue("r")?.let { column(it) }
                    type = attrs.getValue("t")
                }
                "rPh" -> phonetic = true
                "t" -> capture = inCell && !phonetic && (grid == null || type == "inlineStr")
                "v" -> capture = inCell && grid != null && type != "inlineStr"
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (!capture) return
            if (value.length + length > MAX_TEXT) invalid("表格单元格内容过长")
            value.append(ch, start, length)
        }

        override fun end(name: String) {
            when (name) {
                "t", "v" -> capture = false
                "rPh" -> phonetic = false
                "row" -> inRow = false
                "si", "c" -> {
                    inCell = false
                    val raw = value.toString()
                    if (grid == null) {
                        if (shared.size >= MAX_CELLS) invalid("表格共享字符串过多")
                        shared.add(raw)
                    } else {
                        val text = if (type == "s" && raw.isNotEmpty()) {
                            shared.getOrNull(raw.trim().toIntOrNull() ?: -1) ?: invalid("表格共享字符串索引无效")
                        } else raw
                        grid.put(text, col)
                    }
                }
            }
        }
    }
}
