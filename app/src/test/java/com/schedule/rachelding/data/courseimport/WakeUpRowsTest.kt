package com.schedule.rachelding.data.courseimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeUpRowsTest {
    private val base = """{"id":0,"tableId":7,"courseName":" 数学分析 "}"""
    private val item = """{"id":0,"tableId":7,"day":6,"startNode":3,"step":2,"startWeek":1,"endWeek":16,"type":0}"""

    private fun file(
        details: String = item,
        courses: String = base,
        metadata: String = "{}\n[]\n{}",
    ) = "$metadata\n[$courses]\n[$details]"

    private fun parse(text: String) = WakeUpRows.read(text.toByteArray())

    @Test fun joinsByCourseAndTableNotPositionAndKeepsAllParityTypes() {
        val other = base.replace(":7", ":9").replace("数学分析", "另一课表")
        val first = item.dropLast(1) + ""","teacher":" 陈老师 ","room":" A101 "}"""
        val odd = item.replace(""""type":0""", """"type":1""")
        val even = item.replace(""""type":0""", """"type":2""").dropLast(1) + ""","teacher":null}"""
        val text = file("$first,$odd,$even", "$other,$base")
        val rows = parse("\uFEFF" + text.replace("\n", "\r\n") + "\r\n")
        val expected = ImportRow(1, "数学分析", "A101", "陈老师", 6, 3, 4, 1, 16)
        assertEquals(expected, rows[0])
        assertEquals(expected.copy(line = 2, teacher = "", place = "", parity = 1), rows[1])
        assertEquals(rows[1].copy(line = 3, parity = 2), rows[2])
    }

    @Test fun requiresUniqueMatchAndToleratesAbsentTableId() {
        val withoutTable = item.replace(""""tableId":7,""", "")
        assertEquals("数学分析", parse(file(withoutTable)).single().name)
        assertEquals("数学分析", parse(file(courses = base.replace(""""tableId":7,""", ""))).single().name)
        assertTrue(parse(file(item.replace(":7", ":8"))).single().error!!.contains("tableId"))
        assertTrue(parse(file(courses = "$base,$base")).single().error!!.contains("重复"))
    }

    @Test fun badRecordsKeepTheirIndicesAndDoNotDropValidNeighbors() {
        val bad = listOf(
            "null", "{}", item.replace(":6", ":6.5"), item.replace(":6", ":\"6\""),
            item.replace(":6", ":true"), item.replace(":3", ":2147483647"),
            item.replace(":2", ":0"), item.replace(":2", ":-1"),
            item.replace(""""type":0""", """"type":null"""),
            item.replace(""""id":0""", """"id":99"""),
        )
        val rows = parse(file((bad + item).joinToString(",")))
        bad.indices.forEach { i ->
            assertEquals(i + 1, rows[i].line)
            assertTrue(!rows[i].error.isNullOrBlank())
        }
        assertEquals(ImportRow(bad.size + 1, "数学分析", "", "", 6, 3, 4, 1, 16), rows.last())
    }

    @Test fun rejectsDamagedEnvelopeOrSyntaxBeforeImportingAnything() {
        for (text in listOf(
            "", file().substringBeforeLast('\n'), file() + "\n[]", file() + "false",
            file(metadata = "[]\n[]\n{}"), file(metadata = "{}\n{}\n{}"),
            file(metadata = "{}\n[]\n{bad:1}"), file(metadata = "{}\n[]\n{}{}"),
            file("$item,"), file("$item,{'id':1}"), file("""{"id":0,"id":1}"""),
            file(metadata = "{}\n" + "[".repeat(80) + "]".repeat(80) + "\n{}"),
            file(List(1001) { item }.joinToString(",")),
        )) {
            assertThrows(IllegalArgumentException::class.java) { parse(text) }
        }
        val invalid = file().toByteArray() + 0xC3.toByte()
        assertThrows(IllegalArgumentException::class.java) { WakeUpRows.read(invalid) }
    }
}
