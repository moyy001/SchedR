package com.schedule.rachelding.data.courseimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetCoursesTest {
    private val template = "课程名称,星期,开始节,结束节,开始周,结束周,单双周,教师,教室".split(',')
    private val combined = listOf("课程", "周几", "节次", "周次", "单双周")

    @Test fun templateKeepsSourceRowAndAcceptsWholeExcelNumbers() {
        val rows = listOf(
            emptyList(), template, listOf("", " "),
            listOf(" 高数 ", "星期 二", "第1节", "2.0", "1.00", "第16周", "单周", " 李老师 ", " A101 "),
            listOf("英语", "7.0", "3", "4", "2", "18", "2.00"),
        )
        assertEquals(
            listOf(
                ImportRow(4, "高数", "A101", "李老师", 2, 1, 2, 1, 16, 1),
                ImportRow(5, "英语", "", "", 7, 3, 4, 2, 18, 2),
            ),
            SheetCourses.map(rows, 18),
        )
    }

    @Test fun wakeUpCsvPreservesQuotedValuesAndSplitsWeekRanges() {
        val csv = "\uFEFF课程名称,星期,开始节数,结束节数,老师,地点,周数\r\n" +
            "\"设计,基础\",3,5,6,张老师,南楼,\"1-8,10-16双周\""
        assertEquals(
            listOf(
                ImportRow(2, "设计,基础", "南楼", "张老师", 3, 5, 6, 1, 8),
                ImportRow(2, "设计,基础", "南楼", "张老师", 3, 5, 6, 10, 16, 2),
            ),
            SheetCourses.map(ExcelRows.read(csv.toByteArray()), 16),
        )
    }

    @Test fun reorderedAliasesAndMixedWeekTags() {
        val rows = listOf(
            listOf("上课地点", "起止节次", "周次范围", "任课教师", "课名", "星期几", "备注"),
            listOf("西楼", "第3节至第4节", "第1～7周（单）、8；10-14( 双 )周，16周", "林", "物理", "礼拜天", "备注"),
        )
        val base = ImportRow(2, "物理", "西楼", "林", 7, 3, 4, 1, 7, 1)
        assertEquals(
            listOf(
                base,
                base.copy(fromWeek = 8, toWeek = 8, parity = 0),
                base.copy(fromWeek = 10, toWeek = 14, parity = 2),
                base.copy(fromWeek = 16, toWeek = 16, parity = 0),
            ),
            SheetCourses.map(rows, 16),
        )
    }

    @Test fun missingWeekColumnsUseCurrentTermAndRespectParity() {
        val rows = listOf(
            listOf("\uFEFFCourse_Name", "Day Of Week", "Sections", "Parity"),
            listOf("艺术", "01", "第5节", "双"),
        )
        assertEquals(ImportRow(2, "艺术", "", "", 1, 5, 5, 1, 20, 2), SheetCourses.map(rows, 20).single())
    }

    @Test fun rejectsMissingDuplicateAndAmbiguousHeaders() {
        for (header in listOf(
            emptyList(), combined.drop(1), combined + "课程名", combined + "周数",
            template - "结束节", template - "开始周", template + "节次", template + "周次",
        )) {
            assertThrows(IllegalArgumentException::class.java) { SheetCourses.map(listOf(header), 18) }
        }
    }

    @Test fun oneInvalidSegmentRejectsOnlyItsWholeSourceRow() {
        val rows = listOf(
            combined,
            listOf("越界", "1", "1-2", "1-8,17"),
            listOf("冲突", "2", "1", "1-5单周;6-8双周", "单周"),
            listOf("空段", "3", "1", "1-8,"),
            listOf("无匹配周", "4", "1", "1,4", "单周"),
            listOf("正常", "周六", "4—6", "1-16", "每周"),
        )
        val result = SheetCourses.map(rows, 16)
        assertEquals(listOf(2, 3, 4, 5), result.filter { it.error != null }.map { it.line })
        assertEquals(
            listOf(ImportRow(6, "正常", "", "", 6, 4, 6, 1, 16)),
            result.filter { it.error == null },
        )
    }

    @Test fun malformedFieldsAreReportedRatherThanRoundedOrGuessed() {
        val bad = listOf(
            ",1,1,2,1,16", "课,8,1,2,1,16", "课,1,1.5,2,1,16", "课,1,0,2,1,16",
            "课,1,3,2,1,16", "课,1,1-2,2,1,16", "课,1,1,2,16,1", "课,1,1,2,,16",
            "课,1,1,2,1,16,1.5", "课,1,1,2,1,16,每周,李,南楼,多余列",
        ).map { it.split(',') }
        val result = SheetCourses.map(listOf(template) + bad, 16)
        assertEquals(bad.size, result.size)
        result.forEach { assertTrue("第 ${it.line} 行", !it.error.isNullOrBlank()) }
    }

    @Test fun limitCountsExpandedRows() {
        val data = List(500) { listOf("课", "1", "1-2", "1-4,6-8") }
        val rows = listOf(combined) + data
        assertEquals(1000, SheetCourses.map(rows, 18).size)
        assertThrows(IllegalArgumentException::class.java) { SheetCourses.map(rows + data.take(1), 18) }
    }

    @Test fun annotatedHeadersKeepWeeksParityTeacherAndRoom() {
        val labels = listOf("＊课程名称（必填）", "星期 (1-7)", "节次【必填】", "上课周次（周）", "单双周(选填)", "任课教师姓名", "教室(地点)")
        val data = listOf("高数", "周一", "1-2", "1-8", "单周", "陈老师", "A101")
        val expected = ImportRow(2, "高数", "A101", "陈老师", 1, 1, 2, 1, 8, 1)
        assertEquals(expected, SheetCourses.map(listOf(labels, data), 20).single())
        val csv = "课程名称,星期,节次,上课周次(周),授课教师姓名,教室（地点）\n高数,周一,1-2,1-8单周,陈老师,A101"
        assertEquals(expected, SheetCourses.map(ExcelRows.read(csv.toByteArray()), 20).single())
    }

    @Test fun unitAndExampleHintsDoNotChangeHeaderMeaning() {
        val headers = listOf("科目名称", "星期", "起始节次（节）", "结束节次(节)", "起始周（单位：周）", "结束周次（周）", "单双周类型")
        val data = listOf("物理", "2", "3", "4", "3", "12", "双")
        val expected = ImportRow(2, "物理", "", "", 2, 3, 4, 3, 12, 2)
        assertEquals(expected, SheetCourses.map(listOf(headers, data), 20).single())
        val combinedHeaders = listOf("科目名称", "星期", "节次", "教学周次（如：1-16周）")
        assertEquals(expected, SheetCourses.map(listOf(combinedHeaders, listOf("物理", "2", "3-4", "3-12双周")), 20).single())
    }

    @Test fun suspiciousUnmappedColumnsStopImportWithColumnAndRenameHint() {
        for ((label, field) in listOf(
            "授课周次明细" to "周次", "单双周规则" to "单双周", "任课教师信息" to "教师",
            "教室地址" to "教室", "周次(仅单周)" to "周次", "老师(工号)" to "教师",
        )) {
            val issue = assertThrows(IllegalArgumentException::class.java) {
                SheetCourses.map(listOf(listOf("课程", "星期", "节次", label), listOf("高数", "三", "1", "1-8")), 20)
            }.message.orEmpty()
            assertTrue(issue, "第 4 列" in issue && label in issue && "改名为$field" in issue)
        }
    }

    @Test fun unrelatedMetadataDoesNotChangeDefaultsOrCreateNewMappings() {
        val headers = listOf("课程", "星期", "节次", "周学时", "教师工号", "教室编号", "备注")
        val data = listOf("高数", "周一", "1-2", "2", "123", "456", "无")
        assertEquals(ImportRow(2, "高数", "", "", 1, 1, 2, 1, 20), SheetCourses.map(listOf(headers, data), 20).single())
        assertThrows(IllegalArgumentException::class.java) {
            SheetCourses.map(listOf(combined + "上课周次（周）"), 20)
        }
    }
}
