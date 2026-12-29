package com.schedule.rachelding.ui.learning

import com.schedule.rachelding.ui.agenda.StudyEntry
import com.schedule.rachelding.ui.agenda.orderedStudy
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.UUID

/** Shared count for locally imported study reminders; no platform login is implied. */
internal fun dueSoonCount(rows: List<StudyEntry>, now: Long) = rows.count {
    it.platform.isNotBlank() && !it.done && it.deadline > now && it.deadline <= now + 86_400_000L
}

private val feedTime = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmm[ss]", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)
private val foldedLine = Regex("(?:\\r\\n|\\r|\\n)[ \\t]")
private val textEscape = Regex("""\\([nN,;\\])""")
private val feedLinks = Regex("""(?i)(?:https?|webcal)://\S+""")
private val examTitle = Regex("""考试|期[中末]考|测验|(?<![a-z])exam(?:s|ination)?(?![a-z])""", RegexOption.IGNORE_CASE)
private val recurringFields = setOf("RRULE", "RDATE", "EXDATE", "EXRULE", "RECURRENCE-ID")
private val feedFields = setOf("UID", "SUMMARY", "DTSTART", "DUE", "STATUS", "COMPLETED", "SEQUENCE")

private data class FeedProperty(val header: String, val value: String) {
    fun timestamp(): Long? {
        if (header.length > 256 || value.length !in 8..16) return null
        val args = header.split(';').drop(1).associate {
            it.substringBefore('=').uppercase() to it.substringAfter('=').trim('"')
        }
        val kind = args["VALUE"]?.uppercase()
        val zoneName = args["TZID"]?.removePrefix("/")
        val utc = value.endsWith('Z', ignoreCase = true)
        if (utc && zoneName != null) return null
        return try {
            val zone = when {
                utc -> ZoneOffset.UTC
                zoneName == null -> ZoneId.systemDefault()
                zoneName == "China Standard Time" -> ZoneId.of("Asia/Shanghai")
                else -> ZoneId.of(zoneName)
            }
            val local = if (value.length == 8) {
                if (kind != null && kind != "DATE") return null
                LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE).atTime(23, 59)
            } else {
                if (kind != null && kind != "DATE-TIME") return null
                LocalDateTime.parse(value.uppercase().removeSuffix("Z"), feedTime)
            }
            // Never move a nonexistent local time forward into another hour during a DST gap.
            val offset = zone.rules.getValidOffsets(local).firstOrNull() ?: return null
            local.toInstant(offset).toEpochMilli()
        } catch (_: DateTimeException) {
            null
        }
    }
}

private class FeedEntry(val kind: String) {
    private val fields = mutableMapOf<String, FeedProperty>()
    private var skip = false
    private var nested = 0

    fun add(header: String, value: String) {
        val name = header.substringBefore(';').uppercase()
        when {
            name == "BEGIN" -> nested++
            name == "END" && nested > 0 -> nested--
            nested > 0 -> return // VALARM, attachments and embedded actions are not imported.
            name in recurringFields -> skip = true
            name in feedFields -> if (fields.put(name, FeedProperty(header, value)) != null) skip = true
        }
    }

    fun result(platform: String): Pair<Int, StudyEntry>? {
        if (skip || nested != 0) return null
        val status = fields["STATUS"]?.value?.uppercase()
        if (status == "CANCELLED") return null
        val uid = fields["UID"]?.value?.takeIf { it.isNotBlank() && it.length <= 1024 } ?: return null
        val summary = fields["SUMMARY"]?.value ?: return null
        val title = textEscape.replace(summary) {
            if (it.value.last().lowercaseChar() == 'n') " " else it.value.last().toString()
        }.replace(feedLinks, "").trim().take(100)
        if (title.isBlank()) return null
        val date = if (kind == "VTODO") fields["DUE"] ?: fields["DTSTART"] else fields["DTSTART"]
        val deadline = date?.timestamp() ?: return null
        val sequence = fields["SEQUENCE"]?.value?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        // The raw UID can contain account identifiers. Keep only its scoped local identifier.
        val id = UUID.nameUUIDFromBytes("schedr-feed\u0000$platform\u0000$uid".encodeToByteArray()).toString()
        return sequence to StudyEntry(id = id, platform = platform, title = title, deadline = deadline,
            exam = examTitle.containsMatchIn(title), done = status == "COMPLETED" || fields["COMPLETED"]?.timestamp() != null)
    }
}

/** Local, non-recurring iCalendar records only. No subscription or URL is opened. */
internal fun readFeed(text: String, platform: String): List<StudyEntry> {
    val source = platform.trim()
    require(source.isNotEmpty() && '\u0000' !in source) { "请选择学习平台。" }
    val records = linkedMapOf<String, Pair<Int, StudyEntry>>()
    var entry: FeedEntry? = null
    for (line in text.removePrefix("\uFEFF").replace(foldedLine, "").lineSequence()) {
        val colon = line.indexOf(':')
        if (colon < 1) continue
        val header = line.substring(0, colon)
        val value = line.substring(colon + 1).trim()
        when {
            header.equals("BEGIN", true) && (value.equals("VEVENT", true) || value.equals("VTODO", true)) ->
                entry = FeedEntry(value.uppercase())
            header.equals("END", true) && (value.equals("VEVENT", true) || value.equals("VTODO", true)) -> {
                val current = entry
                entry = null
                if (current == null || !value.equals(current.kind, true)) continue
                val pair = current.result(source) ?: continue
                val id = pair.second.id
                if ((records[id]?.first ?: -1) <= pair.first) records[id] = pair
            }
            else -> entry?.add(header, value)
        }
    }
    return records.values.map { it.second }.orderedStudy()
}

/** Re-import is an upsert, not a replacement. Existing user preferences override provider defaults. */
internal fun mergeFeed(previous: List<StudyEntry>, incoming: List<StudyEntry>, now: Long): List<StudyEntry> {
    val merged = previous.associateByTo(linkedMapOf()) { it.id }
    for (entry in incoming) {
        val old = merged[entry.id]
        if (entry.platform.isBlank() || entry.id.isBlank() || entry.title.isBlank() ||
            old != null && old.platform != entry.platform) continue
        val updated = if (old == null) entry else old.copy(
            title = entry.title, deadline = entry.deadline, exam = entry.exam, done = old.done || entry.done,
        )
        merged[entry.id] = updated.prepare(old, now)
    }
    return merged.values.toList().orderedStudy()
}
