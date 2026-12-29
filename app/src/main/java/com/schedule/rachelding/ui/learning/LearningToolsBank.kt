package com.schedule.rachelding.ui.learning

import com.schedule.rachelding.data.courseimport.ExcelRows
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
internal data class LearningItem(
    val question: String,
    val answer: String,
    val subject: String = "",
    val explanation: String = "",
    val wrong: Boolean = false,
    val reviewed: Boolean = false,
    val attempts: Int = 0,
    val misses: Int = 0,
    val lastMistake: String = "",
    val id: String = UUID.randomUUID().toString(),
) {
    val key get() = subject.trim() to question.trim()

    fun matches(response: String) = answer.trim().equals(response.trim(), ignoreCase = true)

    fun mark(needsReview: Boolean) = copy(wrong = needsReview, reviewed = true)

    fun grade(response: String, correct: Boolean = matches(response)) = copy(
        attempts = attempts + 1,
        misses = misses + if (correct) 0 else 1,
        wrong = !correct,
        reviewed = reviewed || wrong || !correct,
        lastMistake = if (correct) lastMistake else response.trim().take(500),
    )

    fun normalized(): LearningItem {
        val c = copy(question = question.trim(), answer = answer.trim(),
            subject = subject.trim(), explanation = explanation.trim())
        require(c.question.isNotEmpty() && c.answer.isNotEmpty()) { "题目和答案不能为空。" }
        require(c.question.length <= 1500 && c.answer.length <= 1000 &&
            c.subject.length <= 60 && c.explanation.length <= 1500) {
            "题目和解析各限 1500 字，答案限 1000 字，科目限 60 字。"
        }
        require(listOf(c.subject, c.question, c.answer, c.explanation).none { '\u0000' in it }) { "包含无效字符。" }
        return c
    }
}

internal object LearningBank {
    const val MAX_ROWS = 1000
    private const val MAX_BYTES = 2 * 1024 * 1024

    fun save(old: List<LearningItem>, item: LearningItem): List<LearningItem> {
        val c = item.normalized()
        require(old.none { it.id != c.id && it.key == c.key }) { "同一科目已有这道题，请编辑原题。" }
        if (old.any { it.id == c.id }) return old.map { if (it.id == c.id) c else it }
        require(old.size < MAX_ROWS) { "本地题库最多保存 1000 题。" }
        return listOf(c) + old
    }

    data class Preview(val added: List<LearningItem>, val skipped: Int)

    /** First sheet, or UTF-8 comma/tab separated text. No formulas or document links are run. */
    fun preview(input: InputStream, old: List<LearningItem>, wrong: Boolean): Preview {
        val out = ByteArrayOutputStream()
        val block = ByteArray(8192)
        while (true) {
            val n = input.read(block)
            if (n < 0) break
            require(n > 0 && out.size() + n <= MAX_BYTES) { "文件不可读或超过 2 MB。" }
            out.write(block, 0, n)
        }
        val data = out.toByteArray()
        require(data.isNotEmpty()) { "文件为空。" }
        val zip = data.size >= 4 && data[0] == 80.toByte() && data[1] == 75.toByte() &&
            data[2] == 3.toByte() && data[3] == 4.toByte()
        val rows = try {
            val text = if (!zip) data.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF") else ""
            if (text.lineSequence().firstOrNull { it.isNotBlank() }?.contains('\t') == true) {
                text.lineSequence().filterNot { it.isBlank() }.take(MAX_ROWS + 2).map { it.split('\t', limit = 5) }.toList()
            } else ExcelRows.read(data)
        } catch (_: Exception) {
            throw IllegalArgumentException("无法解析题库，请使用 XLSX、UTF-8 CSV 或制表符分隔的 TXT。")
        }
        require(rows.size <= MAX_ROWS + 1) { "最多导入 1000 题和一行表头。" }
        val seen = old.mapTo(mutableSetOf()) { it.key }
        val add = mutableListOf<LearningItem>()
        var skipped = 0
        var first = true
        var subjectFirst = false
        rows.forEachIndexed { index, cells ->
            if (cells.all { it.isBlank() }) return@forEachIndexed
            fun value(i: Int) = cells.getOrNull(i).orEmpty().trim()
            val line = index + 1
            require(cells.drop(4).all { it.isBlank() }) { "第 $line 行超过四列，请检查分隔符。" }
            if (first) {
                first = false
                subjectFirst = value(0) in listOf("科目", "课程") && value(1) in listOf("题目", "题干") && value(2) == "答案"
                if (subjectFirst || value(0) in listOf("题目", "题干") && value(1) == "答案") return@forEachIndexed
            }
            val item = try {
                LearningItem(value(if (subjectFirst) 1 else 0), value(if (subjectFirst) 2 else 1),
                    value(if (subjectFirst) 0 else 2), value(3), wrong = wrong, reviewed = wrong).normalized()
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("第 $line 行：${e.message}")
            }
            if (seen.add(item.key)) add += item else skipped++
        }
        require(add.isNotEmpty() || skipped > 0) { "文件里没有题目。" }
        require(add.size + old.size <= MAX_ROWS) { "本机已有 ${old.size} 题，导入后会超过 1000 题，未保存。" }
        return Preview(add, skipped)
    }

    fun shareType(types: List<String>): String {
        val distinct = types.map { it.substringBefore(';').trim().lowercase() }.distinct()
        if (distinct.isEmpty() || distinct.any { it.count { ch -> ch == '/' } != 1 || it.startsWith('/') || it.endsWith('/') }) return "*/*"
        if (distinct.size == 1) return distinct.first()
        val groups = distinct.map { it.substringBefore('/') }.distinct()
        return if (groups.size == 1) groups.first() + "/*" else "*/*"
    }
}
