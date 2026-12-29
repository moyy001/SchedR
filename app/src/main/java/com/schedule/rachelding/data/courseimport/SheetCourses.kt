package com.schedule.rachelding.data.courseimport

/** One explicitly labelled table, not a visual timetable or a positional CSV. */
internal object SheetCourses {
    private const val MAX_ROWS = 1000
    private const val MAX_SEGMENTS = 30 // A semester has at most 30 teaching weeks.

    private enum class Field(vararg val names: String) {
        NAME("课程名称", "课程名", "课程", "课名", "科目", "科目名称", "name", "course", "coursename", "subject"),
        DAY("星期", "星期几", "周几", "上课星期", "上课星期几", "上课日", "礼拜", "day", "weekday", "dayofweek"),
        START("开始节", "开始节次", "开始节数", "起始节", "起始节次", "起始节数", "起节", "startperiod", "startnode"),
        END("结束节", "结束节次", "结束节数", "终止节", "终止节次", "终止节数", "截止节", "止节", "endperiod", "endnode"),
        PERIODS("节次", "节数", "上课节次", "上课节数", "起止节次", "节次范围", "periods", "sections"),
        FROM("开始周", "开始周次", "开始周数", "起始周", "起始周次", "起始周数", "起周", "startweek"),
        TO("结束周", "结束周次", "结束周数", "截止周", "截止周次", "终止周", "终止周次", "止周", "endweek"),
        WEEKS("周次", "周数", "上课周次", "上课周数", "上课周", "教学周", "教学周次", "起止周", "起止周次",
            "周次范围", "行课周次", "上课周次区间", "上课周次范围", "授课周次", "上课周段", "周次安排", "weekrange", "weeks"),
        PARITY("单双周", "单双", "周类型", "单双周类型", "单双周标记", "单双周标志", "单双周类别", "单/双周", "parity"),
        TEACHER("教师", "老师", "教师姓名", "老师姓名", "任课教师", "任课老师", "授课教师", "授课老师",
            "任课教师姓名", "任课老师姓名", "授课教师姓名", "授课老师姓名", "主讲教师", "上课教师", "teacher", "teachername", "instructor"),
        PLACE("教室", "地点", "教室名称", "上课地点", "上课教室", "上课教室名称", "教室地点", "上课场地",
            "教学地点", "授课地点", "教室位置", "room", "roomname", "place", "location", "classroom"),
    }

    private val aliases = Field.entries.flatMap { field -> field.names.map { it to field } }.toMap()
    // Strip units and editing hints, not semantics such as “周次(仅单周)” or “教师(工号)”.
    private val hint = Regex("""[(\[【](?:必填|选填|可选|非必填|可不填|单位:?[周节]|周|周次|节|节次|节/周|地点|教室|姓名|教师姓名|1[-~至]7|单/双周|optional|required|(?:示例|例如?|如):?\d{1,2}[-~至]\d{1,2}[周节]?)[)\]】]$""")
    private val metadata = setOf("周学时", "周课时", "每周学时", "每周课时", "周学时数", "教师工号", "教师编号", "教室编号", "教师代码", "教室代码")

    private fun headerField(label: String, index: Int): Field? {
        val normalized = java.text.Normalizer.normalize(label, java.text.Normalizer.Form.NFKC)
            .lowercase().filterNot { it.isWhitespace() || it == '_' || it == '\uFEFF' }
        var key = normalized.trim('*', ':')
        for (i in 1..3) {
            val note = hint.find(key) ?: break
            if (note.range.first == 0) break
            key = key.substring(0, note.range.first).trimEnd('*', ':')
        }
        aliases[key]?.let { return it }
        if (key in metadata) return null
        // An absent week column intentionally means all weeks. An unrecognised one must not.
        val expected = when {
            "周次" in key -> "周次（或分为开始周、结束周）"
            "单双" in key || "单周" in key || "双周" in key || "parity" in key -> "单双周"
            "周" in key || "week" in key -> "周次（或分为开始周、结束周）"
            "教师" in key || "老师" in key || "teacher" in key || "instructor" in key -> "教师"
            "教室" in key || "地点" in key || "场地" in key || "room" in key || "location" in key -> "教室"
            else -> return null
        }
        throw IllegalArgumentException("第 ${index + 1} 列「${label.trim().take(32)}」无法识别，请改名为$expected；如与排课无关，请移除此列。")
    }

    fun map(rows: List<List<String>>, termWeeks: Int): List<ImportRow> {
        val first = rows.indexOfFirst { row -> row.any { it.isNotBlank() } }
        require(first >= 0) { "课表中没有数据。" }
        val header = rows[first]
        val columns = mutableMapOf<Field, Int>()
        header.forEachIndexed { i, label ->
            val field = headerField(label, i) ?: return@forEachIndexed
            require(columns.put(field, i) == null) { "表头重复：${field.names.first()}，请仅保留一列。" }
        }
        require(Field.NAME in columns && Field.DAY in columns) { "首行表头需包含课程名称和星期。" }
        val start = Field.START in columns
        val from = Field.FROM in columns
        require(start == (Field.END in columns) && start != (Field.PERIODS in columns)) {
            "请使用开始节和结束节两列，或单独使用节次列。"
        }
        require(from == (Field.TO in columns) && !(from && Field.WEEKS in columns)) {
            "请使用开始周和结束周两列，或单独使用周次列。"
        }

        val result = mutableListOf<ImportRow>()
        val width = header.indexOfLast { it.isNotBlank() } + 1
        for (i in first + 1 until rows.size) {
            val cells = rows[i]
            if (cells.all { it.isBlank() }) continue
            val mapped = parseRow(cells, i + 1, width, columns, termWeeks)
            require(result.size + mapped.size <= MAX_ROWS) { "一次最多解析 $MAX_ROWS 条排课，请拆分后重试。" }
            result.addAll(mapped)
        }
        return result
    }

    private val dayPattern = Regex("""(?:星期|周|礼拜)?\s*([一二三四五六日天七]|0?[1-7](?:\.0+)?)""")
    private fun day(text: String): Int? {
        val value = dayPattern.matchEntire(text)?.groupValues?.get(1) ?: return null
        return when (value) {
            "日", "天", "七" -> 7
            else -> value.substringBefore('.').toIntOrNull() ?: ("一二三四五六".indexOf(value) + 1)
        }
    }

    // Excel can store integral numeric cells as e.g. 2.0. Never round a fractional value.
    private const val NUMBER = """([0-9]{1,2})(?:\.0+)?"""
    private fun rangePattern(unit: String) =
        Regex("""第?\s*$NUMBER\s*$unit?(?:\s*[-~至—–－～]\s*第?\s*$NUMBER\s*$unit?)?""")
    private val periods = rangePattern("节")
    private val weeks = rangePattern("周")
    private val suffix = Regex("""(?:[单双]周?|\(\s*[单双]周?\s*\)周?)$""")
    private val numericParity = Regex("""([012])(?:\.0+)?""")

    private fun range(text: String, pattern: Regex, single: Boolean = false): IntRange? {
        if (text.length > 48) return null
        val match = pattern.matchEntire(text) ?: return null
        val a = match.groupValues[1].toInt()
        val b = match.groups[2]?.value?.toInt()
        if (a == 0 || (b != null && (single || b < a))) return null
        return a..(b ?: a)
    }

    private fun parity(text: String): Int? = when (text) {
        "每周", "全周", "不限", "全部" -> 0
        "单", "单周" -> 1
        "双", "双周" -> 2
        else -> numericParity.matchEntire(text)?.groupValues?.get(1)?.toInt()
    }

    private fun parseRow(
        cells: List<String>, line: Int, width: Int, columns: Map<Field, Int>, termWeeks: Int,
    ): List<ImportRow> {
        fun cell(field: Field) = columns[field]?.let { cells.getOrNull(it) }.orEmpty().trim()
        val name = cell(Field.NAME)
        val place = cell(Field.PLACE)
        val teacher = cell(Field.TEACHER)
        fun invalid(message: String) = listOf(ImportRow(line, name, place, teacher, 0, 0, 0, 0, 0, error = message))
        if ((width until cells.size).any { cells[it].isNotBlank() }) {
            return invalid("数据超出表头列数，CSV 中含逗号的单元格请用双引号包围")
        }
        if (name.isEmpty()) return invalid("缺少课程名")
        val day = day(cell(Field.DAY)) ?: return invalid("星期需为 1–7 或周一到周日")
        fun pair(a: Field, b: Field, pattern: Regex): IntRange? {
            val start = range(cell(a), pattern, single = true)?.first ?: return null
            val end = range(cell(b), pattern, single = true)?.first ?: return null
            return (start..end).takeUnless { it.isEmpty() }
        }
        val period = if (Field.PERIODS in columns) {
            range(cell(Field.PERIODS), periods)
        } else {
            pair(Field.START, Field.END, periods)
        }
        if (period == null) return invalid("节次无效，请填写起止节或如 1-2 的节次")
        val mode = cell(Field.PARITY)
        val common = parity(mode)
        if (mode.isNotEmpty() && common == null) return invalid("单双周需为每周、单周或双周")

        // Validate every segment before returning any of this line; do not import a partial row.
        val raw = cell(Field.WEEKS)
        if (raw.length > 512) return invalid("周次内容过长，请拆分")
        val parts = raw.split(',', '，', '、', ';', '；', limit = MAX_SEGMENTS + 1)
        if (parts.size > MAX_SEGMENTS) return invalid("周次分段过多，请拆分")
        val mapped = mutableListOf<ImportRow>()
        for (part in parts) {
            val text = part.trim().replace('（', '(').replace('）', ')')
            val tag = suffix.find(text)?.value
            val local = tag?.let { if ('单' in it) 1 else 2 }
            if (common != null && local != null && common != local) return invalid("单双周列与周次标记不一致")
            val kind = local ?: common ?: 0
            val span = when {
                Field.FROM in columns -> pair(Field.FROM, Field.TO, weeks)
                Field.WEEKS !in columns -> 1..termWeeks
                else -> range(text.removeSuffix(tag.orEmpty()).trimEnd(), weeks)
            }
            if (span == null || span.last > termWeeks) {
                return invalid("周次需在 1–$termWeeks 周内，如 1-8,10-16双周")
            }
            if (span.first == span.last && kind != 0 && span.first % 2 != kind % 2) {
                return invalid("单双周与周次不匹配")
            }
            mapped += ImportRow(line, name, place, teacher, day, period.first, period.last, span.first, span.last, kind)
        }
        return mapped
    }
}
