package com.schedule.rachelding.data.courseimport

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.IOException
import java.nio.charset.CharacterCodingException

internal object WakeUpRows {
    private const val INVALID = "WakeUp 文件格式有误，请重新导出 .wakeup_schedule 文件。"
    private const val LIMIT = 1000

    fun read(bytes: ByteArray): List<ImportRow> = try {
        val lines = bytes.decodeToString(throwOnInvalidSequence = true)
            .removePrefix("\uFEFF").lineSequence().iterator()
        fun <T> line(expected: JsonToken, read: JsonReader.() -> T): T {
            require(lines.hasNext()) { INVALID }
            return JsonReader(lines.next().reader()).use { reader ->
                reader.strictness = Strictness.STRICT
                require(reader.peek() == expected) { INVALID }
                val result = reader.read()
                require(reader.peek() == JsonToken.END_DOCUMENT) { INVALID }
                result
            }
        }

        // The first three records describe the timetable, periods and term. Never apply
        // those settings, but validate each complete JSON value before accepting courses.
        line(JsonToken.BEGIN_OBJECT) { discard() }
        line(JsonToken.BEGIN_ARRAY) { discard() }
        line(JsonToken.BEGIN_OBJECT) { discard() }
        val courses = line(JsonToken.BEGIN_ARRAY) { records() }.groupBy { it.fields["id"] as? Int }
        val details = line(JsonToken.BEGIN_ARRAY) { records() }
        require(lines.asSequence().all { it.isBlank() }) { INVALID }

        details.mapIndexed { index, detail ->
            val number = index + 1
            try {
                val id = detail.int("id")
                val table = detail.tableId()
                val matches = courses[id].orEmpty().filter { base ->
                    val other = base.tableId()
                    table == null || other == null || table == other
                }
                require(matches.isNotEmpty()) { "未找到对应课程，请检查 id 和 tableId" }
                require(matches.size == 1) { "课程 id 重复，无法确定课程名" }
                val start = detail.int("startNode")
                val step = detail.int("step")
                val end = start.toLong() + step - 1
                require(start > 0 && step > 0 && end <= Int.MAX_VALUE) { "起始节次或连续节数无效" }
                ImportRow(
                    number, matches.single().text("courseName"), detail.text("room"),
                    detail.text("teacher"), detail.int("day"), start, end.toInt(),
                    detail.int("startWeek"), detail.int("endWeek"), detail.int("type"),
                )
            } catch (e: IllegalArgumentException) {
                ImportRow(number, "", "", "", 0, 0, 0, 0, 0, error = e.message ?: "排课数据有误")
            }
        }
    } catch (e: CharacterCodingException) {
        throw IllegalArgumentException("WakeUp 文件必须为 UTF-8 编码。", e)
    } catch (e: IOException) {
        throw IllegalArgumentException(INVALID, e)
    }

    private class Record(val fields: Map<String, Any?>) {
        fun int(name: String) = fields[name] as? Int
            ?: throw IllegalArgumentException("字段 $name 缺失或不是整数")

        fun tableId() = if ("tableId" in fields) int("tableId") else null

        fun text(name: String): String = when (val value = fields[name]) {
            null -> ""
            is String -> value.trim()
            else -> throw IllegalArgumentException("字段 $name 不是文本")
        }
    }

    private fun JsonReader.records(): List<Record> {
        beginArray()
        val rows = mutableListOf<Record>()
        while (hasNext()) {
            require(rows.size < LIMIT) { "一次最多解析 1000 条课程或排课，请拆分后重试。" }
            val fields = mutableMapOf<String, Any?>()
            if (peek() == JsonToken.BEGIN_OBJECT) {
                beginObject()
                while (hasNext()) {
                    val key = nextName()
                    require(fields.size < 128 && key !in fields) { INVALID }
                    // Never coerce a quoted number, fraction or overflow to an integer.
                    fields[key] = when (val token = peek()) {
                        JsonToken.NUMBER -> nextString().toIntOrNull() ?: token
                        JsonToken.STRING -> nextString()
                        JsonToken.NULL -> { nextNull(); null }
                        else -> { discard(); token }
                    }
                }
                endObject()
            } else {
                discard() // Keep the entry number for the preview's missing-id error.
            }
            rows += Record(fields)
        }
        endArray()
        return rows
    }

    // Limit nesting even in ignored metadata. Streaming avoids building large trees.
    private fun JsonReader.discard(depth: Int = 0) {
        require(depth <= 16) { "WakeUp 文件嵌套过深。" }
        when (peek()) {
            JsonToken.BEGIN_ARRAY -> {
                beginArray()
                while (hasNext()) discard(depth + 1)
                endArray()
            }
            JsonToken.BEGIN_OBJECT -> {
                beginObject()
                while (hasNext()) { nextName(); discard(depth + 1) }
                endObject()
            }
            else -> skipValue()
        }
    }
}
