package com.schedule.rachelding.ui.learning

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LearningToolsTest {
    @Test fun wrongReviewAndEditShareOneIdentity() {
        val item = LearningItem("题干", "  Yes ", "课")
        val wrong = item.grade("No")
        assertTrue(wrong.wrong && wrong.reviewed)
        val right = wrong.grade(" yes ")
        assertFalse(right.wrong)
        assertTrue(right.reviewed)
        assertEquals(2, right.attempts)
        assertEquals(1, right.misses)
        assertEquals("No", right.lastMistake)
        assertTrue(right.mark(true).wrong)
        assertFalse(item.grade("yes").reviewed)
        val edited = LearningBank.save(listOf(right), right.copy(answer = " 新答案 ")).single()
        assertEquals("新答案", edited.answer)
        assertEquals(item.id, edited.id)
        assertEquals(right.misses, edited.misses)
        assertTrue(runCatching { LearningBank.save(listOf(right), LearningItem("题干 ", "其他", "课")) }.isFailure)
        val codec = Json { encodeDefaults = true }
        assertEquals(right, codec.decodeFromString<LearningItem>(codec.encodeToString(right)))
    }

    @Test fun csvPreviewDoesNotOverwriteExistingOrRepeatRows() {
        val old = LearningItem("原题", "原答案", "语文")
        val csv = "\uFEFF题目,答案,科目,解析\r\n原题,新答案,语文,\r\n\"A,B\",C,英语,说明\r\n\"A,B\",D,英语,\r\n原题,D,数学,\r\n"
        val result = LearningBank.preview(csv.byteInputStream(), listOf(old), true)
        assertEquals(2, result.skipped)
        assertEquals(listOf("A,B", "原题"), result.added.map { it.question })
        assertTrue(result.added.all { it.wrong && it.reviewed })
        assertEquals("C", result.added.first().answer)
        assertEquals("说明", result.added.first().explanation)
        assertEquals("原答案", old.answer)
        assertEquals(0, LearningBank.preview(csv.byteInputStream(), result.added + old, false).added.size)
    }

    @Test fun textHeaderLimitAndInvalidInput() {
        val txt = "科目\t题干\t答案\t解析\n" + (1..1000).joinToString("") { "数学\t题$it\t解$it\t略\n" }
        fun parse(text: String) = LearningBank.preview(text.byteInputStream(), emptyList(), false)
        val rows = parse(txt).added
        assertEquals(1000, rows.size)
        assertEquals("题1", rows.first().question)
        assertEquals("数学", rows.last().subject)
        assertFalse(rows.any { it.wrong })
        assertTrue(runCatching { parse(txt + "数学\t超限\t答案\n") }.isFailure)
        assertTrue(runCatching { parse("题,答案\n缺失,") }.isFailure)
        assertTrue(runCatching { parse("题,答案,,解析,多余") }.isFailure)
        assertTrue(runCatching { parse("x".repeat(2 * 1024 * 1024 + 1)) }.isFailure)
        assertTrue(runCatching { LearningBank.save(rows, LearningItem("超限", "A")) }.isFailure)
    }

    @Test fun workbookReadsFirstWorksheet() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use {
            it.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            it.write(("<worksheet><sheetData><row r=\"1\">" +
                "<c r=\"A1\" t=\"inlineStr\"><is><t>试题</t></is></c>" +
                "<c r=\"B1\"><v>42</v></c></row></sheetData></worksheet>").toByteArray())
            it.closeEntry()
        }
        val row = LearningBank.preview(out.toByteArray().inputStream(), emptyList(), false).added.single()
        assertEquals("试题", row.question)
        assertEquals("42", row.answer)
    }

    @Test fun chooseSharedMimeWithoutAssumingAllDocumentsAreIdentical() {
        assertEquals("application/pdf", LearningBank.shareType(listOf("application/pdf")))
        assertEquals("image/*", LearningBank.shareType(listOf("image/jpeg", "image/png")))
        assertEquals("*/*", LearningBank.shareType(listOf("image/jpeg", "text/plain")))
        assertEquals("*/*", LearningBank.shareType(listOf("unknown")))
    }
}
