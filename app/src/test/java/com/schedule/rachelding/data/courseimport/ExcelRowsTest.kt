package com.schedule.rachelding.data.courseimport

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExcelRowsTest {
    private val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private val defaultSheet = "xl/worksheets/sheet1.xml"

    private fun zip(vararg parts: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, xml) in parts) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(xml.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun sheet(rows: String) =
        """<worksheet xmlns="$main"><sheetData>$rows</sheetData></worksheet>"""

    private fun reject(bytes: ByteArray, reason: String = "") {
        val e = assertThrows(IllegalArgumentException::class.java) { ExcelRows.read(bytes) }
        assertTrue(e.message, e.message.orEmpty().contains(reason))
    }

    @Test fun csvKeepsQuotedNewlinesEscapesAndTrailingColumns() {
        val csv = "\uFEFF课程,老师,教室\r\n\"数学,分析\",\"王\"\"老师\",\"一\r\n楼\"\r\n,,\n末行,"
        assertEquals(
            listOf(
                listOf("课程", "老师", "教室"),
                listOf("数学,分析", "王\"老师", "一\r\n楼"),
                listOf("", "", ""),
                listOf("末行", ""),
            ),
            ExcelRows.read(csv.toByteArray()),
        )
        assertEquals(listOf(listOf("A"), listOf("B")), ExcelRows.read("A\rB\r".toByteArray()))
    }

    @Test fun csvRefusesBrokenQuotesInvalidUtf8BinaryAndEmptyInput() {
        for (bad in listOf("\"未闭合", "\"文本\"x", "前\"后", "", "\uFEFF", ",\n,", "课\u0000表")) {
            reject(bad.toByteArray())
        }
        reject(byteArrayOf(0xc3.toByte(), 0x28), "UTF-8")
        reject(byteArrayOf(0xd0.toByte(), 0xcf.toByte()), "旧版")
    }

    @Test fun workbookOrderOverridesZipOrderAndSheetNumber() {
        val book = """
            <workbook xmlns="$main" xmlns:x="$rel">
                <sheets>
                    <sheet name="课表" sheetId="2" x:id="rId2"/>
                    <sheet name="说明" sheetId="1" x:id="rId1"/>
                </sheets>
            </workbook>
        """.trimIndent()
        val rels = """
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="$rel/worksheet" Target="worksheets/sheet1.xml"/>
                <Relationship Id="rId2" Type="$rel/worksheet" Target="/xl/worksheets/sheet2.xml"/>
            </Relationships>
        """.trimIndent()
        val shared = """
            <sst xmlns="$main" count="1" uniqueCount="1">
                <si><r><t>高等</t></r><r><t>数学</t></r><rPh sb="0" eb="1"><t>gao</t></rPh></si>
            </sst>
        """.trimIndent()
        val rows = """
            <row r="1">
                <c r="A1" t="s"><v>0</v></c>
                <c r="C1" t="inlineStr"><is><r><t>林</t></r><r><t>老师</t></r></is></c>
                <c r="D1"><f>1+2</f><v>3</v></c>
                <c r="E1"><f>1+1</f></c>
                <c r="F1" t="str"><v>北楼 &amp; 南楼</v></c>
            </row>
            <row r="3"><c r="AA3"><v>17</v></c><c><v>18</v></c></row>
        """.trimIndent()
        val bytes = zip(
            defaultSheet to sheet("<row><c><v>0</v></c></row>"),
            "xl/worksheets/sheet2.xml" to sheet(rows),
            "xl/workbook.xml" to book,
            "xl/_rels/workbook.xml.rels" to rels,
            "xl/sharedStrings.xml" to shared,
        )
        assertEquals(
            listOf(
                listOf("高等数学", "", "林老师", "3", "", "北楼 & 南楼"),
                emptyList(),
                List(26) { "" } + listOf("17", "18"),
            ),
            ExcelRows.read(bytes),
        )
    }

    @Test fun rejectsDoctypeInEveryParsedPartAndUnresolvedSharedStrings() {
        val dtd = """<!DOCTYPE worksheet [<!ENTITY x SYSTEM "urn:forbidden">]>"""
        val data = sheet("<row><c><v>&x;</v></c></row>")
        reject(zip(defaultSheet to dtd + data), "DTD")
        reject(zip(defaultSheet to data, "xl/sharedStrings.xml" to dtd + "<sst/>"), "DTD")
        reject(zip("xl/workbook.xml" to dtd + "<workbook/>", "xl/_rels/workbook.xml.rels" to "<Relationships/>"), "DTD")
        reject(zip("xl/workbook.xml" to "<workbook/>", "xl/_rels/workbook.xml.rels" to dtd + "<Relationships/>"), "DTD")
        reject(zip(defaultSheet to sheet("""<row><c t="s"><v>1</v></c></row>""")), "索引")
        reject(zip(defaultSheet to "<bad>"))
        reject(zip("readme" to "not a sheet"), ".xlsx")
    }

    @Test fun limitsApplyToCsvSparseCoordinatesAndExpandedReferences() {
        reject(ByteArray(8 * 1024 * 1024 + 1), "8 MB")
        reject("x\n".repeat(5001).toByteArray(), "行")
        reject(",".repeat(128).toByteArray(), "列")
        reject("x".repeat(8193).toByteArray(), "过长")
        reject(zip(defaultSheet to sheet("""<row r="5001"/>""")), "行")
        reject(zip(defaultSheet to sheet("""<row><c r="ZZZ1"/></row>""")), "列")
        val sparse = (1..800).joinToString("") { """<row><c r="DX$it"/></row>""" }
        reject(zip(defaultSheet to sheet(sparse)), "数据过多")
        val shared = "<sst><si><t>" + "x".repeat(8192) + "</t></si></sst>"
        val many = """<row><c t="s"><v>0</v></c></row>""".repeat(257)
        reject(zip(defaultSheet to sheet(many), "xl/sharedStrings.xml" to shared), "数据过多")
    }

    @Test fun zipLimitsCountUnusedPartsToo() {
        val mb = "0".repeat(1024 * 1024)
        val media = (1..17).map { "xl/media/image$it.png" to mb }
        reject(zip(*media.toTypedArray()), "16 MB")
        reject(zip(defaultSheet to mb.repeat(7)), "6 MB")
        reject(zip(*(1..513).map { "x$it" to "" }.toTypedArray()), "复杂")
    }
}
